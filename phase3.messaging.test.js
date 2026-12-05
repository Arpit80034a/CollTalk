const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const USER_A = "p3_user_alpha";
const USER_B = "p3_user_beta";
const USER_C = "p3_user_charlie";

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

async function seedDirectConversation(convId = `dm_${USER_A}_${USER_B}`) {
  const now = pastDate(10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("conversations").doc(convId).set({
      conversationId: convId,
      type: "direct",
      title: "Direct Chat",
      createdBy: USER_A,
      memberIds: [USER_A, USER_B],
      status: "active",
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("conversations").doc(convId).collection("members").doc(USER_A).set({
      uid: USER_A,
      role: "owner",
      membershipStatus: "active",
      joinedAt: now,
    });
    await db.collection("conversations").doc(convId).collection("members").doc(USER_B).set({
      uid: USER_B,
      role: "member",
      membershipStatus: "active",
      joinedAt: now,
    });
  });
  return convId;
}

test("CHAT-01 & CHAT-18. Canonical DM creation, idempotent clientMessageId send, and unauthorized User C denial", async () => {
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const dbC = testEnv.authenticatedContext(USER_C).firestore();
  const convId = `dm_${USER_A}_${USER_B}`;
  const now = pastDate(5000);

  // User A creates canonical DM atomically with member docs
  const batch = dbA.batch();
  batch.set(dbA.collection("conversations").doc(convId), {
    conversationId: convId,
    type: "direct",
    title: "Beta User",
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

  // Non-canonical DM ID rejected
  await assertFails(
    dbA.collection("conversations").doc("dm_random_unsorted").set({
      conversationId: "dm_random_unsorted",
      type: "direct",
      title: "Bad DM",
      createdBy: USER_A,
      memberIds: [USER_A, USER_B],
      status: "active",
      createdAt: now,
      updatedAt: now,
    })
  );

  // User A sends message using stable clientMessageId as document ID
  const clientMsgId = "client_msg_001";
  await assertSucceeds(
    dbA.collection("conversations").doc(convId).collection("messages").doc(clientMsgId).set({
      conversationId: convId,
      senderId: USER_A,
      text: "Hello from User A",
      messageType: "text",
      clientMessageId: clientMsgId,
      deleted: false,
      createdAt: pastDate(3000),
    })
  );

  // User B can read conversation and messages
  await assertSucceeds(dbB.collection("conversations").doc(convId).get());
  await assertSucceeds(dbB.collection("conversations").doc(convId).collection("messages").doc(clientMsgId).get());

  // Unauthorized User C denied conversation get, message get, and message list
  await assertFails(dbC.collection("conversations").doc(convId).get());
  await assertFails(dbC.collection("conversations").doc(convId).collection("messages").doc(clientMsgId).get());
  await assertFails(dbC.collection("conversations").doc(convId).collection("messages").get());
});

test("CHAT-05 & CHAT-06. Honest monotonic receipts: sender cannot forge peer receipt and cursors cannot move backwards", async () => {
  const convId = await seedDirectConversation();
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();

  const t1 = pastDate(8000);
  const t2 = pastDate(5000);
  const t3 = pastDate(2000);

  // Sender A attempting to forge User B's receipt MUST fail
  await assertFails(
    dbA.collection("conversations").doc(convId).collection("receipts").doc(USER_B).set({
      uid: USER_B,
      lastDeliveredMessageId: "msg_1",
      lastDeliveredAt: t1,
      typing: false,
      updatedAt: t1,
    })
  );

  // User B creates own delivered receipt cursor
  const receiptRefB = dbB.collection("conversations").doc(convId).collection("receipts").doc(USER_B);
  await assertSucceeds(
    receiptRefB.set({
      uid: USER_B,
      lastDeliveredMessageId: "msg_1",
      lastDeliveredAt: t2,
      typing: false,
      updatedAt: t2,
    })
  );

  // User B advances delivered + read cursors forward (SUCCEEDS)
  await assertSucceeds(
    receiptRefB.set(
      {
        uid: USER_B,
        lastDeliveredMessageId: "msg_2",
        lastDeliveredAt: t3,
        lastReadMessageId: "msg_2",
        lastReadAt: t3,
        typing: false,
        updatedAt: t3,
      },
      { merge: true }
    )
  );

  // Backward delivered cursor regression (t1 < t3) MUST fail
  await assertFails(
    receiptRefB.set(
      {
        uid: USER_B,
        lastDeliveredMessageId: "msg_1",
        lastDeliveredAt: t1,
        typing: false,
        updatedAt: pastDate(1000),
      },
      { merge: true }
    )
  );

  // Backward read cursor regression (t2 < t3) MUST fail
  await assertFails(
    receiptRefB.set(
      {
        uid: USER_B,
        lastReadMessageId: "msg_1",
        lastReadAt: t2,
        typing: false,
        updatedAt: pastDate(500),
      },
      { merge: true }
    )
  );
});

test("CHAT-10 & CHAT-11. Author-only edit and soft-delete; peer can only toggle own reaction entry", async () => {
  const convId = await seedDirectConversation();
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const msgRefA = dbA.collection("conversations").doc(convId).collection("messages").doc("msg_edit_1");
  const msgRefB = dbB.collection("conversations").doc(convId).collection("messages").doc("msg_edit_1");

  await assertSucceeds(
    msgRefA.set({
      conversationId: convId,
      senderId: USER_A,
      text: "Original message",
      messageType: "text",
      deleted: false,
      createdAt: pastDate(6000),
    })
  );

  // User B cannot edit User A's message text
  await assertFails(
    msgRefB.update({
      text: "Tampered by B",
      editedAt: pastDate(4000),
    })
  );

  // User B CAN add own reaction without touching other fields
  await assertSucceeds(
    msgRefB.update({
      reactions: { [USER_B]: "👍" },
    })
  );

  // User B CANNOT forge User A's reaction key
  await assertFails(
    msgRefB.update({
      reactions: { [USER_A]: "🔥", [USER_B]: "👍" },
    })
  );

  // Author A edits own message (SUCCEEDS)
  await assertSucceeds(
    msgRefA.update({
      text: "Edited cleanly by A",
      editedAt: pastDate(3000),
    })
  );

  // Author A soft-deletes own message (SUCCEEDS)
  await assertSucceeds(
    msgRefA.update({
      text: "This message was deleted",
      deleted: true,
      editedAt: pastDate(1000),
    })
  );
});

test("CHAT-20, CHAT-21 & CHAT-22. Group creation, member addition, and atomic removal revoking Firestore & Storage access", async () => {
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const stA = testEnv.authenticatedContext(USER_A).storage();
  const stB = testEnv.authenticatedContext(USER_B).storage();
  const groupId = "grp_phase3_team";
  const now = pastDate(8000);

  // Create group with A (owner) & B (member)
  const createBatch = dbA.batch();
  createBatch.set(dbA.collection("conversations").doc(groupId), {
    conversationId: groupId,
    type: "group",
    title: "Robotics Lab",
    description: "Weekly sprint sync",
    createdBy: USER_A,
    memberIds: [USER_A, USER_B],
    allowMemberInvites: false,
    status: "active",
    createdAt: now,
    updatedAt: now,
  });
  createBatch.set(dbA.collection("conversations").doc(groupId).collection("members").doc(USER_A), {
    uid: USER_A,
    role: "owner",
    membershipStatus: "active",
    joinedAt: now,
  });
  createBatch.set(dbA.collection("conversations").doc(groupId).collection("members").doc(USER_B), {
    uid: USER_B,
    role: "member",
    membershipStatus: "active",
    joinedAt: now,
  });
  await assertSucceeds(createBatch.commit());

  // User A uploads private attachment and User B can read it while active
  const filePath = `conversations/${groupId}/notes_1.pdf`;
  await assertSucceeds(
    stA.ref(filePath).putString("pdf-bytes", "raw", { contentType: "application/pdf" })
  );
  await assertSucceeds(stB.ref(filePath).getDownloadURL());

  // Non-atomic removal (leaving B in memberIds) MUST fail
  await assertFails(
    dbA.collection("conversations").doc(groupId).collection("members").doc(USER_B).update({
      membershipStatus: "removed",
    })
  );

  // Atomic removal of User B from both memberIds and members/{B} SUCCEEDS
  const removeBatch = dbA.batch();
  removeBatch.update(dbA.collection("conversations").doc(groupId), {
    memberIds: [USER_A],
    updatedAt: pastDate(2000),
  });
  removeBatch.update(dbA.collection("conversations").doc(groupId).collection("members").doc(USER_B), {
    membershipStatus: "removed",
  });
  await assertSucceeds(removeBatch.commit());

  // Removed User B immediately loses Firestore message read/write AND Storage attachment read
  await assertFails(dbB.collection("conversations").doc(groupId).get());
  await assertFails(dbB.collection("conversations").doc(groupId).collection("messages").get());
  await assertFails(
    dbB.collection("conversations").doc(groupId).collection("messages").doc("after_removal").set({
      conversationId: groupId,
      senderId: USER_B,
      text: "Should be rejected",
      messageType: "text",
      deleted: false,
      createdAt: pastDate(500),
    })
  );
  await assertFails(stB.ref(filePath).getDownloadURL());
});

test("CHAT-23. Official channel enforcement: admin publishes, subscriber cannot publish or upload media, subscriber can read & react", async () => {
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const stA = testEnv.authenticatedContext(USER_A).storage();
  const stB = testEnv.authenticatedContext(USER_B).storage();
  const chanId = "ch_campus_updates";
  const now = pastDate(8000);

  const createBatch = dbA.batch();
  createBatch.set(dbA.collection("conversations").doc(chanId), {
    conversationId: chanId,
    type: "channel",
    title: "CS Department Announcements",
    description: "Verified schedule updates",
    createdBy: USER_A,
    memberIds: [USER_A, USER_B],
    status: "active",
    createdAt: now,
    updatedAt: now,
  });
  createBatch.set(dbA.collection("conversations").doc(chanId).collection("members").doc(USER_A), {
    uid: USER_A,
    role: "owner",
    membershipStatus: "active",
    joinedAt: now,
  });
  createBatch.set(dbA.collection("conversations").doc(chanId).collection("members").doc(USER_B), {
    uid: USER_B,
    role: "subscriber",
    membershipStatus: "active",
    joinedAt: now,
  });
  await assertSucceeds(createBatch.commit());

  // Owner A publishes announcement + attachment (SUCCEEDS)
  const msgRefA = dbA.collection("conversations").doc(chanId).collection("messages").doc("ann_1");
  await assertSucceeds(
    msgRefA.set({
      conversationId: chanId,
      senderId: USER_A,
      text: "Exam schedule released",
      messageType: "text",
      deleted: false,
      createdAt: pastDate(4000),
    })
  );
  await assertSucceeds(
    stA.ref(`conversations/${chanId}/schedule.pdf`).putString("pdf-data", "raw", { contentType: "application/pdf" })
  );

  // Subscriber B can read announcement, download attachment, and react
  await assertSucceeds(dbB.collection("conversations").doc(chanId).collection("messages").doc("ann_1").get());
  await assertSucceeds(stB.ref(`conversations/${chanId}/schedule.pdf`).getDownloadURL());
  await assertSucceeds(
    dbB.collection("conversations").doc(chanId).collection("messages").doc("ann_1").update({
      reactions: { [USER_B]: "🎓" },
    })
  );

  // Subscriber B attempting to publish a message or upload attachment MUST fail
  await assertFails(
    dbB.collection("conversations").doc(chanId).collection("messages").doc("sub_post").set({
      conversationId: chanId,
      senderId: USER_B,
      text: "Unauthorized subscriber broadcast",
      messageType: "text",
      deleted: false,
      createdAt: pastDate(1000),
    })
  );
  await assertFails(
    stB.ref(`conversations/${chanId}/unauth.jpg`).putString("img", "raw", { contentType: "image/jpeg" })
  );
});

test("CHAT-19. Private Storage attachment isolation: supports image, voice AAC, PDF, DOCX; denies non-members and dangerous MIME types", async () => {
  const convId = await seedDirectConversation();
  const stA = testEnv.authenticatedContext(USER_A).storage();
  const stC = testEnv.authenticatedContext(USER_C).storage();

  await assertSucceeds(
    stA.ref(`conversations/${convId}/photo.jpg`).putString("jpg-bytes", "raw", { contentType: "image/jpeg" })
  );
  await assertSucceeds(
    stA.ref(`conversations/${convId}/voice_note.m4a`).putString("aac-bytes", "raw", { contentType: "audio/mp4" })
  );
  await assertSucceeds(
    stA.ref(`conversations/${convId}/syllabus.pdf`).putString("pdf-bytes", "raw", { contentType: "application/pdf" })
  );
  await assertSucceeds(
    stA.ref(`conversations/${convId}/report.docx`).putString("docx-bytes", "raw", {
      contentType: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    })
  );

  // Non-member User C denied reading or uploading to private conversation
  await assertFails(stC.ref(`conversations/${convId}/photo.jpg`).getDownloadURL());
  await assertFails(stC.ref(`conversations/${convId}/voice_note.m4a`).getDownloadURL());
  await assertFails(
    stC.ref(`conversations/${convId}/intruder.jpg`).putString("x", "raw", { contentType: "image/jpeg" })
  );

  // Dangerous / executable MIME types strictly denied even for active members
  await assertFails(
    stA.ref(`conversations/${convId}/payload.html`).putString("<script>alert(1)</script>", "raw", {
      contentType: "text/html",
    })
  );
  await assertFails(
    stA.ref(`conversations/${convId}/app.apk`).putString("apk", "raw", {
      contentType: "application/vnd.android.package-archive",
    })
  );
});

test("CHAT-24 & CHAT-25. Blocking enforcement, privacy-aware presence rules, and join requests", async () => {
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const dbC = testEnv.authenticatedContext(USER_C).firestore();
  const now = pastDate(6000);

  // User B blocks User A
  await assertSucceeds(
    dbB.collection("users").doc(USER_B).collection("blocks").doc(USER_A).set({
      blockedUid: USER_A,
      reason: "spam",
      createdAt: now,
    })
  );

  // Blocked User A cannot create a direct conversation with User B
  await assertFails(
    dbA.collection("conversations").doc(`dm_${USER_A}_${USER_B}`).set({
      conversationId: `dm_${USER_A}_${USER_B}`,
      type: "direct",
      title: "Blocked DM",
      createdBy: USER_A,
      memberIds: [USER_A, USER_B],
      status: "active",
      createdAt: pastDate(3000),
      updatedAt: pastDate(3000),
    })
  );

  // Presence privacy: User B publishes visible presence
  await assertSucceeds(
    dbB.collection("presence").doc(USER_B).set({
      uid: USER_B,
      online: true,
      visible: true,
      lastSeenAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );
  // Unblocked User C can read User B's visible presence
  await assertSucceeds(dbC.collection("presence").doc(USER_B).get());
  // Blocked User A is denied User B's presence
  await assertFails(dbA.collection("presence").doc(USER_B).get());
  // Presence collection list is strictly denied to prevent scraping
  await assertFails(dbC.collection("presence").get());

  // User B switches presence to hidden (visible: false) -> unblocked User C now denied!
  await assertSucceeds(
    dbB.collection("presence").doc(USER_B).set({
      uid: USER_B,
      online: false,
      visible: false,
      lastSeenAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(dbC.collection("presence").doc(USER_B).get());
  // Owner B can still read own presence doc
  await assertSucceeds(dbB.collection("presence").doc(USER_B).get());

  // Join request workflow: User C submits pending request to User A's group; Admin A approves
  const groupId = "grp_join_req_test";
  const grpBatch = dbA.batch();
  grpBatch.set(dbA.collection("conversations").doc(groupId), {
    conversationId: groupId,
    type: "group",
    title: "AI Study Circle",
    createdBy: USER_A,
    memberIds: [USER_A],
    status: "active",
    createdAt: now,
    updatedAt: now,
  });
  grpBatch.set(dbA.collection("conversations").doc(groupId).collection("members").doc(USER_A), {
    uid: USER_A,
    role: "owner",
    membershipStatus: "active",
    joinedAt: now,
  });
  await assertSucceeds(grpBatch.commit());

  await assertSucceeds(
    dbC.collection("conversations").doc(groupId).collection("joinRequests").doc(USER_C).set({
      uid: USER_C,
      displayName: "Charlie",
      note: "Interested in ML papers",
      status: "pending",
      createdAt: pastDate(1500),
      updatedAt: pastDate(1500),
    })
  );
  // Requester C cannot self-approve
  await assertFails(
    dbC.collection("conversations").doc(groupId).collection("joinRequests").doc(USER_C).update({
      status: "approved",
      updatedAt: pastDate(500),
    })
  );
  // Admin A approves join request
  await assertSucceeds(
    dbA.collection("conversations").doc(groupId).collection("joinRequests").doc(USER_C).update({
      status: "approved",
      updatedAt: pastDate(500),
    })
  );
});
