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
const OFFICIAL_DU_UID = "official_du_1";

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

test("S1. Private conversation attachments strictly enforce active conversation membership on read & upload", async () => {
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
  const unauthStorage = testEnv.unauthenticatedContext().storage();

  const filePath = `conversations/${convId}/attachments/${ALICE_UID}/notes.pdf`;

  // Active member Alice can upload; active member Bob can read
  await assertSucceeds(uploadSample(aliceStorage, filePath, "application/pdf", "%PDF-1.4"));
  await assertSucceeds(bobStorage.ref(filePath).getMetadata());

  // Outsider Charlie and unauthenticated user MUST FAIL to read or upload
  await assertFails(charlieStorage.ref(filePath).getMetadata());
  await assertFails(unauthStorage.ref(filePath).getMetadata());
  await assertFails(
    uploadSample(charlieStorage, `conversations/${convId}/attachments/${CHARLIE_UID}/intrude.pdf`, "application/pdf")
  );

  // Removing Bob's active membership immediately revokes attachment read access!
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("conversations")
      .doc(convId)
      .collection("members")
      .doc(BOB_UID)
      .update({ membershipStatus: "removed" });
  });
  await assertFails(bobStorage.ref(filePath).getMetadata());
});

test("S2. Restricted post media enforces parent post visibility, moderationStatus, and author ownership", async () => {
  const now = new Date(Date.now() - 5000);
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

  const aliceStorage = testEnv
    .authenticatedContext(ALICE_UID, { verified: true, verifiedInstitutionId: "inst_du" })
    .storage();
  const bobVerifiedDuStorage = testEnv
    .authenticatedContext(BOB_UID, { verified: true, verifiedInstitutionId: "inst_du" })
    .storage();
  const charlieStorage = testEnv.authenticatedContext(CHARLIE_UID).storage();

  const instPath = `posts/post_inst_only/${ALICE_UID}/demo.jpg`;
  const hiddenPath = `posts/post_hidden/${ALICE_UID}/hidden.jpg`;

  // Author Alice uploads media to her own posts
  await assertSucceeds(uploadSample(aliceStorage, instPath, "image/jpeg"));
  await assertSucceeds(uploadSample(aliceStorage, hiddenPath, "image/jpeg"));

  // Charlie cannot upload to Alice's post or unrelated nonexistent post!
  await assertFails(uploadSample(charlieStorage, `posts/post_inst_only/${CHARLIE_UID}/hijack.jpg`, "image/jpeg"));
  await assertFails(uploadSample(charlieStorage, `posts/nonexistent_post/${CHARLIE_UID}/spam.jpg`, "image/jpeg"));

  // Verified DU member Bob CAN read inst_du post media; unverified Charlie CANNOT!
  await assertSucceeds(bobVerifiedDuStorage.ref(instPath).getMetadata());
  await assertFails(charlieStorage.ref(instPath).getMetadata());

  // Hidden/moderated post media CANNOT be read by Bob or Charlie!
  await assertFails(bobVerifiedDuStorage.ref(hiddenPath).getMetadata());
  await assertFails(charlieStorage.ref(hiddenPath).getMetadata());
});

test("S3. Institutional resources require verified institution membership to read and scoped official publisher to upload", async () => {
  const officialDuStorage = testEnv
    .authenticatedContext(OFFICIAL_DU_UID, {
      verified: true,
      approvedRole: "Placement Cell",
      verifiedInstitutionId: "inst_du",
    })
    .storage();
  const officialIitStorage = testEnv
    .authenticatedContext("official_iit_1", {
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

  // DU official uploads successfully
  await assertSucceeds(uploadSample(officialDuStorage, duResourcePath, "application/pdf", "%PDF-1.4"));

  // IIT official CANNOT upload into inst_du resources!
  await assertFails(
    uploadSample(officialIitStorage, `institutions/inst_du/resources/official_iit_1/spoof.pdf`, "application/pdf")
  );

  // Verified DU student CAN read; unverified outsider CANNOT!
  await assertSucceeds(verifiedDuStudent.ref(duResourcePath).getMetadata());
  await assertFails(outsiderStudent.ref(duResourcePath).getMetadata());
});

test("S4. Private verification documents and arbitrary project/event uploads are strictly protected", async () => {
  const aliceStorage = testEnv.authenticatedContext(ALICE_UID).storage();
  const bobStorage = testEnv.authenticatedContext(BOB_UID).storage();
  const adminStorage = testEnv.authenticatedContext(ADMIN_UID, { admin: true }).storage();

  const verPath = `verificationDocuments/${ALICE_UID}/student_id.pdf`;
  await assertSucceeds(uploadSample(aliceStorage, verPath, "application/pdf", "%PDF-1.4"));
  await assertSucceeds(aliceStorage.ref(verPath).getMetadata());
  await assertSucceeds(adminStorage.ref(verPath).getMetadata());

  // Bob MUST NOT read or upload to Alice's verification documents
  await assertFails(bobStorage.ref(verPath).getMetadata());
  await assertFails(uploadSample(bobStorage, `verificationDocuments/${ALICE_UID}/fake.pdf`, "application/pdf"));

  // Disallowed MIME type (executable/script) MUST FAIL
  await assertFails(uploadSample(aliceStorage, `verificationDocuments/${ALICE_UID}/bad.html`, "text/html"));

  // Arbitrary uploads to unrelated projects/events MUST FAIL
  await assertFails(uploadSample(bobStorage, `projects/nonexistent_proj/${BOB_UID}/img.jpg`, "image/jpeg"));
  await assertFails(uploadSample(bobStorage, `events/nonexistent_evt/${BOB_UID}/banner.jpg`, "image/jpeg"));
});
