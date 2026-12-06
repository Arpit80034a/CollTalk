package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.FeatureFlags
import com.example.data.firebase.FcmTokenManager
import com.example.data.firebase.authStateFlow
import com.example.data.firebase.signOutUser
import com.example.data.model.*
import com.example.data.repository.AiAssistantRepository
import com.example.data.repository.CollTalkRepository
import com.example.ui.components.CollTalkErrorRetryBanner
import com.example.ui.components.CollTalkLogoMark
import com.example.ui.components.CollTalkWordmark
import com.example.ui.components.ThinHairlineDivider
import com.example.ui.screens.*
import com.example.ui.theme.CollTalkTheme
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.ThemePreferences
import com.example.ui.viewmodel.AiAssistantViewModel
import com.example.ui.viewmodel.CollTalkUiState
import com.example.ui.viewmodel.CollTalkViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

sealed interface ActiveOverlay {
    data object None : ActiveOverlay
    data class Conversation(val conversationId: String) : ActiveOverlay
    data class CampusModule(
        val module: CampusSubModule,
        val notice: OfficialNoticeItem? = null,
        val event: CampusEventItem? = null
    ) : ActiveOverlay

    data class CareerModule(
        val module: CareerSubModule,
        val opportunity: OpportunityItem? = null,
        val project: ProjectItem? = null
    ) : ActiveOverlay

    data object AiAssistant : ActiveOverlay
    data object UniversalSearch : ActiveOverlay
    data object ContactsAndDiscovery : ActiveOverlay
    data object AccountSecurity : ActiveOverlay
    data object SafetyModeration : ActiveOverlay
    data object Notifications : ActiveOverlay
    data object AppearanceSettings : ActiveOverlay
    data object EditProfile : ActiveOverlay
    data object PrivacySettings : ActiveOverlay
    data class OtherUserProfile(val targetUid: String) : ActiveOverlay
    data object InstitutionDirectory : ActiveOverlay
    data object InstitutionAdmin : ActiveOverlay
    data object DevDiagnostics : ActiveOverlay
}

@Composable
fun CollTalkRoot(
    pendingProfileDeepLinkHandle: String? = null,
    onDeepLinkConsumed: () -> Unit = {},
    pendingChatDeepLinkId: String? = null,
    onChatDeepLinkConsumed: () -> Unit = {}
) {
    val rootContext = LocalContext.current
    val persistedThemeMode by remember(rootContext) {
        ThemePreferences.observeThemeMode(rootContext)
    }.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)

    val currentUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    val user = currentUser
    if (user == null) {
        CollTalkTheme(themeMode = persistedThemeMode) {
            AuthScreen(onAuthSuccess = {})
        }
        return
    }

    key(user.uid) {
        val context = LocalContext.current
        val rootScope = rememberCoroutineScope()
        // Sync FCM device token for authenticated user
        LaunchedEffect(user.uid) {
            FcmTokenManager.syncCurrentToken(context)
        }

        // Request Android 13+ notification runtime permission gracefully
        val notifLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission()
        ) { _ -> }

        LaunchedEffect(user.uid) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }

        val collTalkViewModel: CollTalkViewModel = viewModel(
            key = user.uid,
            factory = viewModelFactory {
                initializer {
                    val app = checkNotNull(this[APPLICATION_KEY])
                    val db = FirebaseFirestore.getInstance(
                        app.getString(R.string.firestore_database_id)
                    )
                    CollTalkViewModel(
                        repository = CollTalkRepository(db),
                        currentUserId = user.uid,
                        userDisplayName = user.displayName,
                        userEmail = user.email,
                        appContext = app.applicationContext
                    )
                }
            }
        )

        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner, collTalkViewModel) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> collTalkViewModel.setAppForegroundPresence(true)
                    Lifecycle.Event.ON_STOP -> collTalkViewModel.setAppForegroundPresence(false)
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                collTalkViewModel.setAppForegroundPresence(false)
            }
        }

        val aiViewModel: AiAssistantViewModel = viewModel(
            key = "ai_${user.uid}",
            factory = viewModelFactory {
                initializer {
                    val app = checkNotNull(this[APPLICATION_KEY])
                    AiAssistantViewModel(
                        repository = AiAssistantRepository(),
                        appContext = app.applicationContext,
                        userId = user.uid,
                    )
                }
            }
        )

        val safetyViewModel: com.example.ui.viewmodel.SafetyModerationViewModel = viewModel(
            key = "safety_${user.uid}",
            factory = viewModelFactory {
                initializer {
                    val app = checkNotNull(this[APPLICATION_KEY])
                    val db = FirebaseFirestore.getInstance(
                        app.getString(R.string.firestore_database_id)
                    )
                    com.example.ui.viewmodel.SafetyModerationViewModel(
                        repository = com.example.data.repository.SafetyModerationRepository(db),
                        currentUid = user.uid,
                    )
                }
            }
        )

        val uiState by collTalkViewModel.uiState.collectAsStateWithLifecycle()

        CollTalkTheme(themeMode = persistedThemeMode) {
            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CollTalkLogoMark(size = 84.dp)
                            CollTalkWordmark(fontSize = 28.sp)
                            Text(
                                text = "Connect. Collaborate. Grow.",
                                style = MaterialTheme.typography.bodySmall,
                                color = LocalCollTalkColors.current.textSecondary
                            )
                            Spacer(Modifier.height(8.dp))
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.5.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                !uiState.profile.onboardingCompleted -> {
                    OnboardingSetupScreen(
                        initialProfile = uiState.profile,
                        usernameAvailability = uiState.usernameAvailability,
                        onCheckUsername = { collTalkViewModel.checkUsernameAvailability(it) },
                        onComplete = { submission ->
                            collTalkViewModel.saveOnboarding(
                                fullName = submission.fullName,
                                username = submission.username,
                                role = submission.role,
                                institution = submission.institution,
                                faculty = submission.faculty,
                                department = submission.department,
                                programme = submission.programme,
                                graduationYear = submission.graduationYear,
                                skills = submission.skills,
                                interests = submission.interests,
                                ageConfirmed18Plus = submission.ageConfirmed18Plus,
                                discoverableByUsername = submission.discoverableByUsername,
                                phoneDiscoveryEnabled = submission.phoneDiscoveryEnabled,
                                directMessagePolicy = submission.directMessagePolicy,
                                photoContext = context,
                                photoUri = submission.photoUri
                            )
                        }
                    )
                }

                else -> {
                    CollTalkMainShell(
                        uiState = uiState,
                        currentThemeMode = persistedThemeMode,
                        pendingProfileDeepLinkHandle = pendingProfileDeepLinkHandle,
                        onDeepLinkConsumed = onDeepLinkConsumed,
                        pendingChatDeepLinkId = pendingChatDeepLinkId,
                        onChatDeepLinkConsumed = onChatDeepLinkConsumed,
                        onSelectThemeMode = { mode ->
                            rootScope.launch {
                                ThemePreferences.setThemeMode(rootContext, mode)
                            }
                            collTalkViewModel.setThemeMode(mode.storageKey)
                        },
                        collTalkViewModel = collTalkViewModel,
                        aiViewModel = aiViewModel,
                        safetyViewModel = safetyViewModel
                    )
                }
            }
        }
    }
}

@Composable
private fun CollTalkMainShell(
    uiState: CollTalkUiState,
    currentThemeMode: ThemeMode,
    pendingProfileDeepLinkHandle: String? = null,
    onDeepLinkConsumed: () -> Unit = {},
    pendingChatDeepLinkId: String? = null,
    onChatDeepLinkConsumed: () -> Unit = {},
    onSelectThemeMode: (ThemeMode) -> Unit,
    collTalkViewModel: CollTalkViewModel,
    aiViewModel: AiAssistantViewModel,
    safetyViewModel: com.example.ui.viewmodel.SafetyModerationViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val ext = LocalCollTalkColors.current

    // Default screen after login is strictly Chats
    var currentTab by remember { mutableStateOf(MainTab.CHATS) }
    var activeOverlay by remember { mutableStateOf<ActiveOverlay>(ActiveOverlay.None) }
    var splitSelectedChatId by remember { mutableStateOf<String?>(null) }
    var openProfileSettings by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(message = msg, duration = SnackbarDuration.Short)
            collTalkViewModel.clearSnackbar()
        }
    }

    fun openConversation(convId: String, isExpanded: Boolean) {
        collTalkViewModel.selectActiveConversation(convId)
        val conv = uiState.conversations.find { it.id == convId }
        if (conv != null && conv.unreadCount > 0) {
            collTalkViewModel.updateChatMeta(conv, "read")
        }
        splitSelectedChatId = convId
        if (isExpanded) {
            currentTab = MainTab.CHATS
            activeOverlay = ActiveOverlay.None
        } else {
            activeOverlay = ActiveOverlay.Conversation(convId)
        }
    }

    fun openProjectById(projectId: String) {
        val proj = uiState.projects.find { it.id == projectId }
        activeOverlay = ActiveOverlay.CareerModule(
            module = CareerSubModule.PROJECT_MARKETPLACE,
            project = proj
        )
    }

    fun openOpportunityById(oppId: String) {
        val opp = uiState.opportunities.find { it.id == oppId }
        activeOverlay = ActiveOverlay.CareerModule(
            module = CareerSubModule.OPPORTUNITY_ENGINE,
            opportunity = opp
        )
    }

    fun openEventById(eventId: String) {
        val ev = uiState.campusEvents.find { it.id == eventId }
        activeOverlay = ActiveOverlay.CampusModule(
            module = CampusSubModule.EVENT_HUB,
            event = ev
        )
    }

    fun openNoticeById(noticeId: String) {
        val notice = uiState.officialNotices.find { it.id == noticeId }
        activeOverlay = ActiveOverlay.CampusModule(
            module = CampusSubModule.OFFICIAL_NEWS,
            notice = notice
        )
    }

    val totalUnreadChats = remember(uiState.conversations) {
        uiState.conversations.filter { !it.archived }.sumOf { it.unreadCount }
    }

    val studentContextSummary = remember(uiState.profile) {
        val p = uiState.profile
        "${p.fullName} (${p.role}) · ${p.institution}, ${p.faculty} · ${p.programme} (Batch ${p.graduationYear}) · Interests: ${p.interests.joinToString(", ")}"
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isExpanded = maxWidth >= 600.dp

        LaunchedEffect(isExpanded, splitSelectedChatId, activeOverlay) {
            val targetId = when (val ov = activeOverlay) {
                is ActiveOverlay.Conversation -> ov.conversationId
                else -> if (isExpanded) splitSelectedChatId else null
            }
            collTalkViewModel.selectActiveConversation(targetId)
        }

        LaunchedEffect(pendingProfileDeepLinkHandle) {
            val handle = pendingProfileDeepLinkHandle
            if (!handle.isNullOrBlank()) {
                onDeepLinkConsumed()
                val myHandle = uiState.profile.username.trim().lowercase()
                if (myHandle.isNotBlank() && handle.trim().removePrefix("@").lowercase() == myHandle) {
                    currentTab = MainTab.PROFILE
                    activeOverlay = ActiveOverlay.None
                } else {
                    collTalkViewModel.resolveProfileLinkOrHandle(handle) { peer ->
                        collTalkViewModel.loadOtherUserProfile(peer.uid)
                        activeOverlay = ActiveOverlay.OtherUserProfile(peer.uid)
                    }
                }
            }
        }

        // Open target conversation directly when user taps an FCM push notification
        LaunchedEffect(pendingChatDeepLinkId) {
            val chatId = pendingChatDeepLinkId
            if (!chatId.isNullOrBlank()) {
                onChatDeepLinkConsumed()
                openConversation(chatId, isExpanded)
            }
        }

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!isExpanded && activeOverlay == ActiveOverlay.None) {
                    CollTalkBottomBar(
                        currentTab = currentTab,
                        unreadChatsCount = totalUnreadChats,
                        onSelectTab = { currentTab = it }
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isExpanded) {
                    CollTalkNavigationRail(
                        currentTab = currentTab,
                        unreadChatsCount = totalUnreadChats,
                        onSelectTab = { tab ->
                            currentTab = tab
                            activeOverlay = ActiveOverlay.None
                        },
                        onOpenAi = { activeOverlay = ActiveOverlay.AiAssistant }
                    )
                    VerticalDivider(thickness = 0.75.dp, color = ext.divider)
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (val overlay = activeOverlay) {
                        is ActiveOverlay.Conversation -> {
                            val conv = uiState.conversations.find { it.id == overlay.conversationId }
                                ?: uiState.conversations.firstOrNull()
                            if (conv != null) {
                                ConversationScreen(
                                    conversation = conv,
                                    currentUserId = uiState.currentUserId,
                                    messages = collTalkViewModel.messagesForConversation(conv.id),
                                    allConversations = uiState.conversations,
                                    members = uiState.activeMembers,
                                    joinRequests = uiState.activeJoinRequests,
                                    discoverableUsers = uiState.discoverableUsers,
                                    showBackButton = true,
                                    uploadProgress = uiState.uploadProgress,
                                    isLoadingOlder = uiState.isLoadingOlderMessages,
                                    hasMoreOlder = uiState.hasMoreOlderMessages[conv.id] ?: true,
                                    onBack = { activeOverlay = ActiveOverlay.None },
                                    onSendMessage = { text, type, title, subtitle, refId, reply ->
                                        collTalkViewModel.sendChatMessage(
                                            conversationId = conv.id,
                                            text = text,
                                            attachmentType = type,
                                            attachmentTitle = title,
                                            attachmentSubtitle = subtitle,
                                            attachmentRefId = refId,
                                            replyToText = reply
                                        )
                                    },
                                    onTypingChanged = { text -> collTalkViewModel.onComposerTextChanged(conv.id, text) },
                                    onUploadMedia = { uri -> collTalkViewModel.uploadAndSendChatMedia(context, conv.id, uri) },
                                    onUploadMultipleMedia = { uris -> collTalkViewModel.uploadAndSendMultipleMedia(context, conv.id, uris) },
                                    onSendCapturedPhoto = { file, caption -> collTalkViewModel.uploadAndSendCapturedPhoto(conv.id, file, caption) },
                                    onSendVoiceNote = { note -> collTalkViewModel.uploadAndSendVoiceNote(conv.id, note) },
                                    onCancelUpload = { collTalkViewModel.cancelActiveUpload() },
                                    onRetryFailedMessage = { id -> collTalkViewModel.retryFailedMessage(context, id) },
                                    onCancelOutgoingMessage = { id -> collTalkViewModel.cancelOutgoingMessage(id) },
                                    onLoadOlderMessages = { collTalkViewModel.loadOlderMessages(conv.id) },
                                    onReactToMessage = { msg, emoji -> collTalkViewModel.reactToMessage(msg, emoji) },
                                    onEditMessage = { msg, newText -> collTalkViewModel.editMessage(conv.id, msg.id, newText) },
                                    onDeleteForSelf = { msg -> collTalkViewModel.deleteMessageForSelf(conv.id, msg.id) },
                                    onDeleteForEveryone = { msg -> collTalkViewModel.deleteMessageForEveryone(conv.id, msg.id) },
                                    onPinMessage = { msg -> collTalkViewModel.pinMessage(conv.id, msg) },
                                    onForwardMessages = { targetId, msgs -> collTalkViewModel.forwardMessages(targetId, msgs) },
                                    onSaveMessage = { msg -> collTalkViewModel.saveMessageBookmark(msg) },
                                    onReportMessage = { msg, reason -> collTalkViewModel.submitReport(msg.text.take(60), reason, "message") },
                                    onResolveAttachmentFile = { path, fileName ->
                                        collTalkViewModel.resolveAuthenticatedAttachmentFile(context, path, fileName)
                                    },
                                    onToggleMute = { collTalkViewModel.updateChatMeta(conv, "mute") },
                                    onAddMemberByUsername = { handle -> collTalkViewModel.addMemberByUsername(conv.id, handle, conv.isOfficialChannel) },
                                    onRemoveMember = { uid -> collTalkViewModel.removeMemberFromConversation(conv.id, uid) },
                                    onUpdateMemberRole = { uid, role -> collTalkViewModel.updateMemberRole(conv.id, uid, role) },
                                    onUpdateDetails = { title, desc, invites, disc ->
                                        collTalkViewModel.updateConversationInfo(conv.id, title, desc, invites, disc)
                                    },
                                    onResolveJoinRequest = { reqUid, approve ->
                                        collTalkViewModel.resolveJoinRequest(conv.id, reqUid, approve, conv.isOfficialChannel)
                                    },
                                    onOpenProject = { openProjectById(it) },
                                    onOpenOpportunity = { openOpportunityById(it) }
                                )
                            }
                        }

                        is ActiveOverlay.CampusModule -> {
                            CampusModuleScreen(
                                module = overlay.module,
                                uiState = uiState,
                                onBack = { activeOverlay = ActiveOverlay.None },
                                onOpenNoticeDetail = { _ -> },
                                onToggleSaveNotice = { notice ->
                                    collTalkViewModel.toggleSaved(
                                        targetId = notice.id,
                                        title = notice.headline,
                                        subtitle = notice.publisher,
                                        category = "Official News",
                                    )
                                },
                                onOpenAdminConsole = { activeOverlay = ActiveOverlay.InstitutionAdmin },
                                onOpenLinkedConversation = { convId -> openConversation(convId, isExpanded) },
                                onOpenUserProfile = { targetUid ->
                                    activeOverlay = ActiveOverlay.OtherUserProfile(targetUid)
                                },
                                onStartDirectMessage = { targetUid ->
                                    val peer = uiState.approvedFacultyProfiles.firstOrNull { it.uid == targetUid }
                                        ?: uiState.discoverableUsers.firstOrNull { it.uid == targetUid }
                                    if (peer != null) {
                                        collTalkViewModel.startDirectChatWithUser(peer) { convId ->
                                            openConversation(convId, isExpanded)
                                        }
                                    }
                                },
                                onRequestFacultyGuidance = { facultyUid, facultyName, topic ->
                                    collTalkViewModel.submitGuidanceOrMentorshipRequest(
                                        targetUid = facultyUid,
                                        targetName = facultyName,
                                        requestType = "guidance",
                                        topic = topic,
                                        message = topic,
                                    )
                                },
                                onCreateCommunity = { name, desc, cat, dept, policy ->
                                    collTalkViewModel.createCampusCommunity(name, desc, cat, dept, policy)
                                },
                                onJoinCommunity = { collTalkViewModel.joinCampusCommunity(it) },
                                onRequestJoinCommunity = { id, note -> collTalkViewModel.requestJoinCampusCommunity(id, note) },
                                onLeaveCommunity = { collTalkViewModel.leaveCampusCommunity(it) },
                                onCreateClub = { name, desc, cat, coord, rec, recNote ->
                                    collTalkViewModel.createOrProposeCampusClub(name, desc, cat, coord, rec, recNote)
                                },
                                onJoinClub = { collTalkViewModel.joinCampusClub(it) },
                                onApplyToClub = { id, stmt -> collTalkViewModel.applyToCampusClub(id, stmt) },
                                onCreateEvent = { title, desc, cat, venue, date, time, elig, vis ->
                                    collTalkViewModel.createCampusEvent(title, desc, cat, venue, date, time, elig, vis)
                                },
                                onRegisterEvent = { collTalkViewModel.registerForCampusEvent(it) },
                                onCancelEventRegistration = { collTalkViewModel.cancelCampusEventRegistration(it) },
                                onUpdateOrCancelEvent = { id, status, note ->
                                    collTalkViewModel.updateOrCancelCampusEvent(id, status, note)
                                },
                                onLoadEventRegistrations = { collTalkViewModel.loadCampusEventRegistrations(it) },
                                onMarkAttendance = { eid, ruid, attended ->
                                    collTalkViewModel.markCampusEventAttendance(eid, ruid, attended)
                                },
                                onUploadAcademicResource = { title, desc, subj, dept, prog, sem, type, vis, uri ->
                                    collTalkViewModel.uploadCampusAcademicResource(
                                        context = context,
                                        title = title,
                                        description = desc,
                                        subject = subj,
                                        department = dept,
                                        programme = prog,
                                        semester = sem,
                                        resourceType = type,
                                        visibility = vis,
                                        fileUri = uri,
                                    )
                                },
                                onOpenProtectedResource = { path, fileName, mime ->
                                    collTalkViewModel.openProtectedCampusFile(context, path, fileName, mime)
                                },
                                onReportCampusContent = { type, targetId, reason ->
                                    collTalkViewModel.reportCampusContent(type, targetId, reason)
                                },
                                onSubmitAnonymousQuestion = { cat, title, q ->
                                    collTalkViewModel.submitSharedAnonymousQuestion(cat, title, q)
                                },
                                onLoadAnonymousAnswers = { collTalkViewModel.loadSharedAnonymousAnswers(it) },
                                onSubmitAnonymousAnswer = { qId, body ->
                                    collTalkViewModel.submitSharedAnonymousAnswer(qId, body)
                                },
                            )
                        }

                        ActiveOverlay.InstitutionDirectory -> {
                            InstitutionDiscoveryAndVerificationScreen(
                                uiState = uiState,
                                onBack = { activeOverlay = ActiveOverlay.None },
                                onSelectInstitutionForHierarchy = { collTalkViewModel.selectInstitutionForHierarchy(it) },
                                onSaveSelectedInstitution = { collTalkViewModel.saveSelectedInstitutionPreference(it) },
                                onSubmitInstitutionAdditionRequest = { country, instName, city, domain, website, notes ->
                                    collTalkViewModel.submitInstitutionAdditionRequest(country, instName, city, domain, website, notes)
                                },
                                onSubmitVerificationRequest = { instId, instName, role, method, email, enrId, dept, prog, batch, docUri, note ->
                                    collTalkViewModel.submitInstitutionalVerificationRequest(
                                        context = context,
                                        institutionId = instId,
                                        institutionName = instName,
                                        requestedRole = role,
                                        verificationMethod = method,
                                        institutionalEmail = email,
                                        enrollmentId = enrId,
                                        department = dept,
                                        programme = prog,
                                        academicBatch = batch,
                                        documentUri = docUri,
                                        note = note,
                                    )
                                },
                                onInstantEmailVerify = { instId, role ->
                                    collTalkViewModel.verifyInstitutionalEmailInstant(instId, role)
                                },
                            )
                        }

                        ActiveOverlay.InstitutionAdmin -> {
                            InstitutionAdminScreen(
                                uiState = uiState,
                                onBack = { activeOverlay = ActiveOverlay.None },
                                onCreateHierarchyNode = { sub, name, code ->
                                    collTalkViewModel.createInstitutionHierarchyNode(sub, name, code)
                                },
                                onReviewVerification = { targetUid, reqId, decision, role, reason ->
                                    collTalkViewModel.reviewVerificationAsInstitutionAdmin(targetUid, reqId, decision, role, reason)
                                },
                                onRevokeMember = { targetUid, reason ->
                                    collTalkViewModel.revokeInstitutionMember(targetUid, reason)
                                },
                                onPublishAnnouncement = { head, body, cat, aud, prio, vis, pinned, expDays, uri ->
                                    collTalkViewModel.publishOfficialCampusAnnouncement(
                                        context = context,
                                        headline = head,
                                        body = body,
                                        category = cat,
                                        audience = aud,
                                        priority = prio,
                                        visibility = vis,
                                        pinned = pinned,
                                        expiryDays = expDays,
                                        attachmentUri = uri,
                                    )
                                },
                                onTogglePinAnnouncement = { id, pinned ->
                                    collTalkViewModel.toggleOfficialAnnouncementPin(id, pinned)
                                },
                                onDeleteAnnouncement = { collTalkViewModel.deleteOfficialCampusAnnouncement(it) },
                                onCreateOfficialChannel = { title, desc ->
                                    collTalkViewModel.createOfficialInstitutionChannel(title, desc)
                                },
                                onApproveOrRejectClub = { id, approve ->
                                    collTalkViewModel.approveOrRejectCampusClub(id, approve)
                                },
                                onResolveReport = { id, status, note ->
                                    collTalkViewModel.resolveInstitutionReport(id, status, note)
                                },
                            )
                        }

                        is ActiveOverlay.CareerModule -> {
                            CareerModuleScreen(
                                module = overlay.module,
                                uiState = uiState,
                                initialOpportunity = overlay.opportunity,
                                initialProject = overlay.project,
                                onBack = { activeOverlay = ActiveOverlay.None },
                                onSwitchModule = { nextMod ->
                                    activeOverlay = ActiveOverlay.CareerModule(module = nextMod)
                                },
                                onPublishOpportunity = { title, org, type, desc, elig, progs, skills, loc, mode, deadline, dur, comp, method, url ->
                                    collTalkViewModel.publishOpportunity(
                                        title, org, type, desc, elig, progs, skills, loc, mode, deadline, dur, comp, method, url,
                                    )
                                },
                                onSubmitOpportunityApplication = { opp, note, portfolio, resumeUri, asDraft, existing ->
                                    collTalkViewModel.submitCareerOpportunityApplication(
                                        context, opp, note, portfolio, resumeUri, asDraft, existing,
                                    )
                                },
                                onUpdateApplicationStatus = { oppId, app, nextStatus, reviewNote, isReviewer ->
                                    collTalkViewModel.updateCareerApplicationStatus(oppId, app, nextStatus, reviewNote, isReviewer)
                                },
                                onLoadOpportunityApplicants = { collTalkViewModel.loadOpportunityApplicants(it) },
                                onPublishPlacementDrive = { title, role, comp, desc, web, ind, elig, pkg, sched, dl ->
                                    collTalkViewModel.publishPlacementDrive(title, role, comp, desc, web, ind, elig, pkg, sched, dl)
                                },
                                onRegisterForDrive = { drive, cgpa, note, resumeUri ->
                                    collTalkViewModel.registerForPlacementDrive(context, drive, cgpa, note, resumeUri)
                                },
                                onLoadDriveApplicants = { collTalkViewModel.loadPlacementDriveApplicants(it) },
                                onReviewDriveApplicant = { driveId, app, nextStatus, slot, loc, note ->
                                    collTalkViewModel.reviewPlacementDriveApplicant(driveId, app, nextStatus, slot, loc, note)
                                },
                                onSendAlumniNetworkingRequest = { alumni, topic, note ->
                                    collTalkViewModel.sendAlumniNetworkingRequest(alumni, topic, note)
                                },
                                onRespondAlumniNetworkingRequest = { reqId, decision, note ->
                                    collTalkViewModel.respondAlumniNetworkingRequest(reqId, decision, note)
                                },
                                onSendMentorshipRequest = { mentor, topic, msg, slot ->
                                    collTalkViewModel.sendCareerMentorshipRequest(mentor, topic, msg, slot)
                                },
                                onRespondMentorshipRequest = { reqId, decision, note ->
                                    collTalkViewModel.respondCareerMentorshipRequest(reqId, decision, note)
                                },
                                onScheduleMentorshipSession = { req, timeMs, notes, link ->
                                    collTalkViewModel.scheduleCareerMentorshipSession(req, timeMs, notes, link)
                                },
                                onUpdateMentorshipSession = { sessId, status, notes, res ->
                                    collTalkViewModel.updateCareerMentorshipSession(sessId, status, notes, res)
                                },
                                onCreateProject = { title, cat, desc, obj, skills, roles, dur, repo, policy, mediaUri ->
                                    collTalkViewModel.createCareerProject(
                                        context, title, cat, desc, obj, skills, roles, dur, repo, policy, mediaUri,
                                    )
                                },
                                onApplyToProject = { projId, role, pitch, portfolio ->
                                    collTalkViewModel.applyToCareerProject(projId, role, pitch, portfolio)
                                },
                                onReviewProjectApplication = { proj, app, accept, note ->
                                    collTalkViewModel.reviewCareerProjectApplication(proj, app, accept, note)
                                },
                                onLoadProjectWorkspace = { collTalkViewModel.loadCareerProjectWorkspace(it) },
                                onAddProjectMilestone = { projId, title, desc, due ->
                                    collTalkViewModel.addCareerProjectMilestone(projId, title, desc, due)
                                },
                                onToggleProjectMilestone = { projId, ms ->
                                    collTalkViewModel.toggleCareerProjectMilestone(projId, ms)
                                },
                                onAddProjectResource = { projId, title, desc, url, fileUri ->
                                    collTalkViewModel.addCareerProjectResource(context, projId, title, desc, url, fileUri)
                                },
                                onPublishProjectUpdate = { projId, headline, body ->
                                    collTalkViewModel.publishCareerProjectUpdate(projId, headline, body)
                                },
                                onSubmitClubProposal = { sponsor, clubId, clubName, eventTitle, summary, tier, audience, budget ->
                                    collTalkViewModel.submitClubSponsorshipProposal(
                                        sponsor, clubId, clubName, eventTitle, summary, tier, audience, budget,
                                    )
                                },
                                onUpdateProposalStatus = { propId, nextStatus, note ->
                                    collTalkViewModel.updateSponsorshipProposalStatus(propId, nextStatus, note)
                                },
                                onToggleSaveCareer = { id, targetType, title, subtitle ->
                                    collTalkViewModel.toggleSavedCareerItem(id, targetType, title, subtitle)
                                },
                                onOpenPeerProfile = { targetUid ->
                                    activeOverlay = ActiveOverlay.OtherUserProfile(targetUid)
                                },
                                onStartChatWithUser = { targetUid ->
                                    val peer = uiState.verifiedAlumniProfiles.firstOrNull { it.uid == targetUid }
                                        ?: uiState.availableMentorProfiles.firstOrNull { it.uid == targetUid }
                                        ?: uiState.discoverableUsers.firstOrNull { it.uid == targetUid }
                                        ?: PublicProfileDoc(uid = targetUid, displayName = "CollTalk Member")
                                    collTalkViewModel.startDirectChatWithUser(peer) { convId ->
                                        openConversation(convId, isExpanded)
                                    }
                                },
                                onOpenChatById = { openConversation(it, isExpanded) },
                                onShareToChat = { title, subtitle, type, refId ->
                                    val targetConvId = uiState.sharedConversations.firstOrNull()?.conversationId
                                    if (targetConvId != null) {
                                        collTalkViewModel.sendChatMessage(
                                            conversationId = targetConvId,
                                            text = "Shared $title from Career Hub",
                                            attachmentType = type,
                                            attachmentTitle = title,
                                            attachmentSubtitle = subtitle,
                                            attachmentRefId = refId,
                                        )
                                        openConversation(targetConvId, isExpanded)
                                    }
                                },
                            )
                        }

                        ActiveOverlay.AiAssistant -> {
                            val groundingSnapshot = remember(
                                uiState.profile,
                                uiState.opportunities,
                                uiState.projects,
                                uiState.communities,
                                uiState.officialNotices
                            ) {
                                AiGroundingSnapshot(
                                    profile = uiState.profile,
                                    opportunities = uiState.opportunities,
                                    projects = uiState.projects,
                                    communities = uiState.communities,
                                    officialNotices = uiState.officialNotices,
                                )
                            }
                            AiAssistantScreen(
                                viewModel = aiViewModel,
                                groundingSnapshot = groundingSnapshot,
                                onBack = { activeOverlay = ActiveOverlay.None }
                            )
                        }

                        ActiveOverlay.UniversalSearch -> {
                            UniversalSearchScreen(
                                uiState = uiState,
                                onBack = { activeOverlay = ActiveOverlay.None },
                                onRunUniversalSearch = { query, category ->
                                    collTalkViewModel.runUniversalSearch(query, category)
                                },
                                onOpenChat = { openConversation(it, isExpanded) },
                                onStartDirectChat = { peer ->
                                    collTalkViewModel.startDirectChatWithUser(peer) { convId ->
                                        openConversation(convId, isExpanded)
                                    }
                                },
                                onFollowUser = { uid, name -> collTalkViewModel.followUser(uid, name) },
                                onUnfollowUser = { uid, name -> collTalkViewModel.unfollowUser(uid, name) },
                                onConnectUser = { uid, name -> collTalkViewModel.sendConnectionRequest(uid, name) },
                                onOpenContactsDiscovery = { activeOverlay = ActiveOverlay.ContactsAndDiscovery },
                                onOpenPost = { postId ->
                                    collTalkViewModel.selectPostForDetail(postId)
                                    currentTab = MainTab.EXPLORE
                                    activeOverlay = ActiveOverlay.None
                                },
                                onOpenCommunity = {
                                    activeOverlay = ActiveOverlay.CampusModule(module = CampusSubModule.COMMUNITIES)
                                },
                                onOpenProject = { openProjectById(it) },
                                onOpenEvent = { openEventById(it) },
                                onOpenOpportunity = { openOpportunityById(it) },
                                onOpenNotice = { openNoticeById(it) }
                            )
                        }

                        ActiveOverlay.ContactsAndDiscovery -> {
                            ContactsAndDiscoveryScreen(
                                uiState = uiState,
                                onBack = { activeOverlay = ActiveOverlay.None },
                                onStartDirectChat = { peer ->
                                    collTalkViewModel.startDirectChatWithUser(peer) { convId ->
                                        openConversation(convId, isExpanded)
                                    }
                                },
                                onLookupUsername = { handle ->
                                    collTalkViewModel.lookupAndMessageByUsername(handle) { convId ->
                                        openConversation(convId, isExpanded)
                                    }
                                },
                                onSearchPeople = { query, inst, skill, interest ->
                                    collTalkViewModel.searchPeople(query, inst, skill, interest)
                                },
                                onMatchContacts = { numbers ->
                                    collTalkViewModel.matchDeviceContacts(numbers)
                                },
                                onResolveProfileLink = { raw ->
                                    collTalkViewModel.resolveProfileLinkOrHandle(raw) { peer ->
                                        collTalkViewModel.loadOtherUserProfile(peer.uid)
                                        activeOverlay = ActiveOverlay.OtherUserProfile(peer.uid)
                                    }
                                },
                                onFollowUser = { uid, name -> collTalkViewModel.followUser(uid, name) },
                                onUnfollowUser = { uid, name -> collTalkViewModel.unfollowUser(uid, name) },
                                onSendConnectionRequest = { uid, name -> collTalkViewModel.sendConnectionRequest(uid, name) },
                                onAcceptConnectionRequest = { uid, name -> collTalkViewModel.acceptConnectionRequest(uid, name) },
                                onRemoveConnection = { uid, name -> collTalkViewModel.removeConnection(uid, name) },
                                onBlockUser = { uid, name -> collTalkViewModel.blockUser(uid, name) },
                                onViewProfile = { peer ->
                                    collTalkViewModel.loadOtherUserProfile(peer.uid)
                                    activeOverlay = ActiveOverlay.OtherUserProfile(peer.uid)
                                }
                            )
                        }

                        ActiveOverlay.AccountSecurity -> {
                            AccountSecurityScreen(
                                uiState = uiState,
                                onBack = { activeOverlay = ActiveOverlay.None },
                                onCheckUsername = { collTalkViewModel.checkUsernameAvailability(it) },
                                onChangeUsername = { handle, cb -> collTalkViewModel.changeUsername(handle, cb) },
                                onSavePrivacy = { discoverable, phoneDisc, dmPolicy ->
                                    collTalkViewModel.updatePrivacyPreferences(discoverable, phoneDisc, dmPolicy)
                                },
                                onOpenSafetyModeration = { activeOverlay = ActiveOverlay.SafetyModeration },
                                onSignOut = {
                                    scope.launch {
                                        collTalkViewModel.clearLocalSessionCacheOnLogout()
                                        FcmTokenManager.removeCurrentTokenOnLogout(context)
                                        signOutUser(credentialManager = credentialManager, scope = scope)
                                    }
                                },
                                onDeleteAccount = {
                                    collTalkViewModel.deleteAccount(context) {
                                        signOutUser(credentialManager = credentialManager, scope = scope)
                                    }
                                }
                            )
                        }

                        ActiveOverlay.SafetyModeration -> {
                            SafetyModerationScreen(
                                viewModel = safetyViewModel,
                                currentInstitutionId = uiState.profile.verifiedInstitutionId.ifBlank { uiState.profile.institutionId },
                                blockedCount = uiState.blockedUserIds.size,
                                onBack = { activeOverlay = ActiveOverlay.None }
                            )
                        }

                        ActiveOverlay.Notifications -> {
                            NotificationsScreen(
                                notifications = uiState.liveNotifications,
                                onBack = { activeOverlay = ActiveOverlay.None },
                                onMarkAllRead = { collTalkViewModel.markAllNotificationsRead() },
                                onOpenNotification = { item ->
                                    collTalkViewModel.markNotificationRead(item.id)
                                    when {
                                        item.targetId?.startsWith("conv_") == true ||
                                            item.targetId?.startsWith("dm_") == true -> openConversation(item.targetId, isExpanded)
                                        item.targetId?.startsWith("notice_") == true -> openNoticeById(item.targetId)
                                        item.targetId?.startsWith("opp_") == true -> openOpportunityById(item.targetId)
                                        item.targetId?.startsWith("event_") == true -> openEventById(item.targetId)
                                        item.targetTab == MainTab.EXPLORE && !item.targetId.isNullOrBlank() -> {
                                            collTalkViewModel.selectPostForDetail(item.targetId)
                                            currentTab = MainTab.EXPLORE
                                            activeOverlay = ActiveOverlay.None
                                        }
                                        else -> {
                                            currentTab = item.targetTab
                                            activeOverlay = ActiveOverlay.None
                                        }
                                    }
                                }
                            )
                        }

                        ActiveOverlay.AppearanceSettings -> {
                            AppearanceSettingsScreen(
                                selectedMode = currentThemeMode,
                                onSelectMode = onSelectThemeMode,
                                onBack = { activeOverlay = ActiveOverlay.None }
                            )
                        }

                        ActiveOverlay.EditProfile -> {
                            ProfileEditorScreen(
                                profile = uiState.profile,
                                usernameAvailability = uiState.usernameAvailability,
                                isUploadingPhoto = uiState.uploadProgress != null,
                                onCheckUsername = { collTalkViewModel.checkUsernameAvailability(it) },
                                onUploadAvatarFile = { file -> collTalkViewModel.uploadCroppedProfilePhoto(file, isCover = false) },
                                onUploadCoverFile = { file -> collTalkViewModel.uploadCroppedProfilePhoto(file, isCover = true) },
                                onSaveProfile = { fullName, username, pronouns, bio, inst, campus, fac, dept, prog, gradYr, skills, acadInt, resInt, links, mentorAvail, guideTopics ->
                                    collTalkViewModel.saveFullProfile(
                                        fullName = fullName,
                                        username = username,
                                        pronouns = pronouns,
                                        bio = bio,
                                        institution = inst,
                                        campus = campus,
                                        faculty = fac,
                                        department = dept,
                                        programme = prog,
                                        graduationYear = gradYr,
                                        skills = skills,
                                        academicInterests = acadInt,
                                        researchInterests = resInt,
                                        portfolioLinks = links,
                                        mentorshipAvailable = mentorAvail,
                                        guidanceTopics = guideTopics,
                                        onSuccess = { activeOverlay = ActiveOverlay.None }
                                    )
                                },
                                onBack = { activeOverlay = ActiveOverlay.None }
                            )
                        }

                        ActiveOverlay.PrivacySettings -> {
                            ProfilePrivacySettingsScreen(
                                settings = uiState.privacySettings,
                                hasVerifiedPhone = !Firebase.auth.currentUser?.phoneNumber.isNullOrBlank(),
                                onSaveSettings = { updated ->
                                    collTalkViewModel.saveFullPrivacySettings(updated) {
                                        activeOverlay = ActiveOverlay.None
                                    }
                                },
                                onBack = { activeOverlay = ActiveOverlay.None }
                            )
                        }

                        is ActiveOverlay.OtherUserProfile -> {
                            val targetUid = overlay.targetUid
                            val isFollowing = targetUid in uiState.followingUids
                            val isFollowPending = uiState.followingEdges.any { it.followingUid == targetUid && it.status == "pending" }
                            val isConnected = targetUid in uiState.acceptedConnectionUids
                            val isConnOutgoing = uiState.connectionEdges.any {
                                it.status == "pending" && it.requesterUid == uiState.currentUserId &&
                                    (it.userAUid == targetUid || it.userBUid == targetUid)
                            }
                            val isConnIncoming = targetUid in uiState.incomingConnectionRequestUids
                            val isBlocked = targetUid in uiState.blockedUserIds

                            OtherUserProfileScreen(
                                bundle = uiState.activeOtherProfileBundle,
                                isLoading = uiState.isLoadingOtherProfile,
                                errorMessage = uiState.otherProfileError,
                                isFollowing = isFollowing,
                                isFollowPending = isFollowPending,
                                isConnected = isConnected,
                                isConnectionPendingOutgoing = isConnOutgoing,
                                isConnectionPendingIncoming = isConnIncoming,
                                isBlocked = isBlocked,
                                storageRepository = collTalkViewModel.storageRepo,
                                onBack = { activeOverlay = ActiveOverlay.None },
                                onFollowToggle = { peer ->
                                    if (isFollowing || isFollowPending) {
                                        collTalkViewModel.unfollowUser(peer.uid, peer.displayName)
                                    } else {
                                        collTalkViewModel.followUser(
                                            targetUid = peer.uid,
                                            displayName = peer.displayName,
                                            requireApproval = peer.followRequestPolicy == "approval_required"
                                        )
                                    }
                                },
                                onConnectAction = { peer ->
                                    if (isConnected) {
                                        collTalkViewModel.removeConnection(peer.uid, peer.displayName)
                                    } else {
                                        collTalkViewModel.sendConnectionRequest(peer.uid, peer.displayName)
                                    }
                                },
                                onAcceptConnection = { peer ->
                                    collTalkViewModel.acceptConnectionRequest(peer.uid, peer.displayName)
                                },
                                onMessageUser = { peer ->
                                    collTalkViewModel.startDirectChatWithUser(peer) { convId ->
                                        openConversation(convId, isExpanded)
                                    }
                                },
                                onSubmitGuidanceOrMentorship = { uid, name, reqType, topic, msg ->
                                    collTalkViewModel.submitGuidanceOrMentorshipRequest(uid, name, reqType, topic, msg)
                                },
                                onReportUser = { uid, name, reason ->
                                    collTalkViewModel.submitReport(
                                        targetTitle = "${name.ifBlank { uid }} ($uid)",
                                        reason = reason,
                                        targetType = "user"
                                    )
                                },
                                onToggleBlockUser = { uid, name, currentlyBlocked ->
                                    if (currentlyBlocked) {
                                        collTalkViewModel.unblockUser(uid)
                                    } else {
                                        collTalkViewModel.blockUser(uid, name)
                                        activeOverlay = ActiveOverlay.None
                                    }
                                }
                            )
                        }

                        ActiveOverlay.DevDiagnostics -> {
                            if (FeatureFlags.diagnosticsEnabled) {
                                DevelopmentDiagnosticsScreen(
                                    health = uiState.backendHealth,
                                    isChecking = uiState.isCheckingHealth,
                                    onRunHealthCheck = { collTalkViewModel.runBackendHealthCheck() },
                                    onBack = { activeOverlay = ActiveOverlay.None }
                                )
                            } else {
                                activeOverlay = ActiveOverlay.None
                            }
                        }

                        ActiveOverlay.None -> {
                            when (currentTab) {
                                MainTab.CHATS -> {
                                    if (isExpanded) {
                                        Row(modifier = Modifier.fillMaxSize()) {
                                            Box(modifier = Modifier.width(360.dp).fillMaxHeight()) {
                                                ChatsScreen(
                                                    uiState = uiState,
                                                    selectedConversationId = splitSelectedChatId,
                                                    onOpenConversation = { conv ->
                                                        openConversation(conv.id, isExpanded = true)
                                                    },
                                                    onStartDirectChat = { peer ->
                                                        collTalkViewModel.startDirectChatWithUser(peer) { convId ->
                                                            openConversation(convId, isExpanded = true)
                                                        }
                                                    },
                                                    onLookupUsername = { handle ->
                                                        collTalkViewModel.lookupAndMessageByUsername(handle) { convId ->
                                                            openConversation(convId, isExpanded = true)
                                                        }
                                                    },
                                                    onBlockUser = { uid, name -> collTalkViewModel.blockUser(uid, name) },
                                                    onOpenContactsDiscovery = { activeOverlay = ActiveOverlay.ContactsAndDiscovery },
                                                    onOpenSearch = { activeOverlay = ActiveOverlay.UniversalSearch },
                                                    onOpenNotifications = { activeOverlay = ActiveOverlay.Notifications },
                                                    onOpenAiAssistant = { activeOverlay = ActiveOverlay.AiAssistant },
                                                    onOpenSettings = {
                                                        openProfileSettings = true
                                                        currentTab = MainTab.PROFILE
                                                    },
                                                    onChatAction = { conv, action ->
                                                        collTalkViewModel.updateChatMeta(conv, action)
                                                    },
                                                    onAssignToFolder = { conv, folder ->
                                                        collTalkViewModel.assignConversationToFolder(conv, folder)
                                                    },
                                                    onAddCustomFolder = { collTalkViewModel.addCustomFolder(it) },
                                                    onCreateConversation = { name, kind, memberUids, desc ->
                                                        collTalkViewModel.createSharedConversation(
                                                            title = name,
                                                            kind = kind,
                                                            memberUids = memberUids,
                                                            description = desc
                                                        ) { convId ->
                                                            openConversation(convId, isExpanded = true)
                                                        }
                                                    }
                                                )
                                            }
                                            VerticalDivider(thickness = 0.75.dp, color = ext.divider)
                                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                                val activeConv = uiState.conversations.find { it.id == splitSelectedChatId }
                                                    ?: uiState.conversations.firstOrNull()
                                                if (activeConv != null) {
                                                    ConversationScreen(
                                                        conversation = activeConv,
                                                        currentUserId = uiState.currentUserId,
                                                        messages = collTalkViewModel.messagesForConversation(activeConv.id),
                                                        allConversations = uiState.conversations,
                                                        members = uiState.activeMembers,
                                                        joinRequests = uiState.activeJoinRequests,
                                                        discoverableUsers = uiState.discoverableUsers,
                                                        showBackButton = false,
                                                        uploadProgress = uiState.uploadProgress,
                                                        isLoadingOlder = uiState.isLoadingOlderMessages,
                                                        hasMoreOlder = uiState.hasMoreOlderMessages[activeConv.id] ?: true,
                                                        onBack = {},
                                                        onSendMessage = { text, type, title, subtitle, refId, reply ->
                                                            collTalkViewModel.sendChatMessage(
                                                                conversationId = activeConv.id,
                                                                text = text,
                                                                attachmentType = type,
                                                                attachmentTitle = title,
                                                                attachmentSubtitle = subtitle,
                                                                attachmentRefId = refId,
                                                                replyToText = reply
                                                            )
                                                        },
                                                        onTypingChanged = { text -> collTalkViewModel.onComposerTextChanged(activeConv.id, text) },
                                                        onUploadMedia = { uri -> collTalkViewModel.uploadAndSendChatMedia(context, activeConv.id, uri) },
                                                        onUploadMultipleMedia = { uris -> collTalkViewModel.uploadAndSendMultipleMedia(context, activeConv.id, uris) },
                                                        onSendCapturedPhoto = { file, caption -> collTalkViewModel.uploadAndSendCapturedPhoto(activeConv.id, file, caption) },
                                                        onSendVoiceNote = { note -> collTalkViewModel.uploadAndSendVoiceNote(activeConv.id, note) },
                                                        onCancelUpload = { collTalkViewModel.cancelActiveUpload() },
                                                        onRetryFailedMessage = { id -> collTalkViewModel.retryFailedMessage(context, id) },
                                                        onCancelOutgoingMessage = { id -> collTalkViewModel.cancelOutgoingMessage(id) },
                                                        onLoadOlderMessages = { collTalkViewModel.loadOlderMessages(activeConv.id) },
                                                        onReactToMessage = { msg, emoji -> collTalkViewModel.reactToMessage(msg, emoji) },
                                                        onEditMessage = { msg, newText -> collTalkViewModel.editMessage(activeConv.id, msg.id, newText) },
                                                        onDeleteForSelf = { msg -> collTalkViewModel.deleteMessageForSelf(activeConv.id, msg.id) },
                                                        onDeleteForEveryone = { msg -> collTalkViewModel.deleteMessageForEveryone(activeConv.id, msg.id) },
                                                        onPinMessage = { msg -> collTalkViewModel.pinMessage(activeConv.id, msg) },
                                                        onForwardMessages = { targetId, msgs -> collTalkViewModel.forwardMessages(targetId, msgs) },
                                                        onSaveMessage = { msg -> collTalkViewModel.saveMessageBookmark(msg) },
                                                        onReportMessage = { msg, reason -> collTalkViewModel.submitReport(msg.text.take(60), reason, "message") },
                                                        onResolveAttachmentFile = { path, fileName ->
                                                            collTalkViewModel.resolveAuthenticatedAttachmentFile(context, path, fileName)
                                                        },
                                                        onToggleMute = { collTalkViewModel.updateChatMeta(activeConv, "mute") },
                                                        onAddMemberByUsername = { handle -> collTalkViewModel.addMemberByUsername(activeConv.id, handle, activeConv.isOfficialChannel) },
                                                        onRemoveMember = { uid -> collTalkViewModel.removeMemberFromConversation(activeConv.id, uid) },
                                                        onUpdateMemberRole = { uid, role -> collTalkViewModel.updateMemberRole(activeConv.id, uid, role) },
                                                        onUpdateDetails = { title, desc, invites, disc ->
                                                            collTalkViewModel.updateConversationInfo(activeConv.id, title, desc, invites, disc)
                                                        },
                                                        onResolveJoinRequest = { reqUid, approve ->
                                                            collTalkViewModel.resolveJoinRequest(activeConv.id, reqUid, approve, activeConv.isOfficialChannel)
                                                        },
                                                        onOpenProject = { openProjectById(it) },
                                                        onOpenOpportunity = { openOpportunityById(it) }
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        ChatsScreen(
                                            uiState = uiState,
                                            selectedConversationId = null,
                                            onOpenConversation = { conv ->
                                                openConversation(conv.id, isExpanded = false)
                                            },
                                            onStartDirectChat = { peer ->
                                                collTalkViewModel.startDirectChatWithUser(peer) { convId ->
                                                    openConversation(convId, isExpanded = false)
                                                }
                                            },
                                            onLookupUsername = { handle ->
                                                collTalkViewModel.lookupAndMessageByUsername(handle) { convId ->
                                                    openConversation(convId, isExpanded = false)
                                                }
                                            },
                                            onBlockUser = { uid, name -> collTalkViewModel.blockUser(uid, name) },
                                            onOpenContactsDiscovery = { activeOverlay = ActiveOverlay.ContactsAndDiscovery },
                                            onOpenSearch = { activeOverlay = ActiveOverlay.UniversalSearch },
                                            onOpenNotifications = { activeOverlay = ActiveOverlay.Notifications },
                                            onOpenAiAssistant = { activeOverlay = ActiveOverlay.AiAssistant },
                                            onOpenSettings = {
                                                openProfileSettings = true
                                                currentTab = MainTab.PROFILE
                                            },
                                            onChatAction = { conv, action ->
                                                collTalkViewModel.updateChatMeta(conv, action)
                                            },
                                            onAssignToFolder = { conv, folder ->
                                                collTalkViewModel.assignConversationToFolder(conv, folder)
                                            },
                                            onAddCustomFolder = { collTalkViewModel.addCustomFolder(it) },
                                            onCreateConversation = { name, kind, memberUids, desc ->
                                                collTalkViewModel.createSharedConversation(
                                                    title = name,
                                                    kind = kind,
                                                    memberUids = memberUids,
                                                    description = desc
                                                ) { convId ->
                                                    openConversation(convId, isExpanded = false)
                                                }
                                            }
                                        )
                                    }
                                }

                                MainTab.EXPLORE -> {
                                    ExploreScreen(
                                        uiState = uiState,
                                        storageRepository = collTalkViewModel.storageRepo,
                                        onOpenSearch = { activeOverlay = ActiveOverlay.UniversalSearch },
                                        onOpenNotifications = { activeOverlay = ActiveOverlay.Notifications },
                                        onOpenFindPeople = { activeOverlay = ActiveOverlay.ContactsAndDiscovery },
                                        onOpenCommunities = {
                                            activeOverlay = ActiveOverlay.CampusModule(module = CampusSubModule.COMMUNITIES)
                                        },
                                        onSelectMode = { collTalkViewModel.setExploreMode(it) },
                                        onToggleMyCampus = { collTalkViewModel.setExploreMyCampusOnly(it) },
                                        onSelectTopic = { collTalkViewModel.setExploreTopicFilter(it) },
                                        onToggleChronological = { collTalkViewModel.setExploreChronological(it) },
                                        onRefreshFeed = {
                                            collTalkViewModel.refreshExploreFeed(reset = true)
                                            collTalkViewModel.refreshStories()
                                        },
                                        onLoadMoreFeed = { collTalkViewModel.refreshExploreFeed(reset = false) },
                                        onSelectPostForDetail = { collTalkViewModel.selectPostForDetail(it) },
                                        onSelectStoryForViewers = { collTalkViewModel.selectStoryForViewers(it) },
                                        onReactToPost = { postId, reaction ->
                                            collTalkViewModel.reactToPost(postId, reaction)
                                        },
                                        onAddThreadedComment = { postId, text, parentId, replyToName ->
                                            collTalkViewModel.addThreadedCommentToPost(postId, text, parentId, replyToName)
                                        },
                                        onVotePoll = { postId, optionIndex ->
                                            collTalkViewModel.voteOnPostPoll(postId, optionIndex)
                                        },
                                        onToggleSave = { post ->
                                            collTalkViewModel.toggleSaved(
                                                targetId = post.id,
                                                title = post.caption.take(48),
                                                subtitle = "${post.authorName} · ${post.category}",
                                                category = post.category.ifBlank { "Explore" }
                                            )
                                        },
                                        onShareToConversation = { post, convId ->
                                            collTalkViewModel.sharePostToConversation(post, convId)
                                            openConversation(convId, isExpanded)
                                        },
                                        onEditPost = { postId, caption, category, visibility, skillsCsv, topicsCsv, repoLink ->
                                            collTalkViewModel.editSocialPost(
                                                postId = postId,
                                                caption = caption,
                                                category = category,
                                                visibility = visibility,
                                                skillsCsv = skillsCsv,
                                                topicsCsv = topicsCsv,
                                                repoLink = repoLink
                                            )
                                        },
                                        onDeletePost = { collTalkViewModel.deleteSocialPost(it) },
                                        onHideOrNotInterested = { postId, reason ->
                                            collTalkViewModel.hideOrNotInterestedPost(postId, reason)
                                        },
                                        onMuteTopic = { collTalkViewModel.muteExploreTopic(it) },
                                        onReportPost = { title ->
                                            collTalkViewModel.submitReport(title, "Reported from Explore feed", "post")
                                        },
                                        onFollowAuthor = { uid, name -> collTalkViewModel.followUser(uid, name) },
                                        onUnfollowAuthor = { uid, name -> collTalkViewModel.unfollowUser(uid, name) },
                                        onSaveDraft = { draftId, type, caption, category, topicsCsv, skillsCsv, repoLink, visibility, communityId, uris, pollOptions ->
                                            collTalkViewModel.savePostDraft(
                                                draftId = draftId,
                                                contentType = type,
                                                caption = caption,
                                                category = category,
                                                topicsCsv = topicsCsv,
                                                skillsCsv = skillsCsv,
                                                repoLink = repoLink,
                                                visibility = visibility,
                                                communityId = communityId,
                                                mediaUris = uris,
                                                pollOptions = pollOptions
                                            )
                                        },
                                        onDeleteDraft = { collTalkViewModel.deletePostDraft(it) },
                                        onClearPublishError = { collTalkViewModel.clearPublishError() },
                                        onPublishContent = { type, caption, category, visibility, communityId, skillsCsv, topicsCsv, repoLink, pollOptions, mediaUris, draftIdToClear, onPublished ->
                                            collTalkViewModel.publishContentViaPipeline(
                                                context = context,
                                                contentType = type,
                                                caption = caption,
                                                category = category,
                                                visibility = visibility,
                                                communityId = communityId,
                                                skillsCsv = skillsCsv,
                                                topicsCsv = topicsCsv,
                                                repoLink = repoLink,
                                                pollOptions = pollOptions,
                                                mediaUris = mediaUris,
                                                draftIdToClear = draftIdToClear,
                                                onPublished = onPublished
                                            )
                                        },
                                        onMarkStorySeen = { collTalkViewModel.markStorySeen(it) },
                                        onDeleteStory = { collTalkViewModel.deleteStory(it) },
                                        onOpenProject = { openProjectById(it) },
                                        onOpenEvent = { openEventById(it) }
                                    )
                                }

                                MainTab.CAMPUS -> {
                                    CampusScreen(
                                        uiState = uiState,
                                        onOpenSearch = { activeOverlay = ActiveOverlay.UniversalSearch },
                                        onOpenNotifications = { activeOverlay = ActiveOverlay.Notifications },
                                        onOpenModule = { module ->
                                            activeOverlay = ActiveOverlay.CampusModule(module = module)
                                        },
                                        onOpenNoticeDetail = { notice ->
                                            activeOverlay = ActiveOverlay.CampusModule(
                                                module = CampusSubModule.OFFICIAL_NEWS,
                                                notice = notice
                                            )
                                        },
                                        onToggleSaveNotice = { notice ->
                                            collTalkViewModel.toggleSaved(
                                                targetId = notice.id,
                                                title = notice.headline,
                                                subtitle = notice.publisher,
                                                category = "Official News"
                                            )
                                        },
                                        onOpenEventDetail = { event ->
                                            activeOverlay = ActiveOverlay.CampusModule(
                                                module = CampusSubModule.EVENT_HUB,
                                                event = event
                                            )
                                        },
                                        onOpenInstitutionDirectory = {
                                            activeOverlay = ActiveOverlay.InstitutionDirectory
                                        },
                                        onOpenInstitutionAdmin = {
                                            activeOverlay = ActiveOverlay.InstitutionAdmin
                                        }
                                    )
                                }

                                MainTab.CAREER -> {
                                    CareerHubScreen(
                                        uiState = uiState,
                                        onOpenSearch = { activeOverlay = ActiveOverlay.UniversalSearch },
                                        onOpenNotifications = { activeOverlay = ActiveOverlay.Notifications },
                                        onOpenModule = { module ->
                                            activeOverlay = ActiveOverlay.CareerModule(module = module)
                                        },
                                        onOpenOpportunityDetail = { opp ->
                                            activeOverlay = ActiveOverlay.CareerModule(
                                                module = CareerSubModule.OPPORTUNITY_ENGINE,
                                                opportunity = opp
                                            )
                                        },
                                        onToggleSaveOpportunity = { opp ->
                                            collTalkViewModel.toggleSavedCareerItem(
                                                targetId = opp.id,
                                                targetType = "opportunity",
                                                title = opp.title,
                                                subtitle = opp.organization,
                                            )
                                        }
                                    )
                                }

                                MainTab.PROFILE -> {
                                    ProfileScreen(
                                        uiState = uiState,
                                        storageRepository = collTalkViewModel.storageRepo,
                                        currentThemeMode = currentThemeMode,
                                        openSettingsInitially = openProfileSettings,
                                        onSettingsConsumed = { openProfileSettings = false },
                                        onOpenEditProfile = { activeOverlay = ActiveOverlay.EditProfile },
                                        onOpenPrivacySettings = { activeOverlay = ActiveOverlay.PrivacySettings },
                                        onOpenAppearance = { activeOverlay = ActiveOverlay.AppearanceSettings },
                                        onOpenAccountSecurity = { activeOverlay = ActiveOverlay.AccountSecurity },
                                        onOpenSafetyModeration = { activeOverlay = ActiveOverlay.SafetyModeration },
                                        onOpenContactsDiscovery = { activeOverlay = ActiveOverlay.ContactsAndDiscovery },
                                        onOpenDiagnostics = if (FeatureFlags.diagnosticsEnabled) {
                                            { activeOverlay = ActiveOverlay.DevDiagnostics }
                                        } else null,
                                        onOpenOtherUserProfile = { targetUid ->
                                            collTalkViewModel.loadOtherUserProfile(targetUid)
                                            activeOverlay = ActiveOverlay.OtherUserProfile(targetUid)
                                        },
                                        onUploadPortfolioMedia = { uri, vis, cb ->
                                            collTalkViewModel.uploadPortfolioAttachment(context, uri, vis, cb)
                                        },
                                        onSavePortfolioItem = { existingId, type, title, desc, org, start, end, ongoing, mediaUrls, mediaPaths, links, vis, reqVerify ->
                                            collTalkViewModel.upsertPortfolioItem(
                                                existingId = existingId,
                                                type = type,
                                                title = title,
                                                description = desc,
                                                organization = org,
                                                startDate = start,
                                                endDate = end,
                                                ongoing = ongoing,
                                                mediaUrls = mediaUrls,
                                                mediaStoragePaths = mediaPaths,
                                                externalLinks = links,
                                                visibility = vis,
                                                requestVerification = reqVerify
                                            )
                                        },
                                        onDeletePortfolioItem = { itemId ->
                                            collTalkViewModel.deletePortfolioItem(itemId)
                                        },
                                        onSubmitVerification = { email, enrollId ->
                                            collTalkViewModel.submitVerificationRequest(email, enrollId)
                                        },
                                        onOpenAiAssistant = { activeOverlay = ActiveOverlay.AiAssistant },
                                        onSignOut = {
                                            scope.launch {
                                                collTalkViewModel.clearLocalSessionCacheOnLogout()
                                                FcmTokenManager.removeCurrentTokenOnLogout(context)
                                                signOutUser(credentialManager = credentialManager, scope = scope)
                                            }
                                        },
                                        onDeleteAccount = {
                                            collTalkViewModel.deleteAccount(context) {
                                                signOutUser(credentialManager = credentialManager, scope = scope)
                                            }
                                        },
                                        onApproveFollowRequest = { uid, name -> collTalkViewModel.approveFollowRequest(uid, name) },
                                        onDeclineFollowRequest = { uid -> collTalkViewModel.declineFollowRequest(uid) },
                                        onUnfollowUser = { uid, name -> collTalkViewModel.unfollowUser(uid, name) },
                                        onAcceptConnectionRequest = { uid, name -> collTalkViewModel.acceptConnectionRequest(uid, name) },
                                        onDeclineConnectionRequest = { uid -> collTalkViewModel.declineConnectionRequest(uid) },
                                        onRemoveConnection = { uid, name -> collTalkViewModel.removeConnection(uid, name) }
                                    )
                                }
                            }
                        }
                    }

                    // Global non-blocking Error & Retry banner for failed backend queries (never falls back to demo data)
                    val bannerMessage = uiState.errorMessage
                    if (bannerMessage != null && activeOverlay == ActiveOverlay.None) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 8.dp)
                        ) {
                            CollTalkErrorRetryBanner(
                                message = bannerMessage,
                                retryable = uiState.errorState?.retryable ?: true,
                                onRetry = { collTalkViewModel.retrySync() },
                                onDismiss = { collTalkViewModel.clearError() }
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class NavTabMeta(
    val tab: MainTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val PrimaryTabs = listOf(
    NavTabMeta(MainTab.CHATS, Icons.Rounded.Forum, Icons.Outlined.Forum),
    NavTabMeta(MainTab.EXPLORE, Icons.Rounded.Explore, Icons.Outlined.Explore),
    NavTabMeta(MainTab.CAMPUS, Icons.Rounded.School, Icons.Outlined.School),
    NavTabMeta(MainTab.CAREER, Icons.Rounded.Work, Icons.Outlined.WorkOutline),
    NavTabMeta(MainTab.PROFILE, Icons.Rounded.Person, Icons.Outlined.PersonOutline)
)

@Composable
private fun CollTalkBottomBar(
    currentTab: MainTab,
    unreadChatsCount: Int,
    onSelectTab: (MainTab) -> Unit
) {
    val ext = LocalCollTalkColors.current
    Column(modifier = Modifier.background(MaterialTheme.colorScheme.background)) {
        ThinHairlineDivider()
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets.navigationBars
        ) {
            PrimaryTabs.forEach { item ->
                val selected = currentTab == item.tab
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelectTab(item.tab) },
                    modifier = Modifier.testTag("nav_tab_${item.tab.name.lowercase()}"),
                    icon = {
                        if (item.tab == MainTab.CHATS && unreadChatsCount > 0 && !selected) {
                            BadgedBox(
                                badge = {
                                    Badge(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = Color.White
                                    ) {
                                        Text(
                                            text = if (unreadChatsCount > 99) "99+" else unreadChatsCount.toString(),
                                            fontSize = 9.sp
                                        )
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = item.unselectedIcon,
                                    contentDescription = item.tab.label,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        } else {
                            Icon(
                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = item.tab.label,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    },
                    label = {
                        Text(
                            text = item.tab.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            maxLines = 1
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        unselectedIconColor = ext.textSecondary,
                        unselectedTextColor = ext.textSecondary,
                        indicatorColor = Color.Transparent
                    )
                )
            }
        }
    }
}

@Composable
private fun CollTalkNavigationRail(
    currentTab: MainTab,
    unreadChatsCount: Int,
    onSelectTab: (MainTab) -> Unit,
    onOpenAi: () -> Unit
) {
    val ext = LocalCollTalkColors.current
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.background,
        header = {
            Column(
                modifier = Modifier.padding(top = 12.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CollTalkLogoMark(size = 40.dp)
                FilledTonalIconButton(
                    onClick = onOpenAi,
                    modifier = Modifier.testTag("rail_ai_button")
                ) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = "CollTalk AI Assistant",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    ) {
        PrimaryTabs.forEach { item ->
            val selected = currentTab == item.tab
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(item.tab) },
                modifier = Modifier.testTag("rail_tab_${item.tab.name.lowercase()}"),
                icon = {
                    if (item.tab == MainTab.CHATS && unreadChatsCount > 0 && !selected) {
                        BadgedBox(
                            badge = {
                                Badge(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = Color.White
                                ) {
                                    Text(unreadChatsCount.toString(), fontSize = 9.sp)
                                }
                            }
                        ) {
                            Icon(item.unselectedIcon, contentDescription = item.tab.label)
                        }
                    } else {
                        Icon(
                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                            contentDescription = item.tab.label
                        )
                    }
                },
                label = { Text(item.tab.label, style = MaterialTheme.typography.labelSmall) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    unselectedIconColor = ext.textSecondary,
                    unselectedTextColor = ext.textSecondary,
                    indicatorColor = ext.primarySoft
                )
            )
        }
    }
}
