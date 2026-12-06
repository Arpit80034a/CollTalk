package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.CampusDomainEngine
import com.example.data.model.InstitutionDoc
import com.example.data.model.InstitutionHierarchySelection
import com.example.ui.components.CollTalkEmptyState
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstitutionDiscoveryAndVerificationScreen(
    uiState: CollTalkUiState,
    onBack: () -> Unit,
    onSelectInstitutionForHierarchy: (String) -> Unit,
    onSaveSelectedInstitution: (InstitutionHierarchySelection) -> Unit,
    onSubmitInstitutionAdditionRequest: (
        country: String,
        institutionName: String,
        city: String,
        officialDomain: String,
        website: String,
        notes: String,
    ) -> Unit,
    onSubmitVerificationRequest: (
        institutionId: String,
        institutionName: String,
        requestedRole: String,
        verificationMethod: String,
        institutionalEmail: String,
        enrollmentId: String,
        department: String,
        programme: String,
        academicBatch: String,
        documentUri: Uri?,
        note: String,
    ) -> Unit,
    onInstantEmailVerify: (institutionId: String, requestedRole: String) -> Unit,
) {
    BackHandler(onBack = onBack)
    val ext = LocalCollTalkColors.current

    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCountry by remember { mutableStateOf("All") }
    var selectedInstitution by remember { mutableStateOf<InstitutionDoc?>(null) }
    var campusInput by remember { mutableStateOf("") }
    var facultyInput by remember { mutableStateOf(uiState.profile.faculty) }
    var departmentInput by remember { mutableStateOf(uiState.profile.department) }
    var programmeInput by remember { mutableStateOf(uiState.profile.programme) }
    var batchInput by remember { mutableStateOf(uiState.profile.graduationYear) }
    var showAddRequestForm by remember { mutableStateOf(false) }

    // Addition request fields
    var reqCountry by remember { mutableStateOf("") }
    var reqInstName by remember { mutableStateOf("") }
    var reqCity by remember { mutableStateOf("") }
    var reqDomain by remember { mutableStateOf("") }
    var reqWebsite by remember { mutableStateOf("") }
    var reqNotes by remember { mutableStateOf("") }

    // Verification form fields
    var verifyMethod by remember { mutableStateOf("institutional_email") }
    var requestedRole by remember { mutableStateOf("College Student") }
    var instEmail by remember {
        mutableStateOf(
            runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.email.orEmpty() }
                .getOrDefault(""),
        )
    }
    var enrollmentId by remember { mutableStateOf("") }
    var verifyNote by remember { mutableStateOf("") }
    var proofDocUri by remember { mutableStateOf<Uri?>(null) }

    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) proofDocUri = uri
    }

    val countries = remember(uiState.institutions) {
        listOf("All") + uiState.institutions.map { it.country }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val filteredInstitutions = remember(uiState.institutions, searchQuery, selectedCountry) {
        val q = searchQuery.trim().lowercase()
        uiState.institutions.filter { inst ->
            val matchesCountry = selectedCountry == "All" || inst.country.equals(selectedCountry, ignoreCase = true)
            val matchesQuery = q.isBlank() ||
                inst.name.lowercase().contains(q) ||
                inst.shortName.lowercase().contains(q) ||
                inst.city.lowercase().contains(q) ||
                inst.country.lowercase().contains(q)
            matchesCountry && matchesQuery
        }
    }

    val verifiedRoles = listOf(
        "College Student",
        "Faculty or Researcher",
        "Alumni",
        "Institution Representative",
        "Placement Cell",
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Institution & Verification") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("institution_dir_back")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Select Institution") },
                    modifier = Modifier.testTag("tab_select_institution"),
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Verify Membership") },
                    modifier = Modifier.testTag("tab_verify_membership"),
                )
            }

            if (selectedTab == 0) {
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
                                text = "Hierarchy: Country › Institution › Campus › Faculty › Department › Programme › Batch. " +
                                    "Selecting an institution does not prove membership until verified.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = { Text("Search institutions by name, city, or country") },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("institution_search_input"),
                        )
                    }

                    if (countries.size > 1) {
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(countries) { country ->
                                    FilterChip(
                                        selected = selectedCountry == country,
                                        onClick = { selectedCountry = country },
                                        label = { Text(country) },
                                    )
                                }
                            }
                        }
                    }

                    if (filteredInstitutions.isEmpty()) {
                        item {
                            CollTalkEmptyState(
                                icon = Icons.Outlined.AccountBalance,
                                title = "No matching institutions found",
                                subtitle = "Submit an institution addition request below. Institutions are reviewed before verification.",
                                testTag = "institutions_empty_state",
                            )
                        }
                    } else {
                        items(filteredInstitutions, key = { it.id }) { inst ->
                            val isChosen = selectedInstitution?.id == inst.id
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isChosen) ext.primarySoft else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    if (isChosen) 1.5.dp else 0.8.dp,
                                    if (isChosen) MaterialTheme.colorScheme.primary else ext.divider,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedInstitution = inst
                                        onSelectInstitutionForHierarchy(inst.id)
                                    }
                                    .testTag("institution_item_${inst.id}"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = inst.name,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    )
                                    Text(
                                        text = listOf(inst.city, inst.country, inst.type)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.textSecondary,
                                    )
                                    if (inst.verifiedDomains.isNotEmpty()) {
                                        Text(
                                            text = "Authorized domains: ${inst.verifiedDomains.joinToString(", ")}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Hierarchy fields for selected institution
                    selectedInstitution?.let { inst ->
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, ext.divider),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = "Academic Placement · ${inst.name}",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    )
                                    if (uiState.institutionCampuses.isNotEmpty()) {
                                        Text("Approved Campuses", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            items(uiState.institutionCampuses) { node ->
                                                FilterChip(
                                                    selected = campusInput == node.name,
                                                    onClick = { campusInput = node.name },
                                                    label = { Text(node.name) },
                                                )
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = campusInput,
                                        onValueChange = { campusInput = it },
                                        label = { Text("Campus") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    if (uiState.institutionFaculties.isNotEmpty()) {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            items(uiState.institutionFaculties) { node ->
                                                FilterChip(
                                                    selected = facultyInput == node.name,
                                                    onClick = { facultyInput = node.name },
                                                    label = { Text(node.name) },
                                                )
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = facultyInput,
                                        onValueChange = { facultyInput = it },
                                        label = { Text("Faculty / School") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    if (uiState.institutionDepartments.isNotEmpty()) {
                                        Text("Approved Departments", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            items(uiState.institutionDepartments) { node ->
                                                FilterChip(
                                                    selected = departmentInput == node.name,
                                                    onClick = { departmentInput = node.name },
                                                    label = { Text(node.name) },
                                                )
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = departmentInput,
                                        onValueChange = { departmentInput = it },
                                        label = { Text("Department") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    if (uiState.institutionProgrammes.isNotEmpty()) {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            items(uiState.institutionProgrammes) { node ->
                                                FilterChip(
                                                    selected = programmeInput == node.name,
                                                    onClick = { programmeInput = node.name },
                                                    label = { Text(node.name) },
                                                )
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = programmeInput,
                                        onValueChange = { programmeInput = it },
                                        label = { Text("Programme / Degree") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    OutlinedTextField(
                                        value = batchInput,
                                        onValueChange = { batchInput = it },
                                        label = { Text("Academic Batch / Graduation Year") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                onSaveSelectedInstitution(
                                                    InstitutionHierarchySelection(
                                                        country = inst.country,
                                                        institutionId = inst.id,
                                                        institutionName = inst.name,
                                                        campus = campusInput,
                                                        faculty = facultyInput,
                                                        department = departmentInput,
                                                        programme = programmeInput,
                                                        academicBatch = batchInput,
                                                    ),
                                                )
                                            },
                                            modifier = Modifier.weight(1f).testTag("save_institution_selection_button"),
                                        ) {
                                            Text("Save Preference")
                                        }
                                        Button(
                                            onClick = { selectedTab = 1 },
                                            modifier = Modifier.weight(1f).testTag("proceed_to_verify_button"),
                                        ) {
                                            Text("Verify Now")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Request adding an unlisted institution
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.8.dp, ext.divider),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { showAddRequestForm = !showAddRequestForm },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Institution not listed?",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        )
                                        Text(
                                            "Submit an addition request for administrator review.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ext.textSecondary,
                                        )
                                    }
                                    Icon(
                                        if (showAddRequestForm) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                        contentDescription = "Toggle addition request form",
                                    )
                                }

                                if (showAddRequestForm) {
                                    OutlinedTextField(
                                        value = reqCountry,
                                        onValueChange = { reqCountry = it },
                                        label = { Text("Country *") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("inst_add_country"),
                                    )
                                    OutlinedTextField(
                                        value = reqInstName,
                                        onValueChange = { reqInstName = it },
                                        label = { Text("Official Institution Name *") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("inst_add_name"),
                                    )
                                    OutlinedTextField(
                                        value = reqCity,
                                        onValueChange = { reqCity = it },
                                        label = { Text("City / Region") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    OutlinedTextField(
                                        value = reqDomain,
                                        onValueChange = { reqDomain = it },
                                        label = { Text("Official Email Domain (e.g. university.edu)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    OutlinedTextField(
                                        value = reqWebsite,
                                        onValueChange = { reqWebsite = it },
                                        label = { Text("Official Website URL") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    OutlinedTextField(
                                        value = reqNotes,
                                        onValueChange = { reqNotes = it },
                                        label = { Text("Notes for review team") },
                                        maxLines = 3,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Button(
                                        onClick = {
                                            onSubmitInstitutionAdditionRequest(
                                                reqCountry,
                                                reqInstName,
                                                reqCity,
                                                reqDomain,
                                                reqWebsite,
                                                reqNotes,
                                            )
                                            reqCountry = ""
                                            reqInstName = ""
                                            reqCity = ""
                                            reqDomain = ""
                                            reqWebsite = ""
                                            reqNotes = ""
                                            showAddRequestForm = false
                                        },
                                        enabled = reqCountry.trim().length >= 2 && reqInstName.trim().length >= 3,
                                        modifier = Modifier.fillMaxWidth().testTag("submit_inst_add_request_button"),
                                    ) {
                                        Text("Submit Institution Request")
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // TAB 2: INSTITUTIONAL VERIFICATION
                val targetInst = selectedInstitution ?: uiState.institutions.firstOrNull {
                    it.id == uiState.profile.verifiedInstitutionId ||
                        it.name.equals(uiState.profile.institution, ignoreCase = true)
                }
                val domainMatches = targetInst != null &&
                    CampusDomainEngine.matchesInstitutionDomain(instEmail, targetInst.verifiedDomains)

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.8.dp, ext.divider),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "Target Institution: ${targetInst?.name ?: "Select an institution in Tab 1 first"}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                )
                                Text(
                                    text = "Choose Verification Method",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ext.textSecondary,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = verifyMethod == "institutional_email",
                                        onClick = { verifyMethod = "institutional_email" },
                                        label = { Text("Institutional Email") },
                                    )
                                    FilterChip(
                                        selected = verifyMethod == "document_review",
                                        onClick = { verifyMethod = "document_review" },
                                        label = { Text("Document Review") },
                                    )
                                }

                                Text(
                                    text = "Requested Role",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ext.textSecondary,
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(verifiedRoles) { role ->
                                        FilterChip(
                                            selected = requestedRole == role,
                                            onClick = { requestedRole = role },
                                            label = { Text(role) },
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = instEmail,
                                    onValueChange = { instEmail = it },
                                    label = { Text("Institutional Email Address *") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("verify_email_input"),
                                )

                                if (verifyMethod == "institutional_email" && targetInst != null) {
                                    val canInstant = domainMatches && CampusDomainEngine.canUseInstantEmailVerification(requestedRole)
                                    Text(
                                        text = when {
                                            canInstant -> "Domain matches ${targetInst.name}. Eligible for verified email domain check."
                                            !CampusDomainEngine.canUseInstantEmailVerification(requestedRole) ->
                                                "$requestedRole requires authorized manual approval by CollTalk or your institution."
                                            else -> "Email domain does not match listed domains (${targetInst.verifiedDomains.joinToString(", ").ifBlank { "none configured" }}). Submit for manual review."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (canInstant) MaterialTheme.colorScheme.primary else ext.textSecondary,
                                    )
                                    if (canInstant) {
                                        Button(
                                            onClick = { onInstantEmailVerify(targetInst.id, requestedRole) },
                                            modifier = Modifier.fillMaxWidth().testTag("instant_email_verify_button"),
                                        ) {
                                            Text("Verify via Institutional Email")
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = enrollmentId,
                                    onValueChange = { enrollmentId = it },
                                    label = { Text("Enrollment / Employee / Alumni ID") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )

                                if (verifyMethod == "document_review") {
                                    OutlinedButton(
                                        onClick = {
                                            documentPicker.launch(arrayOf("application/pdf", "image/jpeg", "image/png", "image/webp"))
                                        },
                                        modifier = Modifier.fillMaxWidth().testTag("pick_verification_doc_button"),
                                    ) {
                                        Icon(Icons.Outlined.UploadFile, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            if (proofDocUri != null) "Proof Document Attached (Private)" else "Attach ID Card / Official Proof (PDF or Image)",
                                        )
                                    }
                                    Text(
                                        text = "Uploaded documents are stored privately and readable only by you and authorized verification reviewers.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.textSecondary,
                                    )
                                }

                                OutlinedTextField(
                                    value = verifyNote,
                                    onValueChange = { verifyNote = it },
                                    label = { Text("Additional details for reviewer") },
                                    maxLines = 2,
                                    modifier = Modifier.fillMaxWidth(),
                                )

                                Button(
                                    onClick = {
                                        val inst = targetInst ?: return@Button
                                        onSubmitVerificationRequest(
                                            inst.id,
                                            inst.name,
                                            requestedRole,
                                            verifyMethod,
                                            instEmail,
                                            enrollmentId,
                                            departmentInput,
                                            programmeInput,
                                            batchInput,
                                            proofDocUri,
                                            verifyNote,
                                        )
                                        proofDocUri = null
                                        verifyNote = ""
                                    },
                                    enabled = targetInst != null && instEmail.contains("@"),
                                    modifier = Modifier.fillMaxWidth().testTag("submit_verification_request_button"),
                                ) {
                                    Text("Submit Verification Request")
                                }
                            }
                        }
                    }

                    // My verification request history
                    item {
                        Text(
                            text = "Your Verification Requests",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        )
                    }

                    if (uiState.myVerificationRequests.isEmpty()) {
                        item {
                            Text(
                                text = "No verification requests submitted yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.textSecondary,
                            )
                        }
                    } else {
                        items(uiState.myVerificationRequests, key = { it.id }) { req ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(0.8.dp, ext.divider),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            req.institutionName.ifBlank { req.requestedInstitutionId },
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            req.status.replace('_', ' ').replaceFirstChar { it.uppercase() },
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    Text(
                                        "${req.requestedRole} · ${req.institutionalEmail}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.textSecondary,
                                    )
                                    if (req.reviewNote.isNotBlank()) {
                                        Text(
                                            "Reviewer note: ${req.reviewNote}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.textSecondary,
                                        )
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
