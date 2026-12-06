/**
 * CollTalk Trusted Firebase Cloud Functions (Gen 2)
 *
 * Production backend services:
 * 1. Authoritative post reaction/comment counter reconciliation (converges accurately under out-of-order events).
 * 2. Recoverable FCM push dispatch state machine (active-membership, block-aware, mute-aware, preview-private, 500-token batching, invalid-token pruning).
 * 3. Trusted institutional verification approval/rejection/revocation with refresh-token revocation & Storage mirror sync.
 * 4. Trusted backend discoverable profile search, authorized feed & authorized stories endpoints (server-side mutual blocking + authoritative verifiedInstitutionId).
 * 5. Named Firestore database -> `(default)` lightweight authorization mirror for Firebase Storage Rules v2 cross-service lookups.
 * 6. Audited least-privilege private media escalation (`requestModeratedMediaAccess`) tied to an active open report.
 * 7. Checkpointed, fail-closed, retry-safe complete account deletion (`purgeUserData`) + public web deletion request intake (`submitWebDeletionRequest`).
 * 8. Admin institutional management, official publishing, and moderation queue workflows.
 *
 * NOTE: Deploying Cloud Functions to Firebase Console requires the Firebase Blaze plan.
 */

const { onDocumentCreated, onDocumentWritten, onDocumentDeleted } = require("firebase-functions/v2/firestore");
const { onCall, onRequest, HttpsError } = require("firebase-functions/v2/https");
const admin = require("firebase-admin");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const crypto = require("crypto");
const {
  APP_ERROR_CODES,
  reconcilePostCounter,
  handleNewMessageNotification,
  executeVerificationDecision,
  getAuthorizedFeedItems,
  getAuthorizedStoryItems,
  syncStorageAuthMirrorDoc,
  executeCompleteAccountDeletion,
  checkRateLimit,
  isOfficialPublisherRole,
  withIdempotency,
  initializeMediaUploadHandler,
  finalizeMediaUploadHandler,
  runBackgroundCleanupJob,
  syncPhoneDiscoveryHandler,
  matchContactsHandler,
  searchDiscoverableProfilesHandler,
  handleSocialActivityNotification,
  universalSearchHandler,
  recordAuthoritativeReputationEvent,
  revokeReputationEvent,
  getAuthorizedProfileBundle,
  verifyInstitutionalEmailHandler,
  institutionAdminReviewMemberHandler,
  submitAnonymousQuestionHandler,
  notifyApplicationStatusChangeHandler,
  sendAlumniNetworkingRequestHandler,
  reviewProjectApplicationHandler,
  enforceActionRateLimitHandler,
  submitModerationReportHandler,
  moderatorResolveReportHandler,
  submitModerationAppealHandler,
  resolveModerationAppealHandler,
  recordOperationalMetricHandler,
} = require("./handlers");

admin.initializeApp();

// Explicitly aligned with firebase.json and app/src/main/res/values/firebase_applet_config.xml
const DATABASE_ID =
  process.env.COLLTALK_FIRESTORE_DATABASE_ID ||
  process.env.FIRESTORE_DATABASE_ID ||
  "ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6";

const db = getFirestore(admin.app(), DATABASE_ID);
// Storage Rules v2 cross-service lookups only read `(default)`; keep lightweight auth mirror when using a named DB
const mirrorDb = DATABASE_ID !== "(default)" ? getFirestore(admin.app(), "(default)") : null;
const ENFORCE_APP_CHECK = process.env.ENFORCE_APP_CHECK !== "false";

function mapToHttpsError(err) {
  const msg = String(err?.message || err);
  const appCode = err?.appCode || APP_ERROR_CODES.INTERNAL_ERROR;
  if (msg.startsWith("invalid-argument:")) return new HttpsError("invalid-argument", msg, { appErrorCode: appCode });
  if (msg.startsWith("not-found:")) return new HttpsError("not-found", msg, { appErrorCode: appCode });
  if (msg.startsWith("unauthenticated:")) return new HttpsError("unauthenticated", msg, { appErrorCode: appCode });
  if (msg.startsWith("failed-precondition:")) return new HttpsError("failed-precondition", msg, { appErrorCode: appCode });
  if (msg.startsWith("permission-denied:")) return new HttpsError("permission-denied", msg, { appErrorCode: appCode });
  if (msg.startsWith("resource-exhausted:")) return new HttpsError("resource-exhausted", msg, { appErrorCode: appCode });
  return new HttpsError("internal", "Internal server error.", { appErrorCode: APP_ERROR_CODES.INTERNAL_ERROR });
}

// =============================================================================
// 1. AUTHORITATIVE POST COUNTER RECONCILIATION (OUT-OF-ORDER SAFE)
// =============================================================================
exports.onPostReactionWritten = onDocumentWritten(
  { document: "posts/{postId}/reactions/{uid}", database: DATABASE_ID },
  async (event) => {
    await reconcilePostCounter({
      db,
      FieldValue,
      eventId: event.id,
      postId: event.params.postId,
      field: "reactionCount",
    });
    const after = event.data?.after;
    if (after?.exists) {
      const postSnap = await db.collection("posts").doc(event.params.postId).get();
      const authorId = postSnap.exists ? postSnap.data()?.authorId : "";
      if (authorId && authorId !== event.params.uid) {
        const actorPub = await db.collection("publicProfiles").doc(event.params.uid).get();
        const actorName = actorPub.exists ? actorPub.data()?.displayName || "Someone" : "Someone";
        await handleSocialActivityNotification({
          db,
          FieldValue,
          eventId: `react_${event.id}`,
          actorUid: event.params.uid,
          targetUid: authorId,
          category: "social",
          title: `${actorName} reacted to your post`,
          body: String(postSnap.data()?.caption || "").slice(0, 120),
          targetType: "post",
          targetId: event.params.postId,
        });
      }
    }
  }
);

exports.onPostCommentCreated = onDocumentCreated(
  { document: "posts/{postId}/comments/{commentId}", database: DATABASE_ID },
  async (event) => {
    await reconcilePostCounter({
      db,
      FieldValue,
      eventId: event.id,
      postId: event.params.postId,
      field: "commentCount",
    });
    const comment = event.data?.data() || {};
    const postSnap = await db.collection("posts").doc(event.params.postId).get();
    const authorId = postSnap.exists ? postSnap.data()?.authorId : "";
    if (authorId && comment.authorId && authorId !== comment.authorId) {
      await handleSocialActivityNotification({
        db,
        FieldValue,
        eventId: `comment_${event.id}`,
        actorUid: comment.authorId,
        targetUid: authorId,
        category: "social",
        title: `${comment.authorName || "Someone"} commented on your post`,
        body: String(comment.text || "").slice(0, 140),
        targetType: "post",
        targetId: event.params.postId,
      });
    }
  }
);

exports.onPostCommentDeleted = onDocumentDeleted(
  { document: "posts/{postId}/comments/{commentId}", database: DATABASE_ID },
  async (event) => {
    await reconcilePostCounter({
      db,
      FieldValue,
      eventId: event.id,
      postId: event.params.postId,
      field: "commentCount",
    });
  }
);

exports.onFollowCreated = onDocumentCreated(
  { document: "follows/{edgeId}", database: DATABASE_ID },
  async (event) => {
    const data = event.data?.data() || {};
    if (!data.followerUid || !data.followingUid) return;
    const actorPub = await db.collection("publicProfiles").doc(data.followerUid).get();
    const actorName = actorPub.exists ? actorPub.data()?.displayName || "Someone" : "Someone";
    const isPending = data.status === "pending";
    await handleSocialActivityNotification({
      db,
      FieldValue,
      eventId: `follow_${event.id}`,
      actorUid: data.followerUid,
      targetUid: data.followingUid,
      category: "social",
      title: isPending ? `${actorName} requested to follow you` : `${actorName} started following you`,
      body: isPending ? "Open Profile to approve or decline." : "View their profile on CollTalk.",
      targetType: "profile",
      targetId: data.followerUid,
    });
  }
);

exports.onConnectionWritten = onDocumentWritten(
  { document: "connections/{connectionId}", database: DATABASE_ID },
  async (event) => {
    const after = event.data?.after;
    const data = after?.exists ? after.data() : null;
    if (mirrorDb) {
      await syncStorageAuthMirrorDoc({
        mirrorDb,
        path: `connections/${event.params.connectionId}`,
        data: data
          ? {
              userAUid: data.userAUid || "",
              userBUid: data.userBUid || "",
              status: data.status || "pending",
            }
          : null,
      });
    }
    if (!data || !data.userAUid || !data.userBUid || !data.requesterUid) return;
    const beforeStatus = event.data?.before?.exists ? event.data.before.data()?.status : null;
    if (data.status === "pending" && beforeStatus !== "pending") {
      const targetUid = data.requesterUid === data.userAUid ? data.userBUid : data.userAUid;
      const actorPub = await db.collection("publicProfiles").doc(data.requesterUid).get();
      const actorName = actorPub.exists ? actorPub.data()?.displayName || "Someone" : "Someone";
      await handleSocialActivityNotification({
        db,
        FieldValue,
        eventId: `conn_req_${event.id}`,
        actorUid: data.requesterUid,
        targetUid,
        category: "social",
        title: `${actorName} sent you a connection request`,
        body: "Tap to accept or decline in your CollTalk network.",
        targetType: "profile",
        targetId: data.requesterUid,
      });
    } else if (data.status === "accepted" && beforeStatus === "pending") {
      const acceptorUid = data.requesterUid === data.userAUid ? data.userBUid : data.userAUid;
      const actorPub = await db.collection("publicProfiles").doc(acceptorUid).get();
      const actorName = actorPub.exists ? actorPub.data()?.displayName || "Someone" : "Someone";
      await handleSocialActivityNotification({
        db,
        FieldValue,
        eventId: `conn_acc_${event.id}`,
        actorUid: acceptorUid,
        targetUid: data.requesterUid,
        category: "social",
        title: `${actorName} accepted your connection request`,
        body: "You are now connected on CollTalk.",
        targetType: "profile",
        targetId: acceptorUid,
      });
    }
  }
);

// =============================================================================
// 2. RECOVERABLE FCM PUSH DISPATCH (RETRY-SAFE STATE MACHINE)
// =============================================================================
exports.onNewMessageNotify = onDocumentCreated(
  { document: "conversations/{conversationId}/messages/{messageId}", database: DATABASE_ID, retry: true },
  async (event) => {
    await handleNewMessageNotification({
      db,
      messaging: admin.messaging(),
      FieldValue,
      eventId: event.id,
      conversationId: event.params.conversationId,
      message: event.data?.data(),
    });
  }
);

// =============================================================================
// 3. NAMED-DB -> (default) STORAGE AUTHORIZATION MIRROR TRIGGERS
//    Mirrors ONLY lightweight non-PII authorization metadata needed by storage.rules
// =============================================================================
exports.mirrorConversationAuth = onDocumentWritten(
  { document: "conversations/{conversationId}", database: DATABASE_ID },
  async (event) => {
    if (!mirrorDb) return;
    const after = event.data?.after;
    const data = after?.exists ? after.data() : null;
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `conversations/${event.params.conversationId}`,
      data: data
        ? {
            type: data.type || "direct",
            status: data.status || "active",
            memberIds: Array.isArray(data.memberIds) ? data.memberIds : [],
            institutionId: data.institutionId || "",
          }
        : null,
    });
  }
);

exports.mirrorConversationMemberAuth = onDocumentWritten(
  { document: "conversations/{conversationId}/members/{memberUid}", database: DATABASE_ID },
  async (event) => {
    if (!mirrorDb) return;
    const after = event.data?.after;
    const data = after?.exists ? after.data() : null;
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `conversations/${event.params.conversationId}/members/${event.params.memberUid}`,
      data: data
        ? {
            uid: data.uid || event.params.memberUid,
            role: data.role || "member",
            membershipStatus: data.membershipStatus || "removed",
          }
        : null,
    });
  }
);

exports.mirrorPostAuth = onDocumentWritten(
  { document: "posts/{postId}", database: DATABASE_ID },
  async (event) => {
    if (!mirrorDb) return;
    const after = event.data?.after;
    const data = after?.exists ? after.data() : null;
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `posts/${event.params.postId}`,
      data: data
        ? {
            authorId: data.authorId || "",
            visibility: data.visibility || "private",
            moderationStatus: data.moderationStatus || "hidden",
            institutionId: data.institutionId || "",
            communityId: data.communityId || "",
          }
        : null,
    });
  }
);

exports.mirrorUserBlockAuth = onDocumentWritten(
  { document: "users/{userId}/blocks/{blockedUid}", database: DATABASE_ID },
  async (event) => {
    if (!mirrorDb) return;
    const after = event.data?.after;
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `users/${event.params.userId}/blocks/${event.params.blockedUid}`,
      data: after?.exists ? { blockedUid: event.params.blockedUid } : null,
    });
  }
);

exports.mirrorUserVerificationAuth = onDocumentWritten(
  { document: "users/{userId}", database: DATABASE_ID },
  async (event) => {
    if (!mirrorDb) return;
    const after = event.data?.after;
    const data = after?.exists ? after.data() : null;
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `users/${event.params.userId}`,
      data: data
        ? {
            approvedVerificationStatus: data.approvedVerificationStatus || "Unverified",
            approvedRole: data.approvedRole || "Unassigned",
            verifiedInstitutionId: data.verifiedInstitutionId || "",
            accountStatus: data.accountStatus || "active",
          }
        : null,
    });
  }
);

exports.mirrorPublicProfileAuth = onDocumentWritten(
  { document: "publicProfiles/{profileUid}", database: DATABASE_ID },
  async (event) => {
    if (!mirrorDb) return;
    const after = event.data?.after;
    const data = after?.exists ? after.data() : null;
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `publicProfiles/${event.params.profileUid}`,
      data: data
        ? {
            discoverable: data.discoverable === true,
            accountStatus: data.accountStatus || "active",
            profileVisibility: data.profileVisibility || "public",
            verifiedInstitutionId: data.verifiedInstitutionId || "",
          }
        : null,
    });
  }
);

exports.mirrorPortfolioItemAuth = onDocumentWritten(
  { document: "portfolioItems/{itemId}", database: DATABASE_ID },
  async (event) => {
    const after = event.data?.after;
    const before = event.data?.before;
    const data = after?.exists ? after.data() : null;
    if (mirrorDb) {
      await syncStorageAuthMirrorDoc({
        mirrorDb,
        path: `portfolioItems/${event.params.itemId}`,
        data: data
          ? {
              userId: data.userId || "",
              visibility: data.visibility || "public",
              institutionId: data.institutionId || "",
            }
          : null,
      });
    }
    // Award authoritative verified_achievement reputation when transitioning -> verified
    const prevState = before?.exists ? before.data()?.verificationState : null;
    if (data && data.verificationState === "verified" && prevState !== "verified" && data.userId) {
      try {
        await recordAuthoritativeReputationEvent({
          db,
          FieldValue,
          userId: data.userId,
          actorUid: data.verifiedBy || "system_verifier",
          eventType: "verified_achievement",
          sourceType: "portfolio_item",
          sourceId: event.params.itemId,
          reason: `Verified portfolio achievement: ${String(data.title || "Achievement").slice(0, 120)}`,
          verifiedBy: data.verifiedBy || "system_verifier",
        });
      } catch (_) {
        // Non-fatal if duplicate or capped
      }
    }
  }
);

exports.onMentorshipSessionCompleted = onDocumentWritten(
  { document: "mentorshipSessions/{sessionId}", database: DATABASE_ID },
  async (event) => {
    const after = event.data?.after;
    const before = event.data?.before;
    const data = after?.exists ? after.data() : null;
    const prevStatus = before?.exists ? before.data()?.status : null;
    if (data && data.status === "completed" && prevStatus !== "completed" && data.mentorUid) {
      try {
        await recordAuthoritativeReputationEvent({
          db,
          FieldValue,
          userId: data.mentorUid,
          actorUid: data.menteeUid || "system_mentorship",
          eventType: "completed_mentorship",
          sourceType: "mentorship_session",
          sourceId: event.params.sessionId,
          reason: `Completed mentorship session: ${String(data.topic || "Academic Mentorship").slice(0, 120)}`,
          verifiedBy: data.menteeUid || "system_mentorship",
        });
      } catch (_) {
        // Non-fatal if duplicate or capped
      }
    }
  }
);

exports.mirrorStoryAuth = onDocumentWritten(
  { document: "stories/{storyId}", database: DATABASE_ID },
  async (event) => {
    if (!mirrorDb) return;
    const after = event.data?.after;
    const data = after?.exists ? after.data() : null;
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `stories/${event.params.storyId}`,
      data: data
        ? {
            authorId: data.authorId || "",
            visibility: data.visibility || "private",
            moderationStatus: data.moderationStatus || "hidden",
            institutionId: data.institutionId || "",
            expiresAt: data.expiresAt || null,
          }
        : null,
    });
  }
);

exports.mirrorProjectAuth = onDocumentWritten(
  { document: "projects/{projectId}", database: DATABASE_ID },
  async (event) => {
    if (!mirrorDb) return;
    const after = event.data?.after;
    const data = after?.exists ? after.data() : null;
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `projects/${event.params.projectId}`,
      data: data
        ? {
            ownerId: data.ownerId || "",
            status: data.status || "active",
          }
        : null,
    });
  }
);

exports.mirrorProjectMemberAuth = onDocumentWritten(
  { document: "projects/{projectId}/members/{memberUid}", database: DATABASE_ID },
  async (event) => {
    if (!mirrorDb) return;
    const after = event.data?.after;
    const data = after?.exists ? after.data() : null;
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `projects/${event.params.projectId}/members/${event.params.memberUid}`,
      data: data
        ? {
            uid: data.uid || event.params.memberUid,
            role: data.role || "member",
          }
        : null,
    });
  }
);

exports.mirrorCommunityMemberAuth = onDocumentWritten(
  { document: "communities/{communityId}/members/{memberUid}", database: DATABASE_ID },
  async (event) => {
    if (!mirrorDb) return;
    const after = event.data?.after;
    const data = after?.exists ? after.data() : null;
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `communities/${event.params.communityId}/members/${event.params.memberUid}`,
      data: data
        ? {
            uid: data.uid || event.params.memberUid,
            membershipStatus: data.membershipStatus || "removed",
          }
        : null,
    });
  }
);

exports.mirrorEventAuth = onDocumentWritten(
  { document: "events/{eventId}", database: DATABASE_ID },
  async (event) => {
    if (!mirrorDb) return;
    const after = event.data?.after;
    const data = after?.exists ? after.data() : null;
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `events/${event.params.eventId}`,
      data: data
        ? {
            organizerUid: data.organizerUid || "",
            status: data.status || "active",
          }
        : null,
    });
  }
);

exports.mirrorMediaAuth = onDocumentWritten(
  { document: "media/{mediaId}", database: DATABASE_ID },
  async (event) => {
    if (!mirrorDb) return;
    const after = event.data?.after;
    const data = after?.exists ? after.data() : null;
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `media/${event.params.mediaId}`,
      data: data
        ? {
            ownerUid: data.ownerUid || "",
            parentId: data.parentId || "",
            accessScope: data.accessScope || "profile",
            uploadStatus: data.uploadStatus || "pending",
          }
        : null,
    });
  }
);

// =============================================================================
// SECTION A: USER-ACCESSIBLE CALLABLE APIs
// (Strict Auth + App Check + Rate Limiting + Input Validation)
// =============================================================================
exports.getAuthorizedFeed = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) throw new HttpsError("unauthenticated", "Sign in required.", { appErrorCode: APP_ERROR_CODES.AUTH_REQUIRED });
    const rl = await checkRateLimit({
      db,
      FieldValue,
      bucketKey: `feed:${request.auth.uid}`,
      maxRequests: 60,
      windowMs: 60 * 1000,
    });
    if (!rl.allowed) throw new HttpsError("resource-exhausted", "Feed rate limit exceeded.", { appErrorCode: APP_ERROR_CODES.RATE_LIMITED });
    return getAuthorizedFeedItems({
      db,
      callerUid: request.auth.uid,
      limitCount: request.data?.limit,
      cursor: request.data?.cursor || null,
      mode: request.data?.mode || "for_you",
      myCampusOnly: request.data?.myCampusOnly === true,
      topicFilter: request.data?.topicFilter || "",
      sortMode: request.data?.sortMode || "recommended",
    });
  }
);

exports.universalSearch = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.", {
        appErrorCode: APP_ERROR_CODES.AUTH_REQUIRED,
      });
    }
    const rl = await checkRateLimit({
      db,
      FieldValue,
      bucketKey: `usearch:${request.auth.uid}`,
      maxRequests: 40,
      windowMs: 60 * 1000,
    });
    if (!rl.allowed) {
      throw new HttpsError("resource-exhausted", "Search rate limit exceeded.", {
        appErrorCode: APP_ERROR_CODES.RATE_LIMITED,
      });
    }
    try {
      return await universalSearchHandler({
        db,
        callerUid: request.auth.uid,
        query: request.data?.query || "",
        category: request.data?.category || "all",
        limitPerType: request.data?.limitPerType || 15,
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

exports.getAuthorizedStories = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) throw new HttpsError("unauthenticated", "Sign in required.", { appErrorCode: APP_ERROR_CODES.AUTH_REQUIRED });
    const rl = await checkRateLimit({
      db,
      FieldValue,
      bucketKey: `stories:${request.auth.uid}`,
      maxRequests: 60,
      windowMs: 60 * 1000,
    });
    if (!rl.allowed) throw new HttpsError("resource-exhausted", "Stories rate limit exceeded.", { appErrorCode: APP_ERROR_CODES.RATE_LIMITED });
    return getAuthorizedStoryItems({
      db,
      callerUid: request.auth.uid,
      limitCount: request.data?.limit,
      cursor: request.data?.cursor || null,
    });
  }
);

exports.initializeMediaUpload = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.", { appErrorCode: APP_ERROR_CODES.AUTH_REQUIRED });
    }
    const rl = await checkRateLimit({
      db,
      FieldValue,
      bucketKey: `media_init:${request.auth.uid}`,
      maxRequests: 30,
      windowMs: 60 * 1000,
    });
    if (!rl.allowed) {
      throw new HttpsError("resource-exhausted", "Upload rate limit exceeded.", { appErrorCode: APP_ERROR_CODES.RATE_LIMITED });
    }
    const { accessScope, parentId, requestId, mimeType, sizeBytes, mediaId, idempotencyKey } = request.data || {};
    const exec = () =>
      initializeMediaUploadHandler({
        db,
        mirrorDb,
        FieldValue,
        callerUid: request.auth.uid,
        isAdmin: request.auth.token.admin === true,
        accessScope,
        parentId,
        requestId,
        mimeType,
        sizeBytes,
        mediaId,
      });

    try {
      if (idempotencyKey) {
        return await withIdempotency({
          db,
          FieldValue,
          idempotencyKey,
          actorUid: request.auth.uid,
          operation: "initializeMediaUpload",
          run: exec,
        });
      }
      return await exec();
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

exports.finalizeMediaUpload = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.", { appErrorCode: APP_ERROR_CODES.AUTH_REQUIRED });
    }
    const { mediaId, checksumSha256 } = request.data || {};
    try {
      return await finalizeMediaUploadHandler({
        db,
        mirrorDb,
        FieldValue,
        callerUid: request.auth.uid,
        mediaId,
        checksumSha256,
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

exports.searchDiscoverableProfiles = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required to discover profiles.", {
        appErrorCode: APP_ERROR_CODES.AUTH_REQUIRED,
      });
    }
    const callerUid = request.auth.uid;
    const rl = await checkRateLimit({
      db,
      FieldValue,
      bucketKey: `search:${callerUid}`,
      maxRequests: 30,
      windowMs: 60 * 1000,
    });
    if (!rl.allowed) {
      throw new HttpsError("resource-exhausted", "Search rate limit exceeded.", {
        appErrorCode: APP_ERROR_CODES.RATE_LIMITED,
      });
    }

    try {
      return await searchDiscoverableProfilesHandler({
        db,
        callerUid,
        query: request.data?.query || "",
        institution: request.data?.institution || "",
        skill: request.data?.skill || "",
        interest: request.data?.interest || "",
        limitCount: request.data?.limit || 30,
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

exports.registerPhoneDiscovery = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.", {
        appErrorCode: APP_ERROR_CODES.AUTH_REQUIRED,
      });
    }
    const rl = await checkRateLimit({
      db,
      FieldValue,
      bucketKey: `phone_disc:${request.auth.uid}`,
      maxRequests: 10,
      windowMs: 15 * 60 * 1000,
    });
    if (!rl.allowed) {
      throw new HttpsError("resource-exhausted", "Too many phone discovery preference changes.", {
        appErrorCode: APP_ERROR_CODES.RATE_LIMITED,
      });
    }

    try {
      const authUser = await admin.auth().getUser(request.auth.uid);
      return await syncPhoneDiscoveryHandler({
        db,
        FieldValue,
        callerUid: request.auth.uid,
        authPhoneNumber: authUser.phoneNumber || request.auth.token.phone_number || "",
        phoneDiscoveryEnabled: request.data?.phoneDiscoveryEnabled === true,
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

exports.matchContacts = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.", {
        appErrorCode: APP_ERROR_CODES.AUTH_REQUIRED,
      });
    }
    try {
      return await matchContactsHandler({
        db,
        FieldValue,
        callerUid: request.auth.uid,
        phoneNumbers: request.data?.phoneNumbers,
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

// =============================================================================
// 5. VERIFICATION REVIEW & REFRESH TOKEN REVOCATION
// =============================================================================
exports.reviewVerificationRequest = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const isReviewer =
      request.auth?.token?.verificationReviewer === true ||
      request.auth?.token?.admin === true;
    if (!request.auth || !isReviewer) {
      throw new HttpsError("permission-denied", "Only authorized verification reviewers can perform this action.");
    }
    const { requestId, targetUid, decision, approvedRole, verifiedInstitutionId, reason } = request.data || {};
    try {
      return await executeVerificationDecision({
        db,
        mirrorDb,
        authAdmin: admin.auth(),
        FieldValue,
        actorUid: request.auth.uid,
        requestId,
        targetUidOverride: targetUid,
        decision,
        approvedRole,
        verifiedInstitutionId,
        reason,
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

// =============================================================================
// 6. AUDITED LEAST-PRIVILEGE MODERATION MEDIA ACCESS (REQUIRES OPEN REPORT)
// =============================================================================
exports.requestModeratedMediaAccess = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth || (request.auth.token.moderator !== true && request.auth.token.admin !== true)) {
      throw new HttpsError("permission-denied", "Moderator privileges required.");
    }
    const { reportId, storagePath, justification } = request.data || {};
    if (!reportId || !storagePath || String(justification || "").trim().length < 10) {
      throw new HttpsError("invalid-argument", "reportId, storagePath, and justification (>= 10 chars) are required.");
    }

    const reportSnap = await db.collection("reports").doc(String(reportId)).get();
    if (!reportSnap.exists || !["open", "reviewing"].includes(reportSnap.data()?.status)) {
      throw new HttpsError("failed-precondition", "An active open or reviewing abuse report is required.");
    }

    const [signedUrl] = await admin
      .storage()
      .bucket()
      .file(String(storagePath))
      .getSignedUrl({
        action: "read",
        expires: Date.now() + 15 * 60 * 1000, // 15-minute short-lived URL
      });

    await db.collection("auditLogs").add({
      action: "moderated_media_access_granted",
      actorUid: request.auth.uid,
      reportId: String(reportId),
      storagePath: String(storagePath).slice(0, 300),
      justification: String(justification).trim().slice(0, 300),
      expiresInMinutes: 15,
      createdAt: FieldValue.serverTimestamp(),
    });

    return { ok: true, signedUrl, expiresInSeconds: 900 };
  }
);

// =============================================================================
// 7. COMPLETE FAIL-CLOSED, RETRY-SAFE ACCOUNT DELETION & WEB INTAKE
// =============================================================================
exports.purgeUserData = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.");
    }
    const isAdmin = request.auth.token.admin === true;
    const targetUid = isAdmin && request.data?.targetUid ? String(request.data.targetUid) : request.auth.uid;

    try {
      return await executeCompleteAccountDeletion({
        db,
        mirrorDb,
        authAdmin: admin.auth(),
        storageBucket: admin.storage().bucket(),
        FieldValue,
        targetUid,
        authTimeSeconds: Number(request.auth.token.auth_time || 0),
        isAdminActor: isAdmin,
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

/**
 * Public HTTPS intake endpoint for /public/legal/account-deletion.html so web-initiated
 * account deletion requests are genuinely recorded, validated, rate-limited, and tracked.
 */
exports.submitWebDeletionRequest = onRequest(
  {
    cors: [
      "https://gen-lang-client-0021037217.web.app",
      "https://gen-lang-client-0021037217.firebaseapp.com",
    ],
  },
  async (req, res) => {
  if (req.method !== "POST") {
    res.status(405).json({ ok: false, error: "Method not allowed" });
    return;
  }
  const email = String(req.body?.email || "").trim().toLowerCase().slice(0, 160);
  const username = String(req.body?.username || "").trim().replace(/^@/, "").toLowerCase().slice(0, 40);
  const reason = String(req.body?.reason || "").trim().slice(0, 500);

  if (!email || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email) || username.length < 3) {
    res.status(400).json({ ok: false, error: "Provide a valid account email and @username." });
    return;
  }

  const rl = await checkRateLimit({
    db,
    FieldValue,
    bucketKey: `web_del:${crypto.createHash("sha256").update(email).digest("hex").slice(0, 16)}`,
    maxRequests: 3,
    windowMs: 60 * 60 * 1000,
  });
  if (!rl.allowed) {
    res.status(429).json({ ok: false, error: "Too many requests. Please wait before retrying." });
    return;
  }

  const trackingId = `DEL-${crypto.randomBytes(5).toString("hex").toUpperCase()}`;
  await db.collection("deletionRequests").doc(trackingId).set({
    trackingId,
    emailHash: crypto.createHash("sha256").update(email).digest("hex"),
    usernameLower: username,
    reason,
    source: "web_form",
    status: "pending_email_verification",
    createdAt: FieldValue.serverTimestamp(),
  });

  res.status(200).json({
    ok: true,
    trackingId,
    status: "pending_email_verification",
    message: "Your deletion request has been logged. An operator will verify ownership via your registered email within 7 business days.",
  });
});

// =============================================================================
// 8. ADMIN INSTITUTIONAL, OFFICIAL PUBLISHING & MODERATION WORKFLOWS
// =============================================================================
exports.adminManageInstitution = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth || request.auth.token.admin !== true) {
      throw new HttpsError("permission-denied", "Platform administrator privileges required.");
    }
    const { institutionId, name, shortCode, domain, departmentId, departmentName } = request.data || {};
    if (!institutionId || !name) {
      throw new HttpsError("invalid-argument", "institutionId and name are required.");
    }
    const now = FieldValue.serverTimestamp();
    const instRef = db.collection("institutions").doc(String(institutionId));
    await instRef.set(
      {
        institutionId: String(institutionId),
        name: String(name).slice(0, 120),
        shortCode: String(shortCode || "").slice(0, 24),
        verifiedDomain: String(domain || "").slice(0, 120),
        status: "verified",
        updatedAt: now,
      },
      { merge: true }
    );
    if (departmentId && departmentName) {
      await instRef.collection("departments").doc(String(departmentId)).set(
        {
          departmentId: String(departmentId),
          name: String(departmentName).slice(0, 120),
          institutionId: String(institutionId),
          updatedAt: now,
        },
        { merge: true }
      );
    }
    await db.collection("auditLogs").add({
      action: "institution_upserted",
      actorUid: request.auth.uid,
      institutionId: String(institutionId),
      createdAt: now,
    });
    return { ok: true, institutionId: String(institutionId) };
  }
);

exports.adminPublishOfficialContent = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.");
    }
    const isAdmin = request.auth.token.admin === true;
    const { contentType, institutionId, payload } = request.data || {};

    if (!["announcement", "opportunity", "club", "event", "community"].includes(contentType) || !institutionId || !payload) {
      throw new HttpsError("invalid-argument", "Provide valid contentType, institutionId, and payload.");
    }

    // Authoritative Firestore check (prevents stale institutional claims!)
    let authorized = isAdmin;
    if (!authorized) {
      const userSnap = await db.collection("users").doc(request.auth.uid).get();
      const userData = userSnap.exists ? userSnap.data() || {} : {};
      authorized =
        userData.accountStatus !== "suspended" &&
        userData.approvedVerificationStatus === "Verified" &&
        userData.verifiedInstitutionId === String(institutionId) &&
        isOfficialPublisherRole(userData.approvedRole);
    }
    if (!authorized) {
      throw new HttpsError("permission-denied", "Not authorized to publish official content for this institution.");
    }

    const now = FieldValue.serverTimestamp();
    const collectionMap = {
      announcement: "officialAnnouncements",
      opportunity: "opportunities",
      club: "clubs",
      event: "events",
      community: "communities",
    };
    const docRef = db.collection(collectionMap[contentType]).doc();
    await docRef.set({
      ...payload,
      institutionId: String(institutionId),
      publisherUid: request.auth.uid,
      organizerUid: request.auth.uid,
      createdBy: request.auth.uid,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("auditLogs").add({
      action: `official_${contentType}_published`,
      actorUid: request.auth.uid,
      institutionId: String(institutionId),
      targetId: docRef.id,
      createdAt: now,
    });
    return { ok: true, id: docRef.id };
  }
);

exports.moderatorResolveReport = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const isMod = Boolean(
      request.auth &&
      (request.auth.token.moderator === true || request.auth.token.admin === true)
    );
    const { reportId, status, moderatorNote, action } = request.data || {};
    try {
      return await moderatorResolveReportHandler({
        db,
        FieldValue,
        moderatorUid: request.auth?.uid || "",
        isModeratorClaim: isMod,
        reportId,
        status,
        moderatorNote: moderatorNote || "",
        action: action || "none",
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

// =============================================================================
// SECTION B (CONT.): ADMIN BACKGROUND CLEANUP & SCHEMA MIGRATION MAINTENANCE
// =============================================================================
exports.adminRunBackgroundCleanup = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth || request.auth.token.admin !== true) {
      throw new HttpsError("permission-denied", "Platform administrator privileges required.", {
        appErrorCode: APP_ERROR_CODES.FORBIDDEN,
      });
    }
    try {
      const result = await runBackgroundCleanupJob({ db, mirrorDb, FieldValue });
      await db.collection("auditLogs").add({
        action: "background_cleanup_executed",
        actorUid: request.auth.uid,
        jobId: result.jobId,
        expiredStoriesRemoved: result.expiredStoriesRemoved,
        staleRateLimitsPurged: result.staleRateLimitsPurged,
        expiredIdempotencyPurged: result.expiredIdempotencyPurged,
        createdAt: FieldValue.serverTimestamp(),
      });
      return result;
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

// =============================================================================
// PHASE 5 — AUTHORIZED PROFILE BUNDLE, PORTFOLIO VERIFICATION & REPUTATION APIs
// =============================================================================
exports.getAuthorizedProfileBundle = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.", {
        appErrorCode: APP_ERROR_CODES.AUTH_REQUIRED,
      });
    }
    const rl = await checkRateLimit({
      db,
      FieldValue,
      bucketKey: `profile_bundle:${request.auth.uid}`,
      maxRequests: 60,
      windowMs: 60 * 1000,
    });
    if (!rl.allowed) {
      throw new HttpsError("resource-exhausted", "Profile lookup rate limit exceeded.", {
        appErrorCode: APP_ERROR_CODES.RATE_LIMITED,
      });
    }
    try {
      return await getAuthorizedProfileBundle({
        db,
        callerUid: request.auth.uid,
        targetUid: request.data?.targetUid || request.auth.uid,
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

exports.adminRecordReputationEvent = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const isAuthorized =
      request.auth?.token?.admin === true ||
      request.auth?.token?.moderator === true ||
      request.auth?.token?.verificationReviewer === true;
    if (!request.auth || !isAuthorized) {
      throw new HttpsError("permission-denied", "Authorized reviewer or administrator privileges required.");
    }
    const { userId, eventType, sourceType, sourceId, reason } = request.data || {};
    try {
      return await recordAuthoritativeReputationEvent({
        db,
        FieldValue,
        userId,
        actorUid: request.auth.uid,
        eventType,
        sourceType,
        sourceId,
        reason,
        verifiedBy: request.auth.uid,
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

exports.adminRevokeReputationEvent = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth || (request.auth.token.admin !== true && request.auth.token.moderator !== true)) {
      throw new HttpsError("permission-denied", "Moderator or administrator privileges required.");
    }
    const { eventId, reason } = request.data || {};
    try {
      return await revokeReputationEvent({
        db,
        FieldValue,
        eventId,
        actorUid: request.auth.uid,
        reason,
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

exports.adminVerifyPortfolioItem = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const isAuthorized =
      request.auth?.token?.admin === true ||
      request.auth?.token?.verificationReviewer === true;
    if (!request.auth || !isAuthorized) {
      throw new HttpsError("permission-denied", "Verification reviewer privileges required.");
    }
    const { itemId, decision, note } = request.data || {};
    if (!itemId || !["verified", "self_reported"].includes(decision)) {
      throw new HttpsError("invalid-argument", "Provide valid itemId and decision ('verified' or 'self_reported').");
    }
    const ref = db.collection("portfolioItems").doc(String(itemId));
    const snap = await ref.get();
    if (!snap.exists) {
      throw new HttpsError("not-found", "Portfolio item not found.");
    }
    const now = FieldValue.serverTimestamp();
    await ref.update({
      verificationState: decision,
      verifiedBy: decision === "verified" ? request.auth.uid : "",
      verificationNote: String(note || "").slice(0, 240),
      verifiedAt: decision === "verified" ? now : null,
      updatedAt: now,
    });
    return { ok: true, itemId: String(itemId), verificationState: decision };
  }
);

// =============================================================================
// PHASE 6 — VERIFIED CAMPUS, INSTITUTION ADMINISTRATION & ANONYMOUS HELP APIs
// =============================================================================
exports.verifyInstitutionalEmail = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.");
    }
    const { institutionId, requestedRole } = request.data || {};
    try {
      return await verifyInstitutionalEmailHandler({
        db,
        mirrorDb,
        FieldValue,
        callerUid: request.auth.uid,
        callerEmail: request.auth.token?.email || "",
        callerEmailVerified: request.auth.token?.email_verified === true,
        institutionId,
        requestedRole: requestedRole || "College Student",
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

exports.institutionAdminReviewMember = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.");
    }
    const { institutionId, targetUid, requestId, decision, approvedRole, reason } = request.data || {};
    try {
      return await institutionAdminReviewMemberHandler({
        db,
        mirrorDb,
        auth: admin.auth(),
        FieldValue,
        actorUid: request.auth.uid,
        actorIsGlobalReviewer: request.auth.token?.verificationReviewer === true,
        institutionId,
        targetUid,
        requestId: requestId || "",
        decision,
        approvedRole: approvedRole || "College Student",
        reason: reason || "",
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

exports.submitAnonymousQuestion = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.");
    }
    const rl = await checkRateLimit({
      db,
      FieldValue,
      bucketKey: `anon_q:${request.auth.uid}`,
      maxRequests: 10,
      windowMs: 15 * 60 * 1000,
    });
    if (!rl.allowed) {
      throw new HttpsError("resource-exhausted", "Too many anonymous questions posted recently. Please wait.");
    }
    const { institutionId, category, title, question } = request.data || {};
    try {
      return await submitAnonymousQuestionHandler({
        db,
        FieldValue,
        callerUid: request.auth.uid,
        institutionId: institutionId || "",
        category: category || "Academics",
        title: title || "",
        question: question || "",
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

// =============================================================================
// PHASE 7 — CAREER HUB & COLLABORATION TRIGGERS & CALLABLES
// =============================================================================

exports.mirrorOpportunityAuth = onDocumentWritten(
  { document: "opportunities/{opportunityId}", database: DATABASE_ID },
  async (event) => {
    const after = event.data?.after?.exists ? event.data.after.data() : null;
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `opportunities/${event.params.opportunityId}`,
      data: after
        ? {
            publisherUid: String(after.publisherUid || ""),
            institutionId: String(after.institutionId || ""),
            status: String(after.status || "published"),
          }
        : null,
    });
  }
);

exports.onOpportunityApplicationStatusChanged = onDocumentWritten(
  { document: "opportunities/{opportunityId}/applications/{applicationId}", database: DATABASE_ID },
  async (event) => {
    const beforeStatus = event.data?.before?.exists ? String(event.data.before.data()?.status || "") : "";
    const afterData = event.data?.after?.exists ? event.data.after.data() : null;
    if (!afterData) return;
    await notifyApplicationStatusChangeHandler({
      db,
      FieldValue,
      opportunityId: event.params.opportunityId,
      applicationId: event.params.applicationId,
      beforeStatus,
      afterData,
    });
  }
);

exports.sendAlumniNetworkingRequest = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.");
    }
    const { alumniUid, topic, note } = request.data || {};
    try {
      return await sendAlumniNetworkingRequestHandler({
        db,
        FieldValue,
        callerUid: request.auth.uid,
        alumniUid,
        topic: topic || "Career Advice",
        note: note || "",
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

exports.reviewProjectApplication = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.");
    }
    const { projectId, applicationId, decision, reviewNote } = request.data || {};
    try {
      return await reviewProjectApplicationHandler({
        db,
        mirrorDb,
        FieldValue,
        actorUid: request.auth.uid,
        projectId,
        applicationId,
        decision,
        reviewNote: reviewNote || "",
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

// =============================================================================
// PHASE 8 — ABUSE PREVENTION, MODERATION APPEALS, AI QUOTA & TELEMETRY
// =============================================================================

exports.enforceActionRateLimit = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.");
    }
    const { actionType } = request.data || {};
    try {
      return await enforceActionRateLimitHandler({
        db,
        FieldValue,
        actorKey: request.auth.uid,
        actionType,
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

exports.submitModerationReport = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.");
    }
    const { targetType, targetId, parentTargetId, institutionId, category, reason, details } =
      request.data || {};
    try {
      return await submitModerationReportHandler({
        db,
        FieldValue,
        reporterUid: request.auth.uid,
        targetType,
        targetId,
        parentTargetId: parentTargetId || "",
        institutionId: institutionId || "",
        category: category || "General Safety",
        reason,
        details: details || "",
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

exports.submitModerationAppeal = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.");
    }
    const { restrictionId, actionId, targetType, targetId, reason } = request.data || {};
    try {
      return await submitModerationAppealHandler({
        db,
        FieldValue,
        appellantUid: request.auth.uid,
        restrictionId: restrictionId || "",
        actionId: actionId || "",
        targetType: targetType || "account",
        targetId: targetId || request.auth.uid,
        reason,
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

exports.resolveModerationAppeal = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const isMod = Boolean(
      request.auth &&
      (request.auth.token.moderator === true || request.auth.token.admin === true)
    );
    const { appealId, decision, reviewerNote } = request.data || {};
    try {
      return await resolveModerationAppealHandler({
        db,
        FieldValue,
        moderatorUid: request.auth?.uid || "",
        isModeratorClaim: isMod,
        appealId,
        decision,
        reviewerNote: reviewerNote || "",
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

exports.checkAiAssistantQuota = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.");
    }
    try {
      return await enforceActionRateLimitHandler({
        db,
        FieldValue,
        actorKey: request.auth.uid,
        actionType: "ai_assistant_daily",
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);

exports.reportOperationalHealthEvent = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required.");
    }
    const { eventCategory, errorCode, severity, count, appVersion } = request.data || {};
    try {
      return await recordOperationalMetricHandler({
        db,
        FieldValue,
        actorUid: request.auth.uid,
        eventCategory,
        errorCode: errorCode || "",
        severity: severity || "info",
        count: count || 1,
        appVersion: appVersion || "",
      });
    } catch (err) {
      throw mapToHttpsError(err);
    }
  }
);


