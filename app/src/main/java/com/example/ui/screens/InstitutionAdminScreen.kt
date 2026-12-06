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
import com.example.ui.components.CollTalkEmptyState
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState

/**
 * Permission-controlled Institution Administration Console.
 * UI strictly blocks unauthorized accounts AND every mutation is independently
 * enforced by Firestore Security Rules and Cloud Functions (`institutionAdminReviewMember`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstitutionAdminScreen(
    uiState: CollTalkUiState,
    onBack: () -> Unit,
    onCreateHierarchyNode: (subcollection: String, name: String, code: String) -> Unit,
    onReviewVerification: (targetUid: String, requestId: String, decision: String, approvedRole: String, reason: String) -> Unit,
    onRevokeMember: (targetUid: String, reason: String) -> Unit,
    onPublishAnnouncement: (
        headline: String,
        body: String,
        category: String,
        audience: String,
        priority: String,
        visibility: String,
        pinned: Boolean,
        expiryDays: Int?,
        attachmentUri: Uri?,
    ) -> Unit,
    onTogglePinAnnouncement: (announcementId: String, pinned: Boolean) -> Unit,
    onDeleteAnnouncement: (announcementId: String) -> Unit,
    onCreateOfficialChannel: (title: String, description: String) -> Unit,
    onApproveOrRejectClub: (clubId: String, approve: Boolean) -> Unit,
    onResolveReport: (reportId: String, status: String, note: String) -> Unit,
) {
    BackHandler(onBack = onBack)
    val ext = LocalCollTalkColors.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Institution Administration")
                        Text(
                            text = uiState.profile.institution.ifBlank { uiState.profile.verifiedInstitutionId },
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.textSecondary,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("institution_admin_back")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        if (!uiState.isInstitutionAdmin) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                CollTalkEmptyState(
                    icon = Icons.Outlined.GppBad,
                    title = "Authorized Representative Required",
                    subtitle = "Only verified Institution Representatives for this institution can access administration tools.",
                    testTag = "institution_admin_denied_state",
                )
            }
            return@Scaffold
        }

        var selectedTab by remember { mutableIntStateOf(0) }
        val tabs = listOf("Verifications", "Hierarchy", "Official News", "Clubs", "Reports")

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
        ) {
            PrimaryScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(label) },
                        modifier = Modifier.testTag("admin_tab_${label.lowercase().replace(' ', '_')}"),
                    )
                }
            }

            when (selectedTab) {
                0 -> AdminVerificationsTab(
                    uiState = uiState,
                    onReviewVerification = onReviewVerification,
                    onRevokeMember = onRevokeMember,
                )
                1 -> AdminHierarchyTab(
                    uiState = uiState,
                    onCreateHierarchyNode = onCreateHierarchyNode,
                )
                2 -> AdminOfficialNewsAndChannelsTab(
                    uiState = uiState,
                    onPublishAnnouncement = onPublishAnnouncement,
                    onTogglePinAnnouncement = onTogglePinAnnouncement,
                    onDeleteAnnouncement = onDeleteAnnouncement,
                    onCreateOfficialChannel = onCreateOfficialChannel,
                )
                3 -> AdminClubsTab(
                    uiState = uiState,
                    onApproveOrRejectClub = onApproveOrRejectClub,
                )
                else -> AdminReportsTab(
                    uiState = uiState,
                    onResolveReport = onResolveReport,
                )
            }
        }
    }
}

@Composable
private fun AdminVerificationsTab(
    uiState: CollTalkUiState,
    onReviewVerification: (String, String, String, String, String) -> Unit,
    onRevokeMember: (String, String) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    val pending = uiState.institutionVerificationRequests.filter { it.status == "pending_review" }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                "Pending Verification Requests (${pending.size})",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
        }
        if (pending.isEmpty()) {
            item {
                Text(
                    "No pending verification requests for your institution.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textSecondary,
                )
            }
        } else {
            items(pending, key = { it.id }) { req ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            req.requesterName.ifBlank { req.userId },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        )
                        Text(
                            "${req.requestedRole} · ${req.institutionalEmail}",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary,
                        )
                        if (req.enrollmentId.isNotBlank() || req.department.isNotBlank()) {
                            Text(
                                listOf("ID: ${req.enrollmentId}", req.department, req.programme)
                                    .filter { it.isNotBlank() && it != "ID: " }
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.textSecondary,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    onReviewVerification(req.userId, req.id, "approved", req.requestedRole, "Approved by Institution Admin")
                                },
                                modifier = Modifier.weight(1f).testTag("admin_approve_vr_${req.id}"),
                            ) {
                                Text("Approve")
                            }
                            OutlinedButton(
                                onClick = {
                                    onReviewVerification(req.userId, req.id, "rejected", req.requestedRole, "Could not verify institutional proof")
                                },
                                modifier = Modifier.weight(1f).testTag("admin_reject_vr_${req.id}"),
                            ) {
                                Text("Reject")
                            }
                        }
                    }
                }
            }
        }

        item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
            Text(
                "Verified Institution Members (${uiState.institutionMembers.size})",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
        }
        if (uiState.institutionMembers.isEmpty()) {
            item {
                Text(
                    "Approved institution members will appear here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textSecondary,
                )
            }
        } else {
            items(uiState.institutionMembers, key = { it.uid }) { member ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                member.displayName.ifBlank { member.uid },
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                "${member.role} · ${member.verificationMethod}",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.textSecondary,
                            )
                        }
                        if (member.uid != uiState.currentUid) {
                            TextButton(
                                onClick = { onRevokeMember(member.uid, "Membership revoked by Institution Representative") },
                                modifier = Modifier.testTag("admin_revoke_member_${member.uid}"),
                            ) {
                                Text("Revoke", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminHierarchyTab(
    uiState: CollTalkUiState,
    onCreateHierarchyNode: (String, String, String) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    var level by remember { mutableStateOf("departments") }
    var nodeName by remember { mutableStateOf("") }
    var nodeCode by remember { mutableStateOf("") }
    val levels = listOf(
        "campuses" to "Campus",
        "faculties" to "Faculty",
        "departments" to "Department",
        "programmes" to "Programme",
        "batches" to "Academic Batch",
    )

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
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Create Approved Academic Structure",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(levels) { (key, label) ->
                            FilterChip(
                                selected = level == key,
                                onClick = { level = key },
                                label = { Text(label) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = nodeName,
                        onValueChange = { nodeName = it },
                        label = { Text("Official Name (e.g., Department of Computer Science)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_hierarchy_name_input"),
                    )
                    OutlinedTextField(
                        value = nodeCode,
                        onValueChange = { nodeCode = it },
                        label = { Text("Short Code (Optional, e.g., CSE)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            onCreateHierarchyNode(level, nodeName, nodeCode)
                            nodeName = ""
                            nodeCode = ""
                        },
                        enabled = nodeName.trim().length >= 2,
                        modifier = Modifier.fillMaxWidth().testTag("admin_create_hierarchy_button"),
                    ) {
                        Text("Add to Institution Hierarchy")
                    }
                }
            }
        }

        item {
            Text(
                "Approved Departments (${uiState.institutionDepartments.size})",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
        }
        items(uiState.institutionDepartments, key = { it.id }) { dept ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.8.dp, ext.divider),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(dept.name, style = MaterialTheme.typography.bodyMedium)
                    if (dept.code.isNotBlank()) {
                        Text(dept.code, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminOfficialNewsAndChannelsTab(
    uiState: CollTalkUiState,
    onPublishAnnouncement: (String, String, String, String, String, String, Boolean, Int?, Uri?) -> Unit,
    onTogglePinAnnouncement: (String, Boolean) -> Unit,
    onDeleteAnnouncement: (String) -> Unit,
    onCreateOfficialChannel: (String, String) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    var headline by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Academic Notice") }
    var audience by remember { mutableStateOf("All Verified Members") }
    var priority by remember { mutableStateOf("normal") }
    var visibility by remember { mutableStateOf("institution") }
    var pinned by remember { mutableStateOf(false) }
    var expiryDaysText by remember { mutableStateOf("") }
    var attachmentUri by remember { mutableStateOf<Uri?>(null) }

    var channelTitle by remember { mutableStateOf("") }
    var channelDesc by remember { mutableStateOf("") }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) attachmentUri = uri
    }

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
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Publish Official Announcement",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    )
                    OutlinedTextField(
                        value = headline,
                        onValueChange = { headline = it },
                        label = { Text("Title / Headline *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_ann_headline"),
                    )
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        label = { Text("Announcement Body *") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("admin_ann_body"),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("normal", "high", "urgent").forEach { p ->
                            FilterChip(
                                selected = priority == p,
                                onClick = { priority = p },
                                label = { Text(p.replaceFirstChar { it.uppercase() }) },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = visibility == "institution",
                            onClick = { visibility = "institution" },
                            label = { Text("Verified Campus Only") },
                        )
                        FilterChip(
                            selected = visibility == "public",
                            onClick = { visibility = "public" },
                            label = { Text("Public Notice") },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = category,
                            onValueChange = { category = it },
                            label = { Text("Category") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = expiryDaysText,
                            onValueChange = { expiryDaysText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Expires (days)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedTextField(
                        value = audience,
                        onValueChange = { audience = it },
                        label = { Text("Target Audience") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Pin announcement to top", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = pinned, onCheckedChange = { pinned = it })
                    }
                    OutlinedButton(
                        onClick = { filePicker.launch(arrayOf("application/pdf", "image/*")) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.AttachFile, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (attachmentUri != null) "Circular Attachment Ready" else "Attach Official Circular (PDF / Image)")
                    }
                    Button(
                        onClick = {
                            onPublishAnnouncement(
                                headline,
                                body,
                                category,
                                audience,
                                priority,
                                visibility,
                                pinned,
                                expiryDaysText.toIntOrNull(),
                                attachmentUri,
                            )
                            headline = ""
                            body = ""
                            pinned = false
                            expiryDaysText = ""
                            attachmentUri = null
                        },
                        enabled = headline.trim().length >= 3 && body.trim().length >= 3,
                        modifier = Modifier.fillMaxWidth().testTag("admin_publish_announcement_button"),
                    ) {
                        Text("Publish Official Notice")
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.8.dp, ext.divider),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Create Official Broadcast Channel",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                        "Reuses CollTalk's real-time Channels engine — only authorized institutional publishers can broadcast.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary,
                    )
                    OutlinedTextField(
                        value = channelTitle,
                        onValueChange = { channelTitle = it },
                        label = { Text("Channel Title (e.g., Examination Office Official)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_channel_title_input"),
                    )
                    OutlinedTextField(
                        value = channelDesc,
                        onValueChange = { channelDesc = it },
                        label = { Text("Channel Description") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            onCreateOfficialChannel(channelTitle, channelDesc)
                            channelTitle = ""
                            channelDesc = ""
                        },
                        enabled = channelTitle.trim().length >= 2,
                        modifier = Modifier.fillMaxWidth().testTag("admin_create_channel_button"),
                    ) {
                        Text("Create Official Channel")
                    }
                }
            }
        }

        items(uiState.officialAnnouncementDocs, key = { it.id }) { ann ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.8.dp, ext.divider),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(ann.headline, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${ann.category} · ${ann.priority} · ${if (ann.pinned) "Pinned" else "Standard"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.textSecondary,
                        )
                    }
                    IconButton(onClick = { onTogglePinAnnouncement(ann.id, !ann.pinned) }) {
                        Icon(
                            if (ann.pinned) Icons.Outlined.PushPin else Icons.Outlined.OutlinedFlag,
                            contentDescription = "Toggle pin",
                        )
                    }
                    IconButton(onClick = { onDeleteAnnouncement(ann.id) }) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Delete notice", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminClubsTab(
    uiState: CollTalkUiState,
    onApproveOrRejectClub: (String, Boolean) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (uiState.campusClubs.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.OutlinedFlag,
                    title = "No campus clubs yet",
                    subtitle = "Clubs proposed by verified campus members or created by representatives appear here for approval.",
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(club.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            Text(
                                club.approvalStatus.replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(club.description.ifBlank { club.category }, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        if (club.approvalStatus != "approved") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onApproveOrRejectClub(club.id, true) },
                                    modifier = Modifier.weight(1f).testTag("admin_approve_club_${club.id}"),
                                ) { Text("Approve Club") }
                                OutlinedButton(
                                    onClick = { onApproveOrRejectClub(club.id, false) },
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

@Composable
private fun AdminReportsTab(
    uiState: CollTalkUiState,
    onResolveReport: (String, String, String) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (uiState.institutionReports.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.Shield,
                    title = "No open institution reports",
                    subtitle = "Safety or academic content reports scoped to your institution appear here.",
                )
            }
        } else {
            items(uiState.institutionReports, key = { it.id }) { report ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "${report.targetType.replace('_', ' ').replaceFirstChar { it.uppercase() }} · ${report.targetId}",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(report.status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        Text(report.reason, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        if (report.status == "open" || report.status == "reviewing") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onResolveReport(report.id, "resolved", "Resolved by Institution Representative") },
                                    modifier = Modifier.weight(1f),
                                ) { Text("Resolve") }
                                OutlinedButton(
                                    onClick = { onResolveReport(report.id, "dismissed", "Dismissed after review") },
                                    modifier = Modifier.weight(1f),
                                ) { Text("Dismiss") }
                            }
                        }
                    }
                }
            }
        }
    }
}
