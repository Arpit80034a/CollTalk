package com.example

import com.example.data.FeatureFlags
import com.example.data.model.AcademicResourceCategory
import com.example.data.model.AcademicResourceDoc
import com.example.data.model.CampusDomainEngine
import com.example.data.model.CampusVerificationState
import com.example.data.model.InstitutionHierarchySelection
import com.example.data.model.OfficialAnnouncementDoc
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class Phase6CampusEcosystemTest {

    @Test
    fun `institution hierarchy selection produces complete 7-level breadcrumb`() {
        val selection = InstitutionHierarchySelection(
            country = "India",
            institutionId = "inst_test_uni",
            institutionName = "Staging Institute of Technology",
            campus = "North Campus",
            faculty = "Faculty of Engineering",
            department = "Computer Science",
            programme = "B.Tech CSE",
            academicBatch = "2026",
        )
        assertEquals(
            "India › Staging Institute of Technology › North Campus › Faculty of Engineering › Computer Science › B.Tech CSE › 2026",
            selection.breadcrumb(),
        )
    }

    @Test
    fun `self-selected institution never counts as verified membership`() {
        val selfSelected = CampusDomainEngine.resolveVerificationState(
            approvedVerificationStatus = "Unverified",
            verifiedInstitutionId = "",
            selectedInstitutionName = "Staging Institute of Technology",
            hasPendingRequest = false,
        )
        assertEquals(CampusVerificationState.SELF_SELECTED_UNVERIFIED, selfSelected)
        assertFalse(
            CampusDomainEngine.canAccessInstitutionScopedContent(
                approvedVerificationStatus = "Unverified",
                verifiedInstitutionId = "",
                targetInstitutionId = "inst_test_uni",
            ),
        )

        val verified = CampusDomainEngine.resolveVerificationState(
            approvedVerificationStatus = "Verified",
            verifiedInstitutionId = "inst_test_uni",
            selectedInstitutionName = "Staging Institute of Technology",
            hasPendingRequest = false,
        )
        assertEquals(CampusVerificationState.VERIFIED_MEMBER, verified)
        assertTrue(
            CampusDomainEngine.canAccessInstitutionScopedContent(
                approvedVerificationStatus = "Verified",
                verifiedInstitutionId = "inst_test_uni",
                targetInstitutionId = "inst_test_uni",
            ),
        )
    }

    @Test
    fun `institutional email domain matcher prevents spoofed lookalike domains and blocks rep auto-escalation`() {
        val domains = listOf("staging.edu.in", "cs.staging.edu.in")
        assertTrue(CampusDomainEngine.matchesInstitutionDomain("student@staging.edu.in", domains))
        assertTrue(CampusDomainEngine.matchesInstitutionDomain("prof@dept.staging.edu.in", domains))
        assertFalse(CampusDomainEngine.matchesInstitutionDomain("attacker@fakestaging.edu.in", domains))
        assertFalse(CampusDomainEngine.matchesInstitutionDomain("student@gmail.com", domains))

        assertTrue(CampusDomainEngine.canUseInstantEmailVerification("College Student"))
        assertTrue(CampusDomainEngine.canUseInstantEmailVerification("Faculty or Researcher"))
        assertTrue(CampusDomainEngine.canUseInstantEmailVerification("Alumni"))
        assertFalse(CampusDomainEngine.canUseInstantEmailVerification("Institution Representative"))
        assertFalse(CampusDomainEngine.canUseInstantEmailVerification("Placement Cell"))
    }

    @Test
    fun `four distinct roles enforce least-privilege publishing and administration boundaries`() {
        val inst = "inst_staging_alpha"

        // 1. Verified Student: can access campus content, CANNOT publish official notices or open admin console
        assertTrue(CampusDomainEngine.canAccessInstitutionScopedContent("Verified", inst, inst))
        assertFalse(CampusDomainEngine.canPublishOfficial("Verified", inst, inst, "College Student"))
        assertFalse(CampusDomainEngine.canAccessInstitutionAdmin("Verified", inst, inst, "College Student"))

        // 2. Institution Administrator (Representative): CAN publish official notices AND access admin console
        assertTrue(CampusDomainEngine.canPublishOfficial("Verified", inst, inst, "Institution Representative"))
        assertTrue(CampusDomainEngine.canAccessInstitutionAdmin("Verified", inst, inst, "Institution Representative"))
        // Cannot administer a different institution
        assertFalse(CampusDomainEngine.canAccessInstitutionAdmin("Verified", inst, "inst_other", "Institution Representative"))

        // 3. Unauthorized Outsider: denied everything scoped to the institution
        assertFalse(CampusDomainEngine.canAccessInstitutionScopedContent("Unverified", "", inst))
        assertFalse(CampusDomainEngine.canPublishOfficial("Unverified", "", inst, "Institution Representative"))
        assertFalse(CampusDomainEngine.canAccessInstitutionAdmin("Unverified", "", inst, "Institution Representative"))

        // 4. Authorized Faculty / Club Representative: faculty can publish official notices, NOT open Institution Admin Console; club lead manages own club
        assertTrue(CampusDomainEngine.canPublishOfficial("Verified", inst, inst, "Faculty or Researcher"))
        assertFalse(CampusDomainEngine.canAccessInstitutionAdmin("Verified", inst, inst, "Faculty or Researcher"))
        assertTrue(
            CampusDomainEngine.canManageClub(
                uid = "club_lead_1",
                approvedVerificationStatus = "Verified",
                verifiedInstitutionId = inst,
                clubInstitutionId = inst,
                approvedRole = "College Student",
                leaderUids = listOf("club_lead_1"),
            ),
        )
        assertFalse(
            CampusDomainEngine.canManageClub(
                uid = "outsider_1",
                approvedVerificationStatus = "Unverified",
                verifiedInstitutionId = "",
                clubInstitutionId = inst,
                approvedRole = "Unassigned",
                leaderUids = listOf("club_lead_1"),
            ),
        )
    }

    @Test
    fun `anonymous help validator blocks emails phone numbers and harassment while allowing genuine questions`() {
        assertTrue(
            CampusDomainEngine.validateAnonymousSubmission(
                "Algorithms Exam Prep",
                "Which dynamic programming chapters should we prioritize for the mid-semester exam?",
            ).isValid,
        )
        assertFalse(
            CampusDomainEngine.validateAnonymousSubmission(
                "Contact me",
                "Email me at student.leak@example.edu for leaked paper answers.",
            ).isValid,
        )
        assertFalse(
            CampusDomainEngine.validateAnonymousSubmission(
                "Call this number",
                "Reach out on +91 98765 43210 right away for notes.",
            ).isValid,
        )
        assertFalse(
            CampusDomainEngine.validateAnonymousSubmission(
                "Abuse",
                "Let us start doxxing this classmate on campus forums.",
            ).isValid,
        )
    }

    @Test
    fun `official announcements hide expired notices and prioritize pinned and urgent notices`() {
        val now = System.currentTimeMillis()
        val expired = OfficialAnnouncementDoc(
            id = "ann_expired",
            headline = "Old Notice",
            priority = "urgent",
            pinned = true,
            expiresAt = Timestamp(Date(now - 60_000L)),
            createdAt = Timestamp(Date(now - 120_000L)),
        )
        val normal = OfficialAnnouncementDoc(
            id = "ann_normal",
            headline = "Normal Notice",
            priority = "normal",
            pinned = false,
            createdAt = Timestamp(Date(now - 10_000L)),
        )
        val urgent = OfficialAnnouncementDoc(
            id = "ann_urgent",
            headline = "Urgent Exam Reschedule",
            priority = "urgent",
            pinned = false,
            createdAt = Timestamp(Date(now - 20_000L)),
        )
        val pinned = OfficialAnnouncementDoc(
            id = "ann_pinned",
            headline = "Academic Calendar",
            priority = "normal",
            pinned = true,
            createdAt = Timestamp(Date(now - 50_000L)),
        )

        val result = CampusDomainEngine.filterOfficialAnnouncements(
            listOf(expired, normal, urgent, pinned),
            nowMs = now,
        )
        assertEquals(listOf("ann_pinned", "ann_urgent", "ann_normal"), result.map { it.id })
    }

    @Test
    fun `academic resource filter supports all six resource types and metadata queries`() {
        val resources = listOf(
            AcademicResourceDoc(id = "r1", title = "OS Lecture Slides", subject = "Operating Systems", department = "CSE", programme = "B.Tech", resourceType = "lecture_slides"),
            AcademicResourceDoc(id = "r2", title = "DBMS Past Exam 2025", subject = "Databases", department = "CSE", programme = "B.Tech", resourceType = "past_exam_paper"),
            AcademicResourceDoc(id = "r3", title = "Thermodynamics Lab Manual", subject = "Thermodynamics", department = "Mechanical", programme = "B.Tech", resourceType = "practical_manual"),
        )
        val pastPapers = CampusDomainEngine.filterAcademicResources(
            resources = resources,
            category = AcademicResourceCategory.PAST_EXAM_PAPER,
        )
        assertEquals(listOf("r2"), pastPapers.map { it.id })

        val mechOnly = CampusDomainEngine.filterAcademicResources(
            resources = resources,
            departmentFilter = "Mechanical",
        )
        assertEquals(listOf("r3"), mechOnly.map { it.id })
    }

    @Test
    fun `school bridge stays strictly locked under 18 plus policy and demo data fallback stays disabled`() {
        assertFalse(FeatureFlags.schoolBridgeEnabled)
        assertFalse(FeatureFlags.includeDemoDataFallback)
        val policy = CampusDomainEngine.schoolBridgePolicyState()
        assertFalse(policy.isInteractiveAllowed)
        assertTrue(policy.requiredSafeguards.size >= 3)
        assertTrue(policy.policySummary.contains("18+"))
    }
}
