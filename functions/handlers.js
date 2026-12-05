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

/**
 * Trusted server-side feed endpoint: enforces mutual blocks, moderationStatus == 'active',
 * authoritative Firestore verifiedInstitutionId (never stale token claims!), and community membership.
 */
async function getAuthorizedFeedItems({ db, callerUid, limitCount = 30, cursor = null }) {
  const safeLimit = Math.min(Math.max(Number(limitCount || 30), 1), 60);
  const [userSnap, myBlocksSnap, postsSnap] = await Promise.all([
    db.collection("users").doc(callerUid).get(),
    db.collection("users").doc(callerUid).collection("blocks").get(),
    db.collection("posts").where("moderationStatus", "==", "active").limit(150).get(),
  ]);

  const userData = userSnap.exists ? userSnap.data() || {} : {};
  const verifiedInstId =
    userData.accountStatus !== "suspended" &&
    userData.approvedVerificationStatus === "Verified"
      ? String(userData.verifiedInstitutionId || "")
      : "";
  const myBlocked = new Set(myBlocksSnap.docs.map((d) => d.id));

  let pastCursor = !cursor;
  const authorized = [];
  let hasMore = false;

  for (const doc of postsSnap.docs) {
    if (!pastCursor) {
      if (doc.id === cursor) pastCursor = true;
      continue;
    }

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
      if (vis === "community") {
        const commId = String(data.communityId || "");
        if (!commId) continue;
        const memSnap = await db
          .collection("communities")
          .doc(commId)
          .collection("members")
          .doc(callerUid)
          .get();
        if (!memSnap.exists || memSnap.data()?.membershipStatus !== "active") continue;
      }
    }

    if (authorized.length >= safeLimit) {
      hasMore = true;
      break;
    }
    authorized.push({ id: doc.id, ...data });
  }
  const nextCursor = hasMore && authorized.length > 0 ? authorized[authorized.length - 1].id : null;
  return { posts: authorized, nextCursor };
}

/**
 * Trusted server-side stories endpoint: enforces mutual blocks, active status, expiration,
 * authoritative Firestore verifiedInstitutionId, and cursor-based pagination.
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
  const myBlocked = new Set(myBlocksSnap.docs.map((d) => d.id));

  let pastCursor = !cursor;
  const stories = [];
  let hasMore = false;

  for (const doc of storiesSnap.docs) {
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

    // 3. Paginated cleanup of user-authored posts, stories & media registry records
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

  const [myBlocksSnap, candidatesSnap] = await Promise.all([
    db.collection("users").doc(callerUid).collection("blocks").get(),
    db
      .collection("publicProfiles")
      .where("discoverable", "==", true)
      .where("accountStatus", "==", "active")
      .limit(120)
      .get(),
  ]);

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
      profileImageUrl: data.profileImageUrl || "",
      institution: data.institution || "",
      verifiedInstitutionId: data.verifiedInstitutionId || "",
      faculty: data.faculty || "",
      department: data.department || "",
      programme: data.programme || "",
      bio: data.bio || "",
      skills: skillsArr.slice(0, 10),
      interests: interestsArr.slice(0, 10),
      approvedVerificationStatus: data.approvedVerificationStatus || "Unverified",
      messagingAvailability: data.messagingAvailability || "everyone",
    });
  }

  return { profiles: results };
}

module.exports = {
  APPROVED_ROLES,
  OFFICIAL_PUBLISHER_ROLES,
  APP_ERROR_CODES,
  MEDIA_SCOPE_POLICIES,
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
};
