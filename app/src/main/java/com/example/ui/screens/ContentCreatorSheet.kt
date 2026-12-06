package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.data.FeatureFlags
import com.example.data.local.PostDraftEntity
import com.example.data.model.CampusCommunityItem
import com.example.data.model.SocialContentType
import com.example.data.model.VideoUploadPolicy
import com.example.media.CameraCaptureDialog
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState

private data class AudienceOption(val wire: String, val label: String, val desc: String)

private val AudienceOptions = listOf(
    AudienceOption("public", "Public", "Visible across CollTalk Explore"),
    AudienceOption("institution", "My Institution", "Visible to peers at your institution"),
    AudienceOption("community", "Community", "Visible to members of selected community"),
    AudienceOption("connections", "Connections", "Visible only to accepted connections"),
    AudienceOption("private", "Private", "Visible only to you")
)

private val CreatorCategories = listOf(
    "Campus Life",
    "Projects",
    "Research",
    "Clubs",
    "Events",
    "Achievements",
    "Career & Internships"
)

/**
 * Full Phase 4 Content Creator Studio supporting all 10 SRS content types, CameraX capture,
 * zero-permission Android Photo Picker (single & multi-photo & short video), Room drafts,
 * audience controls, poll builder, and 12-step publishing progress + retry.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContentCreatorDialog(
    uiState: CollTalkUiState,
    initialContentType: SocialContentType = SocialContentType.TEXT_UPDATE,
    onDismiss: () -> Unit,
    onSaveDraft: (
        draftId: String,
        contentType: SocialContentType,
        caption: String,
        category: String,
        topicsCsv: String,
        skillsCsv: String,
        repoLink: String,
        visibility: String,
        communityId: String,
        mediaUris: List<Uri>,
        pollOptions: List<String>
    ) -> Unit,
    onDeleteDraft: (String) -> Unit,
    onClearPublishError: () -> Unit,
    onPublish: (
        contentType: SocialContentType,
        caption: String,
        category: String,
        visibility: String,
        communityId: String,
        skillsCsv: String,
        topicsCsv: String,
        repoLink: String,
        pollOptions: List<String>,
        mediaUris: List<Uri>,
        draftIdToClear: String?
    ) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalCollTalkColors.current

    var activeDraftId by remember { mutableStateOf<String?>(null) }
    var contentType by remember { mutableStateOf(initialContentType) }
    var caption by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(initialContentType.defaultCategory) }
    var visibility by remember { mutableStateOf("public") }
    var selectedCommunityId by remember { mutableStateOf("") }
    var skillsCsv by remember { mutableStateOf("") }
    var topicsCsv by remember { mutableStateOf("") }
    var repoLink by remember { mutableStateOf("") }
    var pollOptions by remember { mutableStateOf(listOf("", "")) }
    var mediaUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var showDraftsPicker by remember { mutableStateOf(false) }
    var showCameraDialog by remember { mutableStateOf(false) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val singleMediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            mediaUris = listOf(uri)
        }
    }

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(FeatureFlags.MAX_POST_MEDIA_ITEMS)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            mediaUris = uris.take(FeatureFlags.MAX_POST_MEDIA_ITEMS)
        }
    }

    fun loadDraft(draft: PostDraftEntity) {
        activeDraftId = draft.draftId
        contentType = SocialContentType.fromWire(draft.contentType)
        caption = draft.caption
        category = draft.category.ifBlank { contentType.defaultCategory }
        visibility = draft.visibility.ifBlank { "public" }
        selectedCommunityId = draft.communityId
        skillsCsv = draft.skillsCsv
        topicsCsv = draft.topicsCsv
        repoLink = draft.repoLink
        mediaUris = draft.mediaUrisEncoded.lines().filter { it.isNotBlank() }.map { Uri.parse(it) }
        val parsedPoll = draft.pollOptionsEncoded.lines().filter { it.isNotBlank() }
        pollOptions = if (parsedPoll.size >= 2) parsedPoll else listOf("", "")
        showDraftsPicker = false
        onClearPublishError()
    }

    fun triggerPublish() {
        onPublish(
            contentType,
            caption,
            category,
            visibility,
            if (visibility == "community") selectedCommunityId else "",
            skillsCsv,
            topicsCsv,
            repoLink,
            if (contentType == SocialContentType.POLL) pollOptions.filter { it.isNotBlank() } else emptyList(),
            mediaUris,
            activeDraftId
        )
    }

    Dialog(
        onDismissRequest = { if (!uiState.isPublishingPost) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = if (contentType == SocialContentType.STORY) "Create 24h Story" else "Create Update",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = contentType.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.textSecondary
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = { if (!uiState.isPublishingPost) onDismiss() },
                            modifier = Modifier.testTag("creator_close_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close creator")
                        }
                    },
                    actions = {
                        if (uiState.postDrafts.isNotEmpty()) {
                            TextButton(
                                onClick = { showDraftsPicker = !showDraftsPicker },
                                modifier = Modifier.testTag("creator_drafts_toggle")
                            ) {
                                Text("Drafts (${uiState.postDrafts.size})")
                            }
                        }
                        TextButton(
                            onClick = {
                                val id = activeDraftId ?: "draft_${System.currentTimeMillis()}"
                                activeDraftId = id
                                onSaveDraft(
                                    id,
                                    contentType,
                                    caption,
                                    category,
                                    topicsCsv,
                                    skillsCsv,
                                    repoLink,
                                    visibility,
                                    if (visibility == "community") selectedCommunityId else "",
                                    mediaUris,
                                    pollOptions
                                )
                            },
                            enabled = !uiState.isPublishingPost && (caption.isNotBlank() || mediaUris.isNotEmpty()),
                            modifier = Modifier.testTag("creator_save_draft_button")
                        ) {
                            Text("Save Draft")
                        }
                    }
                )
            },
            bottomBar = {
                Surface(
                    tonalElevation = 3.dp,
                    shadowElevation = 4.dp,
                    modifier = Modifier.navigationBarsPadding()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (uiState.isPublishingPost) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = uiState.publishStepLabel.ifBlank { "Publishing..." },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "${(uiState.publishProgress * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.textSecondary
                                )
                            }
                            LinearProgressIndicator(
                                progress = { uiState.publishProgress.coerceIn(0.05f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (!uiState.publishError.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = uiState.publishError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { triggerPublish() }) {
                                        Text("Retry")
                                    }
                                }
                            }
                        }

                        val canPublish = !uiState.isPublishingPost && when (contentType) {
                            SocialContentType.STORY -> mediaUris.isNotEmpty()
                            SocialContentType.VIDEO -> mediaUris.isNotEmpty()
                            SocialContentType.POLL -> caption.isNotBlank() && pollOptions.count { it.isNotBlank() } >= 2
                            else -> caption.isNotBlank() || mediaUris.isNotEmpty()
                        }
                        Button(
                            onClick = { triggerPublish() },
                            enabled = canPublish,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("creator_publish_button")
                        ) {
                            Icon(Icons.Rounded.Publish, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (contentType == SocialContentType.STORY) "Publish 24h Story" else "Publish Update",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(innerPadding)
                    .imePadding(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Saved Local Drafts panel
                if (showDraftsPicker && uiState.postDrafts.isNotEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, ext.divider)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Saved Local Drafts", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                uiState.postDrafts.forEach { draft ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { loadDraft(draft) }
                                            .padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = SocialContentType.fromWire(draft.contentType).label + " · " + draft.category,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = draft.caption.ifBlank { "(Media draft)" },
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { onDeleteDraft(draft.draftId) }) {
                                            Icon(Icons.Outlined.Delete, contentDescription = "Delete draft", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 1. All 10 SRS Content Types selector
                item {
                    Text("Content Type", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SocialContentType.entries) { type ->
                            FilterChip(
                                selected = contentType == type,
                                onClick = {
                                    contentType = type
                                    category = type.defaultCategory
                                    onClearPublishError()
                                },
                                label = { Text(type.label) },
                                modifier = Modifier.testTag("creator_type_${type.wireValue}")
                            )
                        }
                    }
                }

                // 2. Staging bandwidth / duration notice for videos & stories
                if (contentType == SocialContentType.VIDEO || contentType == SocialContentType.STORY) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(
                                    text = if (contentType == SocialContentType.STORY) {
                                        "Stories expire automatically after 24 hours. Photos up to 10 MB; short videos up to 60s / 25 MB."
                                    } else {
                                        VideoUploadPolicy.BANDWIDTH_NOTICE_TEXT
                                    },
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }

                // 3. Media Selection (CameraX + Zero-Permission Photo Picker)
                item {
                    Text("Media", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (!hasCameraPermission) {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                                showCameraDialog = true
                            },
                            modifier = Modifier.weight(1f).testTag("creator_camera_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Camera")
                        }
                        OutlinedButton(
                            onClick = {
                                when {
                                    contentType == SocialContentType.VIDEO ->
                                        singleMediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                                    contentType == SocialContentType.STORY ->
                                        singleMediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                                    contentType.supportsMultipleMedia ->
                                        multiPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    else ->
                                        singleMediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("creator_gallery_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = if (contentType == SocialContentType.VIDEO) Icons.Outlined.VideoLibrary else Icons.Outlined.PhotoLibrary,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                when {
                                    contentType == SocialContentType.VIDEO -> "Pick Video"
                                    contentType.supportsMultipleMedia -> "Pick Photos"
                                    else -> "Pick Media"
                                }
                            )
                        }
                    }

                    if (mediaUris.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            itemsIndexed(mediaUris) { idx, uri ->
                                Box(
                                    modifier = Modifier
                                        .size(104.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                ) {
                                    AsyncImage(
                                        model = uri,
                                        contentDescription = "Selected media ${idx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.65f),
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .size(26.dp)
                                            .clickable {
                                                mediaUris = mediaUris.toMutableList().apply { removeAt(idx) }
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Remove media", tint = Color.White, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. Caption / Question / Prompt input
                item {
                    val captionLabel = when (contentType) {
                        SocialContentType.ACADEMIC_QUESTION -> "Ask your academic question"
                        SocialContentType.POLL -> "Poll question"
                        SocialContentType.PROJECT_SHOWCASE -> "Project summary & technical details"
                        SocialContentType.RESEARCH_UPDATE -> "Research progress & findings"
                        SocialContentType.ACHIEVEMENT -> "Describe your milestone or award"
                        SocialContentType.STORY -> "Story caption (optional)"
                        else -> "What's happening on campus?"
                    }
                    OutlinedTextField(
                        value = caption,
                        onValueChange = { caption = it.take(2000) },
                        label = { Text(captionLabel) },
                        minLines = if (contentType == SocialContentType.STORY) 2 else 4,
                        maxLines = 8,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("creator_caption_input")
                    )
                }

                // 5. Poll Options Builder
                if (contentType == SocialContentType.POLL) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Poll Options (2 to 6)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            pollOptions.forEachIndexed { idx, opt ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedTextField(
                                        value = opt,
                                        onValueChange = { v ->
                                            pollOptions = pollOptions.toMutableList().apply { this[idx] = v.take(120) }
                                        },
                                        label = { Text("Option ${idx + 1}") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (pollOptions.size > 2) {
                                        IconButton(onClick = {
                                            pollOptions = pollOptions.toMutableList().apply { removeAt(idx) }
                                        }) {
                                            Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = "Remove option")
                                        }
                                    }
                                }
                            }
                            if (pollOptions.size < 6) {
                                OutlinedButton(onClick = { pollOptions = pollOptions + "" }) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Add option")
                                }
                            }
                        }
                    }
                }

                // 6. Category & Audience selector
                if (contentType != SocialContentType.STORY) {
                    item {
                        Text("Category", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(CreatorCategories) { cat ->
                                FilterChip(
                                    selected = category == cat,
                                    onClick = { category = cat },
                                    label = { Text(cat) }
                                )
                            }
                        }
                    }
                }

                item {
                    Text("Audience", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AudienceOptions) { aud ->
                            FilterChip(
                                selected = visibility == aud.wire,
                                onClick = { visibility = aud.wire },
                                label = { Text(aud.label) },
                                modifier = Modifier.testTag("creator_audience_${aud.wire}")
                            )
                        }
                    }
                    val activeAudDesc = AudienceOptions.firstOrNull { it.wire == visibility }?.desc.orEmpty()
                    if (activeAudDesc.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(activeAudDesc, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                    }
                    if (visibility == "community") {
                        Spacer(Modifier.height(8.dp))
                        val eligibleCommunities: List<CampusCommunityItem> = uiState.communities
                            .filter { it.id in uiState.joinedCommunityIds }
                        if (eligibleCommunities.isEmpty()) {
                            Text(
                                text = "Join a community first in Campus Hub to publish community-only updates.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(eligibleCommunities) { comm ->
                                    FilterChip(
                                        selected = selectedCommunityId == comm.id,
                                        onClick = { selectedCommunityId = comm.id },
                                        label = { Text(comm.name) }
                                    )
                                }
                            }
                        }
                    }
                }

                // 7. Topics, Skills & Optional Repo Link
                if (contentType != SocialContentType.STORY) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = topicsCsv,
                                onValueChange = { topicsCsv = it.take(180) },
                                label = { Text("Topics (comma separated, e.g. AI, Robotics)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = skillsCsv,
                                onValueChange = { skillsCsv = it.take(180) },
                                label = { Text("Skills (comma separated, e.g. Kotlin, PyTorch)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (contentType == SocialContentType.PROJECT_SHOWCASE ||
                                contentType == SocialContentType.RESEARCH_UPDATE ||
                                contentType == SocialContentType.ACHIEVEMENT
                            ) {
                                OutlinedTextField(
                                    value = repoLink,
                                    onValueChange = { repoLink = it.take(240) },
                                    label = { Text("Repository / Paper URL (optional)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCameraDialog) {
        CameraCaptureDialog(
            hasCameraPermission = hasCameraPermission,
            onRequestPermission = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
            onDismiss = { showCameraDialog = false },
            onSendCapturedPhoto = { file, capturedCaption ->
                val fileUri = Uri.fromFile(file)
                mediaUris = if (contentType.supportsMultipleMedia) {
                    (mediaUris + fileUri).take(FeatureFlags.MAX_POST_MEDIA_ITEMS)
                } else {
                    listOf(fileUri)
                }
                if (caption.isBlank() && capturedCaption.isNotBlank()) {
                    caption = capturedCaption
                }
                showCameraDialog = false
            }
        )
    }
}
