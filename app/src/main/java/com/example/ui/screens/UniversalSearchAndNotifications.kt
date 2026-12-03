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
import androidx.compose.ui.unit.dp
import com.example.data.demo.DemoDataAdapter
import com.example.data.model.AppNotificationItem
import com.example.data.model.PublicProfileDoc
import com.example.ui.components.CollTalkFilterChip
import com.example.ui.components.ThinHairlineDivider
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UniversalSearchScreen(
    uiState: CollTalkUiState,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    onStartDirectChat: (PublicProfileDoc) -> Unit = {},
    onOpenProject: (String) -> Unit,
    onOpenOpportunity: (String) -> Unit,
    onOpenNotice: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    val ext = LocalCollTalkColors.current
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("All") }
    val filters = listOf("All", "People", "Chats", "Projects", "Opportunities", "Official News", "Alumni")
    val trending = listOf("Computer vision research", "TerraVue", "Robotics", "Internship", "Exam Schedule")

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
                placeholder = { Text("Search people, projects, notices, skills...") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear")
                        }
                    }
                },
                modifier = Modifier.weight(1f).padding(end = 8.dp).testTag("universal_search_input")
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filters) { f ->
                CollTalkFilterChip(label = f, selected = filter == f, onClick = { filter = f })
            }
        }
        ThinHairlineDivider(Modifier.padding(top = 6.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (query.isBlank()) {
                item {
                    Text("Trending Academic Searches", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        trending.forEach { topic ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { query = topic }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Outlined.TrendingUp, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Text(topic, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            } else {
                val q = query.trim()
                val peopleHits = if (filter == "All" || filter == "People") {
                    uiState.discoverableUsers.filter {
                        it.displayName.contains(q, true) ||
                            it.username.contains(q, true) ||
                            it.institution.contains(q, true) ||
                            it.department.contains(q, true) ||
                            it.skills.any { s -> s.contains(q, true) } ||
                            it.interests.any { s -> s.contains(q, true) }
                    }
                } else emptyList()
                val chatHits = if (filter == "All" || filter == "Chats") {
                    uiState.conversations.filter { it.name.contains(q, true) || it.lastPreview.contains(q, true) }
                } else emptyList()
                val projHits = if (filter == "All" || filter == "Projects") {
                    DemoDataAdapter.projects.filter {
                        it.title.contains(q, true) || it.description.contains(q, true) || it.skills.any { s -> s.contains(q, true) }
                    }
                } else emptyList()
                val oppHits = if (filter == "All" || filter == "Opportunities") {
                    DemoDataAdapter.opportunities.filter {
                        it.title.contains(q, true) || it.description.contains(q, true) || it.skills.any { s -> s.contains(q, true) }
                    }
                } else emptyList()
                val noticeHits = if (filter == "All" || filter == "Official News") {
                    DemoDataAdapter.officialNotices.filter { it.headline.contains(q, true) || it.summary.contains(q, true) }
                } else emptyList()
                val alumniHits = if (filter == "All" || filter == "Alumni") {
                    DemoDataAdapter.alumniDirectory.filter {
                        it.name.contains(q, true) || it.role.contains(q, true) || it.skills.any { s -> s.contains(q, true) }
                    }
                } else emptyList()

                if (peopleHits.isEmpty() && chatHits.isEmpty() && projHits.isEmpty() && oppHits.isEmpty() && noticeHits.isEmpty() && alumniHits.isEmpty()) {
                    item {
                        Text("No matches found for \"$q\". Try searching a @username, \"Computer Vision\", \"TerraVue\", or \"Robotics\".", style = MaterialTheme.typography.bodyMedium, color = ext.textSecondary)
                    }
                }

                items(peopleHits, key = { "person_${it.uid}" }) { person ->
                    SearchHitRow(
                        type = "CollTalk Member · Tap to Message",
                        title = "${person.displayName} (@${person.username})",
                        subtitle = "${person.institution} · ${person.programme}"
                    ) { onStartDirectChat(person) }
                }
                items(chatHits) { c ->
                    SearchHitRow("Chat / Community", c.name, c.lastPreview) { onOpenChat(c.id) }
                }
                items(projHits) { p ->
                    SearchHitRow("Project Marketplace", p.title, p.category) { onOpenProject(p.id) }
                }
                items(oppHits) { o ->
                    SearchHitRow("Career Opportunity (Demo)", o.title, "${o.organization} · ${o.mode}") { onOpenOpportunity(o.id) }
                }
                items(noticeHits) { n ->
                    SearchHitRow("Official News", n.headline, n.publisher) { onOpenNotice(n.id) }
                }
                items(alumniHits) { a ->
                    SearchHitRow("Verified Alumni", a.name, "${a.role} · ${a.company}") { onOpenChat("conv_alumni") }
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
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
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
                        TextButton(onClick = onMarkAllRead) {
                            Text("Mark all read")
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
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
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
