package com.example.data.model

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException

/**
 * Standardized CollTalk error model aligned with SRS Section 12.
 * Maps backend, network, auth, and validation exceptions into stable codes and
 * clear user-facing copy without ever exposing raw stack traces or internal details.
 */
enum class CollTalkErrorCode {
    AUTH_REQUIRED,
    PERMISSION_DENIED,
    USER_NOT_FOUND,
    INVALID_INPUT,
    USER_BLOCKED,
    RESOURCE_NOT_FOUND,
    ALREADY_EXISTS,
    RATE_LIMITED,
    NETWORK_UNAVAILABLE,
    UPLOAD_FAILED,
    MEDIA_PROCESSING_FAILED,
    SESSION_EXPIRED,
    ACCOUNT_RESTRICTED,
    FEATURE_UNAVAILABLE,
    INTERNAL_ERROR
}

sealed class CollTalkError(
    val code: CollTalkErrorCode,
    val userMessage: String,
    val retryable: Boolean
) {
    data class AuthRequired(
        val detail: String = "Please sign in to continue using CollTalk."
    ) : CollTalkError(CollTalkErrorCode.AUTH_REQUIRED, detail, retryable = false)

    data class PermissionDenied(
        val detail: String = "You do not have permission to perform this action."
    ) : CollTalkError(CollTalkErrorCode.PERMISSION_DENIED, detail, retryable = false)

    data class UserNotFound(
        val detail: String = "We could not find a CollTalk account matching that query."
    ) : CollTalkError(CollTalkErrorCode.USER_NOT_FOUND, detail, retryable = false)

    data class InvalidInput(
        val detail: String = "Please check the details you entered and try again."
    ) : CollTalkError(CollTalkErrorCode.INVALID_INPUT, detail, retryable = false)

    data class UserBlocked(
        val detail: String = "This interaction is unavailable because communication is restricted."
    ) : CollTalkError(CollTalkErrorCode.USER_BLOCKED, detail, retryable = false)

    data class ResourceNotFound(
        val detail: String = "The requested item is no longer available."
    ) : CollTalkError(CollTalkErrorCode.RESOURCE_NOT_FOUND, detail, retryable = false)

    data class AlreadyExists(
        val detail: String = "That handle or record is already in use."
    ) : CollTalkError(CollTalkErrorCode.ALREADY_EXISTS, detail, retryable = false)

    data class RateLimited(
        val detail: String = "Too many requests in a short time. Please wait a moment and try again."
    ) : CollTalkError(CollTalkErrorCode.RATE_LIMITED, detail, retryable = true)

    data class NetworkUnavailable(
        val detail: String = "Unable to connect to CollTalk servers. Check your internet connection and retry."
    ) : CollTalkError(CollTalkErrorCode.NETWORK_UNAVAILABLE, detail, retryable = true)

    data class UploadFailed(
        val detail: String = "File upload could not be completed. Check your connection and try again."
    ) : CollTalkError(CollTalkErrorCode.UPLOAD_FAILED, detail, retryable = true)

    data class MediaProcessingFailed(
        val detail: String = "We could not process that file. Try a different image or PDF."
    ) : CollTalkError(CollTalkErrorCode.MEDIA_PROCESSING_FAILED, detail, retryable = false)

    data class SessionExpired(
        val detail: String = "Your session has expired. Please sign in again to continue."
    ) : CollTalkError(CollTalkErrorCode.SESSION_EXPIRED, detail, retryable = false)

    data class AccountRestricted(
        val detail: String = "This account currently has restricted access."
    ) : CollTalkError(CollTalkErrorCode.ACCOUNT_RESTRICTED, detail, retryable = false)

    data class FeatureUnavailable(
        val detail: String = "This feature is not enabled yet."
    ) : CollTalkError(CollTalkErrorCode.FEATURE_UNAVAILABLE, detail, retryable = false)

    data class InternalError(
        val detail: String = "Something went wrong while syncing with CollTalk. Please try again."
    ) : CollTalkError(CollTalkErrorCode.INTERNAL_ERROR, detail, retryable = true)

    companion object {
        fun fromThrowable(error: Throwable, contextHint: String? = null): CollTalkError {
            val firestoreEx = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()

            if (firestoreEx != null) {
                return when (firestoreEx.code) {
                    FirebaseFirestoreException.Code.PERMISSION_DENIED -> PermissionDenied()
                    FirebaseFirestoreException.Code.UNAUTHENTICATED -> AuthRequired()
                    FirebaseFirestoreException.Code.NOT_FOUND -> ResourceNotFound()
                    FirebaseFirestoreException.Code.ALREADY_EXISTS -> AlreadyExists()
                    FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> RateLimited()
                    FirebaseFirestoreException.Code.UNAVAILABLE,
                    FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> NetworkUnavailable()
                    FirebaseFirestoreException.Code.INVALID_ARGUMENT -> InvalidInput()
                    else -> InternalError(
                        contextHint?.let { "Could not sync $it right now. Tap Retry to try again." }
                            ?: "Something went wrong while syncing with CollTalk. Please try again."
                    )
                }
            }

            val authEx = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseAuthException>()
                .firstOrNull()
            if (authEx != null) {
                return when (authEx.errorCode) {
                    "ERROR_USER_TOKEN_EXPIRED",
                    "ERROR_REQUIRES_RECENT_LOGIN" -> SessionExpired()
                    "ERROR_USER_DISABLED" -> AccountRestricted()
                    "ERROR_USER_NOT_FOUND" -> UserNotFound()
                    else -> AuthRequired()
                }
            }

            if (error is FirebaseNetworkException || error is IOException) {
                return NetworkUnavailable()
            }

            if (error is IllegalArgumentException) {
                return InvalidInput(error.message?.takeIf { it.length <= 140 } ?: "Invalid input provided.")
            }

            val msg = error.message.orEmpty().lowercase()
            return when {
                "sign in" in msg || "unauthenticated" in msg -> AuthRequired()
                "blocked" in msg -> UserBlocked()
                "username already taken" in msg || "already exists" in msg -> AlreadyExists()
                "upload" in msg || "storage" in msg -> UploadFailed()
                "network" in msg || "offline" in msg || "unavailable" in msg -> NetworkUnavailable()
                "permission" in msg -> PermissionDenied()
                else -> InternalError(
                    contextHint?.let { "Could not complete $it right now. Please try again." }
                        ?: "Something went wrong while syncing with CollTalk. Please try again."
                )
            }
        }
    }
}
