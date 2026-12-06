package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.CampusDomainEngine
import com.example.data.model.EventDoc
import com.example.data.model.EventRegistrationDoc
import com.example.data.model.OfficialNoticeItem
import com.example.ui.components.CollTalkEmptyState
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState

@Composable
fun OfficialNewsModuleView(
    uiState: CollTalkUiState,
    onOpenNoticeDetail: (OfficialNoticeItem) -> Unit,
    onToggleSaveNotice: (OfficialNoticeItem) -> Unit,
    onOpenAdminPublisher: () -> Unit,
) {
    val context = LocalContext.current
    var selectedCategory by remember { mutableStateOf("All") }
    val categories = remember(uiState.officialAnnouncementDocs) {
        listOf("All") + uiState.officialAnnouncementDocs.map { it.category }.filter { it.isNotBlank() }.distinct()
    }
    val filtered = remember(uiState.officialAnnouncementDocs, selectedCategory) {
        CampusDomainEngine.filterOfficialAnnouncements(uiState.officialAnnouncementDocs, categoryFilter = selectedCategory)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (uiState.isOfficialPublisher) {
            item {
                Button(
                    onClick = onOpenAdminPublisher,
                    modifier = Modifier.fillMaxWidth().testTag("official_news_publish_cta"),
                ) {
                    Icon(Icons.Outlined.Campaign, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Publish Official Announcement")
                }
            }
        }
        if (categories.size > 1) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(categories) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat) },
                        )
                    }
                }
            }
        }
        if (filtered.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.Campaign,
                    title = "No official notices published",
                    subtitle = "Verified institutional circulars and official notices appear here — strictly separated from social posts.",
                    testTag = "official_news_empty",
                )
            }
        } else {
            items(filtered, key = { it.id }) { doc ->
                val legacy = doc.toLegacyNoticeItem()
                OfficialAnnouncementCard(
                    announcement = doc,
                    isSaved = doc.id in uiState.savedTargetIds,
                    onClick = { onOpenNoticeDetail(legacy) },
                    onToggleSave = { onToggleSaveNotice(legacy) },
                    onShare = {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, doc.headline)
                            putExtra(Intent.EXTRA_TEXT, "${doc.headline}\n\n${doc.body}\n— ${doc.institutionName}")
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Share Official Notice"))
                    },
                )
            }
        }
    }
}

@Composable
fun CommunitiesModuleView(
    uiState: CollTalkUiState,
    onCreateCommunity: (name: String, description: String, category: String, department: String, joinPolicy: String) -> Unit,
    onJoinCommunity: (communityId: String) -> Unit,
    onRequestJoinCommunity: (communityId: String, note: String) -> Unit,
    onLeaveCommunity: (communityId: String) -> Unit,
    onOpenLinkedConversation: (conversationId: String) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    var showCreate by remember { mutableStateOf(false) }
    var filterPolicy by remember { mutableStateOf("all") }
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var dept by remember { mutableStateOf(uiState.profile.department) }
    var joinPolicy by remember { mutableStateOf("open") }

    val filtered = remember(uiState.campusCommunities, filterPolicy) {
        uiState.campusCommunities.filter { filterPolicy == "all" || it.joinPolicy == filterPolicy }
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
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(listOf("all" to "All", "open" to "Public", "institution_only" to "Campus", "private" to "Private")) { (key, label) ->
                        FilterChip(
                            selected = filterPolicy == key,
                            onClick = { filterPolicy = key },
                            label = { Text(label) },
                        )
                    }
                }
                IconButton(onClick = { showCreate = !showCreate }, modifier = Modifier.testTag("toggle_create_community")) {
                    Icon(if (showCreate) Icons.Outlined.Close else Icons.Outlined.Add, contentDescription = "Create Community")
                }
            }
        }

        if (showCreate) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Create Academic Community", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        Text(
                            "Automatically links a real-time CollTalk discussion group (reusing your main Chats engine).",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.textSecondary,
                        )
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Community Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Purpose / Description") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = dept, onValueChange = { dept = it }, label = { Text("Department / Topic") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("open" to "Open", "institution_only" to "Verified Campus", "private" to "Private").forEach { (k, lbl) ->
                                FilterChip(selected = joinPolicy == k, onClick = { joinPolicy = k }, label = { Text(lbl) })
                            }
                        }
                        Button(
                            onClick = {
                                onCreateCommunity(name, desc, "Academic", dept, joinPolicy)
                                name = ""
                                desc = ""
                                showCreate = false
                            },
                            enabled = name.trim().length >= 2,
                            modifier = Modifier.fillMaxWidth().testTag("submit_create_community"),
                        ) { Text("Create Community & Group Chat") }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.Groups,
                    title = "No communities found",
                    subtitle = "Create an academic community or join verified department groups.",
                )
            }
        } else {
            items(filtered, key = { it.id }) { comm ->
                val isMember = comm.id in uiState.joinedCommunityIds || comm.createdBy == uiState.currentUid
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(comm.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            Text(
                                comm.joinPolicy.replace('_', ' ').replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (comm.description.isNotBlank()) {
                            Text(comm.description, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        }
                        Text(
                            listOf(comm.department, comm.institutionName).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.textSecondary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (isMember) {
                                if (comm.linkedConversationId.isNotBlank()) {
                                    Button(
                                        onClick = { onOpenLinkedConversation(comm.linkedConversationId) },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Outlined.Forum, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Open Discussion")
                                    }
                                }
                                OutlinedButton(onClick = { onLeaveCommunity(comm.id) }) { Text("Leave") }
                            } else if (comm.joinPolicy == "private") {
                                Button(
                                    onClick = { onRequestJoinCommunity(comm.id, "Requesting membership") },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Request to Join") }
                            } else {
                                Button(
                                    onClick = { onJoinCommunity(comm.id) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Join Community") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ClubsModuleView(
    uiState: CollTalkUiState,
    onCreateClub: (name: String, desc: String, category: String, facultyCoord: String, recruiting: Boolean, recruitmentNote: String) -> Unit,
    onJoinClub: (clubId: String) -> Unit,
    onApplyToClub: (clubId: String, statement: String) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    var showCreate by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Technical") }
    var facultyCoord by remember { mutableStateOf("") }
    var recruiting by remember { mutableStateOf(true) }
    var recruitNote by remember { mutableStateOf("") }
    var applyingClubId by remember { mutableStateOf<String?>(null) }
    var applicationStatement by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (uiState.profile.approvedVerificationStatus == "Verified") {
            item {
                OutlinedButton(
                    onClick = { showCreate = !showCreate },
                    modifier = Modifier.fillMaxWidth().testTag("toggle_propose_club"),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (uiState.isOfficialPublisher) "Register Official Club / Society" else "Propose Campus Club (Requires Approval)")
                }
            }
        }

        if (showCreate) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Club Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Mission & Activities") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category (Technical / Cultural / Research)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = facultyCoord, onValueChange = { facultyCoord = it }, label = { Text("Faculty Coordinator Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Currently Recruiting", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = recruiting, onCheckedChange = { recruiting = it })
                        }
                        if (recruiting) {
                            OutlinedTextField(value = recruitNote, onValueChange = { recruitNote = it }, label = { Text("Recruitment Note / Roles Open") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        Button(
                            onClick = {
                                onCreateClub(name, desc, category, facultyCoord, recruiting, recruitNote)
                                name = ""
                                desc = ""
                                recruitNote = ""
                                showCreate = false
                            },
                            enabled = name.trim().length >= 2,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Submit Club") }
                    }
                }
            }
        }

        if (uiState.campusClubs.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.OutlinedFlag,
                    title = "No campus clubs listed yet",
                    subtitle = "Institution-approved student clubs, societies, and recruitment drives appear here.",
                )
            }
        } else {
            items(uiState.campusClubs, key = { it.id }) { club ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(club.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (club.approvalStatus == "approved") ext.primarySoft else MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Text(
                                    if (club.approvalStatus == "approved") "Approved Club" else club.approvalStatus.replaceFirstChar { it.uppercase() },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (club.approvalStatus == "approved") MaterialTheme.colorScheme.primary else ext.textSecondary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        if (club.description.isNotBlank()) {
                            Text(club.description, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        }
                        val leadership = listOf(
                            club.facultyCoordinatorName.takeIf { it.isNotBlank() }?.let { "Faculty: $it" },
                            club.studentLeadName.takeIf { it.isNotBlank() }?.let { "Lead: $it" },
                        ).filterNotNull().joinToString(" · ")
                        if (leadership.isNotBlank()) {
                            Text(leadership, style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                        }
                        if (club.recruiting) {
                            Text(
                                "Recruiting: ${club.recruitmentNote.ifBlank { "Open for new members" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onJoinClub(club.id) },
                                modifier = Modifier.weight(1f),
                            ) { Text("Join Club") }
                            if (club.recruiting) {
                                Button(
                                    onClick = { applyingClubId = club.id },
                                    modifier = Modifier.weight(1f),
                                ) { Text("Apply") }
                            }
                        }
                    }
                }
            }
        }
    }

    if (applyingClubId != null) {
        AlertDialog(
            onDismissRequest = { applyingClubId = null },
            title = { Text("Club Recruitment Application") },
            text = {
                OutlinedTextField(
                    value = applicationStatement,
                    onValueChange = { applicationStatement = it },
                    label = { Text("Why would you like to join?") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onApplyToClub(applyingClubId!!, applicationStatement)
                        applicationStatement = ""
                        applyingClubId = null
                    },
                    enabled = applicationStatement.trim().length >= 5,
                ) { Text("Submit") }
            },
            dismissButton = { TextButton(onClick = { applyingClubId = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun EventHubModuleView(
    uiState: CollTalkUiState,
    onCreateEvent: (title: String, desc: String, category: String, venue: String, dateLabel: String, timeLabel: String, eligibility: String, visibility: String) -> Unit,
    onRegisterEvent: (eventId: String) -> Unit,
    onCancelRegistration: (eventId: String) -> Unit,
    onUpdateOrCancelEvent: (eventId: String, status: String, note: String) -> Unit,
    onLoadEventRegistrations: (eventId: String) -> Unit,
    onMarkAttendance: (eventId: String, registrantUid: String, attended: Boolean) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    var showCreate by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Workshop") }
    var venue by remember { mutableStateOf("") }
    var dateLabel by remember { mutableStateOf("") }
    var timeLabel by remember { mutableStateOf("") }
    var eligibility by remember { mutableStateOf("Verified Campus Members") }
    var visibility by remember { mutableStateOf("public") }
    var managingEvent by remember { mutableStateOf<EventDoc?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Button(
                onClick = { showCreate = !showCreate },
                modifier = Modifier.fillMaxWidth().testTag("toggle_create_event"),
            ) {
                Icon(Icons.Outlined.EventAvailable, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (showCreate) "Close Event Composer" else "Create Campus Event")
            }
        }

        if (showCreate) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Event Title *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = dateLabel, onValueChange = { dateLabel = it }, label = { Text("Date (e.g., 14 Oct)") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = timeLabel, onValueChange = { timeLabel = it }, label = { Text("Time (e.g., 10:00 AM)") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        OutlinedTextField(value = venue, onValueChange = { venue = it }, label = { Text("Venue / Hall") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = eligibility, onValueChange = { eligibility = it }, label = { Text("Eligibility") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = visibility == "public", onClick = { visibility = "public" }, label = { Text("Public") })
                            FilterChip(selected = visibility == "institution", onClick = { visibility = "institution" }, label = { Text("Verified Campus Only") })
                        }
                        Button(
                            onClick = {
                                onCreateEvent(title, desc, category, venue, dateLabel, timeLabel, eligibility, visibility)
                                title = ""
                                desc = ""
                                venue = ""
                                showCreate = false
                            },
                            enabled = title.trim().length >= 3,
                            modifier = Modifier.fillMaxWidth().testTag("submit_create_event"),
                        ) { Text("Publish Event") }
                    }
                }
            }
        }

        if (uiState.campusEventDocs.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.CalendarToday,
                    title = "No campus events published",
                    subtitle = "Create or register for real campus seminars, hackathons, and club events.",
                )
            }
        } else {
            items(uiState.campusEventDocs, key = { it.id }) { event ->
                val isRegistered = event.id in uiState.registeredEventIds
                val isOrganizer = event.organizerUid == uiState.currentUid || uiState.isInstitutionAdmin
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(event.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                            Text(
                                event.status.replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (event.status == "cancelled") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            listOf(event.dateLabel, event.timeLabel, event.venue).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary,
                        )
                        if (event.description.isNotBlank()) {
                            Text(event.description, style = MaterialTheme.typography.bodySmall)
                        }
                        if (event.updateNote.isNotBlank()) {
                            Text("Update: ${event.updateNote}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (event.status == "published") {
                                if (isRegistered) {
                                    OutlinedButton(onClick = { onCancelRegistration(event.id) }, modifier = Modifier.weight(1f)) {
                                        Text("Cancel Registration")
                                    }
                                } else {
                                    Button(onClick = { onRegisterEvent(event.id) }, modifier = Modifier.weight(1f)) {
                                        Text("Register")
                                    }
                                }
                            }
                            if (isOrganizer) {
                                OutlinedButton(
                                    onClick = {
                                        managingEvent = event
                                        onLoadEventRegistrations(event.id)
                                    },
                                ) { Text("Manage") }
                            }
                        }
                    }
                }
            }
        }
    }

    managingEvent?.let { evt ->
        EventAttendanceManagementDialog(
            event = evt,
            registrations = uiState.activeEventRegistrations,
            onDismiss = { managingEvent = null },
            onMarkAttendance = { uid, attended -> onMarkAttendance(evt.id, uid, attended) },
            onCancelEvent = {
                onUpdateOrCancelEvent(evt.id, "cancelled", "Cancelled by organizer")
                managingEvent = null
            },
        )
    }
}

@Composable
private fun EventAttendanceManagementDialog(
    event: EventDoc,
    registrations: List<EventRegistrationDoc>,
    onDismiss: () -> Unit,
    onMarkAttendance: (String, Boolean) -> Unit,
    onCancelEvent: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manage: ${event.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Registered Participants (${registrations.size})", style = MaterialTheme.typography.labelMedium)
                if (registrations.isEmpty()) {
                    Text("No registrations recorded yet.", style = MaterialTheme.typography.bodySmall)
                } else {
                    registrations.forEach { reg ->
                        val attended = reg.attendanceStatus == "attended"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(reg.applicantName.ifBlank { reg.applicantId }, style = MaterialTheme.typography.bodyMedium)
                                Text(reg.attendanceStatus, style = MaterialTheme.typography.labelSmall)
                            }
                            TextButton(onClick = { onMarkAttendance(reg.applicantId, !attended) }) {
                                Text(if (attended) "Undo" else "Mark Attended")
                            }
                        }
                    }
                }
                if (event.status != "cancelled") {
                    TextButton(onClick = onCancelEvent) {
                        Text("Cancel Event", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
