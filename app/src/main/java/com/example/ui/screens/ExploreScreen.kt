package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CollTalkTaxonomy
import com.example.data.model.ExploreItem
import com.example.data.model.StoryItem
import com.example.ui.components.*
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(
    uiState: CollTalkUiState,
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onToggleLike: (String) -> Unit,
    onAddComment: (String, String) -> Unit,
    onToggleSave: (ExploreItem) -> Unit,
    onCreatePost: (category: String, caption: String, mediaKey: String, repoLink: String, skills: String) -> Unit,
    onMarkStorySeen: (String) -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenEvent: (String) -> Unit,
    onReportPost: (String) -> Unit
) {
    val ext = LocalCollTalkColors.current
    var selectedCategory by remember { mutableStateOf("For You") }
    var isGridMode by remember { mutableStateOf(true) }
    var selectedPost by remember { mutableStateOf<ExploreItem?>(null) }
    var activeStory by remember { mutableStateOf<StoryItem?>(null) }
    var showCreatePostSheet by remember { mutableStateOf(false) }

    val filteredItems = remember(uiState.exploreFeed, selectedCategory, uiState.profile.institution) {
        if (selectedCategory == "For You") uiState.exploreFeed
        else uiState.exploreFeed.filter {
            it.category.equals(selectedCategory, ignoreCase = true) ||
                (selectedCategory == "My Campus" &&
                    uiState.profile.institution.isNotBlank() &&
                    it.institution.contains(uiState.profile.institution, ignoreCase = true))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Explore Header matching mockup
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Explore",
                style = MaterialTheme.typography.headlineLarge.copy(fontSize = 25.sp),
                color = MaterialTheme.colorScheme.onBackground
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { showCreatePostSheet = true },
                    modifier = Modifier.testTag("explore_create_post_button")
                ) {
                    Icon(Icons.Outlined.AddBox, contentDescription = "Create Social Post")
                }
                IconButton(
                    onClick = onOpenNotifications,
                    modifier = Modifier.testTag("explore_notifications_button")
                ) {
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

        // Prominent pill search bar
        CollTalkSearchBarPill(
            placeholder = "Search people, projects, communities...",
            onClick = onOpenSearch,
            modifier = Modifier.padding(horizontal = 16.dp),
            testTag = "explore_search_pill"
        )

        // Horizontally scrollable academic discovery categories
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 10.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(CollTalkTaxonomy.exploreCategories) { category ->
                CollTalkFilterChip(
                    label = category,
                    selected = selectedCategory == category,
                    onClick = { selectedCategory = category }
                )
            }
        }

        // Sub-header: Discover your network + Grid / Social Feed toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (isGridMode) "Discover your network" else "Social Feed & Stories",
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { isGridMode = true },
                    modifier = Modifier.size(38.dp).testTag("explore_grid_toggle")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.GridView,
                        contentDescription = "3-column discovery grid",
                        tint = if (isGridMode) MaterialTheme.colorScheme.primary else ext.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = { isGridMode = false },
                    modifier = Modifier.size(38.dp).testTag("explore_feed_toggle")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ViewAgenda,
                        contentDescription = "Social Feed view",
                        tint = if (!isGridMode) MaterialTheme.colorScheme.primary else ext.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (filteredItems.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CollTalkEmptyState(
                    icon = Icons.Outlined.Explore,
                    title = "Nothing to explore yet",
                    subtitle = "Follow peers, join campus communities or share your first post.",
                    actionLabel = "Create Post",
                    onAction = { showCreatePostSheet = true },
                    testTag = "explore_empty_state"
                )
            }
        } else if (isGridMode) {
            // Instagram-style edge-to-edge 3-column media discovery grid
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val rows = filteredItems.chunked(3)
                items(rows) { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        rowItems.forEach { item ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clickable { selectedPost = item }
                                    .testTag("explore_tile_${item.id}")
                            ) {
                                AcademicMediaVisual(
                                    visual = item.visual,
                                    contentDescription = item.caption,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (item.mediaBadge.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color.Black.copy(alpha = 0.56f))
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        val icon = when (item.mediaBadge) {
                                            "VIDEO" -> Icons.Rounded.PlayArrow
                                            "PROJECT" -> Icons.Outlined.Layers
                                            "EVENT" -> Icons.Outlined.Event
                                            else -> Icons.Outlined.Collections
                                        }
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = item.mediaBadge,
                                            tint = Color.White,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
                item {
                    Text(
                        text = "Official campus circulars remain separate in Campus → Official News.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.textSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    )
                }
            }
        } else {
            // Social Feed Mode with Campus Stories Row
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                if (uiState.stories.isNotEmpty()) {
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(uiState.stories) { story ->
                                val seen = story.id in uiState.seenStories
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(68.dp)
                                        .clickable {
                                            onMarkStorySeen(story.id)
                                            activeStory = story
                                        }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(62.dp)
                                            .clip(CircleShape)
                                            .border(
                                                width = 2.dp,
                                                color = if (seen) ext.divider else MaterialTheme.colorScheme.primary,
                                                shape = CircleShape
                                            )
                                            .padding(3.dp)
                                    ) {
                                        AcademicMediaVisual(
                                            visual = story.visual,
                                            contentDescription = story.authorName,
                                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = story.authorName,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        ThinHairlineDivider()
                    }
                }

                items(filteredItems, key = { "feed_${it.id}" }) { post ->
                    val isLiked = post.id in uiState.localLikes
                    val isSaved = post.id in uiState.savedTargetIds
                    SocialFeedPostRow(
                        post = post,
                        isLiked = isLiked,
                        isSaved = isSaved,
                        onOpenDetail = { selectedPost = post },
                        onLike = { onToggleLike(post.id) },
                        onSave = { onToggleSave(post) },
                        onOpenProject = onOpenProject,
                        onOpenEvent = onOpenEvent
                    )
                    ThinHairlineDivider()
                }
            }
        }
    }

    // Full Post Detail Bottom Sheet
    selectedPost?.let { rawPost ->
        val post = uiState.exploreFeed.find { it.id == rawPost.id } ?: rawPost
        val isLiked = post.id in uiState.localLikes
        val isSaved = post.id in uiState.savedTargetIds
        var commentDraft by remember(post.id) { mutableStateOf("") }

        ModalBottomSheet(onDismissRequest = { selectedPost = null }) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(post.authorName, style = MaterialTheme.typography.titleSmall)
                                VerifiedCheckBadge(post.verification, 14.dp)
                                DataOriginBadge(post.origin)
                            }
                            Text(
                                "${post.institution} · ${post.category} · ${post.timeAgo}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.textSecondary
                            )
                        }
                        IconButton(onClick = { onReportPost(post.caption.take(40)) }) {
                            Icon(Icons.Outlined.Flag, contentDescription = "Report content", tint = ext.textSecondary)
                        }
                    }

                    AcademicMediaVisual(
                        visual = post.visual,
                        contentDescription = post.caption,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.1f)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onToggleLike(post.id) }) {
                                Icon(
                                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = "React",
                                    tint = if (isLiked) ext.error else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text("${post.likesCount}", style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.width(12.dp))
                            Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = "Comments", modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("${post.comments.size}", style = MaterialTheme.typography.labelMedium)
                        }
                        IconButton(onClick = { onToggleSave(post) }) {
                            Icon(
                                imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                                contentDescription = "Save Post",
                                tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(post.caption, style = MaterialTheme.typography.bodyMedium)

                        if (post.skills.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(post.skills) { skill ->
                                    Surface(shape = RoundedCornerShape(8.dp), color = ext.primarySoft) {
                                        Text(
                                            text = skill,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (post.linkedProjectId != null) {
                            OutlinedButton(
                                onClick = {
                                    selectedPost = null
                                    onOpenProject(post.linkedProjectId)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.Layers, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Open in Project Marketplace")
                            }
                        }
                        if (post.linkedEventId != null) {
                            OutlinedButton(
                                onClick = {
                                    selectedPost = null
                                    onOpenEvent(post.linkedEventId)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.Event, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("View Event Registration")
                            }
                        }

                        ThinHairlineDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text("Discussion", style = MaterialTheme.typography.titleSmall)
                        post.comments.forEach { (author, body) ->
                            Text(
                                text = "$author: $body",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = commentDraft,
                                onValueChange = { commentDraft = it },
                                placeholder = { Text("Add a helpful comment...") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    if (commentDraft.isNotBlank()) {
                                        onAddComment(post.id, commentDraft)
                                        commentDraft = ""
                                    }
                                }
                            ) { Text("Post") }
                        }
                    }
                }
            }
        }
    }

    // Story Viewer Dialog
    activeStory?.let { story ->
        AlertDialog(
            onDismissRequest = { activeStory = null },
            title = {
                Column {
                    Text(story.authorName, style = MaterialTheme.typography.titleMedium)
                    Text("${story.clubOrDept} · ${story.timeAgo}", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AcademicMediaVisual(
                        visual = story.visual,
                        contentDescription = story.caption,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.1f)
                            .clip(RoundedCornerShape(14.dp))
                    )
                    Text(story.caption, style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                Button(onClick = { activeStory = null }) { Text("Close") }
            }
        )
    }

    // Create Post Bottom Sheet (Persists to Firestore!)
    if (showCreatePostSheet) {
        var category by remember { mutableStateOf("Projects") }
        var caption by remember { mutableStateOf("") }
        var repoLink by remember { mutableStateOf("") }
        var skills by remember { mutableStateOf("") }
        var mediaKey by remember { mutableStateOf("hackathon") }

        ModalBottomSheet(onDismissRequest = { showCreatePostSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Create Academic Post", style = MaterialTheme.typography.titleMedium)
                    BackendStatusPill(label = "Cloud Synced", connected = true)
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("Projects", "Research", "Campus Life", "Clubs", "Achievements")) { cat ->
                        CollTalkFilterChip(label = cat, selected = category == cat, onClick = { category = cat })
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("terravue" to "3D Mesh", "robotics" to "Robotics Lab", "hackathon" to "Hackathon", "library" to "Library")) { (key, label) ->
                        CollTalkFilterChip(label = label, selected = mediaKey == key, onClick = { mediaKey = key })
                    }
                }
                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it },
                    label = { Text("Share an update, project demo, or question...") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("create_post_caption_input")
                )
                if (category == "Projects" || category == "Research") {
                    OutlinedTextField(
                        value = repoLink,
                        onValueChange = { repoLink = it },
                        label = { Text("GitHub / Paper link (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = skills,
                        onValueChange = { skills = it },
                        label = { Text("Skills (comma separated)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Button(
                    onClick = {
                        if (caption.isNotBlank()) {
                            onCreatePost(category, caption, mediaKey, repoLink, skills)
                            showCreatePostSheet = false
                        }
                    },
                    enabled = caption.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("publish_post_button")
                ) {
                    Text("Publish to Explore")
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun SocialFeedPostRow(
    post: ExploreItem,
    isLiked: Boolean,
    isSaved: Boolean,
    onOpenDetail: () -> Unit,
    onLike: () -> Unit,
    onSave: () -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenEvent: (String) -> Unit
) {
    val ext = LocalCollTalkColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenDetail)
            .padding(vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(post.authorName, style = MaterialTheme.typography.titleSmall)
                    VerifiedCheckBadge(post.verification, 14.dp)
                }
                Text(
                    "${post.institution} · ${post.timeAgo}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.textSecondary
                )
            }
            Surface(shape = RoundedCornerShape(8.dp), color = ext.chipUnselected) {
                Text(
                    text = post.category,
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.textSecondary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        AcademicMediaVisual(
            visual = post.visual,
            contentDescription = post.caption,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.2f)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onLike) {
                    Icon(
                        imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Like",
                        tint = if (isLiked) ext.error else MaterialTheme.colorScheme.onSurface
                    )
                }
                Text("${post.likesCount}", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.width(12.dp))
                IconButton(onClick = onOpenDetail) {
                    Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = "Comment")
                }
                Text("${post.comments.size}", style = MaterialTheme.typography.labelMedium)
            }
            IconButton(onClick = onSave) {
                Icon(
                    imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                    contentDescription = "Save",
                    tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Text(
            text = post.caption,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        if (post.linkedProjectId != null) {
            TextButton(
                onClick = { onOpenProject(post.linkedProjectId) },
                modifier = Modifier.padding(horizontal = 8.dp)
            ) {
                Text("View Project in Marketplace →")
            }
        } else if (post.linkedEventId != null) {
            TextButton(
                onClick = { onOpenEvent(post.linkedEventId) },
                modifier = Modifier.padding(horizontal = 8.dp)
            ) {
                Text("Register in Event Hub →")
            }
        }
    }
}
