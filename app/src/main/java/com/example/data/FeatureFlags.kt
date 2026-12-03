package com.example.data

import com.example.BuildConfig

/**
 * Centralized release-safety feature flags.
 *
 * In release builds (BuildConfig.DEBUG == false):
 * - Demonstration/mock campus records are disabled so users see real Cloud Firestore data.
 * - School Bridge is gated off until full age-verification and minor-safety legal review completes.
 */
object FeatureFlags {
    val includeDemoDataFallback: Boolean = BuildConfig.DEBUG
    val schoolBridgeEnabled: Boolean = BuildConfig.DEBUG
    val webrtcCallsEnabled: Boolean = false
    const val MAX_UPLOAD_IMAGE_BYTES: Long = 10L * 1024L * 1024L
    const val MAX_UPLOAD_DOCUMENT_BYTES: Long = 20L * 1024L * 1024L
}
