/**
 * CollTalk Trusted Firebase Cloud Functions (Gen 2)
 *
 * Hardened production backend:
 * 1. Idempotent post reaction/comment aggregate counters (_systemEvents/{eventId}).
 * 2. Active-membership, block-aware, mute-aware, privacy-aware FCM notifications with batch splitting & invalid token pruning.
 * 3. Trusted admin verification approval/rejection/revocation with allowlisted roles, scoped verifiedInstitutionId, recoverable claim sync, & stale claim revocation.
 * 4. Trusted backend discoverable profile search (filters out blocked and undiscoverable profiles server-side).
 * 5. Fail-closed, reauthenticated, paginated account deletion workflow.
 * 6. Admin institutional/career publishing and moderator report-resolution workflows.
 *
 * NOTE: Deploying Cloud Functions to Firebase Console requires the Firebase Blaze plan.
 */

const { onDocumentCreated, onDocumentWritten, onDocumentDeleted } = require("firebase-functions/v2/firestore");
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const admin = require("firebase-admin");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const {
  applyIdempotentPostCounter,
  handleNewMessageNotification,
  executeVerificationDecision,
  executeCompleteAccountDeletion,
  isOfficialPublisherRole,
} = require("./handlers");

admin.initializeApp();

// Explicitly bind to CollTalk's named Firestore database
const DATABASE_ID =
  process.env.FIRESTORE_DATABASE_ID ||
  "ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6";
const db = getFirestore(admin.app(), DATABASE_ID);
const ENFORCE_APP_CHECK = process.env.ENFORCE_APP_CHECK !== "false";

function mapToHttpsError(err) {
  const msg = String(err?.message || err);
  if (msg.startsWith("invalid-argument:")) return new HttpsError("invalid-argument", msg);
  if (msg.startsWith("not-found:")) return new HttpsError("not-found", msg);
  if (msg.startsWith("unauthenticated:")) return new HttpsError("unauthenticated", msg);
  if (msg.startsWith("failed-precondition:")) return new HttpsError("failed-precondition", msg);
  if (msg.startsWith("permission-denied:")) return new HttpsError("permission-denied", msg);
  return new HttpsError("internal", msg);
}

// =============================================================================
// 1. IDEMPOTENT AGGREGATE POST COUNTERS
// =============================================================================
exports.onPostReactionWritten = onDocumentWritten(
  { document: "posts/{postId}/reactions/{uid}", database: DATABASE_ID },
  async (event) => {
    const beforeExists = event.data?.before?.exists;
    const afterExists = event.data?.after?.exists;
    let delta = 0;
    if (!beforeExists && afterExists) delta = 1;
    else if (beforeExists && !afterExists) delta = -1;
    if (delta === 0) return;

    await applyIdempotentPostCounter({
      db,
      FieldValue,
      eventId: event.id,
      postId: event.params.postId,
      field: "reactionCount",
      delta,
    });
  }
);

exports.onPostCommentCreated = onDocumentCreated(
  { document: "posts/{postId}/comments/{commentId}", database: DATABASE_ID },
  async (event) => {
    await applyIdempotentPostCounter({
      db,
      FieldValue,
      eventId: event.id,
      postId: event.params.postId,
      field: "commentCount",
      delta: 1,
    });
  }
);

exports.onPostCommentDeleted = onDocumentDeleted(
  { document: "posts/{postId}/comments/{commentId}", database: DATABASE_ID },
  async (event) => {
    await applyIdempotentPostCounter({
      db,
      FieldValue,
      eventId: event.id,
      postId: event.params.postId,
      field: "commentCount",
      delta: -1,
    });
  }
);

// =============================================================================
// 2. ACTIVE-MEMBERSHIP, BLOCK-AWARE, PRIVACY-AWARE FCM PUSH DISPATCH
// =============================================================================
exports.onNewMessageNotify = onDocumentCreated(
  { document: "conversations/{conversationId}/messages/{messageId}", database: DATABASE_ID },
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
// 3. TRUSTED VERIFICATION REVIEW & CLAIM REVOCATION (ADMIN ONLY + APP CHECK)
// =============================================================================
exports.reviewVerificationRequest = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth || request.auth.token.admin !== true) {
      throw new HttpsError("permission-denied", "Only verified administrators can review verification requests.");
    }
    const { requestId, targetUid, decision, approvedRole, verifiedInstitutionId, reason } = request.data || {};
    try {
      return await executeVerificationDecision({
        db,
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
// 4. TRUSTED DISCOVERABLE PROFILE SEARCH (SERVER-SIDE BLOCK & PRIVACY FILTERING)
// =============================================================================
exports.searchDiscoverableProfiles = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in required to discover profiles.");
    }
    const callerUid = request.auth.uid;
    const rawQuery = String(request.data?.query || "").trim().toLowerCase().slice(0, 64);
    const limitCount = Math.min(Math.max(Number(request.data?.limit || 30), 1), 50);

    const [myBlocksSnap, candidatesSnap] = await Promise.all([
      db.collection("users").doc(callerUid).collection("blocks").get(),
      db
        .collection("publicProfiles")
        .where("discoverable", "==", true)
        .where("accountStatus", "==", "active")
        .limit(100)
        .get(),
    ]);

    const myBlockedSet = new Set(myBlocksSnap.docs.map((d) => d.id));
    const results = [];

    for (const doc of candidatesSnap.docs) {
      if (results.length >= limitCount) break;
      const data = doc.data() || {};
      const targetUid = data.uid || doc.id;
      if (targetUid === callerUid || myBlockedSet.has(targetUid)) continue;

      if (rawQuery.length > 0) {
        const haystack = `${data.displayName || ""} ${data.usernameLower || ""} ${data.institution || ""} ${data.department || ""}`.toLowerCase();
        if (!haystack.includes(rawQuery)) continue;
      }

      // Exclude users who have blocked the caller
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
        skills: Array.isArray(data.skills) ? data.skills.slice(0, 10) : [],
        approvedVerificationStatus: data.approvedVerificationStatus || "Unverified",
        messagingAvailability: data.messagingAvailability || "everyone",
      });
    }

    return { profiles: results };
  }
);

// =============================================================================
// 5. COMPLETE FAIL-CLOSED ACCOUNT DELETION (REAUTHENTICATED + APP CHECK)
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

// =============================================================================
// 6. ADMIN INSTITUTIONAL & CAREER MANAGEMENT WORKFLOWS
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
    const tokenInst = String(request.auth.token.verifiedInstitutionId || "");
    const tokenRole = String(request.auth.token.approvedRole || "");
    const { contentType, institutionId, payload } = request.data || {};

    if (!["announcement", "opportunity", "club"].includes(contentType) || !institutionId || !payload) {
      throw new HttpsError("invalid-argument", "Provide valid contentType, institutionId, and payload.");
    }
    const authorized =
      isAdmin ||
      (request.auth.token.verified === true &&
        tokenInst === institutionId &&
        isOfficialPublisherRole(tokenRole));
    if (!authorized) {
      throw new HttpsError("permission-denied", "Not authorized to publish official content for this institution.");
    }

    const now = FieldValue.serverTimestamp();
    const collectionMap = {
      announcement: "officialAnnouncements",
      opportunity: "opportunities",
      club: "clubs",
    };
    const docRef = db.collection(collectionMap[contentType]).doc();
    await docRef.set({
      ...payload,
      institutionId: String(institutionId),
      publisherUid: request.auth.uid,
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

// =============================================================================
// 7. MODERATION QUEUE RESOLUTION WORKFLOW
// =============================================================================
exports.moderatorResolveReport = onCall(
  { enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    if (!request.auth || (request.auth.token.moderator !== true && request.auth.token.admin !== true)) {
      throw new HttpsError("permission-denied", "Moderator or administrator privileges required.");
    }
    const { reportId, status, moderatorNote, action } = request.data || {};
    if (!reportId || !["reviewing", "resolved", "dismissed"].includes(status)) {
      throw new HttpsError("invalid-argument", "Valid reportId and status required.");
    }

    const reportRef = db.collection("reports").doc(String(reportId));
    const reportSnap = await reportRef.get();
    if (!reportSnap.exists) {
      throw new HttpsError("not-found", "Report not found.");
    }
    const report = reportSnap.data();
    const now = FieldValue.serverTimestamp();

    const batch = db.batch();
    batch.update(reportRef, {
      status,
      moderatorNote: String(moderatorNote || "").slice(0, 500),
      resolvedBy: request.auth.uid,
      resolvedAt: now,
    });

    if (action === "hide_content" && report.targetType === "post" && report.targetId) {
      batch.update(db.collection("posts").doc(report.targetId), {
        moderationStatus: "hidden",
        updatedAt: now,
      });
    } else if (action === "hide_content" && report.targetType === "story" && report.targetId) {
      batch.update(db.collection("stories").doc(report.targetId), {
        moderationStatus: "hidden",
      });
    } else if (action === "suspend_user" && report.targetType === "user" && report.targetId) {
      batch.set(
        db.collection("users").doc(report.targetId),
        { accountStatus: "suspended", updatedAt: now },
        { merge: true }
      );
      batch.set(
        db.collection("publicProfiles").doc(report.targetId),
        { accountStatus: "suspended", discoverable: false, updatedAt: now },
        { merge: true }
      );
    }

    batch.set(db.collection("auditLogs").doc(), {
      action: "report_moderated",
      actorUid: request.auth.uid,
      reportId: String(reportId),
      status,
      moderationAction: String(action || "none"),
      createdAt: now,
    });

    await batch.commit();
    return { ok: true, reportId: String(reportId), status };
  }
);
