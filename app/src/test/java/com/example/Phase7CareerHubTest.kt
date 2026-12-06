package com.example

import com.example.data.model.*
import com.google.firebase.Timestamp
import org.junit.Assert.*
import org.junit.Test
import java.util.Date

class Phase7CareerHubTest {

    @Test
    fun opportunityTypes_coverAllNineCanonicalCategories() {
        val wires = CareerOpportunityType.entries.map { it.wireValue }.toSet()
        assertEquals(9, wires.size)
        assertTrue("internship" in wires)
        assertTrue("job" in wires)
        assertTrue("research_internship" in wires)
        assertTrue("research_assistantship" in wires)
        assertTrue("scholarship" in wires)
        assertTrue("fellowship" in wires)
        assertTrue("hackathon" in wires)
        assertTrue("competition" in wires)
        assertTrue("open_source" in wires)
    }

    @Test
    fun recommendationEngine_honestlyReflectsEligibilityWithoutFalseClaims() {
        val csStudent = UserProfileDoc(
            userId = "u_cs",
            programme = "B.Tech Computer Science",
            graduationYear = "2027",
            skills = listOf("Kotlin", "Android", "Jetpack Compose"),
            interests = listOf("Mobile Systems"),
            academicInterests = listOf("Distributed Systems"),
        )
        val eligibleOpp = OpportunityDoc(
            id = "opp_cs_2027",
            title = "Android Systems Internship",
            organization = "Staging Labs",
            type = "internship",
            eligibleProgrammes = listOf("B.Tech Computer Science", "M.Tech"),
            minGraduationYear = 2026,
            maxGraduationYear = 2028,
            skills = listOf("Kotlin", "Jetpack Compose"),
            interests = listOf("Mobile Systems"),
            workMode = "remote",
            verificationStatus = "verified",
            publicationStatus = "published",
        )
        val ineligibleOpp = OpportunityDoc(
            id = "opp_mech_2025",
            title = "Aerospace Fellowship",
            organization = "Aero Institute",
            type = "fellowship",
            eligibleProgrammes = listOf("B.Tech Mechanical Engineering"),
            minGraduationYear = 2024,
            maxGraduationYear = 2025,
            skills = listOf("Kotlin"),
            workMode = "onsite",
            verificationStatus = "verified",
            publicationStatus = "published",
        )

        val matchOk = CareerDomainEngine.evaluateOpportunityMatch(eligibleOpp, csStudent)
        assertTrue(matchOk.eligibilityVerified)
        assertTrue(matchOk.matchedSkills.containsAll(listOf("Kotlin", "Jetpack Compose")))
        assertTrue(matchOk.reason.contains("Kotlin", ignoreCase = true))

        val matchFail = CareerDomainEngine.evaluateOpportunityMatch(ineligibleOpp, csStudent)
        assertFalse(matchFail.eligibilityVerified)
        assertFalse(matchFail.reason.contains("eligibility", ignoreCase = true))
        assertTrue(matchFail.score < matchOk.score)

        val eligibleOnlyRanked = CareerDomainEngine.rankOpportunities(
            opportunities = listOf(ineligibleOpp, eligibleOpp),
            profile = csStudent,
            filter = CareerSearchFilter(eligibleOnly = true),
        )
        assertEquals(listOf("opp_cs_2027"), eligibleOnlyRanked.map { it.opportunity.id })
    }

    @Test
    fun applicationStateMachine_enforcesStrictActorAndTransitionRules() {
        assertTrue(
            CareerDomainEngine.canTransitionApplicationStatus(
                from = CareerApplicationStatus.DRAFT,
                to = CareerApplicationStatus.SUBMITTED,
                isReviewer = false,
                isApplicant = true,
            ),
        )
        assertTrue(
            CareerDomainEngine.canTransitionApplicationStatus(
                from = CareerApplicationStatus.SUBMITTED,
                to = CareerApplicationStatus.UNDER_REVIEW,
                isReviewer = true,
                isApplicant = false,
            ),
        )
        assertTrue(
            CareerDomainEngine.canTransitionApplicationStatus(
                from = CareerApplicationStatus.UNDER_REVIEW,
                to = CareerApplicationStatus.SHORTLISTED,
                isReviewer = true,
                isApplicant = false,
            ),
        )
        assertTrue(
            CareerDomainEngine.canTransitionApplicationStatus(
                from = CareerApplicationStatus.SHORTLISTED,
                to = CareerApplicationStatus.ACCEPTED,
                isReviewer = true,
                isApplicant = false,
            ),
        )
        assertTrue(
            CareerDomainEngine.canTransitionApplicationStatus(
                from = CareerApplicationStatus.SUBMITTED,
                to = CareerApplicationStatus.WITHDRAWN,
                isReviewer = false,
                isApplicant = true,
            ),
        )
        // Applicant MUST NOT self-shortlist or self-accept
        assertFalse(
            CareerDomainEngine.canTransitionApplicationStatus(
                from = CareerApplicationStatus.SUBMITTED,
                to = CareerApplicationStatus.SHORTLISTED,
                isReviewer = false,
                isApplicant = true,
            ),
        )
        assertFalse(
            CareerDomainEngine.canTransitionApplicationStatus(
                from = CareerApplicationStatus.SUBMITTED,
                to = CareerApplicationStatus.ACCEPTED,
                isReviewer = false,
                isApplicant = true,
            ),
        )
        // Reviewer cannot revert submitted application back to draft
        assertFalse(
            CareerDomainEngine.canTransitionApplicationStatus(
                from = CareerApplicationStatus.SUBMITTED,
                to = CareerApplicationStatus.DRAFT,
                isReviewer = true,
                isApplicant = false,
            ),
        )
    }

    @Test
    fun externalOpportunityValidation_requiresLegitimateHttpsSourceUrl() {
        assertNotNull(
            CareerDomainEngine.validateOpportunityDraft(
                title = "Summer Research Internship",
                organization = "Open Science Lab",
                applicationMethod = "external",
                officialSourceUrl = "",
            ),
        )
        assertNotNull(
            CareerDomainEngine.validateOpportunityDraft(
                title = "Summer Research Internship",
                organization = "Open Science Lab",
                applicationMethod = "external",
                officialSourceUrl = "http://insecure.example.org/apply",
            ),
        )
        assertNull(
            CareerDomainEngine.validateOpportunityDraft(
                title = "Summer Research Internship",
                organization = "Open Science Lab",
                applicationMethod = "external",
                officialSourceUrl = "https://careers.example.edu/summer-research",
            ),
        )
    }

    @Test
    fun roleGating_enforcesAuthorizedPublishersPlacementCellsAndClubLeads() {
        val unverifiedStudent = UserProfileDoc(
            approvedVerificationStatus = "Unverified",
            approvedRole = "Student",
            verifiedInstitutionId = "",
        )
        val verifiedStudent = UserProfileDoc(
            approvedVerificationStatus = "Verified",
            approvedRole = "Student",
            verifiedInstitutionId = "inst_alpha",
        )
        val verifiedFaculty = UserProfileDoc(
            approvedVerificationStatus = "Verified",
            approvedRole = "Faculty",
            verifiedInstitutionId = "inst_alpha",
        )
        val verifiedRecruiter = UserProfileDoc(
            approvedVerificationStatus = "Verified",
            approvedRole = "Recruiter",
            verifiedInstitutionId = "",
        )

        assertFalse(CareerDomainEngine.canPublishVerifiedOpportunity(unverifiedStudent))
        assertFalse(CareerDomainEngine.canPublishVerifiedOpportunity(verifiedStudent))
        assertTrue(CareerDomainEngine.canPublishVerifiedOpportunity(verifiedFaculty))
        assertTrue(CareerDomainEngine.canPublishVerifiedOpportunity(verifiedRecruiter))

        assertFalse(CareerDomainEngine.canPublishPlacementDrive(verifiedRecruiter))
        assertTrue(CareerDomainEngine.canPublishPlacementDrive(verifiedFaculty))

        val approvedClub = ClubDoc(
            id = "club_1",
            name = "Robotics Club",
            approvalStatus = "approved",
            studentLeadUid = "u_lead",
            leaderUids = listOf("u_lead"),
        )
        assertFalse(CareerDomainEngine.canSubmitClubSponsorship(verifiedStudent, "u_other", listOf(approvedClub)))
        assertTrue(CareerDomainEngine.canSubmitClubSponsorship(verifiedStudent, "u_lead", listOf(approvedClub)))
        assertTrue(CareerDomainEngine.canSubmitClubSponsorship(verifiedFaculty, "u_fac", emptyList()))
    }

    @Test
    fun alumniAntiBulkMessagingQuota_enforcesDailyCap() {
        val nowMs = 1_800_000_000_000L
        val fiveRecent = (1..5).map { idx ->
            AlumniNetworkingRequestDoc(
                id = "req_$idx",
                createdAt = Timestamp(Date(nowMs - idx * 60_000L)),
            )
        }
        assertEquals(0, CareerDomainEngine.remainingAlumniRequestsToday(fiveRecent, nowMs))

        val oldRequests = (1..10).map { idx ->
            AlumniNetworkingRequestDoc(
                id = "old_$idx",
                createdAt = Timestamp(Date(nowMs - 48L * 60L * 60L * 1000L)),
            )
        }
        assertEquals(
            CareerDomainEngine.ALUMNI_OUTREACH_DAILY_CAP,
            CareerDomainEngine.remainingAlumniRequestsToday(oldRequests, nowMs),
        )
    }

    @Test
    fun sponsorPolicyNotice_explicitlyForbidsInAppPaymentProcessing() {
        val notice = CareerDomainEngine.SPONSOR_PAYMENT_POLICY_NOTICE.lowercase()
        assertTrue(notice.contains("no in-app payment processing"))
        assertTrue(notice.contains("financial escrow"))
    }
}
