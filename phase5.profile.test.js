/**
 * CollTalk Phase 5 — Advanced Social & Academic Profiles Acceptance Suite
 * Verifies PROF-01 through PROF-10 against live Firestore + Storage Emulators
 * and backend Cloud Function handlers (recordAuthoritativeReputationEvent,
 * revokeReputationEvent, getAuthorizedProfileBundle, searchDiscoverableProfilesHandler).
 */
const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");

const {
  recordAuthoritativeReputationEvent,
  revokeReputationEvent,
  getAuthorizedProfileBundle,
  searchDiscoverableProfilesHandler,
  DAILY_REPUTATION_CAP,
} = require("./functions/handlers");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const USER_A = "p5_user_alpha";
const USER_B = "p5_user_beta";
const USER_C = "p5_user_charlie";

const [fsHost, fsPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const [stHost, stPortStr] = (process.env.FIREBASE_STORAGE_EMULATOR_HOST || "127.0.0.1:9199").split(":");

const FAKE_FIELD_VALUE = {
  serverTimestamp: () => new Date(),
};

function canonicalConnId(a, b) {
  const sorted = [a, b].sort();
  return `conn_${sorted[0]}_${sorted[1]}`;
}

function canonicalDirectId(a, b) {
  const sorted = [a, b].sort();
  return `dm_${sorted[0]}_${sorted[1]}`;
}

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

async function seedPhase5Users() {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(USER_A).set({
      userId: USER_A,
      fullName: "Ananya Alpha",
      username: "ananya.alpha",
      role: "College Student",
      pronouns: "she/her",
      institution: "IIT Delhi",
      verifiedInstitutionId: "inst_iitd",
      verificationStatus: "Verified",
      approvedVerificationStatus: "Verified",
      themeMode: "system",
      onboardingCompleted: true,
      accountStatus: "active",
      profileVisibility: "public",
      discoverable: true,
      followRequestPolicy: "everyone",
      messagingAvailability: "everyone",
      connectionsVisibility: "everyone",
      portfolioVisibility: "everyone",
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("publicProfiles").doc(USER_A).set({
      uid: USER_A,
      displayName: "Ananya Alpha",
      username: "ananya.alpha",
      usernameLower: "ananya.alpha",
      pronouns: "she/her",
      institution: "IIT Delhi",
      verifiedInstitutionId: "inst_iitd",
      approvedVerificationStatus: "Verified",
      role: "College Student",
      mentorshipAvailable: true,
      guidanceTopics: ["Systems", "Android"],
      profileVisibility: "public",
      discoverable: true,
      followRequestPolicy: "everyone",
      messagingAvailability: "everyone",
      connectionsVisibility: "everyone",
      portfolioVisibility: "everyone",
      onlineStatusVisible: true,
      lastSeenVisibility: "everyone",
      accountStatus: "active",
      updatedAt: now,
    });

    await db.collection("users").doc(USER_B).set({
      uid: USER_B,
      fullName: "Bharat Beta",
      username: "bharat.beta",
      institution: "IIT Delhi",
      verifiedInstitutionId: "inst_iitd",
      approvedVerificationStatus: "Verified",
      accountStatus: "active",
      profileVisibility: "public",
      discoverable: true,
      followRequestPolicy: "everyone",
      messagingAvailability: "everyone",
      connectionsVisibility: "everyone",
      portfolioVisibility: "everyone",
      onlineStatusVisible: true,
      lastSeenVisibility: "everyone",
      createdAt: now,
    });
    await db.collection("publicProfiles").doc(USER_B).set({
      uid: USER_B,
      displayName: "Bharat Beta",
      username: "bharat.beta",
      usernameLower: "bharat.beta",
      institution: "IIT Delhi",
      verifiedInstitutionId: "inst_iitd",
      approvedVerificationStatus: "Verified",
      role: "Alumni",
      mentorshipAvailable: true,
      profileVisibility: "public",
      discoverable: true,
      followRequestPolicy: "everyone",
      messagingAvailability: "everyone",
      connectionsVisibility: "everyone",
      portfolioVisibility: "everyone",
      accountStatus: "active",
    });

    await db.collection("users").doc(USER_C).set({
      uid: USER_C,
      fullName: "Charu Charlie",
      username: "charu.charlie",
      institution: "Other University",
      verifiedInstitutionId: "inst_other",
      approvedVerificationStatus: "Unverified",
      accountStatus: "active",
      profileVisibility: "public",
      discoverable: true,
      createdAt: now,
    });
    await db.collection("publicProfiles").doc(USER_C).set({
      uid: USER_C,
      displayName: "Charu Charlie",
      username: "charu.charlie",
      usernameLower: "charu.charlie",
      institution: "Other University",
      verifiedInstitutionId: "inst_other",
      approvedVerificationStatus: "Unverified",
      role: "Student",
      profileVisibility: "public",
      discoverable: true,
      accountStatus: "active",
    });
  });
}

test("PROF-01. Owner updates profile, cover photo, pronouns & portfolio links and peer reads updated public profile", async () => {
  await seedPhase5Users();
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();

  await assertSucceeds(
    dbA.collection("users").doc(USER_A).update({
      fullName: "Ananya Verma",
      pronouns: "she/her",
      bio: "Kotlin & Distributed Systems researcher",
      coverImageUrl: "https://example.com/cover_1.jpg",
      coverImageStoragePath: "profiles/p5_user_alpha/cover_1.jpg",
      department: "Computer Science",
      graduationYear: "2027",
      portfolioLinks: [{ label: "GitHub", url: "https://github.com/ananya-v" }],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    dbA.collection("publicProfiles").doc(USER_A).update({
      displayName: "Ananya Verma",
      pronouns: "she/her",
      bio: "Kotlin & Distributed Systems researcher",
      coverImageUrl: "https://example.com/cover_1.jpg",
      coverImageStoragePath: "profiles/p5_user_alpha/cover_1.jpg",
      department: "Computer Science",
      graduationYear: "2027",
      portfolioLinks: [{ label: "GitHub", url: "https://github.com/ananya-v" }],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  const peerSnap = await assertSucceeds(dbB.collection("publicProfiles").doc(USER_A).get());
  assert.equal(peerSnap.data().displayName, "Ananya Verma");
  assert.equal(peerSnap.data().coverImageStoragePath, "profiles/p5_user_alpha/cover_1.jpg");
  assert.equal(peerSnap.data().portfolioLinks[0].url, "https://github.com/ananya-v");

  // Peer cannot update User A's profile
  await assertFails(
    dbB.collection("publicProfiles").doc(USER_A).update({ bio: "Tampered" })
  );
});

test("PROF-02. Profile visibility (private / institution / connections) enforced in Firestore Rules & Storage Rules", async () => {
  await seedPhase5Users();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const dbC = testEnv.authenticatedContext(USER_C).firestore();
  const stA = testEnv.authenticatedContext(USER_A).storage();
  const stB = testEnv.authenticatedContext(USER_B).storage();
  const stC = testEnv.authenticatedContext(USER_C).storage();

  // Owner uploads avatar + cover photo
  const coverRefA = stA.ref(`profiles/${USER_A}/cover_photo.jpg`);
  await assertSucceeds(
    coverRefA.put(Buffer.from([0xff, 0xd8, 0xff, 0xe0]), { contentType: "image/jpeg" })
  );

  // Switch User A profileVisibility -> institution
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("publicProfiles").doc(USER_A).update({
      profileVisibility: "institution",
    });
  });

  // Same verified institution (User B) can read publicProfile & profile photo; outside user (User C) is denied
  await assertSucceeds(dbB.collection("publicProfiles").doc(USER_A).get());
  await assertFails(dbC.collection("publicProfiles").doc(USER_A).get());
  await assertSucceeds(stB.ref(`profiles/${USER_A}/cover_photo.jpg`).getDownloadURL());
  await assertFails(stC.ref(`profiles/${USER_A}/cover_photo.jpg`).getDownloadURL());

  // Switch User A profileVisibility -> private
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("publicProfiles").doc(USER_A).update({
      profileVisibility: "private",
    });
  });

  await assertFails(dbB.collection("publicProfiles").doc(USER_A).get());
  await assertFails(stB.ref(`profiles/${USER_A}/cover_photo.jpg`).getDownloadURL());
});

test("PROF-03. Follow request policy 'approval_required' rejects direct active follow and allows pending request", async () => {
  await seedPhase5Users();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("publicProfiles").doc(USER_B).update({
      followRequestPolicy: "approval_required",
    });
  });

  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const followId = `follow_${USER_A}_${USER_B}`;

  // Direct active follow MUST fail when target requires approval
  await assertFails(
    dbA.collection("follows").doc(followId).set({
      followerUid: USER_A,
      followingUid: USER_B,
      status: "active",
      createdAt: new Date(),
    })
  );

  // Pending follow request succeeds
  await assertSucceeds(
    dbA.collection("follows").doc(followId).set({
      followerUid: USER_A,
      followingUid: USER_B,
      status: "pending",
      createdAt: new Date(),
    })
  );
});

test("PROF-04. Messaging availability 'connections' blocks non-connected DM creation and allows connected peer", async () => {
  await seedPhase5Users();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("publicProfiles").doc(USER_B).update({
      messagingAvailability: "connections",
    });
  });

  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const convId = canonicalDirectId(USER_A, USER_B);

  const ts = new Date(Date.now() - 1000);
  // Non-connected DM creation is denied
  await assertFails(
    dbA.collection("conversations").doc(convId).set({
      conversationId: convId,
      type: "direct",
      title: "Direct Chat",
      status: "active",
      memberIds: [USER_A, USER_B],
      createdBy: USER_A,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // After accepted connection exists, DM creation succeeds
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("connections").doc(canonicalConnId(USER_A, USER_B)).set({
      participantIds: [USER_A, USER_B],
      requesterUid: USER_A,
      recipientUid: USER_B,
      status: "accepted",
      createdAt: ts,
    });
  });

  await assertSucceeds(
    dbA.collection("conversations").doc(convId).set({
      conversationId: convId,
      type: "direct",
      title: "Direct Chat",
      status: "active",
      memberIds: [USER_A, USER_B],
      createdBy: USER_A,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("PROF-05. Presence rules enforce onlineStatusVisible & lastSeenVisibility (nobody / connections)", async () => {
  await seedPhase5Users();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("publicProfiles").doc(USER_A).update({
      onlineStatusVisible: false,
      lastSeenVisibility: "nobody",
    });
    await db.collection("presence").doc(USER_A).set({
      uid: USER_A,
      online: true,
      visible: false,
      lastSeenAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    });
  });

  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();

  // Owner reads own presence, peer is denied
  await assertSucceeds(dbA.collection("presence").doc(USER_A).get());
  await assertFails(dbB.collection("presence").doc(USER_A).get());

  // When set to 'connections', non-connected peer is still denied until connected
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("publicProfiles").doc(USER_A).update({
      onlineStatusVisible: true,
      lastSeenVisibility: "connections",
    });
    await db.collection("presence").doc(USER_A).update({
      visible: true,
    });
  });
  await assertFails(dbB.collection("presence").doc(USER_A).get());

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("connections").doc(canonicalConnId(USER_A, USER_B)).set({
      participantIds: [USER_A, USER_B],
      requesterUid: USER_A,
      recipientUid: USER_B,
      status: "accepted",
      createdAt: new Date(),
    });
  });
  await assertSucceeds(dbB.collection("presence").doc(USER_A).get());
});

test("PROF-06. Portfolio CRUD, strict anti-self-verification, and Storage portfolio evidence visibility", async () => {
  await seedPhase5Users();
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const dbC = testEnv.authenticatedContext(USER_C).firestore();
  const stA = testEnv.authenticatedContext(USER_A).storage();
  const stB = testEnv.authenticatedContext(USER_B).storage();
  const stC = testEnv.authenticatedContext(USER_C).storage();

  const ts = new Date(Date.now() - 1000);
  // Client MUST NOT be allowed to forge verificationState = "verified"
  await assertFails(
    dbA.collection("portfolioItems").doc("item_forged").set({
      itemId: "item_forged",
      userId: USER_A,
      itemType: "certification",
      title: "Fake Verified Award",
      visibility: "public",
      verificationState: "verified",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Legitimate self_reported institution-scoped portfolio item succeeds
  await assertSucceeds(
    dbA.collection("portfolioItems").doc("item_research_1").set({
      itemId: "item_research_1",
      userId: USER_A,
      itemType: "research_project",
      title: "Low-Power Edge ML Compiler",
      organization: "IIT Delhi",
      institutionId: "inst_iitd",
      visibility: "institution",
      verificationState: "self_reported",
      mediaUrls: [],
      mediaStoragePaths: [],
      externalLinks: ["https://github.com/ananya/edge-ml"],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Same verified institution (User B) can read; outside user (User C) is denied
  await assertSucceeds(dbB.collection("portfolioItems").doc("item_research_1").get());
  await assertFails(dbC.collection("portfolioItems").doc("item_research_1").get());

  // Owner cannot later escalate verificationState to "verified" via update
  await assertFails(
    dbA.collection("portfolioItems").doc("item_research_1").update({
      verificationState: "verified",
    })
  );

  // Owner uploads portfolio evidence PDF/image -> Storage Rules mirror item visibility
  await assertSucceeds(
    stA.ref(`portfolio/${USER_A}/item_research_1/poster.png`).put(
      Buffer.from([0x89, 0x50, 0x4e, 0x47]),
      { contentType: "image/png" }
    )
  );
  await assertSucceeds(stB.ref(`portfolio/${USER_A}/item_research_1/poster.png`).getDownloadURL());
  await assertFails(stC.ref(`portfolio/${USER_A}/item_research_1/poster.png`).getDownloadURL());
});

test("PROF-07. Client writes to reputationEvents and reputationSummary are strictly denied by Firestore Rules", async () => {
  await seedPhase5Users();
  const dbA = testEnv.authenticatedContext(USER_A).firestore();

  await assertFails(
    dbA.collection("reputationEvents").doc("fake_evt").set({
      userId: USER_A,
      eventType: "verified_achievement",
      points: 999,
      status: "active",
    })
  );
  await assertFails(
    dbA.collection("reputationSummary").doc(USER_A).set({
      userId: USER_A,
      totalPoints: 9999,
      contributionCount: 50,
      badges: ["Verified Achiever"],
    })
  );
});

test("PROF-08. Authoritative reputation handler rejects likes/self-endorsement, deduplicates replays, enforces daily cap & revokes cleanly", async () => {
  await seedPhase5Users();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const nowMs = Date.now();

    // 1. Rejects non-contribution types ("like", "follower")
    await assert.rejects(
      () =>
        recordAuthoritativeReputationEvent({
          db,
          FieldValue: FAKE_FIELD_VALUE,
          userId: USER_A,
          actorUid: USER_B,
          eventType: "like",
          sourceId: "post_1",
          nowMs,
        }),
      /not an eligible academic contribution/i
    );

    // 2. Rejects self-endorsement
    await assert.rejects(
      () =>
        recordAuthoritativeReputationEvent({
          db,
          FieldValue: FAKE_FIELD_VALUE,
          userId: USER_A,
          actorUid: USER_A,
          eventType: "helpful_academic_answer",
          sourceId: "ans_1",
          nowMs,
        }),
      /Self-endorsement is prohibited/i
    );

    // 3. Records legitimate verified_achievement (30 pts) + unlocks Verified Achiever badge
    const r1 = await recordAuthoritativeReputationEvent({
      db,
      FieldValue: FAKE_FIELD_VALUE,
      userId: USER_A,
      actorUid: USER_B,
      eventType: "verified_achievement",
      sourceType: "portfolio_item",
      sourceId: "award_1",
      reason: "Dean's list verified by faculty",
      nowMs,
    });
    assert.equal(r1.applied, true);
    assert.equal(r1.summary.totalPoints, 30);
    assert.deepEqual(r1.summary.badges, ["Verified Achiever"]);

    // 4. Duplicate replay with same (userId, eventType, sourceId) is idempotent
    const dup = await recordAuthoritativeReputationEvent({
      db,
      FieldValue: FAKE_FIELD_VALUE,
      userId: USER_A,
      actorUid: USER_B,
      eventType: "verified_achievement",
      sourceType: "portfolio_item",
      sourceId: "award_1",
      nowMs,
    });
    assert.equal(dup.applied, false);
    assert.equal(dup.reason, "duplicate_event");

    // 5. Daily cap enforcement (150 pts/24h -> 30 + 4*30 = 150 succeeds, 6th 30pt event fails)
    for (let i = 2; i <= 5; i++) {
      const res = await recordAuthoritativeReputationEvent({
        db,
        FieldValue: FAKE_FIELD_VALUE,
        userId: USER_A,
        actorUid: USER_B,
        eventType: "verified_achievement",
        sourceId: `award_${i}`,
        nowMs,
      });
      assert.equal(res.applied, true);
    }
    assert.equal(DAILY_REPUTATION_CAP, 150);
    await assert.rejects(
      () =>
        recordAuthoritativeReputationEvent({
          db,
          FieldValue: FAKE_FIELD_VALUE,
          userId: USER_A,
          actorUid: USER_B,
          eventType: "verified_achievement",
          sourceId: "award_6",
          nowMs,
        }),
      /Daily academic reputation cap reached/i
    );

    // 6. Revoking an event authoritatively recalculates summary
    const revoked = await revokeReputationEvent({
      db,
      FieldValue: FAKE_FIELD_VALUE,
      eventId: r1.eventId,
      actorUid: "moderator_1",
      reason: "Withdrawn",
    });
    assert.equal(revoked.ok, true);
    assert.equal(revoked.summary.totalPoints, 120);
    assert.equal(revoked.summary.contributionCount, 4);
  });
});

test("PROF-09. getAuthorizedProfileBundle enforces blocks, profileVisibility, portfolioVisibility & connectionsVisibility", async () => {
  await seedPhase5Users();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("publicProfiles").doc(USER_A).update({
      connectionsVisibility: "only_me",
      portfolioVisibility: "institution",
    });
    await db.collection("portfolioItems").doc("p_pub").set({
      userId: USER_A,
      itemType: "github_repository",
      title: "CollTalk Kotlin Engine",
      visibility: "public",
      verificationState: "self_reported",
    });
    await db.collection("portfolioItems").doc("p_priv").set({
      userId: USER_A,
      itemType: "academic_project",
      title: "Private Thesis Draft",
      visibility: "private",
      verificationState: "self_reported",
    });
    await db.collection("connections").doc(canonicalConnId(USER_A, USER_B)).set({
      participantIds: [USER_A, USER_B],
      requesterUid: USER_A,
      recipientUid: USER_B,
      status: "accepted",
    });

    // Same verified institution peer sees public portfolio item, NOT private item, and connectionsCount is hidden (only_me)
    const bundleB = await getAuthorizedProfileBundle({ db, callerUid: USER_B, targetUid: USER_A });
    assert.equal(bundleB.portfolioItems.length, 1);
    assert.equal(bundleB.portfolioItems[0].title, "CollTalk Kotlin Engine");
    assert.equal(bundleB.metrics.connectionsVisible, false);
    assert.equal(bundleB.metrics.connectionsCount, null);
    assert.equal(bundleB.metrics.projectsCount, 1);

    // Outside peer gets 0 portfolio items because portfolioVisibility == "institution"
    const bundleC = await getAuthorizedProfileBundle({ db, callerUid: USER_C, targetUid: USER_A });
    assert.equal(bundleC.portfolioItems.length, 0);

    // Blocking User B hides User A's profile bundle completely
    await db.collection("users").doc(USER_A).collection("blocks").doc(USER_B).set({
      blockedUid: USER_B,
      createdAt: new Date(),
    });
    await assert.rejects(
      () => getAuthorizedProfileBundle({ db, callerUid: USER_B, targetUid: USER_A }),
      /Profile is unavailable/i
    );
  });
});

test("PROF-10. Guidance and Mentorship requests plus privacy-aware profile discovery search", async () => {
  await seedPhase5Users();
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();

  const ts = new Date(Date.now() - 1000);
  // User A sends a Request Guidance document to User B
  await assertSucceeds(
    dbA.collection("mentorshipRequests").doc("guid_1").set({
      studentId: USER_A,
      mentorId: USER_B,
      requestType: "guidance",
      topic: "Distributed Systems Career Path",
      message: "Would love 15 minutes of advice on thesis topics.",
      status: "pending",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // User A sends a Request Mentorship document to User B
  await assertSucceeds(
    dbA.collection("mentorshipRequests").doc("ment_1").set({
      studentId: USER_A,
      mentorId: USER_B,
      requestType: "mentorship",
      topic: "Android Architecture Mentorship",
      message: "Looking for structured monthly mentorship.",
      status: "pending",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Mentor (User B) can accept the guidance request
  await assertSucceeds(
    dbB.collection("mentorshipRequests").doc("guid_1").update({
      status: "accepted",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Search respects profileVisibility = "private"
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("publicProfiles").doc(USER_B).update({ profileVisibility: "private" });
    const searchRes = await searchDiscoverableProfilesHandler({
      db,
      callerUid: USER_A,
      query: "Bharat",
      limitCount: 10,
    });
    assert.equal(searchRes.profiles.length, 0);
  });
});
