package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.CollTalkBrandLockup
import com.example.ui.components.ThinHairlineDivider
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSettingsScreen(
    selectedMode: ThemeMode,
    onSelectMode: (ThemeMode) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val ext = LocalCollTalkColors.current

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Appearance",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("appearance_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Navigate back"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .widthIn(max = 640.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "App Theme",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Customize your CollTalk experience.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ext.textSecondary
                )
            }

            // Three selectable visual preview cards matching CollTalk appearance design
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ThemePreviewCard(
                    mode = ThemeMode.SYSTEM,
                    selected = selectedMode == ThemeMode.SYSTEM,
                    icon = Icons.Outlined.PhoneAndroid,
                    onClick = { onSelectMode(ThemeMode.SYSTEM) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("appearance_card_system")
                )
                ThemePreviewCard(
                    mode = ThemeMode.LIGHT,
                    selected = selectedMode == ThemeMode.LIGHT,
                    icon = Icons.Outlined.LightMode,
                    onClick = { onSelectMode(ThemeMode.LIGHT) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("appearance_card_light")
                )
                ThemePreviewCard(
                    mode = ThemeMode.DARK,
                    selected = selectedMode == ThemeMode.DARK,
                    icon = Icons.Outlined.DarkMode,
                    onClick = { onSelectMode(ThemeMode.DARK) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("appearance_card_dark")
                )
            }

            // Selected mode description
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = selectedMode.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textSecondary
                )
            }

            ThinHairlineDivider()

            // Live theme preview card rendered using the real nested CollTalkTheme
            Text(
                text = "Live theme preview",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground
            )

            CollTalkTheme(themeMode = selectedMode, updateSystemBars = false) {
                LiveChatsThemePreviewCard()
            }

            Text(
                text = "Theme preference is saved locally on your device and synced to your profile, persisting across restarts and updates.",
                style = MaterialTheme.typography.labelSmall,
                color = ext.textSecondary,
                modifier = Modifier.padding(bottom = 24.dp)
            )
        }
    }
}

@Composable
private fun ThemePreviewCard(
    mode: ThemeMode,
    selected: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalCollTalkColors.current
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else ext.divider
    val borderWidth = if (selected) 1.8.dp else 0.9.dp
    val containerBg = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = if (ext.isDark) 0.14f else 0.06f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = containerBg,
        border = BorderStroke(borderWidth, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiniPhoneThemeIllustration(
                mode = mode,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.64f)
                    .clip(RoundedCornerShape(12.dp))
            )

            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else ext.textSecondary,
                modifier = Modifier.size(16.dp)
            )

            Text(
                text = mode.shortLabel,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 11.5.sp
                ),
                color = if (selected) MaterialTheme.colorScheme.onBackground else ext.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            // Radio / check indicator
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "${mode.label} selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(ext.divider.copy(alpha = 0.7f))
                )
            }
        }
    }
}

@Composable
private fun MiniPhoneThemeIllustration(
    mode: ThemeMode,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        fun drawMiniUi(isDarkSide: Boolean) {
            val bg = if (isDarkSide) Color(0xFF0E1525) else Color(0xFFFFFFFF)
            val linePrimary = if (isDarkSide) Color(0xFF6B7280) else Color(0xFF9CA3AF)
            val lineSecondary = if (isDarkSide) Color(0xFF374151) else Color(0xFFD1D5DB)
            val navBarBg = if (isDarkSide) Color(0xFF1A233A) else Color(0xFFEEF2FF)
            val accent = if (isDarkSide) Color(0xFF818CF8) else Color(0xFF4F46E5)

            drawRect(color = bg)

            // Header bars
            drawRoundRect(
                color = accent,
                topLeft = Offset(w * 0.12f, h * 0.09f),
                size = Size(w * 0.36f, h * 0.032f),
                cornerRadius = CornerRadius(6f, 6f)
            )
            drawRoundRect(
                color = accent.copy(alpha = 0.7f),
                topLeft = Offset(w * 0.12f, h * 0.14f),
                size = Size(w * 0.24f, h * 0.024f),
                cornerRadius = CornerRadius(6f, 6f)
            )

            // 4 compact chat list rows
            val avatarColors = listOf(
                Color(0xFF6366F1),
                Color(0xFF14B8A6),
                Color(0xFF8B5CF6),
                Color(0xFF60A5FA)
            )
            avatarColors.forEachIndexed { idx, avatarColor ->
                val rowY = h * (0.24f + idx * 0.155f)
                drawCircle(
                    color = avatarColor,
                    radius = w * 0.072f,
                    center = Offset(w * 0.19f, rowY + h * 0.02f)
                )
                drawRoundRect(
                    color = linePrimary,
                    topLeft = Offset(w * 0.31f, rowY - h * 0.01f),
                    size = Size(w * 0.44f, h * 0.025f),
                    cornerRadius = CornerRadius(4f, 4f)
                )
                drawRoundRect(
                    color = lineSecondary,
                    topLeft = Offset(w * 0.31f, rowY + h * 0.028f),
                    size = Size(w * 0.56f, h * 0.020f),
                    cornerRadius = CornerRadius(4f, 4f)
                )
            }

            // Bottom navigation pill
            drawRoundRect(
                color = navBarBg,
                topLeft = Offset(w * 0.08f, h * 0.85f),
                size = Size(w * 0.84f, h * 0.09f),
                cornerRadius = CornerRadius(14f, 14f)
            )
            for (i in 0..4) {
                val cx = w * (0.17f + i * 0.165f)
                drawCircle(
                    color = accent.copy(alpha = if (i == 0) 1f else 0.72f),
                    radius = w * 0.036f,
                    center = Offset(cx, h * 0.895f)
                )
            }
        }

        when (mode) {
            ThemeMode.LIGHT -> drawMiniUi(isDarkSide = false)
            ThemeMode.DARK -> drawMiniUi(isDarkSide = true)
            ThemeMode.SYSTEM -> {
                // Top-left light, bottom-right dark diagonal split
                drawMiniUi(isDarkSide = false)
                val darkTriangle = Path().apply {
                    moveTo(w, 0f)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                clipPath(darkTriangle) {
                    drawMiniUi(isDarkSide = true)
                }
            }
        }
    }
}

@Composable
private fun LiveChatsThemePreviewCard() {
    val ext = LocalCollTalkColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("appearance_live_preview"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, ext.divider),
        tonalElevation = if (ext.isDark) 2.dp else 0.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Mini Top Bar with adaptive CT logo + two-tone wordmark
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                CollTalkBrandLockup(logoSize = 26.dp, fontSize = 18.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(18.dp)
                    )
                    Icon(
                        imageVector = Icons.Outlined.Notifications,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Neutral generic rows for live light/dark appearance preview
            val rows = listOf(
                Triple(Icons.Outlined.Groups, "Campus Study Group", "Theme contrast and typography preview." to "Now"),
                Triple(Icons.Outlined.Layers, "Project Workspace", "Surface and accent hierarchy preview." to "12:30"),
                Triple(Icons.Outlined.School, "Official Announcements", "Divider and icon legibility preview." to "11:45")
            )
            rows.forEachIndexed { idx, (icon, title, subtitleAndTime) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(ext.primarySoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitleAndTime.first,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = ext.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = subtitleAndTime.second,
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.textSecondary
                    )
                }
                if (idx < rows.lastIndex) {
                    ThinHairlineDivider(modifier = Modifier.padding(start = 62.dp, end = 14.dp))
                }
            }

            ThinHairlineDivider()

            // Mini 5-item bottom bar preview
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                val navItems = listOf(
                    Triple(Icons.Rounded.Forum, "Chats", true),
                    Triple(Icons.Outlined.Explore, "Explore", false),
                    Triple(Icons.Outlined.School, "Campus", false),
                    Triple(Icons.Outlined.WorkOutline, "Career", false),
                    Triple(Icons.Outlined.PersonOutline, "Profile", false)
                )
                navItems.forEach { (icon, label, active) ->
                    val tint = if (active) MaterialTheme.colorScheme.primary else ext.textSecondary
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = tint
                        )
                    }
                }
            }
        }
    }
}
