package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.R
import com.example.data.FeatureFlags
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.*
import com.example.media.SocialMediaEngine
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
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
import java.util.Date
import java.util.UUID

data class FeedPageResult(
    val posts: List<SharedPostDoc>,
    val nextCursor: String? = null,
    val hasMore: Boolean = false,
    val usedCloudFunction: Boolean = false
)

data class PostPublishRequest(
    val contentType: SocialContentType,
    val caption: String,
    val category: String,
    val visibility: String,
    val communityId: String = "",
    val skills: List<String> = emptyList(),
    val topics: List<String> = emptyList(),
    val repoLink: String = "",
    val pollOptions: List<String> = emptyList(),
    val mediaUris: List<Uri> = emptyList(),
    val authorName: String,
    val authorHandle: String,
    val institution: String,
    val institutionId: String
)

data class StoryPublishRequest(
    val caption: String,
    val visibility: String,
    val communityId: String = "",
    val mediaUri: Uri,
    val authorName: String,
    val institution: String,
    val institutionId: String
)

/**
 * Authoritative Phase 4 Social Network, Explore Feed, Stories, Publishing Pipeline, and Universal Search repository.
 */
class SocialNetworkRepository(
    private val db: FirebaseFirestore,
    private val storageRepository: StorageRepository = StorageRepository(),
    private val auth: FirebaseAuth = Firebase.auth,
    private val functions: FirebaseFunctions = Firebase.functions("us-central1")
) {
    constructor(context: Context, storageRepository: StorageRepository = StorageRepository()) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        storageRepository = storageRepository
    )

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Sign in required.")

    // =========================================================================
    // 1. SOCIAL RELATIONSHIPS (FOLLOWS, CONNECTIONS, HIDDEN CONTENT, NOTIFS)
    // =========================================================================

    fun observeFollowingEdges(uid: String): Flow<List<FollowEdgeDoc>> = flow {
        val current = requireUid()
        check(current == uid) { "Session mismatch" }
        emitAll(
            db.collection("follows")
                .whereEqualTo("followerUid", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(FollowEdgeDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { emit(emptyList()) }
        )
    }

    fun observeFollowerEdges(uid: String): Flow<List<FollowEdgeDoc>> = flow {
        val current = requireUid()
        check(current == uid) { "Session mismatch" }
        emitAll(
            db.collection("follows")
                .whereEqualTo("followingUid", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(FollowEdgeDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { emit(emptyList()) }
        )
    }

    fun observeConnections(uid: String): Flow<List<ConnectionEdgeDoc>> = flow {
        val current = requireUid()
        check(current == uid) { "Session mismatch" }
        emitAll(
            db.collection("connections")
                .whereArrayContains("participantIds", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ConnectionEdgeDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { emit(emptyList()) }
        )
    }

    fun observeHiddenContent(uid: String): Flow<List<HiddenContentDoc>> = flow {
        val current = requireUid()
        check(current == uid) { "Session mismatch" }
        emitAll(
            db.collection("users").document(uid).collection("hiddenContent")
                .snapshots()
                .map { snap ->
                    snap.toObjects(HiddenContentDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { emit(emptyList()) }
        )
    }

    fun observeUserNotifications(uid: String): Flow<List<SocialNotificationDoc>> = flow {
        val current = requireUid()
        check(current == uid) { "Session mismatch" }
        emitAll(
            db.collection("users").document(uid).collection("notifications")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SocialNotificationDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { emit(emptyList()) }
        )
    }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> {
        return try {
            val uid = requireUid()
            db.collection("users").document(uid)
                .collection("notifications").document(notificationId)
                .update("read", true)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun followUser(targetUid: String, requireApproval: Boolean = false): Result<Unit> {
        val uid = requireUid()
        if (targetUid.isBlank() || targetUid == uid) {
            return Result.failure(IllegalArgumentException("Cannot follow your own account."))
        }
        val edgeId = CanonicalRelationshipIds.followId(uid, targetUid)
        val ref = db.collection("follows").document(edgeId)
        return try {
            val now = FieldValue.serverTimestamp()
            ref.set(
                mapOf(
                    "followerUid" to uid,
                    "followingUid" to targetUid,
                    "status" to if (requireApproval) "pending" else "active",
                    "createdAt" to now,
                    "updatedAt" to now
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

    suspend fun unfollowUser(targetUid: String): Result<Unit> {
        val uid = requireUid()
        val edgeId = CanonicalRelationshipIds.followId(uid, targetUid)
        val ref = db.collection("follows").document(edgeId)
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

    suspend fun approveFollowRequest(followerUid: String): Result<Unit> {
        val uid = requireUid()
        val edgeId = CanonicalRelationshipIds.followId(followerUid, uid)
        val ref = db.collection("follows").document(edgeId)
        return try {
            ref.update(
                mapOf(
                    "status" to "active",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun declineFollowRequest(followerUid: String): Result<Unit> {
        val uid = requireUid()
        val edgeId = CanonicalRelationshipIds.followId(followerUid, uid)
        val ref = db.collection("follows").document(edgeId)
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

    suspend fun sendConnectionRequest(targetUid: String): Result<Unit> {
        val uid = requireUid()
        if (targetUid.isBlank() || targetUid == uid) {
            return Result.failure(IllegalArgumentException("Cannot connect with yourself."))
        }
        val connId = CanonicalRelationshipIds.connectionId(uid, targetUid)
        val ref = db.collection("connections").document(connId)
        return try {
            val now = FieldValue.serverTimestamp()
            val participants = listOf(uid, targetUid).sorted()
            ref.set(
                mapOf(
                    "userAUid" to participants[0],
                    "userBUid" to participants[1],
                    "participantIds" to participants,
                    "requesterUid" to uid,
                    "status" to "pending",
                    "createdAt" to now,
                    "updatedAt" to now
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

    suspend fun acceptConnectionRequest(peerUid: String): Result<Unit> {
        val uid = requireUid()
        val connId = CanonicalRelationshipIds.connectionId(uid, peerUid)
        val ref = db.collection("connections").document(connId)
        return try {
            ref.update(
                mapOf(
                    "status" to "accepted",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun declineConnectionRequest(peerUid: String): Result<Unit> {
        val uid = requireUid()
        val connId = CanonicalRelationshipIds.connectionId(uid, peerUid)
        val ref = db.collection("connections").document(connId)
        return try {
            ref.update(
                mapOf(
                    "status" to "declined",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun removeConnection(peerUid: String): Result<Unit> {
        val uid = requireUid()
        val connId = CanonicalRelationshipIds.connectionId(uid, peerUid)
        val ref = db.collection("connections").document(connId)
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
    // 2. 12-STEP AUTHORITATIVE POST PUBLISHING PIPELINE
    // =========================================================================

    /**
     * Executes the full 12-step SRS publishing pipeline:
     * 1-2. Local draft & media selection ->
     * 3. Validate MIME, size (<=10MB image / <=25MB video) & duration (<=60s video) ->
     * 4. Initialize authorized media/{mediaId} record ->
     * 5-6. Upload media to Cloud Storage posts/{postId}/{mediaId} & validate ->
     * 7. Extract and upload JPEG thumbnail ->
     * 8-10. Create authorized posts/{postId} document ->
     * Returns Result<String> (postId) or meaningful failure without ever inserting a fake local post.
     */
    suspend fun publishPostWithPipeline(
        context: Context,
        request: PostPublishRequest,
        onStepChanged: (String) -> Unit = {},
        onUploadProgress: (Float) -> Unit = {}
    ): Result<String> {
        val uid = requireUid()
        val cleanCaption = request.caption.trim()
        val cleanPollOptions = request.pollOptions.map { it.trim() }.filter { it.isNotBlank() }.take(6)

        if (cleanCaption.isBlank() && request.mediaUris.isEmpty()) {
            return Result.failure(IllegalArgumentException("Add text or attach media before publishing."))
        }
        if (request.contentType == SocialContentType.POLL && cleanPollOptions.size < 2) {
            return Result.failure(IllegalArgumentException("Polls require at least 2 options."))
        }
        if (request.contentType == SocialContentType.VIDEO && request.mediaUris.isEmpty()) {
            return Result.failure(IllegalArgumentException("Select a video (up to 60 seconds / 25 MB) before publishing."))
        }
        if (request.mediaUris.size > FeatureFlags.MAX_POST_MEDIA_ITEMS) {
            return Result.failure(
                IllegalArgumentException("You can attach up to ${FeatureFlags.MAX_POST_MEDIA_ITEMS} media items per post.")
            )
        }

        val postId = db.collection("posts").document().id
        val safeVisibility = if (request.visibility in listOf("public", "institution", "community", "connections", "private")) {
            request.visibility
        } else "public"

        return try {
            val uploadedUrls = mutableListOf<String>()
            val uploadedPaths = mutableListOf<String>()
            val uploadedMediaIds = mutableListOf<String>()
            var resolvedMediaType = "none"
            var thumbnailUrl = ""
            var thumbnailStoragePath = ""

            if (request.mediaUris.isNotEmpty()) {
                onStepChanged("Validating media...")
                val metas = request.mediaUris.map { uri ->
                    SocialMediaEngine.readMediaMetadata(context, uri)
                }

                for (meta in metas) {
                    val validation = if (meta.isVideo) {
                        VideoUploadPolicy.validateVideo(meta.mimeType, meta.sizeBytes, meta.durationMs)
                    } else {
                        VideoUploadPolicy.validateImage(meta.mimeType, meta.sizeBytes)
                    }
                    if (!validation.valid) {
                        return Result.failure(IllegalArgumentException(validation.errorMessage))
                    }
                }

                resolvedMediaType = when {
                    metas.any { it.isVideo } -> "video"
                    metas.size > 1 -> "multi_image"
                    else -> "image"
                }

                val totalItems = metas.size
                metas.forEachIndexed { idx, meta ->
                    val ext = storageRepository.extensionForMime(meta.mimeType)
                    val mediaId = "med_${System.currentTimeMillis()}_${idx}_${UUID.randomUUID().toString().replace("-", "").take(8)}.$ext"
                    val storagePath = "posts/$postId/$mediaId"

                    // Step 4: Initialize authorized pending media record
                    onStepChanged("Initializing upload ${idx + 1}/$totalItems...")
                    initializePendingMediaRecord(
                        mediaId = mediaId,
                        ownerUid = uid,
                        accessScope = "post",
                        parentId = postId,
                        storagePath = storagePath,
                        mimeType = meta.mimeType,
                        sizeBytes = meta.sizeBytes
                    )

                    // Step 5-6: Upload to Cloud Storage & validate completion
                    onStepChanged("Uploading media ${idx + 1}/$totalItems...")
                    val uploadRes = storageRepository.uploadPostMedia(
                        context = context,
                        postId = postId,
                        uri = meta.uri,
                        visibility = safeVisibility,
                        mediaIdOverride = mediaId,
                        onProgress = { pct ->
                            val overall = (idx.toFloat() + pct) / totalItems.toFloat()
                            onUploadProgress(overall.coerceIn(0f, 0.9f))
                        }
                    )
                    if (uploadRes.isFailure) {
                        return Result.failure(
                            uploadRes.exceptionOrNull()
                                ?: IllegalStateException("Media upload failed at item ${idx + 1}.")
                        )
                    }
                    val uploaded = uploadRes.getOrThrow()
                    uploadedPaths += uploaded.storagePath
                    uploadedMediaIds += uploaded.mediaId
                    if (!uploaded.downloadUrl.isNullOrBlank()) {
                        uploadedUrls += uploaded.downloadUrl
                    }

                    // Mark media record uploaded
                    finalizeMediaRecord(mediaId = uploaded.mediaId, sizeBytes = uploaded.sizeBytes)

                    // Step 7: Extract and upload thumbnail for primary media item
                    if (idx == 0) {
                        onStepChanged("Generating thumbnail...")
                        val thumbFile = SocialMediaEngine.extractLocalThumbnail(
                            context = context,
                            uri = meta.uri,
                            isVideo = meta.isVideo
                        )
                        if (thumbFile != null) {
                            val thumbId = "thumb_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(8)}.jpg"
                            initializePendingMediaRecord(
                                mediaId = thumbId,
                                ownerUid = uid,
                                accessScope = "post",
                                parentId = postId,
                                storagePath = "posts/$postId/$thumbId",
                                mimeType = "image/jpeg",
                                sizeBytes = thumbFile.length()
                            )
                            val thumbRes = storageRepository.uploadPostLocalFile(
                                postId = postId,
                                file = thumbFile,
                                mimeType = "image/jpeg",
                                visibility = safeVisibility,
                                mediaIdOverride = thumbId
                            )
                            thumbRes.getOrNull()?.let { tr ->
                                thumbnailStoragePath = tr.storagePath
                                thumbnailUrl = tr.downloadUrl.orEmpty()
                                uploadedMediaIds += tr.mediaId
                                finalizeMediaRecord(tr.mediaId, tr.sizeBytes)
                            }
                            runCatching { thumbFile.delete() }
                        }
                    }
                }
            }

            // Step 8-10: Create authorized post document
            onStepChanged("Publishing update...")
            onUploadProgress(0.95f)
            val now = FieldValue.serverTimestamp()
            val payload = mutableMapOf<String, Any>(
                "authorId" to uid,
                "authorName" to request.authorName.trim().take(100).ifEmpty { "CollTalk Member" },
                "authorHandle" to request.authorHandle.trim().take(60),
                "institution" to request.institution.trim().take(120),
                "institutionId" to request.institutionId.trim().take(64),
                "communityId" to request.communityId.trim().take(64),
                "contentType" to request.contentType.wireValue,
                "category" to request.category.trim().take(60).ifEmpty { request.contentType.defaultCategory },
                "caption" to cleanCaption.take(2000),
                "mediaType" to resolvedMediaType,
                "mediaKey" to "", // Explicitly empty: ZERO predetermined demo drawables on production posts
                "repoLink" to request.repoLink.trim().take(240),
                "skills" to request.skills.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(10),
                "topics" to request.topics.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(10),
                "visibility" to safeVisibility,
                "moderationStatus" to "active",
                "commentCount" to 0L,
                "reactionCount" to 0L,
                "createdAt" to now,
                "updatedAt" to now
            )
            if (uploadedUrls.isNotEmpty()) {
                payload["mediaUrl"] = uploadedUrls.first()
                payload["mediaUrls"] = uploadedUrls.take(5)
            }
            if (uploadedPaths.isNotEmpty()) {
                payload["mediaStoragePath"] = uploadedPaths.first()
                payload["mediaStoragePaths"] = uploadedPaths.take(5)
            }
            if (thumbnailUrl.isNotBlank()) payload["thumbnailUrl"] = thumbnailUrl
            if (thumbnailStoragePath.isNotBlank()) payload["thumbnailStoragePath"] = thumbnailStoragePath
            if (uploadedMediaIds.isNotEmpty()) payload["mediaIds"] = uploadedMediaIds.take(10)
            if (cleanPollOptions.size >= 2) payload["pollOptions"] = cleanPollOptions

            db.collection("posts").document(postId).set(payload).await()
            onUploadProgress(1f)
            Result.success(postId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "posts/$postId")
            Result.failure(e)
        }
    }

    private suspend fun initializePendingMediaRecord(
        mediaId: String,
        ownerUid: String,
        accessScope: String,
        parentId: String,
        storagePath: String,
        mimeType: String,
        sizeBytes: Long
    ) {
        // Try server-side callable first (which also syncs to storage auth mirror); fall back to owner-scoped write
        val callableOk = runCatching {
            functions.getHttpsCallable("initializeMediaUpload").call(
                mapOf(
                    "mediaId" to mediaId,
                    "accessScope" to accessScope,
                    "parentId" to parentId,
                    "storagePath" to storagePath,
                    "mimeType" to mimeType,
                    "sizeBytes" to sizeBytes
                )
            ).await()
            true
        }.getOrDefault(false)

        if (!callableOk) {
            runCatching {
                db.collection("media").document(mediaId).set(
                    mapOf(
                        "ownerUid" to ownerUid,
                        "accessScope" to accessScope,
                        "parentId" to parentId,
                        "storagePath" to storagePath,
                        "mimeType" to mimeType,
                        "sizeBytes" to sizeBytes.coerceAtLeast(1L),
                        "uploadStatus" to "pending",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        }
    }

    private suspend fun finalizeMediaRecord(mediaId: String, sizeBytes: Long) {
        runCatching {
            db.collection("media").document(mediaId).update(
                mapOf(
                    "uploadStatus" to "uploaded",
                    "sizeBytes" to sizeBytes.coerceAtLeast(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    // =========================================================================
    // 3. POST INTERACTIONS (REACTIONS, THREADED COMMENTS, POLLS, EDIT/DELETE/HIDE)
    // =========================================================================

    suspend fun setPostReaction(postId: String, reactionType: String?): Result<Unit> {
        val uid = requireUid()
        val ref = db.collection("posts").document(postId).collection("reactions").document(uid)
        return try {
            if (reactionType.isNullOrBlank()) {
                ref.delete().await()
            } else {
                val safeType = PostReactionType.fromWire(reactionType)?.wireValue ?: "like"
                ref.set(
                    mapOf(
                        "uid" to uid,
                        "type" to safeType,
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

    fun observePostComments(postId: String): Flow<List<PostCommentDoc>> = flow {
        requireUid()
        emitAll(
            db.collection("posts").document(postId).collection("comments")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limit(120)
                .snapshots()
                .map { snap ->
                    snap.toObjects(PostCommentDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { emit(emptyList()) }
        )
    }

    suspend fun addThreadedComment(
        postId: String,
        authorName: String,
        text: String,
        parentCommentId: String = "",
        replyToAuthorName: String = ""
    ): Result<Unit> {
        val uid = requireUid()
        val ref = db.collection("posts").document(postId).collection("comments").document()
        return try {
            val payload = mutableMapOf<String, Any>(
                "authorId" to uid,
                "authorName" to authorName.trim().take(80).ifEmpty { "Student" },
                "text" to text.trim().take(1000),
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (parentCommentId.isNotBlank()) {
                payload["parentCommentId"] = parentCommentId.take(128)
            }
            if (replyToAuthorName.isNotBlank()) {
                payload["replyToAuthorName"] = replyToAuthorName.trim().take(80)
            }
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    fun observePostPollVotes(postId: String): Flow<List<PostPollVoteDoc>> = flow {
        requireUid()
        emitAll(
            db.collection("posts").document(postId).collection("pollVotes")
                .snapshots()
                .map { snap ->
                    snap.toObjects(PostPollVoteDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { emit(emptyList()) }
        )
    }

    suspend fun voteOnPostPoll(postId: String, optionIndex: Int): Result<Unit> {
        val uid = requireUid()
        val ref = db.collection("posts").document(postId).collection("pollVotes").document(uid)
        return try {
            require(optionIndex in 0..5) { "Invalid poll option index." }
            val now = FieldValue.serverTimestamp()
            ref.set(
                mapOf(
                    "uid" to uid,
                    "optionIndex" to optionIndex,
                    "createdAt" to now
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun editPost(
        postId: String,
        caption: String,
        category: String,
        visibility: String,
        skills: List<String>,
        topics: List<String>,
        repoLink: String
    ): Result<Unit> {
        requireUid()
        val ref = db.collection("posts").document(postId)
        val safeVisibility = if (visibility in listOf("public", "institution", "community", "connections", "private")) {
            visibility
        } else "public"
        return try {
            ref.update(
                mapOf(
                    "caption" to caption.trim().take(2000),
                    "category" to category.trim().take(60),
                    "visibility" to safeVisibility,
                    "skills" to skills.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(10),
                    "topics" to topics.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(10),
                    "repoLink" to repoLink.trim().take(240),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun deletePost(postId: String): Result<Unit> {
        requireUid()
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

    suspend fun hideContent(
        targetId: String,
        targetType: String = "post",
        reason: String = "hide"
    ): Result<Unit> {
        val uid = requireUid()
        val safeId = targetId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)
        val safeType = if (targetType in listOf("post", "story", "video", "topic")) targetType else "post"
        val safeReason = if (reason in listOf("hide", "not_interested", "reported")) reason else "hide"
        val ref = db.collection("users").document(uid).collection("hiddenContent").document(safeId)
        return try {
            ref.set(
                mapOf(
                    "targetId" to targetId.take(128),
                    "targetType" to safeType,
                    "reason" to safeReason,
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

    // =========================================================================
    // 4. 24-HOUR STORIES (PUBLISH, AUTHORIZED FETCH, VIEWERS, DELETE)
    // =========================================================================

    suspend fun publishStoryWithPipeline(
        context: Context,
        request: StoryPublishRequest,
        onStepChanged: (String) -> Unit = {},
        onUploadProgress: (Float) -> Unit = {}
    ): Result<String> {
        val uid = requireUid()
        val storyId = db.collection("stories").document().id
        val safeVisibility = if (request.visibility in listOf("public", "institution", "community", "connections", "private")) {
            request.visibility
        } else "public"

        return try {
            onStepChanged("Validating story media...")
            val meta = SocialMediaEngine.readMediaMetadata(context, request.mediaUri)
            val validation = if (meta.isVideo) {
                VideoUploadPolicy.validateVideo(meta.mimeType, meta.sizeBytes, meta.durationMs)
            } else {
                VideoUploadPolicy.validateImage(meta.mimeType, meta.sizeBytes)
            }
            if (!validation.valid) {
                return Result.failure(IllegalArgumentException(validation.errorMessage))
            }

            val ext = storageRepository.extensionForMime(meta.mimeType)
            val mediaId = "med_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(8)}.$ext"
            val storagePath = "stories/$storyId/$mediaId"

            onStepChanged("Initializing story upload...")
            initializePendingMediaRecord(
                mediaId = mediaId,
                ownerUid = uid,
                accessScope = "story",
                parentId = storyId,
                storagePath = storagePath,
                mimeType = meta.mimeType,
                sizeBytes = meta.sizeBytes
            )

            onStepChanged("Uploading story media...")
            val uploadRes = storageRepository.uploadStoryMedia(
                context = context,
                storyId = storyId,
                uri = request.mediaUri,
                mediaIdOverride = mediaId,
                onProgress = { onUploadProgress(it.coerceIn(0f, 0.85f)) }
            )
            if (uploadRes.isFailure) {
                return Result.failure(
                    uploadRes.exceptionOrNull() ?: IllegalStateException("Story media upload failed.")
                )
            }
            val uploaded = uploadRes.getOrThrow()
            finalizeMediaRecord(uploaded.mediaId, uploaded.sizeBytes)

            var thumbStoragePath = ""
            onStepChanged("Generating story thumbnail...")
            val thumbFile = SocialMediaEngine.extractLocalThumbnail(context, request.mediaUri, meta.isVideo)
            if (thumbFile != null) {
                val thumbId = "thumb_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(8)}.jpg"
                initializePendingMediaRecord(
                    mediaId = thumbId,
                    ownerUid = uid,
                    accessScope = "story",
                    parentId = storyId,
                    storagePath = "stories/$storyId/$thumbId",
                    mimeType = "image/jpeg",
                    sizeBytes = thumbFile.length()
                )
                val tr = storageRepository.uploadStoryLocalFile(
                    storyId = storyId,
                    file = thumbFile,
                    mimeType = "image/jpeg",
                    mediaIdOverride = thumbId
                )
                tr.getOrNull()?.let {
                    thumbStoragePath = it.storagePath
                    finalizeMediaRecord(it.mediaId, it.sizeBytes)
                }
                runCatching { thumbFile.delete() }
            }

            onStepChanged("Publishing 24h story...")
            onUploadProgress(0.95f)
            val nowMs = System.currentTimeMillis()
            val expiresAt = Timestamp(Date(StoryExpiryPolicy.computeExpiresAtMs(nowMs)))
            val payload = mutableMapOf<String, Any>(
                "authorId" to uid,
                "authorName" to request.authorName.trim().take(100).ifEmpty { "CollTalk Member" },
                "institution" to request.institution.trim().take(120),
                "institutionId" to request.institutionId.trim().take(64),
                "communityId" to request.communityId.trim().take(64),
                "caption" to request.caption.trim().take(500),
                "mediaStoragePath" to uploaded.storagePath,
                "mediaType" to if (meta.isVideo) "video" else "image",
                "visibility" to safeVisibility,
                "expiresAt" to expiresAt,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (thumbStoragePath.isNotBlank()) {
                payload["thumbnailStoragePath"] = thumbStoragePath
            }

            db.collection("stories").document(storyId).set(payload).await()
            onUploadProgress(1f)
            Result.success(storyId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "stories/$storyId")
            Result.failure(e)
        }
    }

    suspend fun fetchAuthorizedStories(blockedUids: Set<String> = emptySet()): Result<List<StoryDoc>> {
        val uid = requireUid()
        val nowMs = System.currentTimeMillis()
        return try {
            // Prefer authoritative server-filtered callable
            val cloudStories = runCatching {
                val res = functions.getHttpsCallable("getAuthorizedStories")
                    .call(mapOf("limit" to 40))
                    .await()
                parseStoriesFromCallable(res.getData())
            }.getOrNull()

            if (cloudStories != null) {
                val active = cloudStories.filter { story ->
                    story.authorId !in blockedUids &&
                        StoryExpiryPolicy.isStoryActive(story.expiresAt?.toDate()?.time ?: 0L, nowMs)
                }
                return Result.success(active)
            }

            // Fallback when Blaze Cloud Functions are not yet deployed:
            // Query owner's own stories + authorized users/{uid}/storyFeed items.
            val ownSnap = db.collection("stories")
                .whereEqualTo("authorId", uid)
                .limit(20)
                .get()
                .await()
            val ownStories = ownSnap.toObjects(StoryDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val feedSnap = runCatching {
                db.collection("users").document(uid).collection("storyFeed")
                    .limit(30)
                    .get()
                    .await()
            }.getOrNull()
            val feedStories = feedSnap?.toObjects(StoryDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE).orEmpty()

            val merged = (ownStories + feedStories)
                .associateBy { it.id }
                .values
                .filter { story ->
                    story.authorId !in blockedUids &&
                        StoryExpiryPolicy.isStoryActive(story.expiresAt?.toDate()?.time ?: 0L, nowMs)
                }
                .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }

            Result.success(merged)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordStoryView(storyId: String, viewerName: String): Result<Unit> {
        val uid = requireUid()
        val ref = db.collection("stories").document(storyId).collection("viewers").document(uid)
        return try {
            ref.set(
                mapOf(
                    "uid" to uid,
                    "viewerName" to viewerName.trim().take(80).ifEmpty { "Member" },
                    "viewedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeStoryViewers(storyId: String): Flow<List<StoryViewerDoc>> = flow {
        requireUid()
        emitAll(
            db.collection("stories").document(storyId).collection("viewers")
                .orderBy("viewedAt", Query.Direction.DESCENDING)
                .limit(100)
                .snapshots()
                .map { snap ->
                    snap.toObjects(StoryViewerDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { emit(emptyList()) }
        )
    }

    suspend fun deleteStory(storyId: String): Result<Unit> {
        requireUid()
        return try {
            db.collection("stories").document(storyId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // =========================================================================
    // 5. AUTHORIZED FEED & UNIVERSAL SEARCH (ALL 9 ENTITIES)
    // =========================================================================

    suspend fun fetchAuthorizedFeed(
        mode: String = "for_you",
        myCampusOnly: Boolean = false,
        topicFilter: String = "",
        sortMode: String = "recommended",
        cursor: String? = null,
        limit: Int = 20
    ): Result<FeedPageResult> {
        val uid = requireUid()
        return try {
            val payload = mutableMapOf<String, Any>(
                "mode" to mode,
                "myCampusOnly" to myCampusOnly,
                "topicFilter" to topicFilter,
                "sortMode" to sortMode,
                "limit" to limit
            )
            if (!cursor.isNullOrBlank()) payload["cursor"] = cursor

            val cloudRes = runCatching {
                val res = functions.getHttpsCallable("getAuthorizedFeed").call(payload).await()
                parseFeedFromCallable(res.getData())
            }.getOrNull()

            if (cloudRes != null) {
                return Result.success(cloudRes)
            }

            // Fallback when Cloud Functions aren't deployed: read owner's own posts + authorized feedItems
            val ownSnap = db.collection("posts")
                .whereEqualTo("authorId", uid)
                .limit(40)
                .get()
                .await()
            val ownPosts = ownSnap.toObjects(SharedPostDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val feedSnap = runCatching {
                db.collection("users").document(uid).collection("feedItems")
                    .limit(40)
                    .get()
                    .await()
            }.getOrNull()
            val fanoutPosts = feedSnap?.toObjects(SharedPostDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE).orEmpty()

            val merged = (ownPosts + fanoutPosts)
                .associateBy { it.id }
                .values
                .filter { it.moderationStatus == "active" }
                .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }

            Result.success(
                FeedPageResult(
                    posts = merged,
                    nextCursor = null,
                    hasMore = false,
                    usedCloudFunction = false
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun universalSearch(
        query: String,
        category: String = "all"
    ): Result<UniversalSearchResult> {
        requireUid()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            return Result.success(UniversalSearchResult(query = trimmed))
        }
        return try {
            val res = functions.getHttpsCallable("universalSearch")
                .call(mapOf("query" to trimmed, "category" to category.lowercase(), "limit" to 12))
                .await()
            val parsed = parseUniversalSearchFromCallable(trimmed, res.getData())
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // =========================================================================
    // CALLABLE PAYLOAD PARSERS
    // =========================================================================

    @Suppress("UNCHECKED_CAST")
    private fun parseFeedFromCallable(raw: Any?): FeedPageResult {
        val map = raw as? Map<String, Any?> ?: return FeedPageResult(emptyList(), usedCloudFunction = true)
        val rawItems = map["items"] as? List<Map<String, Any?>> ?: emptyList()
        val posts = rawItems.mapNotNull { item -> mapToSharedPostDoc(item) }
        val nextCursor = map["nextCursor"] as? String
        val hasMore = (map["hasMore"] as? Boolean) ?: (nextCursor != null)
        return FeedPageResult(
            posts = posts,
            nextCursor = nextCursor,
            hasMore = hasMore,
            usedCloudFunction = true
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseStoriesFromCallable(raw: Any?): List<StoryDoc> {
        val map = raw as? Map<String, Any?> ?: return emptyList()
        val rawItems = map["items"] as? List<Map<String, Any?>> ?: emptyList()
        return rawItems.mapNotNull { item ->
            val id = item["id"] as? String ?: return@mapNotNull null
            StoryDoc(
                id = id,
                authorId = item["authorId"] as? String ?: "",
                authorName = item["authorName"] as? String ?: "",
                institution = item["institution"] as? String ?: "",
                institutionId = item["institutionId"] as? String ?: "",
                communityId = item["communityId"] as? String ?: "",
                caption = item["caption"] as? String ?: "",
                mediaUrl = item["mediaUrl"] as? String ?: "",
                mediaStoragePath = item["mediaStoragePath"] as? String ?: "",
                thumbnailUrl = item["thumbnailUrl"] as? String ?: "",
                thumbnailStoragePath = item["thumbnailStoragePath"] as? String ?: "",
                mediaType = item["mediaType"] as? String ?: "image",
                visibility = item["visibility"] as? String ?: "public",
                expiresAt = parseCallableTimestamp(item["expiresAt"]),
                createdAt = parseCallableTimestamp(item["createdAt"])
            )
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseUniversalSearchFromCallable(query: String, raw: Any?): UniversalSearchResult {
        val map = raw as? Map<String, Any?> ?: return UniversalSearchResult(query = query)
        val rawUsers = map["users"] as? List<Map<String, Any?>> ?: emptyList()
        val rawCommunities = map["communities"] as? List<Map<String, Any?>> ?: emptyList()
        val rawInstitutions = map["institutions"] as? List<Map<String, Any?>> ?: emptyList()
        val rawPosts = map["posts"] as? List<Map<String, Any?>> ?: emptyList()
        val rawProjects = map["projects"] as? List<Map<String, Any?>> ?: emptyList()
        val rawEvents = map["events"] as? List<Map<String, Any?>> ?: emptyList()
        val rawOpportunities = map["opportunities"] as? List<Map<String, Any?>> ?: emptyList()
        val rawAlumni = map["alumni"] as? List<Map<String, Any?>> ?: emptyList()
        val rawMentors = map["mentors"] as? List<Map<String, Any?>> ?: emptyList()

        val users = rawUsers.mapNotNull { u ->
            val uid = (u["uid"] as? String) ?: (u["id"] as? String) ?: return@mapNotNull null
            PublicProfileDoc(
                id = uid,
                uid = uid,
                displayName = u["displayName"] as? String ?: "",
                username = u["username"] as? String ?: "",
                usernameLower = (u["username"] as? String ?: "").lowercase(),
                profileImageUrl = u["profileImageUrl"] as? String ?: "",
                institution = u["institution"] as? String ?: "",
                department = u["department"] as? String ?: "",
                bio = u["bio"] as? String ?: "",
                skills = (u["skills"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
                interests = (u["interests"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
                approvedVerificationStatus = u["approvedVerificationStatus"] as? String ?: "Unverified",
                messagingAvailability = u["messagingAvailability"] as? String ?: "everyone",
                discoverable = true
            )
        }

        val communities = rawCommunities.mapNotNull { c ->
            val id = c["id"] as? String ?: return@mapNotNull null
            CampusCommunityItem(
                id = id,
                name = c["name"] as? String ?: "Community",
                type = c["type"] as? String ?: "Community",
                description = c["description"] as? String ?: "",
                membersCount = (c["membersCount"] as? Number)?.toInt() ?: 0,
                verified = (c["verified"] as? Boolean) ?: false,
                channelsCount = (c["channelsCount"] as? Number)?.toInt() ?: 1,
                rules = (c["rules"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
                linkedChatId = c["linkedChatId"] as? String ?: ""
            )
        }

        val institutions = rawInstitutions.mapNotNull { i ->
            val id = i["id"] as? String ?: return@mapNotNull null
            UniversityBridgeItem(
                id = id,
                name = i["name"] as? String ?: "Institution",
                location = i["location"] as? String ?: "",
                programmes = (i["programmes"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
                verifiedMentorsCount = (i["verifiedMentorsCount"] as? Number)?.toInt() ?: 0,
                officialAdmissionNote = i["officialAdmissionNote"] as? String ?: "",
                studentExperienceQuote = i["studentExperienceQuote"] as? String ?: "",
                visual = MediaVisualType.PHOTO_LIBRARY
            )
        }

        val posts = rawPosts.mapNotNull { mapToSharedPostDoc(it) }.map { doc ->
            ExploreItem(
                id = doc.id,
                authorName = doc.authorName,
                authorHandle = doc.authorHandle,
                institution = doc.institution,
                verification = VerificationTier.NONE,
                category = doc.category,
                caption = doc.caption,
                timeAgo = "Cloud",
                visual = MediaVisualType.PHOTO_HACKATHON,
                likesCount = doc.reactionCount.toInt(),
                comments = emptyList(),
                repoLink = doc.repoLink,
                skills = doc.skills,
                authorId = doc.authorId,
                institutionId = doc.institutionId,
                communityId = doc.communityId,
                contentType = doc.contentType,
                visibility = doc.visibility,
                mediaType = doc.mediaType,
                mediaUrls = doc.mediaUrls.ifEmpty { listOfNotNull(doc.mediaUrl.takeIf { it.isNotBlank() }) },
                mediaStoragePaths = doc.mediaStoragePaths.ifEmpty { listOfNotNull(doc.mediaStoragePath.takeIf { it.isNotBlank() }) },
                thumbnailUrl = doc.thumbnailUrl,
                thumbnailStoragePath = doc.thumbnailStoragePath,
                topics = doc.topics,
                pollOptions = doc.pollOptions,
                recommendationReason = doc.recommendationReason,
                commentCount = doc.commentCount.toInt(),
                createdAtMs = doc.createdAt?.toDate()?.time ?: 0L
            )
        }

        val projects = rawProjects.mapNotNull { p ->
            val id = p["id"] as? String ?: return@mapNotNull null
            ProjectItem(
                id = id,
                title = p["title"] as? String ?: "Project",
                subtitle = p["subtitle"] as? String ?: "",
                ownerName = p["ownerName"] as? String ?: "",
                institution = p["institution"] as? String ?: "",
                category = p["category"] as? String ?: "Engineering",
                stage = p["stage"] as? String ?: "Active",
                duration = p["duration"] as? String ?: "",
                teamSize = p["teamSize"] as? String ?: "",
                description = p["description"] as? String ?: "",
                problemStatement = p["problemStatement"] as? String ?: "",
                skills = (p["skills"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
                openRoles = (p["openRoles"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
                repoUrl = p["repoUrl"] as? String ?: "",
                visual = MediaVisualType.PHOTO_TERRAVUE
            )
        }

        val events = rawEvents.mapNotNull { e ->
            val id = e["id"] as? String ?: return@mapNotNull null
            CampusEventItem(
                id = id,
                title = e["title"] as? String ?: "Event",
                organizer = e["organizer"] as? String ?: "",
                category = e["category"] as? String ?: "Campus",
                dateLabel = e["dateLabel"] as? String ?: "",
                timeLabel = e["timeLabel"] as? String ?: "",
                venue = e["venue"] as? String ?: "",
                deadline = e["deadline"] as? String ?: "",
                eligibility = e["eligibility"] as? String ?: "",
                description = e["description"] as? String ?: "",
                spotsLeft = (e["spotsLeft"] as? Number)?.toInt() ?: 0,
                visual = MediaVisualType.PHOTO_HACKATHON,
                campusScope = e["campusScope"] as? String ?: "Inter-College"
            )
        }

        val opportunities = rawOpportunities.mapNotNull { o ->
            val id = o["id"] as? String ?: return@mapNotNull null
            OpportunityItem(
                id = id,
                title = o["title"] as? String ?: "Opportunity",
                organization = o["organization"] as? String ?: "",
                category = o["category"] as? String ?: "Internship",
                mode = o["mode"] as? String ?: "Remote",
                location = o["location"] as? String ?: "",
                duration = o["duration"] as? String ?: "",
                compensation = o["compensation"] as? String ?: "",
                deadline = o["deadline"] as? String ?: "",
                eligibility = o["eligibility"] as? String ?: "",
                skills = (o["skills"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
                relevanceReason = o["relevanceReason"] as? String ?: "",
                description = o["description"] as? String ?: ""
            )
        }

        val alumni = rawAlumni.mapNotNull { a ->
            val id = (a["uid"] as? String) ?: (a["id"] as? String) ?: return@mapNotNull null
            AlumniMemberItem(
                id = id,
                name = a["displayName"] as? String ?: a["name"] as? String ?: "Alumni",
                graduationYear = a["graduationYear"] as? String ?: "",
                department = a["department"] as? String ?: "",
                role = a["role"] as? String ?: "Alumni",
                company = a["company"] as? String ?: a["institution"] as? String ?: "",
                location = a["location"] as? String ?: "",
                skills = (a["skills"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
                mentorshipAvailable = (a["mentorshipAvailable"] as? Boolean) ?: false,
                referralOpen = (a["referralOpen"] as? Boolean) ?: false,
                journeySummary = a["bio"] as? String ?: ""
            )
        }

        val mentors = rawMentors.mapNotNull { m ->
            val id = (m["uid"] as? String) ?: (m["id"] as? String) ?: return@mapNotNull null
            MentorItem(
                id = id,
                name = m["displayName"] as? String ?: m["name"] as? String ?: "Mentor",
                title = m["title"] as? String ?: m["department"] as? String ?: "Academic Mentor",
                category = m["category"] as? String ?: "Mentorship",
                expertise = (m["skills"] as? List<*>)?.mapNotNull { it as? String }
                    ?: (m["expertise"] as? List<*>)?.mapNotNull { it as? String }
                    ?: emptyList(),
                availability = m["availability"] as? String ?: "By request",
                sessionDuration = m["sessionDuration"] as? String ?: "30 min",
                activeMentees = (m["activeMentees"] as? Number)?.toInt() ?: 0
            )
        }

        return UniversalSearchResult(
            query = query,
            users = users,
            communities = communities,
            institutions = institutions,
            posts = posts,
            projects = projects,
            events = events,
            opportunities = opportunities,
            alumni = alumni,
            mentors = mentors,
            source = "cloud"
        )
    }

    private fun mapToSharedPostDoc(item: Map<String, Any?>): SharedPostDoc? {
        val id = item["id"] as? String ?: return null
        return SharedPostDoc(
            id = id,
            authorId = item["authorId"] as? String ?: "",
            authorName = item["authorName"] as? String ?: "CollTalk Member",
            authorHandle = item["authorHandle"] as? String ?: "",
            institution = item["institution"] as? String ?: "",
            institutionId = item["institutionId"] as? String ?: "",
            communityId = item["communityId"] as? String ?: "",
            contentType = item["contentType"] as? String ?: "text",
            category = item["category"] as? String ?: "Campus Life",
            caption = item["caption"] as? String ?: "",
            mediaUrl = item["mediaUrl"] as? String ?: "",
            mediaStoragePath = item["mediaStoragePath"] as? String ?: "",
            mediaUrls = (item["mediaUrls"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            mediaStoragePaths = (item["mediaStoragePaths"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            thumbnailUrl = item["thumbnailUrl"] as? String ?: "",
            thumbnailStoragePath = item["thumbnailStoragePath"] as? String ?: "",
            mediaIds = (item["mediaIds"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            mediaKey = item["mediaKey"] as? String ?: "",
            mediaType = item["mediaType"] as? String ?: "none",
            repoLink = item["repoLink"] as? String ?: "",
            skills = (item["skills"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            topics = (item["topics"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            pollOptions = (item["pollOptions"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            visibility = item["visibility"] as? String ?: "public",
            moderationStatus = item["moderationStatus"] as? String ?: "active",
            commentCount = (item["commentCount"] as? Number)?.toLong() ?: 0L,
            reactionCount = (item["reactionCount"] as? Number)?.toLong() ?: 0L,
            linkedProjectId = item["linkedProjectId"] as? String ?: "",
            linkedEventId = item["linkedEventId"] as? String ?: "",
            recommendationReason = item["recommendationReason"] as? String ?: "",
            createdAt = parseCallableTimestamp(item["createdAt"]),
            updatedAt = parseCallableTimestamp(item["updatedAt"])
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseCallableTimestamp(raw: Any?): Timestamp? {
        return when (raw) {
            is Timestamp -> raw
            is Number -> {
                val value = raw.toLong()
                if (value > 10_000_000_000L) Timestamp(Date(value)) else Timestamp(value, 0)
            }
            is Map<*, *> -> {
                val secs = (raw["_seconds"] as? Number)?.toLong()
                    ?: (raw["seconds"] as? Number)?.toLong()
                    ?: return null
                val nanos = (raw["_nanoseconds"] as? Number)?.toInt()
                    ?: (raw["nanoseconds"] as? Number)?.toInt()
                    ?: 0
                Timestamp(secs, nanos)
            }
            else -> null
        }
    }
}
