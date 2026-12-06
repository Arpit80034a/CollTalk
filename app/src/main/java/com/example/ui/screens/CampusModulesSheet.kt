package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AcademicResourceCategory
import com.example.data.model.CampusDomainEngine
import com.example.data.model.OfficialNoticeItem
import com.example.data.model.VerificationTier
import com.example.ui.components.CollTalkEmptyState
import com.example.ui.components.VerifiedCheckBadge
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampusModuleScreen(
    module: CampusSubModule,
    uiState: CollTalkUiState,
    onBack: () -> Unit,
    onOpenNoticeDetail: (OfficialNoticeItem) -> Unit,
    onToggleSaveNotice: (OfficialNoticeItem) -> Unit,
    onOpenAdminConsole: () -> Unit,
    onOpenLinkedConversation: (String) -> Unit,
    onOpenUserProfile: (String) -> Unit,
    onStartDirectMessage: (String) -> Unit,
    onRequestFacultyGuidance: (facultyUid: String, facultyName: String, topic: String) -> Unit,
    onCreateCommunity: (name: String, desc: String, category: String, dept: String, joinPolicy: String) -> Unit,
    onJoinCommunity: (String) -> Unit,
    onRequestJoinCommunity: (String, String) -> Unit,
    onLeaveCommunity: (String) -> Unit,
    onCreateClub: (name: String, desc: String, category: String, facultyCoord: String, recruiting: Boolean, recruitmentNote: String) -> Unit,
    onJoinClub: (String) -> Unit,
    onApplyToClub: (String, String) -> Unit,
    onCreateEvent: (title: String, desc: String, category: String, venue: String, dateLabel: String, timeLabel: String, eligibility: String, visibility: String) -> Unit,
    onRegisterEvent: (String) -> Unit,
    onCancelEventRegistration: (String) -> Unit,
    onUpdateOrCancelEvent: (String, String, String) -> Unit,
    onLoadEventRegistrations: (String) -> Unit,
    onMarkAttendance: (String, String, Boolean) -> Unit,
    onUploadAcademicResource: (title: String, desc: String, subject: String, dept: String, prog: String, sem: String, type: String, vis: String, uri: Uri?) -> Unit,
    onOpenProtectedResource: (storagePath: String, fileName: String, mimeType: String) -> Unit,
    onReportCampusContent: (targetType: String, targetId: String, reason: String) -> Unit,
    onSubmitAnonymousQuestion: (category: String, title: String, question: String) -> Unit,
    onLoadAnonymousAnswers: (questionId: String) -> Unit,
    onSubmitAnonymousAnswer: (questionId: String, body: String) -> Unit,
) {
    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(module.title) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("campus_module_back")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
        ) {
            when (module) {
                CampusSubModule.OFFICIAL_NEWS -> OfficialNewsModuleView(
                    uiState = uiState,
                    onOpenNoticeDetail = onOpenNoticeDetail,
                    onToggleSaveNotice = onToggleSaveNotice,
                    onOpenAdminPublisher = onOpenAdminConsole,
                )
                CampusSubModule.COMMUNITIES -> CommunitiesModuleView(
                    uiState = uiState,
                    onCreateCommunity = onCreateCommunity,
                    onJoinCommunity = onJoinCommunity,
                    onRequestJoinCommunity = onRequestJoinCommunity,
                    onLeaveCommunity = onLeaveCommunity,
                    onOpenLinkedConversation = onOpenLinkedConversation,
                )
                CampusSubModule.CLUBS -> ClubsModuleView(
                    uiState = uiState,
                    onCreateClub = onCreateClub,
                    onJoinClub = onJoinClub,
                    onApplyToClub = onApplyToClub,
                )
                CampusSubModule.EVENT_HUB -> EventHubModuleView(
                    uiState = uiState,
                    onCreateEvent = onCreateEvent,
                    onRegisterEvent = onRegisterEvent,
                    onCancelRegistration = onCancelEventRegistration,
                    onUpdateOrCancelEvent = onUpdateOrCancelEvent,
                    onLoadEventRegistrations = onLoadEventRegistrations,
                    onMarkAttendance = onMarkAttendance,
                )
                CampusSubModule.RESOURCES -> AcademicResourcesModuleView(
                    uiState = uiState,
                    onUploadResource = onUploadAcademicResource,
                    onOpenProtectedResource = onOpenProtectedResource,
                    onReportContent = onReportCampusContent,
                )
                CampusSubModule.ANONYMOUS_HELP -> AnonymousHelpModuleView(
                    uiState = uiState,
                    onSubmitQuestion = onSubmitAnonymousQuestion,
                    onLoadAnswers = onLoadAnonymousAnswers,
                    onSubmitAnswer = onSubmitAnonymousAnswer,
                    onReportQuestion = { qId, reason -> onReportCampusContent("anonymous_question", qId, reason) },
                )
                CampusSubModule.FACULTY -> FacultyDirectoryModuleView(
                    uiState = uiState,
                    onOpenProfile = onOpenUserProfile,
                    onStartDirectMessage = onStartDirectMessage,
                    onRequestGuidance = onRequestFacultyGuidance,
                )
                CampusSubModule.SCHOOL_BRIDGE -> SchoolBridgeLockedPolicyView()
            }
        }
    }
}

@Composable
private fun AcademicResourcesModuleView(
    uiState: CollTalkUiState,
    onUploadResource: (String, String, String, String, String, String, String, String, Uri?) -> Unit,
    onOpenProtectedResource: (String, String, String) -> Unit,
    onReportContent: (String, String, String) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    var selectedCategory by remember { mutableStateOf(AcademicResourceCategory.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var deptFilter by remember { mutableStateOf("") }
    var showUpload by remember { mutableStateOf(false) }

    var title by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("") }
    var dept by remember { mutableStateOf(uiState.profile.department) }
    var prog by remember { mutableStateOf(uiState.profile.programme) }
    var sem by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var uploadType by remember { mutableStateOf(AcademicResourceCategory.NOTES) }
    var visibility by remember { mutableStateOf("institution") }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }

    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pickedUri = uri
    }

    val filtered = remember(uiState.academicResourceDocs, selectedCategory, deptFilter, searchQuery) {
        CampusDomainEngine.filterAcademicResources(
            resources = uiState.academicResourceDocs,
            category = selectedCategory,
            departmentFilter = deptFilter,
            subjectQuery = searchQuery,
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text("Filter by subject, title, department, or programme") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("academic_resources_search"),
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AcademicResourceCategory.entries) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.label) },
                    )
                }
            }
        }
        if (uiState.profile.approvedVerificationStatus == "Verified") {
            item {
                Button(
                    onClick = { showUpload = !showUpload },
                    modifier = Modifier.fillMaxWidth().testTag("toggle_upload_resource"),
                ) {
                    Icon(Icons.Outlined.UploadFile, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (showUpload) "Close Upload Form" else "Upload Academic Resource")
                }
            }
        }
        if (showUpload) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Resource Title *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Subject / Course Code") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = dept, onValueChange = { dept = it }, label = { Text("Department") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = prog, onValueChange = { prog = it }, label = { Text("Programme") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        OutlinedTextField(value = sem, onValueChange = { sem = it }, label = { Text("Semester / Year") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Notes / Summary") }, modifier = Modifier.fillMaxWidth())
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(AcademicResourceCategory.entries.filter { it != AcademicResourceCategory.ALL }) { cat ->
                                FilterChip(selected = uploadType == cat, onClick = { uploadType = cat }, label = { Text(cat.label) })
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = visibility == "institution", onClick = { visibility = "institution" }, label = { Text("Verified Campus Only") })
                            FilterChip(selected = visibility == "public", onClick = { visibility = "public" }, label = { Text("Public") })
                        }
                        OutlinedButton(
                            onClick = {
                                docPicker.launch(
                                    arrayOf(
                                        "application/pdf",
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                        "text/plain",
                                        "image/*",
                                    ),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (pickedUri != null) "File Selected (Secure Authenticated Upload)" else "Choose PDF, Slides, Notes, or Manual")
                        }
                        Button(
                            onClick = {
                                onUploadResource(title, desc, subject, dept, prog, sem, uploadType.key, visibility, pickedUri)
                                title = ""
                                subject = ""
                                desc = ""
                                pickedUri = null
                                showUpload = false
                            },
                            enabled = title.trim().length >= 2,
                            modifier = Modifier.fillMaxWidth().testTag("submit_upload_resource"),
                        ) { Text("Publish Resource") }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.MenuBook,
                    title = "No academic resources yet",
                    subtitle = "Notes, lecture slides, past exam papers, practical manuals, and research files shared by verified members appear here.",
                )
            }
        } else {
            items(filtered, key = { it.id }) { res ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(res.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                            Text(
                                AcademicResourceCategory.fromKey(res.resourceType).label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            listOf(res.subject, res.department, res.programme, res.semester)
                                .filter { it.isNotBlank() }
                                .joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (res.storagePath.isNotBlank()) {
                                Button(
                                    onClick = {
                                        onOpenProtectedResource(
                                            res.storagePath,
                                            res.fileName.ifBlank { "${res.title}.pdf" },
                                            res.mimeType.ifBlank { "application/pdf" },
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open File")
                                }
                            }
                            OutlinedButton(
                                onClick = { onReportContent("academic_resource", res.id, "Reported academic resource for review") },
                            ) { Text("Report") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnonymousHelpModuleView(
    uiState: CollTalkUiState,
    onSubmitQuestion: (category: String, title: String, question: String) -> Unit,
    onLoadAnswers: (questionId: String) -> Unit,
    onSubmitAnswer: (questionId: String, body: String) -> Unit,
    onReportQuestion: (questionId: String, reason: String) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    var category by remember { mutableStateOf("Academics") }
    var title by remember { mutableStateOf("") }
    var question by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }
    var expandedQuestionId by remember { mutableStateOf<String?>(null) }
    var answerDraft by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
            ) {
                Text(
                    text = "Anonymous to peers · Accountable to moderators. Do not include email addresses, phone numbers, or personal attacks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.8.dp, ext.divider),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ask Moderated Academic Question", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("Academics", "Exams", "Research", "Career", "Campus Life")) { cat ->
                            FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat) })
                        }
                    }
                    OutlinedTextField(value = title, onValueChange = { title = it; validationError = null }, label = { Text("Short Title (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = question,
                        onValueChange = { question = it; validationError = null },
                        label = { Text("Your Question *") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("anonymous_question_input"),
                    )
                    if (validationError != null) {
                        Text(validationError!!, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                    Button(
                        onClick = {
                            val check = CampusDomainEngine.validateAnonymousSubmission(title, question)
                            if (!check.isValid) {
                                validationError = check.errorMessage
                            } else {
                                onSubmitQuestion(category, title, question)
                                title = ""
                                question = ""
                                validationError = null
                            }
                        },
                        enabled = question.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().testTag("submit_anonymous_question_button"),
                    ) { Text("Post Anonymously") }
                }
            }
        }

        if (uiState.sharedAnonymousQuestions.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.LiveHelp,
                    title = "No anonymous questions yet",
                    subtitle = "Ask an academic or campus question without exposing your identity to other students.",
                )
            }
        } else {
            items(uiState.sharedAnonymousQuestions, key = { it.id }) { q ->
                val isExpanded = expandedQuestionId == q.id
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "Anonymous Member · ${q.category}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            TextButton(
                                onClick = { onReportQuestion(q.id, "Reported anonymous question for moderation review") },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            ) { Text("Report", style = MaterialTheme.typography.labelSmall) }
                        }
                        if (q.title.isNotBlank()) {
                            Text(q.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        }
                        Text(q.question, style = MaterialTheme.typography.bodyMedium)
                        TextButton(
                            onClick = {
                                if (isExpanded) {
                                    expandedQuestionId = null
                                } else {
                                    expandedQuestionId = q.id
                                    onLoadAnswers(q.id)
                                }
                            },
                        ) {
                            Text(if (isExpanded) "Hide Answers" else "View / Write Answers")
                        }
                        if (isExpanded) {
                            val answers = uiState.anonymousAnswersByQuestion[q.id].orEmpty()
                            answers.forEach { ans ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(ans.responderRoleLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        Text(ans.body, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = answerDraft,
                                    onValueChange = { answerDraft = it },
                                    label = { Text("Write a helpful answer") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                Button(
                                    onClick = {
                                        val check = CampusDomainEngine.validateAnonymousSubmission("", answerDraft)
                                        if (check.isValid) {
                                            onSubmitAnswer(q.id, answerDraft)
                                            answerDraft = ""
                                        } else {
                                            validationError = check.errorMessage
                                        }
                                    },
                                    enabled = answerDraft.trim().length >= 8,
                                ) { Text("Reply") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FacultyDirectoryModuleView(
    uiState: CollTalkUiState,
    onOpenProfile: (String) -> Unit,
    onStartDirectMessage: (String) -> Unit,
    onRequestGuidance: (String, String, String) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    var search by remember { mutableStateOf("") }
    var guidanceTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var guidanceTopic by remember { mutableStateOf("") }

    val filtered = remember(uiState.approvedFacultyProfiles, search) {
        val q = search.trim().lowercase()
        uiState.approvedFacultyProfiles.filter { prof ->
            q.isBlank() ||
                prof.displayName.lowercase().contains(q) ||
                prof.department.lowercase().contains(q) ||
                prof.researchInterests.any { it.lowercase().contains(q) } ||
                prof.bio.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("Search approved faculty by name, department, or research") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("faculty_directory_search"),
            )
        }
        if (filtered.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.Badge,
                    title = "No verified faculty listed yet",
                    subtitle = "Approved Faculty or Researcher accounts verified for your institution appear here.",
                )
            }
        } else {
            items(filtered, key = { it.uid }) { faculty ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(faculty.displayName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            VerifiedCheckBadge(VerificationTier.FACULTY, size = 15.dp)
                        }
                        Text(
                            listOf(faculty.department.ifBlank { faculty.faculty }, faculty.institution)
                                .filter { it.isNotBlank() }
                                .joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary,
                        )
                        if (faculty.bio.isNotBlank()) {
                            Text(faculty.bio, style = MaterialTheme.typography.bodySmall)
                        }
                        if (faculty.researchInterests.isNotEmpty()) {
                            Text(
                                "Research: ${faculty.researchInterests.joinToString(", ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onOpenProfile(faculty.uid) }, modifier = Modifier.weight(1f)) {
                                Text("Profile")
                            }
                            if (faculty.messagingAvailability != "nobody") {
                                OutlinedButton(onClick = { onStartDirectMessage(faculty.uid) }, modifier = Modifier.weight(1f)) {
                                    Text("Message")
                                }
                            }
                            Button(
                                onClick = { guidanceTarget = faculty.uid to faculty.displayName },
                                modifier = Modifier.weight(1f),
                            ) { Text("Guidance") }
                        }
                    }
                }
            }
        }
    }

    guidanceTarget?.let { (uid, name) ->
        AlertDialog(
            onDismissRequest = { guidanceTarget = null },
            title = { Text("Request Academic Guidance from $name") },
            text = {
                OutlinedTextField(
                    value = guidanceTopic,
                    onValueChange = { guidanceTopic = it },
                    label = { Text("Topic / Research Question") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRequestGuidance(uid, name, guidanceTopic)
                        guidanceTopic = ""
                        guidanceTarget = null
                    },
                    enabled = guidanceTopic.trim().length >= 5,
                ) { Text("Send Request") }
            },
            dismissButton = { TextButton(onClick = { guidanceTarget = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SchoolBridgeLockedPolicyView() {
    val policy = remember { CampusDomainEngine.schoolBridgePolicyState() }
    val ext = LocalCollTalkColors.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("school_bridge_locked_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Lock, contentDescription = "Locked", tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = policy.statusLabel,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                    Text(
                        text = policy.policySummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }

        item {
            Text(
                text = "Safeguards Required Before Activation",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
        }

        items(policy.requiredSafeguards) { safeguard ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.8.dp, ext.divider),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = ext.textSecondary, modifier = Modifier.size(18.dp))
                    Text(safeguard, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
