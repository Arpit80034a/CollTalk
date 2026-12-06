package com.example.ui.viewmodel

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.CachedConversationEntity
import com.example.data.local.CachedMessageEntity
import com.example.data.local.MessagingLocalDb
import com.example.data.local.OutgoingMessageEntity
import com.example.data.local.PostDraftEntity
import com.example.data.model.*
import com.example.data.repository.CampusEcosystemRepository
import com.example.data.repository.CareerHubRepository
import com.example.data.repository.CollTalkRepository
import com.example.data.repository.PostPublishRequest
import com.example.data.repository.ProfilePortfolioRepository
import com.example.data.repository.ProjectWorkspaceSnapshot
import com.example.data.repository.SocialNetworkRepository
import com.example.data.repository.StorageRepository
import com.example.data.repository.StoryPublishRequest
import com.example.media.RecordedVoiceNote
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.storage.UploadTask
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val VM_TAG = "CollTalkVM"

data class CollTalkUiState(
    val isLoading: Boolean = true,
    val currentUserId: String = "",
    val errorState: CollTalkError? = null,
    val errorMessage: String? = null,
    val snackbarMessage: String? = null,
    val uploadProgress: Float? = null,
    val activeUploadMessageId: String? = null,
    val profile: UserProfileDoc = UserProfileDoc(),
    val discoverableUsers: List<PublicProfileDoc> = emptyList(),
    val blockedUserIds: Set<String> = emptySet(),
    val sharedConversations: List<ConversationDoc> = emptyList(),
    val activeConversationId: String? = null,
    val activeSharedMessages: List<SharedMessageDoc> = emptyList(),
    val activeReceipts: List<ConversationReceiptDoc> = emptyList(),
    val activeMembers: List<ConversationMemberDoc> = emptyList(),
    val activeJoinRequests: List<JoinRequestDoc> = emptyList(),
    val activePeerPresence: PresenceDoc? = null,
    val activeOutbox: List<OutgoingMessageEntity> = emptyList(),
    val deletedForSelfIds: Set<String> = emptySet(),
    val olderMessagesByConversation: Map<String, List<SharedMessageDoc>> = emptyMap(),
    val isLoadingOlderMessages: Boolean = false,
    val hasMoreOlderMessages: Map<String, Boolean> = emptyMap(),
    val uploadProgressByMessage: Map<String, Float> = emptyMap(),
    val nowTickerMs: Long = System.currentTimeMillis(),
    val sharedPosts: List<SharedPostDoc> = emptyList(),
    val records: List<UserRecordDoc> = emptyList(),
    // Live backend collections (start cleanly empty until backed by real Firestore documents)
    val officialNotices: List<OfficialNoticeItem> = emptyList(),
    val campusEvents: List<CampusEventItem> = emptyList(),
    val communities: List<CampusCommunityItem> = emptyList(),
    val clubs: List<ClubItem> = emptyList(),
    val academicResources: List<AcademicResourceItem> = emptyList(),
    val facultyMembers: List<FacultyMemberItem> = emptyList(),
    val schoolBridgeUniversities: List<UniversityBridgeItem> = emptyList(),
    val opportunities: List<OpportunityItem> = emptyList(),
    val placementDrives: List<PlacementDriveItem> = emptyList(),
    val alumniDirectory: List<AlumniMemberItem> = emptyList(),
    val mentors: List<MentorItem> = emptyList(),
    val projects: List<ProjectItem> = emptyList(),
    val sponsors: List<SponsorItem> = emptyList(),
    val stories: List<StoryItem> = emptyList(),
    val notifications: List<AppNotificationItem> = emptyList(),
    val reputationBadges: List<String> = emptyList(),
    val reputationDimensions: List<ReputationDimension> = emptyList(),
    val achievements: List<Triple<String, String, String>> = emptyList(),
    val backendHealth: BackendHealthSnapshot? = null,
    val isCheckingHealth: Boolean = false,
    val privacySettings: UserPrivacySettingsDoc = UserPrivacySettingsDoc(),
    val registeredDevices: List<RegisteredDeviceDoc> = emptyList(),
    val usernameAvailability: UsernameAvailability = UsernameAvailability.IDLE,
    val peopleSearchResults: List<PublicProfileDoc> = emptyList(),
    val isSearchingPeople: Boolean = false,
    val peopleSearchNote: String? = null,
    val contactMatches: List<PublicProfileDoc> = emptyList(),
    val isMatchingContacts: Boolean = false,
    val contactMatchStatus: String? = null,
    val localReactions: Map<String, String> = emptyMap(),
    val localLikes: Set<String> = emptySet(),
    val localComments: Map<String, List<Pair<String, String>>> = emptyMap(),
    val localNotificationsRead: Set<String> = emptySet(),
    val seenStories: Set<String> = emptySet(),
    val lastReadTimestampsByConv: Map<String, Long> = emptyMap(),
    // --- Phase 4 Social Network, Explore, Stories, Drafts & Universal Search ---
    val followingEdges: List<FollowEdgeDoc> = emptyList(),
    val followerEdges: List<FollowEdgeDoc> = emptyList(),
    val connectionEdges: List<ConnectionEdgeDoc> = emptyList(),
    val hiddenContentDocs: List<HiddenContentDoc> = emptyList(),
    val socialNotifications: List<SocialNotificationDoc> = emptyList(),
    val postDrafts: List<PostDraftEntity> = emptyList(),
    val authorizedFeedPosts: List<SharedPostDoc> = emptyList(),
    val authorizedStories: List<StoryDoc> = emptyList(),
    val activePostIdForDetail: String? = null,
    val activePostComments: List<PostCommentDoc> = emptyList(),
    val activePostPollVotes: List<PostPollVoteDoc> = emptyList(),
    val activeStoryIdForViewers: String? = null,
    val activeStoryViewers: List<StoryViewerDoc> = emptyList(),
    val userReactionsByPost: Map<String, String> = emptyMap(),
    val exploreMode: ExploreFeedMode = ExploreFeedMode.FOR_YOU,
    val exploreMyCampusOnly: Boolean = false,
    val exploreTopicFilter: String = "All",
    val exploreChronological: Boolean = false,
    val isFeedLoading: Boolean = false,
    val isFeedRefreshing: Boolean = false,
    val feedNextCursor: String? = null,
    val hasMoreFeed: Boolean = false,
    val feedError: String? = null,
    val isPublishingPost: Boolean = false,
    val publishStepLabel: String = "",
    val publishProgress: Float = 0f,
    val publishError: String? = null,
    val universalSearchResult: UniversalSearchResult = UniversalSearchResult(),
    val isSearchingUniversal: Boolean = false,
    val universalSearchError: String? = null,
    // --- Phase 5 Advanced Profiles, Academic Portfolio & Contribution-Based Reputation ---
    val myPortfolioItems: List<PortfolioItemDoc> = emptyList(),
    val myReputationSummary: ReputationSummaryDoc = ReputationSummaryDoc(),
    val myReputationEvents: List<ReputationEventDoc> = emptyList(),
    val activeOtherProfileBundle: AuthorizedProfileBundle? = null,
    val isLoadingOtherProfile: Boolean = false,
    val otherProfileError: String? = null,
    // --- Phase 6 Verified Campus & Institutional Ecosystem ---
    val institutions: List<InstitutionDoc> = emptyList(),
    val selectedHierarchyInstitutionId: String = "",
    val institutionCampuses: List<InstitutionHierarchyNodeDoc> = emptyList(),
    val institutionFaculties: List<InstitutionHierarchyNodeDoc> = emptyList(),
    val institutionDepartments: List<InstitutionHierarchyNodeDoc> = emptyList(),
    val institutionProgrammes: List<InstitutionHierarchyNodeDoc> = emptyList(),
    val institutionBatches: List<InstitutionHierarchyNodeDoc> = emptyList(),
    val myVerificationRequests: List<VerificationRequestDoc> = emptyList(),
    val officialAnnouncementDocs: List<OfficialAnnouncementDoc> = emptyList(),
    val campusCommunities: List<CommunityDoc> = emptyList(),
    val campusClubs: List<ClubDoc> = emptyList(),
    val campusEventDocs: List<EventDoc> = emptyList(),
    val activeEventRegistrations: List<EventRegistrationDoc> = emptyList(),
    val academicResourceDocs: List<AcademicResourceDoc> = emptyList(),
    val sharedAnonymousQuestions: List<AnonymousQuestionDoc> = emptyList(),
    val anonymousAnswersByQuestion: Map<String, List<AnonymousAnswerDoc>> = emptyMap(),
    val approvedFacultyProfiles: List<PublicProfileDoc> = emptyList(),
    val institutionVerificationRequests: List<VerificationRequestDoc> = emptyList(),
    val institutionMembers: List<InstitutionMemberDoc> = emptyList(),
    val institutionReports: List<InstitutionReportDoc> = emptyList(),
    // --- Phase 7 Career Hub & Collaboration Backend ---
    val opportunityDocs: List<OpportunityDoc> = emptyList(),
    val myOpportunityApplications: List<OpportunityApplicationDoc> = emptyList(),
    val opportunityApplicantsByOppId: Map<String, List<OpportunityApplicationDoc>> = emptyMap(),
    val placementDriveDocs: List<PlacementDriveDoc> = emptyList(),
    val placementApplicantsByDriveId: Map<String, List<PlacementApplicationDoc>> = emptyMap(),
    val verifiedAlumniProfiles: List<PublicProfileDoc> = emptyList(),
    val alumniNetworkingRequests: List<AlumniNetworkingRequestDoc> = emptyList(),
    val availableMentorProfiles: List<PublicProfileDoc> = emptyList(),
    val careerMentorshipRequests: List<CareerMentorshipRequestDoc> = emptyList(),
    val careerMentorshipSessions: List<CareerMentorshipSessionDoc> = emptyList(),
    val projectDocs: List<ProjectDoc> = emptyList(),
    val projectWorkspaces: Map<String, ProjectWorkspaceSnapshot> = emptyMap(),
    val sponsorProfiles: List<SponsorProfileDoc> = emptyList(),
    val sponsorshipProposalDocs: List<SponsorshipProposalDoc> = emptyList(),
    val savedCareerContent: List<SavedCareerContentDoc> = emptyList(),
) {
    val currentUid: String get() = currentUserId

    val isOfficialPublisher: Boolean
        get() = CampusDomainEngine.canPublishOfficial(
            approvedVerificationStatus = profile.approvedVerificationStatus,
            verifiedInstitutionId = profile.verifiedInstitutionId,
            targetInstitutionId = profile.verifiedInstitutionId,
            approvedRole = profile.approvedRole,
        )

    val isInstitutionAdmin: Boolean
        get() = CampusDomainEngine.canAccessInstitutionAdmin(
            approvedVerificationStatus = profile.approvedVerificationStatus,
            verifiedInstitutionId = profile.verifiedInstitutionId,
            targetInstitutionId = profile.verifiedInstitutionId,
            approvedRole = profile.approvedRole,
        )
    val customFolders: List<String>
        get() = records.filter { it.recordType == RecordTypes.CUSTOM_FOLDER }.map { it.title }

    val allFolders: List<String>
        get() = (CollTalkTaxonomy.defaultFolders + customFolders).distinct()

    val savedTargetIds: Set<String>
        get() = records.filter { it.recordType == RecordTypes.SAVED }.map { it.targetId }.toSet()

    val registeredEventIds: Set<String>
        get() = records.filter { it.recordType == RecordTypes.EVENT_REGISTRATION }.map { it.targetId }.toSet()

    val appliedOpportunityIds: Set<String>
        get() = records.filter { it.recordType == RecordTypes.OPPORTUNITY_APPLICATION }.map { it.targetId }.toSet()

    val appliedProjectIds: Set<String>
        get() = records.filter { it.recordType == RecordTypes.PROJECT_APPLICATION }.map { it.targetId }.toSet()

    val joinedCommunityIds: Set<String>
        get() = records.filter { it.recordType == RecordTypes.COMMUNITY_MEMBERSHIP }.map { it.targetId }.toSet()

    val mentorshipRequests: List<UserRecordDoc>
        get() = records.filter { it.recordType == RecordTypes.MENTORSHIP_REQUEST }

    val sponsorshipProposals: List<UserRecordDoc>
        get() = records.filter { it.recordType == RecordTypes.SPONSORSHIP_PROPOSAL }

    val anonymousQuestions: List<AnonymousQuestionItem>
        get() = records.filter { it.recordType == RecordTypes.ANONYMOUS_QUESTION }.map { rec ->
            AnonymousQuestionItem(
                id = rec.id,
                category = rec.category.ifBlank { "Academic Difficulties" },
                title = rec.title,
                body = rec.notes.ifBlank { rec.subtitle },
                timeAgo = formatShortTime(rec.createdAt?.toDate()),
                answers = emptyList(),
                helpfulCount = 0,
                origin = DataOrigin.CONNECTED_CLOUD
            )
        }

    val conversations: List<ConversationItem>
        get() {
            val metaByTarget = records
                .filter { it.recordType == RecordTypes.CHAT_META }
                .associateBy { it.targetId }

            val usersByUid = discoverableUsers.associateBy { it.uid }

            val realConversations = sharedConversations
                .filter { conv ->
                    if (conv.type == "direct") {
                        val peerUid = conv.memberIds.firstOrNull { it != currentUserId }
                        peerUid == null || peerUid !in blockedUserIds
                    } else true
                }
                .map { doc ->
                    val convId = doc.conversationId.ifBlank { doc.id }
                    val peerUid = if (doc.type == "direct") doc.memberIds.firstOrNull { it != currentUserId }.orEmpty() else ""
                    val peerProfile = peerUid.takeIf { it.isNotBlank() }?.let { usersByUid[it] }
                    val displayTitle = when {
                        peerProfile != null -> peerProfile.displayName.ifBlank { "@${peerProfile.username}" }
                        doc.title.isNotBlank() -> doc.title
                        else -> "CollTalk Chat"
                    }
                    val kind = when (doc.type) {
                        "direct" -> ChatKind.PERSONAL
                        "channel" -> ChatKind.CHANNEL
                        "community" -> ChatKind.COMMUNITY
                        else -> ChatKind.GROUP
                    }
                    val senderPrefix = when {
                        doc.lastMessageSenderId == currentUserId -> "You"
                        doc.lastMessageSenderId.isNotBlank() -> usersByUid[doc.lastMessageSenderId]?.displayName?.substringBefore(" ").orEmpty()
                        else -> ""
                    }
                    val lastMsgMs = (doc.lastMessageAt ?: doc.updatedAt)?.toDate()?.time ?: 0L
                    val meta = metaByTarget[convId]
                    val statusFlags = meta?.status.orEmpty().split(",").toSet()
                    val customAssignedFolders = meta?.category.orEmpty()
                        .split(",")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }

                    val defaultFolderTags = buildList {
                        when (kind) {
                            ChatKind.PERSONAL -> add("Personal")
                            ChatKind.GROUP -> add("Groups")
                            ChatKind.CAMPUS_LOUNGE -> add("Campus")
                            ChatKind.COMMUNITY -> add("Communities")
                            ChatKind.CHANNEL -> add("Channels")
                        }
                        if (doc.institutionId.isNotBlank() && kind != ChatKind.PERSONAL) {
                            add("Campus")
                        }
                        addAll(customAssignedFolders)
                    }.distinct()

                    val isActiveConv = activeConversationId == convId
                    val memberRecord = if (isActiveConv) {
                        activeMembers.firstOrNull { it.uid == currentUserId }
                    } else null
                    val currentRole = memberRecord?.role ?: if (doc.createdBy == currentUserId) "owner" else {
                        if (kind == ChatKind.CHANNEL) "subscriber" else "member"
                    }
                    val isOfficialPublisher = profile.approvedVerificationStatus == "Verified" &&
                        doc.institutionId.isNotBlank() &&
                        profile.verifiedInstitutionId == doc.institutionId &&
                        profile.approvedRole in listOf("Institution Representative", "Placement Cell", "Faculty or Researcher")

                    val canPublish = kind != ChatKind.CHANNEL ||
                        currentRole in listOf("owner", "administrator", "moderator") ||
                        isOfficialPublisher

                    val typingText = if (isActiveConv) {
                        val activeTypers = activeReceipts
                            .map { it.toCursorSnapshot() }
                            .filter {
                                MessageDeliveryStateMachine.isTypingFresh(
                                    receipt = it,
                                    currentUid = currentUserId,
                                    nowMs = nowTickerMs
                                )
                            }
                        when {
                            activeTypers.isEmpty() -> null
                            kind == ChatKind.PERSONAL -> "typing..."
                            activeTypers.size == 1 -> {
                                val typerName = usersByUid[activeTypers.first().uid]?.displayName?.substringBefore(" ")
                                    ?: "Someone"
                                "$typerName is typing..."
                            }
                            else -> "${activeTypers.size} people are typing..."
                        }
                    } else null

                    val peerPresence = if (isActiveConv && peerUid.isNotBlank() && activePeerPresence?.uid == peerUid) {
                        activePeerPresence
                    } else null
                    val presenceLabel = if (peerPresence != null) {
                        MessageDeliveryStateMachine.formatPresenceLabel(
                            online = peerPresence.online,
                            visible = peerPresence.visible,
                            lastSeenAtMs = (peerPresence.lastSeenAt ?: peerPresence.updatedAt)?.toDate()?.time ?: 0L,
                            nowMs = nowTickerMs
                        )
                    } else ""

                    val persistedReadMs = meta?.notes?.toLongOrNull() ?: 0L
                    val localReadMs = lastReadTimestampsByConv[convId] ?: 0L
                    val effectiveReadMs = maxOf(persistedReadMs, localReadMs)
                    val hasUnreadIncoming = doc.lastMessageSenderId.isNotBlank() &&
                        doc.lastMessageSenderId != currentUserId &&
                        lastMsgMs > effectiveReadMs &&
                        !isActiveConv

                    val pinned = if (meta != null) "pinned" in statusFlags else false
                    val muted = if (meta != null) "muted" in statusFlags else false
                    val archived = if (meta != null) "archived" in statusFlags else false
                    val forceUnread = meta != null && "unread" in statusFlags
                    val readCleared = meta != null && "read" in statusFlags && !hasUnreadIncoming

                    val computedUnread = when {
                        forceUnread -> 1
                        readCleared -> 0
                        hasUnreadIncoming -> 1
                        else -> 0
                    }

                    val verification = when {
                        kind == ChatKind.CHANNEL && doc.institutionId.isNotBlank() -> VerificationTier.INSTITUTION
                        peerProfile?.approvedVerificationStatus == "Verified" -> VerificationTier.STUDENT
                        else -> VerificationTier.NONE
                    }

                    ConversationItem(
                        id = convId,
                        name = displayTitle,
                        avatarTag = when (kind) {
                            ChatKind.PERSONAL -> "person"
                            ChatKind.CHANNEL -> "school"
                            else -> "group"
                        },
                        avatarColorHex = when (kind) {
                            ChatKind.PERSONAL -> 0xFFEDE9FE
                            ChatKind.CHANNEL -> 0xFFCCFBF1
                            else -> 0xFFE0F2FE
                        },
                        kind = kind,
                        verification = verification,
                        lastSenderPrefix = senderPrefix,
                        lastPreview = doc.lastMessagePreview.ifBlank { "Start messaging" },
                        timestampLabel = formatShortTime((doc.lastMessageAt ?: doc.updatedAt)?.toDate()),
                        unreadCount = computedUnread,
                        pinned = pinned,
                        muted = muted,
                        archived = archived,
                        membersSummary = when (kind) {
                            ChatKind.PERSONAL -> peerProfile?.institution?.ifBlank { "Direct Message" } ?: "Direct Message"
                            ChatKind.CHANNEL -> "${doc.memberIds.size} subscribers · Official Channel"
                            else -> "${doc.memberIds.size} members"
                        },
                        typingIndicator = typingText,
                        pinnedMessage = doc.pinnedMessageText.takeIf { it.isNotBlank() },
                        folderTags = defaultFolderTags,
                        origin = DataOrigin.CONNECTED_CLOUD,
                        avatarUrl = if (kind == ChatKind.PERSONAL) {
                            peerProfile?.profileImageUrl.orEmpty()
                        } else {
                            doc.avatarUrl
                        },
                        peerUid = peerUid,
                        online = presenceLabel == "Online",
                        lastSeenLabel = presenceLabel,
                        isOfficialChannel = kind == ChatKind.CHANNEL,
                        canCurrentUserPublish = canPublish,
                        currentUserRole = currentRole,
                        memberIds = doc.memberIds,
                        description = doc.description,
                        pinnedMessageId = doc.pinnedMessageId,
                        lastMessageAtMs = lastMsgMs,
                        allowMemberInvites = doc.allowMemberInvites,
                        discussionEnabled = doc.discussionEnabled
                    )
                }

            return realConversations.sortedWith(
                compareByDescending<ConversationItem> { it.pinned }
                    .thenByDescending { it.lastMessageAtMs }
            )
        }

    // Authoritative Phase 4 social relationship sets
    val followingUids: Set<String>
        get() = followingEdges.filter { it.status == "active" }.map { it.followingUid }.toSet()

    val pendingOutgoingFollowUids: Set<String>
        get() = followingEdges.filter { it.status == "pending" }.map { it.followingUid }.toSet()

    val followerUids: Set<String>
        get() = followerEdges.filter { it.status == "active" }.map { it.followerUid }.toSet()

    val incomingFollowRequestUids: Set<String>
        get() = followerEdges.filter { it.status == "pending" }.map { it.followerUid }.toSet()

    val acceptedConnectionUids: Set<String>
        get() = connectionEdges
            .filter { it.status == "accepted" }
            .mapNotNull { edge -> edge.participantIds.firstOrNull { it != currentUserId } }
            .toSet()

    val incomingConnectionRequestUids: Set<String>
        get() = connectionEdges
            .filter { it.status == "pending" && it.requesterUid != currentUserId }
            .mapNotNull { edge -> edge.participantIds.firstOrNull { it != currentUserId } }
            .toSet()

    val pendingOutgoingConnectionUids: Set<String>
        get() = connectionEdges
            .filter { it.status == "pending" && it.requesterUid == currentUserId }
            .mapNotNull { edge -> edge.participantIds.firstOrNull { it != currentUserId } }
            .toSet()

    val hiddenPostIds: Set<String>
        get() = hiddenContentDocs
            .filter { it.targetType in listOf("post", "video") }
            .map { it.targetId }
            .toSet()

    val mutedTopics: Set<String>
        get() = hiddenContentDocs
            .filter { it.targetType == "topic" }
            .map { it.targetId }
            .toSet()

    val exploreFeed: List<ExploreItem>
        get() {
            val combinedPosts = (authorizedFeedPosts + sharedPosts)
                .associateBy { it.id }
                .values
                .filter { it.moderationStatus == "active" && it.authorId !in blockedUserIds && it.id !in hiddenPostIds }

            if (combinedPosts.isEmpty()) return emptyList()

            val savedCategories = records
                .filter { it.recordType == RecordTypes.SAVED }
                .map { it.category }
                .filter { it.isNotBlank() }
                .toSet()

            val criteria = RecommendationCriteria(
                viewerUid = currentUserId,
                viewerInstitution = profile.institution,
                viewerInstitutionId = profile.verifiedInstitutionId.ifBlank { profile.institutionId },
                interests = profile.interests.toSet(),
                skills = profile.skills.toSet(),
                followedUids = followingUids,
                acceptedConnectionUids = acceptedConnectionUids,
                memberCommunityIds = joinedCommunityIds,
                savedCategories = savedCategories,
                blockedUids = blockedUserIds,
                hiddenPostIds = hiddenPostIds,
                mutedTopics = mutedTopics
            )

            val rankables = combinedPosts.map { post ->
                RankablePost(
                    id = post.id,
                    authorId = post.authorId,
                    authorName = post.authorName,
                    institution = post.institution,
                    institutionId = post.institutionId,
                    communityId = post.communityId,
                    category = post.category,
                    topics = post.topics,
                    skills = post.skills,
                    visibility = post.visibility,
                    createdAtMs = post.createdAt?.toDate()?.time ?: 0L,
                    reactionCount = post.reactionCount.toInt(),
                    commentCount = post.commentCount.toInt()
                )
            }

            val effectiveMode = if (exploreMode == ExploreFeedMode.SHORT_VIDEO) "discover" else exploreMode.wireValue
            val ranked = SocialRecommendationEngine.rankAndExplain(
                posts = rankables,
                criteria = criteria,
                mode = effectiveMode,
                myCampusOnly = exploreMyCampusOnly,
                topicFilter = exploreTopicFilter,
                chronological = exploreChronological
            )
            val postById = combinedPosts.associateBy { it.id }
            val usersByUid = discoverableUsers.associateBy { it.uid }

            return ranked.mapNotNull { result ->
                val post = postById[result.postId] ?: return@mapNotNull null
                if (exploreMode == ExploreFeedMode.SHORT_VIDEO &&
                    post.mediaType != "video" &&
                    post.contentType != "video"
                ) {
                    return@mapNotNull null
                }

                val isDetailPost = activePostIdForDetail == post.id
                val detailedComments = if (isDetailPost) {
                    activePostComments.map { c ->
                        UiPostComment(
                            id = c.id,
                            authorId = c.authorId,
                            authorName = c.authorName.ifBlank { "Member" },
                            text = c.text,
                            timeAgo = formatShortTime(c.createdAt?.toDate()),
                            parentCommentId = c.parentCommentId,
                            replyToAuthorName = c.replyToAuthorName,
                            createdAtMs = c.createdAt?.toDate()?.time ?: 0L
                        )
                    }
                } else emptyList()

                val pollVoteCounts = if (isDetailPost) {
                    activePostPollVotes.groupingBy { it.optionIndex }.eachCount()
                } else emptyMap()
                val userVoteIdx = if (isDetailPost) {
                    activePostPollVotes.firstOrNull { it.voterUid == currentUserId || it.id == currentUserId }?.optionIndex
                } else null

                val urls = post.mediaUrls.ifEmpty { listOfNotNull(post.mediaUrl.takeIf { it.isNotBlank() }) }
                val paths = post.mediaStoragePaths.ifEmpty { listOfNotNull(post.mediaStoragePath.takeIf { it.isNotBlank() }) }
                val badge = when {
                    post.mediaType == "video" || post.contentType == "video" -> "VIDEO"
                    post.pollOptions.size >= 2 || post.contentType == "poll" -> "POLL"
                    post.contentType == "question" -> "QUESTION"
                    urls.size > 1 || paths.size > 1 || post.mediaType == "multi_image" -> "MULTI"
                    post.category == "Projects" || post.contentType == "project" -> "PROJECT"
                    post.contentType == "research" -> "RESEARCH"
                    post.contentType == "achievement" -> "ACHIEVEMENT"
                    else -> ""
                }
                val authorProfile = usersByUid[post.authorId]
                val verification = when {
                    authorProfile?.approvedVerificationStatus == "Verified" -> VerificationTier.STUDENT
                    else -> VerificationTier.NONE
                }
                val userReaction = userReactionsByPost[post.id] ?: if (post.id in localLikes) "like" else null
                val reason = post.recommendationReason.ifBlank { result.explanation }

                ExploreItem(
                    id = post.id,
                    authorName = post.authorName.ifBlank { authorProfile?.displayName?.ifBlank { "CollTalk Member" } ?: "CollTalk Member" },
                    authorHandle = post.authorHandle.ifBlank { authorProfile?.username.orEmpty() },
                    institution = post.institution.ifBlank { authorProfile?.institution.orEmpty() },
                    verification = verification,
                    category = post.category,
                    caption = post.caption,
                    timeAgo = formatShortTime(post.createdAt?.toDate()),
                    visual = mapMediaKey(post.mediaKey),
                    mediaBadge = badge,
                    likesCount = post.reactionCount.toInt(),
                    comments = detailedComments.map { it.authorName to it.text }.ifEmpty { localComments[post.id].orEmpty() },
                    repoLink = post.repoLink,
                    skills = post.skills,
                    linkedProjectId = post.linkedProjectId.takeIf { it.isNotBlank() },
                    linkedEventId = post.linkedEventId.takeIf { it.isNotBlank() },
                    origin = DataOrigin.CONNECTED_CLOUD,
                    authorId = post.authorId,
                    institutionId = post.institutionId,
                    communityId = post.communityId,
                    contentType = post.contentType,
                    visibility = post.visibility,
                    mediaType = post.mediaType,
                    mediaUrls = urls,
                    mediaStoragePaths = paths,
                    thumbnailUrl = post.thumbnailUrl,
                    thumbnailStoragePath = post.thumbnailStoragePath,
                    topics = post.topics,
                    pollOptions = post.pollOptions,
                    pollVoteCounts = pollVoteCounts,
                    userPollVoteIndex = userVoteIdx,
                    userReactionType = userReaction,
                    recommendationReason = reason,
                    commentCount = maxOf(post.commentCount.toInt(), detailedComments.size),
                    createdAtMs = post.createdAt?.toDate()?.time ?: 0L,
                    detailedComments = detailedComments
                )
            }
        }

    val activeStories: List<StoryItem>
        get() {
            val nowMs = System.currentTimeMillis()
            return authorizedStories
                .filter { story ->
                    story.authorId !in blockedUserIds &&
                        StoryExpiryPolicy.isStoryActive(story.expiresAt?.toDate()?.time ?: 0L, nowMs)
                }
                .map { doc ->
                    val expiresMs = doc.expiresAt?.toDate()?.time ?: 0L
                    StoryItem(
                        id = doc.id,
                        authorName = doc.authorName.ifBlank { "CollTalk Member" },
                        clubOrDept = doc.institution.ifBlank { "CollTalk" },
                        caption = doc.caption,
                        timeAgo = StoryExpiryPolicy.remainingTimeLabel(expiresMs, nowMs),
                        visual = MediaVisualType.PHOTO_HACKATHON,
                        seen = doc.id in seenStories,
                        authorId = doc.authorId,
                        mediaUrl = doc.mediaUrl,
                        mediaStoragePath = doc.mediaStoragePath,
                        thumbnailUrl = doc.thumbnailUrl,
                        thumbnailStoragePath = doc.thumbnailStoragePath,
                        mediaType = doc.mediaType,
                        visibility = doc.visibility,
                        expiresAtMs = expiresMs,
                        createdAtMs = doc.createdAt?.toDate()?.time ?: 0L,
                        viewersCount = if (activeStoryIdForViewers == doc.id) activeStoryViewers.size else 0
                    )
                }
        }

    val liveNotifications: List<AppNotificationItem>
        get() = socialNotifications
            .filter { it.actorUid !in blockedUserIds }
            .map { doc ->
                val targetTab = when (doc.targetType) {
                    "post", "story" -> MainTab.EXPLORE
                    "user", "follow", "connection" -> MainTab.PROFILE
                    "conversation" -> MainTab.CHATS
                    else -> MainTab.EXPLORE
                }
                AppNotificationItem(
                    id = doc.id,
                    category = doc.category.ifBlank { "Social" },
                    title = doc.title.ifBlank { "CollTalk Activity" },
                    body = doc.body,
                    timeAgo = formatShortTime(doc.createdAt?.toDate()),
                    unread = !doc.read && doc.id !in localNotificationsRead,
                    targetTab = targetTab,
                    targetId = doc.targetId.takeIf { it.isNotBlank() }
                )
            }

    val unreadNotificationCount: Int
        get() = liveNotifications.count { it.unread }

    val realProjectsCount: Int
        get() = myPortfolioItems.count { PortfolioItemType.fromWireKey(it.itemType).isProjectMetric } +
            projects.count { it.ownerName == profile.fullName && profile.fullName.isNotBlank() }

    val realContributionsCount: Int
        get() = myReputationSummary.contributionCount

    val realPostsCount: Int
        get() = (authorizedFeedPosts + sharedPosts).distinctBy { it.id }.count { it.authorId == currentUserId }

    val realFollowersCount: Int
        get() = followerUids.size

    val realFollowingCount: Int
        get() = followingUids.size

    val realConnectionsCount: Int
        get() = acceptedConnectionUids.size
}

private fun formatShortTime(date: Date?): String {
    if (date == null) return "Just now"
    return SimpleDateFormat("h:mm a", Locale.getDefault()).format(date)
}

private fun mapMediaKey(key: String): MediaVisualType = when (key.lowercase()) {
    "robotics" -> MediaVisualType.PHOTO_ROBOTICS
    "terravue" -> MediaVisualType.PHOTO_TERRAVUE
    "library" -> MediaVisualType.PHOTO_LIBRARY
    "debris" -> MediaVisualType.ART_DEBRIS_ORBIT
    "fest" -> MediaVisualType.ART_CAMPUS_FEST
    else -> MediaVisualType.PHOTO_HACKATHON
}

@OptIn(ExperimentalCoroutinesApi::class)
class CollTalkViewModel(
    private val repository: CollTalkRepository,
    private val currentUserId: String,
    private val userDisplayName: String?,
    private val userEmail: String?,
    private val storageRepository: StorageRepository = StorageRepository(),
    private val appContext: Context? = null,
    private val socialRepository: SocialNetworkRepository? = appContext?.let {
        SocialNetworkRepository(it, storageRepository)
    },
    private val profilePortfolioRepository: ProfilePortfolioRepository? = appContext?.let {
        ProfilePortfolioRepository(it)
    },
    private val campusRepository: CampusEcosystemRepository? = appContext?.let {
        CampusEcosystemRepository(it)
    },
    private val careerRepository: CareerHubRepository? = appContext?.let {
        CareerHubRepository(it, storageRepository)
    },
) : ViewModel() {

    val storageRepo: StorageRepository get() = storageRepository

    private val localDb: MessagingLocalDb? = appContext?.let { MessagingLocalDb.getInstance(it) }
    private val messagingDao = localDb?.messagingDao()
    private val postDraftDao = localDb?.postDraftDao()

    private val _localState = MutableStateFlow(CollTalkUiState(currentUserId = currentUserId))
    private val _activeConversationId = MutableStateFlow<String?>(null)
    private val _activePostIdForDetail = MutableStateFlow<String?>(null)
    private val _activeStoryIdForViewers = MutableStateFlow<String?>(null)
    private val _syncGeneration = MutableStateFlow(0)

    private val activeUploadTasks = mutableMapOf<String, UploadTask>()
    private val deliveredAckMemo = mutableMapOf<String, Long>()
    private val lastReadAckMemo = mutableMapOf<String, Long>()
    private val deliveryStateHighWatermark = mutableMapOf<String, MessageDeliveryState>()

    private var typingClearJob: Job? = null
    private var lastTypingSentMs: Long = 0L
    private var lastTypingConvId: String? = null
    private var connectivityCallback: ConnectivityManager.NetworkCallback? = null

    private val profileFlow: Flow<UserProfileDoc?> = _syncGeneration.flatMapLatest {
        repository.observeProfile(currentUserId)
            .catch { error ->
                handleStreamError("profile", error)
                emit(null)
            }
    }

    private val discoverableFlow: Flow<List<PublicProfileDoc>> = _syncGeneration.flatMapLatest {
        repository.observeDiscoverableProfiles()
            .catch { error ->
                handleStreamError("publicProfiles", error)
                emit(emptyList())
            }
    }

    private val blockedFlow: Flow<List<BlockedUserDoc>> = _syncGeneration.flatMapLatest {
        repository.observeBlockedUsers(currentUserId)
            .catch { error ->
                handleStreamError("blocks", error)
                emit(emptyList())
            }
    }

    private val conversationsFlow: Flow<List<ConversationDoc>> = _syncGeneration.flatMapLatest {
        repository.observeSharedConversations(currentUserId)
            .catch { error ->
                handleStreamError("conversations", error)
                emit(emptyList())
            }
    }

    private val activeMessagesFlow: Flow<List<SharedMessageDoc>> = combine(
        _activeConversationId,
        _syncGeneration
    ) { convId, _ -> convId }
        .flatMapLatest { convId ->
            if (convId.isNullOrBlank()) {
                flowOf(emptyList())
            } else {
                repository.observeConversationMessages(convId, pageSize = 50L)
                    .catch { error ->
                        handleStreamError("messages", error)
                        emit(emptyList())
                    }
            }
        }

    private val activeReceiptsFlow: Flow<List<ConversationReceiptDoc>> = combine(
        _activeConversationId,
        _syncGeneration
    ) { convId, _ -> convId }
        .flatMapLatest { convId ->
            if (convId.isNullOrBlank()) {
                flowOf(emptyList())
            } else {
                repository.observeConversationReceipts(convId)
                    .catch { emit(emptyList()) }
            }
        }

    private val activeMembersFlow: Flow<List<ConversationMemberDoc>> = combine(
        _activeConversationId,
        _syncGeneration
    ) { convId, _ -> convId }
        .flatMapLatest { convId ->
            if (convId.isNullOrBlank()) {
                flowOf(emptyList())
            } else {
                repository.observeConversationMembers(convId)
                    .catch { emit(emptyList()) }
            }
        }

    private val activeJoinRequestsFlow: Flow<List<JoinRequestDoc>> = combine(
        _activeConversationId,
        _syncGeneration
    ) { convId, _ -> convId }
        .flatMapLatest { convId ->
            if (convId.isNullOrBlank()) {
                flowOf(emptyList())
            } else {
                repository.observeJoinRequests(convId)
                    .catch { emit(emptyList()) }
            }
        }

    private val activePeerPresenceFlow: Flow<PresenceDoc?> = combine(
        _activeConversationId,
        conversationsFlow
    ) { convId, convs ->
        val conv = convs.firstOrNull { (it.conversationId.ifBlank { it.id }) == convId }
        if (conv != null && conv.type == "direct") {
            conv.memberIds.firstOrNull { it != currentUserId }
        } else null
    }.distinctUntilChanged()
        .flatMapLatest { peerUid ->
            if (peerUid.isNullOrBlank()) {
                flowOf(null)
            } else {
                repository.observePresence(peerUid).catch { emit(null) }
            }
        }

    private val activeOutboxFlow: Flow<List<OutgoingMessageEntity>> = _activeConversationId
        .flatMapLatest { convId ->
            val dao = messagingDao
            if (convId.isNullOrBlank() || dao == null) {
                flowOf(emptyList())
            } else {
                dao.observeOutboxForConversation(currentUserId, convId).catch { emit(emptyList()) }
            }
        }

    private val activeDeletedForSelfFlow: Flow<Set<String>> = _activeConversationId
        .flatMapLatest { convId ->
            val dao = messagingDao
            if (convId.isNullOrBlank() || dao == null) {
                flowOf(emptySet())
            } else {
                dao.observeDeletedForSelfIds(currentUserId, convId)
                    .map { it.toSet() }
                    .catch { emit(emptySet()) }
            }
        }

    private val postsFlow: Flow<List<SharedPostDoc>> = _syncGeneration.flatMapLatest {
        repository.observeSharedPosts()
            .catch { error ->
                handleStreamError("posts", error)
                emit(emptyList())
            }
    }

    private val recordsFlow: Flow<List<UserRecordDoc>> = _syncGeneration.flatMapLatest {
        repository.observeRecords(currentUserId)
            .catch { error ->
                handleStreamError("records", error)
                emit(emptyList())
            }
    }

    private val privacySettingsFlow: Flow<UserPrivacySettingsDoc> = _syncGeneration.flatMapLatest {
        repository.observePrivacySettings(currentUserId)
    }

    private val registeredDevicesFlow: Flow<List<RegisteredDeviceDoc>> = _syncGeneration.flatMapLatest {
        repository.observeRegisteredDevices(currentUserId)
    }

    private val followingFlow: Flow<List<FollowEdgeDoc>> = _syncGeneration.flatMapLatest {
        socialRepository?.observeFollowingEdges(currentUserId) ?: flowOf(emptyList())
    }

    private val followersFlow: Flow<List<FollowEdgeDoc>> = _syncGeneration.flatMapLatest {
        socialRepository?.observeFollowerEdges(currentUserId) ?: flowOf(emptyList())
    }

    private val connectionsFlow: Flow<List<ConnectionEdgeDoc>> = _syncGeneration.flatMapLatest {
        socialRepository?.observeConnections(currentUserId) ?: flowOf(emptyList())
    }

    private val hiddenContentFlow: Flow<List<HiddenContentDoc>> = _syncGeneration.flatMapLatest {
        socialRepository?.observeHiddenContent(currentUserId) ?: flowOf(emptyList())
    }

    private val socialNotificationsFlow: Flow<List<SocialNotificationDoc>> = _syncGeneration.flatMapLatest {
        socialRepository?.observeUserNotifications(currentUserId) ?: flowOf(emptyList())
    }

    private val postDraftsFlow: Flow<List<PostDraftEntity>> = _syncGeneration.flatMapLatest {
        postDraftDao?.observeDrafts(currentUserId)?.catch { emit(emptyList()) } ?: flowOf(emptyList())
    }

    private val activePostCommentsFlow: Flow<List<PostCommentDoc>> = _activePostIdForDetail
        .flatMapLatest { postId ->
            if (postId.isNullOrBlank() || socialRepository == null) {
                flowOf(emptyList())
            } else {
                socialRepository.observePostComments(postId)
            }
        }

    private val activePostPollVotesFlow: Flow<List<PostPollVoteDoc>> = _activePostIdForDetail
        .flatMapLatest { postId ->
            if (postId.isNullOrBlank() || socialRepository == null) {
                flowOf(emptyList())
            } else {
                socialRepository.observePostPollVotes(postId)
            }
        }

    private val activeStoryViewersFlow: Flow<List<StoryViewerDoc>> = _activeStoryIdForViewers
        .flatMapLatest { storyId ->
            if (storyId.isNullOrBlank() || socialRepository == null) {
                flowOf(emptyList())
            } else {
                socialRepository.observeStoryViewers(storyId)
            }
        }

    private val socialGraphFlow = combine(
        followingFlow,
        followersFlow,
        connectionsFlow,
        hiddenContentFlow,
        socialNotificationsFlow
    ) { following, followers, connections, hidden, notifs ->
        SocialGraphBundle(following, followers, connections, hidden, notifs)
    }

    private val socialDetailFlow = combine(
        postDraftsFlow,
        activePostCommentsFlow,
        activePostPollVotesFlow,
        activeStoryViewersFlow
    ) { drafts, comments, pollVotes, viewers ->
        SocialDetailBundle(drafts, comments, pollVotes, viewers)
    }

    private val secondaryAccountFlow = combine(
        recordsFlow,
        privacySettingsFlow,
        registeredDevicesFlow,
        socialGraphFlow,
        socialDetailFlow
    ) { records, privacy, devices, socialGraph, socialDetail ->
        SecondaryAccountBundle(records, privacy, devices, socialGraph, socialDetail)
    }

    private val activeConversationMetaFlow = combine(
        activeMembersFlow,
        activeJoinRequestsFlow,
        activePeerPresenceFlow,
        activeOutboxFlow,
        activeDeletedForSelfFlow
    ) { members, joinRequests, peerPresence, outbox, deletedSelf ->
        ActiveConversationMetaBundle(members, joinRequests, peerPresence, outbox, deletedSelf)
    }

    private val primaryCloudFlow = combine(
        profileFlow,
        discoverableFlow,
        blockedFlow,
        conversationsFlow,
        postsFlow
    ) { profile, users, blocks, convs, posts ->
        PrimaryCloudBundle(profile, users, blocks.map { it.blockedUid }.toSet(), convs, posts)
    }

    private val activeRealtimeFlow = combine(
        activeMessagesFlow,
        activeReceiptsFlow,
        activeConversationMetaFlow
    ) { msgs, receipts, meta ->
        ActiveRealtimeBundle(msgs, receipts, meta)
    }

    private val myPortfolioFlow: Flow<List<PortfolioItemDoc>> = _syncGeneration.flatMapLatest {
        profilePortfolioRepository?.observeMyPortfolioItems(currentUserId) ?: flowOf(emptyList())
    }

    private val myReputationSummaryFlow: Flow<ReputationSummaryDoc> = _syncGeneration.flatMapLatest {
        profilePortfolioRepository?.observeMyReputationSummary(currentUserId)
            ?: flowOf(ReputationSummaryDoc(id = currentUserId, userId = currentUserId))
    }

    private val myReputationEventsFlow: Flow<List<ReputationEventDoc>> = _syncGeneration.flatMapLatest {
        profilePortfolioRepository?.observeMyReputationEvents(currentUserId) ?: flowOf(emptyList())
    }

    private val profilePortfolioFlow = combine(
        myPortfolioFlow,
        myReputationSummaryFlow,
        myReputationEventsFlow
    ) { items, repSummary, repEvents ->
        ProfilePortfolioBundle(items, repSummary, repEvents)
    }

    val uiState: StateFlow<CollTalkUiState> = combine(
        primaryCloudFlow,
        activeRealtimeFlow,
        secondaryAccountFlow,
        profilePortfolioFlow,
        _localState
    ) { primary, realtime, secondary, portfolioBundle, local ->
        val resolvedProfile = primary.profile ?: local.profile.copy(
            userId = currentUserId,
            fullName = userDisplayName?.trim()?.takeIf { it.isNotBlank() } ?: local.profile.fullName
        )
        local.copy(
            isLoading = false,
            currentUserId = currentUserId,
            profile = resolvedProfile,
            discoverableUsers = primary.users.filter { it.uid !in primary.blockedUids },
            blockedUserIds = primary.blockedUids,
            sharedConversations = primary.conversations,
            activeConversationId = _activeConversationId.value,
            activeSharedMessages = realtime.messages,
            activeReceipts = realtime.receipts,
            activeMembers = realtime.meta.members,
            activeJoinRequests = realtime.meta.joinRequests,
            activePeerPresence = realtime.meta.peerPresence,
            activeOutbox = realtime.meta.outbox,
            deletedForSelfIds = local.deletedForSelfIds + realtime.meta.deletedForSelfIds,
            sharedPosts = primary.posts,
            records = secondary.records,
            privacySettings = secondary.privacy,
            registeredDevices = secondary.devices,
            followingEdges = secondary.socialGraph.following,
            followerEdges = secondary.socialGraph.followers,
            connectionEdges = secondary.socialGraph.connections,
            hiddenContentDocs = secondary.socialGraph.hidden,
            socialNotifications = secondary.socialGraph.notifications,
            postDrafts = secondary.socialDetail.drafts,
            activePostIdForDetail = _activePostIdForDetail.value,
            activePostComments = secondary.socialDetail.comments,
            activePostPollVotes = secondary.socialDetail.pollVotes,
            activeStoryIdForViewers = _activeStoryIdForViewers.value,
            activeStoryViewers = secondary.socialDetail.storyViewers,
            myPortfolioItems = portfolioBundle.items,
            myReputationSummary = portfolioBundle.reputationSummary,
            myReputationEvents = portfolioBundle.reputationEvents
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = CollTalkUiState(isLoading = true, currentUserId = currentUserId)
    )

    init {
        initializeAccount()
        purgeOtherAccountCaches()
        registerConnectivityAutoFlush()
        observeBackgroundDeliveryAndCache()
        observeActiveReadCursorAndCache()
        startTypingFreshnessTicker()
        refreshExploreFeed(reset = true)
        refreshStories()
        observePhase6CampusEcosystem()
        observePhase7CareerHub()
    }

    private fun purgeOtherAccountCaches() {
        viewModelScope.launch {
            runCatching { localDb?.purgeOtherAccounts(currentUserId) }
        }
    }

    private fun registerConnectivityAutoFlush() {
        val ctx = appContext ?: return
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val caps = cm.getNetworkCapabilities(network)
                if (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true) {
                    flushPendingOutbox()
                }
            }
        }
        connectivityCallback = cb
        runCatching { cm.registerDefaultNetworkCallback(cb) }
    }

    /**
     * Caches authorized conversation summaries into Room and sends honest recipient delivery
     * cursor acknowledgements whenever new incoming messages sync to this device — even while
     * the conversation screen is closed.
     */
    private fun observeBackgroundDeliveryAndCache() {
        viewModelScope.launch {
            conversationsFlow.collect { convs ->
                val dao = messagingDao
                if (dao != null) {
                    val entities = convs.map { doc ->
                        val convId = doc.conversationId.ifBlank { doc.id }
                        CachedConversationEntity(
                            cacheKey = "$currentUserId:$convId",
                            ownerUid = currentUserId,
                            conversationId = convId,
                            type = doc.type,
                            title = doc.title,
                            avatarUrl = doc.avatarUrl,
                            lastMessagePreview = doc.lastMessagePreview,
                            lastMessageSenderId = doc.lastMessageSenderId,
                            lastMessageAtMs = (doc.lastMessageAt ?: doc.updatedAt)?.toDate()?.time ?: 0L,
                            memberCount = doc.memberIds.size,
                            pinnedMessageText = doc.pinnedMessageText
                        )
                    }
                    runCatching { dao.upsertCachedConversations(entities) }
                }

                // Acknowledge real recipient delivery for incoming messages on this device
                convs.forEach { conv ->
                    val convId = conv.conversationId.ifBlank { conv.id }
                    val lastMs = conv.lastMessageAt?.toDate()?.time ?: 0L
                    if (conv.lastMessageSenderId.isNotBlank() &&
                        conv.lastMessageSenderId != currentUserId &&
                        lastMs > (deliveredAckMemo[convId] ?: 0L)
                    ) {
                        deliveredAckMemo[convId] = lastMs
                        launch {
                            repository.acknowledgeDeliveredCursor(
                                conversationId = convId,
                                messageId = "sync_$lastMs",
                                messageTimestamp = conv.lastMessageAt
                            )
                        }
                    }
                }
            }
        }
    }

    /**
     * Caches active conversation messages into Room and advances the recipient's read cursor
     * ONLY while the conversation is actively open and visible, respecting `readReceiptsEnabled`.
     */
    private fun observeActiveReadCursorAndCache() {
        viewModelScope.launch {
            activeMessagesFlow.collect { msgs ->
                val convId = _activeConversationId.value ?: return@collect
                if (msgs.isEmpty()) return@collect

                val dao = messagingDao
                if (dao != null) {
                    val entities = msgs.map { doc ->
                        val existing = runCatching { dao.getCachedMessage(currentUserId, convId, doc.id) }.getOrNull()
                        CachedMessageEntity(
                            cacheKey = "$currentUserId:$convId:${doc.id}",
                            ownerUid = currentUserId,
                            messageId = doc.id,
                            conversationId = convId,
                            senderId = doc.senderId,
                            senderName = "",
                            text = doc.text,
                            messageType = doc.messageType,
                            clientMessageId = doc.clientMessageId.ifBlank { doc.id },
                            replyToMessageId = doc.replyToMessageId,
                            replyToPreview = doc.replyToPreview,
                            attachmentStoragePath = doc.attachmentStoragePath,
                            attachmentUrl = doc.attachmentUrl,
                            attachmentTitle = doc.attachmentTitle,
                            attachmentSubtitle = doc.attachmentSubtitle,
                            attachmentRefId = doc.attachmentRefId,
                            attachmentMimeType = doc.attachmentMimeType,
                            attachmentDurationMs = doc.attachmentDurationMs,
                            deleted = doc.deleted,
                            deletedForSelf = existing?.deletedForSelf ?: false,
                            editedAtMs = doc.editedAt?.toDate()?.time ?: 0L,
                            createdAtMs = doc.createdAt?.toDate()?.time ?: 0L,
                            reactionsEncoded = doc.reactions.entries.joinToString(";") { "${it.key}=${it.value}" },
                            deliveryState = existing?.deliveryState ?: MessageDeliveryState.SENT.name
                        )
                    }
                    runCatching { dao.upsertCachedMessages(entities) }
                }

                // Only acknowledge read for messages authored by another participant
                val latestIncoming = msgs.lastOrNull { it.senderId.isNotBlank() && it.senderId != currentUserId && it.createdAt != null }
                if (latestIncoming != null) {
                    val tsMs = latestIncoming.createdAt?.toDate()?.time ?: 0L
                    if (tsMs > (lastReadAckMemo[convId] ?: 0L)) {
                        lastReadAckMemo[convId] = tsMs
                        _localState.update {
                            it.copy(lastReadTimestampsByConv = it.lastReadTimestampsByConv + (convId to tsMs))
                        }
                        val readReceiptsEnabled = uiState.value.privacySettings.readReceiptsEnabled
                        launch {
                            repository.acknowledgeReadCursor(
                                conversationId = convId,
                                messageId = latestIncoming.id,
                                messageTimestamp = latestIncoming.createdAt,
                                readReceiptsEnabled = readReceiptsEnabled
                            )
                        }
                    }
                }
            }
        }
    }

    /** Periodic ticker so stale typing indicators (>6s) and presence timestamps expire cleanly. */
    private fun startTypingFreshnessTicker() {
        viewModelScope.launch {
            while (true) {
                delay(3_000L)
                if (_activeConversationId.value != null) {
                    _localState.update { it.copy(nowTickerMs = System.currentTimeMillis()) }
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        connectivityCallback?.let { cb ->
            val cm = appContext?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            runCatching { cm?.unregisterNetworkCallback(cb) }
        }
        connectivityCallback = null
    }

    /** Strictly purges Room local cache, temporary private media downloads, and marks presence offline on sign out. */
    suspend fun clearLocalSessionCacheOnLogout() {
        runCatching {
            val prevConv = lastTypingConvId
            if (!prevConv.isNullOrBlank()) {
                repository.setTypingState(prevConv, false)
            }
            repository.updatePresence(online = false, visible = false)
        }
        activeUploadTasks.values.forEach { runCatching { it.cancel() } }
        activeUploadTasks.clear()
        runCatching { localDb?.purgeAllUserData() }
        appContext?.let { storageRepository.clearCachedDownloads(it) }
    }

    fun setAppForegroundPresence(online: Boolean) {
        viewModelScope.launch {
            val privacy = uiState.value.privacySettings
            val visible = privacy.onlineStatusVisible && privacy.lastSeenVisibility != "nobody"
            repository.updatePresence(online = online && privacy.onlineStatusVisible, visible = visible)
            if (online) {
                flushPendingOutbox()
            }
        }
    }

    private fun initializeAccount() {
        viewModelScope.launch {
            repository.ensureProfileExists(userDisplayName, userEmail).onFailure { err ->
                reportError("account initialization", err)
            }
            flushPendingOutbox()
        }
    }

    fun retrySync() {
        _localState.update { it.copy(errorState = null, errorMessage = null) }
        _syncGeneration.value += 1
        initializeAccount()
    }

    fun runBackendHealthCheck() {
        viewModelScope.launch {
            _localState.update { it.copy(isCheckingHealth = true) }
            repository.verifyBackendConnection()
                .onSuccess { snapshot ->
                    _localState.update { it.copy(backendHealth = snapshot, isCheckingHealth = false) }
                }
                .onFailure { err ->
                    val mapped = CollTalkError.fromThrowable(err, "backend connectivity")
                    _localState.update {
                        it.copy(
                            isCheckingHealth = false,
                            backendHealth = BackendHealthSnapshot(
                                checkedAtMillis = System.currentTimeMillis(),
                                firestoreReachable = false,
                                userProfileExists = false,
                                publicProfileExists = false,
                                settingsInitialized = false,
                                latencyMs = 0L,
                                statusDetail = "${mapped.code.name}: ${mapped.userMessage}"
                            )
                        )
                    }
                }
        }
    }

    fun selectActiveConversation(conversationId: String?) {
        val previous = _activeConversationId.value
        if (previous != null && previous != conversationId) {
            clearTypingIndicator(previous)
        }
        _activeConversationId.value = conversationId
        if (!conversationId.isNullOrBlank()) {
            val nowMs = System.currentTimeMillis()
            _localState.update {
                it.copy(lastReadTimestampsByConv = it.lastReadTimestampsByConv + (conversationId to nowMs))
            }
        }
    }

    fun onComposerTextChanged(conversationId: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            clearTypingIndicator(conversationId)
            return
        }
        val now = System.currentTimeMillis()
        if (lastTypingConvId != conversationId || (now - lastTypingSentMs) >= 2_200L) {
            lastTypingSentMs = now
            lastTypingConvId = conversationId
            viewModelScope.launch {
                repository.setTypingState(conversationId, true)
            }
        }
        typingClearJob?.cancel()
        typingClearJob = viewModelScope.launch {
            delay(4_000L)
            repository.setTypingState(conversationId, false)
            if (lastTypingConvId == conversationId) {
                lastTypingSentMs = 0L
            }
        }
    }

    private fun clearTypingIndicator(conversationId: String) {
        typingClearJob?.cancel()
        if (lastTypingConvId == conversationId) {
            lastTypingSentMs = 0L
            lastTypingConvId = null
            viewModelScope.launch {
                repository.setTypingState(conversationId, false)
            }
        }
    }

    fun loadOlderMessages(conversationId: String) {
        val state = uiState.value
        if (state.isLoadingOlderMessages) return
        val existingOlder = state.olderMessagesByConversation[conversationId].orEmpty()
        val combined = (existingOlder + state.activeSharedMessages)
            .filter { it.conversationId == conversationId && it.createdAt != null }
            .sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
        val oldestTimestamp = combined.firstOrNull()?.createdAt ?: return

        viewModelScope.launch {
            _localState.update { it.copy(isLoadingOlderMessages = true) }
            repository.loadOlderConversationMessages(conversationId, oldestTimestamp, pageSize = 40L)
                .onSuccess { older ->
                    _localState.update { current ->
                        val merged = (older + current.olderMessagesByConversation[conversationId].orEmpty())
                            .distinctBy { it.id }
                        current.copy(
                            isLoadingOlderMessages = false,
                            olderMessagesByConversation = current.olderMessagesByConversation + (conversationId to merged),
                            hasMoreOlderMessages = current.hasMoreOlderMessages + (conversationId to (older.size >= 40))
                        )
                    }
                    if (older.isEmpty()) {
                        showToast("Reached the beginning of this conversation")
                    }
                }
                .onFailure { err ->
                    _localState.update { it.copy(isLoadingOlderMessages = false) }
                    showToast(CollTalkError.fromThrowable(err, "loading older messages").userMessage)
                }
        }
    }

    private fun handleStreamError(streamName: String, error: Throwable) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w(VM_TAG, "Error observing $streamName", root)
        reportError(streamName, root)
    }

    private fun reportError(contextHint: String, error: Throwable) {
        val mapped = CollTalkError.fromThrowable(error, contextHint)
        _localState.update {
            it.copy(
                errorState = mapped,
                errorMessage = mapped.userMessage
            )
        }
    }

    fun clearSnackbar() {
        _localState.update { it.copy(snackbarMessage = null) }
    }

    fun clearError() {
        _localState.update { it.copy(errorState = null, errorMessage = null) }
    }

    private fun showToast(message: String) {
        _localState.update { it.copy(snackbarMessage = message) }
    }

    /**
     * Merges paginated historical messages, real-time Firestore messages, and pending Room outbox
     * items with strictly monotonic, honest [MessageDeliveryState] resolution.
     */
    fun messagesForConversation(conversationId: String): List<UiChatMessage> {
        val state = uiState.value
        val usersByUid = state.discoverableUsers.associateBy { it.uid }
        val receiptSnapshots = state.activeReceipts.map { it.toCursorSnapshot() }

        val serverDocs = (state.olderMessagesByConversation[conversationId].orEmpty() + state.activeSharedMessages)
            .filter { it.conversationId == conversationId && it.id !in state.deletedForSelfIds }
            .distinctBy { it.id }
            .sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }

        val serverClientIds = serverDocs.map { it.clientMessageId.ifBlank { it.id } }.toSet()

        val mappedServer = serverDocs.map { doc ->
            val ownedByMe = doc.isOwnedBy(currentUserId)
            val senderDisplay = if (ownedByMe) {
                state.profile.fullName.ifBlank { "You" }
            } else {
                usersByUid[doc.senderId]?.displayName?.ifBlank { "@${usersByUid[doc.senderId]?.username}" }
                    ?: "CollTalk Member"
            }
            val firstReaction = doc.reactions[currentUserId]
                ?: doc.reactions.values.firstOrNull()
                ?: state.localReactions[doc.id].orEmpty()

            val createdAtMs = doc.createdAt?.toDate()?.time ?: 0L
            val resolvedDelivery = if (ownedByMe) {
                val previous = deliveryStateHighWatermark[doc.id]
                val next = MessageDeliveryStateMachine.resolveOutgoingState(
                    messageId = doc.id,
                    senderUid = currentUserId,
                    isServerConfirmed = doc.createdAt != null,
                    messageCreatedAtMs = createdAtMs,
                    outboxState = MessageDeliveryState.SENDING,
                    receipts = receiptSnapshots,
                    previousState = previous
                )
                deliveryStateHighWatermark[doc.id] = next
                next
            } else {
                MessageDeliveryState.DELIVERED
            }

            UiChatMessage(
                id = doc.id,
                conversationId = doc.conversationId,
                senderName = senderDisplay,
                senderColor = if (ownedByMe) Color(0xFF4338CA) else Color(0xFF0D9488),
                text = if (doc.deleted) "This message was deleted" else doc.text,
                timeLabel = formatShortTime(doc.createdAt?.toDate()),
                fromSelf = ownedByMe,
                delivered = resolvedDelivery.rank >= MessageDeliveryState.DELIVERED.rank,
                read = resolvedDelivery == MessageDeliveryState.READ,
                attachmentType = if (doc.messageType == "text") "none" else doc.messageType,
                attachmentTitle = doc.attachmentTitle,
                attachmentSubtitle = doc.attachmentSubtitle,
                attachmentRefId = doc.attachmentRefId,
                replyToText = doc.replyToPreview,
                reaction = firstReaction,
                origin = DataOrigin.CONNECTED_CLOUD,
                clientMessageId = doc.clientMessageId.ifBlank { doc.id },
                senderId = doc.senderId,
                deliveryState = resolvedDelivery,
                edited = !doc.deleted && doc.editedAt != null,
                deleted = doc.deleted,
                attachmentStoragePath = doc.attachmentStoragePath,
                attachmentUrl = doc.attachmentUrl,
                attachmentMimeType = doc.attachmentMimeType,
                attachmentDurationMs = doc.attachmentDurationMs,
                reactionsMap = doc.reactions,
                createdAtMs = createdAtMs
            )
        }

        val pendingLocal = state.activeOutbox
            .filter { it.conversationId == conversationId && it.clientMessageId !in serverClientIds }
            .map { out ->
                val delivery = when (out.status) {
                    "FAILED" -> MessageDeliveryState.FAILED
                    "SENDING" -> MessageDeliveryState.SENDING
                    else -> MessageDeliveryState.QUEUED
                }
                val progress = state.uploadProgressByMessage[out.clientMessageId] ?: 0f
                UiChatMessage(
                    id = out.clientMessageId,
                    conversationId = out.conversationId,
                    senderName = state.profile.fullName.ifBlank { "You" },
                    senderColor = Color(0xFF4338CA),
                    text = out.text,
                    timeLabel = when (delivery) {
                        MessageDeliveryState.FAILED -> "Failed"
                        MessageDeliveryState.QUEUED -> "Queued"
                        else -> "Sending..."
                    },
                    fromSelf = true,
                    delivered = false,
                    read = false,
                    attachmentType = if (out.messageType == "text") "none" else out.messageType,
                    attachmentTitle = out.attachmentTitle,
                    attachmentSubtitle = out.attachmentSubtitle,
                    attachmentRefId = out.attachmentRefId,
                    replyToText = out.replyToPreview,
                    reaction = "",
                    origin = DataOrigin.CONNECTED_CLOUD,
                    clientMessageId = out.clientMessageId,
                    senderId = currentUserId,
                    deliveryState = delivery,
                    attachmentMimeType = out.attachmentMimeType,
                    attachmentDurationMs = out.attachmentDurationMs,
                    createdAtMs = out.createdAtMs,
                    localMediaUri = out.localMediaUri,
                    isUploading = delivery == MessageDeliveryState.SENDING && out.localMediaUri.isNotBlank(),
                    uploadProgress = progress,
                    failureReason = out.errorMessage
                )
            }

        return mappedServer + pendingLocal
    }

    fun startDirectChatWithUser(peer: PublicProfileDoc, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            repository.startOrGetDirectConversation(peer)
                .onSuccess { convId ->
                    _activeConversationId.value = convId
                    showToast("Opened conversation with ${peer.displayName.ifBlank { "@${peer.username}" }}")
                    onCreated(convId)
                }
                .onFailure { err ->
                    val mapped = CollTalkError.fromThrowable(err, "direct chat")
                    showToast(err.message?.takeIf { it.isNotBlank() } ?: mapped.userMessage)
                }
        }
    }

    fun lookupAndMessageByUsername(rawUsername: String, onCreated: (String) -> Unit) {
        val cleaned = rawUsername.trim().removePrefix("@").lowercase()
        if (cleaned.length < 3) {
            showToast("Enter a valid @username (at least 3 characters)")
            return
        }
        viewModelScope.launch {
            repository.findUserByUsername(cleaned)
                .onSuccess { peer ->
                    if (peer == null) {
                        showToast("No discoverable CollTalk user found for @$cleaned")
                    } else if (peer.uid == currentUserId) {
                        showToast("That is your own CollTalk username")
                    } else {
                        startDirectChatWithUser(peer, onCreated)
                    }
                }
                .onFailure { err ->
                    val mapped = CollTalkError.fromThrowable(err, "username lookup")
                    showToast(mapped.userMessage)
                }
        }
    }

    fun createSharedConversation(
        title: String,
        kind: ChatKind,
        memberUids: List<String> = emptyList(),
        description: String = "",
        allowMemberInvites: Boolean = false,
        discussionEnabled: Boolean = false,
        onCreated: (String) -> Unit
    ) {
        val type = when (kind) {
            ChatKind.CHANNEL -> "channel"
            ChatKind.COMMUNITY -> "community"
            else -> "group"
        }
        viewModelScope.launch {
            repository.createSharedGroupOrChannel(
                title = title,
                type = type,
                memberUids = memberUids,
                institutionId = uiState.value.profile.institutionId,
                description = description,
                allowMemberInvites = allowMemberInvites,
                discussionEnabled = discussionEnabled
            ).onSuccess { convId ->
                _activeConversationId.value = convId
                showToast("Created $title")
                onCreated(convId)
            }.onFailure { err ->
                val mapped = CollTalkError.fromThrowable(err, "creating conversation")
                showToast(mapped.userMessage)
            }
        }
    }

    /**
     * Durable outbox-backed text/structured message send using stable [clientMessageId] so offline
     * retries and reconnects never duplicate messages.
     */
    fun sendChatMessage(
        conversationId: String,
        text: String,
        attachmentType: String = "none",
        attachmentTitle: String? = null,
        attachmentSubtitle: String? = null,
        attachmentRefId: String? = null,
        replyToText: String? = null,
        attachmentUrl: String? = null,
        attachmentStoragePath: String? = null,
        attachmentMimeType: String? = null,
        attachmentDurationMs: Long? = null
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        clearTypingIndicator(conversationId)

        val messageType = if (attachmentType == "none") "text" else attachmentType
        val clientMessageId = "msg_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        val nowMs = System.currentTimeMillis()

        viewModelScope.launch {
            val outboxItem = OutgoingMessageEntity(
                clientMessageId = clientMessageId,
                ownerUid = currentUserId,
                conversationId = conversationId,
                text = trimmed,
                messageType = messageType,
                attachmentTitle = attachmentTitle.orEmpty(),
                attachmentSubtitle = attachmentSubtitle.orEmpty(),
                attachmentMimeType = attachmentMimeType.orEmpty(),
                attachmentDurationMs = attachmentDurationMs ?: 0L,
                attachmentRefId = attachmentRefId.orEmpty(),
                replyToPreview = replyToText.orEmpty(),
                status = "SENDING",
                createdAtMs = nowMs,
                updatedAtMs = nowMs
            )
            messagingDao?.upsertOutbox(outboxItem)

            repository.sendSharedMessage(
                conversationId = conversationId,
                text = trimmed,
                messageType = messageType,
                attachmentUrl = attachmentUrl,
                attachmentStoragePath = attachmentStoragePath,
                attachmentTitle = attachmentTitle,
                attachmentSubtitle = attachmentSubtitle,
                attachmentRefId = attachmentRefId,
                attachmentMimeType = attachmentMimeType,
                attachmentDurationMs = attachmentDurationMs,
                replyToPreview = replyToText,
                clientMessageId = clientMessageId
            ).onSuccess {
                messagingDao?.deleteOutboxItem(currentUserId, clientMessageId)
            }.onFailure { err ->
                val mapped = CollTalkError.fromThrowable(err, "sending message")
                messagingDao?.updateOutboxStatus(
                    ownerUid = currentUserId,
                    clientMessageId = clientMessageId,
                    status = "FAILED",
                    errorMessage = mapped.userMessage,
                    retryCount = 1,
                    updatedAtMs = System.currentTimeMillis()
                )
                showToast(mapped.userMessage)
            }
        }
    }

    /**
     * Uploads a Photo Picker / SAF media or document attachment to private Storage FIRST (with
     * real progress & cancellation), and writes the Firestore message ONLY AFTER upload succeeds.
     */
    fun uploadAndSendChatMedia(
        context: Context,
        conversationId: String,
        uri: Uri,
        caption: String = ""
    ) {
        val clientMessageId = "medmsg_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        val mime = context.contentResolver.getType(uri).orEmpty()
        val provisionalType = classifyMessageType(mime, uri.toString())
        val provisionalText = caption.trim().ifBlank { defaultCaptionForType(provisionalType) }

        viewModelScope.launch {
            val nowMs = System.currentTimeMillis()
            messagingDao?.upsertOutbox(
                OutgoingMessageEntity(
                    clientMessageId = clientMessageId,
                    ownerUid = currentUserId,
                    conversationId = conversationId,
                    text = provisionalText,
                    messageType = provisionalType,
                    localMediaUri = uri.toString(),
                    attachmentMimeType = mime,
                    status = "SENDING",
                    createdAtMs = nowMs,
                    updatedAtMs = nowMs
                )
            )
            _localState.update {
                it.copy(
                    uploadProgress = 0.05f,
                    activeUploadMessageId = clientMessageId,
                    uploadProgressByMessage = it.uploadProgressByMessage + (clientMessageId to 0.05f)
                )
            }

            val uploadResult = storageRepository.uploadChatAttachment(
                context = context,
                conversationId = conversationId,
                uri = uri,
                onProgress = { p ->
                    _localState.update {
                        it.copy(
                            uploadProgress = p,
                            uploadProgressByMessage = it.uploadProgressByMessage + (clientMessageId to p)
                        )
                    }
                },
                onTaskCreated = { task -> activeUploadTasks[clientMessageId] = task }
            )
            activeUploadTasks.remove(clientMessageId)

            uploadResult.onSuccess { result ->
                clearUploadTracking(clientMessageId)
                val finalType = classifyMessageType(result.mimeType, result.fileName)
                val finalText = caption.trim().ifBlank {
                    when (finalType) {
                        "image" -> "Shared a photo: ${result.fileName}"
                        "video" -> "Shared a video: ${result.fileName}"
                        "audio", "voice" -> "Shared audio: ${result.fileName}"
                        else -> "Shared ${result.fileName}"
                    }
                }
                repository.sendSharedMessage(
                    conversationId = conversationId,
                    text = finalText,
                    messageType = finalType,
                    attachmentTitle = result.fileName,
                    attachmentSubtitle = "${(result.sizeBytes / 1024).coerceAtLeast(1)} KB · ${result.mimeType}",
                    attachmentStoragePath = result.storagePath,
                    attachmentMimeType = result.mimeType,
                    clientMessageId = clientMessageId
                ).onSuccess {
                    messagingDao?.deleteOutboxItem(currentUserId, clientMessageId)
                    showToast("Sent ${result.fileName}")
                }.onFailure { err ->
                    val mapped = CollTalkError.fromThrowable(err, "sending media message")
                    messagingDao?.updateOutboxStatus(
                        ownerUid = currentUserId,
                        clientMessageId = clientMessageId,
                        status = "FAILED",
                        errorMessage = mapped.userMessage,
                        retryCount = 1,
                        updatedAtMs = System.currentTimeMillis()
                    )
                    showToast(mapped.userMessage)
                }
            }.onFailure { err ->
                clearUploadTracking(clientMessageId)
                val mapped = CollTalkError.fromThrowable(err, "file upload")
                val errMsg = err.message?.takeIf { it.contains("Unsupported") || it.contains("exceeds") }
                    ?: mapped.userMessage
                messagingDao?.updateOutboxStatus(
                    ownerUid = currentUserId,
                    clientMessageId = clientMessageId,
                    status = "FAILED",
                    errorMessage = errMsg,
                    retryCount = 1,
                    updatedAtMs = System.currentTimeMillis()
                )
                showToast(errMsg)
            }
        }
    }

    fun uploadAndSendMultipleMedia(context: Context, conversationId: String, uris: List<Uri>) {
        uris.take(10).forEach { uri ->
            uploadAndSendChatMedia(context, conversationId, uri)
        }
    }

    fun uploadAndSendCapturedPhoto(conversationId: String, file: File, caption: String) {
        uploadAndSendLocalFile(
            conversationId = conversationId,
            file = file,
            mimeType = "image/jpeg",
            messageType = "image",
            text = caption.trim().ifBlank { "Photo" },
            durationMs = 0L
        )
    }

    fun uploadAndSendVoiceNote(conversationId: String, note: RecordedVoiceNote) {
        uploadAndSendLocalFile(
            conversationId = conversationId,
            file = note.file,
            mimeType = "audio/mp4",
            messageType = "voice",
            text = "Voice note (${com.example.media.formatDurationMs(note.durationMs)})",
            durationMs = note.durationMs
        )
    }

    private fun uploadAndSendLocalFile(
        conversationId: String,
        file: File,
        mimeType: String,
        messageType: String,
        text: String,
        durationMs: Long
    ) {
        val clientMessageId = "locmsg_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        val nowMs = System.currentTimeMillis()

        viewModelScope.launch {
            messagingDao?.upsertOutbox(
                OutgoingMessageEntity(
                    clientMessageId = clientMessageId,
                    ownerUid = currentUserId,
                    conversationId = conversationId,
                    text = text,
                    messageType = messageType,
                    localMediaUri = file.absolutePath,
                    attachmentTitle = file.name,
                    attachmentMimeType = mimeType,
                    attachmentSizeBytes = file.length(),
                    attachmentDurationMs = durationMs,
                    status = "SENDING",
                    createdAtMs = nowMs,
                    updatedAtMs = nowMs
                )
            )
            _localState.update {
                it.copy(
                    uploadProgress = 0.05f,
                    activeUploadMessageId = clientMessageId,
                    uploadProgressByMessage = it.uploadProgressByMessage + (clientMessageId to 0.05f)
                )
            }

            val uploadResult = storageRepository.uploadChatLocalFile(
                conversationId = conversationId,
                file = file,
                mimeType = mimeType,
                onProgress = { p ->
                    _localState.update {
                        it.copy(
                            uploadProgress = p,
                            uploadProgressByMessage = it.uploadProgressByMessage + (clientMessageId to p)
                        )
                    }
                },
                onTaskCreated = { task -> activeUploadTasks[clientMessageId] = task }
            )
            activeUploadTasks.remove(clientMessageId)

            uploadResult.onSuccess { result ->
                clearUploadTracking(clientMessageId)
                repository.sendSharedMessage(
                    conversationId = conversationId,
                    text = text,
                    messageType = messageType,
                    attachmentTitle = result.fileName,
                    attachmentSubtitle = "${(result.sizeBytes / 1024).coerceAtLeast(1)} KB · $mimeType",
                    attachmentStoragePath = result.storagePath,
                    attachmentMimeType = result.mimeType,
                    attachmentDurationMs = durationMs.takeIf { it > 0L },
                    clientMessageId = clientMessageId
                ).onSuccess {
                    messagingDao?.deleteOutboxItem(currentUserId, clientMessageId)
                }.onFailure { err ->
                    val mapped = CollTalkError.fromThrowable(err, "sending attachment")
                    messagingDao?.updateOutboxStatus(
                        ownerUid = currentUserId,
                        clientMessageId = clientMessageId,
                        status = "FAILED",
                        errorMessage = mapped.userMessage,
                        retryCount = 1,
                        updatedAtMs = System.currentTimeMillis()
                    )
                    showToast(mapped.userMessage)
                }
            }.onFailure { err ->
                clearUploadTracking(clientMessageId)
                val mapped = CollTalkError.fromThrowable(err, "uploading media")
                messagingDao?.updateOutboxStatus(
                    ownerUid = currentUserId,
                    clientMessageId = clientMessageId,
                    status = "FAILED",
                    errorMessage = mapped.userMessage,
                    retryCount = 1,
                    updatedAtMs = System.currentTimeMillis()
                )
                showToast(mapped.userMessage)
            }
        }
    }

    fun cancelActiveUpload() {
        val activeId = _localState.value.activeUploadMessageId ?: return
        cancelOutgoingMessage(activeId)
    }

    fun cancelOutgoingMessage(clientMessageId: String) {
        activeUploadTasks.remove(clientMessageId)?.let { runCatching { it.cancel() } }
        clearUploadTracking(clientMessageId)
        viewModelScope.launch {
            messagingDao?.deleteOutboxItem(currentUserId, clientMessageId)
            showToast("Message cancelled")
        }
    }

    fun retryFailedMessage(context: Context, clientMessageId: String) {
        viewModelScope.launch {
            val item = messagingDao?.getOutboxItem(currentUserId, clientMessageId) ?: return@launch
            messagingDao?.updateOutboxStatus(
                ownerUid = currentUserId,
                clientMessageId = clientMessageId,
                status = "SENDING",
                errorMessage = "",
                retryCount = item.retryCount + 1,
                updatedAtMs = System.currentTimeMillis()
            )
            if (item.localMediaUri.isBlank()) {
                repository.sendSharedMessage(
                    conversationId = item.conversationId,
                    text = item.text,
                    messageType = item.messageType,
                    attachmentTitle = item.attachmentTitle.takeIf { it.isNotBlank() },
                    attachmentSubtitle = item.attachmentSubtitle.takeIf { it.isNotBlank() },
                    attachmentRefId = item.attachmentRefId.takeIf { it.isNotBlank() },
                    attachmentMimeType = item.attachmentMimeType.takeIf { it.isNotBlank() },
                    attachmentDurationMs = item.attachmentDurationMs.takeIf { it > 0L },
                    replyToPreview = item.replyToPreview.takeIf { it.isNotBlank() },
                    clientMessageId = item.clientMessageId
                ).onSuccess {
                    messagingDao?.deleteOutboxItem(currentUserId, clientMessageId)
                }.onFailure { err ->
                    val mapped = CollTalkError.fromThrowable(err, "retrying message")
                    messagingDao?.updateOutboxStatus(
                        ownerUid = currentUserId,
                        clientMessageId = clientMessageId,
                        status = "FAILED",
                        errorMessage = mapped.userMessage,
                        retryCount = item.retryCount + 1,
                        updatedAtMs = System.currentTimeMillis()
                    )
                    showToast(mapped.userMessage)
                }
            } else {
                val localFile = File(item.localMediaUri)
                if (localFile.exists()) {
                    messagingDao?.deleteOutboxItem(currentUserId, clientMessageId)
                    uploadAndSendLocalFile(
                        conversationId = item.conversationId,
                        file = localFile,
                        mimeType = item.attachmentMimeType.ifBlank { "application/octet-stream" },
                        messageType = item.messageType,
                        text = item.text,
                        durationMs = item.attachmentDurationMs
                    )
                } else {
                    messagingDao?.deleteOutboxItem(currentUserId, clientMessageId)
                    uploadAndSendChatMedia(context, item.conversationId, Uri.parse(item.localMediaUri), item.text)
                }
            }
        }
    }

    fun flushPendingOutbox() {
        val dao = messagingDao ?: return
        viewModelScope.launch {
            val queued = runCatching { dao.getQueuedOutbox(currentUserId) }.getOrDefault(emptyList())
            queued.forEach { item ->
                if (item.localMediaUri.isBlank()) {
                    repository.sendSharedMessage(
                        conversationId = item.conversationId,
                        text = item.text,
                        messageType = item.messageType,
                        attachmentTitle = item.attachmentTitle.takeIf { it.isNotBlank() },
                        attachmentSubtitle = item.attachmentSubtitle.takeIf { it.isNotBlank() },
                        attachmentRefId = item.attachmentRefId.takeIf { it.isNotBlank() },
                        replyToPreview = item.replyToPreview.takeIf { it.isNotBlank() },
                        clientMessageId = item.clientMessageId
                    ).onSuccess {
                        dao.deleteOutboxItem(currentUserId, item.clientMessageId)
                    }
                }
            }
        }
    }

    private fun clearUploadTracking(clientMessageId: String) {
        _localState.update { state ->
            val remaining = state.uploadProgressByMessage - clientMessageId
            state.copy(
                uploadProgress = remaining.values.lastOrNull(),
                activeUploadMessageId = if (state.activeUploadMessageId == clientMessageId) {
                    remaining.keys.lastOrNull()
                } else state.activeUploadMessageId,
                uploadProgressByMessage = remaining
            )
        }
    }

    suspend fun resolveAuthenticatedAttachmentFile(
        context: Context,
        storagePath: String,
        preferredFileName: String? = null
    ): File? {
        if (storagePath.isBlank()) return null
        return storageRepository.downloadAuthenticatedToCacheFile(context, storagePath, preferredFileName).getOrNull()
    }

    fun editMessage(conversationId: String, messageId: String, newText: String) {
        val trimmed = newText.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            repository.editSharedMessage(conversationId, messageId, trimmed)
                .onSuccess { showToast("Message edited") }
                .onFailure { err -> showToast(CollTalkError.fromThrowable(err, "editing message").userMessage) }
        }
    }

    fun deleteMessageForSelf(conversationId: String, messageId: String) {
        _localState.update { it.copy(deletedForSelfIds = it.deletedForSelfIds + messageId) }
        viewModelScope.launch {
            runCatching { messagingDao?.markDeletedForSelf(currentUserId, conversationId, messageId) }
            showToast("Message deleted for you")
        }
    }

    fun deleteMessageForEveryone(conversationId: String, messageId: String) {
        viewModelScope.launch {
            repository.softDeleteSharedMessage(conversationId, messageId)
                .onSuccess { showToast("Message deleted for everyone") }
                .onFailure { err -> showToast(CollTalkError.fromThrowable(err, "deleting message").userMessage) }
        }
    }

    fun pinMessage(conversationId: String, message: UiChatMessage) {
        viewModelScope.launch {
            repository.updateConversationDetails(
                conversationId = conversationId,
                pinnedMessageText = message.text.take(240),
                pinnedMessageId = message.id
            ).onSuccess {
                showToast("Message pinned to conversation")
            }.onFailure { err ->
                showToast(CollTalkError.fromThrowable(err, "pinning message").userMessage)
            }
        }
    }

    fun forwardMessages(targetConversationId: String, messages: List<UiChatMessage>) {
        if (messages.isEmpty()) return
        messages.forEach { msg ->
            sendChatMessage(
                conversationId = targetConversationId,
                text = "Forwarded: ${msg.text}",
                attachmentType = if (msg.attachmentType == "none") "none" else msg.attachmentType,
                attachmentTitle = msg.attachmentTitle.takeIf { it.isNotBlank() },
                attachmentSubtitle = msg.attachmentSubtitle.takeIf { it.isNotBlank() },
                attachmentRefId = msg.attachmentRefId.takeIf { it.isNotBlank() },
                attachmentUrl = msg.attachmentUrl.takeIf { it.isNotBlank() },
                attachmentStoragePath = msg.attachmentStoragePath.takeIf { it.isNotBlank() },
                attachmentMimeType = msg.attachmentMimeType.takeIf { it.isNotBlank() },
                attachmentDurationMs = msg.attachmentDurationMs.takeIf { it > 0L }
            )
        }
        showToast("Forwarded ${messages.size} message${if (messages.size > 1) "s" else ""}")
    }

    fun saveMessageBookmark(message: UiChatMessage) {
        toggleSaved(
            targetId = "msg_${message.id}",
            title = message.text.take(80),
            subtitle = "From ${message.senderName} · ${message.timeLabel}",
            category = "Saved Message"
        )
    }

    fun addMemberByUsername(conversationId: String, rawUsername: String, isChannel: Boolean) {
        val clean = ConversationIdFactory.normalizeUsername(rawUsername)
        if (clean.length < 3) {
            showToast("Enter a valid @username")
            return
        }
        viewModelScope.launch {
            repository.findUserByUsername(clean)
                .onSuccess { peer ->
                    if (peer == null) {
                        showToast("No discoverable user found for @$clean")
                    } else {
                        val role = if (isChannel) "subscriber" else "member"
                        repository.addConversationMember(conversationId, peer.uid, role)
                            .onSuccess { showToast("Added ${peer.displayName.ifBlank { "@$clean" }}") }
                            .onFailure { err -> showToast(CollTalkError.fromThrowable(err, "adding member").userMessage) }
                    }
                }
                .onFailure { err ->
                    showToast(CollTalkError.fromThrowable(err, "lookup member").userMessage)
                }
        }
    }

    fun removeMemberFromConversation(conversationId: String, memberUid: String) {
        viewModelScope.launch {
            repository.removeConversationMember(conversationId, memberUid)
                .onSuccess { showToast("Member removed and access revoked") }
                .onFailure { err -> showToast(CollTalkError.fromThrowable(err, "removing member").userMessage) }
        }
    }

    fun updateMemberRole(conversationId: String, memberUid: String, newRole: String) {
        viewModelScope.launch {
            repository.updateConversationMemberRole(conversationId, memberUid, newRole)
                .onSuccess { showToast("Updated role to $newRole") }
                .onFailure { err -> showToast(CollTalkError.fromThrowable(err, "updating role").userMessage) }
        }
    }

    fun updateConversationInfo(
        conversationId: String,
        title: String,
        description: String,
        allowMemberInvites: Boolean,
        discussionEnabled: Boolean
    ) {
        viewModelScope.launch {
            repository.updateConversationDetails(
                conversationId = conversationId,
                title = title,
                description = description,
                allowMemberInvites = allowMemberInvites,
                discussionEnabled = discussionEnabled
            ).onSuccess {
                showToast("Conversation settings updated")
            }.onFailure { err ->
                showToast(CollTalkError.fromThrowable(err, "updating conversation").userMessage)
            }
        }
    }

    fun resolveJoinRequest(
        conversationId: String,
        requesterUid: String,
        approve: Boolean,
        isChannel: Boolean
    ) {
        viewModelScope.launch {
            repository.resolveJoinRequest(conversationId, requesterUid, approve, isChannel)
                .onSuccess { showToast(if (approve) "Join request approved" else "Join request declined") }
                .onFailure { err -> showToast(CollTalkError.fromThrowable(err, "join request").userMessage) }
        }
    }

    fun assignConversationToFolder(conversation: ConversationItem, folderName: String) {
        val cleanFolder = folderName.trim()
        if (cleanFolder.isEmpty()) return
        val existingMeta = uiState.value.records.firstOrNull {
            it.recordType == RecordTypes.CHAT_META && it.targetId == conversation.id
        }
        val currentCustom = existingMeta?.category.orEmpty()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toMutableSet()
        val added = if (cleanFolder in currentCustom) {
            currentCustom.remove(cleanFolder)
            false
        } else {
            currentCustom.add(cleanFolder)
            true
        }
        viewModelScope.launch {
            repository.upsertRecord(
                recordId = "chatmeta_${conversation.id}",
                recordType = RecordTypes.CHAT_META,
                targetId = conversation.id,
                title = conversation.name,
                category = currentCustom.joinToString(","),
                status = existingMeta?.status?.ifBlank { "default" } ?: "default",
                notes = existingMeta?.notes.orEmpty()
            ).onSuccess {
                showToast(
                    if (added) "Added ${conversation.name} to $cleanFolder"
                    else "Removed ${conversation.name} from $cleanFolder"
                )
            }
        }
    }

    fun uploadProfilePhoto(context: Context, uri: Uri) {
        viewModelScope.launch {
            _localState.update { it.copy(uploadProgress = 0.05f) }
            storageRepository.uploadProfileImage(
                context = context,
                uri = uri,
                onProgress = { p -> _localState.update { it.copy(uploadProgress = p) } }
            ).onSuccess { result ->
                _localState.update { it.copy(uploadProgress = null) }
                repository.updateProfile(
                    profileImageUrl = result.downloadUrl,
                    profileImageStoragePath = result.storagePath
                )
                showToast("Profile photo updated")
            }.onFailure { err ->
                _localState.update { it.copy(uploadProgress = null) }
                val mapped = CollTalkError.fromThrowable(err, "photo upload")
                showToast(mapped.userMessage)
            }
        }
    }

    fun uploadCroppedProfilePhoto(file: File, isCover: Boolean) {
        viewModelScope.launch {
            _localState.update { it.copy(uploadProgress = 0.05f) }
            storageRepository.uploadProfileLocalFile(
                file = file,
                kind = if (isCover) "cover" else "avatar",
                onProgress = { p -> _localState.update { it.copy(uploadProgress = p) } }
            ).onSuccess { result ->
                _localState.update { it.copy(uploadProgress = null) }
                if (isCover) {
                    repository.updateProfile(
                        coverImageUrl = result.downloadUrl,
                        coverImageStoragePath = result.storagePath
                    )
                    showToast("Cover image updated")
                } else {
                    repository.updateProfile(
                        profileImageUrl = result.downloadUrl,
                        profileImageStoragePath = result.storagePath
                    )
                    showToast("Profile photo updated")
                }
            }.onFailure { err ->
                _localState.update { it.copy(uploadProgress = null) }
                showToast(CollTalkError.fromThrowable(err, "image upload").userMessage)
            }
        }
    }

    fun saveFullProfile(
        fullName: String,
        username: String,
        pronouns: String,
        bio: String,
        institution: String,
        campus: String,
        faculty: String,
        department: String,
        programme: String,
        graduationYear: String,
        skills: List<String>,
        academicInterests: List<String>,
        researchInterests: List<String>,
        portfolioLinks: List<PortfolioLinkDoc>,
        mentorshipAvailable: Boolean,
        guidanceTopics: List<String>,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val currentHandle = uiState.value.profile.username.trim().lowercase()
            val desiredHandle = ConversationIdFactory.normalizeUsername(username)
            if (desiredHandle.length >= 3 && desiredHandle != currentHandle) {
                val handleRes = repository.changeUsernameAtomic(desiredHandle)
                if (handleRes.isFailure) {
                    showToast(handleRes.exceptionOrNull()?.message ?: "Username could not be changed.")
                    return@launch
                }
            }
            val githubFallback = portfolioLinks.firstOrNull {
                it.label.contains("github", ignoreCase = true) || it.url.contains("github.com", ignoreCase = true)
            }?.url ?: uiState.value.profile.githubUrl

            repository.updateProfile(
                fullName = fullName,
                pronouns = pronouns,
                bio = bio,
                institution = institution,
                campus = campus,
                faculty = faculty,
                department = department,
                programme = programme,
                graduationYear = graduationYear,
                githubUrl = githubFallback,
                skills = skills,
                interests = academicInterests,
                academicInterests = academicInterests,
                researchInterests = researchInterests,
                portfolioLinks = portfolioLinks,
                mentorshipAvailable = mentorshipAvailable,
                guidanceTopics = guidanceTopics
            ).onSuccess {
                showToast("Profile saved and synced")
                onSuccess()
            }.onFailure { err ->
                showToast(CollTalkError.fromThrowable(err, "profile update").userMessage)
            }
        }
    }

    fun saveFullPrivacySettings(settings: UserPrivacySettingsDoc, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            repository.updateFullPrivacySettings(settings)
                .onSuccess {
                    showToast("Privacy controls saved")
                    onSuccess()
                }
                .onFailure { err ->
                    showToast(CollTalkError.fromThrowable(err, "privacy settings").userMessage)
                }
        }
    }

    fun uploadPortfolioAttachment(
        context: Context,
        uri: Uri,
        visibility: String,
        onComplete: (String?, String?) -> Unit
    ) {
        viewModelScope.launch {
            val tempItemId = "item_${System.currentTimeMillis()}"
            storageRepository.uploadPortfolioMedia(
                context = context,
                itemId = tempItemId,
                uri = uri,
                visibility = visibility
            ).onSuccess { res ->
                onComplete(res.downloadUrl, res.storagePath)
                showToast("Attachment uploaded")
            }.onFailure { err ->
                onComplete(null, null)
                showToast(CollTalkError.fromThrowable(err, "portfolio upload").userMessage)
            }
        }
    }

    fun upsertPortfolioItem(
        existingId: String?,
        type: PortfolioItemType,
        title: String,
        description: String,
        organization: String,
        startDate: String,
        endDate: String,
        ongoing: Boolean,
        mediaUrls: List<String>,
        mediaStoragePaths: List<String>,
        externalLinks: List<String>,
        visibility: String,
        requestVerification: Boolean
    ) {
        viewModelScope.launch {
            val repo = profilePortfolioRepository ?: return@launch
            val instId = uiState.value.profile.verifiedInstitutionId.ifBlank { uiState.value.profile.institutionId }
            repo.upsertPortfolioItem(
                existingItemId = existingId,
                itemType = type,
                title = title,
                description = description,
                organization = organization,
                institutionId = instId,
                startDate = startDate,
                endDate = endDate,
                ongoing = ongoing,
                mediaUrls = mediaUrls,
                mediaStoragePaths = mediaStoragePaths,
                externalLinks = externalLinks,
                visibility = visibility,
                requestVerification = requestVerification
            ).onSuccess {
                showToast(if (existingId == null) "Portfolio entry added" else "Portfolio entry updated")
            }.onFailure { err ->
                showToast(err.message ?: "Could not save portfolio entry")
            }
        }
    }

    fun deletePortfolioItem(itemId: String) {
        viewModelScope.launch {
            val repo = profilePortfolioRepository ?: return@launch
            repo.deletePortfolioItem(itemId)
                .onSuccess { showToast("Portfolio entry deleted") }
                .onFailure { err -> showToast(CollTalkError.fromThrowable(err, "delete portfolio").userMessage) }
        }
    }

    fun loadOtherUserProfile(targetUid: String) {
        viewModelScope.launch {
            _localState.update {
                it.copy(
                    isLoadingOtherProfile = true,
                    otherProfileError = null,
                    activeOtherProfileBundle = null
                )
            }
            val repo = profilePortfolioRepository
            if (repo == null) {
                _localState.update {
                    it.copy(isLoadingOtherProfile = false, otherProfileError = "Profile service unavailable.")
                }
                return@launch
            }
            repo.loadAuthorizedProfileBundle(targetUid)
                .onSuccess { bundle ->
                    _localState.update {
                        it.copy(
                            isLoadingOtherProfile = false,
                            activeOtherProfileBundle = bundle,
                            otherProfileError = null
                        )
                    }
                }
                .onFailure { err ->
                    _localState.update {
                        it.copy(
                            isLoadingOtherProfile = false,
                            activeOtherProfileBundle = null,
                            otherProfileError = err.message ?: "This profile is private or unavailable."
                        )
                    }
                }
        }
    }

    fun submitGuidanceOrMentorshipRequest(
        targetUid: String,
        targetName: String,
        requestType: String,
        topic: String,
        message: String
    ) {
        viewModelScope.launch {
            val repo = profilePortfolioRepository ?: return@launch
            repo.submitGuidanceOrMentorshipRequest(
                mentorUid = targetUid,
                mentorName = targetName,
                requestType = requestType,
                topic = topic,
                message = message
            ).onSuccess {
                val label = if (requestType == "mentorship") "Mentorship" else "Guidance"
                showToast("$label request sent to ${targetName.ifBlank { "member" }}")
            }.onFailure { err ->
                showToast(err.message ?: "Could not send request")
            }
        }
    }

    fun reactToMessage(message: UiChatMessage, emoji: String) {
        val existingEmoji = message.reactionsMap[currentUserId]
        val nextEmoji = if (existingEmoji == emoji) "" else emoji
        _localState.update {
            it.copy(localReactions = it.localReactions + (message.id to nextEmoji))
        }
        viewModelScope.launch {
            repository.reactToSharedMessage(message.conversationId, message.id, emoji, existingEmoji)
                .onFailure { err ->
                    val mapped = CollTalkError.fromThrowable(err, "message reaction")
                    showToast(mapped.userMessage)
                }
        }
    }

    fun updateChatMeta(conversation: ConversationItem, action: String) {
        val existingMeta = uiState.value.records.firstOrNull {
            it.recordType == RecordTypes.CHAT_META && it.targetId == conversation.id
        }
        val currentFlags = mutableSetOf<String>()
        if (conversation.pinned) currentFlags.add("pinned")
        if (conversation.muted) currentFlags.add("muted")
        if (conversation.archived) currentFlags.add("archived")
        var notesTs = existingMeta?.notes.orEmpty()
        when (action) {
            "pin" -> if ("pinned" in currentFlags) currentFlags.remove("pinned") else currentFlags.add("pinned")
            "mute" -> if ("muted" in currentFlags) currentFlags.remove("muted") else currentFlags.add("muted")
            "archive" -> if ("archived" in currentFlags) currentFlags.remove("archived") else currentFlags.add("archived")
            "read" -> {
                currentFlags.remove("unread")
                currentFlags.add("read")
                notesTs = System.currentTimeMillis().toString()
            }
            "unread" -> {
                currentFlags.remove("read")
                currentFlags.add("unread")
            }
        }
        val statusValue = currentFlags.joinToString(",").ifBlank { "default" }
        viewModelScope.launch {
            repository.upsertRecord(
                recordId = "chatmeta_${conversation.id}",
                recordType = RecordTypes.CHAT_META,
                targetId = conversation.id,
                title = conversation.name,
                category = existingMeta?.category.orEmpty(),
                status = statusValue,
                notes = notesTs
            ).onSuccess {
                val msg = when (action) {
                    "pin" -> if ("pinned" in currentFlags) "Pinned ${conversation.name}" else "Unpinned ${conversation.name}"
                    "mute" -> if ("muted" in currentFlags) "Muted ${conversation.name}" else "Unmuted ${conversation.name}"
                    "archive" -> if ("archived" in currentFlags) "Archived ${conversation.name}" else "Moved back to Chats"
                    "read" -> "Marked as read"
                    else -> "Marked as unread"
                }
                showToast(msg)
            }.onFailure { err ->
                showToast(CollTalkError.fromThrowable(err, "chat update").userMessage)
            }
        }
    }

    fun addCustomFolder(folderName: String) {
        val clean = folderName.trim().take(24)
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.upsertRecord(
                recordId = "folder_${clean.lowercase().replace(Regex("[^a-z0-9]"), "_")}",
                recordType = RecordTypes.CUSTOM_FOLDER,
                targetId = clean.lowercase(),
                title = clean,
                status = "Active"
            ).onSuccess {
                showToast("Folder '$clean' created")
            }.onFailure { err ->
                showToast(CollTalkError.fromThrowable(err, "creating folder").userMessage)
            }
        }
    }

    fun createSocialPost(
        category: String,
        caption: String,
        mediaKey: String,
        repoLink: String,
        skillsText: String,
        mediaUrl: String? = null
    ) {
        val prof = uiState.value.profile
        val parsedSkills = skillsText.split(",").map { it.trim() }.filter { it.isNotEmpty() }.take(10)
        viewModelScope.launch {
            repository.createSharedPost(
                authorName = prof.fullName.ifBlank { "@${prof.username}" },
                authorHandle = prof.username,
                institution = prof.institution,
                institutionId = prof.institutionId,
                category = category,
                caption = caption,
                mediaKey = mediaKey,
                mediaUrl = mediaUrl,
                repoLink = repoLink,
                skills = parsedSkills
            ).onSuccess {
                showToast("Post published to Explore")
            }.onFailure { err ->
                showToast(CollTalkError.fromThrowable(err, "publishing post").userMessage)
            }
        }
    }

    fun toggleLikePost(postId: String) {
        val alreadyLiked = postId in _localState.value.localLikes
        _localState.update { state ->
            val updated = if (alreadyLiked) state.localLikes - postId else state.localLikes + postId
            state.copy(localLikes = updated)
        }
        val isCloudPost = uiState.value.sharedPosts.any { it.id == postId }
        if (isCloudPost) {
            viewModelScope.launch {
                repository.toggleSharedPostReaction(postId, alreadyLiked)
            }
        }
    }

    fun addCommentToPost(postId: String, commentText: String) {
        val clean = commentText.trim()
        if (clean.isEmpty()) return
        val author = uiState.value.profile.fullName.ifBlank { "@${uiState.value.profile.username}" }
        _localState.update { state ->
            val current = state.localComments[postId].orEmpty()
            state.copy(localComments = state.localComments + (postId to (current + (author to clean))))
        }
        val isCloudPost = uiState.value.sharedPosts.any { it.id == postId }
        if (isCloudPost) {
            viewModelScope.launch {
                repository.addSharedPostComment(postId, author, clean)
            }
        }
        showToast("Comment added")
    }

    fun blockUser(targetUid: String, displayName: String) {
        viewModelScope.launch {
            repository.blockUser(targetUid, "Blocked from app").onSuccess {
                showToast("Blocked $displayName")
            }.onFailure { err ->
                showToast(CollTalkError.fromThrowable(err, "blocking user").userMessage)
            }
        }
    }

    fun unblockUser(targetUid: String) {
        viewModelScope.launch {
            repository.unblockUser(targetUid).onSuccess {
                showToast("User unblocked")
            }
        }
    }

    fun deleteAccount(context: Context, onDeleted: () -> Unit) {
        viewModelScope.launch {
            clearLocalSessionCacheOnLogout()
            repository.deleteAccountCompletely(context, uiState.value.profile.username)
                .onSuccess {
                    onDeleted()
                }
                .onFailure { err ->
                    val mapped = CollTalkError.fromThrowable(err, "account deletion")
                    showToast(mapped.userMessage)
                }
        }
    }

    fun toggleSaved(targetId: String, title: String, subtitle: String, category: String) {
        val isSaved = targetId in uiState.value.savedTargetIds
        val recordId = "saved_$targetId"
        viewModelScope.launch {
            if (isSaved) {
                repository.deleteRecord(recordId).onSuccess { showToast("Removed from Saved") }
            } else {
                repository.upsertRecord(
                    recordId = recordId,
                    recordType = RecordTypes.SAVED,
                    targetId = targetId,
                    title = title,
                    subtitle = subtitle,
                    category = category,
                    status = "Saved"
                ).onSuccess { showToast("Saved to your bookmarks") }
            }
        }
    }

    fun toggleCommunityMembership(community: CampusCommunityItem) {
        val isJoined = community.id in uiState.value.joinedCommunityIds
        val recordId = "comm_${community.id}"
        viewModelScope.launch {
            if (isJoined) {
                repository.deleteRecord(recordId).onSuccess { showToast("Left ${community.name}") }
            } else {
                repository.upsertRecord(
                    recordId = recordId,
                    recordType = RecordTypes.COMMUNITY_MEMBERSHIP,
                    targetId = community.id,
                    title = community.name,
                    subtitle = community.type,
                    category = "Community",
                    status = "Joined"
                ).onSuccess { showToast("Joined ${community.name}") }
            }
        }
    }

    fun registerForEvent(event: CampusEventItem, teamName: String) {
        viewModelScope.launch {
            repository.submitSharedEventRegistration(event.id, teamName)
            repository.upsertRecord(
                recordId = "event_${event.id}",
                recordType = RecordTypes.EVENT_REGISTRATION,
                targetId = event.id,
                title = event.title,
                subtitle = "${event.dateLabel} · ${event.venue}",
                category = event.category,
                status = "Registered",
                notes = teamName.ifBlank { "Individual entry" }
            ).onSuccess {
                showToast("Registered for ${event.title}")
            }
        }
    }

    fun applyToOpportunity(opportunity: OpportunityItem, note: String) {
        viewModelScope.launch {
            repository.upsertRecord(
                recordId = "opp_${opportunity.id}",
                recordType = RecordTypes.OPPORTUNITY_APPLICATION,
                targetId = opportunity.id,
                title = opportunity.title,
                subtitle = "${opportunity.organization} · ${opportunity.mode}",
                category = opportunity.category,
                status = "Submitted",
                notes = note.ifBlank { "Submitted academic portfolio" }
            ).onSuccess {
                showToast("Application saved in My Applications")
            }
        }
    }

    fun applyToProject(project: ProjectItem, role: String, pitch: String) {
        viewModelScope.launch {
            repository.submitSharedProjectApplication(project.id, role, pitch)
            repository.upsertRecord(
                recordId = "proj_${project.id}",
                recordType = RecordTypes.PROJECT_APPLICATION,
                targetId = project.id,
                title = project.title,
                subtitle = "Role: $role",
                category = project.category,
                status = "Pending Review",
                notes = pitch.ifBlank { "Interested in collaborating on ${project.title}" }
            ).onSuccess {
                showToast("Join request sent for ${project.title}")
            }
        }
    }

    fun requestMentorship(mentor: MentorItem, objective: String) {
        viewModelScope.launch {
            repository.upsertRecord(
                recordId = "mentor_${mentor.id}",
                recordType = RecordTypes.MENTORSHIP_REQUEST,
                targetId = mentor.id,
                title = mentor.name,
                subtitle = "${mentor.category} · ${mentor.availability}",
                category = "Mentorship",
                status = "Pending Mentor Review",
                notes = objective.ifBlank { "Requesting academic & career guidance." }
            ).onSuccess {
                showToast("Mentorship request sent to ${mentor.name}")
            }
        }
    }

    fun submitSponsorshipProposal(sponsor: SponsorItem, eventName: String, details: String) {
        viewModelScope.launch {
            repository.upsertRecord(
                recordId = "spon_${sponsor.id}_${System.currentTimeMillis() % 10000}",
                recordType = RecordTypes.SPONSORSHIP_PROPOSAL,
                targetId = sponsor.id,
                title = "$eventName → ${sponsor.name}",
                subtitle = sponsor.industry,
                category = "Sponsorship",
                status = "Proposal Saved",
                notes = details
            ).onSuccess {
                showToast("Sponsorship proposal saved for ${sponsor.name}")
            }
        }
    }

    fun postAnonymousQuestion(category: String, title: String, body: String) {
        viewModelScope.launch {
            repository.upsertRecord(
                recordId = "anon_${System.currentTimeMillis()}",
                recordType = RecordTypes.ANONYMOUS_QUESTION,
                targetId = "anonymous_help",
                title = title,
                subtitle = "Posted anonymously · Moderated",
                category = category,
                status = "Published",
                notes = body
            ).onSuccess {
                showToast("Anonymous question posted safely")
            }
        }
    }

    fun submitVerificationRequest(institutionalEmail: String, enrollmentId: String) {
        viewModelScope.launch {
            repository.submitSharedVerificationRequest(
                requestedRole = uiState.value.profile.requestedRole.ifBlank { uiState.value.profile.role },
                institutionalEmail = institutionalEmail,
                enrollmentId = enrollmentId
            )
            repository.upsertRecord(
                recordId = "verify_current",
                recordType = RecordTypes.VERIFICATION_REQUEST,
                targetId = currentUserId,
                title = "Institutional Verification Submission",
                subtitle = institutionalEmail.trim(),
                category = uiState.value.profile.role,
                status = "Pending Review",
                notes = "Enrollment Ref: ${enrollmentId.trim()}"
            ).onSuccess {
                showToast("Verification submitted for trusted review")
            }
        }
    }

    fun submitReport(targetTitle: String, reason: String, targetType: String = "post") {
        viewModelScope.launch {
            repository.submitSharedReport(targetType = targetType, targetId = targetTitle.take(60), reason = reason)
            repository.upsertRecord(
                recordId = "report_${System.currentTimeMillis()}",
                recordType = RecordTypes.REPORT,
                targetId = targetTitle.take(60),
                title = "Report: $targetTitle",
                subtitle = reason,
                category = "Safety",
                status = "Logged for Moderation"
            ).onSuccess {
                showToast("Report submitted confidentially to moderation queue")
            }
        }
    }

    fun checkUsernameAvailability(rawUsername: String) {
        val clean = ConversationIdFactory.normalizeUsername(rawUsername)
        if (clean.length < 3) {
            _localState.update { it.copy(usernameAvailability = UsernameAvailability.INVALID) }
            return
        }
        viewModelScope.launch {
            _localState.update { it.copy(usernameAvailability = UsernameAvailability.CHECKING) }
            repository.checkUsernameAvailability(clean)
                .onSuccess { status ->
                    _localState.update { it.copy(usernameAvailability = status) }
                }
                .onFailure {
                    _localState.update { it.copy(usernameAvailability = UsernameAvailability.IDLE) }
                }
        }
    }

    fun changeUsername(newUsername: String, onDone: (Boolean, String) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            repository.changeUsernameAtomic(newUsername)
                .onSuccess { updatedHandle ->
                    showToast("Username updated to @$updatedHandle")
                    onDone(true, "Username updated to @$updatedHandle")
                }
                .onFailure { err ->
                    val msg = err.message ?: CollTalkError.fromThrowable(err, "changing username").userMessage
                    showToast(msg)
                    onDone(false, msg)
                }
        }
    }

    fun updatePrivacyPreferences(
        discoverableByUsername: Boolean,
        phoneDiscoveryEnabled: Boolean,
        directMessagePolicy: String
    ) {
        viewModelScope.launch {
            repository.updatePrivacyPreferences(
                discoverableByUsername = discoverableByUsername,
                phoneDiscoveryEnabled = phoneDiscoveryEnabled,
                directMessagePolicy = directMessagePolicy
            ).onSuccess {
                showToast("Privacy preferences saved")
            }.onFailure { err ->
                showToast(CollTalkError.fromThrowable(err, "saving privacy settings").userMessage)
            }
        }
    }

    fun searchPeople(
        query: String = "",
        institution: String = "",
        skill: String = "",
        interest: String = ""
    ) {
        viewModelScope.launch {
            _localState.update { it.copy(isSearchingPeople = true, peopleSearchNote = null) }
            repository.searchPeopleViaBackend(
                query = query,
                institution = institution,
                skill = skill,
                interest = interest
            ).onSuccess { outcome ->
                val filtered = outcome.profiles.filter { it.uid !in uiState.value.blockedUserIds && it.uid != currentUserId }
                val note = when {
                    outcome.usedExactFallback && filtered.isEmpty() ->
                        "No discoverable CollTalk user matched exact handle. Full directory filtering activates when Cloud Functions are deployed."
                    outcome.usedExactFallback ->
                        "Resolved exact CollTalk handle."
                    filtered.isEmpty() ->
                        "No discoverable people matched these filters."
                    else -> null
                }
                _localState.update {
                    it.copy(
                        isSearchingPeople = false,
                        peopleSearchResults = filtered,
                        peopleSearchNote = note
                    )
                }
            }.onFailure { err ->
                val mapped = CollTalkError.fromThrowable(err, "user discovery")
                _localState.update {
                    it.copy(
                        isSearchingPeople = false,
                        peopleSearchResults = emptyList(),
                        peopleSearchNote = "Try searching an exact @username (for example @alex.kumar). ${mapped.userMessage}"
                    )
                }
            }
        }
    }

    fun matchDeviceContacts(e164Numbers: List<String>) {
        viewModelScope.launch {
            _localState.update { it.copy(isMatchingContacts = true, contactMatchStatus = "Checking opted-in contacts securely...") }
            repository.matchContactsViaBackend(e164Numbers)
                .onSuccess { outcome ->
                    val filtered = outcome.matches.filter { it.uid !in uiState.value.blockedUserIds && it.uid != currentUserId }
                    _localState.update {
                        it.copy(
                            isMatchingContacts = false,
                            contactMatches = filtered,
                            contactMatchStatus = outcome.statusMessage
                        )
                    }
                }
                .onFailure { err ->
                    val mapped = CollTalkError.fromThrowable(err, "contact matching")
                    _localState.update {
                        it.copy(
                            isMatchingContacts = false,
                            contactMatchStatus = mapped.userMessage
                        )
                    }
                }
        }
    }

    fun resolveProfileLinkOrHandle(rawInput: String, onFound: (PublicProfileDoc) -> Unit) {
        val handle = com.example.data.firebase.PhoneNumberUtils.parseCollTalkProfileHandle(rawInput)
        if (handle == null) {
            showToast("Invalid CollTalk profile link or @username.")
            return
        }
        viewModelScope.launch {
            repository.findUserByUsername(handle)
                .onSuccess { profile ->
                    if (profile == null) {
                        showToast("No discoverable CollTalk account found for @$handle")
                    } else if (profile.uid == currentUserId) {
                        showToast("That link points to your own CollTalk profile (@$handle)")
                    } else {
                        onFound(profile)
                    }
                }
                .onFailure { err ->
                    showToast(CollTalkError.fromThrowable(err, "profile lookup").userMessage)
                }
        }
    }

    fun saveOnboarding(
        fullName: String,
        username: String,
        role: String,
        institution: String,
        faculty: String,
        department: String = "",
        programme: String,
        graduationYear: String,
        skills: List<String> = emptyList(),
        interests: List<String>,
        ageConfirmed18Plus: Boolean = true,
        discoverableByUsername: Boolean = true,
        phoneDiscoveryEnabled: Boolean = false,
        directMessagePolicy: String = "everyone",
        photoContext: Context? = null,
        photoUri: Uri? = null
    ) {
        if (!ageConfirmed18Plus || role.equals("School Student", ignoreCase = true)) {
            showToast("CollTalk v1.0 is currently available for higher-education adults aged 18+ only.")
            return
        }
        viewModelScope.launch {
            val cleanHandle = ConversationIdFactory.normalizeUsername(username)
            if (cleanHandle.length < 3) {
                showToast("Choose a unique @username (at least 3 characters).")
                return@launch
            }
            val availability = repository.checkUsernameAvailability(cleanHandle).getOrNull()
            if (availability == UsernameAvailability.TAKEN) {
                _localState.update { it.copy(usernameAvailability = UsernameAvailability.TAKEN) }
                showToast("@$cleanHandle is already taken. Pick another username.")
                return@launch
            }

            var uploadedPhotoUrl: String? = null
            if (photoContext != null && photoUri != null) {
                _localState.update { it.copy(uploadProgress = 0.1f) }
                storageRepository.uploadProfileImage(
                    context = photoContext,
                    uri = photoUri,
                    onProgress = { p -> _localState.update { it.copy(uploadProgress = p) } }
                ).onSuccess { uploadedPhotoUrl = it.downloadUrl }
                _localState.update { it.copy(uploadProgress = null) }
            }

            repository.updateProfile(
                fullName = fullName,
                username = cleanHandle,
                role = role,
                institution = institution,
                faculty = faculty,
                department = department,
                programme = programme,
                graduationYear = graduationYear,
                profileImageUrl = uploadedPhotoUrl,
                skills = skills,
                interests = interests,
                onboardingCompleted = true,
                discoverable = discoverableByUsername,
                messagingAvailability = directMessagePolicy,
                tosAccepted = true
            ).onSuccess {
                repository.updatePrivacyPreferences(
                    discoverableByUsername = discoverableByUsername,
                    phoneDiscoveryEnabled = phoneDiscoveryEnabled,
                    directMessagePolicy = directMessagePolicy
                )
                showToast("Welcome to CollTalk!")
            }.onFailure { err ->
                showToast(CollTalkError.fromThrowable(err, "saving profile").userMessage)
            }
        }
    }

    fun updateProfileDetails(
        fullName: String,
        username: String,
        institution: String,
        programme: String,
        bio: String,
        githubUrl: String,
        skillsCsv: String
    ) {
        val parsedSkills = skillsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.take(10)
        viewModelScope.launch {
            repository.updateProfile(
                fullName = fullName,
                username = username,
                institution = institution,
                programme = programme,
                bio = bio,
                githubUrl = githubUrl,
                skills = parsedSkills
            ).onSuccess {
                showToast("Profile updated & synced to Cloud")
            }.onFailure { err ->
                showToast(CollTalkError.fromThrowable(err, "updating profile").userMessage)
            }
        }
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch {
            repository.updateProfile(themeMode = mode).onSuccess {
                showToast("Appearance set to ${mode.replaceFirstChar { it.uppercase() }}")
            }
        }
    }

    fun markStorySeen(storyId: String) {
        _localState.update { it.copy(seenStories = it.seenStories + storyId) }
        val viewerName = uiState.value.profile.fullName.ifBlank { "@${uiState.value.profile.username}" }
        viewModelScope.launch {
            socialRepository?.recordStoryView(storyId, viewerName)
        }
    }

    fun selectStoryForViewers(storyId: String?) {
        _activeStoryIdForViewers.value = storyId
    }

    fun deleteStory(storyId: String) {
        viewModelScope.launch {
            val res = socialRepository?.deleteStory(storyId) ?: return@launch
            res.onSuccess {
                _localState.update { state ->
                    state.copy(authorizedStories = state.authorizedStories.filterNot { it.id == storyId })
                }
                showToast("Story deleted")
            }.onFailure { err ->
                showToast(CollTalkError.fromThrowable(err, "deleting story").userMessage)
            }
        }
    }

    fun markAllNotificationsRead() {
        val current = uiState.value.liveNotifications
        _localState.update { state ->
            state.copy(localNotificationsRead = current.map { n -> n.id }.toSet())
        }
        viewModelScope.launch {
            current.filter { it.unread }.forEach { item ->
                socialRepository?.markNotificationRead(item.id)
            }
        }
        showToast("All notifications marked as read")
    }

    fun markNotificationRead(id: String) {
        _localState.update { it.copy(localNotificationsRead = it.localNotificationsRead + id) }
        viewModelScope.launch {
            socialRepository?.markNotificationRead(id)
        }
    }

    // =========================================================================
    // PHASE 4: SOCIAL GRAPH (FOLLOW, FOLLOW REQUESTS, CONNECTIONS)
    // =========================================================================

    fun followUser(targetUid: String, displayName: String, requireApproval: Boolean = false) {
        val repo = socialRepository ?: return
        viewModelScope.launch {
            repo.followUser(targetUid, requireApproval)
                .onSuccess {
                    showToast(
                        if (requireApproval) "Follow request sent to $displayName"
                        else "Following $displayName"
                    )
                    refreshExploreFeed(reset = true)
                }
                .onFailure { err ->
                    showToast(CollTalkError.fromThrowable(err, "following user").userMessage)
                }
        }
    }

    fun unfollowUser(targetUid: String, displayName: String) {
        val repo = socialRepository ?: return
        viewModelScope.launch {
            repo.unfollowUser(targetUid)
                .onSuccess {
                    showToast("Unfollowed $displayName")
                    refreshExploreFeed(reset = true)
                }
                .onFailure { err ->
                    showToast(CollTalkError.fromThrowable(err, "unfollowing user").userMessage)
                }
        }
    }

    fun approveFollowRequest(followerUid: String, displayName: String) {
        val repo = socialRepository ?: return
        viewModelScope.launch {
            repo.approveFollowRequest(followerUid)
                .onSuccess { showToast("Approved follow request from $displayName") }
                .onFailure { err -> showToast(CollTalkError.fromThrowable(err, "approving follow").userMessage) }
        }
    }

    fun declineFollowRequest(followerUid: String) {
        val repo = socialRepository ?: return
        viewModelScope.launch {
            repo.declineFollowRequest(followerUid)
                .onSuccess { showToast("Declined follow request") }
                .onFailure { err -> showToast(CollTalkError.fromThrowable(err, "declining follow").userMessage) }
        }
    }

    fun sendConnectionRequest(targetUid: String, displayName: String) {
        val repo = socialRepository ?: return
        viewModelScope.launch {
            repo.sendConnectionRequest(targetUid)
                .onSuccess { showToast("Connection request sent to $displayName") }
                .onFailure { err -> showToast(CollTalkError.fromThrowable(err, "connection request").userMessage) }
        }
    }

    fun acceptConnectionRequest(peerUid: String, displayName: String) {
        val repo = socialRepository ?: return
        viewModelScope.launch {
            repo.acceptConnectionRequest(peerUid)
                .onSuccess {
                    showToast("Connected with $displayName")
                    refreshExploreFeed(reset = true)
                }
                .onFailure { err -> showToast(CollTalkError.fromThrowable(err, "accepting connection").userMessage) }
        }
    }

    fun declineConnectionRequest(peerUid: String) {
        val repo = socialRepository ?: return
        viewModelScope.launch {
            repo.declineConnectionRequest(peerUid)
                .onSuccess { showToast("Connection request declined") }
                .onFailure { err -> showToast(CollTalkError.fromThrowable(err, "declining connection").userMessage) }
        }
    }

    fun removeConnection(peerUid: String, displayName: String) {
        val repo = socialRepository ?: return
        viewModelScope.launch {
            repo.removeConnection(peerUid)
                .onSuccess {
                    showToast("Removed connection with $displayName")
                    refreshExploreFeed(reset = true)
                }
                .onFailure { err -> showToast(CollTalkError.fromThrowable(err, "removing connection").userMessage) }
        }
    }

    // =========================================================================
    // PHASE 4: EXPLORE FEED CONTROLS, PAGINATION & STORIES
    // =========================================================================

    fun setExploreMode(mode: ExploreFeedMode) {
        _localState.update { it.copy(exploreMode = mode) }
        refreshExploreFeed(reset = true)
    }

    fun setExploreMyCampusOnly(enabled: Boolean) {
        _localState.update { it.copy(exploreMyCampusOnly = enabled) }
        refreshExploreFeed(reset = true)
    }

    fun setExploreTopicFilter(topic: String) {
        _localState.update { it.copy(exploreTopicFilter = topic) }
        refreshExploreFeed(reset = true)
    }

    fun setExploreChronological(chronological: Boolean) {
        _localState.update { it.copy(exploreChronological = chronological) }
        refreshExploreFeed(reset = true)
    }

    fun refreshExploreFeed(reset: Boolean = true) {
        val repo = socialRepository ?: return
        val current = _localState.value
        val cursor = if (reset) null else current.feedNextCursor
        if (!reset && (current.isFeedLoading || !current.hasMoreFeed || cursor.isNullOrBlank())) return

        viewModelScope.launch {
            _localState.update {
                it.copy(
                    isFeedLoading = true,
                    isFeedRefreshing = reset,
                    feedError = null
                )
            }
            val modeWire = if (current.exploreMode == ExploreFeedMode.SHORT_VIDEO) "discover" else current.exploreMode.wireValue
            val sortMode = if (current.exploreChronological) "chronological" else "recommended"
            repo.fetchAuthorizedFeed(
                mode = modeWire,
                myCampusOnly = current.exploreMyCampusOnly,
                topicFilter = if (current.exploreTopicFilter == "All") "" else current.exploreTopicFilter,
                sortMode = sortMode,
                cursor = cursor,
                limit = 20
            ).onSuccess { page ->
                _localState.update { state ->
                    val merged = if (reset) {
                        page.posts
                    } else {
                        (state.authorizedFeedPosts + page.posts).distinctBy { it.id }
                    }
                    state.copy(
                        authorizedFeedPosts = merged,
                        feedNextCursor = page.nextCursor,
                        hasMoreFeed = page.hasMore,
                        isFeedLoading = false,
                        isFeedRefreshing = false,
                        feedError = null
                    )
                }
            }.onFailure { err ->
                val mapped = CollTalkError.fromThrowable(err, "loading Explore feed")
                _localState.update {
                    it.copy(
                        isFeedLoading = false,
                        isFeedRefreshing = false,
                        feedError = mapped.userMessage
                    )
                }
            }
        }
    }

    fun refreshStories() {
        val repo = socialRepository ?: return
        viewModelScope.launch {
            repo.fetchAuthorizedStories(blockedUids = uiState.value.blockedUserIds)
                .onSuccess { list ->
                    _localState.update { it.copy(authorizedStories = list) }
                }
        }
    }

    // =========================================================================
    // PHASE 4: DRAFTS & 12-STEP POST / STORY PUBLISHING PIPELINE
    // =========================================================================

    fun savePostDraft(
        draftId: String = "draft_${System.currentTimeMillis()}",
        contentType: SocialContentType,
        caption: String,
        category: String,
        topicsCsv: String,
        skillsCsv: String,
        repoLink: String,
        visibility: String,
        communityId: String,
        mediaUris: List<Uri>,
        pollOptions: List<String>
    ) {
        val dao = postDraftDao ?: return
        viewModelScope.launch {
            dao.upsertDraft(
                PostDraftEntity(
                    draftId = draftId,
                    ownerUid = currentUserId,
                    contentType = contentType.wireValue,
                    caption = caption.trim(),
                    category = category,
                    topicsCsv = topicsCsv.trim(),
                    skillsCsv = skillsCsv.trim(),
                    repoLink = repoLink.trim(),
                    visibility = visibility,
                    communityId = communityId,
                    mediaUrisEncoded = mediaUris.joinToString("\n") { it.toString() },
                    pollOptionsEncoded = pollOptions.filter { it.isNotBlank() }.joinToString("\n"),
                    status = "DRAFT",
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            showToast("Draft saved locally")
        }
    }

    fun deletePostDraft(draftId: String) {
        val dao = postDraftDao ?: return
        viewModelScope.launch {
            dao.deleteDraft(currentUserId, draftId)
            showToast("Draft deleted")
        }
    }

    fun clearPublishError() {
        _localState.update { it.copy(publishError = null) }
    }

    fun publishContentViaPipeline(
        context: Context,
        contentType: SocialContentType,
        caption: String,
        category: String,
        visibility: String,
        communityId: String,
        skillsCsv: String,
        topicsCsv: String,
        repoLink: String,
        pollOptions: List<String>,
        mediaUris: List<Uri>,
        draftIdToClear: String? = null,
        onPublished: () -> Unit = {}
    ) {
        val repo = socialRepository ?: return
        val prof = uiState.value.profile
        val authorName = prof.fullName.ifBlank { "@${prof.username}" }
        val institutionId = prof.verifiedInstitutionId.ifBlank { prof.institutionId }

        viewModelScope.launch {
            _localState.update {
                it.copy(
                    isPublishingPost = true,
                    publishStepLabel = "Preparing upload...",
                    publishProgress = 0.05f,
                    publishError = null
                )
            }

            if (contentType == SocialContentType.STORY) {
                val uri = mediaUris.firstOrNull()
                if (uri == null) {
                    _localState.update {
                        it.copy(
                            isPublishingPost = false,
                            publishStepLabel = "",
                            publishProgress = 0f,
                            publishError = "Select or capture a photo or short video for your story."
                        )
                    }
                    return@launch
                }
                repo.publishStoryWithPipeline(
                    context = context,
                    request = StoryPublishRequest(
                        caption = caption,
                        visibility = visibility,
                        communityId = communityId,
                        mediaUri = uri,
                        authorName = authorName,
                        institution = prof.institution,
                        institutionId = institutionId
                    ),
                    onStepChanged = { step ->
                        _localState.update { it.copy(publishStepLabel = step) }
                    },
                    onUploadProgress = { pct ->
                        _localState.update { it.copy(publishProgress = pct) }
                    }
                ).onSuccess {
                    if (!draftIdToClear.isNullOrBlank()) {
                        postDraftDao?.deleteDraft(currentUserId, draftIdToClear)
                    }
                    _localState.update {
                        it.copy(
                            isPublishingPost = false,
                            publishStepLabel = "",
                            publishProgress = 0f,
                            publishError = null
                        )
                    }
                    refreshStories()
                    showToast("Story published (expires in 24 hours)")
                    onPublished()
                }.onFailure { err ->
                    val msg = err.message?.takeIf { it.isNotBlank() }
                        ?: CollTalkError.fromThrowable(err, "publishing story").userMessage
                    _localState.update {
                        it.copy(
                            isPublishingPost = false,
                            publishStepLabel = "",
                            publishProgress = 0f,
                            publishError = msg
                        )
                    }
                }
                return@launch
            }

            val parsedSkills = skillsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }.take(10)
            val parsedTopics = topicsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }.take(10)
            repo.publishPostWithPipeline(
                context = context,
                request = PostPublishRequest(
                    contentType = contentType,
                    caption = caption,
                    category = category,
                    visibility = visibility,
                    communityId = communityId,
                    skills = parsedSkills,
                    topics = parsedTopics,
                    repoLink = repoLink,
                    pollOptions = pollOptions,
                    mediaUris = mediaUris,
                    authorName = authorName,
                    authorHandle = prof.username,
                    institution = prof.institution,
                    institutionId = institutionId
                ),
                onStepChanged = { step ->
                    _localState.update { it.copy(publishStepLabel = step) }
                },
                onUploadProgress = { pct ->
                    _localState.update { it.copy(publishProgress = pct) }
                }
            ).onSuccess {
                if (!draftIdToClear.isNullOrBlank()) {
                    postDraftDao?.deleteDraft(currentUserId, draftIdToClear)
                }
                _localState.update {
                    it.copy(
                        isPublishingPost = false,
                        publishStepLabel = "",
                        publishProgress = 0f,
                        publishError = null
                    )
                }
                refreshExploreFeed(reset = true)
                showToast("Published to CollTalk Explore")
                onPublished()
            }.onFailure { err ->
                // NEVER insert a fake local post on failure! Keep draft/form intact so user can retry.
                val msg = err.message?.takeIf { it.isNotBlank() }
                    ?: CollTalkError.fromThrowable(err, "publishing post").userMessage
                _localState.update {
                    it.copy(
                        isPublishingPost = false,
                        publishStepLabel = "",
                        publishProgress = 0f,
                        publishError = msg
                    )
                }
            }
        }
    }

    // =========================================================================
    // PHASE 4: POST INTERACTIONS (REACTIONS, THREADED COMMENTS, POLLS, EDIT/DELETE/HIDE)
    // =========================================================================

    fun selectPostForDetail(postId: String?) {
        _activePostIdForDetail.value = postId
    }

    fun reactToPost(postId: String, reactionType: String?) {
        val current = _localState.value.userReactionsByPost[postId]
        val next = if (reactionType == null || current == reactionType) null else reactionType
        _localState.update { state ->
            val updatedMap = if (next == null) {
                state.userReactionsByPost - postId
            } else {
                state.userReactionsByPost + (postId to next)
            }
            val updatedLikes = if (next == null) state.localLikes - postId else state.localLikes + postId
            state.copy(userReactionsByPost = updatedMap, localLikes = updatedLikes)
        }
        viewModelScope.launch {
            socialRepository?.setPostReaction(postId, next)?.onFailure { err ->
                showToast(CollTalkError.fromThrowable(err, "reacting to post").userMessage)
            }
        }
    }

    fun addThreadedCommentToPost(
        postId: String,
        commentText: String,
        parentCommentId: String = "",
        replyToAuthorName: String = ""
    ) {
        val clean = commentText.trim()
        if (clean.isEmpty()) return
        val author = uiState.value.profile.fullName.ifBlank { "@${uiState.value.profile.username}" }
        viewModelScope.launch {
            val res = socialRepository?.addThreadedComment(
                postId = postId,
                authorName = author,
                text = clean,
                parentCommentId = parentCommentId,
                replyToAuthorName = replyToAuthorName
            )
            res?.onSuccess {
                showToast(if (parentCommentId.isNotBlank()) "Reply posted" else "Comment posted")
            }?.onFailure { err ->
                showToast(CollTalkError.fromThrowable(err, "posting comment").userMessage)
            }
        }
    }

    fun voteOnPostPoll(postId: String, optionIndex: Int) {
        viewModelScope.launch {
            socialRepository?.voteOnPostPoll(postId, optionIndex)
                ?.onSuccess { showToast("Vote recorded") }
                ?.onFailure { err -> showToast(CollTalkError.fromThrowable(err, "voting on poll").userMessage) }
        }
    }

    fun editSocialPost(
        postId: String,
        caption: String,
        category: String,
        visibility: String,
        skillsCsv: String,
        topicsCsv: String,
        repoLink: String
    ) {
        val skills = skillsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
        val topics = topicsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
        viewModelScope.launch {
            socialRepository?.editPost(postId, caption, category, visibility, skills, topics, repoLink)
                ?.onSuccess {
                    refreshExploreFeed(reset = true)
                    showToast("Post updated")
                }
                ?.onFailure { err ->
                    showToast(CollTalkError.fromThrowable(err, "editing post").userMessage)
                }
        }
    }

    fun deleteSocialPost(postId: String) {
        viewModelScope.launch {
            socialRepository?.deletePost(postId)
                ?.onSuccess {
                    _localState.update { state ->
                        state.copy(authorizedFeedPosts = state.authorizedFeedPosts.filterNot { it.id == postId })
                    }
                    showToast("Post deleted")
                }
                ?.onFailure { err ->
                    showToast(CollTalkError.fromThrowable(err, "deleting post").userMessage)
                }
        }
    }

    fun hideOrNotInterestedPost(postId: String, reason: String = "hide") {
        viewModelScope.launch {
            socialRepository?.hideContent(postId, targetType = "post", reason = reason)
                ?.onSuccess {
                    showToast(if (reason == "not_interested") "We'll show fewer posts like this" else "Post hidden from your feed")
                }
                ?.onFailure { err ->
                    showToast(CollTalkError.fromThrowable(err, "hiding post").userMessage)
                }
        }
    }

    fun muteExploreTopic(topic: String) {
        val clean = topic.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            socialRepository?.hideContent(clean.lowercase(), targetType = "topic", reason = "not_interested")
                ?.onSuccess { showToast("Muted topic: $clean") }
        }
    }

    fun sharePostToConversation(post: ExploreItem, conversationId: String) {
        sendChatMessage(
            conversationId = conversationId,
            text = "Shared a post by ${post.authorName}: ${post.caption.take(180)}",
            attachmentType = "post",
            attachmentTitle = "${post.authorName} · ${post.category}",
            attachmentSubtitle = post.caption.take(120),
            attachmentRefId = post.id
        )
        showToast("Post shared to chat")
    }

    // =========================================================================
    // PHASE 4: UNIVERSAL SEARCH (ALL 9 ENTITIES)
    // =========================================================================

    fun runUniversalSearch(query: String, category: String = "all") {
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _localState.update {
                it.copy(
                    universalSearchResult = UniversalSearchResult(query = trimmed),
                    isSearchingUniversal = false,
                    universalSearchError = null
                )
            }
            return
        }
        viewModelScope.launch {
            _localState.update { it.copy(isSearchingUniversal = true, universalSearchError = null) }
            val cloudRes = socialRepository?.universalSearch(trimmed, category)
            if (cloudRes != null && cloudRes.isSuccess) {
                val res = cloudRes.getOrThrow()
                val blocked = uiState.value.blockedUserIds
                val filtered = res.copy(
                    users = res.users.filter { it.uid != currentUserId && it.uid !in blocked },
                    posts = res.posts.filter { it.authorId !in blocked && it.id !in uiState.value.hiddenPostIds }
                )
                _localState.update {
                    it.copy(
                        universalSearchResult = filtered,
                        isSearchingUniversal = false,
                        universalSearchError = null
                    )
                }
            } else {
                // Safe local fallback over already-authorized synced state when Cloud Functions aren't deployed
                val q = trimmed.lowercase()
                val snap = uiState.value
                val exactHandleUser = if (q.startsWith("@") || !q.contains(" ")) {
                    repository.findUserByUsername(trimmed).getOrNull()
                } else null
                val localUsers = (listOfNotNull(exactHandleUser) + snap.discoverableUsers)
                    .distinctBy { it.uid }
                    .filter { u ->
                        u.uid != currentUserId && u.uid !in snap.blockedUserIds && (
                            u.displayName.contains(q, ignoreCase = true) ||
                                u.username.contains(q, ignoreCase = true) ||
                                u.institution.contains(q, ignoreCase = true) ||
                                u.skills.any { it.contains(q, ignoreCase = true) }
                            )
                    }
                val localPosts = snap.exploreFeed.filter { p ->
                    p.caption.contains(q, ignoreCase = true) ||
                        p.authorName.contains(q, ignoreCase = true) ||
                        p.category.contains(q, ignoreCase = true) ||
                        p.skills.any { it.contains(q, ignoreCase = true) } ||
                        p.topics.any { it.contains(q, ignoreCase = true) }
                }
                val fallbackResult = UniversalSearchResult(
                    query = trimmed,
                    users = localUsers,
                    communities = snap.communities.filter {
                        it.name.contains(q, ignoreCase = true) || it.description.contains(q, ignoreCase = true)
                    },
                    institutions = snap.schoolBridgeUniversities.filter {
                        it.name.contains(q, ignoreCase = true) || it.location.contains(q, ignoreCase = true)
                    },
                    posts = localPosts,
                    projects = snap.projects.filter {
                        it.title.contains(q, ignoreCase = true) || it.skills.any { s -> s.contains(q, ignoreCase = true) }
                    },
                    events = snap.campusEvents.filter {
                        it.title.contains(q, ignoreCase = true) || it.organizer.contains(q, ignoreCase = true)
                    },
                    opportunities = snap.opportunities.filter {
                        it.title.contains(q, ignoreCase = true) || it.organization.contains(q, ignoreCase = true)
                    },
                    alumni = snap.alumniDirectory.filter {
                        it.name.contains(q, ignoreCase = true) || it.company.contains(q, ignoreCase = true)
                    },
                    mentors = snap.mentors.filter {
                        it.name.contains(q, ignoreCase = true) || it.expertise.any { e -> e.contains(q, ignoreCase = true) }
                    },
                    source = "local_authorized"
                )
                _localState.update {
                    it.copy(
                        universalSearchResult = fallbackResult,
                        isSearchingUniversal = false,
                        universalSearchError = null
                    )
                }
            }
        }
    }

    // =========================================================================
    // PHASE 6 — VERIFIED CAMPUS & INSTITUTIONAL ECOSYSTEM OBSERVERS & ACTIONS
    // =========================================================================
    private var hierarchyJob: Job? = null
    private var campusScopedJob: Job? = null
    private var institutionAdminJob: Job? = null

    private fun observePhase6CampusEcosystem() {
        val repo = campusRepository ?: return
        viewModelScope.launch {
            repo.observeInstitutions().collect { list ->
                _localState.update { it.copy(institutions = list) }
            }
        }
        viewModelScope.launch {
            repo.observeMyVerificationRequests().collect { reqs ->
                _localState.update { it.copy(myVerificationRequests = reqs) }
            }
        }
        viewModelScope.launch {
            profileFlow.map { prof ->
                val instId = if (prof?.approvedVerificationStatus == "Verified") {
                    prof.verifiedInstitutionId
                } else ""
                val isAdmin = prof != null && CampusDomainEngine.canAccessInstitutionAdmin(
                    approvedVerificationStatus = prof.approvedVerificationStatus,
                    verifiedInstitutionId = prof.verifiedInstitutionId,
                    targetInstitutionId = prof.verifiedInstitutionId,
                    approvedRole = prof.approvedRole,
                )
                instId to isAdmin
            }.distinctUntilChanged().collect { (instId, isAdmin) ->
                bindCampusScopedStreams(instId)
                bindInstitutionAdminStreams(instId, isAdmin)
                if (instId.isNotBlank()) {
                    selectInstitutionForHierarchy(instId)
                }
            }
        }
    }

    private fun bindCampusScopedStreams(institutionId: String) {
        val repo = campusRepository ?: return
        campusScopedJob?.cancel()
        campusScopedJob = viewModelScope.launch {
            launch { repo.observeOfficialAnnouncements(institutionId).collect { list -> _localState.update { it.copy(officialAnnouncementDocs = list) } } }
            launch { repo.observeCommunities(institutionId).collect { list -> _localState.update { it.copy(campusCommunities = list) } } }
            launch { repo.observeClubs(institutionId).collect { list -> _localState.update { it.copy(campusClubs = list) } } }
            launch { repo.observeEvents(institutionId).collect { list -> _localState.update { it.copy(campusEventDocs = list) } } }
            launch { repo.observeAcademicResources(institutionId).collect { list -> _localState.update { it.copy(academicResourceDocs = list) } } }
            launch { repo.observeAnonymousQuestions(institutionId).collect { list -> _localState.update { it.copy(sharedAnonymousQuestions = list) } } }
            launch { repo.observeApprovedFaculty(institutionId).collect { list -> _localState.update { it.copy(approvedFacultyProfiles = list) } } }
        }
    }

    private fun bindInstitutionAdminStreams(institutionId: String, isAdmin: Boolean) {
        val repo = campusRepository ?: return
        institutionAdminJob?.cancel()
        if (!isAdmin || institutionId.isBlank()) {
            _localState.update {
                it.copy(
                    institutionVerificationRequests = emptyList(),
                    institutionMembers = emptyList(),
                    institutionReports = emptyList(),
                )
            }
            return
        }
        institutionAdminJob = viewModelScope.launch {
            launch { repo.observeInstitutionVerificationRequests(institutionId).collect { list -> _localState.update { it.copy(institutionVerificationRequests = list) } } }
            launch { repo.observeInstitutionMembers(institutionId).collect { list -> _localState.update { it.copy(institutionMembers = list) } } }
            launch { repo.observeInstitutionReports(institutionId).collect { list -> _localState.update { it.copy(institutionReports = list) } } }
        }
    }

    fun selectInstitutionForHierarchy(institutionId: String) {
        val repo = campusRepository ?: return
        if (institutionId.isBlank()) return
        _localState.update { it.copy(selectedHierarchyInstitutionId = institutionId) }
        hierarchyJob?.cancel()
        hierarchyJob = viewModelScope.launch {
            launch { repo.observeHierarchyLevel(institutionId, "campuses").collect { list -> _localState.update { it.copy(institutionCampuses = list) } } }
            launch { repo.observeHierarchyLevel(institutionId, "faculties").collect { list -> _localState.update { it.copy(institutionFaculties = list) } } }
            launch { repo.observeHierarchyLevel(institutionId, "departments").collect { list -> _localState.update { it.copy(institutionDepartments = list) } } }
            launch { repo.observeHierarchyLevel(institutionId, "programmes").collect { list -> _localState.update { it.copy(institutionProgrammes = list) } } }
            launch { repo.observeHierarchyLevel(institutionId, "batches").collect { list -> _localState.update { it.copy(institutionBatches = list) } } }
        }
    }

    fun saveSelectedInstitutionPreference(selection: InstitutionHierarchySelection) {
        val repo = campusRepository ?: return
        viewModelScope.launch {
            repo.saveSelectedInstitutionPreference(selection)
                .onSuccess { showToast("Institution preference saved (Unverified until verified).") }
                .onFailure { showToast(it.localizedMessage ?: "Could not save institution preference.") }
        }
    }

    fun submitInstitutionAdditionRequest(
        country: String,
        institutionName: String,
        city: String,
        officialDomain: String,
        website: String,
        notes: String,
    ) {
        val repo = campusRepository ?: return
        val requesterName = uiState.value.profile.fullName
        viewModelScope.launch {
            repo.submitInstitutionAdditionRequest(requesterName, country, institutionName, city, officialDomain, website, notes)
                .onSuccess { showToast("Institution addition request submitted for admin review.") }
                .onFailure { showToast(it.localizedMessage ?: "Failed to submit institution request.") }
        }
    }

    fun submitInstitutionalVerificationRequest(
        context: Context,
        institutionId: String,
        institutionName: String,
        requestedRole: String,
        verificationMethod: String,
        institutionalEmail: String,
        enrollmentId: String,
        department: String,
        programme: String,
        academicBatch: String,
        documentUri: Uri?,
        note: String,
    ) {
        val repo = campusRepository ?: return
        val requesterName = uiState.value.profile.fullName
        viewModelScope.launch {
            repo.submitVerificationRequest(
                context = context,
                requesterName = requesterName,
                institutionId = institutionId,
                institutionName = institutionName,
                requestedRole = requestedRole,
                verificationMethod = verificationMethod,
                institutionalEmail = institutionalEmail,
                enrollmentId = enrollmentId,
                department = department,
                programme = programme,
                academicBatch = academicBatch,
                documentUri = documentUri,
                note = note,
            ).onSuccess { showToast("Verification request submitted for review.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not submit verification request.") }
        }
    }

    fun verifyInstitutionalEmailInstant(institutionId: String, requestedRole: String) {
        val repo = campusRepository ?: return
        viewModelScope.launch {
            repo.verifyInstitutionalEmailViaCloudFunction(institutionId, requestedRole)
                .onSuccess { showToast("Verified institutional membership for $it.") }
                .onFailure { showToast(it.localizedMessage ?: "Instant email verification requires a verified institutional email or manual review.") }
        }
    }

    fun publishOfficialCampusAnnouncement(
        context: Context,
        headline: String,
        body: String,
        category: String,
        audience: String,
        priority: String,
        visibility: String,
        pinned: Boolean,
        expiryDays: Int?,
        attachmentUri: Uri?,
    ) {
        val repo = campusRepository ?: return
        val prof = uiState.value.profile
        viewModelScope.launch {
            repo.publishOfficialAnnouncement(
                context = context,
                institutionId = prof.verifiedInstitutionId,
                institutionName = prof.institution,
                publisherName = prof.fullName,
                publisherRole = prof.approvedRole,
                headline = headline,
                body = body,
                category = category,
                audience = audience,
                priority = priority,
                visibility = visibility,
                pinned = pinned,
                expiryDays = expiryDays,
                attachmentUri = attachmentUri,
            ).onSuccess { showToast("Official announcement published.") }
                .onFailure { showToast(it.localizedMessage ?: "Only verified official publishers can publish notices.") }
        }
    }

    fun toggleOfficialAnnouncementPin(announcementId: String, pinned: Boolean) {
        val repo = campusRepository ?: return
        viewModelScope.launch {
            repo.toggleAnnouncementPin(announcementId, pinned)
                .onFailure { showToast(it.localizedMessage ?: "Could not update pin state.") }
        }
    }

    fun deleteOfficialCampusAnnouncement(announcementId: String) {
        val repo = campusRepository ?: return
        viewModelScope.launch {
            repo.deleteOfficialAnnouncement(announcementId)
                .onSuccess { showToast("Announcement removed.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not delete announcement.") }
        }
    }

    fun createOfficialInstitutionChannel(title: String, description: String) {
        val repo = campusRepository ?: return
        val instId = uiState.value.profile.verifiedInstitutionId
        viewModelScope.launch {
            repo.createOfficialInstitutionChannel(instId, title, description)
                .onSuccess { showToast("Official institutional channel created in Chats.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not create official channel.") }
        }
    }

    fun createCampusCommunity(name: String, description: String, category: String, department: String, joinPolicy: String) {
        val repo = campusRepository ?: return
        val prof = uiState.value.profile
        val instId = if (prof.approvedVerificationStatus == "Verified") prof.verifiedInstitutionId else ""
        viewModelScope.launch {
            repo.createCommunityWithLinkedConversation(
                name = name,
                description = description,
                category = category,
                department = department,
                joinPolicy = joinPolicy,
                institutionId = instId,
                institutionName = prof.institution,
                creatorName = prof.fullName,
            ).onSuccess { showToast("Community & discussion group created.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not create community.") }
        }
    }

    fun joinCampusCommunity(communityId: String) {
        val repo = campusRepository ?: return
        val name = uiState.value.profile.fullName
        viewModelScope.launch {
            repo.joinCommunity(communityId, name)
                .onSuccess {
                    repository.upsertRecord(
                        recordId = "comm_$communityId",
                        recordType = RecordTypes.COMMUNITY_MEMBERSHIP,
                        targetId = communityId,
                        title = communityId,
                        subtitle = "Joined community",
                        category = "Community",
                        status = "Joined",
                    )
                    showToast("Joined community.")
                }
                .onFailure { showToast(it.localizedMessage ?: "Membership requires verified institution access or invitation.") }
        }
    }

    fun requestJoinCampusCommunity(communityId: String, note: String) {
        val repo = campusRepository ?: return
        val name = uiState.value.profile.fullName
        viewModelScope.launch {
            repo.requestToJoinCommunity(communityId, name, note)
                .onSuccess { showToast("Membership request sent to community moderators.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not submit join request.") }
        }
    }

    fun leaveCampusCommunity(communityId: String) {
        val repo = campusRepository ?: return
        viewModelScope.launch {
            repo.leaveCommunity(communityId)
                .onSuccess { showToast("Left community.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not leave community.") }
        }
    }

    fun createOrProposeCampusClub(
        name: String,
        description: String,
        category: String,
        facultyCoordinatorName: String,
        recruiting: Boolean,
        recruitmentNote: String,
    ) {
        val repo = campusRepository ?: return
        val state = uiState.value
        viewModelScope.launch {
            repo.createOrProposeClub(
                name = name,
                institutionId = state.profile.verifiedInstitutionId,
                institutionName = state.profile.institution,
                description = description,
                category = category,
                facultyCoordinatorName = facultyCoordinatorName,
                studentLeadName = state.profile.fullName,
                recruiting = recruiting,
                recruitmentNote = recruitmentNote,
                isOfficialPublisher = state.isOfficialPublisher,
            ).onSuccess {
                showToast(if (state.isOfficialPublisher) "Club registered and approved." else "Club proposal submitted for institutional approval.")
            }.onFailure { showToast(it.localizedMessage ?: "Could not submit club.") }
        }
    }

    fun approveOrRejectCampusClub(clubId: String, approve: Boolean) {
        val repo = campusRepository ?: return
        viewModelScope.launch {
            repo.approveOrRejectClub(clubId, approve)
                .onSuccess { showToast(if (approve) "Club approved." else "Club rejected.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not update club approval.") }
        }
    }

    fun joinCampusClub(clubId: String) {
        val repo = campusRepository ?: return
        viewModelScope.launch {
            repo.joinClub(clubId, uiState.value.profile.fullName)
                .onSuccess { showToast("Joined club.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not join club.") }
        }
    }

    fun applyToCampusClub(clubId: String, statement: String) {
        val repo = campusRepository ?: return
        viewModelScope.launch {
            repo.applyToClub(clubId, uiState.value.profile.fullName, statement)
                .onSuccess { showToast("Club recruitment application submitted.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not submit club application.") }
        }
    }

    fun createCampusEvent(
        title: String,
        description: String,
        category: String,
        venue: String,
        dateLabel: String,
        timeLabel: String,
        eligibility: String,
        visibility: String,
    ) {
        val repo = campusRepository ?: return
        val prof = uiState.value.profile
        val instId = if (prof.approvedVerificationStatus == "Verified") prof.verifiedInstitutionId else ""
        viewModelScope.launch {
            repo.createEvent(
                title = title,
                description = description,
                category = category,
                institutionId = instId,
                institutionName = prof.institution,
                organizerName = prof.fullName,
                venue = venue,
                dateLabel = dateLabel,
                timeLabel = timeLabel,
                eligibility = eligibility,
                visibility = visibility,
            ).onSuccess { showToast("Campus event published.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not publish event.") }
        }
    }

    fun registerForCampusEvent(eventId: String) {
        val repo = campusRepository ?: return
        val prof = uiState.value.profile
        viewModelScope.launch {
            repo.registerForEvent(eventId, prof.fullName)
                .onSuccess {
                    repository.upsertRecord(
                        recordId = "event_$eventId",
                        recordType = RecordTypes.EVENT_REGISTRATION,
                        targetId = eventId,
                        title = eventId,
                        subtitle = "Registered",
                        category = "Event",
                        status = "Registered",
                    )
                    showToast("Registered for event.")
                }
                .onFailure { showToast(it.localizedMessage ?: "Could not register for event.") }
        }
    }

    fun cancelCampusEventRegistration(eventId: String) {
        val repo = campusRepository ?: return
        viewModelScope.launch {
            repo.cancelEventRegistration(eventId)
                .onSuccess { showToast("Event registration cancelled.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not cancel registration.") }
        }
    }

    fun updateOrCancelCampusEvent(eventId: String, status: String, note: String) {
        val repo = campusRepository ?: return
        viewModelScope.launch {
            repo.updateOrCancelEvent(eventId, status, note)
                .onSuccess { showToast("Event status updated to $status.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not update event.") }
        }
    }

    fun loadCampusEventRegistrations(eventId: String) {
        val repo = campusRepository ?: return
        viewModelScope.launch {
            repo.loadEventRegistrations(eventId)
                .onSuccess { list -> _localState.update { it.copy(activeEventRegistrations = list) } }
                .onFailure { showToast(it.localizedMessage ?: "Could not load event participants.") }
        }
    }

    fun markCampusEventAttendance(eventId: String, registrantUid: String, attended: Boolean) {
        val repo = campusRepository ?: return
        viewModelScope.launch {
            repo.markEventAttendance(eventId, registrantUid, attended)
                .onSuccess {
                    loadCampusEventRegistrations(eventId)
                    showToast(if (attended) "Attendance marked." else "Attendance unmarked.")
                }
                .onFailure { showToast(it.localizedMessage ?: "Could not update attendance.") }
        }
    }

    fun uploadCampusAcademicResource(
        context: Context,
        title: String,
        description: String,
        subject: String,
        department: String,
        programme: String,
        semester: String,
        resourceType: String,
        visibility: String,
        fileUri: Uri?,
    ) {
        val repo = campusRepository ?: return
        val prof = uiState.value.profile
        viewModelScope.launch {
            repo.uploadAndPublishAcademicResource(
                context = context,
                institutionId = prof.verifiedInstitutionId,
                institutionName = prof.institution,
                uploaderName = prof.fullName,
                title = title,
                description = description,
                subject = subject,
                department = department,
                programme = programme,
                semester = semester,
                resourceType = resourceType,
                visibility = visibility,
                fileUri = fileUri,
            ).onSuccess { showToast("Academic resource published.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not upload academic resource.") }
        }
    }

    fun openProtectedCampusFile(context: Context, storagePath: String, fileName: String, mimeType: String) {
        viewModelScope.launch {
            storageRepository.downloadAuthenticatedToCacheFile(context, storagePath, fileName)
                .onSuccess { file ->
                    runCatching {
                        val contentUri = androidx.core.content.FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            file,
                        )
                        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                            setDataAndType(contentUri, mimeType.ifBlank { "application/pdf" })
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(android.content.Intent.createChooser(intent, "Open Academic Resource"))
                    }.onFailure {
                        showToast("Downloaded securely to cache (${file.name}), but no viewer app was found.")
                    }
                }
                .onFailure {
                    showToast("Access denied or file unavailable: ${it.localizedMessage ?: "Verified membership required."}")
                }
        }
    }

    fun reportCampusContent(targetType: String, targetId: String, reason: String) {
        val repo = campusRepository ?: return
        val instId = uiState.value.profile.verifiedInstitutionId
        viewModelScope.launch {
            repo.reportCampusContent(targetType, targetId, instId, reason)
                .onSuccess { showToast("Report submitted for moderation review.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not submit report.") }
        }
    }

    fun submitSharedAnonymousQuestion(category: String, title: String, question: String) {
        val repo = campusRepository ?: return
        val instId = uiState.value.profile.verifiedInstitutionId
        viewModelScope.launch {
            repo.submitAnonymousQuestion(instId, category, title, question)
                .onSuccess { showToast("Posted anonymously (accountable to moderation).") }
                .onFailure { showToast(it.localizedMessage ?: "Could not post anonymous question.") }
        }
    }

    fun loadSharedAnonymousAnswers(questionId: String) {
        val repo = campusRepository ?: return
        viewModelScope.launch {
            repo.loadAnonymousAnswers(questionId)
                .onSuccess { list ->
                    _localState.update { state ->
                        state.copy(anonymousAnswersByQuestion = state.anonymousAnswersByQuestion + (questionId to list))
                    }
                }
        }
    }

    fun submitSharedAnonymousAnswer(questionId: String, body: String) {
        val repo = campusRepository ?: return
        val prof = uiState.value.profile
        val isVerified = prof.approvedVerificationStatus == "Verified"
        val roleLabel = if (isVerified && prof.approvedRole.isNotBlank()) "Verified ${prof.approvedRole}" else "Peer Member"
        viewModelScope.launch {
            repo.submitAnonymousAnswer(questionId, body, roleLabel, isVerified)
                .onSuccess {
                    loadSharedAnonymousAnswers(questionId)
                    showToast("Answer posted.")
                }
                .onFailure { showToast(it.localizedMessage ?: "Could not submit answer.") }
        }
    }

    fun createInstitutionHierarchyNode(subcollection: String, name: String, code: String) {
        val repo = campusRepository ?: return
        val instId = uiState.value.profile.verifiedInstitutionId
        viewModelScope.launch {
            repo.createHierarchyNode(instId, subcollection, name, code)
                .onSuccess { showToast("Added $name to institution hierarchy.") }
                .onFailure { showToast(it.localizedMessage ?: "Only authorized institution representatives can manage hierarchy.") }
        }
    }

    fun reviewVerificationAsInstitutionAdmin(
        targetUid: String,
        requestId: String,
        decision: String,
        approvedRole: String,
        reason: String,
    ) {
        val repo = campusRepository ?: return
        val instId = uiState.value.profile.verifiedInstitutionId
        viewModelScope.launch {
            repo.reviewInstitutionMembershipAsAdmin(instId, targetUid, requestId, decision, approvedRole, reason)
                .onSuccess { showToast("Verification request marked $decision.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not update verification decision.") }
        }
    }

    fun revokeInstitutionMember(targetUid: String, reason: String) {
        val repo = campusRepository ?: return
        val instId = uiState.value.profile.verifiedInstitutionId
        viewModelScope.launch {
            repo.reviewInstitutionMembershipAsAdmin(instId, targetUid, "", "revoked", "Unassigned", reason)
                .onSuccess { showToast("Institution membership revoked immediately.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not revoke membership.") }
        }
    }

    fun resolveInstitutionReport(reportId: String, status: String, note: String) {
        val repo = campusRepository ?: return
        viewModelScope.launch {
            repo.resolveInstitutionReport(reportId, status, note)
                .onSuccess { showToast("Report updated to $status.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not update report.") }
        }
    }

    // =========================================================================
    // PHASE 7 — CAREER HUB & COLLABORATION BACKEND OBSERVERS & ACTIONS
    // =========================================================================
    private var careerPlacementScopedJob: Job? = null

    private fun observePhase7CareerHub() {
        val repo = careerRepository ?: return
        viewModelScope.launch {
            repo.observeOpportunities().collect { docs ->
                _localState.update { state ->
                    val legacy = docs.map { opp ->
                        CareerDomainEngine.toLegacyOpportunityItem(
                            opp,
                            CareerDomainEngine.evaluateOpportunityMatch(opp, state.profile),
                        )
                    }
                    state.copy(opportunityDocs = docs, opportunities = legacy)
                }
            }
        }
        viewModelScope.launch {
            repo.observeMyOpportunityApplications().collect { apps ->
                _localState.update { it.copy(myOpportunityApplications = apps) }
            }
        }
        viewModelScope.launch {
            repo.observeVerifiedAlumni().collect { alumni ->
                _localState.update { state ->
                    val legacy = alumni.map { a ->
                        AlumniMemberItem(
                            id = a.uid,
                            name = a.displayName.ifBlank { "@${a.username}" },
                            graduationYear = a.graduationYear.ifBlank { "Alumni" },
                            department = a.department.ifBlank { a.institution },
                            role = a.role.ifBlank { "Verified Alumni" },
                            company = a.institution,
                            location = a.campus.ifBlank { a.institution },
                            skills = a.skills,
                            mentorshipAvailable = a.mentorshipAvailable,
                            referralOpen = false,
                            journeySummary = a.bio,
                        )
                    }
                    state.copy(verifiedAlumniProfiles = alumni, alumniDirectory = legacy)
                }
            }
        }
        viewModelScope.launch {
            repo.observeAlumniNetworkingRequests().collect { reqs ->
                _localState.update { it.copy(alumniNetworkingRequests = reqs) }
            }
        }
        viewModelScope.launch {
            repo.observeAvailableMentors().collect { mentors ->
                _localState.update { state ->
                    val legacy = mentors.map { m ->
                        MentorItem(
                            id = m.uid,
                            name = m.displayName.ifBlank { "@${m.username}" },
                            title = m.role.ifBlank { m.department },
                            category = m.guidanceTopics.firstOrNull() ?: "Career Guidance",
                            expertise = m.guidanceTopics.ifEmpty { m.skills },
                            availability = "By request",
                            sessionDuration = "30 min",
                            activeMentees = 0,
                        )
                    }
                    state.copy(availableMentorProfiles = mentors, mentors = legacy)
                }
            }
        }
        viewModelScope.launch {
            repo.observeMentorshipRequests().collect { reqs ->
                _localState.update { it.copy(careerMentorshipRequests = reqs) }
            }
        }
        viewModelScope.launch {
            repo.observeMentorshipSessions().collect { sessions ->
                _localState.update { it.copy(careerMentorshipSessions = sessions) }
            }
        }
        viewModelScope.launch {
            repo.observeProjects().collect { projs ->
                _localState.update { state ->
                    val legacy = projs.map { CareerDomainEngine.toLegacyProjectItem(it) }
                    state.copy(projectDocs = projs, projects = legacy)
                }
            }
        }
        viewModelScope.launch {
            repo.observeSponsors().collect { sponsors ->
                _localState.update { state ->
                    val legacy = sponsors.map { s ->
                        SponsorItem(
                            id = s.id,
                            name = s.name,
                            industry = s.industry,
                            interests = s.sponsorshipInterests,
                            eligibleEvents = s.eligibleEvents,
                            geographicScope = s.geographicScope,
                            partnershipNote = s.partnershipNote,
                        )
                    }
                    state.copy(sponsorProfiles = sponsors, sponsors = legacy)
                }
            }
        }
        viewModelScope.launch {
            repo.observeSponsorshipProposals().collect { props ->
                _localState.update { it.copy(sponsorshipProposalDocs = props) }
            }
        }
        viewModelScope.launch {
            repo.observeSavedCareerContent().collect { saved ->
                _localState.update { it.copy(savedCareerContent = saved) }
            }
        }
        viewModelScope.launch {
            profileFlow.map { prof ->
                if (prof?.approvedVerificationStatus == "Verified") prof.verifiedInstitutionId else ""
            }.distinctUntilChanged().collect { verifiedInstId ->
                careerPlacementScopedJob?.cancel()
                careerPlacementScopedJob = viewModelScope.launch {
                    repo.observePlacementDrives(verifiedInstId).collect { drives ->
                        _localState.update { state ->
                            val legacy = drives.map { d ->
                                PlacementDriveItem(
                                    id = d.id,
                                    company = d.companyName,
                                    role = d.role,
                                    eligibility = d.eligibility,
                                    packageNote = d.packageRange,
                                    scheduleDate = d.scheduleDate,
                                    stage = d.status.replaceFirstChar { it.uppercase() },
                                )
                            }
                            state.copy(placementDriveDocs = drives, placementDrives = legacy)
                        }
                    }
                }
            }
        }
    }

    fun publishOpportunity(
        title: String,
        organization: String,
        type: String,
        description: String,
        eligibility: String,
        eligibleProgrammes: List<String>,
        skills: List<String>,
        location: String,
        workMode: String,
        deadline: String,
        duration: String,
        compensation: String,
        applicationMethod: String,
        officialSourceUrl: String,
    ) {
        val repo = careerRepository ?: return
        val prof = uiState.value.profile
        viewModelScope.launch {
            repo.publishOpportunity(
                profile = prof,
                title = title,
                organization = organization,
                type = type,
                description = description,
                eligibility = eligibility,
                eligibleProgrammes = eligibleProgrammes,
                minGraduationYear = 0,
                maxGraduationYear = 0,
                skills = skills,
                interests = emptyList(),
                location = location,
                workMode = workMode,
                deadline = deadline,
                duration = duration,
                compensation = compensation,
                applicationMethod = applicationMethod,
                officialSourceUrl = officialSourceUrl,
            ).onSuccess { showToast("Verified opportunity published.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not publish opportunity.") }
        }
    }

    fun submitCareerOpportunityApplication(
        context: Context,
        opportunity: OpportunityDoc,
        coverNote: String,
        portfolioUrl: String,
        resumeUri: Uri?,
        asDraft: Boolean,
        existing: OpportunityApplicationDoc?,
    ) {
        val repo = careerRepository ?: return
        val prof = uiState.value.profile
        viewModelScope.launch {
            repo.submitOrSaveOpportunityApplication(
                context = context,
                opportunity = opportunity,
                profile = prof,
                coverNote = coverNote,
                portfolioUrl = portfolioUrl,
                resumeUri = resumeUri,
                asDraft = asDraft,
                existingApplication = existing,
            ).onSuccess {
                showToast(if (asDraft) "Application draft saved." else "Application submitted.")
            }.onFailure {
                showToast(it.localizedMessage ?: "Could not save application.")
            }
        }
    }

    fun updateCareerApplicationStatus(
        opportunityId: String,
        application: OpportunityApplicationDoc,
        nextStatus: CareerApplicationStatus,
        reviewNote: String,
        isReviewer: Boolean,
    ) {
        val repo = careerRepository ?: return
        viewModelScope.launch {
            repo.updateOpportunityApplicationStatus(opportunityId, application, nextStatus, reviewNote, isReviewer)
                .onSuccess {
                    showToast("Application updated to ${nextStatus.label}.")
                    if (isReviewer) loadOpportunityApplicants(opportunityId)
                }
                .onFailure { showToast(it.localizedMessage ?: "Status update not allowed.") }
        }
    }

    fun loadOpportunityApplicants(opportunityId: String) {
        val repo = careerRepository ?: return
        viewModelScope.launch {
            repo.loadApplicationsForOpportunity(opportunityId).onSuccess { list ->
                _localState.update { state ->
                    state.copy(opportunityApplicantsByOppId = state.opportunityApplicantsByOppId + (opportunityId to list))
                }
            }
        }
    }

    fun publishPlacementDrive(
        title: String,
        role: String,
        companyName: String,
        companyDescription: String,
        companyWebsite: String,
        industry: String,
        eligibility: String,
        packageRange: String,
        scheduleDate: String,
        deadline: String,
    ) {
        val repo = careerRepository ?: return
        val prof = uiState.value.profile
        viewModelScope.launch {
            repo.publishPlacementDrive(
                profile = prof,
                title = title,
                role = role,
                companyName = companyName,
                companyDescription = companyDescription,
                companyWebsite = companyWebsite,
                industry = industry,
                eligibility = eligibility,
                packageRange = packageRange,
                scheduleDate = scheduleDate,
                deadline = deadline,
            ).onSuccess { showToast("Placement drive published.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not publish placement drive.") }
        }
    }

    fun registerForPlacementDrive(context: Context, drive: PlacementDriveDoc, cgpa: String, note: String, resumeUri: Uri?) {
        val repo = careerRepository ?: return
        val prof = uiState.value.profile
        viewModelScope.launch {
            repo.registerForPlacementDrive(context, drive, prof, cgpa, note, resumeUri)
                .onSuccess { showToast("Registered for ${drive.companyName} drive.") }
                .onFailure { showToast(it.localizedMessage ?: "Registration failed.") }
        }
    }

    fun loadPlacementDriveApplicants(driveId: String) {
        val repo = careerRepository ?: return
        viewModelScope.launch {
            repo.loadPlacementDriveApplications(driveId).onSuccess { list ->
                _localState.update { state ->
                    state.copy(placementApplicantsByDriveId = state.placementApplicantsByDriveId + (driveId to list))
                }
            }
        }
    }

    fun reviewPlacementDriveApplicant(
        driveId: String,
        app: PlacementApplicationDoc,
        nextStatus: String,
        interviewSlot: String,
        interviewLocation: String,
        reviewNote: String,
    ) {
        val repo = careerRepository ?: return
        viewModelScope.launch {
            repo.reviewPlacementApplication(driveId, app, nextStatus, interviewSlot, interviewLocation, reviewNote)
                .onSuccess {
                    showToast("Applicant status updated to $nextStatus.")
                    loadPlacementDriveApplicants(driveId)
                }
                .onFailure { showToast(it.localizedMessage ?: "Could not update placement applicant.") }
        }
    }

    fun sendAlumniNetworkingRequest(alumni: PublicProfileDoc, topic: String, note: String) {
        val repo = careerRepository ?: return
        val state = uiState.value
        val mySent = state.alumniNetworkingRequests.filter { it.senderUid == currentUserId }
        viewModelScope.launch {
            repo.sendAlumniNetworkingRequest(state.profile, alumni, topic, note, mySent)
                .onSuccess { showToast("Networking request sent to ${alumni.displayName.ifBlank { "@${alumni.username}" }}.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not send networking request.") }
        }
    }

    fun respondAlumniNetworkingRequest(requestId: String, decision: String, note: String) {
        val repo = careerRepository ?: return
        viewModelScope.launch {
            repo.respondToAlumniNetworkingRequest(requestId, decision, note)
                .onSuccess { showToast("Networking request $decision.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not update networking request.") }
        }
    }

    fun sendCareerMentorshipRequest(mentor: PublicProfileDoc, topic: String, message: String, preferredSlot: String) {
        val repo = careerRepository ?: return
        val prof = uiState.value.profile
        viewModelScope.launch {
            repo.sendMentorshipRequest(prof, mentor, topic, message, preferredSlot)
                .onSuccess { showToast("Mentorship request sent to ${mentor.displayName.ifBlank { "@${mentor.username}" }}.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not send mentorship request.") }
        }
    }

    fun respondCareerMentorshipRequest(requestId: String, decision: String, responseNote: String) {
        val repo = careerRepository ?: return
        viewModelScope.launch {
            repo.respondToMentorshipRequest(requestId, decision, responseNote)
                .onSuccess { showToast("Mentorship request marked $decision.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not update mentorship request.") }
        }
    }

    fun scheduleCareerMentorshipSession(
        request: CareerMentorshipRequestDoc,
        scheduledTimeMs: Long,
        notes: String,
        meetingLink: String,
    ) {
        val repo = careerRepository ?: return
        viewModelScope.launch {
            repo.scheduleMentorshipSession(request, scheduledTimeMs, notes, meetingLink)
                .onSuccess { showToast("Mentorship session scheduled.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not schedule session.") }
        }
    }

    fun updateCareerMentorshipSession(sessionId: String, status: String, notes: String, resources: List<String>) {
        val repo = careerRepository ?: return
        viewModelScope.launch {
            repo.updateMentorshipSession(sessionId, status, notes, resources)
                .onSuccess { showToast("Session updated ($status).") }
                .onFailure { showToast(it.localizedMessage ?: "Could not update session.") }
        }
    }

    fun createCareerProject(
        context: Context,
        title: String,
        category: String,
        description: String,
        objectives: String,
        skills: List<String>,
        openRoles: List<String>,
        duration: String,
        repoUrl: String,
        joinPolicy: String,
        mediaUri: Uri?,
    ) {
        val repo = careerRepository ?: return
        val prof = uiState.value.profile
        viewModelScope.launch {
            repo.createProjectWithTeamChat(
                context = context,
                profile = prof,
                title = title,
                category = category,
                description = description,
                objectives = objectives,
                skills = skills,
                openRoles = openRoles,
                duration = duration,
                repoUrl = repoUrl,
                joinPolicy = joinPolicy,
                mediaUri = mediaUri,
            ).onSuccess { showToast("Project & team chat created.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not create project.") }
        }
    }

    fun applyToCareerProject(projectId: String, role: String, pitch: String, portfolioUrl: String) {
        val repo = careerRepository ?: return
        val prof = uiState.value.profile
        viewModelScope.launch {
            repo.applyToProject(projectId, prof, role, pitch, portfolioUrl)
                .onSuccess {
                    showToast("Join application sent to project lead.")
                    loadCareerProjectWorkspace(projectId)
                }
                .onFailure { showToast(it.localizedMessage ?: "Could not apply to project.") }
        }
    }

    fun reviewCareerProjectApplication(
        project: ProjectDoc,
        application: ProjectApplicationDoc,
        accept: Boolean,
        reviewNote: String,
    ) {
        val repo = careerRepository ?: return
        viewModelScope.launch {
            repo.reviewProjectApplication(project, application, accept, reviewNote)
                .onSuccess {
                    showToast(if (accept) "${application.applicantName} added to team & project chat." else "Application rejected.")
                    loadCareerProjectWorkspace(project.id)
                }
                .onFailure { showToast(it.localizedMessage ?: "Could not review project application.") }
        }
    }

    fun loadCareerProjectWorkspace(projectId: String) {
        val repo = careerRepository ?: return
        viewModelScope.launch {
            repo.loadProjectWorkspace(projectId).onSuccess { snap ->
                _localState.update { state ->
                    state.copy(projectWorkspaces = state.projectWorkspaces + (projectId to snap))
                }
            }
        }
    }

    fun addCareerProjectMilestone(projectId: String, title: String, description: String, dueDate: String) {
        val repo = careerRepository ?: return
        viewModelScope.launch {
            repo.addProjectMilestone(projectId, title, description, dueDate)
                .onSuccess {
                    showToast("Milestone added.")
                    loadCareerProjectWorkspace(projectId)
                }
                .onFailure { showToast(it.localizedMessage ?: "Could not add milestone.") }
        }
    }

    fun toggleCareerProjectMilestone(projectId: String, milestone: ProjectMilestoneDoc) {
        val repo = careerRepository ?: return
        viewModelScope.launch {
            repo.toggleProjectMilestoneStatus(projectId, milestone)
                .onSuccess { loadCareerProjectWorkspace(projectId) }
                .onFailure { showToast(it.localizedMessage ?: "Could not update milestone.") }
        }
    }

    fun addCareerProjectResource(
        context: Context,
        projectId: String,
        title: String,
        description: String,
        resourceUrl: String,
        fileUri: Uri?,
    ) {
        val repo = careerRepository ?: return
        val prof = uiState.value.profile
        viewModelScope.launch {
            repo.addProjectResource(context, projectId, prof, title, description, resourceUrl, fileUri)
                .onSuccess {
                    showToast("Resource shared with project team.")
                    loadCareerProjectWorkspace(projectId)
                }
                .onFailure { showToast(it.localizedMessage ?: "Could not share resource.") }
        }
    }

    fun publishCareerProjectUpdate(projectId: String, headline: String, body: String) {
        val repo = careerRepository ?: return
        val prof = uiState.value.profile
        viewModelScope.launch {
            repo.publishProjectUpdate(projectId, prof, headline, body)
                .onSuccess {
                    showToast("Project update published.")
                    loadCareerProjectWorkspace(projectId)
                }
                .onFailure { showToast(it.localizedMessage ?: "Could not post project update.") }
        }
    }

    fun submitClubSponsorshipProposal(
        sponsor: SponsorProfileDoc,
        clubId: String,
        clubName: String,
        eventTitle: String,
        summary: String,
        sponsorshipTier: String,
        expectedAudience: String,
        budgetRange: String,
    ) {
        val repo = careerRepository ?: return
        val prof = uiState.value.profile
        viewModelScope.launch {
            repo.submitClubSponsorshipProposal(
                profile = prof,
                sponsor = sponsor,
                clubId = clubId,
                clubName = clubName,
                eventTitle = eventTitle,
                summary = summary,
                sponsorshipTier = sponsorshipTier,
                expectedAudience = expectedAudience,
                budgetRange = budgetRange,
            ).onSuccess { showToast("Sponsorship proposal submitted to ${sponsor.name}.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not submit sponsorship proposal.") }
        }
    }

    fun updateSponsorshipProposalStatus(proposalId: String, nextStatus: String, reviewNote: String) {
        val repo = careerRepository ?: return
        viewModelScope.launch {
            repo.updateSponsorshipProposalStatus(proposalId, nextStatus, reviewNote)
                .onSuccess { showToast("Proposal status updated to $nextStatus.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not update proposal status.") }
        }
    }

    fun toggleSavedCareerItem(targetId: String, targetType: String, title: String, subtitle: String) {
        val repo = careerRepository ?: return
        val currentlySaved = uiState.value.savedCareerContent.any { it.targetId == targetId }
        viewModelScope.launch {
            repo.toggleSavedCareerContent(targetId, targetType, title, subtitle, currentlySaved)
                .onSuccess { saved -> showToast(if (saved) "Saved to Career Hub." else "Removed from Saved.") }
                .onFailure { showToast(it.localizedMessage ?: "Could not update saved item.") }
        }
    }
}

private fun classifyMessageType(mimeType: String, hint: String): String {
    val lowerMime = mimeType.lowercase()
    val lowerHint = hint.lowercase()
    return when {
        lowerMime.startsWith("image/") -> "image"
        lowerMime.startsWith("video/") -> "video"
        lowerMime == "application/pdf" || lowerHint.endsWith(".pdf") -> "pdf"
        lowerMime.startsWith("audio/") -> "audio"
        else -> "document"
    }
}

private fun defaultCaptionForType(type: String): String = when (type) {
    "image" -> "Photo"
    "video" -> "Video"
    "audio", "voice" -> "Voice note"
    "pdf" -> "PDF Document"
    else -> "Document"
}

private data class PrimaryCloudBundle(
    val profile: UserProfileDoc?,
    val users: List<PublicProfileDoc>,
    val blockedUids: Set<String>,
    val conversations: List<ConversationDoc>,
    val posts: List<SharedPostDoc>
)

private data class SocialGraphBundle(
    val following: List<FollowEdgeDoc>,
    val followers: List<FollowEdgeDoc>,
    val connections: List<ConnectionEdgeDoc>,
    val hidden: List<HiddenContentDoc>,
    val notifications: List<SocialNotificationDoc>
)

private data class SocialDetailBundle(
    val drafts: List<PostDraftEntity>,
    val comments: List<PostCommentDoc>,
    val pollVotes: List<PostPollVoteDoc>,
    val storyViewers: List<StoryViewerDoc>
)

private data class SecondaryAccountBundle(
    val records: List<UserRecordDoc>,
    val privacy: UserPrivacySettingsDoc,
    val devices: List<RegisteredDeviceDoc>,
    val socialGraph: SocialGraphBundle,
    val socialDetail: SocialDetailBundle
)

private data class ActiveConversationMetaBundle(
    val members: List<ConversationMemberDoc>,
    val joinRequests: List<JoinRequestDoc>,
    val peerPresence: PresenceDoc?,
    val outbox: List<OutgoingMessageEntity>,
    val deletedForSelfIds: Set<String>
)

private data class ActiveRealtimeBundle(
    val messages: List<SharedMessageDoc>,
    val receipts: List<ConversationReceiptDoc>,
    val meta: ActiveConversationMetaBundle
)

private data class ProfilePortfolioBundle(
    val items: List<PortfolioItemDoc>,
    val reputationSummary: ReputationSummaryDoc,
    val reputationEvents: List<ReputationEventDoc>
)
