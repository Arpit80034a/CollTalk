package com.example.data.model

/**
 * Pure-Kotlin, JVM-unit-testable domain engine for CollTalk Phase 5:
 * - All 10 academic portfolio item types & tab routing (Portfolio vs Achievements)
 * - Strict profile & URL validation (HTTPS-only external links, rejecting javascript:/data:/http:)
 * - Contribution-based Academic Reputation policy (zero automatic badges, zero likes/followers weight)
 * - Backend-aligned evaluator for all 10 Profile Privacy controls & Profile Sharing eligibility
 */
enum class PortfolioItemType(
    val wireKey: String,
    val displayLabel: String,
    val shortLabel: String,
    val isAchievementCategory: Boolean,
    val isProjectMetric: Boolean
) {
    ACADEMIC_PROJECT("academic_project", "Academic Project", "Project", false, true),
    RESEARCH_PROJECT("research_project", "Research Project", "Research", false, true),
    PUBLICATION("publication", "Publication", "Publication", true, false),
    GITHUB_REPOSITORY("github_repository", "GitHub Repository", "GitHub Repo", false, true),
    CERTIFICATION("certification", "Certification", "Certification", true, false),
    INTERNSHIP("internship", "Internship", "Internship", false, false),
    WORK_EXPERIENCE("work_experience", "Work Experience", "Experience", false, false),
    COMPETITION_ACHIEVEMENT("competition_achievement", "Competition Achievement", "Competition", true, false),
    VOLUNTEER_CONTRIBUTION("volunteer_contribution", "Volunteer Contribution", "Volunteer", false, false),
    TECHNICAL_SKILL("technical_skill", "Technical Skill", "Skill Showcase", false, false);

    companion object {
        fun fromWireKey(key: String?): PortfolioItemType =
            entries.firstOrNull { it.wireKey.equals(key?.trim(), ignoreCase = true) }
                ?: ACADEMIC_PROJECT
    }
}

enum class ReputationEventType(
    val wireKey: String,
    val label: String,
    val points: Int
) {
    HELPFUL_ACADEMIC_ANSWER("helpful_academic_answer", "Helpful Academic Answer", 15),
    ACCEPTED_PROJECT_CONTRIBUTION("accepted_project_contribution", "Accepted Project Contribution", 25),
    VERIFIED_ACHIEVEMENT("verified_achievement", "Verified Achievement", 30),
    COMPLETED_MENTORSHIP("completed_mentorship", "Completed Mentorship", 20),
    APPROVED_ACADEMIC_RESOURCE("approved_academic_resource", "Approved Academic Resource", 20),
    COMMUNITY_SERVICE("community_service", "Community Service", 15);

    companion object {
        fun fromWireKey(key: String?): ReputationEventType? =
            entries.firstOrNull { it.wireKey.equals(key?.trim(), ignoreCase = true) }
    }
}

object ProfileValidation {
    private val usernameRegex = Regex("^[a-z0-9._]{3,40}$")
    private val httpsUrlRegex = Regex("^https://[^\\s<>\"']{4,280}$", RegexOption.IGNORE_CASE)
    private val gradYearRegex = Regex("^(19|20)\\d{2}$")

    fun validateDisplayName(raw: String): String? {
        val clean = raw.trim()
        return when {
            clean.length < 2 -> "Display name must be at least 2 characters."
            clean.length > 100 -> "Display name must be 100 characters or fewer."
            else -> null
        }
    }

    fun validateUsername(raw: String): String? {
        val clean = raw.trim().removePrefix("@").lowercase()
        return when {
            clean.length < 3 -> "Username must be at least 3 characters."
            clean.length > 40 -> "Username must be 40 characters or fewer."
            !usernameRegex.matches(clean) -> "Use only lowercase letters, numbers, dots, or underscores."
            else -> null
        }
    }

    fun validatePronouns(raw: String): String? {
        val clean = raw.trim()
        return if (clean.length > 32) "Pronouns must be 32 characters or fewer." else null
    }

    fun validateBio(raw: String): String? {
        return if (raw.trim().length > 300) "Biography must be 300 characters or fewer." else null
    }

    fun validateGraduationYear(raw: String): String? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        return if (gradYearRegex.matches(clean)) null else "Enter a valid 4-digit year (e.g. 2027)."
    }

    fun isSafeHttpsUrl(raw: String): Boolean {
        val clean = raw.trim()
        if (!httpsUrlRegex.matches(clean)) return false
        val lower = clean.lowercase()
        if (lower.contains("javascript:") || lower.contains("data:") || lower.contains("vbscript:")) {
            return false
        }
        return true
    }

    fun validatePortfolioLink(label: String, url: String): String? {
        if (label.trim().isEmpty() || label.trim().length > 40) {
            return "Link label must be 1–40 characters."
        }
        if (!isSafeHttpsUrl(url)) {
            return "Portfolio links must be valid https:// URLs."
        }
        return null
    }

    fun validatePortfolioItem(
        title: String,
        description: String,
        externalLinks: List<String>
    ): String? {
        val t = title.trim()
        if (t.length < 2 || t.length > 140) {
            return "Title must be between 2 and 140 characters."
        }
        if (description.trim().length > 2000) {
            return "Description must be 2000 characters or fewer."
        }
        if (externalLinks.size > 5) {
            return "You can attach up to 5 external links."
        }
        externalLinks.forEach { link ->
            if (!isSafeHttpsUrl(link)) {
                return "All external links must start with https://"
            }
        }
        return null
    }
}

object ReputationPolicy {
    const val DAILY_POINT_CAP = 150

    /**
     * Computes transparent, contribution-based reputation strictly from non-revoked
     * eligible academic contribution events. Never grants automatic starter badges and
     * never counts likes or followers.
     */
    fun computeSummary(userId: String, events: List<ReputationEventDoc>): ReputationSummaryDoc {
        val counts = mutableMapOf<String, Int>()
        ReputationEventType.entries.forEach { counts[it.wireKey] = 0 }

        var totalPoints = 0
        var contributionCount = 0

        events.forEach { evt ->
            if (evt.status == "revoked") return@forEach
            val type = ReputationEventType.fromWireKey(evt.eventType) ?: return@forEach
            val pts = if (evt.points > 0) evt.points else type.points
            totalPoints += pts
            contributionCount += 1
            counts[type.wireKey] = (counts[type.wireKey] ?: 0) + 1
        }

        val badges = buildList {
            if ((counts[ReputationEventType.VERIFIED_ACHIEVEMENT.wireKey] ?: 0) >= 1) add("Verified Achiever")
            if ((counts[ReputationEventType.ACCEPTED_PROJECT_CONTRIBUTION.wireKey] ?: 0) >= 2) add("Project Contributor")
            if ((counts[ReputationEventType.COMPLETED_MENTORSHIP.wireKey] ?: 0) >= 1) add("Academic Mentor")
            if ((counts[ReputationEventType.HELPFUL_ACADEMIC_ANSWER.wireKey] ?: 0) >= 3) add("Helpful Scholar")
            if ((counts[ReputationEventType.APPROVED_ACADEMIC_RESOURCE.wireKey] ?: 0) >= 2) add("Resource Author")
            if ((counts[ReputationEventType.COMMUNITY_SERVICE.wireKey] ?: 0) >= 2) add("Community Steward")
        }

        return ReputationSummaryDoc(
            id = userId,
            userId = userId,
            totalPoints = totalPoints,
            contributionCount = contributionCount,
            categoryTotals = counts,
            badges = badges
        )
    }

    fun isEligibleContributionType(wireKey: String): Boolean =
        ReputationEventType.fromWireKey(wireKey) != null
}

object ProfilePrivacyEvaluator {
    val PROFILE_VISIBILITY_OPTIONS = listOf("public", "institution", "connections", "private")
    val FOLLOW_POLICY_OPTIONS = listOf("everyone", "approval_required")
    val MESSAGE_POLICY_OPTIONS = listOf("everyone", "institution", "connections", "none")
    val CONNECTIONS_VISIBILITY_OPTIONS = listOf("everyone", "connections", "only_me")
    val PORTFOLIO_VISIBILITY_OPTIONS = listOf("everyone", "institution", "connections", "only_me")
    val LAST_SEEN_OPTIONS = listOf("everyone", "connections", "nobody")

    fun canViewProfile(
        profileVisibility: String,
        isSelf: Boolean,
        isConnected: Boolean,
        sameVerifiedInstitution: Boolean
    ): Boolean {
        if (isSelf) return true
        return when (profileVisibility) {
            "public" -> true
            "institution" -> sameVerifiedInstitution
            "connections" -> isConnected
            else -> false
        }
    }

    fun canViewScopedSection(
        policy: String,
        isSelf: Boolean,
        isConnected: Boolean,
        sameVerifiedInstitution: Boolean
    ): Boolean {
        if (isSelf) return true
        return when (policy) {
            "public", "everyone" -> true
            "institution" -> sameVerifiedInstitution
            "connections" -> isConnected
            else -> false
        }
    }

    fun canDirectMessage(
        policy: String,
        isConnected: Boolean,
        sameVerifiedInstitution: Boolean
    ): Boolean = when (policy) {
        "everyone" -> true
        "institution" -> sameVerifiedInstitution
        "connections" -> isConnected
        else -> false
    }

    fun requiresFollowApproval(followRequestPolicy: String): Boolean =
        followRequestPolicy == "approval_required"

    fun canSharePublicProfileLink(profileVisibility: String, discoverable: Boolean): Boolean =
        profileVisibility != "private" && discoverable

    fun canShowPresence(
        onlineStatusVisible: Boolean,
        lastSeenVisibility: String,
        isConnected: Boolean
    ): Boolean {
        if (!onlineStatusVisible && lastSeenVisibility == "nobody") return false
        return when (lastSeenVisibility) {
            "everyone" -> true
            "connections" -> isConnected
            else -> false
        }
    }

    fun labelForPolicy(value: String): String = when (value) {
        "public" -> "Public"
        "everyone" -> "Everyone"
        "institution" -> "Verified Campus Only"
        "connections" -> "Connections Only"
        "only_me" -> "Only Me"
        "private" -> "Private"
        "approval_required" -> "Require Approval"
        "none" -> "No One"
        "nobody" -> "Nobody"
        else -> value.replaceFirstChar { it.uppercase() }
    }
}
