package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.ui.components.CollTalkEmptyState
import com.example.ui.components.CollTalkFilterChip
import com.example.ui.components.CollTalkSearchBarPill
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState

enum class CareerSubModule(val title: String) {
    OPPORTUNITY_ENGINE("Opportunity Engine"),
    PLACEMENTS("Placements"),
    ALUMNI_NETWORK("Alumni Network"),
    MENTORSHIP("Mentorship"),
    PROJECT_MARKETPLACE("Project Marketplace"),
    SPONSOR_MARKETPLACE("Sponsor Marketplace"),
    MY_APPLICATIONS("My Applications & Saved"),
    CAREER_SEARCH("Career Hub Search"),
}

@Composable
fun CareerHubScreen(
    uiState: CollTalkUiState,
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenModule: (CareerSubModule) -> Unit,
    onOpenOpportunityDetail: (OpportunityItem) -> Unit,
    onToggleSaveOpportunity: (OpportunityItem) -> Unit,
) {
    val ext = LocalCollTalkColors.current
    var modeFilter by remember { mutableStateOf("All") }
    var typeFilter by remember { mutableStateOf("all") }
    var eligibleOnly by remember { mutableStateOf(false) }
    var showFilterMenu by remember { mutableStateOf(false) }

    val modules = listOf(
        Triple(CareerSubModule.OPPORTUNITY_ENGINE, "Opportunity\nEngine", Icons.Outlined.RocketLaunch),
        Triple(CareerSubModule.PLACEMENTS, "Placements", Icons.Outlined.WorkOutline),
        Triple(CareerSubModule.ALUMNI_NETWORK, "Alumni Network", Icons.Outlined.Hub),
        Triple(CareerSubModule.MENTORSHIP, "Mentorship", Icons.Outlined.Handshake),
        Triple(CareerSubModule.PROJECT_MARKETPLACE, "Project\nMarketplace", Icons.Outlined.Layers),
        Triple(CareerSubModule.SPONSOR_MARKETPLACE, "Sponsor\nMarketplace", Icons.Outlined.Apartment),
    )

    val rankedMatches = remember(uiState.opportunityDocs, uiState.profile, modeFilter, typeFilter, eligibleOnly) {
        CareerDomainEngine.rankOpportunities(
            opportunities = uiState.opportunityDocs,
            profile = uiState.profile,
            filter = CareerSearchFilter(
                opportunityType = typeFilter,
                workMode = if (modeFilter == "All") "all" else modeFilter.lowercase(),
                eligibleOnly = eligibleOnly,
            ),
        )
    }

    val appliedIds = remember(uiState.appliedOpportunityIds, uiState.myOpportunityApplications) {
        uiState.appliedOpportunityIds + uiState.myOpportunityApplications
            .filter { it.status != "withdrawn" }
            .map { it.opportunityId }
            .toSet()
    }
    val savedIds = remember(uiState.savedTargetIds, uiState.savedCareerContent) {
        uiState.savedTargetIds + uiState.savedCareerContent.map { it.targetId }.toSet()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 28.dp),
    ) {
        // Header preserving exact CollTalk Career Hub styling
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
                    text = "Career Hub",
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 25.sp),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onOpenModule(CareerSubModule.MY_APPLICATIONS) },
                        modifier = Modifier.testTag("career_saved_button"),
                    ) {
                        Icon(Icons.Outlined.BookmarkBorder, contentDescription = "Saved & Applications")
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

        // Dedicated Career Hub Search pill
        item {
            CollTalkSearchBarPill(
                placeholder = "Search opportunities, projects, alumni, mentors...",
                onClick = { onOpenModule(CareerSubModule.CAREER_SEARCH) },
                modifier = Modifier.padding(horizontal = 16.dp),
                testTag = "career_search_pill",
            )
        }

        // 3x2 Career Hub Module Grid preserving exact layout & names
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                modules.chunked(3).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        row.forEach { (mod, label, icon) ->
                            CareerModuleTile(
                                label = label,
                                icon = icon,
                                onClick = { onOpenModule(mod) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("career_module_${mod.name.lowercase()}"),
                            )
                        }
                    }
                }
            }
        }

        // Recommended for you section header + genuine filter menu
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Recommended for you",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                )
                Box {
                    IconButton(
                        onClick = { showFilterMenu = true },
                        modifier = Modifier.size(36.dp).testTag("career_filter_button"),
                    ) {
                        Icon(Icons.Outlined.Tune, contentDescription = "Filter opportunities", modifier = Modifier.size(20.dp))
                    }
                    DropdownMenu(expanded = showFilterMenu, onDismissRequest = { showFilterMenu = false }) {
                        listOf("All", "Remote", "Hybrid", "Onsite").forEach { opt ->
                            DropdownMenuItem(
                                text = { Text("Mode: $opt") },
                                onClick = {
                                    modeFilter = opt
                                    showFilterMenu = false
                                },
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(if (eligibleOnly) "Show All Listings" else "Verified Eligibility Only") },
                            onClick = {
                                eligibleOnly = !eligibleOnly
                                showFilterMenu = false
                            },
                        )
                    }
                }
            }
        }

        // Quick opportunity type filter bar across all 9 canonical types
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                item {
                    CollTalkFilterChip(
                        label = "All",
                        selected = typeFilter == "all",
                        onClick = { typeFilter = "all" },
                    )
                }
                items(CareerOpportunityType.entries) { oppType ->
                    CollTalkFilterChip(
                        label = oppType.label,
                        selected = typeFilter == oppType.wireValue,
                        onClick = { typeFilter = oppType.wireValue },
                    )
                }
            }
        }

        if (rankedMatches.isEmpty()) {
            item {
                CollTalkEmptyState(
                    icon = Icons.Outlined.WorkOutline,
                    title = "No matching opportunities yet",
                    subtitle = "Explore verified internships, research roles, scholarships, fellowships, and competitions as authorized publishers post them.",
                    testTag = "career_empty_state",
                )
            }
        } else {
            items(rankedMatches, key = { it.opportunity.id }) { match ->
                val oppItem = CareerDomainEngine.toLegacyOpportunityItem(match.opportunity, match)
                val saved = match.opportunity.id in savedIds
                val applied = match.opportunity.id in appliedIds
                OpportunityCardItem(
                    opportunity = oppItem,
                    isSaved = saved,
                    isApplied = applied,
                    isVerifiedListing = match.opportunity.verificationStatus == "verified",
                    applicationMethod = match.opportunity.applicationMethod,
                    onViewOpportunity = { onOpenOpportunityDetail(oppItem) },
                    onToggleSave = { onToggleSaveOpportunity(oppItem) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun CareerModuleTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = LocalCollTalkColors.current
    Surface(
        modifier = modifier
            .height(98.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.8.dp, ext.divider),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ext.primarySoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.height(7.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                lineHeight = 14.sp,
            )
        }
    }
}

@Composable
fun OpportunityCardItem(
    opportunity: OpportunityItem,
    isSaved: Boolean,
    isApplied: Boolean,
    isVerifiedListing: Boolean = false,
    applicationMethod: String = "internal",
    onViewOpportunity: () -> Unit,
    onToggleSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = LocalCollTalkColors.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onViewOpportunity),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.8.dp, ext.divider),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ext.primarySoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (opportunity.category.contains("Research", true)) {
                            Icons.Outlined.CenterFocusWeak
                        } else {
                            Icons.Outlined.WorkOutline
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = opportunity.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp),
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isVerifiedListing) {
                            Icon(
                                imageVector = Icons.Rounded.Verified,
                                contentDescription = "Verified opportunity",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                    Text(
                        text = "${opportunity.organization} · ${opportunity.category} · ${opportunity.mode}",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary,
                    )
                    if (opportunity.skills.isNotEmpty()) {
                        Text(
                            text = opportunity.skills.take(3).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary,
                        )
                    }
                }
                IconButton(
                    onClick = onToggleSave,
                    modifier = Modifier.size(48.dp).testTag("opp_save_${opportunity.id}"),
                ) {
                    Icon(
                        imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = "Save opportunity",
                        tint = if (isSaved) MaterialTheme.colorScheme.primary else ext.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = opportunity.relevanceReason,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Button(
                onClick = onViewOpportunity,
                shape = RoundedCornerShape(11.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Text(
                    text = when {
                        isApplied -> "Applied · Track Status"
                        applicationMethod == "external" -> "View & Official Apply Link"
                        else -> "View Opportunity"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                )
            }
        }
    }
}
