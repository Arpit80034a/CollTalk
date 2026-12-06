package com.example.ui.screens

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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.*
import com.example.ui.components.CollTalkEmptyState
import com.example.ui.components.CollTalkFilterChip
import com.example.ui.components.VerifiedCheckBadge
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CareerAlumniNetworkView(
    uiState: CollTalkUiState,
    onSendAlumniNetworkingRequest: (alumni: PublicProfileDoc, topic: String, note: String) -> Unit,
    onRespondAlumniNetworkingRequest: (requestId: String, decision: String, note: String) -> Unit,
    onOpenPeerProfile: (String) -> Unit,
    onStartChatWithUser: (String) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    var search by remember { mutableStateOf("") }
    var mentorshipOnly by remember { mutableStateOf(false) }
    var myInstitutionOnly by remember { mutableStateOf(false) }
    var requestTarget by remember { mutableStateOf<PublicProfileDoc?>(null) }

    val sentRequests = remember(uiState.alumniNetworkingRequests, uiState.currentUid) {
        uiState.alumniNetworkingRequests.filter { it.senderUid == uiState.currentUid }
    }
    val incomingRequests = remember(uiState.alumniNetworkingRequests, uiState.currentUid) {
        uiState.alumniNetworkingRequests.filter { it.alumniUid == uiState.currentUid && it.status == "pending" }
    }
    val remainingQuota = remember(sentRequests) {
        CareerDomainEngine.remainingAlumniRequestsToday(sentRequests)
    }

    val filteredAlumni = remember(uiState.verifiedAlumniProfiles, search, mentorshipOnly, myInstitutionOnly, uiState.profile) {
        val q = search.trim().lowercase()
        uiState.verifiedAlumniProfiles.filter { alum ->
            val matchesSearch = q.isBlank() ||
                alum.displayName.lowercase().contains(q) ||
                alum.institution.lowercase().contains(q) ||
                alum.department.lowercase().contains(q) ||
                alum.graduationYear.lowercase().contains(q) ||
                alum.programme.lowercase().contains(q) ||
                alum.bio.lowercase().contains(q) ||
                alum.skills.any { it.lowercase().contains(q) }
            val matchesMentor = !mentorshipOnly || alum.mentorshipAvailable
            val matchesInst = !myInstitutionOnly || (
                uiState.profile.verifiedInstitutionId.isNotBlank() &&
                    alum.verifiedInstitutionId == uiState.profile.verifiedInstitutionId
                )
            matchesSearch && matchesMentor && matchesInst
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Surface(shape = RoundedCornerShape(12.dp), color = ext.primarySoft, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Verified Alumni Network", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "Send personalized networking requests to verified alumni. Anti-spam protection limits outreach to ${CareerDomainEngine.ALUMNI_OUTREACH_DAILY_CAP}/day ($remainingQuota remaining today).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        if (incomingRequests.isNotEmpty()) {
            item {
                Text("Incoming Alumni Networking Requests (${incomingRequests.size})", style = MaterialTheme.typography.titleSmall)
            }
            items(incomingRequests, key = { it.id }) { req ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${req.senderName} · ${req.topic}", style = MaterialTheme.typography.titleSmall)
                        Text(req.note, style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onRespondAlumniNetworkingRequest(req.id, "accepted", "") }) { Text("Accept") }
                            OutlinedButton(onClick = { onRespondAlumniNetworkingRequest(req.id, "declined", "") }) { Text("Decline") }
                        }
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Filter by name, institution, year, industry, or role...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { CollTalkFilterChip("Mentorship Open", mentorshipOnly, onClick = { mentorshipOnly = !mentorshipOnly }) }
                item { CollTalkFilterChip("My Institution", myInstitutionOnly, onClick = { myInstitutionOnly = !myInstitutionOnly }) }
            }
        }

        if (filteredAlumni.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.WorkspacePremium,
                    title = "No verified alumni listed yet",
                    subtitle = "Verified graduates who opt in to discovery will appear here.",
                )
            }
        } else {
            items(filteredAlumni, key = { it.uid }) { alum ->
                val existingReq = sentRequests.firstOrNull { it.alumniUid == alum.uid }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(alum.displayName.ifBlank { "@${alum.username}" }, style = MaterialTheme.typography.titleMedium)
                            VerifiedCheckBadge(VerificationTier.ALUMNI, 15.dp)
                        }
                        Text(
                            listOfNotNull(
                                alum.programme.ifBlank { alum.department }.takeIf { it.isNotBlank() },
                                alum.institution.takeIf { it.isNotBlank() },
                                alum.graduationYear.takeIf { it.isNotBlank() }?.let { "Class of $it" },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary,
                        )
                        if (alum.bio.isNotBlank()) {
                            Text(alum.bio, style = MaterialTheme.typography.bodySmall)
                        }
                        if (alum.skills.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(alum.skills.take(5)) { sk ->
                                    Surface(shape = RoundedCornerShape(8.dp), color = ext.primarySoft) {
                                        Text(sk, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onOpenPeerProfile(alum.uid) }, shape = RoundedCornerShape(10.dp)) {
                                Text("Profile")
                            }
                            if (existingReq?.status == "accepted") {
                                Button(onClick = { onStartChatWithUser(alum.uid) }, shape = RoundedCornerShape(10.dp)) {
                                    Text("Message")
                                }
                            } else if (existingReq?.status == "pending") {
                                OutlinedButton(onClick = {}, enabled = false, shape = RoundedCornerShape(10.dp)) {
                                    Text("Request Pending")
                                }
                            } else if (alum.uid != uiState.currentUid) {
                                Button(
                                    onClick = { requestTarget = alum },
                                    enabled = remainingQuota > 0,
                                    shape = RoundedCornerShape(10.dp),
                                ) { Text("Request Networking") }
                            }
                        }
                    }
                }
            }
        }
    }

    requestTarget?.let { alum ->
        var topic by remember(alum.uid) { mutableStateOf("Career Guidance") }
        var note by remember(alum.uid) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { requestTarget = null },
            title = { Text("Connect with ${alum.displayName.ifBlank { "@${alum.username}" }}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = topic, onValueChange = { topic = it }, label = { Text("Topic") }, singleLine = true)
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Personalized introduction (min 8 chars)") },
                        minLines = 3,
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSendAlumniNetworkingRequest(alum, topic, note)
                    requestTarget = null
                }) { Text("Send Request") }
            },
            dismissButton = { TextButton(onClick = { requestTarget = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun CareerMentorshipView(
    uiState: CollTalkUiState,
    onSendMentorshipRequest: (mentor: PublicProfileDoc, topic: String, message: String, preferredSlot: String) -> Unit,
    onRespondMentorshipRequest: (requestId: String, decision: String, responseNote: String) -> Unit,
    onScheduleMentorshipSession: (request: CareerMentorshipRequestDoc, scheduledTimeMs: Long, notes: String, meetingLink: String) -> Unit,
    onUpdateMentorshipSession: (sessionId: String, status: String, notes: String, resources: List<String>) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    var search by remember { mutableStateOf("") }
    var selectedMentor by remember { mutableStateOf<PublicProfileDoc?>(null) }
    var scheduleForRequest by remember { mutableStateOf<CareerMentorshipRequestDoc?>(null) }
    var completeSession by remember { mutableStateOf<CareerMentorshipSessionDoc?>(null) }

    val incomingReqs = remember(uiState.careerMentorshipRequests, uiState.currentUid) {
        uiState.careerMentorshipRequests.filter { it.mentorId == uiState.currentUid }
    }
    val outgoingReqs = remember(uiState.careerMentorshipRequests, uiState.currentUid) {
        uiState.careerMentorshipRequests.filter { it.studentId == uiState.currentUid }
    }
    val filteredMentors = remember(uiState.availableMentorProfiles, search) {
        val q = search.trim().lowercase()
        uiState.availableMentorProfiles.filter { m ->
            q.isBlank() ||
                m.displayName.lowercase().contains(q) ||
                m.guidanceTopics.any { it.lowercase().contains(q) } ||
                m.skills.any { it.lowercase().contains(q) } ||
                m.bio.lowercase().contains(q)
        }
    }
    val fmt = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (incomingReqs.isNotEmpty()) {
            item { Text("Incoming Mentorship Requests (${incomingReqs.size})", style = MaterialTheme.typography.titleSmall) }
            items(incomingReqs, key = { "in_${it.id}" }) { req ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${req.studentName} · ${req.topic}", style = MaterialTheme.typography.titleSmall)
                            Text(req.status.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        if (req.message.isNotBlank()) Text(req.message, style = MaterialTheme.typography.bodySmall)
                        if (req.preferredSlot.isNotBlank()) Text("Preferred slot: ${req.preferredSlot}", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                        if (req.status == "pending") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onRespondMentorshipRequest(req.id, "accepted", "Looking forward to our session.") },
                                    modifier = Modifier.testTag("mentor_accept_${req.id}"),
                                ) { Text("Accept") }
                                OutlinedButton(onClick = { onRespondMentorshipRequest(req.id, "declined", "Currently at capacity.") }) { Text("Decline") }
                            }
                        } else if (req.status == "accepted") {
                            Button(onClick = { scheduleForRequest = req }, shape = RoundedCornerShape(10.dp)) {
                                Text("Schedule Approved Session")
                            }
                        }
                    }
                }
            }
        }

        if (outgoingReqs.isNotEmpty()) {
            item { Text("Your Mentorship Requests (${outgoingReqs.size})", style = MaterialTheme.typography.titleSmall) }
            items(outgoingReqs, key = { "out_${it.id}" }) { req ->
                Surface(shape = RoundedCornerShape(12.dp), color = ext.tealSoft, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${req.mentorName.ifBlank { "Mentor" }} · ${req.topic}", style = MaterialTheme.typography.titleSmall)
                        Text("Status: ${req.status.replaceFirstChar { it.uppercase() }}", style = MaterialTheme.typography.labelMedium)
                        if (req.responseNote.isNotBlank()) Text("Mentor note: ${req.responseNote}", style = MaterialTheme.typography.bodySmall)
                        if (req.status == "accepted") {
                            OutlinedButton(onClick = { scheduleForRequest = req }, shape = RoundedCornerShape(10.dp)) {
                                Text("Schedule Session")
                            }
                        }
                    }
                }
            }
        }

        if (uiState.careerMentorshipSessions.isNotEmpty()) {
            item { Text("Scheduled & Completed Sessions (${uiState.careerMentorshipSessions.size})", style = MaterialTheme.typography.titleSmall) }
            items(uiState.careerMentorshipSessions, key = { it.id }) { sess ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(sess.topic, style = MaterialTheme.typography.titleSmall)
                            Text(sess.status.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelMedium, color = ext.tealAccent)
                        }
                        val whenStr = sess.scheduledAt?.toDate()?.let { fmt.format(it) } ?: "Time confirmed by participants"
                        Text("Scheduled: $whenStr", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        if (sess.notes.isNotBlank()) Text(sess.notes, style = MaterialTheme.typography.bodySmall)
                        if (sess.followUpResources.isNotEmpty()) {
                            Text("Follow-up resources:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            sess.followUpResources.forEach { res ->
                                Text("• $res", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (sess.status == "scheduled") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { completeSession = sess }) { Text("Complete & Add Resources") }
                                OutlinedButton(onClick = {
                                    onUpdateMentorshipSession(sess.id, "cancelled", sess.notes, sess.followUpResources)
                                }) { Text("Cancel") }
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
                placeholder = { Text("Search mentors by expertise, skill, or name...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (filteredMentors.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.SupportAgent,
                    title = "No mentors available yet",
                    subtitle = "Verified faculty and alumni who enable mentorship availability on their profile will appear here.",
                )
            }
        } else {
            items(filteredMentors, key = { it.uid }) { mentor ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(mentor.displayName.ifBlank { "@${mentor.username}" }, style = MaterialTheme.typography.titleMedium)
                        Text(
                            listOf(mentor.role.ifBlank { mentor.department }, mentor.institution)
                                .filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary,
                        )
                        if (mentor.guidanceTopics.isNotEmpty()) {
                            Text(
                                "Expertise: ${mentor.guidanceTopics.joinToString(" · ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (mentor.uid != uiState.currentUid) {
                            Button(
                                onClick = { selectedMentor = mentor },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("request_mentor_${mentor.uid}"),
                            ) { Text("Request Mentorship") }
                        }
                    }
                }
            }
        }
    }

    selectedMentor?.let { mentor ->
        var topic by remember(mentor.uid) { mutableStateOf(mentor.guidanceTopics.firstOrNull().orEmpty()) }
        var message by remember(mentor.uid) { mutableStateOf("") }
        var preferredSlot by remember(mentor.uid) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { selectedMentor = null },
            title = { Text("Mentorship Request · ${mentor.displayName.ifBlank { "@${mentor.username}" }}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = topic, onValueChange = { topic = it }, label = { Text("Topic / Expertise *") }, singleLine = true)
                    OutlinedTextField(value = preferredSlot, onValueChange = { preferredSlot = it }, label = { Text("Preferred Day/Time") }, singleLine = true)
                    OutlinedTextField(value = message, onValueChange = { message = it }, label = { Text("Your background & goal") }, minLines = 2)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSendMentorshipRequest(mentor, topic, message, preferredSlot)
                    selectedMentor = null
                }) { Text("Send Request") }
            },
            dismissButton = { TextButton(onClick = { selectedMentor = null }) { Text("Cancel") } },
        )
    }

    scheduleForRequest?.let { req ->
        var notes by remember(req.id) { mutableStateOf("Agenda: ${req.topic}") }
        var meetingLink by remember(req.id) { mutableStateOf("") }
        var daysAhead by remember(req.id) { mutableStateOf(2) }
        AlertDialog(
            onDismissRequest = { scheduleForRequest = null },
            title = { Text("Schedule Approved Session") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Topic: ${req.topic}", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1 to "Tomorrow", 2 to "In 2 Days", 5 to "Next Week").forEach { (d, label) ->
                            CollTalkFilterChip(label, daysAhead == d, onClick = { daysAhead = d })
                        }
                    }
                    OutlinedTextField(value = meetingLink, onValueChange = { meetingLink = it }, label = { Text("Meeting Link (optional, https://)") }, singleLine = true)
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Session Notes") }, minLines = 2)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val scheduledMs = System.currentTimeMillis() + daysAhead * 24L * 60L * 60L * 1000L
                    onScheduleMentorshipSession(req, scheduledMs, notes, meetingLink)
                    scheduleForRequest = null
                }) { Text("Confirm Schedule") }
            },
            dismissButton = { TextButton(onClick = { scheduleForRequest = null }) { Text("Cancel") } },
        )
    }

    completeSession?.let { sess ->
        var notes by remember(sess.id) { mutableStateOf(sess.notes) }
        var resourcesText by remember(sess.id) { mutableStateOf(sess.followUpResources.joinToString("\n")) }
        AlertDialog(
            onDismissRequest = { completeSession = null },
            title = { Text("Complete Session & Follow-up") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Session Summary / Takeaways") }, minLines = 2)
                    OutlinedTextField(
                        value = resourcesText,
                        onValueChange = { resourcesText = it },
                        label = { Text("Follow-up Resources (one per line)") },
                        minLines = 2,
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val res = resourcesText.lines().map { it.trim() }.filter { it.isNotBlank() }
                    onUpdateMentorshipSession(sess.id, "completed", notes, res)
                    completeSession = null
                }) { Text("Mark Completed") }
            },
            dismissButton = { TextButton(onClick = { completeSession = null }) { Text("Cancel") } },
        )
    }
}
