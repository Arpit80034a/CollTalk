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
import androidx.compose.ui.unit.dp
import com.example.data.demo.DemoDataAdapter
import com.example.data.model.*
import com.example.ui.components.*
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CareerModuleScreen(
    module: CareerSubModule,
    uiState: CollTalkUiState,
    initialOpportunity: OpportunityItem? = null,
    initialProject: ProjectItem? = null,
    onBack: () -> Unit,
    onApplyOpportunity: (OpportunityItem, String) -> Unit,
    onToggleSave: (targetId: String, title: String, subtitle: String, category: String) -> Unit,
    onApplyProject: (ProjectItem, String, String) -> Unit,
    onRequestMentorship: (MentorItem, String) -> Unit,
    onSubmitSponsorship: (SponsorItem, String, String) -> Unit,
    onOpenChatById: (String) -> Unit,
    onShareToChat: (title: String, subtitle: String, type: String, refId: String) -> Unit
) {
    BackHandler(onBack = onBack)
    val ext = LocalCollTalkColors.current

    var selectedOpp by remember(initialOpportunity) { mutableStateOf(initialOpportunity) }
    var selectedProj by remember(initialProject) { mutableStateOf(initialProject) }
    var selectedMentor by remember { mutableStateOf<MentorItem?>(null) }
    var selectedSponsor by remember { mutableStateOf<SponsorItem?>(null) }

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
                CareerSubModule.OPPORTUNITY_ENGINE -> {
                    item {
                        BackendStatusPill("Illustrative Opportunity Catalog · Applications Saved to Cloud", connected = true)
                    }
                    items(DemoDataAdapter.opportunities) { opp ->
                        OpportunityCardItem(
                            opportunity = opp,
                            isSaved = opp.id in uiState.savedTargetIds,
                            isApplied = opp.id in uiState.appliedOpportunityIds,
                            onViewOpportunity = { selectedOpp = opp },
                            onToggleSave = { onToggleSave(opp.id, opp.title, opp.organization, "Opportunity") }
                        )
                    }
                }

                CareerSubModule.PLACEMENTS -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ext.officialSoft,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Training & Placement Cell — Faculty of Technology", style = MaterialTheme.typography.titleSmall, color = ext.officialAccent)
                                Text(
                                    "Institution-scoped placement schedule and eligibility tracker (Demonstration data). Verified placement notices appear separately in Official News.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                    items(DemoDataAdapter.placementDrives) { drive ->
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
                                    Text(drive.company, style = MaterialTheme.typography.titleSmall)
                                    Surface(shape = RoundedCornerShape(6.dp), color = ext.primarySoft) {
                                        Text(
                                            drive.stage,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Text(drive.role, style = MaterialTheme.typography.bodyMedium)
                                Text("Eligibility: ${drive.eligibility}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                                Text("Date: ${drive.scheduleDate} · ${drive.packageNote}", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                            }
                        }
                    }
                }

                CareerSubModule.ALUMNI_NETWORK -> {
                    items(DemoDataAdapter.alumniDirectory) { alum ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.8.dp, ext.divider),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(alum.name, style = MaterialTheme.typography.titleMedium)
                                    VerifiedCheckBadge(VerificationTier.ALUMNI, 15.dp)
                                }
                                Text("${alum.role} at ${alum.company} · ${alum.graduationYear} (${alum.department})", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                                Text(alum.journeySummary, style = MaterialTheme.typography.bodySmall)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(alum.skills) { s ->
                                        Surface(shape = RoundedCornerShape(8.dp), color = ext.primarySoft) {
                                            Text(s, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { onOpenChatById("conv_alumni") },
                                        shape = RoundedCornerShape(10.dp)
                                    ) { Text("Ask Guidance") }
                                    if (alum.mentorshipAvailable) {
                                        OutlinedButton(
                                            onClick = {
                                                val matched = DemoDataAdapter.mentors.find { it.name == alum.name }
                                                    ?: DemoDataAdapter.mentors.first()
                                                selectedMentor = matched
                                            },
                                            shape = RoundedCornerShape(10.dp)
                                        ) { Text("Request Mentorship") }
                                    }
                                }
                            }
                        }
                    }
                }

                CareerSubModule.MENTORSHIP -> {
                    if (uiState.mentorshipRequests.isNotEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ext.tealSoft,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Your Mentorship Requests (${uiState.mentorshipRequests.size})", style = MaterialTheme.typography.titleSmall)
                                    uiState.mentorshipRequests.forEach { req ->
                                        Text("• ${req.title} — ${req.status}", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                    items(DemoDataAdapter.mentors) { mentor ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.8.dp, ext.divider),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(mentor.name, style = MaterialTheme.typography.titleMedium)
                                Text("${mentor.title} · ${mentor.category}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                                Text("Availability: ${mentor.availability} (${mentor.sessionDuration})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Button(
                                    onClick = { selectedMentor = mentor },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Request Session")
                                }
                            }
                        }
                    }
                }

                CareerSubModule.PROJECT_MARKETPLACE -> {
                    items(DemoDataAdapter.projects) { proj ->
                        val applied = proj.id in uiState.appliedProjectIds
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.8.dp, ext.divider),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedProj = proj }
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                AcademicMediaVisual(
                                    visual = proj.visual,
                                    contentDescription = proj.title,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(148.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(proj.title, style = MaterialTheme.typography.titleMedium)
                                    Text(proj.stage, style = MaterialTheme.typography.labelSmall, color = ext.tealAccent)
                                }
                                Text("${proj.category} · ${proj.institution}", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                Text(proj.description, style = MaterialTheme.typography.bodySmall)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(proj.skills.take(5)) { sk ->
                                        Surface(shape = RoundedCornerShape(8.dp), color = ext.primarySoft) {
                                            Text(sk, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { selectedProj = proj },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (applied) "Request Sent ✓" else "View & Join")
                                    }
                                    OutlinedButton(
                                        onClick = { onShareToChat(proj.title, proj.category, "project", proj.id) },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Share")
                                    }
                                }
                            }
                        }
                    }
                }

                CareerSubModule.SPONSOR_MARKETPLACE -> {
                    if (uiState.sponsorshipProposals.isNotEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ext.primarySoft,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Saved Sponsorship Proposals (${uiState.sponsorshipProposals.size})", style = MaterialTheme.typography.titleSmall)
                                    uiState.sponsorshipProposals.forEach { p ->
                                        Text("• ${p.title} (${p.status})", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                    items(DemoDataAdapter.sponsors) { sponsor ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.8.dp, ext.divider),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(sponsor.name, style = MaterialTheme.typography.titleMedium)
                                Text("${sponsor.industry} · ${sponsor.geographicScope}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(sponsor.partnershipNote, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                                Text("Eligible: ${sponsor.eligibleEvents}", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                Button(
                                    onClick = { selectedSponsor = sponsor },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Draft Proposal")
                                }
                            }
                        }
                    }
                }

                CareerSubModule.MY_APPLICATIONS -> {
                    val apps = uiState.records.filter {
                        it.recordType in listOf(
                            RecordTypes.OPPORTUNITY_APPLICATION,
                            RecordTypes.PROJECT_APPLICATION,
                            RecordTypes.SAVED
                        )
                    }
                    if (apps.isEmpty()) {
                        item {
                            Text(
                                "No applications or saved opportunities yet. Save or apply to any listing to sync it to your Cloud profile.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ext.textSecondary
                            )
                        }
                    } else {
                        items(apps) { rec ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(0.8.dp, ext.divider),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(rec.title, style = MaterialTheme.typography.titleSmall)
                                        DataOriginBadge(DataOrigin.CONNECTED_CLOUD)
                                    }
                                    Text("${rec.subtitle} · ${rec.status}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Opportunity Detail Sheet
    selectedOpp?.let { opp ->
        var note by remember(opp.id) { mutableStateOf("") }
        val applied = opp.id in uiState.appliedOpportunityIds
        ModalBottomSheet(onDismissRequest = { selectedOpp = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(opp.title, style = MaterialTheme.typography.titleLarge)
                Text("${opp.organization} · ${opp.location} (${opp.mode})", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                Text("Duration: ${opp.duration} · Deadline: ${opp.deadline}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text("Compensation: ${opp.compensation}", style = MaterialTheme.typography.bodySmall)
                Text("Eligibility: ${opp.eligibility}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                Text(opp.description, style = MaterialTheme.typography.bodyMedium)

                if (!applied) {
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Note for application record (Demo)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                onApplyOpportunity(opp, note)
                                selectedOpp = null
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) { Text("Record Demo Application") }
                        OutlinedButton(
                            onClick = {
                                onShareToChat(opp.title, "${opp.organization} · ${opp.mode}", "opportunity", opp.id)
                                selectedOpp = null
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp)
                        ) { Text("Share") }
                    }
                } else {
                    Surface(shape = RoundedCornerShape(10.dp), color = ext.tealSoft, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Application saved in Cloud My Applications (Illustrative demo listing).",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Project Detail Sheet (TerraVue / Debris Detection / Rover)
    selectedProj?.let { proj ->
        var selectedRole by remember(proj.id) { mutableStateOf(proj.openRoles.firstOrNull() ?: "Contributor") }
        var pitch by remember(proj.id) { mutableStateOf("") }
        ModalBottomSheet(onDismissRequest = { selectedProj = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(proj.title, style = MaterialTheme.typography.titleLarge)
                Text("${proj.category} · ${proj.teamSize} · ${proj.duration}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                Text(proj.problemStatement, style = MaterialTheme.typography.bodyMedium)
                Text("Open Roles", style = MaterialTheme.typography.titleSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(proj.openRoles) { r ->
                        CollTalkFilterChip(label = r, selected = selectedRole == r, onClick = { selectedRole = r })
                    }
                }
                OutlinedTextField(
                    value = pitch,
                    onValueChange = { pitch = it },
                    label = { Text("Why would you like to join?") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            onApplyProject(proj, selectedRole, pitch)
                            selectedProj = null
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) { Text("Request to Join") }
                    proj.linkedChatId?.let { chatId ->
                        OutlinedButton(
                            onClick = {
                                selectedProj = null
                                onOpenChatById(chatId)
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp)
                        ) { Text("Team Chat") }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Mentorship Request Dialog
    selectedMentor?.let { mentor ->
        var objective by remember(mentor.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { selectedMentor = null },
            title = { Text("Mentorship with ${mentor.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${mentor.category} · ${mentor.availability}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                    OutlinedTextField(
                        value = objective,
                        onValueChange = { objective = it },
                        label = { Text("Your objective & background") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onRequestMentorship(mentor, objective)
                    selectedMentor = null
                }) { Text("Send Request") }
            },
            dismissButton = {
                TextButton(onClick = { selectedMentor = null }) { Text("Cancel") }
            }
        )
    }

    // Sponsorship Proposal Dialog
    selectedSponsor?.let { sponsor ->
        var eventName by remember(sponsor.id) { mutableStateOf("Campus Innovation Hackathon") }
        var details by remember(sponsor.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { selectedSponsor = null },
            title = { Text("Sponsor Proposal → ${sponsor.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = eventName,
                        onValueChange = { eventName = it },
                        label = { Text("Event Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = details,
                        onValueChange = { details = it },
                        label = { Text("Expected audience & sponsorship tier") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSubmitSponsorship(sponsor, eventName, details)
                    selectedSponsor = null
                }) { Text("Save Proposal") }
            },
            dismissButton = {
                TextButton(onClick = { selectedSponsor = null }) { Text("Cancel") }
            }
        )
    }
}
