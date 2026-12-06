package com.example.data.model

/**
 * Pure-Kotlin Phase 7 Career Hub & Collaboration Domain Engine.
 * Covers all 9 Opportunity types, honest eligibility-checked recommendations,
 * strict application state transitions, publisher/club authorization checks,
 * alumni outreach anti-bulk-messaging limits, and sponsor payment policy guardrails.
 */
enum class CareerOpportunityType(val wireValue: String, val label: String) {
    INTERNSHIP("internship", "Internship"),
    JOB("job", "Job"),
    RESEARCH_INTERNSHIP("research_internship", "Research Internship"),
    RESEARCH_ASSISTANTSHIP("research_assistantship", "Research Assistantship"),
    SCHOLARSHIP("scholarship", "Scholarship"),
    FELLOWSHIP("fellowship", "Fellowship"),
    HACKATHON("hackathon", "Hackathon"),
    COMPETITION("competition", "Competition"),
    OPEN_SOURCE("open_source", "Open-Source");

    companion object {
        fun fromWire(value: String): CareerOpportunityType {
            val norm = value.trim().lowercase().replace('-', '_').replace(' ', '_')
            return entries.firstOrNull { it.wireValue == norm } ?: INTERNSHIP
        }
    }
}

enum class CareerApplicationStatus(val wireValue: String, val label: String) {
    DRAFT("draft", "Draft"),
    SUBMITTED("submitted", "Submitted"),
    UNDER_REVIEW("under_review", "Under Review"),
    SHORTLISTED("shortlisted", "Shortlisted"),
    REJECTED("rejected", "Rejected"),
    ACCEPTED("accepted", "Accepted"),
    WITHDRAWN("withdrawn", "Withdrawn");

    companion object {
        fun fromWire(value: String): CareerApplicationStatus {
            val norm = value.trim().lowercase().replace(' ', '_')
            return entries.firstOrNull { it.wireValue == norm } ?: SUBMITTED
        }
    }
}

data class OpportunityRecommendationResult(
    val opportunity: OpportunityDoc,
    val score: Int,
    val eligibilityVerified: Boolean,
    val matchedSkills: List<String>,
    val matchedInterests: List<String>,
    val reason: String,
)

data class CareerSearchFilter(
    val query: String = "",
    val opportunityType: String = "all",
    val workMode: String = "all",
    val verifiedOnly: Boolean = false,
    val eligibleOnly: Boolean = false,
)

object CareerDomainEngine {

    const val ALUMNI_OUTREACH_DAILY_CAP = 5
    const val SPONSOR_PAYMENT_POLICY_NOTICE =
        "CollTalk coordinates verified campus-sponsor introductions and proposals only. " +
            "No in-app payment processing or financial escrow is enabled."

    private val AUTHORIZED_PUBLISHER_ROLES = setOf(
        "Recruiter",
        "Placement Cell",
        "Sponsor",
        "Institution Representative",
        "Faculty or Researcher",
        "Faculty",
        "Admin",
    )

    private val AUTHORIZED_CLUB_SPONSOR_ROLES = setOf(
        "Club Representative",
        "Institution Representative",
        "Placement Cell",
        "Faculty or Researcher",
        "Faculty",
        "Admin",
    )

    fun isValidHttpsUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("https://") &&
            trimmed.length in 10..300 &&
            !trimmed.any { it.isWhitespace() } &&
            trimmed.substringAfter("https://").contains('.')
    }

    fun canPublishVerifiedOpportunity(profile: UserProfileDoc): Boolean {
        return profile.accountStatus == "active" &&
            profile.approvedVerificationStatus == "Verified" &&
            profile.approvedRole in AUTHORIZED_PUBLISHER_ROLES
    }

    fun canPublishPlacementDrive(profile: UserProfileDoc): Boolean {
        return profile.accountStatus == "active" &&
            profile.approvedVerificationStatus == "Verified" &&
            profile.verifiedInstitutionId.isNotBlank() &&
            profile.approvedRole in setOf("Placement Cell", "Institution Representative", "Faculty or Researcher", "Faculty", "Admin")
    }

    fun canSubmitClubSponsorship(
        profile: UserProfileDoc,
        userUid: String,
        clubs: List<ClubDoc>,
    ): Boolean {
        if (profile.accountStatus != "active") return false
        if (profile.approvedVerificationStatus == "Verified" && profile.approvedRole in AUTHORIZED_CLUB_SPONSOR_ROLES) {
            return true
        }
        return clubs.any { club ->
            club.approvalStatus == "approved" && (
                club.createdBy == userUid ||
                    club.studentLeadUid == userUid ||
                    club.facultyCoordinatorUid == userUid ||
                    userUid in club.leaderUids
                )
        }
    }

    fun validateOpportunityDraft(
        title: String,
        organization: String,
        applicationMethod: String,
        officialSourceUrl: String,
    ): String? {
        if (title.trim().length < 3) return "Enter a clear opportunity title (at least 3 characters)."
        if (organization.trim().length < 2) return "Enter the verified organization name."
        if (applicationMethod == "external" && !isValidHttpsUrl(officialSourceUrl)) {
            return "External opportunities must include a valid official https:// source URL."
        }
        if (officialSourceUrl.isNotBlank() && !isValidHttpsUrl(officialSourceUrl)) {
            return "Official source URL must begin with https://."
        }
        return null
    }

    /**
     * Strict application status transition matrix:
     * Draft -> Submitted -> Under Review -> Shortlisted / Rejected / Accepted / Withdrawn.
     */
    fun canTransitionApplicationStatus(
        from: CareerApplicationStatus,
        to: CareerApplicationStatus,
        isReviewer: Boolean,
        isApplicant: Boolean,
    ): Boolean {
        if (isReviewer) {
            return when (from) {
                CareerApplicationStatus.SUBMITTED -> to in setOf(
                    CareerApplicationStatus.UNDER_REVIEW,
                    CareerApplicationStatus.SHORTLISTED,
                    CareerApplicationStatus.REJECTED,
                    CareerApplicationStatus.ACCEPTED,
                )
                CareerApplicationStatus.UNDER_REVIEW -> to in setOf(
                    CareerApplicationStatus.SHORTLISTED,
                    CareerApplicationStatus.REJECTED,
                    CareerApplicationStatus.ACCEPTED,
                )
                CareerApplicationStatus.SHORTLISTED -> to in setOf(
                    CareerApplicationStatus.ACCEPTED,
                    CareerApplicationStatus.REJECTED,
                )
                else -> false
            }
        }
        if (isApplicant) {
            return when (from) {
                CareerApplicationStatus.DRAFT -> to in setOf(
                    CareerApplicationStatus.DRAFT,
                    CareerApplicationStatus.SUBMITTED,
                    CareerApplicationStatus.WITHDRAWN,
                )
                CareerApplicationStatus.SUBMITTED,
                CareerApplicationStatus.UNDER_REVIEW,
                CareerApplicationStatus.SHORTLISTED -> to == CareerApplicationStatus.WITHDRAWN
                else -> false
            }
        }
        return false
    }

    /**
     * Honest, interpretable opportunity matching.
     * NEVER claims a user matches eligibility unless explicit programme & graduation-year
     * conditions on the user's real profile support that claim.
     */
    fun evaluateOpportunityMatch(
        opportunity: OpportunityDoc,
        profile: UserProfileDoc,
        preferredWorkModes: Set<String> = emptySet(),
        preferredTypes: Set<String> = emptySet(),
    ): OpportunityRecommendationResult {
        val userSkills = profile.skills.map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
        val userInterests = profile.interests.map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
        val userProgramme = listOf(profile.programme, profile.department)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .lowercase()
        val userGradYear = profile.graduationYear.trim().toIntOrNull()

        val matchedSkills = opportunity.skills.filter { sk ->
            val norm = sk.trim().lowercase()
            norm.isNotBlank() && userSkills.any { it == norm || it.contains(norm) || norm.contains(it) }
        }
        val matchedInterests = opportunity.interests.filter { interest ->
            val norm = interest.trim().lowercase()
            norm.isNotBlank() && userInterests.any { it == norm || it.contains(norm) || norm.contains(it) }
        }

        // Strict eligibility check: ONLY true when actual conditions are explicitly satisfied
        val hasProgrammeConstraint = opportunity.eligibleProgrammes.isNotEmpty()
        val programmeMatches = if (!hasProgrammeConstraint) {
            true
        } else {
            userProgramme.isNotBlank() && opportunity.eligibleProgrammes.any { prog ->
                val p = prog.trim().lowercase()
                p.isNotBlank() && (userProgramme.contains(p) || p.contains(userProgramme))
            }
        }

        val hasYearConstraint = opportunity.minGraduationYear > 0 || opportunity.maxGraduationYear > 0
        val yearMatches = if (!hasYearConstraint) {
            true
        } else {
            userGradYear != null &&
                (opportunity.minGraduationYear == 0 || userGradYear >= opportunity.minGraduationYear) &&
                (opportunity.maxGraduationYear == 0 || userGradYear <= opportunity.maxGraduationYear)
        }

        val hasStructuredEligibility = hasProgrammeConstraint || hasYearConstraint
        val eligibilityVerified = hasStructuredEligibility && programmeMatches && yearMatches
        val failsStructuredEligibility = hasStructuredEligibility && (!programmeMatches || !yearMatches)

        var score = 0
        val reasons = mutableListOf<String>()

        if (matchedSkills.isNotEmpty()) {
            score += (matchedSkills.size * 25).coerceAtMost(75)
            reasons += "Matches your skills: ${matchedSkills.take(3).joinToString(", ")}"
        }
        if (matchedInterests.isNotEmpty()) {
            score += (matchedInterests.size * 15).coerceAtMost(30)
            reasons += "Aligned with your interests: ${matchedInterests.take(2).joinToString(", ")}"
        }
        if (eligibilityVerified) {
            score += 20
            reasons += "Matches your academic programme & batch eligibility"
        } else if (failsStructuredEligibility) {
            score -= 30
        }
        if (preferredWorkModes.isNotEmpty() && opportunity.workMode.lowercase() in preferredWorkModes) {
            score += 10
            reasons += "Matches your ${opportunity.workMode} work-mode preference"
        }
        if (preferredTypes.isNotEmpty() && opportunity.type.lowercase() in preferredTypes) {
            score += 10
        }
        if (opportunity.institutionId.isNotBlank() &&
            profile.approvedVerificationStatus == "Verified" &&
            profile.verifiedInstitutionId == opportunity.institutionId
        ) {
            score += 15
            reasons += "Published for your verified campus"
        }

        val reasonText = when {
            reasons.isNotEmpty() -> reasons.take(2).joinToString(" · ")
            failsStructuredEligibility -> "Review eligibility requirements before applying"
            opportunity.verificationStatus == "verified" -> "Verified ${CareerOpportunityType.fromWire(opportunity.type).label} listing"
            else -> "Open ${CareerOpportunityType.fromWire(opportunity.type).label} opportunity"
        }

        return OpportunityRecommendationResult(
            opportunity = opportunity,
            score = score,
            eligibilityVerified = eligibilityVerified,
            matchedSkills = matchedSkills,
            matchedInterests = matchedInterests,
            reason = reasonText,
        )
    }

    fun rankOpportunities(
        opportunities: List<OpportunityDoc>,
        profile: UserProfileDoc,
        filter: CareerSearchFilter = CareerSearchFilter(),
        preferredWorkModes: Set<String> = emptySet(),
    ): List<OpportunityRecommendationResult> {
        val q = filter.query.trim().lowercase()
        return opportunities
            .filter { it.publicationStatus == "published" && it.status != "archived" && it.status != "closed" }
            .filter { opp ->
                (filter.opportunityType == "all" || opp.type.equals(filter.opportunityType, ignoreCase = true)) &&
                    (filter.workMode == "all" || opp.workMode.equals(filter.workMode, ignoreCase = true)) &&
                    (!filter.verifiedOnly || opp.verificationStatus == "verified") &&
                    (q.isBlank() ||
                        opp.title.lowercase().contains(q) ||
                        opp.organization.lowercase().contains(q) ||
                        opp.description.lowercase().contains(q) ||
                        opp.skills.any { it.lowercase().contains(q) })
            }
            .map { evaluateOpportunityMatch(it, profile, preferredWorkModes) }
            .filter { !filter.eligibleOnly || it.eligibilityVerified }
            .sortedWith(
                compareByDescending<OpportunityRecommendationResult> { it.score }
                    .thenByDescending { it.opportunity.verificationStatus == "verified" }
                    .thenByDescending { it.opportunity.createdAt?.seconds ?: 0L },
            )
    }

    fun remainingAlumniRequestsToday(
        sentRequests: List<AlumniNetworkingRequestDoc>,
        nowMs: Long = System.currentTimeMillis(),
    ): Int {
        val cutoffSeconds = (nowMs - 24L * 60L * 60L * 1000L) / 1000L
        val recentCount = sentRequests.count { (it.createdAt?.seconds ?: 0L) >= cutoffSeconds }
        return (ALUMNI_OUTREACH_DAILY_CAP - recentCount).coerceAtLeast(0)
    }

    fun toLegacyOpportunityItem(
        doc: OpportunityDoc,
        match: OpportunityRecommendationResult? = null,
    ): OpportunityItem {
        return OpportunityItem(
            id = doc.id,
            title = doc.title,
            organization = doc.organization,
            category = CareerOpportunityType.fromWire(doc.type).label,
            location = doc.location.ifBlank { doc.workMode.replaceFirstChar { it.uppercase() } },
            mode = doc.workMode.replaceFirstChar { it.uppercase() },
            duration = doc.duration.ifBlank { "See details" },
            deadline = doc.deadline.ifBlank { "Open" },
            compensation = doc.compensation.ifBlank { "Not specified" },
            skills = doc.skills,
            relevanceReason = match?.reason ?: if (doc.verificationStatus == "verified") {
                "Verified ${CareerOpportunityType.fromWire(doc.type).label}"
            } else {
                CareerOpportunityType.fromWire(doc.type).label
            },
            eligibility = doc.eligibility.ifBlank { "Check official listing eligibility" },
            description = doc.description,
        )
    }

    fun toLegacyProjectItem(doc: ProjectDoc, memberCount: Int = 1): ProjectItem {
        return ProjectItem(
            id = doc.id,
            title = doc.title,
            subtitle = "${doc.category.ifBlank { "Project" }} · ${doc.stage.ifBlank { "Recruiting" }}",
            ownerName = doc.ownerName.ifBlank { "Project Lead" },
            institution = doc.institutionName.ifBlank { "CollTalk Collaboration" },
            category = doc.category.ifBlank { "Project" },
            stage = doc.stage.ifBlank { "Recruiting" },
            duration = doc.duration.ifBlank { "Ongoing" },
            teamSize = "$memberCount member${if (memberCount == 1) "" else "s"}",
            description = doc.description,
            problemStatement = doc.objectives.ifBlank { doc.description },
            skills = doc.skills,
            openRoles = doc.openRoles.ifEmpty { listOf("Collaborator") },
            repoUrl = doc.repoUrl,
            visual = MediaVisualType.PHOTO_ROBOTICS,
            linkedChatId = doc.linkedConversationId.takeIf { it.isNotBlank() },
        )
    }
}
