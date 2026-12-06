package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.IgnoreExtraProperties

@Keep
@IgnoreExtraProperties
data class InstitutionDoc(
    val id: String = "",
    val name: String = "",
    val shortName: String = "",
    val country: String = "",
    val city: String = "",
    val type: String = "University",
    val verifiedDomains: List<String> = emptyList(),
    val officialWebsite: String = "",
    val status: String = "active",
    val verified: Boolean = true,
)

@Keep
@IgnoreExtraProperties
data class InstitutionHierarchyNodeDoc(
    val id: String = "",
    val name: String = "",
    val code: String = "",
    val parentId: String = "",
    val level: String = "", // campus | faculty | department | programme | batch
    val createdBy: String = "",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class InstitutionMemberDoc(
    val uid: String = "",
    val displayName: String = "",
    val role: String = "College Student",
    val department: String = "",
    val status: String = "active",
    val verificationMethod: String = "document_review",
    val verifiedBy: String = "",
    val verifiedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class InstitutionAdditionRequestDoc(
    val id: String = "",
    val requesterUid: String = "",
    val requesterName: String = "",
    val country: String = "",
    val institutionName: String = "",
    val city: String = "",
    val officialDomain: String = "",
    val website: String = "",
    val notes: String = "",
    val status: String = "pending",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class VerificationRequestDoc(
    val id: String = "",
    val userId: String = "",
    val requesterName: String = "",
    val requestedRole: String = "College Student",
    val requestedInstitutionId: String = "",
    val institutionName: String = "",
    val verificationMethod: String = "document_review",
    val institutionalEmail: String = "",
    val enrollmentId: String = "",
    val department: String = "",
    val programme: String = "",
    val academicBatch: String = "",
    val documentPath: String = "",
    val note: String = "",
    val status: String = "pending_review",
    val reviewNote: String = "",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class OfficialAnnouncementDoc(
    val id: String = "",
    val institutionId: String = "",
    val institutionName: String = "",
    val department: String = "",
    val publisherUid: String = "",
    val publisherName: String = "",
    val publisherRole: String = "",
    val headline: String = "",
    val body: String = "",
    val category: String = "Academic Notice",
    val audience: String = "All Campus Members",
    val priority: String = "normal", // normal | high | urgent
    val circularStoragePath: String = "",
    val attachmentName: String = "",
    val pinned: Boolean = false,
    val visibility: String = "institution", // public | institution
    val expiresAt: Timestamp? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CommunityDoc(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val category: String = "Academic",
    val department: String = "",
    val joinPolicy: String = "open", // open | institution_only | private
    val institutionId: String = "",
    val institutionName: String = "",
    val linkedConversationId: String = "",
    val linkedChannelId: String = "",
    val memberCount: Int = 0,
    val createdBy: String = "",
    val status: String = "active",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CommunityJoinRequestDoc(
    val requesterUid: String = "",
    val requesterName: String = "",
    val note: String = "",
    val status: String = "pending",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CommunityInvitationDoc(
    val inviteeUid: String = "",
    val inviteeName: String = "",
    val invitedBy: String = "",
    val status: String = "pending",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CommunityResourceDoc(
    val id: String = "",
    val uploaderId: String = "",
    val uploaderName: String = "",
    val title: String = "",
    val resourceType: String = "notes",
    val storagePath: String = "",
    val fileName: String = "",
    val mimeType: String = "",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ClubDoc(
    val id: String = "",
    val name: String = "",
    val institutionId: String = "",
    val institutionName: String = "",
    val description: String = "",
    val category: String = "Technical",
    val approvalStatus: String = "pending", // pending | approved | rejected
    val facultyCoordinatorUid: String = "",
    val facultyCoordinatorName: String = "",
    val studentLeadUid: String = "",
    val studentLeadName: String = "",
    val leaderUids: List<String> = emptyList(),
    val recruiting: Boolean = false,
    val recruitmentNote: String = "",
    val linkedConversationId: String = "",
    val upcomingActivity: String = "",
    val memberCount: Int = 0,
    val createdBy: String = "",
    val status: String = "active",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ClubApplicationDoc(
    val applicantUid: String = "",
    val applicantName: String = "",
    val statement: String = "",
    val status: String = "pending",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ClubAnnouncementDoc(
    val id: String = "",
    val authorUid: String = "",
    val authorName: String = "",
    val title: String = "",
    val body: String = "",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class EventDoc(
    val id: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = "Campus Event",
    val institutionId: String = "",
    val institutionName: String = "",
    val clubId: String = "",
    val organizerUid: String = "",
    val organizerName: String = "",
    val venue: String = "",
    val dateLabel: String = "",
    val timeLabel: String = "",
    val eligibility: String = "Open to eligible students",
    val capacity: Int = 0,
    val visibility: String = "public", // public | institution
    val bannerUrl: String = "",
    val startsAt: Timestamp? = null,
    val status: String = "published", // published | cancelled | completed
    val registrationCount: Int = 0,
    val attendanceCount: Int = 0,
    val updateNote: String = "",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class EventRegistrationDoc(
    val applicantId: String = "",
    val applicantName: String = "",
    val teamName: String = "",
    val status: String = "registered", // registered | cancelled
    val attendanceStatus: String = "registered", // registered | attended | absent
    val checkedInAt: Timestamp? = null,
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AcademicResourceDoc(
    val id: String = "",
    val uploaderId: String = "",
    val uploaderName: String = "",
    val title: String = "",
    val description: String = "",
    val subject: String = "",
    val department: String = "",
    val programme: String = "",
    val semester: String = "",
    val resourceType: String = "notes",
    val institutionId: String = "",
    val institutionName: String = "",
    val visibility: String = "institution", // public | institution
    val storagePath: String = "",
    val fileName: String = "",
    val mimeType: String = "",
    val fileSizeBytes: Long = 0L,
    val status: String = "active",
    val createdAt: Timestamp? = null,
)

/**
 * Public Anonymous Help question document.
 * NEVER contains `authorUid` or `authorName` so ordinary users cannot unmask authors.
 * Accountable author identity is stored exclusively in locked `anonymousQuestionAuthors/{id}`.
 */
@Keep
@IgnoreExtraProperties
data class AnonymousQuestionDoc(
    val id: String = "",
    val institutionId: String = "",
    val category: String = "Academics",
    val title: String = "",
    val question: String = "",
    val answerCount: Int = 0,
    val helpfulCount: Int = 0,
    val moderationStatus: String = "active",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AnonymousAnswerDoc(
    val id: String = "",
    val body: String = "",
    val responderRoleLabel: String = "Peer Member",
    val isVerifiedResponder: Boolean = false,
    val moderationStatus: String = "active",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class InstitutionReportDoc(
    val id: String = "",
    val reporterId: String = "",
    val targetType: String = "",
    val targetId: String = "",
    val institutionId: String = "",
    val reason: String = "",
    val status: String = "open",
    val moderatorNote: String = "",
    val createdAt: Timestamp? = null,
)
