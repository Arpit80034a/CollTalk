package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.*
import com.example.data.repository.CollTalkRepository
import com.example.data.repository.StorageRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val VM_TAG = "CollTalkVM"

data class CollTalkUiState(
    val isLoading: Boolean = true,
    val currentUserId: String = "",
    val errorState: CollTalkError? = null,
    val errorMessage: String? = null,
    val snackbarMessage: String? = null,
    val uploadProgress: Float? = null,
    val profile: UserProfileDoc = UserProfileDoc(),
    val discoverableUsers: List<PublicProfileDoc> = emptyList(),
    val blockedUserIds: Set<String> = emptySet(),
    val sharedConversations: List<ConversationDoc> = emptyList(),
    val activeConversationId: String? = null,
    val activeSharedMessages: List<SharedMessageDoc> = emptyList(),
    val activeReceipts: List<ConversationReceiptDoc> = emptyList(),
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
    val localReactions: Map<String, String> = emptyMap(),
    val localLikes: Set<String> = emptySet(),
    val localComments: Map<String, List<Pair<String, String>>> = emptyMap(),
    val localNotificationsRead: Set<String> = emptySet(),
    val seenStories: Set<String> = emptySet()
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
                    val peerUid = if (doc.type == "direct") doc.memberIds.firstOrNull { it != currentUserId } else null
                    val peerProfile = peerUid?.let { usersByUid[it] }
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
                    ConversationItem(
                        id = doc.conversationId.ifBlank { doc.id },
                        name = displayTitle,
                        avatarTag = when (kind) {
                            ChatKind.PERSONAL -> "person"
                            ChatKind.CHANNEL -> "school"
                            else -> "group"
                        },
                        avatarColorHex = if (kind == ChatKind.PERSONAL) 0xFFEDE9FE else 0xFFE0F2FE,
                        kind = kind,
                        verification = if (peerProfile?.approvedVerificationStatus == "Verified") VerificationTier.STUDENT else VerificationTier.NONE,
                        lastSenderPrefix = senderPrefix,
                        lastPreview = doc.lastMessagePreview.ifBlank { "Start messaging" },
                        timestampLabel = formatShortTime((doc.lastMessageAt ?: doc.updatedAt)?.toDate()),
                        unreadCount = 0,
                        membersSummary = if (kind == ChatKind.PERSONAL) {
                            peerProfile?.institution?.ifBlank { "Direct Message" } ?: "Direct Message"
                        } else {
                            "${doc.memberIds.size} members"
                        },
                        typingIndicator = null,
                        pinnedMessage = doc.pinnedMessageText.takeIf { it.isNotBlank() },
                        folderTags = listOf(
                            when (kind) {
                                ChatKind.PERSONAL -> "Personal"
                                ChatKind.CHANNEL -> "Channels"
                                else -> "Communities"
                            }
                        ),
                        origin = DataOrigin.CONNECTED_CLOUD
                    )
                }

            val updated = realConversations.map { conv ->
                val meta = metaByTarget[conv.id]
                val statusFlags = meta?.status.orEmpty().split(",").toSet()
                val pinned = if (meta != null) "pinned" in statusFlags else conv.pinned
                val muted = if (meta != null) "muted" in statusFlags else conv.muted
                val archived = if (meta != null) "archived" in statusFlags else conv.archived
                val readCleared = meta != null && "read" in statusFlags
                val forceUnread = meta != null && "unread" in statusFlags

                conv.copy(
                    pinned = pinned,
                    muted = muted,
                    archived = archived,
                    unreadCount = when {
                        forceUnread -> maxOf(1, conv.unreadCount)
                        readCleared -> 0
                        else -> conv.unreadCount
                    }
                )
            }
            return updated.sortedWith(compareByDescending<ConversationItem> { it.pinned })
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
    private val storageRepository: StorageRepository = StorageRepository()
) : ViewModel() {

    private val _localState = MutableStateFlow(CollTalkUiState(currentUserId = currentUserId))
    private val _activeConversationId = MutableStateFlow<String?>(null)
    private val _syncGeneration = MutableStateFlow(0)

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
                repository.observeConversationMessages(convId)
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

    private val primaryCloudFlow = combine(
        profileFlow,
        discoverableFlow,
        blockedFlow,
        conversationsFlow,
        postsFlow
    ) { profile, users, blocks, convs, posts ->
        PrimaryCloudBundle(profile, users, blocks.map { it.blockedUid }.toSet(), convs, posts)
    }

    val uiState: StateFlow<CollTalkUiState> = combine(
        primaryCloudFlow,
        activeMessagesFlow,
        activeReceiptsFlow,
        recordsFlow,
        _localState
    ) { primary, activeMsgs, receipts, records, local ->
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
            activeSharedMessages = activeMsgs,
            activeReceipts = receipts,
            sharedPosts = primary.posts,
            records = records
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = CollTalkUiState(isLoading = true, currentUserId = currentUserId)
    )

    init {
        initializeAccount()
    }

    private fun initializeAccount() {
        viewModelScope.launch {
            repository.ensureProfileExists(userDisplayName, userEmail).onFailure { err ->
                reportError("account initialization", err)
            }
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
        _activeConversationId.value = conversationId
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

    fun messagesForConversation(conversationId: String): List<UiChatMessage> {
        val state = uiState.value
        val usersByUid = state.discoverableUsers.associateBy { it.uid }

        return state.activeSharedMessages
            .filter { it.conversationId == conversationId }
            .map { doc ->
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

                UiChatMessage(
                    id = doc.id,
                    conversationId = doc.conversationId,
                    senderName = senderDisplay,
                    senderColor = if (ownedByMe) Color(0xFF4338CA) else Color(0xFF0D9488),
                    text = if (doc.deleted) "This message was deleted" else doc.text,
                    timeLabel = formatShortTime(doc.createdAt?.toDate()),
                    fromSelf = ownedByMe,
                    delivered = doc.createdAt != null,
                    read = state.activeReceipts.any { it.uid != currentUserId && it.lastReadMessageId == doc.id },
                    attachmentType = if (doc.messageType == "text") "none" else doc.messageType,
                    attachmentTitle = doc.attachmentTitle,
                    attachmentSubtitle = doc.attachmentSubtitle,
                    attachmentRefId = doc.attachmentRefId,
                    replyToText = doc.replyToPreview,
                    reaction = firstReaction,
                    origin = DataOrigin.CONNECTED_CLOUD
                )
            }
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
                    showToast(mapped.userMessage)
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
                institutionId = uiState.value.profile.institutionId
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

    fun sendChatMessage(
        conversationId: String,
        text: String,
        attachmentType: String = "none",
        attachmentTitle: String? = null,
        attachmentSubtitle: String? = null,
        attachmentRefId: String? = null,
        replyToText: String? = null,
        attachmentUrl: String? = null,
        attachmentStoragePath: String? = null
    ) {
        val messageType = if (attachmentType == "none") "text" else attachmentType
        viewModelScope.launch {
            repository.sendSharedMessage(
                conversationId = conversationId,
                text = text,
                messageType = messageType,
                attachmentUrl = attachmentUrl,
                attachmentStoragePath = attachmentStoragePath,
                attachmentTitle = attachmentTitle,
                attachmentSubtitle = attachmentSubtitle,
                attachmentRefId = attachmentRefId,
                replyToPreview = replyToText
            ).onFailure { err ->
                val mapped = CollTalkError.fromThrowable(err, "sending message")
                showToast(mapped.userMessage)
            }
        }
    }

    fun uploadAndSendChatMedia(context: Context, conversationId: String, uri: Uri) {
        viewModelScope.launch {
            _localState.update { it.copy(uploadProgress = 0.05f) }
            storageRepository.uploadChatAttachment(
                context = context,
                conversationId = conversationId,
                uri = uri,
                onProgress = { p -> _localState.update { it.copy(uploadProgress = p) } }
            ).onSuccess { result ->
                _localState.update { it.copy(uploadProgress = null) }
                val type = if (result.mimeType.startsWith("image/")) "image" else "pdf"
                sendChatMessage(
                    conversationId = conversationId,
                    text = if (type == "image") "Shared a photo: ${result.fileName}" else "Shared ${result.fileName}",
                    attachmentType = type,
                    attachmentTitle = result.fileName,
                    attachmentSubtitle = "${(result.sizeBytes / 1024).coerceAtLeast(1)} KB · ${result.mimeType}",
                    attachmentStoragePath = result.storagePath
                )
                showToast("Uploaded ${result.fileName}")
            }.onFailure { err ->
                _localState.update { it.copy(uploadProgress = null) }
                val mapped = CollTalkError.fromThrowable(err, "file upload")
                showToast(mapped.userMessage)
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
        _localState.update {
            it.copy(localReactions = it.localReactions + (message.id to emoji))
        }
        viewModelScope.launch {
            repository.reactToSharedMessage(message.conversationId, message.id, emoji)
                .onFailure { err ->
                    val mapped = CollTalkError.fromThrowable(err, "message reaction")
                    showToast(mapped.userMessage)
                }
        }
    }

    fun updateChatMeta(conversation: ConversationItem, action: String) {
        val currentFlags = mutableSetOf<String>()
        if (conversation.pinned) currentFlags.add("pinned")
        if (conversation.muted) currentFlags.add("muted")
        if (conversation.archived) currentFlags.add("archived")
        when (action) {
            "pin" -> if ("pinned" in currentFlags) currentFlags.remove("pinned") else currentFlags.add("pinned")
            "mute" -> if ("muted" in currentFlags) currentFlags.remove("muted") else currentFlags.add("muted")
            "archive" -> if ("archived" in currentFlags) currentFlags.remove("archived") else currentFlags.add("archived")
            "read" -> {
                currentFlags.remove("unread")
                currentFlags.add("read")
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
                status = statusValue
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

    fun saveOnboarding(
        fullName: String,
        username: String,
        role: String,
        institution: String,
        faculty: String,
        programme: String,
        graduationYear: String,
        interests: List<String>
    ) {
        viewModelScope.launch {
            repository.updateProfile(
                fullName = fullName,
                username = username,
                role = role,
                institution = institution,
                faculty = faculty,
                programme = programme,
                graduationYear = graduationYear,
                interests = interests,
                onboardingCompleted = true,
                tosAccepted = true
            ).onSuccess {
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

private data class PrimaryCloudBundle(
    val profile: UserProfileDoc?,
    val users: List<PublicProfileDoc>,
    val blockedUids: Set<String>,
    val conversations: List<ConversationDoc>,
    val posts: List<SharedPostDoc>
)
