/**
 * CollTalk Phase 6 Multi-Role Acceptance Test Suite (Firestore + Storage Emulator + Handlers)
 *
 * Tests real institutional workflows using 4 distinct roles:
 *   1. Student (verified member of inst_staging_alpha)
 *   2. Institution Administrator (verified Institution Representative of inst_staging_alpha)
 *   3. Unauthorized Outsider (unverified user / non-member)
 *   4. Authorized Faculty / Club Representative (verified Faculty or Researcher of inst_staging_alpha)
 *
 * NOTE: Uses fictional staging institution IDs (`inst_staging_alpha`, `inst_staging_beta`)
 * and never claims any real university partnership.
 */

const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("fs");
const path = require("path");
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require("@firebase/rules-unit-testing");
const Timestamp = { now: () => new Date() };
const {
  validateAnonymousHelpText,
  matchesVerifiedInstitutionDomain,
  verifyInstitutionalEmailHandler,
  institutionAdminReviewMemberHandler,
  submitAnonymousQuestionHandler,
} = require("./functions/handlers");

const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const [fsHost, fsPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const [stHost, stPortStr] = (process.env.FIREBASE_STORAGE_EMULATOR_HOST || "127.0.0.1:9199").split(":");
const INST_ALPHA = "inst_staging_alpha";
const INST_BETA = "inst_staging_beta";

const STUDENT_UID = "p6_student_1";
const INST_ADMIN_UID = "p6_inst_admin_1";
const OUTSIDER_UID = "p6_outsider_1";
const FACULTY_CLUB_UID = "p6_faculty_club_1";
const OTHER_INST_ADMIN_UID = "p6_beta_admin_1";
const MODERATOR_UID = "p6_moderator_1";

let testEnv;

async function seedAuthoritativeUser(uid, data) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(uid).set({
      userId: uid,
      accountStatus: "active",
      approvedVerificationStatus: "Unverified",
      approvedRole: "Unassigned",
      verifiedInstitutionId: "",
      ...data,
    });
  });
}

async function seedBaseFixture() {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("institutions").doc(INST_ALPHA).set({
      name: "Staging Alpha Institute of Technology",
      country: "India",
      city: "Staging City",
      verifiedDomains: ["staging-alpha.edu.example"],
      status: "active",
      verified: true,
    });
    await db.collection("institutions").doc(INST_BETA).set({
      name: "Staging Beta College",
      country: "India",
      verifiedDomains: ["staging-beta.edu.example"],
      status: "active",
      verified: true,
    });
  });

  await seedAuthoritativeUser(STUDENT_UID, {
    approvedVerificationStatus: "Verified",
    approvedRole: "College Student",
    verifiedInstitutionId: INST_ALPHA,
  });
  await seedAuthoritativeUser(INST_ADMIN_UID, {
    approvedVerificationStatus: "Verified",
    approvedRole: "Institution Representative",
    verifiedInstitutionId: INST_ALPHA,
  });
  await seedAuthoritativeUser(OUTSIDER_UID, {
    approvedVerificationStatus: "Unverified",
    approvedRole: "Unassigned",
    verifiedInstitutionId: "",
  });
  await seedAuthoritativeUser(FACULTY_CLUB_UID, {
    approvedVerificationStatus: "Verified",
    approvedRole: "Faculty or Researcher",
    verifiedInstitutionId: INST_ALPHA,
  });
  await seedAuthoritativeUser(OTHER_INST_ADMIN_UID, {
    approvedVerificationStatus: "Verified",
    approvedRole: "Institution Representative",
    verifiedInstitutionId: INST_BETA,
  });
}

async function uploadBytes(storage, objectPath, contentType, body = "%PDF-1.4 sample") {
  const ref = storage.ref(objectPath);
  return ref.putString(body, "raw", { contentType });
}

test.before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: fs.readFileSync(path.join(__dirname, "firestore.rules"), "utf8"),
      host: fsHost,
      port: parseInt(fsPortStr, 10),
    },
    storage: {
      rules: fs.readFileSync(path.join(__dirname, "storage.rules"), "utf8"),
      host: stHost,
      port: parseInt(stPortStr, 10),
    },
  });
});

test.after(async () => {
  await testEnv.cleanup();
});

test.beforeEach(async () => {
  await testEnv.clearFirestore();
  await testEnv.clearStorage();
  await seedBaseFixture();
});

test("T6.1 Institution addition request works without ever auto-creating a verified institution", async () => {
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const studentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();

  // Outsider can submit an addition request (must be pending)
  await assertSucceeds(
    outsiderDb.collection("institutionAdditionRequests").doc("req_new_1").set({
      requesterUid: OUTSIDER_UID,
      requesterName: "Test User",
      country: "India",
      institutionName: "Unlisted Staging University",
      officialDomain: "unlisted.edu.example",
      status: "pending",
      createdAt: Timestamp.now(),
    })
  );

  // Outsider CANNOT submit pre-approved request or create a verified institution directly
  await assertFails(
    outsiderDb.collection("institutionAdditionRequests").doc("req_spoof").set({
      requesterUid: OUTSIDER_UID,
      country: "India",
      institutionName: "Spoofed University",
      status: "approved",
      createdAt: Timestamp.now(),
    })
  );
  await assertFails(
    studentDb.collection("institutions").doc("inst_self_made").set({
      name: "Self Verified University",
      verified: true,
    })
  );
});

test("T6.2 Official Layer publishing enforces strict 4-role boundaries across institutions", async () => {
  const studentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();
  const adminDb = testEnv.authenticatedContext(INST_ADMIN_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const facultyDb = testEnv.authenticatedContext(FACULTY_CLUB_UID).firestore();
  const betaAdminDb = testEnv.authenticatedContext(OTHER_INST_ADMIN_UID).firestore();

  const makeNotice = (uid, instId, headline) => ({
    institutionId: instId,
    institutionName: "Staging Alpha Institute",
    publisherUid: uid,
    publisherName: "Authorized Office",
    headline,
    body: "Official schedule published for registered campus members.",
    category: "Exam Notice",
    audience: "All Students",
    priority: "urgent",
    pinned: true,
    visibility: "institution",
    createdAt: Timestamp.now(),
  });

  // Institution Admin & Authorized Faculty CAN publish official notices for INST_ALPHA
  await assertSucceeds(adminDb.collection("officialAnnouncements").doc("ann_admin_1").set(makeNotice(INST_ADMIN_UID, INST_ALPHA, "End-Sem Timetable Released")));
  await assertSucceeds(facultyDb.collection("officialAnnouncements").doc("ann_fac_1").set(makeNotice(FACULTY_CLUB_UID, INST_ALPHA, "Research Colloquium Circular")));

  // Student, Unauthorized Outsider, and Cross-Institution Admin are STRICTLY DENIED
  await assertFails(studentDb.collection("officialAnnouncements").doc("ann_stu_spoof").set(makeNotice(STUDENT_UID, INST_ALPHA, "Fake Student Circular")));
  await assertFails(outsiderDb.collection("officialAnnouncements").doc("ann_out_spoof").set(makeNotice(OUTSIDER_UID, INST_ALPHA, "Outsider Spoof")));
  await assertFails(betaAdminDb.collection("officialAnnouncements").doc("ann_beta_spoof").set(makeNotice(OTHER_INST_ADMIN_UID, INST_ALPHA, "Cross-Institution Spoof")));

  // Verified Student CAN read institution-scoped announcement; Unauthorized Outsider CANNOT
  await assertSucceeds(studentDb.collection("officialAnnouncements").doc("ann_admin_1").get());
  await assertFails(outsiderDb.collection("officialAnnouncements").doc("ann_admin_1").get());
});

test("T6.3 Communities enforce institution_only verification, private invite/request gating, and member-only resources", async () => {
  const studentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const facultyDb = testEnv.authenticatedContext(FACULTY_CLUB_UID).firestore();

  // Faculty creates institution_only community and private community
  await assertSucceeds(
    facultyDb.collection("communities").doc("comm_campus_cs").set({
      name: "CS Systems Group",
      description: "Verified campus CS students",
      category: "Academic",
      department: "CSE",
      joinPolicy: "institution_only",
      institutionId: INST_ALPHA,
      createdBy: FACULTY_CLUB_UID,
      createdAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    facultyDb.collection("communities").doc("comm_private_lab").set({
      name: "Robotics Lab Cohort",
      joinPolicy: "private",
      institutionId: INST_ALPHA,
      createdBy: FACULTY_CLUB_UID,
      createdAt: Timestamp.now(),
    })
  );

  // Verified Student CAN join institution_only community; Outsider CANNOT
  await assertSucceeds(
    studentDb.collection("communities").doc("comm_campus_cs").collection("members").doc(STUDENT_UID).set({
      uid: STUDENT_UID,
      role: "member",
      membershipStatus: "active",
      joinedAt: Timestamp.now(),
    })
  );
  await assertFails(
    outsiderDb.collection("communities").doc("comm_campus_cs").collection("members").doc(OUTSIDER_UID).set({
      uid: OUTSIDER_UID,
      role: "member",
      membershipStatus: "active",
      joinedAt: Timestamp.now(),
    })
  );

  // Private community: direct self-join DENIED, joinRequest ALLOWED, invitation unlocks join!
  await assertFails(
    studentDb.collection("communities").doc("comm_private_lab").collection("members").doc(STUDENT_UID).set({
      uid: STUDENT_UID,
      role: "member",
      membershipStatus: "active",
      joinedAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    studentDb.collection("communities").doc("comm_private_lab").collection("joinRequests").doc(STUDENT_UID).set({
      requesterUid: STUDENT_UID,
      requesterName: "Student One",
      note: "Applying for lab cohort",
      status: "pending",
      createdAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    facultyDb.collection("communities").doc("comm_private_lab").collection("invitations").doc(STUDENT_UID).set({
      inviteeUid: STUDENT_UID,
      invitedBy: FACULTY_CLUB_UID,
      status: "pending",
      createdAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    studentDb.collection("communities").doc("comm_private_lab").collection("members").doc(STUDENT_UID).set({
      uid: STUDENT_UID,
      role: "member",
      membershipStatus: "active",
      joinedAt: Timestamp.now(),
    })
  );
});

test("T6.4 Clubs & Event Hub enforce club approval, recruitment, real registrations, and organizer-only attendance marking", async () => {
  const studentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();
  const adminDb = testEnv.authenticatedContext(INST_ADMIN_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const facultyDb = testEnv.authenticatedContext(FACULTY_CLUB_UID).firestore();

  // Verified Student can propose a pending club, CANNOT self-approve
  await assertFails(
    studentDb.collection("clubs").doc("club_spoof").set({
      name: "Self Approved Club",
      institutionId: INST_ALPHA,
      approvalStatus: "approved",
      createdBy: STUDENT_UID,
      createdAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    studentDb.collection("clubs").doc("club_robotics").set({
      name: "Staging Robotics Society",
      institutionId: INST_ALPHA,
      approvalStatus: "pending",
      leaderUids: [STUDENT_UID, FACULTY_CLUB_UID],
      recruiting: true,
      createdBy: STUDENT_UID,
      createdAt: Timestamp.now(),
    })
  );
  // Institution Admin approves club; Outsider CANNOT approve
  await assertFails(outsiderDb.collection("clubs").doc("club_robotics").update({ approvalStatus: "approved" }));
  await assertSucceeds(adminDb.collection("clubs").doc("club_robotics").update({ approvalStatus: "approved" }));

  // Faculty creates campus event; Student registers; Student CANNOT forge attendance; Organizer CAN mark attended
  await assertSucceeds(
    facultyDb.collection("events").doc("evt_symposium").set({
      title: "Annual Systems Symposium",
      institutionId: INST_ALPHA,
      organizerUid: FACULTY_CLUB_UID,
      visibility: "institution",
      status: "published",
      createdAt: Timestamp.now(),
    })
  );
  await assertFails(outsiderDb.collection("events").doc("evt_symposium").get());
  await assertSucceeds(
    studentDb.collection("events").doc("evt_symposium").collection("registrations").doc(STUDENT_UID).set({
      applicantId: STUDENT_UID,
      applicantName: "Student One",
      status: "registered",
      attendanceStatus: "registered",
      createdAt: Timestamp.now(),
    })
  );
  await assertFails(
    studentDb.collection("events").doc("evt_symposium").collection("registrations").doc(STUDENT_UID).update({
      attendanceStatus: "attended",
    })
  );
  await assertSucceeds(
    facultyDb.collection("events").doc("evt_symposium").collection("registrations").doc(STUDENT_UID).update({
      attendanceStatus: "attended",
      checkedInAt: Timestamp.now(),
    })
  );
});

test("T6.5 Academic Resources enforce Firestore + Storage campus scoping and IMMEDIATE revocation", async () => {
  const studentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  // Give student a stale JWT claim to prove rules check authoritative Firestore state, NOT stale claims!
  const studentStorage = testEnv
    .authenticatedContext(STUDENT_UID, { verified: true, verifiedInstitutionId: INST_ALPHA })
    .storage();
  const outsiderStorage = testEnv.authenticatedContext(OUTSIDER_UID).storage();

  const resStoragePath = `academicResources/${INST_ALPHA}/res_os_notes/os_unit1.pdf`;

  // Verified Student CAN upload & read campus academic resource in Storage + Firestore
  await assertSucceeds(uploadBytes(studentStorage, resStoragePath, "application/pdf"));
  await assertSucceeds(studentStorage.ref(resStoragePath).getMetadata());
  await assertSucceeds(
    studentDb.collection("academicResources").doc("res_os_notes").set({
      uploaderId: STUDENT_UID,
      title: "Operating Systems Unit 1 Notes",
      subject: "Operating Systems",
      department: "CSE",
      resourceType: "notes",
      institutionId: INST_ALPHA,
      visibility: "institution",
      storagePath: resStoragePath,
      createdAt: Timestamp.now(),
    })
  );

  // Unauthorized Outsider is DENIED on both Firestore and Storage
  await assertFails(outsiderDb.collection("academicResources").doc("res_os_notes").get());
  await assertFails(outsiderStorage.ref(resStoragePath).getMetadata());
  await assertFails(uploadBytes(outsiderStorage, `academicResources/${INST_ALPHA}/res_spoof/bad.pdf`, "application/pdf"));

  // REVOKE Student membership in authoritative users/{uid} (simulating Institution Admin revocation)
  await seedAuthoritativeUser(STUDENT_UID, {
    approvedVerificationStatus: "Unverified",
    approvedRole: "Unassigned",
    verifiedInstitutionId: "",
  });

  // Revoked Student is IMMEDIATELY DENIED on Storage download/upload even with stale JWT claims!
  await assertFails(studentStorage.ref(resStoragePath).getMetadata());
  await assertFails(uploadBytes(studentStorage, `academicResources/${INST_ALPHA}/res_stale/notes.pdf`, "application/pdf"));
});

test("T6.6 Accountable Anonymous Help isolates author identity from ordinary users while allowing moderation accountability", async () => {
  const studentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();
  const facultyDb = testEnv.authenticatedContext(FACULTY_CLUB_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const moderatorDb = testEnv.authenticatedContext(MODERATOR_UID, { moderator: true }).firestore();

  // Public anonymousQuestions doc MUST reject authorUid or authorName
  await assertFails(
    studentDb.collection("anonymousQuestions").doc("aq_bad").set({
      authorUid: STUDENT_UID,
      category: "Academics",
      question: "Should never store authorUid on public doc!",
      moderationStatus: "active",
      createdAt: Timestamp.now(),
    })
  );

  // Proper two-collection accountable write succeeds
  await assertSucceeds(
    studentDb.collection("anonymousQuestions").doc("aq_1").set({
      institutionId: INST_ALPHA,
      category: "Exams",
      title: "Compiler Design Prep",
      question: "How should we structure LR(1) parsing tables for final exams?",
      answerCount: 0,
      helpfulCount: 0,
      moderationStatus: "active",
      createdAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    studentDb.collection("anonymousQuestionAuthors").doc("aq_1").set({
      questionId: "aq_1",
      authorUid: STUDENT_UID,
      institutionId: INST_ALPHA,
      createdAt: Timestamp.now(),
    })
  );

  // Ordinary users (student, faculty, outsider) CAN read public question, CANNOT read locked author map
  await assertSucceeds(facultyDb.collection("anonymousQuestions").doc("aq_1").get());
  await assertFails(facultyDb.collection("anonymousQuestionAuthors").doc("aq_1").get());
  await assertFails(outsiderDb.collection("anonymousQuestionAuthors").doc("aq_1").get());
  await assertFails(studentDb.collection("anonymousQuestionAuthors").doc("aq_1").get());

  // Authorized Moderator CAN read locked author map for abuse investigation
  const authorSnap = await assertSucceeds(moderatorDb.collection("anonymousQuestionAuthors").doc("aq_1").get());
  assert.equal(authorSnap.data().authorUid, STUDENT_UID);

  // PII & harassment filter validation
  assert.equal(validateAnonymousHelpText("Contact me at leak@staging.edu").valid, false);
  assert.equal(validateAnonymousHelpText("Call +91 99887 76655 for answers").valid, false);
  assert.equal(validateAnonymousHelpText("Let us start doxxing people").valid, false);
  assert.equal(validateAnonymousHelpText("Which textbooks cover operating systems concurrency best?").valid, true);
});

test("T6.7 Institution Administration enforces scoped Institution Representative permissions and Cloud Function handler invariants", async () => {
  const adminDb = testEnv.authenticatedContext(INST_ADMIN_UID).firestore();
  const studentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const betaAdminDb = testEnv.authenticatedContext(OTHER_INST_ADMIN_UID).firestore();

  // Institution Admin creates approved department; Student & Outsider & Beta Admin DENIED
  await assertSucceeds(
    adminDb.collection("institutions").doc(INST_ALPHA).collection("departments").doc("dept_cse").set({
      name: "Department of Computer Science",
      code: "CSE",
      createdBy: INST_ADMIN_UID,
      createdAt: Timestamp.now(),
    })
  );
  await assertFails(
    studentDb.collection("institutions").doc(INST_ALPHA).collection("departments").doc("dept_spoof").set({
      name: "Student Created Dept",
      createdBy: STUDENT_UID,
      createdAt: Timestamp.now(),
    })
  );
  await assertFails(
    betaAdminDb.collection("institutions").doc(INST_ALPHA).collection("departments").doc("dept_beta").set({
      name: "Cross Inst Dept",
      createdBy: OTHER_INST_ADMIN_UID,
      createdAt: Timestamp.now(),
    })
  );

  // Scoped Institution Admin CAN review verification requests for INST_ALPHA; Beta Admin & Outsider CANNOT
  await assertSucceeds(
    outsiderDb.collection("verificationRequests").doc("vr_p6_1").set({
      userId: OUTSIDER_UID,
      requestedRole: "College Student",
      requestedInstitutionId: INST_ALPHA,
      institutionalEmail: "newstudent@staging-alpha.edu.example",
      status: "pending_review",
      createdAt: Timestamp.now(),
    })
  );
  await assertSucceeds(adminDb.collection("verificationRequests").doc("vr_p6_1").get());
  await assertFails(betaAdminDb.collection("verificationRequests").doc("vr_p6_1").get());
  await assertFails(studentDb.collection("verificationRequests").doc("vr_p6_1").get());

  // Institution Admin CAN resolve institution-scoped report; Student & Outsider CANNOT
  await assertSucceeds(
    studentDb.collection("reports").doc("rep_inst_1").set({
      reporterId: STUDENT_UID,
      targetType: "academic_resource",
      targetId: "res_bad_1",
      institutionId: INST_ALPHA,
      reason: "Outdated syllabus PDF uploaded in wrong course",
      status: "open",
      createdAt: Timestamp.now(),
    })
  );
  await assertFails(studentDb.collection("reports").doc("rep_inst_1").update({ status: "resolved" }));
  await assertFails(betaAdminDb.collection("reports").doc("rep_inst_1").get());
  await assertSucceeds(
    adminDb.collection("reports").doc("rep_inst_1").update({
      status: "resolved",
      moderatorNote: "Removed outdated file",
      resolvedBy: INST_ADMIN_UID,
      resolvedAt: Timestamp.now(),
    })
  );

  // Pure handler verification: domain matching + role escalation guard
  assert.equal(matchesVerifiedInstitutionDomain("alice@staging-alpha.edu.example", ["staging-alpha.edu.example"]), true);
  assert.equal(matchesVerifiedInstitutionDomain("alice@evil-staging-alpha.edu.example", ["staging-alpha.edu.example"]), false);

  // Verify handlers export cleanly and reject unverified email or unauthorized actor
  await assert.rejects(
    () =>
      verifyInstitutionalEmailHandler({
        db: {},
        FieldValue: { serverTimestamp: () => "TS" },
        callerUid: OUTSIDER_UID,
        callerEmail: "outsider@staging-alpha.edu.example",
        callerEmailVerified: false,
        institutionId: INST_ALPHA,
        requestedRole: "College Student",
      }),
    /failed-precondition/
  );
  await assert.rejects(
    () =>
      verifyInstitutionalEmailHandler({
        db: {},
        FieldValue: { serverTimestamp: () => "TS" },
        callerUid: OUTSIDER_UID,
        callerEmail: "outsider@staging-alpha.edu.example",
        callerEmailVerified: true,
        institutionId: INST_ALPHA,
        requestedRole: "Institution Representative",
      }),
    /permission-denied/
  );
  assert.equal(typeof institutionAdminReviewMemberHandler, "function");
  assert.equal(typeof submitAnonymousQuestionHandler, "function");
});
