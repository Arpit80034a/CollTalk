package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AppNotificationItem
import com.example.data.model.PublicProfileDoc
import com.example.ui.components.CollTalkEmptyState
import com.example.ui.components.CollTalkFilterChip
import com.example.ui.components.ThinHairlineDivider
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState
import kotlinx.coroutines.delay

/**
 * Full SRS Phase 4 Universal Search covering all 9 canonical entities:
 * Users, Communities, Institutions, Posts, Projects, Events, Opportunities, Alumni, Mentors.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UniversalSearchScreen(
    uiState: CollTalkUiState,
    onBack: () -> Unit,
    onRunUniversalSearch: (query: String, category: String) -> Unit = { _, _ -> },
    onOpenChat: (String) -> Unit,
    onStartDirectChat: (PublicProfileDoc) -> Unit = {},
    onFollowUser: (String, String) -> Unit = { _, _ -> },
    onUnfollowUser: (String, String) -> Unit = { _, _ -> },
    onConnectUser: (String, String) -> Unit = { _, _ -> },
    onOpenContactsDiscovery: () -> Unit = {},
    onOpenPost: (String) -> Unit = {},
    onOpenCommunity: () -> Unit = {},
    onOpenProject: (String) -> Unit,
    onOpenEvent: (String) -> Unit = {},
    onOpenOpportunity: (String) -> Unit,
    onOpenNotice: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    val ext = LocalCollTalkColors.current
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("All") }
    val filters = listOf(
        "All",
        "Users",
        "Communities",
        "Institutions",
        "Posts",
        "Projects",
        "Events",
        "Opportunities",
        "Alumni",
        "Mentors"
    )

    LaunchedEffect(query, filter) {
        if (query.trim().length >= 2) {
            delay(250L)
            onRunUniversalSearch(query.trim(), filter.lowercase())
        }
    }

    val result = uiState.universalSearchResult

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search users, communities, posts, projects...") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear")
                        }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
                    .testTag("universal_search_input")
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filters) { f ->
                CollTalkFilterChip(
                    label = f,
                    selected = filter == f,
                    onClick = { filter = f }
                )
            }
        }
        ThinHairlineDivider(Modifier.padding(top = 6.dp))

        if (uiState.isSearchingUniversal) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (query.trim().length < 2) {
                item {
                    OutlinedCard(
                        onClick = onOpenContactsDiscovery,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("search_open_contacts_discovery")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PersonSearch,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Contacts, QR & People Discovery", fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Find opted-in contacts, filter by institution or skills, scan QR, or invite friends.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.textSecondary
                                )
                            }
                        }
                    }
                }
                item {
                    CollTalkEmptyState(
                        icon = Icons.Outlined.Search,
                        title = "Universal CollTalk Search",
                        subtitle = "Type at least 2 characters to search Users, Communities, Institutions, Posts, Projects, Events, Opportunities, Alumni, and Mentors."
                    )
                }
            } else {
                val showUsers = filter == "All" || filter == "Users"
                val showCommunities = filter == "All" || filter == "Communities"
                val showInstitutions = filter == "All" || filter == "Institutions"
                val showPosts = filter == "All" || filter == "Posts"
                val showProjects = filter == "All" || filter == "Projects"
                val showEvents = filter == "All" || filter == "Events"
                val showOpportunities = filter == "All" || filter == "Opportunities"
                val showAlumni = filter == "All" || filter == "Alumni"
                val showMentors = filter == "All" || filter == "Mentors"

                val users = if (showUsers) result.users else emptyList()
                val communities = if (showCommunities) result.communities else emptyList()
                val institutions = if (showInstitutions) result.institutions else emptyList()
                val posts = if (showPosts) result.posts else emptyList()
                val projects = if (showProjects) result.projects else emptyList()
                val events = if (showEvents) result.events else emptyList()
                val opportunities = if (showOpportunities) result.opportunities else emptyList()
                val alumni = if (showAlumni) result.alumni else emptyList()
                val mentors = if (showMentors) result.mentors else emptyList()

                val totalHits = users.size + communities.size + institutions.size + posts.size +
                    projects.size + events.size + opportunities.size + alumni.size + mentors.size

                if (totalHits == 0 && !uiState.isSearchingUniversal) {
                    item {
                        CollTalkEmptyState(
                            icon = Icons.Outlined.SearchOff,
                            title = "No results found",
                            subtitle = "No authorized CollTalk records matched \"${query.trim()}\". Privacy settings and blocks are respected."
                        )
                    }
                }

                items(users, key = { "u_${it.uid}" }) { person ->
                    val isFollowing = person.uid in uiState.followingUids
                    val isConnected = person.uid in uiState.acceptedConnectionUids
                    val isPendingConn = person.uid in uiState.pendingOutgoingConnectionUids
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .padding(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("User", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = "${person.displayName.ifBlank { "@${person.username}" }} (@${person.username})",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = listOf(person.institution, person.programme).filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    if (isFollowing) onUnfollowUser(person.uid, person.displayName)
                                    else onFollowUser(person.uid, person.displayName)
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text(if (isFollowing) "Following" else "Follow")
                            }
                            OutlinedButton(
                                onClick = { if (!isConnected && !isPendingConn) onConnectUser(person.uid, person.displayName) },
                                enabled = !isConnected && !isPendingConn,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text(
                                    when {
                                        isConnected -> "Connected"
                                        isPendingConn -> "Requested"
                                        else -> "Connect"
                                    }
                                )
                            }
                            OutlinedButton(
                                onClick = { onStartDirectChat(person) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text("Message")
                            }
                        }
                    }
                    ThinHairlineDivider()
                }

                items(communities, key = { "comm_${it.id}" }) { c ->
                    SearchHitRow("Community", c.name, "${c.type} · ${c.membersCount} members") { onOpenCommunity() }
                }
                items(institutions, key = { "inst_${it.id}" }) { i ->
                    SearchHitRow("Institution", i.name, i.location.ifBlank { i.programmes.joinToString(", ") }) { onOpenCommunity() }
                }
                items(posts, key = { "post_${it.id}" }) { p ->
                    SearchHitRow("Post · ${p.category}", p.authorName, p.caption.take(110)) { onOpenPost(p.id) }
                }
                items(projects, key = { "proj_${it.id}" }) { p ->
                    SearchHitRow("Project", p.title, "${p.category} · ${p.ownerName}") { onOpenProject(p.id) }
                }
                items(events, key = { "ev_${it.id}" }) { e ->
                    SearchHitRow("Event", e.title, "${e.organizer} · ${e.dateLabel}") { onOpenEvent(e.id) }
                }
                items(opportunities, key = { "opp_${it.id}" }) { o ->
                    SearchHitRow("Opportunity", o.title, "${o.organization} · ${o.mode}") { onOpenOpportunity(o.id) }
                }
                items(alumni, key = { "alum_${it.id}" }) { a ->
                    SearchHitRow("Alumni", a.name, "${a.role} · ${a.company}") { onBack() }
                }
                items(mentors, key = { "mentor_${it.id}" }) { m ->
                    SearchHitRow("Mentor", m.name, "${m.title} · ${m.expertise.take(3).joinToString(", ")}") { onBack() }
                }
            }
        }
    }
}

@Composable
private fun SearchHitRow(type: String, title: String, subtitle: String, onClick: () -> Unit) {
    val ext = LocalCollTalkColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(type, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    ThinHairlineDivider()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    notifications: List<AppNotificationItem>,
    onBack: () -> Unit,
    onMarkAllRead: () -> Unit,
    onOpenNotification: (AppNotificationItem) -> Unit
) {
    BackHandler(onBack = onBack)
    val ext = LocalCollTalkColors.current

    Scaffold(
        topBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.background)) {
                TopAppBar(
                    title = { Text("Notifications", style = MaterialTheme.typography.titleLarge) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (notifications.isNotEmpty()) {
                            TextButton(onClick = onMarkAllRead) {
                                Text("Mark all read")
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                )
                ThinHairlineDivider()
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            if (notifications.isEmpty()) {
                item {
                    Box(modifier = Modifier.padding(16.dp)) {
                        CollTalkEmptyState(
                            icon = Icons.Outlined.NotificationsNone,
                            title = "No notifications yet",
                            subtitle = "Follows, connection requests, post reactions, comments, and verified campus updates will appear here."
                        )
                    }
                }
            } else {
                items(notifications, key = { it.id }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (item.unread) ext.primarySoft.copy(alpha = 0.45f) else MaterialTheme.colorScheme.background)
                            .clickable { onOpenNotification(item) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 5.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (item.unread) MaterialTheme.colorScheme.primary else ext.divider)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(item.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(item.timeAgo, style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                            }
                            Text(
                                item.title,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = if (item.unread) FontWeight.Bold else FontWeight.Medium
                                )
                            )
                            Text(item.body, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
                        }
                    }
                    ThinHairlineDivider()
                }
            }
        }
    }
}
