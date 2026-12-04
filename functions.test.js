const { test } = require("node:test");
const assert = require("node:assert/strict");
const {
  reconcilePostCounter,
  applyIdempotentPostCounter,
  handleNewMessageNotification,
  executeVerificationDecision,
  getAuthorizedFeedItems,
  getAuthorizedStoryItems,
  syncStorageAuthMirrorDoc,
  executeCompleteAccountDeletion,
  checkRateLimit,
  FCM_MULTICAST_BATCH_SIZE,
} = require("./functions/handlers");

function createMockEnv() {
  const docs = new Map();
  const authUsers = new Map();
  const revokedRefreshUsers = [];
  const deletedStoragePrefixes = [];
  const sentMulticasts = [];
  let autoId = 1;

  const FieldValue = {
    serverTimestamp: () => new Date(),
    arrayRemove: (val) => ({ __arrayRemove: val }),
  };

  function makeSnap(path) {
    const data = docs.get(path);
    const id = path.split("/").pop();
    return {
      id,
      exists: data !== undefined,
      ref: makeDocRef(path),
      data: () => (data !== undefined ? structuredClone(data) : undefined),
    };
  }

  function applyUpdate(existing, patch) {
    const next = { ...(existing || {}) };
    for (const [k, v] of Object.entries(patch)) {
      if (v && typeof v === "object" && "__arrayRemove" in v) {
        next[k] = (Array.isArray(next[k]) ? next[k] : []).filter((x) => x !== v.__arrayRemove);
      } else {
        next[k] = v;
      }
    }
    return next;
  }

  function makeDocRef(path) {
    return {
      id: path.split("/").pop(),
      path,
      collection: (sub) => makeColRef(`${path}/${sub}`),
      get: async () => makeSnap(path),
      set: async (data, opts) => {
        if (opts && opts.merge) {
          docs.set(path, applyUpdate(docs.get(path), data));
        } else {
          docs.set(path, structuredClone(data));
        }
      },
      update: async (patch) => {
        if (!docs.has(path)) throw new Error(`Document not found: ${path}`);
        docs.set(path, applyUpdate(docs.get(path), patch));
      },
      delete: async () => {
        docs.delete(path);
      },
    };
  }

  function makeQuery(colPath, filters = [], limitCount = null) {
    const queryObj = {
      where: (field, op, val) => makeQuery(colPath, [...filters, { field, op, val }], limitCount),
      limit: (n) => makeQuery(colPath, filters, n),
      get: async () => {
        const prefix = `${colPath}/`;
        const matches = [];
        for (const [path, data] of docs.entries()) {
          if (!path.startsWith(prefix)) continue;
          const rest = path.slice(prefix.length);
          if (rest.includes("/")) continue;
          let ok = true;
          for (const f of filters) {
            if (f.op === "==" && data[f.field] !== f.val) ok = false;
            if (f.op === "array-contains" && (!Array.isArray(data[f.field]) || !data[f.field].includes(f.val))) ok = false;
          }
          if (ok) matches.push(makeSnap(path));
        }
        const sliced = limitCount != null ? matches.slice(0, limitCount) : matches;
        return {
          docs: sliced,
          size: sliced.length,
          empty: sliced.length === 0,
          forEach: (cb) => sliced.forEach(cb),
        };
      },
    };
    return queryObj;
  }

  function makeColRef(colPath) {
    return {
      ...makeQuery(colPath),
      doc: (id) => makeDocRef(`${colPath}/${id || `auto_${autoId++}`}`),
      add: async (data) => {
        const ref = makeDocRef(`${colPath}/auto_${autoId++}`);
        await ref.set(data);
        return ref;
      },
    };
  }

  const db = {
    collection: (name) => makeColRef(name),
    doc: (path) => makeDocRef(path),
    batch: () => {
      const ops = [];
      return {
        set: (ref, data, opts) => ops.push(() => ref.set(data, opts)),
        update: (ref, data) => ops.push(() => ref.update(data)),
        delete: (ref) => ops.push(() => ref.delete()),
        commit: async () => {
          for (const op of ops) await op();
        },
      };
    },
    runTransaction: async (fn) => {
      const writes = [];
      const tx = {
        get: (ref) => ref.get(),
        set: (ref, data, opts) => writes.push(() => ref.set(data, opts)),
        update: (ref, data) => writes.push(() => ref.update(data)),
        delete: (ref) => writes.push(() => ref.delete()),
      };
      const result = await fn(tx);
      for (const w of writes) await w();
      return result;
    },
  };

  const authAdmin = {
    getUser: async (uid) => {
      if (!authUsers.has(uid)) throw new Error(`Auth user not found: ${uid}`);
      return structuredClone(authUsers.get(uid));
    },
    setCustomUserClaims: async (uid, claims) => {
      const existing = authUsers.get(uid) || { uid, customClaims: {} };
      authUsers.set(uid, { ...existing, customClaims: structuredClone(claims) });
    },
    revokeRefreshTokens: async (uid) => {
      revokedRefreshUsers.push(uid);
    },
    deleteUser: async (uid) => {
      if (!authUsers.has(uid)) {
        const err = new Error(`There is no user record corresponding to ${uid}`);
        err.code = "auth/user-not-found";
        throw err;
      }
      authUsers.delete(uid);
    },
  };

  const storageBucket = {
    deleteFiles: async ({ prefix }) => {
      deletedStoragePrefixes.push(prefix);
    },
  };

  const messaging = {
    sendEachForMulticast: async (payload) => {
      sentMulticasts.push(payload);
      return {
        successCount: payload.tokens.filter((t) => !t.startsWith("stale_")).length,
        responses: payload.tokens.map((t) =>
          t.startsWith("stale_")
            ? { success: false, error: { code: "messaging/registration-token-not-registered" } }
            : { success: true }
        ),
      };
    },
  };

  return {
    docs,
    authUsers,
    revokedRefreshUsers,
    deletedStoragePrefixes,
    sentMulticasts,
    db,
    authAdmin,
    storageBucket,
    messaging,
    FieldValue,
  };
}

test("F13 & R9. Out-of-order reaction events converge accurately via authoritative reconciliation + duplicate replay protection", async () => {
  const { db, docs, FieldValue } = createMockEnv();
  docs.set("posts/p1", { reactionCount: 0, commentCount: 0 });

  // Simulate two reactions added, one deleted, then triggers arriving completely out of order!
  docs.set("posts/p1/reactions/u1", { uid: "u1", type: "like" });
  docs.set("posts/p1/reactions/u2", { uid: "u2", type: "like" });
  docs.delete("posts/p1/reactions/u1"); // Authoritative subcollection has EXACTLY 1 reaction (u2)

  // Delete trigger arrives BEFORE create triggers!
  await reconcilePostCounter({ db, FieldValue, eventId: "evt_r_del_u1", postId: "p1", field: "reactionCount" });
  assert.equal(docs.get("posts/p1").reactionCount, 1);

  // Delayed create trigger arrives later -> reconciles to authoritative 1 (never drifts to 2!)
  await reconcilePostCounter({ db, FieldValue, eventId: "evt_r_add_u1", postId: "p1", field: "reactionCount" });
  assert.equal(docs.get("posts/p1").reactionCount, 1);

  // Duplicate event replay is skipped cleanly
  const dup = await applyIdempotentPostCounter({
    db,
    FieldValue,
    eventId: "evt_r_add_u1",
    postId: "p1",
    field: "reactionCount",
    delta: 1,
  });
  assert.equal(dup.applied, false);
  assert.equal(dup.reason, "duplicate_event");
});

test("R10. Out-of-order comment events converge accurately to true commentCount", async () => {
  const { db, docs, FieldValue } = createMockEnv();
  docs.set("posts/p2", { reactionCount: 0, commentCount: 5 }); // Drifted stale count = 5

  // Real subcollection has 2 comments (c1 and c3; c2 was already deleted)
  docs.set("posts/p2/comments/c1", { authorId: "u1", text: "Great work" });
  docs.set("posts/p2/comments/c3", { authorId: "u3", text: "Interesting" });

  // Delete event for c2 arrives out of order -> converges directly to authoritative 2!
  const res = await reconcilePostCounter({ db, FieldValue, eventId: "evt_c_del_c2", postId: "p2", field: "commentCount" });
  assert.equal(res.applied, true);
  assert.equal(res.next, 2);
  assert.equal(docs.get("posts/p2").commentCount, 2);
});

test("F14 & R8. Notification dispatch enforces membership, blocking, mute, preview privacy, token pruning, duplicates & concurrent lease lock", async () => {
  const { db, docs, messaging, sentMulticasts, FieldValue } = createMockEnv();
  const convId = "grp_lab";

  docs.set("publicProfiles/alice", { displayName: "Alice" });
  docs.set(`conversations/${convId}`, {
    type: "group",
    title: "Robotics Lab",
    status: "active",
    memberIds: ["alice", "bob_visible", "carol_private", "dave_muted", "eve_blocked", "frank_removed"],
  });

  docs.set(`conversations/${convId}/members/alice`, { membershipStatus: "active", notificationPreference: "all" });
  docs.set(`conversations/${convId}/members/bob_visible`, { membershipStatus: "active", notificationPreference: "all" });
  docs.set(`conversations/${convId}/members/carol_private`, { membershipStatus: "active", notificationPreference: "all" });
  docs.set(`conversations/${convId}/members/dave_muted`, { membershipStatus: "active", notificationPreference: "all" });
  docs.set(`conversations/${convId}/members/eve_blocked`, { membershipStatus: "active", notificationPreference: "all" });
  docs.set(`conversations/${convId}/members/frank_removed`, { membershipStatus: "removed", notificationPreference: "all" });

  docs.set("users/bob_visible", { accountStatus: "active", hideMessagePreview: false });
  docs.set("users/carol_private", { accountStatus: "active", hideMessagePreview: true });
  docs.set("users/dave_muted", { accountStatus: "active", hideMessagePreview: false });
  docs.set(`users/dave_muted/conversationIndex/${convId}`, { muted: true });
  docs.set("users/eve_blocked", { accountStatus: "active", hideMessagePreview: false });
  docs.set("users/eve_blocked/blocks/alice", { blockedUid: "alice" });

  docs.set("users/bob_visible/deviceTokens/t_valid", { token: "valid_bob_token_123456" });
  docs.set("users/bob_visible/deviceTokens/t_stale", { token: "stale_bob_token_999999" });
  docs.set("users/carol_private/deviceTokens/t_carol", { token: "valid_carol_token_1234" });
  docs.set("users/dave_muted/deviceTokens/t_dave", { token: "valid_dave_token_12345" });
  docs.set("users/eve_blocked/deviceTokens/t_eve", { token: "valid_eve_token_123456" });
  docs.set("users/frank_removed/deviceTokens/t_frank", { token: "valid_frank_token_1234" });

  const res = await handleNewMessageNotification({
    db,
    messaging,
    FieldValue,
    eventId: "evt_msg_1",
    conversationId: convId,
    message: { senderId: "alice", text: "Secret lab access code 4242", messageType: "text", deleted: false },
  });

  assert.equal(res.status, "completed");
  assert.equal(res.visibleRecipients, 2);
  assert.equal(res.privateRecipients, 1);
  assert.equal(res.prunedTokens, 1);
  assert.equal(docs.has("users/bob_visible/deviceTokens/t_stale"), false);

  const privateBatch = sentMulticasts.find((m) => m.data.privatePreview === "true");
  assert.ok(privateBatch);
  assert.equal(privateBatch.notification.body, "New message");

  // R8a: Duplicate event after completion MUST be skipped
  const dup = await handleNewMessageNotification({
    db,
    messaging,
    FieldValue,
    eventId: "evt_msg_1",
    conversationId: convId,
    message: { senderId: "alice", text: "Secret lab access code 4242", messageType: "text", deleted: false },
  });
  assert.equal(dup.skipped, "duplicate_completed");

  // R8b: Concurrent execution while another worker holds active lease MUST be skipped
  const nowMs = Date.now();
  docs.set("_systemEvents/msg_notify_evt_concurrent", {
    status: "processing",
    leaseExpiresAtMs: nowMs + 30000,
  });
  const concurrent = await handleNewMessageNotification({
    db,
    messaging,
    FieldValue,
    eventId: "evt_concurrent",
    conversationId: convId,
    message: { senderId: "alice", text: "Hello", messageType: "text", deleted: false },
    nowMs,
  });
  assert.equal(concurrent.skipped, "in_flight_concurrent");
  assert.equal(FCM_MULTICAST_BATCH_SIZE, 500);
});

test("R7. Notification transient FCM failure marks event retryable_failed (NOT completed) and succeeds cleanly on retry", async () => {
  const { db, docs, FieldValue } = createMockEnv();
  const convId = "dm_a_b";
  docs.set("publicProfiles/alice", { displayName: "Alice" });
  docs.set(`conversations/${convId}`, { type: "direct", title: "DM", status: "active", memberIds: ["alice", "bob"] });
  docs.set(`conversations/${convId}/members/alice`, { membershipStatus: "active" });
  docs.set(`conversations/${convId}/members/bob`, { membershipStatus: "active" });
  docs.set("users/bob", { accountStatus: "active", hideMessagePreview: false });
  docs.set("users/bob/deviceTokens/tk1", { token: "valid_bob_token_123456" });

  let attempts = 0;
  const flakyMessaging = {
    sendEachForMulticast: async () => {
      attempts += 1;
      if (attempts === 1) {
        throw new Error("FCM 503 Service Unavailable");
      }
      return { successCount: 1, responses: [{ success: true }] };
    },
  };

  // Attempt 1: FCM fails -> MUST throw AND mark retryable_failed (NEVER completed!)
  await assert.rejects(
    handleNewMessageNotification({
      db,
      messaging: flakyMessaging,
      FieldValue,
      eventId: "evt_retry_1",
      conversationId: convId,
      message: { senderId: "alice", text: "Are you online?", messageType: "text", deleted: false },
    }),
    /FCM 503/
  );
  assert.equal(docs.get("_systemEvents/msg_notify_evt_retry_1").status, "retryable_failed");

  // Attempt 2 (retry): transitions retryable_failed -> processing -> completed!
  const retryRes = await handleNewMessageNotification({
    db,
    messaging: flakyMessaging,
    FieldValue,
    eventId: "evt_retry_1",
    conversationId: convId,
    message: { senderId: "alice", text: "Are you online?", messageType: "text", deleted: false },
  });
  assert.equal(retryRes.status, "completed");
  assert.equal(retryRes.sent, 1);
  assert.equal(docs.get("_systemEvents/msg_notify_evt_retry_1").status, "completed");
});

test("F15. Verification enforces role allowlist, mirrors status to (default) DB, strips stale claims, and revokes refresh tokens", async () => {
  const main = createMockEnv();
  const mirror = createMockEnv();

  main.authUsers.set("u_rep", { uid: "u_rep", customClaims: {} });
  main.docs.set("users/u_rep", { userId: "u_rep", approvedVerificationStatus: "Unverified", approvedRole: "Unassigned" });
  main.docs.set("publicProfiles/u_rep", { uid: "u_rep", approvedVerificationStatus: "Unverified" });
  main.docs.set("verificationRequests/vr_1", {
    userId: "u_rep",
    requestedRole: "Placement Cell",
    requestedInstitutionId: "inst_du",
    status: "pending_review",
  });

  await assert.rejects(
    executeVerificationDecision({
      db: main.db,
      mirrorDb: mirror.db,
      authAdmin: main.authAdmin,
      FieldValue: main.FieldValue,
      actorUid: "admin_1",
      requestId: "vr_1",
      decision: "approved",
      approvedRole: "School Student",
      verifiedInstitutionId: "inst_du",
    }),
    /not in the production allowlist/
  );

  const approved = await executeVerificationDecision({
    db: main.db,
    mirrorDb: mirror.db,
    authAdmin: main.authAdmin,
    FieldValue: main.FieldValue,
    actorUid: "admin_1",
    requestId: "vr_1",
    decision: "approved",
    approvedRole: "Placement Cell",
    verifiedInstitutionId: "inst_du",
  });
  assert.equal(approved.finalStatus, "Verified");
  assert.equal(mirror.docs.get("users/u_rep").verifiedInstitutionId, "inst_du");

  // Revoke -> clears Firestore, mirror DB, custom claims, AND revokes refresh tokens!
  const revoked = await executeVerificationDecision({
    db: main.db,
    mirrorDb: mirror.db,
    authAdmin: main.authAdmin,
    FieldValue: main.FieldValue,
    actorUid: "admin_1",
    targetUidOverride: "u_rep",
    decision: "revoked",
    reason: "Term ended",
  });
  assert.equal(revoked.finalStatus, "Unverified");
  assert.equal(main.authUsers.get("u_rep").customClaims.verified, undefined);
  assert.equal(mirror.docs.get("users/u_rep").verifiedInstitutionId, "");
  assert.ok(main.revokedRefreshUsers.includes("u_rep"));
});

test("F16, R11 & R12. Account deletion enforces reauth, fails closed on partial failure, and recovers idempotently on retry", async () => {
  const { db, docs, authUsers, authAdmin, storageBucket, deletedStoragePrefixes, FieldValue } = createMockEnv();
  const mirror = createMockEnv();
  const nowSec = Math.floor(Date.now() / 1000);

  authUsers.set("u_del", { uid: "u_del", customClaims: {} });
  docs.set("users/u_del", { userId: "u_del", username: "aarav.du" });
  docs.set("publicProfiles/u_del", { uid: "u_del", usernameLower: "aarav.du" });
  docs.set("usernames/aarav.du", { uid: "u_del", username: "aarav.du" });
  docs.set("usernameOwners/u_del", { uid: "u_del", usernameLower: "aarav.du" });
  docs.set("users/u_del/deviceTokens/tk1", { token: "abc1234567890" });
  docs.set("users/u_del/records/r1", { title: "Saved item" });
  docs.set("posts/post_by_udel", { authorId: "u_del", caption: "My post" });
  docs.set("conversations/dm_u_del_bob", { memberIds: ["u_del", "bob"] });
  docs.set("conversations/dm_u_del_bob/members/u_del", { uid: "u_del", membershipStatus: "active" });

  // Stale auth session (>15m) rejected
  await assert.rejects(
    executeCompleteAccountDeletion({
      db,
      mirrorDb: mirror.db,
      authAdmin,
      storageBucket,
      FieldValue,
      targetUid: "u_del",
      authTimeSeconds: nowSec - 3600,
      nowSeconds: nowSec,
    }),
    /recent reauthentication/
  );

  // R11: Partial failure mid-deletion (Auth delete throws AFTER profiles & username already deleted)
  let authAttempts = 0;
  const flakyAuthAdmin = {
    ...authAdmin,
    deleteUser: async (uid) => {
      authAttempts += 1;
      if (authAttempts === 1) throw new Error("Transient Identity Toolkit timeout");
      return authAdmin.deleteUser(uid);
    },
  };

  await assert.rejects(
    executeCompleteAccountDeletion({
      db,
      mirrorDb: mirror.db,
      authAdmin: flakyAuthAdmin,
      storageBucket,
      FieldValue,
      targetUid: "u_del",
      authTimeSeconds: nowSec - 30,
      nowSeconds: nowSec,
    }),
    /Transient Identity Toolkit timeout/
  );
  // Checkpointed failure recorded; fail-closed verified
  assert.equal(docs.get("_deletionJobs/u_del").status, "failed");
  assert.equal(docs.get("_deletionJobs/u_del").failedStep, "auth_deletion");

  // R12: Retry after partial failure completes cleanly and idempotently!
  const retryRes = await executeCompleteAccountDeletion({
    db,
    mirrorDb: mirror.db,
    authAdmin: flakyAuthAdmin,
    storageBucket,
    FieldValue,
    targetUid: "u_del",
    authTimeSeconds: nowSec - 20,
    nowSeconds: nowSec,
  });
  assert.equal(retryRes.ok, true);
  assert.equal(docs.get("_deletionJobs/u_del").status, "completed");
  assert.equal(docs.has("users/u_del"), false);
  assert.equal(docs.has("publicProfiles/u_del"), false);
  assert.equal(docs.has("usernames/aarav.du"), false);
  assert.equal(docs.has("usernameOwners/u_del"), false);
  assert.equal(authUsers.has("u_del"), false);
  assert.deepEqual(docs.get("conversations/dm_u_del_bob").memberIds, ["bob"]);
  assert.equal(docs.get("conversations/dm_u_del_bob/members/u_del").membershipStatus, "removed");
  assert.ok(deletedStoragePrefixes.includes("verificationDocuments/u_del/"));
  assert.ok(deletedStoragePrefixes.includes("profileImages/u_del/"));

  // Second retry when Auth user is already gone (auth/user-not-found) also stays idempotent!
  const idempotentRetry = await executeCompleteAccountDeletion({
    db,
    mirrorDb: mirror.db,
    authAdmin,
    storageBucket,
    FieldValue,
    targetUid: "u_del",
    authTimeSeconds: nowSec - 10,
    nowSeconds: nowSec,
  });
  assert.equal(idempotentRetry.ok, true);
});

test("R1-Backend, R2-Backend & Mirror Sync. Trusted feed/story endpoints exclude blocked/revoked/expired items and Storage mirror propagates revocations", async () => {
  const { db, docs, FieldValue } = createMockEnv();
  const mirror = createMockEnv();
  const nowMs = Date.now();

  docs.set("users/bob", { accountStatus: "active", approvedVerificationStatus: "Unverified", verifiedInstitutionId: "" });
  docs.set("users/alice/blocks/bob", { blockedUid: "bob" }); // Alice blocked Bob

  docs.set("posts/p_blocked", { authorId: "alice", visibility: "public", moderationStatus: "active" });
  docs.set("posts/p_inst_secret", { authorId: "carol", visibility: "institution", institutionId: "inst_du", moderationStatus: "active" });
  docs.set("posts/p_allowed", { authorId: "carol", visibility: "public", moderationStatus: "active" });

  docs.set("stories/s_blocked", { authorId: "alice", visibility: "public", moderationStatus: "active", expiresAtMs: nowMs + 3600000 });
  docs.set("stories/s_expired", { authorId: "carol", visibility: "public", moderationStatus: "active", expiresAtMs: nowMs - 1000 });
  docs.set("stories/s_allowed", { authorId: "carol", visibility: "public", moderationStatus: "active", expiresAtMs: nowMs + 3600000 });

  const feed = await getAuthorizedFeedItems({ db, callerUid: "bob" });
  assert.deepEqual(feed.posts.map((p) => p.id), ["p_allowed"]);

  const stories = await getAuthorizedStoryItems({ db, callerUid: "bob", nowMs });
  assert.deepEqual(stories.stories.map((s) => s.id), ["s_allowed"]);

  // Mirror upsert & delete
  await syncStorageAuthMirrorDoc({ mirrorDb: mirror.db, path: "conversations/c1/members/bob", data: { membershipStatus: "active" } });
  assert.equal(mirror.docs.get("conversations/c1/members/bob").membershipStatus, "active");
  await syncStorageAuthMirrorDoc({ mirrorDb: mirror.db, path: "conversations/c1/members/bob", data: null });
  assert.equal(mirror.docs.has("conversations/c1/members/bob"), false);

  // Rate limiter enforces cap cleanly
  const r1 = await checkRateLimit({ db, FieldValue, bucketKey: "test:bob", maxRequests: 1, windowMs: 60000, nowMs });
  const r2 = await checkRateLimit({ db, FieldValue, bucketKey: "test:bob", maxRequests: 1, windowMs: 60000, nowMs: nowMs + 1000 });
  assert.equal(r1.allowed, true);
  assert.equal(r2.allowed, false);
});
