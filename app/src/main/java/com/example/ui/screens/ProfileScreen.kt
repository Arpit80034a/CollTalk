package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ProjectItem
import com.example.data.model.RecordTypes
import com.example.data.model.VerificationTier
import com.example.ui.components.*
import com.example.ui.theme.BrandGradientEnd
import com.example.ui.theme.BrandGradientStart
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.theme.ThemeMode
import com.example.ui.viewmodel.CollTalkUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    uiState: CollTalkUiState,
    currentThemeMode: ThemeMode = ThemeMode.SYSTEM,
    openSettingsInitially: Boolean = false,
    onSettingsConsumed: () -> Unit = {},
    onOpenAppearance: () -> Unit = {},
    onOpenAccountSecurity: () -> Unit = {},
    onOpenContactsDiscovery: () -> Unit = {},
    onOpenDiagnostics: (() -> Unit)? = null,
    onUpdateProfile: (
        fullName: String,
        username: String,
        institution: String,
        programme: String,
        bio: String,
        githubUrl: String,
        skillsCsv: String
    ) -> Unit,
    onUploadProfilePhoto: (Uri) -> Unit = {},
    onChangeThemeMode: (String) -> Unit,
    onSubmitVerification: (institutionalEmail: String, enrollmentId: String) -> Unit,
    onOpenProject: (ProjectItem) -> Unit,
    onOpenAiAssistant: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val ext = LocalCollTalkColors.current
    val profile = uiState.profile

    var selectedTab by remember { mutableIntStateOf(1) } // Default to Projects tab matching mockup!
    var showEditSheet by remember { mutableStateOf(false) }
    var showReputationSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showSavedSheet by remember { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var showVerificationDialog by remember { mutableStateOf(false) }
    var showPortalPreviewDialog by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }

    val profilePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) onUploadProfilePhoto(uri)
    }

    LaunchedEffect(openSettingsInitially) {
        if (openSettingsInitially) {
            showSettingsSheet = true
            onSettingsConsumed()
        }
    }

    val tabs = listOf("Posts", "Projects", "Achievements", "About")
    val projectsCount = uiState.realProjectsCount
    val contributionsCount = uiState.realContributionsCount
    val connectionsCount = uiState.realConnectionsCount

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 30.dp)
    ) {
        // Header matching mockup: @student.research + badge + create/saved + menu
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "@${profile.username}",
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (profile.verificationStatus == "Verified") {
                        VerifiedCheckBadge(VerificationTier.STUDENT, 17.dp)
                    } else {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = ext.primarySoft,
                            modifier = Modifier.clickable { showVerificationDialog = true }
                        ) {
                            Text(
                                text = profile.verificationStatus,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { showSavedSheet = true },
                        modifier = Modifier.testTag("profile_saved_button")
                    ) {
                        Icon(Icons.Outlined.BookmarkBorder, contentDescription = "Saved Content")
                    }
                    IconButton(
                        onClick = { showSettingsSheet = true },
                        modifier = Modifier.testTag("profile_settings_button")
                    ) {
                        Icon(Icons.Outlined.Menu, contentDescription = "Settings and Appearance")
                    }
                }
            }
        }

        // Avatar + Academic Stats (Projects / Contributions / Connections — NO follower counts!)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val initials = profile.fullName
                    .split(" ")
                    .mapNotNull { it.firstOrNull()?.uppercase() }
                    .take(2)
                    .joinToString("")
                    .ifEmpty {
                        profile.username.firstOrNull()?.uppercase()?.toString() ?: "CT"
                    }

                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(BrandGradientStart, BrandGradientEnd))),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = initials,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                }

                Row(
                    modifier = Modifier.weight(1f).padding(start = 18.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    AcademicStatColumn("$projectsCount", "Projects")
                    AcademicStatColumn("$contributionsCount", "Contributions")
                    AcademicStatColumn("$connectionsCount", "Connections")
                }
            }
        }

        // Academic Identity Block
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = profile.fullName.ifBlank { "@${profile.username.ifBlank { "member" }}" },
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    )
                    if (profile.verificationStatus == "Verified") {
                        VerifiedCheckBadge(VerificationTier.STUDENT, 15.dp)
                    }
                }
                val roleInstLine = listOf(
                    profile.role.takeIf { it.isNotBlank() },
                    profile.institution.takeIf { it.isNotBlank() }
                ).filterNotNull().joinToString(" · ")
                if (roleInstLine.isNotBlank()) {
                    Text(
                        text = roleInstLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary
                    )
                }
                val progDeptLine = listOf(
                    profile.programme.takeIf { it.isNotBlank() },
                    profile.department.takeIf { it.isNotBlank() }
                ).filterNotNull().joinToString(" · ")
                if (progDeptLine.isNotBlank()) {
                    Text(
                        text = progDeptLine,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (profile.bio.isNotBlank()) {
                    Text(
                        text = profile.bio,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (profile.githubUrl.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Link,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "GitHub · Portfolio",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // Edit Profile & Share Profile action buttons
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showEditSheet = true }
                            .testTag("edit_profile_button"),
                        shape = RoundedCornerShape(10.dp),
                        color = ext.chipUnselected
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("Edit Profile", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showShareDialog = true }
                            .testTag("share_profile_button"),
                        shape = RoundedCornerShape(10.dp),
                        color = ext.chipUnselected
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("Share Profile", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        // Academic Reputation Box matching mockup
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { showReputationSheet = true }
                    .testTag("academic_reputation_card"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.8.dp, ext.divider)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WorkspacePremium,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Academic Reputation",
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp)
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Inspect reputation details",
                            tint = ext.textSecondary
                        )
                    }

                    if (uiState.reputationBadges.isEmpty()) {
                        Text(
                            text = "No verified academic badges yet. Publish projects, help peers, and complete institutional verification to build reputation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary
                        )
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(uiState.reputationBadges) { badge ->
                                Surface(shape = RoundedCornerShape(14.dp), color = ext.primarySoft) {
                                    Text(
                                        text = badge,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Profile Content Tabs (Posts | Projects | Achievements | About)
        item {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.primary,
                divider = { ThinHairlineDivider() },
                modifier = Modifier.padding(top = 6.dp)
            ) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selectedTab == idx) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (selectedTab == idx) MaterialTheme.colorScheme.primary else ext.textSecondary
                            )
                        }
                    )
                }
            }
        }

        // Tab Body
        when (selectedTab) {
            0 -> {
                val userPosts = uiState.exploreFeed.filter {
                    profile.username.isNotBlank() && it.authorHandle == profile.username
                }
                if (userPosts.isEmpty()) {
                    item {
                        CollTalkEmptyState(
                            icon = Icons.Outlined.Article,
                            title = "No posts yet",
                            subtitle = "Share your first project update or campus insight from Explore.",
                            testTag = "profile_posts_empty_state"
                        )
                    }
                } else {
                    items(userPosts) { post ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AcademicMediaVisual(
                                visual = post.visual,
                                contentDescription = post.caption,
                                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp))
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(post.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(post.caption, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("${post.timeAgo} · ${post.likesCount} reactions", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                            }
                        }
                        ThinHairlineDivider(Modifier.padding(horizontal = 16.dp))
                    }
                }
            }

            1 -> {
                if (uiState.projects.isEmpty()) {
                    item {
                        CollTalkEmptyState(
                            icon = Icons.Outlined.Layers,
                            title = "No projects yet",
                            subtitle = "Add your academic projects, research repositories or hackathon builds.",
                            actionLabel = "Edit Profile",
                            onAction = { showEditSheet = true },
                            testTag = "profile_projects_empty_state"
                        )
                    }
                } else {
                    item {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            uiState.projects.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    pair.forEach { proj ->
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { onOpenProject(proj) }
                                                .testTag("profile_project_${proj.id}"),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            AcademicMediaVisual(
                                                visual = proj.visual,
                                                contentDescription = proj.title,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .aspectRatio(1.25f)
                                                    .clip(RoundedCornerShape(10.dp))
                                            )
                                            Text(
                                                text = proj.title,
                                                style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = proj.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = ext.textSecondary,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                if (uiState.achievements.isEmpty()) {
                    item {
                        CollTalkEmptyState(
                            icon = Icons.Outlined.EmojiEvents,
                            title = "No achievements yet",
                            subtitle = "Verified academic milestones, hackathon wins, and club leadership badges will appear here.",
                            testTag = "profile_achievements_empty_state"
                        )
                    }
                } else {
                    items(uiState.achievements) { (title, tag, desc) ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(title, style = MaterialTheme.typography.titleSmall)
                            Text(
                                tag,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (tag.startsWith("Verified")) ext.tealAccent else ext.textSecondary
                            )
                            Text(desc, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        }
                        ThinHairlineDivider(Modifier.padding(horizontal = 16.dp))
                    }
                }
            }

            3 -> {
                item {
                    val hierarchy = listOf(
                        profile.institution,
                        profile.campus,
                        profile.faculty,
                        profile.department,
                        profile.programme,
                        profile.graduationYear.takeIf { it.isNotBlank() }?.let { "Batch $it" }
                    ).filterNotNull().filter { it.isNotBlank() }.joinToString(" → ")

                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Academic Hierarchy", style = MaterialTheme.typography.titleSmall)
                        Text(
                            hierarchy.ifBlank { "No academic details added yet. Tap Edit Profile to add your institution and programme." },
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary
                        )
                        Text("Technical Skills", style = MaterialTheme.typography.titleSmall)
                        if (profile.skills.isEmpty()) {
                            Text("No skills added yet.", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(profile.skills) { sk ->
                                    Surface(shape = RoundedCornerShape(8.dp), color = ext.primarySoft) {
                                        Text(sk, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
                                    }
                                }
                            }
                        }
                        Text("Research Interests", style = MaterialTheme.typography.titleSmall)
                        if (profile.interests.isEmpty()) {
                            Text("No research interests selected yet.", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(profile.interests) { interest ->
                                    Surface(shape = RoundedCornerShape(8.dp), color = ext.chipUnselected) {
                                        Text(interest, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Edit Profile Sheet (Persists to Firestore!)
    if (showEditSheet) {
        var name by remember(profile) { mutableStateOf(profile.fullName) }
        var handle by remember(profile) { mutableStateOf(profile.username) }
        var inst by remember(profile) { mutableStateOf(profile.institution) }
        var prog by remember(profile) { mutableStateOf(profile.programme) }
        var bio by remember(profile) { mutableStateOf(profile.bio) }
        var gh by remember(profile) { mutableStateOf(profile.githubUrl) }
        var skillsCsv by remember(profile) { mutableStateOf(profile.skills.joinToString(", ")) }

        ModalBottomSheet(onDismissRequest = { showEditSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Edit Academic Profile", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Full Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = handle, onValueChange = { handle = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = inst, onValueChange = { inst = it }, label = { Text("Institution") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = prog, onValueChange = { prog = it }, label = { Text("Programme") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = bio, onValueChange = { bio = it }, label = { Text("Bio") }, maxLines = 2, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = gh, onValueChange = { gh = it }, label = { Text("GitHub / Portfolio URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = skillsCsv, onValueChange = { skillsCsv = it }, label = { Text("Skills (comma separated)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(
                    onClick = {
                        onUpdateProfile(name, handle, inst, prog, bio, gh, skillsCsv)
                        showEditSheet = false
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("Save to Cloud Profile") }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Academic Reputation Breakdown Sheet
    if (showReputationSheet) {
        ModalBottomSheet(onDismissRequest = { showReputationSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Academic Reputation System", style = MaterialTheme.typography.titleLarge)
                Text(
                    "CollTalk highlights authentic academic contributions, mentorship, and verified projects instead of follower popularity. Reputation never gates access to education or employment.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textSecondary
                )
                if (uiState.reputationDimensions.isEmpty()) {
                    Text(
                        "No reputation points recorded yet. Points are earned strictly from real verified contributions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary
                    )
                } else {
                    uiState.reputationDimensions.forEach { dim ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ext.secondaryBackground,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(dim.title, style = MaterialTheme.typography.titleSmall)
                                    Text("+${dim.points} pts", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                }
                                Text(dim.description, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Settings, Appearance (Light/Dark/System), Verification & Sign-Out Sheet
    if (showSettingsSheet) {
        ModalBottomSheet(onDismissRequest = { showSettingsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Settings & Privacy", style = MaterialTheme.typography.titleLarge)

                SettingsRow(
                    icon = Icons.Outlined.Security,
                    title = "Account & Security",
                    subtitle = "Linked Phone/Google/Email, @username, Privacy & Devices",
                    testTag = "settings_account_security_row"
                ) {
                    showSettingsSheet = false
                    onOpenAccountSecurity()
                }
                SettingsRow(
                    icon = Icons.Outlined.PersonSearch,
                    title = "Contacts & People Discovery",
                    subtitle = "Find contacts, search people, QR code & invite friends",
                    testTag = "settings_contacts_discovery_row"
                ) {
                    showSettingsSheet = false
                    onOpenContactsDiscovery()
                }
                SettingsRow(
                    icon = Icons.Outlined.Palette,
                    title = "Appearance",
                    subtitle = "App Theme: ${currentThemeMode.label}",
                    testTag = "settings_appearance_row"
                ) {
                    showSettingsSheet = false
                    onOpenAppearance()
                }

                ThinHairlineDivider()

                SettingsRow(Icons.Outlined.PhotoCamera, "Update Profile Photo", "Upload via Android Photo Picker to Cloud Storage") {
                    showSettingsSheet = false
                    profilePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                SettingsRow(Icons.Outlined.VerifiedUser, "Account Verification", "Current status: ${profile.verificationStatus}") {
                    showSettingsSheet = false
                    showVerificationDialog = true
                }
                SettingsRow(Icons.Rounded.AutoAwesome, "CollTalk AI Academic Assistant", "Connected via Firebase AI Logic (Gemini)") {
                    showSettingsSheet = false
                    onOpenAiAssistant()
                }
                SettingsRow(Icons.Outlined.Block, "Blocked Users", "${uiState.blockedUserIds.size} user(s) restricted in backend") {}
                SettingsRow(Icons.Outlined.AdminPanelSettings, "Institution & Admin Portals", "Role-gated governance & audit overview") {
                    showSettingsSheet = false
                    showPortalPreviewDialog = true
                }
                if (onOpenDiagnostics != null) {
                    SettingsRow(
                        icon = Icons.Outlined.BugReport,
                        title = "Development Diagnostics",
                        subtitle = "Debug-only Firebase binding & live connectivity check",
                        testTag = "settings_dev_diagnostics_row"
                    ) {
                        showSettingsSheet = false
                        onOpenDiagnostics()
                    }
                }

                ThinHairlineDivider()

                OutlinedButton(
                    onClick = {
                        showSettingsSheet = false
                        onSignOut()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp).testTag("sign_out_button")
                ) {
                    Text("Sign Out")
                }

                TextButton(
                    onClick = {
                        showSettingsSheet = false
                        showDeleteAccountDialog = true
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = ext.error),
                    modifier = Modifier.fillMaxWidth().testTag("delete_account_button")
                ) {
                    Text("Delete Account & Data Permanently")
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showDeleteAccountDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAccountDialog = false },
            title = { Text("Delete CollTalk Account?") },
            text = {
                Text(
                    "This permanently removes your Firebase Authentication account, private profile, public discovery profile, username reservation, and device notification tokens. Retained shared messages follow our Data Retention policy.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAccountDialog = false
                        onDeleteAccount()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.error)
                ) { Text("Delete Permanently") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAccountDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Saved Content Sheet
    if (showSavedSheet) {
        val savedItems = uiState.records.filter { it.recordType == RecordTypes.SAVED }
        ModalBottomSheet(onDismissRequest = { showSavedSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Saved Content (${savedItems.size})", style = MaterialTheme.typography.titleLarge)
                if (savedItems.isEmpty()) {
                    Text("Bookmark posts, official circulars, resources, or opportunities to access them privately here.", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                } else {
                    savedItems.forEach { rec ->
                        Surface(shape = RoundedCornerShape(12.dp), color = ext.secondaryBackground, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(rec.category.ifBlank { "Saved" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(rec.title, style = MaterialTheme.typography.titleSmall)
                                if (rec.subtitle.isNotBlank()) Text(rec.subtitle, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Institutional Verification Submission Dialog (Never self-verifies!)
    if (showVerificationDialog) {
        var instEmail by remember { mutableStateOf("") }
        var enrollmentId by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showVerificationDialog = false },
            title = { Text("Submit Institutional Verification") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Trusted verification badges are approved exclusively by authorized administrators. Submitting sets status to Pending Verification.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary
                    )
                    OutlinedTextField(
                        value = instEmail,
                        onValueChange = { instEmail = it },
                        label = { Text("Institutional email (.ac.in / .edu)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = enrollmentId,
                        onValueChange = { enrollmentId = it },
                        label = { Text("Enrollment / ID reference (kept private)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (instEmail.isNotBlank()) {
                            onSubmitVerification(instEmail, enrollmentId)
                            showVerificationDialog = false
                        }
                    },
                    enabled = instEmail.isNotBlank()
                ) { Text("Submit for Review") }
            },
            dismissButton = {
                TextButton(onClick = { showVerificationDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showShareDialog) {
        AlertDialog(
            onDismissRequest = { showShareDialog = false },
            title = { Text("Share CollTalk Profile & QR") },
            text = {
                ProfileQrCard(
                    displayName = profile.fullName,
                    username = profile.username,
                    institution = profile.institution,
                    onShareProfile = {
                        CollTalkShareHelper.shareProfile(context, profile.fullName, profile.username)
                    }
                )
            },
            confirmButton = {
                Button(onClick = { showShareDialog = false }) { Text("Done") }
            }
        )
    }

    if (showPortalPreviewDialog) {
        AlertDialog(
            onDismissRequest = { showPortalPreviewDialog = false },
            title = { Text("Admin & Institution Portals") },
            text = {
                Text(
                    "Role-Based Access Control (RBAC) enforces strict separation: Student accounts cannot approve verification badges, publish Official News, or read private user messages. Institution and Platform Admin consoles require server-authorized admin roles."
                )
            },
            confirmButton = {
                Button(onClick = { showPortalPreviewDialog = false }) { Text("Understood") }
            }
        )
    }
}

@Composable
private fun AcademicStatColumn(value: String, label: String) {
    val ext = LocalCollTalkColors.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ext.textSecondary
        )
    }
}

@Composable
private fun SettingsRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    testTag: String? = null,
    onClick: () -> Unit
) {
    val ext = LocalCollTalkColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = ext.textSecondary,
            modifier = Modifier.size(18.dp)
        )
    }
}
