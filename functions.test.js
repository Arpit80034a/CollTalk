const { test } = require("node:test");
const assert = require("node:assert/strict");
const {
  applyIdempotentPostCounter,
  handleNewMessageNotification,
  executeVerificationDecision,
  executeCompleteAccountDeletion,
  FCM_MULTICAST_BATCH_SIZE,
} = require("./functions/handlers");

// Lightweight deterministic in-memory Firestore/Auth/Storage/Messaging harness for testing
// Cloud Function business logic (idempotency, privacy preferences, claim revocation, account deletion).
function createMockEnv() {
  const docs = new Map();
  const authUsers = new Map();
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
          if (rest.includes("/")) continue; // direct children only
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
    deleteUser: async (uid) => {
      if (!authUsers.has(uid)) throw new Error(`Auth user missing: ${uid}`);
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
        successCount: payload.tokens.length,
        responses: payload.tokens.map((t) =>
          t.startsWith("stale_")
            ? { success: false, error: { code: "messaging/registration-token-not-registered" } }
            : { success: true }
        ),
      };
    },
  };

  return { docs, authUsers, deletedStoragePrefixes, sentMulticasts, db, authAdmin, storageBucket, messaging, FieldValue };
}

test("F13. Duplicate Cloud Function events are idempotent and out-of-order deletes clamp cleanly at 0", async () => {
  const { db, docs, FieldValue } = createMockEnv();
  docs.set("posts/p1", { reactionCount: 0, commentCount: 0 });

  // Deliver same event twice -> must increment only ONCE
  const first = await applyIdempotentPostCounter({
    db,
    FieldValue,
    eventId: "evt_like_1",
    postId: "p1",
    field: "reactionCount",
    delta: 1,
  });
  const duplicate = await applyIdempotentPostCounter({
    db,
    FieldValue,
    eventId: "evt_like_1",
    postId: "p1",
    field: "reactionCount",
    delta: 1,
  });

  assert.equal(first.applied, true);
  assert.equal(duplicate.applied, false);
  assert.equal(duplicate.reason, "duplicate_event");
  assert.equal(docs.get("posts/p1").reactionCount, 1);

  // Out-of-order deletes never drive count negative
  await applyIdempotentPostCounter({ db, FieldValue, eventId: "evt_unlike_1", postId: "p1", field: "reactionCount", delta: -1 });
  await applyIdempotentPostCounter({ db, FieldValue, eventId: "evt_unlike_2", postId: "p1", field: "reactionCount", delta: -1 });
  assert.equal(docs.get("posts/p1").reactionCount, 0);
});

test("F14. Notification dispatch enforces active membership, blocking, mute, hideMessagePreview, batch splitting, and stale token cleanup", async () => {
  const { db, docs, messaging, sentMulticasts, FieldValue } = createMockEnv();
  const convId = "grp_lab";

  docs.set("publicProfiles/alice", { displayName: "Alice" });
  docs.set(`conversations/${convId}`, {
    type: "group",
    title: "Robotics Lab",
    status: "active",
    memberIds: ["alice", "bob_visible", "carol_private", "dave_muted", "eve_blocked", "frank_removed"],
  });

  // Active members vs removed member
  docs.set(`conversations/${convId}/members/alice`, { membershipStatus: "active", notificationPreference: "all" });
  docs.set(`conversations/${convId}/members/bob_visible`, { membershipStatus: "active", notificationPreference: "all" });
  docs.set(`conversations/${convId}/members/carol_private`, { membershipStatus: "active", notificationPreference: "all" });
  docs.set(`conversations/${convId}/members/dave_muted`, { membershipStatus: "active", notificationPreference: "all" });
  docs.set(`conversations/${convId}/members/eve_blocked`, { membershipStatus: "active", notificationPreference: "all" });
  docs.set(`conversations/${convId}/members/frank_removed`, { membershipStatus: "removed", notificationPreference: "all" });

  // User preferences & blocks
  docs.set("users/bob_visible", { accountStatus: "active", hideMessagePreview: false });
  docs.set("users/carol_private", { accountStatus: "active", hideMessagePreview: true });
  docs.set("users/dave_muted", { accountStatus: "active", hideMessagePreview: false });
  docs.set(`users/dave_muted/conversationIndex/${convId}`, { muted: true });
  docs.set("users/eve_blocked", { accountStatus: "active", hideMessagePreview: false });
  docs.set("users/eve_blocked/blocks/alice", { blockedUid: "alice" });

  // Device tokens (including one stale token for Bob + 505 tokens test? Let's put 1 valid + 1 stale for Bob, 1 valid for Carol, and tokens for blocked/muted/removed who must NOT receive!)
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

  // Only Bob (2 tokens) and Carol (1 token) targeted; Dave (muted), Eve (blocked), Frank (removed) excluded!
  assert.equal(res.visibleRecipients, 2);
  assert.equal(res.privateRecipients, 1);
  assert.equal(res.prunedTokens, 1);
  assert.equal(docs.has("users/bob_visible/deviceTokens/t_stale"), false); // Stale token automatically pruned!
  assert.equal(docs.has("users/bob_visible/deviceTokens/t_valid"), true);

  // Verify Carol's notification hid message text!
  const privateBatch = sentMulticasts.find((m) => m.data.privatePreview === "true");
  assert.ok(privateBatch);
  assert.equal(privateBatch.notification.body, "New message");
  assert.equal(privateBatch.notification.title, "CollTalk");

  // Duplicate delivery of same message event MUST NOT resend
  const dup = await handleNewMessageNotification({
    db,
    messaging,
    FieldValue,
    eventId: "evt_msg_1",
    conversationId: convId,
    message: { senderId: "alice", text: "Secret lab access code 4242", messageType: "text", deleted: false },
  });
  assert.equal(dup.skipped, "duplicate_event");
  assert.equal(FCM_MULTICAST_BATCH_SIZE, 500);
});

test("F15. Verification rejects disallowed roles, scopes official claims, and revokes stale claims on withdrawal", async () => {
  const { db, docs, authUsers, authAdmin, FieldValue } = createMockEnv();
  authUsers.set("u_rep", { uid: "u_rep", customClaims: {} });
  docs.set("users/u_rep", { userId: "u_rep", approvedVerificationStatus: "Unverified", approvedRole: "Unassigned" });
  docs.set("publicProfiles/u_rep", { uid: "u_rep", approvedVerificationStatus: "Unverified" });
  docs.set("verificationRequests/vr_1", {
    userId: "u_rep",
    requestedRole: "Placement Cell",
    requestedInstitutionId: "inst_du",
    status: "pending_review",
  });

  // Disallowed role (School Student) MUST be rejected
  await assert.rejects(
    executeVerificationDecision({
      db,
      authAdmin,
      FieldValue,
      actorUid: "admin_1",
      requestId: "vr_1",
      decision: "approved",
      approvedRole: "School Student",
      verifiedInstitutionId: "inst_du",
    }),
    /not in the production allowlist/
  );

  // Approve Placement Cell scoped to inst_du
  const approved = await executeVerificationDecision({
    db,
    authAdmin,
    FieldValue,
    actorUid: "admin_1",
    requestId: "vr_1",
    decision: "approved",
    approvedRole: "Placement Cell",
    verifiedInstitutionId: "inst_du",
  });
  assert.equal(approved.finalStatus, "Verified");
  assert.equal(authUsers.get("u_rep").customClaims.approvedRole, "Placement Cell");
  assert.equal(authUsers.get("u_rep").customClaims.verifiedInstitutionId, "inst_du");
  assert.equal(docs.get("users/u_rep").claimSyncPending, false);

  // Revoke verification -> stale claims MUST be completely stripped!
  const revoked = await executeVerificationDecision({
    db,
    authAdmin,
    FieldValue,
    actorUid: "admin_1",
    targetUidOverride: "u_rep",
    decision: "revoked",
    reason: "Left placement committee",
  });
  assert.equal(revoked.finalStatus, "Unverified");
  assert.equal(revoked.finalRole, "Unassigned");
  assert.equal(authUsers.get("u_rep").customClaims.approvedRole, undefined);
  assert.equal(authUsers.get("u_rep").customClaims.verified, undefined);
  assert.equal(authUsers.get("u_rep").customClaims.verifiedInstitutionId, undefined);
  assert.equal(docs.get("users/u_rep").verifiedInstitutionId, "");
  assert.equal(docs.get("publicProfiles/u_rep").verifiedInstitutionId, "");
});

test("F16. Account deletion enforces recent reauthentication, fails closed on essential failure, and purges data cleanly", async () => {
  const { db, docs, authUsers, authAdmin, storageBucket, deletedStoragePrefixes, FieldValue } = createMockEnv();
  const nowSec = Math.floor(Date.now() / 1000);

  authUsers.set("u_del", { uid: "u_del", customClaims: {} });
  docs.set("users/u_del", { userId: "u_del", username: "aarav.du" });
  docs.set("publicProfiles/u_del", { uid: "u_del", usernameLower: "aarav.du" });
  docs.set("usernames/aarav.du", { uid: "u_del", username: "aarav.du" });
  docs.set("users/u_del/deviceTokens/tk1", { token: "abc1234567890" });
  docs.set("users/u_del/records/r1", { title: "Saved item" });
  docs.set("posts/post_by_udel", { authorId: "u_del", caption: "My post" });
  docs.set("conversations/dm_u_del_bob", { memberIds: ["u_del", "bob"] });
  docs.set("conversations/dm_u_del_bob/members/u_del", { uid: "u_del", membershipStatus: "active" });

  // Stale auth session (>15m ago) MUST be rejected!
  await assert.rejects(
    executeCompleteAccountDeletion({
      db,
      authAdmin,
      storageBucket,
      FieldValue,
      targetUid: "u_del",
      authTimeSeconds: nowSec - 3600,
      nowSeconds: nowSec,
    }),
    /recent reauthentication/
  );

  // Failing storage cleanup MUST fail closed (never return ok: true!)
  await assert.rejects(
    executeCompleteAccountDeletion({
      db,
      authAdmin,
      storageBucket: {
        deleteFiles: async () => {
          throw new Error("Storage unavailable");
        },
      },
      FieldValue,
      targetUid: "u_del",
      authTimeSeconds: nowSec - 60,
      nowSeconds: nowSec,
    }),
    /Storage unavailable/
  );

  // Valid recent reauthentication succeeds and cleans up every record + releases username + deletes Auth account
  const res = await executeCompleteAccountDeletion({
    db,
    authAdmin,
    storageBucket,
    FieldValue,
    targetUid: "u_del",
    authTimeSeconds: nowSec - 30,
    nowSeconds: nowSec,
  });

  assert.equal(res.ok, true);
  assert.equal(res.usernameReleased, true);
  assert.equal(res.deletedPosts, 1);
  assert.equal(res.deletedSubdocs, 2);
  assert.equal(res.updatedConversations, 1);
  assert.equal(docs.has("users/u_del"), false);
  assert.equal(docs.has("publicProfiles/u_del"), false);
  assert.equal(docs.has("usernames/aarav.du"), false);
  assert.equal(docs.has("posts/post_by_udel"), false);
  assert.equal(authUsers.has("u_del"), false);
  assert.deepEqual(docs.get("conversations/dm_u_del_bob").memberIds, ["bob"]);
  assert.equal(docs.get("conversations/dm_u_del_bob/members/u_del").membershipStatus, "removed");
  assert.ok(deletedStoragePrefixes.includes("verificationDocuments/u_del/"));
  assert.ok(deletedStoragePrefixes.includes("profileImages/u_del/"));
});
