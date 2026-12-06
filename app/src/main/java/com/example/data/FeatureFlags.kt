package com.example.data

import com.example.BuildConfig

/**
 * Centralized release-safety feature flags.
 *
 * Production & staging builds NEVER inject demonstration or mock fallback records when
 * Firebase returns empty collections or encounters a network/permission error.
 * DemoDataAdapter is strictly isolated for local unit-test/preview fixtures only.
 */
object FeatureFlags {
    const val includeDemoDataFallback: Boolean = false
    const val schoolBridgeEnabled: Boolean = false
    const val webrtcCallsEnabled: Boolean = false
    val diagnosticsEnabled: Boolean = BuildConfig.DEBUG
    const val MAX_UPLOAD_IMAGE_BYTES: Long = 10L * 1024L * 1024L
    const val MAX_UPLOAD_DOCUMENT_BYTES: Long = 20L * 1024L * 1024L
    const val MAX_SHORT_VIDEO_BYTES: Long = 25L * 1024L * 1024L
    const val MAX_SHORT_VIDEO_DURATION_SEC: Int = 60
    const val MAX_POST_MEDIA_ITEMS: Int = 5
    const val STORY_TTL_MS: Long = 24L * 60L * 60L * 1000L
    const val largeScaleVideoDistributionEnabled: Boolean = false
}
