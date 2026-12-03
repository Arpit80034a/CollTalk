package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DataOrigin
import com.example.data.model.VerificationTier
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.LocalCollTalkColors

/**
 * Original CollTalk Logo Mark: Graduation mortarboard inside a clean rounded speech bubble.
 */
@Composable
fun CollTalkLogoMark(
    size: Dp = 44.dp,
    containerColor: Color = BrandPrimary,
    symbolColor: Color = Color.White,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.26f))
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(size * 0.18f)) {
            val w = this.size.width
            val h = this.size.height
            val strokeW = w * 0.095f

            // Speech bubble outline with bottom-left tail
            val bubblePath = Path().apply {
                val left = w * 0.08f
                val top = h * 0.12f
                val right = w * 0.92f
                val bottom = h * 0.76f
                val r = w * 0.16f

                moveTo(left + r, top)
                lineTo(right - r, top)
                quadraticTo(right, top, right, top + r)
                lineTo(right, bottom - r)
                quadraticTo(right, bottom, right - r, bottom)
                lineTo(left + w * 0.34f, bottom)
                lineTo(left + w * 0.16f, h * 0.92f)
                lineTo(left + w * 0.18f, bottom)
                lineTo(left + r, bottom)
                quadraticTo(left, bottom, left, bottom - r)
                lineTo(left, top + r)
                quadraticTo(left, top, left + r, top)
                close()
            }
            drawPath(
                path = bubblePath,
                color = symbolColor,
                style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Graduation cap diamond
            val capTop = Path().apply {
                moveTo(w * 0.50f, h * 0.27f)
                lineTo(w * 0.76f, h * 0.40f)
                lineTo(w * 0.50f, h * 0.52f)
                lineTo(w * 0.24f, h * 0.40f)
                close()
            }
            drawPath(path = capTop, color = symbolColor)

            // Cap skull base
            val capBase = Path().apply {
                moveTo(w * 0.35f, h * 0.48f)
                lineTo(w * 0.35f, h * 0.59f)
                quadraticTo(w * 0.50f, h * 0.67f, w * 0.65f, h * 0.59f)
                lineTo(w * 0.65f, h * 0.48f)
                lineTo(w * 0.50f, h * 0.56f)
                close()
            }
            drawPath(path = capBase, color = symbolColor)

            // Tassel
            drawLine(
                color = symbolColor,
                start = Offset(w * 0.72f, h * 0.42f),
                end = Offset(w * 0.72f, h * 0.60f),
                strokeWidth = w * 0.045f,
                cap = StrokeCap.Round
            )
        }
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
        "group", "code" -> Color(0xFF0F766E)
        "person" -> Color(0xFF9D174D)
        "robot" -> Color(0xFFC2410C)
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
                tint = if (ext.isDark) iconColor.copy(alpha = 0.95f) else iconColor,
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
    val fg = if (selected) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)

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
