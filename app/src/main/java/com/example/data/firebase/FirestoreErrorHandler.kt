package com.example.data.firebase

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

private fun escapeJson(value: String): String = buildString(value.length + 8) {
    for (ch in value) {
        when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> append(ch)
        }
    }
}

/**
 * Privacy-safe Firestore error formatter & telemetry hook.
 * Strictly omits user emails, phone numbers, and message bodies from Android Logcat output.
 */
fun formatPrivacySafeFirestoreError(
    errorCode: String,
    rawMessage: String?,
    operationType: OperationType,
    path: String?,
    isAuthenticated: Boolean,
    providerIds: List<String>,
): String {
    val safeProviders = providerIds.joinToString(",") { "\"${escapeJson(it)}\"" }
    val safeError = escapeJson(ReliabilityMonitor.redactSensitiveText(rawMessage))
    val safePath = escapeJson(ReliabilityMonitor.sanitizePath(path))
    val safeCode = escapeJson(errorCode)
    val safeOp = escapeJson(operationType.value)
    return "{\"errorCode\":\"$safeCode\",\"error\":\"$safeError\",\"operationType\":\"$safeOp\",\"pathPattern\":\"$safePath\",\"authInfo\":{\"authenticated\":$isAuthenticated,\"providers\":[$safeProviders]}}"
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val firestoreEx = rootError as? FirebaseFirestoreException
    val errorCode = firestoreEx?.code?.name ?: rootError.javaClass.simpleName

    val currentUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
    val providerIds = currentUser?.providerData?.map { it.providerId }?.distinct() ?: emptyList()

    val jsonString = formatPrivacySafeFirestoreError(
        errorCode = errorCode,
        rawMessage = rootError.message ?: rootError.javaClass.simpleName,
        operationType = operationType,
        path = path,
        isAuthenticated = currentUser != null,
        providerIds = providerIds,
    )

    if (firestoreEx?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
        ReliabilityMonitor.recordEvent(
            category = ReliabilityMonitor.EventCategory.FIRESTORE_PERMISSION_DENIED,
            code = errorCode,
            path = path,
            severity = "warn",
        )
    }

    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}
