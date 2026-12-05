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
import com.example.data.model.*
import com.example.data.repository.CollTalkRepository
import com.example.data.repository.StorageRepository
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
    val lastReadTimestampsByConv: Map<String, Long> = emptyMap()
) {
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

    val exploreFeed: List<ExploreItem>
        get() = sharedPosts
            .filter { it.authorId !in blockedUserIds }
            .map { post ->
                ExploreItem(
                    id = post.id,
                    authorName = post.authorName.ifBlank { "CollTalk Member" },
                    authorHandle = post.authorHandle.ifBlank { "member" },
                    institution = post.institution.ifBlank { "CollTalk Network" },
                    verification = VerificationTier.NONE,
                    category = post.category,
                    caption = post.caption,
                    timeAgo = formatShortTime(post.createdAt?.toDate()),
                    visual = mapMediaKey(post.mediaKey),
                    mediaBadge = if (post.category == "Projects") "PROJECT" else "",
                    likesCount = post.reactionCount.toInt() + if (post.id in localLikes) 1 else 0,
                    comments = localComments[post.id].orEmpty(),
                    repoLink = post.repoLink,
                    skills = post.skills,
                    origin = DataOrigin.CONNECTED_CLOUD
                )
            }

    val unreadNotificationCount: Int
        get() = notifications.count { it.unread && it.id !in localNotificationsRead }

    val realProjectsCount: Int
        get() = projects.count { it.ownerName == profile.fullName && profile.fullName.isNotBlank() } +
            records.count { it.recordType == RecordTypes.PROJECT_APPLICATION }

    val realContributionsCount: Int
        get() = sharedPosts.count { it.authorId == currentUserId } +
            records.count { it.recordType == RecordTypes.ANONYMOUS_QUESTION }

    val realConnectionsCount: Int
        get() = sharedConversations.count { it.type == "direct" }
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
    private val appContext: Context? = null
) : ViewModel() {

    private val localDb: MessagingLocalDb? = appContext?.let { MessagingLocalDb.getInstance(it) }
    private val messagingDao = localDb?.messagingDao()

    private val _localState = MutableStateFlow(CollTalkUiState(currentUserId = currentUserId))
    private val _activeConversationId = MutableStateFlow<String?>(null)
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

    private val secondaryAccountFlow = combine(
        recordsFlow,
        privacySettingsFlow,
        registeredDevicesFlow
    ) { records, privacy, devices ->
        SecondaryAccountBundle(records, privacy, devices)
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

    val uiState: StateFlow<CollTalkUiState> = combine(
        primaryCloudFlow,
        activeRealtimeFlow,
        secondaryAccountFlow,
        _localState
    ) { primary, realtime, secondary, local ->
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
            registeredDevices = secondary.devices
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
            val visible = uiState.value.privacySettings.lastSeenVisibility != "nobody"
            repository.updatePresence(online = online, visible = visible)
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
                repository.updateProfile(profileImageUrl = result.downloadUrl)
                showToast("Profile photo updated")
            }.onFailure { err ->
                _localState.update { it.copy(uploadProgress = null) }
                val mapped = CollTalkError.fromThrowable(err, "photo upload")
                showToast(mapped.userMessage)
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
    }

    fun markAllNotificationsRead() {
        _localState.update { state ->
            state.copy(localNotificationsRead = state.notifications.map { n -> n.id }.toSet())
        }
        showToast("All notifications marked as read")
    }

    fun markNotificationRead(id: String) {
        _localState.update { it.copy(localNotificationsRead = it.localNotificationsRead + id) }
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

private data class SecondaryAccountBundle(
    val records: List<UserRecordDoc>,
    val privacy: UserPrivacySettingsDoc,
    val devices: List<RegisteredDeviceDoc>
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
