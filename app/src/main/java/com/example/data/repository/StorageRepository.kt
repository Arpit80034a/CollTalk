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
    val downloadUrl: String?, // Null for private verification documents!
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long
)

class StorageRepository(
    private val storage: FirebaseStorage = Firebase.storage,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Sign in required before uploading media.")

    suspend fun uploadProfileImage(
        context: Context,
        uri: Uri,
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> = uploadFile(
        context = context,
        uri = uri,
        folderPath = "profileImages/${requireUid()}",
        maxBytes = 5L * 1024L * 1024L,
        allowedMimePrefixes = listOf("image/jpeg", "image/png", "image/webp"),
        exposeDownloadUrl = true,
        onProgress = onProgress
    )

    suspend fun uploadPostMedia(
        context: Context,
        postId: String,
        uri: Uri,
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> = uploadFile(
        context = context,
        uri = uri,
        folderPath = "posts/$postId/${requireUid()}",
        maxBytes = FeatureFlags.MAX_UPLOAD_DOCUMENT_BYTES,
        allowedMimePrefixes = listOf("image/jpeg", "image/png", "image/webp", "video/mp4"),
        exposeDownloadUrl = true,
        onProgress = onProgress
    )

    suspend fun uploadChatAttachment(
        context: Context,
        conversationId: String,
        uri: Uri,
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> = uploadFile(
        context = context,
        uri = uri,
        folderPath = "conversations/$conversationId/attachments/${requireUid()}",
        maxBytes = FeatureFlags.MAX_UPLOAD_DOCUMENT_BYTES,
        allowedMimePrefixes = listOf(
            "image/jpeg", "image/png", "image/webp",
            "application/pdf", "video/mp4", "audio/mpeg", "audio/mp4"
        ),
        exposeDownloadUrl = true,
        onProgress = onProgress
    )

    /**
     * Uploads private institutional verification proof into verificationDocuments/{uid}/.
     * Never exposes a public download URL (downloadUrl is strictly null).
     */
    suspend fun uploadPrivateVerificationDocument(
        context: Context,
        uri: Uri,
        onProgress: (Float) -> Unit = {}
    ): Result<MediaUploadResult> = uploadFile(
        context = context,
        uri = uri,
        folderPath = "verificationDocuments/${requireUid()}",
        maxBytes = 10L * 1024L * 1024L,
        allowedMimePrefixes = listOf("image/jpeg", "image/png", "image/webp", "application/pdf"),
        exposeDownloadUrl = false,
        onProgress = onProgress
    )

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

            val safeName = "${System.currentTimeMillis()}_${displayName.replace(Regex("[^a-zA-Z0-9._\\-]"), "_").take(64)}"
            val storagePath = "$folderPath/$safeName"
            val ref = storage.reference.child(storagePath)
            val metadata = StorageMetadata.Builder()
                .setContentType(mimeType)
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
                    sizeBytes = finalSize
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
