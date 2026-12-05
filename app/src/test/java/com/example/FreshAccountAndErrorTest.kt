package com.example

import com.example.data.FeatureFlags
import com.example.data.model.CollTalkError
import com.example.data.model.CollTalkErrorCode
import com.example.data.model.UserProfileDoc
import com.example.ui.viewmodel.CollTalkUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class FreshAccountAndErrorTest {

    @Test
    fun `demo fallback is strictly disabled in runtime builds`() {
        assertFalse(FeatureFlags.includeDemoDataFallback)
        assertFalse(FeatureFlags.schoolBridgeEnabled)
    }

    @Test
    fun `fresh UserProfileDoc contains zero hardcoded university or persona defaults`() {
        val profile = UserProfileDoc()
        assertEquals("", profile.fullName)
        assertEquals("", profile.username)
        assertEquals("", profile.institution)
        assertEquals("", profile.institutionId)
        assertEquals("", profile.campus)
        assertEquals("", profile.faculty)
        assertEquals("", profile.department)
        assertEquals("", profile.programme)
        assertEquals("", profile.graduationYear)
        assertEquals("", profile.bio)
        assertEquals("", profile.githubUrl)
        assertTrue(profile.skills.isEmpty())
        assertTrue(profile.interests.isEmpty())
        assertEquals("Unverified", profile.verificationStatus)
        assertEquals("Unverified", profile.approvedVerificationStatus)
        assertEquals("Unassigned", profile.approvedRole)
        assertFalse(profile.onboardingCompleted)
    }

    @Test
    fun `fresh CollTalkUiState starts with zero fake conversations, notifications, or profile counters`() {
        val state = CollTalkUiState(isLoading = false, currentUserId = "uid_fresh_1")
        assertTrue(state.conversations.isEmpty())
        assertTrue(state.exploreFeed.isEmpty())
        assertTrue(state.notifications.isEmpty())
        assertEquals(0, state.unreadNotificationCount)
        assertEquals(0, state.realProjectsCount)
        assertEquals(0, state.realContributionsCount)
        assertEquals(0, state.realConnectionsCount)
        assertTrue(state.officialNotices.isEmpty())
        assertTrue(state.campusEvents.isEmpty())
        assertTrue(state.opportunities.isEmpty())
        assertTrue(state.projects.isEmpty())
        assertTrue(state.communities.isEmpty())
    }

    @Test
    fun `CollTalkError maps network, validation, and generic exceptions cleanly`() {
        val netErr = CollTalkError.fromThrowable(IOException("Unable to resolve host"))
        assertEquals(CollTalkErrorCode.NETWORK_UNAVAILABLE, netErr.code)
        assertTrue(netErr.retryable)

        val inputErr = CollTalkError.fromThrowable(IllegalArgumentException("Username must be at least 3 characters"))
        assertEquals(CollTalkErrorCode.INVALID_INPUT, inputErr.code)
        assertFalse(inputErr.retryable)

        val blockedErr = CollTalkError.fromThrowable(IllegalStateException("User is blocked"))
        assertEquals(CollTalkErrorCode.USER_BLOCKED, blockedErr.code)

        val genericErr = CollTalkError.fromThrowable(RuntimeException("Unexpected crash details"))
        assertEquals(CollTalkErrorCode.INTERNAL_ERROR, genericErr.code)
        assertFalse(genericErr.userMessage.contains("Unexpected crash details"))
    }
}
