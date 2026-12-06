package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.data.model.PortfolioLinkDoc
import com.example.data.model.ProfileValidation
import com.example.data.model.UserProfileDoc
import com.example.data.model.UsernameAvailability
import com.example.media.CropMode
import com.example.media.ProfileImageCropDialog
import com.example.media.ProfileImageHelper
import com.example.ui.theme.LocalCollTalkColors
import kotlinx.coroutines.delay
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileEditorScreen(
    profile: UserProfileDoc,
    usernameAvailability: UsernameAvailability,
    isUploadingPhoto: Boolean,
    onCheckUsername: (String) -> Unit,
    onUploadAvatarFile: (File) -> Unit,
    onUploadCoverFile: (File) -> Unit,
    onSaveProfile: (
        fullName: String,
        username: String,
        pronouns: String,
        bio: String,
        institution: String,
        campus: String,
        faculty: String,
        department: String,
        programme: String,
        graduationYear: String,
        skills: List<String>,
        academicInterests: List<String>,
        researchInterests: List<String>,
        portfolioLinks: List<PortfolioLinkDoc>,
        mentorshipAvailable: Boolean,
        guidanceTopics: List<String>
    ) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val ext = LocalCollTalkColors.current

    var fullName by remember(profile.userId) { mutableStateOf(profile.fullName) }
    var username by remember(profile.userId) { mutableStateOf(profile.username) }
    var pronouns by remember(profile.userId) { mutableStateOf(profile.pronouns) }
    var bio by remember(profile.userId) { mutableStateOf(profile.bio) }
    var institution by remember(profile.userId) { mutableStateOf(profile.institution) }
    var campus by remember(profile.userId) { mutableStateOf(profile.campus) }
    var faculty by remember(profile.userId) { mutableStateOf(profile.faculty) }
    var department by remember(profile.userId) { mutableStateOf(profile.department) }
    var programme by remember(profile.userId) { mutableStateOf(profile.programme) }
    var graduationYear by remember(profile.userId) { mutableStateOf(profile.graduationYear) }

    var skills by remember(profile.userId) { mutableStateOf(profile.skills) }
    var skillInput by remember { mutableStateOf("") }

    var academicInterests by remember(profile.userId) {
        mutableStateOf(profile.academicInterests.ifEmpty { profile.interests })
    }
    var academicInput by remember { mutableStateOf("") }

    var researchInterests by remember(profile.userId) { mutableStateOf(profile.researchInterests) }
    var researchInput by remember { mutableStateOf("") }

    var portfolioLinks by remember(profile.userId) {
        mutableStateOf(
            profile.portfolioLinks.ifEmpty {
                if (ProfileValidation.isSafeHttpsUrl(profile.githubUrl)) {
                    listOf(PortfolioLinkDoc("GitHub", profile.githubUrl))
                } else emptyList()
            }
        )
    }
    var newLinkLabel by remember { mutableStateOf("") }
    var newLinkUrl by remember { mutableStateOf("") }
    var linkError by remember { mutableStateOf<String?>(null) }

    var mentorshipAvailable by remember(profile.userId) { mutableStateOf(profile.mentorshipAvailable) }
    var guidanceTopics by remember(profile.userId) { mutableStateOf(profile.guidanceTopics) }
    var guidanceInput by remember { mutableStateOf("") }

    var validationError by remember { mutableStateOf<String?>(null) }
    var pendingCropUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCropMode by remember { mutableStateOf(CropMode.AVATAR) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraMode by remember { mutableStateOf(CropMode.AVATAR) }
    var showMediaSourcePickerFor by remember { mutableStateOf<CropMode?>(null) }

    // Live debounced username availability check
    LaunchedEffect(username) {
        val clean = username.trim().removePrefix("@").lowercase()
        if (clean.length >= 3 && clean != profile.username.lowercase()) {
            delay(350)
            onCheckUsername(clean)
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            pendingCropUri = uri
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            pendingCropMode = pendingCameraMode
            pendingCropUri = uri
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val (_, uri) = ProfileImageHelper.createTempCameraUri(context, pendingCameraMode.name.lowercase())
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        } else {
            validationError = "Camera permission is required to take a photo. You can still pick from your gallery."
        }
    }

    fun launchCamera(mode: CropMode) {
        pendingCameraMode = mode
        pendingCropMode = mode
        val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            val (_, uri) = ProfileImageHelper.createTempCameraUri(context, mode.name.lowercase())
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun launchGallery(mode: CropMode) {
        pendingCropMode = mode
        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Edit Profile", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("edit_profile_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            val nameErr = ProfileValidation.validateDisplayName(fullName)
                            val userErr = ProfileValidation.validateUsername(username)
                            val pronErr = ProfileValidation.validatePronouns(pronouns)
                            val bioErr = ProfileValidation.validateBio(bio)
                            val yearErr = ProfileValidation.validateGraduationYear(graduationYear)
                            val err = nameErr ?: userErr ?: pronErr ?: bioErr ?: yearErr ?: if (
                                username.trim().removePrefix("@").lowercase() != profile.username.lowercase() &&
                                usernameAvailability == UsernameAvailability.TAKEN
                            ) "@${username.trim().removePrefix("@").lowercase()} is already taken." else null

                            if (err != null) {
                                validationError = err
                                return@TextButton
                            }
                            validationError = null
                            onSaveProfile(
                                fullName.trim(),
                                username.trim().removePrefix("@").lowercase(),
                                pronouns.trim(),
                                bio.trim(),
                                institution.trim(),
                                campus.trim(),
                                faculty.trim(),
                                department.trim(),
                                programme.trim(),
                                graduationYear.trim(),
                                skills,
                                academicInterests,
                                researchInterests,
                                portfolioLinks,
                                mentorshipAvailable,
                                guidanceTopics
                            )
                        },
                        enabled = !isUploadingPhoto,
                        modifier = Modifier.testTag("edit_profile_save_button")
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold)
                    }
                }
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Cover & Avatar Media Header
            item {
                Box(modifier = Modifier.fillMaxWidth()) {
                    // Cover Banner
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(152.dp)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                        ext.tealAccent.copy(alpha = 0.72f)
                                    )
                                )
                            )
                            .clickable { showMediaSourcePickerFor = CropMode.COVER }
                            .testTag("edit_cover_photo_box")
                    ) {
                        if (profile.coverImageUrl.isNotBlank()) {
                            AsyncImage(
                                model = profile.coverImageUrl,
                                contentDescription = "Cover image",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Black.copy(alpha = 0.56f),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Outlined.PhotoCamera, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Text("Change Cover", style = MaterialTheme.typography.labelMedium, color = Color.White)
                            }
                        }
                    }

                    // Overlapping Circular Profile Photo
                    Box(
                        modifier = Modifier
                            .padding(start = 20.dp, top = 102.dp)
                            .size(96.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.background)
                            .padding(4.dp)
                            .clickable { showMediaSourcePickerFor = CropMode.AVATAR }
                            .testTag("edit_avatar_photo_box"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            if (profile.profileImageUrl.isNotBlank()) {
                                AsyncImage(
                                    model = profile.profileImageUrl,
                                    contentDescription = "Profile photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = (fullName.ifBlank { "C" }).take(1).uppercase(),
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(30.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.CameraAlt,
                                    contentDescription = "Change profile photo",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
                if (isUploadingPhoto) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp)
                    )
                }
            }

            if (validationError != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Text(
                            text = validationError.orEmpty(),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // Basic Identity
            item {
                EditorSectionCard(title = "Identity") {
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it.take(100) },
                        label = { Text("Display Name *") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_display_name_input")
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it.trim().removePrefix("@").lowercase().take(40) },
                        label = { Text("Unique Username *") },
                        prefix = { Text("@") },
                        singleLine = true,
                        supportingText = {
                            val clean = username.trim().lowercase()
                            val msg = when {
                                clean == profile.username.lowercase() -> "Your current handle"
                                usernameAvailability == UsernameAvailability.CHECKING -> "Checking availability..."
                                usernameAvailability == UsernameAvailability.AVAILABLE -> "@$clean is available"
                                usernameAvailability == UsernameAvailability.TAKEN -> "@$clean is already taken"
                                usernameAvailability == UsernameAvailability.INVALID -> "3–40 lowercase letters, numbers, . or _"
                                else -> "Lowercase letters, numbers, dots, underscores"
                            }
                            Text(
                                text = msg,
                                color = when (usernameAvailability) {
                                    UsernameAvailability.TAKEN, UsernameAvailability.INVALID -> MaterialTheme.colorScheme.error
                                    UsernameAvailability.AVAILABLE -> ext.success
                                    else -> ext.textSecondary
                                }
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_username_input")
                    )
                    OutlinedTextField(
                        value = pronouns,
                        onValueChange = { pronouns = it.take(32) },
                        label = { Text("Pronouns (optional)") },
                        placeholder = { Text("e.g. she/her, he/him, they/them") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_pronouns_input")
                    )
                    OutlinedTextField(
                        value = bio,
                        onValueChange = { bio = it.take(300) },
                        label = { Text("Biography") },
                        placeholder = { Text("Share your academic focus, projects, or goals") },
                        minLines = 3,
                        maxLines = 5,
                        supportingText = { Text("${bio.length}/300") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_bio_input")
                    )
                }
            }

            // Education & Academic Identity
            item {
                EditorSectionCard(title = "Education & Institution") {
                    OutlinedTextField(
                        value = institution,
                        onValueChange = { institution = it.take(120) },
                        label = { Text("Institution / University") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("edit_institution_input")
                    )
                    OutlinedTextField(
                        value = campus,
                        onValueChange = { campus = it.take(120) },
                        label = { Text("Campus (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = faculty,
                        onValueChange = { faculty = it.take(120) },
                        label = { Text("Faculty / School (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = department,
                        onValueChange = { department = it.take(120) },
                        label = { Text("Department") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("edit_department_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = programme,
                            onValueChange = { programme = it.take(120) },
                            label = { Text("Degree / Course") },
                            placeholder = { Text("B.Tech CS") },
                            singleLine = true,
                            modifier = Modifier.weight(1.4f).testTag("edit_degree_input")
                        )
                        OutlinedTextField(
                            value = graduationYear,
                            onValueChange = { graduationYear = it.filter { ch -> ch.isDigit() }.take(4) },
                            label = { Text("Grad Year") },
                            placeholder = { Text("2027") },
                            singleLine = true,
                            modifier = Modifier.weight(0.8f).testTag("edit_grad_year_input")
                        )
                    }
                }
            }

            // Skills, Academic Interests, Research Interests
            item {
                EditorSectionCard(title = "Skills & Interests") {
                    EditableChipListSection(
                        title = "Skills (up to 20)",
                        items = skills,
                        inputValue = skillInput,
                        onInputChange = { skillInput = it },
                        placeholder = "Add a skill (e.g. Kotlin, PyTorch)",
                        maxItems = 20,
                        inputTestTag = "edit_skill_input",
                        onAdd = { item ->
                            if (item.isNotBlank() && skills.none { it.equals(item, ignoreCase = true) }) {
                                skills = (skills + item).take(20)
                                skillInput = ""
                            }
                        },
                        onRemove = { item -> skills = skills.filterNot { it == item } }
                    )
                    HorizontalDivider(color = ext.divider)
                    EditableChipListSection(
                        title = "Academic Interests (up to 15)",
                        items = academicInterests,
                        inputValue = academicInput,
                        onInputChange = { academicInput = it },
                        placeholder = "Add an academic interest",
                        maxItems = 15,
                        inputTestTag = "edit_academic_interest_input",
                        onAdd = { item ->
                            if (item.isNotBlank() && academicInterests.none { it.equals(item, ignoreCase = true) }) {
                                academicInterests = (academicInterests + item).take(15)
                                academicInput = ""
                            }
                        },
                        onRemove = { item -> academicInterests = academicInterests.filterNot { it == item } }
                    )
                    HorizontalDivider(color = ext.divider)
                    EditableChipListSection(
                        title = "Research Interests (up to 15)",
                        items = researchInterests,
                        inputValue = researchInput,
                        onInputChange = { researchInput = it },
                        placeholder = "Add a research area",
                        maxItems = 15,
                        inputTestTag = "edit_research_interest_input",
                        onAdd = { item ->
                            if (item.isNotBlank() && researchInterests.none { it.equals(item, ignoreCase = true) }) {
                                researchInterests = (researchInterests + item).take(15)
                                researchInput = ""
                            }
                        },
                        onRemove = { item -> researchInterests = researchInterests.filterNot { it == item } }
                    )
                }
            }

            // Public Portfolio Links (HTTPS-only validated)
            item {
                EditorSectionCard(title = "Public Portfolio Links") {
                    if (portfolioLinks.isEmpty()) {
                        Text(
                            text = "Add verified links such as GitHub, Google Scholar, ORCID, or your personal portfolio.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary
                        )
                    } else {
                        portfolioLinks.forEach { link ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Outlined.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(link.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                        Text(link.url, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(onClick = { portfolioLinks = portfolioLinks.filterNot { it == link } }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove link", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    if (portfolioLinks.size < 8) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = newLinkLabel,
                                onValueChange = { newLinkLabel = it.take(40); linkError = null },
                                label = { Text("Label") },
                                placeholder = { Text("GitHub") },
                                singleLine = true,
                                modifier = Modifier.weight(0.9f).testTag("edit_link_label_input")
                            )
                            OutlinedTextField(
                                value = newLinkUrl,
                                onValueChange = { newLinkUrl = it.take(280); linkError = null },
                                label = { Text("HTTPS URL") },
                                placeholder = { Text("https://github.com/...") },
                                singleLine = true,
                                modifier = Modifier.weight(1.5f).testTag("edit_link_url_input")
                            )
                        }
                        if (linkError != null) {
                            Text(linkError.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        }
                        OutlinedButton(
                            onClick = {
                                val err = ProfileValidation.validatePortfolioLink(newLinkLabel, newLinkUrl)
                                if (err != null) {
                                    linkError = err
                                } else {
                                    portfolioLinks = portfolioLinks + PortfolioLinkDoc(newLinkLabel.trim(), newLinkUrl.trim())
                                    newLinkLabel = ""
                                    newLinkUrl = ""
                                    linkError = null
                                }
                            },
                            modifier = Modifier.testTag("add_portfolio_link_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add Portfolio Link")
                        }
                    }
                }
            }

            // Mentorship & Guidance Availability
            item {
                EditorSectionCard(title = "Mentorship & Guidance") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Available for Mentorship", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Displays a Request Mentorship button on your profile so peers can request academic or career mentoring.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.textSecondary
                            )
                        }
                        Switch(
                            checked = mentorshipAvailable,
                            onCheckedChange = { mentorshipAvailable = it },
                            modifier = Modifier.testTag("edit_mentorship_toggle")
                        )
                    }
                    if (mentorshipAvailable) {
                        EditableChipListSection(
                            title = "Guidance Topics",
                            items = guidanceTopics,
                            inputValue = guidanceInput,
                            onInputChange = { guidanceInput = it },
                            placeholder = "e.g. Internships, ML Research, Placements",
                            maxItems = 10,
                            inputTestTag = "edit_guidance_topic_input",
                            onAdd = { item ->
                                if (item.isNotBlank() && guidanceTopics.none { it.equals(item, ignoreCase = true) }) {
                                    guidanceTopics = (guidanceTopics + item).take(10)
                                    guidanceInput = ""
                                }
                            },
                            onRemove = { item -> guidanceTopics = guidanceTopics.filterNot { it == item } }
                        )
                    }
                }
            }
        }
    }

    // Choose Camera or Photo Picker sheet
    val pickerMode = showMediaSourcePickerFor
    if (pickerMode != null) {
        AlertDialog(
            onDismissRequest = { showMediaSourcePickerFor = null },
            title = { Text(if (pickerMode == CropMode.AVATAR) "Update Profile Photo" else "Update Cover Image") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = {
                            showMediaSourcePickerFor = null
                            launchCamera(pickerMode)
                        },
                        modifier = Modifier.fillMaxWidth().testTag("media_source_camera_button")
                    ) {
                        Icon(Icons.Rounded.PhotoCamera, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Take Photo with Camera")
                    }
                    OutlinedButton(
                        onClick = {
                            showMediaSourcePickerFor = null
                            launchGallery(pickerMode)
                        },
                        modifier = Modifier.fillMaxWidth().testTag("media_source_gallery_button")
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Choose from Photo Library")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showMediaSourcePickerFor = null }) { Text("Cancel") }
            }
        )
    }

    // Interactive Crop Dialog
    val cropUri = pendingCropUri
    if (cropUri != null) {
        ProfileImageCropDialog(
            sourceUri = cropUri,
            cropMode = pendingCropMode,
            onDismiss = { pendingCropUri = null },
            onCroppedFile = { file ->
                val mode = pendingCropMode
                pendingCropUri = null
                if (mode == CropMode.AVATAR) onUploadAvatarFile(file) else onUploadCoverFile(file)
            }
        )
    }
}

@Composable
private fun EditorSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    val ext = LocalCollTalkColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.divider),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditableChipListSection(
    title: String,
    items: List<String>,
    inputValue: String,
    onInputChange: (String) -> Unit,
    placeholder: String,
    maxItems: Int,
    inputTestTag: String,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit
) {
    val ext = LocalCollTalkColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        if (items.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items.forEach { item ->
                    InputChip(
                        selected = true,
                        onClick = { onRemove(item) },
                        label = { Text(item) },
                        trailingIcon = {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove $item", modifier = Modifier.size(16.dp))
                        }
                    )
                }
            }
        } else {
            Text("None added yet", style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
        }
        if (items.size < maxItems) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputValue,
                    onValueChange = { onInputChange(it.take(40)) },
                    placeholder = { Text(placeholder) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag(inputTestTag)
                )
                FilledTonalIconButton(
                    onClick = { onAdd(inputValue.trim()) },
                    enabled = inputValue.trim().isNotEmpty()
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add item")
                }
            }
        }
    }
}
