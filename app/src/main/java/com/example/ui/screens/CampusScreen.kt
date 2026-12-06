package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CampusDomainEngine
import com.example.data.model.CampusEventItem
import com.example.data.model.CampusVerificationState
import com.example.data.model.OfficialAnnouncementDoc
import com.example.data.model.OfficialNoticeItem
import com.example.data.model.VerificationTier
import com.example.ui.components.CollTalkEmptyState
import com.example.ui.components.VerifiedCheckBadge
import com.example.ui.theme.CampusBannerEnd
import com.example.ui.theme.CampusBannerStart
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState

enum class CampusSubModule(val title: String) {
    OFFICIAL_NEWS("Official News"),
    COMMUNITIES("Communities"),
    EVENT_HUB("Event Hub"),
    CLUBS("Clubs & Societies"),
    RESOURCES("Academic Resources"),
    ANONYMOUS_HELP("Anonymous Help"),
    SCHOOL_BRIDGE("School Bridge"),
    FACULTY("Faculty Directory")
}

@Composable
fun CampusScreen(
    uiState: CollTalkUiState,
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenModule: (CampusSubModule) -> Unit,
    onOpenNoticeDetail: (OfficialNoticeItem) -> Unit,
    onToggleSaveNotice: (OfficialNoticeItem) -> Unit,
    onOpenEventDetail: (CampusEventItem) -> Unit,
    onOpenInstitutionDirectory: () -> Unit = {},
    onOpenInstitutionAdmin: () -> Unit = {},
) {
    val ext = LocalCollTalkColors.current
    val hasPendingVerification = uiState.myVerificationRequests.any { it.status == "pending_review" }
    val verificationState = CampusDomainEngine.resolveVerificationState(
        approvedVerificationStatus = uiState.profile.approvedVerificationStatus,
        verifiedInstitutionId = uiState.profile.verifiedInstitutionId,
        selectedInstitutionName = uiState.profile.institution,
        hasPendingRequest = hasPendingVerification,
    )
    val isVerifiedInst = verificationState == CampusVerificationState.VERIFIED_MEMBER
    val institutionTitle = uiState.profile.institution.ifBlank { "Select Your Institution" }
    val hierarchySummary = listOf(
        uiState.profile.department.takeIf { it.isNotBlank() } ?: uiState.profile.faculty.takeIf { it.isNotBlank() },
        uiState.profile.programme.takeIf { it.isNotBlank() },
        uiState.profile.graduationYear.takeIf { it.isNotBlank() }?.let { "Batch $it" },
    ).filterNotNull().joinToString(" · ")

    val shortcuts = listOf(
        Triple(CampusSubModule.OFFICIAL_NEWS, "Official News", Icons.Outlined.Campaign),
        Triple(CampusSubModule.COMMUNITIES, "Communities", Icons.Outlined.Groups),
        Triple(CampusSubModule.EVENT_HUB, "Event Hub", Icons.Outlined.CalendarToday),
        Triple(CampusSubModule.CLUBS, "Clubs", Icons.Outlined.OutlinedFlag),
        Triple(CampusSubModule.RESOURCES, "Resources", Icons.Outlined.MenuBook),
        Triple(CampusSubModule.ANONYMOUS_HELP, "Anonymous Help", Icons.Outlined.LiveHelp),
        Triple(CampusSubModule.FACULTY, "Faculty", Icons.Outlined.Badge),
        Triple(CampusSubModule.SCHOOL_BRIDGE, "School Bridge", Icons.Outlined.Lock),
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 28.dp),
    ) {
        // Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Campus",
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 25.sp),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (uiState.isInstitutionAdmin) {
                        IconButton(
                            onClick = onOpenInstitutionAdmin,
                            modifier = Modifier.testTag("campus_admin_header_button"),
                        ) {
                            Icon(
                                Icons.Outlined.AdminPanelSettings,
                                contentDescription = "Institution Admin Console",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Outlined.Search, contentDescription = "Search Campus")
                    }
                    IconButton(onClick = onOpenNotifications) {
                        BadgedBox(
                            badge = {
                                if (uiState.unreadNotificationCount > 0) {
                                    Badge(containerColor = MaterialTheme.colorScheme.primary) {
                                        Text("${uiState.unreadNotificationCount}")
                                    }
                                }
                            },
                        ) {
                            Icon(Icons.Outlined.Notifications, contentDescription = "Notifications")
                        }
                    }
                }
            }
        }

        // Institutional Identity Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brush.linearGradient(listOf(CampusBannerStart, CampusBannerEnd)))
                    .padding(16.dp)
                    .testTag("campus_university_banner"),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.School,
                                contentDescription = "Institution emblem",
                                tint = CampusBannerEnd,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = institutionTitle,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (isVerifiedInst) {
                                    Icon(
                                        imageVector = Icons.Outlined.Verified,
                                        contentDescription = "Verified institutional membership",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White.copy(alpha = if (isVerifiedInst) 0.24f else 0.16f),
                            ) {
                                Text(
                                    text = if (isVerifiedInst && uiState.profile.approvedRole.isNotBlank()) {
                                        "${verificationState.badgeLabel} · ${uiState.profile.approvedRole}"
                                    } else {
                                        verificationState.badgeLabel
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                            if (hierarchySummary.isNotBlank()) {
                                Text(
                                    text = hierarchySummary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.White.copy(alpha = 0.18f),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onOpenInstitutionDirectory)
                                .testTag("campus_select_institution_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    Icons.Outlined.AccountBalance,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isVerifiedInst) "Institution & Verify" else "Select & Verify",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                    maxLines = 1,
                                )
                            }
                        }

                        if (uiState.isInstitutionAdmin) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onOpenInstitutionAdmin)
                                    .testTag("campus_open_admin_console_button"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        Icons.Outlined.AdminPanelSettings,
                                        contentDescription = null,
                                        tint = CampusBannerEnd,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Admin Console",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = CampusBannerEnd,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Honest helper notice if self-selected but unverified
        if (verificationState == CampusVerificationState.SELF_SELECTED_UNVERIFIED ||
            verificationState == CampusVerificationState.PENDING_VERIFICATION
        ) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 10.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = verificationState.helperText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }

        // 4x2 Compact Institutional Quick-Access Grid
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                shortcuts.chunked(4).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        row.forEach { (module, label, icon) ->
                            CampusShortcutTile(
                                label = label,
                                icon = icon,
                                isLocked = module == CampusSubModule.SCHOOL_BRIDGE,
                                onClick = { onOpenModule(module) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("campus_shortcut_${module.name.lowercase()}"),
                            )
                        }
                    }
                }
            }
        }

        // Official News Section (Strictly separated from Social Feed)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Official News",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                )
                Text(
                    text = "View all",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onOpenModule(CampusSubModule.OFFICIAL_NEWS) }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }

        val liveNotices = uiState.officialAnnouncementDocs
        if (liveNotices.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.Campaign,
                    title = "No official notices yet",
                    subtitle = if (isVerifiedInst) {
                        "Verified notices published by your institution will appear here."
                    } else {
                        "Verify your institutional membership to receive official campus circulars."
                    },
                    testTag = "campus_notices_empty_state",
                )
            }
        } else {
            items(liveNotices.take(3).size) { idx ->
                val doc = liveNotices[idx]
                val noticeItem = doc.toLegacyNoticeItem()
                val isSaved = doc.id in uiState.savedTargetIds
                OfficialAnnouncementCard(
                    announcement = doc,
                    isSaved = isSaved,
                    onClick = { onOpenNoticeDetail(noticeItem) },
                    onToggleSave = { onToggleSaveNotice(noticeItem) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }

        // Upcoming Events Section
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Upcoming Events",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                )
                Text(
                    text = "Event Hub",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onOpenModule(CampusSubModule.EVENT_HUB) }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }

            val activeEvents = uiState.campusEventDocs.filter { it.status != "cancelled" }
            val featured = activeEvents.firstOrNull()
            if (featured == null) {
                CollTalkEmptyState(
                    icon = Icons.Outlined.CalendarToday,
                    title = "No upcoming events yet",
                    subtitle = "Verified campus workshops, seminars, and club events will appear here.",
                    testTag = "campus_events_empty_state",
                )
            } else {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            onOpenEventDetail(
                                CampusEventItem(
                                    id = featured.id,
                                    title = featured.title,
                                    organizer = featured.organizerName.ifBlank { featured.institutionName.ifBlank { "Campus Organizer" } },
                                    category = featured.category,
                                    dateLabel = featured.dateLabel.ifBlank { "Date TBA" },
                                    timeLabel = featured.timeLabel.ifBlank { "Time TBA" },
                                    venue = featured.venue.ifBlank { "Campus Venue" },
                                    deadline = featured.dateLabel.ifBlank { "Open" },
                                    eligibility = featured.eligibility,
                                    description = featured.description,
                                    spotsLeft = (featured.capacity - featured.registrationCount).coerceAtLeast(0),
                                    visual = com.example.data.model.MediaVisualType.PHOTO_HACKATHON,
                                    campusScope = if (featured.visibility == "institution") "My Campus" else "Inter-College",
                                ),
                            )
                        }
                        .testTag("campus_featured_event_row"),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.divider),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = featured.category.ifBlank { "Campus Event" },
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = featured.dateLabel.ifBlank { "Upcoming" },
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.textSecondary,
                            )
                        }
                        Text(
                            text = featured.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = listOf(featured.venue, featured.organizerName)
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                                .ifBlank { featured.description.take(90) },
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

fun OfficialAnnouncementDoc.toLegacyNoticeItem(): OfficialNoticeItem = OfficialNoticeItem(
    id = id,
    publisher = publisherName.ifBlank { institutionName.ifBlank { "Official Institution" } },
    department = institutionName.ifBlank { "Institution" },
    category = category.ifBlank { "Notice" },
    headline = headline,
    summary = body.take(180),
    fullBody = body,
    timeAgo = if (pinned) "Pinned" else priority.replaceFirstChar { it.uppercase() },
    audience = audience.ifBlank { "All verified members" },
    priority = priority.replaceFirstChar { it.uppercase() }.ifBlank { "Standard" },
    attachmentName = attachmentName.takeIf { it.isNotBlank() },
    pinned = pinned,
)

@Composable
private fun CampusShortcutTile(
    label: String,
    icon: ImageVector,
    isLocked: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = LocalCollTalkColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (isLocked) MaterialTheme.colorScheme.surfaceVariant else ext.primarySoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isLocked) ext.textSecondary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
            color = if (isLocked) ext.textSecondary else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            lineHeight = 14.sp,
        )
    }
}

@Composable
fun OfficialAnnouncementCard(
    announcement: OfficialAnnouncementDoc,
    isSaved: Boolean,
    onClick: () -> Unit,
    onToggleSave: () -> Unit,
    onShare: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val ext = LocalCollTalkColors.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (announcement.pinned || announcement.priority == "urgent") 1.2.dp else 0.8.dp,
            color = if (announcement.priority == "urgent") MaterialTheme.colorScheme.error.copy(alpha = 0.6f) else ext.divider,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    VerifiedCheckBadge(VerificationTier.INSTITUTION, size = 15.dp)
                    Text(
                        text = announcement.publisherName.ifBlank { announcement.institutionName.ifBlank { "Official Notice" } },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = ext.officialAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (announcement.pinned) {
                        Surface(shape = RoundedCornerShape(6.dp), color = ext.primarySoft) {
                            Text(
                                "Pinned",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    if (announcement.priority != "normal") {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (announcement.priority == "urgent") {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer
                            },
                        ) {
                            Text(
                                announcement.priority.replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (announcement.priority == "urgent") {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                },
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            Text(
                text = announcement.headline,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold),
            )

            Text(
                text = announcement.body,
                style = MaterialTheme.typography.bodySmall,
                color = ext.textSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = listOf(announcement.category, announcement.audience)
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onShare != null) {
                        IconButton(onClick = onShare, modifier = Modifier.size(36.dp)) {
                            Icon(
                                Icons.Outlined.Share,
                                contentDescription = "Share announcement",
                                tint = ext.textSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    IconButton(onClick = onToggleSave, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = if (isSaved) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = "Save circular",
                            tint = if (isSaved) MaterialTheme.colorScheme.primary else ext.textSecondary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun OfficialNoticeRowCard(
    notice: OfficialNoticeItem,
    isSaved: Boolean,
    onClick: () -> Unit,
    onToggleSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OfficialAnnouncementCard(
        announcement = OfficialAnnouncementDoc(
            id = notice.id,
            publisherName = notice.publisher,
            category = notice.category,
            headline = notice.headline,
            body = notice.summary,
            attachmentName = notice.attachmentName.orEmpty(),
        ),
        isSaved = isSaved,
        onClick = onClick,
        onToggleSave = onToggleSave,
        modifier = modifier,
    )
}
