package com.example.data.model

import com.example.data.FeatureFlags

/**
 * Canonical relationship document IDs shared between Android, Firestore Rules, and Cloud Functions.
 * Keeps Follow, Connection, and Community Membership strictly separate with zero duplicate edges.
 */
object CanonicalRelationshipIds {
    fun followId(followerUid: String, followingUid: String): String {
        return "follow_${followerUid.trim()}_${followingUid.trim()}".take(120)
    }

    fun connectionId(uidA: String, uidB: String): String {
        val sorted = listOf(uidA.trim(), uidB.trim()).sorted()
        return "conn_${sorted[0]}_${sorted[1]}".take(120)
    }
}

/**
 * All 10 official SRS Phase 4 content types supported by the Content Creator Studio.
 */
enum class SocialContentType(
    val wireValue: String,
    val label: String,
    val defaultCategory: String,
    val supportsMultipleMedia: Boolean = false,
    val requiresVideo: Boolean = false,
    val isStory: Boolean = false,
    val supportsPoll: Boolean = false
) {
    TEXT_UPDATE("text", "Text update", "Campus Life"),
    PHOTOGRAPH("photo", "Photograph", "Campus Life"),
    MULTIPLE_PHOTOS("multi_photo", "Multiple photographs", "Campus Life", supportsMultipleMedia = true),
    VIDEO("video", "Video", "Campus Life", requiresVideo = true),
    STORY("story", "Story (24h)", "Campus Life", isStory = true),
    ACADEMIC_QUESTION("question", "Academic question", "Research"),
    POLL("poll", "Poll", "Campus Life", supportsPoll = true),
    PROJECT_SHOWCASE("project", "Project showcase", "Projects", supportsMultipleMedia = true),
    RESEARCH_UPDATE("research", "Research update", "Research", supportsMultipleMedia = true),
    ACHIEVEMENT("achievement", "Achievement", "Achievements", supportsMultipleMedia = true);

    companion object {
        fun fromWire(value: String): SocialContentType {
            return entries.firstOrNull { it.wireValue.equals(value.trim(), ignoreCase = true) } ?: TEXT_UPDATE
        }
    }
}

/**
 * Official SRS Phase 4 post/story reaction types.
 */
enum class PostReactionType(val wireValue: String, val label: String, val emoji: String) {
    LIKE("like", "Like", "👍"),
    INSIGHTFUL("insightful", "Insightful", "💡"),
    CELEBRATE("celebrate", "Celebrate", "🎉"),
    SUPPORT("support", "Support", "🙌"),
    CURIOUS("curious", "Curious", "🤔");

    companion object {
        fun fromWire(raw: String?): PostReactionType? {
            if (raw.isNullOrBlank()) return null
            return entries.firstOrNull { it.wireValue.equals(raw.trim(), ignoreCase = true) }
        }
    }
}

/**
 * Enforces short-form video file size, duration, MIME allowlist, and staging bandwidth safeguards.
 */
object VideoUploadPolicy {
    val ALLOWED_VIDEO_MIMES: Set<String> = setOf(
        "video/mp4",
        "video/quicktime",
        "video/webm"
    )

    val ALLOWED_IMAGE_MIMES: Set<String> = setOf(
        "image/jpeg",
        "image/jpg",
        "image/png",
        "image/webp"
    )

    const val BANDWIDTH_NOTICE_TEXT: String =
        "Short-form videos are limited to 60 seconds and 25 MB. Large-scale video distribution is disabled during staging."

    data class ValidationResult(
        val valid: Boolean,
        val errorMessage: String = ""
    )

    fun validateVideo(
        mimeType: String,
        sizeBytes: Long,
        durationMs: Long
    ): ValidationResult {
        val cleanMime = mimeType.trim().lowercase()
        if (cleanMime !in ALLOWED_VIDEO_MIMES) {
            return ValidationResult(
                valid = false,
                errorMessage = "Unsupported video format ($mimeType). Use MP4, MOV, or WebM."
            )
        }
        if (sizeBytes <= 0L) {
            return ValidationResult(
                valid = false,
                errorMessage = "Video file appears empty or unreadable."
            )
        }
        if (sizeBytes > FeatureFlags.MAX_SHORT_VIDEO_BYTES) {
            val mb = FeatureFlags.MAX_SHORT_VIDEO_BYTES / (1024L * 1024L)
            return ValidationResult(
                valid = false,
                errorMessage = "Video exceeds the $mb MB staging bandwidth limit."
            )
        }
        val maxDurationMs = FeatureFlags.MAX_SHORT_VIDEO_DURATION_SEC * 1000L
        if (durationMs > maxDurationMs) {
            return ValidationResult(
                valid = false,
                errorMessage = "Short-form videos must be ${FeatureFlags.MAX_SHORT_VIDEO_DURATION_SEC} seconds or shorter."
            )
        }
        return ValidationResult(valid = true)
    }

    fun validateImage(mimeType: String, sizeBytes: Long): ValidationResult {
        val cleanMime = mimeType.trim().lowercase()
        if (cleanMime !in ALLOWED_IMAGE_MIMES) {
            return ValidationResult(
                valid = false,
                errorMessage = "Unsupported image format ($mimeType). Use JPEG, PNG, or WebP."
            )
        }
        if (sizeBytes <= 0L) {
            return ValidationResult(
                valid = false,
                errorMessage = "Selected image appears empty or unreadable."
            )
        }
        if (sizeBytes > FeatureFlags.MAX_UPLOAD_IMAGE_BYTES) {
            val mb = FeatureFlags.MAX_UPLOAD_IMAGE_BYTES / (1024L * 1024L)
            return ValidationResult(
                valid = false,
                errorMessage = "Image exceeds the $mb MB upload limit."
            )
        }
        return ValidationResult(valid = true)
    }
}

/**
 * Authoritative 24-hour story expiry helpers.
 */
object StoryExpiryPolicy {
    // 5-second safety buffer ensures client-computed expiresAt stays strictly <= server request.time + 24h
    private const val SERVER_SKEW_BUFFER_MS: Long = 5_000L

    fun computeExpiresAtMs(createdAtMs: Long): Long {
        return createdAtMs + FeatureFlags.STORY_TTL_MS - SERVER_SKEW_BUFFER_MS
    }

    fun isStoryActive(expiresAtMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
        return expiresAtMs > nowMs
    }

    fun remainingTimeLabel(expiresAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val remainingMs = (expiresAtMs - nowMs).coerceAtLeast(0L)
        if (remainingMs == 0L) return "Expired"
        val hours = remainingMs / (60L * 60L * 1000L)
        val minutes = (remainingMs % (60L * 60L * 1000L)) / (60L * 1000L)
        return if (hours >= 1L) "${hours}h left" else "${minutes.coerceAtLeast(1L)}m left"
    }
}

/**
 * Explicit, user-observable recommendation signals ONLY.
 * Strictly NEVER reads private messages, direct conversations, or fabricated reasons.
 */
data class RecommendationCriteria(
    val viewerUid: String,
    val viewerInstitution: String = "",
    val viewerInstitutionId: String = "",
    val interests: Set<String> = emptySet(),
    val skills: Set<String> = emptySet(),
    val followedUids: Set<String> = emptySet(),
    val acceptedConnectionUids: Set<String> = emptySet(),
    val memberCommunityIds: Set<String> = emptySet(),
    val savedCategories: Set<String> = emptySet(),
    val blockedUids: Set<String> = emptySet(),
    val hiddenPostIds: Set<String> = emptySet(),
    val mutedTopics: Set<String> = emptySet()
)

data class RankablePost(
    val id: String,
    val authorId: String,
    val authorName: String,
    val institution: String,
    val institutionId: String,
    val communityId: String,
    val category: String,
    val topics: List<String>,
    val skills: List<String>,
    val visibility: String,
    val createdAtMs: Long,
    val reactionCount: Int,
    val commentCount: Int
)

data class RankedPostResult(
    val postId: String,
    val score: Double,
    val explanation: String // Strictly derived from matched explicit criteria; empty if none matched.
)

/**
 * Interpretable recommendation and feed-ordering engine.
 * Guarantees:
 * - Zero usage of private conversations or direct messages.
 * - Zero fabricated explanations (returns empty explanation when no explicit criterion matched).
 * - Strict mutual-block, hidden-post, muted-topic, and visibility filtering.
 * - Supports deterministic chronological mode and topic filtering.
 */
object SocialRecommendationEngine {

    fun rankAndExplain(
        posts: List<RankablePost>,
        criteria: RecommendationCriteria,
        mode: String = "for_you", // "for_you" | "following" | "discover"
        myCampusOnly: Boolean = false,
        topicFilter: String = "",
        chronological: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): List<RankedPostResult> {
        val normInterests = criteria.interests.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val normSkills = criteria.skills.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val normSavedCats = criteria.savedCategories.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val normMutedTopics = criteria.mutedTopics.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val normInstitution = criteria.viewerInstitution.trim().lowercase()
        val normInstitutionId = criteria.viewerInstitutionId.trim().lowercase()
        val normTopicFilter = topicFilter.trim().lowercase()

        val eligible = posts.filter { post ->
            if (post.id in criteria.hiddenPostIds) return@filter false
            if (post.authorId in criteria.blockedUids) return@filter false

            // Visibility check (client mirror of authoritative rules)
            val visOk = when (post.visibility.trim().lowercase()) {
                "public" -> true
                "private" -> post.authorId == criteria.viewerUid
                "connections" -> post.authorId == criteria.viewerUid || post.authorId in criteria.acceptedConnectionUids
                "institution" -> post.authorId == criteria.viewerUid ||
                    (normInstitutionId.isNotEmpty() && post.institutionId.equals(normInstitutionId, ignoreCase = true)) ||
                    (normInstitution.isNotEmpty() && post.institution.equals(normInstitution, ignoreCase = true))
                "community" -> post.authorId == criteria.viewerUid ||
                    (post.communityId.isNotBlank() && post.communityId in criteria.memberCommunityIds)
                else -> post.authorId == criteria.viewerUid
            }
            if (!visOk) return@filter false

            // Muted topic check
            val postTokens = (post.topics + post.skills + post.category)
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
            if (normMutedTopics.isNotEmpty() && postTokens.any { it in normMutedTopics }) {
                return@filter false
            }

            // Mode filter
            if (mode == "following" && post.authorId != criteria.viewerUid && post.authorId !in criteria.followedUids) {
                return@filter false
            }

            // My Campus filter
            if (myCampusOnly) {
                val matchesCampus =
                    (normInstitutionId.isNotEmpty() && post.institutionId.equals(normInstitutionId, ignoreCase = true)) ||
                        (normInstitution.isNotEmpty() && post.institution.equals(normInstitution, ignoreCase = true))
                if (!matchesCampus) return@filter false
            }

            // Explicit topic filter
            if (normTopicFilter.isNotEmpty() && normTopicFilter != "all" && normTopicFilter != "for you") {
                val matchesTopic = post.category.equals(normTopicFilter, ignoreCase = true) ||
                    post.topics.any { it.equals(normTopicFilter, ignoreCase = true) } ||
                    post.skills.any { it.equals(normTopicFilter, ignoreCase = true) }
                if (!matchesTopic) return@filter false
            }

            true
        }

        val scored = eligible.map { post ->
            var score = 0.0
            val reasons = mutableListOf<String>()

            if (post.authorId in criteria.followedUids) {
                score += 45.0
                reasons += "From ${post.authorName.ifBlank { "an account" }} you follow"
            }
            if (post.communityId.isNotBlank() && post.communityId in criteria.memberCommunityIds) {
                score += 35.0
                reasons += "From a community you joined"
            }
            val sameInstitution =
                (normInstitutionId.isNotEmpty() && post.institutionId.equals(normInstitutionId, ignoreCase = true)) ||
                    (normInstitution.isNotEmpty() && post.institution.equals(normInstitution, ignoreCase = true))
            if (sameInstitution && post.institution.isNotBlank()) {
                score += 24.0
                reasons += "From your campus (${post.institution})"
            }

            val rawTags = (post.topics + post.skills + listOf(post.category)).filter { it.isNotBlank() }
            val matchedSkill = rawTags.firstOrNull { it.trim().lowercase() in normSkills }
            val matchedInterest = rawTags.firstOrNull { it.trim().lowercase() in normInterests }
            if (matchedInterest != null) {
                score += 22.0
                reasons += "Matches your interest in $matchedInterest"
            } else if (matchedSkill != null) {
                score += 20.0
                reasons += "Matches your skill in $matchedSkill"
            }

            if (post.category.trim().lowercase() in normSavedCats) {
                score += 12.0
                reasons += "Similar to posts you saved in ${post.category}"
            }

            // Recency boost (decays gently over 7 days)
            val ageHours = ((nowMs - post.createdAtMs).coerceAtLeast(0L)).toDouble() / (60.0 * 60.0 * 1000.0)
            val recencyBoost = (18.0 - (ageHours * 0.1)).coerceAtLeast(0.0)
            score += recencyBoost

            // Light engagement tie-breaker (bounded so small creators aren't buried)
            val engagementBoost = (post.reactionCount * 0.5 + post.commentCount * 1.0).coerceAtMost(10.0)
            score += engagementBoost

            // Never fabricate a reason when no explicit criterion matched.
            val explanation = reasons.take(2).joinToString(" • ")
            RankedPostResult(
                postId = post.id,
                score = score,
                explanation = explanation
            )
        }

        val postById = eligible.associateBy { it.id }
        return if (chronological || mode == "following") {
            scored.sortedByDescending { postById[it.postId]?.createdAtMs ?: 0L }
        } else {
            scored.sortedWith(
                compareByDescending<RankedPostResult> { it.score }
                    .thenByDescending { postById[it.postId]?.createdAtMs ?: 0L }
            )
        }
    }
}
