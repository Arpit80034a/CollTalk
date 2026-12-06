package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.ExploreItem
import com.example.data.model.PostReactionType
import com.example.data.model.StoryItem
import com.example.data.model.StoryViewerDoc
import com.example.data.model.VideoUploadPolicy
import com.example.data.repository.StorageRepository
import com.example.media.AuthorizedMediaImage
import com.example.media.ShortVideoPlayerView
import com.example.ui.components.CollTalkEmptyState
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState

/**
 * Full-screen 24-hour Story Viewer supporting real authenticated Storage/URL photos & short videos,
 * expiry indicator, live author viewers list, delete own story, and report.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryViewerDialog(
    story: StoryItem,
    currentUserId: String,
    viewers: List<StoryViewerDoc>,
    storageRepository: StorageRepository,
    onDismiss: () -> Unit,
    onDeleteStory: (String) -> Unit,
    onReportStory: (StoryItem) -> Unit
) {
    val isOwnStory = story.authorId == currentUserId && currentUserId.isNotBlank()
    var showViewersSheet by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            if (story.mediaType == "video") {
                ShortVideoPlayerView(
                    mediaUrl = story.mediaUrl,
                    storagePath = story.mediaStoragePath,
                    thumbnailUrl = story.thumbnailUrl,
                    thumbnailStoragePath = story.thumbnailStoragePath,
                    storageRepository = storageRepository,
                    isActive = true,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                AuthorizedMediaImage(
                    mediaUrl = story.mediaUrl,
                    storagePath = story.mediaStoragePath,
                    contentDescription = "Story by ${story.authorName}",
                    storageRepository = storageRepository,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Top gradient header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = story.authorName,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${story.clubOrDept} · ${story.timeAgo} · ${story.visibility.replaceFirstChar { it.uppercase() }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isOwnStory) {
                        IconButton(
                            onClick = { onDeleteStory(story.id); onDismiss() },
                            modifier = Modifier.testTag("story_delete_button")
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Delete story", tint = Color.White)
                        }
                    } else {
                        IconButton(
                            onClick = { onReportStory(story); onDismiss() },
                            modifier = Modifier.testTag("story_report_button")
                        ) {
                            Icon(Icons.Outlined.Flag, contentDescription = "Report story", tint = Color.White)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close story", tint = Color.White)
                    }
                }
            }

            // Bottom caption + viewers trigger
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (story.caption.isNotBlank()) {
                    Text(
                        text = story.caption,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White
                    )
                }
                if (isOwnStory) {
                    Surface(
                        color = Color.White.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .clickable { showViewersSheet = true }
                            .testTag("story_viewers_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.Visibility, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Viewed by ${viewers.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }

    if (showViewersSheet) {
        ModalBottomSheet(onDismissRequest = { showViewersSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Story Viewers (${viewers.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (viewers.isEmpty()) {
                    Text(
                        text = "No viewers yet. Viewers appear here as authorized peers open your story.",
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalCollTalkColors.current.textSecondary
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(viewers, key = { it.id.ifBlank { it.viewerUid } }) { v ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = (v.viewerName.firstOrNull() ?: 'M').uppercase(),
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(v.viewerName.ifBlank { "CollTalk Member" }, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

/**
 * Separate vertical media-first Short-Form Video viewer within Explore.
 * Enforces staging bandwidth/duration notice, real VideoView playback, pause, mute,
 * reactions, comments, save, share to chat, external share, report, and not-interested controls.
 */
@Composable
fun ShortVideoFeedView(
    uiState: CollTalkUiState,
    videos: List<ExploreItem>,
    storageRepository: StorageRepository,
    onCreateShortVideo: () -> Unit,
    onReact: (String, String?) -> Unit,
    onOpenComments: (ExploreItem) -> Unit,
    onToggleSave: (ExploreItem) -> Unit,
    onShareToChat: (ExploreItem) -> Unit,
    onExternalShare: (ExploreItem) -> Unit,
    onFollowAuthor: (String, String) -> Unit,
    onUnfollowAuthor: (String, String) -> Unit,
    onReport: (ExploreItem) -> Unit,
    onNotInterested: (ExploreItem) -> Unit
) {
    if (videos.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CollTalkEmptyState(
                    icon = Icons.Outlined.SmartDisplay,
                    title = "No short videos yet",
                    subtitle = VideoUploadPolicy.BANDWIDTH_NOTICE_TEXT,
                    actionLabel = "Upload Short Video",
                    onAction = onCreateShortVideo,
                    testTag = "short_video_empty_state"
                )
            }
        }
        return
    }

    val pagerState = rememberPagerState(pageCount = { videos.size })

    Box(modifier = Modifier.fillMaxSize()) {
        VerticalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val video = videos[page]
            val isActivePage = pagerState.currentPage == page
            val isFollowing = video.authorId in uiState.followingUids
            val isSaved = video.id in uiState.savedTargetIds
            val activeReaction = PostReactionType.fromWire(video.userReactionType)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                ShortVideoPlayerView(
                    mediaUrl = video.mediaUrls.firstOrNull().orEmpty(),
                    storagePath = video.mediaStoragePaths.firstOrNull().orEmpty(),
                    thumbnailUrl = video.thumbnailUrl,
                    thumbnailStoragePath = video.thumbnailStoragePath,
                    storageRepository = storageRepository,
                    isActive = isActivePage,
                    modifier = Modifier.fillMaxSize()
                )

                // Top-left staging bandwidth notice badge
                Surface(
                    color = Color.Black.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                ) {
                    Text(
                        text = "Short Video · Max 60s / 25 MB",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }

                // Right vertical action rail
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    VideoRailButton(
                        icon = if (activeReaction != null) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                        label = "${video.likesCount}",
                        tint = if (activeReaction != null) MaterialTheme.colorScheme.primary else Color.White,
                        onClick = { onReact(video.id, if (activeReaction != null) null else "like") }
                    )
                    VideoRailButton(
                        icon = Icons.Outlined.ChatBubbleOutline,
                        label = "${video.commentCount}",
                        onClick = { onOpenComments(video) }
                    )
                    VideoRailButton(
                        icon = if (isSaved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                        label = if (isSaved) "Saved" else "Save",
                        onClick = { onToggleSave(video) }
                    )
                    VideoRailButton(
                        icon = Icons.Outlined.Send,
                        label = "Chat",
                        onClick = { onShareToChat(video) }
                    )
                    VideoRailButton(
                        icon = Icons.Outlined.Share,
                        label = "Share",
                        onClick = { onExternalShare(video) }
                    )
                    VideoRailButton(
                        icon = Icons.Outlined.Flag,
                        label = "Report",
                        onClick = { onReport(video) }
                    )
                    VideoRailButton(
                        icon = Icons.Outlined.VisibilityOff,
                        label = "Hide",
                        onClick = { onNotInterested(video) }
                    )
                }

                // Bottom-left author & caption overlay
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(0.78f)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                            )
                        )
                        .padding(start = 14.dp, end = 14.dp, bottom = 24.dp, top = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = video.authorName,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        if (video.authorId.isNotBlank() && video.authorId != uiState.currentUserId) {
                            OutlinedButton(
                                onClick = {
                                    if (isFollowing) onUnfollowAuthor(video.authorId, video.authorName)
                                    else onFollowAuthor(video.authorId, video.authorName)
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Text(
                                    text = if (isFollowing) "Following" else "Follow",
                                    color = Color.White,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                    if (video.caption.isNotBlank()) {
                        Text(
                            text = video.caption,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.92f),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (video.recommendationReason.isNotBlank()) {
                        Text(
                            text = video.recommendationReason,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoRailButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Surface(
            color = Color.Black.copy(alpha = 0.45f),
            shape = CircleShape,
            modifier = Modifier.size(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = Color.White, fontSize = 10.sp)
    }
}
