package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.firebase.PhoneNumberUtils
import com.example.data.model.*
import com.example.data.repository.StorageRepository
import com.example.media.AuthorizedMediaImage
import com.example.ui.theme.BrandGradientEnd
import com.example.ui.theme.BrandGradientStart
import com.example.ui.theme.LocalCollTalkColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val PROFILE_TABS = listOf("Posts", "Portfolio", "Achievements", "Contributions", "About")

@Composable
fun ProfileBannerAndIdentityHeader(
    displayName: String,
    username: String,
    pronouns: String,
    bio: String,
    role: String,
    institution: String,
    campus: String,
    department: String,
    programme: String,
    graduationYear: String,
    verificationStatus: String,
    profileImageUrl: String,
    profileImageStoragePath: String,
    coverImageUrl: String,
    coverImageStoragePath: String,
    portfolioLinks: List<PortfolioLinkDoc>,
    mentorshipAvailable: Boolean,
    storageRepository: StorageRepository,
    onEditCoverClick: (() -> Unit)? = null,
    onEditAvatarClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val ext = LocalCollTalkColors.current

    Column(modifier = Modifier.fillMaxWidth()) {
        // Cover banner + overlapping circular avatar
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(142.dp)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                BrandGradientStart.copy(alpha = if (ext.isDark) 0.72f else 0.88f),
                                BrandGradientEnd.copy(alpha = if (ext.isDark) 0.68f else 0.84f),
                                ext.tealAccent.copy(alpha = 0.62f)
                            )
                        )
                    )
                    .then(
                        if (onEditCoverClick != null) Modifier.clickable { onEditCoverClick() } else Modifier
                    )
            ) {
                if (coverImageUrl.isNotBlank() || coverImageStoragePath.isNotBlank()) {
                    AuthorizedMediaImage(
                        mediaUrl = coverImageUrl,
                        storagePath = coverImageStoragePath,
                        storageRepository = storageRepository,
                        contentDescription = "Profile cover image",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (onEditCoverClick != null) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.45f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                            .size(34.dp)
                            .testTag("profile_cover_camera_badge")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.PhotoCamera,
                                contentDescription = "Change cover image",
                                tint = Color.White,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }

            // Overlapping Circular Avatar
            Box(
                modifier = Modifier
                    .padding(start = 18.dp, top = 94.dp)
                    .size(92.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.background)
                    .padding(3.5.dp)
                    .then(
                        if (onEditAvatarClick != null) Modifier.clickable { onEditAvatarClick() } else Modifier
                    )
                    .testTag("profile_avatar_container"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    if (profileImageUrl.isNotBlank() || profileImageStoragePath.isNotBlank()) {
                        AuthorizedMediaImage(
                            mediaUrl = profileImageUrl,
                            storagePath = profileImageStoragePath,
                            storageRepository = storageRepository,
                            contentDescription = "Profile photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = displayName.ifBlank { username.ifBlank { "C" } }.take(1).uppercase(),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }

        // Identity text block
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = displayName.ifBlank { "CollTalk Member" },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (verificationStatus == "Verified") {
                    VerifiedCheckBadge(tier = VerificationTier.STUDENT, size = 18.dp)
                }
                if (pronouns.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = pronouns,
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.textSecondary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (username.isNotBlank()) {
                    Text(
                        text = "@$username",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
                if (role.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                    ) {
                        Text(
                            text = role,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                if (mentorshipAvailable) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ext.tealSoft
                    ) {
                        Text(
                            text = "Mentor",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (ext.isDark) Color(0xFF5EEAD4) else Color(0xFF0F766E),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Academic lineage line (LinkedIn academic identity)
            val academicLine = listOfNotNull(
                programme.takeIf { it.isNotBlank() },
                department.takeIf { it.isNotBlank() },
                graduationYear.takeIf { it.isNotBlank() }?.let { "Class of $it" }
            ).joinToString(" · ")
            if (academicLine.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.School, contentDescription = null, modifier = Modifier.size(15.dp), tint = ext.textSecondary)
                    Text(academicLine, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                }
            }

            val instLine = listOfNotNull(
                institution.takeIf { it.isNotBlank() },
                campus.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (instLine.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.AccountBalance, contentDescription = null, modifier = Modifier.size(15.dp), tint = ext.textSecondary)
                    Text(instLine, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                }
            }

            if (bio.isNotBlank()) {
                Text(
                    text = bio,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }

            // Public Portfolio Links row (GitHub / Scholar / Website)
            if (portfolioLinks.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    portfolioLinks.take(3).forEach { link ->
                        AssistChip(
                            onClick = {
                                if (ProfileValidation.isSafeHttpsUrl(link.url)) {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url)))
                                    }
                                }
                            },
                            label = { Text(link.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null, modifier = Modifier.size(15.dp)) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ProfileMetricsStrip(
    postsCount: Int,
    connectionsCount: Int?,
    projectsCount: Int,
    contributionsCount: Int,
    followersCount: Int,
    followingCount: Int,
    onConnectionsClick: (() -> Unit)? = null
) {
    val ext = LocalCollTalkColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.divider),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Column(modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                MetricCell(label = "Posts", value = postsCount.toString(), testTag = "metric_posts")
                MetricCell(
                    label = "Connections",
                    value = connectionsCount?.toString() ?: "—",
                    testTag = "metric_connections",
                    onClick = onConnectionsClick
                )
                MetricCell(label = "Projects", value = projectsCount.toString(), testTag = "metric_projects")
                MetricCell(label = "Contributions", value = contributionsCount.toString(), testTag = "metric_contributions")
            }
            HorizontalDivider(
                color = ext.divider,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (onConnectionsClick != null) Modifier.clickable { onConnectionsClick() } else Modifier),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$followersCount Followers  ·  $followingCount Following",
                    style = MaterialTheme.typography.labelMedium,
                    color = ext.textSecondary,
                    modifier = Modifier.testTag("metric_followers_following")
                )
            }
        }
    }
}

@Composable
private fun MetricCell(
    label: String,
    value: String,
    testTag: String,
    onClick: (() -> Unit)? = null
) {
    val ext = LocalCollTalkColors.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .testTag(testTag)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ext.textSecondary,
            maxLines = 1,
            softWrap = false
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AcademicReputationCard(
    summary: ReputationSummaryDoc,
    onViewHistory: () -> Unit
) {
    val ext = LocalCollTalkColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.divider),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clickable { onViewHistory() }
            .testTag("academic_reputation_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.WorkspacePremium, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(
                            text = "Academic Reputation",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Contribution-verified · Never based on likes",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.textSecondary
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "${summary.totalPoints} pts",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (summary.badges.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    summary.badges.forEach { badge ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = ext.tealSoft
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (ext.isDark) Color(0xFF5EEAD4) else Color(0xFF0F766E),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "No earned reputation badges yet. Badges unlock only through verified achievements, accepted project contributions, mentorship, and peer-reviewed academic work.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textSecondary
                )
            }
        }
    }
}

@Composable
fun ReputationHistoryDialog(
    summary: ReputationSummaryDoc,
    events: List<ReputationEventDoc>,
    onDismiss: () -> Unit
) {
    val ext = LocalCollTalkColors.current
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Academic Reputation Breakdown", fontWeight = FontWeight.Bold) },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "${summary.totalPoints} Reputation Points · ${summary.contributionCount} Verified Contributions",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Reputation is awarded strictly by CollTalk's backend for verified academic contributions, with idempotency, anti-self-endorsement, and daily cap protection.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.textSecondary
                            )
                        }
                    }
                }

                item {
                    Text("Contribution Categories", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ReputationEventType.entries.forEach { cat ->
                            val count = summary.categoryTotals[cat.wireKey] ?: 0
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(cat.label, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    "$count (+${cat.points} pts each)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (count > 0) MaterialTheme.colorScheme.primary else ext.textSecondary,
                                    fontWeight = if (count > 0) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }

                item {
                    HorizontalDivider(color = ext.divider)
                    Text("Audit History", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }

                if (events.isEmpty()) {
                    item {
                        Text(
                            "No recorded contribution events yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary
                        )
                    }
                } else {
                    items(events, key = { it.id.ifBlank { it.eventId } }) { evt ->
                        val typeObj = ReputationEventType.fromWireKey(evt.eventType)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        typeObj?.label ?: evt.eventType,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        "+${evt.points} pts",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = ext.success
                                    )
                                }
                                if (evt.reason.isNotBlank()) {
                                    Text(evt.reason, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                                }
                                val ts = evt.createdAtMs.takeIf { it > 0L } ?: (evt.createdAt?.seconds ?: 0L) * 1000L
                                if (ts > 0L) {
                                    Text(
                                        dateFmt.format(Date(ts)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun PortfolioItemCard(
    item: PortfolioItemDoc,
    isOwner: Boolean,
    onEdit: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val ext = LocalCollTalkColors.current
    val type = PortfolioItemType.fromWireKey(item.itemType)

    val (verifyLabel, verifyColor, verifyBg) = when (item.verificationState) {
        "verified" -> Triple(
            "Verified Achievement",
            if (ext.isDark) Color(0xFF5EEAD4) else Color(0xFF0F766E),
            ext.tealSoft
        )
        "pending_verification" -> Triple(
            "Pending Verification",
            MaterialTheme.colorScheme.tertiary,
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
        )
        else -> Triple(
            "Self-Reported",
            ext.textSecondary,
            MaterialTheme.colorScheme.surfaceVariant
        )
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.divider),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .testTag("portfolio_item_card_${item.id.ifBlank { item.itemId }}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                    ) {
                        Text(
                            text = type.displayLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Surface(shape = RoundedCornerShape(8.dp), color = verifyBg) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (item.verificationState == "verified") {
                                Icon(Icons.Rounded.Verified, contentDescription = null, tint = verifyColor, modifier = Modifier.size(12.dp))
                            }
                            Text(verifyLabel, style = MaterialTheme.typography.labelSmall, color = verifyColor, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                if (isOwner && onEdit != null) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit portfolio entry", modifier = Modifier.size(18.dp))
                    }
                }
            }

            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            val meta = listOfNotNull(
                item.organization.takeIf { it.isNotBlank() },
                buildString {
                    if (item.startDate.isNotBlank()) {
                        append(item.startDate)
                        if (item.ongoing) append(" – Present")
                        else if (item.endDate.isNotBlank()) append(" – ${item.endDate}")
                    }
                }.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(meta, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
            }

            if (item.description.isNotBlank()) {
                Text(item.description, style = MaterialTheme.typography.bodyMedium)
            }

            if (item.mediaUrls.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item.mediaUrls.take(3).forEach { url ->
                        AsyncImage(
                            model = url,
                            contentDescription = "Portfolio evidence",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                    }
                }
            }

            if (item.externalLinks.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item.externalLinks.take(3).forEach { link ->
                        AssistChip(
                            onClick = {
                                if (ProfileValidation.isSafeHttpsUrl(link)) {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
                                }
                            },
                            label = {
                                Text(
                                    Uri.parse(link).host?.removePrefix("www.") ?: "External Link",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = { Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp)) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ProfileTabEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val ext = LocalCollTalkColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.divider),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                FilledTonalButton(onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScrollableTabBar(
    selectedTabIndex: Int,
    onSelectTab: (Int) -> Unit
) {
    PrimaryScrollableTabRow(
        selectedTabIndex = selectedTabIndex,
        edgePadding = 16.dp,
        containerColor = MaterialTheme.colorScheme.background
    ) {
        PROFILE_TABS.forEachIndexed { idx, label ->
            Tab(
                selected = selectedTabIndex == idx,
                onClick = { onSelectTab(idx) },
                modifier = Modifier.testTag("profile_tab_${label.lowercase()}"),
                text = {
                    Text(
                        text = label,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (selectedTabIndex == idx) FontWeight.Bold else FontWeight.Medium
                    )
                }
            )
        }
    }
}

@Composable
fun ProfileSharePrivacyDialog(
    displayName: String,
    username: String,
    institution: String,
    profileVisibility: String,
    discoverable: Boolean,
    onDismiss: () -> Unit,
    onOpenPrivacySettings: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val canShare = ProfilePrivacyEvaluator.canSharePublicProfileLink(profileVisibility, discoverable)
    val url = remember(username) { PhoneNumberUtils.buildCollTalkProfileUrl(username) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share CollTalk Profile", fontWeight = FontWeight.Bold) },
        text = {
            if (!canShare) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Public profile sharing is currently paused because your Profile Visibility is set to Private or Search Discoverability is turned off.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (onOpenPrivacySettings != null) {
                        FilledTonalButton(
                            onClick = {
                                onDismiss()
                                onOpenPrivacySettings()
                            }
                        ) {
                            Text("Review Privacy Controls")
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ProfileQrCard(
                        displayName = displayName,
                        username = username,
                        institution = institution,
                        onShareProfile = {
                            CollTalkShareHelper.shareProfile(context, displayName, username)
                        }
                    )
                    OutlinedButton(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("CollTalk Profile", url))
                        },
                        modifier = Modifier.fillMaxWidth().testTag("copy_profile_link_button")
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Copy $url", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
