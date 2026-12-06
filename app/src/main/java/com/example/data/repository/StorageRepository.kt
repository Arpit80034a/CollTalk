package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.FeatureFlags
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.UploadTask
import com.google.firebase.storage.storage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.io.File
import java.util.UUID

data class MediaUploadResult(
    val storagePath: String,
    val downloadUrl: String?, // Strictly null for private conversation, story, institution resource, and verification files!
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val mediaId: String = ""
)

class StorageRepository(
    private val storage: FirebaseStorage = Firebase.storage,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Sign in required before uploading media.")

    /**
     * Canonical Phase 1/5 path: profiles/{uid}/{mediaId}
     */
    suspend fun uploadProfileImage(
        context: Context,
        uri: Uri,
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> = uploadFile(
        context = context,
        uri = uri,
        folderPath = "profiles/${requireUid()}",
        maxBytes = 8L * 1024L * 1024L,
        allowedMimePrefixes = listOf("image/jpeg", "image/png", "image/webp"),
        exposeDownloadUrl = true,
        onProgress = onProgress
    )

    /**
     * Uploads a locally cropped avatar or cover JPEG into canonical `profiles/{uid}/{mediaId}`.
     * Supports up to 8 MB to match storage.rules.
     */
    suspend fun uploadProfileLocalFile(
        file: File,
        kind: String = "avatar", // avatar | cover
        mimeType: String = "image/jpeg",
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> {
        val safeKind = if (kind == "cover") "cover" else "avatar"
        val mediaId = "${safeKind}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(8)}.jpg"
        return uploadLocalFile(
            folderPath = "profiles/${requireUid()}",
            file = file,
            mimeType = mimeType,
            maxBytes = 8L * 1024L * 1024L,
            allowedMimePrefixes = listOf("image/jpeg", "image/png", "image/webp"),
            exposeDownloadUrl = true,
            mediaIdOverride = mediaId,
            onProgress = onProgress
        )
    }

    /**
     * Canonical Phase 5 path: portfolio/{ownerUid}/{itemId}/{mediaId}
     * Non-public portfolio items never expose permanent public download URLs.
     */
    suspend fun uploadPortfolioMedia(
        context: Context,
        itemId: String,
        uri: Uri,
        visibility: String = "public",
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> {
        val safeItemId = itemId.replace(Regex("[^a-zA-Z0-9._\\-]"), "_").take(64).ifBlank { "item" }
        return uploadFile(
            context = context,
            uri = uri,
            folderPath = "portfolio/${requireUid()}/$safeItemId",
            maxBytes = 15L * 1024L * 1024L,
            allowedMimePrefixes = listOf("image/jpeg", "image/png", "image/webp", "application/pdf"),
            exposeDownloadUrl = visibility == "public",
            onProgress = onProgress
        )
    }

    /**
     * Canonical Phase 1/4 path: posts/{postId}/{mediaId}
     * Restricted posts (institution/community/connections/private) NEVER expose permanent public download token URLs.
     */
    suspend fun uploadPostMedia(
        context: Context,
        postId: String,
        uri: Uri,
        visibility: String = "public",
        mediaIdOverride: String? = null,
        onProgress: (Float) -> Unit = {},
        onTaskCreated: (UploadTask) -> Unit = {}
    ): Result<MediaUploadResult> = uploadFile(
        context = context,
        uri = uri,
        folderPath = "posts/$postId",
        maxBytes = FeatureFlags.MAX_SHORT_VIDEO_BYTES,
        allowedMimePrefixes = POST_ALLOWED_MIME_TYPES,
        exposeDownloadUrl = visibility == "public",
        mediaIdOverride = mediaIdOverride,
        onProgress = onProgress,
        onTaskCreated = onTaskCreated
    )

    /**
     * Uploads a local generated file (e.g., CameraX capture or extracted JPEG thumbnail) to
     * canonical post media storage `posts/{postId}/{mediaId}`.
     */
    suspend fun uploadPostLocalFile(
        postId: String,
        file: File,
        mimeType: String,
        visibility: String = "public",
        mediaIdOverride: String? = null,
        onProgress: (Float) -> Unit = {},
        onTaskCreated: (UploadTask) -> Unit = {}
    ): Result<MediaUploadResult> = uploadLocalFile(
        folderPath = "posts/$postId",
        file = file,
        mimeType = mimeType,
        maxBytes = FeatureFlags.MAX_SHORT_VIDEO_BYTES,
        allowedMimePrefixes = POST_ALLOWED_MIME_TYPES,
        exposeDownloadUrl = visibility == "public",
        mediaIdOverride = mediaIdOverride,
        onProgress = onProgress,
        onTaskCreated = onTaskCreated
    )

    /**
     * Canonical Phase 1/3 path: conversations/{conversationId}/{mediaId}
     * NEVER generates a permanent public download token URL; authorized members read through
     * [downloadAuthenticatedBytes] or [downloadAuthenticatedToCacheFile] so active conversation
     * membership is enforced on every read.
     */
    suspend fun uploadChatAttachment(
        context: Context,
        conversationId: String,
        uri: Uri,
        onProgress: (Float) -> Unit = {},
        onTaskCreated: (UploadTask) -> Unit = {}
    ): Result<MediaUploadResult> = uploadFile(
        context = context,
        uri = uri,
        folderPath = "conversations/$conversationId",
        maxBytes = 20L * 1024L * 1024L,
        allowedMimePrefixes = CHAT_ALLOWED_MIME_TYPES,
        exposeDownloadUrl = false,
        onProgress = onProgress,
        onTaskCreated = onTaskCreated
    )

    /**
     * Uploads a local captured file (e.g., CameraX JPEG or AAC .m4a voice note) directly into
     * canonical private conversation storage with real upload progress and task cancellation support.
     */
    suspend fun uploadChatLocalFile(
        conversationId: String,
        file: File,
        mimeType: String,
        onProgress: (Float) -> Unit = {},
        onTaskCreated: (UploadTask) -> Unit = {}
    ): Result<MediaUploadResult> = uploadLocalFile(
        folderPath = "conversations/$conversationId",
        file = file,
        mimeType = mimeType,
        maxBytes = 20L * 1024L * 1024L,
        allowedMimePrefixes = CHAT_ALLOWED_MIME_TYPES,
        exposeDownloadUrl = false,
        onProgress = onProgress,
        onTaskCreated = onTaskCreated
    )

    /**
     * Canonical Phase 1/4 path: stories/{storyId}/{mediaId}
     * Never exposes permanent public download URLs so expiration & audience checks always apply.
     */
    suspend fun uploadStoryMedia(
        context: Context,
        storyId: String,
        uri: Uri,
        mediaIdOverride: String? = null,
        onProgress: (Float) -> Unit = {},
        onTaskCreated: (UploadTask) -> Unit = {}
    ): Result<MediaUploadResult> = uploadFile(
        context = context,
        uri = uri,
        folderPath = "stories/$storyId",
        maxBytes = FeatureFlags.MAX_SHORT_VIDEO_BYTES,
        allowedMimePrefixes = STORY_ALLOWED_MIME_TYPES,
        exposeDownloadUrl = false,
        mediaIdOverride = mediaIdOverride,
        onProgress = onProgress,
        onTaskCreated = onTaskCreated
    )

    /**
     * Uploads a local captured file or generated thumbnail to canonical story storage `stories/{storyId}/{mediaId}`.
     */
    suspend fun uploadStoryLocalFile(
        storyId: String,
        file: File,
        mimeType: String,
        mediaIdOverride: String? = null,
        onProgress: (Float) -> Unit = {},
        onTaskCreated: (UploadTask) -> Unit = {}
    ): Result<MediaUploadResult> = uploadLocalFile(
        folderPath = "stories/$storyId",
        file = file,
        mimeType = mimeType,
        maxBytes = FeatureFlags.MAX_SHORT_VIDEO_BYTES,
        allowedMimePrefixes = STORY_ALLOWED_MIME_TYPES,
        exposeDownloadUrl = false,
        mediaIdOverride = mediaIdOverride,
        onProgress = onProgress,
        onTaskCreated = onTaskCreated
    )

    /**
     * Canonical Phase 1 path: projects/{projectId}/{mediaId}
     */
    suspend fun uploadProjectMedia(
        context: Context,
        projectId: String,
        uri: Uri,
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> = uploadFile(
        context = context,
        uri = uri,
        folderPath = "projects/$projectId",
        maxBytes = 15L * 1024L * 1024L,
        allowedMimePrefixes = listOf("image/jpeg", "image/png", "image/webp"),
        exposeDownloadUrl = true,
        onProgress = onProgress
    )

    /**
     * Canonical Phase 1 path: institutions/{institutionId}/resources/{mediaId}
     * Never exposes permanent public download URLs so verified institution membership is enforced.
     */
    suspend fun uploadInstitutionResource(
        context: Context,
        institutionId: String,
        uri: Uri,
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> = uploadFile(
        context = context,
        uri = uri,
        folderPath = "institutions/$institutionId/resources",
        maxBytes = 25L * 1024L * 1024L,
        allowedMimePrefixes = ACADEMIC_RESOURCE_ALLOWED_MIME_TYPES,
        exposeDownloadUrl = false,
        onProgress = onProgress
    )

    /**
     * Canonical Phase 6 path: academicResources/{institutionId}/{resourceId}/{mediaId}
     * Never exposes permanent public download URLs; revoked members are blocked immediately.
     */
    suspend fun uploadAcademicResource(
        context: Context,
        institutionId: String,
        resourceId: String,
        uri: Uri,
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> {
        val safeInst = institutionId.replace(Regex("[^a-zA-Z0-9._\\-]"), "_").take(64)
        val safeRes = resourceId.replace(Regex("[^a-zA-Z0-9._\\-]"), "_").take(64)
        return uploadFile(
            context = context,
            uri = uri,
            folderPath = "academicResources/$safeInst/$safeRes",
            maxBytes = 25L * 1024L * 1024L,
            allowedMimePrefixes = ACADEMIC_RESOURCE_ALLOWED_MIME_TYPES,
            exposeDownloadUrl = false,
            onProgress = onProgress
        )
    }

    /**
     * Canonical Phase 6 path: communities/{communityId}/resources/{mediaId}
     * Strictly readable only by active community members.
     */
    suspend fun uploadCommunityResource(
        context: Context,
        communityId: String,
        uri: Uri,
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> {
        val safeComm = communityId.replace(Regex("[^a-zA-Z0-9._\\-]"), "_").take(64)
        return uploadFile(
            context = context,
            uri = uri,
            folderPath = "communities/$safeComm/resources",
            maxBytes = 25L * 1024L * 1024L,
            allowedMimePrefixes = ACADEMIC_RESOURCE_ALLOWED_MIME_TYPES,
            exposeDownloadUrl = false,
            onProgress = onProgress
        )
    }

    /**
     * Downloads a private Storage object directly through the authenticated Firebase Storage SDK,
     * ensuring active conversation membership / post audience / story expiration / owner rules are enforced.
     */
    suspend fun downloadAuthenticatedBytes(
        storagePath: String,
        maxBytes: Long = FeatureFlags.MAX_UPLOAD_DOCUMENT_BYTES
    ): Result<ByteArray> {
        return try {
            requireUid()
            require(storagePath.isNotBlank() && !storagePath.contains("..")) { "Invalid storage path" }
            val bytes = storage.reference.child(storagePath).getBytes(maxBytes).await()
            Result.success(bytes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Downloads an authorized private Storage object into the app's private cache directory
     * (`cacheDir/downloads/<uid>/...`) so images, documents, and voice notes can be rendered or
     * played without ever exposing permanent public download URLs.
     */
    suspend fun downloadAuthenticatedToCacheFile(
        context: Context,
        storagePath: String,
        preferredFileName: String? = null
    ): Result<File> {
        return try {
            val uid = requireUid()
            require(storagePath.isNotBlank() && !storagePath.contains("..")) { "Invalid storage path" }
            val downloadsDir = File(File(context.cacheDir, "downloads"), uid).apply { mkdirs() }
            val safeKey = storagePath.replace(Regex("[^a-zA-Z0-9._\\-]"), "_").takeLast(96)
            val fallbackName = preferredFileName
                ?.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
                ?.takeIf { it.isNotBlank() }
                ?: safeKey
            val targetFile = File(downloadsDir, "${safeKey.hashCode().toUInt()}_$fallbackName")
            if (targetFile.exists() && targetFile.length() > 0L) {
                return Result.success(targetFile)
            }
            storage.reference.child(storagePath).getFile(targetFile).await()
            Result.success(targetFile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Clears all cached authenticated downloads from app cache (called on logout / account switch). */
    fun clearCachedDownloads(context: Context) {
        runCatching {
            File(context.cacheDir, "downloads").deleteRecursively()
            File(context.cacheDir, "camera").deleteRecursively()
            File(context.cacheDir, "voice").deleteRecursively()
            File(context.cacheDir, "thumbnails").deleteRecursively()
        }
    }

    /**
     * Canonical Phase 1 path: verification/{uid}/{requestId}/{mediaId}
     * Never exposes a public download URL (downloadUrl is strictly null).
     */
    suspend fun uploadPrivateVerificationDocument(
        context: Context,
        uri: Uri,
        requestId: String = "req_${UUID.randomUUID().toString().take(8)}",
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> {
        val safeRequestId = requestId.replace(Regex("[^a-zA-Z0-9._\\-]"), "_").take(64).ifBlank { "pending" }
        return uploadFile(
            context = context,
            uri = uri,
            folderPath = "verification/${requireUid()}/$safeRequestId",
            maxBytes = 10L * 1024L * 1024L,
            allowedMimePrefixes = listOf("image/jpeg", "image/png", "image/webp", "application/pdf"),
            exposeDownloadUrl = false,
            onProgress = onProgress
        )
    }

    /**
     * Phase 7 Canonical C10 path: applications/{parentId}/{applicantUid}/{mediaId}
     * Strictly private — never exposes a permanent public download URL.
     */
    suspend fun uploadPrivateApplicationResume(
        context: Context,
        parentId: String,
        uri: Uri,
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> {
        val safeParentId = parentId.replace(Regex("[^a-zA-Z0-9._\\-]"), "_").take(64).ifBlank { "app" }
        return uploadFile(
            context = context,
            uri = uri,
            folderPath = "applications/$safeParentId/${requireUid()}",
            maxBytes = 10L * 1024L * 1024L,
            allowedMimePrefixes = ACADEMIC_RESOURCE_ALLOWED_MIME_TYPES,
            exposeDownloadUrl = false,
            onProgress = onProgress
        )
    }

    /**
     * Phase 7 Canonical C5 path: projects/{projectId}/{mediaId}
     * Supports showcase images and project collaboration resources up to 20 MB.
     */
    suspend fun uploadProjectMediaOrResource(
        context: Context,
        projectId: String,
        uri: Uri,
        exposeDownloadUrl: Boolean = true,
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> {
        val safeProjId = projectId.replace(Regex("[^a-zA-Z0-9._\\-]"), "_").take(64).ifBlank { "project" }
        return uploadFile(
            context = context,
            uri = uri,
            folderPath = "projects/$safeProjId",
            maxBytes = 20L * 1024L * 1024L,
            allowedMimePrefixes = ACADEMIC_RESOURCE_ALLOWED_MIME_TYPES,
            exposeDownloadUrl = exposeDownloadUrl,
            onProgress = onProgress
        )
    }

    private suspend fun uploadLocalFile(
        folderPath: String,
        file: File,
        mimeType: String,
        maxBytes: Long,
        allowedMimePrefixes: List<String>,
        exposeDownloadUrl: Boolean,
        mediaIdOverride: String? = null,
        onProgress: (Float) -> Unit,
        onTaskCreated: (UploadTask) -> Unit = {}
    ): Result<MediaUploadResult> {
        return try {
            val uid = requireUid()
            require(file.exists() && file.length() > 0L) { "Local media file is empty or missing." }
            require(file.length() <= maxBytes) {
                "File exceeds maximum allowed size (${maxBytes / (1024 * 1024)} MB)."
            }
            val normalizedMime = mimeType.lowercase().trim()
            require(allowedMimePrefixes.any { normalizedMime.equals(it, ignoreCase = true) }) {
                "Unsupported file type: $mimeType"
            }

            val ext = extensionForMime(normalizedMime)
            val mediaId = mediaIdOverride?.takeIf { it.isNotBlank() }
                ?: "med_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(10)}.$ext"
            val storagePath = "$folderPath/$mediaId"
            val ref = storage.reference.child(storagePath)
            val metadata = StorageMetadata.Builder()
                .setContentType(normalizedMime)
                .setCustomMetadata("ownerUid", uid)
                .setCustomMetadata("mediaId", mediaId)
                .build()

            val uploadTask = ref.putFile(Uri.fromFile(file), metadata)
            onTaskCreated(uploadTask)
            uploadTask.addOnProgressListener { snap ->
                if (snap.totalByteCount > 0L) {
                    onProgress((snap.bytesTransferred.toFloat() / snap.totalByteCount.toFloat()).coerceIn(0f, 1f))
                }
            }
            val snap = uploadTask.await()
            val url = if (exposeDownloadUrl) ref.downloadUrl.await().toString() else null
            Result.success(
                MediaUploadResult(
                    storagePath = storagePath,
                    downloadUrl = url,
                    fileName = file.name,
                    mimeType = normalizedMime,
                    sizeBytes = snap.totalByteCount.takeIf { it > 0L } ?: file.length(),
                    mediaId = mediaId
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun uploadFile(
        context: Context,
        uri: Uri,
        folderPath: String,
        maxBytes: Long,
        allowedMimePrefixes: List<String>,
        exposeDownloadUrl: Boolean,
        mediaIdOverride: String? = null,
        onProgress: (Float) -> Unit,
        onTaskCreated: (UploadTask) -> Unit = {}
    ): Result<MediaUploadResult> {
        return try {
            val uid = requireUid()
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri) ?: inferMimeFromUri(uri)
            require(allowedMimePrefixes.any { mimeType.equals(it, ignoreCase = true) }) {
                "Unsupported file type: $mimeType"
            }

            var displayName = "upload_${UUID.randomUUID().toString().take(8)}"
            var sizeBytes = 0L
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    }
                    if (sizeIdx >= 0) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
            if (sizeBytes > maxBytes) {
                throw IllegalArgumentException("File exceeds maximum allowed size (${maxBytes / (1024 * 1024)} MB).")
            }

            val ext = extensionForMime(mimeType)
            val mediaId = mediaIdOverride?.takeIf { it.isNotBlank() }
                ?: "med_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(10)}.$ext"
            val storagePath = "$folderPath/$mediaId"
            val ref = storage.reference.child(storagePath)
            val metadata = StorageMetadata.Builder()
                .setContentType(mimeType)
                .setCustomMetadata("ownerUid", uid)
                .setCustomMetadata("mediaId", mediaId)
                .build()

            val uploadTask = ref.putFile(uri, metadata)
            onTaskCreated(uploadTask)
            uploadTask.addOnProgressListener { snap ->
                if (snap.totalByteCount > 0L) {
                    onProgress((snap.bytesTransferred.toFloat() / snap.totalByteCount.toFloat()).coerceIn(0f, 1f))
                }
            }
            val snap = uploadTask.await()
            val finalSize = if (sizeBytes > 0L) sizeBytes else snap.totalByteCount
            val url = if (exposeDownloadUrl) ref.downloadUrl.await().toString() else null

            Result.success(
                MediaUploadResult(
                    storagePath = storagePath,
                    downloadUrl = url,
                    fileName = displayName,
                    mimeType = mimeType,
                    sizeBytes = finalSize,
                    mediaId = mediaId
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun inferMimeFromUri(uri: Uri): String {
        val lower = uri.toString().lowercase()
        return when {
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".mp4") -> "video/mp4"
            lower.endsWith(".mov") -> "video/quicktime"
            lower.endsWith(".webm") -> "video/webm"
            lower.endsWith(".pdf") -> "application/pdf"
            lower.endsWith(".txt") -> "text/plain"
            lower.endsWith(".doc") -> "application/msword"
            lower.endsWith(".docx") -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            lower.endsWith(".pptx") -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            lower.endsWith(".xlsx") -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            lower.endsWith(".m4a") -> "audio/mp4"
            lower.endsWith(".aac") -> "audio/aac"
            lower.endsWith(".mp3") -> "audio/mpeg"
            lower.endsWith(".ogg") -> "audio/ogg"
            lower.endsWith(".wav") -> "audio/wav"
            lower.endsWith(".3gp") -> "audio/3gpp"
            else -> "application/octet-stream"
        }
    }

    fun extensionForMime(mimeType: String): String = when (mimeType.lowercase()) {
        "image/jpeg", "image/jpg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "application/pdf" -> "pdf"
        "text/plain" -> "txt"
        "application/msword" -> "doc"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "pptx"
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
        "video/mp4" -> "mp4"
        "video/quicktime" -> "mov"
        "video/webm" -> "webm"
        "audio/mpeg" -> "mp3"
        "audio/mp4", "audio/x-m4a" -> "m4a"
        "audio/aac" -> "aac"
        "audio/ogg" -> "ogg"
        "audio/wav" -> "wav"
        "audio/3gpp" -> "3gp"
        else -> "bin"
    }

    companion object {
        val POST_ALLOWED_MIME_TYPES = listOf(
            "image/jpeg", "image/jpg", "image/png", "image/webp",
            "video/mp4", "video/quicktime", "video/webm",
            "application/pdf"
        )
        val STORY_ALLOWED_MIME_TYPES = listOf(
            "image/jpeg", "image/jpg", "image/png", "image/webp",
            "video/mp4", "video/quicktime", "video/webm"
        )
        val CHAT_ALLOWED_MIME_TYPES = listOf(
            "image/jpeg", "image/png", "image/webp",
            "video/mp4", "video/quicktime", "video/webm",
            "application/pdf", "text/plain",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "audio/mpeg", "audio/mp4", "audio/x-m4a", "audio/ogg", "audio/aac", "audio/wav", "audio/3gpp"
        )
        val ACADEMIC_RESOURCE_ALLOWED_MIME_TYPES = listOf(
            "application/pdf",
            "text/plain",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "image/jpeg", "image/png", "image/webp"
        )
    }
}
