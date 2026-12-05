package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.DataOrigin
import com.example.data.model.VerificationTier
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.LocalCollTalkColors

/**
 * Adaptive CollTalk CT Monogram Logo Mark.
 * Automatically switches between Light, Dark, and Monochrome variants while preserving identical CT geometry.
 */
@Composable
fun CollTalkLogoMark(
    size: Dp = 44.dp,
    modifier: Modifier = Modifier,
    forceDark: Boolean? = null,
    monochromeTint: Color? = null,
    showContainer: Boolean = false
) {
    val ext = LocalCollTalkColors.current
    val useDark = forceDark ?: ext.isDark

    val drawableRes = when {
        monochromeTint != null -> R.drawable.ic_notification_colltalk
        useDark -> R.drawable.ic_colltalk_logo_dark
        else -> R.drawable.ic_colltalk_logo_light
    }

    if (showContainer) {
        val bg = if (useDark) Color(0xFF151C34) else Color.White
        val border = if (useDark) Color(0xFF2B3554) else Color(0xFFE5E7EB)
        Surface(
            modifier = modifier.size(size),
            shape = RoundedCornerShape(size * 0.26f),
            color = bg,
            border = BorderStroke(0.9.dp, border),
            tonalElevation = if (useDark) 2.dp else 0.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(size * 0.14f),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = drawableRes),
                    contentDescription = "CollTalk CT logo",
                    colorFilter = monochromeTint?.let { ColorFilter.tint(it) },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    } else {
        Image(
            painter = painterResource(id = drawableRes),
            contentDescription = "CollTalk CT logo",
            colorFilter = monochromeTint?.let { ColorFilter.tint(it) },
            modifier = modifier.size(size)
        )
    }
}

/**
 * Two-tone typographic CollTalk wordmark:
 * Light mode: "Coll" deep charcoal + "Talk" primary indigo.
 * Dark mode: "Coll" soft white + "Talk" light lavender.
 */
@Composable
fun CollTalkWordmark(
    fontSize: TextUnit = 24.sp,
    modifier: Modifier = Modifier
) {
    val ext = LocalCollTalkColors.current
    val wordmark = buildAnnotatedString {
        withStyle(SpanStyle(color = ext.wordmarkColl, fontWeight = FontWeight.Bold)) {
            append("Coll")
        }
        withStyle(SpanStyle(color = ext.wordmarkTalk, fontWeight = FontWeight.Bold)) {
            append("Talk")
        }
    }
    Text(
        text = wordmark,
        fontFamily = DisplayFontFamily,
        fontSize = fontSize,
        letterSpacing = (-0.45).sp,
        maxLines = 1,
        modifier = modifier
    )
}

@Composable
fun CollTalkBrandLockup(
    logoSize: Dp = 30.dp,
    fontSize: TextUnit = 23.sp,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CollTalkLogoMark(size = logoSize)
        CollTalkWordmark(fontSize = fontSize)
    }
}

@Composable
fun VerifiedCheckBadge(
    tier: VerificationTier,
    size: Dp = 15.dp,
    modifier: Modifier = Modifier
) {
    if (tier == VerificationTier.NONE) return
    val ext = LocalCollTalkColors.current
    val tint = when (tier) {
        VerificationTier.INSTITUTION, VerificationTier.OFFICIAL_CELL -> ext.officialAccent
        VerificationTier.FACULTY, VerificationTier.ALUMNI -> ext.tealAccent
        else -> MaterialTheme.colorScheme.primary
    }
    Icon(
        imageVector = Icons.Outlined.CheckCircle,
        contentDescription = tier.label,
        tint = tint,
        modifier = modifier.size(size)
    )
}

@Composable
fun DataOriginBadge(
    origin: DataOrigin,
    modifier: Modifier = Modifier
) {
    val ext = LocalCollTalkColors.current
    val isCloud = origin == DataOrigin.CONNECTED_CLOUD
    val bg = if (isCloud) ext.tealSoft else ext.chipUnselected
    val fg = if (isCloud) {
        if (ext.isDark) Color(0xFF5EEAD4) else Color(0xFF0F766E)
    } else {
        ext.textSecondary
    }
    val label = if (isCloud) "Cloud Synced" else "Demo Data"

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(fg)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = fg
            )
        }
    }
}

@Composable
fun ChatAvatarBadge(
    avatarTag: String,
    tintBgHex: Long,
    size: Dp = 48.dp,
    showOnlineDot: Boolean = false
) {
    val ext = LocalCollTalkColors.current
    val rawColor = Color(tintBgHex)
    val bgColor = if (ext.isDark) {
        rawColor.copy(alpha = 0.20f)
    } else {
        rawColor
    }
    val iconColor = when (avatarTag) {
        "briefcase", "layers", "hub", "school" -> MaterialTheme.colorScheme.primary
        "group", "code" -> if (ext.isDark) Color(0xFF5EEAD4) else Color(0xFF0F766E)
        "person" -> if (ext.isDark) Color(0xFFF472B6) else Color(0xFF9D174D)
        "robot" -> if (ext.isDark) Color(0xFFFB923C) else Color(0xFFC2410C)
        "vision" -> ext.tealAccent
        else -> MaterialTheme.colorScheme.primary
    }
    val icon: ImageVector = when (avatarTag) {
        "briefcase" -> Icons.Outlined.WorkOutline
        "group" -> Icons.Outlined.Groups
        "person" -> Icons.Outlined.PersonOutline
        "school" -> Icons.Outlined.School
        "layers" -> Icons.Outlined.Layers
        "robot" -> Icons.Outlined.SmartToy
        "vision" -> Icons.Outlined.CenterFocusWeak
        "hub" -> Icons.Outlined.Hub
        "bookmark" -> Icons.Outlined.BookmarkBorder
        "code" -> Icons.Outlined.Code
        else -> Icons.Outlined.Forum
    }

    Box(modifier = Modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(bgColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(size * 0.46f)
            )
        }
        if (showOnlineDot) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.background)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(ext.success)
            )
        }
    }
}

@Composable
fun CollTalkSearchBarPill(
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "search_bar_pill"
) {
    val ext = LocalCollTalkColors.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        color = ext.chipUnselected
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = "Search",
                tint = ext.textSecondary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyMedium,
                color = ext.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CollTalkFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalCollTalkColors.current
    val bg = if (selected) MaterialTheme.colorScheme.primary else ext.chipUnselected
    val fg = if (selected) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)

    Surface(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = bg
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 13.sp
                ),
                color = fg,
                maxLines = 1
            )
        }
    }
}

@Composable
fun ThinHairlineDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 0.6.dp,
        color = LocalCollTalkColors.current.divider
    )
}

@Composable
fun BackendStatusPill(
    label: String,
    connected: Boolean,
    modifier: Modifier = Modifier
) {
    val ext = LocalCollTalkColors.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (connected) ext.tealSoft else ext.chipUnselected,
        border = BorderStroke(
            0.7.dp,
            if (connected) ext.tealAccent.copy(alpha = 0.4f) else ext.divider
        ),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = if (connected) Icons.Rounded.CloudDone else Icons.Outlined.Science,
                contentDescription = null,
                tint = if (connected) ext.tealAccent else ext.textSecondary,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (connected) {
                    if (ext.isDark) Color(0xFF5EEAD4) else Color(0xFF0F766E)
                } else {
                    ext.textSecondary
                }
            )
        }
    }
}

@Composable
fun CollTalkEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    val ext = LocalCollTalkColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(horizontal = 28.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(ext.primarySoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = ext.textSecondary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 44.dp)
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun CollTalkErrorRetryBanner(
    message: String,
    retryable: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalCollTalkColors.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("error_retry_banner"),
        shape = RoundedCornerShape(14.dp),
        color = ext.error.copy(alpha = if (ext.isDark) 0.18f else 0.10f),
        border = BorderStroke(0.9.dp, ext.error.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.CloudOff,
                contentDescription = "Connection error",
                tint = ext.error,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (retryable) {
                TextButton(
                    onClick = onRetry,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("error_retry_button")
                ) {
                    Text("Retry", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss error",
                    tint = ext.textSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

