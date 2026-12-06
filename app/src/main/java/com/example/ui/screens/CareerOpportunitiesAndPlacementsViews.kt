package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.*
import com.example.ui.components.BackendStatusPill
import com.example.ui.components.CollTalkEmptyState
import com.example.ui.components.CollTalkFilterChip
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CareerOpportunityEngineView(
    uiState: CollTalkUiState,
    initialOpportunityId: String?,
    onPublishOpportunity: (
        title: String,
        organization: String,
        type: String,
        description: String,
        eligibility: String,
        eligibleProgrammes: List<String>,
        skills: List<String>,
        location: String,
        workMode: String,
        deadline: String,
        duration: String,
        compensation: String,
        applicationMethod: String,
        officialSourceUrl: String,
    ) -> Unit,
    onSubmitOpportunityApplication: (
        opportunity: OpportunityDoc,
        coverNote: String,
        portfolioUrl: String,
        resumeUri: Uri?,
        asDraft: Boolean,
        existing: OpportunityApplicationDoc?,
    ) -> Unit,
    onUpdateApplicationStatus: (
        opportunityId: String,
        application: OpportunityApplicationDoc,
        nextStatus: CareerApplicationStatus,
        reviewNote: String,
        isReviewer: Boolean,
    ) -> Unit,
    onLoadOpportunityApplicants: (String) -> Unit,
    onToggleSave: (targetId: String, targetType: String, title: String, subtitle: String) -> Unit,
    onShareToChat: (title: String, subtitle: String, type: String, refId: String) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("all") }
    var selectedMode by remember { mutableStateOf("all") }
    var eligibleOnly by remember { mutableStateOf(false) }
    var showPublishDialog by remember { mutableStateOf(false) }
    var selectedOpp by remember(initialOpportunityId, uiState.opportunityDocs) {
        mutableStateOf(uiState.opportunityDocs.firstOrNull { it.id == initialOpportunityId })
    }
    var reviewOpp by remember { mutableStateOf<OpportunityDoc?>(null) }

    val canPublish = remember(uiState.profile) {
        CareerDomainEngine.canPublishVerifiedOpportunity(uiState.profile)
    }
    val ranked = remember(uiState.opportunityDocs, uiState.profile, query, selectedType, selectedMode, eligibleOnly) {
        CareerDomainEngine.rankOpportunities(
            opportunities = uiState.opportunityDocs,
            profile = uiState.profile,
            filter = CareerSearchFilter(
                query = query,
                opportunityType = selectedType,
                workMode = selectedMode,
                eligibleOnly = eligibleOnly,
            ),
        )
    }
    val savedIds = remember(uiState.savedTargetIds, uiState.savedCareerContent) {
        uiState.savedTargetIds + uiState.savedCareerContent.map { it.targetId }.toSet()
    }
    val myAppsByOppId = remember(uiState.myOpportunityApplications) {
        uiState.myOpportunityApplications.associateBy { it.opportunityId }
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
                BackendStatusPill("Verified Opportunity Engine", connected = true)
                if (canPublish) {
                    Button(
                        onClick = { showPublishDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("publish_opportunity_button"),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Publish")
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search roles, organizations, or skills...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("opp_search_input"),
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    CollTalkFilterChip("All", selectedType == "all", onClick = { selectedType = "all" })
                }
                items(CareerOpportunityType.entries) { t ->
                    CollTalkFilterChip(t.label, selectedType == t.wireValue, onClick = { selectedType = t.wireValue })
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all" to "Any Mode", "remote" to "Remote", "hybrid" to "Hybrid", "onsite" to "Onsite").forEach { (key, label) ->
                    item {
                        CollTalkFilterChip(label, selectedMode == key, onClick = { selectedMode = key })
                    }
                }
                item {
                    CollTalkFilterChip("Eligible Match", eligibleOnly, onClick = { eligibleOnly = !eligibleOnly })
                }
            }
        }

        if (ranked.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.WorkOutline,
                    title = "No matching opportunities yet",
                    subtitle = if (canPublish) {
                        "Publish a verified internship, job, scholarship, fellowship, or research opening."
                    } else {
                        "Verified listings from authorized recruiters, faculty, and placement cells will appear here."
                    },
                )
            }
        } else {
            items(ranked, key = { it.opportunity.id }) { match ->
                val opp = match.opportunity
                val myApp = myAppsByOppId[opp.id]
                val legacy = CareerDomainEngine.toLegacyOpportunityItem(opp, match)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OpportunityCardItem(
                        opportunity = legacy,
                        isSaved = opp.id in savedIds,
                        isApplied = myApp != null && myApp.status != "withdrawn" && myApp.status != "draft",
                        isVerifiedListing = opp.verificationStatus == "verified",
                        applicationMethod = opp.applicationMethod,
                        onViewOpportunity = { selectedOpp = opp },
                        onToggleSave = { onToggleSave(opp.id, "opportunity", opp.title, opp.organization) },
                    )
                    if (opp.publisherUid == uiState.currentUid && opp.applicationMethod == "internal") {
                        OutlinedButton(
                            onClick = {
                                onLoadOpportunityApplicants(opp.id)
                                reviewOpp = opp
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().testTag("review_applicants_${opp.id}"),
                        ) {
                            Icon(Icons.Outlined.AssignmentInd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Review Applicants")
                        }
                    }
                }
            }
        }
    }

    // Opportunity Detail & Application Sheet (Distinguishes External vs Internal)
    selectedOpp?.let { opp ->
        val existingApp = myAppsByOppId[opp.id]
        var coverNote by remember(opp.id, existingApp?.id) { mutableStateOf(existingApp?.coverNote.orEmpty()) }
        var portfolioUrl by remember(opp.id, existingApp?.id) { mutableStateOf(existingApp?.portfolioUrl.orEmpty()) }
        var resumeUri by remember(opp.id) { mutableStateOf<Uri?>(null) }
        val resumePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) resumeUri = uri
        }
        val match = remember(opp, uiState.profile) {
            CareerDomainEngine.evaluateOpportunityMatch(opp, uiState.profile)
        }

        ModalBottomSheet(onDismissRequest = { selectedOpp = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(opp.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    if (opp.verificationStatus == "verified") {
                        Icon(Icons.Rounded.Verified, contentDescription = "Verified", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Text(
                    "${opp.organization} · ${CareerOpportunityType.fromWire(opp.type).label} · ${opp.workMode.replaceFirstChar { it.uppercase() }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textSecondary,
                )
                Text(
                    "Location: ${opp.location.ifBlank { "Flexible" }} · Deadline: ${opp.deadline.ifBlank { "Open" }}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (opp.compensation.isNotBlank()) {
                    Text("Compensation: ${opp.compensation}", style = MaterialTheme.typography.bodySmall)
                }
                Text("Eligibility: ${opp.eligibility.ifBlank { "See official listing requirements" }}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                Text("Why recommended: ${match.reason}", style = MaterialTheme.typography.labelMedium, color = ext.tealAccent)
                if (opp.description.isNotBlank()) {
                    Text(opp.description, style = MaterialTheme.typography.bodyMedium)
                }

                if (opp.applicationMethod == "external") {
                    Surface(shape = RoundedCornerShape(12.dp), color = ext.primarySoft, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("External Official Application", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                            Text(opp.officialSourceUrl, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                            Button(
                                onClick = {
                                    if (CareerDomainEngine.isValidHttpsUrl(opp.officialSourceUrl)) {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(opp.officialSourceUrl)))
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Text("Apply on Official Portal")
                            }
                        }
                    }
                } else {
                    if (existingApp != null && existingApp.status != "draft") {
                        Surface(shape = RoundedCornerShape(12.dp), color = ext.tealSoft, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "Application Status: ${CareerApplicationStatus.fromWire(existingApp.status).label}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (existingApp.reviewNote.isNotBlank()) {
                                    Text("Reviewer note: ${existingApp.reviewNote}", style = MaterialTheme.typography.bodySmall)
                                }
                                if (existingApp.status in setOf("submitted", "under_review", "shortlisted")) {
                                    OutlinedButton(
                                        onClick = {
                                            onUpdateApplicationStatus(
                                                opp.id,
                                                existingApp,
                                                CareerApplicationStatus.WITHDRAWN,
                                                "Withdrawn by applicant",
                                                false,
                                            )
                                            selectedOpp = null
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                    ) { Text("Withdraw Application") }
                                }
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = coverNote,
                            onValueChange = { coverNote = it },
                            label = { Text("Statement / Cover Note") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth().testTag("opp_apply_note_input"),
                        )
                        OutlinedTextField(
                            value = portfolioUrl,
                            onValueChange = { portfolioUrl = it },
                            label = { Text("Portfolio / GitHub URL (optional, https://)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedButton(
                            onClick = { resumePicker.launch(arrayOf("application/pdf", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.AttachFile, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (resumeUri != null) "Resume Selected ✓" else "Attach Private Resume (PDF/DOCX)")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    onSubmitOpportunityApplication(opp, coverNote, portfolioUrl, resumeUri, true, existingApp)
                                    selectedOpp = null
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) { Text("Save Draft") }
                            Button(
                                onClick = {
                                    onSubmitOpportunityApplication(opp, coverNote, portfolioUrl, resumeUri, false, existingApp)
                                    selectedOpp = null
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("opp_submit_application_button"),
                            ) { Text("Submit") }
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        onShareToChat(opp.title, "${opp.organization} · ${opp.workMode}", "opportunity", opp.id)
                        selectedOpp = null
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Share to CollTalk Chat") }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Authorized Reviewer Applicant Queue Sheet
    reviewOpp?.let { opp ->
        val applicants = uiState.opportunityApplicantsByOppId[opp.id].orEmpty()
        ModalBottomSheet(onDismissRequest = { reviewOpp = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Applicants · ${opp.title}", style = MaterialTheme.typography.titleLarge)
                if (applicants.isEmpty()) {
                    Text("No internal applications received yet.", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                } else {
                    applicants.forEach { app ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.8.dp, ext.divider),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(app.applicantName.ifBlank { "Applicant" }, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        CareerApplicationStatus.fromWire(app.status).label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                if (app.coverNote.isNotBlank()) {
                                    Text(app.coverNote, style = MaterialTheme.typography.bodySmall)
                                }
                                if (app.status in setOf("submitted", "under_review", "shortlisted")) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        val nextStates = when (app.status) {
                                            "submitted" -> listOf(
                                                CareerApplicationStatus.UNDER_REVIEW,
                                                CareerApplicationStatus.SHORTLISTED,
                                                CareerApplicationStatus.ACCEPTED,
                                                CareerApplicationStatus.REJECTED,
                                            )
                                            "under_review" -> listOf(
                                                CareerApplicationStatus.SHORTLISTED,
                                                CareerApplicationStatus.ACCEPTED,
                                                CareerApplicationStatus.REJECTED,
                                            )
                                            else -> listOf(
                                                CareerApplicationStatus.ACCEPTED,
                                                CareerApplicationStatus.REJECTED,
                                            )
                                        }
                                        items(nextStates) { next ->
                                            OutlinedButton(
                                                onClick = {
                                                    onUpdateApplicationStatus(opp.id, app, next, "Updated by reviewer", true)
                                                },
                                                shape = RoundedCornerShape(8.dp),
                                            ) { Text(next.label) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Publish Verified Opportunity Dialog (Authorized Publishers Only)
    if (showPublishDialog) {
        var title by remember { mutableStateOf("") }
        var org by remember { mutableStateOf(uiState.profile.institution) }
        var oppType by remember { mutableStateOf(CareerOpportunityType.INTERNSHIP.wireValue) }
        var description by remember { mutableStateOf("") }
        var eligibility by remember { mutableStateOf("") }
        var skillsText by remember { mutableStateOf("") }
        var location by remember { mutableStateOf("") }
        var workMode by remember { mutableStateOf("remote") }
        var deadline by remember { mutableStateOf("") }
        var compensation by remember { mutableStateOf("") }
        var method by remember { mutableStateOf("internal") }
        var officialUrl by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showPublishDialog = false },
            title = { Text("Publish Verified Opportunity") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title *") }, singleLine = true)
                    OutlinedTextField(value = org, onValueChange = { org = it }, label = { Text("Organization *") }, singleLine = true)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(CareerOpportunityType.entries) { t ->
                            CollTalkFilterChip(t.label, oppType == t.wireValue, onClick = { oppType = t.wireValue })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("internal" to "Internal Apply", "external" to "External URL").forEach { (k, label) ->
                            CollTalkFilterChip(label, method == k, onClick = { method = k })
                        }
                    }
                    if (method == "external") {
                        OutlinedTextField(
                            value = officialUrl,
                            onValueChange = { officialUrl = it },
                            label = { Text("Official Source URL (https://...) *") },
                            singleLine = true,
                        )
                    }
                    OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") }, minLines = 2)
                    OutlinedTextField(value = eligibility, onValueChange = { eligibility = it }, label = { Text("Eligibility") }, singleLine = true)
                    OutlinedTextField(value = skillsText, onValueChange = { skillsText = it }, label = { Text("Skills (comma-separated)") }, singleLine = true)
                    OutlinedTextField(value = location, onValueChange = { location = it }, label = { Text("Location") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("remote", "hybrid", "onsite").forEach { m ->
                            CollTalkFilterChip(m.replaceFirstChar { it.uppercase() }, workMode == m, onClick = { workMode = m })
                        }
                    }
                    OutlinedTextField(value = deadline, onValueChange = { deadline = it }, label = { Text("Deadline") }, singleLine = true)
                    OutlinedTextField(value = compensation, onValueChange = { compensation = it }, label = { Text("Compensation (optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val skills = skillsText.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    onPublishOpportunity(
                        title, org, oppType, description, eligibility, emptyList(),
                        skills, location, workMode, deadline, "", compensation, method, officialUrl,
                    )
                    showPublishDialog = false
                }) { Text("Publish") }
            },
            dismissButton = { TextButton(onClick = { showPublishDialog = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CareerPlacementsView(
    uiState: CollTalkUiState,
    onPublishPlacementDrive: (
        title: String,
        role: String,
        companyName: String,
        companyDescription: String,
        companyWebsite: String,
        industry: String,
        eligibility: String,
        packageRange: String,
        scheduleDate: String,
        deadline: String,
    ) -> Unit,
    onRegisterForDrive: (drive: PlacementDriveDoc, cgpa: String, note: String, resumeUri: Uri?) -> Unit,
    onLoadDriveApplicants: (String) -> Unit,
    onReviewDriveApplicant: (
        driveId: String,
        app: PlacementApplicationDoc,
        nextStatus: String,
        interviewSlot: String,
        interviewLocation: String,
        reviewNote: String,
    ) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    val canPublishDrive = remember(uiState.profile) { CareerDomainEngine.canPublishPlacementDrive(uiState.profile) }
    var showCreateDrive by remember { mutableStateOf(false) }
    var registerDrive by remember { mutableStateOf<PlacementDriveDoc?>(null) }
    var reviewDrive by remember { mutableStateOf<PlacementDriveDoc?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Surface(shape = RoundedCornerShape(12.dp), color = ext.officialSoft, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Training & Placement Cell", style = MaterialTheme.typography.titleSmall, color = ext.officialAccent)
                        if (canPublishDrive) {
                            Button(onClick = { showCreateDrive = true }, shape = RoundedCornerShape(10.dp)) {
                                Text("Post Drive")
                            }
                        }
                    }
                    Text(
                        "Institution-scoped placement drives, verified company details, interview schedules, and protected applicant records.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        if (uiState.placementDriveDocs.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.BusinessCenter,
                    title = "No placement drives yet",
                    subtitle = "Verified campus placement schedules from your institution's Training & Placement Cell will appear here.",
                )
            }
        } else {
            items(uiState.placementDriveDocs, key = { it.id }) { drive ->
                val isPublisher = drive.publisherUid == uiState.currentUid ||
                    (canPublishDrive && drive.institutionId == uiState.profile.verifiedInstitutionId)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(drive.companyName, style = MaterialTheme.typography.titleMedium)
                            Surface(shape = RoundedCornerShape(6.dp), color = ext.primarySoft) {
                                Text(
                                    drive.status.replaceFirstChar { it.uppercase() },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                        Text(drive.role.ifBlank { drive.title }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        if (drive.companyDescription.isNotBlank()) {
                            Text(drive.companyDescription, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        }
                        Text("Eligibility: ${drive.eligibility.ifBlank { "Verified campus members" }}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        Text(
                            listOfNotNull(
                                drive.scheduleDate.takeIf { it.isNotBlank() }?.let { "Schedule: $it" },
                                drive.packageRange.takeIf { it.isNotBlank() },
                                drive.deadline.takeIf { it.isNotBlank() }?.let { "Deadline: $it" },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.textSecondary,
                        )
                        if (drive.selectionResultsSummary.isNotBlank()) {
                            Text("Results: ${drive.selectionResultsSummary}", style = MaterialTheme.typography.labelMedium, color = ext.tealAccent)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (drive.status == "open") {
                                Button(
                                    onClick = { registerDrive = drive },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) { Text("Register") }
                            }
                            if (isPublisher) {
                                OutlinedButton(
                                    onClick = {
                                        onLoadDriveApplicants(drive.id)
                                        reviewDrive = drive
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) { Text("Manage Applicants") }
                            }
                        }
                    }
                }
            }
        }
    }

    registerDrive?.let { drive ->
        var cgpa by remember(drive.id) { mutableStateOf("") }
        var note by remember(drive.id) { mutableStateOf("") }
        var resumeUri by remember(drive.id) { mutableStateOf<Uri?>(null) }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) resumeUri = uri
        }
        AlertDialog(
            onDismissRequest = { registerDrive = null },
            title = { Text("Register · ${drive.companyName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Your CGPA and resume are protected and visible only to your institution's Placement Cell.", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                    OutlinedTextField(value = cgpa, onValueChange = { cgpa = it }, label = { Text("Current CGPA / Percentage") }, singleLine = true)
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Additional Note (optional)") }, minLines = 2)
                    OutlinedButton(onClick = { picker.launch(arrayOf("application/pdf")) }) {
                        Text(if (resumeUri != null) "Resume Selected ✓" else "Attach Resume (PDF)")
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onRegisterForDrive(drive, cgpa, note, resumeUri)
                    registerDrive = null
                }) { Text("Submit Registration") }
            },
            dismissButton = { TextButton(onClick = { registerDrive = null }) { Text("Cancel") } },
        )
    }

    reviewDrive?.let { drive ->
        val apps = uiState.placementApplicantsByDriveId[drive.id].orEmpty()
        ModalBottomSheet(onDismissRequest = { reviewDrive = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Placement Applicants · ${drive.companyName}", style = MaterialTheme.typography.titleLarge)
                if (apps.isEmpty()) {
                    Text("No registered students yet.", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                } else {
                    apps.forEach { app ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.8.dp, ext.divider),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(app.applicantName.ifBlank { "Student" }, style = MaterialTheme.typography.titleSmall)
                                    Text(app.status.replace('_', ' '), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                }
                                Text("${app.programme} · Batch ${app.graduationYear} · CGPA: ${app.cgpa.ifBlank { "N/A" }}", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(
                                        "shortlisted" to "Shortlist",
                                        "interview_scheduled" to "Schedule Interview",
                                        "selected" to "Select",
                                        "rejected" to "Reject",
                                    ).forEach { (statusKey, label) ->
                                        item {
                                            OutlinedButton(onClick = {
                                                onReviewDriveApplicant(
                                                    drive.id,
                                                    app,
                                                    statusKey,
                                                    if (statusKey == "interview_scheduled") drive.scheduleDate.ifBlank { "TBD by Placement Cell" } else "",
                                                    "Campus Placement Cell",
                                                    "Updated by Placement Cell",
                                                )
                                            }) { Text(label) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showCreateDrive) {
        var company by remember { mutableStateOf("") }
        var role by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var website by remember { mutableStateOf("") }
        var eligibility by remember { mutableStateOf("") }
        var pkg by remember { mutableStateOf("") }
        var schedule by remember { mutableStateOf("") }
        var deadline by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDrive = false },
            title = { Text("Post Campus Placement Drive") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = company, onValueChange = { company = it }, label = { Text("Approved Company Name *") }, singleLine = true)
                    OutlinedTextField(value = role, onValueChange = { role = it }, label = { Text("Role / Position *") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Company & Drive Overview") }, minLines = 2)
                    OutlinedTextField(value = website, onValueChange = { website = it }, label = { Text("Company Website (https://)") }, singleLine = true)
                    OutlinedTextField(value = eligibility, onValueChange = { eligibility = it }, label = { Text("Eligibility Criteria") }, singleLine = true)
                    OutlinedTextField(value = pkg, onValueChange = { pkg = it }, label = { Text("Compensation / Package") }, singleLine = true)
                    OutlinedTextField(value = schedule, onValueChange = { schedule = it }, label = { Text("Interview Schedule Date") }, singleLine = true)
                    OutlinedTextField(value = deadline, onValueChange = { deadline = it }, label = { Text("Registration Deadline") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onPublishPlacementDrive("$company · $role", role, company, desc, website, "", eligibility, pkg, schedule, deadline)
                    showCreateDrive = false
                }) { Text("Publish Drive") }
            },
            dismissButton = { TextButton(onClick = { showCreateDrive = false }) { Text("Cancel") } },
        )
    }
}
