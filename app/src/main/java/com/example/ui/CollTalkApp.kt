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
    data object Notifications : ActiveOverlay
    data object AppearanceSettings : ActiveOverlay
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
                    AiAssistantViewModel(AiAssistantRepository())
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
                        aiViewModel = aiViewModel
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
    aiViewModel: AiAssistantViewModel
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
                collTalkViewModel.resolveProfileLinkOrHandle(handle) { peer ->
                    collTalkViewModel.startDirectChatWithUser(peer) { convId ->
                        openConversation(convId, isExpanded)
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
                                initialNotice = overlay.notice,
                                initialEvent = overlay.event,
                                onBack = { activeOverlay = ActiveOverlay.None },
                                onToggleSave = { id, title, subtitle, category ->
                                    collTalkViewModel.toggleSaved(id, title, subtitle, category)
                                },
                                onToggleCommunity = { collTalkViewModel.toggleCommunityMembership(it) },
                                onOpenChatById = { openConversation(it, isExpanded) },
                                onRegisterEvent = { ev, team -> collTalkViewModel.registerForEvent(ev, team) },
                                onPostAnonymousQuestion = { cat, title, body ->
                                    collTalkViewModel.postAnonymousQuestion(cat, title, body)
                                },
                                onReportContent = { target ->
                                    collTalkViewModel.submitReport(target, "Flagged from Campus module", "community")
                                }
                            )
                        }

                        is ActiveOverlay.CareerModule -> {
                            CareerModuleScreen(
                                module = overlay.module,
                                uiState = uiState,
                                initialOpportunity = overlay.opportunity,
                                initialProject = overlay.project,
                                onBack = { activeOverlay = ActiveOverlay.None },
                                onApplyOpportunity = { opp, note -> collTalkViewModel.applyToOpportunity(opp, note) },
                                onToggleSave = { id, title, subtitle, category ->
                                    collTalkViewModel.toggleSaved(id, title, subtitle, category)
                                },
                                onApplyProject = { proj, role, pitch ->
                                    collTalkViewModel.applyToProject(proj, role, pitch)
                                },
                                onRequestMentorship = { mentor, obj ->
                                    collTalkViewModel.requestMentorship(mentor, obj)
                                },
                                onSubmitSponsorship = { sponsor, eventName, details ->
                                    collTalkViewModel.submitSponsorshipProposal(sponsor, eventName, details)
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
                                            attachmentRefId = refId
                                        )
                                        openConversation(targetConvId, isExpanded)
                                    }
                                }
                            )
                        }

                        ActiveOverlay.AiAssistant -> {
                            AiAssistantScreen(
                                viewModel = aiViewModel,
                                studentContextSummary = studentContextSummary,
                                onBack = { activeOverlay = ActiveOverlay.None }
                            )
                        }

                        ActiveOverlay.UniversalSearch -> {
                            UniversalSearchScreen(
                                uiState = uiState,
                                onBack = { activeOverlay = ActiveOverlay.None },
                                onOpenChat = { openConversation(it, isExpanded) },
                                onStartDirectChat = { peer ->
                                    collTalkViewModel.startDirectChatWithUser(peer) { convId ->
                                        openConversation(convId, isExpanded)
                                    }
                                },
                                onOpenContactsDiscovery = { activeOverlay = ActiveOverlay.ContactsAndDiscovery },
                                onOpenProject = { openProjectById(it) },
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
                                        collTalkViewModel.startDirectChatWithUser(peer) { convId ->
                                            openConversation(convId, isExpanded)
                                        }
                                    }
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

                        ActiveOverlay.Notifications -> {
                            NotificationsScreen(
                                notifications = uiState.notifications,
                                onBack = { activeOverlay = ActiveOverlay.None },
                                onMarkAllRead = { collTalkViewModel.markAllNotificationsRead() },
                                onOpenNotification = { item ->
                                    collTalkViewModel.markNotificationRead(item.id)
                                    when {
                                        item.targetId?.startsWith("conv_") == true -> openConversation(item.targetId, isExpanded)
                                        item.targetId?.startsWith("notice_") == true -> openNoticeById(item.targetId)
                                        item.targetId?.startsWith("opp_") == true -> openOpportunityById(item.targetId)
                                        item.targetId?.startsWith("event_") == true -> openEventById(item.targetId)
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
                                        onOpenSearch = { activeOverlay = ActiveOverlay.UniversalSearch },
                                        onOpenNotifications = { activeOverlay = ActiveOverlay.Notifications },
                                        onToggleLike = { collTalkViewModel.toggleLikePost(it) },
                                        onAddComment = { id, text -> collTalkViewModel.addCommentToPost(id, text) },
                                        onToggleSave = { post ->
                                            collTalkViewModel.toggleSaved(
                                                targetId = post.id,
                                                title = post.caption.take(48),
                                                subtitle = "${post.authorName} · ${post.category}",
                                                category = "Explore"
                                            )
                                        },
                                        onCreatePost = { category, caption, mediaKey, repoLink, skills ->
                                            collTalkViewModel.createSocialPost(
                                                category = category,
                                                caption = caption,
                                                mediaKey = mediaKey,
                                                repoLink = repoLink,
                                                skillsText = skills
                                            )
                                        },
                                        onMarkStorySeen = { collTalkViewModel.markStorySeen(it) },
                                        onOpenProject = { openProjectById(it) },
                                        onOpenEvent = { openEventById(it) },
                                        onReportPost = { title ->
                                            collTalkViewModel.submitReport(title, "Reported from Explore feed", "post")
                                        }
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
                                            collTalkViewModel.toggleSaved(
                                                targetId = opp.id,
                                                title = opp.title,
                                                subtitle = opp.organization,
                                                category = "Opportunity"
                                            )
                                        }
                                    )
                                }

                                MainTab.PROFILE -> {
                                    ProfileScreen(
                                        uiState = uiState,
                                        currentThemeMode = currentThemeMode,
                                        openSettingsInitially = openProfileSettings,
                                        onSettingsConsumed = { openProfileSettings = false },
                                        onOpenAppearance = { activeOverlay = ActiveOverlay.AppearanceSettings },
                                        onOpenAccountSecurity = { activeOverlay = ActiveOverlay.AccountSecurity },
                                        onOpenContactsDiscovery = { activeOverlay = ActiveOverlay.ContactsAndDiscovery },
                                        onOpenDiagnostics = if (FeatureFlags.diagnosticsEnabled) {
                                            { activeOverlay = ActiveOverlay.DevDiagnostics }
                                        } else null,
                                        onUpdateProfile = { fullName, username, institution, programme, bio, github, skills ->
                                            collTalkViewModel.updateProfileDetails(
                                                fullName = fullName,
                                                username = username,
                                                institution = institution,
                                                programme = programme,
                                                bio = bio,
                                                githubUrl = github,
                                                skillsCsv = skills
                                            )
                                        },
                                        onUploadProfilePhoto = { uri ->
                                            collTalkViewModel.uploadProfilePhoto(context, uri)
                                        },
                                        onChangeThemeMode = { modeKey ->
                                            onSelectThemeMode(ThemeMode.fromStorageKey(modeKey))
                                        },
                                        onSubmitVerification = { email, enrollId ->
                                            collTalkViewModel.submitVerificationRequest(email, enrollId)
                                        },
                                        onOpenProject = { proj ->
                                            activeOverlay = ActiveOverlay.CareerModule(
                                                module = CareerSubModule.PROJECT_MARKETPLACE,
                                                project = proj
                                            )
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
                                        }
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
