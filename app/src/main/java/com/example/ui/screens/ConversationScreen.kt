package com.example.ui.screens

import android.net.Uri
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.demo.DemoDataAdapter
import com.example.data.model.ConversationItem
import com.example.data.model.UiChatMessage
import com.example.ui.components.*
import com.example.ui.theme.LocalCollTalkColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ConversationScreen(
    conversation: ConversationItem,
    messages: List<UiChatMessage>,
    showBackButton: Boolean = true,
    uploadProgress: Float? = null,
    onBack: () -> Unit,
    onSendMessage: (
        text: String,
        attachmentType: String,
        attachmentTitle: String?,
        attachmentSubtitle: String?,
        attachmentRefId: String?,
        replyToText: String?
    ) -> Unit,
    onUploadMedia: (Uri) -> Unit = {},
    onReactToMessage: (UiChatMessage, String) -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenOpportunity: (String) -> Unit
) {
    if (showBackButton) {
        BackHandler(onBack = onBack)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) onUploadMedia(uri)
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) onUploadMedia(uri)
    }

    val ext = LocalCollTalkColors.current
    val listState = rememberLazyListState()
    var inputText by remember(conversation.id) { mutableStateOf("") }
    var showPinnedBanner by remember(conversation.id) { mutableStateOf(conversation.pinnedMessage != null) }
    var replyingTo by remember(conversation.id) { mutableStateOf<UiChatMessage?>(null) }
    var selectedMsgForActions by remember { mutableStateOf<UiChatMessage?>(null) }
    var showAttachmentSheet by remember { mutableStateOf(false) }
    var showEmojiBar by remember { mutableStateOf(false) }
    var showCallNotice by remember { mutableStateOf<String?>(null) }
    var showInfoSheet by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }

    val visibleMessages = remember(messages, searchQuery) {
        if (searchQuery.isBlank()) messages
        else messages.filter {
            it.text.contains(searchQuery, ignoreCase = true) ||
                it.attachmentTitle.contains(searchQuery, ignoreCase = true)
        }
    }

    LaunchedEffect(visibleMessages.size) {
        if (visibleMessages.isNotEmpty()) {
            listState.animateScrollToItem(visibleMessages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ext.chatCanvas)
            .imePadding()
    ) {
        // Native conversation header
        Surface(
            color = MaterialTheme.colorScheme.background,
            shadowElevation = 0.dp
        ) {
            Column {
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
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ChatAvatarBadge(
                            avatarTag = conversation.avatarTag,
                            tintBgHex = conversation.avatarColorHex,
                            size = 40.dp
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
                            Text(
                                text = conversation.membersSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(onClick = { showCallNotice = "Voice Call" }) {
                        Icon(Icons.Outlined.Call, contentDescription = "Voice Call", modifier = Modifier.size(21.dp))
                    }
                    IconButton(onClick = { showCallNotice = "Video Call" }) {
                        Icon(Icons.Outlined.Videocam, contentDescription = "Video Call", modifier = Modifier.size(22.dp))
                    }
                    IconButton(onClick = { isSearching = !isSearching }) {
                        Icon(Icons.Outlined.Search, contentDescription = "Search in Chat", modifier = Modifier.size(21.dp))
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
                    )
                }
                ThinHairlineDivider()
            }
        }

        // Dismissible Pinned Message Banner (matches mockup!)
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
            // Date separator pill
            item {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ext.chipUnselected
                    ) {
                        Text(
                            text = "Today",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.textSecondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            items(visibleMessages, key = { it.id }) { msg ->
                MessageBubbleRow(
                    message = msg,
                    onLongPress = { selectedMsgForActions = msg },
                    onOpenProject = onOpenProject,
                    onOpenOpportunity = onOpenOpportunity
                )
            }

            if (conversation.typingIndicator != null) {
                item {
                    Text(
                        text = conversation.typingIndicator,
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary,
                        modifier = Modifier.padding(start = 8.dp, top = 4.dp)
                    )
                }
            }
        }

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
                                .clickable { inputText += emoji }
                                .padding(6.dp)
                        )
                    }
                }
            }
        }

        // Mobile-safe native bottom composer
        Surface(
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 1.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = { showEmojiBar = !showEmojiBar },
                    modifier = Modifier.size(40.dp)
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
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        androidx.compose.foundation.text.BasicTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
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
                    }
                }

                IconButton(
                    onClick = { showAttachmentSheet = true },
                    modifier = Modifier.size(40.dp).testTag("chat_attach_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AttachFile,
                        contentDescription = "Attach file or share CollTalk item",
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
                            showCallNotice = "Voice Note Recording"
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
                        contentDescription = if (hasText) "Send message" else "Voice message",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }

    // Attachment Picker Bottom Sheet (Share PDF, TerraVue Project, Opportunity, Event)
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
                    "Upload real photos/PDFs to Firebase Cloud Storage or share rich CollTalk academic cards.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textSecondary
                )
                if (uploadProgress != null) {
                    LinearProgressIndicator(
                        progress = { uploadProgress },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(4.dp))
                AttachmentOptionItem(Icons.Outlined.PhotoLibrary, "Upload Photo (Android Photo Picker)", "Zero-permission secure photo upload to Cloud Storage") {
                    showAttachmentSheet = false
                    photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                AttachmentOptionItem(Icons.Outlined.UploadFile, "Upload PDF Document", "Pick a real PDF from device storage") {
                    showAttachmentSheet = false
                    documentPickerLauncher.launch(arrayOf("application/pdf"))
                }
                val project = DemoDataAdapter.projects.first()
                AttachmentOptionItem(Icons.Outlined.Layers, "Share Project: ${project.title}", "Rich Project Marketplace preview card") {
                    onSendMessage("Shared ${project.title} from Project Marketplace", "project", project.title, project.category, project.id, null)
                    showAttachmentSheet = false
                }
                val opp = DemoDataAdapter.opportunities.first()
                AttachmentOptionItem(Icons.Outlined.WorkOutline, "Share Opportunity: ${opp.title}", "Rich Career Hub preview card") {
                    onSendMessage("Check out this opportunity: ${opp.title}", "opportunity", opp.title, "${opp.organization} · ${opp.mode}", opp.id, null)
                    showAttachmentSheet = false
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Message Long-Press Reactions & Reply Sheet
    selectedMsgForActions?.let { msg ->
        ModalBottomSheet(onDismissRequest = { selectedMsgForActions = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            replyingTo = msg
                            selectedMsgForActions = null
                        }
                        .padding(vertical = 10.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Outlined.Reply, contentDescription = null)
                    Text("Reply to message", style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Honest integration notice for real-time WebRTC calls / voice recording
    showCallNotice?.let { feature ->
        AlertDialog(
            onDismissRequest = { showCallNotice = null },
            icon = { Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("$feature — Integration Pending") },
            text = {
                Text(
                    "Real-time WebRTC $feature requires a configured signaling/TURN media service. Text messaging, rich Project/Opportunity sharing, and Firestore message sync are live right now."
                )
            },
            confirmButton = {
                Button(onClick = { showCallNotice = null }) { Text("Got it") }
            }
        )
    }

    // Chat Info Bottom Sheet
    if (showInfoSheet) {
        ModalBottomSheet(onDismissRequest = { showInfoSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ChatAvatarBadge(conversation.avatarTag, conversation.avatarColorHex, 52.dp)
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(conversation.name, style = MaterialTheme.typography.titleMedium)
                            VerifiedCheckBadge(conversation.verification, 16.dp)
                        }
                        Text(conversation.membersSummary, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                    }
                }
                DataOriginBadge(origin = conversation.origin)
                conversation.pinnedMessage?.let { pinned ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ext.primarySoft,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Pinned Announcement", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(pinned, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Text(
                    "Shared Media & Documents (${messages.count { it.attachmentType != "none" }})",
                    style = MaterialTheme.typography.titleSmall
                )
                messages.filter { it.attachmentType != "none" }.forEach { m ->
                    Text("• ${m.attachmentTitle} (${m.attachmentSubtitle})", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubbleRow(
    message: UiChatMessage,
    onLongPress: () -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenOpportunity: (String) -> Unit
) {
    val ext = LocalCollTalkColors.current
    val bubbleBg = if (message.fromSelf) ext.sentBubble else ext.receivedBubble
    val bubbleShape = if (message.fromSelf) {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 5.dp)
    } else {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 5.dp, bottomEnd = 18.dp)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.fromSelf) Alignment.End else Alignment.Start
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(bubbleShape)
                .combinedClickable(onClick = {}, onLongClick = onLongPress),
            shape = bubbleShape,
            color = bubbleBg,
            border = if (!message.fromSelf) BorderStroke(0.6.dp, ext.divider) else null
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

                // Attachment variants matching mockup (PDF document + Shared Project Marketplace card)
                when (message.attachmentType) {
                    "pdf" -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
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
                                    imageVector = Icons.Outlined.Description,
                                    contentDescription = "PDF",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = message.attachmentTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = message.attachmentSubtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.textSecondary
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = "Document attached",
                                tint = ext.textSecondary,
                                modifier = Modifier.size(19.dp)
                            )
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
                                        Text(
                                            text = message.attachmentTitle,
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = message.attachmentSubtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.textSecondary
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (isProj) onOpenProject(message.attachmentRefId.ifBlank { "proj_terravue" })
                                        else onOpenOpportunity(message.attachmentRefId.ifBlank { "opp_cv_intern" })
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

                // Timestamp + read double-checks
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = message.timeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = ext.textSecondary
                    )
                    if (message.fromSelf) {
                        Icon(
                            imageVector = Icons.Rounded.DoneAll,
                            contentDescription = "Sent",
                            tint = if (message.read) MaterialTheme.colorScheme.primary else ext.textSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        if (message.reaction.isNotBlank()) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(0.6.dp, ext.divider),
                modifier = Modifier.padding(top = 2.dp, start = 8.dp, end = 8.dp)
            ) {
                Text(
                    text = message.reaction,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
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
