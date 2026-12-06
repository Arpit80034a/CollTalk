package com.example

import com.example.data.firebase.PhoneNumberUtils
import com.example.data.model.PortfolioItemType
import com.example.data.model.ProfilePrivacyEvaluator
import com.example.data.model.ProfileValidation
import com.example.data.model.ReputationEventDoc
import com.example.data.model.ReputationEventType
import com.example.data.model.ReputationPolicy
import com.example.ui.components.CollTalkQrEncoder
import com.example.ui.viewmodel.CollTalkUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * CollTalk Phase 5 — Advanced Social & Academic Profiles JVM Unit Suite.
 *
 * Covers:
 * - Zero demonstration / zero starter metrics & badges on fresh accounts
 * - Strict profile & HTTPS-only portfolio URL validation
 * - All 10 academic portfolio item types & Portfolio vs Achievements categorization
 * - Contribution-based Academic Reputation engine (zero automatic badges, no likes/followers weight, revocation)
 * - All 10 backend-aligned Profile Privacy controls & sharing eligibility
 * - Canonical profile URL parsing & ISO/IEC 18004 QR code encoding
 */
class Phase5ProfileAndReputationTest {

    @Test
    fun freshAccount_hasZeroAuthoritativeMetricsAndZeroAutomaticBadges() {
        val state = CollTalkUiState()
        assertEquals(0, state.realPostsCount)
        assertEquals(0, state.realConnectionsCount)
        assertEquals(0, state.realProjectsCount)
        assertEquals(0, state.realContributionsCount)
        assertEquals(0, state.realFollowersCount)
        assertEquals(0, state.realFollowingCount)
        assertEquals(0, state.myReputationSummary.totalPoints)
        assertEquals(0, state.myReputationSummary.contributionCount)
        assertTrue(state.myReputationSummary.badges.isEmpty())
        assertTrue(state.myPortfolioItems.isEmpty())
        assertTrue(state.myReputationEvents.isEmpty())
        assertEquals("", state.profile.bio)
        assertTrue(state.profile.skills.isEmpty())
        assertTrue(state.profile.portfolioLinks.isEmpty())
    }

    @Test
    fun profileValidation_enforcesDisplayNameUsernameBioGradYearAndHttpsOnlyUrls() {
        assertNotNull(ProfileValidation.validateDisplayName("A"))
        assertNull(ProfileValidation.validateDisplayName("Ananya Sharma"))

        assertNotNull(ProfileValidation.validateUsername("ab"))
        assertNotNull(ProfileValidation.validateUsername("bad user!"))
        assertNull(ProfileValidation.validateUsername("@ananya.cs_27"))

        assertNotNull(ProfileValidation.validatePronouns("a".repeat(33)))
        assertNull(ProfileValidation.validatePronouns("she/her"))

        assertNotNull(ProfileValidation.validateBio("x".repeat(301)))
        assertNull(ProfileValidation.validateBio("Systems researcher focusing on distributed ML."))

        assertNotNull(ProfileValidation.validateGraduationYear("27"))
        assertNull(ProfileValidation.validateGraduationYear(""))
        assertNull(ProfileValidation.validateGraduationYear("2027"))

        // Strict HTTPS-only external links
        assertTrue(ProfileValidation.isSafeHttpsUrl("https://github.com/ananya-cs"))
        assertTrue(ProfileValidation.isSafeHttpsUrl("https://scholar.google.com/citations?user=abc"))
        assertFalse(ProfileValidation.isSafeHttpsUrl("http://insecure.example.com"))
        assertFalse(ProfileValidation.isSafeHttpsUrl("javascript:alert(1)"))
        assertFalse(ProfileValidation.isSafeHttpsUrl("data:text/html,<h1>x</h1>"))
        assertFalse(ProfileValidation.isSafeHttpsUrl("https://example.com/javascript:foo"))

        assertNotNull(ProfileValidation.validatePortfolioLink("", "https://github.com/a"))
        assertNotNull(ProfileValidation.validatePortfolioLink("GitHub", "http://github.com/a"))
        assertNull(ProfileValidation.validatePortfolioLink("GitHub", "https://github.com/a"))

        assertNotNull(ProfileValidation.validatePortfolioItem("X", "", emptyList()))
        assertNotNull(
            ProfileValidation.validatePortfolioItem(
                title = "Valid Project",
                description = "Details",
                externalLinks = listOf("http://not-https.example.com")
            )
        )
        assertNull(
            ProfileValidation.validatePortfolioItem(
                title = "Distributed Consensus Engine",
                description = "Raft implementation in Kotlin.",
                externalLinks = listOf("https://github.com/colltalk/raft-kt")
            )
        )
    }

    @Test
    fun portfolioItemTypes_coverAllTenTypesAndTabCategorization() {
        assertEquals(10, PortfolioItemType.entries.size)
        val expectedKeys = setOf(
            "academic_project",
            "research_project",
            "publication",
            "github_repository",
            "certification",
            "internship",
            "work_experience",
            "competition_achievement",
            "volunteer_contribution",
            "technical_skill"
        )
        assertEquals(expectedKeys, PortfolioItemType.entries.map { it.wireKey }.toSet())

        // Achievements tab types
        assertTrue(PortfolioItemType.PUBLICATION.isAchievementCategory)
        assertTrue(PortfolioItemType.CERTIFICATION.isAchievementCategory)
        assertTrue(PortfolioItemType.COMPETITION_ACHIEVEMENT.isAchievementCategory)
        assertFalse(PortfolioItemType.ACADEMIC_PROJECT.isAchievementCategory)
        assertFalse(PortfolioItemType.INTERNSHIP.isAchievementCategory)

        // Project metric contributors
        val projectTypes = PortfolioItemType.entries.filter { it.isProjectMetric }.toSet()
        assertEquals(
            setOf(
                PortfolioItemType.ACADEMIC_PROJECT,
                PortfolioItemType.RESEARCH_PROJECT,
                PortfolioItemType.GITHUB_REPOSITORY
            ),
            projectTypes
        )
    }

    @Test
    fun reputationPolicy_countsOnlySixContributionTypesAndExcludesLikesFollowersAndRevoked() {
        assertEquals(6, ReputationEventType.entries.size)
        assertFalse(ReputationPolicy.isEligibleContributionType("like"))
        assertFalse(ReputationPolicy.isEligibleContributionType("follower"))
        assertFalse(ReputationPolicy.isEligibleContributionType("profile_view"))
        assertTrue(ReputationPolicy.isEligibleContributionType("verified_achievement"))

        // Empty events -> zero points, zero badges
        val empty = ReputationPolicy.computeSummary("u1", emptyList())
        assertEquals(0, empty.totalPoints)
        assertEquals(0, empty.contributionCount)
        assertTrue(empty.badges.isEmpty())

        val events = listOf(
            ReputationEventDoc(id = "e1", userId = "u1", eventType = "verified_achievement", points = 30, status = "active"),
            ReputationEventDoc(id = "e2", userId = "u1", eventType = "completed_mentorship", points = 20, status = "active"),
            ReputationEventDoc(id = "e3", userId = "u1", eventType = "like", points = 999, status = "active"),
            ReputationEventDoc(id = "e4", userId = "u1", eventType = "follower", points = 500, status = "active"),
            ReputationEventDoc(id = "e5", userId = "u1", eventType = "helpful_academic_answer", points = 15, status = "revoked")
        )
        val summary = ReputationPolicy.computeSummary("u1", events)
        assertEquals(50, summary.totalPoints)
        assertEquals(2, summary.contributionCount)
        assertTrue("Verified Achiever" in summary.badges)
        assertTrue("Academic Mentor" in summary.badges)
        assertFalse("Helpful Scholar" in summary.badges)
    }

    @Test
    fun privacyEvaluator_enforcesAllProfileSectionsSharingAndPresencePolicies() {
        // Profile visibility
        assertTrue(ProfilePrivacyEvaluator.canViewProfile("private", isSelf = true, isConnected = false, sameVerifiedInstitution = false))
        assertFalse(ProfilePrivacyEvaluator.canViewProfile("private", isSelf = false, isConnected = true, sameVerifiedInstitution = true))
        assertFalse(ProfilePrivacyEvaluator.canViewProfile("institution", isSelf = false, isConnected = false, sameVerifiedInstitution = false))
        assertTrue(ProfilePrivacyEvaluator.canViewProfile("institution", isSelf = false, isConnected = false, sameVerifiedInstitution = true))
        assertFalse(ProfilePrivacyEvaluator.canViewProfile("connections", isSelf = false, isConnected = false, sameVerifiedInstitution = true))
        assertTrue(ProfilePrivacyEvaluator.canViewProfile("connections", isSelf = false, isConnected = true, sameVerifiedInstitution = false))

        // Direct messaging policy
        assertTrue(ProfilePrivacyEvaluator.canDirectMessage("everyone", isConnected = false, sameVerifiedInstitution = false))
        assertFalse(ProfilePrivacyEvaluator.canDirectMessage("connections", isConnected = false, sameVerifiedInstitution = true))
        assertTrue(ProfilePrivacyEvaluator.canDirectMessage("connections", isConnected = true, sameVerifiedInstitution = false))
        assertFalse(ProfilePrivacyEvaluator.canDirectMessage("none", isConnected = true, sameVerifiedInstitution = true))

        // Follow approval
        assertTrue(ProfilePrivacyEvaluator.requiresFollowApproval("approval_required"))
        assertFalse(ProfilePrivacyEvaluator.requiresFollowApproval("everyone"))

        // Scoped sections (connections / portfolio)
        assertFalse(ProfilePrivacyEvaluator.canViewScopedSection("only_me", isSelf = false, isConnected = true, sameVerifiedInstitution = true))
        assertTrue(ProfilePrivacyEvaluator.canViewScopedSection("only_me", isSelf = true, isConnected = false, sameVerifiedInstitution = false))

        // Presence
        assertFalse(ProfilePrivacyEvaluator.canShowPresence(onlineStatusVisible = false, lastSeenVisibility = "nobody", isConnected = true))
        assertFalse(ProfilePrivacyEvaluator.canShowPresence(onlineStatusVisible = true, lastSeenVisibility = "connections", isConnected = false))
        assertTrue(ProfilePrivacyEvaluator.canShowPresence(onlineStatusVisible = true, lastSeenVisibility = "connections", isConnected = true))

        // Profile sharing respects profile visibility & discoverability
        assertTrue(ProfilePrivacyEvaluator.canSharePublicProfileLink(profileVisibility = "public", discoverable = true))
        assertFalse(ProfilePrivacyEvaluator.canSharePublicProfileLink(profileVisibility = "private", discoverable = true))
        assertFalse(ProfilePrivacyEvaluator.canSharePublicProfileLink(profileVisibility = "public", discoverable = false))
    }

    @Test
    fun profileSharing_parsesCanonicalLinksAndGeneratesValidVersion3QrMatrix() {
        assertEquals("ananya.cs", PhoneNumberUtils.parseCollTalkProfileHandle("https://colltalk.app/@ananya.cs"))
        assertEquals("ananya.cs", PhoneNumberUtils.parseCollTalkProfileHandle("colltalk://user/ananya.cs"))
        assertEquals("ananya.cs", PhoneNumberUtils.parseCollTalkProfileHandle("@ananya.cs"))

        val matrix = CollTalkQrEncoder.encode("https://colltalk.app/@ananya.cs")
        assertEquals(29, matrix.size)
        assertTrue(matrix.all { it.size == 29 })
        // Top-left finder pattern corner and center must be dark modules
        assertTrue(matrix[0][0])
        assertTrue(matrix[3][3])
        assertTrue(matrix[6][6])
    }
}
