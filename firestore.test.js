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

function validProfile(uid, ts) {
  return {
    userId: uid,
    fullName: "Aarav Sharma",
    username: "student.research",
    role: "College Student",
    institution: "University of Delhi",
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
    themeMode: "system",
    onboardingCompleted: true,
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated users cannot read or write profiles, messages, posts, or records", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 2000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID, now)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("messages").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("posts").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("records").get());
});

test("User profile creation, partial updates, self-verification prevention, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Valid create succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID, created))
  );

  // Self-assigning Verified badge must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      verificationStatus: "Verified",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Valid partial update (bio + Pending Verification + dark theme) succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      bio: "3D Reconstruction & Monocular Depth Researcher",
      verificationStatus: "Pending Verification",
      themeMode: "dark",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Ghost field injection fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Immutable createdAt mutation fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read & write fail
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      bio: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Root users listing is blocked
  await assertFails(aliceDb.collection("users").get());
});

test("Chat messages subcollection mirrors Kotlin writes, queries, updates, and blocks cross-user access", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  // Empty subcollection list succeeds for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").get()
  );

  // Valid message create (no @DocumentId `id` field)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_1").set({
      userId: ALICE_UID,
      conversationId: "conv_terravue",
      senderName: "Aarav Sharma",
      text: "Great! Let's test the camera calibration pipeline together.",
      fromSelf: true,
      attachmentType: "none",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject extra `id` field on create
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_2").set({
      id: "msg_2",
      userId: ALICE_UID,
      conversationId: "conv_terravue",
      senderName: "Aarav Sharma",
      text: "Extra ID",
      fromSelf: true,
      attachmentType: "none",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reaction update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_1").update({
      reaction: "👍",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_future").set({
      userId: ALICE_UID,
      conversationId: "conv_terravue",
      senderName: "Aarav Sharma",
      text: "Future message",
      fromSelf: true,
      attachmentType: "none",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Cross-user access denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("messages").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_1").get());
});

test("Social posts and activity records enforce schema and ownership", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("posts").doc("post_1").set({
      userId: ALICE_UID,
      authorName: "Aarav Sharma",
      authorHandle: "student.research",
      institution: "University of Delhi",
      category: "Projects",
      caption: "Completed monocular depth calibration for TerraVue!",
      mediaKey: "terravue",
      repoLink: "https://github.com/student-research/terravue",
      skills: ["Python", "PyTorch"],
      likesCount: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("records").doc("rec_1").set({
      userId: ALICE_UID,
      recordType: "opportunity_application",
      targetId: "opp_cv_intern",
      title: "Computer Vision Research Intern",
      subtitle: "Research Laboratory",
      category: "Research",
      status: "Submitted (Demo)",
      notes: "Applied with TerraVue portfolio",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Invalid recordType rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("records").doc("rec_bad").set({
      userId: ALICE_UID,
      recordType: "admin_override",
      targetId: "x",
      title: "Bad",
      status: "Active",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Cross-user access blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("posts").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("records").get());
});
