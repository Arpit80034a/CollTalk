package com.example.data.repository

import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.AccountRestrictionDoc
import com.example.data.model.ModerationAppealDoc
import com.example.data.model.ModerationReportDoc
import com.example.data.model.ReportPriority
import com.example.data.model.ReportTargetType
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Authoritative Safety, Reporting, Appeals, and Human Moderator Queue repository.
 * Targets the canonical CollTalk named Firestore database and enforces reporter identity privacy
 * and server-verified moderator custom claims.
 */
class SafetyModerationRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
) {
    private val functions: FirebaseFunctions?
        get() = runCatching { FirebaseFunctions.getInstance() }.getOrNull()

    suspend fun hasModeratorPrivileges(): Boolean {
        val user = auth.currentUser ?: return false
        return runCatching {
            val token = user.getIdToken(false).await()
            val claims = token.claims
            claims["moderator"] == true || claims["admin"] == true
        }.getOrDefault(false)
    }

    suspend fun submitReport(
        targetType: ReportTargetType,
        targetId: String,
        parentTargetId: String = "",
        institutionId: String = "",
        category: String,
        reason: String,
        details: String = "",
    ): Result<Pair<String, ReportPriority>> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Sign in required."))
        val cleanTarget = targetId.trim().take(128)
        val cleanReason = reason.trim().take(1000)
        val cleanDetails = details.trim().take(1000)
        if (cleanTarget.isEmpty() || cleanReason.length < 3) {
            return Result.failure(IllegalArgumentException("Please provide a valid target and reason (at least 3 characters)."))
        }

        val priority = ReportPriority.classify(category, cleanReason, cleanDetails, targetType)

        // Prefer trusted backend callable (rate-limited + fraud-triage aware); fall back to strict Firestore rules create
        val callableRes = runCatching {
            val payload = hashMapOf(
                "targetType" to targetType.wireValue,
                "targetId" to cleanTarget,
                "parentTargetId" to parentTargetId.trim().take(128),
                "institutionId" to institutionId.trim().take(128),
                "category" to category.trim().take(60),
                "reason" to cleanReason,
                "details" to cleanDetails,
            )
            val data = functions?.getHttpsCallable("submitModerationReport")?.call(payload)?.await()?.getData() as? Map<*, *>
            val reportId = data?.get("reportId") as? String
            val serverPriority = (data?.get("priority") as? String)?.let { ReportPriority.fromWire(it) } ?: priority
            if (!reportId.isNullOrBlank()) reportId to serverPriority else null
        }.getOrNull()

        if (callableRes != null) {
            return Result.success(callableRes)
        }

        return try {
            val ref = db.collection("reports").document()
            val doc = hashMapOf<String, Any>(
                "reporterId" to uid,
                "targetType" to targetType.wireValue,
                "targetId" to cleanTarget,
                "parentTargetId" to parentTargetId.trim().take(128),
                "institutionId" to institutionId.trim().take(128),
                "category" to category.trim().take(60),
                "priority" to priority.wireValue,
                "reason" to cleanReason,
                "details" to cleanDetails,
                "status" to "open",
                "createdAt" to Timestamp.now(),
            )
            ref.set(doc).await()
            Result.success(ref.id to priority)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "reports")
            Result.failure(e)
        }
    }

    fun observeMyRestrictions(uid: String): Flow<List<AccountRestrictionDoc>> = callbackFlow {
        val registration = db.collection("accountRestrictions")
            .whereEqualTo("userId", uid)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(20)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snap?.documents?.map { d ->
                    AccountRestrictionDoc(
                        id = d.id,
                        userId = d.getString("userId").orEmpty(),
                        reportId = d.getString("reportId").orEmpty(),
                        type = d.getString("type").orEmpty().ifBlank { "feature_restriction" },
                        reason = d.getString("reason").orEmpty(),
                        status = d.getString("status").orEmpty().ifBlank { "active" },
                        createdAtMs = d.getTimestamp("createdAt")?.toDate()?.time ?: 0L,
                    )
                } ?: emptyList()
                trySend(list)
            }
        awaitClose { registration.remove() }
    }

    fun observeMyAppeals(uid: String): Flow<List<ModerationAppealDoc>> = callbackFlow {
        val registration = db.collection("moderationAppeals")
            .whereEqualTo("appellantUid", uid)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(20)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snap?.documents?.map { d -> parseAppeal(d.id, d.data) } ?: emptyList()
                trySend(list)
            }
        awaitClose { registration.remove() }
    }

    suspend fun submitAppeal(
        restrictionId: String = "",
        targetType: String = "account",
        targetId: String = "",
        reason: String,
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Sign in required."))
        val cleanReason = reason.trim().take(1500)
        if (cleanReason.length < 10) {
            return Result.failure(IllegalArgumentException("Please provide at least 10 characters explaining your appeal."))
        }
        return try {
            val ref = db.collection("moderationAppeals").document()
            val payload = hashMapOf<String, Any>(
                "appellantUid" to uid,
                "restrictionId" to restrictionId.trim().take(128),
                "targetType" to targetType.trim().take(40),
                "targetId" to targetId.ifBlank { uid }.take(128),
                "reason" to cleanReason,
                "status" to "open",
                "createdAt" to Timestamp.now(),
            )
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "moderationAppeals")
            Result.failure(e)
        }
    }

    fun observeModeratorReportsQueue(): Flow<List<ModerationReportDoc>> = callbackFlow {
        val registration = db.collection("reports")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(50)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val priorityRank = mapOf("critical" to 0, "high" to 1, "normal" to 2, "low" to 3)
                val list = snap?.documents?.map { d ->
                    ModerationReportDoc(
                        id = d.id,
                        reporterId = d.getString("reporterId").orEmpty(),
                        targetType = d.getString("targetType").orEmpty(),
                        targetId = d.getString("targetId").orEmpty(),
                        parentTargetId = d.getString("parentTargetId").orEmpty(),
                        institutionId = d.getString("institutionId").orEmpty(),
                        category = d.getString("category").orEmpty().ifBlank { "General Safety" },
                        priority = d.getString("priority").orEmpty().ifBlank { "normal" },
                        reason = d.getString("reason").orEmpty(),
                        details = d.getString("details").orEmpty(),
                        status = d.getString("status").orEmpty().ifBlank { "open" },
                        moderatorNote = d.getString("moderatorNote").orEmpty(),
                        createdAtMs = d.getTimestamp("createdAt")?.toDate()?.time ?: 0L,
                    )
                }?.sortedWith(
                    compareBy<ModerationReportDoc> { if (it.status == "open" || it.status == "reviewing") 0 else 1 }
                        .thenBy { priorityRank[it.priority] ?: 2 }
                        .thenByDescending { it.createdAtMs }
                ) ?: emptyList()
                trySend(list)
            }
        awaitClose { registration.remove() }
    }

    fun observeModeratorAppealsQueue(): Flow<List<ModerationAppealDoc>> = callbackFlow {
        val registration = db.collection("moderationAppeals")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(40)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snap?.documents?.map { d -> parseAppeal(d.id, d.data) } ?: emptyList()
                trySend(list)
            }
        awaitClose { registration.remove() }
    }

    suspend fun resolveReportAsModerator(
        reportId: String,
        status: String,
        action: String,
        moderatorNote: String,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Sign in required."))
        val callableOk = runCatching {
            val payload = hashMapOf(
                "reportId" to reportId,
                "status" to status,
                "action" to action,
                "moderatorNote" to moderatorNote.trim().take(500),
            )
            functions?.getHttpsCallable("moderatorResolveReport")?.call(payload)?.await()
            true
        }.getOrDefault(false)
        if (callableOk) return Result.success(Unit)

        return try {
            db.collection("reports").document(reportId).update(
                mapOf(
                    "status" to status,
                    "moderatorNote" to moderatorNote.trim().take(500),
                    "resolvedBy" to uid,
                    "resolvedAt" to Timestamp.now(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "reports/$reportId")
            Result.failure(e)
        }
    }

    suspend fun resolveAppealAsModerator(
        appealId: String,
        decision: String,
        reviewerNote: String,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Sign in required."))
        val callableOk = runCatching {
            val payload = hashMapOf(
                "appealId" to appealId,
                "decision" to decision,
                "reviewerNote" to reviewerNote.trim().take(1000),
            )
            functions?.getHttpsCallable("resolveModerationAppeal")?.call(payload)?.await()
            true
        }.getOrDefault(false)
        if (callableOk) return Result.success(Unit)

        return try {
            db.collection("moderationAppeals").document(appealId).update(
                mapOf(
                    "status" to decision,
                    "reviewerNote" to reviewerNote.trim().take(1000),
                    "resolvedBy" to uid,
                    "resolvedAt" to Timestamp.now(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "moderationAppeals/$appealId")
            Result.failure(e)
        }
    }

    private fun parseAppeal(id: String, data: Map<String, Any>?): ModerationAppealDoc =
        ModerationAppealDoc(
            id = id,
            appellantUid = data?.get("appellantUid") as? String ?: "",
            restrictionId = data?.get("restrictionId") as? String ?: "",
            actionId = data?.get("actionId") as? String ?: "",
            targetType = data?.get("targetType") as? String ?: "account",
            targetId = data?.get("targetId") as? String ?: "",
            reason = data?.get("reason") as? String ?: "",
            status = data?.get("status") as? String ?: "open",
            reviewerNote = data?.get("reviewerNote") as? String ?: "",
            createdAtMs = (data?.get("createdAt") as? Timestamp)?.toDate()?.time ?: 0L,
        )
}
