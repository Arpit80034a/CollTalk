package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.*
import com.example.data.repository.ProjectWorkspaceSnapshot
import com.example.ui.components.CollTalkEmptyState
import com.example.ui.components.CollTalkFilterChip
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CareerProjectMarketplaceView(
    uiState: CollTalkUiState,
    initialProjectId: String?,
    onCreateProject: (
        title: String,
        category: String,
        description: String,
        objectives: String,
        skills: List<String>,
        openRoles: List<String>,
        duration: String,
        repoUrl: String,
        joinPolicy: String,
        mediaUri: Uri?,
    ) -> Unit,
    onApplyToProject: (projectId: String, role: String, pitch: String, portfolioUrl: String) -> Unit,
    onReviewProjectApplication: (project: ProjectDoc, application: ProjectApplicationDoc, accept: Boolean, reviewNote: String) -> Unit,
    onLoadProjectWorkspace: (String) -> Unit,
    onAddProjectMilestone: (projectId: String, title: String, description: String, dueDate: String) -> Unit,
    onToggleProjectMilestone: (projectId: String, milestone: ProjectMilestoneDoc) -> Unit,
    onAddProjectResource: (projectId: String, title: String, description: String, resourceUrl: String, fileUri: Uri?) -> Unit,
    onPublishProjectUpdate: (projectId: String, headline: String, body: String) -> Unit,
    onToggleSave: (targetId: String, targetType: String, title: String, subtitle: String) -> Unit,
    onOpenChatById: (String) -> Unit,
    onShareToChat: (title: String, subtitle: String, type: String, refId: String) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    val context = LocalContext.current
    var search by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf("All") }
    var showCreateDialog by remember { mutableStateOf(false) }
    var activeProject by remember(initialProjectId, uiState.projectDocs) {
        mutableStateOf(
            if (!initialProjectId.isNullOrBlank()) uiState.projectDocs.find { it.id == initialProjectId } else null,
        )
    }

    val categories = listOf("All", "AI & ML", "Systems", "Web & Mobile", "Hardware", "Research", "Open Source")
    val savedIds = remember(uiState.savedTargetIds, uiState.savedCareerContent) {
        uiState.savedTargetIds + uiState.savedCareerContent.map { it.targetId }.toSet()
    }
    val filteredProjects = remember(uiState.projectDocs, search, categoryFilter) {
        val q = search.trim().lowercase()
        uiState.projectDocs.filter { proj ->
            val matchCat = categoryFilter == "All" || proj.category.equals(categoryFilter, ignoreCase = true)
            val matchQ = q.isBlank() ||
                proj.title.lowercase().contains(q) ||
                proj.description.lowercase().contains(q) ||
                proj.objectives.lowercase().contains(q) ||
                proj.skills.any { it.lowercase().contains(q) } ||
                proj.openRoles.any { it.lowercase().contains(q) }
            matchCat && matchQ
        }
    }

    LaunchedEffect(activeProject?.id) {
        activeProject?.id?.let { onLoadProjectWorkspace(it) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Project Marketplace", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Form real teams, manage milestones, and collaborate in CollTalk project chats.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary,
                    )
                }
                Button(
                    onClick = { showCreateDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(48.dp).testTag("create_project_button"),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Create")
                }
            }
        }

        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search projects, skills, or open roles...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("project_search_input"),
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories) { cat ->
                    CollTalkFilterChip(cat, categoryFilter == cat, onClick = { categoryFilter = cat })
                }
            }
        }

        if (filteredProjects.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.Layers,
                    title = "No matching projects yet",
                    subtitle = "Create a real project workspace to recruit collaborators, share resources, and launch a team chat.",
                )
            }
        } else {
            items(filteredProjects, key = { it.id }) { proj ->
                val isOwner = proj.ownerId == uiState.currentUid
                val isSaved = proj.id in savedIds
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        proj.mediaUrls.firstOrNull()?.takeIf { it.isNotBlank() }?.let { url ->
                            AsyncImage(
                                model = url,
                                contentDescription = proj.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(152.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(proj.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${proj.category} · ${proj.stage} · ${proj.duration}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.textSecondary,
                                )
                            }
                            IconButton(
                                onClick = { onToggleSave(proj.id, "project", proj.title, proj.category) },
                                modifier = Modifier.size(48.dp).testTag("project_save_${proj.id}"),
                            ) {
                                Icon(
                                    imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                                    contentDescription = "Save project",
                                    tint = if (isSaved) MaterialTheme.colorScheme.primary else ext.textSecondary,
                                )
                            }
                        }
                        if (proj.description.isNotBlank()) {
                            Text(proj.description, style = MaterialTheme.typography.bodySmall)
                        }
                        if (proj.skills.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(proj.skills.take(5)) { sk ->
                                    Surface(shape = RoundedCornerShape(8.dp), color = ext.primarySoft) {
                                        Text(
                                            sk,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                        if (proj.openRoles.isNotEmpty()) {
                            Text(
                                "Open roles: ${proj.openRoles.joinToString(", ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.tealAccent,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { activeProject = proj },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) {
                                Text(if (isOwner) "Manage Workspace" else "Workspace & Apply")
                            }
                            OutlinedButton(
                                onClick = { onShareToChat(proj.title, proj.category, "project", proj.id) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(48.dp),
                            ) {
                                Text("Share")
                            }
                        }
                    }
                }
            }
        }
    }

    // Create Project Dialog with zero-permission Android Photo Picker
    if (showCreateDialog) {
        var title by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("AI & ML") }
        var description by remember { mutableStateOf("") }
        var objectives by remember { mutableStateOf("") }
        var skillsText by remember { mutableStateOf("") }
        var rolesText by remember { mutableStateOf("Android Developer, ML Researcher") }
        var duration by remember { mutableStateOf("1 semester") }
        var repoUrl by remember { mutableStateOf("") }
        var joinPolicy by remember { mutableStateOf("approval_required") }
        var mediaUri by remember { mutableStateOf<Uri?>(null) }

        val photoPicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia(),
        ) { uri -> mediaUri = uri }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Project Workspace") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Project Title *") }, singleLine = true)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(categories.drop(1)) { c ->
                            CollTalkFilterChip(c, category == c, onClick = { category = c })
                        }
                    }
                    OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Summary *") }, minLines = 2)
                    OutlinedTextField(value = objectives, onValueChange = { objectives = it }, label = { Text("Objectives & Deliverables") }, minLines = 2)
                    OutlinedTextField(value = skillsText, onValueChange = { skillsText = it }, label = { Text("Required Skills (comma-separated)") }, singleLine = true)
                    OutlinedTextField(value = rolesText, onValueChange = { rolesText = it }, label = { Text("Open Roles (comma-separated)") }, singleLine = true)
                    OutlinedTextField(value = duration, onValueChange = { duration = it }, label = { Text("Expected Duration") }, singleLine = true)
                    OutlinedTextField(value = repoUrl, onValueChange = { repoUrl = it }, label = { Text("Repository URL (https://..., optional)") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CollTalkFilterChip("Approval Required", joinPolicy == "approval_required", onClick = { joinPolicy = "approval_required" })
                        CollTalkFilterChip("Open", joinPolicy == "open", onClick = { joinPolicy = "open" })
                    }
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (mediaUri != null) "Cover Photo Selected" else "Attach Showcase Photo")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateProject(
                            title,
                            category,
                            description,
                            objectives,
                            skillsText.split(",").map { it.trim() }.filter { it.isNotBlank() },
                            rolesText.split(",").map { it.trim() }.filter { it.isNotBlank() },
                            duration,
                            repoUrl,
                            joinPolicy,
                            mediaUri,
                        )
                        showCreateDialog = false
                    },
                    enabled = title.trim().length >= 2 && description.trim().isNotBlank(),
                ) { Text("Publish Project") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") } },
        )
    }

    // Full Project Workspace Sheet
    activeProject?.let { project ->
        val workspace: ProjectWorkspaceSnapshot = uiState.projectWorkspaces[project.id] ?: ProjectWorkspaceSnapshot(projectId = project.id)
        val isOwner = project.ownerId == uiState.currentUid
        val isMember = isOwner || workspace.members.any { it.uid == uiState.currentUid }
        var tabIndex by remember(project.id) { mutableIntStateOf(0) }

        var selectedRole by remember(project.id) { mutableStateOf(project.openRoles.firstOrNull() ?: "Collaborator") }
        var pitch by remember(project.id) { mutableStateOf("") }
        var portfolioUrl by remember(project.id) { mutableStateOf("") }

        var milestoneTitle by remember(project.id) { mutableStateOf("") }
        var milestoneDue by remember(project.id) { mutableStateOf("") }

        var resourceTitle by remember(project.id) { mutableStateOf("") }
        var resourceUrl by remember(project.id) { mutableStateOf("") }
        var resourceFileUri by remember(project.id) { mutableStateOf<Uri?>(null) }

        var updateHeadline by remember(project.id) { mutableStateOf("") }
        var updateBody by remember(project.id) { mutableStateOf("") }

        val resourceFilePicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
        ) { uri -> resourceFileUri = uri }

        ModalBottomSheet(onDismissRequest = { activeProject = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(project.title, style = MaterialTheme.typography.titleLarge)
                Text(
                    "Lead: ${project.ownerName.ifBlank { "Project Lead" }} · ${project.category} · ${workspace.members.size.coerceAtLeast(1)} member(s)",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textSecondary,
                )

                if (isMember && project.linkedConversationId.isNotBlank()) {
                    Button(
                        onClick = {
                            val chatId = project.linkedConversationId
                            activeProject = null
                            onOpenChatById(chatId)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_project_team_chat"),
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open Project Team Chat")
                    }
                }

                PrimaryScrollableTabRow(selectedTabIndex = tabIndex, edgePadding = 0.dp) {
                    listOf("Overview", "Team (${workspace.members.size})", "Milestones", "Resources & Updates").forEachIndexed { idx, label ->
                        Tab(selected = tabIndex == idx, onClick = { tabIndex = idx }, text = { Text(label) })
                    }
                }

                when (tabIndex) {
                    0 -> {
                        if (project.objectives.isNotBlank()) {
                            Text("Objectives", style = MaterialTheme.typography.titleSmall)
                            Text(project.objectives, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (project.description.isNotBlank()) {
                            Text("Description", style = MaterialTheme.typography.titleSmall)
                            Text(project.description, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (project.repoUrl.isNotBlank() && CareerDomainEngine.isValidHttpsUrl(project.repoUrl)) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(project.repoUrl)))
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open Repository")
                            }
                        }

                        if (!isMember) {
                            HorizontalDivider()
                            Text("Apply to Join Project", style = MaterialTheme.typography.titleSmall)
                            if (project.openRoles.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(project.openRoles) { role ->
                                        CollTalkFilterChip(role, selectedRole == role, onClick = { selectedRole = role })
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = pitch,
                                onValueChange = { pitch = it },
                                label = { Text("Why would you like to contribute? *") },
                                minLines = 2,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = portfolioUrl,
                                onValueChange = { portfolioUrl = it },
                                label = { Text("Portfolio / GitHub URL (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                onClick = {
                                    onApplyToProject(project.id, selectedRole, pitch, portfolioUrl)
                                    pitch = ""
                                    portfolioUrl = ""
                                },
                                enabled = pitch.trim().isNotBlank(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("submit_project_application"),
                            ) { Text("Submit Join Application") }
                        }
                    }

                    1 -> {
                        Text("Project Team", style = MaterialTheme.typography.titleSmall)
                        workspace.members.forEach { m ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column {
                                        Text(m.displayName.ifBlank { m.uid }, style = MaterialTheme.typography.titleSmall)
                                        Text(m.assignedRoleTitle.ifBlank { m.role }, style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                    }
                                    Text(m.role.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }

                        if (isOwner) {
                            HorizontalDivider()
                            Text("Applications (${workspace.applications.size})", style = MaterialTheme.typography.titleSmall)
                            if (workspace.applications.isEmpty()) {
                                Text("No join applications yet.", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                            } else {
                                workspace.applications.forEach { app ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(0.8.dp, ext.divider),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("${app.applicantName} · ${app.role}", style = MaterialTheme.typography.titleSmall)
                                                Text(app.status.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                            }
                                            Text(app.pitch, style = MaterialTheme.typography.bodySmall)
                                            if (app.status == "pending") {
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Button(
                                                        onClick = { onReviewProjectApplication(project, app, true, "Welcome to the team!") },
                                                        shape = RoundedCornerShape(8.dp),
                                                        modifier = Modifier.weight(1f),
                                                    ) { Text("Accept & Add to Chat") }
                                                    OutlinedButton(
                                                        onClick = { onReviewProjectApplication(project, app, false, "Role filled") },
                                                        shape = RoundedCornerShape(8.dp),
                                                        modifier = Modifier.weight(1f),
                                                    ) { Text("Reject") }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        if (workspace.milestones.isEmpty()) {
                            Text("No milestones tracked yet.", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        } else {
                            workspace.milestones.forEach { ms ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(0.8.dp, ext.divider),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(ms.title, style = MaterialTheme.typography.titleSmall)
                                            if (ms.dueDateLabel.isNotBlank()) {
                                                Text("Target: ${ms.dueDateLabel}", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                            }
                                        }
                                        if (isMember) {
                                            OutlinedButton(
                                                onClick = { onToggleProjectMilestone(project.id, ms) },
                                                shape = RoundedCornerShape(8.dp),
                                            ) { Text(ms.status.replace("_", " ").replaceFirstChar { it.uppercase() }) }
                                        } else {
                                            Text(ms.status.replace("_", " "), style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                        if (isMember) {
                            HorizontalDivider()
                            OutlinedTextField(value = milestoneTitle, onValueChange = { milestoneTitle = it }, label = { Text("New Milestone Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = milestoneDue, onValueChange = { milestoneDue = it }, label = { Text("Target Date (e.g. Week 4)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Button(
                                onClick = {
                                    onAddProjectMilestone(project.id, milestoneTitle, "", milestoneDue)
                                    milestoneTitle = ""
                                    milestoneDue = ""
                                },
                                enabled = milestoneTitle.trim().isNotBlank(),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) { Text("Add Milestone") }
                        }
                    }

                    3 -> {
                        Text("Shared Resources (${workspace.resources.size})", style = MaterialTheme.typography.titleSmall)
                        if (!isMember) {
                            Text("Join this project to access private team resources.", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        } else {
                            workspace.resources.forEach { res ->
                                Surface(shape = RoundedCornerShape(10.dp), border = BorderStroke(0.8.dp, ext.divider), modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(res.title, style = MaterialTheme.typography.titleSmall)
                                        Text("Shared by ${res.uploaderName}", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                        if (res.fileName.isNotBlank()) {
                                            Text("Attachment: ${res.fileName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                        if (res.resourceUrl.isNotBlank() && CareerDomainEngine.isValidHttpsUrl(res.resourceUrl)) {
                                            TextButton(
                                                onClick = {
                                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(res.resourceUrl))) }
                                                },
                                            ) { Text("Open Link") }
                                        }
                                    }
                                }
                            }
                            OutlinedTextField(value = resourceTitle, onValueChange = { resourceTitle = it }, label = { Text("Resource Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = resourceUrl, onValueChange = { resourceUrl = it }, label = { Text("HTTPS Link (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { resourceFilePicker.launch(arrayOf("application/pdf", "image/*", "text/plain")) },
                                    shape = RoundedCornerShape(10.dp),
                                ) { Text(if (resourceFileUri != null) "File Attached" else "Attach File") }
                                Button(
                                    onClick = {
                                        onAddProjectResource(project.id, resourceTitle, "", resourceUrl, resourceFileUri)
                                        resourceTitle = ""
                                        resourceUrl = ""
                                        resourceFileUri = null
                                    },
                                    enabled = resourceTitle.trim().isNotBlank(),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) { Text("Share Resource") }
                            }
                        }

                        HorizontalDivider()
                        Text("Project Updates (${workspace.updates.size})", style = MaterialTheme.typography.titleSmall)
                        workspace.updates.forEach { upd ->
                            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(upd.headline, style = MaterialTheme.typography.titleSmall)
                                    Text(upd.body, style = MaterialTheme.typography.bodySmall)
                                    Text("Posted by ${upd.authorName}", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                }
                            }
                        }
                        if (isMember) {
                            OutlinedTextField(value = updateHeadline, onValueChange = { updateHeadline = it }, label = { Text("Update Headline") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = updateBody, onValueChange = { updateBody = it }, label = { Text("Progress Details") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                            Button(
                                onClick = {
                                    onPublishProjectUpdate(project.id, updateHeadline, updateBody)
                                    updateHeadline = ""
                                    updateBody = ""
                                },
                                enabled = updateHeadline.trim().isNotBlank() && updateBody.trim().isNotBlank(),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) { Text("Post Progress Update") }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
fun CareerSponsorMarketplaceView(
    uiState: CollTalkUiState,
    onSubmitClubProposal: (
        sponsor: SponsorProfileDoc,
        clubId: String,
        clubName: String,
        eventTitle: String,
        summary: String,
        sponsorshipTier: String,
        expectedAudience: String,
        budgetRange: String,
    ) -> Unit,
    onUpdateProposalStatus: (proposalId: String, nextStatus: String, reviewNote: String) -> Unit,
    onStartChatWithUser: (String) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    var search by remember { mutableStateOf("") }
    var selectedSponsor by remember { mutableStateOf<SponsorProfileDoc?>(null) }

    val authorizedClubs = remember(uiState.campusClubs, uiState.currentUid) {
        uiState.campusClubs.filter { club ->
            club.approvalStatus == "approved" && (
                club.studentLeadUid == uiState.currentUid ||
                    club.facultyCoordinatorUid == uiState.currentUid ||
                    uiState.currentUid in club.leaderUids
                )
        }
    }
    val canSubmitProposal = remember(uiState.profile, uiState.currentUid, uiState.campusClubs) {
        CareerDomainEngine.canSubmitClubSponsorship(uiState.profile, uiState.currentUid, uiState.campusClubs)
    }

    val filteredSponsors = remember(uiState.sponsorProfiles, search) {
        val q = search.trim().lowercase()
        uiState.sponsorProfiles.filter { sp ->
            q.isBlank() ||
                sp.name.lowercase().contains(q) ||
                sp.industry.lowercase().contains(q) ||
                sp.sponsorshipInterests.any { it.lowercase().contains(q) } ||
                sp.eligibleEvents.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Surface(shape = RoundedCornerShape(12.dp), color = ext.officialSoft, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Verified Sponsor Marketplace", style = MaterialTheme.typography.titleSmall, color = ext.officialAccent)
                    Text(
                        CareerDomainEngine.SPONSOR_PAYMENT_POLICY_NOTICE,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        if (uiState.sponsorshipProposalDocs.isNotEmpty()) {
            item { Text("Your Club & Sponsor Proposals (${uiState.sponsorshipProposalDocs.size})", style = MaterialTheme.typography.titleSmall) }
            items(uiState.sponsorshipProposalDocs, key = { "prop_${it.id}" }) { prop ->
                val isSponsorReviewer = prop.sponsorUid == uiState.currentUid
                val isApprovedForChat = prop.status in setOf("approved", "partnered")
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(prop.eventTitle, style = MaterialTheme.typography.titleSmall)
                            Text(
                                prop.status.replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text("${prop.clubName.ifBlank { prop.submitterName }} → ${prop.sponsorName}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        if (prop.summary.isNotBlank()) Text(prop.summary, style = MaterialTheme.typography.bodySmall)
                        if (isSponsorReviewer && prop.status in setOf("submitted", "reviewing", "approved")) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (prop.status == "submitted") {
                                    OutlinedButton(onClick = { onUpdateProposalStatus(prop.id, "reviewing", "Under sponsor review") }, shape = RoundedCornerShape(8.dp)) { Text("Review") }
                                }
                                if (prop.status in setOf("submitted", "reviewing")) {
                                    Button(onClick = { onUpdateProposalStatus(prop.id, "approved", "Proposal approved for discussion") }, shape = RoundedCornerShape(8.dp)) { Text("Approve") }
                                    OutlinedButton(onClick = { onUpdateProposalStatus(prop.id, "declined", "Not aligned this cycle") }, shape = RoundedCornerShape(8.dp)) { Text("Decline") }
                                }
                                if (prop.status == "approved") {
                                    Button(onClick = { onUpdateProposalStatus(prop.id, "partnered", "Partnership confirmed") }, shape = RoundedCornerShape(8.dp)) { Text("Mark Partnered") }
                                }
                            }
                        }
                        if (isApprovedForChat) {
                            val peerUid = if (isSponsorReviewer) prop.submitterId else prop.sponsorUid
                            if (peerUid.isNotBlank()) {
                                OutlinedButton(
                                    onClick = { onStartChatWithUser(peerUid) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("sponsor_chat_${prop.id}"),
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Message in CollTalk")
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search verified sponsors by industry or event focus...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (filteredSponsors.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.Handshake,
                    title = "No verified sponsors listed yet",
                    subtitle = "Verified organizations open to campus event sponsorships will appear here once approved.",
                )
            }
        } else {
            items(filteredSponsors, key = { it.id }) { sponsor ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(sponsor.name, style = MaterialTheme.typography.titleMedium)
                            Icon(Icons.Rounded.Verified, contentDescription = "Verified sponsor", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        }
                        Text("${sponsor.industry} · ${sponsor.geographicScope}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        if (sponsor.partnershipNote.isNotBlank()) {
                            Text(sponsor.partnershipNote, style = MaterialTheme.typography.bodySmall)
                        }
                        if (sponsor.sponsorshipInterests.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(sponsor.sponsorshipInterests.take(5)) { interest ->
                                    Surface(shape = RoundedCornerShape(8.dp), color = ext.primarySoft) {
                                        Text(interest, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                    }
                                }
                            }
                        }
                        if (sponsor.eligibleEvents.isNotBlank()) {
                            Text("Eligible events: ${sponsor.eligibleEvents}", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                        }
                        Button(
                            onClick = { selectedSponsor = sponsor },
                            enabled = canSubmitProposal,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(48.dp),
                        ) {
                            Text(if (canSubmitProposal) "Submit Club Proposal" else "Authorized Club Leads Only")
                        }
                    }
                }
            }
        }
    }

    selectedSponsor?.let { sponsor ->
        var selectedClubId by remember(sponsor.id) { mutableStateOf(authorizedClubs.firstOrNull()?.id.orEmpty()) }
        var clubName by remember(sponsor.id) { mutableStateOf(authorizedClubs.firstOrNull()?.name ?: uiState.profile.institution) }
        var eventTitle by remember(sponsor.id) { mutableStateOf("") }
        var tier by remember(sponsor.id) { mutableStateOf("Title / Gold Partner") }
        var audience by remember(sponsor.id) { mutableStateOf("300+ students") }
        var budgetRange by remember(sponsor.id) { mutableStateOf("In-kind / Stipend Prizes") }
        var summary by remember(sponsor.id) { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { selectedSponsor = null },
            title = { Text("Club Proposal → ${sponsor.name}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (authorizedClubs.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(authorizedClubs) { club ->
                                CollTalkFilterChip(
                                    label = club.name,
                                    selected = selectedClubId == club.id,
                                    onClick = {
                                        selectedClubId = club.id
                                        clubName = club.name
                                    },
                                )
                            }
                        }
                    }
                    OutlinedTextField(value = eventTitle, onValueChange = { eventTitle = it }, label = { Text("Event Title *") }, singleLine = true)
                    OutlinedTextField(value = tier, onValueChange = { tier = it }, label = { Text("Sponsorship Tier") }, singleLine = true)
                    OutlinedTextField(value = audience, onValueChange = { audience = it }, label = { Text("Expected Audience") }, singleLine = true)
                    OutlinedTextField(value = budgetRange, onValueChange = { budgetRange = it }, label = { Text("Estimated Support Scope") }, singleLine = true)
                    OutlinedTextField(value = summary, onValueChange = { summary = it }, label = { Text("Proposal Summary *") }, minLines = 3)
                    Text(
                        "No payments or binding financial agreements are processed inside CollTalk.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.textSecondary,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSubmitClubProposal(sponsor, selectedClubId, clubName, eventTitle, summary, tier, audience, budgetRange)
                        selectedSponsor = null
                    },
                    enabled = eventTitle.trim().length >= 3 && summary.trim().isNotBlank(),
                ) { Text("Submit Proposal") }
            },
            dismissButton = { TextButton(onClick = { selectedSponsor = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun CareerHubSearchView(
    uiState: CollTalkUiState,
    onOpenModuleWithOpp: (OpportunityDoc) -> Unit,
    onOpenModuleWithProject: (ProjectDoc) -> Unit,
    onOpenModule: (CareerSubModule) -> Unit,
    onOpenPeerProfile: (String) -> Unit,
    onToggleSave: (targetId: String, targetType: String, title: String, subtitle: String) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    var query by remember { mutableStateOf("") }
    var scope by remember { mutableStateOf("All") }
    val scopes = listOf("All", "Opportunities", "Projects", "Alumni", "Mentors", "Placements", "Sponsors")
    val savedIds = remember(uiState.savedTargetIds, uiState.savedCareerContent) {
        uiState.savedTargetIds + uiState.savedCareerContent.map { it.targetId }.toSet()
    }
    val q = query.trim().lowercase()

    val oppMatches = remember(uiState.opportunityDocs, q, scope) {
        if (scope !in listOf("All", "Opportunities")) emptyList()
        else uiState.opportunityDocs.filter {
            q.isBlank() || it.title.lowercase().contains(q) || it.organization.lowercase().contains(q) ||
                it.skills.any { s -> s.lowercase().contains(q) } || it.type.lowercase().contains(q)
        }
    }
    val projMatches = remember(uiState.projectDocs, q, scope) {
        if (scope !in listOf("All", "Projects")) emptyList()
        else uiState.projectDocs.filter {
            q.isBlank() || it.title.lowercase().contains(q) || it.category.lowercase().contains(q) ||
                it.skills.any { s -> s.lowercase().contains(q) }
        }
    }
    val alumniMatches = remember(uiState.verifiedAlumniProfiles, q, scope) {
        if (scope !in listOf("All", "Alumni")) emptyList()
        else uiState.verifiedAlumniProfiles.filter {
            q.isBlank() || it.displayName.lowercase().contains(q) || it.institution.lowercase().contains(q) ||
                it.programme.lowercase().contains(q) || it.skills.any { s -> s.lowercase().contains(q) }
        }
    }
    val mentorMatches = remember(uiState.availableMentorProfiles, q, scope) {
        if (scope !in listOf("All", "Mentors")) emptyList()
        else uiState.availableMentorProfiles.filter {
            q.isBlank() || it.displayName.lowercase().contains(q) ||
                it.guidanceTopics.any { t -> t.lowercase().contains(q) } || it.skills.any { s -> s.lowercase().contains(q) }
        }
    }
    val driveMatches = remember(uiState.placementDriveDocs, q, scope) {
        if (scope !in listOf("All", "Placements")) emptyList()
        else uiState.placementDriveDocs.filter {
            q.isBlank() || it.companyName.lowercase().contains(q) || it.role.lowercase().contains(q) || it.title.lowercase().contains(q)
        }
    }
    val sponsorMatches = remember(uiState.sponsorProfiles, q, scope) {
        if (scope !in listOf("All", "Sponsors")) emptyList()
        else uiState.sponsorProfiles.filter {
            q.isBlank() || it.name.lowercase().contains(q) || it.industry.lowercase().contains(q) ||
                it.sponsorshipInterests.any { s -> s.lowercase().contains(q) }
        }
    }

    val totalCount = oppMatches.size + projMatches.size + alumniMatches.size + mentorMatches.size + driveMatches.size + sponsorMatches.size

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search opportunities, projects, alumni, mentors, drives, sponsors...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("career_global_search_input"),
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(scopes) { sc ->
                    CollTalkFilterChip(sc, scope == sc, onClick = { scope = sc })
                }
            }
        }
        if (totalCount == 0) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.SearchOff,
                    title = "No Career Hub records match",
                    subtitle = "Try another keyword or clear your category filter.",
                )
            }
        }
        if (oppMatches.isNotEmpty()) {
            item { Text("Opportunities (${oppMatches.size})", style = MaterialTheme.typography.titleSmall) }
            items(oppMatches.take(8), key = { "s_opp_${it.id}" }) { opp ->
                Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(0.8.dp, ext.divider), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(opp.title, style = MaterialTheme.typography.titleSmall)
                            Text("${opp.organization} · ${CareerOpportunityType.fromWire(opp.type).label}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        }
                        IconButton(onClick = { onToggleSave(opp.id, "opportunity", opp.title, opp.organization) }) {
                            Icon(if (opp.id in savedIds) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder, contentDescription = "Save")
                        }
                        TextButton(onClick = { onOpenModuleWithOpp(opp) }) { Text("Open") }
                    }
                }
            }
        }
        if (projMatches.isNotEmpty()) {
            item { Text("Projects (${projMatches.size})", style = MaterialTheme.typography.titleSmall) }
            items(projMatches.take(8), key = { "s_proj_${it.id}" }) { proj ->
                Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(0.8.dp, ext.divider), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(proj.title, style = MaterialTheme.typography.titleSmall)
                            Text("${proj.category} · ${proj.stage}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        }
                        IconButton(onClick = { onToggleSave(proj.id, "project", proj.title, proj.category) }) {
                            Icon(if (proj.id in savedIds) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder, contentDescription = "Save")
                        }
                        TextButton(onClick = { onOpenModuleWithProject(proj) }) { Text("Open") }
                    }
                }
            }
        }
        if (alumniMatches.isNotEmpty()) {
            item { Text("Verified Alumni (${alumniMatches.size})", style = MaterialTheme.typography.titleSmall) }
            items(alumniMatches.take(6), key = { "s_alum_${it.uid}" }) { alum ->
                Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(0.8.dp, ext.divider), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(alum.displayName.ifBlank { "@${alum.username}" }, style = MaterialTheme.typography.titleSmall)
                            Text("${alum.institution} · ${alum.programme.ifBlank { alum.graduationYear }}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        }
                        TextButton(onClick = { onOpenPeerProfile(alum.uid) }) { Text("Profile") }
                    }
                }
            }
        }
        if (mentorMatches.isNotEmpty()) {
            item { Text("Mentors (${mentorMatches.size})", style = MaterialTheme.typography.titleSmall) }
            items(mentorMatches.take(6), key = { "s_ment_${it.uid}" }) { mentor ->
                Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(0.8.dp, ext.divider), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(mentor.displayName.ifBlank { "@${mentor.username}" }, style = MaterialTheme.typography.titleSmall)
                            Text(mentor.guidanceTopics.joinToString(", ").ifBlank { mentor.role }, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        }
                        TextButton(onClick = { onOpenModule(CareerSubModule.MENTORSHIP) }) { Text("View") }
                    }
                }
            }
        }
        if (driveMatches.isNotEmpty()) {
            item { Text("Placement Drives (${driveMatches.size})", style = MaterialTheme.typography.titleSmall) }
            items(driveMatches.take(6), key = { "s_drv_${it.id}" }) { drive ->
                Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(0.8.dp, ext.divider), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${drive.companyName} · ${drive.role}", style = MaterialTheme.typography.titleSmall)
                            Text("${drive.scheduleDate} · ${drive.packageRange}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        }
                        TextButton(onClick = { onOpenModule(CareerSubModule.PLACEMENTS) }) { Text("Open") }
                    }
                }
            }
        }
        if (sponsorMatches.isNotEmpty()) {
            item { Text("Verified Sponsors (${sponsorMatches.size})", style = MaterialTheme.typography.titleSmall) }
            items(sponsorMatches.take(6), key = { "s_sp_${it.id}" }) { sp ->
                Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(0.8.dp, ext.divider), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sp.name, style = MaterialTheme.typography.titleSmall)
                            Text("${sp.industry} · ${sp.geographicScope}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        }
                        TextButton(onClick = { onOpenModule(CareerSubModule.SPONSOR_MARKETPLACE) }) { Text("Open") }
                    }
                }
            }
        }
    }
}
