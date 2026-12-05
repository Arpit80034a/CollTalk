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
import com.example.data.model.CampusEventItem
import com.example.data.model.OfficialNoticeItem
import com.example.data.model.VerificationTier
import com.example.ui.components.AcademicMediaVisual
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
    onOpenEventDetail: (CampusEventItem) -> Unit
) {
    val ext = LocalCollTalkColors.current
    val isVerifiedInst = uiState.profile.approvedVerificationStatus == "Verified" &&
        uiState.profile.verifiedInstitutionId.isNotBlank()
    val institutionTitle = uiState.profile.institution.ifBlank { "No institution linked yet" }
    val facultySubtitle = uiState.profile.faculty.ifBlank {
        if (isVerifiedInst) "Verified Campus Member" else "Verification status: ${uiState.profile.verificationStatus}"
    }
    val programmeLine = listOf(
        uiState.profile.programme.takeIf { it.isNotBlank() },
        uiState.profile.graduationYear.takeIf { it.isNotBlank() }?.let { "Batch $it" }
    ).filterNotNull().joinToString(" · ")

    val shortcuts = listOf(
        Triple(CampusSubModule.OFFICIAL_NEWS, "Official News", Icons.Outlined.Campaign),
        Triple(CampusSubModule.COMMUNITIES, "Communities", Icons.Outlined.Groups),
        Triple(CampusSubModule.EVENT_HUB, "Event Hub", Icons.Outlined.CalendarToday),
        Triple(CampusSubModule.CLUBS, "Clubs", Icons.Outlined.OutlinedFlag),
        Triple(CampusSubModule.RESOURCES, "Resources", Icons.Outlined.MenuBook),
        Triple(CampusSubModule.ANONYMOUS_HELP, "Anonymous Help", Icons.Outlined.LiveHelp),
        Triple(CampusSubModule.SCHOOL_BRIDGE, "School Bridge", Icons.Outlined.AccountBalance),
        Triple(CampusSubModule.FACULTY, "Faculty", Icons.Outlined.Badge)
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Campus",
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 25.sp),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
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
                            }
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
                    .testTag("campus_university_banner")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.School,
                            contentDescription = "Institution emblem",
                            tint = CampusBannerEnd,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = institutionTitle,
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isVerifiedInst) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = "Verified Institution",
                                    tint = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Text(
                            text = facultySubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                        if (programmeLine.isNotBlank()) {
                            Text(
                                text = programmeLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.72f)
                            )
                        }
                    }
                }
            }
        }

        // 4x2 Compact Institutional Quick-Access Grid
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                shortcuts.chunked(4).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        row.forEach { (module, label, icon) ->
                            CampusShortcutTile(
                                label = label,
                                icon = icon,
                                onClick = {
                                    if (module == CampusSubModule.SCHOOL_BRIDGE && !com.example.data.FeatureFlags.schoolBridgeEnabled) {
                                        // Gated off until legal & minor-safety verification completes
                                    } else {
                                        onOpenModule(module)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("campus_shortcut_${module.name.lowercase()}")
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
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Official News",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "View all",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onOpenModule(CampusSubModule.OFFICIAL_NEWS) }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }

        if (uiState.officialNotices.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.Campaign,
                    title = "No official notices yet",
                    subtitle = "Official announcements from your verified institution will appear here.",
                    testTag = "campus_notices_empty_state"
                )
            }
        } else {
            items(uiState.officialNotices.take(2).size) { idx ->
                val notice = uiState.officialNotices[idx]
                val isSaved = notice.id in uiState.savedTargetIds
                OfficialNoticeRowCard(
                    notice = notice,
                    isSaved = isSaved,
                    onClick = { onOpenNoticeDetail(notice) },
                    onToggleSave = { onToggleSaveNotice(notice) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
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
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Upcoming Events",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "Event Hub",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onOpenModule(CampusSubModule.EVENT_HUB) }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }

            val featured = uiState.campusEvents.firstOrNull()
            if (featured == null) {
                CollTalkEmptyState(
                    icon = Icons.Outlined.CalendarToday,
                    title = "No upcoming events yet",
                    subtitle = "Verified campus workshops, hackathons, and club events will appear here.",
                    testTag = "campus_events_empty_state"
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenEventDetail(featured) }
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("campus_featured_event_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    AcademicMediaVisual(
                        visual = featured.visual,
                        contentDescription = featured.title,
                        modifier = Modifier
                            .size(width = 104.dp, height = 78.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = featured.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.5.sp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${featured.category} · ${featured.organizer}",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "View Event",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CampusShortcutTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalCollTalkColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(ext.primarySoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            lineHeight = 14.sp
        )
    }
}

@Composable
fun OfficialNoticeRowCard(
    notice: OfficialNoticeItem,
    isSaved: Boolean,
    onClick: () -> Unit,
    onToggleSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalCollTalkColors.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.8.dp, ext.divider)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VerifiedCheckBadge(VerificationTier.INSTITUTION, size = 15.dp)
                    Text(
                        text = notice.publisher,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = ext.officialAccent
                    )
                }
                Text(
                    text = notice.timeAgo,
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.textSecondary
                )
            }

            Text(
                text = notice.headline,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp)
            )

            Text(
                text = notice.summary,
                style = MaterialTheme.typography.bodySmall,
                color = ext.textSecondary
            )

            if (notice.attachmentName != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "View Circular",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onToggleSave,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (isSaved) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = "Save circular",
                            tint = if (isSaved) MaterialTheme.colorScheme.primary else ext.textSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }
}
