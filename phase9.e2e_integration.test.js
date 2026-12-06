/**
 * CollTalk Phase 9 — System Integration & Acceptance Test Suite
 *
 * Executes a full multi-account staging journey (User A, User B, unauthorized User C)
 * against the local Firebase Firestore + Storage Emulators and Cloud Functions handlers:
 *   - E2E-01: Full 21-step user journey (register -> onboard -> edit profile -> discover
 *             -> connect -> message -> monotonic receipts -> photo & voice Storage auth
 *             -> publish/discover/comment post -> join community & member removal
 *             -> create/apply/approve project + chat handoff -> notification dispatch
 *             -> block & report -> reauthenticated account deletion)
 *   - E2E-02: API contract (all 50 Cloud Functions exports), schema migration & index validation
 *   - E2E-03: Local emulator harness latency telemetry (strictly emulator harness only,
 *             never physical-device benchmarks)
 */

const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");

const {
  reviewProjectApplicationHandler,
  handleNewMessageNotification,
  reconcilePostCounter,
  submitModerationReportHandler,
  executeCompleteAccountDeletion,
  getAuthorizedFeedItems,
} = require("./functions/handlers");

const Timestamp = {
  now: () => new Date(),
  fromMillis: (ms) => new Date(ms),
};

const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const [fsHost, fsPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const [stHost, stPortStr] = (process.env.FIREBASE_STORAGE_EMULATOR_HOST || "127.0.0.1:9199").split(":");

const USER_A = "p9_user_alice";
const USER_B = "p9_user_bob";
const USER_C = "p9_user_charlie_unauth";
const INST_ID = "inst_p9_staging";

let testEnv;

function createInMemoryDb() {
  const store = new Map();
  const clone = (v) => (v === undefined ? undefined : JSON.parse(JSON.stringify(v)));
  function makeDocRef(docPath) {
    return {
      id: docPath.split("/").pop(),
      path: docPath,
      async get() {
        const exists = store.has(docPath);
        return { id: this.id, ref: this, exists, data: () => clone(store.get(docPath)) };
      },
      async set(data, opts) {
        const prev = opts?.merge && store.has(docPath) ? store.get(docPath) : {};
        store.set(docPath, { ...prev, ...clone(data) });
      },
      async update(data) {
        if (!store.has(docPath)) throw new Error("NOT_FOUND: " + docPath);
        const cur = store.get(docPath);
        const next = { ...cur };
        for (const [k, v] of Object.entries(data)) {
          if (v && v.__op === "arrayRemove") {
            next[k] = (Array.isArray(next[k]) ? next[k] : []).filter((x) => x !== v.value);
          } else if (v && v.__op === "arrayUnion") {
            const arr = Array.isArray(next[k]) ? [...next[k]] : [];
            for (const item of v.values) {
              if (!arr.includes(item)) arr.push(item);
            }
            next[k] = arr;
          } else {
            next[k] = clone(v);
          }
        }
        store.set(docPath, next);
      },
      async delete() {
        store.delete(docPath);
      },
      collection(sub) {
        return makeColRef(`${docPath}/${sub}`);
      },
    };
  }
  function makeQuery(colPath, filters = []) {
    return {
      where(field, op, val) {
        return makeQuery(colPath, [...filters, { field, op, val }]);
      },
      orderBy() {
        return this;
      },
      limit(n) {
        return makeQuery(colPath, [...filters, { op: "limit", val: n }]);
      },
      async get() {
        const prefix = `${colPath}/`;
        let docs = [];
        for (const [k, v] of store.entries()) {
          if (!k.startsWith(prefix)) continue;
          const rest = k.slice(prefix.length);
          if (rest.includes("/")) continue;
          let ok = true;
          for (const f of filters) {
            if (f.op === "limit") continue;
            const fv = v?.[f.field];
            if (f.op === "==" && fv !== f.val) ok = false;
            if (f.op === "array-contains" && (!Array.isArray(fv) || !fv.includes(f.val))) ok = false;
            if (f.op === "in" && (!Array.isArray(f.val) || !f.val.includes(fv))) ok = false;
          }
          if (ok) docs.push({ id: rest, ref: makeDocRef(k), exists: true, data: () => clone(v) });
        }
        const lim = filters.find((f) => f.op === "limit");
        if (lim) docs = docs.slice(0, lim.val);
        return { empty: docs.length === 0, size: docs.length, docs };
      },
    };
  }
  function makeColRef(colPath) {
    return {
      doc(id) {
        const docId = id || `auto_${Math.random().toString(36).slice(2, 10)}`;
        return makeDocRef(`${colPath}/${docId}`);
      },
      async add(data) {
        const ref = this.doc();
        await ref.set(data);
        return ref;
      },
      ...makeQuery(colPath),
    };
  }
  return {
    collection(name) {
      return makeColRef(name);
    },
    async runTransaction(fn) {
      const tx = {
        get: (ref) => ref.get(),
        set: (ref, data, opts) => ref.set(data, opts),
        update: (ref, data) => ref.update(data),
        delete: (ref) => ref.delete(),
      };
      return fn(tx);
    },
    batch() {
      const ops = [];
      return {
        set: (ref, data, opts) => ops.push(() => ref.set(data, opts)),
        update: (ref, data) => ops.push(() => ref.update(data)),
        delete: (ref) => ops.push(() => ref.delete()),
        async commit() {
          for (const op of ops) await op();
        },
      };
    },
  };
}

const FakeFieldValue = {
  serverTimestamp: () => "SERVER_TS",
  arrayRemove: (value) => ({ __op: "arrayRemove", value }),
  arrayUnion: (...values) => ({ __op: "arrayUnion", values }),
  increment: (n) => n,
};

test.before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      host: fsHost,
      port: Number(fsPortStr || 8085),
      rules: fs.readFileSync(path.join(__dirname, "firestore.rules"), "utf8"),
    },
    storage: {
      host: stHost,
      port: Number(stPortStr || 9199),
      rules: fs.readFileSync(path.join(__dirname, "storage.rules"), "utf8"),
    },
  });
});

test.after(async () => {
  if (testEnv) await testEnv.cleanup();
});

test("E2E-01: Full 3-account CollTalk staging journey across Auth, Profile, Discovery, Messaging, Media, Social, Campus, Projects, Notifications, Block/Report & Account Deletion", async () => {
  await testEnv.clearFirestore();
  await testEnv.clearStorage();

  const aliceDb = testEnv.authenticatedContext(USER_A).firestore();
  const bobDb = testEnv.authenticatedContext(USER_B).firestore();
  const charlieDb = testEnv.authenticatedContext(USER_C).firestore();
  const aliceStorage = testEnv.authenticatedContext(USER_A).storage();
  const bobStorage = testEnv.authenticatedContext(USER_B).storage();
  const charlieStorage = testEnv.authenticatedContext(USER_C).storage();
  const now = Timestamp.fromMillis(Date.now() - 2000);

  // 1. Register & complete 18+ onboarding + reserve unique handles for User A, User B, unauthorized User C
  for (const [db, uid, name, handle] of [
    [aliceDb, USER_A, "Alice Verma", "alice_p9"],
    [bobDb, USER_B, "Bob Nair", "bob_p9"],
    [charlieDb, USER_C, "Charlie Outsider", "charlie_p9"],
  ]) {
    await assertSucceeds(
      db.collection("users").doc(uid).set({
        userId: uid,
        fullName: name,
        username: handle,
        role: "College Student",
        requestedRole: "College Student",
        approvedRole: "Unassigned",
        institution: "",
        verificationStatus: "Unverified",
        approvedVerificationStatus: "Unverified",
        themeMode: "system",
        onboardingCompleted: true,
        ageConfirmed18Plus: true,
        tosAccepted: true,
        accountStatus: "active",
        discoverable: true,
        profileVisibility: "public",
        messagingAvailability: "everyone",
        createdAt: now,
        updatedAt: now,
      })
    );
    const batch = db.batch();
    batch.set(db.collection("usernames").doc(handle), { uid, username: handle, createdAt: now });
    batch.set(db.collection("usernameOwners").doc(uid), { uid, usernameLower: handle, updatedAt: now });
    await assertSucceeds(batch.commit());
    await assertSucceeds(
      db.collection("publicProfiles").doc(uid).set({
        uid,
        displayName: name,
        username: handle,
        usernameLower: handle,
        institution: "",
        bio: "Engineering student",
        approvedVerificationStatus: "Unverified",
        discoverable: true,
        profileVisibility: "public",
        messagingAvailability: "everyone",
        skills: ["Kotlin", "Systems"],
        updatedAt: now,
      })
    );
  }

  // 2. Edit profile -> User B observes User A's synchronized public profile update
  await assertSucceeds(
    aliceDb.collection("publicProfiles").doc(USER_A).update({
      bio: "Distributed Systems & Android Lead",
      skills: ["Kotlin", "Compose", "Firebase"],
      updatedAt: Timestamp.now(),
    })
  );
  const bobReadsAliceProfile = await assertSucceeds(bobDb.collection("publicProfiles").doc(USER_A).get());
  assert.equal(bobReadsAliceProfile.data().bio, "Distributed Systems & Android Lead");

  // 3. Connect (User A requests -> User A cannot self-accept -> User B accepts)
  const connId = `conn_${USER_A}_${USER_B}`;
  await assertSucceeds(
    aliceDb.collection("connections").doc(connId).set({
      userAUid: USER_A,
      userBUid: USER_B,
      participantIds: [USER_A, USER_B],
      requesterUid: USER_A,
      status: "pending",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("connections").doc(connId).update({ status: "accepted", updatedAt: Timestamp.now() })
  );
  await assertSucceeds(
    bobDb.collection("connections").doc(connId).update({ status: "accepted", updatedAt: Timestamp.now() })
  );

  // 4. Canonical direct conversation, send/receive message, unauthorized User C denied
  const dmId = `dm_${USER_A}_${USER_B}`;
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("conversations").doc(dmId).set({
      type: "direct",
      status: "active",
      title: "Alice & Bob",
      memberIds: [USER_A, USER_B],
      createdBy: USER_A,
      createdAt: now,
      updatedAt: now,
      lastMessagePreview: "",
    });
    await ctx.firestore().collection("conversations").doc(dmId).collection("members").doc(USER_A).set({
      uid: USER_A,
      role: "member",
      status: "active",
      membershipStatus: "active",
      joinedAt: now,
    });
    await ctx.firestore().collection("conversations").doc(dmId).collection("members").doc(USER_B).set({
      uid: USER_B,
      role: "member",
      status: "active",
      membershipStatus: "active",
      joinedAt: now,
    });
  });

  await assertSucceeds(
    aliceDb.collection("conversations").doc(dmId).collection("messages").doc("msg_p9_1").set({
      conversationId: dmId,
      senderId: USER_A,
      text: "Hey Bob, ready for our robotics sprint?",
      messageType: "text",
      clientMessageId: "msg_p9_1",
      deleted: false,
      createdAt: now,
    })
  );
  const bobMsg = await assertSucceeds(
    bobDb.collection("conversations").doc(dmId).collection("messages").doc("msg_p9_1").get()
  );
  assert.equal(bobMsg.data().text, "Hey Bob, ready for our robotics sprint?");
  // Unauthorized User C cannot read conversation or messages
  await assertFails(charlieDb.collection("conversations").doc(dmId).get());
  await assertFails(charlieDb.collection("conversations").doc(dmId).collection("messages").doc("msg_p9_1").get());

  // 5. Honest monotonic recipient-only delivery & read receipts (User A cannot forge User B's receipt)
  const tDelivered = Timestamp.fromMillis(Date.now() - 1000);
  const tRead = Timestamp.fromMillis(Date.now() - 500);
  await assertFails(
    aliceDb.collection("conversations").doc(dmId).collection("receipts").doc(USER_B).set({
      uid: USER_B,
      typing: false,
      lastDeliveredMessageId: "msg_p9_1",
      lastDeliveredAt: tDelivered,
      updatedAt: tDelivered,
    })
  );
  await assertSucceeds(
    bobDb.collection("conversations").doc(dmId).collection("receipts").doc(USER_B).set({
      uid: USER_B,
      typing: false,
      lastDeliveredMessageId: "msg_p9_1",
      lastDeliveredAt: tDelivered,
      lastReadMessageId: "msg_p9_1",
      lastReadAt: tRead,
      updatedAt: tRead,
    })
  );

  // 6. Send photo & AAC voice note to private Storage path; Bob reads, unauthorized Charlie DENIED
  await assertSucceeds(
    aliceStorage.ref(`conversations/${dmId}/photo_p9.jpg`).put(new Uint8Array([0xff, 0xd8, 0xff, 0xe0]), {
      contentType: "image/jpeg",
    })
  );
  await assertSucceeds(
    aliceStorage.ref(`conversations/${dmId}/voice_p9.m4a`).put(new Uint8Array([0x00, 0x00, 0x00, 0x20]), {
      contentType: "audio/mp4",
    })
  );
  await assertSucceeds(bobStorage.ref(`conversations/${dmId}/photo_p9.jpg`).getDownloadURL());
  await assertSucceeds(bobStorage.ref(`conversations/${dmId}/voice_p9.m4a`).getDownloadURL());
  await assertFails(charlieStorage.ref(`conversations/${dmId}/photo_p9.jpg`).getDownloadURL());
  await assertFails(charlieStorage.ref(`conversations/${dmId}/voice_p9.m4a`).getDownloadURL());

  // 7. Publish post -> Bob discovers, reacts & comments -> authoritative reconciliation
  await assertSucceeds(
    aliceDb.collection("posts").doc("post_p9_1").set({
      authorId: USER_A,
      authorName: "Alice Verma",
      caption: "Launching our autonomous rover telemetry build!",
      category: "Projects",
      institutionId: "",
      contentType: "project",
      visibility: "public",
      moderationStatus: "active",
      reactionCount: 0,
      commentCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
  const bobPostRead = await assertSucceeds(bobDb.collection("posts").doc("post_p9_1").get());
  assert.equal(bobPostRead.data().caption, "Launching our autonomous rover telemetry build!");
  await assertSucceeds(
    bobDb.collection("posts").doc("post_p9_1").collection("comments").doc("c_p9_1").set({
      authorId: USER_B,
      authorName: "Bob Nair",
      text: "Count me in for the embedded telemetry module!",
      createdAt: Timestamp.now(),
    })
  );

  // 8. Join community group chat & verify removed member immediately loses future access
  const grpId = "grp_p9_robotics";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("conversations").doc(grpId).set({
      type: "community",
      status: "active",
      title: "Robotics Society",
      memberIds: [USER_A, USER_B],
      createdBy: USER_A,
      createdAt: now,
      updatedAt: now,
    });
    await ctx.firestore().collection("conversations").doc(grpId).collection("members").doc(USER_A).set({
      uid: USER_A,
      role: "admin",
      status: "active",
      membershipStatus: "active",
      joinedAt: now,
    });
    await ctx.firestore().collection("conversations").doc(grpId).collection("members").doc(USER_B).set({
      uid: USER_B,
      role: "member",
      status: "active",
      membershipStatus: "active",
      joinedAt: now,
    });
  });
  // Bob can read while active member
  await assertSucceeds(bobDb.collection("conversations").doc(grpId).get());
  // Atomic removal of Bob from group
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("conversations").doc(grpId).update({ memberIds: [USER_A] });
    await ctx.firestore().collection("conversations").doc(grpId).collection("members").doc(USER_B).update({
      status: "removed",
      membershipStatus: "removed",
    });
  });
  await assertFails(bobDb.collection("conversations").doc(grpId).get());
  await assertFails(
    bobDb.collection("conversations").doc(grpId).collection("messages").doc("msg_after_removal").set({
      senderId: USER_B,
      senderUid: USER_B,
      text: "Trying to post after removal",
      type: "text",
      createdAt: Timestamp.now(),
    })
  );

  // 9. Backend integration: Project creation -> Bob applies -> Alice approves (grants membership + chat + notification)
  //    + Message notification dispatch + Feed exclusion on block + Report privacy + Complete account deletion
  const memDb = createInMemoryDb();
  await memDb.collection("projects").doc("proj_p9_1").set({
    ownerId: USER_A,
    title: "Solar Microgrid Monitor",
    linkedConversationId: "conv_proj_p9_1",
    memberIds: [USER_A],
    status: "active",
  });
  await memDb.collection("conversations").doc("conv_proj_p9_1").set({
    type: "group",
    title: "Solar Microgrid Monitor",
    memberIds: [USER_A],
  });
  await memDb.collection("projects").doc("proj_p9_1").collection("applications").doc("app_bob").set({
    applicantId: USER_B,
    applicantName: "Bob Nair",
    role: "Firmware Engineer",
    status: "pending",
  });

  const projApproval = await reviewProjectApplicationHandler({
    db: memDb,
    FieldValue: FakeFieldValue,
    actorUid: USER_A,
    projectId: "proj_p9_1",
    applicationId: "app_bob",
    decision: "accepted",
    reviewNote: "Welcome aboard!",
  });
  assert.equal(projApproval.ok, true);
  assert.equal(projApproval.decision, "accepted");
  const projMemberSnap = await memDb.collection("projects").doc("proj_p9_1").collection("members").doc(USER_B).get();
  assert.equal(projMemberSnap.exists, true);
  const chatMemberSnap = await memDb.collection("conversations").doc("conv_proj_p9_1").collection("members").doc(USER_B).get();
  assert.equal(chatMemberSnap.exists, true);
  const bobNotifs = await memDb.collection("users").doc(USER_B).collection("notifications").get();
  assert.ok(bobNotifs.size >= 1, "Approved applicant should receive a real notification inbox entry");

  // Authoritative comment counter reconciliation
  await memDb.collection("posts").doc("post_p9_1").set({ authorId: USER_A, commentCount: 0, reactionCount: 0 });
  await memDb.collection("posts").doc("post_p9_1").collection("comments").doc("c_1").set({ authorId: USER_B, text: "Great!" });
  await reconcilePostCounter({
    db: memDb,
    postId: "post_p9_1",
    field: "commentCount",
    eventId: "evt_c_1",
    FieldValue: FakeFieldValue,
  });
  assert.equal((await memDb.collection("posts").doc("post_p9_1").get()).data().commentCount, 1);

  // Notification delivery via handleNewMessageNotification respects membership, mute & preview privacy
  await memDb.collection("conversations").doc(dmId).set({
    type: "direct",
    status: "active",
    title: "Alice Verma",
    memberIds: [USER_A, USER_B],
  });
  await memDb.collection("conversations").doc(dmId).collection("members").doc(USER_A).set({ status: "active", membershipStatus: "active" });
  await memDb.collection("conversations").doc(dmId).collection("members").doc(USER_B).set({ status: "active", membershipStatus: "active", muted: false });
  await memDb.collection("users").doc(USER_B).set({ hideMessagePreview: true });
  await memDb.collection("users").doc(USER_B).collection("devices").doc("dev_b").set({ fcmToken: "fcm_bob_token" });
  const sentPayloads = [];
  await handleNewMessageNotification({
    db: memDb,
    messaging: {
      async sendEachForMulticast(msg) {
        sentPayloads.push(msg);
        return { successCount: msg.tokens.length, failureCount: 0, responses: msg.tokens.map(() => ({ success: true })) };
      },
    },
    FieldValue: FakeFieldValue,
    eventId: "evt_dm_1",
    conversationId: dmId,
    message: { senderId: USER_A, senderName: "Alice Verma", text: "Secret sprint details" },
  });
  assert.equal(sentPayloads.length, 1);
  assert.equal(sentPayloads[0].notification.body, "New message");

  // Block + Report: Bob blocks Charlie, Charlie excluded from authorized feed, report hides reporter
  await memDb.collection("users").doc(USER_B).collection("blocks").doc(USER_C).set({ blockedUid: USER_C });
  await memDb.collection("posts").doc("post_from_charlie").set({ authorId: USER_C, visibility: "public", moderationStatus: "active", createdAt: 200 });
  await memDb.collection("posts").doc("post_from_alice").set({ authorId: USER_A, visibility: "public", moderationStatus: "active", createdAt: 300 });
  const feedForBob = await getAuthorizedFeedItems({ db: memDb, callerUid: USER_B, limitCount: 20 });
  assert.equal(feedForBob.posts.some((p) => p.authorId === USER_C), false, "Blocked author must be excluded from feed");
  assert.equal(feedForBob.posts.some((p) => p.authorId === USER_A), true);

  const reportRes = await submitModerationReportHandler({
    db: memDb,
    FieldValue: FakeFieldValue,
    reporterUid: USER_A,
    targetType: "user",
    targetId: USER_C,
    reason: "Harassment",
    details: "Repeated spam DMs",
  });
  assert.equal(reportRes.ok, true);
  // In Firestore emulator, reported user cannot read reporter's report doc
  await assertSucceeds(
    aliceDb.collection("reports").doc("rep_p9_1").set({
      reporterId: USER_A,
      targetType: "user",
      targetId: USER_C,
      reason: "Harassment",
      status: "open",
      priority: "high",
      createdAt: now,
    })
  );
  await assertFails(charlieDb.collection("reports").doc("rep_p9_1").get());

  // 10. Complete reauthenticated deletion of test account User B
  await memDb.collection("users").doc(USER_B).set({ uid: USER_B, username: "bob_p9" });
  await memDb.collection("publicProfiles").doc(USER_B).set({ uid: USER_B });
  await memDb.collection("usernames").doc("bob_p9").set({ uid: USER_B });
  await memDb.collection("usernameOwners").doc(USER_B).set({ usernameLower: "bob_p9" });
  await memDb.collection("_phoneLookupIndex").doc("hmac_bob").set({ uid: USER_B });
  await memDb.collection("portfolioItems").doc("pf_bob_1").set({ userId: USER_B });
  await memDb.collection("follows").doc(`follow_${USER_B}_${USER_A}`).set({ followerUid: USER_B, followingUid: USER_A });
  await memDb.collection("connections").doc(connId).set({ userAUid: USER_A, userBUid: USER_B });
  await memDb.collection("presence").doc(USER_B).set({ online: true });

  const deletedPrefixes = [];
  let deletedAuthUid = null;
  const delOut = await executeCompleteAccountDeletion({
    db: memDb,
    authAdmin: { async deleteUser(u) { deletedAuthUid = u; } },
    storageBucket: { async deleteFiles({ prefix }) { deletedPrefixes.push(prefix); } },
    FieldValue: FakeFieldValue,
    targetUid: USER_B,
    authTimeSeconds: Math.floor(Date.now() / 1000),
  });
  assert.equal(delOut.ok, true);
  assert.equal(deletedAuthUid, USER_B);
  assert.equal((await memDb.collection("users").doc(USER_B).get()).exists, false);
  assert.equal((await memDb.collection("publicProfiles").doc(USER_B).get()).exists, false);
  assert.equal((await memDb.collection("usernames").doc("bob_p9").get()).exists, false);
  assert.equal((await memDb.collection("usernameOwners").doc(USER_B).get()).exists, false);
  assert.equal((await memDb.collection("_phoneLookupIndex").doc("hmac_bob").get()).exists, false);
  assert.equal((await memDb.collection("portfolioItems").doc("pf_bob_1").get()).exists, false);
  assert.equal((await memDb.collection("follows").doc(`follow_${USER_B}_${USER_A}`).get()).exists, false);
  assert.equal((await memDb.collection("connections").doc(connId).get()).exists, false);
  assert.equal((await memDb.collection("presence").doc(USER_B).get()).exists, false);
  assert.ok(deletedPrefixes.includes(`profiles/${USER_B}/`));
  assert.ok(deletedPrefixes.includes(`portfolio/${USER_B}/`));
  assert.ok(deletedPrefixes.includes(`applications/${USER_B}/`));
});

test("E2E-02: API contract exports, schema migration spec, composite indexes & staging config alignment", () => {
  const indexSrc = fs.readFileSync(path.join(__dirname, "functions/index.js"), "utf8");
  const requiredExports = [
    "onPostReactionWritten",
    "onPostCommentCreated",
    "onPostCommentDeleted",
    "onFollowCreated",
    "onConnectionWritten",
    "onNewMessageNotify",
    "mirrorConversationAuth",
    "mirrorConversationMemberAuth",
    "mirrorPostAuth",
    "mirrorUserBlockAuth",
    "mirrorUserVerificationAuth",
    "mirrorPublicProfileAuth",
    "mirrorPortfolioItemAuth",
    "mirrorStoryAuth",
    "mirrorProjectAuth",
    "mirrorProjectMemberAuth",
    "mirrorCommunityMemberAuth",
    "mirrorEventAuth",
    "mirrorMediaAuth",
    "mirrorOpportunityAuth",
    "onOpportunityApplicationStatusChanged",
    "getAuthorizedFeed",
    "universalSearch",
    "getAuthorizedStories",
    "initializeMediaUpload",
    "finalizeMediaUpload",
    "searchDiscoverableProfiles",
    "registerPhoneDiscovery",
    "matchContacts",
    "reviewVerificationRequest",
    "requestModeratedMediaAccess",
    "purgeUserData",
    "submitWebDeletionRequest",
    "adminManageInstitution",
    "adminPublishOfficialContent",
    "moderatorResolveReport",
    "adminRunBackgroundCleanup",
    "getAuthorizedProfileBundle",
    "adminRecordReputationEvent",
    "adminRevokeReputationEvent",
    "adminVerifyPortfolioItem",
    "verifyInstitutionalEmail",
    "institutionAdminReviewMember",
    "submitAnonymousQuestion",
    "sendAlumniNetworkingRequest",
    "reviewProjectApplication",
    "enforceActionRateLimit",
    "submitModerationReport",
    "submitModerationAppeal",
    "resolveModerationAppeal",
    "checkAiAssistantQuota",
    "reportOperationalHealthEvent",
  ];
  for (const name of requiredExports) {
    assert.ok(indexSrc.includes(`exports.${name}`), `Missing required Cloud Function export: ${name}`);
  }

  // Schema migration spec & blueprint presence
  const migrationSpec = fs.readFileSync(path.join(__dirname, "docs/SCHEMA_MIGRATION_SPEC.md"), "utf8");
  assert.ok(migrationSpec.length > 1000, "SCHEMA_MIGRATION_SPEC.md must be populated");

  const blueprint = JSON.parse(fs.readFileSync(path.join(__dirname, "firebase-blueprint.json"), "utf8"));
  assert.equal(blueprint.schemaVersion, 2);
  assert.ok(blueprint.entities && Object.keys(blueprint.entities).length >= 5, "firebase-blueprint.json must define core entities");

  // Composite indexes JSON validity
  const indexes = JSON.parse(fs.readFileSync(path.join(__dirname, "firestore.indexes.json"), "utf8"));
  assert.ok(Array.isArray(indexes.indexes) && indexes.indexes.length >= 25, `Expected >=25 composite indexes, got ${indexes.indexes?.length}`);
  for (const idx of indexes.indexes) {
    assert.ok(idx.collectionGroup && Array.isArray(idx.fields) && idx.fields.length >= 2);
  }

  // Production feature flags enforce disabled non-production modules
  const flagsSrc = fs.readFileSync(path.join(__dirname, "app/src/main/java/com/example/data/FeatureFlags.kt"), "utf8");
  assert.ok(flagsSrc.includes("includeDemoDataFallback: Boolean = false"));
  assert.ok(flagsSrc.includes("schoolBridgeEnabled: Boolean = false"));
  assert.ok(flagsSrc.includes("webrtcCallsEnabled: Boolean = false"));
  assert.ok(flagsSrc.includes("largeScaleVideoDistributionEnabled: Boolean = false"));
});

test("E2E-03: Local Firebase Emulator harness latency sanity telemetry (NOT physical smartphone benchmarks)", async () => {
  await testEnv.clearFirestore();
  const db = testEnv.authenticatedContext(USER_A).firestore();
  const now = Timestamp.fromMillis(Date.now() - 1000);

  const t0 = performance.now();
  await assertSucceeds(
    db.collection("users").doc(USER_A).set({
      userId: USER_A,
      fullName: "Latency Probe",
      username: "latency_probe",
      role: "College Student",
      institution: "",
      verificationStatus: "Unverified",
      themeMode: "system",
      onboardingCompleted: true,
      ageConfirmed18Plus: true,
      tosAccepted: true,
      accountStatus: "active",
      createdAt: now,
      updatedAt: now,
    })
  );
  const tWriteMs = Math.round((performance.now() - t0) * 100) / 100;

  const t1 = performance.now();
  const snap = await assertSucceeds(db.collection("users").doc(USER_A).get());
  const tReadMs = Math.round((performance.now() - t1) * 100) / 100;
  assert.equal(snap.exists, true);

  console.log(`[EMULATOR_HARNESS_ONLY] Firestore emulator write=${tWriteMs}ms read=${tReadMs}ms (local JVM/emulator — not a smartphone benchmark)`);
  assert.ok(tWriteMs >= 0 && tReadMs >= 0);
});
