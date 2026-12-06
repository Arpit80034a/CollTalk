package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.model.PortfolioItemDoc
import com.example.data.model.PortfolioItemType
import com.example.data.model.ProfilePrivacyEvaluator
import com.example.data.model.ProfileValidation
import com.example.ui.theme.LocalCollTalkColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PortfolioItemEditorDialog(
    existingItem: PortfolioItemDoc? = null,
    isSaving: Boolean = false,
    onUploadAttachment: (Uri, String, (String?, String?) -> Unit) -> Unit,
    onSave: (
        existingId: String?,
        type: PortfolioItemType,
        title: String,
        description: String,
        organization: String,
        startDate: String,
        endDate: String,
        ongoing: Boolean,
        mediaUrls: List<String>,
        mediaStoragePaths: List<String>,
        externalLinks: List<String>,
        visibility: String,
        requestVerification: Boolean
    ) -> Unit,
    onDelete: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val ext = LocalCollTalkColors.current

    var selectedType by remember(existingItem?.id) {
        mutableStateOf(PortfolioItemType.fromWireKey(existingItem?.itemType))
    }
    var title by remember(existingItem?.id) { mutableStateOf(existingItem?.title.orEmpty()) }
    var organization by remember(existingItem?.id) { mutableStateOf(existingItem?.organization.orEmpty()) }
    var description by remember(existingItem?.id) { mutableStateOf(existingItem?.description.orEmpty()) }
    var startDate by remember(existingItem?.id) { mutableStateOf(existingItem?.startDate.orEmpty()) }
    var endDate by remember(existingItem?.id) { mutableStateOf(existingItem?.endDate.orEmpty()) }
    var ongoing by remember(existingItem?.id) { mutableStateOf(existingItem?.ongoing ?: false) }
    var visibility by remember(existingItem?.id) { mutableStateOf(existingItem?.visibility ?: "public") }
    var requestVerification by remember(existingItem?.id) {
        mutableStateOf(existingItem?.verificationState == "pending_verification")
    }
    val isAlreadyVerified = existingItem?.verificationState == "verified"

    var mediaUrls by remember(existingItem?.id) { mutableStateOf(existingItem?.mediaUrls.orEmpty()) }
    var mediaStoragePaths by remember(existingItem?.id) { mutableStateOf(existingItem?.mediaStoragePaths.orEmpty()) }
    var externalLinks by remember(existingItem?.id) { mutableStateOf(existingItem?.externalLinks.orEmpty()) }
    var linkInput by remember { mutableStateOf("") }
    var uploadingMedia by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            uploadingMedia = true
            onUploadAttachment(uri, visibility) { url, path ->
                uploadingMedia = false
                if (!url.isNullOrBlank()) {
                    mediaUrls = (mediaUrls + url).take(5)
                }
                if (!path.isNullOrBlank()) {
                    mediaStoragePaths = (mediaStoragePaths + path).take(5)
                }
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(
                    title = {
                        Text(
                            if (existingItem == null) "Add Portfolio Entry" else "Edit Portfolio Entry",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss, modifier = Modifier.testTag("portfolio_editor_close")) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close")
                        }
                    },
                    actions = {
                        if (existingItem != null && onDelete != null) {
                            IconButton(
                                onClick = { onDelete(existingItem.id.ifBlank { existingItem.itemId }) },
                                modifier = Modifier.testTag("portfolio_editor_delete")
                            ) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Delete entry", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        TextButton(
                            onClick = {
                                val err = ProfileValidation.validatePortfolioItem(title, description, externalLinks)
                                if (err != null) {
                                    errorMsg = err
                                    return@TextButton
                                }
                                errorMsg = null
                                onSave(
                                    existingItem?.id?.ifBlank { existingItem.itemId },
                                    selectedType,
                                    title.trim(),
                                    description.trim(),
                                    organization.trim(),
                                    startDate.trim(),
                                    if (ongoing) "" else endDate.trim(),
                                    ongoing,
                                    mediaUrls,
                                    mediaStoragePaths,
                                    externalLinks,
                                    visibility,
                                    requestVerification
                                )
                            },
                            enabled = !isSaving && !uploadingMedia,
                            modifier = Modifier.testTag("portfolio_editor_save")
                        ) {
                            Text("Save", fontWeight = FontWeight.Bold)
                        }
                    }
                )

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (errorMsg != null) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = errorMsg.orEmpty(),
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    // 10 Portfolio Types selector
                    item {
                        Text("Category", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PortfolioItemType.entries.forEach { type ->
                                FilterChip(
                                    selected = selectedType == type,
                                    onClick = { selectedType = type },
                                    label = { Text(type.displayLabel) },
                                    modifier = Modifier.testTag("portfolio_type_${type.wireKey}")
                                )
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it.take(140) },
                            label = { Text("Title *") },
                            placeholder = { Text("e.g. Neural Compiler for Edge Devices") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("portfolio_title_input")
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = organization,
                            onValueChange = { organization = it.take(120) },
                            label = { Text("Institution / Organization / Publisher") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("portfolio_org_input")
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = description,
                            onValueChange = { description = it.take(2000) },
                            label = { Text("Description & Impact") },
                            minLines = 3,
                            maxLines = 6,
                            supportingText = { Text("${description.length}/2000") },
                            modifier = Modifier.fillMaxWidth().testTag("portfolio_desc_input")
                        )
                    }

                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = startDate,
                                onValueChange = { startDate = it.take(32) },
                                label = { Text("Start Date") },
                                placeholder = { Text("Aug 2025") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = if (ongoing) "Present" else endDate,
                                onValueChange = { if (!ongoing) endDate = it.take(32) },
                                label = { Text("End Date") },
                                placeholder = { Text("May 2026") },
                                enabled = !ongoing,
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            Checkbox(checked = ongoing, onCheckedChange = { ongoing = it })
                            Text("Currently ongoing", style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    // External HTTPS Links
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("External Links (GitHub, DOI, Demo — HTTPS only)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            externalLinks.forEach { link ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Outlined.Link, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(8.dp))
                                        Text(link, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                        IconButton(onClick = { externalLinks = externalLinks.filterNot { it == link } }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Remove link", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                            if (externalLinks.size < 5) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = linkInput,
                                        onValueChange = { linkInput = it.take(280) },
                                        placeholder = { Text("https://github.com/...") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f).testTag("portfolio_link_input")
                                    )
                                    FilledTonalButton(
                                        onClick = {
                                            val clean = linkInput.trim()
                                            if (ProfileValidation.isSafeHttpsUrl(clean)) {
                                                externalLinks = (externalLinks + clean).distinct().take(5)
                                                linkInput = ""
                                                errorMsg = null
                                            } else {
                                                errorMsg = "External links must be valid https:// URLs."
                                            }
                                        }
                                    ) { Text("Add") }
                                }
                            }
                        }
                    }

                    // Media Attachments
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Media Evidence / Screenshots (up to 5)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            if (mediaUrls.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    mediaUrls.forEach { url ->
                                        AsyncImage(
                                            model = url,
                                            contentDescription = "Portfolio media",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(64.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                        )
                                    }
                                }
                            }
                            if (uploadingMedia) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            OutlinedButton(
                                onClick = {
                                    mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                enabled = !uploadingMedia && mediaUrls.size < 5,
                                modifier = Modifier.testTag("portfolio_add_media_button")
                            ) {
                                Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Attach Image")
                            }
                        }
                    }

                    // Visibility
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Visibility", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ProfilePrivacyEvaluator.PROFILE_VISIBILITY_OPTIONS.forEach { option ->
                                    FilterChip(
                                        selected = visibility == option,
                                        onClick = { visibility = option },
                                        label = { Text(ProfilePrivacyEvaluator.labelForPolicy(option)) }
                                    )
                                }
                            }
                        }
                    }

                    // Verification transparency
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, ext.divider),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text(
                                        text = if (isAlreadyVerified) "Verified Achievement" else "Request Institutional Verification",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (isAlreadyVerified) {
                                            "Verified by an authorized reviewer. Verified status is locked server-side."
                                        } else {
                                            "Self-reported entries are clearly labelled. Turn on to submit for institutional review."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.textSecondary
                                    )
                                }
                                if (!isAlreadyVerified) {
                                    Switch(
                                        checked = requestVerification,
                                        onCheckedChange = { requestVerification = it },
                                        modifier = Modifier.testTag("portfolio_request_verify_toggle")
                                    )
                                } else {
                                    Icon(Icons.Rounded.Verified, contentDescription = "Verified", tint = ext.tealAccent)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
