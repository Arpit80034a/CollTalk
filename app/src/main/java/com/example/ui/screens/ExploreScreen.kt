package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.data.repository.StorageRepository
import com.example.media.AuthorizedMediaImage
import com.example.ui.components.CollTalkFilterChip
import com.example.ui.components.ThinHairlineDivider
import com.example.ui.components.VerifiedCheckBadge
import com.example.ui.theme.BrandGradientEnd
import com.example.ui.theme.BrandGradientStart
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState

const val FRESH_EXPLORE_EMPTY_MESSAGE = "Discover people and create your first update."

private val ExploreTopicChips = listOf(
    "All",
    "Projects",
    "Research",
    "Clubs",
    "Events",
    "Achievements",
    "Campus Life",
    "Career & Internships"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(
    uiState: CollTalkUiState,
    storageRepository: StorageRepository,
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenFindPeople: () -> Unit,
    onOpenCommunities: () -> Unit,
    onSelectMode: (ExploreFeedMode) -> Unit,
    onToggleMyCampus: (Boolean) -> Unit,
    onSelectTopic: (String) -> Unit,
    onToggleChronological: (Boolean) -> Unit,
    onRefreshFeed: () -> Unit,
    onLoadMoreFeed: () -> Unit,
    onSelectPostForDetail: (String?) -> Unit,
    onSelectStoryForViewers: (String?) -> Unit,
    onReactToPost: (postId: String, reactionType: String?) -> Unit,
    onAddThreadedComment: (postId: String, text: String, parentCommentId: String, replyToAuthorName: String) -> Unit,
    onVotePoll: (postId: String, optionIndex: Int) -> Unit,
    onToggleSave: (ExploreItem) -> Unit,
    onShareToConversation: (ExploreItem, String) -> Unit,
    onEditPost: (
        postId: String,
        caption: String,
        category: String,
        visibility: String,
        skillsCsv: String,
        topicsCsv: String,
        repoLink: String
    ) -> Unit,
    onDeletePost: (String) -> Unit,
    onHideOrNotInterested: (postId: String, reason: String) -> Unit,
    onMuteTopic: (String) -> Unit,
    onReportPost: (String) -> Unit,
    onFollowAuthor: (uid: String, displayName: String) -> Unit,
    onUnfollowAuthor: (uid: String, displayName: String) -> Unit,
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
    onPublishContent: (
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
        draftIdToClear: String?,
        onPublished: () -> Unit
    ) -> Unit,
    onMarkStorySeen: (String) -> Unit,
    onDeleteStory: (String) -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenEvent: (String) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalCollTalkColors.current

    var creatorInitialType by remember { mutableStateOf<SocialContentType?>(null) }
    var activeStory by remember { mutableStateOf<StoryItem?>(null) }
    var shareTargetPost by remember { mutableStateOf<ExploreItem?>(null) }
    var editTargetPost by remember { mutableStateOf<ExploreItem?>(null) }
    var reportTargetPost by remember { mutableStateOf<ExploreItem?>(null) }

    val detailPost = remember(uiState.activePostIdForDetail, uiState.exploreFeed) {
        uiState.activePostIdForDetail?.let { id -> uiState.exploreFeed.firstOrNull { it.id == id } }
    }

    fun launchExternalShare(post: ExploreItem) {
        val shareText = buildString {
            append("${post.authorName} on CollTalk:\n")
            append(post.caption.take(400))
            if (post.repoLink.isNotBlank()) append("\n${post.repoLink}")
            append("\nhttps://colltalk.app/post/${post.id}")
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "Share CollTalk update")) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            if (uiState.exploreMode != ExploreFeedMode.SHORT_VIDEO) {
                FloatingActionButton(
                    onClick = {
                        onClearPublishError()
                        creatorInitialType = SocialContentType.TEXT_UPDATE
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("explore_create_post_fab")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Create post or story")
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            // Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Explore",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onRefreshFeed,
                        modifier = Modifier.testTag("explore_refresh_button")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh feed")
                    }
                    IconButton(
                        onClick = {
                            onClearPublishError()
                            creatorInitialType = SocialContentType.TEXT_UPDATE
                        },
                        modifier = Modifier.testTag("explore_header_create_button")
                    ) {
                        Icon(Icons.Outlined.AddBox, contentDescription = "Create update")
                    }
                    IconButton(
                        onClick = onOpenSearch,
                        modifier = Modifier.testTag("explore_search_button")
                    ) {
                        Icon(Icons.Outlined.Search, contentDescription = "Universal Search")
                    }
                    IconButton(
                        onClick = onOpenNotifications,
                        modifier = Modifier.testTag("explore_notifications_button")
                    ) {
                        BadgedBox(
                            badge = {
                                if (uiState.unreadNotificationCount > 0) {
                                    Badge { Text(uiState.unreadNotificationCount.coerceAtMost(99).toString()) }
                                }
                            }
                        ) {
                            Icon(Icons.Outlined.Notifications, contentDescription = "Notifications")
                        }
                    }
                }
            }

            // Internal Modes: For You | Following | Discover | Video
            TabRow(
                selectedTabIndex = ExploreFeedMode.entries.indexOf(uiState.exploreMode).coerceAtLeast(0),
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.primary,
                divider = { ThinHairlineDivider() }
            ) {
                ExploreFeedMode.entries.forEach { mode ->
                    val selected = uiState.exploreMode == mode
                    Tab(
                        selected = selected,
                        onClick = { onSelectMode(mode) },
                        modifier = Modifier.testTag("explore_mode_${mode.wireValue}"),
                        text = {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                        }
                    )
                }
            }

            // Separate Vertical Short-Form Video Viewer
            if (uiState.exploreMode == ExploreFeedMode.SHORT_VIDEO) {
                ShortVideoFeedView(
                    uiState = uiState,
                    videos = uiState.exploreFeed,
                    storageRepository = storageRepository,
                    onCreateShortVideo = {
                        onClearPublishError()
                        creatorInitialType = SocialContentType.VIDEO
                    },
                    onReact = onReactToPost,
                    onOpenComments = { post -> onSelectPostForDetail(post.id) },
                    onToggleSave = onToggleSave,
                    onShareToChat = { post -> shareTargetPost = post },
                    onExternalShare = { post -> launchExternalShare(post) },
                    onFollowAuthor = onFollowAuthor,
                    onUnfollowAuthor = onUnfollowAuthor,
                    onReport = { post -> reportTargetPost = post },
                    onNotInterested = { post -> onHideOrNotInterested(post.id, "not_interested") }
                )
            } else {
                // Feed Controls: My Campus + Chronological/Recommended + Topics
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = uiState.exploreMyCampusOnly,
                            onClick = { onToggleMyCampus(!uiState.exploreMyCampusOnly) },
                            label = { Text("My Campus") },
                            leadingIcon = {
                                Icon(Icons.Outlined.School, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("explore_my_campus_filter")
                        )
                    }
                    if (uiState.exploreMode == ExploreFeedMode.FOR_YOU) {
                        item {
                            FilterChip(
                                selected = uiState.exploreChronological,
                                onClick = { onToggleChronological(!uiState.exploreChronological) },
                                label = { Text(if (uiState.exploreChronological) "Latest" else "Recommended") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (uiState.exploreChronological) Icons.Outlined.Schedule else Icons.Outlined.AutoAwesome,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier.testTag("explore_sort_toggle")
                            )
                        }
                    }
                    items(ExploreTopicChips) { topic ->
                        CollTalkFilterChip(
                            label = topic,
                            selected = uiState.exploreTopicFilter == topic,
                            onClick = { onSelectTopic(topic) }
                        )
                    }
                }

                // Active Feed Content
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 92.dp)
                ) {
                    // Real 24h Stories Strip (ZERO fake static stories)
                    item {
                        StoriesStripRow(
                            stories = uiState.activeStories,
                            storageRepository = storageRepository,
                            onCreateStory = {
                                onClearPublishError()
                                creatorInitialType = SocialContentType.STORY
                            },
                            onOpenStory = { story ->
                                activeStory = story
                                onMarkStorySeen(story.id)
                                if (story.authorId == uiState.currentUserId) {
                                    onSelectStoryForViewers(story.id)
                                }
                            }
                        )
                        ThinHairlineDivider()
                    }

                    // Discover Universal Search Bar shortcut
                    if (uiState.exploreMode == ExploreFeedMode.DISCOVER) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ext.chipUnselected,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onOpenSearch)
                                    .testTag("discover_universal_search_bar")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Outlined.Search, contentDescription = null, tint = ext.textSecondary)
                                    Text(
                                        text = "Search users, communities, institutions, posts, projects...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = ext.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Error State with Retry
                    if (!uiState.feedError.isNullOrBlank()) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Rounded.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                                    Text(
                                        text = uiState.feedError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = onRefreshFeed) { Text("Retry") }
                                }
                            }
                        }
                    }

                    // Loading Skeleton / Spinner
                    if (uiState.isFeedLoading && uiState.exploreFeed.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    } else if (uiState.exploreFeed.isEmpty()) {
                        // Fresh Explore Empty State — Exact SRS text & 3 required actions
                        item {
                            FreshExploreEmptyStateCard(
                                mode = uiState.exploreMode,
                                onFindPeople = onOpenFindPeople,
                                onJoinCommunities = onOpenCommunities,
                                onCreatePost = {
                                    onClearPublishError()
                                    creatorInitialType = SocialContentType.TEXT_UPDATE
                                }
                            )
                        }
                    } else if (uiState.exploreMode == ExploreFeedMode.DISCOVER) {
                        // Instagram-inspired 3-column Discover visual grid
                        val rows = uiState.exploreFeed.chunked(3)
                        items(rows) { rowItems ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp, vertical = 1.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                rowItems.forEach { post ->
                                    DiscoverGridTile(
                                        post = post,
                                        storageRepository = storageRepository,
                                        modifier = Modifier.weight(1f),
                                        onClick = { onSelectPostForDetail(post.id) }
                                    )
                                }
                                repeat(3 - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        // Rich For You / Following Feed Cards
                        items(uiState.exploreFeed, key = { it.id }) { post ->
                            SocialFeedPostCard(
                                post = post,
                                currentUserId = uiState.currentUserId,
                                isSaved = post.id in uiState.savedTargetIds,
                                isFollowingAuthor = post.authorId in uiState.followingUids,
                                storageRepository = storageRepository,
                                onOpenDetail = { onSelectPostForDetail(post.id) },
                                onReact = { reaction -> onReactToPost(post.id, reaction) },
                                onVotePoll = { idx -> onVotePoll(post.id, idx) },
                                onToggleSave = { onToggleSave(post) },
                                onShareToChat = { shareTargetPost = post },
                                onExternalShare = { launchExternalShare(post) },
                                onFollowAuthor = { onFollowAuthor(post.authorId, post.authorName) },
                                onUnfollowAuthor = { onUnfollowAuthor(post.authorId, post.authorName) },
                                onEditOwnPost = { editTargetPost = post },
                                onDeleteOwnPost = { onDeletePost(post.id) },
                                onHidePost = { onHideOrNotInterested(post.id, "hide") },
                                onNotInterested = { onHideOrNotInterested(post.id, "not_interested") },
                                onMuteTopic = { topic -> onMuteTopic(topic) },
                                onReportPost = { reportTargetPost = post },
                                onOpenProject = onOpenProject,
                                onOpenEvent = onOpenEvent
                            )
                            ThinHairlineDivider()
                        }
                    }

                    // Pagination Load More button
                    if (uiState.hasMoreFeed && uiState.exploreFeed.isNotEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                OutlinedButton(
                                    onClick = onLoadMoreFeed,
                                    enabled = !uiState.isFeedLoading,
                                    modifier = Modifier.testTag("explore_load_more_button")
                                ) {
                                    if (uiState.isFeedLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text("Load more updates")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Content Creator Studio Dialog (all 10 SRS content types + CameraX + Photo Picker + Drafts)
    creatorInitialType?.let { initialType ->
        ContentCreatorDialog(
            uiState = uiState,
            initialContentType = initialType,
            onDismiss = { creatorInitialType = null },
            onSaveDraft = onSaveDraft,
            onDeleteDraft = onDeleteDraft,
            onClearPublishError = onClearPublishError,
            onPublish = { type, cap, cat, vis, commId, skills, topics, repo, pollOpts, uris, draftId ->
                onPublishContent(type, cap, cat, vis, commId, skills, topics, repo, pollOpts, uris, draftId) {
                    creatorInitialType = null
                }
            }
        )
    }

    // Active 24h Story Viewer Dialog
    activeStory?.let { story ->
        StoryViewerDialog(
            story = story,
            currentUserId = uiState.currentUserId,
            viewers = uiState.activeStoryViewers,
            storageRepository = storageRepository,
            onDismiss = {
                activeStory = null
                onSelectStoryForViewers(null)
            },
            onDeleteStory = onDeleteStory,
            onReportStory = { st -> onReportPost("Story by ${st.authorName}: ${st.caption.take(40)}") }
        )
    }

    // Post Detail & Threaded Comments Bottom Sheet
    detailPost?.let { post ->
        PostDetailCommentsSheet(
            post = post,
            currentUserId = uiState.currentUserId,
            isSaved = post.id in uiState.savedTargetIds,
            storageRepository = storageRepository,
            onDismiss = { onSelectPostForDetail(null) },
            onReact = { reaction -> onReactToPost(post.id, reaction) },
            onVotePoll = { idx -> onVotePoll(post.id, idx) },
            onToggleSave = { onToggleSave(post) },
            onShareToChat = { shareTargetPost = post },
            onExternalShare = { launchExternalShare(post) },
            onAddComment = { text, parentId, replyTo ->
                onAddThreadedComment(post.id, text, parentId, replyTo)
            }
        )
    }

    // Share to CollTalk Conversation Picker Dialog
    shareTargetPost?.let { post ->
        AlertDialog(
            onDismissRequest = { shareTargetPost = null },
            title = { Text("Share to CollTalk Chat") },
            text = {
                if (uiState.conversations.isEmpty()) {
                    Text("No active conversations yet. Start a chat from Contacts & Discovery first.")
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(uiState.conversations.filter { !it.archived }, key = { it.id }) { conv ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onShareToConversation(post, conv.id)
                                        shareTargetPost = null
                                    }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(conv.name, fontWeight = FontWeight.SemiBold)
                                    Text(conv.membersSummary, style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { shareTargetPost = null }) { Text("Close") }
            }
        )
    }

    // Edit Own Post Dialog
    editTargetPost?.let { post ->
        var editCaption by remember(post.id) { mutableStateOf(post.caption) }
        var editCategory by remember(post.id) { mutableStateOf(post.category) }
        var editVisibility by remember(post.id) { mutableStateOf(post.visibility) }
        var editSkills by remember(post.id) { mutableStateOf(post.skills.joinToString(", ")) }
        var editTopics by remember(post.id) { mutableStateOf(post.topics.joinToString(", ")) }
        var editRepo by remember(post.id) { mutableStateOf(post.repoLink) }

        AlertDialog(
            onDismissRequest = { editTargetPost = null },
            title = { Text("Edit Post") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editCaption,
                        onValueChange = { editCaption = it.take(2000) },
                        label = { Text("Caption") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editTopics,
                        onValueChange = { editTopics = it.take(180) },
                        label = { Text("Topics (comma separated)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editSkills,
                        onValueChange = { editSkills = it.take(180) },
                        label = { Text("Skills (comma separated)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("public", "institution", "connections", "private")) { vis ->
                            FilterChip(
                                selected = editVisibility == vis,
                                onClick = { editVisibility = vis },
                                label = { Text(vis.replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onEditPost(post.id, editCaption, editCategory, editVisibility, editSkills, editTopics, editRepo)
                        editTargetPost = null
                    },
                    enabled = editCaption.isNotBlank()
                ) {
                    Text("Save Changes")
                }
            },
            dismissButton = {
                TextButton(onClick = { editTargetPost = null }) { Text("Cancel") }
            }
        )
    }

    // Report Post Dialog
    reportTargetPost?.let { post ->
        var reportReason by remember(post.id) { mutableStateOf("Inappropriate or misleading content") }
        AlertDialog(
            onDismissRequest = { reportTargetPost = null },
            title = { Text("Report Content") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Reports are logged confidentially for moderation review.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = reportReason,
                        onValueChange = { reportReason = it.take(300) },
                        label = { Text("Reason") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onReportPost("${post.authorName}: ${post.caption.take(40)} — $reportReason")
                    onHideOrNotInterested(post.id, "reported")
                    reportTargetPost = null
                }) {
                    Text("Submit Report")
                }
            },
            dismissButton = {
                TextButton(onClick = { reportTargetPost = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun StoriesStripRow(
    stories: List<StoryItem>,
    storageRepository: StorageRepository,
    onCreateStory: () -> Unit,
    onOpenStory: (StoryItem) -> Unit
) {
    val ext = LocalCollTalkColors.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(68.dp)
                    .clickable(onClick = onCreateStory)
                    .testTag("explore_add_story_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                        .background(ext.primarySoft)
                        .border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Create 24-hour story",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Your Story",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        items(stories, key = { it.id }) { story ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(68.dp)
                    .clickable { onOpenStory(story) }
                    .testTag("explore_story_${story.id}")
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                        .border(
                            width = 2.dp,
                            brush = if (story.seen) {
                                Brush.linearGradient(listOf(ext.divider, ext.divider))
                            } else {
                                Brush.linearGradient(listOf(BrandGradientStart, BrandGradientEnd))
                            },
                            shape = CircleShape
                        )
                        .padding(3.dp)
                        .clip(CircleShape)
                ) {
                    AuthorizedMediaImage(
                        mediaUrl = story.thumbnailUrl.ifBlank { story.mediaUrl },
                        storagePath = story.thumbnailStoragePath.ifBlank { story.mediaStoragePath },
                        contentDescription = "Story by ${story.authorName}",
                        storageRepository = storageRepository,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = story.authorName.substringBefore(" "),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FreshExploreEmptyStateCard(
    mode: ExploreFeedMode,
    onFindPeople: () -> Unit,
    onJoinCommunities: () -> Unit,
    onCreatePost: () -> Unit
) {
    val ext = LocalCollTalkColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.divider),
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .testTag("explore_empty_state")
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(ext.primarySoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Explore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Text(
                text = FRESH_EXPLORE_EMPTY_MESSAGE,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = when (mode) {
                    ExploreFeedMode.FOLLOWING -> "Follow classmates, researchers, or clubs to see their updates here."
                    else -> "No placeholder posts are shown. Follow people, join communities, or publish a real update."
                },
                style = MaterialTheme.typography.bodySmall,
                color = ext.textSecondary
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onCreatePost,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("explore_empty_create_post")
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Create a post")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onFindPeople,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("explore_empty_find_people")
                    ) {
                        Text("Find people", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onJoinCommunities,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("explore_empty_join_communities")
                    ) {
                        Text("Join communities", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverGridTile(
    post: ExploreItem,
    storageRepository: StorageRepository,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val hasRealMedia = post.mediaUrls.isNotEmpty() || post.mediaStoragePaths.isNotEmpty()
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick)
    ) {
        if (hasRealMedia) {
            AuthorizedMediaImage(
                mediaUrl = post.thumbnailUrl.ifBlank { post.mediaUrls.firstOrNull().orEmpty() },
                storagePath = post.thumbnailStoragePath.ifBlank { post.mediaStoragePaths.firstOrNull().orEmpty() },
                contentDescription = post.caption,
                storageRepository = storageRepository,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                    .padding(8.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = post.category,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
                Text(
                    text = post.caption,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = post.authorName.substringBefore(" "),
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalCollTalkColors.current.textSecondary,
                    maxLines = 1
                )
            }
        }

        if (post.mediaBadge.isNotBlank()) {
            Surface(
                color = Color.Black.copy(alpha = 0.65f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
            ) {
                Text(
                    text = post.mediaBadge,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun SocialFeedPostCard(
    post: ExploreItem,
    currentUserId: String,
    isSaved: Boolean,
    isFollowingAuthor: Boolean,
    storageRepository: StorageRepository,
    onOpenDetail: () -> Unit,
    onReact: (String?) -> Unit,
    onVotePoll: (Int) -> Unit,
    onToggleSave: () -> Unit,
    onShareToChat: () -> Unit,
    onExternalShare: () -> Unit,
    onFollowAuthor: () -> Unit,
    onUnfollowAuthor: () -> Unit,
    onEditOwnPost: () -> Unit,
    onDeleteOwnPost: () -> Unit,
    onHidePost: () -> Unit,
    onNotInterested: () -> Unit,
    onMuteTopic: (String) -> Unit,
    onReportPost: () -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenEvent: (String) -> Unit
) {
    val ext = LocalCollTalkColors.current
    val isOwnPost = post.authorId == currentUserId && currentUserId.isNotBlank()
    var menuExpanded by remember { mutableStateOf(false) }
    var showReactionBar by remember { mutableStateOf(false) }
    val activeReaction = PostReactionType.fromWire(post.userReactionType)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Honest interpretable recommendation reason (ONLY when derived from explicit signals)
        if (post.recommendationReason.isNotBlank()) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = post.recommendationReason,
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Author Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(ext.primarySoft),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = (post.authorName.firstOrNull() ?: 'C').uppercase(),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = post.authorName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (post.verification != VerificationTier.NONE) {
                            VerifiedCheckBadge(post.verification, 14.dp)
                        }
                    }
                    Text(
                        text = listOfNotNull(
                            post.institution.takeIf { it.isNotBlank() },
                            post.timeAgo,
                            post.visibility.replaceFirstChar { it.uppercase() }
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isOwnPost && post.authorId.isNotBlank()) {
                    TextButton(
                        onClick = { if (isFollowingAuthor) onUnfollowAuthor() else onFollowAuthor() },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (isFollowingAuthor) "Following" else "Follow",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "Post options")
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        if (isOwnPost) {
                            DropdownMenuItem(
                                text = { Text("Edit post") },
                                leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                onClick = { menuExpanded = false; onEditOwnPost() }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete post") },
                                leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                                onClick = { menuExpanded = false; onDeleteOwnPost() }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text("Hide post") },
                                leadingIcon = { Icon(Icons.Outlined.VisibilityOff, contentDescription = null) },
                                onClick = { menuExpanded = false; onHidePost() }
                            )
                            DropdownMenuItem(
                                text = { Text("Not interested") },
                                leadingIcon = { Icon(Icons.Outlined.ThumbDownOffAlt, contentDescription = null) },
                                onClick = { menuExpanded = false; onNotInterested() }
                            )
                            if (post.category.isNotBlank()) {
                                DropdownMenuItem(
                                    text = { Text("Mute \"${post.category}\"") },
                                    leadingIcon = { Icon(Icons.Outlined.Block, contentDescription = null) },
                                    onClick = { menuExpanded = false; onMuteTopic(post.category) }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Report post") },
                                leadingIcon = { Icon(Icons.Outlined.Flag, contentDescription = null) },
                                onClick = { menuExpanded = false; onReportPost() }
                            )
                        }
                    }
                }
            }
        }

        // Category + Content-type badge + Caption
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clickable(onClick = onOpenDetail),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(shape = RoundedCornerShape(8.dp), color = ext.primarySoft) {
                    Text(
                        text = post.category,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                if (post.mediaBadge.isNotBlank()) {
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(
                            text = post.mediaBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (post.caption.isNotBlank()) {
                Text(
                    text = post.caption,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            if (post.repoLink.isNotBlank()) {
                Text(
                    text = post.repoLink,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Real Uploaded Media (Single Photo, Multi-Photo Carousel, or Video Poster)
        val totalMedia = maxOf(post.mediaUrls.size, post.mediaStoragePaths.size)
        if (totalMedia > 0) {
            if (post.mediaType == "video" || post.contentType == "video") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenDetail)
                ) {
                    AuthorizedMediaImage(
                        mediaUrl = post.thumbnailUrl.ifBlank { post.mediaUrls.firstOrNull().orEmpty() },
                        storagePath = post.thumbnailStoragePath.ifBlank { post.mediaStoragePaths.firstOrNull().orEmpty() },
                        contentDescription = "Video thumbnail",
                        storageRepository = storageRepository,
                        modifier = Modifier.fillMaxSize()
                    )
                    Surface(
                        color = Color.Black.copy(alpha = 0.62f),
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(56.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Play video", tint = Color.White, modifier = Modifier.size(34.dp))
                        }
                    }
                }
            } else if (totalMedia == 1) {
                AuthorizedMediaImage(
                    mediaUrl = post.mediaUrls.firstOrNull().orEmpty(),
                    storagePath = post.mediaStoragePaths.firstOrNull().orEmpty(),
                    contentDescription = post.caption,
                    storageRepository = storageRepository,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenDetail)
                )
            } else {
                val pagerState = rememberPagerState(pageCount = { totalMedia })
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalPager(
                        state = pagerState,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        pageSpacing = 8.dp
                    ) { idx ->
                        AuthorizedMediaImage(
                            mediaUrl = post.mediaUrls.getOrNull(idx).orEmpty(),
                            storagePath = post.mediaStoragePaths.getOrNull(idx).orEmpty(),
                            contentDescription = "Photo ${idx + 1} of $totalMedia",
                            storageRepository = storageRepository,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(250.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onOpenDetail)
                        )
                    }
                    Text(
                        text = "${pagerState.currentPage + 1} / $totalMedia photos",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.textSecondary,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                }
            }
        }

        // Interactive Poll Block
        if (post.pollOptions.size >= 2) {
            PollBlock(
                options = post.pollOptions,
                voteCounts = post.pollVoteCounts,
                userVoteIndex = post.userPollVoteIndex,
                onVote = onVotePoll,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        // Skills / Topics Chips
        val tags = (post.topics + post.skills).distinct().take(5)
        if (tags.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(tags) { tag ->
                    Surface(shape = RoundedCornerShape(8.dp), color = ext.chipUnselected) {
                        Text(
                            text = "#$tag",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.textSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        // Optional Reaction Picker Strip
        if (showReactionBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PostReactionType.entries.forEach { r ->
                    FilterChip(
                        selected = activeReaction == r,
                        onClick = {
                            onReact(r.wireValue)
                            showReactionBar = false
                        },
                        label = { Text("${r.emoji} ${r.label}", fontSize = 11.sp) }
                    )
                }
            }
        }

        // Linked Project / Event quick link
        if (!post.linkedProjectId.isNullOrBlank() || !post.linkedEventId.isNullOrBlank()) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                post.linkedProjectId?.let { pid ->
                    OutlinedButton(onClick = { onOpenProject(pid) }, shape = RoundedCornerShape(10.dp)) {
                        Text("Open Project")
                    }
                }
                post.linkedEventId?.let { eid ->
                    OutlinedButton(onClick = { onOpenEvent(eid) }, shape = RoundedCornerShape(10.dp)) {
                        Text("Open Event")
                    }
                }
            }
        }

        // Action Bar: React | Comment | Save | Share to Chat | External Share
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { showReactionBar = !showReactionBar },
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Text(
                        text = if (activeReaction != null) "${activeReaction.emoji} ${post.likesCount}" else "👍 ${post.likesCount}",
                        color = if (activeReaction != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                TextButton(
                    onClick = onOpenDetail,
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = "Comments", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("${post.commentCount}")
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onShareToChat) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Share to CollTalk chat", modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onExternalShare) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share externally", modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onToggleSave) {
                    Icon(
                        imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = if (isSaved) "Remove bookmark" else "Save post",
                        tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun PollBlock(
    options: List<String>,
    voteCounts: Map<Int, Int>,
    userVoteIndex: Int?,
    onVote: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalCollTalkColors.current
    val totalVotes = voteCounts.values.sum()
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        options.forEachIndexed { idx, label ->
            val count = voteCounts[idx] ?: 0
            val pct = if (totalVotes > 0) (count * 100) / totalVotes else 0
            val selected = userVoteIndex == idx
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (selected) ext.primarySoft else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else ext.divider
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onVote(idx) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.weight(1f)
                    )
                    if (totalVotes > 0) {
                        Text(
                            text = "$pct% ($count)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
        Text(
            text = if (totalVotes > 0) "$totalVotes vote${if (totalVotes == 1) "" else "s"} · Tap an option to vote" else "Tap an option to vote",
            style = MaterialTheme.typography.labelSmall,
            color = ext.textSecondary
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PostDetailCommentsSheet(
    post: ExploreItem,
    currentUserId: String,
    isSaved: Boolean,
    storageRepository: StorageRepository,
    onDismiss: () -> Unit,
    onReact: (String?) -> Unit,
    onVotePoll: (Int) -> Unit,
    onToggleSave: () -> Unit,
    onShareToChat: () -> Unit,
    onExternalShare: () -> Unit,
    onAddComment: (text: String, parentCommentId: String, replyToAuthorName: String) -> Unit
) {
    val ext = LocalCollTalkColors.current
    var commentDraft by remember { mutableStateOf("") }
    var replyingTo by remember { mutableStateOf<UiPostComment?>(null) }

    // Organize comments into top-level + threaded replies
    val topLevel = remember(post.detailedComments) {
        post.detailedComments.filter { it.parentCommentId.isBlank() }
    }
    val repliesByParent = remember(post.detailedComments) {
        post.detailedComments.filter { it.parentCommentId.isNotBlank() }.groupBy { it.parentCommentId }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .navigationBarsPadding()
                .imePadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(post.authorName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("${post.category} · ${post.timeAgo}", style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
                }
                Row {
                    IconButton(onClick = onShareToChat) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Share to chat")
                    }
                    IconButton(onClick = onExternalShare) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share externally")
                    }
                    IconButton(onClick = onToggleSave) {
                        Icon(
                            if (isSaved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = "Save"
                        )
                    }
                }
            }
            ThinHairlineDivider()

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (post.mediaType == "video" || post.contentType == "video") {
                    item {
                        com.example.media.ShortVideoPlayerView(
                            mediaUrl = post.mediaUrls.firstOrNull().orEmpty(),
                            storagePath = post.mediaStoragePaths.firstOrNull().orEmpty(),
                            thumbnailUrl = post.thumbnailUrl,
                            thumbnailStoragePath = post.thumbnailStoragePath,
                            storageRepository = storageRepository,
                            isActive = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                    }
                } else if (post.mediaUrls.isNotEmpty() || post.mediaStoragePaths.isNotEmpty()) {
                    item {
                        AuthorizedMediaImage(
                            mediaUrl = post.mediaUrls.firstOrNull().orEmpty(),
                            storagePath = post.mediaStoragePaths.firstOrNull().orEmpty(),
                            contentDescription = post.caption,
                            storageRepository = storageRepository,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                    }
                }

                item {
                    Text(post.caption, style = MaterialTheme.typography.bodyMedium)
                }

                if (post.pollOptions.size >= 2) {
                    item {
                        PollBlock(
                            options = post.pollOptions,
                            voteCounts = post.pollVoteCounts,
                            userVoteIndex = post.userPollVoteIndex,
                            onVote = onVotePoll
                        )
                    }
                }

                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(PostReactionType.entries) { r ->
                            FilterChip(
                                selected = post.userReactionType == r.wireValue,
                                onClick = { onReact(r.wireValue) },
                                label = { Text("${r.emoji} ${r.label}", fontSize = 11.sp) }
                            )
                        }
                    }
                }

                item {
                    ThinHairlineDivider()
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Comments (${post.detailedComments.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (topLevel.isEmpty()) {
                    item {
                        Text(
                            text = "No comments yet. Start the discussion below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary
                        )
                    }
                } else {
                    items(topLevel, key = { it.id }) { comment ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            CommentRow(
                                comment = comment,
                                isReply = false,
                                onReply = { replyingTo = comment }
                            )
                            val replies = repliesByParent[comment.id].orEmpty()
                            replies.forEach { reply ->
                                CommentRow(
                                    comment = reply,
                                    isReply = true,
                                    onReply = { replyingTo = comment }
                                )
                            }
                        }
                    }
                }
            }

            ThinHairlineDivider()
            if (replyingTo != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ext.primarySoft)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Replying to ${replyingTo!!.authorName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    IconButton(onClick = { replyingTo = null }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel reply", modifier = Modifier.size(16.dp))
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = commentDraft,
                    onValueChange = { commentDraft = it.take(1000) },
                    placeholder = {
                        Text(
                            if (replyingTo != null) "Reply to ${replyingTo!!.authorName}..."
                            else "Write a comment..."
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("post_comment_input")
                )
                FilledIconButton(
                    onClick = {
                        val txt = commentDraft.trim()
                        if (txt.isNotEmpty()) {
                            onAddComment(
                                txt,
                                replyingTo?.id.orEmpty(),
                                replyingTo?.authorName.orEmpty()
                            )
                            commentDraft = ""
                            replyingTo = null
                        }
                    },
                    enabled = commentDraft.isNotBlank(),
                    modifier = Modifier.testTag("post_comment_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Post comment")
                }
            }
        }
    }
}

@Composable
private fun CommentRow(
    comment: UiPostComment,
    isReply: Boolean,
    onReply: () -> Unit
) {
    val ext = LocalCollTalkColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (isReply) 28.dp else 0.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isReply) 0.3f else 0.45f))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (comment.replyToAuthorName.isNotBlank()) {
                    "${comment.authorName} → ${comment.replyToAuthorName}"
                } else comment.authorName,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(comment.timeAgo, style = MaterialTheme.typography.labelSmall, color = ext.textSecondary)
        }
        Text(comment.text, style = MaterialTheme.typography.bodySmall)
        if (!isReply) {
            Text(
                text = "Reply",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onReply)
            )
        }
    }
}
