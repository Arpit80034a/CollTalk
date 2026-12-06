package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.ProfilePrivacyEvaluator
import com.example.data.model.UserPrivacySettingsDoc
import com.example.ui.theme.LocalCollTalkColors

/**
 * Full Phase 5 Privacy Controls screen exposing all 10 backend-enforced controls:
 * 1. Profile visibility
 * 2. Discoverability
 * 3. Phone number lookup
 * 4. Follow requests
 * 5. Messaging requests
 * 6. Connections visibility
 * 7. Portfolio visibility
 * 8. Online status
 * 9. Last seen
 * 10. Read receipts
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfilePrivacySettingsScreen(
    settings: UserPrivacySettingsDoc,
    hasVerifiedPhone: Boolean,
    onSaveSettings: (UserPrivacySettingsDoc) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val ext = LocalCollTalkColors.current
    var draft by remember(settings) { mutableStateOf(settings) }
    val hasUnsavedChanges = draft != settings

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Privacy Controls", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("privacy_settings_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = { onSaveSettings(draft) },
                        enabled = hasUnsavedChanges,
                        modifier = Modifier.testTag("privacy_settings_save_button")
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold)
                    }
                }
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = "Every privacy control below is enforced in Firebase Security Rules and backend APIs — never just hidden in the UI.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // 1. Profile Visibility
            item {
                PolicyChipSettingCard(
                    title = "1. Profile Visibility",
                    subtitle = "Controls who can open your profile, view your avatar/cover, and inspect your public details.",
                    options = ProfilePrivacyEvaluator.PROFILE_VISIBILITY_OPTIONS,
                    selected = draft.profileVisibility,
                    tagPrefix = "privacy_profile_vis",
                    onSelect = { draft = draft.copy(profileVisibility = it) }
                )
            }

            // 2. Discoverability + 3. Phone number lookup
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        ToggleSettingRow(
                            title = "2. Search & Username Discoverability",
                            subtitle = "Allow people to find you by @username, name, skills, or public QR link.",
                            checked = draft.discoverableByUsername,
                            testTag = "privacy_discoverable_toggle",
                            onCheckedChange = { draft = draft.copy(discoverableByUsername = it) }
                        )
                        HorizontalDivider(color = ext.divider)
                        ToggleSettingRow(
                            title = "3. Phone Number Lookup",
                            subtitle = if (hasVerifiedPhone) {
                                "Allow contacts who already have your verified mobile number to find your CollTalk profile."
                            } else {
                                "Link a verified mobile number in Account & Security before enabling phone lookup."
                            },
                            checked = draft.phoneDiscoveryEnabled,
                            enabled = hasVerifiedPhone || draft.phoneDiscoveryEnabled,
                            testTag = "privacy_phone_lookup_toggle",
                            onCheckedChange = { draft = draft.copy(phoneDiscoveryEnabled = it) }
                        )
                    }
                }
            }

            // 4. Follow requests
            item {
                PolicyChipSettingCard(
                    title = "4. Follow Requests",
                    subtitle = "Choose whether anyone can follow immediately or must request your approval first.",
                    options = ProfilePrivacyEvaluator.FOLLOW_POLICY_OPTIONS,
                    selected = draft.followRequestPolicy,
                    tagPrefix = "privacy_follow_policy",
                    onSelect = { draft = draft.copy(followRequestPolicy = it) }
                )
            }

            // 5. Messaging requests
            item {
                PolicyChipSettingCard(
                    title = "5. Messaging Requests",
                    subtitle = "Controls who can start a new direct conversation with you.",
                    options = ProfilePrivacyEvaluator.MESSAGE_POLICY_OPTIONS,
                    selected = draft.directMessagePolicy,
                    tagPrefix = "privacy_dm_policy",
                    onSelect = { draft = draft.copy(directMessagePolicy = it) }
                )
            }

            // 6. Connections visibility
            item {
                PolicyChipSettingCard(
                    title = "6. Connections Visibility",
                    subtitle = "Controls who can see your connections count and network relationships.",
                    options = ProfilePrivacyEvaluator.CONNECTIONS_VISIBILITY_OPTIONS,
                    selected = draft.connectionsVisibility,
                    tagPrefix = "privacy_connections_vis",
                    onSelect = { draft = draft.copy(connectionsVisibility = it) }
                )
            }

            // 7. Portfolio visibility
            item {
                PolicyChipSettingCard(
                    title = "7. Portfolio Visibility",
                    subtitle = "Default audience allowed to browse your academic projects, research, and achievements.",
                    options = ProfilePrivacyEvaluator.PORTFOLIO_VISIBILITY_OPTIONS,
                    selected = draft.portfolioVisibility,
                    tagPrefix = "privacy_portfolio_vis",
                    onSelect = { draft = draft.copy(portfolioVisibility = it) }
                )
            }

            // 8. Online status + 9. Last seen + 10. Read receipts
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        ToggleSettingRow(
                            title = "8. Online Status",
                            subtitle = "Show an active indicator when you are currently using CollTalk.",
                            checked = draft.onlineStatusVisible,
                            testTag = "privacy_online_status_toggle",
                            onCheckedChange = { draft = draft.copy(onlineStatusVisible = it) }
                        )
                        HorizontalDivider(color = ext.divider)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("9. Last Seen", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Controls who can read your last active timestamp in conversations.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.textSecondary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ProfilePrivacyEvaluator.LAST_SEEN_OPTIONS.forEach { option ->
                                    FilterChip(
                                        selected = draft.lastSeenVisibility == option,
                                        onClick = { draft = draft.copy(lastSeenVisibility = option) },
                                        label = { Text(ProfilePrivacyEvaluator.labelForPolicy(option)) },
                                        modifier = Modifier.testTag("privacy_last_seen_$option")
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = ext.divider)
                        ToggleSettingRow(
                            title = "10. Read Receipts",
                            subtitle = "Send read cursors when you open messages in direct and group chats.",
                            checked = draft.readReceiptsEnabled,
                            testTag = "privacy_read_receipts_toggle",
                            onCheckedChange = { draft = draft.copy(readReceiptsEnabled = it) }
                        )
                    }
                }
            }

            item {
                Button(
                    onClick = { onSaveSettings(draft) },
                    enabled = hasUnsavedChanges,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("privacy_settings_save_bottom_button")
                ) {
                    Text(if (hasUnsavedChanges) "Save Privacy Preferences" else "All Privacy Settings Saved")
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PolicyChipSettingCard(
    title: String,
    subtitle: String,
    options: List<String>,
    selected: String,
    tagPrefix: String,
    onSelect: (String) -> Unit
) {
    val ext = LocalCollTalkColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.divider),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                options.forEach { option ->
                    FilterChip(
                        selected = selected == option,
                        onClick = { onSelect(option) },
                        label = { Text(ProfilePrivacyEvaluator.labelForPolicy(option)) },
                        modifier = Modifier.testTag("${tagPrefix}_$option")
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    val ext = LocalCollTalkColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
