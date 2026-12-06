package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.FcmTokenManager
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.*
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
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

data class ContactMatchOutcome(
    val matches: List<PublicProfileDoc>,
    val checkedCount: Int,
    val backendUnavailable: Boolean = false,
    val statusMessage: String = ""
)

data class PeopleSearchOutcome(
    val profiles: List<PublicProfileDoc>,
    val usedExactFallback: Boolean = false
)

class CollTalkRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val functions: FirebaseFunctions = Firebase.functions("us-central1")
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing Firestore.")
    }

    private fun userDocRef(uid: String) = db.collection("users").document(uid)
    private fun publicProfileRef(uid: String) = db.collection("publicProfiles").document(uid)

    // =========================================================================
    // 1. PRIVATE PROFILE + PUBLIC DISCOVERY PROFILE + USERNAME RESERVATION
    // =========================================================================
    fun observeProfile(userId: String): Flow<UserProfileDoc?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Session user mismatch" }
        val path = "users/$uid"
        emitAll(
            userDocRef(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    /**
     * Resolves a discoverable CollTalk user by exact @username using usernames/{usernameLower}
     * followed by an authorized publicProfiles/{uid}.get() (enforcing discoverability & blocking).
     */
    suspend fun findUserByUsername(rawUsername: String): Result<PublicProfileDoc?> {
        val uid = requireUserId()
        val handle = ConversationIdFactory.normalizeUsername(rawUsername)
        if (handle.length < 3) return Result.success(null)
        return try {
            val unameSnap = db.collection("usernames").document(handle).get().await()
            if (!unameSnap.exists()) return Result.success(null)
            val targetUid = unameSnap.getString("uid").orEmpty()
            if (targetUid.isBlank() || targetUid == uid) return Result.success(null)
            val profileSnap = publicProfileRef(targetUid).get().await()
            if (!profileSnap.exists()) return Result.success(null)
            Result.success(
                profileSnap.toObject(PublicProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Live username availability check against authoritative `usernames/{handle}` docs.
     */
    suspend fun checkUsernameAvailability(rawUsername: String): Result<UsernameAvailability> {
        val uid = requireUserId()
        val handle = ConversationIdFactory.normalizeUsername(rawUsername)
        if (handle.length < 3 || handle.length > 40) {
            return Result.success(UsernameAvailability.INVALID)
        }
        return try {
            val snap = db.collection("usernames").document(handle).get().await()
            val status = when {
                !snap.exists() -> UsernameAvailability.AVAILABLE
                snap.getString("uid") == uid -> UsernameAvailability.OWNED_BY_ME
                else -> UsernameAvailability.TAKEN
            }
            Result.success(status)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Atomically changes the user's username with strict uniqueness check (rejects taken handles
     * rather than silently mutating them) and updates usernames, usernameOwners, users, and publicProfiles.
     */
    suspend fun changeUsernameAtomic(rawUsername: String): Result<String> {
        val uid = requireUserId()
        val desired = ConversationIdFactory.normalizeUsername(rawUsername)
        if (desired.length < 3 || desired.length > 40) {
            return Result.failure(IllegalArgumentException("Username must be 3–40 lowercase letters, numbers, dots, or underscores."))
        }
        return try {
            val ownerRef = db.collection("usernameOwners").document(uid)
            val chosen = db.runTransaction { tx ->
                val ownerSnap = tx.get(ownerRef)
                val previousHandle = ownerSnap.getString("usernameLower").orEmpty()
                if (previousHandle == desired) {
                    return@runTransaction desired
                }
                val newRef = db.collection("usernames").document(desired)
                val newSnap = tx.get(newRef)
                if (newSnap.exists() && newSnap.getString("uid") != uid) {
                    throw IllegalStateException("@$desired is already taken. Choose a different username.")
                }
                val now = FieldValue.serverTimestamp()
                if (previousHandle.isNotBlank() && previousHandle != desired) {
                    tx.delete(db.collection("usernames").document(previousHandle))
                }
                tx.set(
                    newRef,
                    mapOf("uid" to uid, "username" to desired, "createdAt" to now)
                )
                tx.set(
                    ownerRef,
                    mapOf("uid" to uid, "usernameLower" to desired, "updatedAt" to now)
                )
                desired
            }.await()

            val now = FieldValue.serverTimestamp()
            userDocRef(uid).update(mapOf("username" to chosen, "updatedAt" to now)).await()
            runCatching {
                publicProfileRef(uid).update(
                    mapOf("username" to chosen, "usernameLower" to chosen, "updatedAt" to now)
                ).await()
            }
            Result.success(chosen)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observePrivacySettings(userId: String): Flow<UserPrivacySettingsDoc> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Session user mismatch" }
        emitAll(
            userDocRef(uid).collection("settings").document("privacy")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserPrivacySettingsDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?: UserPrivacySettingsDoc()
                    } else UserPrivacySettingsDoc()
                }
                .catch { emit(UserPrivacySettingsDoc()) }
        )
    }

    fun observeRegisteredDevices(userId: String): Flow<List<RegisteredDeviceDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Session user mismatch" }
        emitAll(
            userDocRef(uid).collection("devices")
                .snapshots()
                .map { snap ->
                    snap.toObjects(RegisteredDeviceDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.tokenUpdatedAt?.seconds ?: 0L }
                }
                .catch { emit(emptyList()) }
        )
    }

    /**
     * Updates canonical privacy preferences in Firestore (all 10 Phase 5 privacy controls),
     * mirrors public-enforced policy fields onto users/{uid} and publicProfiles/{uid},
     * and syncs server-side phone HMAC index via `registerPhoneDiscovery`.
     */
    suspend fun updateFullPrivacySettings(settings: UserPrivacySettingsDoc): Result<Unit> {
        val uid = requireUserId()
        val safeProfileVis = settings.profileVisibility.takeIf { it in ProfilePrivacyEvaluator.PROFILE_VISIBILITY_OPTIONS } ?: "public"
        val safeFollowPolicy = settings.followRequestPolicy.takeIf { it in ProfilePrivacyEvaluator.FOLLOW_POLICY_OPTIONS } ?: "everyone"
        val safeDmPolicy = settings.directMessagePolicy.takeIf { it in ProfilePrivacyEvaluator.MESSAGE_POLICY_OPTIONS } ?: "everyone"
        val safeConnVis = settings.connectionsVisibility.takeIf { it in ProfilePrivacyEvaluator.CONNECTIONS_VISIBILITY_OPTIONS } ?: "everyone"
        val safePortfolioVis = settings.portfolioVisibility.takeIf { it in ProfilePrivacyEvaluator.PORTFOLIO_VISIBILITY_OPTIONS } ?: "everyone"
        val safeLastSeen = settings.lastSeenVisibility.takeIf { it in ProfilePrivacyEvaluator.LAST_SEEN_OPTIONS } ?: "connections"

        return try {
            val now = FieldValue.serverTimestamp()
            userDocRef(uid).collection("settings").document("privacy")
                .set(
                    mapOf(
                        "profileVisibility" to safeProfileVis,
                        "discoverableByUsername" to settings.discoverableByUsername,
                        "phoneDiscoveryEnabled" to settings.phoneDiscoveryEnabled,
                        "followRequestPolicy" to safeFollowPolicy,
                        "directMessagePolicy" to safeDmPolicy,
                        "connectionsVisibility" to safeConnVis,
                        "portfolioVisibility" to safePortfolioVis,
                        "onlineStatusVisible" to settings.onlineStatusVisible,
                        "lastSeenVisibility" to safeLastSeen,
                        "readReceiptsEnabled" to settings.readReceiptsEnabled,
                        "profilePhotoVisibility" to settings.profilePhotoVisibility,
                        "updatedAt" to now
                    ),
                    com.google.firebase.firestore.SetOptions.merge()
                ).await()

            userDocRef(uid).update(
                mapOf(
                    "profileVisibility" to safeProfileVis,
                    "discoverable" to settings.discoverableByUsername,
                    "followRequestPolicy" to safeFollowPolicy,
                    "messagingAvailability" to safeDmPolicy,
                    "connectionsVisibility" to safeConnVis,
                    "portfolioVisibility" to safePortfolioVis,
                    "onlineStatusVisible" to settings.onlineStatusVisible,
                    "lastSeenVisibility" to safeLastSeen,
                    "updatedAt" to now
                )
            ).await()

            runCatching {
                publicProfileRef(uid).update(
                    mapOf(
                        "profileVisibility" to safeProfileVis,
                        "discoverable" to settings.discoverableByUsername,
                        "followRequestPolicy" to safeFollowPolicy,
                        "messagingAvailability" to safeDmPolicy,
                        "connectionsVisibility" to safeConnVis,
                        "portfolioVisibility" to safePortfolioVis,
                        "onlineStatusVisible" to settings.onlineStatusVisible,
                        "lastSeenVisibility" to safeLastSeen,
                        "updatedAt" to now
                    )
                ).await()
            }

            // Also sync presence visibility flag immediately
            runCatching {
                updatePresence(
                    online = settings.onlineStatusVisible,
                    visible = settings.onlineStatusVisible && safeLastSeen != "nobody"
                )
            }

            // Sync locked server-side HMAC phone lookup index (non-fatal if Blaze Functions not deployed yet)
            runCatching {
                functions.getHttpsCallable("registerPhoneDiscovery")
                    .call(mapOf("phoneDiscoveryEnabled" to settings.phoneDiscoveryEnabled))
                    .await()
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Backwards-compatible wrapper used by AccountSecurityScreen quick toggles. */
    suspend fun updatePrivacyPreferences(
        discoverableByUsername: Boolean,
        phoneDiscoveryEnabled: Boolean,
        directMessagePolicy: String
    ): Result<Unit> {
        val uid = requireUserId()
        val existing = runCatching {
            userDocRef(uid).collection("settings").document("privacy").get().await()
                .toObject(UserPrivacySettingsDoc::class.java)
        }.getOrNull() ?: UserPrivacySettingsDoc()
        return updateFullPrivacySettings(
            existing.copy(
                discoverableByUsername = discoverableByUsername,
                phoneDiscoveryEnabled = phoneDiscoveryEnabled,
                directMessagePolicy = directMessagePolicy
            )
        )
    }

    /**
     * Trusted backend user discovery supporting exact @username, display name, institution,
     * skills, and interests via `searchDiscoverableProfiles` Cloud Function, with graceful
     * exact-username fallback (`usernames/{handle}`) if Cloud Functions are not yet deployed.
     */
    suspend fun searchPeopleViaBackend(
        query: String = "",
        institution: String = "",
        skill: String = "",
        interest: String = "",
        limit: Int = 30
    ): Result<PeopleSearchOutcome> {
        requireUserId()
        return try {
            val payload = hashMapOf<String, Any>(
                "query" to query.trim().take(64),
                "institution" to institution.trim().take(80),
                "skill" to skill.trim().take(48),
                "interest" to interest.trim().take(48),
                "limit" to limit.coerceIn(1, 50)
            )
            val callableResult = functions.getHttpsCallable("searchDiscoverableProfiles")
                .call(payload)
                .await()
            val parsed = parsePublicProfilesFromCallable(callableResult.getData(), "profiles")
            Result.success(PeopleSearchOutcome(profiles = parsed, usedExactFallback = false))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Graceful fallback for Spark-plan environments: resolve exact @username directly via Firestore rules
            val candidateHandle = ConversationIdFactory.normalizeUsername(query)
            if (candidateHandle.length >= 3) {
                val exact = findUserByUsername(candidateHandle).getOrNull()
                val list = listOfNotNull(exact)
                Result.success(PeopleSearchOutcome(profiles = list, usedExactFallback = true))
            } else {
                Result.failure(e)
            }
        }
    }

    /**
     * Privacy-preserving contact matching against the trusted `matchContacts` Cloud Function.
     * Sends normalized E.164 numbers in batches <= 100; server computes HMAC-SHA256 in memory
     * and returns ONLY matched opted-in discoverable public profiles without retaining the list.
     */
    suspend fun matchContactsViaBackend(e164Numbers: List<String>): Result<ContactMatchOutcome> {
        requireUserId()
        if (e164Numbers.isEmpty()) {
            return Result.success(ContactMatchOutcome(emptyList(), 0, false, "No valid mobile numbers found in contacts."))
        }
        return try {
            val batches = e164Numbers.distinct().chunked(100)
            val allMatches = linkedMapOf<String, PublicProfileDoc>()
            var totalChecked = 0
            for (batch in batches) {
                val callableResult = functions.getHttpsCallable("matchContacts")
                    .call(hashMapOf("phoneNumbers" to batch))
                    .await()
                val dataMap = callableResult.getData() as? Map<*, *>
                totalChecked += (dataMap?.get("checkedCount") as? Number)?.toInt() ?: batch.size
                parsePublicProfilesFromCallable(dataMap, "matches").forEach { prof ->
                    if (prof.uid.isNotBlank()) allMatches[prof.uid] = prof
                }
            }
            Result.success(
                ContactMatchOutcome(
                    matches = allMatches.values.toList(),
                    checkedCount = totalChecked,
                    backendUnavailable = false,
                    statusMessage = if (allMatches.isEmpty()) {
                        "Checked $totalChecked contact numbers. No opted-in CollTalk accounts matched yet."
                    } else {
                        "Found ${allMatches.size} contact(s) on CollTalk."
                    }
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            val isNotDeployed = msg.contains("NOT_FOUND", ignoreCase = true) ||
                msg.contains("UNIMPLEMENTED", ignoreCase = true) ||
                msg.contains("UNAVAILABLE", ignoreCase = true)
            if (isNotDeployed) {
                Result.success(
                    ContactMatchOutcome(
                        matches = emptyList(),
                        checkedCount = 0,
                        backendUnavailable = true,
                        statusMessage = "Private contact matching requires deploying CollTalk Cloud Functions (`matchContacts`). Use @username search or QR discovery right now."
                    )
                )
            } else {
                Result.failure(e)
            }
        }
    }

    private fun parsePublicProfilesFromCallable(rawData: Any?, arrayKey: String): List<PublicProfileDoc> {
        val root = rawData as? Map<*, *> ?: return emptyList()
        val items = root[arrayKey] as? List<*> ?: return emptyList()
        return items.mapNotNull { entry ->
            val m = entry as? Map<*, *> ?: return@mapNotNull null
            val uid = m["uid"]?.toString().orEmpty()
            if (uid.isBlank()) return@mapNotNull null
            val links = (m["portfolioLinks"] as? List<*>)?.mapNotNull { l ->
                val lm = l as? Map<*, *> ?: return@mapNotNull null
                val url = lm["url"]?.toString().orEmpty()
                if (url.isBlank()) null else PortfolioLinkDoc(
                    label = lm["label"]?.toString().orEmpty().ifBlank { "Link" },
                    url = url
                )
            }.orEmpty()
            PublicProfileDoc(
                id = uid,
                uid = uid,
                displayName = m["displayName"]?.toString().orEmpty(),
                username = m["username"]?.toString().orEmpty(),
                usernameLower = m["usernameLower"]?.toString().orEmpty(),
                pronouns = m["pronouns"]?.toString().orEmpty(),
                role = m["role"]?.toString().orEmpty(),
                profileImageUrl = m["profileImageUrl"]?.toString().orEmpty(),
                coverImageUrl = m["coverImageUrl"]?.toString().orEmpty(),
                institution = m["institution"]?.toString().orEmpty(),
                verifiedInstitutionId = m["verifiedInstitutionId"]?.toString().orEmpty(),
                faculty = m["faculty"]?.toString().orEmpty(),
                department = m["department"]?.toString().orEmpty(),
                programme = m["programme"]?.toString().orEmpty(),
                graduationYear = m["graduationYear"]?.toString().orEmpty(),
                bio = m["bio"]?.toString().orEmpty(),
                skills = (m["skills"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty(),
                interests = (m["interests"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty(),
                academicInterests = (m["academicInterests"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty(),
                researchInterests = (m["researchInterests"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty(),
                portfolioLinks = links,
                mentorshipAvailable = m["mentorshipAvailable"] == true,
                guidanceTopics = (m["guidanceTopics"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty(),
                approvedVerificationStatus = m["approvedVerificationStatus"]?.toString().orEmpty().ifBlank { "Unverified" },
                profileVisibility = m["profileVisibility"]?.toString().orEmpty().ifBlank { "public" },
                followRequestPolicy = m["followRequestPolicy"]?.toString().orEmpty().ifBlank { "everyone" },
                messagingAvailability = m["messagingAvailability"]?.toString().orEmpty().ifBlank { "everyone" },
                discoverable = true,
                accountStatus = "active"
            )
        }
    }

    /**
     * Fetches authorized public profiles for known peer UIDs (e.g. active conversation participants)
     * via per-document get(), avoiding raw collection list scraping of publicProfiles.
     */
    fun observeDiscoverableProfiles(): Flow<List<PublicProfileDoc>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("conversations")
                .whereArrayContains("memberIds", uid)
                .whereEqualTo("status", "active")
                .snapshots()
                .map { snap ->
                    val peerUids = snap.toObjects(ConversationDoc::class.java)
                        .flatMap { it.memberIds }
                        .filter { it.isNotBlank() && it != uid }
                        .distinct()
                        .take(30)
                    peerUids.mapNotNull { peerId ->
                        try {
                            publicProfileRef(peerId).get().await()
                                .takeIf { it.exists() }
                                ?.toObject(PublicProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, "publicProfiles", uid)
                    emit(emptyList())
                }
        )
    }

    fun observeBlockedUsers(userId: String): Flow<List<BlockedUserDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Session user mismatch" }
        val path = "users/$uid/blocks"
        emitAll(
            userDocRef(uid).collection("blocks")
                .snapshots()
                .map { snap ->
                    snap.toObjects(BlockedUserDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeRecords(userId: String): Flow<List<UserRecordDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Session user mismatch" }
        val path = "users/$uid/records"
        emitAll(
            userDocRef(uid).collection("records")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(UserRecordDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    // =========================================================================
    // 2. REAL-TIME MULTI-USER SHARED CONVERSATIONS & MESSAGES
    // =========================================================================
    fun observeSharedConversations(userId: String): Flow<List<ConversationDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Session user mismatch" }
        val path = "conversations"
        emitAll(
            db.collection("conversations")
                .whereArrayContains("memberIds", uid)
                .whereEqualTo("status", "active")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ConversationDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { (it.lastMessageAt ?: it.updatedAt)?.seconds ?: 0L }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeConversationMessages(
        conversationId: String,
        pageSize: Long = 50L
    ): Flow<List<SharedMessageDoc>> = flow {
        val uid = requireUserId()
        val path = "conversations/$conversationId/messages"
        emitAll(
            db.collection("conversations")
                .document(conversationId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limitToLast(pageSize)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SharedMessageDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    /** Loads a page of older historical messages strictly prior to [beforeTimestamp]. */
    suspend fun loadOlderConversationMessages(
        conversationId: String,
        beforeTimestamp: com.google.firebase.Timestamp,
        pageSize: Long = 40L
    ): Result<List<SharedMessageDoc>> {
        val path = "conversations/$conversationId/messages"
        return try {
            requireUserId()
            val snap = db.collection("conversations")
                .document(conversationId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .whereLessThan("createdAt", beforeTimestamp)
                .limit(pageSize)
                .get()
                .await()
            val docs = snap.toObjects(SharedMessageDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .reversed()
            Result.success(docs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    fun observeConversationMembers(conversationId: String): Flow<List<ConversationMemberDoc>> = flow {
        val uid = requireUserId()
        val path = "conversations/$conversationId/members"
        emitAll(
            db.collection("conversations")
                .document(conversationId)
                .collection("members")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ConversationMemberDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    emit(emptyList())
                }
        )
    }

    fun observeConversationReceipts(conversationId: String): Flow<List<ConversationReceiptDoc>> = flow {
        val uid = requireUserId()
        val path = "conversations/$conversationId/receipts"
        emitAll(
            db.collection("conversations")
                .document(conversationId)
                .collection("receipts")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ConversationReceiptDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeJoinRequests(conversationId: String): Flow<List<JoinRequestDoc>> = flow {
        val uid = requireUserId()
        val path = "conversations/$conversationId/joinRequests"
        emitAll(
            db.collection("conversations")
                .document(conversationId)
                .collection("joinRequests")
                .whereEqualTo("status", "pending")
                .snapshots()
                .map { snap ->
                    snap.toObjects(JoinRequestDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    emit(emptyList())
                }
        )
    }

    fun observePresence(peerUid: String): Flow<PresenceDoc?> = flow {
        requireUserId()
        if (peerUid.isBlank()) {
            emit(null)
            return@flow
        }
        emitAll(
            db.collection("presence")
                .document(peerUid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(PresenceDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch {
                    // Hidden or blocked peer presence intentionally returns permission-denied; treat as hidden
                    emit(null)
                }
        )
    }

    suspend fun updatePresence(online: Boolean, visible: Boolean): Result<Unit> {
        return try {
            val uid = requireUserId()
            val now = FieldValue.serverTimestamp()
            db.collection("presence")
                .document(uid)
                .set(
                    mapOf(
                        "uid" to uid,
                        "online" to (online && visible),
                        "visible" to visible,
                        "lastSeenAt" to now,
                        "updatedAt" to now
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun startOrGetDirectConversation(peer: PublicProfileDoc): Result<String> {
        val uid = requireUserId()
        if (peer.uid.isBlank() || peer.uid == uid) {
            return Result.failure(IllegalArgumentException("Choose another CollTalk member to message."))
        }
        if (peer.messagingAvailability.equals("nobody", ignoreCase = true)) {
            return Result.failure(IllegalStateException("This member has disabled new direct messages."))
        }
        val convId = ConversationIdFactory.directId(uid, peer.uid)
        val path = "conversations/$convId"
        return try {
            // Respect local caller block list before opening or creating a DM
            val callerBlocked = userDocRef(uid).collection("blocks").document(peer.uid).get().await()
            if (callerBlocked.exists()) {
                return Result.failure(IllegalStateException("Unblock this user before sending messages."))
            }

            val convRef = db.collection("conversations").document(convId)
            val existing = convRef.get().await()
            if (!existing.exists()) {
                val batch = db.batch()
                val now = FieldValue.serverTimestamp()
                batch.set(
                    convRef,
                    mapOf(
                        "conversationId" to convId,
                        "type" to "direct",
                        "title" to peer.displayName.ifBlank { peer.username }.take(120),
                        "createdBy" to uid,
                        "memberIds" to listOf(uid, peer.uid).sorted(),
                        "lastMessagePreview" to "Started conversation",
                        "lastMessageSenderId" to uid,
                        "status" to "active",
                        "createdAt" to now,
                        "updatedAt" to now
                    )
                )
                batch.set(
                    convRef.collection("members").document(uid),
                    mapOf(
                        "uid" to uid,
                        "role" to "owner",
                        "joinedAt" to now,
                        "notificationPreference" to "all",
                        "membershipStatus" to "active"
                    )
                )
                batch.set(
                    convRef.collection("members").document(peer.uid),
                    mapOf(
                        "uid" to peer.uid,
                        "role" to "member",
                        "joinedAt" to now,
                        "notificationPreference" to "all",
                        "membershipStatus" to "active"
                    )
                )
                batch.commit().await()
            }
            Result.success(convId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun createSharedGroupOrChannel(
        title: String,
        type: String,
        memberUids: List<String> = emptyList(),
        institutionId: String = "",
        description: String = "",
        avatarUrl: String = "",
        allowMemberInvites: Boolean = false,
        discussionEnabled: Boolean = false
    ): Result<String> {
        val uid = requireUserId()
        val cleanType = if (type in listOf("group", "channel", "community")) type else "group"
        val convId = "${cleanType}_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "conversations/$convId"
        return try {
            val allMembers = (listOf(uid) + memberUids).distinct().take(10)
            val convRef = db.collection("conversations").document(convId)
            val batch = db.batch()
            val now = FieldValue.serverTimestamp()
            batch.set(
                convRef,
                mapOf<String, Any?>(
                    "conversationId" to convId,
                    "type" to cleanType,
                    "title" to title.trim().take(120).ifEmpty {
                        if (cleanType == "channel") "Official Channel" else "New Study Group"
                    },
                    "description" to description.trim().take(500).takeIf { it.isNotBlank() },
                    "avatarUrl" to avatarUrl.trim().take(500).takeIf { it.isNotBlank() },
                    "createdBy" to uid,
                    "memberIds" to allMembers,
                    "institutionId" to institutionId.takeIf { it.isNotBlank() },
                    "allowMemberInvites" to allowMemberInvites,
                    "discussionEnabled" to discussionEnabled,
                    "lastMessagePreview" to "Created $cleanType",
                    "lastMessageSenderId" to uid,
                    "status" to "active",
                    "createdAt" to now,
                    "updatedAt" to now
                ).filterValues { it != null } as Map<String, Any>
            )
            allMembers.forEach { memberUid ->
                val defaultMemberRole = when {
                    memberUid == uid -> "owner"
                    cleanType == "channel" -> "subscriber"
                    else -> "member"
                }
                batch.set(
                    convRef.collection("members").document(memberUid),
                    mapOf(
                        "uid" to memberUid,
                        "role" to defaultMemberRole,
                        "joinedAt" to now,
                        "notificationPreference" to "all",
                        "membershipStatus" to "active"
                    )
                )
            }
            batch.commit().await()
            Result.success(convId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /** Atomically adds a member to both conversations/{id}.memberIds and conversations/{id}/members/{uid}. */
    suspend fun addConversationMember(
        conversationId: String,
        memberUid: String,
        role: String = "member"
    ): Result<Unit> {
        val convRef = db.collection("conversations").document(conversationId)
        val memRef = convRef.collection("members").document(memberUid)
        return try {
            requireUserId()
            val safeRole = if (role in listOf("administrator", "moderator", "member", "subscriber")) role else "member"
            val now = FieldValue.serverTimestamp()
            val batch = db.batch()
            batch.update(
                convRef,
                mapOf(
                    "memberIds" to FieldValue.arrayUnion(memberUid),
                    "updatedAt" to now
                )
            )
            batch.set(
                memRef,
                mapOf(
                    "uid" to memberUid,
                    "role" to safeRole,
                    "joinedAt" to now,
                    "notificationPreference" to "all",
                    "membershipStatus" to "active"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, memRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateConversationMemberRole(
        conversationId: String,
        memberUid: String,
        newRole: String
    ): Result<Unit> {
        val memRef = db.collection("conversations").document(conversationId)
            .collection("members").document(memberUid)
        return try {
            requireUserId()
            val safeRole = if (newRole in listOf("administrator", "moderator", "member", "subscriber")) newRole else "member"
            memRef.update("role", safeRole).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, memRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateConversationDetails(
        conversationId: String,
        title: String? = null,
        description: String? = null,
        avatarUrl: String? = null,
        pinnedMessageText: String? = null,
        pinnedMessageId: String? = null,
        allowMemberInvites: Boolean? = null,
        discussionEnabled: Boolean? = null
    ): Result<Unit> {
        val convRef = db.collection("conversations").document(conversationId)
        return try {
            requireUserId()
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            title?.trim()?.take(120)?.takeIf { it.isNotEmpty() }?.let { updates["title"] = it }
            description?.trim()?.take(500)?.let { updates["description"] = it }
            avatarUrl?.trim()?.take(500)?.let { updates["avatarUrl"] = it }
            pinnedMessageText?.trim()?.take(400)?.let { updates["pinnedMessageText"] = it }
            pinnedMessageId?.trim()?.take(128)?.let { updates["pinnedMessageId"] = it }
            allowMemberInvites?.let { updates["allowMemberInvites"] = it }
            discussionEnabled?.let { updates["discussionEnabled"] = it }
            convRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, convRef.path)
            Result.failure(e)
        }
    }

    suspend fun submitJoinRequest(
        conversationId: String,
        displayName: String,
        username: String,
        note: String = ""
    ): Result<Unit> {
        val uid = requireUserId()
        val reqRef = db.collection("conversations").document(conversationId)
            .collection("joinRequests").document(uid)
        return try {
            val now = FieldValue.serverTimestamp()
            reqRef.set(
                mapOf(
                    "uid" to uid,
                    "displayName" to displayName.trim().take(100),
                    "username" to username.trim().take(50),
                    "note" to note.trim().take(240),
                    "status" to "pending",
                    "createdAt" to now,
                    "updatedAt" to now
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, reqRef.path)
            Result.failure(e)
        }
    }

    suspend fun resolveJoinRequest(
        conversationId: String,
        requesterUid: String,
        approve: Boolean,
        isChannel: Boolean = false
    ): Result<Unit> {
        val adminUid = requireUserId()
        val convRef = db.collection("conversations").document(conversationId)
        val reqRef = convRef.collection("joinRequests").document(requesterUid)
        return try {
            val now = FieldValue.serverTimestamp()
            val batch = db.batch()
            batch.update(
                reqRef,
                mapOf(
                    "status" to if (approve) "approved" else "declined",
                    "reviewedBy" to adminUid,
                    "updatedAt" to now
                )
            )
            if (approve) {
                batch.update(
                    convRef,
                    mapOf(
                        "memberIds" to FieldValue.arrayUnion(requesterUid),
                        "updatedAt" to now
                    )
                )
                batch.set(
                    convRef.collection("members").document(requesterUid),
                    mapOf(
                        "uid" to requesterUid,
                        "role" to if (isChannel) "subscriber" else "member",
                        "joinedAt" to now,
                        "notificationPreference" to "all",
                        "membershipStatus" to "active"
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, reqRef.path)
            Result.failure(e)
        }
    }

    /**
     * Atomically removes a member from both conversations/{id}.memberIds and marks
     * conversations/{id}/members/{memberUid}.membershipStatus = "removed" in a single batch
     * so removed members immediately lose list, get, message, and attachment access.
     */
    suspend fun removeConversationMember(conversationId: String, memberUid: String): Result<Unit> {
        val convRef = db.collection("conversations").document(conversationId)
        val memRef = convRef.collection("members").document(memberUid)
        return try {
            val now = FieldValue.serverTimestamp()
            val batch = db.batch()
            batch.update(
                convRef,
                mapOf(
                    "memberIds" to FieldValue.arrayRemove(memberUid),
                    "updatedAt" to now
                )
            )
            batch.update(
                memRef,
                mapOf("membershipStatus" to "removed")
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, memRef.path)
            Result.failure(e)
        }
    }

    /**
     * Sends a message idempotently using [clientMessageId] as the Firestore document ID so
     * offline retries, reconnects, and process recreations never duplicate messages.
     */
    suspend fun sendSharedMessage(
        conversationId: String,
        text: String,
        messageType: String = "text",
        attachmentUrl: String? = null,
        attachmentStoragePath: String? = null,
        attachmentTitle: String? = null,
        attachmentSubtitle: String? = null,
        attachmentRefId: String? = null,
        attachmentMimeType: String? = null,
        attachmentDurationMs: Long? = null,
        replyToMessageId: String? = null,
        replyToPreview: String? = null,
        clientMessageId: String? = null
    ): Result<String> {
        val uid = requireUserId()
        val messagesCol = db.collection("conversations")
            .document(conversationId)
            .collection("messages")
        val cleanClientId = clientMessageId
            ?.replace(Regex("[^a-zA-Z0-9._\\-]"), "")
            ?.take(96)
            ?.takeIf { it.length >= 6 }
        val msgRef = if (cleanClientId != null) messagesCol.document(cleanClientId) else messagesCol.document()
        val path = msgRef.path
        return try {
            val trimmed = text.trim().take(4000)
            require(trimmed.isNotEmpty()) { "Message cannot be empty" }
            val safeType = if (messageType in listOf(
                    "text", "image", "video", "pdf", "document", "audio",
                    "project", "opportunity", "event", "voice"
                )
            ) {
                messageType
            } else "text"

            val now = FieldValue.serverTimestamp()
            val payload = mapOf<String, Any?>(
                "conversationId" to conversationId,
                "senderId" to uid,
                "clientMessageId" to (cleanClientId ?: msgRef.id),
                "text" to trimmed,
                "messageType" to safeType,
                "replyToMessageId" to replyToMessageId?.take(128)?.takeIf { it.isNotBlank() },
                "replyToPreview" to replyToPreview?.take(300)?.takeIf { it.isNotBlank() },
                "attachmentUrl" to attachmentUrl?.take(1000)?.takeIf { it.isNotBlank() },
                "attachmentStoragePath" to attachmentStoragePath?.take(500)?.takeIf { it.isNotBlank() },
                "attachmentTitle" to attachmentTitle?.take(160)?.takeIf { it.isNotBlank() },
                "attachmentSubtitle" to attachmentSubtitle?.take(200)?.takeIf { it.isNotBlank() },
                "attachmentRefId" to attachmentRefId?.take(64)?.takeIf { it.isNotBlank() },
                "attachmentMimeType" to attachmentMimeType?.take(120)?.takeIf { it.isNotBlank() },
                "attachmentDurationMs" to attachmentDurationMs?.takeIf { it > 0L },
                "deleted" to false,
                "schemaVersion" to 2,
                "createdAt" to now
            ).filterValues { it != null } as Map<String, Any>

            val batch = db.batch()
            batch.set(msgRef, payload)
            val previewText = when (safeType) {
                "image" -> if (trimmed != "Photo" && trimmed != "Shared a photo") "📷 $trimmed" else "📷 Photo"
                "video" -> "🎬 ${attachmentTitle?.takeIf { it.isNotBlank() } ?: "Video"}"
                "voice", "audio" -> "🎙 Voice note"
                "pdf", "document" -> "📄 ${attachmentTitle?.takeIf { it.isNotBlank() } ?: "Document"}"
                "text" -> trimmed.take(120)
                else -> if (!attachmentTitle.isNullOrBlank()) "Shared $attachmentTitle" else trimmed.take(120)
            }
            batch.update(
                db.collection("conversations").document(conversationId),
                mapOf(
                    "lastMessagePreview" to previewText.take(120),
                    "lastMessageSenderId" to uid,
                    "lastMessageAt" to now,
                    "updatedAt" to now
                )
            )
            batch.commit().await()
            Result.success(msgRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun reactToSharedMessage(
        conversationId: String,
        messageId: String,
        emoji: String,
        currentEmojiForUser: String? = null
    ): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("conversations")
            .document(conversationId)
            .collection("messages")
            .document(messageId)
        return try {
            val value: Any = if (currentEmojiForUser == emoji) {
                FieldValue.delete()
            } else {
                emoji.take(16)
            }
            docRef.update("reactions.$uid", value).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun editSharedMessage(
        conversationId: String,
        messageId: String,
        newText: String
    ): Result<Unit> {
        val docRef = db.collection("conversations")
            .document(conversationId)
            .collection("messages")
            .document(messageId)
        return try {
            docRef.update(
                mapOf(
                    "text" to newText.trim().take(4000),
                    "editedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun softDeleteSharedMessage(conversationId: String, messageId: String): Result<Unit> {
        val docRef = db.collection("conversations")
            .document(conversationId)
            .collection("messages")
            .document(messageId)
        return try {
            docRef.update(
                mapOf(
                    "text" to "This message was deleted",
                    "deleted" to true,
                    "editedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    /**
     * Records a genuine recipient-side delivery cursor for the signed-in user.
     * Strictly monotonic — never overwrites a newer delivery cursor with an older timestamp.
     */
    suspend fun acknowledgeDeliveredCursor(
        conversationId: String,
        messageId: String,
        messageTimestamp: com.google.firebase.Timestamp?
    ): Result<Unit> {
        val uid = requireUserId()
        if (messageId.isBlank()) return Result.success(Unit)
        val receiptRef = db.collection("conversations")
            .document(conversationId)
            .collection("receipts")
            .document(uid)
        return try {
            val existing = receiptRef.get().await()
                .takeIf { it.exists() }
                ?.toObject(ConversationReceiptDoc::class.java)
            val existingMs = existing?.lastDeliveredAt?.toDate()?.time ?: 0L
            val candidateTs = messageTimestamp ?: com.google.firebase.Timestamp.now()
            val candidateMs = candidateTs.toDate().time
            if (!MessageDeliveryStateMachine.shouldAdvanceCursor(
                    existingCursorAtMs = existingMs,
                    existingMessageId = existing?.lastDeliveredMessageId.orEmpty(),
                    candidateAtMs = candidateMs,
                    candidateMessageId = messageId
                )
            ) {
                return Result.success(Unit)
            }
            val now = FieldValue.serverTimestamp()
            receiptRef.set(
                mapOf(
                    "uid" to uid,
                    "lastDeliveredMessageId" to messageId.take(128),
                    "lastDeliveredAt" to candidateTs,
                    "typing" to (existing?.typing ?: false),
                    "updatedAt" to now
                ),
                com.google.firebase.firestore.SetOptions.merge()
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Records a genuine recipient-side read cursor when the conversation is actively open.
     * Always advances delivery cursor as well, and skips advancing the read cursor if the user
     * has disabled [readReceiptsEnabled] in privacy settings.
     */
    suspend fun acknowledgeReadCursor(
        conversationId: String,
        messageId: String,
        messageTimestamp: com.google.firebase.Timestamp?,
        readReceiptsEnabled: Boolean
    ): Result<Unit> {
        val uid = requireUserId()
        if (messageId.isBlank()) return Result.success(Unit)
        val receiptRef = db.collection("conversations")
            .document(conversationId)
            .collection("receipts")
            .document(uid)
        return try {
            val existing = receiptRef.get().await()
                .takeIf { it.exists() }
                ?.toObject(ConversationReceiptDoc::class.java)
            val candidateTs = messageTimestamp ?: com.google.firebase.Timestamp.now()
            val candidateMs = candidateTs.toDate().time
            val payload = mutableMapOf<String, Any>(
                "uid" to uid,
                "typing" to (existing?.typing ?: false),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val existingDelMs = existing?.lastDeliveredAt?.toDate()?.time ?: 0L
            val advanceDel = MessageDeliveryStateMachine.shouldAdvanceCursor(
                existingCursorAtMs = existingDelMs,
                existingMessageId = existing?.lastDeliveredMessageId.orEmpty(),
                candidateAtMs = candidateMs,
                candidateMessageId = messageId
            )
            if (advanceDel) {
                payload["lastDeliveredMessageId"] = messageId.take(128)
                payload["lastDeliveredAt"] = candidateTs
            }
            var advanceRead = false
            if (readReceiptsEnabled) {
                val existingReadMs = existing?.lastReadAt?.toDate()?.time ?: 0L
                advanceRead = MessageDeliveryStateMachine.shouldAdvanceCursor(
                    existingCursorAtMs = existingReadMs,
                    existingMessageId = existing?.lastReadMessageId.orEmpty(),
                    candidateAtMs = candidateMs,
                    candidateMessageId = messageId
                )
                if (advanceRead) {
                    payload["lastReadMessageId"] = messageId.take(128)
                    payload["lastReadAt"] = candidateTs
                }
            }
            if (!advanceDel && !advanceRead) {
                return Result.success(Unit)
            }
            receiptRef.set(payload, com.google.firebase.firestore.SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Updates the signed-in participant's typing state while preserving monotonic delivery/read cursors.
     */
    suspend fun setTypingState(
        conversationId: String,
        typing: Boolean
    ): Result<Unit> {
        val uid = requireUserId()
        val receiptRef = db.collection("conversations")
            .document(conversationId)
            .collection("receipts")
            .document(uid)
        return try {
            val now = FieldValue.serverTimestamp()
            receiptRef.set(
                mapOf(
                    "uid" to uid,
                    "typing" to typing,
                    "typingUpdatedAt" to now,
                    "updatedAt" to now
                ),
                com.google.firebase.firestore.SetOptions.merge()
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Backward-compatible convenience helper delegating to honest cursor/typing methods. */
    suspend fun updateTypingAndReadReceipt(
        conversationId: String,
        typing: Boolean,
        lastReadMessageId: String? = null
    ): Result<Unit> {
        val typingRes = setTypingState(conversationId, typing)
        if (!lastReadMessageId.isNullOrBlank()) {
            return acknowledgeReadCursor(
                conversationId = conversationId,
                messageId = lastReadMessageId,
                messageTimestamp = com.google.firebase.Timestamp.now(),
                readReceiptsEnabled = true
            )
        }
        return typingRes
    }

    // =========================================================================
    // 3. REAL SHARED SOCIAL FEED & EXPLORE POSTS
    // =========================================================================
    /**
     * Queries only the caller's own authored posts directly so Firestore list rules never leak
     * blocked-user posts. Multi-user feeds are populated via trusted backend `getAuthorizedFeed`
     * or per-user `users/{uid}/feedItems` when Cloud Functions are deployed.
     */
    fun observeSharedPosts(): Flow<List<SharedPostDoc>> = flow {
        val uid = requireUserId()
        val path = "posts"
        emitAll(
            db.collection("posts")
                .whereEqualTo("authorId", uid)
                .limit(60)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SharedPostDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.moderationStatus == "active" }
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    emit(emptyList())
                }
        )
    }

    suspend fun createSharedPost(
        authorName: String,
        authorHandle: String,
        institution: String,
        institutionId: String,
        category: String,
        caption: String,
        mediaKey: String,
        mediaUrl: String? = null,
        repoLink: String = "",
        skills: List<String> = emptyList(),
        visibility: String = "public"
    ): Result<String> {
        val uid = requireUserId()
        val docRef = db.collection("posts").document()
        return try {
            val trimmed = caption.trim().take(3000)
            require(trimmed.isNotEmpty()) { "Post caption cannot be empty" }
            // 'connections' visibility is disabled until verified mutual-connections graph is implemented
            val safeVis = if (visibility in listOf("public", "institution", "community", "private")) visibility else "public"
            val now = FieldValue.serverTimestamp()
            val payload = mapOf<String, Any?>(
                "authorId" to uid,
                "authorName" to authorName.trim().take(80).ifEmpty { "CollTalk Member" },
                "authorHandle" to authorHandle.trim().take(50),
                "institution" to institution.trim().take(120),
                "institutionId" to institutionId.trim().take(64),
                "category" to category.trim().take(40).ifEmpty { "Campus Life" },
                "caption" to trimmed,
                "mediaUrl" to mediaUrl?.take(1000)?.takeIf { it.isNotBlank() },
                "mediaKey" to mediaKey.take(64),
                "mediaType" to "image",
                "repoLink" to repoLink.trim().take(200).takeIf { it.isNotEmpty() },
                "skills" to skills.take(10),
                "visibility" to safeVis,
                "moderationStatus" to "active",
                "commentCount" to 0L,
                "reactionCount" to 0L,
                "createdAt" to now,
                "updatedAt" to now
            ).filterValues { it != null } as Map<String, Any>
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun toggleSharedPostReaction(postId: String, currentlyReacted: Boolean): Result<Unit> {
        val uid = requireUserId()
        val ref = db.collection("posts").document(postId).collection("reactions").document(uid)
        return try {
            if (currentlyReacted) {
                ref.delete().await()
            } else {
                ref.set(
                    mapOf(
                        "uid" to uid,
                        "type" to "like",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun addSharedPostComment(postId: String, authorName: String, text: String): Result<Unit> {
        val uid = requireUserId()
        val ref = db.collection("posts").document(postId).collection("comments").document()
        return try {
            ref.set(
                mapOf(
                    "authorId" to uid,
                    "authorName" to authorName.trim().take(80).ifEmpty { "Student" },
                    "text" to text.trim().take(1000),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun deleteSharedPost(postId: String): Result<Unit> {
        val ref = db.collection("posts").document(postId)
        return try {
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, ref.path)
            Result.failure(e)
        }
    }

    // =========================================================================
    // 4. PROFILE SYNC, BLOCKING, MODERATION, VERIFICATION & ACCOUNT DELETION
    // =========================================================================
    suspend fun ensureProfileExists(
        displayName: String?,
        email: String?
    ): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid"
            val ref = userDocRef(uid)
            val snap = ref.get().await()
            val safeName = displayName?.trim()?.take(100)?.takeIf { it.isNotBlank() } ?: ""
            val baseHandle = ConversationIdFactory.normalizeUsername(
                email?.substringBefore("@").orEmpty()
            ).takeIf { it.length >= 3 } ?: "user.${uid.take(6).lowercase()}"

            if (!snap.exists()) {
                val claimedUsername = reserveUniqueUsername(uid, baseHandle)
                val now = FieldValue.serverTimestamp()
                val privatePayload = mapOf(
                    "userId" to uid,
                    "fullName" to safeName,
                    "username" to claimedUsername,
                    "role" to "College Student",
                    "requestedRole" to "College Student",
                    "approvedRole" to "Unassigned",
                    "institution" to "",
                    "institutionId" to "",
                    "requestedInstitutionId" to "",
                    "verifiedInstitutionId" to "",
                    "campus" to "",
                    "faculty" to "",
                    "department" to "",
                    "programme" to "",
                    "graduationYear" to "",
                    "bio" to "",
                    "githubUrl" to "",
                    "skills" to emptyList<String>(),
                    "interests" to emptyList<String>(),
                    "verificationStatus" to "Unverified",
                    "approvedVerificationStatus" to "Unverified",
                    "themeMode" to "system",
                    "onboardingCompleted" to false,
                    "discoverable" to true,
                    "messagingAvailability" to "everyone",
                    "hideMessagePreview" to false,
                    "ageConfirmed18Plus" to true,
                    "schoolBridgeApproved" to false,
                    "tosAccepted" to false,
                    "accountStatus" to "active",
                    "createdAt" to now,
                    "updatedAt" to now
                )
                ref.set(privatePayload).await()
                syncPublicProfileFromMap(
                    uid = uid,
                    displayName = safeName,
                    username = claimedUsername,
                    institution = "",
                    institutionId = "",
                    faculty = "",
                    department = "",
                    programme = "",
                    bio = "",
                    profileImageUrl = "",
                    skills = emptyList(),
                    interests = emptyList()
                )
            } else {
                // Idempotent repair: ensure publicProfiles/{uid} exists without overwriting existing user data
                val pubSnap = publicProfileRef(uid).get().await()
                if (!pubSnap.exists()) {
                    val existing = snap.toObject(UserProfileDoc::class.java)
                    if (existing != null) {
                        val ensuredHandle = if (existing.username.length >= 3) {
                            reserveUniqueUsername(uid, existing.username)
                        } else {
                            reserveUniqueUsername(uid, baseHandle)
                        }
                        syncPublicProfileFromMap(
                            uid = uid,
                            displayName = existing.fullName,
                            username = ensuredHandle,
                            institution = existing.institution,
                            institutionId = existing.institutionId,
                            faculty = existing.faculty,
                            department = existing.department,
                            programme = existing.programme,
                            bio = existing.bio,
                            profileImageUrl = existing.profileImageUrl,
                            skills = existing.skills,
                            interests = existing.interests
                        )
                    }
                }
            }

            // Idempotently initialize owner-scoped settings subcollections (never overwrite existing preferences)
            ensureDefaultSettingsExist(uid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    private suspend fun ensureDefaultSettingsExist(uid: String) {
        val settingsRef = userDocRef(uid).collection("settings")
        val now = FieldValue.serverTimestamp()

        val privacyRef = settingsRef.document("privacy")
        if (!privacyRef.get().await().exists()) {
            privacyRef.set(
                mapOf(
                    "profileVisibility" to "public",
                    "discoverableByUsername" to true,
                    "phoneDiscoveryEnabled" to false,
                    "followRequestPolicy" to "everyone",
                    "directMessagePolicy" to "everyone",
                    "connectionsVisibility" to "everyone",
                    "portfolioVisibility" to "everyone",
                    "onlineStatusVisible" to true,
                    "lastSeenVisibility" to "connections",
                    "readReceiptsEnabled" to true,
                    "profilePhotoVisibility" to "everyone",
                    "updatedAt" to now
                )
            ).await()
        }

        val notificationsRef = settingsRef.document("notifications")
        if (!notificationsRef.get().await().exists()) {
            notificationsRef.set(
                mapOf(
                    "directMessages" to true,
                    "groupMessages" to true,
                    "officialNotices" to true,
                    "careerAlerts" to true,
                    "socialActivity" to true,
                    "quietHoursEnabled" to false,
                    "updatedAt" to now
                )
            ).await()
        }

        val preferencesRef = settingsRef.document("preferences")
        if (!preferencesRef.get().await().exists()) {
            preferencesRef.set(
                mapOf(
                    "themeMode" to "system",
                    "language" to "en",
                    "mediaAutoDownloadWifi" to true,
                    "mediaAutoDownloadCellular" to false,
                    "updatedAt" to now
                )
            ).await()
        }
    }

    suspend fun verifyBackendConnection(): Result<BackendHealthSnapshot> {
        val startMs = System.currentTimeMillis()
        return try {
            val uid = requireUserId()
            val userSnap = userDocRef(uid).get().await()
            val pubSnap = publicProfileRef(uid).get().await()
            val privacySnap = userDocRef(uid).collection("settings").document("privacy").get().await()
            val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            Result.success(
                BackendHealthSnapshot(
                    checkedAtMillis = System.currentTimeMillis(),
                    firestoreReachable = true,
                    userProfileExists = userSnap.exists(),
                    publicProfileExists = pubSnap.exists(),
                    settingsInitialized = privacySnap.exists(),
                    latencyMs = elapsed,
                    statusDetail = "Firestore reachable (${elapsed} ms)"
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Atomically reserves a unique username with strict 1:1 ownership enforced by
     * `usernameOwners/{uid}`. If the user already holds a prior handle, the old handle is
     * atomically released inside the same Firestore transaction (preventing username hoarding).
     */
    private suspend fun reserveUniqueUsername(uid: String, preferred: String): String {
        val primaryCandidate = ConversationIdFactory.normalizeUsername(preferred).takeIf { it.length >= 3 }
            ?: "user.${uid.take(6).lowercase()}"
        val fallbackCandidate = "${primaryCandidate.take(28)}.${uid.take(5).lowercase()}"
        val ownerRef = db.collection("usernameOwners").document(uid)

        return try {
            db.runTransaction { tx ->
                val ownerSnap = tx.get(ownerRef)
                val previousHandle = ownerSnap.getString("usernameLower").orEmpty()
                if (previousHandle == primaryCandidate) {
                    return@runTransaction primaryCandidate
                }

                val primaryRef = db.collection("usernames").document(primaryCandidate)
                val primarySnap = tx.get(primaryRef)
                val chosenHandle = if (!primarySnap.exists() || primarySnap.getString("uid") == uid) {
                    primaryCandidate
                } else {
                    val fbRef = db.collection("usernames").document(fallbackCandidate)
                    val fbSnap = tx.get(fbRef)
                    if (!fbSnap.exists() || fbSnap.getString("uid") == uid) {
                        fallbackCandidate
                    } else {
                        throw IllegalStateException("Username already taken")
                    }
                }

                val now = FieldValue.serverTimestamp()
                if (previousHandle.isNotBlank() && previousHandle != chosenHandle) {
                    tx.delete(db.collection("usernames").document(previousHandle))
                }
                tx.set(
                    db.collection("usernames").document(chosenHandle),
                    mapOf(
                        "uid" to uid,
                        "username" to chosenHandle,
                        "createdAt" to now
                    )
                )
                tx.set(
                    ownerRef,
                    mapOf(
                        "uid" to uid,
                        "usernameLower" to chosenHandle,
                        "updatedAt" to now
                    )
                )
                chosenHandle
            }.await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            fallbackCandidate
        }
    }

    private suspend fun syncPublicProfileFromMap(
        uid: String,
        displayName: String,
        username: String,
        institution: String,
        institutionId: String,
        faculty: String,
        department: String,
        programme: String,
        bio: String,
        profileImageUrl: String,
        skills: List<String>,
        interests: List<String>,
        discoverable: Boolean = true,
        messagingAvailability: String = "everyone"
    ) {
        val cleanHandle = ConversationIdFactory.normalizeUsername(username).ifBlank { "user.${uid.take(6).lowercase()}" }
        val ref = publicProfileRef(uid)
        val snap = ref.get().await()
        if (!snap.exists()) {
            ref.set(
                mapOf<String, Any?>(
                    "uid" to uid,
                    "displayName" to displayName.trim().take(100),
                    "username" to cleanHandle,
                    "usernameLower" to cleanHandle.lowercase(),
                    "profileImageUrl" to profileImageUrl.takeIf { it.isNotBlank() },
                    "institution" to institution.trim().take(120),
                    "institutionId" to institutionId.trim().take(64),
                    "requestedInstitutionId" to institutionId.trim().take(64),
                    "verifiedInstitutionId" to "",
                    "faculty" to faculty.take(120),
                    "department" to department.take(120),
                    "programme" to programme.take(120),
                    "bio" to bio.take(300),
                    "skills" to skills.take(10),
                    "interests" to interests.take(10),
                    "approvedVerificationStatus" to "Unverified",
                    "messagingAvailability" to messagingAvailability,
                    "discoverable" to discoverable,
                    "accountStatus" to "active",
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
            ).await()
        } else {
            ref.update(
                mapOf<String, Any?>(
                    "displayName" to displayName.trim().take(100),
                    "username" to cleanHandle,
                    "usernameLower" to cleanHandle.lowercase(),
                    "profileImageUrl" to profileImageUrl.takeIf { it.isNotBlank() },
                    "institution" to institution.trim().take(120),
                    "institutionId" to institutionId.trim().take(64),
                    "faculty" to faculty.take(120),
                    "department" to department.take(120),
                    "programme" to programme.take(120),
                    "bio" to bio.take(300),
                    "skills" to skills.take(10),
                    "interests" to interests.take(10),
                    "messagingAvailability" to messagingAvailability,
                    "discoverable" to discoverable,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
            ).await()
        }
    }

    suspend fun updateProfile(
        fullName: String? = null,
        username: String? = null,
        pronouns: String? = null,
        role: String? = null,
        institution: String? = null,
        campus: String? = null,
        faculty: String? = null,
        department: String? = null,
        programme: String? = null,
        graduationYear: String? = null,
        bio: String? = null,
        githubUrl: String? = null,
        profileImageUrl: String? = null,
        profileImageStoragePath: String? = null,
        coverImageUrl: String? = null,
        coverImageStoragePath: String? = null,
        skills: List<String>? = null,
        interests: List<String>? = null,
        academicInterests: List<String>? = null,
        researchInterests: List<String>? = null,
        portfolioLinks: List<PortfolioLinkDoc>? = null,
        mentorshipAvailable: Boolean? = null,
        guidanceTopics: List<String>? = null,
        verificationStatus: String? = null,
        themeMode: String? = null,
        onboardingCompleted: Boolean? = null,
        discoverable: Boolean? = null,
        messagingAvailability: String? = null,
        tosAccepted: Boolean? = null
    ): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid"
            val safeVerification = verificationStatus?.let {
                if (it == "Pending Verification") "Pending Verification" else "Unverified"
            }
            val cleanUsername = username?.let { ConversationIdFactory.normalizeUsername(it) }?.takeIf { it.length >= 3 }
            val reservedHandle = if (cleanUsername != null) reserveUniqueUsername(uid, cleanUsername) else null

            val sanitizedLinks = portfolioLinks?.mapNotNull { link ->
                val cleanUrl = link.url.trim()
                val cleanLabel = link.label.trim().take(40)
                if (cleanLabel.isNotEmpty() && ProfileValidation.isSafeHttpsUrl(cleanUrl)) {
                    mapOf("label" to cleanLabel, "url" to cleanUrl.take(300))
                } else null
            }?.take(8)

            val rawUpdates = mutableMapOf<String, Any?>(
                "fullName" to fullName?.trim()?.take(100),
                "username" to reservedHandle,
                "pronouns" to pronouns?.trim()?.take(32),
                "role" to role,
                "requestedRole" to role,
                "institution" to institution?.trim()?.take(120),
                "campus" to campus?.trim()?.take(120),
                "faculty" to faculty?.trim()?.take(120),
                "department" to department?.trim()?.take(120),
                "programme" to programme?.trim()?.take(120),
                "graduationYear" to graduationYear?.trim()?.take(16),
                "bio" to bio?.trim()?.take(300),
                "githubUrl" to githubUrl?.trim()?.take(200),
                "profileImageUrl" to profileImageUrl?.trim()?.take(500),
                "profileImageStoragePath" to profileImageStoragePath?.trim()?.take(300),
                "coverImageUrl" to coverImageUrl?.trim()?.take(500),
                "coverImageStoragePath" to coverImageStoragePath?.trim()?.take(300),
                "skills" to skills?.map { it.trim().take(40) }?.filter { it.isNotEmpty() }?.distinct()?.take(20),
                "interests" to interests?.map { it.trim().take(40) }?.filter { it.isNotEmpty() }?.distinct()?.take(15),
                "academicInterests" to academicInterests?.map { it.trim().take(40) }?.filter { it.isNotEmpty() }?.distinct()?.take(15),
                "researchInterests" to researchInterests?.map { it.trim().take(40) }?.filter { it.isNotEmpty() }?.distinct()?.take(15),
                "portfolioLinks" to sanitizedLinks,
                "mentorshipAvailable" to mentorshipAvailable,
                "guidanceTopics" to guidanceTopics?.map { it.trim().take(48) }?.filter { it.isNotEmpty() }?.distinct()?.take(10),
                "verificationStatus" to safeVerification,
                "themeMode" to themeMode?.takeIf { it in listOf("system", "light", "dark") },
                "onboardingCompleted" to onboardingCompleted,
                "discoverable" to discoverable,
                "messagingAvailability" to messagingAvailability?.takeIf { it in ProfilePrivacyEvaluator.MESSAGE_POLICY_OPTIONS },
                "tosAccepted" to tosAccepted,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val updates = rawUpdates.filterValues { it != null } as Map<String, Any>
            userDocRef(uid).update(updates).await()

            // Mirror public fields to publicProfiles/{uid} so authorized viewers immediately see updates
            val pubUpdates = mutableMapOf<String, Any?>(
                "displayName" to fullName?.trim()?.take(100),
                "username" to reservedHandle,
                "usernameLower" to reservedHandle?.lowercase(),
                "pronouns" to pronouns?.trim()?.take(32),
                "role" to role,
                "profileImageUrl" to profileImageUrl?.trim()?.take(500),
                "profileImageStoragePath" to profileImageStoragePath?.trim()?.take(300),
                "coverImageUrl" to coverImageUrl?.trim()?.take(500),
                "coverImageStoragePath" to coverImageStoragePath?.trim()?.take(300),
                "institution" to institution?.trim()?.take(120),
                "campus" to campus?.trim()?.take(120),
                "faculty" to faculty?.trim()?.take(120),
                "department" to department?.trim()?.take(120),
                "programme" to programme?.trim()?.take(120),
                "graduationYear" to graduationYear?.trim()?.take(16),
                "bio" to bio?.trim()?.take(300),
                "skills" to skills?.map { it.trim().take(40) }?.filter { it.isNotEmpty() }?.distinct()?.take(20),
                "interests" to interests?.map { it.trim().take(40) }?.filter { it.isNotEmpty() }?.distinct()?.take(15),
                "academicInterests" to academicInterests?.map { it.trim().take(40) }?.filter { it.isNotEmpty() }?.distinct()?.take(15),
                "researchInterests" to researchInterests?.map { it.trim().take(40) }?.filter { it.isNotEmpty() }?.distinct()?.take(15),
                "portfolioLinks" to sanitizedLinks,
                "mentorshipAvailable" to mentorshipAvailable,
                "guidanceTopics" to guidanceTopics?.map { it.trim().take(48) }?.filter { it.isNotEmpty() }?.distinct()?.take(10),
                "discoverable" to discoverable,
                "messagingAvailability" to messagingAvailability?.takeIf { it in ProfilePrivacyEvaluator.MESSAGE_POLICY_OPTIONS },
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            if (pubUpdates.size > 1) {
                try {
                    publicProfileRef(uid).update(pubUpdates).await()
                } catch (_: Exception) {
                    // Best-effort sync if doc not yet initialized
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun blockUser(targetUid: String, reason: String = "User blocked"): Result<Unit> {
        val uid = requireUserId()
        val ref = userDocRef(uid).collection("blocks").document(targetUid)
        return try {
            require(targetUid != uid) { "Cannot block yourself" }
            ref.set(
                mapOf(
                    "blockedUid" to targetUid,
                    "reason" to reason.take(200),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun unblockUser(targetUid: String): Result<Unit> {
        val uid = requireUserId()
        val ref = userDocRef(uid).collection("blocks").document(targetUid)
        return try {
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun submitSharedReport(
        targetType: String,
        targetId: String,
        reason: String
    ): Result<Unit> {
        val uid = requireUserId()
        val ref = db.collection("reports").document()
        return try {
            val safeType = if (targetType in listOf("user", "message", "post", "community", "scam", "impersonation")) {
                targetType
            } else "post"
            ref.set(
                mapOf(
                    "reporterId" to uid,
                    "targetType" to safeType,
                    "targetId" to targetId.take(128),
                    "reason" to reason.trim().take(1000).ifEmpty { "Reported by user" },
                    "status" to "open",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun submitSharedVerificationRequest(
        requestedRole: String,
        institutionalEmail: String,
        enrollmentId: String,
        documentStoragePath: String? = null
    ): Result<Unit> {
        val uid = requireUserId()
        val ref = db.collection("verificationRequests").document()
        return try {
            ref.set(
                mapOf<String, Any?>(
                    "userId" to uid,
                    "requestedRole" to requestedRole,
                    "institutionalEmail" to institutionalEmail.trim().take(160),
                    "enrollmentId" to enrollmentId.trim().take(80),
                    "documentPath" to documentStoragePath?.take(300),
                    "status" to "pending_review",
                    "createdAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
            ).await()
            updateProfile(verificationStatus = "Pending Verification")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun submitSharedProjectApplication(
        projectId: String,
        role: String,
        pitch: String
    ): Result<Unit> {
        val uid = requireUserId()
        val ref = db.collection("projects").document(projectId).collection("applications").document(uid)
        return try {
            ref.set(
                mapOf(
                    "applicantId" to uid,
                    "role" to role.trim().take(80),
                    "pitch" to pitch.trim().take(1000),
                    "status" to "pending",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // If project doc doesn't exist yet in Firestore (demo project), still succeed via user record
            Result.failure(e)
        }
    }

    suspend fun submitSharedEventRegistration(eventId: String, teamName: String): Result<Unit> {
        val uid = requireUserId()
        val ref = db.collection("events").document(eventId).collection("registrations").document(uid)
        return try {
            ref.set(
                mapOf(
                    "applicantId" to uid,
                    "teamName" to teamName.trim().take(120).ifEmpty { "Individual" },
                    "status" to "registered",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteAccountCompletely(context: Context, currentUsername: String): Result<Unit> {
        val uid = requireUserId()
        return try {
            FcmTokenManager.removeCurrentTokenOnLogout(context)

            // Prefer authoritative server-side deletion (`purgeUserData`) which cleans Storage,
            // _phoneLookupIndex, conversations, usernames, Firestore docs, and Firebase Auth.
            val serverPurgeSucceeded = runCatching {
                functions.getHttpsCallable("purgeUserData").call().await()
                true
            }.getOrDefault(false)

            if (serverPurgeSucceeded) {
                return Result.success(Unit)
            }

            // Fallback client-side owner-scoped purge when Blaze Cloud Functions are not yet deployed
            val subcollections = listOf(
                "devices",
                "deviceTokens",
                "blocks",
                "conversationIndex",
                "savedContent",
                "savedPosts",
                "hiddenContent",
                "notifications",
                "records",
                "settings"
            )
            for (sub in subcollections) {
                val snap = userDocRef(uid).collection(sub).limit(250).get().await()
                if (!snap.isEmpty) {
                    val batch = db.batch()
                    snap.documents.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            }

            val ownerRef = db.collection("usernameOwners").document(uid)
            val ownerSnap = ownerRef.get().await()
            val pointerHandle = ownerSnap.getString("usernameLower").orEmpty()
            val cleanHandle = pointerHandle.ifBlank { ConversationIdFactory.normalizeUsername(currentUsername) }

            val cleanupBatch = db.batch()
            if (cleanHandle.length >= 3) {
                val unameRef = db.collection("usernames").document(cleanHandle)
                val unameSnap = unameRef.get().await()
                if (unameSnap.exists() && unameSnap.getString("uid") == uid) {
                    cleanupBatch.delete(unameRef)
                }
            }
            if (ownerSnap.exists()) {
                cleanupBatch.delete(ownerRef)
            }
            cleanupBatch.delete(publicProfileRef(uid))
            cleanupBatch.delete(userDocRef(uid))
            cleanupBatch.commit().await()

            auth.currentUser?.delete()?.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // =========================================================================
    // 5. OWNER-SCOPED ACTIVITY RECORDS (SAVED, FOLDERS, CHAT PREFS)
    // =========================================================================
    suspend fun upsertRecord(
        recordId: String,
        recordType: String,
        targetId: String,
        title: String,
        subtitle: String = "",
        category: String = "",
        status: String = "Active",
        notes: String = ""
    ): Result<Unit> {
        var docPath = "users/unauthenticated/records/$recordId"
        return try {
            val uid = requireUserId()
            val safeId = recordId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)
            require(safeId.isNotEmpty()) { "Record ID cannot be empty" }
            val docRef = userDocRef(uid).collection("records").document(safeId)
            docPath = docRef.path
            val existing = docRef.get().await()
            if (existing.exists()) {
                val updates = mapOf<String, Any?>(
                    "title" to title.trim().take(160).ifEmpty { "Item" },
                    "subtitle" to subtitle.trim().take(240),
                    "status" to status.trim().take(40).ifEmpty { "Active" },
                    "notes" to notes.trim().take(1000),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.update(updates).await()
            } else {
                val payload = mapOf<String, Any?>(
                    "userId" to uid,
                    "recordType" to recordType,
                    "targetId" to targetId.trim().take(100).ifEmpty { safeId },
                    "title" to title.trim().take(160).ifEmpty { "Item" },
                    "subtitle" to subtitle.trim().take(240).takeIf { it.isNotEmpty() },
                    "category" to category.trim().take(80).takeIf { it.isNotEmpty() },
                    "status" to status.trim().take(40).ifEmpty { "Active" },
                    "notes" to notes.trim().take(1000).takeIf { it.isNotEmpty() },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteRecord(recordId: String): Result<Unit> {
        var docPath = "users/unauthenticated/records/$recordId"
        return try {
            val uid = requireUserId()
            val safeId = recordId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)
            val docRef = userDocRef(uid).collection("records").document(safeId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private fun handleFlowError(error: Throwable, op: OperationType, path: String, uid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }
}
