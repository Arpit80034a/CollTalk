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
const ADMIN_UID = "admin_global_1";
const VERIFICATION_REVIEWER_UID = "reviewer_ver_1";
const OFFICIAL_DU_UID = "official_du_1";
const OFFICIAL_IIT_UID = "official_iit_1";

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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
    await testEnv.clearStorage();
  }
});

async function uploadSample(storage, path, contentType = "image/jpeg", content = "sample-bytes") {
  const ref = storage.ref(path);
  return ref.putString(content, "raw", { contentType });
}

async function seedAuthoritativeUser(uid, fields) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(uid).set(
      {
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

test("S1 & R13. Private conversation attachments enforce active membership, revoke immediately after removal, and deny blanket admin read", async () => {
  const convId = `dm_${ALICE_UID}_${BOB_UID}`;
  const now = new Date(Date.now() - 5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("conversations").doc(convId).set({
      conversationId: convId,
      type: "direct",
      title: "Alice & Bob",
      createdBy: ALICE_UID,
      memberIds: [ALICE_UID, BOB_UID],
      status: "active",
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("conversations").doc(convId).collection("members").doc(ALICE_UID).set({
      uid: ALICE_UID,
      role: "owner",
      membershipStatus: "active",
      joinedAt: now,
    });
    await db.collection("conversations").doc(convId).collection("members").doc(BOB_UID).set({
      uid: BOB_UID,
      role: "member",
      membershipStatus: "active",
      joinedAt: now,
    });
  });

  const aliceStorage = testEnv.authenticatedContext(ALICE_UID).storage();
  const bobStorage = testEnv.authenticatedContext(BOB_UID).storage();
  const charlieStorage = testEnv.authenticatedContext(CHARLIE_UID).storage();
  const adminStorage = testEnv.authenticatedContext(ADMIN_UID, { admin: true }).storage();
  const unauthStorage = testEnv.unauthenticatedContext().storage();

  const filePath = `conversations/${convId}/attachments/${ALICE_UID}/notes.pdf`;

  // Active member Alice uploads; active member Bob reads
  await assertSucceeds(uploadSample(aliceStorage, filePath, "application/pdf", "%PDF-1.4"));
  await assertSucceeds(bobStorage.ref(filePath).getMetadata());

  // Outsider Charlie, unauthenticated user, AND blanket global admin MUST FAIL to read private chat attachment!
  await assertFails(charlieStorage.ref(filePath).getMetadata());
  await assertFails(unauthStorage.ref(filePath).getMetadata());
  await assertFails(adminStorage.ref(filePath).getMetadata());
  await assertFails(
    uploadSample(charlieStorage, `conversations/${convId}/attachments/${CHARLIE_UID}/intrude.pdf`, "application/pdf")
  );

  // R13: Removing Bob's active membership immediately revokes attachment read & upload access!
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("conversations").doc(convId).update({ memberIds: [ALICE_UID] });
    await ctx
      .firestore()
      .collection("conversations")
      .doc(convId)
      .collection("members")
      .doc(BOB_UID)
      .update({ membershipStatus: "removed" });
  });
  await assertFails(bobStorage.ref(filePath).getMetadata());
  await assertFails(
    uploadSample(bobStorage, `conversations/${convId}/attachments/${BOB_UID}/after_removal.pdf`, "application/pdf")
  );
});

test("S2. Restricted post media enforces parent post visibility, moderationStatus, mutual blocking, and authoritative Firestore verification", async () => {
  const now = new Date(Date.now() - 5000);
  await seedAuthoritativeUser(ALICE_UID, { approvedVerificationStatus: "Verified", verifiedInstitutionId: "inst_du" });
  await seedAuthoritativeUser(BOB_UID, { approvedVerificationStatus: "Verified", verifiedInstitutionId: "inst_du" });
  await seedAuthoritativeUser(CHARLIE_UID, { approvedVerificationStatus: "Unverified", verifiedInstitutionId: "" });

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("posts").doc("post_inst_only").set({
      authorId: ALICE_UID,
      institutionId: "inst_du",
      category: "Projects",
      caption: "DU internal showcase",
      visibility: "institution",
      moderationStatus: "active",
      commentCount: 0,
      reactionCount: 0,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("posts").doc("post_hidden").set({
      authorId: ALICE_UID,
      institutionId: "inst_du",
      category: "Projects",
      caption: "Moderated post",
      visibility: "public",
      moderationStatus: "hidden",
      commentCount: 0,
      reactionCount: 0,
      createdAt: now,
      updatedAt: now,
    });
  });

  const aliceStorage = testEnv.authenticatedContext(ALICE_UID).storage();
  const bobVerifiedDuStorage = testEnv.authenticatedContext(BOB_UID).storage();
  const charlieStorage = testEnv.authenticatedContext(CHARLIE_UID).storage();

  const instPath = `posts/post_inst_only/${ALICE_UID}/demo.jpg`;
  const hiddenPath = `posts/post_hidden/${ALICE_UID}/hidden.jpg`;

  await assertSucceeds(uploadSample(aliceStorage, instPath, "image/jpeg"));
  await assertSucceeds(uploadSample(aliceStorage, hiddenPath, "image/jpeg"));

  await assertFails(uploadSample(charlieStorage, `posts/post_inst_only/${CHARLIE_UID}/hijack.jpg`, "image/jpeg"));
  await assertFails(uploadSample(charlieStorage, `posts/nonexistent_post/${CHARLIE_UID}/spam.jpg`, "image/jpeg"));

  await assertSucceeds(bobVerifiedDuStorage.ref(instPath).getMetadata());
  await assertFails(charlieStorage.ref(instPath).getMetadata());
  await assertFails(bobVerifiedDuStorage.ref(hiddenPath).getMetadata());
  await assertFails(charlieStorage.ref(hiddenPath).getMetadata());

  // Mutual blocking immediately revokes post media read access
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).collection("blocks").doc(BOB_UID).set({ blockedUid: BOB_UID });
  });
  await assertFails(bobVerifiedDuStorage.ref(instPath).getMetadata());
});

test("S3 & R4-Storage. Institutional resources enforce authoritative Firestore state and immediately reject stale JWT verification claims", async () => {
  await seedAuthoritativeUser(OFFICIAL_DU_UID, {
    approvedVerificationStatus: "Verified",
    approvedRole: "Placement Cell",
    verifiedInstitutionId: "inst_du",
  });
  await seedAuthoritativeUser(OFFICIAL_IIT_UID, {
    approvedVerificationStatus: "Verified",
    approvedRole: "Placement Cell",
    verifiedInstitutionId: "inst_iitd",
  });
  await seedAuthoritativeUser(BOB_UID, {
    approvedVerificationStatus: "Verified",
    approvedRole: "College Student",
    verifiedInstitutionId: "inst_du",
  });
  await seedAuthoritativeUser(CHARLIE_UID, {
    approvedVerificationStatus: "Unverified",
    verifiedInstitutionId: "",
  });

  const officialDuStorage = testEnv
    .authenticatedContext(OFFICIAL_DU_UID, {
      verified: true,
      approvedRole: "Placement Cell",
      verifiedInstitutionId: "inst_du",
    })
    .storage();
  const officialIitStorage = testEnv
    .authenticatedContext(OFFICIAL_IIT_UID, {
      verified: true,
      approvedRole: "Placement Cell",
      verifiedInstitutionId: "inst_iitd",
    })
    .storage();
  const verifiedDuStudent = testEnv
    .authenticatedContext(BOB_UID, { verified: true, verifiedInstitutionId: "inst_du" })
    .storage();
  const outsiderStudent = testEnv.authenticatedContext(CHARLIE_UID).storage();

  const duResourcePath = `institutions/inst_du/resources/${OFFICIAL_DU_UID}/circular_2026.pdf`;

  await assertSucceeds(uploadSample(officialDuStorage, duResourcePath, "application/pdf", "%PDF-1.4"));
  await assertFails(
    uploadSample(officialIitStorage, `institutions/inst_du/resources/${OFFICIAL_IIT_UID}/spoof.pdf`, "application/pdf")
  );
  await assertSucceeds(verifiedDuStudent.ref(duResourcePath).getMetadata());
  await assertFails(outsiderStudent.ref(duResourcePath).getMetadata());

  // R4-Storage: Revoke Bob & DU official in Firestore while they STILL carry stale JWT claims!
  await seedAuthoritativeUser(BOB_UID, {
    approvedVerificationStatus: "Unverified",
    approvedRole: "Unassigned",
    verifiedInstitutionId: "",
  });
  await seedAuthoritativeUser(OFFICIAL_DU_UID, {
    approvedVerificationStatus: "Unverified",
    approvedRole: "Unassigned",
    verifiedInstitutionId: "",
  });

  // Stale JWT claims MUST immediately fail on both read and upload!
  await assertFails(verifiedDuStudent.ref(duResourcePath).getMetadata());
  await assertFails(
    uploadSample(officialDuStorage, `institutions/inst_du/resources/${OFFICIAL_DU_UID}/stale_upload.pdf`, "application/pdf")
  );
});

test("S4 & R5-Storage. Private verification docs enforce least-privilege verificationReviewer role (blanket admin denied) and block arbitrary uploads", async () => {
  const aliceStorage = testEnv.authenticatedContext(ALICE_UID).storage();
  const bobStorage = testEnv.authenticatedContext(BOB_UID).storage();
  const globalAdminOnlyStorage = testEnv.authenticatedContext(ADMIN_UID, { admin: true }).storage();
  const verificationReviewerStorage = testEnv
    .authenticatedContext(VERIFICATION_REVIEWER_UID, { verificationReviewer: true })
    .storage();

  const verPath = `verificationDocuments/${ALICE_UID}/student_id.pdf`;
  await assertSucceeds(uploadSample(aliceStorage, verPath, "application/pdf", "%PDF-1.4"));
  await assertSucceeds(aliceStorage.ref(verPath).getMetadata());

  // Scoped verificationReviewer CAN inspect verification doc; blanket global admin without verificationReviewer CANNOT!
  await assertSucceeds(verificationReviewerStorage.ref(verPath).getMetadata());
  await assertFails(globalAdminOnlyStorage.ref(verPath).getMetadata());

  // Bob MUST NOT read or upload to Alice's verification documents
  await assertFails(bobStorage.ref(verPath).getMetadata());
  await assertFails(uploadSample(bobStorage, `verificationDocuments/${ALICE_UID}/fake.pdf`, "application/pdf"));

  // Disallowed MIME type MUST FAIL
  await assertFails(uploadSample(aliceStorage, `verificationDocuments/${ALICE_UID}/bad.html`, "text/html"));

  // Arbitrary uploads to unrelated projects/events MUST FAIL
  await assertFails(uploadSample(bobStorage, `projects/nonexistent_proj/${BOB_UID}/img.jpg`, "image/jpeg"));
  await assertFails(uploadSample(bobStorage, `events/nonexistent_evt/${BOB_UID}/banner.jpg`, "image/jpeg"));
});
