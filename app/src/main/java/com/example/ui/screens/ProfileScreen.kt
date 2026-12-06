package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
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
import com.example.ui.theme.ThemeMode
import com.example.ui.viewmodel.CollTalkUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    uiState: CollTalkUiState,
    storageRepository: StorageRepository = StorageRepository(),
    currentThemeMode: ThemeMode = ThemeMode.SYSTEM,
    openSettingsInitially: Boolean = false,
    onSettingsConsumed: () -> Unit = {},
    onOpenEditProfile: () -> Unit = {},
    onOpenPrivacySettings: () -> Unit = {},
    onOpenAppearance: () -> Unit = {},
    onOpenAccountSecurity: () -> Unit = {},
    onOpenContactsDiscovery: () -> Unit = {},
    onOpenDiagnostics: (() -> Unit)? = null,
    onOpenOtherUserProfile: (String) -> Unit = {},
    onUploadPortfolioMedia: (Uri, String, (String?, String?) -> Unit) -> Unit = { _, _, cb -> cb(null, null) },
    onSavePortfolioItem: (
        existingId: String?,
        type: PortfolioItemType,
        title: String,
        description: String,
        organization: String,
        startDate: String,
        endDate: String,
        ongoing: Boolean,
        mediaUrls: List<String>,
        mediaStoragePaths: List<String>,
        externalLinks: List<String>,
        visibility: String,
        requestVerification: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
    onDeletePortfolioItem: (String) -> Unit = {},
    onSubmitVerification: (institutionalEmail: String, enrollmentId: String) -> Unit = { _, _ -> },
    onOpenAiAssistant: () -> Unit = {},
    onSignOut: () -> Unit = {},
    onDeleteAccount: () -> Unit = {},
    onApproveFollowRequest: (uid: String, displayName: String) -> Unit = { _, _ -> },
    onDeclineFollowRequest: (uid: String) -> Unit = {},
    onUnfollowUser: (uid: String, displayName: String) -> Unit = { _, _ -> },
    onAcceptConnectionRequest: (uid: String, displayName: String) -> Unit = { _, _ -> },
    onDeclineConnectionRequest: (uid: String) -> Unit = {},
    onRemoveConnection: (uid: String, displayName: String) -> Unit = { _, _ -> }
) {
    val ext = LocalCollTalkColors.current
    val profile = uiState.profile
    val privacy = uiState.privacySettings

    var selectedTab by remember { mutableIntStateOf(0) }
    var showReputationDialog by remember { mutableStateOf(false) }
    var showNetworkSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var showVerificationDialog by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var editingPortfolioItem by remember { mutableStateOf<PortfolioItemDoc?>(null) }
    var showNewPortfolioDialog by remember { mutableStateOf(false) }

    LaunchedEffect(openSettingsInitially) {
        if (openSettingsInitially) {
            showSettingsSheet = true
            onSettingsConsumed()
        }
    }

    val pendingRequestsCount = uiState.incomingFollowRequestUids.size + uiState.incomingConnectionRequestUids.size
    val myPosts = remember(uiState.exploreFeed, uiState.currentUserId) {
        uiState.exploreFeed.filter { it.authorId == uiState.currentUserId }
    }
    val portfolioGeneral = remember(uiState.myPortfolioItems) {
        uiState.myPortfolioItems.filter { !PortfolioItemType.fromWireKey(it.itemType).isAchievementCategory }
    }
    val portfolioAchievements = remember(uiState.myPortfolioItems) {
        uiState.myPortfolioItems.filter { PortfolioItemType.fromWireKey(it.itemType).isAchievementCategory }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("profile_screen_list"),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top utility bar
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CollTalkLogoMark(size = 24.dp)
                    Text(
                        text = if (profile.username.isNotBlank()) "@${profile.username}" else "My Profile",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { showShareDialog = true },
                        modifier = Modifier.testTag("profile_top_share_button")
                    ) {
                        Icon(Icons.Outlined.QrCode2, contentDescription = "Share profile QR and link")
                    }
                    BadgedBox(
                        badge = {
                            if (pendingRequestsCount > 0) {
                                Badge { Text(pendingRequestsCount.toString()) }
                            }
                        }
                    ) {
                        IconButton(
                            onClick = { showNetworkSheet = true },
                            modifier = Modifier.testTag("profile_network_button")
                        ) {
                            Icon(Icons.Outlined.PeopleOutline, contentDescription = "Network and requests")
                        }
                    }
                    IconButton(
                        onClick = { showSettingsSheet = true },
                        modifier = Modifier.testTag("profile_settings_menu_button")
                    ) {
                        Icon(Icons.Rounded.Menu, contentDescription = "Profile settings")
                    }
                }
            }
        }

        // Cover + Avatar + Identity Block
        item {
            ProfileBannerAndIdentityHeader(
                displayName = profile.fullName,
                username = profile.username,
                pronouns = profile.pronouns,
                bio = profile.bio,
                role = profile.approvedRole.takeIf { it != "Unassigned" && it.isNotBlank() } ?: profile.role,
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
                storageRepository = storageRepository,
                onEditCoverClick = onOpenEditProfile,
                onEditAvatarClick = onOpenEditProfile
            )
        }

        // Primary action row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenEditProfile,
                    modifier = Modifier.weight(1f).testTag("profile_edit_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Edit Profile", maxLines = 1)
                }
                FilledTonalButton(
                    onClick = { showNewPortfolioDialog = true },
                    modifier = Modifier.weight(1f).testTag("profile_add_portfolio_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Portfolio", maxLines = 1)
                }
                OutlinedIconButton(
                    onClick = onOpenPrivacySettings,
                    modifier = Modifier.testTag("profile_privacy_quick_button")
                ) {
                    Icon(Icons.Outlined.Lock, contentDescription = "Privacy Controls")
                }
            }
        }

        // Authoritative Metrics Strip (0 on fresh account)
        item {
            ProfileMetricsStrip(
                postsCount = uiState.realPostsCount,
                connectionsCount = uiState.realConnectionsCount,
                projectsCount = uiState.realProjectsCount,
                contributionsCount = uiState.realContributionsCount,
                followersCount = uiState.realFollowersCount,
                followingCount = uiState.realFollowingCount,
                onConnectionsClick = { showNetworkSheet = true }
            )
        }

        // Transparent Contribution-Based Academic Reputation Card
        item {
            AcademicReputationCard(
                summary = uiState.myReputationSummary,
                onViewHistory = { showReputationDialog = true }
            )
        }

        // Institutional Verification prompt when unverified
        if (profile.approvedVerificationStatus != "Verified") {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clickable { showVerificationDialog = true }
                        .testTag("profile_verify_campus_card")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (profile.verificationStatus == "Pending Verification") "Verification Under Review" else "Verify Institutional Identity",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (profile.verificationStatus == "Pending Verification") {
                                    "Your campus credentials are awaiting authorized reviewer approval."
                                } else {
                                    "Submit your institutional email & enrollment ID for official campus verification."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.textSecondary
                            )
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }
        }

        // 5 Non-Wrapping Scrollable Profile Tabs
        item {
            ProfileScrollableTabBar(
                selectedTabIndex = selectedTab,
                onSelectTab = { selectedTab = it }
            )
        }

        when (selectedTab) {
            // TAB 0: POSTS
            0 -> {
                if (myPosts.isEmpty()) {
                    item {
                        ProfileTabEmptyState(
                            icon = Icons.Outlined.DynamicFeed,
                            title = "No posts published yet",
                            subtitle = "Posts, study notes, and project updates you publish in Explore will appear here."
                        )
                    }
                } else {
                    items(myPosts, key = { it.id }) { post ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, ext.divider),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(post.category, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                    Text(post.timeAgo, style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                }
                                Text(post.caption, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${post.likesCount} likes · ${post.commentCount} comments",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.textSecondary
                                )
                            }
                        }
                    }
                }
            }

            // TAB 1: PORTFOLIO
            1 -> {
                if (portfolioGeneral.isEmpty()) {
                    item {
                        ProfileTabEmptyState(
                            icon = Icons.Outlined.WorkOutline,
                            title = "Build your academic portfolio",
                            subtitle = "Add academic projects, research work, GitHub repositories, internships, experience, volunteer work, or technical skills.",
                            actionLabel = "Add Portfolio Entry",
                            onAction = { showNewPortfolioDialog = true }
                        )
                    }
                } else {
                    items(portfolioGeneral, key = { it.id.ifBlank { it.itemId } }) { item ->
                        PortfolioItemCard(
                            item = item,
                            isOwner = true,
                            onEdit = { editingPortfolioItem = item }
                        )
                    }
                }
            }

            // TAB 2: ACHIEVEMENTS
            2 -> {
                if (portfolioAchievements.isEmpty()) {
                    item {
                        ProfileTabEmptyState(
                            icon = Icons.Outlined.EmojiEvents,
                            title = "No achievements added yet",
                            subtitle = "Record publications, certifications, and competition achievements. Verified items are clearly distinguished from self-reported entries.",
                            actionLabel = "Add Achievement",
                            onAction = { showNewPortfolioDialog = true }
                        )
                    }
                } else {
                    items(portfolioAchievements, key = { it.id.ifBlank { it.itemId } }) { item ->
                        PortfolioItemCard(
                            item = item,
                            isOwner = true,
                            onEdit = { editingPortfolioItem = item }
                        )
                    }
                }
            }

            // TAB 3: CONTRIBUTIONS
            3 -> {
                if (uiState.myReputationEvents.isEmpty()) {
                    item {
                        ProfileTabEmptyState(
                            icon = Icons.Outlined.VolunteerActivism,
                            title = "No verified contributions yet",
                            subtitle = "Helpful academic answers, accepted project contributions, completed mentorships, verified achievements, approved resources, and community service are logged here transparently."
                        )
                    }
                } else {
                    items(uiState.myReputationEvents, key = { it.id.ifBlank { it.eventId } }) { evt ->
                        val typeObj = ReputationEventType.fromWireKey(evt.eventType)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, ext.divider),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(typeObj?.label ?: evt.eventType, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    if (evt.reason.isNotBlank()) {
                                        Text(evt.reason, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                                    }
                                }
                                Surface(shape = RoundedCornerShape(8.dp), color = ext.tealSoft) {
                                    Text(
                                        "+${evt.points} pts",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = ext.success,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // TAB 4: ABOUT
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
                        isOwner = true,
                        onEditProfile = onOpenEditProfile
                    )
                }
            }
        }
    }

    // Add / Edit Portfolio Item Dialog
    if (showNewPortfolioDialog || editingPortfolioItem != null) {
        PortfolioItemEditorDialog(
            existingItem = editingPortfolioItem,
            onUploadAttachment = onUploadPortfolioMedia,
            onSave = { existingId, type, title, desc, org, start, end, ongoing, mediaUrls, mediaPaths, links, vis, reqVerify ->
                onSavePortfolioItem(existingId, type, title, desc, org, start, end, ongoing, mediaUrls, mediaPaths, links, vis, reqVerify)
                showNewPortfolioDialog = false
                editingPortfolioItem = null
            },
            onDelete = if (editingPortfolioItem != null) { id ->
                onDeletePortfolioItem(id)
                editingPortfolioItem = null
            } else null,
            onDismiss = {
                showNewPortfolioDialog = false
                editingPortfolioItem = null
            }
        )
    }

    if (showReputationDialog) {
        ReputationHistoryDialog(
            summary = uiState.myReputationSummary,
            events = uiState.myReputationEvents,
            onDismiss = { showReputationDialog = false }
        )
    }

    if (showShareDialog) {
        ProfileSharePrivacyDialog(
            displayName = profile.fullName,
            username = profile.username,
            institution = profile.institution,
            profileVisibility = privacy.profileVisibility,
            discoverable = privacy.discoverableByUsername,
            onDismiss = { showShareDialog = false },
            onOpenPrivacySettings = onOpenPrivacySettings
        )
    }

    if (showVerificationDialog) {
        var instEmail by remember { mutableStateOf("") }
        var enrollmentId by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showVerificationDialog = false },
            title = { Text("Institutional Verification") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Submit your official institutional email and student/faculty ID for reviewer verification.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = instEmail,
                        onValueChange = { instEmail = it },
                        label = { Text("Institutional Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = enrollmentId,
                        onValueChange = { enrollmentId = it },
                        label = { Text("Enrollment / Staff ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSubmitVerification(instEmail.trim(), enrollmentId.trim())
                        showVerificationDialog = false
                    },
                    enabled = instEmail.contains("@") && enrollmentId.isNotBlank()
                ) { Text("Submit") }
            },
            dismissButton = {
                TextButton(onClick = { showVerificationDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Network & Requests Sheet
    if (showNetworkSheet) {
        ModalBottomSheet(onDismissRequest = { showNetworkSheet = false }) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text("Network & Requests", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }

                if (uiState.incomingConnectionRequestUids.isNotEmpty()) {
                    item {
                        Text("Connection Requests (${uiState.incomingConnectionRequestUids.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    items(uiState.incomingConnectionRequestUids.toList()) { reqUid ->
                        val peer = uiState.discoverableUsers.firstOrNull { it.uid == reqUid }
                        val name = peer?.displayName?.ifBlank { "@${peer.username}" } ?: "Member ${reqUid.take(6)}"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showNetworkSheet = false
                                    onOpenOtherUserProfile(reqUid)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilledTonalButton(onClick = { onAcceptConnectionRequest(reqUid, name) }) { Text("Accept") }
                                TextButton(onClick = { onDeclineConnectionRequest(reqUid) }) { Text("Decline") }
                            }
                        }
                    }
                }

                if (uiState.incomingFollowRequestUids.isNotEmpty()) {
                    item {
                        Text("Follow Requests (${uiState.incomingFollowRequestUids.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    items(uiState.incomingFollowRequestUids.toList()) { reqUid ->
                        val peer = uiState.discoverableUsers.firstOrNull { it.uid == reqUid }
                        val name = peer?.displayName?.ifBlank { "@${peer.username}" } ?: "Member ${reqUid.take(6)}"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(name, style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilledTonalButton(onClick = { onApproveFollowRequest(reqUid, name) }) { Text("Approve") }
                                TextButton(onClick = { onDeclineFollowRequest(reqUid) }) { Text("Decline") }
                            }
                        }
                    }
                }

                if (uiState.acceptedConnectionUids.isNotEmpty()) {
                    item {
                        Text("Connections (${uiState.acceptedConnectionUids.size})", style = MaterialTheme.typography.labelLarge)
                    }
                    items(uiState.acceptedConnectionUids.toList()) { peerUid ->
                        val peer = uiState.discoverableUsers.firstOrNull { it.uid == peerUid }
                        val name = peer?.displayName?.ifBlank { "@${peer.username}" } ?: "Member ${peerUid.take(6)}"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showNetworkSheet = false
                                    onOpenOtherUserProfile(peerUid)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(name, style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { onRemoveConnection(peerUid, name) }) { Text("Remove") }
                        }
                    }
                }

                if (uiState.followingUids.isNotEmpty()) {
                    item {
                        Text("Following (${uiState.followingUids.size})", style = MaterialTheme.typography.labelLarge)
                    }
                    items(uiState.followingUids.toList()) { peerUid ->
                        val peer = uiState.discoverableUsers.firstOrNull { it.uid == peerUid }
                        val name = peer?.displayName?.ifBlank { "@${peer.username}" } ?: "Member ${peerUid.take(6)}"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showNetworkSheet = false
                                    onOpenOtherUserProfile(peerUid)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(name, style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { onUnfollowUser(peerUid, name) }) { Text("Unfollow") }
                        }
                    }
                }

                if (pendingRequestsCount == 0 && uiState.acceptedConnectionUids.isEmpty() && uiState.followingUids.isEmpty()) {
                    item {
                        Text(
                            "No connections, followers, or pending requests yet. Use People Discovery to find classmates, mentors, and faculty.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ext.textSecondary
                        )
                    }
                }
            }
        }
    }

    // Settings Drawer Sheet
    if (showSettingsSheet) {
        ModalBottomSheet(onDismissRequest = { showSettingsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Profile & Account Settings", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                SettingsRowItem(Icons.Outlined.Lock, "Privacy Controls (10 Settings)", "Visibility, follow/DM policies, presence, read receipts", "settings_privacy_row") {
                    showSettingsSheet = false
                    onOpenPrivacySettings()
                }
                SettingsRowItem(Icons.Outlined.Palette, "Appearance", "Theme: ${currentThemeMode.label}", "settings_appearance_row") {
                    showSettingsSheet = false
                    onOpenAppearance()
                }
                SettingsRowItem(Icons.Outlined.Security, "Account & Security", "Linked providers, sessions, phone discovery", "settings_account_security_row") {
                    showSettingsSheet = false
                    onOpenAccountSecurity()
                }
                SettingsRowItem(Icons.Outlined.PersonSearch, "People Discovery & Contacts", "Find peers by @username, skills, or contacts", "settings_discovery_row") {
                    showSettingsSheet = false
                    onOpenContactsDiscovery()
                }
                SettingsRowItem(Icons.Outlined.AutoAwesome, "CollTalk AI Study Assistant", "Academic guidance & explanations", "settings_ai_row") {
                    showSettingsSheet = false
                    onOpenAiAssistant()
                }
                if (onOpenDiagnostics != null) {
                    SettingsRowItem(Icons.Outlined.BugReport, "Backend Diagnostics", "Check Firebase connectivity & status", "settings_diag_row") {
                        showSettingsSheet = false
                        onOpenDiagnostics()
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ext.divider)
                SettingsRowItem(Icons.Outlined.Logout, "Sign Out", "Sign out of this device", "settings_sign_out_row") {
                    showSettingsSheet = false
                    onSignOut()
                }
                SettingsRowItem(Icons.Outlined.DeleteForever, "Delete Account", "Permanently purge your account and data", "settings_delete_account_row", isDestructive = true) {
                    showSettingsSheet = false
                    showDeleteAccountDialog = true
                }
            }
        }
    }

    if (showDeleteAccountDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAccountDialog = false },
            title = { Text("Delete Account?") },
            text = { Text("This permanently deletes your CollTalk profile, portfolio items, posts, and stored files. This action cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAccountDialog = false
                        onDeleteAccount()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete Permanently") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAccountDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutProfileSection(
    institution: String,
    campus: String,
    faculty: String,
    department: String,
    programme: String,
    graduationYear: String,
    skills: List<String>,
    academicInterests: List<String>,
    researchInterests: List<String>,
    guidanceTopics: List<String>,
    portfolioLinks: List<PortfolioLinkDoc>,
    isOwner: Boolean,
    onEditProfile: (() -> Unit)? = null
) {
    val ext = LocalCollTalkColors.current
    val hasAny = listOf(institution, campus, faculty, department, programme, graduationYear).any { it.isNotBlank() } ||
        skills.isNotEmpty() || academicInterests.isNotEmpty() || researchInterests.isNotEmpty() || portfolioLinks.isNotEmpty()

    if (!hasAny) {
        ProfileTabEmptyState(
            icon = Icons.Outlined.Info,
            title = "No academic details added yet",
            subtitle = "Add your education, skills, academic interests, research topics, and public portfolio links.",
            actionLabel = if (isOwner) "Complete Profile" else null,
            onAction = onEditProfile
        )
        return
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.divider),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Education & Academic Profile", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            val eduRows = listOfNotNull(
                institution.takeIf { it.isNotBlank() }?.let { "Institution" to it },
                campus.takeIf { it.isNotBlank() }?.let { "Campus" to it },
                faculty.takeIf { it.isNotBlank() }?.let { "Faculty" to it },
                department.takeIf { it.isNotBlank() }?.let { "Department" to it },
                programme.takeIf { it.isNotBlank() }?.let { "Degree / Course" to it },
                graduationYear.takeIf { it.isNotBlank() }?.let { "Graduation Year" to it }
            )
            eduRows.forEach { (k, v) ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(k, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                    Text(v, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                }
            }

            if (skills.isNotEmpty()) {
                HorizontalDivider(color = ext.divider)
                Text("Skills", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    skills.forEach { SuggestionChip(onClick = {}, label = { Text(it) }) }
                }
            }
            if (academicInterests.isNotEmpty()) {
                HorizontalDivider(color = ext.divider)
                Text("Academic Interests", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    academicInterests.forEach { SuggestionChip(onClick = {}, label = { Text(it) }) }
                }
            }
            if (researchInterests.isNotEmpty()) {
                HorizontalDivider(color = ext.divider)
                Text("Research Interests", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    researchInterests.forEach { SuggestionChip(onClick = {}, label = { Text(it) }) }
                }
            }
            if (guidanceTopics.isNotEmpty()) {
                HorizontalDivider(color = ext.divider)
                Text("Mentorship & Guidance Topics", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    guidanceTopics.forEach { SuggestionChip(onClick = {}, label = { Text(it) }) }
                }
            }
        }
    }
}

@Composable
private fun SettingsRowItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    val ext = LocalCollTalkColors.current
    val tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 10.dp, horizontal = 4.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = tint)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = ext.textSecondary)
    }
}
