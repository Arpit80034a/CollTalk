/**
 * CollTalk Phase 7 Career Hub & Collaboration Backend Acceptance Test Suite
 * Tests CAREER-01 through CAREER-15 against live Firestore + Storage Emulators
 * and Phase 7 Cloud Functions handlers.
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
  CAREER_OPPORTUNITY_TYPES,
  ALUMNI_OUTREACH_DAILY_CAP,
  validateApplicationStatusTransition,
  notifyApplicationStatusChangeHandler,
  sendAlumniNetworkingRequestHandler,
  reviewProjectApplicationHandler,
} = require("./functions/handlers");

const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const [fsHost, fsPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const [stHost, stPortStr] = (process.env.FIREBASE_STORAGE_EMULATOR_HOST || "127.0.0.1:9199").split(":");

const INST_ALPHA = "inst_staging_alpha";
const INST_BETA = "inst_staging_beta";

const STUDENT_UID = "p7_student_1";
const STUDENT_2_UID = "p7_student_2";
const OTHER_INST_STUDENT_UID = "p7_beta_student_1";
const UNVERIFIED_UID = "p7_unverified_1";
const RECRUITER_UID = "p7_recruiter_1";
const PLACEMENT_CELL_UID = "p7_placement_cell_1";
const ALUMNI_UID = "p7_alumni_1";
const MENTOR_UID = "p7_mentor_1";
const PROJECT_OWNER_UID = "p7_proj_owner_1";
const SPONSOR_UID = "p7_sponsor_1";
const CLUB_LEAD_UID = "p7_club_lead_1";
const ADMIN_UID = "p7_admin_1";

let testEnv;

async function seedUser(uid, data) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(uid).set({
      userId: uid,
      fullName: data.fullName || uid,
      accountStatus: "active",
      approvedVerificationStatus: "Unverified",
      approvedRole: "Unassigned",
      verifiedInstitutionId: "",
      ...data,
    });
  });
}

async function seedCareerFixture() {
  await seedUser(STUDENT_UID, {
    fullName: "Aarav Student",
    approvedVerificationStatus: "Verified",
    approvedRole: "Student",
    verifiedInstitutionId: INST_ALPHA,
  });
  await seedUser(STUDENT_2_UID, {
    fullName: "Meera Peer",
    approvedVerificationStatus: "Verified",
    approvedRole: "Student",
    verifiedInstitutionId: INST_ALPHA,
  });
  await seedUser(OTHER_INST_STUDENT_UID, {
    fullName: "Beta Student",
    approvedVerificationStatus: "Verified",
    approvedRole: "Student",
    verifiedInstitutionId: INST_BETA,
  });
  await seedUser(UNVERIFIED_UID, {
    fullName: "Unverified User",
    approvedVerificationStatus: "Unverified",
    approvedRole: "Unassigned",
    verifiedInstitutionId: "",
  });
  await seedUser(RECRUITER_UID, {
    fullName: "Verified Recruiter",
    approvedVerificationStatus: "Verified",
    approvedRole: "Recruiter",
    verifiedInstitutionId: "",
  });
  await seedUser(PLACEMENT_CELL_UID, {
    fullName: "Alpha Placement Cell",
    approvedVerificationStatus: "Verified",
    approvedRole: "Institution Representative",
    verifiedInstitutionId: INST_ALPHA,
  });
  await seedUser(ALUMNI_UID, {
    fullName: "Neha Alumni",
    approvedVerificationStatus: "Verified",
    approvedRole: "Alumni",
    verifiedInstitutionId: INST_ALPHA,
  });
  await seedUser(MENTOR_UID, {
    fullName: "Dr. Vikram Mentor",
    approvedVerificationStatus: "Verified",
    approvedRole: "Faculty",
    verifiedInstitutionId: INST_ALPHA,
  });
  await seedUser(PROJECT_OWNER_UID, {
    fullName: "Rohan Project Lead",
    approvedVerificationStatus: "Verified",
    approvedRole: "Student",
    verifiedInstitutionId: INST_ALPHA,
  });
  await seedUser(SPONSOR_UID, {
    fullName: "Nova Tech Sponsor",
    approvedVerificationStatus: "Verified",
    approvedRole: "Sponsor",
    verifiedInstitutionId: "",
  });
  await seedUser(CLUB_LEAD_UID, {
    fullName: "Kiran Robotics Lead",
    approvedVerificationStatus: "Verified",
    approvedRole: "Student",
    verifiedInstitutionId: INST_ALPHA,
  });
  await seedUser(ADMIN_UID, {
    fullName: "Platform Admin",
    approvedVerificationStatus: "Verified",
    approvedRole: "Admin",
    verifiedInstitutionId: INST_ALPHA,
  });

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("clubs").doc("club_robotics_alpha").set({
      name: "Alpha Robotics Society",
      institutionId: INST_ALPHA,
      approvalStatus: "approved",
      studentLeadUid: CLUB_LEAD_UID,
      facultyCoordinatorUid: MENTOR_UID,
      leaderUids: [CLUB_LEAD_UID],
      status: "active",
      createdAt: Timestamp.now(),
    });
    await db.collection("sponsors").doc("sponsor_nova").set({
      name: "Nova Cloud Foundation",
      ownerUid: SPONSOR_UID,
      industry: "Cloud Computing",
      geographicScope: "National",
      sponsorshipInterests: ["Hackathons", "Robotics"],
      eligibleEvents: "University Hackathons",
      verified: true,
      status: "active",
      createdAt: Timestamp.now(),
    });
    await db.collection("publicProfiles").doc(ALUMNI_UID).set({
      uid: ALUMNI_UID,
      displayName: "Neha Alumni",
      username: "neha.alum",
      usernameLower: "neha.alum",
      approvedVerificationStatus: "Verified",
      approvedRole: "Alumni",
      verifiedInstitutionId: INST_ALPHA,
      discoverable: true,
      accountStatus: "active",
      mentorshipAvailable: true,
      messagingAvailability: "everyone",
      updatedAt: Timestamp.now(),
    });
  });
}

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

test.beforeEach(async () => {
  await testEnv.clearFirestore();
  await seedCareerFixture();
});

test.after(async () => {
  if (testEnv) await testEnv.cleanup();
});

test("CAREER-01: Authorized publishers publish verified opportunities across all 9 types; unverified/student denied", async () => {
  assert.equal(CAREER_OPPORTUNITY_TYPES.length, 9);
  const recruiterDb = testEnv.authenticatedContext(RECRUITER_UID).firestore();
  const studentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();

  for (const oppType of CAREER_OPPORTUNITY_TYPES) {
    await assertSucceeds(
      recruiterDb.collection("opportunities").doc(`opp_${oppType}`).set({
        publisherUid: RECRUITER_UID,
        publisherName: "Verified Recruiter",
        institutionId: "",
        title: `Verified ${oppType} Opening`,
        organization: "Staging Org",
        type: oppType,
        description: "Legitimate verified listing.",
        eligibility: "All eligible undergraduates",
        skills: ["Kotlin", "Systems"],
        location: "Bengaluru",
        workMode: "hybrid",
        deadline: "2026-12-31",
        compensation: "Stipend",
        officialSourceUrl: "",
        applicationMethod: "internal",
        verificationStatus: "verified",
        publicationStatus: "published",
        status: "published",
        createdAt: Timestamp.now(),
        updatedAt: Timestamp.now(),
      })
    );
  }

  // Regular verified student CANNOT publish verified opportunities
  await assertFails(
    studentDb.collection("opportunities").doc("opp_forged_student").set({
      publisherUid: STUDENT_UID,
      institutionId: INST_ALPHA,
      title: "Fake Internship",
      organization: "Forged Corp",
      type: "internship",
      applicationMethod: "internal",
      verificationStatus: "verified",
      publicationStatus: "published",
      createdAt: Timestamp.now(),
    })
  );
});

test("CAREER-02: External opportunity requires legitimate HTTPS officialSourceUrl", async () => {
  const recruiterDb = testEnv.authenticatedContext(RECRUITER_UID).firestore();

  // Missing officialSourceUrl -> denied
  await assertFails(
    recruiterDb.collection("opportunities").doc("opp_ext_missing").set({
      publisherUid: RECRUITER_UID,
      institutionId: "",
      title: "External Fellowship",
      organization: "Research Org",
      type: "fellowship",
      applicationMethod: "external",
      officialSourceUrl: "",
      verificationStatus: "verified",
      publicationStatus: "published",
      createdAt: Timestamp.now(),
    })
  );

  // Non-HTTPS URL -> denied
  await assertFails(
    recruiterDb.collection("opportunities").doc("opp_ext_http").set({
      publisherUid: RECRUITER_UID,
      institutionId: "",
      title: "External Fellowship",
      organization: "Research Org",
      type: "fellowship",
      applicationMethod: "external",
      officialSourceUrl: "http://insecure.example.org/apply",
      verificationStatus: "verified",
      publicationStatus: "published",
      createdAt: Timestamp.now(),
    })
  );

  // Valid HTTPS URL -> allowed
  await assertSucceeds(
    recruiterDb.collection("opportunities").doc("opp_ext_https").set({
      publisherUid: RECRUITER_UID,
      institutionId: "",
      title: "External Research Fellowship",
      organization: "Open Science Foundation",
      type: "fellowship",
      applicationMethod: "external",
      officialSourceUrl: "https://openscience.example.org/fellowships/2027",
      verificationStatus: "verified",
      publicationStatus: "published",
      createdAt: Timestamp.now(),
    })
  );
});

test("CAREER-03: Internal application lifecycle (Draft -> Submitted -> Under Review -> Shortlisted -> Accepted) + notification + self-approval blocked", async () => {
  const recruiterDb = testEnv.authenticatedContext(RECRUITER_UID).firestore();
  const studentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();

  await assertSucceeds(
    recruiterDb.collection("opportunities").doc("opp_internal_1").set({
      publisherUid: RECRUITER_UID,
      institutionId: "",
      title: "Android Systems Intern",
      organization: "Nova Labs",
      type: "internship",
      applicationMethod: "internal",
      verificationStatus: "verified",
      publicationStatus: "published",
      createdAt: Timestamp.now(),
    })
  );

  const appRefStudent = studentDb.collection("opportunities").doc("opp_internal_1").collection("applications").doc(`app_${STUDENT_UID}`);
  const appRefRecruiter = recruiterDb.collection("opportunities").doc("opp_internal_1").collection("applications").doc(`app_${STUDENT_UID}`);

  // 1. Draft creation
  await assertSucceeds(
    appRefStudent.set({
      applicantId: STUDENT_UID,
      applicantName: "Aarav Student",
      opportunityId: "opp_internal_1",
      opportunityTitle: "Android Systems Intern",
      organization: "Nova Labs",
      coverNote: "Draft note",
      status: "draft",
      statusHistory: [{ status: "draft", actorUid: STUDENT_UID }],
      createdAt: Timestamp.now(),
      updatedAt: Timestamp.now(),
    })
  );

  // 2. Draft -> Submitted by applicant
  await assertSucceeds(
    appRefStudent.update({
      coverNote: "Final cover letter",
      status: "submitted",
      submittedAt: Timestamp.now(),
      statusHistory: [{ status: "draft" }, { status: "submitted" }],
      updatedAt: Timestamp.now(),
    })
  );

  // 3. Applicant CANNOT self-shortlist or self-accept
  await assertFails(
    appRefStudent.update({
      status: "shortlisted",
      updatedAt: Timestamp.now(),
    })
  );
  await assertFails(
    appRefStudent.update({
      status: "accepted",
      updatedAt: Timestamp.now(),
    })
  );

  // 4. Reviewer advances submitted -> under_review -> shortlisted -> accepted
  assert.equal(validateApplicationStatusTransition("submitted", "under_review", "reviewer").valid, true);
  await assertSucceeds(
    appRefRecruiter.update({
      status: "under_review",
      reviewerUid: RECRUITER_UID,
      reviewNote: "Reviewing resume",
      updatedAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    appRefRecruiter.update({
      status: "shortlisted",
      reviewerUid: RECRUITER_UID,
      reviewNote: "Strong Kotlin portfolio",
      updatedAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    appRefRecruiter.update({
      status: "accepted",
      reviewerUid: RECRUITER_UID,
      reviewNote: "Offer extended",
      updatedAt: Timestamp.now(),
    })
  );

  // 5. Verify Cloud Function notification handler delivers real applicant notification
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const res = await notifyApplicationStatusChangeHandler({
      db: ctx.firestore(),
      FieldValue: { serverTimestamp: () => Timestamp.now() },
      opportunityId: "opp_internal_1",
      applicationId: `app_${STUDENT_UID}`,
      beforeStatus: "shortlisted",
      afterData: { applicantId: STUDENT_UID, status: "accepted", opportunityTitle: "Android Systems Intern", organization: "Nova Labs" },
    });
    assert.equal(res.notified, true);
    const notifSnap = await ctx
      .firestore()
      .collection("users")
      .doc(STUDENT_UID)
      .collection("notifications")
      .doc(res.notificationId)
      .get();
    assert.equal(notifSnap.exists, true);
    assert.equal(notifSnap.data().targetType, "opportunity");
  });
});

test("CAREER-04: Application & resume privacy — unrelated user denied reading Firestore doc and Storage resume", async () => {
  const recruiterDb = testEnv.authenticatedContext(RECRUITER_UID).firestore();
  const studentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();
  const peerDb = testEnv.authenticatedContext(STUDENT_2_UID).firestore();

  await assertSucceeds(
    recruiterDb.collection("opportunities").doc("opp_priv_1").set({
      publisherUid: RECRUITER_UID,
      institutionId: "",
      title: "Private Resume Role",
      organization: "Secure Org",
      type: "job",
      applicationMethod: "internal",
      createdAt: Timestamp.now(),
    })
  );
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("opportunityAuth").doc("opp_priv_1").set({
      publisherUid: RECRUITER_UID,
      institutionId: "",
      updatedAt: Timestamp.now(),
    });
  });

  await assertSucceeds(
    studentDb.collection("opportunities").doc("opp_priv_1").collection("applications").doc(`app_${STUDENT_UID}`).set({
      applicantId: STUDENT_UID,
      coverNote: "Confidential submission",
      resumePath: `applications/opp_priv_1/${STUDENT_UID}/resume.pdf`,
      status: "submitted",
      createdAt: Timestamp.now(),
    })
  );

  // Applicant & reviewer can read Firestore doc; unrelated peer DENIED
  await assertSucceeds(studentDb.collection("opportunities").doc("opp_priv_1").collection("applications").doc(`app_${STUDENT_UID}`).get());
  await assertSucceeds(recruiterDb.collection("opportunities").doc("opp_priv_1").collection("applications").doc(`app_${STUDENT_UID}`).get());
  await assertFails(peerDb.collection("opportunities").doc("opp_priv_1").collection("applications").doc(`app_${STUDENT_UID}`).get());

  // Storage: applicant uploads private PDF, applicant & recruiter read, unrelated peer DENIED
  const studentStorage = testEnv.authenticatedContext(STUDENT_UID).storage();
  const recruiterStorage = testEnv.authenticatedContext(RECRUITER_UID).storage();
  const peerStorage = testEnv.authenticatedContext(STUDENT_2_UID).storage();
  const resumePath = `applications/opp_priv_1/${STUDENT_UID}/resume.pdf`;

  await assertSucceeds(
    studentStorage.ref(resumePath).put(Buffer.from("%PDF-1.4 resume"), { contentType: "application/pdf" })
  );
  await assertSucceeds(studentStorage.ref(resumePath).getDownloadURL());
  await assertSucceeds(recruiterStorage.ref(resumePath).getDownloadURL());
  await assertFails(peerStorage.ref(resumePath).getDownloadURL());
});

test("CAREER-05: Applicant withdraws own submitted application; cannot tamper with another applicant", async () => {
  const recruiterDb = testEnv.authenticatedContext(RECRUITER_UID).firestore();
  const studentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();
  const peerDb = testEnv.authenticatedContext(STUDENT_2_UID).firestore();

  await assertSucceeds(
    recruiterDb.collection("opportunities").doc("opp_withdraw_1").set({
      publisherUid: RECRUITER_UID,
      institutionId: "",
      title: "Open Source Grant",
      organization: "OSS Fund",
      type: "open_source",
      applicationMethod: "internal",
      createdAt: Timestamp.now(),
    })
  );
  const appRef = studentDb.collection("opportunities").doc("opp_withdraw_1").collection("applications").doc(`app_${STUDENT_UID}`);
  await assertSucceeds(
    appRef.set({
      applicantId: STUDENT_UID,
      status: "submitted",
      createdAt: Timestamp.now(),
    })
  );

  // Peer cannot withdraw student's application
  await assertFails(
    peerDb.collection("opportunities").doc("opp_withdraw_1").collection("applications").doc(`app_${STUDENT_UID}`).update({
      status: "withdrawn",
      updatedAt: Timestamp.now(),
    })
  );

  // Applicant withdraws cleanly
  await assertSucceeds(
    appRef.update({
      status: "withdrawn",
      updatedAt: Timestamp.now(),
    })
  );
});

test("CAREER-06: Placement Module — institution isolation, verified registration, interview scheduling & selection", async () => {
  const placementDb = testEnv.authenticatedContext(PLACEMENT_CELL_UID).firestore();
  const alphaStudentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();
  const betaStudentDb = testEnv.authenticatedContext(OTHER_INST_STUDENT_UID).firestore();

  await assertSucceeds(
    placementDb.collection("placementDrives").doc("drive_alpha_1").set({
      institutionId: INST_ALPHA,
      institutionName: "Staging Alpha Institute",
      publisherUid: PLACEMENT_CELL_UID,
      title: "2027 Campus Placement Drive",
      role: "Software Engineer",
      companyName: "Aurora Systems",
      companyWebsite: "https://aurora.example.com",
      eligibility: "B.Tech CSE/ECE, CGPA >= 7.5",
      packageRange: "18 LPA",
      scheduleDate: "2026-12-20",
      visibility: "institution",
      status: "open",
      createdAt: Timestamp.now(),
    })
  );

  // Alpha verified student reads & registers
  await assertSucceeds(alphaStudentDb.collection("placementDrives").doc("drive_alpha_1").get());
  await assertSucceeds(
    alphaStudentDb.collection("placementDrives").doc("drive_alpha_1").collection("applications").doc(`papp_${STUDENT_UID}`).set({
      applicantId: STUDENT_UID,
      applicantName: "Aarav Student",
      cgpa: "8.9",
      status: "submitted",
      createdAt: Timestamp.now(),
    })
  );

  // Beta institution student DENIED reading drive or registering or reading alpha applicant PII
  await assertFails(betaStudentDb.collection("placementDrives").doc("drive_alpha_1").get());
  await assertFails(
    betaStudentDb.collection("placementDrives").doc("drive_alpha_1").collection("applications").doc(`papp_${OTHER_INST_STUDENT_UID}`).set({
      applicantId: OTHER_INST_STUDENT_UID,
      cgpa: "9.0",
      status: "submitted",
      createdAt: Timestamp.now(),
    })
  );
  await assertFails(
    betaStudentDb.collection("placementDrives").doc("drive_alpha_1").collection("applications").doc(`papp_${STUDENT_UID}`).get()
  );

  // Placement cell schedules interview and marks selected
  await assertSucceeds(
    placementDb.collection("placementDrives").doc("drive_alpha_1").collection("applications").doc(`papp_${STUDENT_UID}`).update({
      status: "interview_scheduled",
      reviewerUid: PLACEMENT_CELL_UID,
      interviewSlot: "2026-12-20 10:00 AM",
      interviewLocation: "Placement Hall B",
      updatedAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    placementDb.collection("placementDrives").doc("drive_alpha_1").collection("applications").doc(`papp_${STUDENT_UID}`).update({
      status: "selected",
      reviewerUid: PLACEMENT_CELL_UID,
      reviewNote: "Selected for SDE role",
      updatedAt: Timestamp.now(),
    })
  );
});

test("CAREER-07: Alumni networking requests — approved outreach & anti-bulk-messaging 5/24h cap", async () => {
  const studentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();
  const alumniDb = testEnv.authenticatedContext(ALUMNI_UID).firestore();

  await assertSucceeds(
    studentDb.collection("alumniNetworkingRequests").doc("alum_req_1").set({
      senderUid: STUDENT_UID,
      senderName: "Aarav Student",
      alumniUid: ALUMNI_UID,
      alumniName: "Neha Alumni",
      topic: "Distributed Systems Career",
      note: "Hello Neha, I would love advice on backend roles after graduation.",
      status: "pending",
      createdAt: Timestamp.now(),
      updatedAt: Timestamp.now(),
    })
  );

  // Alumni accepts request
  await assertSucceeds(
    alumniDb.collection("alumniNetworkingRequests").doc("alum_req_1").update({
      status: "accepted",
      responseNote: "Happy to chat!",
      updatedAt: Timestamp.now(),
    })
  );

  // Handler enforces daily cap (ALUMNI_OUTREACH_DAILY_CAP = 5)
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const fv = { serverTimestamp: () => Timestamp.now() };
    for (let i = 0; i < ALUMNI_OUTREACH_DAILY_CAP; i++) {
      const res = await sendAlumniNetworkingRequestHandler({
        db,
        FieldValue: fv,
        callerUid: STUDENT_UID,
        alumniUid: ALUMNI_UID,
        topic: `Advice ${i}`,
        note: `Personalized note number ${i} asking for genuine career insights.`,
      });
      assert.equal(res.ok, true);
    }
    // 6th request within 24h MUST fail with resource-exhausted
    await assert.rejects(
      () =>
        sendAlumniNetworkingRequestHandler({
          db,
          FieldValue: fv,
          callerUid: STUDENT_UID,
          alumniUid: ALUMNI_UID,
          topic: "Bulk spam attempt",
          note: "This 6th outreach in 24h must be rejected by anti-bulk-messaging.",
        }),
      (err) => err.httpsCode === "resource-exhausted" || err.code === "resource-exhausted"
    );
  });
});

test("CAREER-08: Mentorship workflow — unaccepted request CANNOT schedule session; accepted request schedules & completes", async () => {
  const studentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();
  const mentorDb = testEnv.authenticatedContext(MENTOR_UID).firestore();

  await assertSucceeds(
    studentDb.collection("mentorshipRequests").doc("mreq_1").set({
      studentId: STUDENT_UID,
      studentName: "Aarav Student",
      mentorId: MENTOR_UID,
      mentorName: "Dr. Vikram Mentor",
      requestType: "mentorship",
      topic: "Research Paper Review",
      message: "Need feedback on my NLP benchmark methodology.",
      preferredSlot: "Thu 5 PM",
      status: "pending",
      createdAt: Timestamp.now(),
      updatedAt: Timestamp.now(),
    })
  );

  // Scheduling session while request is still PENDING -> DENIED (prevents simulated appointments)
  await assertFails(
    studentDb.collection("mentorshipSessions").doc("msess_premature").set({
      studentId: STUDENT_UID,
      mentorId: MENTOR_UID,
      requestId: "mreq_1",
      topic: "Research Paper Review",
      status: "scheduled",
      scheduledAt: Timestamp.now(),
      createdAt: Timestamp.now(),
    })
  );

  // Mentor accepts request
  await assertSucceeds(
    mentorDb.collection("mentorshipRequests").doc("mreq_1").update({
      status: "accepted",
      responseNote: "Let's meet Thursday at 5 PM.",
      updatedAt: Timestamp.now(),
    })
  );

  // Now participant schedules genuine session
  await assertSucceeds(
    mentorDb.collection("mentorshipSessions").doc("msess_real_1").set({
      studentId: STUDENT_UID,
      studentName: "Aarav Student",
      mentorId: MENTOR_UID,
      mentorName: "Dr. Vikram Mentor",
      requestId: "mreq_1",
      topic: "Research Paper Review",
      meetingLink: "https://meet.example.edu/nlp-review",
      status: "scheduled",
      scheduledAt: Timestamp.now(),
      createdAt: Timestamp.now(),
    })
  );

  // Complete session with follow-up resources
  await assertSucceeds(
    mentorDb.collection("mentorshipSessions").doc("msess_real_1").update({
      status: "completed",
      notes: "Reviewed evaluation metrics and baselines.",
      followUpResources: ["https://arxiv.org/abs/2301.00001"],
      updatedAt: Timestamp.now(),
    })
  );
});

test("CAREER-09: Project Marketplace — unauthorized self-enrollment & non-member resource read DENIED", async () => {
  const ownerDb = testEnv.authenticatedContext(PROJECT_OWNER_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(STUDENT_UID).firestore();

  await assertSucceeds(
    ownerDb.collection("projects").doc("proj_ai_1").set({
      ownerId: PROJECT_OWNER_UID,
      ownerName: "Rohan Project Lead",
      title: "Campus Navigation AI",
      category: "AI & ML",
      description: "Accessible indoor routing for campus buildings.",
      objectives: "Ship prototype by end of semester.",
      joinPolicy: "approval_required",
      skills: ["Kotlin", "Python"],
      openRoles: ["Android Developer"],
      linkedConversationId: "grp_proj_ai_1",
      status: "active",
      createdAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    ownerDb.collection("projects").doc("proj_ai_1").collection("members").doc(PROJECT_OWNER_UID).set({
      uid: PROJECT_OWNER_UID,
      displayName: "Rohan Project Lead",
      role: "owner",
      assignedRoleTitle: "Lead",
      joinedAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    ownerDb.collection("projects").doc("proj_ai_1").collection("resources").doc("res_1").set({
      uploaderUid: PROJECT_OWNER_UID,
      uploaderName: "Rohan Project Lead",
      title: "Architecture Spec",
      resourceUrl: "https://docs.example.edu/campus-nav-spec",
      createdAt: Timestamp.now(),
    })
  );

  // Unauthorized self-enrollment DENIED
  await assertFails(
    outsiderDb.collection("projects").doc("proj_ai_1").collection("members").doc(STUDENT_UID).set({
      uid: STUDENT_UID,
      role: "collaborator",
      joinedAt: Timestamp.now(),
    })
  );
  // Non-member reading private project resources DENIED
  await assertFails(
    outsiderDb.collection("projects").doc("proj_ai_1").collection("resources").doc("res_1").get()
  );
});

test("CAREER-10: Project application approval atomically grants project membership & Phase 3 group chat access", async () => {
  const ownerDb = testEnv.authenticatedContext(PROJECT_OWNER_UID).firestore();
  const applicantDb = testEnv.authenticatedContext(STUDENT_UID).firestore();

  // Owner creates linked Phase 3 conversation + project
  await assertSucceeds(
    ownerDb.collection("conversations").doc("grp_proj_team_1").set({
      conversationId: "grp_proj_team_1",
      type: "group",
      title: "Rover Vision · Team",
      createdBy: PROJECT_OWNER_UID,
      memberIds: [PROJECT_OWNER_UID],
      status: "active",
      createdAt: Timestamp.now(),
      updatedAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    ownerDb.collection("conversations").doc("grp_proj_team_1").collection("members").doc(PROJECT_OWNER_UID).set({
      uid: PROJECT_OWNER_UID,
      role: "owner",
      membershipStatus: "active",
      joinedAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    ownerDb.collection("projects").doc("proj_team_1").set({
      ownerId: PROJECT_OWNER_UID,
      title: "Rover Vision",
      category: "Hardware",
      joinPolicy: "approval_required",
      linkedConversationId: "grp_proj_team_1",
      status: "active",
      createdAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    ownerDb.collection("projects").doc("proj_team_1").collection("members").doc(PROJECT_OWNER_UID).set({
      uid: PROJECT_OWNER_UID,
      role: "owner",
      joinedAt: Timestamp.now(),
    })
  );

  // Applicant applies
  await assertSucceeds(
    applicantDb.collection("projects").doc("proj_team_1").collection("applications").doc(`papp_${STUDENT_UID}`).set({
      applicantId: STUDENT_UID,
      applicantName: "Aarav Student",
      role: "Computer Vision Engineer",
      pitch: "Built OpenCV stereo depth pipeline.",
      status: "pending",
      createdAt: Timestamp.now(),
    })
  );

  // Owner approves via trusted reviewProjectApplicationHandler
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const res = await reviewProjectApplicationHandler({
      db,
      mirrorDb: db,
      FieldValue: {
        serverTimestamp: () => Timestamp.now(),
        arrayUnion: (v) => [PROJECT_OWNER_UID, v],
      },
      actorUid: PROJECT_OWNER_UID,
      projectId: "proj_team_1",
      applicationId: `papp_${STUDENT_UID}`,
      decision: "accepted",
      reviewNote: "Welcome aboard!",
    });
    assert.equal(res.ok, true);
  });

  // Newly accepted collaborator can now add milestones, share resources, post updates, AND read linked Phase 3 chat!
  await assertSucceeds(
    applicantDb.collection("projects").doc("proj_team_1").collection("milestones").doc("ms_1").set({
      title: "Calibrate stereo cameras",
      status: "open",
      ownerUid: STUDENT_UID,
      createdAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    applicantDb.collection("projects").doc("proj_team_1").collection("resources").doc("res_cv").set({
      uploaderUid: STUDENT_UID,
      title: "Calibration Script",
      resourceUrl: "https://github.com/example/rover-cv",
      createdAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    applicantDb.collection("projects").doc("proj_team_1").collection("updates").doc("upd_1").set({
      authorUid: STUDENT_UID,
      headline: "Initial calibration complete",
      body: "Depth map accuracy within 2cm.",
      createdAt: Timestamp.now(),
    })
  );
  await assertSucceeds(applicantDb.collection("conversations").doc("grp_proj_team_1").get());
});

test("CAREER-11: Project Storage media & document uploads restricted to authorized project members", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("projects").doc("proj_storage_1").set({
      ownerId: PROJECT_OWNER_UID,
      title: "Storage Test Project",
      createdAt: Timestamp.now(),
    });
    await db.collection("projects").doc("proj_storage_1").collection("members").doc(PROJECT_OWNER_UID).set({
      uid: PROJECT_OWNER_UID,
      role: "owner",
      joinedAt: Timestamp.now(),
    });
  });

  const ownerStorage = testEnv.authenticatedContext(PROJECT_OWNER_UID).storage();
  const outsiderStorage = testEnv.authenticatedContext(STUDENT_2_UID).storage();

  await assertSucceeds(
    ownerStorage.ref("projects/proj_storage_1/architecture.pdf").put(Buffer.from("%PDF-1.4 spec"), {
      contentType: "application/pdf",
    })
  );
  await assertFails(
    outsiderStorage.ref("projects/proj_storage_1/unauthorized.pdf").put(Buffer.from("%PDF-1.4 bad"), {
      contentType: "application/pdf",
    })
  );
});

test("CAREER-12: Sponsor Marketplace RBAC — only authorized club leads submit proposals; regular students denied", async () => {
  const clubLeadDb = testEnv.authenticatedContext(CLUB_LEAD_UID).firestore();
  const studentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();

  // Authorized club lead submits proposal
  await assertSucceeds(
    clubLeadDb.collection("sponsorshipProposals").doc("sprop_robotics_1").set({
      submitterId: CLUB_LEAD_UID,
      submitterName: "Kiran Robotics Lead",
      clubId: "club_robotics_alpha",
      clubName: "Alpha Robotics Society",
      institutionId: INST_ALPHA,
      sponsorId: "sponsor_nova",
      sponsorUid: SPONSOR_UID,
      sponsorName: "Nova Cloud Foundation",
      eventTitle: "Alpha RoboHack 2026",
      summary: "36-hour robotics & AI buildathon for 400 students.",
      budgetRange: "In-kind hardware kits & cloud credits",
      sponsorshipTier: "Gold Partner",
      expectedAudience: "400 students",
      status: "submitted",
      createdAt: Timestamp.now(),
      updatedAt: Timestamp.now(),
    })
  );

  // Regular student (not a club lead or faculty) DENIED submitting club sponsorship proposal
  await assertFails(
    studentDb.collection("sponsorshipProposals").doc("sprop_unauth_student").set({
      submitterId: STUDENT_UID,
      clubId: "club_robotics_alpha",
      institutionId: INST_ALPHA,
      sponsorUid: SPONSOR_UID,
      eventTitle: "Unauthorized Event",
      status: "submitted",
      createdAt: Timestamp.now(),
    })
  );
});

test("CAREER-13: Sponsor review workflow (submitted -> reviewing -> approved -> partnered) & Phase 3 chat handoff", async () => {
  const clubLeadDb = testEnv.authenticatedContext(CLUB_LEAD_UID).firestore();
  const sponsorDb = testEnv.authenticatedContext(SPONSOR_UID).firestore();

  await assertSucceeds(
    clubLeadDb.collection("sponsorshipProposals").doc("sprop_flow_1").set({
      submitterId: CLUB_LEAD_UID,
      clubId: "club_robotics_alpha",
      institutionId: INST_ALPHA,
      sponsorId: "sponsor_nova",
      sponsorUid: SPONSOR_UID,
      sponsorName: "Nova Cloud Foundation",
      eventTitle: "Campus AI Summit",
      summary: "Student-organized AI workshop series.",
      status: "submitted",
      createdAt: Timestamp.now(),
    })
  );

  // Sponsor reviews -> approves -> partners
  await assertSucceeds(
    sponsorDb.collection("sponsorshipProposals").doc("sprop_flow_1").update({
      status: "reviewing",
      reviewNote: "Evaluating scope",
      updatedAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    sponsorDb.collection("sponsorshipProposals").doc("sprop_flow_1").update({
      status: "approved",
      reviewNote: "Approved for discussion in CollTalk",
      updatedAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    sponsorDb.collection("sponsorshipProposals").doc("sprop_flow_1").update({
      status: "partnered",
      reviewNote: "Partnership confirmed",
      updatedAt: Timestamp.now(),
    })
  );

  // Unrelated student cannot read or tamper with proposal
  const peerDb = testEnv.authenticatedContext(STUDENT_2_UID).firestore();
  await assertFails(peerDb.collection("sponsorshipProposals").doc("sprop_flow_1").get());
});

test("CAREER-14: Persistent saved opportunities & projects under users/{uid}/savedContent with strict owner isolation", async () => {
  const studentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();
  const peerDb = testEnv.authenticatedContext(STUDENT_2_UID).firestore();

  const savedOppRef = studentDb.collection("users").doc(STUDENT_UID).collection("savedContent").doc("save_opportunity_opp_1");
  const savedProjRef = studentDb.collection("users").doc(STUDENT_UID).collection("savedContent").doc("save_project_proj_1");

  await assertSucceeds(
    savedOppRef.set({
      savedId: "save_opportunity_opp_1",
      targetType: "opportunity",
      targetId: "opp_1",
      titleSnapshot: "Android Systems Intern · Nova Labs",
      createdAt: Timestamp.now(),
    })
  );
  await assertSucceeds(
    savedProjRef.set({
      savedId: "save_project_proj_1",
      targetType: "project",
      targetId: "proj_1",
      titleSnapshot: "Rover Vision · Hardware",
      createdAt: Timestamp.now(),
    })
  );

  const snap = await assertSucceeds(savedOppRef.get());
  assert.equal(snap.data().targetType, "opportunity");
  assert.equal(snap.data().targetId, "opp_1");

  // Peer DENIED reading or deleting student's saved Career Hub content
  await assertFails(peerDb.collection("users").doc(STUDENT_UID).collection("savedContent").doc("save_opportunity_opp_1").get());
  await assertFails(peerDb.collection("users").doc(STUDENT_UID).collection("savedContent").doc("save_opportunity_opp_1").delete());

  // Owner unsaves cleanly
  await assertSucceeds(savedOppRef.delete());
});

test("CAREER-15: Publisher integrity audit — unverified user cannot forge listings or spoof another publisherUid", async () => {
  const unverifiedDb = testEnv.authenticatedContext(UNVERIFIED_UID).firestore();
  const recruiterDb = testEnv.authenticatedContext(RECRUITER_UID).firestore();

  // Unverified user DENIED
  await assertFails(
    unverifiedDb.collection("opportunities").doc("opp_fake_ai").set({
      publisherUid: UNVERIFIED_UID,
      institutionId: "",
      title: "AI Generated Fake Internship",
      organization: "Nonexistent Corp",
      type: "internship",
      verificationStatus: "verified",
      publicationStatus: "published",
      createdAt: Timestamp.now(),
    })
  );

  // Recruiter CANNOT spoof another publisherUid
  await assertFails(
    recruiterDb.collection("opportunities").doc("opp_spoof_uid").set({
      publisherUid: PLACEMENT_CELL_UID,
      institutionId: INST_ALPHA,
      title: "Spoofed Listing",
      organization: "Spoof Org",
      type: "job",
      createdAt: Timestamp.now(),
    })
  );

  // Invalid opportunity type DENIED
  await assertFails(
    recruiterDb.collection("opportunities").doc("opp_bad_type").set({
      publisherUid: RECRUITER_UID,
      institutionId: "",
      title: "Unsupported Category",
      organization: "Test Org",
      type: "crypto_scheme",
      createdAt: Timestamp.now(),
    })
  );
});
