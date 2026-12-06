package com.example.data.model

import com.example.data.FeatureFlags

/**
 * Authoritative verification state shown on Campus Home and Institution screens.
 * Strictly differentiates self-selected institution preference from approved membership.
 */
enum class CampusVerificationState(val badgeLabel: String, val helperText: String) {
    VERIFIED_MEMBER(
        badgeLabel = "Verified Member",
        helperText = "Verified institutional membership active. Institution-only notices, communities, and resources are unlocked.",
    ),
    PENDING_VERIFICATION(
        badgeLabel = "Verification Pending",
        helperText = "Your verification request is under authorized review. Restricted campus modules unlock after approval.",
    ),
    SELF_SELECTED_UNVERIFIED(
        badgeLabel = "Self-Selected · Unverified",
        helperText = "Selecting an institution does not prove membership. Verify with institutional email or document review.",
    ),
    NO_INSTITUTION_SELECTED(
        badgeLabel = "No Institution Selected",
        helperText = "Search and select your institution, or submit an addition request if it is not yet listed.",
    ),
}

data class InstitutionHierarchySelection(
    val country: String = "",
    val institutionId: String = "",
    val institutionName: String = "",
    val campus: String = "",
    val faculty: String = "",
    val department: String = "",
    val programme: String = "",
    val academicBatch: String = "",
) {
    fun breadcrumb(): String = listOf(
        country,
        institutionName,
        campus,
        faculty,
        department,
        programme,
        academicBatch,
    ).filter { it.isNotBlank() }.joinToString(" › ")
}

enum class AcademicResourceCategory(val key: String, val label: String) {
    ALL("all", "All"),
    NOTES("notes", "Notes"),
    LECTURE_SLIDES("lecture_slides", "Lecture Slides"),
    STUDY_MATERIAL("study_material", "Study Material"),
    PAST_EXAM_PAPER("past_exam_paper", "Past Exam Papers"),
    PRACTICAL_MANUAL("practical_manual", "Practical Manuals"),
    RESEARCH_RESOURCE("research_resource", "Research Resources");

    companion object {
        fun fromKey(key: String): AcademicResourceCategory =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: NOTES
    }
}

data class AnonymousValidationResult(
    val isValid: Boolean,
    val errorMessage: String = "",
)

data class SchoolBridgePolicyState(
    val isInteractiveAllowed: Boolean,
    val title: String,
    val statusLabel: String,
    val policySummary: String,
    val requiredSafeguards: List<String>,
)

/**
 * Pure-Kotlin business rules engine for Phase 6 Verified Campus & Institutional Ecosystem.
 * Fully unit-testable on the JVM without requiring Android framework mocks.
 */
object CampusDomainEngine {

    private val OFFICIAL_PUBLISHER_ROLES = setOf(
        "Institution Representative",
        "Placement Cell",
        "Faculty or Researcher",
    )

    private val EMAIL_AUTO_VERIFY_ROLES = setOf(
        "College Student",
        "Faculty or Researcher",
        "Alumni",
    )

    private val EMAIL_REGEX = Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}")
    private val PHONE_REGEX = Regex("(?:\\+?\\d[\\d\\s\\-()]{8,}\\d)")
    private val HARASSMENT_REGEX = Regex("\\b(kill yourself|doxx|doxxing|blackmail|extort|stalking)\\b", RegexOption.IGNORE_CASE)

    fun resolveVerificationState(
        approvedVerificationStatus: String,
        verifiedInstitutionId: String,
        selectedInstitutionName: String,
        hasPendingRequest: Boolean,
    ): CampusVerificationState {
        if (approvedVerificationStatus.equals("Verified", ignoreCase = true) && verifiedInstitutionId.isNotBlank()) {
            return CampusVerificationState.VERIFIED_MEMBER
        }
        if (hasPendingRequest || approvedVerificationStatus.equals("Pending", ignoreCase = true)) {
            return CampusVerificationState.PENDING_VERIFICATION
        }
        if (selectedInstitutionName.isNotBlank()) {
            return CampusVerificationState.SELF_SELECTED_UNVERIFIED
        }
        return CampusVerificationState.NO_INSTITUTION_SELECTED
    }

    fun matchesInstitutionDomain(email: String, verifiedDomains: List<String>): Boolean {
        val clean = email.trim().lowercase()
        val atIdx = clean.lastIndexOf('@')
        if (atIdx < 1) return false
        val domain = clean.substring(atIdx + 1)
        if (domain.isBlank()) return false
        return verifiedDomains.any { raw ->
            val norm = raw.trim().lowercase().removePrefix("@")
            norm.length >= 3 && (domain == norm || domain.endsWith(".$norm"))
        }
    }

    fun canUseInstantEmailVerification(requestedRole: String): Boolean =
        EMAIL_AUTO_VERIFY_ROLES.contains(requestedRole.trim())

    fun canAccessInstitutionScopedContent(
        approvedVerificationStatus: String,
        verifiedInstitutionId: String,
        targetInstitutionId: String,
    ): Boolean =
        approvedVerificationStatus.equals("Verified", ignoreCase = true) &&
            verifiedInstitutionId.isNotBlank() &&
            targetInstitutionId.isNotBlank() &&
            verifiedInstitutionId == targetInstitutionId

    fun canPublishOfficial(
        approvedVerificationStatus: String,
        verifiedInstitutionId: String,
        targetInstitutionId: String,
        approvedRole: String,
    ): Boolean =
        canAccessInstitutionScopedContent(approvedVerificationStatus, verifiedInstitutionId, targetInstitutionId) &&
            OFFICIAL_PUBLISHER_ROLES.contains(approvedRole.trim())

    fun canAccessInstitutionAdmin(
        approvedVerificationStatus: String,
        verifiedInstitutionId: String,
        targetInstitutionId: String,
        approvedRole: String,
    ): Boolean =
        canAccessInstitutionScopedContent(approvedVerificationStatus, verifiedInstitutionId, targetInstitutionId) &&
            approvedRole.trim() == "Institution Representative"

    fun canManageClub(
        uid: String,
        approvedVerificationStatus: String,
        verifiedInstitutionId: String,
        clubInstitutionId: String,
        approvedRole: String,
        leaderUids: List<String>,
    ): Boolean {
        if (uid.isBlank()) return false
        if (canPublishOfficial(approvedVerificationStatus, verifiedInstitutionId, clubInstitutionId, approvedRole)) {
            return true
        }
        return leaderUids.contains(uid)
    }

    fun validateAnonymousSubmission(title: String, body: String): AnonymousValidationResult {
        val combined = listOf(title.trim(), body.trim()).filter { it.isNotBlank() }.joinToString(" ")
        if (body.trim().length < 8) {
            return AnonymousValidationResult(false, "Please describe your question in at least 8 characters.")
        }
        if (combined.length > 1140) {
            return AnonymousValidationResult(false, "Please keep your post under 1000 characters.")
        }
        if (EMAIL_REGEX.containsMatchIn(combined)) {
            return AnonymousValidationResult(
                false,
                "Remove email addresses to protect your anonymity and others' privacy.",
            )
        }
        if (PHONE_REGEX.containsMatchIn(combined)) {
            return AnonymousValidationResult(
                false,
                "Remove phone numbers or numeric identifiers before posting anonymously.",
            )
        }
        if (HARASSMENT_REGEX.containsMatchIn(combined)) {
            return AnonymousValidationResult(
                false,
                "This post violates CollTalk's anti-harassment and student safety policy.",
            )
        }
        return AnonymousValidationResult(true)
    }

    fun filterOfficialAnnouncements(
        announcements: List<OfficialAnnouncementDoc>,
        nowMs: Long = System.currentTimeMillis(),
        categoryFilter: String = "All",
    ): List<OfficialAnnouncementDoc> {
        val priorityRank = mapOf("urgent" to 0, "high" to 1, "normal" to 2)
        return announcements
            .filter { doc ->
                val exp = doc.expiresAt?.toDate()?.time
                exp == null || exp > nowMs
            }
            .filter { doc ->
                categoryFilter.equals("All", ignoreCase = true) ||
                    doc.category.equals(categoryFilter, ignoreCase = true)
            }
            .sortedWith(
                compareByDescending<OfficialAnnouncementDoc> { it.pinned }
                    .thenBy { priorityRank[it.priority.lowercase()] ?: 2 }
                    .thenByDescending { it.createdAt?.toDate()?.time ?: 0L },
            )
    }

    fun filterAcademicResources(
        resources: List<AcademicResourceDoc>,
        category: AcademicResourceCategory = AcademicResourceCategory.ALL,
        departmentFilter: String = "",
        subjectQuery: String = "",
        programmeFilter: String = "",
    ): List<AcademicResourceDoc> {
        val deptClean = departmentFilter.trim().lowercase()
        val subjectClean = subjectQuery.trim().lowercase()
        val progClean = programmeFilter.trim().lowercase()
        return resources.filter { res ->
            val matchesCat = category == AcademicResourceCategory.ALL ||
                res.resourceType.equals(category.key, ignoreCase = true)
            val matchesDept = deptClean.isBlank() || res.department.lowercase().contains(deptClean)
            val matchesProg = progClean.isBlank() || res.programme.lowercase().contains(progClean)
            val matchesQuery = subjectClean.isBlank() ||
                res.title.lowercase().contains(subjectClean) ||
                res.subject.lowercase().contains(subjectClean) ||
                res.department.lowercase().contains(subjectClean) ||
                res.programme.lowercase().contains(subjectClean)
            matchesCat && matchesDept && matchesProg && matchesQuery
        }.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
    }

    fun schoolBridgePolicyState(): SchoolBridgePolicyState = SchoolBridgePolicyState(
        isInteractiveAllowed = FeatureFlags.schoolBridgeEnabled && false, // Locked under 18+ release policy
        title = "School Bridge",
        statusLabel = "Locked · 18+ Policy Active",
        policySummary = "School Bridge is preserved in CollTalk's architecture for future verified university outreach, " +
            "but all interactions involving minors remain strictly inactive in CollTalk 1.0 under our 18+ age-eligibility policy.",
        requiredSafeguards = listOf(
            "Verified age assurance and date-of-birth compliance controls",
            "Parental or guardian consent workflows for users under 18",
            "Dedicated minor-safety moderation, restricted direct messaging, and counselor oversight",
            "Audited institutional approval before enabling high-school mentorship channels",
        ),
    )
}
