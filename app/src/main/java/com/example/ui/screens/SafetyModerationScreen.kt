package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ModerationReportDoc
import com.example.data.model.ReportPriority
import com.example.data.model.ReportTargetType
import com.example.ui.components.ThinHairlineDivider
import com.example.ui.theme.BrandSecondaryTeal
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.SafetyModerationViewModel

private val REPORT_CATEGORIES = listOf(
    "Harassment or Bullying",
    "Scam / Paid Internship Fraud",
    "Impersonation",
    "Hate Speech or Threats",
    "Child Safety / Exploitation",
    "Self-Harm or Urgent Harm",
    "Spam or Off-Topic",
    "Academic Misconduct / Privacy",
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SafetyModerationScreen(
    viewModel: SafetyModerationViewModel,
    currentInstitutionId: String,
    blockedCount: Int,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ext = LocalCollTalkColors.current

    val tabs = remember(state.isModerator) {
        if (state.isModerator) listOf("Report", "Appeals", "Standards", "Mod Queue")
        else listOf("Report", "Appeals", "Standards")
    }
    var selectedTab by remember { mutableIntStateOf(0) }

    // Universal 8-type report form state
    var selectedTargetType by remember { mutableStateOf(ReportTargetType.POST) }
    var targetIdInput by remember { mutableStateOf("") }
    var parentTargetIdInput by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(REPORT_CATEGORIES.first()) }
    var reasonInput by remember { mutableStateOf("") }
    var detailsInput by remember { mutableStateOf("") }

    // Appeal form state
    var appealRestrictionId by remember { mutableStateOf("") }
    var appealReason by remember { mutableStateOf("") }

    // Moderator action dialog state
    var activeModReport by remember { mutableStateOf<ModerationReportDoc?>(null) }
    var modActionNote by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.background)) {
                TopAppBar(
                    title = { Text("Safety, Moderation & Legal", fontWeight = FontWeight.SemiBold) },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("safety_center_back")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
                TabRow(selectedTabIndex = selectedTab.coerceAtMost(tabs.lastIndex)) {
                    tabs.forEachIndexed { idx, title ->
                        Tab(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            text = { Text(title, maxLines = 1) },
                            modifier = Modifier.testTag("safety_tab_${title.lowercase().replace(" ", "_")}")
                        )
                    }
                }
                ThinHairlineDivider()
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (state.statusMessage != null) {
                item {
                    Surface(color = BrandSecondaryTeal.copy(alpha = 0.12f), shape = RoundedCornerShape(12.dp)) {
                        Text(
                            text = state.statusMessage.orEmpty(),
                            color = BrandSecondaryTeal,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.fillMaxWidth().padding(12.dp)
                        )
                    }
                }
            }
            if (state.errorMessage != null) {
                item {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                        Text(
                            text = state.errorMessage.orEmpty(),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.fillMaxWidth().padding(12.dp)
                        )
                    }
                }
            }

            when (selectedTab) {
                // TAB 0: Universal 8-Type Report Form
                0 -> {
                    item {
                        SafetyInfoCard(
                            title = "Report Abuse or Policy Violations",
                            subtitle = "Every report is triaged by priority and reviewed by authorized human moderators. Automated checks assist triage only and never replace human review. Your identity as a reporter is strictly protected."
                        ) {
                            Text("What are you reporting?", style = MaterialTheme.typography.labelLarge)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ReportTargetType.entries.forEach { type ->
                                    FilterChip(
                                        selected = selectedTargetType == type,
                                        onClick = { selectedTargetType = type },
                                        label = { Text(type.label) },
                                        modifier = Modifier.testTag("report_target_${type.wireValue}")
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = targetIdInput,
                                onValueChange = { targetIdInput = it.take(128) },
                                label = { Text("${selectedTargetType.label} ID or @username") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("report_target_id_input")
                            )

                            if (selectedTargetType == ReportTargetType.MESSAGE || selectedTargetType == ReportTargetType.COMMENT) {
                                OutlinedTextField(
                                    value = parentTargetIdInput,
                                    onValueChange = { parentTargetIdInput = it.take(128) },
                                    label = {
                                        Text(
                                            if (selectedTargetType == ReportTargetType.MESSAGE) "Conversation ID (optional)"
                                            else "Post ID (optional)"
                                        )
                                    },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Text("Violation Category", style = MaterialTheme.typography.labelLarge)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                REPORT_CATEGORIES.forEach { cat ->
                                    FilterChip(
                                        selected = selectedCategory == cat,
                                        onClick = { selectedCategory = cat },
                                        label = { Text(cat) }
                                    )
                                }
                            }

                            val previewPriority = ReportPriority.classify(
                                category = selectedCategory,
                                reason = reasonInput,
                                details = detailsInput,
                                targetType = selectedTargetType,
                            )
                            Text(
                                text = "Estimated triage priority: ${previewPriority.label} · ${previewPriority.targetSla}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (previewPriority == ReportPriority.CRITICAL) MaterialTheme.colorScheme.error else BrandSecondaryTeal
                            )

                            OutlinedTextField(
                                value = reasonInput,
                                onValueChange = { reasonInput = it.take(400) },
                                label = { Text("Summary reason (required)") },
                                minLines = 2,
                                modifier = Modifier.fillMaxWidth().testTag("report_reason_input")
                            )

                            OutlinedTextField(
                                value = detailsInput,
                                onValueChange = { detailsInput = it.take(800) },
                                label = { Text("Additional context (optional)") },
                                minLines = 2,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Button(
                                onClick = {
                                    viewModel.submitReport(
                                        targetType = selectedTargetType,
                                        targetId = targetIdInput,
                                        parentTargetId = parentTargetIdInput,
                                        institutionId = currentInstitutionId,
                                        category = selectedCategory,
                                        reason = reasonInput,
                                        details = detailsInput,
                                    )
                                    targetIdInput = ""
                                    parentTargetIdInput = ""
                                    reasonInput = ""
                                    detailsInput = ""
                                },
                                enabled = !state.isBusy && targetIdInput.isNotBlank() && reasonInput.trim().length >= 3,
                                modifier = Modifier.fillMaxWidth().testTag("submit_safety_report_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Outlined.Flag, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Submit Confidential Report")
                            }
                        }
                    }

                    item {
                        SafetyInfoCard(
                            title = "Blocked Accounts ($blockedCount)",
                            subtitle = "Blocking a user immediately cuts off direct messages, hides their posts/stories, and removes them from your discovery results. You can block or unblock any user from their profile."
                        ) {}
                    }
                }

                // TAB 1: Restrictions & Appeals
                1 -> {
                    item {
                        SafetyInfoCard(
                            title = "Account Standing & Restrictions",
                            subtitle = "Account suspension or feature restrictions are reversible enforcement actions subject to human appeal — they are never treated as permanent account deletion."
                        ) {
                            if (state.myRestrictions.isEmpty()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = BrandSecondaryTeal)
                                    Text("Your account has no active restrictions.", style = MaterialTheme.typography.bodyMedium)
                                }
                            } else {
                                state.myRestrictions.forEach { r ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                                    ) {
                                        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text("${r.type} · ${r.status.uppercase()}", fontWeight = FontWeight.SemiBold)
                                            Text(r.reason, style = MaterialTheme.typography.bodySmall)
                                            TextButton(onClick = { appealRestrictionId = r.id }) {
                                                Text("Select for Appeal")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        SafetyInfoCard(
                            title = "Submit a Moderation Appeal",
                            subtitle = "If you believe a content removal or restriction was made in error, submit an explanation below for human moderator review."
                        ) {
                            OutlinedTextField(
                                value = appealRestrictionId,
                                onValueChange = { appealRestrictionId = it.take(128) },
                                label = { Text("Restriction or Action ID (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = appealReason,
                                onValueChange = { appealReason = it.take(1500) },
                                label = { Text("Explain why this decision should be reconsidered (min 10 chars)") },
                                minLines = 3,
                                modifier = Modifier.fillMaxWidth().testTag("appeal_reason_input")
                            )
                            Button(
                                onClick = {
                                    viewModel.submitAppeal(
                                        restrictionId = appealRestrictionId,
                                        targetType = "account",
                                        targetId = "",
                                        reason = appealReason,
                                    )
                                    appealRestrictionId = ""
                                    appealReason = ""
                                },
                                enabled = !state.isBusy && appealReason.trim().length >= 10,
                                modifier = Modifier.fillMaxWidth().testTag("submit_appeal_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Submit Appeal for Human Review")
                            }
                        }
                    }

                    if (state.myAppeals.isNotEmpty()) {
                        items(state.myAppeals, key = { it.id }) { appeal ->
                            SafetyInfoCard(
                                title = "Appeal · ${appeal.status.uppercase()}",
                                subtitle = appeal.reason
                            ) {
                                if (appeal.reviewerNote.isNotBlank()) {
                                    Text(
                                        "Moderator Note: ${appeal.reviewerNote}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = BrandSecondaryTeal
                                    )
                                }
                            }
                        }
                    }
                }

                // TAB 2: Prohibited Content, Encryption Accuracy, Child Safety & Legal Docs
                2 -> {
                    item {
                        SafetyInfoCard(
                            title = "Prohibited Content & Zero-Tolerance Rules",
                            subtitle = "CollTalk enforces strict academic community standards:"
                        ) {
                            val rules = listOf(
                                "Zero tolerance for Child Sexual Abuse Material (CSAM) or child exploitation — immediate removal, permanent ban, and NCMEC/legal reporting.",
                                "No harassment, stalking, hate speech, doxxing, or threats of violence.",
                                "No fraudulent internships, fee-demanding job scams, or fake institutional impersonation.",
                                "No non-consensual sharing of private messages, verification documents, or personal data.",
                                "Human moderators review reports and appeals; automated signals only assist triage."
                            )
                            rules.forEach { bullet ->
                                Text("• $bullet", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                            }
                        }
                    }

                    item {
                        SafetyInfoCard(
                            title = "Encryption & Data Protection Accuracy",
                            subtitle = "All CollTalk traffic is protected in transit with HTTPS/TLS and encrypted at rest on Google Cloud / Firebase infrastructure with server-side Firestore and Storage authorization rules. Messages are NOT end-to-end encrypted (E2EE) in this release so moderation, abuse review, and multi-device sync operate reliably."
                        ) {}
                    }

                    item {
                        SafetyInfoCard(
                            title = "Child Safety & 18+ Eligibility Lock",
                            subtitle = "CollTalk is currently restricted to adult higher-education users (18+). The planned School Bridge programme remains permanently disabled in production until dedicated parental consent and minor-safety controls are independently audited."
                        ) {}
                    }

                    item {
                        SafetyInfoCard(
                            title = "Published Legal & Support Documentation",
                            subtitle = "Accessible via CollTalk Firebase Hosting (/legal/) and bundled repository policies:"
                        ) {
                            listOf(
                                "Privacy Policy · /legal/privacy-policy.html",
                                "Terms of Service · /legal/terms-of-service.html",
                                "Community Guidelines · /legal/community-guidelines.html",
                                "Data Retention Policy · /legal/data-retention.html",
                                "Child Safety Standards · /legal/child-safety.html",
                                "Account Deletion Portal · /legal/account-deletion.html",
                                "Support & Safety Contact · arpitsuman17@gmail.com"
                            ).forEach { doc ->
                                Text("• $doc", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                            }
                        }
                    }
                }

                // TAB 3: Human Moderator Queue (STRICTLY gated by server-verified moderator/admin claim)
                3 -> {
                    if (!state.isModerator) {
                        item {
                            SafetyInfoCard(
                                title = "Authorized Moderators Only",
                                subtitle = "Moderator queue access requires verified Firebase Auth custom claims."
                            ) {}
                        }
                    } else {
                        item {
                            Text(
                                "Open & Recent Reports (${state.moderatorReports.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (state.moderatorReports.isEmpty()) {
                            item {
                                Text("No moderation reports in queue.", color = ext.textSecondary)
                            }
                        } else {
                            items(state.moderatorReports, key = { it.id }) { report ->
                                SafetyInfoCard(
                                    title = "[${report.priority.uppercase()}] ${report.targetType} · ${report.status}",
                                    subtitle = "${report.category}: ${report.reason}"
                                ) {
                                    Text(
                                        "Target ID: ${report.targetId}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.textSecondary
                                    )
                                    if (report.details.isNotBlank()) {
                                        Text(report.details, style = MaterialTheme.typography.bodySmall)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = {
                                            activeModReport = report
                                            modActionNote = report.moderatorNote
                                        }) {
                                            Text("Review & Act")
                                        }
                                    }
                                }
                            }
                        }

                        if (state.moderatorAppeals.isNotEmpty()) {
                            item {
                                Text(
                                    "Moderation Appeals (${state.moderatorAppeals.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            items(state.moderatorAppeals, key = { it.id }) { appeal ->
                                SafetyInfoCard(
                                    title = "Appeal (${appeal.status.uppercase()}) · ${appeal.targetType}",
                                    subtitle = appeal.reason
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = {
                                            viewModel.resolveAppeal(appeal.id, "upheld", "Decision upheld after human review.")
                                        }) { Text("Uphold") }
                                        Button(onClick = {
                                            viewModel.resolveAppeal(appeal.id, "overturned", "Restriction lifted after human review.")
                                        }) { Text("Overturn & Restore") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val reportToAct = activeModReport
    if (reportToAct != null) {
        AlertDialog(
            onDismissRequest = { activeModReport = null },
            title = { Text("Moderate ${reportToAct.targetType}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(reportToAct.reason, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = modActionNote,
                        onValueChange = { modActionNote = it.take(500) },
                        label = { Text("Moderator note (logged in auditLogs)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = {
                            viewModel.resolveReport(reportToAct.id, "resolved", "hide_content", modActionNote)
                            activeModReport = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Resolve & Hide Content") }
                    OutlinedButton(
                        onClick = {
                            viewModel.resolveReport(reportToAct.id, "resolved", "suspend_user", modActionNote)
                            activeModReport = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Suspend User (Reversible)") }
                    TextButton(
                        onClick = {
                            viewModel.resolveReport(reportToAct.id, "dismissed", "none", modActionNote)
                            activeModReport = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Dismiss Report") }
                }
            },
            dismissButton = {
                TextButton(onClick = { activeModReport = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SafetyInfoCard(
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val ext = LocalCollTalkColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.divider)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
            }
            content()
        }
    }
}
