package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.*
import com.example.ui.components.*
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampusModuleScreen(
    module: CampusSubModule,
    uiState: CollTalkUiState,
    initialNotice: OfficialNoticeItem? = null,
    initialEvent: CampusEventItem? = null,
    onBack: () -> Unit,
    onToggleSave: (targetId: String, title: String, subtitle: String, category: String) -> Unit,
    onToggleCommunity: (CampusCommunityItem) -> Unit,
    onOpenChatById: (String) -> Unit,
    onRegisterEvent: (CampusEventItem, String) -> Unit,
    onPostAnonymousQuestion: (category: String, title: String, body: String) -> Unit,
    onReportContent: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    val ext = LocalCollTalkColors.current

    var selectedNotice by remember(initialNotice) { mutableStateOf(initialNotice) }
    var selectedEvent by remember(initialEvent) { mutableStateOf(initialEvent) }
    var showAskAnonSheet by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.background)) {
                TopAppBar(
                    title = { Text(module.title, style = MaterialTheme.typography.titleLarge) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (module == CampusSubModule.ANONYMOUS_HELP) {
                            TextButton(onClick = { showAskAnonSheet = true }) {
                                Text("Ask Anonymously")
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                )
                ThinHairlineDivider()
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (module) {
                CampusSubModule.OFFICIAL_NEWS -> {
                    item {
                        BackendStatusPill(
                            label = "Official Institutional Layer · Cloud Connected",
                            connected = true
                        )
                    }
                    if (uiState.officialNotices.isEmpty()) {
                        item {
                            CollTalkEmptyState(
                                icon = Icons.Outlined.Campaign,
                                title = "No official news yet",
                                subtitle = "Verified institutional circulars and campus notices will appear here once published by an approved institution account."
                            )
                        }
                    } else {
                        items(uiState.officialNotices) { notice ->
                            OfficialNoticeRowCard(
                                notice = notice,
                                isSaved = notice.id in uiState.savedTargetIds,
                                onClick = { selectedNotice = notice },
                                onToggleSave = {
                                    onToggleSave(notice.id, notice.headline, notice.publisher, "Official News")
                                }
                            )
                        }
                    }
                }

                CampusSubModule.COMMUNITIES -> {
                    if (uiState.communities.isEmpty()) {
                        item {
                            CollTalkEmptyState(
                                icon = Icons.Outlined.Groups,
                                title = "No communities yet",
                                subtitle = "Verified campus, department, and research communities will appear here once created."
                            )
                        }
                    } else {
                        items(uiState.communities) { comm ->
                        val joined = comm.id in uiState.joinedCommunityIds
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.8.dp, ext.divider),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(comm.name, style = MaterialTheme.typography.titleSmall)
                                        if (comm.verified) VerifiedCheckBadge(VerificationTier.INSTITUTION, 14.dp)
                                    }
                                    Text("${comm.membersCount} members", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                }
                                Text("${comm.type} · ${comm.channelsCount} channels", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(comm.description, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { onToggleCommunity(comm) },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = if (joined) ButtonDefaults.outlinedButtonColors() else ButtonDefaults.buttonColors()
                                    ) {
                                        Text(if (joined) "Joined" else "Join Community")
                                    }
                                    OutlinedButton(
                                        onClick = { onOpenChatById(comm.linkedChatId) },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Open Lounge")
                                    }
                                }
                            }
                        }
                        }
                    }
                }

                CampusSubModule.EVENT_HUB -> {
                    item {
                        val regCount = uiState.registeredEventIds.size
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ext.primarySoft,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("My Event Registrations", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "$regCount synced to Cloud",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    if (uiState.campusEvents.isEmpty()) {
                        item {
                            CollTalkEmptyState(
                                icon = Icons.Outlined.Event,
                                title = "No campus events yet",
                                subtitle = "Upcoming academic workshops, hackathons, and campus event registrations will appear here."
                            )
                        }
                    } else {
                        items(uiState.campusEvents) { event ->
                        val registered = event.id in uiState.registeredEventIds
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.8.dp, ext.divider),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedEvent = event }
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                AcademicMediaVisual(
                                    visual = event.visual,
                                    contentDescription = event.title,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(140.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(event.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(event.campusScope, style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                }
                                Text(event.title, style = MaterialTheme.typography.titleMedium)
                                Text("${event.dateLabel} · ${event.venue}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${event.spotsLeft} spots left", style = MaterialTheme.typography.labelSmall, color = ext.tealAccent)
                                    Button(
                                        onClick = { selectedEvent = event },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(if (registered) "Registered ✓" else "View & Register")
                                    }
                                }
                            }
                        }
                        }
                    }
                }

                CampusSubModule.CLUBS -> {
                    if (uiState.clubs.isEmpty()) {
                        item {
                            CollTalkEmptyState(
                                icon = Icons.Outlined.EmojiEvents,
                                title = "No verified clubs yet",
                                subtitle = "Official student clubs and societies verified by your institution will appear here."
                            )
                        }
                    } else {
                        items(uiState.clubs) { club ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.8.dp, ext.divider),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(club.name, style = MaterialTheme.typography.titleSmall)
                                        VerifiedCheckBadge(VerificationTier.OFFICIAL_CLUB, 14.dp)
                                    }
                                    if (club.recruiting) {
                                        Surface(shape = RoundedCornerShape(6.dp), color = ext.tealSoft) {
                                            Text(
                                                "Recruiting",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ext.tealAccent,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(club.description, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                                Text("Faculty: ${club.facultyCoordinator} · Lead: ${club.studentLead}", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                Text("Next: ${club.upcomingActivity}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        }
                    }
                }

                CampusSubModule.RESOURCES -> {
                    if (uiState.academicResources.isEmpty()) {
                        item {
                            CollTalkEmptyState(
                                icon = Icons.Outlined.MenuBook,
                                title = "No academic resources yet",
                                subtitle = "Verified syllabus documents, study guides, and course notes will appear here."
                            )
                        }
                    } else {
                        items(uiState.academicResources) { res ->
                        val saved = res.id in uiState.savedTargetIds
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.8.dp, ext.divider),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(ext.primarySoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Outlined.Description, null, tint = MaterialTheme.colorScheme.primary)
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(res.title, style = MaterialTheme.typography.titleSmall)
                                    Text("${res.subject} · ${res.semester} · ${res.type}", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                    Text("Uploaded by ${res.uploader} · ${res.fileSize}", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                }
                                IconButton(
                                    onClick = { onToggleSave(res.id, res.title, "${res.subject} · ${res.type}", "Resource") }
                                ) {
                                    Icon(
                                        imageVector = if (saved) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                                        contentDescription = "Bookmark resource",
                                        tint = if (saved) MaterialTheme.colorScheme.primary else ext.textSecondary
                                    )
                                }
                            }
                        }
                        }
                    }
                }

                CampusSubModule.ANONYMOUS_HELP -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ext.primarySoft,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Protected & Moderated Anonymous Help", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                Text(
                                    "Your name is hidden from peers so you can ask sensitive academic or placement questions safely. Platform moderation enforces safety rules against harassment or doxxing.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    if (uiState.anonymousQuestions.isEmpty()) {
                        item {
                            CollTalkEmptyState(
                                icon = Icons.Outlined.PsychologyAlt,
                                title = "No anonymous questions yet",
                                subtitle = "Tap Ask Anonymously above to post a moderated academic or campus question."
                            )
                        }
                    } else {
                        items(uiState.anonymousQuestions) { q ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.8.dp, ext.divider),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(q.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        DataOriginBadge(q.origin)
                                    }
                                    Text(q.timeAgo, style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                }
                                Text(q.title, style = MaterialTheme.typography.titleSmall)
                                Text(q.body, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                                q.answers.forEach { (who, ans) ->
                                    Surface(shape = RoundedCornerShape(10.dp), color = ext.secondaryBackground) {
                                        Column(Modifier.padding(10.dp)) {
                                            Text(who, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = ext.tealAccent)
                                            Text(ans, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${q.helpfulCount} marked helpful", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                    TextButton(onClick = { onReportContent(q.title) }) {
                                        Text("Report", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                        }
                    }
                }

                CampusSubModule.SCHOOL_BRIDGE -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ext.tealSoft,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("School Bridge Safety Safeguards", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Designed for school students exploring universities. Unsolicited private DMs are restricted; Q&A uses moderated spaces and verified student mentors. Official admission facts are strictly separated from personal experiences.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                    if (uiState.schoolBridgeUniversities.isEmpty()) {
                        item {
                            CollTalkEmptyState(
                                icon = Icons.Outlined.AccountBalance,
                                title = "No university guides yet",
                                subtitle = "Verified university admission guidance and student mentor spaces will appear here once published."
                            )
                        }
                    } else {
                        items(uiState.schoolBridgeUniversities) { uni ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.8.dp, ext.divider),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                AcademicMediaVisual(
                                    visual = uni.visual,
                                    contentDescription = uni.name,
                                    modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(10.dp))
                                )
                                Text(uni.name, style = MaterialTheme.typography.titleMedium)
                                Text("${uni.location} · ${uni.verifiedMentorsCount} Verified Student Mentors", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(uni.programmes) { p ->
                                        Surface(shape = RoundedCornerShape(8.dp), color = ext.primarySoft) {
                                            Text(p, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                    }
                                }
                                Surface(shape = RoundedCornerShape(8.dp), color = ext.officialSoft) {
                                    Text(
                                        "Official Note: ${uni.officialAdmissionNote}",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                                Text(uni.studentExperienceQuote, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                            }
                        }
                        }
                    }
                }

                CampusSubModule.FACULTY -> {
                    if (uiState.facultyMembers.isEmpty()) {
                        item {
                            CollTalkEmptyState(
                                icon = Icons.Outlined.School,
                                title = "No verified faculty listed yet",
                                subtitle = "Verified faculty profiles and office hours for your institution will appear here."
                            )
                        }
                    } else {
                        items(uiState.facultyMembers) { fac ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(0.8.dp, ext.divider),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(fac.name, style = MaterialTheme.typography.titleSmall)
                                        VerifiedCheckBadge(VerificationTier.FACULTY, 15.dp)
                                    }
                                    Text("${fac.designation} · ${fac.department}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                                    Text("Office Hours: ${fac.officeHours} · ${fac.publicationsCount} Publications", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(fac.researchAreas) { area ->
                                            Surface(shape = RoundedCornerShape(8.dp), color = ext.primarySoft) {
                                                Text(area, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Official Circular Detail Dialog
    selectedNotice?.let { notice ->
        AlertDialog(
            onDismissRequest = { selectedNotice = null },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        VerifiedCheckBadge(VerificationTier.INSTITUTION, 16.dp)
                        Text(notice.publisher, style = MaterialTheme.typography.labelMedium, color = ext.officialAccent)
                    }
                    Text(notice.headline, style = MaterialTheme.typography.titleMedium)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Audience: ${notice.audience}", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                    notice.deadline?.let {
                        Text("Deadline: $it · Priority: ${notice.priority}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Text(notice.fullBody, style = MaterialTheme.typography.bodySmall)
                    notice.attachmentName?.let { file ->
                        Surface(shape = RoundedCornerShape(8.dp), color = ext.primarySoft) {
                            Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Description, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Text(file, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { selectedNotice = null }) { Text("Close") }
            }
        )
    }

    // Event Registration Sheet
    selectedEvent?.let { event ->
        val isRegistered = event.id in uiState.registeredEventIds
        var teamName by remember(event.id) { mutableStateOf("") }
        ModalBottomSheet(onDismissRequest = { selectedEvent = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(event.title, style = MaterialTheme.typography.titleLarge)
                Text("${event.organizer} · ${event.dateLabel} · ${event.timeLabel}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                Text("Venue: ${event.venue}", style = MaterialTheme.typography.bodySmall)
                Text("Eligibility: ${event.eligibility}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                Text(event.description, style = MaterialTheme.typography.bodyMedium)
                if (!isRegistered) {
                    OutlinedTextField(
                        value = teamName,
                        onValueChange = { teamName = it },
                        label = { Text("Team Name (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            onRegisterEvent(event, teamName)
                            selectedEvent = null
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("Confirm Registration")
                    }
                } else {
                    Surface(shape = RoundedCornerShape(12.dp), color = ext.tealSoft, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "You are registered! Record saved in Cloud Firestore.",
                            style = MaterialTheme.typography.titleSmall,
                            color = ext.tealAccent,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Ask Anonymous Question Sheet
    if (showAskAnonSheet) {
        var qCategory by remember { mutableStateOf("Academic Difficulties") }
        var qTitle by remember { mutableStateOf("") }
        var qBody by remember { mutableStateOf("") }
        ModalBottomSheet(onDismissRequest = { showAskAnonSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Ask Anonymously", style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("Academic Difficulties", "Placement Preparation", "Senior Guidance", "Campus Concerns")) { c ->
                        CollTalkFilterChip(label = c, selected = qCategory == c, onClick = { qCategory = c })
                    }
                }
                OutlinedTextField(
                    value = qTitle,
                    onValueChange = { qTitle = it },
                    label = { Text("Question headline") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = qBody,
                    onValueChange = { qBody = it },
                    label = { Text("Add context (no personal identifiers)") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (qTitle.isNotBlank()) {
                            onPostAnonymousQuestion(qCategory, qTitle, qBody)
                            showAskAnonSheet = false
                        }
                    },
                    enabled = qTitle.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Post Anonymously")
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}
