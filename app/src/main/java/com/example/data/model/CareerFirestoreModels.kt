package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.IgnoreExtraProperties

@Keep
@IgnoreExtraProperties
data class OpportunityDoc(
    val id: String = "",
    val publisherUid: String = "",
    val publisherName: String = "",
    val institutionId: String = "",
    val institutionName: String = "",
    val title: String = "",
    val organization: String = "",
    val type: String = "internship", // internship, job, research_internship, research_assistantship, scholarship, fellowship, hackathon, competition, open_source
    val description: String = "",
    val eligibility: String = "",
    val eligibleProgrammes: List<String> = emptyList(),
    val minGraduationYear: Int = 0,
    val maxGraduationYear: Int = 0,
    val skills: List<String> = emptyList(),
    val interests: List<String> = emptyList(),
    val location: String = "",
    val workMode: String = "remote", // remote, hybrid, onsite
    val deadline: String = "",
    val duration: String = "",
    val compensation: String = "",
    val officialSourceUrl: String = "",
    val applicationMethod: String = "internal", // internal, external
    val verificationStatus: String = "verified", // verified, unverified
    val publicationStatus: String = "published", // published, draft, closed, archived
    val status: String = "published",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ApplicationStatusHistoryEntry(
    val status: String = "",
    val actorUid: String = "",
    val note: String = "",
    val changedAtMs: Long = 0L,
)

@Keep
@IgnoreExtraProperties
data class OpportunityApplicationDoc(
    val id: String = "",
    val opportunityId: String = "",
    val opportunityTitle: String = "",
    val organization: String = "",
    val applicantId: String = "",
    val applicantName: String = "",
    val coverNote: String = "",
    val resumePath: String = "",
    val portfolioUrl: String = "",
    val submissionData: Map<String, String> = emptyMap(),
    val status: String = "submitted", // draft, submitted, under_review, shortlisted, rejected, accepted, withdrawn
    val reviewerUid: String = "",
    val reviewNote: String = "",
    val statusHistory: List<Map<String, Any>> = emptyList(),
    val submittedAt: Timestamp? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PlacementDriveDoc(
    val id: String = "",
    val institutionId: String = "",
    val institutionName: String = "",
    val publisherUid: String = "",
    val publisherName: String = "",
    val title: String = "",
    val role: String = "",
    val companyName: String = "",
    val companyDescription: String = "",
    val companyWebsite: String = "",
    val industry: String = "",
    val eligibility: String = "",
    val eligibleProgrammes: List<String> = emptyList(),
    val minCgpa: Double = 0.0,
    val packageRange: String = "",
    val scheduleDate: String = "",
    val interviewScheduleNote: String = "",
    val selectionResultsSummary: String = "",
    val deadline: String = "",
    val visibility: String = "institution", // institution, public
    val status: String = "open", // open, interviewing, closed, completed
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PlacementApplicationDoc(
    val id: String = "",
    val driveId: String = "",
    val driveTitle: String = "",
    val companyName: String = "",
    val applicantId: String = "",
    val applicantName: String = "",
    val programme: String = "",
    val graduationYear: String = "",
    val cgpa: String = "",
    val resumePath: String = "",
    val note: String = "",
    val status: String = "submitted", // submitted, under_review, shortlisted, interview_scheduled, selected, rejected, withdrawn
    val reviewerUid: String = "",
    val reviewNote: String = "",
    val interviewSlot: String = "",
    val interviewLocation: String = "",
    val statusHistory: List<Map<String, Any>> = emptyList(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AlumniNetworkingRequestDoc(
    val id: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val alumniUid: String = "",
    val alumniName: String = "",
    val topic: String = "",
    val note: String = "",
    val status: String = "pending", // pending, accepted, declined, withdrawn
    val responseNote: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CareerMentorshipRequestDoc(
    val id: String = "",
    val studentId: String = "",
    val studentName: String = "",
    val mentorId: String = "",
    val mentorName: String = "",
    val requestType: String = "mentorship",
    val topic: String = "",
    val message: String = "",
    val preferredSlot: String = "",
    val status: String = "pending", // pending, accepted, declined, withdrawn
    val responseNote: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CareerMentorshipSessionDoc(
    val id: String = "",
    val studentId: String = "",
    val studentName: String = "",
    val mentorId: String = "",
    val mentorName: String = "",
    val requestId: String = "",
    val topic: String = "",
    val notes: String = "",
    val meetingLink: String = "",
    val followUpResources: List<String> = emptyList(),
    val status: String = "scheduled", // scheduled, completed, cancelled
    val scheduledAt: Timestamp? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ProjectDoc(
    val id: String = "",
    val ownerId: String = "",
    val ownerName: String = "",
    val title: String = "",
    val category: String = "",
    val description: String = "",
    val objectives: String = "",
    val joinPolicy: String = "approval_required", // approval_required, open
    val institutionId: String = "",
    val institutionName: String = "",
    val repoUrl: String = "",
    val skills: List<String> = emptyList(),
    val openRoles: List<String> = emptyList(),
    val mediaPaths: List<String> = emptyList(),
    val mediaUrls: List<String> = emptyList(),
    val linkedConversationId: String = "",
    val duration: String = "",
    val stage: String = "Recruiting",
    val visibility: String = "public",
    val status: String = "active",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ProjectMemberDoc(
    val uid: String = "",
    val displayName: String = "",
    val role: String = "collaborator", // owner, collaborator, member
    val assignedRoleTitle: String = "",
    val joinedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ProjectApplicationDoc(
    val id: String = "",
    val projectId: String = "",
    val applicantId: String = "",
    val applicantName: String = "",
    val role: String = "",
    val pitch: String = "",
    val portfolioUrl: String = "",
    val status: String = "pending", // pending, accepted, rejected, withdrawn
    val reviewNote: String = "",
    val reviewedAt: Timestamp? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ProjectMilestoneDoc(
    val id: String = "",
    val title: String = "",
    val description: String = "",
    val dueDateLabel: String = "",
    val status: String = "open", // open, in_progress, completed
    val ownerUid: String = "",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ProjectResourceDoc(
    val id: String = "",
    val uploaderUid: String = "",
    val uploaderName: String = "",
    val title: String = "",
    val description: String = "",
    val resourceUrl: String = "",
    val storagePath: String = "",
    val fileName: String = "",
    val mimeType: String = "",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ProjectUpdateDoc(
    val id: String = "",
    val authorUid: String = "",
    val authorName: String = "",
    val headline: String = "",
    val body: String = "",
    val milestoneRef: String = "",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class SponsorProfileDoc(
    val id: String = "",
    val ownerUid: String = "",
    val name: String = "",
    val industry: String = "",
    val geographicScope: String = "",
    val sponsorshipInterests: List<String> = emptyList(),
    val eligibleEvents: String = "",
    val partnershipNote: String = "",
    val websiteUrl: String = "",
    val verified: Boolean = false,
    val status: String = "active",
)

@Keep
@IgnoreExtraProperties
data class SponsorshipProposalDoc(
    val id: String = "",
    val submitterId: String = "",
    val submitterName: String = "",
    val clubId: String = "",
    val clubName: String = "",
    val institutionId: String = "",
    val sponsorId: String = "",
    val sponsorUid: String = "",
    val sponsorName: String = "",
    val eventTitle: String = "",
    val summary: String = "",
    val budgetRange: String = "",
    val sponsorshipTier: String = "",
    val expectedAudience: String = "",
    val status: String = "submitted", // submitted, reviewing, approved, partnered, declined, withdrawn
    val reviewNote: String = "",
    val linkedConversationId: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class SavedCareerContentDoc(
    val id: String = "",
    val savedId: String = "",
    val targetId: String = "",
    val targetType: String = "", // opportunity, project, event, resource, announcement, post, message
    val titleSnapshot: String = "",
    val createdAt: Timestamp? = null,
)
