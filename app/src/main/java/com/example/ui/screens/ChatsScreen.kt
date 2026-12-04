package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import com.example.data.model.ChatKind
import com.example.data.model.ConversationItem
import com.example.data.model.DataOrigin
import com.example.data.model.PublicProfileDoc
import com.example.ui.components.*
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatsScreen(
    uiState: CollTalkUiState,
    selectedConversationId: String? = null,
    onOpenConversation: (ConversationItem) -> Unit,
    onStartDirectChat: (PublicProfileDoc) -> Unit,
    onLookupUsername: (String) -> Unit = {},
    onBlockUser: (String, String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenAiAssistant: () -> Unit,
    onOpenSettings: () -> Unit,
    onChatAction: (ConversationItem, String) -> Unit,
    onAddCustomFolder: (String) -> Unit,
    onCreateConversation: (String, ChatKind) -> Unit
) {
    val ext = LocalCollTalkColors.current
    var selectedFolder by remember { mutableStateOf("All") }
    var showArchived by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showComposeSheet by remember { mutableStateOf(false) }
    var showFindPeopleSheet by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showNewChatDialog by remember { mutableStateOf<ChatKind?>(null) }
    var actionTargetChat by remember { mutableStateOf<ConversationItem?>(null) }

    val archivedChats = remember(uiState.conversations) {
        uiState.conversations.filter { it.archived }
    }
    val activeChats = remember(uiState.conversations, selectedFolder) {
        val nonArchived = uiState.conversations.filter { !it.archived }
        when (selectedFolder) {
            "All" -> nonArchived
            "Unread" -> nonArchived.filter { it.unreadCount > 0 }
            "Personal" -> nonArchived.filter { it.kind == ChatKind.PERSONAL || "Personal" in it.folderTags }
            "Campus" -> nonArchived.filter { it.kind == ChatKind.CAMPUS_LOUNGE || "Campus" in it.folderTags }
            "Communities" -> nonArchived.filter { it.kind == ChatKind.COMMUNITY || it.kind == ChatKind.GROUP || "Communities" in it.folderTags }
            "Channels" -> nonArchived.filter { it.kind == ChatKind.CHANNEL || "Channels" in it.folderTags }
            else -> nonArchived.filter { selectedFolder in it.folderTags || it.name.contains(selectedFolder, ignoreCase = true) }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact native messenger top header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "CollTalk",
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 25.sp),
                    color = MaterialTheme.colorScheme.primary
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onOpenAiAssistant,
                        modifier = Modifier.testTag("chats_ai_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "AI Academic Assistant",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onOpenSearch,
                        modifier = Modifier.testTag("chats_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = "Universal Search",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    IconButton(
                        onClick = onOpenNotifications,
                        modifier = Modifier.testTag("chats_notifications_button")
                    ) {
                        BadgedBox(
                            badge = {
                                if (uiState.unreadNotificationCount > 0) {
                                    Badge(containerColor = MaterialTheme.colorScheme.primary) {
                                        Text("${uiState.unreadNotificationCount}")
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Notifications,
                                contentDescription = "Notifications",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier.testTag("chats_overflow_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "More options",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("New Folder") },
                                leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showNewFolderDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("AI Academic Assistant") },
                                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenAiAssistant()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Settings & Dark Mode") },
                                leadingIcon = { Icon(Icons.Outlined.Settings, null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenSettings()
                                }
                            )
                        }
                    }
                }
            }

            // Horizontally scrollable Telegram-style chat folders
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(uiState.allFolders) { folder ->
                    CollTalkFilterChip(
                        label = folder,
                        selected = selectedFolder == folder,
                        onClick = { selectedFolder = folder },
                        modifier = Modifier.testTag("folder_chip_${folder.lowercase()}")
                    )
                }
                item {
                    Surface(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { showNewFolderDialog = true }
                            .testTag("add_folder_chip"),
                        shape = RoundedCornerShape(18.dp),
                        color = ext.chipUnselected
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Create custom folder",
                                tint = ext.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Folder",
                                style = MaterialTheme.typography.labelMedium,
                                color = ext.textSecondary
                            )
                        }
                    }
                }
            }

            // Archived Chats compact row (matches WhatsApp/Telegram)
            if (archivedChats.isNotEmpty() && selectedFolder == "All") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showArchived = !showArchived }
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                        .testTag("archived_chats_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Archive,
                            contentDescription = "Archived Chats",
                            tint = ext.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (showArchived) "Hide Archived Chats" else "Archived Chats",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = ext.textSecondary
                        )
                    }
                    Text(
                        text = "${archivedChats.size}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = ext.textSecondary
                    )
                }
            }

            ThinHairlineDivider()

            // Compact conversation list (no floating card wrappers)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                if (showArchived && selectedFolder == "All") {
                    items(archivedChats, key = { "arch_${it.id}" }) { chat ->
                        CompactChatRow(
                            conversation = chat,
                            isSelected = chat.id == selectedConversationId,
                            onClick = { onOpenConversation(chat) },
                            onLongClick = { actionTargetChat = chat }
                        )
                        ThinHairlineDivider(modifier = Modifier.padding(start = 76.dp))
                    }
                }

                if (activeChats.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.MarkChatRead,
                                    contentDescription = null,
                                    tint = ext.textSecondary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "No conversations in $selectedFolder",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Start a new message or switch chat folders.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.textSecondary
                                )
                            }
                        }
                    }
                } else {
                    items(activeChats, key = { it.id }) { chat ->
                        CompactChatRow(
                            conversation = chat,
                            isSelected = chat.id == selectedConversationId,
                            onClick = { onOpenConversation(chat) },
                            onLongClick = { actionTargetChat = chat }
                        )
                        ThinHairlineDivider(modifier = Modifier.padding(start = 76.dp))
                    }
                }

                // Clear distinction between live cloud messages & demo campus conversations
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Messages you send sync to Cloud Firestore",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.textSecondary
                        )
                        DataOriginBadge(origin = DataOrigin.CONNECTED_CLOUD)
                    }
                }
            }
        }

        // Compose FAB matching mockup bottom-right rounded square indigo button
        FloatingActionButton(
            onClick = { showComposeSheet = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = Color.White,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 18.dp)
                .size(54.dp)
                .testTag("chats_compose_fab")
        ) {
            Icon(
                imageVector = Icons.Outlined.EditNote,
                contentDescription = "New Chat or Community",
                modifier = Modifier.size(26.dp)
            )
        }
    }

    // Compose Bottom Sheet
    if (showComposeSheet) {
        ModalBottomSheet(onDismissRequest = { showComposeSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Start Communicating",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                ComposeSheetRow(Icons.Outlined.PersonSearch, "Find & Message People", "Search real CollTalk users by name or @username") {
                    showComposeSheet = false
                    showFindPeopleSheet = true
                }
                ComposeSheetRow(Icons.Outlined.Groups, "New Group", "Create a shared multi-user project or study group") {
                    showComposeSheet = false
                    showNewChatDialog = ChatKind.GROUP
                }
                ComposeSheetRow(Icons.Outlined.Campaign, "New Channel", "One-to-many updates for clubs or courses") {
                    showComposeSheet = false
                    showNewChatDialog = ChatKind.CHANNEL
                }
                ComposeSheetRow(Icons.Outlined.CreateNewFolder, "New Chat Folder", "Organize Projects, Internships, or Clubs") {
                    showComposeSheet = false
                    showNewFolderDialog = true
                }
                ComposeSheetRow(Icons.Rounded.AutoAwesome, "Ask CollTalk AI Assistant", "Live Gemini academic & research companion") {
                    showComposeSheet = false
                    onOpenAiAssistant()
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Real User Discovery Sheet (reads publicProfiles from Cloud Firestore)
    if (showFindPeopleSheet) {
        var peopleQuery by remember { mutableStateOf("") }
        val filteredPeople = remember(uiState.discoverableUsers, peopleQuery) {
            val q = peopleQuery.trim()
            if (q.isEmpty()) uiState.discoverableUsers
            else uiState.discoverableUsers.filter {
                it.displayName.contains(q, true) ||
                    it.username.contains(q, true) ||
                    it.institution.contains(q, true) ||
                    it.skills.any { s -> s.contains(q, true) }
            }
        }
        ModalBottomSheet(onDismissRequest = { showFindPeopleSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Discover People on CollTalk", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = peopleQuery,
                    onValueChange = { peopleQuery = it },
                    placeholder = { Text("Enter exact @username or filter known peers...") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("discover_people_input")
                )
                val normalizedHandle = peopleQuery.trim().removePrefix("@").lowercase()
                if (normalizedHandle.length >= 3 && !normalizedHandle.contains(" ")) {
                    Button(
                        onClick = {
                            showFindPeopleSheet = false
                            onLookupUsername(normalizedHandle)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("lookup_username_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Outlined.PersonSearch, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Find & Message @$normalizedHandle")
                    }
                }
                if (filteredPeople.isEmpty()) {
                    Text(
                        text = "Enter a peer's exact @username above to start a real-time chat. Directory listing is restricted for user privacy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    filteredPeople.take(20).forEach { person ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    showFindPeopleSheet = false
                                    onStartDirectChat(person)
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(person.displayName.ifBlank { "@${person.username}" }, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "@${person.username} · ${person.institution}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(onClick = { onBlockUser(person.uid, person.displayName) }) {
                                    Icon(Icons.Outlined.Block, contentDescription = "Block user", tint = ext.textSecondary, modifier = Modifier.size(18.dp))
                                }
                                FilledTonalButton(
                                    onClick = {
                                        showFindPeopleSheet = false
                                        onStartDirectChat(person)
                                    },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Text("Message", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        ThinHairlineDivider()
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Long-press Conversation Actions Bottom Sheet
    actionTargetChat?.let { chat ->
        ModalBottomSheet(onDismissRequest = { actionTargetChat = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .navigationBarsPadding()
            ) {
                Text(chat.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                ComposeSheetRow(Icons.Outlined.PushPin, if (chat.pinned) "Unpin Conversation" else "Pin Conversation", "Keep at top of chat list") {
                    onChatAction(chat, "pin")
                    actionTargetChat = null
                }
                ComposeSheetRow(
                    if (chat.unreadCount > 0) Icons.Outlined.MarkChatRead else Icons.Outlined.MarkChatUnread,
                    if (chat.unreadCount > 0) "Mark as Read" else "Mark as Unread",
                    "Update unread indicator"
                ) {
                    onChatAction(chat, if (chat.unreadCount > 0) "read" else "unread")
                    actionTargetChat = null
                }
                ComposeSheetRow(Icons.Outlined.NotificationsOff, if (chat.muted) "Unmute Notifications" else "Mute Notifications", "Silence message alerts") {
                    onChatAction(chat, "mute")
                    actionTargetChat = null
                }
                ComposeSheetRow(Icons.Outlined.Archive, if (chat.archived) "Unarchive Chat" else "Archive Chat", "Move out of primary inbox") {
                    onChatAction(chat, "archive")
                    actionTargetChat = null
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Create Custom Folder Dialog
    if (showNewFolderDialog) {
        var folderInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Create Chat Folder") },
            text = {
                OutlinedTextField(
                    value = folderInput,
                    onValueChange = { folderInput = it },
                    label = { Text("Folder name (e.g., Projects, Internships)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (folderInput.isNotBlank()) {
                            onAddCustomFolder(folderInput)
                            selectedFolder = folderInput.trim()
                        }
                        showNewFolderDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Create New Conversation Dialog
    showNewChatDialog?.let { kind ->
        var nameInput by remember { mutableStateOf("") }
        val title = when (kind) {
            ChatKind.PERSONAL -> "New Direct Message"
            ChatKind.GROUP -> "New Study / Project Group"
            else -> "New Announcement Channel"
        }
        AlertDialog(
            onDismissRequest = { showNewChatDialog = null },
            title = { Text(title) },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text(if (kind == ChatKind.PERSONAL) "Peer or mentor name" else "Group or channel name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (nameInput.isNotBlank()) {
                            onCreateConversation(nameInput, kind)
                        }
                        showNewChatDialog = null
                    }
                ) { Text("Start") }
            },
            dismissButton = {
                TextButton(onClick = { showNewChatDialog = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactChatRow(
    conversation: ConversationItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val ext = LocalCollTalkColors.current
    val hasUnread = conversation.unreadCount > 0

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                else Color.Transparent
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 11.dp)
            .testTag("chat_row_${conversation.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ChatAvatarBadge(
            avatarTag = conversation.avatarTag,
            tintBgHex = conversation.avatarColorHex,
            size = 48.dp,
            showOnlineDot = conversation.kind == ChatKind.PERSONAL && !conversation.archived
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = conversation.name,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.5.sp,
                            fontWeight = if (hasUnread) FontWeight.Bold else FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    VerifiedCheckBadge(tier = conversation.verification, size = 14.dp)
                }

                Spacer(Modifier.width(8.dp))

                Text(
                    text = conversation.timestampLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                    color = if (hasUnread) MaterialTheme.colorScheme.primary else ext.textSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val previewText = if (conversation.lastSenderPrefix.isNotBlank()) {
                    "${conversation.lastSenderPrefix}: ${conversation.lastPreview}"
                } else {
                    conversation.lastPreview
                }

                Text(
                    text = previewText,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.5.sp,
                        fontWeight = if (hasUnread) FontWeight.Medium else FontWeight.Normal
                    ),
                    color = if (hasUnread) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f) else ext.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Spacer(Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (conversation.muted) {
                        Icon(
                            imageVector = Icons.Outlined.VolumeOff,
                            contentDescription = "Muted",
                            tint = ext.textSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    if (conversation.pinned) {
                        Icon(
                            imageVector = Icons.Outlined.PushPin,
                            contentDescription = "Pinned",
                            tint = ext.textSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    if (hasUnread) {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${conversation.unreadCount}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                ),
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComposeSheetRow(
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
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(ext.primarySoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
        }
    }
}
