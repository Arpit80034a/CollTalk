package com.example

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.example.data.FeatureFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 10 Google Play Release Engineering verification tests.
 * Validates compiled manifest permissions, Play metadata constraints, application identity,
 * and release-safe feature flags without fabricating physical device or Play Console outcomes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase10ReleaseReadinessTest {

    @Test
    fun compiledAppMetadata_satisfiesGooglePlayTitleAndIdentityRequirements() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appTitle = context.getString(R.string.app_name)

        assertEquals("CollTalk", appTitle)
        assertTrue("Play title must be <= 30 characters", appTitle.length <= 30)
        assertFalse("Play title must not contain promotional buzzwords", appTitle.contains("Free", ignoreCase = true))
        assertEquals("com.aistudio.colltalk.vqxkrm", BuildConfig.APPLICATION_ID)
        assertTrue("versionCode must be >= 1", BuildConfig.VERSION_CODE >= 1)
        assertTrue("versionName must be non-blank", BuildConfig.VERSION_NAME.isNotBlank())
    }

    @Test
    fun compiledManifest_excludesProhibitedGooglePlayPermissions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val requested = pkgInfo.requestedPermissions?.toSet().orEmpty()

        val forbidden = setOf(
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.WRITE_EXTERNAL_STORAGE",
            "android.permission.READ_MEDIA_IMAGES",
            "android.permission.READ_MEDIA_VIDEO",
            "android.permission.READ_SMS",
            "android.permission.RECEIVE_SMS",
            "android.permission.QUERY_ALL_PACKAGES",
            "android.permission.REQUEST_INSTALL_PACKAGES",
            "android.permission.SYSTEM_ALERT_WINDOW",
            "android.permission.ACCESS_BACKGROUND_LOCATION"
        )
        val violations = requested.intersect(forbidden)
        assertTrue("Prohibited Google Play permissions found: $violations", violations.isEmpty())

        // Verify expected least-privilege permissions are present
        assertTrue(requested.contains("android.permission.INTERNET"))
        assertTrue(requested.contains("android.permission.POST_NOTIFICATIONS"))
    }

    @Test
    fun releaseFeatureFlags_enforceDemoFree18PlusProductionBounds() {
        assertFalse(FeatureFlags.includeDemoDataFallback)
        assertFalse(FeatureFlags.schoolBridgeEnabled)
        assertFalse(FeatureFlags.webrtcCallsEnabled)
        assertFalse(FeatureFlags.largeScaleVideoDistributionEnabled)
        assertTrue(FeatureFlags.MAX_UPLOAD_IMAGE_BYTES <= 10L * 1024L * 1024L)
        assertTrue(FeatureFlags.MAX_SHORT_VIDEO_DURATION_SEC <= 60)
    }
}
