package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class PortfolioLinkDoc(
    val label: String = "",
    val url: String = ""
)

@Keep
@IgnoreExtraProperties
data class UserProfileDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fullName: String = "",
    val username: String = "",
    val pronouns: String = "",
    val role: String = "College Student",
    val requestedRole: String = "College Student",
    val approvedRole: String = "Unassigned",
    val institution: String = "",
    val institutionId: String = "",
    val requestedInstitutionId: String = "",
    val verifiedInstitutionId: String = "",
    val campus: String = "",
    val faculty: String = "",
    val department: String = "",
    val programme: String = "",
    val graduationYear: String = "",
    val bio: String = "",
    val githubUrl: String = "",
    val profileImageUrl: String = "",
    val profileImageStoragePath: String = "",
    val coverImageUrl: String = "",
    val coverImageStoragePath: String = "",
    val skills: List<String> = emptyList(),
    val interests: List<String> = emptyList(),
    val academicInterests: List<String> = emptyList(),
    val researchInterests: List<String> = emptyList(),
    val portfolioLinks: List<PortfolioLinkDoc> = emptyList(),
    val mentorshipAvailable: Boolean = false,
    val guidanceTopics: List<String> = emptyList(),
    val verificationStatus: String = "Unverified",
    val approvedVerificationStatus: String = "Unverified",
    val themeMode: String = "system",
    val onboardingCompleted: Boolean = false,
    val discoverable: Boolean = true,
    val profileVisibility: String = "public", // public | institution | connections | private
    val followRequestPolicy: String = "everyone", // everyone | approval_required
    val messagingAvailability: String = "everyone", // everyone | institution | connections | none
    val connectionsVisibility: String = "everyone", // everyone | connections | only_me
    val portfolioVisibility: String = "everyone", // everyone | institution | connections | only_me
    val onlineStatusVisible: Boolean = true,
    val lastSeenVisibility: String = "connections", // everyone | connections | nobody
    val hideMessagePreview: Boolean = false,
    val ageConfirmed18Plus: Boolean = true,
    val schoolBridgeApproved: Boolean = false,
    val tosAccepted: Boolean = false,
    val accountStatus: String = "active",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserPrivacySettingsDoc(
    val profileVisibility: String = "public", // 1. Profile visibility: public | institution | connections | private
    val discoverableByUsername: Boolean = true, // 2. Discoverability
    val phoneDiscoveryEnabled: Boolean = false, // 3. Phone number lookup
    val followRequestPolicy: String = "everyone", // 4. Follow requests: everyone | approval_required
    val directMessagePolicy: String = "everyone", // 5. Messaging requests: everyone | institution | connections | none
    val connectionsVisibility: String = "everyone", // 6. Connections visibility: everyone | connections | only_me
    val portfolioVisibility: String = "everyone", // 7. Portfolio visibility: everyone | institution | connections | only_me
    val onlineStatusVisible: Boolean = true, // 8. Online status
    val lastSeenVisibility: String = "connections", // 9. Last seen: everyone | connections | nobody
    val readReceiptsEnabled: Boolean = true, // 10. Read receipts
    val profilePhotoVisibility: String = "everyone",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserNotificationSettingsDoc(
    val directMessages: Boolean = true,
    val groupMessages: Boolean = true,
    val officialNotices: Boolean = true,
    val careerAlerts: Boolean = true,
    val socialActivity: Boolean = true,
    val quietHoursEnabled: Boolean = false,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserPreferencesSettingsDoc(
    val themeMode: String = "system",
    val language: String = "en",
    val mediaAutoDownloadWifi: Boolean = true,
    val mediaAutoDownloadCellular: Boolean = false,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class BackendHealthSnapshot(
    val checkedAtMillis: Long,
    val firestoreReachable: Boolean,
    val userProfileExists: Boolean,
    val publicProfileExists: Boolean,
    val settingsInitialized: Boolean,
    val latencyMs: Long,
    val statusDetail: String
)

@Keep
@IgnoreExtraProperties
data class RegisteredDeviceDoc(
    @DocumentId val id: String = "",
    val deviceId: String = "",
    val platform: String = "android",
    val appVersion: String = "",
    val notificationsEnabled: Boolean = true,
    @ServerTimestamp val lastSeenAt: Timestamp? = null,
    @ServerTimestamp val tokenUpdatedAt: Timestamp? = null
)

enum class UsernameAvailability {
    IDLE,
    CHECKING,
    AVAILABLE,
    OWNED_BY_ME,
    TAKEN,
    INVALID
}

@Keep
@IgnoreExtraProperties
data class PublicProfileDoc(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val username: String = "",
    val usernameLower: String = "",
    val pronouns: String = "",
    val role: String = "",
    val profileImageUrl: String = "",
    val profileImageStoragePath: String = "",
    val coverImageUrl: String = "",
    val coverImageStoragePath: String = "",
    val institution: String = "",
    val institutionId: String = "",
    val requestedInstitutionId: String = "",
    val verifiedInstitutionId: String = "",
    val campus: String = "",
    val faculty: String = "",
    val department: String = "",
    val programme: String = "",
    val graduationYear: String = "",
    val bio: String = "",
    val skills: List<String> = emptyList(),
    val interests: List<String> = emptyList(),
    val academicInterests: List<String> = emptyList(),
    val researchInterests: List<String> = emptyList(),
    val portfolioLinks: List<PortfolioLinkDoc> = emptyList(),
    val mentorshipAvailable: Boolean = false,
    val guidanceTopics: List<String> = emptyList(),
    val approvedVerificationStatus: String = "Unverified",
    val profileVisibility: String = "public",
    val followRequestPolicy: String = "everyone",
    val messagingAvailability: String = "everyone",
    val connectionsVisibility: String = "everyone",
    val portfolioVisibility: String = "everyone",
    val onlineStatusVisible: Boolean = true,
    val lastSeenVisibility: String = "connections",
    val discoverable: Boolean = true,
    val accountStatus: String = "active",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PortfolioItemDoc(
    @DocumentId val id: String = "",
    val itemId: String = "",
    val userId: String = "",
    val itemType: String = "academic_project", // 10 canonical types
    val title: String = "",
    val description: String = "",
    val organization: String = "",
    val institutionId: String = "",
    val startDate: String = "",
    val endDate: String = "",
    val ongoing: Boolean = false,
    val mediaUrls: List<String> = emptyList(),
    val mediaStoragePaths: List<String> = emptyList(),
    val externalLinks: List<String> = emptyList(),
    val verificationState: String = "self_reported", // self_reported | pending_verification | verified
    val verifiedBy: String = "",
    val verificationNote: String = "",
    val visibility: String = "public", // public | institution | connections | private
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReputationEventDoc(
    @DocumentId val id: String = "",
    val eventId: String = "",
    val userId: String = "",
    val actorUid: String = "",
    val eventType: String = "", // helpful_academic_answer | accepted_project_contribution | verified_achievement | completed_mentorship | approved_academic_resource | community_service
    val points: Int = 0,
    val sourceType: String = "",
    val sourceId: String = "",
    val reason: String = "",
    val verifiedBy: String = "",
    val status: String = "active", // active | revoked
    val createdAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReputationSummaryDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val totalPoints: Int = 0,
    val contributionCount: Int = 0,
    val categoryTotals: Map<String, Int> = emptyMap(),
    val badges: List<String> = emptyList(),
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class AuthorizedProfileMetrics(
    val postsCount: Int = 0,
    val connectionsCount: Int? = 0, // null when hidden by connectionsVisibility
    val connectionsVisible: Boolean = true,
    val followersCount: Int = 0,
    val followingCount: Int = 0,
    val projectsCount: Int = 0,
    val contributionsCount: Int = 0
)

data class AuthorizedProfileBundle(
    val profile: PublicProfileDoc,
    val portfolioItems: List<PortfolioItemDoc> = emptyList(),
    val posts: List<SharedPostDoc> = emptyList(),
    val reputationSummary: ReputationSummaryDoc = ReputationSummaryDoc(),
    val reputationEvents: List<ReputationEventDoc> = emptyList(),
    val metrics: AuthorizedProfileMetrics = AuthorizedProfileMetrics(),
    val isSelf: Boolean = false,
    val isConnected: Boolean = false,
    val sameVerifiedInstitution: Boolean = false
)

@Keep
@IgnoreExtraProperties
data class ConversationDoc(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val type: String = "direct", // direct | group | channel | community
    val title: String = "",
    val description: String = "",
    val avatarUrl: String = "",
    val createdBy: String = "",
    val memberIds: List<String> = emptyList(),
    val institutionId: String = "",
    val communityId: String = "",
    val lastMessagePreview: String = "",
    val lastMessageSenderId: String = "",
    val pinnedMessageText: String = "",
    val pinnedMessageId: String = "",
    val allowMemberInvites: Boolean = false,
    val discussionEnabled: Boolean = false,
    val status: String = "active",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SharedMessageDoc(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val senderId: String = "",
    val clientMessageId: String = "",
    val text: String = "",
    val messageType: String = "text", // text | image | video | pdf | document | audio | voice | project | opportunity | event | system
    val replyToMessageId: String = "",
    val replyToPreview: String = "",
    val attachmentUrl: String = "",
    val attachmentStoragePath: String = "",
    val attachmentTitle: String = "",
    val attachmentSubtitle: String = "",
    val attachmentRefId: String = "",
    val attachmentMimeType: String = "",
    val attachmentDurationMs: Long = 0L,
    val deleted: Boolean = false,
    val reactions: Map<String, String> = emptyMap(),
    val schemaVersion: Int = 2,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val editedAt: Timestamp? = null
) {
    /** Authoritative ownership derived strictly from Firebase Auth UID comparison. */
    fun isOwnedBy(currentUid: String): Boolean = senderId.isNotBlank() && senderId == currentUid
}

@Keep
@IgnoreExtraProperties
data class ConversationReceiptDoc(
    @DocumentId val id: String = "",
    val uid: String = "",
    val lastDeliveredMessageId: String = "",
    val lastDeliveredAt: Timestamp? = null,
    val lastReadMessageId: String = "",
    val lastReadAt: Timestamp? = null,
    val typing: Boolean = false,
    val typingUpdatedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCursorSnapshot(): ReceiptCursorSnapshot = ReceiptCursorSnapshot(
        uid = uid.ifBlank { id },
        lastDeliveredMessageId = lastDeliveredMessageId,
        lastDeliveredAtMs = lastDeliveredAt?.toDate()?.time ?: 0L,
        lastReadMessageId = lastReadMessageId,
        lastReadAtMs = lastReadAt?.toDate()?.time ?: 0L,
        typing = typing,
        typingUpdatedAtMs = (typingUpdatedAt ?: updatedAt)?.toDate()?.time ?: 0L
    )
}

@Keep
@IgnoreExtraProperties
data class ConversationMemberDoc(
    @DocumentId val id: String = "",
    val uid: String = "",
    val role: String = "member", // owner | administrator | moderator | member | subscriber
    val membershipStatus: String = "active", // active | removed | left
    val muted: Boolean = false,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    @ServerTimestamp val joinedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class JoinRequestDoc(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val username: String = "",
    val note: String = "",
    val status: String = "pending", // pending | approved | declined
    val reviewedBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PresenceDoc(
    @DocumentId val id: String = "",
    val uid: String = "",
    val online: Boolean = false,
    val visible: Boolean = true,
    @ServerTimestamp val lastSeenAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SharedPostDoc(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val authorHandle: String = "",
    val institution: String = "",
    val institutionId: String = "",
    val communityId: String = "",
    val contentType: String = "text",
    val category: String = "Campus Life",
    val caption: String = "",
    val mediaUrl: String = "",
    val mediaStoragePath: String = "",
    val mediaUrls: List<String> = emptyList(),
    val mediaStoragePaths: List<String> = emptyList(),
    val thumbnailUrl: String = "",
    val thumbnailStoragePath: String = "",
    val mediaIds: List<String> = emptyList(),
    val mediaKey: String = "",
    val mediaType: String = "none",
    val repoLink: String = "",
    val skills: List<String> = emptyList(),
    val topics: List<String> = emptyList(),
    val pollOptions: List<String> = emptyList(),
    val visibility: String = "public",
    val moderationStatus: String = "active",
    val commentCount: Long = 0L,
    val reactionCount: Long = 0L,
    val linkedProjectId: String = "",
    val linkedEventId: String = "",
    val recommendationReason: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PostCommentDoc(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val text: String = "",
    val parentCommentId: String = "",
    val replyToAuthorName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PostPollVoteDoc(
    @DocumentId val id: String = "",
    val voterUid: String = "",
    val optionIndex: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FollowEdgeDoc(
    @DocumentId val id: String = "",
    val followerUid: String = "",
    val followingUid: String = "",
    val status: String = "active", // active | pending
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ConnectionEdgeDoc(
    @DocumentId val id: String = "",
    val userAUid: String = "",
    val userBUid: String = "",
    val participantIds: List<String> = emptyList(),
    val requesterUid: String = "",
    val status: String = "pending", // pending | accepted | declined
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StoryDoc(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val institution: String = "",
    val institutionId: String = "",
    val communityId: String = "",
    val caption: String = "",
    val mediaUrl: String = "",
    val mediaStoragePath: String = "",
    val thumbnailUrl: String = "",
    val thumbnailStoragePath: String = "",
    val mediaType: String = "image", // image | video
    val visibility: String = "public", // public | institution | community | connections | private
    val expiresAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StoryViewerDoc(
    @DocumentId val id: String = "",
    val viewerUid: String = "",
    val viewerName: String = "",
    @ServerTimestamp val viewedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class HiddenContentDoc(
    @DocumentId val id: String = "",
    val targetId: String = "",
    val targetType: String = "post", // post | story | video | topic
    val reason: String = "hide", // hide | not_interested | reported
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SocialNotificationDoc(
    @DocumentId val id: String = "",
    val type: String = "social_activity",
    val category: String = "Social",
    val title: String = "",
    val body: String = "",
    val actorUid: String = "",
    val targetType: String = "",
    val targetId: String = "",
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class UniversalSearchResult(
    val query: String = "",
    val users: List<PublicProfileDoc> = emptyList(),
    val communities: List<CampusCommunityItem> = emptyList(),
    val institutions: List<UniversityBridgeItem> = emptyList(),
    val posts: List<ExploreItem> = emptyList(),
    val projects: List<ProjectItem> = emptyList(),
    val events: List<CampusEventItem> = emptyList(),
    val opportunities: List<OpportunityItem> = emptyList(),
    val alumni: List<AlumniMemberItem> = emptyList(),
    val mentors: List<MentorItem> = emptyList(),
    val source: String = "cloud"
)

@Keep
@IgnoreExtraProperties
data class BlockedUserDoc(
    @DocumentId val id: String = "",
    val blockedUid: String = "",
    val reason: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserRecordDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val recordType: String = "saved",
    val targetId: String = "",
    val title: String = "",
    val subtitle: String = "",
    val category: String = "",
    val status: String = "Active",
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

object RecordTypes {
    const val SAVED = "saved"
    const val EVENT_REGISTRATION = "event_registration"
    const val OPPORTUNITY_APPLICATION = "opportunity_application"
    const val PROJECT_APPLICATION = "project_application"
    const val COMMUNITY_MEMBERSHIP = "community_membership"
    const val CUSTOM_FOLDER = "custom_folder"
    const val ANONYMOUS_QUESTION = "anonymous_question"
    const val MENTORSHIP_REQUEST = "mentorship_request"
    const val SPONSORSHIP_PROPOSAL = "sponsorship_proposal"
    const val VERIFICATION_REQUEST = "verification_request"
    const val REPORT = "report"
    const val CHAT_META = "chat_meta"
}

/** Deterministic direct-conversation ID ensuring Account A and Account B always join the same room. */
object ConversationIdFactory {
    fun directId(uidA: String, uidB: String): String {
        val sorted = listOf(uidA.trim(), uidB.trim()).sorted()
        return "dm_${sorted[0]}_${sorted[1]}".take(120)
    }

    fun normalizeUsername(raw: String): String {
        return raw.trim()
            .removePrefix("@")
            .lowercase()
            .replace(Regex("[^a-z0-9._]"), "")
            .take(40)
    }
}
