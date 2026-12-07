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
const VERIFICATION_REVIEWER_UID = "reviewer_ver_1";
const OFFICIAL_DU_UID = "placement_cell_du_1";
const OFFICIAL_IIT_UID = "placement_cell_iit_1";
const MODERATOR_UID = "moderator_safety_1";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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
    requestedInstitutionId: "inst_du",
    verifiedInstitutionId: "",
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
    hideMessagePreview: false,
    ageConfirmed18Plus: true,
    schoolBridgeApproved: false,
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
    requestedInstitutionId: "inst_du",
    verifiedInstitutionId: "",
    faculty: "Faculty of Technology",
    department: "Computer Science",
    programme: "B.Tech CSE",
    bio: "Computer Vision | 3D Reconstruction",
    skills: ["Python", "PyTorch"],
    interests: ["Computer Vision"],
    approvedVerificationStatus: "Unverified",
    messagingAvailability: "everyone",
    discoverable: true,
    accountStatus: "active",
    updatedAt: ts,
    ...overrides,
  };
}

async function seedUsername(db, uid, username, ts) {
  const batch = db.batch();
  batch.set(db.collection("usernames").doc(username), {
    uid,
    username,
    createdAt: ts,
  });
  batch.set(db.collection("usernameOwners").doc(uid), {
    uid,
    usernameLower: username,
    updatedAt: ts,
  });
  await assertSucceeds(batch.commit());
}

async function seedAuthoritativeUser(uid, fields) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(uid).set(
      {
        userId: uid,
        accountStatus: "active",
        approvedVerificationStatus: "Unverified",
        approvedRole: "Unassigned",
        verifiedInstitutionId: "",
        ...fields,
      },
      { merge: true }
    );
  });
}

// ============================================================================
// PRESERVED CORE 20 SECURITY TESTS (1..20)
// ============================================================================

test("1. Unauthenticated access is denied across private and shared collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 2000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validPrivateProfile(ALICE_UID, now)));
  await assertFails(unauthDb.collection("publicProfiles").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("conversations").doc("dm_a_b").get());
  await assertFails(unauthDb.collection("posts").get());
  await assertFails(unauthDb.collection("reports").get());
});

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

test("4. Eligible public profiles are discoverable via username/get while raw client list scraping is denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await seedUsername(aliceDb, ALICE_UID, "student.research", now);
  await assertSucceeds(
    aliceDb.collection("publicProfiles").doc(ALICE_UID).set(validPublicProfile(ALICE_UID, now))
  );

  // Bob resolves Alice via usernames/{handle} and fetches her discoverable public profile via get
  await assertSucceeds(bobDb.collection("usernames").doc("student.research").get());
  await assertSucceeds(bobDb.collection("publicProfiles").doc(ALICE_UID).get());

  // Direct client collection list on publicProfiles is denied (use searchDiscoverableProfiles backend)
  await assertFails(
    bobDb
      .collection("publicProfiles")
      .where("discoverable", "==", true)
      .where("accountStatus", "==", "active")
      .get()
  );

  // Bob cannot hijack Alice's reserved username
  await assertFails(
    bobDb.collection("usernames").doc("student.research").set({
      uid: BOB_UID,
      username: "student.research",
      createdAt: now,
    })
  );
});

test("5, 6, 7. Shared DM conversation succeeds with active members, non-members denied, sender spoofing denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 5000);
  const convId = `dm_${ALICE_UID}_${BOB_UID}`;

  // Atomic batch creation of direct conversation + active members
  const batch = aliceDb.batch();
  const convRef = aliceDb.collection("conversations").doc(convId);
  batch.set(convRef, {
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
  });
  batch.set(convRef.collection("members").doc(ALICE_UID), {
    uid: ALICE_UID,
    role: "owner",
    joinedAt: now,
    membershipStatus: "active",
  });
  batch.set(convRef.collection("members").doc(BOB_UID), {
    uid: BOB_UID,
    role: "member",
    joinedAt: now,
    membershipStatus: "active",
  });
  await assertSucceeds(batch.commit());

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

  await assertSucceeds(bobDb.collection("conversations").doc(convId).collection("messages").doc("m1").get());
  await assertSucceeds(
    bobDb.collection("conversations").doc(convId).collection("messages").doc("m2").set({
      conversationId: convId,
      senderId: BOB_UID,
      text: "Yes! Sharing notes now.",
      messageType: "text",
      deleted: false,
      createdAt: new Date(Date.now() - 3000),
    })
  );

  // Alice reacts with her own UID key
  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("messages").doc("m2").update({
      reactions: { [ALICE_UID]: "👍" },
    })
  );

  // Sender impersonation fails
  await assertFails(
    bobDb.collection("conversations").doc(convId).collection("messages").doc("m_spoof").set({
      conversationId: convId,
      senderId: ALICE_UID,
      text: "Impersonated",
      messageType: "text",
      deleted: false,
      createdAt: now,
    })
  );

  // Outsider Charlie fails to read/write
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

test("8. Users cannot add themselves to restricted groups", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  const batch = aliceDb.batch();
  const convRef = aliceDb.collection("conversations").doc("grp_research");
  batch.set(convRef, {
    conversationId: "grp_research",
    type: "group",
    title: "TerraVue Research Team",
    createdBy: ALICE_UID,
    memberIds: [ALICE_UID, BOB_UID],
    status: "active",
    createdAt: now,
    updatedAt: now,
  });
  batch.set(convRef.collection("members").doc(ALICE_UID), {
    uid: ALICE_UID,
    role: "owner",
    joinedAt: now,
    membershipStatus: "active",
  });
  await assertSucceeds(batch.commit());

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

test("9, 10, 11. Privilege/self-verification/minor-role blocked; verified user ordinary profile edits succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 10000);

  // School Student role & ageConfirmed18Plus=false rejected in v1.0
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .set(validPrivateProfile(ALICE_UID, now, { role: "School Student", requestedRole: "School Student" }))
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .set(validPrivateProfile(ALICE_UID, now, { ageConfirmed18Plus: false }))
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validPrivateProfile(ALICE_UID, now)));

  // Role escalation, verifiedInstitutionId forging, and self-verification fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      approvedRole: "Institution Representative",
      updatedAt: new Date(Date.now() - 2000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      verifiedInstitutionId: "inst_du",
      updatedAt: new Date(Date.now() - 2000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      verificationStatus: "Verified",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Server-approved verified user CAN still edit ordinary profile fields cleanly
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).update({
      verificationStatus: "Verified",
      approvedVerificationStatus: "Verified",
      approvedRole: "College Student",
      verifiedInstitutionId: "inst_du",
    });
  });

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      bio: "Updated bio while preserving Verified status!",
      themeMode: "dark",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Exhaustive list validation rejects non-string or >10 items
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      skills: ["Python", 12345],
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      skills: ["s1", "s2", "s3", "s4", "s5", "s6", "s7", "s8", "s9", "s10", "s11"],
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("12, 13, 15. Public posts shared, verified-institution posts isolated, aggregate count & unsupported connections blocked", async () => {
  await seedAuthoritativeUser(ALICE_UID, { approvedVerificationStatus: "Verified", verifiedInstitutionId: "inst_du" });
  await seedAuthoritativeUser(BOB_UID, { approvedVerificationStatus: "Verified", verifiedInstitutionId: "inst_du" });
  await seedAuthoritativeUser(CHARLIE_UID, { approvedVerificationStatus: "Unverified", verifiedInstitutionId: "" });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  // Unsupported arbitrary visibility is strictly rejected
  await assertFails(
    aliceDb.collection("posts").doc("post_invalid_vis").set({
      authorId: ALICE_UID,
      institutionId: "inst_du",
      category: "Projects",
      caption: "Should fail because visibility value is invalid",
      visibility: "friends_only",
      moderationStatus: "active",
      commentCount: 0,
      reactionCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Connections-only post is allowed for author Alice, but strictly denied to non-connected Charlie
  await assertSucceeds(
    aliceDb.collection("posts").doc("post_conn_only").set({
      authorId: ALICE_UID,
      institutionId: "inst_du",
      category: "Projects",
      caption: "Connections only research update",
      visibility: "connections",
      moderationStatus: "active",
      commentCount: 0,
      reactionCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(charlieDb.collection("posts").doc("post_conn_only").get());

  // Public post visible to Bob and Charlie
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

  // Aggregate count manipulation fails
  await assertFails(
    aliceDb.collection("posts").doc("post_pub").update({
      reactionCount: 999,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Verified institution post readable by verified Bob (inst_du), DENIED for unverified Charlie
  await assertSucceeds(
    aliceDb.collection("posts").doc("post_inst").set({
      authorId: ALICE_UID,
      institutionId: "inst_du",
      category: "Campus Life",
      caption: "Internal lab timetable",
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
  // Comments/reactions on restricted institution post also inherit parent post authorization!
  await assertFails(charlieDb.collection("posts").doc("post_inst").collection("comments").get());
  await assertFails(charlieDb.collection("posts").doc("post_inst").collection("reactions").get());
});

test("14, 16, 17, 18, 19, 20. Blocking, applications, official publishing, verification, reports, and account deletion", async () => {
  await seedAuthoritativeUser(OFFICIAL_DU_UID, {
    approvedVerificationStatus: "Verified",
    approvedRole: "Placement Cell",
    verifiedInstitutionId: "inst_du",
  });
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const officialDuDb = testEnv.authenticatedContext(OFFICIAL_DU_UID).firestore();
  const modDb = testEnv.authenticatedContext(MODERATOR_UID, { moderator: true }).firestore();
  const reviewerDb = testEnv
    .authenticatedContext(VERIFICATION_REVIEWER_UID, { verificationReviewer: true })
    .firestore();
  const now = new Date(Date.now() - 5000);

  // Seed Alice profile + username
  await seedUsername(aliceDb, ALICE_UID, "student.research", now);
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validPrivateProfile(ALICE_UID, now)));
  await assertSucceeds(aliceDb.collection("publicProfiles").doc(ALICE_UID).set(validPublicProfile(ALICE_UID, now)));

  // Alice blocks Bob -> Bob cannot view profile or start DM
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("blocks").doc(BOB_UID).set({
      blockedUid: BOB_UID,
      reason: "Spam",
      createdAt: now,
    })
  );
  await assertFails(bobDb.collection("publicProfiles").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("conversations").doc(`dm_${ALICE_UID}_${BOB_UID}`).set({
      conversationId: `dm_${ALICE_UID}_${BOB_UID}`,
      type: "direct",
      title: "DM",
      createdBy: BOB_UID,
      memberIds: [ALICE_UID, BOB_UID],
      status: "active",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Project application: Bob cannot self-approve or alter protected pitch; Alice (owner) can accept
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_tv").set({
      ownerId: ALICE_UID,
      title: "TerraVue",
      category: "Computer Vision",
      joinPolicy: "approval_required",
      createdAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_tv").collection("applications").doc("app_bob").set({
      applicantId: BOB_UID,
      role: "ML Engineer",
      pitch: "PyTorch experience",
      status: "pending",
      createdAt: now,
    })
  );
  await assertFails(
    bobDb.collection("projects").doc("proj_tv").collection("applications").doc("app_bob").update({
      status: "accepted",
    })
  );
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_tv").collection("applications").doc("app_bob").update({
      status: "accepted",
    })
  );

  // Official announcement scoped to inst_du
  await assertSucceeds(
    officialDuDb.collection("officialAnnouncements").doc("ann_du_1").set({
      institutionId: "inst_du",
      publisherUid: OFFICIAL_DU_UID,
      headline: "DU Placement Drive 2026",
      body: "Register on the official portal.",
      visibility: "public",
      createdAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("officialAnnouncements").doc("ann_fake").set({
      institutionId: "inst_du",
      publisherUid: ALICE_UID,
      headline: "Fake notice",
      body: "Fake body",
      visibility: "public",
      createdAt: now,
    })
  );

  // Verification request + moderation reports
  await assertSucceeds(
    aliceDb.collection("verificationRequests").doc("vr_1").set({
      userId: ALICE_UID,
      requestedRole: "College Student",
      requestedInstitutionId: "inst_du",
      institutionalEmail: "aarav@fot.du.ac.in",
      documentPath: `verificationDocuments/${ALICE_UID}/id.pdf`,
      status: "pending_review",
      createdAt: now,
    })
  );
  await assertFails(aliceDb.collection("verificationRequests").doc("vr_1").update({ status: "approved" }));
  await assertSucceeds(reviewerDb.collection("verificationRequests").doc("vr_1").update({ status: "approved" }));

  await assertSucceeds(
    aliceDb.collection("reports").doc("rep_1").set({
      reporterId: ALICE_UID,
      targetType: "scam",
      targetId: "post_99",
      reason: "Suspicious fee demand",
      status: "open",
      createdAt: now,
    })
  );
  await assertFails(aliceDb.collection("reports").doc("rep_1").get());
  await assertSucceeds(modDb.collection("reports").doc("rep_1").update({ status: "resolved" }));

  // Account deletion cleanup by owner succeeds, outsider denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).delete());
  await assertSucceeds(aliceDb.collection("publicProfiles").doc(ALICE_UID).delete());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).delete());
  const delBatch = aliceDb.batch();
  delBatch.delete(aliceDb.collection("usernames").doc("student.research"));
  delBatch.delete(aliceDb.collection("usernameOwners").doc(ALICE_UID));
  await assertSucceeds(delBatch.commit());
});

// ============================================================================
// NEW HARDENED NEGATIVE SECURITY TESTS (Section 4 items 2..12 & 17)
// ============================================================================

test("N2 & N3. Blocked user discovery through list queries and undiscoverable profile enumeration MUST FAIL", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  // Seed Alice (discoverable) and Charlie (undiscoverable)
  await seedUsername(aliceDb, ALICE_UID, "alice.du", now);
  await assertSucceeds(
    aliceDb.collection("publicProfiles").doc(ALICE_UID).set(
      validPublicProfile(ALICE_UID, now, { username: "alice.du", usernameLower: "alice.du", discoverable: true })
    )
  );
  await seedUsername(charlieDb, CHARLIE_UID, "charlie.hidden", now);
  await assertSucceeds(
    charlieDb.collection("publicProfiles").doc(CHARLIE_UID).set(
      validPublicProfile(CHARLIE_UID, now, {
        username: "charlie.hidden",
        usernameLower: "charlie.hidden",
        discoverable: false,
      })
    )
  );

  // N3: Undiscoverable profile enumeration (unfiltered list OR direct get) MUST FAIL
  await assertFails(bobDb.collection("publicProfiles").get());
  await assertFails(bobDb.collection("publicProfiles").doc(CHARLIE_UID).get());
  await assertFails(bobDb.collection("publicProfiles").where("discoverable", "==", false).get());

  // N2: Alice blocks Bob -> Bob's list query touching Alice's discoverable profile MUST FAIL
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("blocks").doc(BOB_UID).set({
      blockedUid: BOB_UID,
      reason: "Harassment",
      createdAt: now,
    })
  );
  await assertFails(
    bobDb
      .collection("publicProfiles")
      .where("discoverable", "==", true)
      .where("accountStatus", "==", "active")
      .get()
  );
});

test("N4. Fake client-edited institutionId does NOT grant institution membership", async () => {
  await seedAuthoritativeUser(ALICE_UID, { approvedVerificationStatus: "Verified", verifiedInstitutionId: "inst_du" });
  const aliceVerifiedDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  // Charlie sets client-editable institutionId & requestedInstitutionId to inst_du (unverified!)
  await assertSucceeds(
    charlieDb.collection("users").doc(CHARLIE_UID).set(
      validPrivateProfile(CHARLIE_UID, now, {
        username: "charlie.fake",
        institutionId: "inst_du",
        requestedInstitutionId: "inst_du",
        verifiedInstitutionId: "",
      })
    )
  );

  // Verified Alice creates inst_du restricted post & admin seeds institutional resource
  await assertSucceeds(
    aliceVerifiedDb.collection("posts").doc("post_du_only").set({
      authorId: ALICE_UID,
      institutionId: "inst_du",
      category: "Campus Life",
      caption: "Verified DU students only",
      visibility: "institution",
      moderationStatus: "active",
      commentCount: 0,
      reactionCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("institutions").doc("inst_du").collection("resources").doc("res_1").set({
      title: "Internal DU Exam Handbook",
      institutionId: "inst_du",
    });
  });

  // Charlie MUST NOT read inst_du restricted post, inst_du resource, OR create inst_du-only post
  await assertFails(charlieDb.collection("posts").doc("post_du_only").get());
  await assertFails(charlieDb.collection("institutions").doc("inst_du").collection("resources").doc("res_1").get());
  await assertFails(
    charlieDb.collection("posts").doc("post_charlie_spoof").set({
      authorId: CHARLIE_UID,
      institutionId: "inst_du",
      category: "Campus Life",
      caption: "Spoofing DU membership",
      visibility: "institution",
      moderationStatus: "active",
      commentCount: 0,
      reactionCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("N5. Cross-institution official publishing and modification MUST FAIL", async () => {
  await seedAuthoritativeUser(OFFICIAL_DU_UID, {
    approvedVerificationStatus: "Verified",
    approvedRole: "Placement Cell",
    verifiedInstitutionId: "inst_du",
  });
  await seedAuthoritativeUser(OFFICIAL_IIT_UID, {
    approvedVerificationStatus: "Verified",
    approvedRole: "Faculty or Researcher",
    verifiedInstitutionId: "inst_iitd",
  });
  const officialDuDb = testEnv.authenticatedContext(OFFICIAL_DU_UID).firestore();
  const officialIitDb = testEnv.authenticatedContext(OFFICIAL_IIT_UID).firestore();
  const now = new Date(Date.now() - 3000);

  // DU official publishes DU announcement
  await assertSucceeds(
    officialDuDb.collection("officialAnnouncements").doc("ann_du_official").set({
      institutionId: "inst_du",
      publisherUid: OFFICIAL_DU_UID,
      headline: "DU Semester Dates",
      body: "Official schedule published.",
      visibility: "public",
      createdAt: now,
    })
  );

  // IIT official CANNOT create, update, or delete an announcement for inst_du!
  await assertFails(
    officialIitDb.collection("officialAnnouncements").doc("ann_cross_spoof").set({
      institutionId: "inst_du",
      publisherUid: OFFICIAL_IIT_UID,
      headline: "Cross-institution spoof",
      body: "Unauthorized notice",
      visibility: "public",
      createdAt: now,
    })
  );
  await assertFails(
    officialIitDb.collection("officialAnnouncements").doc("ann_du_official").update({
      headline: "Tampered by IIT rep",
    })
  );
  await assertFails(
    officialIitDb.collection("officialAnnouncements").doc("ann_du_official").delete()
  );
});

test("N6 & N7. Restricted project self-enrollment and unauthorized private/institution community joining MUST FAIL", async () => {
  await seedAuthoritativeUser(ALICE_UID, { approvedVerificationStatus: "Verified", verifiedInstitutionId: "inst_du" });
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 4000);

  // Restricted project (approval_required)
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_restricted").set({
      ownerId: ALICE_UID,
      title: "Autonomous Rover",
      category: "Robotics",
      joinPolicy: "approval_required",
      createdAt: now,
    })
  );
  // N6: Charlie CANNOT self-enroll into restricted project members!
  await assertFails(
    charlieDb.collection("projects").doc("proj_restricted").collection("members").doc(CHARLIE_UID).set({
      uid: CHARLIE_UID,
      role: "member",
      joinedAt: now,
    })
  );

  // Private community & institution-only community
  await assertSucceeds(
    aliceDb.collection("communities").doc("comm_private").set({
      name: "Core AI Research Lab",
      joinPolicy: "private",
      createdBy: ALICE_UID,
      createdAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("communities").doc("comm_du_only").set({
      name: "DU CSE Internal",
      joinPolicy: "institution_only",
      institutionId: "inst_du",
      createdBy: ALICE_UID,
      createdAt: now,
    })
  );

  // N7: Charlie CANNOT self-join private or unverified institution_only community!
  await assertFails(
    charlieDb.collection("communities").doc("comm_private").collection("members").doc(CHARLIE_UID).set({
      uid: CHARLIE_UID,
      role: "member",
      membershipStatus: "active",
      joinedAt: now,
    })
  );
  await assertFails(
    charlieDb.collection("communities").doc("comm_du_only").collection("members").doc(CHARLIE_UID).set({
      uid: CHARLIE_UID,
      role: "member",
      membershipStatus: "active",
      joinedAt: now,
    })
  );
});

test("N8, N9, N12. Removed member access, channel member unauthorized publishing, and invalid message edits MUST FAIL", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  // Create a channel where Alice is owner and Bob is an ordinary member
  const batch = aliceDb.batch();
  const chanRef = aliceDb.collection("conversations").doc("chan_updates");
  batch.set(chanRef, {
    conversationId: "chan_updates",
    type: "channel",
    title: "Research Updates Channel",
    createdBy: ALICE_UID,
    memberIds: [ALICE_UID, BOB_UID],
    status: "active",
    createdAt: now,
    updatedAt: now,
  });
  batch.set(chanRef.collection("members").doc(ALICE_UID), {
    uid: ALICE_UID,
    role: "owner",
    joinedAt: now,
    membershipStatus: "active",
  });
  batch.set(chanRef.collection("members").doc(BOB_UID), {
    uid: BOB_UID,
    role: "member",
    joinedAt: now,
    membershipStatus: "active",
  });
  await assertSucceeds(batch.commit());

  // Owner Alice CAN publish to channel
  await assertSucceeds(
    aliceDb.collection("conversations").doc("chan_updates").collection("messages").doc("m_chan_1").set({
      conversationId: "chan_updates",
      senderId: ALICE_UID,
      text: "Weekly seminar moved to Room 204",
      messageType: "text",
      deleted: false,
      createdAt: now,
    })
  );

  // N9: Ordinary channel member Bob CANNOT post messages or update lastMessagePreview!
  await assertFails(
    bobDb.collection("conversations").doc("chan_updates").collection("messages").doc("m_bob_unauth").set({
      conversationId: "chan_updates",
      senderId: BOB_UID,
      text: "Unauthorized broadcast",
      messageType: "text",
      deleted: false,
      createdAt: now,
    })
  );
  await assertFails(
    bobDb.collection("conversations").doc("chan_updates").update({
      lastMessagePreview: "Spoofed preview",
      lastMessageSenderId: BOB_UID,
      updatedAt: now,
    })
  );

  // N12: Invalid message edits — Bob editing Alice's message, non-admin system message, invalid reaction type, editing deleted message
  await assertFails(
    bobDb.collection("conversations").doc("chan_updates").collection("messages").doc("m_chan_1").update({
      text: "Tampered text",
      editedAt: now,
    })
  );
  await assertFails(
    bobDb.collection("conversations").doc("chan_updates").collection("messages").doc("m_chan_1").update({
      reactions: { [BOB_UID]: 12345 }, // Non-string reaction value
    })
  );
  // Alice soft-deletes m_chan_1, then trying to undelete or edit it MUST FAIL
  await assertSucceeds(
    aliceDb.collection("conversations").doc("chan_updates").collection("messages").doc("m_chan_1").update({
      text: "This message was deleted",
      deleted: true,
      editedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("conversations").doc("chan_updates").collection("messages").doc("m_chan_1").update({
      text: "Restored",
      deleted: false,
      editedAt: new Date(Date.now() - 500),
    })
  );

  // N8: Non-atomic removal leaving BOB_UID in memberIds MUST FAIL!
  await assertFails(
    aliceDb.collection("conversations").doc("chan_updates").collection("members").doc(BOB_UID).update({
      membershipStatus: "removed",
    })
  );

  // Atomic removal updates BOTH memberIds and membershipStatus in one batch -> Bob immediately loses get, list & message access!
  const removeBatch = aliceDb.batch();
  removeBatch.update(aliceDb.collection("conversations").doc("chan_updates"), {
    memberIds: [ALICE_UID],
    updatedAt: new Date(Date.now() - 200),
  });
  removeBatch.update(aliceDb.collection("conversations").doc("chan_updates").collection("members").doc(BOB_UID), {
    membershipStatus: "removed",
  });
  await assertSucceeds(removeBatch.commit());

  await assertFails(bobDb.collection("conversations").doc("chan_updates").get());
  await assertFails(bobDb.collection("conversations").doc("chan_updates").collection("messages").get());
  await assertFails(bobDb.collection("conversations").doc("chan_updates").collection("messages").doc("m_chan_1").get());
});

test("N10 & N11. Moderated post collection-query access and restricted/expired story access MUST FAIL", async () => {
  await seedAuthoritativeUser(ALICE_UID, { approvedVerificationStatus: "Verified", verifiedInstitutionId: "inst_du" });
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const modDb = testEnv.authenticatedContext(MODERATOR_UID, { moderator: true }).firestore();
  const now = new Date(Date.now() - 5000);

  // Seed public post then moderator hides it
  await assertSucceeds(
    aliceDb.collection("posts").doc("post_mod_1").set({
      authorId: ALICE_UID,
      institutionId: "inst_du",
      category: "Projects",
      caption: "Initially public",
      visibility: "public",
      moderationStatus: "active",
      commentCount: 0,
      reactionCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    modDb.collection("posts").doc("post_mod_1").update({
      moderationStatus: "hidden",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // N10: Bob cannot fetch moderated post via get OR via collection list query!
  await assertFails(bobDb.collection("posts").doc("post_mod_1").get());
  await assertFails(bobDb.collection("posts").where("visibility", "==", "public").get());
  // Moderator CAN still read it
  await assertSucceeds(modDb.collection("posts").doc("post_mod_1").get());

  // N11: Stories — creating story expiring > 24h in future MUST FAIL
  const in48Hours = new Date(Date.now() + 48 * 60 * 60 * 1000);
  const in6Hours = new Date(Date.now() + 6 * 60 * 60 * 1000);
  await assertFails(
    aliceDb.collection("stories").doc("story_too_long").set({
      authorId: ALICE_UID,
      visibility: "public",
      moderationStatus: "active",
      createdAt: now,
      expiresAt: in48Hours,
    })
  );

  // Institution-only story & expired story MUST FAIL for unauthorized/expired viewer Bob
  await assertSucceeds(
    aliceDb.collection("stories").doc("story_inst").set({
      authorId: ALICE_UID,
      visibility: "institution",
      institutionId: "inst_du",
      moderationStatus: "active",
      createdAt: now,
      expiresAt: in6Hours,
    })
  );
  await assertFails(bobDb.collection("stories").doc("story_inst").get());

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("stories").doc("story_expired").set({
      authorId: ALICE_UID,
      visibility: "public",
      moderationStatus: "active",
      createdAt: new Date(Date.now() - 36 * 60 * 60 * 1000),
      expiresAt: new Date(Date.now() - 12 * 60 * 60 * 1000),
    });
  });
  await assertFails(bobDb.collection("stories").doc("story_expired").get());
});

test("N17. Username reservation consistency is strictly enforced on publicProfiles create and update", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 4000);

  // Creating publicProfile WITHOUT reserving username MUST FAIL
  await assertFails(
    aliceDb.collection("publicProfiles").doc(ALICE_UID).set(
      validPublicProfile(ALICE_UID, now, { username: "unclaimed.user", usernameLower: "unclaimed.user" })
    )
  );

  // Alice reserves 'alice.real'
  await seedUsername(aliceDb, ALICE_UID, "alice.real", now);
  await assertSucceeds(
    aliceDb.collection("publicProfiles").doc(ALICE_UID).set(
      validPublicProfile(ALICE_UID, now, { username: "alice.real", usernameLower: "alice.real" })
    )
  );

  // Bob trying to set his publicProfile to Alice's reserved username MUST FAIL
  await assertFails(
    bobDb.collection("publicProfiles").doc(BOB_UID).set(
      validPublicProfile(BOB_UID, now, { username: "alice.real", usernameLower: "alice.real" })
    )
  );
});

// ============================================================================
// NEW RELEASE-CANDIDATE REGRESSION TESTS (R1..R6)
// ============================================================================

test("R1 & R2. Blocked-user post feed queries and story queries MUST FAIL (direct collection listing cannot bypass mutual blocks)", async () => {
  await seedAuthoritativeUser(ALICE_UID, { approvedVerificationStatus: "Verified", verifiedInstitutionId: "inst_du" });
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 4000);
  const in6Hours = new Date(Date.now() + 6 * 60 * 60 * 1000);

  await assertSucceeds(
    aliceDb.collection("posts").doc("post_alice_pub").set({
      authorId: ALICE_UID,
      institutionId: "inst_du",
      category: "Projects",
      caption: "Public post from Alice",
      visibility: "public",
      moderationStatus: "active",
      commentCount: 0,
      reactionCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("stories").doc("story_alice_pub").set({
      authorId: ALICE_UID,
      visibility: "public",
      moderationStatus: "active",
      createdAt: now,
      expiresAt: in6Hours,
    })
  );

  // Alice blocks Bob
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("blocks").doc(BOB_UID).set({
      blockedUid: BOB_UID,
      reason: "Blocked",
      createdAt: now,
    })
  );

  // R1: Bob MUST NOT obtain Alice's post via direct get OR collection list query!
  await assertFails(bobDb.collection("posts").doc("post_alice_pub").get());
  await assertFails(
    bobDb.collection("posts").where("visibility", "==", "public").where("moderationStatus", "==", "active").get()
  );
  // Author Alice CAN still list her own posts
  await assertSucceeds(aliceDb.collection("posts").where("authorId", "==", ALICE_UID).get());

  // R2: Bob MUST NOT obtain Alice's story via direct get OR collection list query!
  await assertFails(bobDb.collection("stories").doc("story_alice_pub").get());
  await assertFails(
    bobDb.collection("stories").where("visibility", "==", "public").where("moderationStatus", "==", "active").get()
  );
  await assertSucceeds(aliceDb.collection("stories").where("authorId", "==", ALICE_UID).get());
});

test("R3. Removed member cannot list conversation metadata or last-message previews after atomic removal", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 4000);

  const createBatch = aliceDb.batch();
  const convRef = aliceDb.collection("conversations").doc("grp_atomic_sync");
  createBatch.set(convRef, {
    conversationId: "grp_atomic_sync",
    type: "group",
    title: "Secret Research Group",
    createdBy: ALICE_UID,
    memberIds: [ALICE_UID, BOB_UID],
    lastMessagePreview: "Confidential meeting link",
    lastMessageSenderId: ALICE_UID,
    status: "active",
    createdAt: now,
    updatedAt: now,
  });
  createBatch.set(convRef.collection("members").doc(ALICE_UID), {
    uid: ALICE_UID,
    role: "owner",
    joinedAt: now,
    membershipStatus: "active",
  });
  createBatch.set(convRef.collection("members").doc(BOB_UID), {
    uid: BOB_UID,
    role: "member",
    joinedAt: now,
    membershipStatus: "active",
  });
  await assertSucceeds(createBatch.commit());

  // While active, Bob can list his conversations
  const beforeList = await assertSucceeds(
    bobDb.collection("conversations").where("memberIds", "array-contains", BOB_UID).where("status", "==", "active").get()
  );
  if (beforeList.size !== 1) throw new Error("Expected Bob to see active group before removal");

  // Atomically remove Bob from memberIds + mark member doc 'removed'
  const removeBatch = aliceDb.batch();
  removeBatch.update(convRef, { memberIds: [ALICE_UID], updatedAt: new Date(Date.now() - 1000) });
  removeBatch.update(convRef.collection("members").doc(BOB_UID), { membershipStatus: "removed" });
  await assertSucceeds(removeBatch.commit());

  // After removal: Bob's conversation list returns 0 docs (never sees metadata or lastMessagePreview) and direct get fails!
  const afterList = await assertSucceeds(
    bobDb.collection("conversations").where("memberIds", "array-contains", BOB_UID).where("status", "==", "active").get()
  );
  if (afterList.size !== 0) throw new Error("Removed member must NEVER see conversation in list query!");
  await assertFails(bobDb.collection("conversations").doc("grp_atomic_sync").get());
  await assertFails(bobDb.collection("conversations").where("status", "==", "active").get());
});

test("R4. Stale institutional verification & publisher JWT claims are IMMEDIATELY rejected after revocation or institution reassignment", async () => {
  await seedAuthoritativeUser(OFFICIAL_DU_UID, {
    approvedVerificationStatus: "Verified",
    approvedRole: "Placement Cell",
    verifiedInstitutionId: "inst_du",
  });
  const now = new Date(Date.now() - 4000);

  // User holds a cached Firebase Auth ID token claiming verified Placement Cell for inst_du
  const staleTokenDb = testEnv
    .authenticatedContext(OFFICIAL_DU_UID, {
      verified: true,
      approvedRole: "Placement Cell",
      verifiedInstitutionId: "inst_du",
    })
    .firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("institutions").doc("inst_du").collection("resources").doc("res_du").set({
      title: "DU Internal Calendar",
      institutionId: "inst_du",
    });
  });

  // While authoritative Firestore state is Verified for inst_du -> succeeds
  await assertSucceeds(staleTokenDb.collection("institutions").doc("inst_du").collection("resources").doc("res_du").get());

  // Admin revokes verification in Firestore -> even with the EXACT SAME stale JWT token, access FAILS immediately!
  await seedAuthoritativeUser(OFFICIAL_DU_UID, {
    approvedVerificationStatus: "Unverified",
    approvedRole: "Unassigned",
    verifiedInstitutionId: "",
  });
  await assertFails(staleTokenDb.collection("institutions").doc("inst_du").collection("resources").doc("res_du").get());
  await assertFails(
    staleTokenDb.collection("officialAnnouncements").doc("ann_stale").set({
      institutionId: "inst_du",
      publisherUid: OFFICIAL_DU_UID,
      headline: "Stale token publish",
      body: "Must fail immediately",
      visibility: "public",
      createdAt: now,
    })
  );

  // Admin reassigns user to inst_iitd -> stale token claiming inst_du STILL cannot access inst_du!
  await seedAuthoritativeUser(OFFICIAL_DU_UID, {
    approvedVerificationStatus: "Verified",
    approvedRole: "Placement Cell",
    verifiedInstitutionId: "inst_iitd",
  });
  await assertFails(staleTokenDb.collection("institutions").doc("inst_du").collection("resources").doc("res_du").get());
});

test("R5. Least-privilege admin isolation: global admin without scoped verificationReviewer cannot read private users, verification requests, or private chats", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const globalAdminDb = testEnv.authenticatedContext(ADMIN_UID, { admin: true }).firestore();
  const reviewerDb = testEnv
    .authenticatedContext(VERIFICATION_REVIEWER_UID, { verificationReviewer: true })
    .firestore();
  const now = new Date(Date.now() - 4000);

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validPrivateProfile(ALICE_UID, now)));
  await assertSucceeds(
    aliceDb.collection("verificationRequests").doc("vr_priv").set({
      userId: ALICE_UID,
      requestedRole: "College Student",
      institutionalEmail: "alice@du.ac.in",
      status: "pending_review",
      createdAt: now,
    })
  );

  const batch = aliceDb.batch();
  const convRef = aliceDb.collection("conversations").doc(`dm_${ALICE_UID}_${BOB_UID}`);
  batch.set(convRef, {
    conversationId: `dm_${ALICE_UID}_${BOB_UID}`,
    type: "direct",
    title: "Private DM",
    createdBy: ALICE_UID,
    memberIds: [ALICE_UID, BOB_UID],
    status: "active",
    createdAt: now,
    updatedAt: now,
  });
  batch.set(convRef.collection("members").doc(ALICE_UID), {
    uid: ALICE_UID,
    role: "owner",
    joinedAt: now,
    membershipStatus: "active",
  });
  batch.set(convRef.collection("members").doc(BOB_UID), {
    uid: BOB_UID,
    role: "member",
    joinedAt: now,
    membershipStatus: "active",
  });
  await assertSucceeds(batch.commit());

  // Global admin WITHOUT verificationReviewer claim MUST FAIL reading private user doc, verification request, and private chat!
  await assertFails(globalAdminDb.collection("users").doc(ALICE_UID).get());
  await assertFails(globalAdminDb.collection("verificationRequests").doc("vr_priv").get());
  await assertFails(globalAdminDb.collection("conversations").doc(`dm_${ALICE_UID}_${BOB_UID}`).get());
  await assertFails(globalAdminDb.collection("conversations").doc(`dm_${ALICE_UID}_${BOB_UID}`).collection("messages").get());

  // Scoped verificationReviewer CAN review verification request, but STILL CANNOT read private chats!
  await assertSucceeds(reviewerDb.collection("verificationRequests").doc("vr_priv").get());
  await assertFails(reviewerDb.collection("conversations").doc(`dm_${ALICE_UID}_${BOB_UID}`).get());
});

test("R6. Excessive username reservation is blocked (max 1 active handle per user), while atomic username swap succeeds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 4000);

  // Standalone username reservation WITHOUT usernameOwners/{uid} MUST FAIL
  await assertFails(
    aliceDb.collection("usernames").doc("hoard.one").set({
      uid: ALICE_UID,
      username: "hoard.one",
      createdAt: now,
    })
  );

  // Atomic 1:1 initial reservation SUCCEEDS
  await seedUsername(aliceDb, ALICE_UID, "alice.first", now);

  // Attempting to hoard a SECOND username without deleting 'alice.first' MUST FAIL!
  const hoardBatch = aliceDb.batch();
  hoardBatch.set(aliceDb.collection("usernames").doc("alice.second"), {
    uid: ALICE_UID,
    username: "alice.second",
    createdAt: new Date(Date.now() - 2000),
  });
  hoardBatch.set(aliceDb.collection("usernameOwners").doc(ALICE_UID), {
    uid: ALICE_UID,
    usernameLower: "alice.second",
    updatedAt: new Date(Date.now() - 2000),
  });
  await assertFails(hoardBatch.commit());

  // Atomic username swap (deleting 'alice.first', creating 'alice.second', updating usernameOwners/{uid}) SUCCEEDS!
  const swapBatch = aliceDb.batch();
  swapBatch.delete(aliceDb.collection("usernames").doc("alice.first"));
  swapBatch.set(aliceDb.collection("usernames").doc("alice.second"), {
    uid: ALICE_UID,
    username: "alice.second",
    createdAt: new Date(Date.now() - 1000),
  });
  swapBatch.set(aliceDb.collection("usernameOwners").doc(ALICE_UID), {
    uid: ALICE_UID,
    usernameLower: "alice.second",
    updatedAt: new Date(Date.now() - 1000),
  });
  await assertSucceeds(swapBatch.commit());
});

test("R7. Fresh clean account creation (blank institution) and owner-only users/{uid}/settings/{privacy,notifications,preferences} succeed while cross-user access fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 4000);

  await seedUsername(aliceDb, ALICE_UID, "fresh.alice", now);

  // Clean fresh account with empty fullName/institution/skills/interests and onboardingCompleted=false
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(
      validPrivateProfile(ALICE_UID, now, {
        fullName: "",
        username: "fresh.alice",
        institution: "",
        institutionId: "",
        requestedInstitutionId: "",
        campus: "",
        faculty: "",
        department: "",
        programme: "",
        graduationYear: "",
        bio: "",
        githubUrl: "",
        skills: [],
        interests: [],
        onboardingCompleted: false,
        tosAccepted: false,
      })
    )
  );
  await assertSucceeds(
    aliceDb.collection("publicProfiles").doc(ALICE_UID).set(
      validPublicProfile(ALICE_UID, now, {
        displayName: "",
        username: "fresh.alice",
        usernameLower: "fresh.alice",
        institution: "",
        institutionId: "",
        requestedInstitutionId: "",
        faculty: "",
        department: "",
        programme: "",
        bio: "",
        skills: [],
        interests: [],
      })
    )
  );

  // Owner initializes privacy, notifications, and preferences settings
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("privacy").set({
      lastSeenVisibility: "connections",
      profilePhotoVisibility: "everyone",
      readReceiptsEnabled: true,
      directMessagePolicy: "everyone",
      phoneDiscoveryEnabled: false,
      discoverableByUsername: true,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("notifications").set({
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
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("preferences").set({
      themeMode: "system",
      language: "en",
      mediaAutoDownloadWifi: true,
      mediaAutoDownloadCellular: false,
      updatedAt: now,
    })
  );

  // Invalid setting doc ID or arbitrary extra field fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("adminOverride").set({
      updatedAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("privacy").set({
      isAdmin: true,
      updatedAt: now,
    })
  );

  // Cross-user read/write on settings fails
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("privacy").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("privacy").set({
      readReceiptsEnabled: false,
      updatedAt: now,
    })
  );
});

test("32. Phase 11 regression: wide private user profile update and conversation metadata/admin updates stay within Firestore 1,000-expression budget while blocking immutable field tampering", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  // Create full private user record for Alice
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validPrivateProfile(ALICE_UID, now, { username: "alice.p11" }))
  );

  // Wide multi-field profile update (all tags, portfolio links, privacy & preferences) MUST succeed without hitting 1,000-expression limit
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      fullName: "Alice Verma (CS)",
      pronouns: "she/her",
      bio: "Building distributed Android systems and robotics telemetry.",
      campus: "North Campus",
      faculty: "Engineering",
      department: "Computer Science",
      programme: "B.Tech CSE",
      graduationYear: "2027",
      skills: ["Kotlin", "Compose"],
      interests: ["Systems", "AI"],
      academicInterests: ["Compilers", "Distributed Systems"],
      researchInterests: ["Edge ML"],
      guidanceTopics: ["Internships"],
      portfolioLinks: [{ label: "GitHub", url: "https://github.com/alice-verma" }],
      mentorshipAvailable: true,
      profileVisibility: "institution",
      messagingAvailability: "connections",
      hideMessagePreview: true,
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Immutable server-controlled fields MUST STILL be strictly rejected on update
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      approvedVerificationStatus: "Verified",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      verifiedInstitutionId: "inst_du",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      accountStatus: "suspended",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Seed group conversation with Alice as owner and Bob as regular member
  const grpId = "grp_p11_budget_check";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("conversations").doc(grpId).set({
      conversationId: grpId,
      type: "group",
      title: "Systems Study Group",
      createdBy: ALICE_UID,
      memberIds: [ALICE_UID, BOB_UID],
      status: "active",
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("conversations").doc(grpId).collection("members").doc(ALICE_UID).set({
      uid: ALICE_UID,
      role: "owner",
      membershipStatus: "active",
      joinedAt: now,
    });
    await db.collection("conversations").doc(grpId).collection("members").doc(BOB_UID).set({
      uid: BOB_UID,
      role: "member",
      membershipStatus: "active",
      joinedAt: now,
    });
  });

  // Regular active member Bob can update lastMessage metadata only
  await assertSucceeds(
    bobDb.collection("conversations").doc(grpId).update({
      lastMessagePreview: "Uploaded lab 4 notes",
      lastMessageSenderId: BOB_UID,
      lastMessageAt: new Date(Date.now() - 1500),
      updatedAt: new Date(Date.now() - 1500),
    })
  );
  // Regular member Bob CANNOT change group title or memberIds
  await assertFails(
    bobDb.collection("conversations").doc(grpId).update({
      title: "Hijacked Group",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Conversation owner Alice CAN update title, description & memberIds
  await assertSucceeds(
    aliceDb.collection("conversations").doc(grpId).update({
      title: "Distributed Systems Lab",
      description: "Weekly paper reading & benchmark reviews",
      memberIds: [ALICE_UID, BOB_UID, CHARLIE_UID],
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Even owner CANNOT tamper with immutable conversation type or createdBy
  await assertFails(
    aliceDb.collection("conversations").doc(grpId).update({
      type: "channel",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});



