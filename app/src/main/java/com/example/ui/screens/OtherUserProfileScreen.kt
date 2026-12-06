package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.*
import com.example.data.repository.StorageRepository
import com.example.ui.components.*
import com.example.ui.theme.LocalCollTalkColors

/**
 * Full Phase 5 public/authorized profile screen for viewing another CollTalk member.
 * Displays all 5 tabs (Posts, Portfolio, Achievements, Contributions, About),
 * real privacy-respecting metrics, and all required social actions:
 * Follow, Connect, Message, Request Guidance, Request Mentorship (when available),
 * Share Profile (respecting privacy), Report, and Block/Unblock.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OtherUserProfileScreen(
    bundle: AuthorizedProfileBundle?,
    isLoading: Boolean,
    errorMessage: String?,
    isFollowing: Boolean,
    isFollowPending: Boolean,
    isConnected: Boolean,
    isConnectionPendingOutgoing: Boolean,
    isConnectionPendingIncoming: Boolean,
    isBlocked: Boolean,
    storageRepository: StorageRepository,
    onBack: () -> Unit,
    onFollowToggle: (PublicProfileDoc) -> Unit,
    onConnectAction: (PublicProfileDoc) -> Unit,
    onAcceptConnection: (PublicProfileDoc) -> Unit,
    onMessageUser: (PublicProfileDoc) -> Unit,
    onSubmitGuidanceOrMentorship: (targetUid: String, targetName: String, requestType: String, topic: String, message: String) -> Unit,
    onReportUser: (targetUid: String, targetName: String, reason: String) -> Unit,
    onToggleBlockUser: (targetUid: String, targetName: String, currentlyBlocked: Boolean) -> Unit
) {
    BackHandler { onBack() }

    val ext = LocalCollTalkColors.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var showReputationDialog by remember { mutableStateOf(false) }
    var requestDialogType by remember { mutableStateOf<String?>(null) } // "guidance" | "mentorship"
    var showReportDialog by remember { mutableStateOf(false) }
    var showBlockDialog by remember { mutableStateOf(false) }

    val profile = bundle?.profile
    val metrics = bundle?.metrics

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = profile?.let { if (it.username.isNotBlank()) "@${it.username}" else it.displayName } ?: "Profile",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("other_profile_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (profile != null) {
                        IconButton(
                            onClick = { showShareDialog = true },
                            modifier = Modifier.testTag("other_profile_share_button")
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = "Share profile")
                        }
                        Box {
                            IconButton(
                                onClick = { showOverflowMenu = true },
                                modifier = Modifier.testTag("other_profile_more_button")
                            ) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "More actions")
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Report Account") },
                                    leadingIcon = { Icon(Icons.Outlined.Flag, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showReportDialog = true
                                    },
                                    modifier = Modifier.testTag("other_profile_report_action")
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isBlocked) "Unblock Account" else "Block Account") },
                                    leadingIcon = { Icon(Icons.Outlined.Block, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showBlockDialog = true
                                    },
                                    modifier = Modifier.testTag("other_profile_block_action")
                                )
                            }
                        }
                    }
                }
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        when {
            isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }

            errorMessage != null || bundle == null || profile == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ProfileTabEmptyState(
                        icon = Icons.Outlined.LockPerson,
                        title = "Profile Unavailable",
                        subtitle = errorMessage ?: "This profile is private or restricted by the member's privacy settings.",
                        actionLabel = "Go Back",
                        onAction = onBack
                    )
                }
            }

            else -> {
                val canMessage = ProfilePrivacyEvaluator.canDirectMessage(
                    policy = profile.messagingAvailability,
                    isConnected = isConnected || bundle.isConnected,
                    sameVerifiedInstitution = bundle.sameVerifiedInstitution
                ) && !isBlocked
                val showMentorshipButton = profile.mentorshipAvailable ||
                    profile.role.contains("Alumni", ignoreCase = true) ||
                    profile.role.contains("Faculty", ignoreCase = true)

                val portfolioGeneral = remember(bundle.portfolioItems) {
                    bundle.portfolioItems.filter { !PortfolioItemType.fromWireKey(it.itemType).isAchievementCategory }
                }
                val portfolioAchievements = remember(bundle.portfolioItems) {
                    bundle.portfolioItems.filter { PortfolioItemType.fromWireKey(it.itemType).isAchievementCategory }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .background(MaterialTheme.colorScheme.background)
                        .testTag("other_profile_list"),
                    contentPadding = PaddingValues(bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        ProfileBannerAndIdentityHeader(
                            displayName = profile.displayName,
                            username = profile.username,
                            pronouns = profile.pronouns,
                            bio = profile.bio,
                            role = profile.role,
                            institution = profile.institution,
                            campus = profile.campus,
                            department = profile.department,
                            programme = profile.programme,
                            graduationYear = profile.graduationYear,
                            verificationStatus = profile.approvedVerificationStatus,
                            profileImageUrl = profile.profileImageUrl,
                            profileImageStoragePath = profile.profileImageStoragePath,
                            coverImageUrl = profile.coverImageUrl,
                            coverImageStoragePath = profile.coverImageStoragePath,
                            portfolioLinks = profile.portfolioLinks,
                            mentorshipAvailable = profile.mentorshipAvailable,
                            storageRepository = storageRepository
                        )
                    }

                    // Social Actions Row 1: Follow, Connect, Message
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // Follow button (respects followRequestPolicy)
                                Button(
                                    onClick = { onFollowToggle(profile) },
                                    enabled = !isBlocked,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("other_profile_follow_button")
                                ) {
                                    Text(
                                        text = when {
                                            isFollowing -> "Following"
                                            isFollowPending -> "Requested"
                                            profile.followRequestPolicy == "approval_required" -> "Request Follow"
                                            else -> "Follow"
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                // Connect button
                                FilledTonalButton(
                                    onClick = {
                                        if (isConnectionPendingIncoming) onAcceptConnection(profile)
                                        else onConnectAction(profile)
                                    },
                                    enabled = !isBlocked && !isConnectionPendingOutgoing,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("other_profile_connect_button")
                                ) {
                                    Text(
                                        text = when {
                                            isConnected -> "Connected"
                                            isConnectionPendingIncoming -> "Accept"
                                            isConnectionPendingOutgoing -> "Pending"
                                            else -> "Connect"
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                // Message button
                                OutlinedButton(
                                    onClick = { onMessageUser(profile) },
                                    enabled = canMessage,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("other_profile_message_button")
                                ) {
                                    Text("Message", maxLines = 1)
                                }
                            }

                            // Social Actions Row 2: Request Guidance & Request Mentorship
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { requestDialogType = "guidance" },
                                    enabled = !isBlocked,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("other_profile_guidance_button")
                                ) {
                                    Icon(Icons.Outlined.HelpOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Request Guidance", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }

                                if (showMentorshipButton) {
                                    FilledTonalButton(
                                        onClick = { requestDialogType = "mentorship" },
                                        enabled = !isBlocked,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f).testTag("other_profile_mentorship_button")
                                    ) {
                                        Icon(Icons.Outlined.School, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Request Mentorship", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }

                    // Metrics Strip
                    if (metrics != null) {
                        item {
                            ProfileMetricsStrip(
                                postsCount = metrics.postsCount,
                                connectionsCount = if (metrics.connectionsVisible) metrics.connectionsCount else null,
                                projectsCount = metrics.projectsCount,
                                contributionsCount = metrics.contributionsCount,
                                followersCount = metrics.followersCount,
                                followingCount = metrics.followingCount
                            )
                        }
                    }

                    // Academic Reputation Card
                    item {
                        AcademicReputationCard(
                            summary = bundle.reputationSummary,
                            onViewHistory = { showReputationDialog = true }
                        )
                    }

                    // 5 Non-Wrapping Scrollable Tabs
                    item {
                        ProfileScrollableTabBar(
                            selectedTabIndex = selectedTab,
                            onSelectTab = { selectedTab = it }
                        )
                    }

                    when (selectedTab) {
                        0 -> {
                            if (bundle.posts.isEmpty()) {
                                item {
                                    ProfileTabEmptyState(
                                        icon = Icons.Outlined.DynamicFeed,
                                        title = "No visible posts",
                                        subtitle = "This member hasn't shared any posts visible to your account yet."
                                    )
                                }
                            } else {
                                items(bundle.posts, key = { it.id }) { post ->
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, ext.divider),
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(post.category, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                            Text(post.caption, style = MaterialTheme.typography.bodyMedium)
                                            Text("${post.reactionCount} likes · ${post.commentCount} comments", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                        }
                                    }
                                }
                            }
                        }

                        1 -> {
                            if (portfolioGeneral.isEmpty()) {
                                item {
                                    ProfileTabEmptyState(
                                        icon = Icons.Outlined.WorkOutline,
                                        title = "No visible portfolio entries",
                                        subtitle = "Projects, research, internships, and technical work will appear here once shared."
                                    )
                                }
                            } else {
                                items(portfolioGeneral, key = { it.id.ifBlank { it.itemId } }) { item ->
                                    PortfolioItemCard(item = item, isOwner = false)
                                }
                            }
                        }

                        2 -> {
                            if (portfolioAchievements.isEmpty()) {
                                item {
                                    ProfileTabEmptyState(
                                        icon = Icons.Outlined.EmojiEvents,
                                        title = "No visible achievements",
                                        subtitle = "Publications, certifications, and competition honours will appear here."
                                    )
                                }
                            } else {
                                items(portfolioAchievements, key = { it.id.ifBlank { it.itemId } }) { item ->
                                    PortfolioItemCard(item = item, isOwner = false)
                                }
                            }
                        }

                        3 -> {
                            if (bundle.reputationEvents.isEmpty()) {
                                item {
                                    ProfileTabEmptyState(
                                        icon = Icons.Outlined.VolunteerActivism,
                                        title = "No recorded contributions yet",
                                        subtitle = "Verified academic contributions and mentorship milestones are shown transparently here."
                                    )
                                }
                            } else {
                                items(bundle.reputationEvents, key = { it.id.ifBlank { it.eventId } }) { evt ->
                                    val typeObj = ReputationEventType.fromWireKey(evt.eventType)
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, ext.divider),
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(typeObj?.label ?: evt.eventType, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                                if (evt.reason.isNotBlank()) {
                                                    Text(evt.reason, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                                                }
                                            }
                                            Text("+${evt.points} pts", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = ext.success)
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            item {
                                AboutProfileSection(
                                    institution = profile.institution,
                                    campus = profile.campus,
                                    faculty = profile.faculty,
                                    department = profile.department,
                                    programme = profile.programme,
                                    graduationYear = profile.graduationYear,
                                    skills = profile.skills,
                                    academicInterests = profile.academicInterests.ifEmpty { profile.interests },
                                    researchInterests = profile.researchInterests,
                                    guidanceTopics = profile.guidanceTopics,
                                    portfolioLinks = profile.portfolioLinks,
                                    isOwner = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Guidance / Mentorship Request Dialog
    val reqType = requestDialogType
    if (reqType != null && profile != null) {
        var topic by remember(reqType) { mutableStateOf("") }
        var message by remember(reqType) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { requestDialogType = null },
            title = {
                Text(if (reqType == "mentorship") "Request Mentorship" else "Request Academic Guidance")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Send a structured request to ${profile.displayName.ifBlank { "@${profile.username}" }}.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = topic,
                        onValueChange = { topic = it.take(160) },
                        label = { Text("Topic *") },
                        placeholder = { Text(if (reqType == "mentorship") "e.g. Research & Placement Prep" else "e.g. Course project architecture") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("guidance_topic_input")
                    )
                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it.take(1000) },
                        label = { Text("Context / Question") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("guidance_message_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSubmitGuidanceOrMentorship(profile.uid, profile.displayName, reqType, topic.trim(), message.trim())
                        requestDialogType = null
                    },
                    enabled = topic.trim().length >= 3,
                    modifier = Modifier.testTag("guidance_submit_button")
                ) { Text("Send Request") }
            },
            dismissButton = {
                TextButton(onClick = { requestDialogType = null }) { Text("Cancel") }
            }
        )
    }

    if (showReportDialog && profile != null) {
        var reason by remember { mutableStateOf("Impersonation or academic misconduct") }
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            title = { Text("Report Profile") },
            text = {
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it.take(300) },
                    label = { Text("Reason for report") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onReportUser(profile.uid, profile.displayName, reason.trim())
                        showReportDialog = false
                    },
                    enabled = reason.trim().length >= 5
                ) { Text("Submit Report") }
            },
            dismissButton = {
                TextButton(onClick = { showReportDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showBlockDialog && profile != null) {
        AlertDialog(
            onDismissRequest = { showBlockDialog = false },
            title = { Text(if (isBlocked) "Unblock ${profile.displayName}?" else "Block ${profile.displayName}?") },
            text = {
                Text(
                    if (isBlocked) "They will be able to find your public profile and interact according to your privacy settings."
                    else "Blocking prevents messaging, follows, connections, and profile access between your accounts."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onToggleBlockUser(profile.uid, profile.displayName, isBlocked)
                        showBlockDialog = false
                    }
                ) { Text(if (isBlocked) "Unblock" else "Block") }
            },
            dismissButton = {
                TextButton(onClick = { showBlockDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showShareDialog && profile != null) {
        ProfileSharePrivacyDialog(
            displayName = profile.displayName,
            username = profile.username,
            institution = profile.institution,
            profileVisibility = profile.profileVisibility,
            discoverable = profile.discoverable,
            onDismiss = { showShareDialog = false }
        )
    }

    if (showReputationDialog && bundle != null) {
        ReputationHistoryDialog(
            summary = bundle.reputationSummary,
            events = bundle.reputationEvents,
            onDismiss = { showReputationDialog = false }
        )
    }
}
