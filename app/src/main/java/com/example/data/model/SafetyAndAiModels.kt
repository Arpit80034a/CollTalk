package com.example.data.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ReportTargetType(val wireValue: String, val label: String) {
    USER("user", "User Profile"),
    MESSAGE("message", "Message"),
    POST("post", "Post"),
    COMMENT("comment", "Comment"),
    STORY("story", "Story"),
    PROJECT("project", "Project"),
    OPPORTUNITY("opportunity", "Opportunity"),
    COMMUNITY("community", "Community"),
    ;

    companion object {
        fun fromWire(value: String): ReportTargetType =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: USER
    }
}

enum class ReportPriority(val wireValue: String, val label: String, val targetSla: String) {
    CRITICAL("critical", "Critical", "Immediate (< 1 hour)"),
    HIGH("high", "High", "Urgent (< 4 hours)"),
    NORMAL("normal", "Normal", "Standard (< 24 hours)"),
    LOW("low", "Low", "Queued (< 72 hours)"),
    ;

    companion object {
        private val CRITICAL_REGEX = Regex(
            "\\b(csam|child sexual|minor exploitation|underage|suicide|self[- ]?harm|kill myself|bomb threat|mass shooting|doxx|non[- ]?consensual)\\b",
            RegexOption.IGNORE_CASE,
        )
        private val HIGH_REGEX = Regex(
            "\\b(harass|stalk|hate speech|impersonat|scam|fraud|phish|registration fee|pay to apply|pay for internship|security deposit|threaten|extort)\\b",
            RegexOption.IGNORE_CASE,
        )

        fun fromWire(value: String): ReportPriority =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: NORMAL

        fun classify(
            category: String,
            reason: String,
            details: String = "",
            targetType: ReportTargetType = ReportTargetType.USER,
        ): ReportPriority {
            val combined = "$category $reason $details ${targetType.wireValue}".lowercase(Locale.US)
            return when {
                CRITICAL_REGEX.containsMatchIn(combined) -> CRITICAL
                HIGH_REGEX.containsMatchIn(combined) -> HIGH
                combined.contains("spam") || combined.contains("off-topic") || combined.contains("duplicate") -> LOW
                else -> NORMAL
            }
        }
    }
}

data class ModerationReportDoc(
    val id: String = "",
    val reporterId: String = "",
    val targetType: String = "post",
    val targetId: String = "",
    val parentTargetId: String = "",
    val institutionId: String = "",
    val category: String = "General Safety",
    val priority: String = "normal",
    val reason: String = "",
    val details: String = "",
    val status: String = "open",
    val moderatorNote: String = "",
    val createdAtMs: Long = 0L,
)

data class AccountRestrictionDoc(
    val id: String = "",
    val userId: String = "",
    val reportId: String = "",
    val type: String = "feature_restriction",
    val reason: String = "",
    val status: String = "active",
    val createdAtMs: Long = 0L,
)

data class ModerationAppealDoc(
    val id: String = "",
    val appellantUid: String = "",
    val restrictionId: String = "",
    val actionId: String = "",
    val targetType: String = "account",
    val targetId: String = "",
    val reason: String = "",
    val status: String = "open",
    val reviewerNote: String = "",
    val createdAtMs: Long = 0L,
)

/**
 * Explicit user-controlled data sharing permissions for CollTalk AI Assistant.
 * Private messages and verification documents are NEVER sent to AI prompts.
 */
data class AiDataPermissions(
    val includeAcademicProfile: Boolean = true,
    val includeOpportunities: Boolean = true,
    val includeProjects: Boolean = true,
    val includeCommunities: Boolean = false,
    val includeOfficialNotices: Boolean = true,
) {
    // Hard-locked architectural invariants: private chats and verification documents are never sent to AI
    val includePrivateMessages: Boolean = false
    val includeVerificationDocuments: Boolean = false
}

data class AiGroundingSnapshot(
    val profile: UserProfileDoc = UserProfileDoc(),
    val opportunities: List<OpportunityItem> = emptyList(),
    val projects: List<ProjectItem> = emptyList(),
    val communities: List<CampusCommunityItem> = emptyList(),
    val officialNotices: List<OfficialNoticeItem> = emptyList(),
)

object AiContextGrounder {
    private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val PHONE_REGEX = Regex("\\+?[0-9][0-9\\s\\-()]{7,18}[0-9]")

    private fun scrubPii(text: String): String =
        PHONE_REGEX.replace(EMAIL_REGEX.replace(text, "[email-omitted]"), "[phone-omitted]").trim()

    /**
     * Constructs a strictly authorized, PII-scrubbed grounding prompt block from actual CollTalk
     * data according to the user's active opt-in [AiDataPermissions].
     */
    fun buildAuthorizedContext(
        snapshot: AiGroundingSnapshot,
        permissions: AiDataPermissions,
    ): String {
        val sections = mutableListOf<String>()

        if (permissions.includeAcademicProfile) {
            val p = snapshot.profile
            val parts = listOfNotNull(
                p.approvedRole.takeIf { it.isNotBlank() && it != "Unassigned" }?.let { "Role: $it (${p.approvedVerificationStatus})" },
                p.institution.takeIf { it.isNotBlank() }?.let { "Institution: ${scrubPii(it)}" },
                p.department.takeIf { it.isNotBlank() }?.let { "Department: ${scrubPii(it)}" },
                p.programme.takeIf { it.isNotBlank() }?.let { "Programme: ${scrubPii(it)}" },
                p.graduationYear.takeIf { it.isNotBlank() }?.let { "Graduation Year: ${p.graduationYear}" },
                p.skills.takeIf { it.isNotEmpty() }?.let { "Skills: ${it.take(12).joinToString(", ")}" },
                p.academicInterests.takeIf { it.isNotEmpty() }?.let { "Academic Interests: ${it.take(8).joinToString(", ")}" },
                p.researchInterests.takeIf { it.isNotEmpty() }?.let { "Research Interests: ${it.take(8).joinToString(", ")}" },
            )
            if (parts.isNotEmpty()) {
                sections.add("AUTHORIZED_ACADEMIC_PROFILE:\n" + parts.joinToString("\n") { "- $it" })
            } else {
                sections.add("AUTHORIZED_ACADEMIC_PROFILE: No profile details set yet.")
            }
        }

        if (permissions.includeOpportunities) {
            val liveOpps = snapshot.opportunities.take(6)
            if (liveOpps.isNotEmpty()) {
                val lines = liveOpps.joinToString("\n") { opp ->
                    "- ${scrubPii(opp.title)} at ${scrubPii(opp.organization)} (${opp.category}, ${opp.mode}, deadline: ${opp.deadline.ifBlank { "unlisted" }}, skills: ${opp.skills.take(4).joinToString("/")}, verifiedPublisher: ${opp.verifiedPublisher})"
                }
                sections.add("AUTHORIZED_LIVE_OPPORTUNITIES (${liveOpps.size} shown):\n$lines")
            } else {
                sections.add("AUTHORIZED_LIVE_OPPORTUNITIES: None currently listed. Do NOT invent fake internships or deadlines.")
            }
        }

        if (permissions.includeProjects) {
            val liveProjects = snapshot.projects.take(6)
            if (liveProjects.isNotEmpty()) {
                val lines = liveProjects.joinToString("\n") { proj ->
                    "- ${scrubPii(proj.title)} (${proj.category}, stage: ${proj.stage}, skills: ${proj.skills.take(4).joinToString("/")})"
                }
                sections.add("AUTHORIZED_ACTIVE_PROJECTS (${liveProjects.size} shown):\n$lines")
            } else {
                sections.add("AUTHORIZED_ACTIVE_PROJECTS: None currently listed.")
            }
        }

        if (permissions.includeCommunities) {
            val liveCommunities = snapshot.communities.take(6)
            if (liveCommunities.isNotEmpty()) {
                val lines = liveCommunities.joinToString("\n") { comm ->
                    "- ${scrubPii(comm.name)} (${comm.type}, ${comm.membersCount} members, verified: ${comm.verified})"
                }
                sections.add("AUTHORIZED_COMMUNITIES (${liveCommunities.size} shown):\n$lines")
            } else {
                sections.add("AUTHORIZED_COMMUNITIES: None currently listed.")
            }
        }

        if (permissions.includeOfficialNotices) {
            val liveNotices = snapshot.officialNotices.take(5)
            if (liveNotices.isNotEmpty()) {
                val lines = liveNotices.joinToString("\n") { notice ->
                    "- [${notice.category}] ${scrubPii(notice.headline)} (by ${scrubPii(notice.department)}, priority: ${notice.priority}): ${scrubPii(notice.summary.ifBlank { notice.fullBody }).take(140)}"
                }
                sections.add("AUTHORIZED_VERIFIED_NOTICES (${liveNotices.size} shown):\n$lines")
            } else {
                sections.add("AUTHORIZED_VERIFIED_NOTICES: None currently published for your campus.")
            }
        }

        return if (sections.isEmpty()) {
            "AUTHORIZED_COLLTALK_CONTEXT: User disabled all optional CollTalk context sources. Answer using general academic knowledge only without fabricating CollTalk records."
        } else {
            "AUTHORIZED_COLLTALK_CONTEXT (strictly excludes private messages & verification documents):\n" +
                sections.joinToString("\n\n")
        }
    }
}

object AiQuotaPolicy {
    const val DAILY_PROMPT_LIMIT = 25

    fun utcDayKey(nowMs: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(Date(nowMs))
    }

    fun remainingForDay(usedToday: Int): Int = (DAILY_PROMPT_LIMIT - usedToday).coerceAtLeast(0)

    fun canSend(usedToday: Int): Boolean = usedToday < DAILY_PROMPT_LIMIT
}
