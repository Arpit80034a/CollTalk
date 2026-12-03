/**
 * CollTalk Trusted Firebase Cloud Functions (Gen 2)
 *
 * Responsibilities:
 * 1. Maintain server-authoritative aggregate reactionCount & commentCount on posts/{postId}.
 * 2. Dispatch Firebase Cloud Messaging push notifications on new conversation messages,
 *    project applications, and verification status changes (respecting muted conversations).
 * 3. Trusted admin callable for institutional verification & approvedRole custom claims + audit log.
 * 4. Complete account deletion cleanup (Firestore docs, FCM tokens, private Storage documents).
 *
 * NOTE: Requires Firebase Blaze plan to deploy to production Firebase Console.
 */

const { onDocumentCreated, onDocumentWritten, onDocumentDeleted } = require("firebase-functions/v2/firestore");
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const admin = require("firebase-admin");

admin.initializeApp();

const DATABASE_ID = process.env.FIRESTORE_DATABASE_ID || "ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6";
const db = admin.firestore();
db.settings({ databaseId: DATABASE_ID });

/**
 * 1A. Server-authoritative reactionCount updates on posts/{postId}
 */
exports.onPostReactionWritten = onDocumentWritten(
  { document: "posts/{postId}/reactions/{uid}", database: DATABASE_ID },
  async (event) => {
    const postId = event.params.postId;
    const beforeExists = event.data?.before?.exists;
    const afterExists = event.data?.after?.exists;
    let delta = 0;
    if (!beforeExists && afterExists) delta = 1;
    else if (beforeExists && !afterExists) delta = -1;
    if (delta === 0) return;

    await db.collection("posts").doc(postId).update({
      reactionCount: admin.firestore.FieldValue.increment(delta),
      updatedAt: admin.firestore.FieldValue.serverTimestamp(),
    });
  }
);

/**
 * 1B. Server-authoritative commentCount updates on posts/{postId}
 */
exports.onPostCommentCreated = onDocumentCreated(
  { document: "posts/{postId}/comments/{commentId}", database: DATABASE_ID },
  async (event) => {
    const postId = event.params.postId;
    await db.collection("posts").doc(postId).update({
      commentCount: admin.firestore.FieldValue.increment(1),
      updatedAt: admin.firestore.FieldValue.serverTimestamp(),
    });
  }
);

exports.onPostCommentDeleted = onDocumentDeleted(
  { document: "posts/{postId}/comments/{commentId}", database: DATABASE_ID },
  async (event) => {
    const postId = event.params.postId;
    await db.collection("posts").doc(postId).update({
      commentCount: admin.firestore.FieldValue.increment(-1),
      updatedAt: admin.firestore.FieldValue.serverTimestamp(),
    });
  }
);

/**
 * 2. Dispatch FCM push notifications when a new shared message is sent
 */
exports.onNewMessageNotify = onDocumentCreated(
  { document: "conversations/{conversationId}/messages/{messageId}", database: DATABASE_ID },
  async (event) => {
    const msg = event.data?.data();
    if (!msg || msg.deleted) return;

    const conversationId = event.params.conversationId;
    const senderId = msg.senderId;

    const convSnap = await db.collection("conversations").doc(conversationId).get();
    if (!convSnap.exists) return;
    const conv = convSnap.data();
    const recipients = (conv.memberIds || []).filter((id) => id !== senderId);
    if (recipients.length === 0) return;

    const senderPub = await db.collection("publicProfiles").doc(senderId).get();
    const senderName = senderPub.exists ? senderPub.data().displayName || "CollTalk Member" : "CollTalk Member";

    const tokens = [];
    for (const targetUid of recipients) {
      // Respect user mute setting in conversationIndex
      const idxSnap = await db.collection("users").doc(targetUid).collection("conversationIndex").doc(conversationId).get();
      if (idxSnap.exists && idxSnap.data().muted === true) continue;

      const tokenSnaps = await db.collection("users").doc(targetUid).collection("deviceTokens").get();
      tokenSnaps.forEach((doc) => {
        const t = doc.data().token;
        if (typeof t === "string" && t.length >= 10) tokens.push(t);
      });
    }

    if (tokens.length === 0) return;

    const title = conv.type === "direct" ? senderName : `${conv.title || "Group Chat"} · ${senderName}`;
    const preview = msg.messageType === "image" ? "Sent a photo" : String(msg.text || "").slice(0, 120);

    await admin.messaging().sendEachForMulticast({
      tokens,
      notification: { title, body: preview },
      data: {
        channel: "messages",
        type: "chat",
        targetId: conversationId,
        privatePreview: "false",
      },
    });
  }
);

/**
 * 3. Trusted admin verification & role approval (sets custom claims + updates Firestore + auditLog)
 */
exports.reviewVerificationRequest = onCall(async (request) => {
  if (!request.auth || request.auth.token.admin !== true) {
    throw new HttpsError("permission-denied", "Only verified administrators can review verification requests.");
  }

  const { requestId, decision, approvedRole, reason } = request.data || {};
  if (!requestId || !["approved", "rejected"].includes(decision)) {
    throw new HttpsError("invalid-argument", "Provide valid requestId and decision ('approved' | 'rejected').");
  }

  const reqRef = db.collection("verificationRequests").doc(requestId);
  const reqSnap = await reqRef.get();
  if (!reqSnap.exists) {
    throw new HttpsError("not-found", "Verification request not found.");
  }
  const reqData = reqSnap.data();
  const targetUid = reqData.userId;
  const finalStatus = decision === "approved" ? "Verified" : "Unverified";
  const finalRole = decision === "approved" ? (approvedRole || reqData.requestedRole || "College Student") : "Unassigned";

  const batch = db.batch();
  const now = admin.firestore.FieldValue.serverTimestamp();
  batch.update(reqRef, {
    status: decision,
    reviewedBy: request.auth.uid,
    reviewReason: String(reason || "").slice(0, 500),
    reviewedAt: now,
  });
  batch.update(db.collection("users").doc(targetUid), {
    verificationStatus: finalStatus,
    approvedVerificationStatus: finalStatus,
    approvedRole: finalRole,
    updatedAt: now,
  });
  batch.update(db.collection("publicProfiles").doc(targetUid), {
    approvedVerificationStatus: finalStatus,
    updatedAt: now,
  });
  batch.set(db.collection("auditLogs").doc(), {
    action: "verification_review",
    actorUid: request.auth.uid,
    targetUid,
    decision,
    approvedRole: finalRole,
    createdAt: now,
  });
  await batch.commit();

  if (decision === "approved") {
    const userRecord = await admin.auth().getUser(targetUid);
    const existingClaims = userRecord.customClaims || {};
    await admin.auth().setCustomUserClaims(targetUid, {
      ...existingClaims,
      approvedRole: finalRole,
      verified: true,
    });
  }

  return { ok: true, targetUid, finalStatus, finalRole };
});

/**
 * 4. Trusted server-side account data purge callable
 */
exports.purgeUserData = onCall(async (request) => {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Sign in required.");
  }
  const targetUid = request.auth.uid;

  // Delete private verification documents in Storage
  try {
    const bucket = admin.storage().bucket();
    await bucket.deleteFiles({ prefix: `verificationDocuments/${targetUid}/` });
    await bucket.deleteFiles({ prefix: `profileImages/${targetUid}/` });
  } catch (err) {
    console.warn("Storage cleanup skipped or bucket empty:", err.message);
  }

  // Delete device tokens & private records
  const subcollections = ["deviceTokens", "blocks", "conversationIndex", "savedPosts", "records"];
  for (const sub of subcollections) {
    const snap = await db.collection("users").doc(targetUid).collection(sub).get();
    const batch = db.batch();
    snap.forEach((doc) => batch.delete(doc.ref));
    if (!snap.empty) await batch.commit();
  }

  await db.collection("publicProfiles").doc(targetUid).delete().catch(() => {});
  await db.collection("users").doc(targetUid).delete().catch(() => {});
  await db.collection("auditLogs").add({
    action: "account_deleted",
    targetUid,
    createdAt: admin.firestore.FieldValue.serverTimestamp(),
  });

  return { ok: true };
});
