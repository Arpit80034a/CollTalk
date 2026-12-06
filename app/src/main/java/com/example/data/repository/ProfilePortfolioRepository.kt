package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.*
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.functions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Dedicated Phase 5 repository for:
 * - Academic Portfolio CRUD (`portfolioItems/{itemId}`) across all 10 item types
 * - Contribution-based Academic Reputation observation (`reputationSummary/{uid}` & `reputationEvents`)
 * - Privacy-enforced Authorized Profile Bundle loading (Cloud Function primary + direct rules-enforced fallback)
 * - Guidance & Mentorship requests (`mentorshipRequests/{requestId}`)
 */
class ProfilePortfolioRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val functions: FirebaseFunctions = Firebase.functions("us-central1")
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Sign in required.")

    fun observeMyPortfolioItems(userId: String): Flow<List<PortfolioItemDoc>> = flow {
        val uid = requireUid()
        check(uid == userId) { "Session user mismatch" }
        emitAll(
            db.collection("portfolioItems")
                .whereEqualTo("userId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(PortfolioItemDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { (it.updatedAt ?: it.createdAt)?.seconds ?: 0L }
                }
                .catch { emit(emptyList()) }
        )
    }

    fun observeMyReputationSummary(userId: String): Flow<ReputationSummaryDoc> = flow {
        val uid = requireUid()
        check(uid == userId) { "Session user mismatch" }
        emitAll(
            db.collection("reputationSummary")
                .document(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(ReputationSummaryDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?: ReputationSummaryDoc(id = uid, userId = uid)
                    } else {
                        ReputationSummaryDoc(id = uid, userId = uid)
                    }
                }
                .catch { emit(ReputationSummaryDoc(id = uid, userId = uid)) }
        )
    }

    fun observeMyReputationEvents(userId: String): Flow<List<ReputationEventDoc>> = flow {
        val uid = requireUid()
        check(uid == userId) { "Session user mismatch" }
        emitAll(
            db.collection("reputationEvents")
                .whereEqualTo("userId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ReputationEventDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.status != "revoked" }
                        .sortedByDescending { it.createdAtMs.takeIf { ms -> ms > 0L } ?: (it.createdAt?.seconds ?: 0L) * 1000L }
                }
                .catch { emit(emptyList()) }
        )
    }

    /**
     * Creates or updates a user-owned academic portfolio item.
     * Clients may only write `self_reported` or `pending_verification`; `verified` is strictly
     * enforced server-side in Firestore rules and Cloud Functions.
     */
    suspend fun upsertPortfolioItem(
        existingItemId: String? = null,
        itemType: PortfolioItemType,
        title: String,
        description: String,
        organization: String,
        institutionId: String = "",
        startDate: String,
        endDate: String,
        ongoing: Boolean,
        mediaUrls: List<String>,
        mediaStoragePaths: List<String>,
        externalLinks: List<String>,
        visibility: String,
        requestVerification: Boolean
    ): Result<String> {
        return try {
            val uid = requireUid()
            val cleanedLinks = externalLinks.map { it.trim() }.filter { it.isNotBlank() }.take(5)
            val validationError = ProfileValidation.validatePortfolioItem(title, description, cleanedLinks)
            if (validationError != null) {
                return Result.failure(IllegalArgumentException(validationError))
            }
            val safeVisibility = if (visibility in listOf("public", "institution", "connections", "private")) {
                visibility
            } else "public"
            val itemId = existingItemId?.takeIf { it.isNotBlank() }
                ?: "pf_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
            val ref = db.collection("portfolioItems").document(itemId)
            val now = FieldValue.serverTimestamp()

            val existingSnap = if (existingItemId != null) ref.get().await() else null
            val currentVerificationState = existingSnap?.getString("verificationState") ?: "self_reported"
            val nextVerificationState = when {
                currentVerificationState == "verified" -> "verified"
                requestVerification -> "pending_verification"
                else -> "self_reported"
            }

            if (existingSnap == null || !existingSnap.exists()) {
                val payload = mapOf(
                    "itemId" to itemId,
                    "userId" to uid,
                    "itemType" to itemType.wireKey,
                    "title" to title.trim().take(140),
                    "description" to description.trim().take(2000),
                    "organization" to organization.trim().take(120),
                    "institutionId" to institutionId.trim().take(64),
                    "startDate" to startDate.trim().take(32),
                    "endDate" to if (ongoing) "" else endDate.trim().take(32),
                    "ongoing" to ongoing,
                    "mediaUrls" to mediaUrls.filter { ProfileValidation.isSafeHttpsUrl(it) }.take(5),
                    "mediaStoragePaths" to mediaStoragePaths.filter { it.isNotBlank() }.take(5),
                    "externalLinks" to cleanedLinks,
                    "verificationState" to if (requestVerification) "pending_verification" else "self_reported",
                    "visibility" to safeVisibility,
                    "createdAt" to now,
                    "updatedAt" to now
                )
                ref.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "itemType" to itemType.wireKey,
                    "title" to title.trim().take(140),
                    "description" to description.trim().take(2000),
                    "organization" to organization.trim().take(120),
                    "institutionId" to institutionId.trim().take(64),
                    "startDate" to startDate.trim().take(32),
                    "endDate" to if (ongoing) "" else endDate.trim().take(32),
                    "ongoing" to ongoing,
                    "mediaUrls" to mediaUrls.filter { ProfileValidation.isSafeHttpsUrl(it) }.take(5),
                    "mediaStoragePaths" to mediaStoragePaths.filter { it.isNotBlank() }.take(5),
                    "externalLinks" to cleanedLinks,
                    "visibility" to safeVisibility,
                    "updatedAt" to now
                )
                if (currentVerificationState != "verified") {
                    updates["verificationState"] = nextVerificationState
                }
                ref.update(updates).await()
            }
            Result.success(itemId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deletePortfolioItem(itemId: String): Result<Unit> {
        return try {
            requireUid()
            db.collection("portfolioItems").document(itemId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Submits a genuine Guidance or Mentorship request into `mentorshipRequests/{requestId}`.
     */
    suspend fun submitGuidanceOrMentorshipRequest(
        mentorUid: String,
        mentorName: String,
        requestType: String, // "guidance" | "mentorship"
        topic: String,
        message: String
    ): Result<String> {
        return try {
            val uid = requireUid()
            if (mentorUid.isBlank() || mentorUid == uid) {
                return Result.failure(IllegalArgumentException("Choose another CollTalk member."))
            }
            val safeTopic = topic.trim()
            val safeMessage = message.trim()
            if (safeTopic.length < 3) {
                return Result.failure(IllegalArgumentException("Please enter a brief topic (at least 3 characters)."))
            }
            val safeType = if (requestType == "mentorship") "mentorship" else "guidance"
            val reqId = "mreq_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val now = FieldValue.serverTimestamp()
            db.collection("mentorshipRequests").document(reqId).set(
                mapOf(
                    "requestId" to reqId,
                    "requesterUid" to uid,
                    "mentorUid" to mentorUid,
                    "mentorName" to mentorName.trim().take(100),
                    "requestType" to safeType,
                    "topic" to safeTopic.take(160),
                    "message" to safeMessage.take(1000),
                    "status" to "pending",
                    "createdAt" to now,
                    "updatedAt" to now
                )
            ).await()
            Result.success(reqId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Loads another user's authorized profile bundle (profile info, portfolio items, verified achievements,
     * posts, contribution reputation, and privacy-respecting metrics).
     * Prefers the server-side `getAuthorizedProfileBundle` Cloud Function; gracefully falls back to
     * Firestore-rules-enforced direct reads if Cloud Functions are not yet deployed on Spark.
     */
    suspend fun loadAuthorizedProfileBundle(targetUid: String): Result<AuthorizedProfileBundle> {
        return try {
            val callerUid = requireUid()
            if (targetUid.isBlank()) {
                return Result.failure(IllegalArgumentException("Invalid profile ID."))
            }

            // 1. Try trusted backend callable first
            val cloudAttempt = runCatching {
                val res = functions.getHttpsCallable("getAuthorizedProfileBundle")
                    .call(hashMapOf("targetUid" to targetUid))
                    .await()
                parseBundleFromCallable(res.getData(), targetUid)
            }.getOrNull()

            if (cloudAttempt != null) {
                return Result.success(cloudAttempt)
            }

            // 2. Direct Firestore fallback strictly bound by firestore.rules
            val isSelf = callerUid == targetUid
            val pubSnap = db.collection("publicProfiles").document(targetUid).get().await()
            if (!pubSnap.exists()) {
                return Result.failure(IllegalStateException("This profile is private or no longer available."))
            }
            val pub = pubSnap.toObject(PublicProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.copy(id = pubSnap.id, uid = targetUid)
                ?: return Result.failure(IllegalStateException("Profile could not be loaded."))

            val callerSnap = runCatching { db.collection("users").document(callerUid).get().await() }.getOrNull()
            val callerVerifiedInst = if (callerSnap?.getString("approvedVerificationStatus") == "Verified") {
                callerSnap.getString("verifiedInstitutionId").orEmpty()
            } else ""
            val sameInst = callerVerifiedInst.isNotBlank() && callerVerifiedInst == pub.verifiedInstitutionId

            val isConnected = if (isSelf) {
                false
            } else {
                val sorted = listOf(callerUid, targetUid).sorted()
                val connId = "conn_${sorted[0]}_${sorted[1]}"
                runCatching {
                    val cs = db.collection("connections").document(connId).get().await()
                    cs.exists() && cs.getString("status") == "accepted"
                }.getOrDefault(false)
            }

            if (!ProfilePrivacyEvaluator.canViewProfile(pub.profileVisibility, isSelf, isConnected, sameInst)) {
                return Result.failure(IllegalStateException("This profile's privacy settings restrict access."))
            }

            val portfolioAllowed = ProfilePrivacyEvaluator.canViewScopedSection(
                pub.portfolioVisibility, isSelf, isConnected, sameInst
            )
            val portfolioItems = if (portfolioAllowed) {
                runCatching {
                    db.collection("portfolioItems")
                        .whereEqualTo("userId", targetUid)
                        .get()
                        .await()
                        .toObjects(PortfolioItemDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { ProfilePrivacyEvaluator.canViewScopedSection(it.visibility, isSelf, isConnected, sameInst) }
                }.getOrDefault(emptyList())
            } else emptyList()

            val posts = runCatching {
                db.collection("posts")
                    .whereEqualTo("authorId", targetUid)
                    .whereEqualTo("moderationStatus", "active")
                    .get()
                    .await()
                    .toObjects(SharedPostDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { ProfilePrivacyEvaluator.canViewScopedSection(it.visibility, isSelf, isConnected, sameInst) }
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }.getOrDefault(emptyList())

            val repEvents = runCatching {
                db.collection("reputationEvents")
                    .whereEqualTo("userId", targetUid)
                    .get()
                    .await()
                    .toObjects(ReputationEventDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { it.status != "revoked" }
                    .sortedByDescending { it.createdAtMs }
            }.getOrDefault(emptyList())

            val repSummary = runCatching {
                val snap = db.collection("reputationSummary").document(targetUid).get().await()
                if (snap.exists()) {
                    snap.toObject(ReputationSummaryDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else null
            }.getOrNull() ?: ReputationPolicy.computeSummary(targetUid, repEvents)

            val followersCount = runCatching {
                db.collection("follows")
                    .whereEqualTo("followingUid", targetUid)
                    .get()
                    .await()
                    .documents
                    .count { (it.getString("status") ?: "active") == "active" }
            }.getOrDefault(0)

            val followingCount = runCatching {
                db.collection("follows")
                    .whereEqualTo("followerUid", targetUid)
                    .get()
                    .await()
                    .documents
                    .count { (it.getString("status") ?: "active") == "active" }
            }.getOrDefault(0)

            val connectionsVisible = ProfilePrivacyEvaluator.canViewScopedSection(
                pub.connectionsVisibility, isSelf, isConnected, sameInst
            )
            val connectionsCount: Int? = if (connectionsVisible) {
                runCatching {
                    db.collection("connections")
                        .whereArrayContains("participantIds", targetUid)
                        .get()
                        .await()
                        .documents
                        .count { it.getString("status") == "accepted" }
                }.getOrDefault(0)
            } else null

            val projectsCount = portfolioItems.count {
                PortfolioItemType.fromWireKey(it.itemType).isProjectMetric
            }

            Result.success(
                AuthorizedProfileBundle(
                    profile = pub,
                    portfolioItems = portfolioItems,
                    posts = posts,
                    reputationSummary = repSummary,
                    reputationEvents = repEvents,
                    metrics = AuthorizedProfileMetrics(
                        postsCount = posts.size,
                        connectionsCount = connectionsCount,
                        connectionsVisible = connectionsVisible,
                        followersCount = followersCount,
                        followingCount = followingCount,
                        projectsCount = projectsCount,
                        contributionsCount = repSummary.contributionCount
                    ),
                    isSelf = isSelf,
                    isConnected = isConnected,
                    sameVerifiedInstitution = sameInst
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseBundleFromCallable(raw: Any?, targetUid: String): AuthorizedProfileBundle? {
        val root = raw as? Map<*, *> ?: return null
        val pMap = root["profile"] as? Map<*, *> ?: return null
        val links = (pMap["portfolioLinks"] as? List<*>)?.mapNotNull { entry ->
            val lm = entry as? Map<*, *> ?: return@mapNotNull null
            val url = lm["url"]?.toString().orEmpty()
            if (url.isBlank()) null else PortfolioLinkDoc(
                label = lm["label"]?.toString().orEmpty().ifBlank { "Link" },
                url = url
            )
        }.orEmpty()

        val profile = PublicProfileDoc(
            id = targetUid,
            uid = targetUid,
            displayName = pMap["displayName"]?.toString().orEmpty(),
            username = pMap["username"]?.toString().orEmpty(),
            usernameLower = pMap["usernameLower"]?.toString().orEmpty(),
            pronouns = pMap["pronouns"]?.toString().orEmpty(),
            role = pMap["role"]?.toString().orEmpty(),
            profileImageUrl = pMap["profileImageUrl"]?.toString().orEmpty(),
            profileImageStoragePath = pMap["profileImageStoragePath"]?.toString().orEmpty(),
            coverImageUrl = pMap["coverImageUrl"]?.toString().orEmpty(),
            coverImageStoragePath = pMap["coverImageStoragePath"]?.toString().orEmpty(),
            institution = pMap["institution"]?.toString().orEmpty(),
            verifiedInstitutionId = pMap["verifiedInstitutionId"]?.toString().orEmpty(),
            campus = pMap["campus"]?.toString().orEmpty(),
            faculty = pMap["faculty"]?.toString().orEmpty(),
            department = pMap["department"]?.toString().orEmpty(),
            programme = pMap["programme"]?.toString().orEmpty(),
            graduationYear = pMap["graduationYear"]?.toString().orEmpty(),
            bio = pMap["bio"]?.toString().orEmpty(),
            skills = (pMap["skills"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty(),
            interests = (pMap["interests"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty(),
            academicInterests = (pMap["academicInterests"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty(),
            researchInterests = (pMap["researchInterests"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty(),
            portfolioLinks = links,
            mentorshipAvailable = pMap["mentorshipAvailable"] == true,
            guidanceTopics = (pMap["guidanceTopics"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty(),
            approvedVerificationStatus = pMap["approvedVerificationStatus"]?.toString().orEmpty().ifBlank { "Unverified" },
            profileVisibility = pMap["profileVisibility"]?.toString().orEmpty().ifBlank { "public" },
            followRequestPolicy = pMap["followRequestPolicy"]?.toString().orEmpty().ifBlank { "everyone" },
            messagingAvailability = pMap["messagingAvailability"]?.toString().orEmpty().ifBlank { "everyone" },
            connectionsVisibility = pMap["connectionsVisibility"]?.toString().orEmpty().ifBlank { "everyone" },
            portfolioVisibility = pMap["portfolioVisibility"]?.toString().orEmpty().ifBlank { "everyone" },
            discoverable = pMap["discoverable"] != false,
            accountStatus = pMap["accountStatus"]?.toString().orEmpty().ifBlank { "active" }
        )

        val items = (root["portfolioItems"] as? List<*>)?.mapNotNull { entry ->
            val m = entry as? Map<*, *> ?: return@mapNotNull null
            PortfolioItemDoc(
                id = m["id"]?.toString().orEmpty(),
                itemId = m["itemId"]?.toString().orEmpty().ifBlank { m["id"]?.toString().orEmpty() },
                userId = m["userId"]?.toString().orEmpty(),
                itemType = m["itemType"]?.toString().orEmpty().ifBlank { "academic_project" },
                title = m["title"]?.toString().orEmpty(),
                description = m["description"]?.toString().orEmpty(),
                organization = m["organization"]?.toString().orEmpty(),
                startDate = m["startDate"]?.toString().orEmpty(),
                endDate = m["endDate"]?.toString().orEmpty(),
                ongoing = m["ongoing"] == true,
                mediaUrls = (m["mediaUrls"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty(),
                mediaStoragePaths = (m["mediaStoragePaths"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty(),
                externalLinks = (m["externalLinks"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty(),
                verificationState = m["verificationState"]?.toString().orEmpty().ifBlank { "self_reported" },
                verifiedBy = m["verifiedBy"]?.toString().orEmpty(),
                visibility = m["visibility"]?.toString().orEmpty().ifBlank { "public" }
            )
        }.orEmpty()

        val posts = (root["posts"] as? List<*>)?.mapNotNull { entry ->
            val m = entry as? Map<*, *> ?: return@mapNotNull null
            SharedPostDoc(
                id = m["id"]?.toString().orEmpty(),
                authorId = m["authorId"]?.toString().orEmpty(),
                authorName = m["authorName"]?.toString().orEmpty(),
                authorHandle = m["authorHandle"]?.toString().orEmpty(),
                institution = m["institution"]?.toString().orEmpty(),
                category = m["category"]?.toString().orEmpty().ifBlank { "Campus Life" },
                caption = m["caption"]?.toString().orEmpty(),
                mediaUrl = m["mediaUrl"]?.toString().orEmpty(),
                mediaStoragePath = m["mediaStoragePath"]?.toString().orEmpty(),
                mediaType = m["mediaType"]?.toString().orEmpty().ifBlank { "none" },
                reactionCount = (m["reactionCount"] as? Number)?.toLong() ?: 0L,
                commentCount = (m["commentCount"] as? Number)?.toLong() ?: 0L,
                visibility = m["visibility"]?.toString().orEmpty().ifBlank { "public" }
            )
        }.orEmpty()

        val rsMap = root["reputationSummary"] as? Map<*, *>
        val catMap = (rsMap?.get("categoryTotals") as? Map<*, *>)?.entries
            ?.mapNotNull { (k, v) -> k?.toString()?.let { key -> key to ((v as? Number)?.toInt() ?: 0) } }
            ?.toMap()
            .orEmpty()
        val repSummary = ReputationSummaryDoc(
            id = targetUid,
            userId = targetUid,
            totalPoints = (rsMap?.get("totalPoints") as? Number)?.toInt() ?: 0,
            contributionCount = (rsMap?.get("contributionCount") as? Number)?.toInt() ?: 0,
            categoryTotals = catMap,
            badges = (rsMap?.get("badges") as? List<*>)?.mapNotNull { it?.toString() }.orEmpty()
        )

        val repEvents = (root["reputationEvents"] as? List<*>)?.mapNotNull { entry ->
            val m = entry as? Map<*, *> ?: return@mapNotNull null
            ReputationEventDoc(
                id = m["id"]?.toString().orEmpty(),
                eventId = m["eventId"]?.toString().orEmpty(),
                userId = m["userId"]?.toString().orEmpty(),
                actorUid = m["actorUid"]?.toString().orEmpty(),
                eventType = m["eventType"]?.toString().orEmpty(),
                points = (m["points"] as? Number)?.toInt() ?: 0,
                sourceType = m["sourceType"]?.toString().orEmpty(),
                sourceId = m["sourceId"]?.toString().orEmpty(),
                reason = m["reason"]?.toString().orEmpty(),
                verifiedBy = m["verifiedBy"]?.toString().orEmpty(),
                status = m["status"]?.toString().orEmpty().ifBlank { "active" },
                createdAtMs = (m["createdAtMs"] as? Number)?.toLong() ?: 0L
            )
        }.orEmpty()

        val mMap = root["metrics"] as? Map<*, *>
        val rMap = root["relationship"] as? Map<*, *>
        val metrics = AuthorizedProfileMetrics(
            postsCount = (mMap?.get("postsCount") as? Number)?.toInt() ?: posts.size,
            connectionsCount = (mMap?.get("connectionsCount") as? Number)?.toInt(),
            connectionsVisible = mMap?.get("connectionsVisible") != false,
            followersCount = (mMap?.get("followersCount") as? Number)?.toInt() ?: 0,
            followingCount = (mMap?.get("followingCount") as? Number)?.toInt() ?: 0,
            projectsCount = (mMap?.get("projectsCount") as? Number)?.toInt() ?: 0,
            contributionsCount = (mMap?.get("contributionsCount") as? Number)?.toInt() ?: repSummary.contributionCount
        )

        return AuthorizedProfileBundle(
            profile = profile,
            portfolioItems = items,
            posts = posts,
            reputationSummary = repSummary,
            reputationEvents = repEvents,
            metrics = metrics,
            isSelf = rMap?.get("isSelf") == true,
            isConnected = rMap?.get("isConnected") == true,
            sameVerifiedInstitution = rMap?.get("sameVerifiedInstitution") == true
        )
    }
}
