package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AiGroundingSnapshot
import com.example.ui.components.BackendStatusPill
import com.example.ui.components.ThinHairlineDivider
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.AiAssistantViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantScreen(
    viewModel: AiAssistantViewModel,
    groundingSnapshot: AiGroundingSnapshot,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ext = LocalCollTalkColors.current
    val listState = rememberLazyListState()
    var promptText by remember { mutableStateOf("") }
    var showDataPermissionsSheet by remember { mutableStateOf(false) }

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ext.chatCanvas)
            .imePadding()
    ) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text("CollTalk AI Assistant", style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                "Grounded Gemini · ${state.remainingToday}/${state.dailyLimit} prompts left today",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.tealAccent
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("ai_back_button")) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showDataPermissionsSheet = true },
                            modifier = Modifier.testTag("ai_data_permissions_button")
                        ) {
                            Icon(Icons.Outlined.Tune, contentDescription = "AI data permissions")
                        }
                        IconButton(onClick = { viewModel.clearConversation() }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Clear conversation")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                )
                ThinHairlineDivider()
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BackendStatusPill("Connected · Gemini AI (App Check Attested)", connected = true)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.8.dp, ext.divider),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showDataPermissionsSheet = true }
                            .testTag("ai_privacy_disclosure_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "AI Privacy: Only your selected CollTalk data is sent to Gemini. Private chats & verification docs are never shared. Tap to manage permissions.",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.textSecondary
                            )
                        }
                    }
                }
            }

            if (state.quotaNotice != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = state.quotaNotice.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.fillMaxWidth().padding(12.dp)
                        )
                    }
                }
            }

            items(state.messages, key = { it.id }) { msg ->
                val bg = when {
                    msg.isError -> ext.error.copy(alpha = 0.14f)
                    msg.fromUser -> ext.sentBubble
                    else -> ext.receivedBubble
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (msg.fromUser) Alignment.End else Alignment.Start
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = bg,
                        border = if (!msg.fromUser) BorderStroke(0.6.dp, ext.divider) else null,
                        modifier = Modifier.widthIn(max = 320.dp)
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (msg.text.isEmpty() && msg.isStreaming) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Text("Thinking...", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                                }
                            } else {
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (msg.isError) ext.error else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // Suggested Grounded Academic Prompts
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(vertical = 8.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(viewModel.suggestedPrompts) { suggestion ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ext.primarySoft,
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(enabled = !state.isGenerating && state.remainingToday > 0) {
                            viewModel.sendPrompt(suggestion, groundingSnapshot)
                        }
                ) {
                    Text(
                        text = suggestion,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        // Prompt composer
        Surface(color = MaterialTheme.colorScheme.background) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = promptText,
                    onValueChange = { promptText = it },
                    placeholder = { Text("Ask about your notices, projects, opportunities...") },
                    maxLines = 3,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.weight(1f).testTag("ai_prompt_input")
                )
                IconButton(
                    onClick = {
                        if (promptText.isNotBlank() && !state.isGenerating) {
                            viewModel.sendPrompt(promptText, groundingSnapshot)
                            promptText = ""
                        }
                    },
                    enabled = promptText.isNotBlank() && !state.isGenerating && state.remainingToday > 0,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            if (promptText.isNotBlank() && !state.isGenerating && state.remainingToday > 0)
                                MaterialTheme.colorScheme.primary
                            else ext.chipUnselected
                        )
                        .testTag("ai_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send to Gemini",
                        tint = if (promptText.isNotBlank() && !state.isGenerating && state.remainingToday > 0)
                            Color.White else ext.textSecondary
                    )
                }
            }
        }
    }

    if (showDataPermissionsSheet) {
        ModalBottomSheet(onDismissRequest = { showDataPermissionsSheet = false }) {
            val perms = state.permissions
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "AI Grounding & Data Permissions",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Control which authorized CollTalk records can be included in your AI prompts via Firebase AI Logic. Prompts are capped at ${state.dailyLimit}/day (${state.remainingToday} remaining).",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textSecondary
                )
                AiPermissionToggleRow(
                    title = "Academic Profile & Skills",
                    subtitle = "Institution, department, programme, skills & interests (emails/phones scrubbed)",
                    checked = perms.includeAcademicProfile,
                    onCheckedChange = { viewModel.updatePermissions(perms.copy(includeAcademicProfile = it)) }
                )
                AiPermissionToggleRow(
                    title = "Live Opportunities (${groundingSnapshot.opportunities.size})",
                    subtitle = "Authorized internships, jobs, scholarships & hackathons",
                    checked = perms.includeOpportunities,
                    onCheckedChange = { viewModel.updatePermissions(perms.copy(includeOpportunities = it)) }
                )
                AiPermissionToggleRow(
                    title = "Active Projects (${groundingSnapshot.projects.size})",
                    subtitle = "Open academic and startup collaboration listings",
                    checked = perms.includeProjects,
                    onCheckedChange = { viewModel.updatePermissions(perms.copy(includeProjects = it)) }
                )
                AiPermissionToggleRow(
                    title = "Communities (${groundingSnapshot.communities.size})",
                    subtitle = "Academic communities and study circles",
                    checked = perms.includeCommunities,
                    onCheckedChange = { viewModel.updatePermissions(perms.copy(includeCommunities = it)) }
                )
                AiPermissionToggleRow(
                    title = "Verified Official Notices (${groundingSnapshot.officialNotices.size})",
                    subtitle = "Official campus announcements for your institution",
                    checked = perms.includeOfficialNotices,
                    onCheckedChange = { viewModel.updatePermissions(perms.copy(includeOfficialNotices = it)) }
                )
                HorizontalDivider(color = ext.divider)
                AiPermissionToggleRow(
                    title = "Private Chats & Verification Docs (Locked Off)",
                    subtitle = "Direct messages, group chats, and ID documents are never transmitted to AI models.",
                    checked = false,
                    enabled = false,
                    onCheckedChange = {}
                )
            }
        }
    }
}

@Composable
private fun AiPermissionToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}
