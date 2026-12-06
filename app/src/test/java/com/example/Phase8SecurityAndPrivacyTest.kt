package com.example

import com.example.data.FeatureFlags
import com.example.data.firebase.OperationType
import com.example.data.firebase.ReliabilityMonitor
import com.example.data.firebase.appCheckBuildMode
import com.example.data.firebase.formatPrivacySafeFirestoreError
import com.example.data.model.AiContextGrounder
import com.example.data.model.AiDataPermissions
import com.example.data.model.AiGroundingSnapshot
import com.example.data.model.AiQuotaPolicy
import com.example.data.model.CampusCommunityItem
import com.example.data.model.OfficialNoticeItem
import com.example.data.model.OpportunityItem
import com.example.data.model.ProjectItem
import com.example.data.model.ReportPriority
import com.example.data.model.ReportTargetType
import com.example.data.model.UserProfileDoc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class Phase8SecurityAndPrivacyTest {

    @Before
    fun setUp() {
        ReliabilityMonitor.resetForTest()
    }

    @Test
    fun moderationTargetTypesCoverAllEightRequiredUgcEntities() {
        val wireValues = ReportTargetType.entries.map { it.wireValue }.toSet()
        assertEquals(
            setOf("user", "message", "post", "comment", "story", "project", "opportunity", "community"),
            wireValues
        )
    }

    @Test
    fun reportPriorityClassifiesUrgentAndScamReportsDeterministically() {
        assertEquals(
            ReportPriority.CRITICAL,
            ReportPriority.classify("Child Safety", "Suspected underage exploitation link", targetType = ReportTargetType.MESSAGE)
        )
        assertEquals(
            ReportPriority.HIGH,
            ReportPriority.classify("Scam", "Internship demands upfront registration fee", targetType = ReportTargetType.OPPORTUNITY)
        )
        assertEquals(
            ReportPriority.LOW,
            ReportPriority.classify("Spam", "Duplicate off-topic post", targetType = ReportTargetType.POST)
        )
        assertEquals(
            ReportPriority.NORMAL,
            ReportPriority.classify("General", "Inappropriate classroom behavior", targetType = ReportTargetType.COMMENT)
        )
    }

    @Test
    fun aiContextGrounderRespectsOptInPermissionsScrubsPiiAndNeverFabricates() {
        val snapshot = AiGroundingSnapshot(
            profile = UserProfileDoc(
                fullName = "Aarav Sharma",
                institution = "Delhi Technological University",
                department = "Computer Science",
                programme = "B.Tech",
                approvedRole = "Student",
                approvedVerificationStatus = "Verified",
                skills = listOf("Kotlin", "PyTorch"),
                bio = "Reach me at aarav.private@dtu.ac.in or +91 9876543210"
            ),
            opportunities = listOf(
                OpportunityItem(
                    id = "opp_1",
                    title = "ML Research Intern",
                    organization = "IISc Lab",
                    category = "Research Internship",
                    mode = "Hybrid",
                    location = "Bengaluru",
                    duration = "8 weeks",
                    compensation = "Stipend",
                    deadline = "2026-12-30",
                    eligibility = "B.Tech CS",
                    skills = listOf("PyTorch", "Python"),
                    relevanceReason = "Matches PyTorch",
                    description = "Applied ML lab internship",
                    verifiedPublisher = true
                )
            ),
            projects = listOf(
                ProjectItem(
                    id = "proj_1",
                    title = "Campus Energy Tracker",
                    subtitle = "Smart IoT dashboard",
                    ownerName = "Aarav",
                    institution = "DTU",
                    category = "Sustainability",
                    stage = "MVP",
                    duration = "1 semester",
                    teamSize = "4",
                    description = "Energy telemetry",
                    problemStatement = "Reduce waste",
                    skills = listOf("Kotlin", "Firebase"),
                    openRoles = listOf("Android Dev"),
                    repoUrl = "https://github.com/example/energy",
                    visual = com.example.data.model.MediaVisualType.PHOTO_ROBOTICS
                )
            ),
            communities = listOf(
                CampusCommunityItem(
                    id = "comm_1",
                    name = "AI Systems Society",
                    type = "Research",
                    description = "AI reading group",
                    membersCount = 42,
                    verified = true,
                    channelsCount = 3,
                    rules = listOf("Be respectful"),
                    linkedChatId = "conv_1"
                )
            ),
            officialNotices = listOf(
                OfficialNoticeItem(
                    id = "not_1",
                    publisher = "Registrar",
                    department = "Controller of Exams",
                    category = "Exams",
                    headline = "End-Sem Exam Timetable Released",
                    summary = "Contact exams@dtu.ac.in for clashes.",
                    fullBody = "Contact exams@dtu.ac.in for clashes.",
                    timeAgo = "2h ago",
                    audience = "All Students",
                    priority = "Important"
                )
            )
        )

        val defaultPerms = AiDataPermissions()
        assertFalse(defaultPerms.includePrivateMessages)
        assertFalse(defaultPerms.includeVerificationDocuments)

        val grounded = AiContextGrounder.buildAuthorizedContext(snapshot, defaultPerms)
        assertTrue(grounded.contains("ML Research Intern"))
        assertTrue(grounded.contains("Campus Energy Tracker"))
        assertTrue(grounded.contains("End-Sem Exam Timetable Released"))
        // Communities disabled by default
        assertFalse(grounded.contains("AI Systems Society"))
        // PII scrubbed
        assertFalse(grounded.contains("exams@dtu.ac.in"))
        assertTrue(grounded.contains("[email-omitted]"))

        // Empty opportunities explicitly forbids fabrication
        val emptyContext = AiContextGrounder.buildAuthorizedContext(
            AiGroundingSnapshot(),
            AiDataPermissions(includeAcademicProfile = false, includeOpportunities = true, includeProjects = false, includeCommunities = false, includeOfficialNotices = false)
        )
        assertTrue(emptyContext.contains("Do NOT invent fake internships"))
    }

    @Test
    fun aiQuotaPolicyEnforcesDailyLimit() {
        assertEquals(25, AiQuotaPolicy.DAILY_PROMPT_LIMIT)
        assertTrue(AiQuotaPolicy.canSend(0))
        assertTrue(AiQuotaPolicy.canSend(24))
        assertFalse(AiQuotaPolicy.canSend(25))
        assertEquals(5, AiQuotaPolicy.remainingForDay(20))
        assertEquals(0, AiQuotaPolicy.remainingForDay(30))
    }

    @Test
    fun firestoreErrorFormatterAndReliabilityMonitorRedactPiiAndTrackCounts() {
        val formatted = formatPrivacySafeFirestoreError(
            errorCode = "PERMISSION_DENIED",
            rawMessage = "Denied for alice@college.edu phone +1 415-555-0199",
            operationType = OperationType.CREATE,
            path = "conversations/dm_alice_bob/messages/msg_123",
            isAuthenticated = true,
            providerIds = listOf("google.com")
        )
        assertFalse(formatted.contains("alice@college.edu"))
        assertFalse(formatted.contains("415-555-0199"))
        assertFalse(formatted.contains("dm_alice_bob"))
        assertTrue(formatted.contains("[redacted-email]"))
        assertTrue(formatted.contains("[redacted-phone]"))
        assertTrue(formatted.contains("conversations/{id}/messages/{id}"))

        ReliabilityMonitor.recordEvent(
            category = ReliabilityMonitor.EventCategory.MESSAGE_SEND_FAILURE,
            code = "NETWORK_TIMEOUT",
            path = "conversations/conv_99/messages/m_1",
            severity = "warn"
        )
        ReliabilityMonitor.recordEvent(
            category = ReliabilityMonitor.EventCategory.MEDIA_UPLOAD_FAILURE,
            code = "OBJECT_TOO_LARGE",
            path = "profiles/uid_42/avatar.jpg",
            severity = "error"
        )
        val snap = ReliabilityMonitor.snapshot.value
        assertEquals(1, snap.failedMessageSends)
        assertEquals(1, snap.failedMediaUploads)
        assertEquals("profiles/{id}/avatar.jpg", snap.recentEvents.first().pathSummary)
    }

    @Test
    fun childSafetySchoolBridgeLockAndDebugAppCheckModeAreEnforced() {
        assertFalse("School Bridge must remain permanently disabled for 18+ release", FeatureFlags.schoolBridgeEnabled)
        assertFalse("Demo data fallback must remain permanently disabled", FeatureFlags.includeDemoDataFallback)
        assertEquals("debug", appCheckBuildMode())
    }
}
