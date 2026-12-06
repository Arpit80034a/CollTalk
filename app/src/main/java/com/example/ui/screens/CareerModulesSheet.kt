package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.model.*
import com.example.ui.components.CollTalkEmptyState
import com.example.ui.components.ThinHairlineDivider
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
    onSwitchModule: (CareerSubModule) -> Unit,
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
    onSendAlumniNetworkingRequest: (alumni: PublicProfileDoc, topic: String, note: String) -> Unit,
    onRespondAlumniNetworkingRequest: (requestId: String, decision: String, note: String) -> Unit,
    onSendMentorshipRequest: (mentor: PublicProfileDoc, topic: String, message: String, preferredSlot: String) -> Unit,
    onRespondMentorshipRequest: (requestId: String, decision: String, responseNote: String) -> Unit,
    onScheduleMentorshipSession: (request: CareerMentorshipRequestDoc, scheduledTimeMs: Long, notes: String, meetingLink: String) -> Unit,
    onUpdateMentorshipSession: (sessionId: String, status: String, notes: String, resources: List<String>) -> Unit,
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
    onToggleSaveCareer: (targetId: String, targetType: String, title: String, subtitle: String) -> Unit,
    onOpenPeerProfile: (String) -> Unit,
    onStartChatWithUser: (String) -> Unit,
    onOpenChatById: (String) -> Unit,
    onShareToChat: (title: String, subtitle: String, type: String, refId: String) -> Unit,
) {
    BackHandler(onBack = onBack)
    var focusOppId by remember(initialOpportunity) { mutableStateOf(initialOpportunity?.id) }
    var focusProjId by remember(initialProject) { mutableStateOf(initialProject?.id) }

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
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
                ThinHairlineDivider()
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (module) {
                CareerSubModule.OPPORTUNITY_ENGINE -> CareerOpportunityEngineView(
                    uiState = uiState,
                    initialOpportunityId = focusOppId,
                    onPublishOpportunity = onPublishOpportunity,
                    onSubmitOpportunityApplication = onSubmitOpportunityApplication,
                    onUpdateApplicationStatus = onUpdateApplicationStatus,
                    onLoadOpportunityApplicants = onLoadOpportunityApplicants,
                    onToggleSave = onToggleSaveCareer,
                    onShareToChat = onShareToChat,
                )

                CareerSubModule.PLACEMENTS -> CareerPlacementsView(
                    uiState = uiState,
                    onPublishPlacementDrive = onPublishPlacementDrive,
                    onRegisterForDrive = onRegisterForDrive,
                    onLoadDriveApplicants = onLoadDriveApplicants,
                    onReviewDriveApplicant = onReviewDriveApplicant,
                )

                CareerSubModule.ALUMNI_NETWORK -> CareerAlumniNetworkView(
                    uiState = uiState,
                    onSendAlumniNetworkingRequest = onSendAlumniNetworkingRequest,
                    onRespondAlumniNetworkingRequest = onRespondAlumniNetworkingRequest,
                    onOpenPeerProfile = onOpenPeerProfile,
                    onStartChatWithUser = onStartChatWithUser,
                )

                CareerSubModule.MENTORSHIP -> CareerMentorshipView(
                    uiState = uiState,
                    onSendMentorshipRequest = onSendMentorshipRequest,
                    onRespondMentorshipRequest = onRespondMentorshipRequest,
                    onScheduleMentorshipSession = onScheduleMentorshipSession,
                    onUpdateMentorshipSession = onUpdateMentorshipSession,
                )

                CareerSubModule.PROJECT_MARKETPLACE -> CareerProjectMarketplaceView(
                    uiState = uiState,
                    initialProjectId = focusProjId,
                    onCreateProject = onCreateProject,
                    onApplyToProject = onApplyToProject,
                    onReviewProjectApplication = onReviewProjectApplication,
                    onLoadProjectWorkspace = onLoadProjectWorkspace,
                    onAddProjectMilestone = onAddProjectMilestone,
                    onToggleProjectMilestone = onToggleProjectMilestone,
                    onAddProjectResource = onAddProjectResource,
                    onPublishProjectUpdate = onPublishProjectUpdate,
                    onToggleSave = onToggleSaveCareer,
                    onOpenChatById = onOpenChatById,
                    onShareToChat = onShareToChat,
                )

                CareerSubModule.SPONSOR_MARKETPLACE -> CareerSponsorMarketplaceView(
                    uiState = uiState,
                    onSubmitClubProposal = onSubmitClubProposal,
                    onUpdateProposalStatus = onUpdateProposalStatus,
                    onStartChatWithUser = onStartChatWithUser,
                )

                CareerSubModule.CAREER_SEARCH -> CareerHubSearchView(
                    uiState = uiState,
                    onOpenModuleWithOpp = { opp ->
                        focusOppId = opp.id
                        onSwitchModule(CareerSubModule.OPPORTUNITY_ENGINE)
                    },
                    onOpenModuleWithProject = { proj ->
                        focusProjId = proj.id
                        onSwitchModule(CareerSubModule.PROJECT_MARKETPLACE)
                    },
                    onOpenModule = onSwitchModule,
                    onOpenPeerProfile = onOpenPeerProfile,
                    onToggleSave = onToggleSaveCareer,
                )

                CareerSubModule.MY_APPLICATIONS -> CareerMyApplicationsAndSavedView(
                    uiState = uiState,
                    onWithdrawOpportunityApplication = { app ->
                        onUpdateApplicationStatus(
                            app.opportunityId,
                            app,
                            CareerApplicationStatus.WITHDRAWN,
                            "Withdrawn by applicant",
                            false,
                        )
                    },
                    onUnsaveCareerItem = { saved ->
                        onToggleSaveCareer(saved.targetId, saved.targetType, saved.titleSnapshot, "")
                    },
                    onOpenOpportunityById = { oppId ->
                        focusOppId = oppId
                        onSwitchModule(CareerSubModule.OPPORTUNITY_ENGINE)
                    },
                    onOpenProjectById = { projId ->
                        focusProjId = projId
                        onSwitchModule(CareerSubModule.PROJECT_MARKETPLACE)
                    },
                )
            }
        }
    }
}

@Composable
private fun CareerMyApplicationsAndSavedView(
    uiState: CollTalkUiState,
    onWithdrawOpportunityApplication: (OpportunityApplicationDoc) -> Unit,
    onUnsaveCareerItem: (SavedCareerContentDoc) -> Unit,
    onOpenOpportunityById: (String) -> Unit,
    onOpenProjectById: (String) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    val savedCareerItems = remember(uiState.savedCareerContent) {
        uiState.savedCareerContent.filter { it.targetType in setOf("opportunity", "project") }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (uiState.myOpportunityApplications.isEmpty() && savedCareerItems.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.BookmarkBorder,
                    title = "No applications or saved listings yet",
                    subtitle = "Apply to verified opportunities or save opportunities and projects to track them across sessions.",
                )
            }
        }

        if (uiState.myOpportunityApplications.isNotEmpty()) {
            item {
                Text(
                    "My Opportunity Applications (${uiState.myOpportunityApplications.size})",
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            items(uiState.myOpportunityApplications, key = { "my_app_${it.opportunityId}_${it.id}" }) { app ->
                val statusEnum = CareerApplicationStatus.fromWire(app.status)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(app.opportunityTitle.ifBlank { app.opportunityId }, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Surface(shape = RoundedCornerShape(6.dp), color = ext.primarySoft) {
                                Text(
                                    statusEnum.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                        if (app.organization.isNotBlank()) {
                            Text(app.organization, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        }
                        if (app.statusHistory.isNotEmpty()) {
                            Text(
                                "History: ${app.statusHistory.joinToString(" → ") { it["status"]?.toString().orEmpty() }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.textSecondary,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onOpenOpportunityById(app.opportunityId) },
                                shape = RoundedCornerShape(8.dp),
                            ) { Text("View Listing") }
                            if (statusEnum in setOf(
                                    CareerApplicationStatus.DRAFT,
                                    CareerApplicationStatus.SUBMITTED,
                                    CareerApplicationStatus.UNDER_REVIEW,
                                    CareerApplicationStatus.SHORTLISTED,
                                )
                            ) {
                                TextButton(onClick = { onWithdrawOpportunityApplication(app) }) {
                                    Text("Withdraw")
                                }
                            }
                        }
                    }
                }
            }
        }

        if (savedCareerItems.isNotEmpty()) {
            item {
                Text("Saved Opportunities & Projects (${savedCareerItems.size})", style = MaterialTheme.typography.titleSmall)
            }
            items(savedCareerItems, key = { "saved_${it.id}" }) { saved ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(saved.titleSnapshot.ifBlank { saved.targetId }, style = MaterialTheme.typography.titleSmall)
                            Text(
                                saved.targetType.replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(onClick = { onUnsaveCareerItem(saved) }) {
                            Icon(Icons.Rounded.Bookmark, contentDescription = "Remove saved item", tint = MaterialTheme.colorScheme.primary)
                        }
                        TextButton(
                            onClick = {
                                if (saved.targetType == "project") onOpenProjectById(saved.targetId)
                                else onOpenOpportunityById(saved.targetId)
                            },
                        ) { Text("Open") }
                    }
                }
            }
        }
    }
}
