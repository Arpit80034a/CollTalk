package com.example.data.model

import androidx.compose.ui.graphics.Color

enum class DataOrigin {
    CONNECTED_CLOUD,
    DEMO_DATA
}

/** Static production navigation taxonomy (non-demo UI labels). */
object CollTalkTaxonomy {
    val defaultFolders = listOf("All", "Unread", "Personal", "Groups", "Campus", "Communities", "Channels")
    val exploreCategories = listOf("For You", "My Campus", "Projects", "Research", "Clubs", "Events", "Achievements")
    // Strictly mirrors firestore.rules isValidRequestedRole (excludes School Student for v1.0 18+ launch)
    val roles = listOf(
        "College Student",
        "Alumni",
        "Faculty or Researcher",
        "Club Representative",
        "Placement Cell",
        "Institution Representative",
        "Recruiter",
        "Sponsor"
    )
    val interestTags = listOf(
        "AI & ML",
        "Software Engineering",
        "Robotics",
        "Research",
        "Product Design",
        "Entrepreneurship",
        "Data Science",
        "Cybersecurity",
        "Campus Clubs",
        "Placements & Careers"
    )
}

enum class MainTab(val label: String) {
    CHATS("Chats"),
    EXPLORE("Explore"),
    CAMPUS("Campus"),
    CAREER("Career"),
    PROFILE("Profile")
}

enum class VerificationTier(val label: String) {
    NONE(""),
    STUDENT("Verified Student"),
    ALUMNI("Verified Alumni"),
    FACULTY("Verified Faculty"),
    INSTITUTION("Verified Institution"),
    OFFICIAL_CELL("Official Placement Cell"),
    OFFICIAL_CLUB("Official Club")
}

enum class ChatKind {
    PERSONAL,
    GROUP,
    CAMPUS_LOUNGE,
    COMMUNITY,
    CHANNEL
}

enum class MediaVisualType {
    PHOTO_ROBOTICS,
    PHOTO_HACKATHON,
    PHOTO_TERRAVUE,
    PHOTO_LIBRARY,
    ART_DEBRIS_ORBIT,
    ART_CAMPUS_FEST,
    ART_ELECTRONICS_LAB,
    ART_AERIAL_PITCH,
    ART_NIGHT_STAGE
}

data class ConversationItem(
    val id: String,
    val name: String,
    val avatarTag: String,
    val avatarColorHex: Long,
    val kind: ChatKind,
    val verification: VerificationTier = VerificationTier.NONE,
    val lastSenderPrefix: String = "",
    val lastPreview: String,
    val timestampLabel: String,
    val unreadCount: Int = 0,
    val pinned: Boolean = false,
    val muted: Boolean = false,
    val archived: Boolean = false,
    val membersSummary: String = "2 members",
    val typingIndicator: String? = null,
    val pinnedMessage: String? = null,
    val folderTags: List<String> = emptyList(),
    val origin: DataOrigin = DataOrigin.CONNECTED_CLOUD,
    val avatarUrl: String = "",
    val peerUid: String = "",
    val online: Boolean = false,
    val lastSeenLabel: String = "",
    val isOfficialChannel: Boolean = false,
    val canCurrentUserPublish: Boolean = true,
    val currentUserRole: String = "member",
    val memberIds: List<String> = emptyList(),
    val description: String = "",
    val pinnedMessageId: String = "",
    val lastMessageAtMs: Long = 0L,
    val allowMemberInvites: Boolean = false,
    val discussionEnabled: Boolean = false
)

data class UiChatMessage(
    val id: String,
    val conversationId: String,
    val senderName: String,
    val senderColor: Color,
    val text: String,
    val timeLabel: String,
    val fromSelf: Boolean,
    val delivered: Boolean = false,
    val read: Boolean = false,
    val attachmentType: String = "none",
    val attachmentTitle: String = "",
    val attachmentSubtitle: String = "",
    val attachmentRefId: String = "",
    val replyToText: String = "",
    val reaction: String = "",
    val origin: DataOrigin = DataOrigin.CONNECTED_CLOUD,
    val clientMessageId: String = id,
    val senderId: String = "",
    val deliveryState: MessageDeliveryState = if (read) {
        MessageDeliveryState.READ
    } else if (delivered) {
        MessageDeliveryState.DELIVERED
    } else {
        MessageDeliveryState.SENT
    },
    val edited: Boolean = false,
    val deleted: Boolean = false,
    val attachmentStoragePath: String = "",
    val attachmentUrl: String = "",
    val attachmentMimeType: String = "",
    val attachmentDurationMs: Long = 0L,
    val reactionsMap: Map<String, String> = emptyMap(),
    val createdAtMs: Long = 0L,
    val localMediaUri: String = "",
    val isUploading: Boolean = false,
    val uploadProgress: Float = 0f,
    val failureReason: String = ""
)

enum class ExploreFeedMode(val wireValue: String, val label: String) {
    FOR_YOU("for_you", "For You"),
    FOLLOWING("following", "Following"),
    DISCOVER("discover", "Discover"),
    SHORT_VIDEO("video", "Video")
}

data class UiPostComment(
    val id: String,
    val authorId: String,
    val authorName: String,
    val text: String,
    val timeAgo: String = "Now",
    val parentCommentId: String = "",
    val replyToAuthorName: String = "",
    val createdAtMs: Long = 0L
)

data class UiStoryViewer(
    val viewerUid: String,
    val viewerName: String,
    val viewedAtLabel: String
)

data class ExploreItem(
    val id: String,
    val authorName: String,
    val authorHandle: String,
    val institution: String,
    val verification: VerificationTier,
    val category: String,
    val caption: String,
    val timeAgo: String,
    val visual: MediaVisualType,
    val mediaBadge: String = "", // "", "VIDEO", "PROJECT", "EVENT", "MULTI", "POLL", "QUESTION"
    val likesCount: Int,
    val comments: List<Pair<String, String>>,
    val repoLink: String = "",
    val skills: List<String> = emptyList(),
    val linkedProjectId: String? = null,
    val linkedEventId: String? = null,
    val origin: DataOrigin = DataOrigin.CONNECTED_CLOUD,
    val authorId: String = "",
    val institutionId: String = "",
    val communityId: String = "",
    val contentType: String = "text",
    val visibility: String = "public",
    val mediaType: String = "none", // none | image | video | multi_image
    val mediaUrls: List<String> = emptyList(),
    val mediaStoragePaths: List<String> = emptyList(),
    val thumbnailUrl: String = "",
    val thumbnailStoragePath: String = "",
    val topics: List<String> = emptyList(),
    val pollOptions: List<String> = emptyList(),
    val pollVoteCounts: Map<Int, Int> = emptyMap(),
    val userPollVoteIndex: Int? = null,
    val userReactionType: String? = null,
    val recommendationReason: String = "",
    val commentCount: Int = comments.size,
    val createdAtMs: Long = 0L,
    val detailedComments: List<UiPostComment> = emptyList()
)

data class StoryItem(
    val id: String,
    val authorName: String,
    val clubOrDept: String,
    val caption: String,
    val timeAgo: String,
    val visual: MediaVisualType,
    val seen: Boolean = false,
    val authorId: String = "",
    val mediaUrl: String = "",
    val mediaStoragePath: String = "",
    val thumbnailUrl: String = "",
    val thumbnailStoragePath: String = "",
    val mediaType: String = "image",
    val visibility: String = "public",
    val expiresAtMs: Long = 0L,
    val createdAtMs: Long = 0L,
    val viewersCount: Int = 0
)

data class OfficialNoticeItem(
    val id: String,
    val publisher: String,
    val department: String,
    val category: String,
    val headline: String,
    val summary: String,
    val fullBody: String,
    val timeAgo: String,
    val audience: String,
    val priority: String, // "Urgent", "Important", "Standard"
    val deadline: String? = null,
    val attachmentName: String? = null,
    val pinned: Boolean = false
)

data class CampusCommunityItem(
    val id: String,
    val name: String,
    val type: String,
    val description: String,
    val membersCount: Int,
    val verified: Boolean,
    val channelsCount: Int,
    val rules: List<String>,
    val linkedChatId: String
)

data class ClubItem(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val facultyCoordinator: String,
    val studentLead: String,
    val membersCount: Int,
    val recruiting: Boolean,
    val upcomingActivity: String
)

data class CampusEventItem(
    val id: String,
    val title: String,
    val organizer: String,
    val category: String,
    val dateLabel: String,
    val timeLabel: String,
    val venue: String,
    val deadline: String,
    val eligibility: String,
    val description: String,
    val spotsLeft: Int,
    val visual: MediaVisualType,
    val campusScope: String // "My Campus", "Inter-College"
)

data class AcademicResourceItem(
    val id: String,
    val title: String,
    val subject: String,
    val semester: String,
    val type: String, // "Notes", "PYQ", "Slides", "Lab Manual"
    val uploader: String,
    val fileSize: String,
    val verifiedFaculty: Boolean
)

data class FacultyMemberItem(
    val id: String,
    val name: String,
    val designation: String,
    val department: String,
    val researchAreas: List<String>,
    val officeHours: String,
    val mentorshipOpen: Boolean,
    val publicationsCount: Int
)

data class AnonymousQuestionItem(
    val id: String,
    val category: String,
    val title: String,
    val body: String,
    val timeAgo: String,
    val answers: List<Pair<String, String>>,
    val helpfulCount: Int,
    val origin: DataOrigin = DataOrigin.CONNECTED_CLOUD
)

data class UniversityBridgeItem(
    val id: String,
    val name: String,
    val location: String,
    val programmes: List<String>,
    val verifiedMentorsCount: Int,
    val officialAdmissionNote: String,
    val studentExperienceQuote: String,
    val visual: MediaVisualType
)

data class OpportunityItem(
    val id: String,
    val title: String,
    val organization: String,
    val category: String,
    val mode: String, // "Remote", "Hybrid", "Onsite"
    val location: String,
    val duration: String,
    val compensation: String,
    val deadline: String,
    val eligibility: String,
    val skills: List<String>,
    val relevanceReason: String,
    val description: String,
    val verifiedPublisher: Boolean = true
)

data class PlacementDriveItem(
    val id: String,
    val company: String,
    val role: String,
    val eligibility: String,
    val packageNote: String,
    val scheduleDate: String,
    val stage: String
)

data class AlumniMemberItem(
    val id: String,
    val name: String,
    val graduationYear: String,
    val department: String,
    val role: String,
    val company: String,
    val location: String,
    val skills: List<String>,
    val mentorshipAvailable: Boolean,
    val referralOpen: Boolean,
    val journeySummary: String
)

data class MentorItem(
    val id: String,
    val name: String,
    val title: String,
    val category: String,
    val expertise: List<String>,
    val availability: String,
    val sessionDuration: String,
    val activeMentees: Int
)

data class ProjectItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val ownerName: String,
    val institution: String,
    val category: String,
    val stage: String,
    val duration: String,
    val teamSize: String,
    val description: String,
    val problemStatement: String,
    val skills: List<String>,
    val openRoles: List<String>,
    val repoUrl: String,
    val visual: MediaVisualType,
    val linkedChatId: String? = null
)

data class SponsorItem(
    val id: String,
    val name: String,
    val industry: String,
    val interests: List<String>,
    val eligibleEvents: String,
    val geographicScope: String,
    val partnershipNote: String
)

data class AppNotificationItem(
    val id: String,
    val category: String,
    val title: String,
    val body: String,
    val timeAgo: String,
    val unread: Boolean,
    val targetTab: MainTab,
    val targetId: String? = null
)

data class ReputationDimension(
    val title: String,
    val points: Int,
    val description: String
)

data class AiChatMessage(
    val id: String,
    val fromUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false,
    val isError: Boolean = false
)
