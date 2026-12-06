package com.example.data.firebase

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Privacy-safe client operational telemetry for CollTalk.
 * Tracks crash recovery, UI stall/ANR warnings, failed message sends, failed media uploads,
 * push delivery issues, and Firestore authorization errors WITHOUT ever storing or logging
 * private message bodies, emails, phone numbers, or verification document contents.
 */
object ReliabilityMonitor {
    private const val TAG = "CollTalkReliability"
    private const val PREFS_NAME = "colltalk_reliability_metrics"
    private const val KEY_LAST_CRASH_CLASS = "last_crash_class"
    private const val KEY_LAST_CRASH_AT = "last_crash_at"
    private const val KEY_CRASH_COUNT = "crash_count"
    private const val MAX_RECENT_EVENTS = 40

    private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val PHONE_REGEX = Regex("\\+?[0-9][0-9\\s\\-()]{7,18}[0-9]")

    enum class EventCategory(val wireName: String) {
        CRASH_RECOVERY("crash_recovery"),
        ANR_WARNING("anr_warning"),
        MESSAGE_SEND_FAILURE("message_send_failure"),
        MEDIA_UPLOAD_FAILURE("media_upload_failure"),
        PUSH_DELIVERY_FAILURE("push_delivery_failure"),
        AUTH_THROTTLED("auth_throttled"),
        AI_QUOTA_REACHED("ai_quota_reached"),
        FIRESTORE_PERMISSION_DENIED("firestore_permission_denied"),
    }

    data class TelemetryEvent(
        val timestampMs: Long,
        val category: EventCategory,
        val code: String,
        val pathSummary: String,
        val severity: String,
    )

    data class HealthSnapshot(
        val appCheckMode: String = appCheckBuildMode(),
        val crashCount: Int = 0,
        val lastCrashClass: String = "",
        val lastCrashAtMs: Long = 0L,
        val failedMessageSends: Int = 0,
        val failedMediaUploads: Int = 0,
        val pushDeliveryFailures: Int = 0,
        val permissionDeniedEvents: Int = 0,
        val anrWarnings: Int = 0,
        val recentEvents: List<TelemetryEvent> = emptyList(),
    )

    private val installed = AtomicBoolean(false)
    private val failedMessages = AtomicInteger(0)
    private val failedUploads = AtomicInteger(0)
    private val pushFailures = AtomicInteger(0)
    private val permissionDenied = AtomicInteger(0)
    private val anrWarnings = AtomicInteger(0)
    private val recentEventsBuffer = ArrayDeque<TelemetryEvent>()

    private val _snapshot = MutableStateFlow(HealthSnapshot())
    val snapshot: StateFlow<HealthSnapshot> = _snapshot.asStateFlow()

    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prevCrashCount = prefs.getInt(KEY_CRASH_COUNT, 0)
        val prevCrashClass = prefs.getString(KEY_LAST_CRASH_CLASS, "").orEmpty()
        val prevCrashAt = prefs.getLong(KEY_LAST_CRASH_AT, 0L)

        _snapshot.value = _snapshot.value.copy(
            appCheckMode = appCheckBuildMode(),
            crashCount = prevCrashCount,
            lastCrashClass = prevCrashClass,
            lastCrashAtMs = prevCrashAt,
        )

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val safeClass = throwable.javaClass.simpleName.ifBlank { "Throwable" }
                prefs.edit()
                    .putInt(KEY_CRASH_COUNT, prefs.getInt(KEY_CRASH_COUNT, 0) + 1)
                    .putString(KEY_LAST_CRASH_CLASS, safeClass)
                    .putLong(KEY_LAST_CRASH_AT, System.currentTimeMillis())
                    .commit()
            } catch (_: Exception) {
                // Never interfere with default crash propagation
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    /**
     * Scrubs emails, phone numbers, and trims arbitrary text so private message bodies
     * or user PII can never enter logs or telemetry buffers.
     */
    fun redactSensitiveText(input: String?): String {
        if (input.isNullOrBlank()) return ""
        val noEmails = EMAIL_REGEX.replace(input, "[redacted-email]")
        val noPhones = PHONE_REGEX.replace(noEmails, "[redacted-phone]")
        return noPhones
            .replace(Regex("[\r\n]+"), " ")
            .trim()
            .take(160)
    }

    /**
     * Converts a concrete Firestore/Storage path into a structural pattern without user IDs
     * where possible, or keeps only top-level collection segments.
     */
    fun sanitizePath(path: String?): String {
        if (path.isNullOrBlank()) return "unknown"
        val segments = path.split('/').filter { it.isNotBlank() }
        if (segments.isEmpty()) return "unknown"
        return segments.mapIndexed { idx, seg ->
            if (idx % 2 == 0) seg.take(32) else "{id}"
        }.joinToString("/")
    }

    @Synchronized
    fun recordEvent(
        category: EventCategory,
        code: String,
        path: String? = null,
        severity: String = "warn",
    ) {
        when (category) {
            EventCategory.MESSAGE_SEND_FAILURE -> failedMessages.incrementAndGet()
            EventCategory.MEDIA_UPLOAD_FAILURE -> failedUploads.incrementAndGet()
            EventCategory.PUSH_DELIVERY_FAILURE -> pushFailures.incrementAndGet()
            EventCategory.FIRESTORE_PERMISSION_DENIED -> permissionDenied.incrementAndGet()
            EventCategory.ANR_WARNING -> anrWarnings.incrementAndGet()
            else -> Unit
        }
        val cleanCode = code.replace(Regex("[^a-zA-Z0-9_.-]"), "_").take(64).ifBlank { "unknown" }
        val event = TelemetryEvent(
            timestampMs = System.currentTimeMillis(),
            category = category,
            code = cleanCode,
            pathSummary = sanitizePath(path),
            severity = if (severity in setOf("info", "warn", "error")) severity else "warn",
        )
        if (recentEventsBuffer.size >= MAX_RECENT_EVENTS) {
            recentEventsBuffer.removeFirst()
        }
        recentEventsBuffer.addLast(event)

        if (BuildConfig.DEBUG) {
            runCatching {
                Log.w(TAG, "event=${event.category.wireName} code=${event.code} path=${event.pathSummary}")
            }
        }

        _snapshot.value = _snapshot.value.copy(
            appCheckMode = appCheckBuildMode(),
            failedMessageSends = failedMessages.get(),
            failedMediaUploads = failedUploads.get(),
            pushDeliveryFailures = pushFailures.get(),
            permissionDeniedEvents = permissionDenied.get(),
            anrWarnings = anrWarnings.get(),
            recentEvents = recentEventsBuffer.toList().reversed(),
        )
    }

    @Synchronized
    fun resetForTest() {
        failedMessages.set(0)
        failedUploads.set(0)
        pushFailures.set(0)
        permissionDenied.set(0)
        anrWarnings.set(0)
        recentEventsBuffer.clear()
        _snapshot.value = HealthSnapshot(appCheckMode = appCheckBuildMode())
    }
}
