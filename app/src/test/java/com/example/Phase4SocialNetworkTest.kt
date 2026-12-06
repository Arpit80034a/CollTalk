package com.example

import com.example.data.FeatureFlags
import com.example.data.model.*
import com.example.ui.screens.FRESH_EXPLORE_EMPTY_MESSAGE
import com.example.ui.viewmodel.CollTalkUiState
import org.junit.Assert.*
import org.junit.Test

/**
 * Automated JVM unit tests for CollTalk Phase 4 — Real Social Network, Explore & Content Publishing.
 * Covers canonical relationship IDs, interpretable recommendation logic, video upload safeguards,
 * 24-hour story expiry, and fresh-account zero-activity invariants (SOCIAL-01 .. SOCIAL-20).
 */
class Phase4SocialNetworkTest {

    @Test
    fun canonicalRelationshipIds_areDeterministicAndSeparate() {
        val followAB = CanonicalRelationshipIds.followId("uid_alpha", "uid_beta")
        val followBA = CanonicalRelationshipIds.followId("uid_beta", "uid_alpha")
        assertNotEquals("Follow relationships must be directional", followAB, followBA)
        assertEquals("follow_uid_alpha_uid_beta", followAB)

        val connAB = CanonicalRelationshipIds.connectionId("uid_beta", "uid_alpha")
        val connBA = CanonicalRelationshipIds.connectionId("uid_alpha", "uid_beta")
        assertEquals("Connections must use canonical sorted IDs to prevent duplicates", connAB, connBA)
        assertEquals("conn_uid_alpha_uid_beta", connAB)
        assertNotEquals("Follow and Connection IDs must never collide", followAB, connAB)
    }

    @Test
    fun contentTypesAndReactionTypes_coverAllSrsOptions() {
        assertEquals(10, SocialContentType.entries.size)
        val wireValues = SocialContentType.entries.map { it.wireValue }.toSet()
        assertTrue(
            wireValues.containsAll(
                listOf("text", "photo", "multi_photo", "video", "story", "question", "poll", "project", "research", "achievement")
            )
        )
        assertEquals(SocialContentType.STORY, SocialContentType.fromWire("story"))
        assertEquals(SocialContentType.POLL, SocialContentType.fromWire("poll"))
        assertEquals(SocialContentType.TEXT_UPDATE, SocialContentType.fromWire("unknown"))

        assertEquals(5, PostReactionType.entries.size)
        assertEquals(
            setOf("like", "insightful", "celebrate", "support", "curious"),
            PostReactionType.entries.map { it.wireValue }.toSet()
        )
    }

    @Test
    fun recommendationEngine_explainsExplicitSignalsAndNeverFabricatesReasons() {
        val now = 1_750_000_000_000L
        val criteria = RecommendationCriteria(
            viewerUid = "user_a",
            viewerInstitution = "IIT Delhi",
            viewerInstitutionId = "inst_iitd",
            interests = setOf("Robotics", "Computer Vision"),
            skills = setOf("Kotlin"),
            followedUids = setOf("user_b"),
            acceptedConnectionUids = setOf("user_conn"),
            memberCommunityIds = setOf("comm_ai"),
            savedCategories = setOf("Research"),
            blockedUids = setOf("user_blocked"),
            hiddenPostIds = setOf("post_hidden"),
            mutedTopics = setOf("Crypto")
        )

        val posts = listOf(
            RankablePost(
                id = "post_followed_robotics",
                authorId = "user_b",
                authorName = "Riya Sharma",
                institution = "IIT Delhi",
                institutionId = "inst_iitd",
                communityId = "",
                category = "Projects",
                topics = listOf("Robotics"),
                skills = listOf("ROS"),
                visibility = "public",
                createdAtMs = now - 60_000L,
                reactionCount = 4,
                commentCount = 2
            ),
            RankablePost(
                id = "post_unrelated_public",
                authorId = "user_stranger",
                authorName = "Ananya Verma",
                institution = "Other University",
                institutionId = "inst_other",
                communityId = "",
                category = "Campus Life",
                topics = listOf("Gardening"),
                skills = emptyList(),
                visibility = "public",
                createdAtMs = now - 30_000L,
                reactionCount = 1,
                commentCount = 0
            ),
            RankablePost(
                id = "post_blocked_author",
                authorId = "user_blocked",
                authorName = "Blocked User",
                institution = "IIT Delhi",
                institutionId = "inst_iitd",
                communityId = "",
                category = "Projects",
                topics = listOf("Robotics"),
                skills = listOf("Kotlin"),
                visibility = "public",
                createdAtMs = now - 10_000L,
                reactionCount = 50,
                commentCount = 10
            ),
            RankablePost(
                id = "post_hidden",
                authorId = "user_b",
                authorName = "Riya Sharma",
                institution = "IIT Delhi",
                institutionId = "inst_iitd",
                communityId = "",
                category = "Projects",
                topics = listOf("Robotics"),
                skills = emptyList(),
                visibility = "public",
                createdAtMs = now - 5_000L,
                reactionCount = 0,
                commentCount = 0
            ),
            RankablePost(
                id = "post_muted_topic",
                authorId = "user_b",
                authorName = "Riya Sharma",
                institution = "IIT Delhi",
                institutionId = "inst_iitd",
                communityId = "",
                category = "Campus Life",
                topics = listOf("Crypto"),
                skills = emptyList(),
                visibility = "public",
                createdAtMs = now - 5_000L,
                reactionCount = 0,
                commentCount = 0
            ),
            RankablePost(
                id = "post_connections_denied",
                authorId = "user_non_conn",
                authorName = "Non Connection",
                institution = "Other University",
                institutionId = "inst_other",
                communityId = "",
                category = "Research",
                topics = emptyList(),
                skills = emptyList(),
                visibility = "connections",
                createdAtMs = now - 5_000L,
                reactionCount = 0,
                commentCount = 0
            ),
            RankablePost(
                id = "post_connections_allowed",
                authorId = "user_conn",
                authorName = "Connected Peer",
                institution = "Other University",
                institutionId = "inst_other",
                communityId = "",
                category = "Research",
                topics = emptyList(),
                skills = emptyList(),
                visibility = "connections",
                createdAtMs = now - 120_000L,
                reactionCount = 0,
                commentCount = 0
            )
        )

        val ranked = SocialRecommendationEngine.rankAndExplain(
            posts = posts,
            criteria = criteria,
            mode = "for_you",
            chronological = false,
            nowMs = now
        )

        val ids = ranked.map { it.postId }
        assertFalse("Blocked author posts must be excluded", "post_blocked_author" in ids)
        assertFalse("Hidden posts must be excluded", "post_hidden" in ids)
        assertFalse("Muted topic posts must be excluded", "post_muted_topic" in ids)
        assertFalse("Connections-only post from non-connection must be excluded", "post_connections_denied" in ids)
        assertTrue("Connections-only post from accepted connection must be included", "post_connections_allowed" in ids)
        assertEquals("Followed + campus + interest post should rank first", "post_followed_robotics", ranked.first().postId)
        assertTrue(ranked.first().explanation.contains("follow", ignoreCase = true))

        val unrelated = ranked.first { it.postId == "post_unrelated_public" }
        assertEquals(
            "Engine must NEVER fabricate a recommendation explanation when no explicit criterion matched",
            "",
            unrelated.explanation
        )

        val followingOnly = SocialRecommendationEngine.rankAndExplain(
            posts = posts,
            criteria = criteria,
            mode = "following",
            nowMs = now
        )
        assertEquals(listOf("post_followed_robotics"), followingOnly.map { it.postId })

        val latestOrdered = SocialRecommendationEngine.rankAndExplain(
            posts = posts,
            criteria = criteria,
            mode = "for_you",
            chronological = true,
            nowMs = now
        )
        assertEquals("Chronological toggle must sort newest first", "post_unrelated_public", latestOrdered.first().postId)

        val myCampusOnly = SocialRecommendationEngine.rankAndExplain(
            posts = posts,
            criteria = criteria,
            mode = "for_you",
            myCampusOnly = true,
            nowMs = now
        )
        assertEquals(listOf("post_followed_robotics"), myCampusOnly.map { it.postId })
    }

    @Test
    fun videoUploadPolicy_enforcesStagingBandwidthAndDurationSafeguards() {
        assertFalse(
            "Large-scale short-video distribution must remain disabled in staging",
            FeatureFlags.largeScaleVideoDistributionEnabled
        )
        assertEquals(25L * 1024L * 1024L, FeatureFlags.MAX_SHORT_VIDEO_BYTES)
        assertEquals(60, FeatureFlags.MAX_SHORT_VIDEO_DURATION_SEC)

        val ok = VideoUploadPolicy.validateVideo("video/mp4", 10L * 1024L * 1024L, 45_000L)
        assertTrue(ok.valid)

        val tooBig = VideoUploadPolicy.validateVideo("video/mp4", 30L * 1024L * 1024L, 20_000L)
        assertFalse(tooBig.valid)
        assertTrue(tooBig.errorMessage.contains("25 MB"))

        val tooLong = VideoUploadPolicy.validateVideo("video/mp4", 5L * 1024L * 1024L, 75_000L)
        assertFalse(tooLong.valid)
        assertTrue(tooLong.errorMessage.contains("60 seconds"))

        val badMime = VideoUploadPolicy.validateVideo("application/x-executable", 1024L, 5_000L)
        assertFalse(badMime.valid)
    }

    @Test
    fun storyExpiryPolicy_enforcesAuthoritative24HourLifetime() {
        val createdMs = 1_750_000_000_000L
        val expiresMs = StoryExpiryPolicy.computeExpiresAtMs(createdMs)
        val diff = expiresMs - createdMs
        assertTrue("Expiry must be strictly <= 24h after creation", diff <= FeatureFlags.STORY_TTL_MS)
        assertTrue("Expiry must be close to 24h", diff >= FeatureFlags.STORY_TTL_MS - 10_000L)

        assertTrue(StoryExpiryPolicy.isStoryActive(expiresMs, createdMs + 3_600_000L))
        assertFalse(StoryExpiryPolicy.isStoryActive(expiresMs, expiresMs))
        assertFalse(StoryExpiryPolicy.isStoryActive(expiresMs, expiresMs + 1_000L))
        assertEquals("Expired", StoryExpiryPolicy.remainingTimeLabel(expiresMs, expiresMs + 1_000L))
    }

    @Test
    fun freshAccountExploreAndSocialState_hasZeroFakeDataAndExactEmptyPrompt() {
        val freshState = CollTalkUiState(currentUserId = "fresh_uid_001")
        assertEquals("Discover people and create your first update.", FRESH_EXPLORE_EMPTY_MESSAGE)
        assertTrue("Fresh Explore feed must be empty", freshState.exploreFeed.isEmpty())
        assertTrue("Fresh active stories must be empty", freshState.activeStories.isEmpty())
        assertTrue("Fresh live notifications must be empty", freshState.liveNotifications.isEmpty())
        assertEquals(0, freshState.realPostsCount)
        assertEquals(0, freshState.realFollowersCount)
        assertEquals(0, freshState.realFollowingCount)
        assertEquals(0, freshState.realConnectionsCount)
        assertEquals(0, freshState.unreadNotificationCount)
    }
}
