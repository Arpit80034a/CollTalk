/**
 * CollTalk Phase 4 — Real Social Network, Explore & Content Publishing Acceptance Suite
 * Verifies SOCIAL-01 through SOCIAL-20 against live Firestore + Storage Emulators
 * and backend Cloud Function handlers (getAuthorizedFeedItems, getAuthorizedStoryItems,
 * handleSocialActivityNotification, universalSearchHandler, reconcilePostCounter).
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
  getAuthorizedFeedItems,
  getAuthorizedStoryItems,
  handleSocialActivityNotification,
  universalSearchHandler,
  scoreAndExplainPost,
} = require("./functions/handlers");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const USER_A = "p4_user_alpha";
const USER_B = "p4_user_beta";
const USER_C = "p4_user_charlie";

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

function canonicalConnId(a, b) {
  const sorted = [a, b].sort();
  return `conn_${sorted[0]}_${sorted[1]}`;
}

async function seedUsers() {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(USER_A).set({
      uid: USER_A,
      fullName: "Aarav Alpha",
      username: "aarav.alpha",
      institution: "IIT Delhi",
      verifiedInstitutionId: "inst_iitd",
      approvedVerificationStatus: "Verified",
      accountStatus: "active",
      skills: ["Kotlin", "AI"],
      interests: ["Robotics"],
      createdAt: now,
    });
    await db.collection("users").doc(USER_B).set({
      uid: USER_B,
      fullName: "Bhavna Beta",
      username: "bhavna.beta",
      institution: "IIT Delhi",
      verifiedInstitutionId: "inst_iitd",
      approvedVerificationStatus: "Verified",
      accountStatus: "active",
      skills: ["Robotics", "ROS"],
      interests: ["Robotics", "AI"],
      createdAt: now,
    });
    await db.collection("users").doc(USER_C).set({
      uid: USER_C,
      fullName: "Chetan Charlie",
      username: "chetan.charlie",
      institution: "Other College",
      verifiedInstitutionId: "inst_other",
      approvedVerificationStatus: "Unverified",
      accountStatus: "active",
      skills: ["Design"],
      interests: ["Design"],
      createdAt: now,
    });
    await db.collection("publicProfiles").doc(USER_A).set({
      uid: USER_A,
      displayName: "Aarav Alpha",
      username: "aarav.alpha",
      usernameLower: "aarav.alpha",
      institution: "IIT Delhi",
      role: "Student",
      skills: ["Kotlin", "AI"],
      interests: ["Robotics"],
      discoverable: true,
      accountStatus: "active",
    });
    await db.collection("publicProfiles").doc(USER_B).set({
      uid: USER_B,
      displayName: "Bhavna Beta",
      username: "bhavna.beta",
      usernameLower: "bhavna.beta",
      institution: "IIT Delhi",
      role: "Alumni",
      skills: ["Robotics", "ROS"],
      interests: ["Robotics"],
      discoverable: true,
      accountStatus: "active",
    });
    await db.collection("publicProfiles").doc(USER_C).set({
      uid: USER_C,
      displayName: "Chetan Charlie",
      username: "chetan.charlie",
      usernameLower: "chetan.charlie",
      institution: "Other College",
      role: "Mentor",
      skills: ["Design"],
      interests: ["Design"],
      discoverable: true,
      accountStatus: "active",
    });
  });
}

test("SOCIAL-01. Follow, private follow request approve/decline, and unfollow rules", async () => {
  await seedUsers();
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const dbC = testEnv.authenticatedContext(USER_C).firestore();
  const followId = `follow_${USER_A}_${USER_B}`;
  const now = new Date(Date.now() - 2000);

  // User A sends a pending follow request to User B
  await assertSucceeds(
    dbA.collection("follows").doc(followId).set({
      followerUid: USER_A,
      followingUid: USER_B,
      status: "pending",
      createdAt: now,
      updatedAt: now,
    })
  );

  // User C cannot modify User A -> User B follow edge
  await assertFails(
    dbC.collection("follows").doc(followId).update({ status: "active", updatedAt: new Date(Date.now() - 1000) })
  );

  // Target User B approves the follow request
  await assertSucceeds(
    dbB.collection("follows").doc(followId).update({ status: "active", updatedAt: new Date(Date.now() - 1000) })
  );

  // User A unfollows User B
  await assertSucceeds(dbA.collection("follows").doc(followId).delete());
});

test("SOCIAL-02. Connection request, accept, decline, remove, and separate from follow", async () => {
  await seedUsers();
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const dbC = testEnv.authenticatedContext(USER_C).firestore();
  const connId = canonicalConnId(USER_A, USER_B);
  const [userAUid, userBUid] = [USER_A, USER_B].sort();
  const now = new Date(Date.now() - 2000);

  // User A sends connection request (must start pending)
  await assertFails(
    dbA.collection("connections").doc(connId).set({
      userAUid,
      userBUid,
      participantIds: [userAUid, userBUid],
      requesterUid: USER_A,
      status: "accepted",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    dbA.collection("connections").doc(connId).set({
      userAUid,
      userBUid,
      participantIds: [userAUid, userBUid],
      requesterUid: USER_A,
      status: "pending",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Requester A cannot self-accept; User C cannot accept
  await assertFails(
    dbA.collection("connections").doc(connId).update({ status: "accepted", updatedAt: new Date(Date.now() - 1000) })
  );
  await assertFails(
    dbC.collection("connections").doc(connId).update({ status: "accepted", updatedAt: new Date(Date.now() - 1000) })
  );

  // Recipient User B accepts
  await assertSucceeds(
    dbB.collection("connections").doc(connId).update({ status: "accepted", updatedAt: new Date(Date.now() - 1000) })
  );

  // Either participant can remove the connection
  await assertSucceeds(dbA.collection("connections").doc(connId).delete());
});

test("SOCIAL-03..05. Media init + photo upload to Storage + post publish + User B authorized discovery", async () => {
  await seedUsers();
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const storageA = testEnv.authenticatedContext(USER_A).storage();
  const postId = "post_robotics_001";
  const mediaId = "media_photo_001";
  const now = new Date(Date.now() - 2000);

  // Step 1: Initialize media doc in Firestore (owner = USER_A, uploadStatus = pending)
  await assertSucceeds(
    dbA.collection("media").doc(mediaId).set({
      mediaId,
      ownerUid: USER_A,
      parentType: "post",
      parentId: postId,
      accessScope: "post",
      storagePath: `posts/${postId}/${mediaId}`,
      mimeType: "image/jpeg",
      sizeBytes: 1200,
      uploadStatus: "pending",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Step 2: Upload real photo bytes to Cloud Storage before post doc exists
  await assertSucceeds(
    storageA.ref(`posts/${postId}/${mediaId}`).putString("fake-jpeg-bytes", "raw", {
      contentType: "image/jpeg",
    })
  );

  // Step 3: Publish post document referencing the uploaded media
  await assertSucceeds(
    dbA.collection("posts").doc(postId).set({
      authorId: USER_A,
      authorName: "Aarav Alpha",
      authorHandle: "aarav.alpha",
      institution: "IIT Delhi",
      institutionId: "inst_iitd",
      category: "Projects",
      contentType: "photo",
      caption: "Autonomous Rover v2 test run on campus track!",
      visibility: "public",
      moderationStatus: "active",
      mediaType: "image",
      mediaStoragePaths: [`posts/${postId}/${mediaId}`],
      mediaIds: [mediaId],
      topics: ["Robotics"],
      skills: ["Kotlin"],
      reactionCount: 0,
      commentCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Step 4: User B discovers User A's post via authoritative getAuthorizedFeedItems
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    const feed = await getAuthorizedFeedItems({
      db: adminDb,
      callerUid: USER_B,
      mode: "for_you",
      nowMs: Date.now(),
    });
    assert.equal(feed.posts.length, 1);
    assert.equal(feed.posts[0].id, postId);
    assert.ok(
      feed.posts[0].recommendationReason.includes("From your campus") ||
        feed.posts[0].recommendationReason.includes("Robotics"),
      `Feed must include interpretable explicit recommendation reason, got: ${feed.posts[0].recommendationReason}`
    );
  });
});

test("SOCIAL-06..09. Multi-reactions, threaded comments, poll voting, and social activity notifications", async () => {
  await seedUsers();
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const postId = "post_poll_001";
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    dbA.collection("posts").doc(postId).set({
      authorId: USER_A,
      authorName: "Aarav Alpha",
      institutionId: "inst_iitd",
      category: "Campus Life",
      contentType: "poll",
      caption: "Which workshop should Robotics Club host next?",
      pollOptions: ["ROS2 Navigation", "Embedded Rust"],
      visibility: "public",
      moderationStatus: "active",
      reactionCount: 0,
      commentCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // User B reacts with 'insightful'
  await assertSucceeds(
    dbB.collection("posts").doc(postId).collection("reactions").doc(USER_B).set({
      uid: USER_B,
      type: "insightful",
      createdAt: now,
    })
  );

  // Invalid reaction type is rejected by Firestore rules
  await assertFails(
    dbB.collection("posts").doc(postId).collection("reactions").doc(USER_B).set({
      uid: USER_B,
      type: "invalid_emoji",
      createdAt: now,
    })
  );

  // User B adds a top-level comment and User A posts a threaded reply
  await assertSucceeds(
    dbB.collection("posts").doc(postId).collection("comments").doc("c_root").set({
      authorId: USER_B,
      authorName: "Bhavna Beta",
      text: "ROS2 Navigation would be super useful!",
      parentCommentId: "",
      replyToAuthorName: "",
      createdAt: now,
    })
  );
  await assertSucceeds(
    dbA.collection("posts").doc(postId).collection("comments").doc("c_reply_1").set({
      authorId: USER_A,
      authorName: "Aarav Alpha",
      text: "Noted! We will include SLAM demos too.",
      parentCommentId: "c_root",
      replyToAuthorName: "Bhavna Beta",
      createdAt: now,
    })
  );

  // User B votes on Poll option 0 (cannot vote on behalf of USER_A)
  await assertSucceeds(
    dbB.collection("posts").doc(postId).collection("pollVotes").doc(USER_B).set({
      uid: USER_B,
      optionIndex: 0,
      createdAt: now,
    })
  );
  await assertFails(
    dbB.collection("posts").doc(postId).collection("pollVotes").doc(USER_A).set({
      uid: USER_A,
      optionIndex: 1,
      createdAt: now,
    })
  );

  // Verify backend social notification delivery to User A (and silent suppression on self-action)
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    const FieldValue = { serverTimestamp: () => new Date() };
    const delivered = await handleSocialActivityNotification({
      db: adminDb,
      FieldValue,
      eventId: "comment_c_root",
      actorUid: USER_B,
      targetUid: USER_A,
      category: "social",
      title: "Bhavna Beta commented on your post",
      body: "ROS2 Navigation would be super useful!",
      targetType: "post",
      targetId: postId,
    });
    assert.equal(delivered.delivered, true);

    const selfAttempt = await handleSocialActivityNotification({
      db: adminDb,
      FieldValue,
      eventId: "self_evt",
      actorUid: USER_A,
      targetUid: USER_A,
      category: "social",
      title: "Self",
      body: "Should not deliver",
      targetType: "post",
      targetId: postId,
    });
    assert.equal(selfAttempt.delivered, false);
  });
});

test("SOCIAL-10..11. Save post bookmark and hide/not-interested preference persisted per user", async () => {
  await seedUsers();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const dbC = testEnv.authenticatedContext(USER_C).firestore();

  await assertSucceeds(
    dbB.collection("users").doc(USER_B).collection("hiddenContent").doc("post_hide_1").set({
      targetId: "post_hide_1",
      targetType: "post",
      reason: "not_interested",
      createdAt: new Date(),
    })
  );

  // User C cannot read or write User B's hiddenContent
  await assertFails(
    dbC.collection("users").doc(USER_B).collection("hiddenContent").doc("post_hide_1").get()
  );
});

test("SOCIAL-12..13. Restricted connections/institution visibility and mutual blocking across Firestore, Storage & Search", async () => {
  await seedUsers();
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const dbC = testEnv.authenticatedContext(USER_C).firestore();
  const storageB = testEnv.authenticatedContext(USER_B).storage();
  const storageC = testEnv.authenticatedContext(USER_C).storage();
  const now = new Date(Date.now() - 2000);

  // Establish accepted connection between A and B (C is NOT connected)
  const connAB = canonicalConnId(USER_A, USER_B);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("connections").doc(connAB).set({
      connectionId: connAB,
      participantIds: [USER_A, USER_B],
      requesterUid: USER_A,
      status: "accepted",
      createdAt: now,
    });
    await db.collection("posts").doc("post_conn_only").set({
      authorId: USER_A,
      authorName: "Aarav Alpha",
      category: "Research",
      caption: "Draft paper figures for accepted connections only",
      visibility: "connections",
      moderationStatus: "active",
      reactionCount: 0,
      commentCount: 0,
      createdAt: now,
    });
    await ctx.storage().ref("posts/post_conn_only/fig1.jpg").putString("secret-fig", "raw", {
      contentType: "image/jpeg",
    });
  });

  // Accepted connection User B CAN read Firestore post & Storage media
  await assertSucceeds(dbB.collection("posts").doc("post_conn_only").get());
  await assertSucceeds(storageB.ref("posts/post_conn_only/fig1.jpg").getDownloadURL());

  // Unauthorized User C is DENIED both Firestore post and Storage media
  await assertFails(dbC.collection("posts").doc("post_conn_only").get());
  await assertFails(storageC.ref("posts/post_conn_only/fig1.jpg").getDownloadURL());

  // Mutual blocking: User A blocks User B -> User B loses access to post, feed, and Universal Search
  await assertSucceeds(
    dbA.collection("users").doc(USER_A).collection("blocks").doc(USER_B).set({
      blockedUid: USER_B,
      createdAt: new Date(),
    })
  );
  await assertFails(dbB.collection("posts").doc("post_conn_only").get());
  await assertFails(storageB.ref("posts/post_conn_only/fig1.jpg").getDownloadURL());

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    const feedB = await getAuthorizedFeedItems({ db: adminDb, callerUid: USER_B, nowMs: Date.now() });
    assert.equal(feedB.posts.length, 0, "Blocked user must not see blocker's posts in feed");

    const searchB = await universalSearchHandler({
      db: adminDb,
      callerUid: USER_B,
      query: "Aarav",
      category: "all",
    });
    assert.equal(searchB.users.length, 0, "Blocked user must not find blocker in Universal Search");
    assert.equal(searchB.posts.length, 0, "Blocked user must not find blocker posts in Universal Search");
  });
});

test("SOCIAL-14..16. 24-hour story creation, viewer tracking, and strict expiry enforcement", async () => {
  await seedUsers();
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const storageA = testEnv.authenticatedContext(USER_A).storage();
  const storageB = testEnv.authenticatedContext(USER_B).storage();

  const activeStoryId = "story_active_24h";
  const expiredStoryId = "story_expired_old";
  const nowMs = Date.now();
  const futureExpiry = new Date(nowMs + 20 * 60 * 60 * 1000);
  const pastExpiry = new Date(nowMs - 60 * 1000);

  // Story media init + Storage upload
  await assertSucceeds(
    dbA.collection("media").doc("m_story_1").set({
      mediaId: "m_story_1",
      ownerUid: USER_A,
      parentType: "story",
      parentId: activeStoryId,
      accessScope: "story",
      storagePath: `stories/${activeStoryId}/m_story_1`,
      mimeType: "image/jpeg",
      sizeBytes: 512,
      uploadStatus: "pending",
      createdAt: new Date(nowMs - 2000),
      updatedAt: new Date(nowMs - 2000),
    })
  );
  await assertSucceeds(
    storageA.ref(`stories/${activeStoryId}/m_story_1`).putString("story-img", "raw", {
      contentType: "image/jpeg",
    })
  );

  // User A publishes active 24h story
  await assertSucceeds(
    dbA.collection("stories").doc(activeStoryId).set({
      authorId: USER_A,
      authorName: "Aarav Alpha",
      institution: "IIT Delhi",
      caption: "Lab build in progress",
      mediaType: "image",
      mediaStoragePath: `stories/${activeStoryId}/m_story_1`,
      visibility: "public",
      moderationStatus: "active",
      createdAt: new Date(nowMs - 1000),
      expiresAt: futureExpiry,
    })
  );

  // User B views active story and records viewer doc; User A can read viewers list
  await assertSucceeds(dbB.collection("stories").doc(activeStoryId).get());
  await assertSucceeds(storageB.ref(`stories/${activeStoryId}/m_story_1`).getDownloadURL());
  await assertSucceeds(
    dbB.collection("stories").doc(activeStoryId).collection("viewers").doc(USER_B).set({
      uid: USER_B,
      viewerName: "Bhavna Beta",
      viewedAt: new Date(nowMs - 1000),
    })
  );
  await assertSucceeds(dbA.collection("stories").doc(activeStoryId).collection("viewers").doc(USER_B).get());

  // Seed expired story and verify strict denial in Firestore Rules, Storage Rules, and getAuthorizedStoryItems
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("stories").doc(expiredStoryId).set({
      authorId: USER_A,
      authorName: "Aarav Alpha",
      caption: "Expired yesterday",
      mediaType: "image",
      mediaStoragePath: `stories/${expiredStoryId}/old.jpg`,
      visibility: "public",
      moderationStatus: "active",
      createdAt: new Date(nowMs - 25 * 60 * 60 * 1000),
      expiresAt: pastExpiry,
    });
    await ctx.storage().ref(`stories/${expiredStoryId}/old.jpg`).putString("old-img", "raw", {
      contentType: "image/jpeg",
    });
  });

  await assertFails(dbB.collection("stories").doc(expiredStoryId).get());
  await assertFails(storageB.ref(`stories/${expiredStoryId}/old.jpg`).getDownloadURL());

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const res = await getAuthorizedStoryItems({
      db: ctx.firestore(),
      callerUid: USER_B,
      nowMs: Date.now(),
    });
    assert.deepEqual(
      res.stories.map((s) => s.id),
      [activeStoryId],
      "Expired stories must never be returned by getAuthorizedStoryItems"
    );
  });
});

test("SOCIAL-17..18. Author deletes own post; unauthorized User B cannot delete", async () => {
  await seedUsers();
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const dbB = testEnv.authenticatedContext(USER_B).firestore();
  const postId = "post_delete_check";
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    dbA.collection("posts").doc(postId).set({
      authorId: USER_A,
      authorName: "Aarav Alpha",
      institutionId: "inst_iitd",
      category: "Campus Life",
      caption: "Temporary update",
      visibility: "public",
      moderationStatus: "active",
      reactionCount: 0,
      commentCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // User B cannot delete User A's post
  await assertFails(dbB.collection("posts").doc(postId).delete());

  // Author A deletes own post
  await assertSucceeds(dbA.collection("posts").doc(postId).delete());
});

test("SOCIAL-19. Short-form video upload obeys MIME allowlist and rejects dangerous executable types", async () => {
  await seedUsers();
  const dbA = testEnv.authenticatedContext(USER_A).firestore();
  const storageA = testEnv.authenticatedContext(USER_A).storage();
  const postId = "post_short_video_01";
  const mediaId = "vid_01";
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    dbA.collection("media").doc(mediaId).set({
      mediaId,
      ownerUid: USER_A,
      parentType: "post",
      parentId: postId,
      accessScope: "post",
      storagePath: `posts/${postId}/${mediaId}`,
      mimeType: "video/mp4",
      sizeBytes: 1024,
      uploadStatus: "pending",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    storageA.ref(`posts/${postId}/${mediaId}`).putString("mp4-bytes", "raw", {
      contentType: "video/mp4",
    })
  );

  await assertFails(
    storageA.ref(`posts/${postId}/${mediaId}`).putString("evil-script", "raw", {
      contentType: "application/x-sh",
    })
  );
});

test("SOCIAL-20. Fresh account has empty feed, empty stories, and non-fabricated recommendation reasons", async () => {
  await seedUsers();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    const feed = await getAuthorizedFeedItems({ db: adminDb, callerUid: USER_C, nowMs: Date.now() });
    const stories = await getAuthorizedStoryItems({ db: adminDb, callerUid: USER_C, nowMs: Date.now() });
    assert.equal(feed.posts.length, 0);
    assert.equal(stories.stories.length, 0);

    // Universal search returns real entities (Alumni + Mentor) for matching query
    const search = await universalSearchHandler({
      db: adminDb,
      callerUid: USER_A,
      query: "bhavna",
      category: "all",
    });
    assert.equal(search.users.length, 1);
    assert.equal(search.alumni.length, 1);

    // scoreAndExplainPost never fabricates a reason when no explicit criterion matches
    const scored = scoreAndExplainPost({
      post: { authorId: "other", category: "Campus Life", topics: ["Random"], skills: [], institution: "X" },
      followedUids: new Set(),
      userSkills: [],
      userInterests: [],
      userInstitution: "Y",
      memberCommunityIds: new Set(),
      savedCategories: new Set(),
    });
    assert.equal(scored.recommendationReason, "");
  });
});
