const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_student_1";
const BOB_UID = "bob_student_2";
const CHARLIE_UID = "charlie_outsider_3";
const ADMIN_UID = "admin_reviewer_1";
const OFFICIAL_UID = "placement_cell_rep_1";
const MODERATOR_UID = "moderator_safety_1";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function validPrivateProfile(uid, ts, overrides = {}) {
  return {
    userId: uid,
    fullName: "Aarav Sharma",
    username: "student.research",
    role: "College Student",
    requestedRole: "College Student",
    approvedRole: "Unassigned",
    institution: "University of Delhi",
    institutionId: "inst_du",
    campus: "North Campus",
    faculty: "Faculty of Technology",
    department: "Department of Computer Science & Engineering",
    programme: "B.Tech CSE",
    graduationYear: "2028",
    bio: "Computer Vision | AI | 3D Reconstruction",
    githubUrl: "https://github.com/student-research",
    skills: ["Python", "PyTorch", "OpenCV"],
    interests: ["Computer Vision", "Robotics"],
    verificationStatus: "Unverified",
    approvedVerificationStatus: "Unverified",
    themeMode: "system",
    onboardingCompleted: true,
    discoverable: true,
    messagingAvailability: "everyone",
    tosAccepted: true,
    accountStatus: "active",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function validPublicProfile(uid, ts, overrides = {}) {
  return {
    uid,
    displayName: "Aarav Sharma",
    username: "student.research",
    usernameLower: "student.research",
    institution: "University of Delhi",
    institutionId: "inst_du",
    faculty: "Faculty of Technology",
    department: "Computer Science",
    programme: "B.Tech CSE",
    bio: "Computer Vision | 3D Reconstruction",
    skills: ["Python", "PyTorch"],
    interests: ["Computer Vision"],
    approvedVerificationStatus: "Unverified",
    messagingAvailability: "everyone",
    discoverable: true,
    updatedAt: ts,
    ...overrides,
  };
}

// 1. Unauthenticated access is denied
test("1. Unauthenticated access is denied across private and shared collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 2000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validPrivateProfile(ALICE_UID, now)));
  await assertFails(unauthDb.collection("publicProfiles").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("conversations").doc("conv_ab").get());
  await assertFails(unauthDb.collection("posts").get());
  await assertFails(unauthDb.collection("reports").get());
});

// 2 & 3. User can access own private profile, cannot access another private profile
test("2 & 3. Private profile owner access succeeds; cross-user private access and listing fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validPrivateProfile(ALICE_UID, now)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ bio: "Hijacked", updatedAt: now }));
  await assertFails(aliceDb.collection("users").get());
});

// 4. Eligible public profiles are discoverable (and non-discoverable / blocked are protected)
test("4. Eligible public profiles are discoverable while private profiles stay hidden", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("publicProfiles").doc(ALICE_UID).set(validPublicProfile(ALICE_UID, now))
  );
  // Bob can discover Alice's public profile
  await assertSucceeds(bobDb.collection("publicProfiles").doc(ALICE_UID).get());
  await assertSucceeds(bobDb.collection("publicProfiles").where("discoverable", "==", true).get());

  // Unique username reservation prevents another user hijacking the same username
  await assertSucceeds(
    aliceDb.collection("usernames").doc("student.research").set({
      uid: ALICE_UID,
      username: "student.research",
      createdAt: now,
    })
  );
  await assertFails(
    bobDb.collection("usernames").doc("student.research").set({
      uid: BOB_UID,
      username: "student.research",
      createdAt: now,
    })
  );
});

// 5, 6, 7. Authorized conversation members exchange shared messages; non-members blocked; sender impersonation blocked
test("5, 6, 7. Two-user shared conversation succeeds, non-members denied, sender impersonation denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 5000);
  const convId = `dm_${ALICE_UID}_${BOB_UID}`;

  // Alice creates direct conversation with Bob
  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).set({
      conversationId: convId,
      type: "direct",
      title: "Direct Chat",
      createdBy: ALICE_UID,
      memberIds: [ALICE_UID, BOB_UID],
      lastMessagePreview: "Started conversation",
      lastMessageSenderId: ALICE_UID,
      status: "active",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice initializes member docs
  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("members").doc(ALICE_UID).set({
      uid: ALICE_UID,
      role: "owner",
      joinedAt: now,
      membershipStatus: "active",
    })
  );
  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("members").doc(BOB_UID).set({
      uid: BOB_UID,
      role: "member",
      joinedAt: now,
      membershipStatus: "active",
    })
  );

  // Alice sends a message
  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("messages").doc("m1").set({
      conversationId: convId,
      senderId: ALICE_UID,
      text: "Hey Bob, want to collaborate on TerraVue?",
      messageType: "text",
      deleted: false,
      createdAt: now,
    })
  );

  // Bob reads Alice's message and replies
  await assertSucceeds(bobDb.collection("conversations").doc(convId).collection("messages").doc("m1").get());
  await assertSucceeds(
    bobDb.collection("conversations").doc(convId).collection("messages").doc("m2").set({
      conversationId: convId,
      senderId: BOB_UID,
      text: "Yes! Sharing my depth calibration notes now.",
      messageType: "text",
      deleted: false,
      createdAt: new Date(Date.now() - 3000),
    })
  );

  // Alice reads Bob's reply and reacts with her own UID key
  await assertSucceeds(aliceDb.collection("conversations").doc(convId).collection("messages").doc("m2").get());
  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("messages").doc("m2").update({
      reactions: { [ALICE_UID]: "👍" },
    })
  );

  // 7. Sender impersonation MUST FAIL (Bob trying to send message as Alice)
  await assertFails(
    bobDb.collection("conversations").doc(convId).collection("messages").doc("m_spoof").set({
      conversationId: convId,
      senderId: ALICE_UID,
      text: "Impersonated message",
      messageType: "text",
      deleted: false,
      createdAt: now,
    })
  );

  // 6. Outsider Charlie MUST NOT read conversation, members, or messages
  await assertFails(charlieDb.collection("conversations").doc(convId).get());
  await assertFails(charlieDb.collection("conversations").doc(convId).collection("messages").get());
  await assertFails(charlieDb.collection("conversations").doc(convId).collection("messages").doc("m1").get());
  await assertFails(
    charlieDb.collection("conversations").doc(convId).collection("messages").doc("m_intrude").set({
      conversationId: convId,
      senderId: CHARLIE_UID,
      text: "Intrusion",
      messageType: "text",
      deleted: false,
      createdAt: now,
    })
  );
});

// 8. Users cannot add themselves to restricted groups
test("8. Users cannot add themselves to restricted groups", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("conversations").doc("grp_research").set({
      conversationId: "grp_research",
      type: "group",
      title: "TerraVue Research Team",
      createdBy: ALICE_UID,
      memberIds: [ALICE_UID, BOB_UID],
      status: "active",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Charlie tries to self-add to group memberIds or members subcollection -> MUST FAIL
  await assertFails(
    charlieDb.collection("conversations").doc("grp_research").update({
      memberIds: [ALICE_UID, BOB_UID, CHARLIE_UID],
      updatedAt: now,
    })
  );
  await assertFails(
    charlieDb.collection("conversations").doc("grp_research").collection("members").doc(CHARLIE_UID).set({
      uid: CHARLIE_UID,
      role: "member",
      joinedAt: now,
      membershipStatus: "active",
    })
  );
});

// 9, 10, 11. Privilege escalation & self-verification blocked; verified user CAN still edit ordinary fields
test("9, 10, 11. Self-verification and role escalation fail; verified user ordinary profile edits succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 10000);

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validPrivateProfile(ALICE_UID, now)));

  // 9. Granting admin privileges or approvedRole fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      approvedRole: "Institution Representative",
      updatedAt: new Date(Date.now() - 2000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // 10. Self-verifying fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      verificationStatus: "Verified",
      updatedAt: new Date(Date.now() - 2000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      approvedVerificationStatus: "Verified",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // 11. Simulate trusted Admin SDK setting Verified status, then verify Alice can edit bio/theme without error!
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).update({
      verificationStatus: "Verified",
      approvedVerificationStatus: "Verified",
      approvedRole: "College Student",
    });
  });

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      bio: "Updated bio while keeping Verified badge intact!",
      themeMode: "dark",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject non-string array element injection
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      skills: ["Python", 12345],
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

// 12, 13, 15. Public posts visible cross-user; institution-restricted posts isolated; aggregate count tampering blocked
test("12, 13, 15. Public posts shared, institution posts restricted, aggregate count manipulation blocked", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  // Seed user institutions: Alice & Bob in inst_du, Charlie in inst_iitd
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validPrivateProfile(ALICE_UID, now, { institutionId: "inst_du" })));
  await assertSucceeds(bobDb.collection("users").doc(BOB_UID).set(validPrivateProfile(BOB_UID, now, { username: "bob.du", institutionId: "inst_du" })));
  await assertSucceeds(charlieDb.collection("users").doc(CHARLIE_UID).set(validPrivateProfile(CHARLIE_UID, now, { username: "charlie.iit", institutionId: "inst_iitd" })));

  // 12. Public post created by Alice is readable by Bob and Charlie
  await assertSucceeds(
    aliceDb.collection("posts").doc("post_pub").set({
      authorId: ALICE_UID,
      authorName: "Aarav Sharma",
      authorHandle: "student.research",
      institution: "University of Delhi",
      institutionId: "inst_du",
      category: "Projects",
      caption: "TerraVue v2 live demo!",
      visibility: "public",
      moderationStatus: "active",
      commentCount: 0,
      reactionCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(bobDb.collection("posts").doc("post_pub").get());
  await assertSucceeds(charlieDb.collection("posts").doc("post_pub").get());

  // Per-user reaction succeeds
  await assertSucceeds(
    bobDb.collection("posts").doc("post_pub").collection("reactions").doc(BOB_UID).set({
      uid: BOB_UID,
      type: "like",
      createdAt: now,
    })
  );

  // 15. Manipulating aggregate reactionCount / commentCount directly MUST FAIL
  await assertFails(
    aliceDb.collection("posts").doc("post_pub").update({
      reactionCount: 9999,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("posts").doc("post_pub").update({
      commentCount: 500,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // 13. Institution-restricted post readable by Bob (inst_du), DENIED for Charlie (inst_iitd)
  await assertSucceeds(
    aliceDb.collection("posts").doc("post_inst").set({
      authorId: ALICE_UID,
      authorName: "Aarav Sharma",
      authorHandle: "student.research",
      institution: "University of Delhi",
      institutionId: "inst_du",
      category: "Campus Life",
      caption: "Internal Faculty of Technology lab schedule",
      visibility: "institution",
      moderationStatus: "active",
      commentCount: 0,
      reactionCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(bobDb.collection("posts").doc("post_inst").get());
  await assertFails(charlieDb.collection("posts").doc("post_inst").get());
});

// 14. Blocked-user restrictions enforced at Firestore level
test("14. Blocked-user restrictions block public profile reads, DMs, and post interactions", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(aliceDb.collection("publicProfiles").doc(ALICE_UID).set(validPublicProfile(ALICE_UID, now)));
  await assertSucceeds(
    aliceDb.collection("posts").doc("post_alice").set({
      authorId: ALICE_UID,
      institutionId: "inst_du",
      category: "Projects",
      caption: "Public update",
      visibility: "public",
      moderationStatus: "active",
      commentCount: 0,
      reactionCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice blocks Bob
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("blocks").doc(BOB_UID).set({
      blockedUid: BOB_UID,
      reason: "Spam",
      createdAt: now,
    })
  );

  // Bob can no longer read Alice's public profile, start a DM with Alice, or read/react to Alice's post
  await assertFails(bobDb.collection("publicProfiles").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("conversations").doc("dm_blocked").set({
      conversationId: "dm_blocked",
      type: "direct",
      title: "DM",
      createdBy: BOB_UID,
      memberIds: [BOB_UID, ALICE_UID],
      status: "active",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(bobDb.collection("posts").doc("post_alice").get());
  await assertFails(
    bobDb.collection("posts").doc("post_alice").collection("reactions").doc(BOB_UID).set({
      uid: BOB_UID,
      type: "like",
      createdAt: now,
    })
  );
});

// 16. Applicants cannot approve their own applications; project owners can
test("16. Applicants cannot self-approve project or opportunity applications", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  // Alice owns TerraVue project
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_terravue").set({
      ownerId: ALICE_UID,
      title: "TerraVue",
      category: "Computer Vision",
      createdAt: now,
    })
  );

  // Bob applies with status pending
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_terravue").collection("applications").doc("app_bob").set({
      applicantId: BOB_UID,
      role: "ML Engineer",
      pitch: "I have PyTorch depth estimation experience",
      status: "pending",
      createdAt: now,
    })
  );

  // Bob CANNOT approve himself
  await assertFails(
    bobDb.collection("projects").doc("proj_terravue").collection("applications").doc("app_bob").update({
      status: "accepted",
    })
  );

  // Alice (project owner) CAN view and accept Bob's application
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_terravue").collection("applications").doc("app_bob").get()
  );
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_terravue").collection("applications").doc("app_bob").update({
      status: "accepted",
    })
  );
});

// 17. Only authorized representatives can publish official announcements
test("17. Only approved official representatives can publish official announcements", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const officialDb = testEnv
    .authenticatedContext(OFFICIAL_UID, { approvedRole: "Placement Cell" })
    .firestore();
  const now = new Date(Date.now() - 3000);

  // Ordinary student fails
  await assertFails(
    aliceDb.collection("officialAnnouncements").doc("ann_fake").set({
      publisherUid: ALICE_UID,
      headline: "Fake Exam Cancellation",
      body: "Classes cancelled",
      createdAt: now,
    })
  );

  // Approved Placement Cell representative succeeds
  await assertSucceeds(
    officialDb.collection("officialAnnouncements").doc("ann_real").set({
      publisherUid: OFFICIAL_UID,
      headline: "Upcoming Internship Drive 2026",
      body: "Eligible students may register via Placement Portal.",
      createdAt: now,
    })
  );
  // Students can read verified official announcements
  await assertSucceeds(aliceDb.collection("officialAnnouncements").doc("ann_real").get());
});

// 18 & 19. Verification requests & moderation reports access control
test("18 & 19. Verification requests and safety reports strictly enforce admin/moderator boundaries", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const modDb = testEnv.authenticatedContext(MODERATOR_UID, { moderator: true }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { admin: true }).firestore();
  const now = new Date(Date.now() - 3000);

  // 18. Verification request submitted by Alice: Alice & Admin can read; Bob cannot; Alice cannot self-approve
  await assertSucceeds(
    aliceDb.collection("verificationRequests").doc("vr_alice").set({
      userId: ALICE_UID,
      requestedRole: "College Student",
      institutionalEmail: "aarav@fot.du.ac.in",
      documentPath: `verificationDocuments/${ALICE_UID}/id_card.pdf`,
      status: "pending_review",
      createdAt: now,
    })
  );
  await assertFails(bobDb.collection("verificationRequests").doc("vr_alice").get());
  await assertFails(
    aliceDb.collection("verificationRequests").doc("vr_alice").update({ status: "approved" })
  );
  await assertSucceeds(
    adminDb.collection("verificationRequests").doc("vr_alice").update({ status: "approved" })
  );

  // 19. Reports: Alice can submit, Alice & Bob cannot read moderation queue, Moderator can read & resolve
  await assertSucceeds(
    aliceDb.collection("reports").doc("rep_1").set({
      reporterId: ALICE_UID,
      targetType: "scam",
      targetId: "post_spam_99",
      reason: "Suspicious fee demand in internship listing",
      status: "open",
      createdAt: now,
    })
  );
  await assertFails(aliceDb.collection("reports").doc("rep_1").get());
  await assertFails(bobDb.collection("reports").get());
  await assertSucceeds(modDb.collection("reports").doc("rep_1").get());
  await assertSucceeds(modDb.collection("reports").doc("rep_1").update({ status: "resolved" }));
});

// 20. Account deletion removes owner's private & public profiles and username reservation
test("20. Account owner can delete private profile, public profile, and username reservation cleanly", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 4000);

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validPrivateProfile(ALICE_UID, now)));
  await assertSucceeds(aliceDb.collection("publicProfiles").doc(ALICE_UID).set(validPublicProfile(ALICE_UID, now)));
  await assertSucceeds(
    aliceDb.collection("usernames").doc("student.research").set({
      uid: ALICE_UID,
      username: "student.research",
      createdAt: now,
    })
  );

  // Bob cannot delete Alice's account documents
  await assertFails(bobDb.collection("users").doc(ALICE_UID).delete());
  await assertFails(bobDb.collection("publicProfiles").doc(ALICE_UID).delete());
  await assertFails(bobDb.collection("usernames").doc("student.research").delete());

  // Alice deletes her own account documents cleanly
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).delete());
  await assertSucceeds(aliceDb.collection("publicProfiles").doc(ALICE_UID).delete());
  await assertSucceeds(aliceDb.collection("usernames").doc("student.research").delete());
});
