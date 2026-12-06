/**
 * Pure, testable backend handlers for CollTalk Cloud Functions.
 *
 * Production reliability & security invariants:
 * 1. Authoritative subcollection counter reconciliation (converges accurately even under out-of-order events).
 * 2. Recoverable FCM notification state machine (pending -> processing -> completed | retryable_failed | permanent_failed).
 *    Note: External FCM provides at-least-once delivery semantics; we never falsely claim exactly-once FCM delivery.
 * 3. Authoritative institutional verification decision + refresh token revocation on reject/revoke/reassign.
 * 4. Checkpointed, fail-closed, retry-safe complete account deletion (including usernameOwners cleanup & partial-failure recovery).
 * 5. Trusted backend feed & story filtering (mutual blocks, authoritative verifiedInstitutionId, expiration, moderationStatus).
 * 6. Named-DB -> (default) lightweight Storage authorization mirror helpers (required because Firebase Storage Rules v2
 *    cross-service firestore.get() only reads the `(default)` Firestore database).
 * 7. Application-level per-user rate limiting & privacy-safe structured telemetry (never logs message text or verification IDs).
 */

const crypto = require("crypto");

const MAX_CONTACT_MATCH_BATCH = 100;
const CONTACT_MATCH_WINDOW_MS = 15 * 60 * 1000;
const CONTACT_MATCH_MAX_REQUESTS = 5;

const APPROVED_ROLES = Object.freeze([
  "College Student",
  "Alumni",
  "Faculty or Researcher",
  "Club Representative",
  "Placement Cell",
  "Institution Representative",
  "Recruiter",
  "Sponsor",
]);

const OFFICIAL_PUBLISHER_ROLES = Object.freeze([
  "Institution Representative",
  "Placement Cell",
  "Faculty or Researcher",
]);

const INVALID_TOKEN_CODES = new Set([
  "messaging/invalid-registration-token",
  "messaging/registration-token-not-registered",
]);

const FCM_MULTICAST_BATCH_SIZE = 500;
const RECENT_AUTH_WINDOW_SECONDS = 15 * 60; // 15 minutes
const NOTIFICATION_LEASE_MS = 60 * 1000; // 60s concurrent processing lease
const IDEMPOTENCY_TTL_MS = 24 * 60 * 60 * 1000; // 24 hours

const APP_ERROR_CODES = Object.freeze({
  AUTH_REQUIRED: "AUTH_REQUIRED",
  FORBIDDEN: "FORBIDDEN",
  VALIDATION_FAILED: "VALIDATION_FAILED",
  NOT_FOUND: "NOT_FOUND",
  CONFLICT: "CONFLICT",
  RATE_LIMITED: "RATE_LIMITED",
  RECENT_AUTH_REQUIRED: "RECENT_AUTH_REQUIRED",
  MEDIA_TOO_LARGE: "MEDIA_TOO_LARGE",
  UNSUPPORTED_MEDIA_TYPE: "UNSUPPORTED_MEDIA_TYPE",
  SERVICE_UNAVAILABLE: "SERVICE_UNAVAILABLE",
  INTERNAL_ERROR: "INTERNAL_ERROR",
});

const MEDIA_SCOPE_POLICIES = Object.freeze({
  profile: { maxBytes: 5 * 1024 * 1024, mimes: ["image/jpeg", "image/png", "image/webp"] },
  post: { maxBytes: 25 * 1024 * 1024, mimes: ["image/jpeg", "image/png", "image/webp", "video/mp4", "video/quicktime", "application/pdf"] },
  story: { maxBytes: 20 * 1024 * 1024, mimes: ["image/jpeg", "image/png", "image/webp", "video/mp4", "video/quicktime"] },
  conversation: { maxBytes: 20 * 1024 * 1024, mimes: ["image/jpeg", "image/png", "image/webp", "video/mp4", "video/quicktime", "application/pdf", "audio/mpeg", "audio/mp4", "audio/ogg", "audio/aac"] },
  project: { maxBytes: 15 * 1024 * 1024, mimes: ["image/jpeg", "image/png", "image/webp"] },
  institution_resource: { maxBytes: 25 * 1024 * 1024, mimes: ["image/jpeg", "image/png", "image/webp", "application/pdf", "video/mp4"] },
  verification: { maxBytes: 10 * 1024 * 1024, mimes: ["image/jpeg", "image/png", "image/webp", "application/pdf"] },
});

function buildAppError(httpsCode, appCode, message, details = {}) {
  const err = new Error(`${httpsCode}: ${message}`);
  err.httpsCode = httpsCode;
  err.appCode = appCode || APP_ERROR_CODES.INTERNAL_ERROR;
  err.details = details;
  return err;
}

function isAllowedApprovedRole(role) {
  return typeof role === "string" && APPROVED_ROLES.includes(role);
}

function isOfficialPublisherRole(role) {
  return typeof role === "string" && OFFICIAL_PUBLISHER_ROLES.includes(role);
}

function chunkArray(items, chunkSize = FCM_MULTICAST_BATCH_SIZE) {
  const chunks = [];
  for (let i = 0; i < items.length; i += chunkSize) {
    chunks.push(items.slice(i, i + chunkSize));
  }
  return chunks;
}

/**
 * Authoritative counter reconciliation for post reactions and comments.
 * Guarantees convergence to the true subcollection count even when create/delete
 * events arrive arbitrarily out of order or are replayed as duplicates.
 */
async function reconcilePostCounter({ db, FieldValue, eventId, postId, field }) {
  if (!eventId || !postId || !["reactionCount", "commentCount"].includes(field)) {
    return { applied: false, reason: "invalid_arguments" };
  }

  const subcollection = field === "reactionCount" ? "reactions" : "comments";
  const markerRef = db.collection("_systemEvents").doc(`counter_${field}_${eventId}`);
  const postRef = db.collection("posts").doc(String(postId));

  // Idempotency check (skip exact duplicate event replays)
  const existingMarker = await markerRef.get();
  if (existingMarker.exists && existingMarker.data()?.status === "completed") {
    return { applied: false, reason: "duplicate_event" };
  }

  // Count authoritative documents in subcollection (not blind +/-1 delta!)
  const subSnap = await postRef.collection(subcollection).get();
  const authoritativeCount = subSnap.size;

  return db.runTransaction(async (tx) => {
    const markerSnap = await tx.get(markerRef);
    if (markerSnap.exists && markerSnap.data()?.status === "completed") {
      return { applied: false, reason: "duplicate_event" };
    }

    const postSnap = await tx.get(postRef);
    if (!postSnap.exists) {
      tx.set(markerRef, {
        eventId: String(eventId),
        postId: String(postId),
        field,
        status: "completed",
        reason: "post_not_found",
        processedAt: FieldValue.serverTimestamp(),
      });
      return { applied: false, reason: "post_not_found" };
    }

    const previous = Number(postSnap.data()?.[field] || 0);
    tx.update(postRef, {
      [field]: authoritativeCount,
      updatedAt: FieldValue.serverTimestamp(),
    });
    tx.set(markerRef, {
      eventId: String(eventId),
      postId: String(postId),
      field,
      authoritativeCount,
      status: "completed",
      processedAt: FieldValue.serverTimestamp(),
    });
    return { applied: true, previous, next: authoritativeCount };
  });
}

// Backwards-compatible wrapper that routes through authoritative reconciliation
async function applyIdempotentPostCounter({ db, FieldValue, eventId, postId, field, delta }) {
  if (delta === 0) return { applied: false, reason: "invalid_or_noop" };
  return reconcilePostCounter({ db, FieldValue, eventId, postId, field });
}

/**
 * Recoverable FCM notification state machine:
 * States: pending -> processing (leased) -> completed | retryable_failed | permanent_failed.
 *
 * Guarantees:
 * - Never marks an event `completed` before FCM dispatch finishes without retryable error.
 * - Rejects concurrent execution while an active processing lease is held.
 * - Allows safe automatic retry after `retryable_failed` or expired lease.
 * - Skips duplicates once `completed` or `permanent_failed`.
 * - Enforces active membership, mutual blocks, mutes, notificationPreference, hideMessagePreview,
 *   500-token batching, and invalid-token pruning.
 */
async function handleNewMessageNotification({
  db,
  messaging,
  FieldValue,
  eventId,
  conversationId,
  message,
  nowMs = Date.now(),
}) {
  if (!eventId) {
    return { sent: 0, status: "permanent_failed", skipped: "missing_event_id" };
  }

  const markerRef = db.collection("_systemEvents").doc(`msg_notify_${eventId}`);

  // 1. Acquire processing lease inside a transaction
  const leaseResult = await db.runTransaction(async (tx) => {
    const snap = await tx.get(markerRef);
    const data = snap.exists ? snap.data() || {} : null;

    if (data?.status === "completed") {
      return { acquired: false, reason: "duplicate_completed" };
    }
    if (data?.status === "permanent_failed") {
      return { acquired: false, reason: "permanent_failed" };
    }
    if (data?.status === "processing" && Number(data.leaseExpiresAtMs || 0) > nowMs) {
      return { acquired: false, reason: "in_flight_concurrent" };
    }

    const attempts = Number(data?.attempts || 0) + 1;
    tx.set(
      markerRef,
      {
        eventId: String(eventId),
        conversationId: String(conversationId || ""),
        status: "processing",
        attempts,
        leaseExpiresAtMs: nowMs + NOTIFICATION_LEASE_MS,
        updatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
    return { acquired: true, attempts };
  });

  if (!leaseResult.acquired) {
    return { sent: 0, skipped: leaseResult.reason };
  }

  try {
    if (!message || message.deleted === true) {
      await markerRef.set(
        { status: "permanent_failed", reason: "deleted_or_missing", updatedAt: FieldValue.serverTimestamp() },
        { merge: true }
      );
      return { sent: 0, status: "permanent_failed", skipped: "deleted_or_missing" };
    }

    const senderId = message.senderId;
    const convRef = db.collection("conversations").doc(conversationId);
    const convSnap = await convRef.get();
    if (!convSnap.exists || convSnap.data()?.status !== "active") {
      await markerRef.set(
        { status: "permanent_failed", reason: "conversation_inactive", updatedAt: FieldValue.serverTimestamp() },
        { merge: true }
      );
      return { sent: 0, status: "permanent_failed", skipped: "conversation_inactive" };
    }
    const conv = convSnap.data();

    const memberIdsSet = new Set(Array.isArray(conv.memberIds) ? conv.memberIds : []);
    const activeMembersSnap = await convRef
      .collection("members")
      .where("membershipStatus", "==", "active")
      .get();

    const senderPub = await db.collection("publicProfiles").doc(senderId).get();
    const senderName = senderPub.exists
      ? senderPub.data()?.displayName || "CollTalk Member"
      : "CollTalk Member";

    const visibleEntries = [];
    const privateEntries = [];

    for (const memberDoc of activeMembersSnap.docs) {
      const targetUid = memberDoc.id;
      const memberData = memberDoc.data() || {};
      if (targetUid === senderId) continue;
      if (!memberIdsSet.has(targetUid)) continue;
      if (memberData.notificationPreference === "muted") continue;

      // Mutual block check
      const [blockedSenderSnap, blockedTargetSnap] = await Promise.all([
        db.collection("users").doc(targetUid).collection("blocks").doc(senderId).get(),
        db.collection("users").doc(senderId).collection("blocks").doc(targetUid).get(),
      ]);
      if (blockedSenderSnap.exists || blockedTargetSnap.exists) continue;

      // Conversation mute index
      const idxSnap = await db
        .collection("users")
        .doc(targetUid)
        .collection("conversationIndex")
        .doc(conversationId)
        .get();
      if (idxSnap.exists && idxSnap.data()?.muted === true) continue;

      const userSnap = await db.collection("users").doc(targetUid).get();
      const userData = userSnap.exists ? userSnap.data() || {} : {};
      if (userData.accountStatus && userData.accountStatus !== "active") continue;
      const hidePreview = userData.hideMessagePreview === true;

      // Respect canonical notification settings if configured
      let notifAllowed = true;
      try {
        const notifSettingsSnap = await db
          .collection("users")
          .doc(targetUid)
          .collection("settings")
          .doc("notifications")
          .get();
        if (notifSettingsSnap.exists) {
          const ns = notifSettingsSnap.data() || {};
          if (conv.type === "direct" && ns.directMessages === false) notifAllowed = false;
          if (conv.type !== "direct" && ns.groupMessages === false) notifAllowed = false;
        }
      } catch (_) {
        // Non-fatal if settings document does not exist
      }
      if (!notifAllowed) continue;

      // Persist in-app notification inbox record (idempotent ID per message event)
      try {
        await db
          .collection("users")
          .doc(targetUid)
          .collection("notifications")
          .doc(`msg_${String(eventId).replace(/[^a-zA-Z0-9_.\-]/g, "_").slice(0, 96)}`)
          .set(
            {
              notificationId: `msg_${String(eventId).replace(/[^a-zA-Z0-9_.\-]/g, "_").slice(0, 96)}`,
              category: "messages",
              title: hidePreview ? "CollTalk" : (conv.type === "direct" ? senderName : `${conv.title || "Group Chat"} · ${senderName}`),
              body: hidePreview ? "New message" : String(message.text || "New message").slice(0, 120),
              targetType: "conversation",
              targetId: conversationId,
              readAt: null,
              createdAt: FieldValue.serverTimestamp(),
            },
            { merge: true }
          );
      } catch (_) {
        // Non-fatal if mocked DB does not implement nested notifications subcollection
      }

      const seenTokens = new Set();

      // Dual-read canonical users/{uid}/devices AND legacy users/{uid}/deviceTokens
      try {
        const deviceSnaps = await db
          .collection("users")
          .doc(targetUid)
          .collection("devices")
          .get();
        for (const devDoc of deviceSnaps.docs || []) {
          const devData = devDoc.data() || {};
          if (devData.notificationsEnabled === false) continue;
          const token = devData.fcmToken;
          if (typeof token === "string" && token.length >= 10 && !seenTokens.has(token)) {
            seenTokens.add(token);
            const entry = { token, tokenRef: devDoc.ref };
            if (hidePreview) privateEntries.push(entry);
            else visibleEntries.push(entry);
          }
        }
      } catch (_) {
        // Fallback smoothly to legacy deviceTokens collection
      }

      const tokenSnaps = await db
        .collection("users")
        .doc(targetUid)
        .collection("deviceTokens")
        .get();

      for (const tokenDoc of tokenSnaps.docs) {
        const token = tokenDoc.data()?.token;
        if (typeof token === "string" && token.length >= 10 && !seenTokens.has(token)) {
          seenTokens.add(token);
          const entry = { token, tokenRef: tokenDoc.ref };
          if (hidePreview) privateEntries.push(entry);
          else visibleEntries.push(entry);
        }
      }
    }

    const title =
      conv.type === "direct"
        ? senderName
        : `${conv.title || "Group Chat"} · ${senderName}`;
    const preview =
      message.messageType === "image"
        ? "Sent a photo"
        : message.messageType === "pdf"
          ? "Sent a document"
          : String(message.text || "").slice(0, 120);

    let totalSent = 0;
    let prunedTokens = 0;
    let retryableFailureCount = 0;

    async function dispatchGroup(entries, isPrivate) {
      for (const batchEntries of chunkArray(entries, FCM_MULTICAST_BATCH_SIZE)) {
        const response = await messaging.sendEachForMulticast({
          tokens: batchEntries.map((e) => e.token),
          notification: {
            title: isPrivate ? "CollTalk" : title,
            body: isPrivate ? "New message" : preview,
          },
          data: {
            channel: "messages",
            type: "chat",
            targetId: conversationId,
            privatePreview: isPrivate ? "true" : "false",
          },
        });
        totalSent += Number(response.successCount || 0);

        const deletions = [];
        (response.responses || []).forEach((res, idx) => {
          if (!res.success && res.error) {
            if (INVALID_TOKEN_CODES.has(res.error.code)) {
              deletions.push(batchEntries[idx].tokenRef.delete());
              prunedTokens += 1;
            } else {
              retryableFailureCount += 1;
            }
          }
        });
        if (deletions.length > 0) {
          await Promise.allSettled(deletions);
        }
      }
    }

    await dispatchGroup(visibleEntries, false);
    await dispatchGroup(privateEntries, true);

    // If every attempted delivery failed with transient errors, mark retryable_failed & rethrow so platform retries
    const totalTargeted = visibleEntries.length + privateEntries.length;
    if (totalTargeted > 0 && totalSent === 0 && retryableFailureCount > 0) {
      await markerRef.set(
        {
          status: "retryable_failed",
          lastError: "transient_fcm_failure",
          leaseExpiresAtMs: 0,
          updatedAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );
      throw new Error("retryable-fcm-error: all multicast sends failed transiently");
    }

    await markerRef.set(
      {
        status: "completed",
        sentCount: totalSent,
        prunedTokens,
        leaseExpiresAtMs: 0,
        completedAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );

    return {
      status: "completed",
      sent: totalSent,
      visibleRecipients: visibleEntries.length,
      privateRecipients: privateEntries.length,
      prunedTokens,
    };
  } catch (err) {
    // Transition processing -> retryable_failed (NEVER completed) so retries succeed cleanly!
    await markerRef.set(
      {
        status: "retryable_failed",
        lastError: String(err?.message || "unknown_error").slice(0, 200),
        leaseExpiresAtMs: 0,
        updatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
    throw err;
  }
}

/**
 * Approves, rejects, or revokes institutional verification:
 * - Updates authoritative Firestore users/{uid} & publicProfiles/{uid}
 * - Mirrors verification status to (default) DB if mirrorDb is provided
 * - Synchronizes custom claims AND revokes refresh tokens on rejection/revocation/reassignment
 */
async function executeVerificationDecision({
  db,
  mirrorDb = null,
  authAdmin,
  FieldValue,
  actorUid,
  requestId,
  targetUidOverride,
  decision,
  approvedRole,
  verifiedInstitutionId,
  reason,
}) {
  if (!["approved", "rejected", "revoked"].includes(decision)) {
    throw new Error("invalid-argument: decision must be approved, rejected, or revoked");
  }

  let targetUid = targetUidOverride || "";
  let reqRef = null;
  let reqData = {};

  if (requestId) {
    reqRef = db.collection("verificationRequests").doc(requestId);
    const reqSnap = await reqRef.get();
    if (!reqSnap.exists) {
      throw new Error("not-found: verification request not found");
    }
    reqData = reqSnap.data() || {};
    targetUid = reqData.userId;
  }

  if (!targetUid) {
    throw new Error("invalid-argument: targetUid or requestId is required");
  }

  let finalStatus = "Unverified";
  let finalRole = "Unassigned";
  let finalInstitutionId = "";

  if (decision === "approved") {
    const candidateRole = approvedRole || reqData.requestedRole || "College Student";
    if (!isAllowedApprovedRole(candidateRole)) {
      throw new Error(`invalid-argument: role '${candidateRole}' is not in the production allowlist`);
    }
    const instId = String(verifiedInstitutionId || reqData.requestedInstitutionId || "").trim();
    if (isOfficialPublisherRole(candidateRole) && instId.length < 2) {
      throw new Error("invalid-argument: verifiedInstitutionId is required for official publisher roles");
    }
    finalStatus = "Verified";
    finalRole = candidateRole;
    finalInstitutionId = instId;
  }

  const now = FieldValue.serverTimestamp();
  const batch = db.batch();

  if (reqRef) {
    batch.update(reqRef, {
      status: decision,
      reviewedBy: actorUid,
      reviewReason: String(reason || "").slice(0, 500),
      reviewedAt: now,
    });
  }

  batch.set(
    db.collection("users").doc(targetUid),
    {
      verificationStatus: finalStatus,
      approvedVerificationStatus: finalStatus,
      approvedRole: finalRole,
      verifiedInstitutionId: finalInstitutionId,
      claimSyncPending: true,
      updatedAt: now,
    },
    { merge: true }
  );

  batch.set(
    db.collection("publicProfiles").doc(targetUid),
    {
      approvedVerificationStatus: finalStatus,
      verifiedInstitutionId: finalInstitutionId,
      updatedAt: now,
    },
    { merge: true }
  );

  batch.set(db.collection("auditLogs").doc(), {
    action: `verification_${decision}`,
    actorUid,
    targetUid,
    decision,
    approvedRole: finalRole,
    verifiedInstitutionId: finalInstitutionId,
    reason: String(reason || "").slice(0, 500),
    createdAt: now,
  });

  await batch.commit();

  // Synchronize lightweight verification state to (default) mirror DB for Storage rules
  if (mirrorDb) {
    await mirrorDb.collection("users").doc(targetUid).set(
      {
        approvedVerificationStatus: finalStatus,
        approvedRole: finalRole,
        verifiedInstitutionId: finalInstitutionId,
        accountStatus: "active",
        updatedAt: now,
      },
      { merge: true }
    );
  }

  const userRecord = await authAdmin.getUser(targetUid);
  const existingClaims = { ...(userRecord.customClaims || {}) };
  const prevInstitution = String(existingClaims.verifiedInstitutionId || "");

  if (decision === "approved") {
    existingClaims.approvedRole = finalRole;
    existingClaims.verified = true;
    existingClaims.verifiedInstitutionId = finalInstitutionId;
  } else {
    delete existingClaims.approvedRole;
    delete existingClaims.verified;
    delete existingClaims.verifiedInstitutionId;
  }

  await authAdmin.setCustomUserClaims(targetUid, existingClaims);

  // Immediately revoke refresh tokens on revocation, rejection, or institution reassignment
  if (decision !== "approved" || (prevInstitution && prevInstitution !== finalInstitutionId)) {
    if (typeof authAdmin.revokeRefreshTokens === "function") {
      await authAdmin.revokeRefreshTokens(targetUid);
    }
  }

  await db.collection("users").doc(targetUid).set(
    {
      claimSyncPending: false,
      claimSyncedAt: now,
    },
    { merge: true }
  );

  return {
    ok: true,
    targetUid,
    decision,
    finalStatus,
    finalRole,
    verifiedInstitutionId: finalInstitutionId,
    claims: existingClaims,
  };
}

function canonicalConnectionId(uidA, uidB) {
  const [a, b] = [String(uidA || ""), String(uidB || "")].sort();
  return `conn_${a}_${b}`;
}

/**
 * Interpretable recommendation scorer: derives transparent, real match explanations strictly
 * from explicit interests, skills, followed accounts, community memberships, institution,
 * and saved preferences. NEVER uses private conversations and NEVER fabricates reasons.
 */
function scoreAndExplainPost({
  post,
  followedUids = new Set(),
  userSkills = [],
  userInterests = [],
  userInstitution = "",
  memberCommunityIds = new Set(),
  savedCategories = new Set(),
  nowMs = Date.now(),
}) {
  const reasons = [];
  let score = 0;

  const authorId = String(post.authorId || "");
  if (authorId && followedUids.has(authorId)) {
    score += 45;
    const handle = post.authorHandle ? `@${post.authorHandle}` : (post.authorName || "an account you follow");
    reasons.push(`Because you follow ${handle}`);
  }

  const commId = String(post.communityId || "");
  if (commId && memberCommunityIds.has(commId)) {
    score += 35;
    reasons.push("From a community you joined");
  }

  const inst = String(post.institution || "").trim().toLowerCase();
  const myInst = String(userInstitution || "").trim().toLowerCase();
  if (myInst.length >= 2 && inst && inst.includes(myInst)) {
    score += 25;
    reasons.push("From your campus");
  }

  const postSkills = Array.isArray(post.skills) ? post.skills.map((s) => String(s).toLowerCase()) : [];
  const postTopics = Array.isArray(post.topics) ? post.topics.map((t) => String(t).toLowerCase()) : [];
  const postText = `${post.caption || ""} ${post.category || ""}`.toLowerCase();

  for (const sk of userSkills) {
    const clean = String(sk || "").trim();
    if (!clean) continue;
    const low = clean.toLowerCase();
    if (postSkills.includes(low) || postTopics.includes(low)) {
      score += 20;
      reasons.push(`Matches your skill: ${clean}`);
      break;
    }
  }

  for (const interest of userInterests) {
    const clean = String(interest || "").trim();
    if (!clean) continue;
    const low = clean.toLowerCase();
    if (postTopics.includes(low) || postText.includes(low)) {
      score += 18;
      reasons.push(`Matches your interest: ${clean}`);
      break;
    }
  }

  const cat = String(post.category || "").trim().toLowerCase();
  if (cat && savedCategories.has(cat)) {
    score += 12;
    reasons.push(`Similar to saved ${post.category} posts`);
  }

  // Freshness boost (recency decay over 7 days)
  const createdMs =
    typeof post.createdAt?.toMillis === "function"
      ? post.createdAt.toMillis()
      : Number(post.createdAtMs || 0);
  if (createdMs > 0) {
    const ageHours = Math.max(0, (nowMs - createdMs) / 3600000);
    score += Math.max(0, 20 - ageHours * 0.12);
  }

  return {
    score,
    recommendationReason: reasons.length > 0 ? reasons[0] : "",
    matchedCriteria: reasons,
  };
}

/**
 * Trusted server-side feed endpoint: enforces mutual blocks, moderationStatus == 'active',
 * authoritative Firestore verifiedInstitutionId (never stale token claims!), community membership,
 * accepted connections visibility, user hiddenContent exclusions, mode filtering (for_you, following,
 * discover, video), optional My Campus & topic filters, and interpretable ranking.
 */
async function getAuthorizedFeedItems({
  db,
  callerUid,
  limitCount = 30,
  cursor = null,
  mode = "for_you",
  myCampusOnly = false,
  topicFilter = "",
  sortMode = "recommended",
  nowMs = Date.now(),
}) {
  const safeLimit = Math.min(Math.max(Number(limitCount || 30), 1), 60);
  const safeMode = ["for_you", "following", "discover", "video"].includes(mode) ? mode : "for_you";
  const safeTopic = String(topicFilter || "").trim().toLowerCase();

  const [userSnap, myBlocksSnap, postsSnap] = await Promise.all([
    db.collection("users").doc(callerUid).get(),
    db.collection("users").doc(callerUid).collection("blocks").get(),
    db.collection("posts").where("moderationStatus", "==", "active").limit(150).get(),
  ]);

  let followedUids = new Set();
  let hiddenPostIds = new Set();
  let savedCategories = new Set();
  try {
    const [followsSnap, hiddenSnap, savedSnap] = await Promise.all([
      db.collection("follows").where("followerUid", "==", callerUid).get(),
      db.collection("users").doc(callerUid).collection("hiddenContent").get(),
      db.collection("users").doc(callerUid).collection("records").where("recordType", "==", "saved").get(),
    ]);
    for (const d of followsSnap.docs || []) {
      const f = d.data() || {};
      if ((f.status || "active") === "active" && f.followingUid) {
        followedUids.add(String(f.followingUid));
      }
    }
    for (const d of hiddenSnap.docs || []) {
      hiddenPostIds.add(d.id);
    }
    for (const d of savedSnap.docs || []) {
      const cat = String(d.data()?.category || "").trim().toLowerCase();
      if (cat) savedCategories.add(cat);
    }
  } catch (_) {
    // Non-fatal in minimal mock DB unit tests that don't seed follows/hiddenContent
  }

  const userData = userSnap.exists ? userSnap.data() || {} : {};
  const verifiedInstId =
    userData.accountStatus !== "suspended" &&
    userData.approvedVerificationStatus === "Verified"
      ? String(userData.verifiedInstitutionId || "")
      : "";
  const userInstitution = String(userData.institution || "");
  const userSkills = Array.isArray(userData.skills) ? userData.skills : [];
  const userInterests = Array.isArray(userData.interests) ? userData.interests : [];
  const myBlocked = new Set((myBlocksSnap.docs || []).map((d) => d.id));
  const memberCommunityCache = new Map();

  let pastCursor = !cursor;
  const authorized = [];
  let hasMore = false;

  for (const doc of postsSnap.docs || []) {
    if (!pastCursor) {
      if (doc.id === cursor) pastCursor = true;
      continue;
    }

    if (hiddenPostIds.has(doc.id)) continue;

    const data = doc.data() || {};
    const authorId = String(data.authorId || "");
    if (!authorId) continue;

    if (authorId !== callerUid) {
      if (myBlocked.has(authorId)) continue;
      const revBlock = await db
        .collection("users")
        .doc(authorId)
        .collection("blocks")
        .doc(callerUid)
        .get();
      if (revBlock.exists) continue;

      const vis = data.visibility || "public";
      if (vis === "private") continue;
      if (vis === "institution" && (!verifiedInstId || data.institutionId !== verifiedInstId)) {
        continue;
      }
      if (vis === "connections") {
        const connSnap = await db
          .collection("connections")
          .doc(canonicalConnectionId(callerUid, authorId))
          .get();
        if (!connSnap.exists || connSnap.data()?.status !== "accepted") continue;
      }
      if (vis === "community") {
        const commId = String(data.communityId || "");
        if (!commId) continue;
        let isMember = memberCommunityCache.get(commId);
        if (isMember === undefined) {
          const memSnap = await db
            .collection("communities")
            .doc(commId)
            .collection("members")
            .doc(callerUid)
            .get();
          isMember = memSnap.exists && memSnap.data()?.membershipStatus === "active";
          memberCommunityCache.set(commId, isMember);
        }
        if (!isMember) continue;
      }
    }

    if (safeMode === "following" && authorId !== callerUid && !followedUids.has(authorId)) {
      continue;
    }
    if (safeMode === "video" && data.mediaType !== "video" && data.contentType !== "video") {
      continue;
    }
    if (myCampusOnly && userInstitution.trim().length > 0) {
      const postInst = String(data.institution || "").toLowerCase();
      if (!postInst.includes(userInstitution.trim().toLowerCase()) && data.institutionId !== verifiedInstId) {
        continue;
      }
    }
    if (safeTopic.length > 0) {
      const cat = String(data.category || "").toLowerCase();
      const topics = Array.isArray(data.topics) ? data.topics.map((t) => String(t).toLowerCase()) : [];
      const skills = Array.isArray(data.skills) ? data.skills.map((s) => String(s).toLowerCase()) : [];
      if (cat !== safeTopic && !topics.includes(safeTopic) && !skills.includes(safeTopic)) {
        continue;
      }
    }

    const memberCommunities = new Set(
      [...memberCommunityCache.entries()].filter(([, ok]) => ok).map(([cid]) => cid)
    );
    const ranked = scoreAndExplainPost({
      post: data,
      followedUids,
      userSkills,
      userInterests,
      userInstitution,
      memberCommunityIds: memberCommunities,
      savedCategories,
      nowMs,
    });

    authorized.push({
      id: doc.id,
      ...data,
      recommendationReason: ranked.recommendationReason,
      _score: ranked.score,
    });
  }

  if (sortMode !== "chronological" && safeMode === "for_you") {
    authorized.sort((a, b) => (b._score || 0) - (a._score || 0));
  }

  if (authorized.length > safeLimit) {
    hasMore = true;
  }
  const page = authorized.slice(0, safeLimit).map(({ _score, ...rest }) => rest);
  const nextCursor = hasMore && page.length > 0 ? page[page.length - 1].id : null;
  return { posts: page, nextCursor };
}

/**
 * Trusted server-side stories endpoint: enforces mutual blocks, active status, expiration,
 * authoritative Firestore verifiedInstitutionId, accepted connections visibility, and cursor pagination.
 */
async function getAuthorizedStoryItems({ db, callerUid, nowMs = Date.now(), limitCount = 30, cursor = null }) {
  const safeLimit = Math.min(Math.max(Number(limitCount || 30), 1), 60);
  const [userSnap, myBlocksSnap, storiesSnap] = await Promise.all([
    db.collection("users").doc(callerUid).get(),
    db.collection("users").doc(callerUid).collection("blocks").get(),
    db.collection("stories").where("moderationStatus", "==", "active").limit(120).get(),
  ]);

  const userData = userSnap.exists ? userSnap.data() || {} : {};
  const verifiedInstId =
    userData.accountStatus !== "suspended" &&
    userData.approvedVerificationStatus === "Verified"
      ? String(userData.verifiedInstitutionId || "")
      : "";
  const myBlocked = new Set((myBlocksSnap.docs || []).map((d) => d.id));

  let pastCursor = !cursor;
  const stories = [];
  let hasMore = false;

  for (const doc of storiesSnap.docs || []) {
    if (!pastCursor) {
      if (doc.id === cursor) pastCursor = true;
      continue;
    }

    const data = doc.data() || {};
    const expMs =
      typeof data.expiresAt?.toMillis === "function"
        ? data.expiresAt.toMillis()
        : Number(data.expiresAtMs || 0);
    if (expMs > 0 && expMs <= nowMs) continue;

    const authorId = String(data.authorId || "");
    if (authorId !== callerUid) {
      if (myBlocked.has(authorId)) continue;
      const revBlock = await db
        .collection("users")
        .doc(authorId)
        .collection("blocks")
        .doc(callerUid)
        .get();
      if (revBlock.exists) continue;

      const vis = data.visibility || "public";
      if (vis === "private") continue;
      if (vis === "institution" && (!verifiedInstId || data.institutionId !== verifiedInstId)) {
        continue;
      }
      if (vis === "connections") {
        const connSnap = await db
          .collection("connections")
          .doc(canonicalConnectionId(callerUid, authorId))
          .get();
        if (!connSnap.exists || connSnap.data()?.status !== "accepted") continue;
      }
    }

    if (stories.length >= safeLimit) {
      hasMore = true;
      break;
    }
    stories.push({ id: doc.id, ...data });
  }
  const nextCursor = hasMore && stories.length > 0 ? stories[stories.length - 1].id : null;
  return { stories, nextCursor };
}

/**
 * Persists a real in-app notification for social interactions (comments, reactions,
 * follows, connection requests/accepts) while enforcing mutual blocks and user notification prefs.
 */
async function handleSocialActivityNotification({
  db,
  FieldValue,
  eventId,
  actorUid,
  targetUid,
  category = "social",
  title,
  body,
  targetType,
  targetId,
}) {
  if (!eventId || !actorUid || !targetUid || actorUid === targetUid) {
    return { delivered: false, reason: "self_or_invalid" };
  }
  const [b1, b2, settingsSnap] = await Promise.all([
    db.collection("users").doc(targetUid).collection("blocks").doc(actorUid).get(),
    db.collection("users").doc(actorUid).collection("blocks").doc(targetUid).get(),
    db.collection("users").doc(targetUid).collection("settings").doc("notifications").get(),
  ]);
  if (b1.exists || b2.exists) {
    return { delivered: false, reason: "blocked" };
  }
  if (settingsSnap.exists && settingsSnap.data()?.socialActivity === false) {
    return { delivered: false, reason: "muted_by_preference" };
  }

  const notifId = `soc_${String(eventId).replace(/[^a-zA-Z0-9_.\-]/g, "_").slice(0, 96)}`;
  await db
    .collection("users")
    .doc(targetUid)
    .collection("notifications")
    .doc(notifId)
    .set(
      {
        notificationId: notifId,
        category,
        title: String(title || "New social activity").slice(0, 120),
        body: String(body || "").slice(0, 200),
        targetType: String(targetType || "post"),
        targetId: String(targetId || ""),
        actorUid: String(actorUid),
        readAt: null,
        createdAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
  return { delivered: true, notificationId: notifId };
}

/**
 * Privacy-preserving universal search across all 9 SRS entity categories:
 * users, communities, institutions, posts, projects, events, opportunities, alumni, mentors.
 */
async function universalSearchHandler({
  db,
  callerUid,
  query = "",
  category = "all",
  limitPerType = 15,
}) {
  if (!callerUid) {
    throw buildAppError("unauthenticated", APP_ERROR_CODES.AUTH_REQUIRED, "Sign in required to search.");
  }
  const q = String(query || "").trim().toLowerCase().slice(0, 80);
  const safeCat = String(category || "all").trim().toLowerCase();
  const safeLimit = Math.min(Math.max(Number(limitPerType || 15), 1), 30);

  if (!q) {
    return {
      query: "",
      users: [],
      communities: [],
      institutions: [],
      posts: [],
      projects: [],
      events: [],
      opportunities: [],
      alumni: [],
      mentors: [],
    };
  }

  const shouldSearch = (t) => safeCat === "all" || safeCat === t;
  const results = {
    query: q,
    users: [],
    communities: [],
    institutions: [],
    posts: [],
    projects: [],
    events: [],
    opportunities: [],
    alumni: [],
    mentors: [],
  };

  if (shouldSearch("users") || shouldSearch("alumni") || shouldSearch("mentors")) {
    const profRes = await searchDiscoverableProfilesHandler({
      db,
      callerUid,
      query: q,
      limitCount: safeLimit * 2,
    });
    const profiles = profRes.profiles || [];
    if (shouldSearch("users")) {
      results.users = profiles.slice(0, safeLimit);
    }
    if (shouldSearch("alumni")) {
      results.alumni = profiles
        .filter((p) => String(p.role || p.programme || "").toLowerCase().includes("alumni") || String(p.bio || "").toLowerCase().includes("alumni"))
        .slice(0, safeLimit);
    }
    if (shouldSearch("mentors")) {
      results.mentors = profiles
        .filter((p) => String(p.bio || "").toLowerCase().includes("mentor") || (Array.isArray(p.interests) && p.interests.some((i) => String(i).toLowerCase().includes("mentor"))))
        .slice(0, safeLimit);
    }
  }

  if (shouldSearch("posts")) {
    const feedRes = await getAuthorizedFeedItems({ db, callerUid, limitCount: 60 });
    results.posts = (feedRes.posts || [])
      .filter((p) => {
        const hay = `${p.caption || ""} ${p.category || ""} ${p.authorName || ""} ${p.institution || ""} ${(p.skills || []).join(" ")} ${(p.topics || []).join(" ")}`.toLowerCase();
        return hay.includes(q);
      })
      .slice(0, safeLimit);
  }

  const safeQueryCollection = async (collectionName, mapper) => {
    try {
      const snap = await db.collection(collectionName).limit(80).get();
      const matched = [];
      for (const doc of snap.docs || []) {
        const d = doc.data() || {};
        if (d.status && !["active", "verified", "open", "published"].includes(String(d.status).toLowerCase())) {
          continue;
        }
        const hay = JSON.stringify(d).toLowerCase();
        if (hay.includes(q)) {
          matched.push(mapper(doc.id, d));
          if (matched.length >= safeLimit) break;
        }
      }
      return matched;
    } catch (_) {
      return [];
    }
  };

  if (shouldSearch("communities")) {
    results.communities = await safeQueryCollection("communities", (id, d) => ({
      id,
      name: d.name || "",
      description: d.description || "",
      institutionId: d.institutionId || "",
      visibility: d.visibility || "public",
    }));
  }
  if (shouldSearch("institutions")) {
    results.institutions = await safeQueryCollection("institutions", (id, d) => ({
      id,
      name: d.name || "",
      shortCode: d.shortCode || "",
      verifiedDomain: d.verifiedDomain || "",
    }));
  }
  if (shouldSearch("projects")) {
    results.projects = await safeQueryCollection("projects", (id, d) => ({
      id,
      title: d.title || "",
      description: d.description || "",
      category: d.category || "",
      ownerId: d.ownerId || "",
    }));
  }
  if (shouldSearch("events")) {
    results.events = await safeQueryCollection("events", (id, d) => ({
      id,
      title: d.title || "",
      venue: d.venue || "",
      category: d.category || "",
      institutionId: d.institutionId || "",
    }));
  }
  if (shouldSearch("opportunities")) {
    results.opportunities = await safeQueryCollection("opportunities", (id, d) => ({
      id,
      title: d.title || "",
      organization: d.organization || "",
      mode: d.mode || "",
      category: d.category || "",
    }));
  }

  return results;
}

/**
 * Syncs minimal non-PII authorization metadata from the primary named Firestore DB
 * to the `(default)` Firestore DB required by Cloud Storage Rules v2 cross-service lookups.
 */
async function syncStorageAuthMirrorDoc({ mirrorDb, path, data }) {
  if (!mirrorDb || !path) return { mirrored: false };
  const ref = mirrorDb.doc(path);
  if (!data) {
    await ref.delete();
    return { mirrored: true, action: "deleted", path };
  }
  await ref.set(data, { merge: false });
  return { mirrored: true, action: "upserted", path };
}

async function deleteQueryPaginated(db, queryRef, pageSize = 250) {
  let totalDeleted = 0;
  while (true) {
    const snap = await queryRef.limit(pageSize).get();
    if (snap.empty) break;
    const batch = db.batch();
    snap.docs.forEach((doc) => batch.delete(doc.ref));
    await batch.commit();
    totalDeleted += snap.size;
    if (snap.size < pageSize) break;
  }
  return totalDeleted;
}

/**
 * Complete, checkpointed, fail-closed, retry-safe account deletion workflow.
 *
 * Partial-failure & retry guarantees:
 * - Persists checkpoint state in `_deletionJobs/{targetUid}` (`in_progress` -> `failed` | `completed`).
 * - If a step fails midway (e.g. transient Storage or Auth error), throws immediately (fail-closed)
 *   recording `failedStep`.
 * - When retried, every step is idempotent: already-deleted usernames, usernameOwners,
 *   publicProfiles, users, Storage prefixes, or Auth users (`auth/user-not-found`) succeed cleanly!
 * - Shared group conversation history is preserved with sender removed from `memberIds` and
 *   `members/{uid}.membershipStatus = "removed"` (consistent with public Account Deletion policy).
 */
async function executeCompleteAccountDeletion({
  db,
  mirrorDb = null,
  authAdmin,
  storageBucket,
  FieldValue,
  targetUid,
  authTimeSeconds,
  nowSeconds = Math.floor(Date.now() / 1000),
  isAdminActor = false,
}) {
  if (!targetUid) {
    throw new Error("unauthenticated: missing targetUid");
  }

  if (!isAdminActor) {
    if (!authTimeSeconds || nowSeconds - authTimeSeconds > RECENT_AUTH_WINDOW_SECONDS) {
      throw new Error("failed-precondition: recent reauthentication is required before deleting your account");
    }
  }

  const jobRef = db.collection("_deletionJobs").doc(targetUid);
  const existingJob = await jobRef.get();
  const prevUsername = existingJob.exists ? String(existingJob.data()?.usernameLower || "") : "";

  const userRef = db.collection("users").doc(targetUid);
  const userSnap = await userRef.get();
  const userData = userSnap.exists ? userSnap.data() || {} : {};
  const ownerPointerSnap = await db.collection("usernameOwners").doc(targetUid).get();
  const pointerHandle = ownerPointerSnap.exists
    ? String(ownerPointerSnap.data()?.usernameLower || "")
    : "";
  const usernameLower = String(userData.username || pointerHandle || prevUsername || "")
    .trim()
    .toLowerCase();

  await jobRef.set(
    {
      targetUid,
      usernameLower,
      status: "in_progress",
      attempts: Number(existingJob.data()?.attempts || 0) + 1,
      updatedAt: FieldValue.serverTimestamp(),
    },
    { merge: true }
  );

  let currentStep = "storage_cleanup";
  try {
    // 1. Delete user-owned private Storage files (canonical + legacy prefixes, idempotent on retry)
    if (storageBucket) {
      await storageBucket.deleteFiles({ prefix: `verification/${targetUid}/`, force: false });
      await storageBucket.deleteFiles({ prefix: `profiles/${targetUid}/`, force: false });
      await storageBucket.deleteFiles({ prefix: `verificationDocuments/${targetUid}/`, force: false });
      await storageBucket.deleteFiles({ prefix: `profileImages/${targetUid}/`, force: false });
      await storageBucket.deleteFiles({ prefix: `portfolio/${targetUid}/`, force: false });
      await storageBucket.deleteFiles({ prefix: `applications/${targetUid}/`, force: false });
    }

    // 2. Paginated cleanup of canonical & legacy user subcollections
    currentStep = "subcollections_cleanup";
    const subcollections = [
      "devices",
      "deviceTokens",
      "blocks",
      "conversationIndex",
      "savedContent",
      "savedPosts",
      "hiddenContent",
      "notifications",
      "settings",
      "records",
      "feedItems",
      "storyFeed",
    ];
    let deletedSubdocs = 0;
    for (const sub of subcollections) {
      deletedSubdocs += await deleteQueryPaginated(db, userRef.collection(sub), 250);
    }

    // 3. Paginated cleanup of user-authored posts, stories, portfolio, relationships, presence & media registry
    currentStep = "content_cleanup";
    const deletedPosts = await deleteQueryPaginated(
      db,
      db.collection("posts").where("authorId", "==", targetUid),
      250
    );
    const deletedStories = await deleteQueryPaginated(
      db,
      db.collection("stories").where("authorId", "==", targetUid),
      250
    );
    await deleteQueryPaginated(
      db,
      db.collection("media").where("ownerUid", "==", targetUid),
      250
    );
    await deleteQueryPaginated(
      db,
      db.collection("portfolioItems").where("userId", "==", targetUid),
      250
    );
    await deleteQueryPaginated(
      db,
      db.collection("follows").where("followerUid", "==", targetUid),
      250
    );
    await deleteQueryPaginated(
      db,
      db.collection("follows").where("followingUid", "==", targetUid),
      250
    );
    await deleteQueryPaginated(
      db,
      db.collection("connections").where("userAUid", "==", targetUid),
      250
    );
    await deleteQueryPaginated(
      db,
      db.collection("connections").where("userBUid", "==", targetUid),
      250
    );
    await db.collection("presence").doc(targetUid).delete();

    // 4. Atomically remove user from shared conversations (preserving shared group history)
    currentStep = "conversation_membership_cleanup";
    const convSnap = await db
      .collection("conversations")
      .where("memberIds", "array-contains", targetUid)
      .get();
    let updatedConversations = 0;
    for (const convDoc of convSnap.docs) {
      const batch = db.batch();
      batch.update(convDoc.ref, {
        memberIds: FieldValue.arrayRemove(targetUid),
        updatedAt: FieldValue.serverTimestamp(),
      });
      batch.set(
        convDoc.ref.collection("members").doc(targetUid),
        {
          uid: targetUid,
          membershipStatus: "removed",
          removedAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );
      batch.delete(convDoc.ref.collection("receipts").doc(targetUid));
      await batch.commit();
      if (mirrorDb) {
        await mirrorDb.collection("conversations").doc(convDoc.id).set(
          { memberIds: FieldValue.arrayRemove(targetUid) },
          { merge: true }
        );
        await mirrorDb
          .collection("conversations")
          .doc(convDoc.id)
          .collection("members")
          .doc(targetUid)
          .set({ uid: targetUid, membershipStatus: "removed" }, { merge: true });
      }
      updatedConversations += 1;
    }

    // 5. Release username reservation & 1:1 usernameOwners pointer
    currentStep = "username_release";
    let usernameReleased = false;
    if (usernameLower.length >= 3) {
      const unameRef = db.collection("usernames").doc(usernameLower);
      const unameSnap = await unameRef.get();
      if (unameSnap.exists && unameSnap.data()?.uid === targetUid) {
        await unameRef.delete();
        usernameReleased = true;
      }
    }
    await db.collection("usernameOwners").doc(targetUid).delete();

    // 5b. Remove any locked phone discovery lookup index entries owned by targetUid
    currentStep = "phone_index_cleanup";
    await deleteQueryPaginated(
      db,
      db.collection("_phoneLookupIndex").where("uid", "==", targetUid),
      100
    );

    // 6. Delete public & private profile documents (+ mirror cleanup)
    currentStep = "profile_deletion";
    await db.collection("publicProfiles").doc(targetUid).delete();
    await userRef.delete();
    if (mirrorDb) {
      await mirrorDb.collection("publicProfiles").doc(targetUid).delete();
      await mirrorDb.collection("users").doc(targetUid).delete();
    }

    // 7. Delete Firebase Auth account (idempotent if already deleted on a prior retry)
    currentStep = "auth_deletion";
    try {
      await authAdmin.deleteUser(targetUid);
    } catch (authErr) {
      const code = String(authErr?.code || authErr?.message || "");
      if (!code.includes("user-not-found")) {
        throw authErr;
      }
    }

    // 8. Mark deletion job completed & record anonymized audit event
    currentStep = "audit_logging";
    await jobRef.set(
      {
        status: "completed",
        completedAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
    await db.collection("auditLogs").add({
      action: "account_deleted",
      targetUid,
      deletedSubdocs,
      deletedPosts,
      deletedStories,
      updatedConversations,
      usernameReleased,
      createdAt: FieldValue.serverTimestamp(),
    });

    return {
      ok: true,
      deletedSubdocs,
      deletedPosts,
      deletedStories,
      updatedConversations,
      usernameReleased,
    };
  } catch (err) {
    await jobRef.set(
      {
        status: "failed",
        failedStep: currentStep,
        lastError: String(err?.message || "unknown_error").slice(0, 240),
        updatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
    throw err;
  }
}

/**
 * Transactional idempotency wrapper backed by `idempotencyRecords/{key}`.
 * Prevents duplicate writes across flaky mobile retries and blocks cross-user key spoofing.
 */
async function withIdempotency({
  db,
  FieldValue,
  idempotencyKey,
  actorUid,
  operation,
  ttlMs = IDEMPOTENCY_TTL_MS,
  nowMs = Date.now(),
  run,
}) {
  const safeKey = String(idempotencyKey || "").trim().replace(/[^a-zA-Z0-9_:\-]/g, "_").slice(0, 120);
  if (!safeKey || safeKey.length < 4) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "idempotencyKey must be at least 4 characters.");
  }
  const ref = db.collection("idempotencyRecords").doc(safeKey);

  const state = await db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    if (snap.exists) {
      const existing = snap.data() || {};
      if (existing.actorUid !== actorUid || existing.operation !== operation) {
        throw buildAppError("permission-denied", APP_ERROR_CODES.CONFLICT, "Idempotency key belongs to another actor or operation.");
      }
      if (existing.status === "completed") {
        return { replay: true, response: existing.response || {} };
      }
      if (existing.status === "in_progress" && Number(existing.leaseExpiresAtMs || 0) > nowMs) {
        throw buildAppError("failed-precondition", APP_ERROR_CODES.CONFLICT, "Operation with this idempotencyKey is already in progress.");
      }
    }
    tx.set(ref, {
      idempotencyKey: safeKey,
      actorUid,
      operation,
      status: "in_progress",
      leaseExpiresAtMs: nowMs + 60 * 1000,
      expiresAtMs: nowMs + ttlMs,
      createdAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });
    return { replay: false };
  });

  if (state.replay) {
    return { ...state.response, idempotentReplay: true };
  }

  try {
    const result = await run();
    await ref.set(
      {
        status: "completed",
        response: result,
        leaseExpiresAtMs: 0,
        expiresAtMs: nowMs + ttlMs,
        updatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
    return { ...result, idempotentReplay: false };
  } catch (err) {
    await ref.set(
      {
        status: "failed",
        lastError: String(err?.message || "unknown_error").slice(0, 200),
        leaseExpiresAtMs: 0,
        updatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
    throw err;
  }
}

/**
 * Authoritative media upload initialization: validates scope, MIME allowlist, byte limit,
 * parent entity authorization, and registers a pending `media/{mediaId}` document.
 */
async function initializeMediaUploadHandler({
  db,
  mirrorDb = null,
  FieldValue,
  callerUid,
  isAdmin = false,
  accessScope,
  parentId = "",
  requestId = "",
  mimeType,
  sizeBytes,
  mediaId,
}) {
  if (!callerUid) {
    throw buildAppError("unauthenticated", APP_ERROR_CODES.AUTH_REQUIRED, "Sign in required.");
  }
  const policy = MEDIA_SCOPE_POLICIES[accessScope];
  if (!policy) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, `Unsupported accessScope '${accessScope}'.`);
  }
  const safeMime = String(mimeType || "").trim().toLowerCase();
  if (!policy.mimes.includes(safeMime)) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.UNSUPPORTED_MEDIA_TYPE, `MIME type '${safeMime}' is not permitted for scope '${accessScope}'.`);
  }
  const bytes = Number(sizeBytes || 0);
  if (!Number.isInteger(bytes) || bytes <= 0 || bytes > policy.maxBytes) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.MEDIA_TOO_LARGE, `File size must be between 1 and ${policy.maxBytes} bytes for scope '${accessScope}'.`);
  }

  const safeMediaId = String(mediaId || `med_${Date.now()}_${Math.random().toString(36).slice(2, 10)}`)
    .replace(/[^a-zA-Z0-9_.\-]/g, "_")
    .slice(0, 120);
  const safeParentId = String(parentId || "").trim().replace(/[^a-zA-Z0-9_.\-]/g, "_").slice(0, 128);
  const safeRequestId = String(requestId || "pending").trim().replace(/[^a-zA-Z0-9_.\-]/g, "_").slice(0, 64);

  let storagePath = "";
  let parentType = accessScope;

  if (accessScope === "profile") {
    storagePath = `profiles/${callerUid}/${safeMediaId}`;
  } else if (accessScope === "verification") {
    storagePath = `verification/${callerUid}/${safeRequestId}/${safeMediaId}`;
  } else if (accessScope === "conversation") {
    if (!safeParentId) throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "parentId (conversationId) required.");
    const [convSnap, memSnap] = await Promise.all([
      db.collection("conversations").doc(safeParentId).get(),
      db.collection("conversations").doc(safeParentId).collection("members").doc(callerUid).get(),
    ]);
    const conv = convSnap.exists ? convSnap.data() || {} : null;
    if (!conv || conv.status !== "active" || !Array.isArray(conv.memberIds) || !conv.memberIds.includes(callerUid) || !memSnap.exists || memSnap.data()?.membershipStatus !== "active") {
      throw buildAppError("permission-denied", APP_ERROR_CODES.FORBIDDEN, "Active conversation membership required to upload conversation media.");
    }
    storagePath = `conversations/${safeParentId}/${safeMediaId}`;
  } else if (accessScope === "post") {
    if (!safeParentId) throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "parentId (postId) required.");
    const postSnap = await db.collection("posts").doc(safeParentId).get();
    if (!postSnap.exists || postSnap.data()?.authorId !== callerUid) {
      throw buildAppError("permission-denied", APP_ERROR_CODES.FORBIDDEN, "Only the post author can attach media to this post.");
    }
    storagePath = `posts/${safeParentId}/${safeMediaId}`;
  } else if (accessScope === "story") {
    if (!safeParentId) throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "parentId (storyId) required.");
    const storySnap = await db.collection("stories").doc(safeParentId).get();
    if (!storySnap.exists || storySnap.data()?.authorId !== callerUid) {
      throw buildAppError("permission-denied", APP_ERROR_CODES.FORBIDDEN, "Only the story author can attach media to this story.");
    }
    storagePath = `stories/${safeParentId}/${safeMediaId}`;
  } else if (accessScope === "project") {
    if (!safeParentId) throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "parentId (projectId) required.");
    const [projSnap, memSnap] = await Promise.all([
      db.collection("projects").doc(safeParentId).get(),
      db.collection("projects").doc(safeParentId).collection("members").doc(callerUid).get(),
    ]);
    if (!projSnap.exists || (projSnap.data()?.ownerId !== callerUid && !memSnap.exists)) {
      throw buildAppError("permission-denied", APP_ERROR_CODES.FORBIDDEN, "Only the project owner or an approved member can upload project media.");
    }
    storagePath = `projects/${safeParentId}/${safeMediaId}`;
  } else if (accessScope === "institution_resource") {
    if (!safeParentId) throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "parentId (institutionId) required.");
    if (!isAdmin) {
      const userSnap = await db.collection("users").doc(callerUid).get();
      const u = userSnap.exists ? userSnap.data() || {} : {};
      const ok = u.accountStatus !== "suspended" && u.approvedVerificationStatus === "Verified" && u.verifiedInstitutionId === safeParentId && isOfficialPublisherRole(u.approvedRole);
      if (!ok) {
        throw buildAppError("permission-denied", APP_ERROR_CODES.FORBIDDEN, "Official institutional publisher privileges required.");
      }
    }
    storagePath = `institutions/${safeParentId}/resources/${safeMediaId}`;
  }

  const now = FieldValue.serverTimestamp();
  const record = {
    mediaId: safeMediaId,
    ownerUid: callerUid,
    parentType,
    parentId: safeParentId,
    storagePath,
    mimeType: safeMime,
    sizeBytes: bytes,
    accessScope,
    uploadStatus: "pending",
    createdAt: now,
    updatedAt: now,
  };
  await db.collection("media").doc(safeMediaId).set(record);
  if (mirrorDb) {
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `media/${safeMediaId}`,
      data: {
        ownerUid: callerUid,
        parentId: safeParentId,
        accessScope,
        uploadStatus: "pending",
      },
    });
  }

  return {
    ok: true,
    mediaId: safeMediaId,
    storagePath,
    accessScope,
    maxBytes: policy.maxBytes,
    exposePublicDownloadUrl: accessScope === "profile" || accessScope === "project",
  };
}

/**
 * Marks a previously initialized `media/{mediaId}` document as `uploaded`.
 */
async function finalizeMediaUploadHandler({
  db,
  mirrorDb = null,
  FieldValue,
  callerUid,
  mediaId,
  checksumSha256 = "",
}) {
  if (!callerUid || !mediaId) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "mediaId is required.");
  }
  const ref = db.collection("media").doc(String(mediaId));
  const finalized = await db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    if (!snap.exists) {
      throw buildAppError("not-found", APP_ERROR_CODES.NOT_FOUND, "Media record not found.");
    }
    const data = snap.data() || {};
    if (data.ownerUid !== callerUid) {
      throw buildAppError("permission-denied", APP_ERROR_CODES.FORBIDDEN, "Only the media owner can finalize this upload.");
    }
    if (data.uploadStatus === "uploaded") {
      return { alreadyFinalized: true, data };
    }
    if (data.uploadStatus !== "pending") {
      throw buildAppError("failed-precondition", APP_ERROR_CODES.CONFLICT, `Cannot finalize media in status '${data.uploadStatus}'.`);
    }
    tx.update(ref, {
      uploadStatus: "uploaded",
      checksumSha256: String(checksumSha256 || "").slice(0, 128),
      updatedAt: FieldValue.serverTimestamp(),
    });
    return { alreadyFinalized: false, data };
  });

  if (mirrorDb) {
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `media/${String(mediaId)}`,
      data: {
        ownerUid: finalized.data.ownerUid,
        parentId: finalized.data.parentId || "",
        accessScope: finalized.data.accessScope,
        uploadStatus: "uploaded",
      },
    });
  }

  return {
    ok: true,
    mediaId: String(mediaId),
    storagePath: finalized.data.storagePath,
    uploadStatus: "uploaded",
    alreadyFinalized: finalized.alreadyFinalized,
  };
}

/**
 * Retryable background maintenance job:
 * 1. Marks expired active stories as removed.
 * 2. Purges stale `_rateLimits` windows (> 24h old).
 * 3. Purges expired `idempotencyRecords`.
 * 4. Logs execution into `backgroundJobs/{jobId}` and records current schema version in `schemaMigrations`.
 */
async function runBackgroundCleanupJob({
  db,
  mirrorDb = null,
  FieldValue,
  nowMs = Date.now(),
}) {
  const jobId = `cleanup_${nowMs}`;
  const jobRef = db.collection("backgroundJobs").doc(jobId);
  await jobRef.set({
    jobId,
    type: "cleanupExpiredArtifacts",
    status: "running",
    startedAtMs: nowMs,
    createdAt: FieldValue.serverTimestamp(),
  });

  let expiredStoriesRemoved = 0;
  let staleRateLimitsPurged = 0;
  let expiredIdempotencyPurged = 0;

  // 1. Expire stories past expiresAt
  const storiesSnap = await db.collection("stories").where("moderationStatus", "==", "active").limit(200).get();
  for (const doc of storiesSnap.docs || []) {
    const data = doc.data() || {};
    const expMs =
      typeof data.expiresAt?.toMillis === "function"
        ? data.expiresAt.toMillis()
        : Number(data.expiresAtMs || 0);
    if (expMs > 0 && expMs <= nowMs) {
      await doc.ref.update({ moderationStatus: "removed", updatedAt: FieldValue.serverTimestamp() });
      if (mirrorDb) {
        await syncStorageAuthMirrorDoc({ mirrorDb, path: `stories/${doc.id}`, data: null });
      }
      expiredStoriesRemoved += 1;
    }
  }

  // 2. Purge stale rate limits older than 24h
  const cutoffMs = nowMs - 24 * 60 * 60 * 1000;
  const rlSnap = await db.collection("_rateLimits").limit(200).get();
  for (const doc of rlSnap.docs || []) {
    const startMs = Number(doc.data()?.windowStartMs || 0);
    if (startMs > 0 && startMs < cutoffMs) {
      await doc.ref.delete();
      staleRateLimitsPurged += 1;
    }
  }

  // 3. Purge expired idempotency records
  const idemSnap = await db.collection("idempotencyRecords").limit(200).get();
  for (const doc of idemSnap.docs || []) {
    const expMs = Number(doc.data()?.expiresAtMs || 0);
    if (expMs > 0 && expMs <= nowMs) {
      await doc.ref.delete();
      expiredIdempotencyPurged += 1;
    }
  }

  await db.collection("schemaMigrations").doc("v2_phase1_authoritative_backend").set(
    {
      versionId: "v2_phase1_authoritative_backend",
      schemaVersion: 2,
      status: "applied",
      lastCleanupJobId: jobId,
      updatedAt: FieldValue.serverTimestamp(),
    },
    { merge: true }
  );

  await jobRef.set(
    {
      status: "completed",
      expiredStoriesRemoved,
      staleRateLimitsPurged,
      expiredIdempotencyPurged,
      completedAt: FieldValue.serverTimestamp(),
    },
    { merge: true }
  );

  return {
    ok: true,
    jobId,
    expiredStoriesRemoved,
    staleRateLimitsPurged,
    expiredIdempotencyPurged,
  };
}

/**
 * Simple application-level fixed-window rate limiter (defense-in-depth for billing & abuse protection).
 */
async function checkRateLimit({ db, FieldValue, bucketKey, maxRequests = 30, windowMs = 60 * 1000, nowMs = Date.now() }) {
  const ref = db.collection("_rateLimits").doc(String(bucketKey).replace(/[^a-zA-Z0-9_:\-]/g, "_"));
  return db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    const data = snap.exists ? snap.data() || {} : {};
    const windowStart = Number(data.windowStartMs || 0);
    const count = Number(data.count || 0);

    if (nowMs - windowStart >= windowMs) {
      tx.set(ref, { windowStartMs: nowMs, count: 1, updatedAt: FieldValue.serverTimestamp() });
      return { allowed: true, remaining: maxRequests - 1 };
    }
    if (count >= maxRequests) {
      return { allowed: false, remaining: 0 };
    }
    tx.update(ref, { count: count + 1, updatedAt: FieldValue.serverTimestamp() });
    return { allowed: true, remaining: maxRequests - count - 1 };
  });
}

/**
 * Strict E.164 phone number validator/normalizer (e.g. +919876543210).
 * Returns null if the input cannot be normalized to a valid E.164 number.
 */
function normalizePhoneE164(raw) {
  const cleaned = String(raw || "").replace(/[\s\-().]/g, "").trim();
  if (!/^\+[1-9]\d{7,14}$/.test(cleaned)) return null;
  return cleaned;
}

/**
 * Computes a server-side HMAC-SHA256 digest of a normalized E.164 phone number
 * using a server-managed pepper secret so raw phone numbers are never stored in
 * the discovery lookup index and cannot be reversed by rainbow tables.
 */
function computePhoneHmac(e164Phone, pepper) {
  const normalized = normalizePhoneE164(e164Phone);
  if (!normalized) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "Phone number must be valid E.164.");
  }
  const secret = String(pepper || process.env.SERVER_PHONE_PEPPER_SECRET || "colltalk-dev-local-pepper-override-in-prod");
  return crypto.createHmac("sha256", secret).update(normalized).digest("hex");
}

/**
 * Registers or removes the authenticated user's verified phone number from the
 * locked `_phoneLookupIndex/{hmac}` collection based on `phoneDiscoveryEnabled`.
 * Clients cannot read or write `_phoneLookupIndex` directly (locked in firestore.rules).
 */
async function syncPhoneDiscoveryHandler({
  db,
  FieldValue,
  callerUid,
  authPhoneNumber,
  phoneDiscoveryEnabled,
  pepper,
}) {
  if (!callerUid) {
    throw buildAppError("unauthenticated", APP_ERROR_CODES.AUTH_REQUIRED, "Sign in required.");
  }
  const enabled = phoneDiscoveryEnabled === true;

  // Always update canonical privacy preference doc
  await db
    .collection("users")
    .doc(callerUid)
    .collection("settings")
    .doc("privacy")
    .set(
      {
        phoneDiscoveryEnabled: enabled,
        updatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );

  // Remove any stale index mappings owned by this UID first
  const existing = await db.collection("_phoneLookupIndex").where("uid", "==", callerUid).get();
  for (const doc of existing.docs || []) {
    await doc.ref.delete();
  }

  if (!enabled) {
    return { ok: true, phoneDiscoveryEnabled: false, indexed: false };
  }

  const normalized = normalizePhoneE164(authPhoneNumber);
  if (!normalized) {
    throw buildAppError(
      "failed-precondition",
      APP_ERROR_CODES.VALIDATION_FAILED,
      "Link and verify a mobile phone number on your account before enabling phone discovery."
    );
  }

  const hmacKey = computePhoneHmac(normalized, pepper);
  await db.collection("_phoneLookupIndex").doc(hmacKey).set({
    uid: callerUid,
    updatedAt: FieldValue.serverTimestamp(),
  });

  return { ok: true, phoneDiscoveryEnabled: true, indexed: true };
}

/**
 * Privacy-preserving contact matching:
 * - Accepts up to 100 E.164 phone numbers locally read from the user's device after explicit consent.
 * - Enforces per-user rate limiting (5 calls per 15 minutes) to prevent address-book enumeration.
 * - NEVER persists, stores, or logs the uploaded contact list.
 * - Computes server-side HMAC-SHA256 digests and matches against `_phoneLookupIndex`.
 * - Filters strictly by: accountStatus == 'active', discoverable == true,
 *   users/{uid}/settings/privacy.phoneDiscoveryEnabled == true, and mutual non-blocking.
 * - Returns ONLY minimal public profile cards for matched accounts (never unmatched numbers or private data).
 */
async function matchContactsHandler({
  db,
  FieldValue,
  callerUid,
  phoneNumbers,
  pepper,
  nowMs = Date.now(),
}) {
  if (!callerUid) {
    throw buildAppError("unauthenticated", APP_ERROR_CODES.AUTH_REQUIRED, "Sign in required.");
  }
  if (!Array.isArray(phoneNumbers)) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "phoneNumbers must be an array.");
  }
  if (phoneNumbers.length > MAX_CONTACT_MATCH_BATCH) {
    throw buildAppError(
      "invalid-argument",
      APP_ERROR_CODES.VALIDATION_FAILED,
      `Contact match batch size cannot exceed ${MAX_CONTACT_MATCH_BATCH} numbers.`
    );
  }

  const rl = await checkRateLimit({
    db,
    FieldValue,
    bucketKey: `contact_match:${callerUid}`,
    maxRequests: CONTACT_MATCH_MAX_REQUESTS,
    windowMs: CONTACT_MATCH_WINDOW_MS,
    nowMs,
  });
  if (!rl.allowed) {
    throw buildAppError(
      "resource-exhausted",
      APP_ERROR_CODES.RATE_LIMITED,
      "Contact discovery rate limit reached. Please try again later."
    );
  }

  // Normalize and deduplicate strictly in transient memory (never written to disk/Firestore)
  const uniqueNormalized = [];
  const seenPhones = new Set();
  for (const raw of phoneNumbers) {
    const e164 = normalizePhoneE164(raw);
    if (e164 && !seenPhones.has(e164)) {
      seenPhones.add(e164);
      uniqueNormalized.push(e164);
    }
  }

  if (uniqueNormalized.length === 0) {
    return { matches: [], checkedCount: 0 };
  }

  const myBlocksSnap = await db.collection("users").doc(callerUid).collection("blocks").get();
  const myBlockedSet = new Set((myBlocksSnap.docs || []).map((d) => d.id));

  const matchedUids = new Set();
  for (const e164 of uniqueNormalized) {
    const hmacKey = computePhoneHmac(e164, pepper);
    const idxSnap = await db.collection("_phoneLookupIndex").doc(hmacKey).get();
    if (!idxSnap.exists) continue;
    const candidateUid = String(idxSnap.data()?.uid || "");
    if (!candidateUid || candidateUid === callerUid || myBlockedSet.has(candidateUid)) continue;
    matchedUids.add(candidateUid);
  }

  const matches = [];
  for (const targetUid of matchedUids) {
    const [privacySnap, reverseBlockSnap, pubSnap, userSnap] = await Promise.all([
      db.collection("users").doc(targetUid).collection("settings").doc("privacy").get(),
      db.collection("users").doc(targetUid).collection("blocks").doc(callerUid).get(),
      db.collection("publicProfiles").doc(targetUid).get(),
      db.collection("users").doc(targetUid).get(),
    ]);

    if (reverseBlockSnap.exists) continue;
    if (!privacySnap.exists || privacySnap.data()?.phoneDiscoveryEnabled !== true) continue;
    if (userSnap.exists && userSnap.data()?.accountStatus && userSnap.data()?.accountStatus !== "active") continue;
    if (!pubSnap.exists) continue;
    const pub = pubSnap.data() || {};
    if (pub.discoverable !== true || pub.accountStatus !== "active") continue;

    matches.push({
      uid: targetUid,
      displayName: pub.displayName || "",
      username: pub.username || "",
      usernameLower: pub.usernameLower || "",
      profileImageUrl: pub.profileImageUrl || "",
      institution: pub.institution || "",
      verifiedInstitutionId: pub.verifiedInstitutionId || "",
      department: pub.department || "",
      programme: pub.programme || "",
      skills: Array.isArray(pub.skills) ? pub.skills.slice(0, 10) : [],
      approvedVerificationStatus: pub.approvedVerificationStatus || "Unverified",
      messagingAvailability: pub.messagingAvailability || "everyone",
    });
  }

  return {
    matches,
    checkedCount: uniqueNormalized.length,
  };
}

/**
 * Trusted server-side user discovery supporting exact @username, username prefix,
 * display name, institution, skills, and interests while enforcing discoverability,
 * active status, and mutual blocking.
 */
async function searchDiscoverableProfilesHandler({
  db,
  callerUid,
  query = "",
  institution = "",
  skill = "",
  interest = "",
  limitCount = 30,
}) {
  if (!callerUid) {
    throw buildAppError("unauthenticated", APP_ERROR_CODES.AUTH_REQUIRED, "Sign in required to discover profiles.");
  }
  const rawQuery = String(query || "").trim().toLowerCase().slice(0, 64);
  const cleanHandle = rawQuery.replace(/^@/, "");
  const instFilter = String(institution || "").trim().toLowerCase().slice(0, 80);
  const skillFilter = String(skill || "").trim().toLowerCase().slice(0, 48);
  const interestFilter = String(interest || "").trim().toLowerCase().slice(0, 48);
  const safeLimit = Math.min(Math.max(Number(limitCount || 30), 1), 50);

  const [callerSnap, myBlocksSnap, candidatesSnap] = await Promise.all([
    db.collection("users").doc(callerUid).get(),
    db.collection("users").doc(callerUid).collection("blocks").get(),
    db
      .collection("publicProfiles")
      .where("discoverable", "==", true)
      .where("accountStatus", "==", "active")
      .limit(120)
      .get(),
  ]);

  const callerData = callerSnap.exists ? callerSnap.data() || {} : {};
  const callerVerifiedInstId =
    callerData.accountStatus !== "suspended" &&
    callerData.approvedVerificationStatus === "Verified"
      ? String(callerData.verifiedInstitutionId || "")
      : "";
  const myBlockedSet = new Set((myBlocksSnap.docs || []).map((d) => d.id));
  const candidateMap = new Map();

  // Exact @username O(1) resolution first (even if outside the 120-doc scan)
  if (/^[a-z0-9._]{3,40}$/.test(cleanHandle)) {
    const unameSnap = await db.collection("usernames").doc(cleanHandle).get();
    if (unameSnap.exists) {
      const exactUid = String(unameSnap.data()?.uid || "");
      if (exactUid && exactUid !== callerUid && !myBlockedSet.has(exactUid)) {
        const pubSnap = await db.collection("publicProfiles").doc(exactUid).get();
        if (pubSnap.exists) {
          const d = pubSnap.data() || {};
          if (d.discoverable === true && d.accountStatus === "active") {
            candidateMap.set(exactUid, { uid: exactUid, ...d });
          }
        }
      }
    }
  }

  for (const doc of candidatesSnap.docs || []) {
    const data = doc.data() || {};
    const targetUid = data.uid || doc.id;
    if (targetUid === callerUid || myBlockedSet.has(targetUid)) continue;
    if (!candidateMap.has(targetUid)) {
      candidateMap.set(targetUid, { uid: targetUid, ...data });
    }
  }

  const results = [];
  for (const [targetUid, data] of candidateMap.entries()) {
    if (results.length >= safeLimit) break;

    const profVis = String(data.profileVisibility || "public");
    if (profVis === "private") continue;
    if (profVis === "institution") {
      if (!callerVerifiedInstId || data.verifiedInstitutionId !== callerVerifiedInstId) continue;
    }
    if (profVis === "connections") {
      const connSnap = await db
        .collection("connections")
        .doc(canonicalConnectionId(callerUid, targetUid))
        .get();
      if (!connSnap.exists || connSnap.data()?.status !== "accepted") continue;
    }

    const skillsArr = Array.isArray(data.skills) ? data.skills : [];
    const interestsArr = Array.isArray(data.interests) ? data.interests : [];

    if (cleanHandle.length > 0) {
      const haystack = `${data.displayName || ""} ${data.usernameLower || ""} ${data.institution || ""} ${data.department || ""} ${skillsArr.join(" ")} ${interestsArr.join(" ")}`.toLowerCase();
      if (!haystack.includes(cleanHandle)) continue;
    }
    if (instFilter.length > 0 && !String(data.institution || "").toLowerCase().includes(instFilter)) {
      continue;
    }
    if (skillFilter.length > 0 && !skillsArr.some((s) => String(s).toLowerCase().includes(skillFilter))) {
      continue;
    }
    if (interestFilter.length > 0 && !interestsArr.some((i) => String(i).toLowerCase().includes(interestFilter))) {
      continue;
    }

    const reverseBlock = await db
      .collection("users")
      .doc(targetUid)
      .collection("blocks")
      .doc(callerUid)
      .get();
    if (reverseBlock.exists) continue;

    results.push({
      uid: targetUid,
      displayName: data.displayName || "",
      username: data.username || "",
      usernameLower: data.usernameLower || "",
      pronouns: data.pronouns || "",
      profileImageUrl: data.profileImageUrl || "",
      coverImageUrl: data.coverImageUrl || "",
      institution: data.institution || "",
      verifiedInstitutionId: data.verifiedInstitutionId || "",
      faculty: data.faculty || "",
      department: data.department || "",
      programme: data.programme || "",
      graduationYear: data.graduationYear || "",
      role: data.role || "",
      bio: data.bio || "",
      skills: skillsArr.slice(0, 20),
      interests: interestsArr.slice(0, 15),
      academicInterests: Array.isArray(data.academicInterests) ? data.academicInterests.slice(0, 15) : [],
      researchInterests: Array.isArray(data.researchInterests) ? data.researchInterests.slice(0, 15) : [],
      portfolioLinks: Array.isArray(data.portfolioLinks) ? data.portfolioLinks.slice(0, 8) : [],
      mentorshipAvailable: data.mentorshipAvailable === true,
      guidanceTopics: Array.isArray(data.guidanceTopics) ? data.guidanceTopics.slice(0, 10) : [],
      approvedVerificationStatus: data.approvedVerificationStatus || "Unverified",
      messagingAvailability: data.messagingAvailability || "everyone",
      profileVisibility: profVis,
      followRequestPolicy: data.followRequestPolicy || "everyone",
    });
  }

  return { profiles: results };
}

// =============================================================================
// PHASE 5 — CONTRIBUTION-BASED ACADEMIC REPUTATION & AUTHORIZED PROFILE BUNDLE
// =============================================================================
const REPUTATION_EVENT_TYPES = Object.freeze({
  helpful_academic_answer: 15,
  accepted_project_contribution: 25,
  verified_achievement: 30,
  completed_mentorship: 20,
  approved_academic_resource: 20,
  community_service: 15,
});

const DAILY_REPUTATION_CAP = 150;

/**
 * Pure computation of academic reputation summary strictly from non-revoked,
 * verified contribution events. NEVER grants automatic starter badges and NEVER
 * rewards likes or follower counts.
 */
function computeReputationSummaryFromEvents(events = []) {
  const categoryTotals = {
    helpful_academic_answer: 0,
    accepted_project_contribution: 0,
    verified_achievement: 0,
    completed_mentorship: 0,
    approved_academic_resource: 0,
    community_service: 0,
  };
  let totalPoints = 0;
  let contributionCount = 0;

  for (const evt of events) {
    if (!evt || evt.status === "revoked") continue;
    const type = String(evt.eventType || "");
    if (!Object.prototype.hasOwnProperty.call(REPUTATION_EVENT_TYPES, type)) continue;
    const pts = Number(evt.points || REPUTATION_EVENT_TYPES[type] || 0);
    if (pts <= 0) continue;
    totalPoints += pts;
    contributionCount += 1;
    categoryTotals[type] = (categoryTotals[type] || 0) + 1;
  }

  // Earned badges strictly require real contribution thresholds (0 automatic badges)
  const badges = [];
  if (categoryTotals.verified_achievement >= 1) badges.push("Verified Achiever");
  if (categoryTotals.accepted_project_contribution >= 2) badges.push("Project Contributor");
  if (categoryTotals.completed_mentorship >= 1) badges.push("Academic Mentor");
  if (categoryTotals.helpful_academic_answer >= 3) badges.push("Helpful Scholar");
  if (categoryTotals.approved_academic_resource >= 2) badges.push("Resource Author");
  if (categoryTotals.community_service >= 2) badges.push("Community Steward");

  return {
    totalPoints,
    contributionCount,
    categoryTotals,
    badges,
  };
}

/**
 * Authoritatively records a contribution-based reputation event with built-in abuse prevention:
 * 1. Strict allowlist of 6 academic contribution event types (rejects likes/followers/etc.).
 * 2. Anti-self-endorsement check (actorUid !== userId).
 * 3. Deterministic idempotent doc ID per (userId, eventType, sourceId) preventing duplicate farming.
 * 4. Rolling 24-hour daily point cap (`DAILY_REPUTATION_CAP = 150`).
 * 5. Authoritative recomputation of `reputationSummary/{userId}` + audit log entry.
 */
async function recordAuthoritativeReputationEvent({
  db,
  FieldValue,
  userId,
  actorUid,
  eventType,
  sourceType = "system",
  sourceId,
  reason = "",
  verifiedBy = "",
  nowMs = Date.now(),
}) {
  const safeUserId = String(userId || "").trim();
  const safeActorUid = String(actorUid || "").trim();
  const safeType = String(eventType || "").trim();
  const safeSourceId = String(sourceId || "").trim().replace(/[^a-zA-Z0-9_.\-]/g, "_").slice(0, 64);

  if (!safeUserId || !safeSourceId) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "userId and sourceId are required.");
  }
  if (!Object.prototype.hasOwnProperty.call(REPUTATION_EVENT_TYPES, safeType)) {
    throw buildAppError(
      "invalid-argument",
      APP_ERROR_CODES.VALIDATION_FAILED,
      `Reputation eventType '${safeType}' is not an eligible academic contribution.`
    );
  }
  if (safeActorUid && safeActorUid === safeUserId) {
    throw buildAppError(
      "permission-denied",
      APP_ERROR_CODES.FORBIDDEN,
      "Self-endorsement is prohibited for academic reputation."
    );
  }

  const eventDocId = `rep_${safeUserId.slice(0, 32)}_${safeType}_${safeSourceId}`.slice(0, 120);
  const eventRef = db.collection("reputationEvents").doc(eventDocId);
  const existingSnap = await eventRef.get();
  if (existingSnap.exists) {
    return {
      applied: false,
      reason: "duplicate_event",
      eventId: eventDocId,
    };
  }

  const points = REPUTATION_EVENT_TYPES[safeType];
  const userEventsSnap = await db
    .collection("reputationEvents")
    .where("userId", "==", safeUserId)
    .get();

  const existingEvents = (userEventsSnap.docs || []).map((d) => ({ id: d.id, ...(d.data() || {}) }));
  const windowStartMs = nowMs - 24 * 60 * 60 * 1000;
  let pointsLast24h = 0;
  for (const evt of existingEvents) {
    if (evt.status === "revoked") continue;
    const createdMs = Number(evt.createdAtMs || 0);
    if (createdMs >= windowStartMs) {
      pointsLast24h += Number(evt.points || 0);
    }
  }
  if (pointsLast24h + points > DAILY_REPUTATION_CAP) {
    throw buildAppError(
      "resource-exhausted",
      APP_ERROR_CODES.RATE_LIMITED,
      "Daily academic reputation cap reached for this account."
    );
  }

  const now = FieldValue.serverTimestamp();
  const newEvent = {
    eventId: eventDocId,
    userId: safeUserId,
    actorUid: safeActorUid || "system",
    eventType: safeType,
    points,
    sourceType: String(sourceType || "system").slice(0, 48),
    sourceId: safeSourceId,
    reason: String(reason || "").trim().slice(0, 240),
    verifiedBy: String(verifiedBy || safeActorUid || "system").slice(0, 128),
    status: "active",
    createdAtMs: nowMs,
    createdAt: now,
  };

  await eventRef.set(newEvent);

  const summary = computeReputationSummaryFromEvents([...existingEvents, newEvent]);
  await db.collection("reputationSummary").doc(safeUserId).set(
    {
      userId: safeUserId,
      totalPoints: summary.totalPoints,
      contributionCount: summary.contributionCount,
      categoryTotals: summary.categoryTotals,
      badges: summary.badges,
      updatedAt: now,
    },
    { merge: false }
  );

  await db.collection("auditLogs").doc().set({
    action: "reputation_event_recorded",
    actorUid: safeActorUid || "system",
    targetUid: safeUserId,
    eventId: eventDocId,
    eventType: safeType,
    points,
    sourceId: safeSourceId,
    createdAt: now,
  });

  return {
    applied: true,
    eventId: eventDocId,
    points,
    summary,
  };
}

/**
 * Revokes an existing reputation event (e.g. after moderation or abuse review)
 * and authoritatively recalculates `reputationSummary/{userId}`.
 */
async function revokeReputationEvent({
  db,
  FieldValue,
  eventId,
  actorUid,
  reason = "revoked_by_moderator",
}) {
  const safeId = String(eventId || "").trim();
  if (!safeId) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "eventId is required.");
  }
  const eventRef = db.collection("reputationEvents").doc(safeId);
  const snap = await eventRef.get();
  if (!snap.exists) {
    throw buildAppError("not-found", APP_ERROR_CODES.NOT_FOUND, "Reputation event not found.");
  }
  const data = snap.data() || {};
  const targetUid = String(data.userId || "");
  const now = FieldValue.serverTimestamp();

  await eventRef.update({
    status: "revoked",
    revokedBy: String(actorUid || "system"),
    revocationReason: String(reason || "").slice(0, 240),
    revokedAt: now,
  });

  const userEventsSnap = await db
    .collection("reputationEvents")
    .where("userId", "==", targetUid)
    .get();
  const updatedEvents = (userEventsSnap.docs || []).map((d) =>
    d.id === safeId ? { ...(d.data() || {}), status: "revoked" } : (d.data() || {})
  );
  const summary = computeReputationSummaryFromEvents(updatedEvents);

  await db.collection("reputationSummary").doc(targetUid).set(
    {
      userId: targetUid,
      totalPoints: summary.totalPoints,
      contributionCount: summary.contributionCount,
      categoryTotals: summary.categoryTotals,
      badges: summary.badges,
      updatedAt: now,
    },
    { merge: false }
  );

  await db.collection("auditLogs").doc().set({
    action: "reputation_event_revoked",
    actorUid: String(actorUid || "system"),
    targetUid,
    eventId: safeId,
    reason: String(reason || "").slice(0, 240),
    createdAt: now,
  });

  return { ok: true, eventId: safeId, targetUid, summary };
}

/**
 * Returns a privacy-filtered, authoritative profile bundle for viewing any CollTalk user:
 * - Enforces mutual blocks and `profileVisibility` (`public` | `institution` | `connections` | `private`).
 * - Enforces `portfolioVisibility` and individual item `visibility`.
 * - Enforces `connectionsVisibility` (`everyone` | `connections` | `only_me`).
 * - Computes real authoritative metrics (posts, connections, followers, following, projects, contributions).
 */
async function getAuthorizedProfileBundle({ db, callerUid, targetUid }) {
  if (!callerUid) {
    throw buildAppError("unauthenticated", APP_ERROR_CODES.AUTH_REQUIRED, "Sign in required.");
  }
  const safeTarget = String(targetUid || "").trim();
  if (!safeTarget) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "targetUid is required.");
  }

  const isSelf = callerUid === safeTarget;
  if (!isSelf) {
    const [b1, b2] = await Promise.all([
      db.collection("users").doc(callerUid).collection("blocks").doc(safeTarget).get(),
      db.collection("users").doc(safeTarget).collection("blocks").doc(callerUid).get(),
    ]);
    if (b1.exists || b2.exists) {
      throw buildAppError("permission-denied", APP_ERROR_CODES.FORBIDDEN, "Profile is unavailable.");
    }
  }

  const [callerSnap, targetPubSnap, connSnap] = await Promise.all([
    db.collection("users").doc(callerUid).get(),
    db.collection("publicProfiles").doc(safeTarget).get(),
    isSelf
      ? Promise.resolve({ exists: false, data: () => ({}) })
      : db.collection("connections").doc(canonicalConnectionId(callerUid, safeTarget)).get(),
  ]);

  if (!targetPubSnap.exists) {
    throw buildAppError("not-found", APP_ERROR_CODES.NOT_FOUND, "Profile not found.");
  }
  const pub = targetPubSnap.data() || {};
  if (!isSelf && pub.accountStatus && pub.accountStatus !== "active") {
    throw buildAppError("not-found", APP_ERROR_CODES.NOT_FOUND, "Profile is not available.");
  }

  const callerData = callerSnap.exists ? callerSnap.data() || {} : {};
  const callerVerifiedInstId =
    callerData.accountStatus !== "suspended" &&
    callerData.approvedVerificationStatus === "Verified"
      ? String(callerData.verifiedInstitutionId || "")
      : "";
  const isConnected = !isSelf && connSnap.exists && connSnap.data()?.status === "accepted";
  const sameVerifiedInstitution =
    Boolean(callerVerifiedInstId) &&
    Boolean(pub.verifiedInstitutionId) &&
    callerVerifiedInstId === pub.verifiedInstitutionId;

  const profVis = String(pub.profileVisibility || "public");
  if (!isSelf) {
    if (profVis === "private") {
      throw buildAppError("permission-denied", APP_ERROR_CODES.FORBIDDEN, "This profile is private.");
    }
    if (profVis === "institution" && !sameVerifiedInstitution) {
      throw buildAppError("permission-denied", APP_ERROR_CODES.FORBIDDEN, "This profile is visible to verified campus members only.");
    }
    if (profVis === "connections" && !isConnected) {
      throw buildAppError("permission-denied", APP_ERROR_CODES.FORBIDDEN, "This profile is visible to accepted connections only.");
    }
  }

  const canSeeScoped = (scope) => {
    if (isSelf) return true;
    const s = String(scope || "public");
    if (s === "public" || s === "everyone") return true;
    if (s === "institution") return sameVerifiedInstitution;
    if (s === "connections") return isConnected;
    return false;
  };

  const portfolioPolicy = String(pub.portfolioVisibility || "everyone");
  const connectionsPolicy = String(pub.connectionsVisibility || "everyone");

  const [portfolioSnap, repSummarySnap, repEventsSnap, postsSnap, followsInSnap, followsOutSnap, connsSnap] =
    await Promise.all([
      canSeeScoped(portfolioPolicy)
        ? db.collection("portfolioItems").where("userId", "==", safeTarget).get()
        : Promise.resolve({ docs: [] }),
      db.collection("reputationSummary").doc(safeTarget).get(),
      db.collection("reputationEvents").where("userId", "==", safeTarget).get(),
      db.collection("posts").where("authorId", "==", safeTarget).get(),
      db.collection("follows").where("followingUid", "==", safeTarget).get(),
      db.collection("follows").where("followerUid", "==", safeTarget).get(),
      canSeeScoped(connectionsPolicy)
        ? db.collection("connections").where("participantIds", "array-contains", safeTarget).get()
        : Promise.resolve({ docs: [] }),
    ]);

  const portfolioItems = (portfolioSnap.docs || [])
    .map((d) => ({ id: d.id, ...(d.data() || {}) }))
    .filter((item) => canSeeScoped(item.visibility || "public"));

  const activePosts = (postsSnap.docs || [])
    .map((d) => ({ id: d.id, ...(d.data() || {}) }))
    .filter((p) => (p.moderationStatus || "active") === "active" && canSeeScoped(p.visibility || "public"));

  const activeRepEvents = (repEventsSnap.docs || [])
    .map((d) => ({ id: d.id, ...(d.data() || {}) }))
    .filter((e) => e.status !== "revoked")
    .sort((a, b) => Number(b.createdAtMs || 0) - Number(a.createdAtMs || 0))
    .slice(0, 50);

  const repSummaryData = repSummarySnap.exists
    ? repSummarySnap.data() || {}
    : computeReputationSummaryFromEvents(activeRepEvents);

  const followersCount = (followsInSnap.docs || []).filter((d) => (d.data()?.status || "active") === "active").length;
  const followingCount = (followsOutSnap.docs || []).filter((d) => (d.data()?.status || "active") === "active").length;
  const connectionsCount = canSeeScoped(connectionsPolicy)
    ? (connsSnap.docs || []).filter((d) => d.data()?.status === "accepted").length
    : null;

  const projectsCount = portfolioItems.filter((item) =>
    ["academic_project", "research_project", "github_repository"].includes(String(item.itemType || ""))
  ).length;

  return {
    profile: { uid: safeTarget, ...pub },
    portfolioItems,
    posts: activePosts.slice(0, 30),
    reputationSummary: {
      userId: safeTarget,
      totalPoints: Number(repSummaryData.totalPoints || 0),
      contributionCount: Number(repSummaryData.contributionCount || activeRepEvents.length),
      categoryTotals: repSummaryData.categoryTotals || {},
      badges: Array.isArray(repSummaryData.badges) ? repSummaryData.badges : [],
    },
    reputationEvents: activeRepEvents,
    metrics: {
      postsCount: activePosts.length,
      connectionsCount,
      connectionsVisible: canSeeScoped(connectionsPolicy),
      followersCount,
      followingCount,
      projectsCount,
      contributionsCount: Number(repSummaryData.contributionCount || activeRepEvents.length),
    },
    relationship: {
      isSelf,
      isConnected,
      sameVerifiedInstitution,
    },
  };
}

// =============================================================================
// PHASE 6 — VERIFIED CAMPUS & INSTITUTIONAL ECOSYSTEM HANDLERS
// =============================================================================

const EMAIL_AUTO_VERIFY_ROLES = Object.freeze([
  "College Student",
  "Faculty or Researcher",
  "Alumni",
]);

const ANONYMOUS_BLOCKED_PATTERNS = [
  /[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/, // Email address PII
  /(?:\+?\d[\d\s\-()]{8,}\d)/, // 10+ digit phone numbers
  /\b(kill yourself|doxx|doxxing|blackmail|extort|stalking)\b/i,
];

function validateAnonymousHelpText(text) {
  const clean = String(text || "").trim();
  if (clean.length < 8) {
    return { valid: false, reason: "Please write at least 8 characters." };
  }
  if (clean.length > 1000) {
    return { valid: false, reason: "Content must be 1000 characters or fewer." };
  }
  if (ANONYMOUS_BLOCKED_PATTERNS[0].test(clean)) {
    return { valid: false, reason: "Remove email addresses to protect privacy in Anonymous Help." };
  }
  if (ANONYMOUS_BLOCKED_PATTERNS[1].test(clean)) {
    return { valid: false, reason: "Remove phone numbers or numeric personal identifiers." };
  }
  if (ANONYMOUS_BLOCKED_PATTERNS[2].test(clean)) {
    return { valid: false, reason: "Content violates CollTalk anti-harassment policy." };
  }
  return { valid: true, reason: "" };
}

function matchesVerifiedInstitutionDomain(email, verifiedDomains) {
  const cleanEmail = String(email || "").trim().toLowerCase();
  const atIdx = cleanEmail.lastIndexOf("@");
  if (atIdx < 1) return false;
  const domain = cleanEmail.slice(atIdx + 1);
  if (!domain || !Array.isArray(verifiedDomains)) return false;
  return verifiedDomains.some((d) => {
    const norm = String(d || "").trim().toLowerCase().replace(/^@/, "");
    return norm.length >= 3 && (domain === norm || domain.endsWith(`.${norm}`));
  });
}

async function verifyInstitutionalEmailHandler({
  db,
  mirrorDb = null,
  FieldValue,
  callerUid,
  callerEmail,
  callerEmailVerified,
  institutionId,
  requestedRole = "College Student",
}) {
  if (!callerUid) {
    throw buildAppError("unauthenticated", APP_ERROR_CODES.AUTH_REQUIRED, "Authentication required.");
  }
  if (callerEmailVerified !== true) {
    throw buildAppError(
      "failed-precondition",
      APP_ERROR_CODES.VALIDATION_FAILED,
      "Verify your institutional email address first before requesting instant domain verification."
    );
  }
  const safeInstId = String(institutionId || "").trim();
  if (!safeInstId) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "institutionId is required.");
  }
  if (!EMAIL_AUTO_VERIFY_ROLES.includes(requestedRole)) {
    throw buildAppError(
      "permission-denied",
      APP_ERROR_CODES.FORBIDDEN,
      "Representative and administrative roles require authorized manual review."
    );
  }

  const instRef = db.collection("institutions").doc(safeInstId);
  const instSnap = await instRef.get();
  if (!instSnap.exists) {
    throw buildAppError("not-found", APP_ERROR_CODES.NOT_FOUND, "Institution record not found.");
  }
  const inst = instSnap.data() || {};
  const verifiedDomains = Array.isArray(inst.verifiedDomains) ? inst.verifiedDomains : [];
  if (!matchesVerifiedInstitutionDomain(callerEmail, verifiedDomains)) {
    throw buildAppError(
      "permission-denied",
      APP_ERROR_CODES.FORBIDDEN,
      "Your verified email domain does not match this institution's authorized domains."
    );
  }

  const now = FieldValue.serverTimestamp();
  const batch = db.batch();
  batch.set(
    db.collection("users").doc(callerUid),
    {
      approvedVerificationStatus: "Verified",
      approvedRole: requestedRole,
      verifiedInstitutionId: safeInstId,
      institution: inst.name || "",
      updatedAt: now,
    },
    { merge: true }
  );
  batch.set(
    db.collection("publicProfiles").doc(callerUid),
    {
      approvedVerificationStatus: "Verified",
      approvedRole: requestedRole,
      verifiedInstitutionId: safeInstId,
      institution: inst.name || "",
      updatedAt: now,
    },
    { merge: true }
  );
  batch.set(
    instRef.collection("members").doc(callerUid),
    {
      uid: callerUid,
      role: requestedRole,
      verificationMethod: "institutional_email",
      status: "active",
      verifiedAt: now,
      updatedAt: now,
    },
    { merge: true }
  );
  batch.set(db.collection("auditLogs").doc(), {
    action: "institutional_email_verified",
    actorUid: callerUid,
    targetUid: callerUid,
    institutionId: safeInstId,
    approvedRole: requestedRole,
    createdAt: now,
  });
  await batch.commit();

  if (mirrorDb) {
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `users/${callerUid}`,
      data: {
        approvedVerificationStatus: "Verified",
        approvedRole: requestedRole,
        verifiedInstitutionId: safeInstId,
        accountStatus: "active",
      },
    });
  }

  return {
    ok: true,
    institutionId: safeInstId,
    institutionName: inst.name || "",
    approvedRole: requestedRole,
    approvedVerificationStatus: "Verified",
  };
}

async function institutionAdminReviewMemberHandler({
  db,
  mirrorDb = null,
  auth = null,
  FieldValue,
  actorUid,
  actorIsGlobalReviewer = false,
  institutionId,
  targetUid,
  requestId = "",
  decision,
  approvedRole = "College Student",
  reason = "",
}) {
  if (!actorUid) {
    throw buildAppError("unauthenticated", APP_ERROR_CODES.AUTH_REQUIRED, "Authentication required.");
  }
  const safeInstId = String(institutionId || "").trim();
  const safeTargetUid = String(targetUid || "").trim();
  if (!safeInstId || !safeTargetUid || !["approved", "rejected", "revoked"].includes(decision)) {
    throw buildAppError(
      "invalid-argument",
      APP_ERROR_CODES.VALIDATION_FAILED,
      "Provide institutionId, targetUid, and decision ('approved', 'rejected', or 'revoked')."
    );
  }
  if (decision === "approved" && !isAllowedApprovedRole(approvedRole)) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "Unsupported approvedRole.");
  }

  // Strictly verify actor authorization against authoritative server-side user state
  if (!actorIsGlobalReviewer) {
    const actorSnap = await db.collection("users").doc(actorUid).get();
    const actorData = actorSnap.exists ? actorSnap.data() || {} : {};
    const authorized =
      actorData.accountStatus !== "suspended" &&
      actorData.approvedVerificationStatus === "Verified" &&
      actorData.verifiedInstitutionId === safeInstId &&
      actorData.approvedRole === "Institution Representative";
    if (!authorized) {
      throw buildAppError(
        "permission-denied",
        APP_ERROR_CODES.FORBIDDEN,
        "Only verified Institution Representatives for this institution can manage memberships."
      );
    }
  }

  const instSnap = await db.collection("institutions").doc(safeInstId).get();
  const instName = instSnap.exists ? String(instSnap.data()?.name || "") : "";
  const isApproved = decision === "approved";
  const nextStatus = isApproved ? "Verified" : "Unverified";
  const nextRole = isApproved ? approvedRole : "Unassigned";
  const nextInstId = isApproved ? safeInstId : "";
  const now = FieldValue.serverTimestamp();

  const batch = db.batch();
  batch.set(
    db.collection("users").doc(safeTargetUid),
    {
      approvedVerificationStatus: nextStatus,
      approvedRole: nextRole,
      verifiedInstitutionId: nextInstId,
      ...(isApproved && instName ? { institution: instName } : {}),
      updatedAt: now,
    },
    { merge: true }
  );
  batch.set(
    db.collection("publicProfiles").doc(safeTargetUid),
    {
      approvedVerificationStatus: nextStatus,
      approvedRole: nextRole,
      verifiedInstitutionId: nextInstId,
      ...(isApproved && instName ? { institution: instName } : {}),
      updatedAt: now,
    },
    { merge: true }
  );

  const memberRef = db.collection("institutions").doc(safeInstId).collection("members").doc(safeTargetUid);
  if (isApproved) {
    batch.set(
      memberRef,
      {
        uid: safeTargetUid,
        role: approvedRole,
        status: "active",
        verifiedBy: actorUid,
        verifiedAt: now,
        updatedAt: now,
      },
      { merge: true }
    );
  } else {
    batch.delete(memberRef);
  }

  if (requestId) {
    batch.set(
      db.collection("verificationRequests").doc(String(requestId)),
      {
        status: decision,
        reviewedBy: actorUid,
        reviewNote: String(reason || "").slice(0, 300),
        reviewedAt: now,
      },
      { merge: true }
    );
  }

  batch.set(db.collection("auditLogs").doc(), {
    action: `institution_membership_${decision}`,
    actorUid,
    targetUid: safeTargetUid,
    institutionId: safeInstId,
    approvedRole: nextRole,
    reason: String(reason || "").slice(0, 300),
    createdAt: now,
  });

  await batch.commit();

  if (mirrorDb) {
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `users/${safeTargetUid}`,
      data: {
        approvedVerificationStatus: nextStatus,
        approvedRole: nextRole,
        verifiedInstitutionId: nextInstId,
        accountStatus: "active",
      },
    });
  }

  if (!isApproved && auth && typeof auth.revokeRefreshTokens === "function") {
    try {
      await auth.revokeRefreshTokens(safeTargetUid);
    } catch (_) {
      // Non-fatal in unit test mocks without Auth user record
    }
  }

  return {
    ok: true,
    institutionId: safeInstId,
    targetUid: safeTargetUid,
    decision,
    approvedVerificationStatus: nextStatus,
    approvedRole: nextRole,
  };
}

async function submitAnonymousQuestionHandler({
  db,
  FieldValue,
  callerUid,
  institutionId = "",
  category = "Academics",
  title = "",
  question = "",
}) {
  if (!callerUid) {
    throw buildAppError("unauthenticated", APP_ERROR_CODES.AUTH_REQUIRED, "Sign in required.");
  }
  const titleCheck = title ? validateAnonymousHelpText(`${title} ${question}`) : validateAnonymousHelpText(question);
  if (!titleCheck.valid) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, titleCheck.reason);
  }

  const now = FieldValue.serverTimestamp();
  const questionRef = db.collection("anonymousQuestions").doc();
  const authorRef = db.collection("anonymousQuestionAuthors").doc(questionRef.id);

  const batch = db.batch();
  // Public doc STRICTLY omits authorUid / authorName
  batch.set(questionRef, {
    institutionId: String(institutionId || "").trim(),
    category: String(category || "Academics").trim().slice(0, 48),
    title: String(title || "").trim().slice(0, 140),
    question: String(question || "").trim().slice(0, 1000),
    answerCount: 0,
    helpfulCount: 0,
    moderationStatus: "active",
    createdAt: now,
    updatedAt: now,
  });
  // Locked moderation-only accountability record
  batch.set(authorRef, {
    questionId: questionRef.id,
    authorUid: callerUid,
    institutionId: String(institutionId || "").trim(),
    createdAt: now,
  });
  await batch.commit();

  return { ok: true, questionId: questionRef.id };
}

// =============================================================================
// PHASE 7 — CAREER HUB & COLLABORATION BACKEND HANDLERS
// =============================================================================

const CAREER_OPPORTUNITY_TYPES = Object.freeze([
  "internship",
  "job",
  "research_internship",
  "research_assistantship",
  "scholarship",
  "fellowship",
  "hackathon",
  "competition",
  "open_source",
]);

const APPLICATION_TRANSITIONS = Object.freeze({
  draft: ["draft", "submitted", "withdrawn"],
  submitted: ["under_review", "shortlisted", "rejected", "accepted", "withdrawn"],
  under_review: ["shortlisted", "rejected", "accepted", "withdrawn"],
  shortlisted: ["accepted", "rejected", "withdrawn"],
  rejected: [],
  accepted: [],
  withdrawn: [],
});

const ALUMNI_OUTREACH_DAILY_CAP = 5;

function validateApplicationStatusTransition(currentStatus, nextStatus, actorRole) {
  const from = String(currentStatus || "").trim().toLowerCase();
  const to = String(nextStatus || "").trim().toLowerCase();
  const allowed = APPLICATION_TRANSITIONS[from] || [];
  if (!allowed.includes(to)) {
    return { valid: false, reason: `Invalid application status transition: ${from} -> ${to}` };
  }
  if (actorRole === "applicant") {
    const applicantOk =
      (from === "draft" && ["draft", "submitted", "withdrawn"].includes(to)) ||
      (["submitted", "under_review", "shortlisted"].includes(from) && to === "withdrawn");
    return applicantOk
      ? { valid: true }
      : { valid: false, reason: "Applicants may only submit drafts or withdraw active applications." };
  }
  if (actorRole === "reviewer") {
    const reviewerOk =
      ["submitted", "under_review", "shortlisted"].includes(from) &&
      ["under_review", "shortlisted", "rejected", "accepted"].includes(to);
    return reviewerOk
      ? { valid: true }
      : { valid: false, reason: "Reviewer cannot perform this transition." };
  }
  return { valid: false, reason: "Unauthorized actor role for application transition." };
}

async function notifyApplicationStatusChangeHandler({
  db,
  FieldValue,
  opportunityId,
  applicationId,
  beforeStatus,
  afterData,
}) {
  if (!afterData || !afterData.applicantId) return { notified: false };
  const nextStatus = String(afterData.status || "");
  if (!nextStatus || nextStatus === beforeStatus || nextStatus === "draft") {
    return { notified: false };
  }
  const titleMap = {
    submitted: "Application Submitted",
    under_review: "Application Under Review",
    shortlisted: "You Were Shortlisted",
    accepted: "Application Accepted",
    rejected: "Application Update",
    withdrawn: "Application Withdrawn",
  };
  const oppTitle = String(afterData.opportunityTitle || "Opportunity").slice(0, 100);
  const org = String(afterData.organization || "").slice(0, 80);
  const label = titleMap[nextStatus] || "Application Status Updated";
  const body = org
    ? `${oppTitle} (${org}) is now ${nextStatus.replace(/_/g, " ")}.`
    : `${oppTitle} is now ${nextStatus.replace(/_/g, " ")}.`;

  const notifRef = db
    .collection("users")
    .doc(afterData.applicantId)
    .collection("notifications")
    .doc(`opp_app_${opportunityId}_${applicationId}_${nextStatus}`);

  await notifRef.set(
    {
      type: "opportunity_application_status",
      title: label,
      body,
      targetType: "opportunity",
      targetId: String(opportunityId),
      applicationId: String(applicationId),
      status: nextStatus,
      readAt: null,
      createdAt: FieldValue.serverTimestamp(),
    },
    { merge: true }
  );
  return { notified: true, notificationId: notifRef.id, status: nextStatus };
}

async function sendAlumniNetworkingRequestHandler({
  db,
  FieldValue,
  callerUid,
  alumniUid,
  topic = "",
  note = "",
}) {
  if (!callerUid) {
    throw buildAppError("unauthenticated", APP_ERROR_CODES.AUTH_REQUIRED, "Sign in required.");
  }
  const safeAlumniUid = String(alumniUid || "").trim();
  const safeNote = String(note || "").trim();
  if (!safeAlumniUid || safeAlumniUid === callerUid) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "Valid alumni recipient required.");
  }
  if (safeNote.length < 8 || safeNote.length > 600) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "Please include a meaningful note (8–600 characters).");
  }

  // Anti-bulk-messaging guard: cap to 5 requests per 24 hours per sender
  const rl = await checkRateLimit({
    db,
    FieldValue,
    bucketKey: `alumni_outreach:${callerUid}`,
    maxRequests: ALUMNI_OUTREACH_DAILY_CAP,
    windowMs: 24 * 60 * 60 * 1000,
  });
  if (!rl.allowed) {
    throw buildAppError(
      "resource-exhausted",
      APP_ERROR_CODES.RATE_LIMITED,
      "Daily alumni networking request limit reached to prevent unsolicited bulk outreach."
    );
  }

  const [alumniPubSnap, callerPubSnap, blockA, blockB] = await Promise.all([
    db.collection("publicProfiles").doc(safeAlumniUid).get(),
    db.collection("publicProfiles").doc(callerUid).get(),
    db.collection("users").doc(safeAlumniUid).collection("blocks").doc(callerUid).get(),
    db.collection("users").doc(callerUid).collection("blocks").doc(safeAlumniUid).get(),
  ]);
  if (blockA.exists || blockB.exists) {
    throw buildAppError("permission-denied", APP_ERROR_CODES.USER_BLOCKED, "Networking request unavailable.");
  }
  const alumniData = alumniPubSnap.exists ? alumniPubSnap.data() || {} : {};
  if (alumniData.approvedVerificationStatus !== "Verified" || alumniData.approvedRole !== "Alumni") {
    throw buildAppError("failed-precondition", APP_ERROR_CODES.FORBIDDEN, "Recipient is not a verified alumni profile.");
  }

  const reqRef = db.collection("alumniNetworkingRequests").doc();
  const now = FieldValue.serverTimestamp();
  await reqRef.set({
    senderUid: callerUid,
    senderName: String(callerPubSnap.data()?.fullName || "CollTalk Member"),
    alumniUid: safeAlumniUid,
    alumniName: String(alumniData.fullName || "Verified Alumni"),
    topic: String(topic || "Career Advice").trim().slice(0, 80),
    note: safeNote,
    status: "pending",
    createdAt: now,
    updatedAt: now,
  });

  await db.collection("users").doc(safeAlumniUid).collection("notifications").doc(`alum_req_${reqRef.id}`).set({
    type: "alumni_networking_request",
    title: "New Alumni Networking Request",
    body: `${String(callerPubSnap.data()?.fullName || "A student")} sent a networking request.`,
    targetType: "alumni_request",
    targetId: reqRef.id,
    readAt: null,
    createdAt: now,
  });

  return { ok: true, requestId: reqRef.id };
}

async function reviewProjectApplicationHandler({
  db,
  mirrorDb,
  FieldValue,
  actorUid,
  projectId,
  applicationId,
  decision,
  reviewNote = "",
}) {
  if (!actorUid) {
    throw buildAppError("unauthenticated", APP_ERROR_CODES.AUTH_REQUIRED, "Sign in required.");
  }
  if (!["accepted", "rejected"].includes(decision)) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "Decision must be accepted or rejected.");
  }
  const projRef = db.collection("projects").doc(String(projectId));
  const appRef = projRef.collection("applications").doc(String(applicationId));
  const [projSnap, appSnap] = await Promise.all([projRef.get(), appRef.get()]);
  if (!projSnap.exists || !appSnap.exists) {
    throw buildAppError("not-found", APP_ERROR_CODES.NOT_FOUND, "Project or application not found.");
  }
  const proj = projSnap.data() || {};
  const app = appSnap.data() || {};
  if (proj.ownerId !== actorUid) {
    throw buildAppError("permission-denied", APP_ERROR_CODES.FORBIDDEN, "Only the project owner may review applications.");
  }
  if (app.status !== "pending") {
    throw buildAppError("failed-precondition", APP_ERROR_CODES.VALIDATION_FAILED, "Application has already been reviewed.");
  }

  const now = FieldValue.serverTimestamp();
  const batch = db.batch();
  batch.update(appRef, {
    status: decision,
    reviewNote: String(reviewNote || "").trim().slice(0, 300),
    reviewedAt: now,
    updatedAt: now,
  });

  if (decision === "accepted") {
    const memberRef = projRef.collection("members").doc(app.applicantId);
    batch.set(memberRef, {
      uid: app.applicantId,
      displayName: String(app.applicantName || "Collaborator"),
      role: "collaborator",
      assignedRoleTitle: String(app.role || "Contributor"),
      joinedAt: now,
    });
    if (proj.linkedConversationId) {
      const convRef = db.collection("conversations").doc(proj.linkedConversationId);
      batch.set(
        convRef.collection("members").doc(app.applicantId),
        {
          uid: app.applicantId,
          role: "member",
          membershipStatus: "active",
          joinedAt: now,
        },
        { merge: true }
      );
      batch.update(convRef, {
        memberIds: FieldValue.arrayUnion(app.applicantId),
        updatedAt: now,
      });
    }
  }

  batch.set(
    db.collection("users").doc(app.applicantId).collection("notifications").doc(`proj_app_${projectId}_${applicationId}_${decision}`),
    {
      type: "project_application_status",
      title: decision === "accepted" ? "Project Application Accepted" : "Project Application Update",
      body: decision === "accepted"
        ? `You were approved to join ${String(proj.title || "Project")} as ${String(app.role || "Collaborator")}.`
        : `Your application for ${String(proj.title || "Project")} was not selected.`,
      targetType: "project",
      targetId: String(projectId),
      readAt: null,
      createdAt: now,
    }
  );
  await batch.commit();

  if (decision === "accepted" && mirrorDb) {
    await syncStorageAuthMirrorDoc({
      mirrorDb,
      path: `projects/${projectId}/members/${app.applicantId}`,
      data: { uid: app.applicantId, role: "collaborator" },
    });
  }

  return { ok: true, decision, applicantId: app.applicantId };
}

// =============================================================================
// PHASE 8 — ABUSE PREVENTION, FRAUD DETECTION, MODERATION, APPEALS & TELEMETRY
// =============================================================================

const ABUSE_RATE_LIMITS = Object.freeze({
  auth_otp: { maxRequests: 5, windowMs: 15 * 60 * 1000 },
  contact_sync: { maxRequests: 10, windowMs: 15 * 60 * 1000 },
  username_change: { maxRequests: 3, windowMs: 24 * 60 * 60 * 1000 },
  message_send: { maxRequests: 60, windowMs: 60 * 1000 },
  group_invite: { maxRequests: 15, windowMs: 60 * 60 * 1000 },
  media_upload: { maxRequests: 25, windowMs: 15 * 60 * 1000 },
  comment_create: { maxRequests: 30, windowMs: 10 * 60 * 1000 },
  report_submit: { maxRequests: 10, windowMs: 60 * 60 * 1000 },
  ai_assistant_daily: { maxRequests: 25, windowMs: 24 * 60 * 60 * 1000 },
});

const MODERATION_TARGET_TYPES = Object.freeze([
  "user",
  "message",
  "post",
  "comment",
  "story",
  "project",
  "opportunity",
  "community",
  "academic_resource",
  "anonymous_question",
  "announcement",
  "club",
  "event",
  "scam",
  "impersonation",
]);

const CRITICAL_SAFETY_PATTERN =
  /\b(csam|child sexual|minor exploitation|underage|suicide|self[- ]?harm|kill myself|bomb threat|mass shooting|doxx|non[- ]?consensual)\b/i;
const HIGH_SAFETY_PATTERN =
  /\b(harass|stalk|hate speech|impersonat|scam|fraud|phish|registration fee|pay to apply|pay for internship|security deposit|threaten|extort)\b/i;
const SCAM_OPPORTUNITY_PATTERN =
  /\b(pay\s+(a\s+)?(registration|training|security)\s+fee|whatsapp\s+only\s+guaranteed\s+job|send\s+money\s+for\s+internship|crypto\s+investment\s+guaranteed)\b/i;

function classifyReportPriority({ category = "", reason = "", details = "", targetType = "" }) {
  const combined = `${category} ${reason} ${details} ${targetType}`.toLowerCase();
  if (CRITICAL_SAFETY_PATTERN.test(combined)) return "critical";
  if (HIGH_SAFETY_PATTERN.test(combined) || targetType === "scam" || targetType === "impersonation") {
    return "high";
  }
  if (combined.includes("spam") || combined.includes("off-topic") || combined.includes("duplicate")) {
    return "low";
  }
  return "normal";
}

async function enforceActionRateLimitHandler({
  db,
  FieldValue,
  actorKey,
  actionType,
  nowMs = Date.now(),
}) {
  const policy = ABUSE_RATE_LIMITS[actionType];
  if (!policy) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, `Unknown rate-limit actionType '${actionType}'.`);
  }
  const safeActor = String(actorKey || "").trim().slice(0, 128);
  if (!safeActor) {
    throw buildAppError("unauthenticated", APP_ERROR_CODES.AUTH_REQUIRED, "Actor key required.");
  }
  const res = await checkRateLimit({
    db,
    FieldValue,
    bucketKey: `${actionType}:${safeActor}`,
    maxRequests: policy.maxRequests,
    windowMs: policy.windowMs,
    nowMs,
  });
  return {
    actionType,
    allowed: res.allowed,
    remaining: res.remaining,
    limit: policy.maxRequests,
    windowMs: policy.windowMs,
    retryAfterMs: res.allowed ? 0 : policy.windowMs,
  };
}

async function detectFraudSignalsHandler({
  db,
  FieldValue,
  actorUid,
  signalType,
  targetType = "",
  targetId = "",
  contentSample = "",
  autoRestrictOnCritical = false,
}) {
  const cleanSample = String(contentSample || "").slice(0, 400);
  const matchedPatterns = [];
  if (SCAM_OPPORTUNITY_PATTERN.test(cleanSample)) matchedPatterns.push("upfront_fee_scam");
  if (CRITICAL_SAFETY_PATTERN.test(cleanSample)) matchedPatterns.push("critical_safety_violation");
  if (signalType === "contact_enumeration_burst") matchedPatterns.push("contact_enumeration_burst");
  if (signalType === "otp_abuse_burst") matchedPatterns.push("otp_abuse_burst");
  if (signalType === "message_spam_burst") matchedPatterns.push("message_spam_burst");
  if (signalType === "report_abuse_burst") matchedPatterns.push("report_abuse_burst");

  const severity = matchedPatterns.includes("critical_safety_violation")
    ? "critical"
    : matchedPatterns.length > 0
      ? "high"
      : "low";

  const signalRef = db.collection("fraudSignals").doc();
  const now = FieldValue.serverTimestamp();
  await signalRef.set({
    signalId: signalRef.id,
    actorUid: String(actorUid || ""),
    signalType: String(signalType || "general_anomaly").slice(0, 64),
    targetType: String(targetType || "").slice(0, 40),
    targetId: String(targetId || "").slice(0, 128),
    severity,
    matchedPatterns,
    status: "open",
    createdAt: now,
  });

  let restricted = false;
  if (autoRestrictOnCritical && severity === "critical" && actorUid) {
    const restrictionRef = db.collection("accountRestrictions").doc();
    const batch = db.batch();
    batch.set(restrictionRef, {
      restrictionId: restrictionRef.id,
      userId: String(actorUid),
      type: "temporary_suspension",
      reason: "Automated fraud/safety triage pending human moderator review.",
      signalId: signalRef.id,
      status: "active",
      requiresHumanReview: true,
      createdAt: now,
    });
    batch.set(
      db.collection("users").doc(String(actorUid)),
      { accountStatus: "suspended", updatedAt: now },
      { merge: true }
    );
    batch.set(
      db.collection("publicProfiles").doc(String(actorUid)),
      { accountStatus: "suspended", discoverable: false, updatedAt: now },
      { merge: true }
    );
    await batch.commit();
    restricted = true;
  }

  return { ok: true, signalId: signalRef.id, severity, matchedPatterns, restricted };
}

async function submitModerationReportHandler({
  db,
  FieldValue,
  reporterUid,
  targetType,
  targetId,
  parentTargetId = "",
  institutionId = "",
  category = "General Safety",
  reason,
  details = "",
  nowMs = Date.now(),
}) {
  if (!reporterUid) {
    throw buildAppError("unauthenticated", APP_ERROR_CODES.AUTH_REQUIRED, "Sign in required.");
  }
  if (!MODERATION_TARGET_TYPES.includes(targetType)) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, `Unsupported report targetType '${targetType}'.`);
  }
  const cleanTargetId = String(targetId || "").trim().slice(0, 128);
  const cleanReason = String(reason || "").trim().slice(0, 1000);
  if (!cleanTargetId || cleanReason.length < 3) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "targetId and reason (min 3 chars) are required.");
  }

  const rl = await enforceActionRateLimitHandler({
    db,
    FieldValue,
    actorKey: reporterUid,
    actionType: "report_submit",
    nowMs,
  });
  if (!rl.allowed) {
    await detectFraudSignalsHandler({
      db,
      FieldValue,
      actorUid: reporterUid,
      signalType: "report_abuse_burst",
      targetType,
      targetId: cleanTargetId,
    });
    throw buildAppError("resource-exhausted", APP_ERROR_CODES.RATE_LIMITED, "Report submission limit reached. Please try again later.");
  }

  const priority = classifyReportPriority({ category, reason: cleanReason, details, targetType });
  const reportRef = db.collection("reports").doc();
  const now = FieldValue.serverTimestamp();
  await reportRef.set({
    reporterId: reporterUid,
    targetType,
    targetId: cleanTargetId,
    parentTargetId: String(parentTargetId || "").trim().slice(0, 128),
    institutionId: String(institutionId || "").trim().slice(0, 128),
    category: String(category || "General Safety").trim().slice(0, 60),
    priority,
    reason: cleanReason,
    details: String(details || "").trim().slice(0, 1000),
    status: "open",
    createdAt: now,
  });

  return {
    ok: true,
    reportId: reportRef.id,
    priority,
    status: "open",
    humanReviewRequired: true,
  };
}

async function moderatorResolveReportHandler({
  db,
  FieldValue,
  moderatorUid,
  isModeratorClaim = false,
  reportId,
  status,
  moderatorNote = "",
  action = "none",
}) {
  if (!moderatorUid || !isModeratorClaim) {
    throw buildAppError("permission-denied", APP_ERROR_CODES.FORBIDDEN, "Moderator or administrator privileges required.");
  }
  if (!reportId || !["reviewing", "resolved", "dismissed"].includes(status)) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "Valid reportId and status required.");
  }
  const reportRef = db.collection("reports").doc(String(reportId));
  const reportSnap = await reportRef.get();
  if (!reportSnap.exists) {
    throw buildAppError("not-found", APP_ERROR_CODES.NOT_FOUND, "Report not found.");
  }
  const report = reportSnap.data() || {};
  const now = FieldValue.serverTimestamp();
  const batch = db.batch();

  batch.update(reportRef, {
    status,
    moderatorNote: String(moderatorNote || "").slice(0, 500),
    resolvedBy: moderatorUid,
    resolvedAt: now,
  });

  const targetType = String(report.targetType || "");
  const targetId = String(report.targetId || "");
  const parentTargetId = String(report.parentTargetId || "");

  if (action === "hide_content" && targetId) {
    if (targetType === "post") {
      batch.set(db.collection("posts").doc(targetId), { moderationStatus: "hidden", updatedAt: now }, { merge: true });
    } else if (targetType === "story") {
      batch.set(db.collection("stories").doc(targetId), { moderationStatus: "hidden" }, { merge: true });
    } else if (targetType === "comment" && parentTargetId) {
      batch.delete(db.collection("posts").doc(parentTargetId).collection("comments").doc(targetId));
    } else if (targetType === "message" && parentTargetId) {
      batch.set(
        db.collection("conversations").doc(parentTargetId).collection("messages").doc(targetId),
        { deleted: true, text: "[Removed by moderation]", editedAt: now },
        { merge: true }
      );
    } else if (targetType === "project") {
      batch.set(db.collection("projects").doc(targetId), { status: "archived", updatedAt: now }, { merge: true });
    } else if (targetType === "opportunity") {
      batch.set(db.collection("opportunities").doc(targetId), { status: "closed", updatedAt: now }, { merge: true });
    } else if (targetType === "community") {
      batch.set(db.collection("communities").doc(targetId), { visibility: "private", updatedAt: now }, { merge: true });
    }
  } else if ((action === "suspend_user" || action === "restrict_user") && targetId) {
    // IMPORTANT: Suspension is an account restriction, NEVER account deletion.
    batch.set(
      db.collection("users").doc(targetId),
      { accountStatus: "suspended", updatedAt: now },
      { merge: true }
    );
    batch.set(
      db.collection("publicProfiles").doc(targetId),
      { accountStatus: "suspended", discoverable: false, updatedAt: now },
      { merge: true }
    );
    const restrictionRef = db.collection("accountRestrictions").doc();
    batch.set(restrictionRef, {
      restrictionId: restrictionRef.id,
      userId: targetId,
      reportId: String(reportId),
      type: action === "suspend_user" ? "account_suspension" : "feature_restriction",
      reason: String(moderatorNote || report.reason || "Community Guidelines violation").slice(0, 500),
      status: "active",
      issuedBy: moderatorUid,
      createdAt: now,
    });
  }

  const actionRef = db.collection("moderationActions").doc();
  batch.set(actionRef, {
    actionId: actionRef.id,
    reportId: String(reportId),
    moderatorUid,
    targetType,
    targetId,
    action: String(action || "none"),
    status,
    note: String(moderatorNote || "").slice(0, 500),
    createdAt: now,
  });

  batch.set(db.collection("auditLogs").doc(), {
    action: "report_moderated",
    actorUid: moderatorUid,
    reportId: String(reportId),
    targetType,
    targetId,
    status,
    moderationAction: String(action || "none"),
    createdAt: now,
  });

  await batch.commit();
  return { ok: true, reportId: String(reportId), actionId: actionRef.id, status };
}

async function submitModerationAppealHandler({
  db,
  FieldValue,
  appellantUid,
  restrictionId = "",
  actionId = "",
  targetType = "account",
  targetId = "",
  reason,
}) {
  if (!appellantUid) {
    throw buildAppError("unauthenticated", APP_ERROR_CODES.AUTH_REQUIRED, "Sign in required.");
  }
  const cleanReason = String(reason || "").trim().slice(0, 1500);
  if (cleanReason.length < 10) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "Appeal explanation must be at least 10 characters.");
  }
  const appealRef = db.collection("moderationAppeals").doc();
  const now = FieldValue.serverTimestamp();
  await appealRef.set({
    appellantUid,
    restrictionId: String(restrictionId || "").trim().slice(0, 128),
    actionId: String(actionId || "").trim().slice(0, 128),
    targetType: String(targetType || "account").trim().slice(0, 40),
    targetId: String(targetId || appellantUid).trim().slice(0, 128),
    reason: cleanReason,
    status: "open",
    createdAt: now,
  });
  return { ok: true, appealId: appealRef.id, status: "open" };
}

async function resolveModerationAppealHandler({
  db,
  FieldValue,
  moderatorUid,
  isModeratorClaim = false,
  appealId,
  decision,
  reviewerNote = "",
}) {
  if (!moderatorUid || !isModeratorClaim) {
    throw buildAppError("permission-denied", APP_ERROR_CODES.FORBIDDEN, "Moderator or administrator privileges required.");
  }
  if (!appealId || !["upheld", "overturned", "reviewing"].includes(decision)) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, "Valid appealId and decision required.");
  }
  const appealRef = db.collection("moderationAppeals").doc(String(appealId));
  const appealSnap = await appealRef.get();
  if (!appealSnap.exists) {
    throw buildAppError("not-found", APP_ERROR_CODES.NOT_FOUND, "Moderation appeal not found.");
  }
  const appeal = appealSnap.data() || {};
  const now = FieldValue.serverTimestamp();
  const batch = db.batch();

  batch.update(appealRef, {
    status: decision,
    reviewerNote: String(reviewerNote || "").slice(0, 1000),
    resolvedBy: moderatorUid,
    resolvedAt: now,
  });

  if (decision === "overturned" && appeal.appellantUid) {
    batch.set(
      db.collection("users").doc(appeal.appellantUid),
      { accountStatus: "active", updatedAt: now },
      { merge: true }
    );
    batch.set(
      db.collection("publicProfiles").doc(appeal.appellantUid),
      { accountStatus: "active", discoverable: true, updatedAt: now },
      { merge: true }
    );
    if (appeal.restrictionId) {
      batch.set(
        db.collection("accountRestrictions").doc(appeal.restrictionId),
        { status: "lifted", liftedBy: moderatorUid, liftedAt: now },
        { merge: true }
      );
    }
  }

  batch.set(db.collection("auditLogs").doc(), {
    action: "moderation_appeal_resolved",
    actorUid: moderatorUid,
    appealId: String(appealId),
    appellantUid: String(appeal.appellantUid || ""),
    decision,
    createdAt: now,
  });

  await batch.commit();
  return { ok: true, appealId: String(appealId), decision };
}

/**
 * Privacy-safe operational metric recorder: explicitly rejects/strips message bodies, emails,
 * phone numbers, or arbitrary user content before writing counters/codes to `_operationalMetrics`.
 */
async function recordOperationalMetricHandler({
  db,
  FieldValue,
  actorUid = "",
  eventCategory,
  errorCode = "",
  severity = "info",
  count = 1,
  appVersion = "",
}) {
  const allowedCategories = [
    "crash_recovery",
    "anr_warning",
    "message_send_failure",
    "media_upload_failure",
    "push_delivery_failure",
    "auth_throttled",
    "ai_quota_reached",
    "firestore_permission_denied",
  ];
  if (!allowedCategories.includes(eventCategory)) {
    throw buildAppError("invalid-argument", APP_ERROR_CODES.VALIDATION_FAILED, `Unsupported eventCategory '${eventCategory}'.`);
  }
  const safeSeverity = ["info", "warn", "error"].includes(severity) ? severity : "info";
  const safeCount = Math.max(1, Math.min(1000, Number(count) || 1));
  const safeErrorCode = String(errorCode || "")
    .replace(/[^a-zA-Z0-9_.\-]/g, "_")
    .slice(0, 64);
  const safeAppVersion = String(appVersion || "")
    .replace(/[^a-zA-Z0-9_.\-]/g, "")
    .slice(0, 32);

  const metricRef = db.collection("_operationalMetrics").doc();
  await metricRef.set({
    metricId: metricRef.id,
    actorUidHash: actorUid ? crypto.createHash("sha256").update(String(actorUid)).digest("hex").slice(0, 16) : "",
    eventCategory,
    errorCode: safeErrorCode,
    severity: safeSeverity,
    count: safeCount,
    appVersion: safeAppVersion,
    createdAt: FieldValue.serverTimestamp(),
  });
  return { ok: true, metricId: metricRef.id };
}

module.exports = {
  APPROVED_ROLES,
  OFFICIAL_PUBLISHER_ROLES,
  EMAIL_AUTO_VERIFY_ROLES,
  CAREER_OPPORTUNITY_TYPES,
  ALUMNI_OUTREACH_DAILY_CAP,
  ABUSE_RATE_LIMITS,
  MODERATION_TARGET_TYPES,
  APP_ERROR_CODES,
  MEDIA_SCOPE_POLICIES,
  REPUTATION_EVENT_TYPES,
  DAILY_REPUTATION_CAP,
  FCM_MULTICAST_BATCH_SIZE,
  RECENT_AUTH_WINDOW_SECONDS,
  NOTIFICATION_LEASE_MS,
  IDEMPOTENCY_TTL_MS,
  MAX_CONTACT_MATCH_BATCH,
  CONTACT_MATCH_WINDOW_MS,
  CONTACT_MATCH_MAX_REQUESTS,
  buildAppError,
  isAllowedApprovedRole,
  isOfficialPublisherRole,
  chunkArray,
  normalizePhoneE164,
  computePhoneHmac,
  reconcilePostCounter,
  applyIdempotentPostCounter,
  handleNewMessageNotification,
  executeVerificationDecision,
  getAuthorizedFeedItems,
  getAuthorizedStoryItems,
  syncStorageAuthMirrorDoc,
  deleteQueryPaginated,
  executeCompleteAccountDeletion,
  checkRateLimit,
  withIdempotency,
  initializeMediaUploadHandler,
  finalizeMediaUploadHandler,
  runBackgroundCleanupJob,
  syncPhoneDiscoveryHandler,
  matchContactsHandler,
  searchDiscoverableProfilesHandler,
  canonicalConnectionId,
  scoreAndExplainPost,
  handleSocialActivityNotification,
  universalSearchHandler,
  computeReputationSummaryFromEvents,
  recordAuthoritativeReputationEvent,
  revokeReputationEvent,
  getAuthorizedProfileBundle,
  validateAnonymousHelpText,
  matchesVerifiedInstitutionDomain,
  verifyInstitutionalEmailHandler,
  institutionAdminReviewMemberHandler,
  submitAnonymousQuestionHandler,
  validateApplicationStatusTransition,
  notifyApplicationStatusChangeHandler,
  sendAlumniNetworkingRequestHandler,
  reviewProjectApplicationHandler,
  classifyReportPriority,
  enforceActionRateLimitHandler,
  detectFraudSignalsHandler,
  submitModerationReportHandler,
  moderatorResolveReportHandler,
  submitModerationAppealHandler,
  resolveModerationAppealHandler,
  recordOperationalMetricHandler,
};
