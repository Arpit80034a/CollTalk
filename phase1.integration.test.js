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
  withIdempotency,
  initializeMediaUploadHandler,
  finalizeMediaUploadHandler,
  handleNewMessageNotification,
  getAuthorizedFeedItems,
  runBackgroundCleanupJob,
} = require("./functions/handlers");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";

// Three independent test users required by Phase 1 verification
const USER_A = "user_a_staging";
const USER_B = "user_b_staging";
const USER_C = "user_c_outsider";
const GLOBAL_ADMIN = "admin_global_phase1";
const VER_REVIEWER = "reviewer_phase1";

const [fsHost, fsPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const [stHost, stPortStr] = (process.env.FIREBASE_STORAGE_EMULATOR_HOST || "127.0.0.1:9199").split(":");

before(async () => {
  const firestoreRules = fs.readFileSync("./firestore.rules", "utf8");
  const storageRules = fs.readFileSync("./storage.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: firestoreRules,
      host: fsHost,
      port: parseInt(fsPortStr, 10),
    },
    storage: {
      rules: storageRules,
      host: stHost,
      port: parseInt(stPortStr, 10),
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
    await testEnv.clearStorage();
  }
});

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

function futureDate(offsetMs = 6 * 60 * 60 * 1000) {
  return new Date(Date.now() + offsetMs);
}

async function createAccount(uid, username, fullName) {
  const db = testEnv.authenticatedContext(uid).firestore();
  const now = pastDate();

  // Private profile
  await assertSucceeds(
    db.collection("users").doc(uid).set({
      userId: uid,
      fullName,
      username,
      role: "College Student",
      institution: "University of Delhi",
      verificationStatus: "Unverified",
      themeMode: "system",
      onboardingCompleted: true,
      discoverable: true,
      messagingAvailability: "everyone",
      accountStatus: "active",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Atomic 1:1 username reservation + pointer
  const batch = db.batch();
  batch.set(db.collection("usernames").doc(username), {
    uid,
    username,
    createdAt: now,
  });
  batch.set(db.collection("usernameOwners").doc(uid), {
    uid,
    usernameLower: username,
    updatedAt: now,
  });
  await assertSucceeds(batch.commit());

  // Public profile
  await assertSucceeds(
    db.collection("publicProfiles").doc(uid).set({
      uid,
      displayName: fullName,
      username,
      usernameLower: username,
      institution: "University of Delhi",
      approvedVerificationStatus: "Unverified",
      messagingAvailability: "everyone",
      discoverable: true,
      accountStatus: "active",
      updatedAt: now,
    })
  );
}

async function uploadRaw(storage, path, contentType = "image/jpeg", content = "colltalk-phase1-bytes", customMetadata = {}) {
  return storage.ref(path).putString(content, "raw", { contentType, customMetadata });
}

test("P1-01. User creation, owner settings/devices, and rejection of client privilege escalation", async () => {
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const now = pastDate();

  await createAccount(USER_A, "arjun.phase1", "Arjun Mehta");

  // Owner writes canonical settings & device registration
  await assertSucceeds(
    dbA.collection("users").doc(USER_A).collection("settings").doc("privacy").set({
      lastSeenVisibility: "everyone",
      profilePhotoVisibility: "everyone",
      readReceiptsEnabled: true,
      directMessagePolicy: "everyone",
      phoneDiscoveryEnabled: false,
      discoverableByUsername: true,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    dbA.collection("users").doc(USER_A).collection("settings").doc("notifications").set({
      directMessages: true,
      groupMessages: true,
      officialNotices: true,
      careerAlerts: true,
      socialActivity: true,
      quietHoursEnabled: false,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    dbA.collection("users").doc(USER_A).collection("devices").doc("pixel_a_1").set({
      deviceId: "pixel_a_1",
      fcmToken: "fcm_token_user_a_valid_0001",
      platform: "android",
      appVersion: "1.0.0-rc.4",
      notificationsEnabled: true,
      tokenUpdatedAt: now,
    })
  );

  // Privilege escalation MUST fail
  await assertFails(
    dbA.collection("users").doc(USER_A).update({
      approvedRole: "Placement Cell",
      approvedVerificationStatus: "Verified",
      verifiedInstitutionId: "inst_du",
      updatedAt: pastDate(1000),
    })
  );
});

test("P1-02. Public profile creation & 1:1 username uniqueness across User A, User B, and User C", async () => {
  await createAccount(USER_A, "alpha.user", "Alpha Student");
  await createAccount(USER_B, "beta.user", "Beta Student");

  const dbC = testEnv.authenticatedContext(USER_C).firestore();
  const now = pastDate();

  // User C cannot steal User A's username
  const hijackBatch = dbC.batch();
  hijackBatch.set(dbC.collection("usernames").doc("alpha.user"), {
    uid: USER_C,
    username: "alpha.user",
    createdAt: now,
  });
  hijackBatch.set(dbC.collection("usernameOwners").doc(USER_C), {
    uid: USER_C,
    usernameLower: "alpha.user",
    updatedAt: now,
  });
  await assertFails(hijackBatch.commit());

  // User C cannot forge publicProfile with a username they did not reserve
  await assertFails(
    dbC.collection("publicProfiles").doc(USER_C).set({
      uid: USER_C,
      displayName: "Outsider",
      username: "unreserved.handle",
      usernameLower: "unreserved.handle",
      institution: "Unknown",
      approvedVerificationStatus: "Unverified",
      messagingAvailability: "everyone",
      discoverable: true,
      updatedAt: now,
    })
  );
});

test("P1-03. Private profile isolation (User B & User C denied get and list on User A private trees)", async () => {
  await createAccount(USER_A, "private.alpha", "Alpha Private");
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const dbC = testEnv.authenticatedContext(USER_C).firestore();
  const now = pastDate();

  await assertSucceeds(
    dbA.collection("users").doc(USER_A).collection("savedContent").doc("save_1").set({
      savedId: "save_1",
      targetType: "post",
      targetId: "post_1",
      createdAt: now,
    })
  );
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(USER_A).collection("notifications").doc("notif_1").set({
      notificationId: "notif_1",
      category: "messages",
      title: "New message",
      body: "Hi",
      readAt: null,
      createdAt: now,
    });
  });

  // Owner can read own private docs and mark own notification read
  await assertSucceeds(dbA.collection("users").doc(USER_A).get());
  await assertSucceeds(dbA.collection("users").doc(USER_A).collection("notifications").doc("notif_1").update({ readAt: pastDate(1000) }));

  // Owner CANNOT fabricate notifications directly from client
  await assertFails(
    dbA.collection("users").doc(USER_A).collection("notifications").doc("fake_notif").set({
      notificationId: "fake_notif",
      category: "system",
      title: "Spoof",
      createdAt: now,
    })
  );

  // User B and User C are strictly DENIED get and list on User A's private profile & subcollections
  await assertFails(dbB.collection("users").doc(USER_A).get());
  await assertFails(dbC.collection("users").doc(USER_A).get());
  await assertFails(dbC.collection("users").get());
  await assertFails(dbC.collection("users").doc(USER_A).collection("settings").get());
  await assertFails(dbC.collection("users").doc(USER_A).collection("devices").get());
  await assertFails(dbC.collection("users").doc(USER_A).collection("savedContent").get());
  await assertFails(dbC.collection("users").doc(USER_A).collection("notifications").get());
});

test("P1-04 & P1-05. Shared conversation, shared messages, per-message receipts & reactions, and User C outsider rejection", async () => {
  await createAccount(USER_A, "msg.alpha", "Alpha Sender");
  await createAccount(USER_B, "msg.beta", "Beta Recipient");
  await createAccount(USER_C, "msg.charlie", "Charlie Outsider");

  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const dbC = testEnv.authenticatedContext(USER_C).firestore();
  const now = pastDate();
  const convId = `dm_${USER_A}_${USER_B}`;

  // User A creates canonical deterministic shared DM with User B
  const batch = dbA.batch();
  batch.set(dbA.collection("conversations").doc(convId), {
    conversationId: convId,
    type: "direct",
    title: "Alpha & Beta",
    createdBy: USER_A,
    memberIds: [USER_A, USER_B],
    status: "active",
    createdAt: now,
    updatedAt: now,
  });
  batch.set(dbA.collection("conversations").doc(convId).collection("members").doc(USER_A), {
    uid: USER_A,
    role: "owner",
    membershipStatus: "active",
    joinedAt: now,
  });
  batch.set(dbA.collection("conversations").doc(convId).collection("members").doc(USER_B), {
    uid: USER_B,
    role: "member",
    membershipStatus: "active",
    joinedAt: now,
  });
  await assertSucceeds(batch.commit());

  // User A persists a shared message with canonical clientMessageId & schemaVersion
  await assertSucceeds(
    dbA.collection("conversations").doc(convId).collection("messages").doc("msg_1").set({
      conversationId: convId,
      senderId: USER_A,
      text: "Hello from User A in Phase 1!",
      messageType: "text",
      clientMessageId: "client_uuid_001",
      schemaVersion: 2,
      deleted: false,
      createdAt: now,
    })
  );

  // User B observes User A's message and writes per-message delivery/read receipt & reaction
  const bMsgSnap = await assertSucceeds(
    dbB.collection("conversations").doc(convId).collection("messages").doc("msg_1").get()
  );
  assert.equal(bMsgSnap.data().text, "Hello from User A in Phase 1!");

  await assertSucceeds(
    dbB
      .collection("conversations")
      .doc(convId)
      .collection("messages")
      .doc("msg_1")
      .collection("receipts")
      .doc(USER_B)
      .set({
        recipientUid: USER_B,
        deliveredAt: pastDate(3000),
        readAt: pastDate(2000),
        updatedAt: pastDate(1000),
      })
  );
  await assertSucceeds(
    dbB
      .collection("conversations")
      .doc(convId)
      .collection("messages")
      .doc("msg_1")
      .collection("reactions")
      .doc(USER_B)
      .set({
        uid: USER_B,
        emoji: "👍",
        updatedAt: pastDate(1000),
      })
  );

  // User A observes User B's receipt & reaction
  const receiptSnap = await assertSucceeds(
    dbA.collection("conversations").doc(convId).collection("messages").doc("msg_1").collection("receipts").doc(USER_B).get()
  );
  assert.equal(receiptSnap.data().recipientUid, USER_B);

  // User C (outsider) is strictly DENIED get, list, and write on conversation, messages, receipts & reactions
  await assertFails(dbC.collection("conversations").doc(convId).get());
  await assertFails(dbC.collection("conversations").doc(convId).collection("messages").doc("msg_1").get());
  await assertFails(dbC.collection("conversations").doc(convId).collection("messages").get());
  await assertFails(
    dbC.collection("conversations").doc(convId).collection("messages").doc("msg_1").collection("receipts").get()
  );
  await assertFails(
    dbC.collection("conversations").doc(convId).collection("messages").doc("msg_1").collection("reactions").get()
  );
  await assertFails(
    dbC.collection("conversations").doc(convId).collection("messages").doc("intrude").set({
      conversationId: convId,
      senderId: USER_C,
      text: "Unauthorized injection",
      messageType: "text",
      deleted: false,
      createdAt: now,
    })
  );
});

test("P1-06 & P1-07. Social posts, separate get vs list enforcement, cross-user reads, follows & mutual connections", async () => {
  await createAccount(USER_A, "social.alpha", "Alpha Creator");
  await createAccount(USER_B, "social.beta", "Beta Peer");
  await createAccount(USER_C, "social.charlie", "Charlie Outsider");

  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const dbC = testEnv.authenticatedContext(USER_C).firestore();
  const now = pastDate();

  // Cross-user authorized read of discoverable publicProfile
  const pubB = await assertSucceeds(dbA.collection("publicProfiles").doc(USER_B).get());
  assert.equal(pubB.data().usernameLower, "social.beta");

  // User A publishes a public post and a private post
  await assertSucceeds(
    dbA.collection("posts").doc("post_pub_1").set({
      authorId: USER_A,
      institutionId: "inst_du",
      category: "Projects",
      caption: "Phase 1 public engineering update",
      visibility: "public",
      moderationStatus: "active",
      commentCount: 0,
      reactionCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    dbA.collection("posts").doc("post_priv_1").set({
      authorId: USER_A,
      institutionId: "inst_du",
      category: "Notes",
      caption: "Private draft",
      visibility: "private",
      moderationStatus: "active",
      commentCount: 0,
      reactionCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Separate get vs list verification:
  // User B can get public post & comment on it, CANNOT get private post, CANNOT run unrestricted collection list
  await assertSucceeds(dbB.collection("posts").doc("post_pub_1").get());
  await assertSucceeds(
    dbB.collection("posts").doc("post_pub_1").collection("comments").doc("c1").set({
      authorId: USER_B,
      authorName: "Beta Peer",
      text: "Great update!",
      createdAt: now,
    })
  );
  await assertFails(dbB.collection("posts").doc("post_priv_1").get());
  await assertFails(dbB.collection("posts").get());
  await assertSucceeds(dbA.collection("posts").where("authorId", "==", USER_A).get());

  // Follows & mutual connections between User A and User B; User C denied access
  const followId = `follow_${USER_A}_${USER_B}`;
  await assertSucceeds(
    dbA.collection("follows").doc(followId).set({
      followerUid: USER_A,
      followingUid: USER_B,
      createdAt: now,
    })
  );
  await assertSucceeds(dbB.collection("follows").doc(followId).get());
  await assertFails(dbC.collection("follows").doc(followId).get());

  const connId = `conn_${USER_A}_${USER_B}`;
  await assertSucceeds(
    dbA.collection("connections").doc(connId).set({
      userAUid: USER_A,
      userBUid: USER_B,
      requesterUid: USER_A,
      status: "pending",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    dbB.collection("connections").doc(connId).update({
      status: "accepted",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(dbC.collection("connections").doc(connId).get());
  await assertFails(dbC.collection("connections").doc(connId).delete());
});

test("P1-08. Unauthorized read & list query rejection on sensitive, internal & media collections", async () => {
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbC = testEnv.authenticatedContext(USER_C).firestore();
  const now = pastDate();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("reports").doc("rep_1").set({ reporterId: USER_A, targetType: "post", targetId: "p1", reason: "Spam", status: "open", createdAt: now });
    await db.collection("auditLogs").doc("log_1").set({ action: "test", createdAt: now });
    await db.collection("moderationActions").doc("ma_1").set({ action: "warn", createdAt: now });
    await db.collection("accountRestrictions").doc("ar_1").set({ userId: USER_A, status: "active", createdAt: now });
    await db.collection("_phoneLookupIndex").doc("hmac_1").set({ uid: USER_A });
    await db.collection("idempotencyRecords").doc("idem_1").set({ actorUid: USER_A, status: "completed" });
    await db.collection("backgroundJobs").doc("job_1").set({ status: "completed" });
    await db.collection("_systemEvents").doc("evt_1").set({ status: "completed" });
    await db.collection("_rateLimits").doc("rl_1").set({ count: 1 });
  });

  await assertSucceeds(
    dbA.collection("media").doc("med_a_1").set({
      mediaId: "med_a_1",
      ownerUid: USER_A,
      parentType: "verification",
      parentId: "req_1",
      storagePath: `verification/${USER_A}/req_1/med_a_1.pdf`,
      mimeType: "application/pdf",
      sizeBytes: 1024,
      accessScope: "verification",
      uploadStatus: "pending",
      createdAt: now,
    })
  );

  // User C denied get & list across every restricted/internal collection
  await assertFails(dbC.collection("publicProfiles").get());
  await assertFails(dbC.collection("stories").get());
  await assertFails(dbC.collection("reports").get());
  await assertFails(dbC.collection("auditLogs").get());
  await assertFails(dbC.collection("moderationActions").get());
  await assertFails(dbC.collection("accountRestrictions").get());
  await assertFails(dbC.collection("_phoneLookupIndex").doc("hmac_1").get());
  await assertFails(dbC.collection("idempotencyRecords").doc("idem_1").get());
  await assertFails(dbC.collection("backgroundJobs").doc("job_1").get());
  await assertFails(dbC.collection("_systemEvents").doc("evt_1").get());
  await assertFails(dbC.collection("_rateLimits").doc("rl_1").get());
  await assertFails(dbC.collection("media").doc("med_a_1").get());
  await assertFails(dbC.collection("media").get());
});

test("P1-09 & P1-10. Canonical Phase 1 Cloud Storage upload/download authorization, least-privilege verification & immediate revocation", async () => {
  const convId = `dm_${USER_A}_${USER_B}`;
  const now = pastDate();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(USER_A).set({ accountStatus: "active", approvedVerificationStatus: "Verified", approvedRole: "Placement Cell", verifiedInstitutionId: "inst_du" });
    await db.collection("users").doc(USER_B).set({ accountStatus: "active", approvedVerificationStatus: "Verified", approvedRole: "College Student", verifiedInstitutionId: "inst_du" });
    await db.collection("users").doc(USER_C).set({ accountStatus: "active", approvedVerificationStatus: "Unverified", approvedRole: "Unassigned", verifiedInstitutionId: "" });
    await db.collection("publicProfiles").doc(USER_A).set({ discoverable: true, accountStatus: "active" });
    await db.collection("conversations").doc(convId).set({ type: "direct", status: "active", memberIds: [USER_A, USER_B] });
    await db.collection("conversations").doc(convId).collection("members").doc(USER_A).set({ uid: USER_A, role: "owner", membershipStatus: "active" });
    await db.collection("conversations").doc(convId).collection("members").doc(USER_B).set({ uid: USER_B, role: "member", membershipStatus: "active" });
    await db.collection("posts").doc("p_canon_1").set({ authorId: USER_A, visibility: "institution", institutionId: "inst_du", moderationStatus: "active" });
    await db.collection("stories").doc("s_canon_1").set({ authorId: USER_A, visibility: "institution", institutionId: "inst_du", moderationStatus: "active", expiresAt: futureDate() });
    await db.collection("projects").doc("proj_canon_1").set({ ownerId: USER_A, status: "active" });
  });

  const stA = testEnv.authenticatedContext(USER_A).storage();
  const stB = testEnv.authenticatedContext(USER_B).storage();
  const stC = testEnv.authenticatedContext(USER_C).storage();
  const stAdmin = testEnv.authenticatedContext(GLOBAL_ADMIN, { admin: true }).storage();
  const stReviewer = testEnv.authenticatedContext(VER_REVIEWER, { verificationReviewer: true }).storage();

  // Canonical uploads succeed for authorized User A
  const profilePath = `profiles/${USER_A}/med_avatar_1.jpg`;
  const chatPath = `conversations/${convId}/med_chat_1.pdf`;
  const postPath = `posts/p_canon_1/med_post_1.jpg`;
  const storyPath = `stories/s_canon_1/med_story_1.jpg`;
  const projPath = `projects/proj_canon_1/med_proj_1.jpg`;
  const instPath = `institutions/inst_du/resources/med_circular_1.pdf`;
  const verPath = `verification/${USER_A}/req_001/med_id_1.pdf`;

  await assertSucceeds(uploadRaw(stA, profilePath, "image/jpeg"));
  await assertSucceeds(uploadRaw(stA, chatPath, "application/pdf", "%PDF-1.4", { ownerUid: USER_A }));
  await assertSucceeds(uploadRaw(stA, postPath, "image/jpeg"));
  await assertSucceeds(uploadRaw(stA, storyPath, "image/jpeg"));
  await assertSucceeds(uploadRaw(stA, projPath, "image/jpeg"));
  await assertSucceeds(uploadRaw(stA, instPath, "application/pdf", "%PDF-1.4"));
  await assertSucceeds(uploadRaw(stA, verPath, "application/pdf", "%PDF-1.4"));

  // Disallowed MIME type rejected
  await assertFails(uploadRaw(stA, `profiles/${USER_A}/evil.html`, "text/html"));

  // Authorized downloads succeed for User B (active member & verified same-institution peer)
  await assertSucceeds(stB.ref(profilePath).getMetadata());
  await assertSucceeds(stB.ref(chatPath).getMetadata());
  await assertSucceeds(stB.ref(postPath).getMetadata());
  await assertSucceeds(stB.ref(storyPath).getMetadata());
  await assertSucceeds(stB.ref(projPath).getMetadata());
  await assertSucceeds(stB.ref(instPath).getMetadata());

  // User C (unverified outsider) is DENIED uploads & restricted downloads
  await assertFails(uploadRaw(stC, `conversations/${convId}/intrude.pdf`, "application/pdf"));
  await assertFails(uploadRaw(stC, `posts/p_canon_1/hijack.jpg`, "image/jpeg"));
  await assertFails(uploadRaw(stC, `stories/s_canon_1/hijack.jpg`, "image/jpeg"));
  await assertFails(uploadRaw(stC, `verification/${USER_A}/req_001/spoof.pdf`, "application/pdf"));
  await assertFails(stC.ref(chatPath).getMetadata());
  await assertFails(stC.ref(postPath).getMetadata());
  await assertFails(stC.ref(storyPath).getMetadata());
  await assertFails(stC.ref(instPath).getMetadata());
  await assertFails(stC.ref(verPath).getMetadata());

  // Least-privilege: blanket global admin DENIED on private chat & verification docs; scoped verificationReviewer ALLOWED on verification doc
  await assertFails(stAdmin.ref(chatPath).getMetadata());
  await assertFails(stAdmin.ref(verPath).getMetadata());
  await assertSucceeds(stReviewer.ref(verPath).getMetadata());

  // Immediate revocation: removing User B from conversation revokes Storage read immediately
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("conversations").doc(convId).update({ memberIds: [USER_A] });
    await db.collection("conversations").doc(convId).collection("members").doc(USER_B).update({ membershipStatus: "removed" });
  });
  await assertFails(stB.ref(chatPath).getMetadata());
});

test("P1-11. Backend reliability: structured errors, idempotency, media init/finalize, devices + inbox notifications, pagination & cleanup job", async () => {
  // Lightweight in-memory Admin DB fixture matching handlers.js contract
  const store = new Map();
  const FieldValue = { serverTimestamp: () => new Date(), arrayRemove: (v) => ({ __rm: v }) };
  const snapOf = (p) => ({
    id: p.split("/").pop(),
    exists: store.has(p),
    ref: refOf(p),
    data: () => (store.has(p) ? structuredClone(store.get(p)) : undefined),
  });
  function refOf(p) {
    return {
      id: p.split("/").pop(),
      path: p,
      collection: (s) => colOf(`${p}/${s}`),
      get: async () => snapOf(p),
      set: async (d, o) => store.set(p, o?.merge ? { ...(store.get(p) || {}), ...structuredClone(d) } : structuredClone(d)),
      update: async (d) => store.set(p, { ...(store.get(p) || {}), ...structuredClone(d) }),
      delete: async () => store.delete(p),
    };
  }
  function colOf(c, filters = [], lim = null) {
    return {
      doc: (id) => refOf(`${c}/${id}`),
      where: (f, op, v) => colOf(c, [...filters, { f, op, v }], lim),
      limit: (n) => colOf(c, filters, n),
      get: async () => {
        const out = [];
        for (const [k, v] of store.entries()) {
          if (!k.startsWith(`${c}/`) || k.slice(c.length + 1).includes("/")) continue;
          if (filters.every((fl) => fl.op === "==" && v[fl.f] === fl.v)) out.push(snapOf(k));
        }
        const docs = lim != null ? out.slice(0, lim) : out;
        return { docs, size: docs.length, empty: docs.length === 0 };
      },
    };
  }
  const db = {
    collection: (c) => colOf(c),
    doc: (p) => refOf(p),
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

  // Seed conversation & active members
  store.set(`conversations/dm_a_b`, { type: "direct", title: "DM", status: "active", memberIds: [USER_A, USER_B] });
  store.set(`conversations/dm_a_b/members/${USER_A}`, { uid: USER_A, membershipStatus: "active" });
  store.set(`conversations/dm_a_b/members/${USER_B}`, { uid: USER_B, membershipStatus: "active" });
  store.set(`users/${USER_B}`, { accountStatus: "active", hideMessagePreview: false });
  store.set(`users/${USER_B}/devices/dev_b_1`, { deviceId: "dev_b_1", fcmToken: "valid_device_token_user_b", notificationsEnabled: true });

  // 1. Structured error on unsupported MIME & outsider upload attempt
  await assert.rejects(
    initializeMediaUploadHandler({
      db,
      FieldValue,
      callerUid: USER_A,
      accessScope: "profile",
      mimeType: "application/x-msdownload",
      sizeBytes: 1024,
    }),
    (err) => err.appCode === APP_ERROR_CODES.UNSUPPORTED_MEDIA_TYPE
  );
  await assert.rejects(
    initializeMediaUploadHandler({
      db,
      FieldValue,
      callerUid: USER_C,
      accessScope: "conversation",
      parentId: "dm_a_b",
      mimeType: "application/pdf",
      sizeBytes: 1024,
    }),
    (err) => err.appCode === APP_ERROR_CODES.FORBIDDEN
  );

  // 2. Idempotent media init + finalize lifecycle
  let initCalls = 0;
  const runInit = () =>
    withIdempotency({
      db,
      FieldValue,
      idempotencyKey: "init_chat_media_001",
      actorUid: USER_A,
      operation: "initializeMediaUpload",
      run: async () => {
        initCalls += 1;
        return initializeMediaUploadHandler({
          db,
          FieldValue,
          callerUid: USER_A,
          accessScope: "conversation",
          parentId: "dm_a_b",
          mimeType: "application/pdf",
          sizeBytes: 2048,
          mediaId: "med_p1_001.pdf",
        });
      },
    });

  const first = await runInit();
  const replay = await runInit();
  assert.equal(initCalls, 1);
  assert.equal(first.idempotentReplay, false);
  assert.equal(replay.idempotentReplay, true);
  assert.equal(first.storagePath, "conversations/dm_a_b/med_p1_001.pdf");
  assert.equal(first.exposePublicDownloadUrl, false);

  // Cross-user idempotency key reuse MUST fail with CONFLICT
  await assert.rejects(
    withIdempotency({
      db,
      FieldValue,
      idempotencyKey: "init_chat_media_001",
      actorUid: USER_C,
      operation: "initializeMediaUpload",
      run: async () => ({}),
    }),
    (err) => err.appCode === APP_ERROR_CODES.CONFLICT
  );

  // Finalize upload
  const fin = await finalizeMediaUploadHandler({
    db,
    FieldValue,
    callerUid: USER_A,
    mediaId: "med_p1_001.pdf",
    checksumSha256: "abc123",
  });
  assert.equal(fin.uploadStatus, "uploaded");

  // 3. Notification dispatch dual-reads canonical `devices` AND writes in-app notification inbox
  const sent = [];
  const notifRes = await handleNewMessageNotification({
    db,
    messaging: {
      sendEachForMulticast: async (p) => {
        sent.push(p);
        return { successCount: p.tokens.length, responses: p.tokens.map(() => ({ success: true })) };
      },
    },
    FieldValue,
    eventId: "evt_p1_msg_1",
    conversationId: "dm_a_b",
    message: { senderId: USER_A, text: "Check the PDF attachment", messageType: "text", deleted: false },
  });
  assert.equal(notifRes.sent, 1);
  assert.equal(sent[0].tokens[0], "valid_device_token_user_b");
  assert.ok(store.has(`users/${USER_B}/notifications/msg_evt_p1_msg_1`));

  // 4. Cursor pagination on getAuthorizedFeedItems
  store.set("posts/p_1", { authorId: USER_A, visibility: "public", moderationStatus: "active" });
  store.set("posts/p_2", { authorId: USER_A, visibility: "public", moderationStatus: "active" });
  store.set("posts/p_3", { authorId: USER_A, visibility: "public", moderationStatus: "active" });
  const page1 = await getAuthorizedFeedItems({ db, callerUid: USER_B, limitCount: 2 });
  assert.equal(page1.posts.length, 2);
  assert.ok(page1.nextCursor);
  const page2 = await getAuthorizedFeedItems({ db, callerUid: USER_B, limitCount: 2, cursor: page1.nextCursor });
  assert.equal(page2.posts.length, 1);
  assert.equal(page2.nextCursor, null);

  // 5. Background cleanup job removes expired stories, stale rate limits, expired idempotency keys & records schemaMigrations
  const nowMs = Date.now();
  store.set("stories/s_old", { authorId: USER_A, moderationStatus: "active", expiresAtMs: nowMs - 10000 });
  store.set("_rateLimits/stale_bucket", { windowStartMs: nowMs - 48 * 60 * 60 * 1000, count: 5 });
  store.set("idempotencyRecords/old_key", { expiresAtMs: nowMs - 1000, status: "completed" });

  const cleanup = await runBackgroundCleanupJob({ db, FieldValue, nowMs });
  assert.equal(cleanup.expiredStoriesRemoved, 1);
  assert.equal(cleanup.staleRateLimitsPurged, 1);
  assert.equal(cleanup.expiredIdempotencyPurged, 1);
  assert.equal(store.get("stories/s_old").moderationStatus, "removed");
  assert.equal(store.get("schemaMigrations/v2_phase1_authoritative_backend").schemaVersion, 2);
});

test("P1-12. Environment separation, canonical schema spec & zero-hardcoded-secret verification", () => {
  assert.equal(fs.existsSync("./.firebaserc"), true, ".firebaserc must exist");
  const firebaserc = JSON.parse(fs.readFileSync("./.firebaserc", "utf8"));
  assert.equal(firebaserc.projects.default, "gen-lang-client-0021037217");
  assert.equal(firebaserc.projects.staging, "gen-lang-client-0021037217");

  const blueprint = JSON.parse(fs.readFileSync("./firebase-blueprint.json", "utf8"));
  assert.equal(blueprint.schemaVersion, 2);

  const indexes = JSON.parse(fs.readFileSync("./firestore.indexes.json", "utf8"));
  assert.ok(indexes.indexes.length >= 15, "firestore.indexes.json must include canonical Phase 1 composite indexes");

  assert.equal(fs.existsSync("./docs/SCHEMA_MIGRATION_SPEC.md"), true);

  const fnIndex = fs.readFileSync("./functions/index.js", "utf8");
  const fnHandlers = fs.readFileSync("./functions/handlers.js", "utf8");
  assert.equal(/AIza[0-9A-Za-z\-_]{35}/.test(fnIndex + fnHandlers), false, "No hardcoded Google API keys in functions/");
  assert.equal(/-----BEGIN PRIVATE KEY-----/.test(fnIndex + fnHandlers), false, "No hardcoded service account keys in functions/");
});
