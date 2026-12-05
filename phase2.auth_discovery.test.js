const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const {
  APP_ERROR_CODES,
  MAX_CONTACT_MATCH_BATCH,
  CONTACT_MATCH_MAX_REQUESTS,
  normalizePhoneE164,
  computePhoneHmac,
  syncPhoneDiscoveryHandler,
  matchContactsHandler,
  searchDiscoverableProfilesHandler,
  executeCompleteAccountDeletion,
} = require("./functions/handlers");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const USER_A = "p2_user_alpha";
const USER_B = "p2_user_beta";
const USER_C = "p2_user_charlie";
const TEST_PEPPER = "colltalk-phase2-emulator-test-pepper-secret";

const [fsHost, fsPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");

before(async () => {
  const firestoreRules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: firestoreRules,
      host: fsHost,
      port: parseInt(fsPortStr, 10),
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

/**
 * Lightweight in-memory Admin Firestore mock matching functions/handlers.js contracts
 * for deterministic server-side handler testing (without persisting any contact lists).
 */
function createMockAdminDb() {
  const store = new Map();
  const FieldValue = {
    serverTimestamp: () => new Date(),
    arrayRemove: (v) => ({ __rm: v }),
  };

  function snapOf(p) {
    return {
      id: p.split("/").pop(),
      exists: store.has(p),
      ref: refOf(p),
      data: () => (store.has(p) ? structuredClone(store.get(p)) : undefined),
    };
  }

  function refOf(p) {
    return {
      id: p.split("/").pop(),
      path: p,
      collection: (s) => colOf(`${p}/${s}`),
      get: async () => snapOf(p),
      set: async (d, o) =>
        store.set(p, o?.merge ? { ...(store.get(p) || {}), ...structuredClone(d) } : structuredClone(d)),
      update: async (d) => store.set(p, { ...(store.get(p) || {}), ...structuredClone(d) }),
      delete: async () => store.delete(p),
    };
  }

  function colOf(c, filters = [], lim = null) {
    return {
      doc: (id) => refOf(`${c}/${id}`),
      add: async (d) => {
        const id = `auto_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`;
        const ref = refOf(`${c}/${id}`);
        await ref.set(d);
        return ref;
      },
      where: (f, op, v) => colOf(c, [...filters, { f, op, v }], lim),
      limit: (n) => colOf(c, filters, n),
      get: async () => {
        const out = [];
        for (const [k, v] of store.entries()) {
          if (!k.startsWith(`${c}/`) || k.slice(c.length + 1).includes("/")) continue;
          const matches = filters.every((fl) => {
            if (fl.op === "==") return v[fl.f] === fl.v;
            if (fl.op === "array-contains") return Array.isArray(v[fl.f]) && v[fl.f].includes(fl.v);
            return false;
          });
          if (matches) out.push(snapOf(k));
        }
        const docs = lim != null ? out.slice(0, lim) : out;
        return { docs, size: docs.length, empty: docs.length === 0 };
      },
    };
  }

  const db = {
    collection: (c) => colOf(c),
    doc: (p) => refOf(p),
    batch: () => {
      const ops = [];
      return {
        set: (r, d, o) => ops.push(() => r.set(d, o)),
        update: (r, d) => ops.push(() => r.update(d)),
        delete: (r) => ops.push(() => r.delete()),
        commit: async () => {
          for (const op of ops) await op();
        },
      };
    },
    runTransaction: async (fn) => {
      const writes = [];
      const res = await fn({
        get: (r) => r.get(),
        set: (r, d, o) => writes.push(() => r.set(d, o)),
        update: (r, d) => writes.push(() => r.update(d)),
        delete: (r) => writes.push(() => r.delete()),
      });
      for (const w of writes) await w();
      return res;
    },
  };

  return { db, store, FieldValue };
}

test("AUTH-06. Unique username reservation rejects duplicates, enforces 1:1 owner limit, and releases old handle on atomic swap", async () => {
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const now = pastDate();

  // User A reserves @arpit.dev
  const reserveA = dbA.batch();
  reserveA.set(dbA.collection("usernames").doc("arpit.dev"), {
    uid: USER_A,
    username: "arpit.dev",
    createdAt: now,
  });
  reserveA.set(dbA.collection("usernameOwners").doc(USER_A), {
    uid: USER_A,
    usernameLower: "arpit.dev",
    updatedAt: now,
  });
  await assertSucceeds(reserveA.commit());

  // User B attempting to claim duplicate @arpit.dev MUST fail
  const dupB = dbB.batch();
  dupB.set(dbB.collection("usernames").doc("arpit.dev"), {
    uid: USER_B,
    username: "arpit.dev",
    createdAt: now,
  });
  dupB.set(dbB.collection("usernameOwners").doc(USER_B), {
    uid: USER_B,
    usernameLower: "arpit.dev",
    updatedAt: now,
  });
  await assertFails(dupB.commit());

  // User A hoarding a second username without releasing the first MUST fail
  await assertFails(
    dbA.collection("usernames").doc("arpit.second").set({
      uid: USER_A,
      username: "arpit.second",
      createdAt: now,
    })
  );

  // User A atomically swaps @arpit.dev -> @arpit.new
  const swapA = dbA.batch();
  swapA.delete(dbA.collection("usernames").doc("arpit.dev"));
  swapA.set(dbA.collection("usernames").doc("arpit.new"), {
    uid: USER_A,
    username: "arpit.new",
    createdAt: pastDate(1000),
  });
  swapA.set(dbA.collection("usernameOwners").doc(USER_A), {
    uid: USER_A,
    usernameLower: "arpit.new",
    updatedAt: pastDate(1000),
  });
  await assertSucceeds(swapA.commit());

  // Released @arpit.dev can now be legitimately claimed by User B
  const claimB = dbB.batch();
  claimB.set(dbB.collection("usernames").doc("arpit.dev"), {
    uid: USER_B,
    username: "arpit.dev",
    createdAt: pastDate(500),
  });
  claimB.set(dbB.collection("usernameOwners").doc(USER_B), {
    uid: USER_B,
    usernameLower: "arpit.dev",
    updatedAt: pastDate(500),
  });
  await assertSucceeds(claimB.commit());
});

test("AUTH-13. Under-18 and School Student registration strictly rejected by Firestore security rules", async () => {
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const now = pastDate();

  // ageConfirmed18Plus = false MUST fail
  await assertFails(
    dbA.collection("users").doc(USER_A).set({
      userId: USER_A,
      fullName: "Minor User",
      username: "minor.user",
      role: "College Student",
      institution: "High School",
      verificationStatus: "Unverified",
      themeMode: "system",
      onboardingCompleted: true,
      ageConfirmed18Plus: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // role = 'School Student' MUST fail
  await assertFails(
    dbA.collection("users").doc(USER_A).set({
      userId: USER_A,
      fullName: "School User",
      username: "school.user",
      role: "School Student",
      institution: "High School",
      verificationStatus: "Unverified",
      themeMode: "system",
      onboardingCompleted: true,
      ageConfirmed18Plus: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 18+ eligible College Student succeeds
  await assertSucceeds(
    dbA.collection("users").doc(USER_A).set({
      userId: USER_A,
      fullName: "Eligible Student",
      username: "eligible.student",
      role: "College Student",
      institution: "University of Delhi",
      verificationStatus: "Unverified",
      themeMode: "system",
      onboardingCompleted: true,
      ageConfirmed18Plus: true,
      tosAccepted: true,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("AUTH-07 & AUTH-11. Discoverable user search by @username, institution, skills, interests + mutual block hiding", async () => {
  const { db, store } = createMockAdminDb();

  store.set(`usernames/priya.ml`, { uid: USER_B, username: "priya.ml" });
  store.set(`usernames/rohan.design`, { uid: USER_C, username: "rohan.design" });

  store.set(`publicProfiles/${USER_B}`, {
    uid: USER_B,
    displayName: "Priya Verma",
    username: "priya.ml",
    usernameLower: "priya.ml",
    institution: "IIT Delhi",
    department: "Computer Science",
    skills: ["Kotlin", "PyTorch"],
    interests: ["AI Research", "Robotics"],
    discoverable: true,
    accountStatus: "active",
    approvedVerificationStatus: "Unverified",
  });
  store.set(`publicProfiles/${USER_C}`, {
    uid: USER_C,
    displayName: "Rohan Nair",
    username: "rohan.design",
    usernameLower: "rohan.design",
    institution: "NID Ahmedabad",
    department: "Interaction Design",
    skills: ["Figma", "Compose"],
    interests: ["Design Systems"],
    discoverable: true,
    accountStatus: "active",
    approvedVerificationStatus: "Unverified",
  });

  // Exact @username lookup
  const exact = await searchDiscoverableProfilesHandler({ db, callerUid: USER_A, query: "@priya.ml" });
  assert.equal(exact.profiles.length, 1);
  assert.equal(exact.profiles[0].uid, USER_B);

  // Institution + skill + interest filters
  const filtered = await searchDiscoverableProfilesHandler({
    db,
    callerUid: USER_A,
    institution: "IIT",
    skill: "PyTorch",
    interest: "Robotics",
  });
  assert.equal(filtered.profiles.length, 1);
  assert.equal(filtered.profiles[0].uid, USER_B);

  // Mutual block direction 1: User A blocks User B -> hidden from A's search
  store.set(`users/${USER_A}/blocks/${USER_B}`, { blockedUid: USER_B });
  const afterBlockA = await searchDiscoverableProfilesHandler({ db, callerUid: USER_A, query: "@priya.ml" });
  assert.equal(afterBlockA.profiles.length, 0);

  // Mutual block direction 2: User C blocks User A -> hidden from A's search
  store.set(`users/${USER_C}/blocks/${USER_A}`, { blockedUid: USER_A });
  const afterReverseBlock = await searchDiscoverableProfilesHandler({ db, callerUid: USER_A, query: "Rohan" });
  assert.equal(afterReverseBlock.profiles.length, 0);
});

test("AUTH-08, AUTH-10 & AUTH-11. Privacy-preserving HMAC contact matching, opt-out exclusion, zero contact storage, batch cap, rate limiting & mutual blocking", async () => {
  // 1. Verify _phoneLookupIndex is strictly inaccessible to clients in Firestore rules
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const hmac = computePhoneHmac("+919876543210", TEST_PEPPER);
    await ctx.firestore().collection("_phoneLookupIndex").doc(hmac).set({ uid: USER_B });
  });
  const clientA = testEnv.authenticatedContext(USER_A).firestore();
  const sampleHmac = computePhoneHmac("+919876543210", TEST_PEPPER);
  await assertFails(clientA.collection("_phoneLookupIndex").doc(sampleHmac).get());
  await assertFails(clientA.collection("_phoneLookupIndex").get());
  await assertFails(clientA.collection("_phoneLookupIndex").doc("forged").set({ uid: USER_A }));

  // 2. Test server-side syncPhoneDiscoveryHandler & matchContactsHandler
  const { db, store, FieldValue } = createMockAdminDb();

  assert.equal(normalizePhoneE164("+91 98765-43210"), "+919876543210");
  assert.equal(normalizePhoneE164("invalid"), null);

  // Seed User B (opted in) and User C (opted out)
  store.set(`users/${USER_B}`, { userId: USER_B, accountStatus: "active" });
  store.set(`publicProfiles/${USER_B}`, {
    uid: USER_B,
    displayName: "Priya Verma",
    username: "priya.ml",
    usernameLower: "priya.ml",
    institution: "IIT Delhi",
    discoverable: true,
    accountStatus: "active",
    approvedVerificationStatus: "Unverified",
  });
  store.set(`users/${USER_C}`, { userId: USER_C, accountStatus: "active" });
  store.set(`publicProfiles/${USER_C}`, {
    uid: USER_C,
    displayName: "Private Charlie",
    username: "charlie.priv",
    usernameLower: "charlie.priv",
    discoverable: true,
    accountStatus: "active",
  });

  // User B opts in to phone discovery -> HMAC stored (NOT raw phone number)
  const regB = await syncPhoneDiscoveryHandler({
    db,
    FieldValue,
    callerUid: USER_B,
    authPhoneNumber: "+919876543210",
    phoneDiscoveryEnabled: true,
    pepper: TEST_PEPPER,
  });
  assert.equal(regB.indexed, true);
  const hmacB = computePhoneHmac("+919876543210", TEST_PEPPER);
  assert.ok(store.has(`_phoneLookupIndex/${hmacB}`));
  assert.equal(JSON.stringify(store.get(`_phoneLookupIndex/${hmacB}`)).includes("+919876543210"), false);

  // User C opts in then opts out -> index removed & privacy doc false
  await syncPhoneDiscoveryHandler({
    db,
    FieldValue,
    callerUid: USER_C,
    authPhoneNumber: "+919999888877",
    phoneDiscoveryEnabled: true,
    pepper: TEST_PEPPER,
  });
  await syncPhoneDiscoveryHandler({
    db,
    FieldValue,
    callerUid: USER_C,
    authPhoneNumber: "+919999888877",
    phoneDiscoveryEnabled: false,
    pepper: TEST_PEPPER,
  });
  assert.equal(store.get(`users/${USER_C}/settings/privacy`).phoneDiscoveryEnabled, false);

  // User A matches contacts: User B matched, User C (opted out) and unmatched number excluded
  const storeKeysBefore = new Set(store.keys());
  const matchRes = await matchContactsHandler({
    db,
    FieldValue,
    callerUid: USER_A,
    phoneNumbers: ["+919876543210", "+919999888877", "+14155550199"],
    pepper: TEST_PEPPER,
    nowMs: 1_700_000_000_000,
  });
  assert.equal(matchRes.matches.length, 1);
  assert.equal(matchRes.matches[0].uid, USER_B);
  assert.equal(matchRes.matches[0].username, "priya.ml");
  assert.equal(matchRes.matches[0].phoneNumber, undefined); // Never leak phone number in match card

  // Verify uploaded contact list was NEVER persisted anywhere in Firestore
  for (const [k, v] of store.entries()) {
    if (!storeKeysBefore.has(k)) {
      assert.ok(k.startsWith("_rateLimits/"), `Unexpected persisted doc during contact match: ${k}`);
      assert.equal(JSON.stringify(v).includes("+14155550199"), false);
      assert.equal(JSON.stringify(v).includes("+919876543210"), false);
    }
  }

  // Mutual blocking hides User B from contact matching immediately
  store.set(`users/${USER_B}/blocks/${USER_A}`, { blockedUid: USER_A });
  const afterBlock = await matchContactsHandler({
    db,
    FieldValue,
    callerUid: USER_A,
    phoneNumbers: ["+919876543210"],
    pepper: TEST_PEPPER,
    nowMs: 1_700_000_001_000,
  });
  assert.equal(afterBlock.matches.length, 0);

  // Batch size > 100 strictly rejected
  const oversized = Array.from({ length: MAX_CONTACT_MATCH_BATCH + 1 }, (_, i) => `+91980000${String(i).padStart(4, "0")}`);
  await assert.rejects(
    matchContactsHandler({
      db,
      FieldValue,
      callerUid: USER_A,
      phoneNumbers: oversized,
      pepper: TEST_PEPPER,
      nowMs: 1_700_000_002_000,
    }),
    (err) => err.appCode === APP_ERROR_CODES.VALIDATION_FAILED
  );

  // Rate limit: already made 2 calls; 3 more succeed (total 5), 6th call rejected with RATE_LIMITED
  for (let i = 2; i < CONTACT_MATCH_MAX_REQUESTS; i++) {
    await matchContactsHandler({
      db,
      FieldValue,
      callerUid: USER_A,
      phoneNumbers: ["+14155550199"],
      pepper: TEST_PEPPER,
      nowMs: 1_700_000_003_000 + i * 1000,
    });
  }
  await assert.rejects(
    matchContactsHandler({
      db,
      FieldValue,
      callerUid: USER_A,
      phoneNumbers: ["+14155550199"],
      pepper: TEST_PEPPER,
      nowMs: 1_700_000_010_000,
    }),
    (err) => err.appCode === APP_ERROR_CODES.RATE_LIMITED
  );
});

test("Account deletion purges _phoneLookupIndex entries & canonical devices subcollection enforces strict owner isolation", async () => {
  // 1. Canonical users/{uid}/devices/{deviceId} rules check
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const now = pastDate();

  await assertSucceeds(
    dbA.collection("users").doc(USER_A).collection("devices").doc("pixel_9_a").set({
      deviceId: "pixel_9_a",
      fcmToken: "fcm_phase2_valid_token_abc123",
      platform: "android",
      appVersion: "1.0.0-rc.4",
      notificationsEnabled: true,
      tokenUpdatedAt: now,
    })
  );
  await assertSucceeds(dbA.collection("users").doc(USER_A).collection("devices").doc("pixel_9_a").get());
  await assertFails(dbB.collection("users").doc(USER_A).collection("devices").doc("pixel_9_a").get());
  await assertFails(dbB.collection("users").doc(USER_A).collection("devices").get());
  await assertSucceeds(dbA.collection("users").doc(USER_A).collection("devices").doc("pixel_9_a").delete());

  // 2. Account deletion purges `_phoneLookupIndex` entry
  const { db, store, FieldValue } = createMockAdminDb();
  const hmacA = computePhoneHmac("+919111222333", TEST_PEPPER);
  store.set(`users/${USER_A}`, { userId: USER_A, username: "delete.me", accountStatus: "active" });
  store.set(`publicProfiles/${USER_A}`, { uid: USER_A, username: "delete.me" });
  store.set(`usernames/delete.me`, { uid: USER_A, username: "delete.me" });
  store.set(`usernameOwners/${USER_A}`, { uid: USER_A, usernameLower: "delete.me" });
  store.set(`_phoneLookupIndex/${hmacA}`, { uid: USER_A });

  const nowSec = Math.floor(Date.now() / 1000);
  const delRes = await executeCompleteAccountDeletion({
    db,
    authAdmin: { deleteUser: async () => {} },
    storageBucket: null,
    FieldValue,
    targetUid: USER_A,
    authTimeSeconds: nowSec - 10,
    nowSeconds: nowSec,
  });
  assert.equal(delRes.ok, true);
  assert.equal(delRes.usernameReleased, true);
  assert.equal(store.has(`_phoneLookupIndex/${hmacA}`), false);
  assert.equal(store.has(`usernames/delete.me`), false);
});
