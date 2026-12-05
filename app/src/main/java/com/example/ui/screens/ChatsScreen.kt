package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.ChatKind
import com.example.data.model.ConversationItem
import com.example.data.model.PublicProfileDoc
import com.example.data.model.VerificationTier
import com.example.ui.components.*
import com.example.ui.theme.BrandSecondaryTeal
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
    onOpenContactsDiscovery: () -> Unit = {},
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenAiAssistant: () -> Unit,
    onOpenSettings: () -> Unit,
    onChatAction: (ConversationItem, String) -> Unit,
    onAssignToFolder: (ConversationItem, String) -> Unit = { _, _ -> },
    onAddCustomFolder: (String) -> Unit,
    onCreateConversation: (String, ChatKind, List<String>, String) -> Unit
) {
    val ext = LocalCollTalkColors.current
    var selectedFolder by remember { mutableStateOf("All") }
    var showArchived by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showComposeSheet by remember { mutableStateOf(false) }
    var showFindPeopleSheet by remember { mutableStateOf(false) }
    var previewProfile by remember { mutableStateOf<PublicProfileDoc?>(null) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showNewChatDialog by remember { mutableStateOf<ChatKind?>(null) }
    var actionTargetChat by remember { mutableStateOf<ConversationItem?>(null) }
    var folderAssignTarget by remember { mutableStateOf<ConversationItem?>(null) }

    val archivedChats = remember(uiState.conversations) {
        uiState.conversations.filter { it.archived }
    }
    val activeChats = remember(uiState.conversations, selectedFolder) {
        val nonArchived = uiState.conversations.filter { !it.archived }
        when (selectedFolder) {
            "All" -> nonArchived
            "Unread" -> nonArchived.filter { it.unreadCount > 0 }
            "Personal" -> nonArchived.filter { it.kind == ChatKind.PERSONAL || "Personal" in it.folderTags }
            "Groups" -> nonArchived.filter { it.kind == ChatKind.GROUP || "Groups" in it.folderTags }
            "Campus" -> nonArchived.filter { it.kind == ChatKind.CAMPUS_LOUNGE || "Campus" in it.folderTags }
            "Communities" -> nonArchived.filter { it.kind == ChatKind.COMMUNITY || "Communities" in it.folderTags }
            "Channels" -> nonArchived.filter { it.kind == ChatKind.CHANNEL || "Channels" in it.folderTags }
            else -> nonArchived.filter { selectedFolder in it.folderTags }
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
                CollTalkBrandLockup(
                    logoSize = 30.dp,
                    fontSize = 23.sp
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
                        onClick = onOpenContactsDiscovery,
                        modifier = Modifier.testTag("chats_contacts_discovery_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PersonAddAlt,
                            contentDescription = "Contacts & People Discovery",
                            tint = MaterialTheme.colorScheme.onBackground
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
                                text = { Text("Contacts & People Discovery") },
                                leadingIcon = { Icon(Icons.Outlined.PersonSearch, null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenContactsDiscovery()
                                }
                            )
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

            // Archived Chats compact row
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

            // Compact conversation list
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
                        CollTalkEmptyState(
                            icon = Icons.Outlined.Forum,
                            title = if (selectedFolder == "All") "No conversations yet" else "No conversations in $selectedFolder",
                            subtitle = if (selectedFolder == "All") {
                                "Start a real chat with classmates, study groups or official channels."
                            } else {
                                "Switch folders or long-press a conversation to assign it to $selectedFolder."
                            },
                            actionLabel = "Start Chat",
                            onAction = { showComposeSheet = true },
                            testTag = "chats_empty_state"
                        )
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
            }
        }

        // Compose FAB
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
                ComposeSheetRow(Icons.Outlined.PersonSearch, "Find & Message People", "Search real CollTalk users by @username or public profile") {
                    showComposeSheet = false
                    showFindPeopleSheet = true
                }
                ComposeSheetRow(Icons.Outlined.Groups, "New Group", "Create a shared multi-user project or study group") {
                    showComposeSheet = false
                    showNewChatDialog = ChatKind.GROUP
                }
                ComposeSheetRow(Icons.Outlined.Campaign, "New Official Channel", "Read-only announcements published by authorized admins") {
                    showComposeSheet = false
                    showNewChatDialog = ChatKind.CHANNEL
                }
                ComposeSheetRow(Icons.Outlined.CreateNewFolder, "New Chat Folder", "Organize Projects, Internships, or Clubs persistently") {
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

    // Real User Discovery Sheet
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
                                    previewProfile = person
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ParticipantAvatar(
                                avatarUrl = person.profileImageUrl,
                                avatarTag = "person",
                                tintBgHex = 0xFFEDE9FE,
                                size = 40.dp,
                                online = false
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(person.displayName.ifBlank { "@${person.username}" }, style = MaterialTheme.typography.titleSmall)
                                    if (person.approvedVerificationStatus == "Verified") {
                                        VerifiedCheckBadge(VerificationTier.STUDENT, 13.dp)
                                    }
                                }
                                Text(
                                    "@${person.username} · ${person.institution.ifBlank { "CollTalk Member" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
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
                        ThinHairlineDivider()
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Public Profile Preview Sheet (Profile -> Message / Block)
    previewProfile?.let { person ->
        ModalBottomSheet(onDismissRequest = { previewProfile = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ParticipantAvatar(
                        avatarUrl = person.profileImageUrl,
                        avatarTag = "person",
                        tintBgHex = 0xFFEDE9FE,
                        size = 56.dp,
                        online = false
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                person.displayName.ifBlank { "@${person.username}" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (person.approvedVerificationStatus == "Verified") {
                                VerifiedCheckBadge(VerificationTier.STUDENT, 15.dp)
                            }
                        }
                        Text("@${person.username}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        if (person.institution.isNotBlank()) {
                            Text(person.institution, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                if (person.bio.isNotBlank()) {
                    Text(person.bio, style = MaterialTheme.typography.bodyMedium)
                }
                if (person.skills.isNotEmpty()) {
                    Text(
                        "Skills: ${person.skills.joinToString(" · ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            previewProfile = null
                            onStartDirectChat(person)
                        },
                        modifier = Modifier.weight(1f).testTag("profile_preview_message_button")
                    ) {
                        Icon(Icons.Outlined.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Message")
                    }
                    OutlinedButton(
                        onClick = {
                            previewProfile = null
                            onBlockUser(person.uid, person.displayName.ifBlank { "@${person.username}" })
                        },
                        modifier = Modifier.testTag("profile_preview_block_button")
                    ) {
                        Icon(Icons.Outlined.Block, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Block")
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
                if (uiState.customFolders.isNotEmpty()) {
                    ComposeSheetRow(Icons.Outlined.FolderOpen, "Assign to Custom Folder", "Add or remove from your persistent chat folders") {
                        folderAssignTarget = chat
                        actionTargetChat = null
                    }
                }
                ComposeSheetRow(Icons.Outlined.Archive, if (chat.archived) "Unarchive Chat" else "Archive Chat", "Move out of primary inbox") {
                    onChatAction(chat, "archive")
                    actionTargetChat = null
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Persistent Folder Assignment Dialog
    folderAssignTarget?.let { chat ->
        AlertDialog(
            onDismissRequest = { folderAssignTarget = null },
            title = { Text("Assign ${chat.name} to Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    uiState.customFolders.forEach { folder ->
                        val assigned = folder in chat.folderTags
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onAssignToFolder(chat, folder)
                                    folderAssignTarget = null
                                }
                                .padding(vertical = 8.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(folder, style = MaterialTheme.typography.bodyMedium)
                            Checkbox(checked = assigned, onCheckedChange = {
                                onAssignToFolder(chat, folder)
                                folderAssignTarget = null
                            })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { folderAssignTarget = null }) { Text("Done") }
            }
        )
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

    // Create New Group or Official Channel Dialog (with description & member selection)
    showNewChatDialog?.let { kind ->
        var nameInput by remember { mutableStateOf("") }
        var descriptionInput by remember { mutableStateOf("") }
        var selectedMemberUids by remember { mutableStateOf(setOf<String>()) }
        val title = when (kind) {
            ChatKind.CHANNEL -> "New Official Channel"
            else -> "New Study / Project Group"
        }
        AlertDialog(
            onDismissRequest = { showNewChatDialog = null },
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it.take(100) },
                        label = { Text(if (kind == ChatKind.CHANNEL) "Channel name" else "Group name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("create_conv_title_input")
                    )
                    OutlinedTextField(
                        value = descriptionInput,
                        onValueChange = { descriptionInput = it.take(240) },
                        label = { Text("Description (optional)") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (kind == ChatKind.CHANNEL) {
                        Text(
                            "Subscribers can read announcements and react. Only administrators and authorized publishers can post.",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.textSecondary
                        )
                    }
                    if (uiState.discoverableUsers.isNotEmpty()) {
                        Text(
                            if (kind == ChatKind.CHANNEL) "Add initial subscribers:" else "Select members:",
                            style = MaterialTheme.typography.labelMedium
                        )
                        uiState.discoverableUsers.take(6).forEach { peer ->
                            val checked = peer.uid in selectedMemberUids
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        selectedMemberUids = if (checked) selectedMemberUids - peer.uid else selectedMemberUids + peer.uid
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        selectedMemberUids = if (checked) selectedMemberUids - peer.uid else selectedMemberUids + peer.uid
                                    }
                                )
                                Column {
                                    Text(peer.displayName.ifBlank { "@${peer.username}" }, style = MaterialTheme.typography.bodyMedium)
                                    Text("@${peer.username}", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (nameInput.isNotBlank()) {
                            onCreateConversation(nameInput, kind, selectedMemberUids.toList(), descriptionInput)
                        }
                        showNewChatDialog = null
                    },
                    modifier = Modifier.testTag("create_conv_confirm_button")
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewChatDialog = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun ParticipantAvatar(
    avatarUrl: String,
    avatarTag: String,
    tintBgHex: Long,
    size: androidx.compose.ui.unit.Dp,
    online: Boolean = false
) {
    Box(modifier = Modifier.size(size)) {
        if (avatarUrl.isNotBlank() && (avatarUrl.startsWith("http://") || avatarUrl.startsWith("https://"))) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = "Profile photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        } else {
            ChatAvatarBadge(
                avatarTag = avatarTag,
                tintBgHex = tintBgHex,
                size = size,
                showOnlineDot = false
            )
        }
        if (online) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(BrandSecondaryTeal)
                    .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
            )
        }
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
        ParticipantAvatar(
            avatarUrl = conversation.avatarUrl,
            avatarTag = conversation.avatarTag,
            tintBgHex = conversation.avatarColorHex,
            size = 48.dp,
            online = conversation.online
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
                val previewText = when {
                    !conversation.typingIndicator.isNullOrBlank() -> conversation.typingIndicator
                    conversation.lastSenderPrefix.isNotBlank() -> "${conversation.lastSenderPrefix}: ${conversation.lastPreview}"
                    else -> conversation.lastPreview
                }

                Text(
                    text = previewText,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.5.sp,
                        fontWeight = if (hasUnread || !conversation.typingIndicator.isNullOrBlank()) FontWeight.Medium else FontWeight.Normal
                    ),
                    color = when {
                        !conversation.typingIndicator.isNullOrBlank() -> MaterialTheme.colorScheme.primary
                        hasUnread -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                        else -> ext.textSecondary
                    },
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
