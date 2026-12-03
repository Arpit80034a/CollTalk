package com.example.ui.viewmodel

import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.demo.DemoDataAdapter
import com.example.data.model.*
import com.example.data.repository.CollTalkRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val VM_TAG = "CollTalkVM"

data class CollTalkUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val snackbarMessage: String? = null,
    val profile: UserProfileDoc = UserProfileDoc(),
    val cloudMessages: List<ChatMessageDoc> = emptyList(),
    val cloudPosts: List<SocialPostDoc> = emptyList(),
    val records: List<UserRecordDoc> = emptyList(),
    val localReactions: Map<String, String> = emptyMap(),
    val localLikes: Set<String> = emptySet(),
    val localComments: Map<String, List<Pair<String, String>>> = emptyMap(),
    val localNotificationsRead: Set<String> = emptySet(),
    val seenStories: Set<String> = emptySet(),
    val customConversations: List<ConversationItem> = emptyList()
) {
    val customFolders: List<String>
        get() = records.filter { it.recordType == RecordTypes.CUSTOM_FOLDER }.map { it.title }

    val allFolders: List<String>
        get() = (DemoDataAdapter.defaultFolders + customFolders).distinct()

    val savedTargetIds: Set<String>
        get() = records.filter { it.recordType == RecordTypes.SAVED }.map { it.targetId }.toSet()

    val registeredEventIds: Set<String>
        get() = records.filter { it.recordType == RecordTypes.EVENT_REGISTRATION }.map { it.targetId }.toSet()

    val appliedOpportunityIds: Set<String>
        get() = records.filter { it.recordType == RecordTypes.OPPORTUNITY_APPLICATION }.map { it.targetId }.toSet()

    val appliedProjectIds: Set<String>
        get() = records.filter { it.recordType == RecordTypes.PROJECT_APPLICATION }.map { it.targetId }.toSet()

    val joinedCommunityIds: Set<String>
        get() = records.filter { it.recordType == RecordTypes.COMMUNITY_MEMBERSHIP }.map { it.targetId }.toSet() +
            setOf("comm_fot_lounge", "comm_cse_2028")

    val mentorshipRequests: List<UserRecordDoc>
        get() = records.filter { it.recordType == RecordTypes.MENTORSHIP_REQUEST }

    val sponsorshipProposals: List<UserRecordDoc>
        get() = records.filter { it.recordType == RecordTypes.SPONSORSHIP_PROPOSAL }

    val anonymousQuestions: List<AnonymousQuestionItem>
        get() {
            val cloudQs = records.filter { it.recordType == RecordTypes.ANONYMOUS_QUESTION }.map { rec ->
                AnonymousQuestionItem(
                    id = rec.id,
                    category = rec.category.ifBlank { "Academic Difficulties" },
                    title = rec.title,
                    body = rec.notes.ifBlank { rec.subtitle },
                    timeAgo = "Just now",
                    answers = emptyList(),
                    helpfulCount = 1,
                    origin = DataOrigin.CONNECTED_CLOUD
                )
            }
            return cloudQs + DemoDataAdapter.anonymousQuestions
        }

    val conversations: List<ConversationItem>
        get() {
            val metaByTarget = records
                .filter { it.recordType == RecordTypes.CHAT_META }
                .associateBy { it.targetId }

            val base = customConversations + DemoDataAdapter.conversations
            val updated = base.map { conv ->
                val meta = metaByTarget[conv.id]
                val statusFlags = meta?.status.orEmpty().split(",").toSet()
                val pinned = if (meta != null) "pinned" in statusFlags else conv.pinned
                val muted = if (meta != null) "muted" in statusFlags else conv.muted
                val archived = if (meta != null) "archived" in statusFlags else conv.archived
                val readCleared = meta != null && "read" in statusFlags
                val forceUnread = meta != null && "unread" in statusFlags

                val latestCloud = cloudMessages.lastOrNull { it.conversationId == conv.id }
                val preview = when {
                    latestCloud != null && latestCloud.attachmentType != "none" ->
                        "Shared ${latestCloud.attachmentTitle.ifBlank { latestCloud.attachmentType }}"
                    latestCloud != null -> latestCloud.text
                    else -> conv.lastPreview
                }
                val timeStr = if (latestCloud != null) formatShortTime(latestCloud.createdAt?.toDate()) else conv.timestampLabel
                val senderPrefix = if (latestCloud != null) "You" else conv.lastSenderPrefix

                conv.copy(
                    pinned = pinned,
                    muted = muted,
                    archived = archived,
                    unreadCount = when {
                        forceUnread -> maxOf(1, conv.unreadCount)
                        readCleared || latestCloud != null -> 0
                        else -> conv.unreadCount
                    },
                    lastPreview = preview,
                    lastSenderPrefix = senderPrefix,
                    timestampLabel = timeStr,
                    origin = if (latestCloud != null || conv.origin == DataOrigin.CONNECTED_CLOUD) {
                        DataOrigin.CONNECTED_CLOUD
                    } else {
                        DataOrigin.DEMO_DATA
                    }
                )
            }
            return updated.sortedWith(compareByDescending<ConversationItem> { it.pinned })
        }

    val exploreFeed: List<ExploreItem>
        get() {
            val cloudFeed = cloudPosts.map { post ->
                ExploreItem(
                    id = post.id,
                    authorName = post.authorName,
                    authorHandle = post.authorHandle,
                    institution = post.institution,
                    verification = if (profile.verificationStatus == "Verified") VerificationTier.STUDENT else VerificationTier.NONE,
                    category = post.category,
                    caption = post.caption,
                    timeAgo = formatShortTime(post.createdAt?.toDate()),
                    visual = mapMediaKey(post.mediaKey),
                    mediaBadge = if (post.category == "Projects") "PROJECT" else "",
                    likesCount = post.likesCount.toInt() + if (post.id in localLikes) 1 else 0,
                    comments = localComments[post.id].orEmpty(),
                    repoLink = post.repoLink,
                    skills = post.skills,
                    origin = DataOrigin.CONNECTED_CLOUD
                )
            }
            val demoFeed = DemoDataAdapter.exploreItems.map { item ->
                item.copy(
                    likesCount = item.likesCount + if (item.id in localLikes) 1 else 0,
                    comments = item.comments + localComments[item.id].orEmpty()
                )
            }
            return cloudFeed + demoFeed
        }

    val notifications: List<AppNotificationItem>
        get() = DemoDataAdapter.notifications.map { n ->
            if (n.id in localNotificationsRead) n.copy(unread = false) else n
        }

    val unreadNotificationCount: Int
        get() = notifications.count { it.unread }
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

class CollTalkViewModel(
    private val repository: CollTalkRepository,
    private val currentUserId: String,
    private val userDisplayName: String?,
    private val userEmail: String?
) : ViewModel() {

    private val _localState = MutableStateFlow(CollTalkUiState())

    private val profileFlow: Flow<UserProfileDoc?> = repository.observeProfile(currentUserId)
        .catch { error ->
            handleStreamError("profile", error)
            emit(null)
        }

    private val messagesFlow: Flow<List<ChatMessageDoc>> = repository.observeMessages(currentUserId)
        .catch { error ->
            handleStreamError("messages", error)
            emit(emptyList())
        }

    private val postsFlow: Flow<List<SocialPostDoc>> = repository.observePosts(currentUserId)
        .catch { error ->
            handleStreamError("posts", error)
            emit(emptyList())
        }

    private val recordsFlow: Flow<List<UserRecordDoc>> = repository.observeRecords(currentUserId)
        .catch { error ->
            handleStreamError("records", error)
            emit(emptyList())
        }

    val uiState: StateFlow<CollTalkUiState> = combine(
        profileFlow,
        messagesFlow,
        postsFlow,
        recordsFlow,
        _localState
    ) { profile, messages, posts, records, local ->
        local.copy(
            isLoading = false,
            profile = profile ?: local.profile.copy(
                userId = currentUserId,
                fullName = userDisplayName?.takeIf { it.isNotBlank() } ?: local.profile.fullName
            ),
            cloudMessages = messages,
            cloudPosts = posts,
            records = records
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = CollTalkUiState(isLoading = true)
    )

    init {
        viewModelScope.launch {
            repository.ensureProfileExists(userDisplayName, userEmail).onFailure { err ->
                _localState.update { it.copy(errorMessage = err.localizedMessage) }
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
        _localState.update { it.copy(errorMessage = root.message ?: "Failed to sync $streamName") }
    }

    fun clearSnackbar() {
        _localState.update { it.copy(snackbarMessage = null) }
    }

    fun clearError() {
        _localState.update { it.copy(errorMessage = null) }
    }

    private fun showToast(message: String) {
        _localState.update { it.copy(snackbarMessage = message) }
    }

    fun messagesForConversation(conversationId: String): List<UiChatMessage> {
        val state = uiState.value
        val demo = DemoDataAdapter.seedMessagesByConversation[conversationId].orEmpty().map { msg ->
            val react = state.localReactions[msg.id] ?: msg.reaction
            msg.copy(reaction = react)
        }
        val cloud = state.cloudMessages
            .filter { it.conversationId == conversationId }
            .map { doc ->
                UiChatMessage(
                    id = doc.id,
                    conversationId = doc.conversationId,
                    senderName = doc.senderName,
                    senderColor = Color(0xFF4338CA),
                    text = doc.text,
                    timeLabel = formatShortTime(doc.createdAt?.toDate()),
                    fromSelf = doc.fromSelf,
                    delivered = true,
                    read = true,
                    attachmentType = doc.attachmentType,
                    attachmentTitle = doc.attachmentTitle,
                    attachmentSubtitle = doc.attachmentSubtitle,
                    attachmentRefId = doc.attachmentRefId,
                    replyToText = doc.replyToText,
                    reaction = state.localReactions[doc.id] ?: doc.reaction,
                    origin = DataOrigin.CONNECTED_CLOUD
                )
            }
        return demo + cloud
    }

    fun sendChatMessage(
        conversationId: String,
        text: String,
        attachmentType: String = "none",
        attachmentTitle: String? = null,
        attachmentSubtitle: String? = null,
        attachmentRefId: String? = null,
        replyToText: String? = null
    ) {
        val sender = uiState.value.profile.fullName
        viewModelScope.launch {
            repository.sendMessage(
                conversationId = conversationId,
                senderName = sender,
                text = text,
                attachmentType = attachmentType,
                attachmentTitle = attachmentTitle,
                attachmentSubtitle = attachmentSubtitle,
                attachmentRefId = attachmentRefId,
                replyToText = replyToText
            ).onFailure { err ->
                showToast("Could not send message: ${err.localizedMessage ?: "Network error"}")
            }
        }
    }

    fun reactToMessage(message: UiChatMessage, emoji: String) {
        _localState.update {
            it.copy(localReactions = it.localReactions + (message.id to emoji))
        }
        if (message.origin == DataOrigin.CONNECTED_CLOUD) {
            viewModelScope.launch {
                repository.reactToMessage(message.id, emoji)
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
                showToast("Folder '$clean' created & synced")
            }
        }
    }

    fun startNewConversation(name: String, kind: ChatKind): ConversationItem {
        val id = "conv_custom_${System.currentTimeMillis()}"
        val newConv = ConversationItem(
            id = id,
            name = name.trim().ifEmpty { "New Study Group" },
            avatarTag = if (kind == ChatKind.PERSONAL) "person" else if (kind == ChatKind.CHANNEL) "school" else "group",
            avatarColorHex = 0xFFEEF2FF,
            kind = kind,
            lastPreview = "Conversation created · Cloud synced",
            timestampLabel = "Just now",
            membersSummary = if (kind == ChatKind.PERSONAL) "Direct Message" else "Active CollTalk space",
            folderTags = listOf(if (kind == ChatKind.PERSONAL) "Personal" else if (kind == ChatKind.CHANNEL) "Channels" else "Communities"),
            origin = DataOrigin.CONNECTED_CLOUD
        )
        _localState.update { it.copy(customConversations = listOf(newConv) + it.customConversations) }
        showToast("Created ${newConv.name}")
        return newConv
    }

    fun createSocialPost(
        category: String,
        caption: String,
        mediaKey: String,
        repoLink: String,
        skillsText: String
    ) {
        val prof = uiState.value.profile
        val parsedSkills = skillsText.split(",").map { it.trim() }.filter { it.isNotEmpty() }.take(10)
        viewModelScope.launch {
            repository.createPost(
                authorName = prof.fullName,
                authorHandle = prof.username,
                institution = prof.institution,
                category = category,
                caption = caption,
                mediaKey = mediaKey,
                repoLink = repoLink,
                skills = parsedSkills
            ).onSuccess {
                showToast("Post published to Explore & Cloud")
            }.onFailure { err ->
                showToast("Failed to publish post: ${err.localizedMessage ?: "Error"}")
            }
        }
    }

    fun toggleLikePost(postId: String) {
        _localState.update { state ->
            val updated = if (postId in state.localLikes) state.localLikes - postId else state.localLikes + postId
            state.copy(localLikes = updated)
        }
    }

    fun addCommentToPost(postId: String, commentText: String) {
        val clean = commentText.trim()
        if (clean.isEmpty()) return
        val author = uiState.value.profile.fullName
        _localState.update { state ->
            val current = state.localComments[postId].orEmpty()
            state.copy(localComments = state.localComments + (postId to (current + (author to clean))))
        }
        showToast("Comment added")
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
                ).onSuccess { showToast("Saved to your Cloud bookmarks") }
            }
        }
    }

    fun toggleCommunityMembership(community: CampusCommunityItem) {
        val isJoined = community.id in uiState.value.joinedCommunityIds
        val recordId = "comm_${community.id}"
        viewModelScope.launch {
            if (isJoined && community.id !in setOf("comm_fot_lounge", "comm_cse_2028")) {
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
            repository.upsertRecord(
                recordId = "event_${event.id}",
                recordType = RecordTypes.EVENT_REGISTRATION,
                targetId = event.id,
                title = event.title,
                subtitle = "${event.dateLabel} · ${event.venue}",
                category = event.category,
                status = "Registered (Demo)",
                notes = teamName.ifBlank { "Individual entry" }
            ).onSuccess {
                showToast("Registered for ${event.title} (Saved to My Events)")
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
                status = "Saved Application (Demo)",
                notes = note.ifBlank { "Submitted academic portfolio" }
            ).onSuccess {
                showToast("Demo application recorded in My Applications")
            }
        }
    }

    fun applyToProject(project: ProjectItem, role: String, pitch: String) {
        viewModelScope.launch {
            repository.upsertRecord(
                recordId = "proj_${project.id}",
                recordType = RecordTypes.PROJECT_APPLICATION,
                targetId = project.id,
                title = project.title,
                subtitle = "Role: $role",
                category = project.category,
                status = "Request Sent",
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
                status = "Draft Proposal Saved",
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
            repository.upsertRecord(
                recordId = "verify_current",
                recordType = RecordTypes.VERIFICATION_REQUEST,
                targetId = currentUserId,
                title = "Institutional Verification Submission",
                subtitle = institutionalEmail.trim(),
                category = uiState.value.profile.role,
                status = "Pending Review",
                notes = "Enrollment Ref: ${enrollmentId.trim()}"
            )
            repository.updateProfile(verificationStatus = "Pending Verification").onSuccess {
                showToast("Verification submitted — status is now Pending Verification")
            }
        }
    }

    fun submitReport(targetTitle: String, reason: String) {
        viewModelScope.launch {
            repository.upsertRecord(
                recordId = "report_${System.currentTimeMillis()}",
                recordType = RecordTypes.REPORT,
                targetId = targetTitle.take(60),
                title = "Report: $targetTitle",
                subtitle = reason,
                category = "Safety",
                status = "Logged for Moderation"
            ).onSuccess {
                showToast("Report submitted confidentially for review")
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
                onboardingCompleted = true
            ).onSuccess {
                showToast("Welcome to CollTalk!")
            }.onFailure { err ->
                showToast("Could not save profile: ${err.localizedMessage ?: "Error"}")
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
        val parsedSkills = skillsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.take(20)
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
                showToast("Profile update failed: ${err.localizedMessage ?: "Error"}")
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
        _localState.update {
            it.copy(localNotificationsRead = DemoDataAdapter.notifications.map { n -> n.id }.toSet())
        }
        showToast("All notifications marked as read")
    }

    fun markNotificationRead(id: String) {
        _localState.update { it.copy(localNotificationsRead = it.localNotificationsRead + id) }
    }
}
