package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.data.FeatureFlags
import com.example.data.model.ChatKind
import com.example.data.model.ConversationItem
import com.example.data.model.ConversationMemberDoc
import com.example.data.model.JoinRequestDoc
import com.example.data.model.MessageDeliveryState
import com.example.data.model.PublicProfileDoc
import com.example.data.model.UiChatMessage
import com.example.media.CameraCaptureDialog
import com.example.media.RecordedVoiceNote
import com.example.media.VoiceNotePlayerBubble
import com.example.media.VoiceNoteRecorderBar
import com.example.media.VoiceNoteRecorderController
import com.example.ui.components.*
import com.example.ui.theme.LocalCollTalkColors
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ConversationScreen(
    conversation: ConversationItem,
    currentUserId: String,
    messages: List<UiChatMessage>,
    allConversations: List<ConversationItem> = emptyList(),
    members: List<ConversationMemberDoc> = emptyList(),
    joinRequests: List<JoinRequestDoc> = emptyList(),
    discoverableUsers: List<PublicProfileDoc> = emptyList(),
    showBackButton: Boolean = true,
    uploadProgress: Float? = null,
    isLoadingOlder: Boolean = false,
    hasMoreOlder: Boolean = true,
    onBack: () -> Unit,
    onSendMessage: (
        text: String,
        attachmentType: String,
        attachmentTitle: String?,
        attachmentSubtitle: String?,
        attachmentRefId: String?,
        replyToText: String?
    ) -> Unit,
    onTypingChanged: (String) -> Unit = {},
    onUploadMedia: (Uri) -> Unit = {},
    onUploadMultipleMedia: (List<Uri>) -> Unit = {},
    onSendCapturedPhoto: (File, String) -> Unit = { _, _ -> },
    onSendVoiceNote: (RecordedVoiceNote) -> Unit = {},
    onCancelUpload: () -> Unit = {},
    onRetryFailedMessage: (String) -> Unit = {},
    onCancelOutgoingMessage: (String) -> Unit = {},
    onLoadOlderMessages: () -> Unit = {},
    onReactToMessage: (UiChatMessage, String) -> Unit,
    onEditMessage: (UiChatMessage, String) -> Unit = { _, _ -> },
    onDeleteForSelf: (UiChatMessage) -> Unit = {},
    onDeleteForEveryone: (UiChatMessage) -> Unit = {},
    onPinMessage: (UiChatMessage) -> Unit = {},
    onForwardMessages: (targetConversationId: String, messages: List<UiChatMessage>) -> Unit = { _, _ -> },
    onSaveMessage: (UiChatMessage) -> Unit = {},
    onReportMessage: (UiChatMessage, String) -> Unit = { _, _ -> },
    onResolveAttachmentFile: suspend (storagePath: String, fileName: String?) -> File? = { _, _ -> null },
    onToggleMute: () -> Unit = {},
    onAddMemberByUsername: (String) -> Unit = {},
    onRemoveMember: (String) -> Unit = {},
    onUpdateMemberRole: (String, String) -> Unit = { _, _ -> },
    onUpdateDetails: (String, String, Boolean, Boolean) -> Unit = { _, _, _, _ -> },
    onResolveJoinRequest: (String, Boolean) -> Unit = { _, _ -> },
    onOpenProject: (String) -> Unit,
    onOpenOpportunity: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val ext = LocalCollTalkColors.current
    val listState = rememberLazyListState()

    var inputText by remember(conversation.id) { mutableStateOf("") }
    var showPinnedBanner by remember(conversation.id, conversation.pinnedMessage) {
        mutableStateOf(conversation.pinnedMessage != null)
    }
    var replyingTo by remember(conversation.id) { mutableStateOf<UiChatMessage?>(null) }
    var selectedMsgForActions by remember { mutableStateOf<UiChatMessage?>(null) }
    var selectedMessageIds by remember(conversation.id) { mutableStateOf(setOf<String>()) }
    var showForwardDialog by remember { mutableStateOf(false) }
    var forwardPayload by remember { mutableStateOf<List<UiChatMessage>>(emptyList()) }
    var editingMessage by remember { mutableStateOf<UiChatMessage?>(null) }
    var reportingMessage by remember { mutableStateOf<UiChatMessage?>(null) }
    var fullScreenImageFile by remember { mutableStateOf<File?>(null) }

    var showAttachmentSheet by remember { mutableStateOf(false) }
    var showEmojiBar by remember { mutableStateOf(false) }
    var showInfoSheet by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }

    // Real CameraX & AAC Voice Note states
    var showCameraDialog by remember { mutableStateOf(false) }
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var isRecordingVoice by remember(conversation.id) { mutableStateOf(false) }
    var showMicPermissionDeniedDialog by remember { mutableStateOf(false) }
    var voiceErrorMessage by remember { mutableStateOf<String?>(null) }
    val voiceRecorderController = remember(context) { VoiceNoteRecorderController(context) }

    DisposableEffect(voiceRecorderController) {
        onDispose { voiceRecorderController.release() }
    }

    if (showBackButton) {
        BackHandler {
            if (selectedMessageIds.isNotEmpty()) {
                selectedMessageIds = emptySet()
            } else {
                onBack()
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        showCameraDialog = true
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            isRecordingVoice = true
        } else {
            showMicPermissionDeniedDialog = true
        }
    }

    val multiVisualMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) onUploadMultipleMedia(uris)
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) onUploadMedia(uri)
    }

    val visibleMessages = remember(messages, searchQuery) {
        if (searchQuery.isBlank()) messages
        else messages.filter {
            it.text.contains(searchQuery, ignoreCase = true) ||
                it.attachmentTitle.contains(searchQuery, ignoreCase = true)
        }
    }

    LaunchedEffect(visibleMessages.size) {
        if (visibleMessages.isNotEmpty() && !isLoadingOlder) {
            listState.animateScrollToItem(visibleMessages.lastIndex)
        }
    }

    fun openExternalFile(file: File, mimeType: String) {
        runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Open attachment"))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ext.chatCanvas)
            .imePadding()
    ) {
        // Conversation Header OR Contextual Multi-Selection Bar
        Surface(
            color = MaterialTheme.colorScheme.background,
            shadowElevation = 0.dp
        ) {
            Column {
                if (selectedMessageIds.isNotEmpty()) {
                    val selectedMsgs = visibleMessages.filter { it.id in selectedMessageIds }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                            .testTag("message_selection_bar"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { selectedMessageIds = emptySet() }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear selection")
                        }
                        Text(
                            text = "${selectedMsgs.size} selected",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                val combined = selectedMsgs.joinToString("\n") { "${it.senderName}: ${it.text}" }
                                clipboard.setText(AnnotatedString(combined))
                                selectedMessageIds = emptySet()
                            },
                            modifier = Modifier.testTag("selection_copy_button")
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy selected")
                        }
                        IconButton(
                            onClick = {
                                forwardPayload = selectedMsgs
                                showForwardDialog = true
                                selectedMessageIds = emptySet()
                            },
                            modifier = Modifier.testTag("selection_forward_button")
                        ) {
                            Icon(Icons.Outlined.Forward, contentDescription = "Forward selected")
                        }
                        IconButton(
                            onClick = {
                                selectedMsgs.forEach { onDeleteForSelf(it) }
                                selectedMessageIds = emptySet()
                            },
                            modifier = Modifier.testTag("selection_delete_button")
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Delete selected for me")
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showBackButton) {
                            IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                            }
                        } else {
                            Spacer(Modifier.width(10.dp))
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showInfoSheet = true }
                                .padding(vertical = 2.dp)
                                .testTag("chat_header_info_trigger"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ParticipantAvatar(
                                avatarUrl = conversation.avatarUrl,
                                avatarTag = conversation.avatarTag,
                                tintBgHex = conversation.avatarColorHex,
                                size = 40.dp,
                                online = conversation.online
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = conversation.name,
                                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    VerifiedCheckBadge(tier = conversation.verification, size = 14.dp)
                                }
                                val subtitleText = when {
                                    !conversation.typingIndicator.isNullOrBlank() -> conversation.typingIndicator
                                    conversation.lastSeenLabel.isNotBlank() -> conversation.lastSeenLabel
                                    else -> conversation.membersSummary
                                }
                                Text(
                                    text = subtitleText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (!conversation.typingIndicator.isNullOrBlank() || conversation.online) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        ext.textSecondary
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Strictly hide call controls when WebRTC calling backend is disabled or on official channels
                        if (FeatureFlags.webrtcCallsEnabled && !conversation.isOfficialChannel) {
                            IconButton(onClick = {}, modifier = Modifier.testTag("chat_voice_call_button")) {
                                Icon(Icons.Outlined.Call, contentDescription = "Voice Call", modifier = Modifier.size(21.dp))
                            }
                            IconButton(onClick = {}, modifier = Modifier.testTag("chat_video_call_button")) {
                                Icon(Icons.Outlined.Videocam, contentDescription = "Video Call", modifier = Modifier.size(22.dp))
                            }
                        }

                        IconButton(
                            onClick = { isSearching = !isSearching },
                            modifier = Modifier.testTag("chat_search_messages_button")
                        ) {
                            Icon(Icons.Outlined.Search, contentDescription = "Search in Chat", modifier = Modifier.size(21.dp))
                        }
                        IconButton(
                            onClick = { showInfoSheet = true },
                            modifier = Modifier.testTag("chat_info_button")
                        ) {
                            Icon(Icons.Outlined.Info, contentDescription = "Conversation Info", modifier = Modifier.size(21.dp))
                        }
                    }
                }

                if (isSearching) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search messages or attachments...") },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = {
                                searchQuery = ""
                                isSearching = false
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close search")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .testTag("chat_search_messages_input")
                    )
                }
                ThinHairlineDivider()
            }
        }

        // Dismissible Pinned Message Banner
        if (showPinnedBanner && conversation.pinnedMessage != null) {
            Surface(
                color = ext.primarySoft,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PushPin,
                        contentDescription = "Pinned",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pinned message",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = conversation.pinnedMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { showPinnedBanner = false },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss pinned banner",
                            tint = ext.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            ThinHairlineDivider()
        }

        // Messages list
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (visibleMessages.isEmpty()) {
                item {
                    CollTalkEmptyState(
                        icon = Icons.Outlined.ChatBubbleOutline,
                        title = if (searchQuery.isNotBlank()) "No matching messages" else "No messages yet",
                        subtitle = if (searchQuery.isNotBlank()) {
                            "No messages in this conversation matched \"$searchQuery\"."
                        } else if (conversation.isOfficialChannel && !conversation.canCurrentUserPublish) {
                            "Official announcements from authorized administrators will appear here."
                        } else {
                            "Send a message, capture a photo, attach a document or record a voice note."
                        }
                    )
                }
            } else {
                // Pagination trigger for older messages
                if (messages.size >= 40 && hasMoreOlder && searchQuery.isBlank()) {
                    item(key = "load_older_btn") {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isLoadingOlder) {
                                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            } else {
                                TextButton(
                                    onClick = onLoadOlderMessages,
                                    modifier = Modifier.testTag("load_older_messages_button")
                                ) {
                                    Text("Load older messages")
                                }
                            }
                        }
                    }
                }

                items(visibleMessages, key = { it.id }) { msg ->
                    val isSelected = msg.id in selectedMessageIds
                    MessageBubbleRow(
                        message = msg,
                        isSelected = isSelected,
                        onTap = {
                            if (selectedMessageIds.isNotEmpty()) {
                                selectedMessageIds = if (isSelected) selectedMessageIds - msg.id else selectedMessageIds + msg.id
                            }
                        },
                        onLongPress = {
                            if (selectedMessageIds.isNotEmpty()) {
                                selectedMessageIds = if (isSelected) selectedMessageIds - msg.id else selectedMessageIds + msg.id
                            } else {
                                selectedMsgForActions = msg
                            }
                        },
                        onRetry = { onRetryFailedMessage(msg.clientMessageId) },
                        onCancelOutgoing = { onCancelOutgoingMessage(msg.clientMessageId) },
                        onResolveAttachmentFile = {
                            onResolveAttachmentFile(msg.attachmentStoragePath, msg.attachmentTitle.takeIf { it.isNotBlank() })
                        },
                        onOpenFullImage = { file -> fullScreenImageFile = file },
                        onOpenExternalFile = { file, mime -> openExternalFile(file, mime) },
                        onOpenProject = onOpenProject,
                        onOpenOpportunity = onOpenOpportunity
                    )
                }
            }

            if (!conversation.typingIndicator.isNullOrBlank()) {
                item(key = "typing_indicator") {
                    Text(
                        text = conversation.typingIndicator,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 8.dp, top = 4.dp)
                    )
                }
            }
        }

        // Active upload progress bar with real Cancel button
        if (uploadProgress != null) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.5.dp, ext.divider)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Uploading attachment (${(uploadProgress * 100).toInt()}%)...",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { uploadProgress },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    TextButton(
                        onClick = onCancelUpload,
                        modifier = Modifier.testTag("cancel_upload_button")
                    ) {
                        Text("Cancel")
                    }
                }
            }
        }

        // Official Channel Read-Only Subscriber Enforcement
        if (conversation.isOfficialChannel && !conversation.canCurrentUserPublish) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("channel_readonly_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Campaign,
                        contentDescription = null,
                        tint = ext.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Only authorized administrators can publish in this channel.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary
                    )
                }
            }
        } else {
            // Optional Reply preview bar
            replyingTo?.let { target ->
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(0.5.dp, ext.divider)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(28.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Replying to ${target.senderName}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = target.text,
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { replyingTo = null }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancel reply", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Quick emoji bar
            if (showEmojiBar) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        listOf("👍", "🔥", "🎉", "💡", "📚", "🚀", "🙌", "✅").forEach { emoji ->
                            Text(
                                text = emoji,
                                fontSize = 22.sp,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        inputText += emoji
                                        onTypingChanged(inputText)
                                    }
                                    .padding(6.dp)
                            )
                        }
                    }
                }
            }

            if (voiceErrorMessage != null) {
                Surface(color = MaterialTheme.colorScheme.errorContainer) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(voiceErrorMessage!!, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        IconButton(onClick = { voiceErrorMessage = null }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            // Real AAC Voice Note Recorder Bar OR Standard Bottom Composer
            if (isRecordingVoice) {
                Box(modifier = Modifier.navigationBarsPadding()) {
                    VoiceNoteRecorderBar(
                        controller = voiceRecorderController,
                        onCancel = { isRecordingVoice = false },
                        onSendVoiceNote = { note ->
                            isRecordingVoice = false
                            onSendVoiceNote(note)
                        },
                        onError = { err -> voiceErrorMessage = err }
                    )
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    tonalElevation = 1.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { showEmojiBar = !showEmojiBar },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SentimentSatisfied,
                                contentDescription = "Emoji",
                                tint = ext.textSecondary
                            )
                        }

                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(22.dp),
                            color = ext.chipUnselected
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                androidx.compose.foundation.text.BasicTextField(
                                    value = inputText,
                                    onValueChange = {
                                        inputText = it
                                        onTypingChanged(it)
                                    },
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    maxLines = 4,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(vertical = 10.dp)
                                        .testTag("message_composer_input"),
                                    decorationBox = { inner ->
                                        if (inputText.isEmpty()) {
                                            Text(
                                                text = "Message...",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = ext.textSecondary
                                            )
                                        }
                                        inner()
                                    }
                                )
                                // Direct CameraX capture shortcut inside composer
                                IconButton(
                                    onClick = {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.CAMERA
                                        ) == PackageManager.PERMISSION_GRANTED
                                        hasCameraPermission = granted
                                        if (granted) {
                                            showCameraDialog = true
                                        } else {
                                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                        }
                                    },
                                    modifier = Modifier.size(36.dp).testTag("chat_camera_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.PhotoCamera,
                                        contentDescription = "Capture photo with camera",
                                        tint = ext.textSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = { showAttachmentSheet = true },
                            modifier = Modifier.size(38.dp).testTag("chat_attach_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AttachFile,
                                contentDescription = "Attach photos, videos, PDFs, documents or audio",
                                tint = ext.textSecondary
                            )
                        }

                        val hasText = inputText.isNotBlank()
                        IconButton(
                            onClick = {
                                if (hasText) {
                                    onSendMessage(inputText.trim(), "none", null, null, null, replyingTo?.text)
                                    inputText = ""
                                    replyingTo = null
                                    showEmojiBar = false
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        isRecordingVoice = true
                                    } else {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            },
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .testTag("chat_send_button")
                        ) {
                            Icon(
                                imageVector = if (hasText) Icons.AutoMirrored.Rounded.Send else Icons.Outlined.Mic,
                                contentDescription = if (hasText) "Send message" else "Record voice note",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    // Real CameraX Capture Dialog
    if (showCameraDialog) {
        CameraCaptureDialog(
            hasCameraPermission = hasCameraPermission,
            onRequestPermission = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
            onDismiss = { showCameraDialog = false },
            onSendCapturedPhoto = { file, caption ->
                showCameraDialog = false
                onSendCapturedPhoto(file, caption)
            }
        )
    }

    // Graceful Microphone Permission Denied Fallback
    if (showMicPermissionDeniedDialog) {
        AlertDialog(
            onDismissRequest = { showMicPermissionDeniedDialog = false },
            icon = { Icon(Icons.Outlined.MicOff, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Microphone Permission Required") },
            text = {
                Text("CollTalk needs microphone access only when you tap the mic button to record a voice note. You can grant access in App Settings.")
            },
            confirmButton = {
                Button(onClick = {
                    showMicPermissionDeniedDialog = false
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    )
                    context.startActivity(intent)
                }) { Text("Open Settings") }
            },
            dismissButton = {
                TextButton(onClick = { showMicPermissionDeniedDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Attachment Picker Bottom Sheet (Camera, Multi-Photo/Video Photo Picker, PDF/Docs, Audio)
    if (showAttachmentSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachmentSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Share in ${conversation.name}", style = MaterialTheme.typography.titleMedium)
                Text(
                    "All private chat attachments are encrypted in transit and stored under active conversation membership rules.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textSecondary
                )
                Spacer(Modifier.height(4.dp))
                AttachmentOptionItem(Icons.Outlined.PhotoCamera, "Camera", "Take a photo, crop, add caption and send") {
                    showAttachmentSheet = false
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    hasCameraPermission = granted
                    if (granted) showCameraDialog = true else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }
                AttachmentOptionItem(Icons.Outlined.PhotoLibrary, "Photos & Videos (Multi-Select)", "Zero-permission Android Photo Picker (up to 10 items)") {
                    showAttachmentSheet = false
                    multiVisualMediaLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                }
                AttachmentOptionItem(Icons.Outlined.UploadFile, "PDF & Documents", "Pick PDF, DOCX, PPTX, XLSX, or TXT via Android SAF") {
                    showAttachmentSheet = false
                    documentPickerLauncher.launch(
                        arrayOf(
                            "application/pdf",
                            "text/plain",
                            "application/msword",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                        )
                    )
                }
                AttachmentOptionItem(Icons.Outlined.AudioFile, "Audio File", "Pick an MP3, M4A, AAC, OGG, or WAV file") {
                    showAttachmentSheet = false
                    documentPickerLauncher.launch(arrayOf("audio/*"))
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Full Message Long-Press Actions Sheet
    selectedMsgForActions?.let { msg ->
        val canEdit = msg.fromSelf && !msg.deleted && msg.attachmentType == "none" &&
            msg.deliveryState.rank >= MessageDeliveryState.SENT.rank
        val canDeleteEveryone = msg.fromSelf && !msg.deleted &&
            msg.deliveryState.rank >= MessageDeliveryState.SENT.rank
        val canPin = !msg.deleted && (
            conversation.kind == ChatKind.PERSONAL ||
                conversation.currentUserRole in listOf("owner", "administrator", "moderator")
            )
        ModalBottomSheet(onDismissRequest = { selectedMsgForActions = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    listOf("👍", "❤️", "🔥", "🎉", "💡", "✅").forEach { emoji ->
                        Text(
                            text = emoji,
                            fontSize = 26.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    onReactToMessage(msg, emoji)
                                    selectedMsgForActions = null
                                }
                                .padding(8.dp)
                        )
                    }
                }
                ThinHairlineDivider()
                if (conversation.canCurrentUserPublish) {
                    MessageActionRow(Icons.Outlined.Reply, "Reply") {
                        replyingTo = msg
                        selectedMsgForActions = null
                    }
                }
                MessageActionRow(Icons.Outlined.Forward, "Forward") {
                    forwardPayload = listOf(msg)
                    showForwardDialog = true
                    selectedMsgForActions = null
                }
                MessageActionRow(Icons.Outlined.ContentCopy, "Copy text") {
                    clipboard.setText(AnnotatedString(msg.text))
                    selectedMsgForActions = null
                }
                if (canEdit) {
                    MessageActionRow(Icons.Outlined.Edit, "Edit message") {
                        editingMessage = msg
                        selectedMsgForActions = null
                    }
                }
                if (canPin) {
                    MessageActionRow(Icons.Outlined.PushPin, "Pin to conversation") {
                        onPinMessage(msg)
                        selectedMsgForActions = null
                    }
                }
                MessageActionRow(Icons.Outlined.BookmarkBorder, "Save message") {
                    onSaveMessage(msg)
                    selectedMsgForActions = null
                }
                MessageActionRow(Icons.Outlined.CheckBox, "Select multiple") {
                    selectedMessageIds = setOf(msg.id)
                    selectedMsgForActions = null
                }
                MessageActionRow(Icons.Outlined.DeleteOutline, "Delete for me") {
                    onDeleteForSelf(msg)
                    selectedMsgForActions = null
                }
                if (canDeleteEveryone) {
                    MessageActionRow(Icons.Outlined.DeleteForever, "Delete for everyone", isDestructive = true) {
                        onDeleteForEveryone(msg)
                        selectedMsgForActions = null
                    }
                }
                if (!msg.fromSelf) {
                    MessageActionRow(Icons.Outlined.Flag, "Report message", isDestructive = true) {
                        reportingMessage = msg
                        selectedMsgForActions = null
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showForwardDialog) {
        ForwardMessagesDialog(
            conversations = allConversations,
            selectedCount = forwardPayload.size,
            onDismiss = { showForwardDialog = false },
            onSelectTarget = { target ->
                onForwardMessages(target.id, forwardPayload)
                showForwardDialog = false
                forwardPayload = emptyList()
            }
        )
    }

    editingMessage?.let { msg ->
        EditMessageDialog(
            initialText = msg.text,
            onDismiss = { editingMessage = null },
            onConfirm = { newText ->
                onEditMessage(msg, newText)
                editingMessage = null
            }
        )
    }

    reportingMessage?.let { msg ->
        ReportMessageDialog(
            onDismiss = { reportingMessage = null },
            onSubmit = { reason ->
                onReportMessage(msg, reason)
                reportingMessage = null
            }
        )
    }

    // Full-screen authenticated photo viewer
    fullScreenImageFile?.let { file ->
        Dialog(
            onDismissRequest = { fullScreenImageFile = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { fullScreenImageFile = null },
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = file,
                    contentDescription = "Full photo preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                IconButton(
                    onClick = { fullScreenImageFile = null },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(12.dp)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close preview", tint = Color.White)
                }
            }
        }
    }

    // Group / Official Channel / Direct Conversation Info & Admin Sheet
    if (showInfoSheet) {
        ConversationInfoAndManageSheet(
            conversation = conversation,
            currentUserId = currentUserId,
            members = members,
            joinRequests = joinRequests,
            discoverableUsers = discoverableUsers,
            sharedMediaMessages = messages.filter { it.attachmentType != "none" },
            onDismiss = { showInfoSheet = false },
            onToggleMute = onToggleMute,
            onAddMemberByUsername = onAddMemberByUsername,
            onRemoveMember = onRemoveMember,
            onUpdateMemberRole = onUpdateMemberRole,
            onUpdateDetails = onUpdateDetails,
            onResolveJoinRequest = onResolveJoinRequest
        )
    }
}

@Composable
private fun MessageActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = tint)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubbleRow(
    message: UiChatMessage,
    isSelected: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onRetry: () -> Unit,
    onCancelOutgoing: () -> Unit,
    onResolveAttachmentFile: suspend () -> File?,
    onOpenFullImage: (File) -> Unit,
    onOpenExternalFile: (File, String) -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenOpportunity: (String) -> Unit
) {
    val ext = LocalCollTalkColors.current
    val scope = rememberCoroutineScope()
    val bubbleBg = if (isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    } else if (message.fromSelf) {
        ext.sentBubble
    } else {
        ext.receivedBubble
    }
    val bubbleShape = if (message.fromSelf) {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 5.dp)
    } else {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 5.dp, bottomEnd = 18.dp)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("message_bubble_${message.id}"),
        horizontalAlignment = if (message.fromSelf) Alignment.End else Alignment.Start
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(bubbleShape)
                .combinedClickable(onClick = onTap, onLongClick = onLongPress),
            shape = bubbleShape,
            color = bubbleBg,
            border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
            else if (!message.fromSelf) BorderStroke(0.6.dp, ext.divider)
            else null
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (!message.fromSelf) {
                    val senderTint = if (ext.isDark) {
                        if (message.senderName.hashCode() % 2 == 0) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.secondary
                    } else {
                        message.senderColor
                    }
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = senderTint
                    )
                }

                if (message.replyToText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(2.5.dp)
                                    .height(20.dp)
                                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = message.replyToText,
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (message.deleted) {
                    Text(
                        text = "This message was deleted",
                        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                        color = ext.textSecondary
                    )
                } else {
                    when (message.attachmentType) {
                        "image" -> {
                            var imageFile by remember(message.id, message.attachmentStoragePath, message.localMediaUri) {
                                mutableStateOf(
                                    message.localMediaUri.takeIf { it.isNotBlank() && File(it).exists() }?.let { File(it) }
                                )
                            }
                            LaunchedEffect(message.attachmentStoragePath) {
                                if (imageFile == null && message.attachmentStoragePath.isNotBlank()) {
                                    imageFile = onResolveAttachmentFile()
                                }
                            }
                            val model: Any? = imageFile ?: message.localMediaUri.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                            if (model != null) {
                                AsyncImage(
                                    model = model,
                                    contentDescription = message.attachmentTitle.ifBlank { "Shared photo" },
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(190.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            imageFile?.let { onOpenFullImage(it) }
                                        }
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(140.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(ext.primarySoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                }
                            }
                            if (message.text.isNotBlank() && message.text != "Photo") {
                                Text(
                                    text = message.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        "voice", "audio" -> {
                            val localFile = remember(message.localMediaUri) {
                                message.localMediaUri.takeIf { it.isNotBlank() && File(it).exists() }?.let { File(it) }
                            }
                            VoiceNotePlayerBubble(
                                durationMs = message.attachmentDurationMs.takeIf { it > 0L } ?: 1_000L,
                                localFile = localFile,
                                isSelf = message.fromSelf,
                                onResolveFile = { onResolveAttachmentFile() }
                            )
                        }

                        "pdf", "document", "video" -> {
                            val isVideo = message.attachmentType == "video"
                            var loadingDoc by remember { mutableStateOf(false) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = !loadingDoc && message.attachmentStoragePath.isNotBlank()) {
                                        scope.launch {
                                            loadingDoc = true
                                            val file = onResolveAttachmentFile()
                                            loadingDoc = false
                                            if (file != null) {
                                                onOpenExternalFile(file, message.attachmentMimeType)
                                            }
                                        }
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(ext.primarySoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isVideo) Icons.Outlined.Videocam else Icons.Outlined.Description,
                                        contentDescription = message.attachmentType,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = message.attachmentTitle.ifBlank { message.text },
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = message.attachmentSubtitle.ifBlank { if (isVideo) "Video attachment" else "Document" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (loadingDoc) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.Download,
                                        contentDescription = "Open attachment",
                                        tint = ext.textSecondary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }

                        "project", "opportunity" -> {
                            val isProj = message.attachmentType == "project"
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ext.secondaryBackground,
                                border = BorderStroke(0.8.dp, ext.divider),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (isProj) "Shared from Project Marketplace" else "Shared from Career Hub",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.textSecondary
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isProj) Icons.Outlined.Layers else Icons.Outlined.WorkOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Column {
                                            Text(text = message.attachmentTitle, style = MaterialTheme.typography.titleSmall)
                                            Text(text = message.attachmentSubtitle, style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            if (message.attachmentRefId.isNotBlank()) {
                                                if (isProj) onOpenProject(message.attachmentRefId)
                                                else onOpenOpportunity(message.attachmentRefId)
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                        contentPadding = PaddingValues(vertical = 6.dp),
                                        modifier = Modifier.fillMaxWidth().height(36.dp)
                                    ) {
                                        Text(
                                            text = if (isProj) "View Project" else "View Opportunity",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }

                        else -> {
                            Text(
                                text = message.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Inline upload progress for sending media bubble
                if (message.isUploading) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LinearProgressIndicator(
                            progress = { message.uploadProgress.coerceIn(0.05f, 1f) },
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.clickable { onCancelOutgoing() }
                        )
                    }
                }

                // Honest failure recovery controls (Retry + Cancel)
                if (message.deliveryState == MessageDeliveryState.FAILED) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        Text(
                            text = message.failureReason.ifBlank { "Delivery failed" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Retry",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable { onRetry() }
                                .testTag("retry_message_${message.clientMessageId}")
                        )
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.textSecondary,
                            modifier = Modifier.clickable { onCancelOutgoing() }
                        )
                    }
                }

                // Timestamp + (edited) + Honest Monotonic Delivery State Icon
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (message.edited) {
                        Text(
                            text = "edited ·",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontStyle = FontStyle.Italic),
                            color = ext.textSecondary
                        )
                    }
                    Text(
                        text = message.timeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = ext.textSecondary
                    )
                    if (message.fromSelf) {
                        when (message.deliveryState) {
                            MessageDeliveryState.QUEUED -> Icon(
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = "Queued offline",
                                tint = ext.textSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                            MessageDeliveryState.SENDING -> CircularProgressIndicator(
                                strokeWidth = 1.5.dp,
                                color = ext.textSecondary,
                                modifier = Modifier.size(11.dp)
                            )
                            MessageDeliveryState.SENT -> Icon(
                                imageVector = Icons.Rounded.Done,
                                contentDescription = "Sent",
                                tint = ext.textSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            MessageDeliveryState.DELIVERED -> Icon(
                                imageVector = Icons.Rounded.DoneAll,
                                contentDescription = "Delivered",
                                tint = ext.textSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            MessageDeliveryState.READ -> Icon(
                                imageVector = Icons.Rounded.DoneAll,
                                contentDescription = "Read",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            MessageDeliveryState.FAILED -> Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = "Failed to send",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }

        // Reaction summary pills
        val groupedReactions = remember(message.reactionsMap, message.reaction) {
            if (message.reactionsMap.isNotEmpty()) {
                message.reactionsMap.values.groupingBy { it }.eachCount().entries.toList()
            } else if (message.reaction.isNotBlank()) {
                listOf(java.util.AbstractMap.SimpleEntry(message.reaction, 1))
            } else emptyList()
        }
        if (groupedReactions.isNotEmpty()) {
            Row(
                modifier = Modifier.padding(top = 2.dp, start = 8.dp, end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                groupedReactions.forEach { (emoji, count) ->
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.background,
                        border = BorderStroke(0.6.dp, ext.divider)
                    ) {
                        Text(
                            text = if (count > 1) "$emoji $count" else emoji,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentOptionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val ext = LocalCollTalkColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(ext.primarySoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
        }
    }
}
