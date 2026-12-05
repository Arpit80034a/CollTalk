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
import com.google.firebase.storage.storage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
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
     * Canonical Phase 1 path: profiles/{uid}/{mediaId}
     */
    suspend fun uploadProfileImage(
        context: Context,
        uri: Uri,
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> = uploadFile(
        context = context,
        uri = uri,
        folderPath = "profiles/${requireUid()}",
        maxBytes = 5L * 1024L * 1024L,
        allowedMimePrefixes = listOf("image/jpeg", "image/png", "image/webp"),
        exposeDownloadUrl = true,
        onProgress = onProgress
    )

    /**
     * Canonical Phase 1 path: posts/{postId}/{mediaId}
     * Restricted posts (institution/community/private) NEVER expose permanent public download token URLs.
     */
    suspend fun uploadPostMedia(
        context: Context,
        postId: String,
        uri: Uri,
        visibility: String = "public",
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> = uploadFile(
        context = context,
        uri = uri,
        folderPath = "posts/$postId",
        maxBytes = FeatureFlags.MAX_UPLOAD_DOCUMENT_BYTES,
        allowedMimePrefixes = listOf("image/jpeg", "image/png", "image/webp", "video/mp4"),
        exposeDownloadUrl = visibility == "public",
        onProgress = onProgress
    )

    /**
     * Canonical Phase 1 path: conversations/{conversationId}/{mediaId}
     * NEVER generates a permanent public download token URL; authorized members read through
     * [downloadAuthenticatedBytes] so active conversation membership is enforced on every read.
     */
    suspend fun uploadChatAttachment(
        context: Context,
        conversationId: String,
        uri: Uri,
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> = uploadFile(
        context = context,
        uri = uri,
        folderPath = "conversations/$conversationId",
        maxBytes = FeatureFlags.MAX_UPLOAD_DOCUMENT_BYTES,
        allowedMimePrefixes = listOf(
            "image/jpeg", "image/png", "image/webp",
            "application/pdf", "video/mp4", "audio/mpeg", "audio/mp4"
        ),
        exposeDownloadUrl = false,
        onProgress = onProgress
    )

    /**
     * Canonical Phase 1 path: stories/{storyId}/{mediaId}
     * Never exposes permanent public download URLs so expiration & audience checks always apply.
     */
    suspend fun uploadStoryMedia(
        context: Context,
        storyId: String,
        uri: Uri,
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> = uploadFile(
        context = context,
        uri = uri,
        folderPath = "stories/$storyId",
        maxBytes = 20L * 1024L * 1024L,
        allowedMimePrefixes = listOf("image/jpeg", "image/png", "image/webp", "video/mp4"),
        exposeDownloadUrl = false,
        onProgress = onProgress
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
        allowedMimePrefixes = listOf("image/jpeg", "image/png", "image/webp", "application/pdf"),
        exposeDownloadUrl = false,
        onProgress = onProgress
    )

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

    private suspend fun uploadFile(
        context: Context,
        uri: Uri,
        folderPath: String,
        maxBytes: Long,
        allowedMimePrefixes: List<String>,
        exposeDownloadUrl: Boolean,
        onProgress: (Float) -> Unit
    ): Result<MediaUploadResult> {
        return try {
            val uid = requireUid()
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri) ?: "application/octet-stream"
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

            val ext = when (mimeType.lowercase()) {
                "image/jpeg" -> "jpg"
                "image/png" -> "png"
                "image/webp" -> "webp"
                "application/pdf" -> "pdf"
                "video/mp4" -> "mp4"
                "audio/mpeg" -> "mp3"
                "audio/mp4" -> "m4a"
                else -> "bin"
            }
            val mediaId = "med_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(10)}.$ext"
            val storagePath = "$folderPath/$mediaId"
            val ref = storage.reference.child(storagePath)
            val metadata = StorageMetadata.Builder()
                .setContentType(mimeType)
                .setCustomMetadata("ownerUid", uid)
                .setCustomMetadata("mediaId", mediaId)
                .build()

            val uploadTask = ref.putFile(uri, metadata)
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
}
