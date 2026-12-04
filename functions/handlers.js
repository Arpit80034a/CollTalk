/**
 * Pure, testable backend handlers for CollTalk Cloud Functions.
 * Decouples business logic from Firebase Functions triggers so every critical path
 * (idempotency, notification privacy/batching/token pruning, claim revocation,
 * paginated account deletion, moderation queue) can be unit-tested deterministically.
 */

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
const RECENT_AUTH_WINDOW_SECONDS = 15 * 60; // 15 minutes for sensitive account deletion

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
 * Idempotently updates a numeric counter on a post inside a transaction.
 * Guarantees:
 * - Duplicate event IDs are processed at most once (_systemEvents/{eventId}).
 * - Out-of-order deletes never drive counters below 0 or crash when parent post is gone.
 */
async function applyIdempotentPostCounter({ db, FieldValue, eventId, postId, field, delta }) {
  if (!eventId || !postId || !["reactionCount", "commentCount"].includes(field) || delta === 0) {
    return { applied: false, reason: "invalid_or_noop" };
  }

  const markerRef = db.collection("_systemEvents").doc(String(eventId));
  const postRef = db.collection("posts").doc(String(postId));

  return db.runTransaction(async (tx) => {
    const markerSnap = await tx.get(markerRef);
    if (markerSnap.exists) {
      return { applied: false, reason: "duplicate_event" };
    }

    const postSnap = await tx.get(postRef);
    tx.set(markerRef, {
      eventId: String(eventId),
      postId: String(postId),
      field,
      delta,
      processedAt: FieldValue.serverTimestamp(),
    });

    if (!postSnap.exists) {
      return { applied: false, reason: "post_not_found" };
    }

    const currentVal = Number(postSnap.data()?.[field] || 0);
    const nextVal = Math.max(0, currentVal + delta);
    tx.update(postRef, {
      [field]: nextVal,
      updatedAt: FieldValue.serverTimestamp(),
    });
    return { applied: true, previous: currentVal, next: nextVal };
  });
}

/**
 * Dispatches FCM push notifications for a new shared message with:
 * - Event-ID idempotency
 * - Authoritative active-membership checks (conversations/{id}/members/{uid})
 * - Mutual block checks
 * - Conversation mute & notificationPreference checks
 * - Per-user hideMessagePreview privacy preference (separate batches for private vs preview body)
 * - Automatic chunking (<= 500 tokens per batch)
 * - Automatic removal of invalid/unregistered FCM device tokens
 */
async function handleNewMessageNotification({
  db,
  messaging,
  FieldValue,
  eventId,
  conversationId,
  message,
}) {
  if (!message || message.deleted === true || !eventId) {
    return { sent: 0, skipped: "deleted_or_missing" };
  }

  // Idempotency guard against duplicate trigger delivery
  const markerRef = db.collection("_systemEvents").doc(`msg_notify_${eventId}`);
  const acquired = await db.runTransaction(async (tx) => {
    const snap = await tx.get(markerRef);
    if (snap.exists) return false;
    tx.set(markerRef, {
      eventId,
      conversationId,
      processedAt: FieldValue.serverTimestamp(),
    });
    return true;
  });
  if (!acquired) {
    return { sent: 0, skipped: "duplicate_event" };
  }

  const senderId = message.senderId;
  const convRef = db.collection("conversations").doc(conversationId);
  const convSnap = await convRef.get();
  if (!convSnap.exists || convSnap.data()?.status !== "active") {
    return { sent: 0, skipped: "conversation_inactive" };
  }
  const conv = convSnap.data();

  // Authoritative active members from members subcollection (cross-checked against memberIds)
  const memberIdsSet = new Set(Array.isArray(conv.memberIds) ? conv.memberIds : []);
  const activeMembersSnap = await convRef
    .collection("members")
    .where("membershipStatus", "==", "active")
    .get();

  const senderPub = await db.collection("publicProfiles").doc(senderId).get();
  const senderName = senderPub.exists
    ? senderPub.data()?.displayName || "CollTalk Member"
    : "CollTalk Member";

  const visibleEntries = []; // { token, tokenRef }
  const privateEntries = []; // { token, tokenRef }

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

    // Conversation mute preference in user's conversationIndex
    const idxSnap = await db
      .collection("users")
      .doc(targetUid)
      .collection("conversationIndex")
      .doc(conversationId)
      .get();
    if (idxSnap.exists && idxSnap.data()?.muted === true) continue;

    // Privacy preference: hideMessagePreview
    const userSnap = await db.collection("users").doc(targetUid).get();
    const userData = userSnap.exists ? userSnap.data() || {} : {};
    if (userData.accountStatus && userData.accountStatus !== "active") continue;
    const hidePreview = userData.hideMessagePreview === true;

    const tokenSnaps = await db
      .collection("users")
      .doc(targetUid)
      .collection("deviceTokens")
      .get();

    for (const tokenDoc of tokenSnaps.docs) {
      const token = tokenDoc.data()?.token;
      if (typeof token === "string" && token.length >= 10) {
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

      // Remove invalid or unregistered tokens
      const deletions = [];
      (response.responses || []).forEach((res, idx) => {
        if (!res.success && res.error && INVALID_TOKEN_CODES.has(res.error.code)) {
          deletions.push(batchEntries[idx].tokenRef.delete());
          prunedTokens += 1;
        }
      });
      if (deletions.length > 0) {
        await Promise.allSettled(deletions);
      }
    }
  }

  await dispatchGroup(visibleEntries, false);
  await dispatchGroup(privateEntries, true);

  return {
    sent: totalSent,
    visibleRecipients: visibleEntries.length,
    privateRecipients: privateEntries.length,
    prunedTokens,
  };
}

/**
 * Approves, rejects, or revokes institutional verification with:
 * - Explicit approvedRole allowlist validation
 * - Verified institution scoping
 * - Recoverable claim synchronization (marks claimSyncPending before updating Auth claims)
 * - Clean revocation of stale approvedRole, verified, and verifiedInstitutionId claims
 */
async function executeVerificationDecision({
  db,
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

  // Synchronize Auth custom claims (explicitly stripping stale claims on reject/revoke!)
  const userRecord = await authAdmin.getUser(targetUid);
  const existingClaims = { ...(userRecord.customClaims || {}) };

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

  // Clear recovery marker once custom claims are synchronized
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
 * Deletes documents from a Firestore query in bounded batches (<= 250 docs per commit)
 * so large accounts never exceed Firestore's 500-write batch limit or memory caps.
 */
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
 * Complete, fail-closed account deletion workflow:
 * 1. Verifies recent reauthentication (unless invoked by admin).
 * 2. Deletes private Storage prefixes (fails if essential delete fails unexpectedly).
 * 3. Deletes user's subcollections in paginated batches.
 * 4. Deletes user's owned posts and stories in paginated batches.
 * 5. Removes user from active conversations & marks member doc removed.
 * 6. Releases username reservation ONLY if owned by targetUid.
 * 7. Deletes publicProfiles/{uid} and users/{uid}.
 * 8. Deletes Firebase Auth user account.
 * 9. Writes anonymized audit log entry.
 * NEVER reports ok: true if any essential cleanup step throws.
 */
async function executeCompleteAccountDeletion({
  db,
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

  const userRef = db.collection("users").doc(targetUid);
  const userSnap = await userRef.get();
  const userData = userSnap.exists ? userSnap.data() || {} : {};
  const usernameLower = String(userData.username || "").trim().toLowerCase();

  // 1. Delete user-owned private Storage files (verification docs + profile photos)
  if (storageBucket) {
    await storageBucket.deleteFiles({ prefix: `verificationDocuments/${targetUid}/`, force: false });
    await storageBucket.deleteFiles({ prefix: `profileImages/${targetUid}/`, force: false });
  }

  // 2. Paginated cleanup of user subcollections
  const subcollections = ["deviceTokens", "blocks", "conversationIndex", "savedPosts", "records"];
  let deletedSubdocs = 0;
  for (const sub of subcollections) {
    deletedSubdocs += await deleteQueryPaginated(db, userRef.collection(sub), 250);
  }

  // 3. Paginated cleanup of user-authored posts and stories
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

  // 4. Remove user from shared conversations and mark membership removed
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
    updatedConversations += 1;
  }

  // 5. Release username reservation strictly if owned by targetUid
  let usernameReleased = false;
  if (usernameLower.length >= 3) {
    const unameRef = db.collection("usernames").doc(usernameLower);
    const unameSnap = await unameRef.get();
    if (unameSnap.exists && unameSnap.data()?.uid === targetUid) {
      await unameRef.delete();
      usernameReleased = true;
    }
  }

  // 6. Delete public & private profile documents
  await db.collection("publicProfiles").doc(targetUid).delete();
  await userRef.delete();

  // 7. Delete Firebase Auth account (essential step; failure surfaces error)
  await authAdmin.deleteUser(targetUid);

  // 8. Record anonymized deletion audit event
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
}

module.exports = {
  APPROVED_ROLES,
  OFFICIAL_PUBLISHER_ROLES,
  FCM_MULTICAST_BATCH_SIZE,
  RECENT_AUTH_WINDOW_SECONDS,
  isAllowedApprovedRole,
  isOfficialPublisherRole,
  chunkArray,
  applyIdempotentPostCounter,
  handleNewMessageNotification,
  executeVerificationDecision,
  deleteQueryPaginated,
  executeCompleteAccountDeletion,
};
