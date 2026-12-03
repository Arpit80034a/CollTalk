package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.R
import com.example.data.model.MediaVisualType
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renders either our photorealistic generated campus/project photographs
 * or high-craft procedural scientific/campus artworks so every Explore tile,
 * Project card, and Event banner feels authentic and publication-grade.
 */
@Composable
fun AcademicMediaVisual(
    visual: MediaVisualType,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    when (visual) {
        MediaVisualType.PHOTO_ROBOTICS -> Image(
            painter = painterResource(id = R.drawable.img_campus_robotics_1796332573235),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
        MediaVisualType.PHOTO_HACKATHON -> Image(
            painter = painterResource(id = R.drawable.img_campus_hackathon_1796332572684),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
        MediaVisualType.PHOTO_TERRAVUE -> Image(
            painter = painterResource(id = R.drawable.img_project_terravue_1796332572485),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
        MediaVisualType.PHOTO_LIBRARY -> Image(
            painter = painterResource(id = R.drawable.img_campus_library_1796332575333),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
        MediaVisualType.ART_DEBRIS_ORBIT -> SpaceDebrisTelemetryArt(modifier)
        MediaVisualType.ART_CAMPUS_FEST -> CampusFestArtwork(modifier)
        MediaVisualType.ART_ELECTRONICS_LAB -> ElectronicsLabArtwork(modifier)
        MediaVisualType.ART_AERIAL_PITCH -> AerialCampusPitchArtwork(modifier)
        MediaVisualType.ART_NIGHT_STAGE -> CampusNightStageArtwork(modifier)
    }
}

@Composable
private fun SpaceDebrisTelemetryArt(modifier: Modifier) {
    Box(modifier = modifier.background(Color(0xFF070B14))) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Starfield
            for (i in 0..42) {
                val sx = ((i * 73 + 19) % 100) / 100f * w
                val sy = ((i * 41 + 11) % 72) / 100f * h
                drawCircle(
                    color = Color.White.copy(alpha = if (i % 4 == 0) 0.7f else 0.25f),
                    radius = if (i % 5 == 0) 2.2f else 1.1f,
                    center = Offset(sx, sy)
                )
            }

            // Earth horizon atmospheric glow
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF38BDF8), Color(0xFF1D4ED8), Color(0xFF070B14)),
                    center = Offset(w * 0.5f, h * 1.18f),
                    radius = w * 0.95f
                ),
                topLeft = Offset(-w * 0.35f, h * 0.74f),
                size = Size(w * 1.7f, h * 0.8f)
            )

            // Orbital tracking vectors (rainbow heatmap trajectories)
            val origin = Offset(w * 0.14f, h * 0.58f)
            val targets = listOf(
                Triple(Offset(w * 0.82f, h * 0.26f), Color(0xFFF59E0B), Color(0xFFEF4444)),
                Triple(Offset(w * 0.92f, h * 0.42f), Color(0xFF14B8A6), Color(0xFF635BFF)),
                Triple(Offset(w * 0.68f, h * 0.48f), Color(0xFF22C55E), Color(0xFF38BDF8)),
                Triple(Offset(w * 0.78f, h * 0.76f), Color(0xFFA855F7), Color(0xFFF97316))
            )
            targets.forEach { (end, c1, c2) ->
                drawLine(
                    brush = Brush.linearGradient(listOf(c1, c2), start = origin, end = end),
                    start = origin,
                    end = end,
                    strokeWidth = 2.6f
                )
                // Detection bounding box
                val boxSize = w * 0.11f
                drawRect(
                    color = c1.copy(alpha = 0.85f),
                    topLeft = Offset(end.x - boxSize / 2f, end.y - boxSize / 2f),
                    size = Size(boxSize, boxSize),
                    style = Stroke(width = 1.6f)
                )
                drawCircle(color = c2, radius = 4.5f, center = end)
            }

            // Telemetry HUD mini panels
            drawRoundRect(
                color = Color(0xCC111827),
                topLeft = Offset(w * 0.42f, h * 0.36f),
                size = Size(w * 0.24f, h * 0.18f),
                cornerRadius = CornerRadius(6f, 6f)
            )
            drawRoundRect(
                color = Color(0x8014B8A6),
                topLeft = Offset(w * 0.42f, h * 0.36f),
                size = Size(w * 0.24f, h * 0.18f),
                cornerRadius = CornerRadius(6f, 6f),
                style = Stroke(width = 1.2f)
            )
            drawCircle(
                color = Color(0xFF22C55E),
                radius = w * 0.045f,
                center = Offset(w * 0.57f, h * 0.45f)
            )
        }
    }
}

@Composable
private fun CampusFestArtwork(modifier: Modifier) {
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Warm sunlit courtyard gradient
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color(0xFF4338CA), Color(0xFFF59E0B), Color(0xFFFDE68A))
                )
            )
            // Classic university colonnade arch silhouette
            drawRect(
                color = Color(0xFFF3E8D2).copy(alpha = 0.92f),
                topLeft = Offset(0f, h * 0.12f),
                size = Size(w, h * 0.30f)
            )
            for (i in 0..5) {
                val x = w * (0.06f + i * 0.16f)
                drawRoundRect(
                    color = Color(0xFF312E81).copy(alpha = 0.35f),
                    topLeft = Offset(x, h * 0.19f),
                    size = Size(w * 0.10f, h * 0.23f),
                    cornerRadius = CornerRadius(24f, 24f)
                )
            }
            // Festival banner
            drawRect(
                color = Color(0xFF312E81),
                topLeft = Offset(w * 0.14f, h * 0.26f),
                size = Size(w * 0.72f, h * 0.11f)
            )
            // Celebratory student silhouettes & warm colors
            val crowdColors = listOf(
                Color(0xFF635BFF), Color(0xFFF59E0B), Color(0xFF14B8A6),
                Color(0xFFEF4444), Color(0xFF4338CA), Color(0xFFEA580C)
            )
            for (row in 0..2) {
                for (i in 0..7) {
                    val cx = w * (0.06f + i * 0.125f + (row % 2) * 0.04f)
                    val cy = h * (0.58f + row * 0.13f)
                    val color = crowdColors[(i + row * 2) % crowdColors.size]
                    drawCircle(color = Color(0xFF1F2937), radius = w * 0.042f, center = Offset(cx, cy))
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(cx - w * 0.055f, cy + w * 0.04f),
                        size = Size(w * 0.11f, h * 0.22f),
                        cornerRadius = CornerRadius(14f, 14f)
                    )
                }
            }
            // Confetti dots
            for (c in 0..20) {
                val px = ((c * 53 + 17) % 100) / 100f * w
                val py = ((c * 29 + 9) % 55) / 100f * h
                drawCircle(
                    color = crowdColors[c % crowdColors.size],
                    radius = 3.5f,
                    center = Offset(px, py)
                )
            }
        }
    }
}

@Composable
private fun ElectronicsLabArtwork(modifier: Modifier) {
    Box(modifier = modifier.background(Color(0xFF0F172A))) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // PCB emerald board background
            drawRect(
                brush = Brush.linearGradient(
                    listOf(Color(0xFF064E3B), Color(0xFF0F766E), Color(0xFF0B1120))
                )
            )
            // Copper circuit traces
            for (i in 1..6) {
                val y = h * i / 7f
                drawLine(
                    color = Color(0xFF34D399).copy(alpha = 0.28f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 2f
                )
            }
            // Oscilloscope screen
            drawRoundRect(
                color = Color(0xFF0B0F19),
                topLeft = Offset(w * 0.10f, h * 0.14f),
                size = Size(w * 0.80f, h * 0.44f),
                cornerRadius = CornerRadius(12f, 12f)
            )
            drawRoundRect(
                color = Color(0xFF14B8A6).copy(alpha = 0.6f),
                topLeft = Offset(w * 0.10f, h * 0.14f),
                size = Size(w * 0.80f, h * 0.44f),
                cornerRadius = CornerRadius(12f, 12f),
                style = Stroke(width = 2f)
            )
            // Sine waveform
            val wave = Path().apply {
                val startX = w * 0.14f
                val endX = w * 0.86f
                val midY = h * 0.36f
                moveTo(startX, midY)
                for (step in 0..48) {
                    val t = step / 48f
                    val x = startX + (endX - startX) * t
                    val y = midY + sin(t * 16f) * h * 0.11f
                    lineTo(x, y)
                }
            }
            drawPath(wave, color = Color(0xFF2DD4BF), style = Stroke(width = 3.2f))

            // Microcontroller chip & pins
            drawRoundRect(
                color = Color(0xFF1E293B),
                topLeft = Offset(w * 0.30f, h * 0.66f),
                size = Size(w * 0.40f, h * 0.22f),
                cornerRadius = CornerRadius(6f, 6f)
            )
            for (p in 0..5) {
                val px = w * (0.34f + p * 0.064f)
                drawLine(Color(0xFFFBBF24), Offset(px, h * 0.62f), Offset(px, h * 0.66f), strokeWidth = 3f)
                drawLine(Color(0xFFFBBF24), Offset(px, h * 0.88f), Offset(px, h * 0.92f), strokeWidth = 3f)
            }
        }
    }
}

@Composable
private fun AerialCampusPitchArtwork(modifier: Modifier) {
    Box(modifier = modifier.background(Color(0xFF14532D))) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Alternating mowed turf stripes
            for (i in 0..7) {
                drawRect(
                    color = if (i % 2 == 0) Color(0xFF166534) else Color(0xFF15803D),
                    topLeft = Offset(w * i / 8f, 0f),
                    size = Size(w / 8f + 1f, h)
                )
            }
            // Pitch outer boundary
            val pad = w * 0.10f
            drawRect(
                color = Color.White.copy(alpha = 0.88f),
                topLeft = Offset(pad, pad),
                size = Size(w - pad * 2, h - pad * 2),
                style = Stroke(width = 2.4f)
            )
            // Halfway line & center circle
            drawLine(
                color = Color.White.copy(alpha = 0.88f),
                start = Offset(w / 2f, pad),
                end = Offset(w / 2f, h - pad),
                strokeWidth = 2.2f
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.88f),
                radius = w * 0.14f,
                center = Offset(w / 2f, h / 2f),
                style = Stroke(width = 2.2f)
            )
            // Penalty boxes
            drawRect(
                color = Color.White.copy(alpha = 0.85f),
                topLeft = Offset(pad, h * 0.30f),
                size = Size(w * 0.16f, h * 0.40f),
                style = Stroke(width = 2f)
            )
            drawRect(
                color = Color.White.copy(alpha = 0.85f),
                topLeft = Offset(w - pad - w * 0.16f, h * 0.30f),
                size = Size(w * 0.16f, h * 0.40f),
                style = Stroke(width = 2f)
            )
            // Player markers
            val teamA = listOf(Offset(0.32f, 0.38f), Offset(0.42f, 0.62f), Offset(0.55f, 0.46f), Offset(0.28f, 0.70f))
            val teamB = listOf(Offset(0.64f, 0.35f), Offset(0.58f, 0.68f), Offset(0.74f, 0.52f), Offset(0.48f, 0.28f))
            teamA.forEach { p -> drawCircle(Color(0xFF635BFF), 5.5f, Offset(p.x * w, p.y * h)) }
            teamB.forEach { p -> drawCircle(Color(0xFFF59E0B), 5.5f, Offset(p.x * w, p.y * h)) }
        }
    }
}

@Composable
private fun CampusNightStageArtwork(modifier: Modifier) {
    Box(modifier = modifier.background(Color(0xFF0B0F19))) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Evening sky gradient
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color(0xFF1E1B4B), Color(0xFF312E81), Color(0xFF0B0F19))
                )
            )
            // Stage spotlight beams
            val beams = listOf(
                Triple(Offset(w * 0.25f, h * 0.36f), Color(0x88635BFF), -0.3f),
                Triple(Offset(w * 0.50f, h * 0.34f), Color(0x88EC4899), 0f),
                Triple(Offset(w * 0.75f, h * 0.36f), Color(0x8814B8A6), 0.3f)
            )
            beams.forEach { (top, col, shift) ->
                val beam = Path().apply {
                    moveTo(top.x, top.y)
                    lineTo(top.x + w * (shift - 0.18f), h * 0.76f)
                    lineTo(top.x + w * (shift + 0.18f), h * 0.76f)
                    close()
                }
                drawPath(beam, color = col)
            }
            // Stage canopy
            drawRect(
                color = Color(0xFFE0E7FF).copy(alpha = 0.85f),
                topLeft = Offset(w * 0.14f, h * 0.34f),
                size = Size(w * 0.72f, h * 0.05f)
            )
            // Stage deck
            drawRect(
                color = Color(0xFF1E293B),
                topLeft = Offset(w * 0.10f, h * 0.64f),
                size = Size(w * 0.80f, h * 0.09f)
            )
            // Audience crowd lights
            for (i in 0..28) {
                val cx = ((i * 37 + 13) % 94 + 3) / 100f * w
                val cy = h * (0.76f + (i % 4) * 0.06f)
                drawCircle(
                    color = if (i % 3 == 0) Color(0xFFE0E7FF) else Color(0xFFA78BFA),
                    radius = if (i % 4 == 0) 3.2f else 2.0f,
                    center = Offset(cx, cy)
                )
            }
        }
    }
}
