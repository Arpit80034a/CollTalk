package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ChatKind
import com.example.data.model.ConversationItem
import com.example.data.model.ConversationMemberDoc
import com.example.data.model.JoinRequestDoc
import com.example.data.model.PublicProfileDoc
import com.example.data.model.UiChatMessage
import com.example.ui.components.DataOriginBadge
import com.example.ui.components.ThinHairlineDivider
import com.example.ui.components.VerifiedCheckBadge
import com.example.ui.theme.LocalCollTalkColors

/**
 * Full Group / Official Channel / Direct Conversation info & administration sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationInfoAndManageSheet(
    conversation: ConversationItem,
    currentUserId: String,
    members: List<ConversationMemberDoc>,
    joinRequests: List<JoinRequestDoc>,
    discoverableUsers: List<PublicProfileDoc>,
    sharedMediaMessages: List<UiChatMessage>,
    onDismiss: () -> Unit,
    onToggleMute: () -> Unit,
    onAddMemberByUsername: (String) -> Unit,
    onRemoveMember: (String) -> Unit,
    onUpdateMemberRole: (String, String) -> Unit,
    onUpdateDetails: (title: String, description: String, allowInvites: Boolean, discussionEnabled: Boolean) -> Unit,
    onResolveJoinRequest: (requesterUid: String, approve: Boolean) -> Unit
) {
    val ext = LocalCollTalkColors.current
    val usersByUid = remember(discoverableUsers) { discoverableUsers.associateBy { it.uid } }
    val isAdmin = conversation.currentUserRole in listOf("owner", "administrator")
    val isGroupOrChannel = conversation.kind != ChatKind.PERSONAL

    var addUsername by remember { mutableStateOf("") }
    var editTitle by remember(conversation.id) { mutableStateOf(conversation.name) }
    var editDescription by remember(conversation.id) { mutableStateOf(conversation.description) }
    var allowInvites by remember(conversation.id) { mutableStateOf(conversation.allowMemberInvites) }
    var discussionEnabled by remember(conversation.id) { mutableStateOf(conversation.discussionEnabled) }
    var showEditPanel by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .navigationBarsPadding()
                .testTag("conversation_info_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ParticipantAvatar(
                    avatarUrl = conversation.avatarUrl,
                    avatarTag = conversation.avatarTag,
                    tintBgHex = conversation.avatarColorHex,
                    size = 54.dp,
                    online = conversation.online
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(conversation.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        VerifiedCheckBadge(conversation.verification, 16.dp)
                    }
                    Text(
                        conversation.lastSeenLabel.ifBlank { conversation.membersSummary },
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary
                    )
                    if (conversation.description.isNotBlank()) {
                        Text(conversation.description, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DataOriginBadge(origin = conversation.origin)
                Spacer(Modifier.weight(1f))
                FilterChip(
                    selected = conversation.muted,
                    onClick = onToggleMute,
                    label = { Text(if (conversation.muted) "Muted" else "Notifications On") },
                    leadingIcon = {
                        Icon(
                            if (conversation.muted) Icons.Outlined.NotificationsOff else Icons.Outlined.Notifications,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }

            conversation.pinnedMessage?.let { pinned ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ext.primarySoft,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Pinned Message", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(pinned, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (isGroupOrChannel && isAdmin) {
                ThinHairlineDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (conversation.isOfficialChannel) "Channel Administration" else "Group Administration",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(onClick = { showEditPanel = !showEditPanel }) {
                        Text(if (showEditPanel) "Hide Editor" else "Edit Details")
                    }
                }

                if (showEditPanel) {
                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it.take(100) },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editDescription,
                        onValueChange = { editDescription = it.take(300) },
                        label = { Text("Description") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Allow member invites", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = allowInvites, onCheckedChange = { allowInvites = it })
                    }
                    if (conversation.isOfficialChannel) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Enable channel discussion", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = discussionEnabled, onCheckedChange = { discussionEnabled = it })
                        }
                    }
                    Button(
                        onClick = {
                            onUpdateDetails(editTitle, editDescription, allowInvites, discussionEnabled)
                            showEditPanel = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save Settings")
                    }
                }

                // Add Member / Subscriber by @username
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = addUsername,
                        onValueChange = { addUsername = it },
                        placeholder = { Text(if (conversation.isOfficialChannel) "Add subscriber @username" else "Add member @username") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("add_member_username_input")
                    )
                    FilledTonalButton(
                        onClick = {
                            if (addUsername.isNotBlank()) {
                                onAddMemberByUsername(addUsername)
                                addUsername = ""
                            }
                        },
                        modifier = Modifier.testTag("add_member_confirm_button")
                    ) {
                        Text("Add")
                    }
                }
            }

            if (isGroupOrChannel && isAdmin && joinRequests.isNotEmpty()) {
                ThinHairlineDivider()
                Text("Pending Join Requests (${joinRequests.size})", style = MaterialTheme.typography.titleSmall)
                joinRequests.forEach { req ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(req.displayName.ifBlank { "@${req.username}" }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            if (req.note.isNotBlank()) {
                                Text(req.note, style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { onResolveJoinRequest(req.uid, false) }) { Text("Decline") }
                            Button(onClick = { onResolveJoinRequest(req.uid, true) }) { Text("Approve") }
                        }
                    }
                }
            }

            if (isGroupOrChannel) {
                ThinHairlineDivider()
                val activeMembers = members.filter { it.membershipStatus == "active" }
                Text(
                    if (conversation.isOfficialChannel) "Subscribers & Publishers (${activeMembers.size})"
                    else "Members (${activeMembers.size})",
                    style = MaterialTheme.typography.titleSmall
                )
                activeMembers.forEach { mem ->
                    val peer = usersByUid[mem.uid]
                    val label = when {
                        mem.uid == currentUserId -> "You"
                        peer != null -> peer.displayName.ifBlank { "@${peer.username}" }
                        else -> "Member ${mem.uid.take(6)}"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(mem.role.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                        }
                        if (isAdmin && mem.uid != currentUserId && mem.role != "owner") {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                val nextRole = if (mem.role == "administrator") {
                                    if (conversation.isOfficialChannel) "subscriber" else "member"
                                } else {
                                    "administrator"
                                }
                                TextButton(onClick = { onUpdateMemberRole(mem.uid, nextRole) }) {
                                    Text(if (mem.role == "administrator") "Demote" else "Make Admin")
                                }
                                IconButton(
                                    onClick = { onRemoveMember(mem.uid) },
                                    modifier = Modifier.testTag("remove_member_${mem.uid}")
                                ) {
                                    Icon(Icons.Outlined.PersonRemove, contentDescription = "Remove member", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }

            ThinHairlineDivider()
            Text(
                "Shared Media & Documents (${sharedMediaMessages.size})",
                style = MaterialTheme.typography.titleSmall
            )
            if (sharedMediaMessages.isEmpty()) {
                Text("No shared files in this conversation yet.", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
            } else {
                sharedMediaMessages.takeLast(12).reversed().forEach { m ->
                    Text(
                        "• ${m.attachmentTitle.ifBlank { m.attachmentType.uppercase() }} (${m.attachmentSubtitle.ifBlank { m.timeLabel }})",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
fun ForwardMessagesDialog(
    conversations: List<ConversationItem>,
    selectedCount: Int,
    onDismiss: () -> Unit,
    onSelectTarget: (ConversationItem) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Forward $selectedCount message${if (selectedCount > 1) "s" else ""}") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val publishable = conversations.filter { !it.archived && it.canCurrentUserPublish }
                if (publishable.isEmpty()) {
                    Text("No eligible conversations available to forward to.", style = MaterialTheme.typography.bodySmall)
                } else {
                    publishable.forEach { conv ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectTarget(conv) }
                                .padding(vertical = 8.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ParticipantAvatar(conv.avatarUrl, conv.avatarTag, conv.avatarColorHex, 34.dp)
                            Text(conv.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun EditMessageDialog(
    initialText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var edited by remember(initialText) { mutableStateOf(initialText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Message") },
        text = {
            OutlinedTextField(
                value = edited,
                onValueChange = { edited = it.take(4000) },
                maxLines = 5,
                modifier = Modifier.fillMaxWidth().testTag("edit_message_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { if (edited.isNotBlank()) onConfirm(edited.trim()) },
                modifier = Modifier.testTag("edit_message_confirm_button")
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ReportMessageDialog(
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var reason by remember { mutableStateOf("Harassment or inappropriate content") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report Message") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Select or describe why you are reporting this message to CollTalk moderation:", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it.take(300) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(reason.ifBlank { "Reported message" }) }) { Text("Report") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
