package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class CropMode(
    val aspectRatio: Float,
    val outputWidth: Int,
    val outputHeight: Int,
    val isCircular: Boolean,
    val title: String
) {
    AVATAR(
        aspectRatio = 1f,
        outputWidth = 720,
        outputHeight = 720,
        isCircular = true,
        title = "Crop Profile Photo"
    ),
    COVER(
        aspectRatio = 16f / 7f,
        outputWidth = 1440,
        outputHeight = 630,
        isCircular = false,
        title = "Crop Cover Banner"
    )
}

object ProfileImageHelper {
    /**
     * Creates a temporary JPEG file in `cacheDir/camera/` exposed via the app's existing FileProvider
     * so `ActivityResultContracts.TakePicture()` can capture directly without broad storage permissions.
     */
    fun createTempCameraUri(context: Context, prefix: String = "profile"): Pair<File, Uri> {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "${prefix}_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return file to uri
    }

    /**
     * Decodes an image URI with memory-safe subsampling and applies EXIF orientation rotation.
     */
    fun decodeOrientedBitmap(context: Context, uri: Uri, maxDimension: Int = 1800): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDimension || bounds.outHeight / sampleSize > maxDimension) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val rotation = context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f

            if (rotation == 0f) {
                raw
            } else {
                val matrix = Matrix().apply { postRotate(rotation) }
                Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
                    if (it != raw) raw.recycle()
                }
            }
        }.getOrNull()
    }

    /**
     * Crops the bitmap according to the viewport pan/zoom state and exports an optimized JPEG
     * into `cacheDir/camera/`.
     */
    fun cropAndSaveJpeg(
        context: Context,
        source: Bitmap,
        mode: CropMode,
        viewportSize: IntSize,
        scale: Float,
        offset: Offset
    ): Result<File> = runCatching {
        val vpW = viewportSize.width.coerceAtLeast(1).toFloat()
        val vpH = viewportSize.height.coerceAtLeast(1).toFloat()

        val cropRect = computeCropRect(vpW, vpH, mode.aspectRatio)

        // Base displayed size under ContentScale.Fit inside viewport
        val imgRatio = source.width.toFloat() / source.height.toFloat()
        val vpRatio = vpW / vpH
        val baseW: Float
        val baseH: Float
        if (imgRatio > vpRatio) {
            baseW = vpW
            baseH = vpW / imgRatio
        } else {
            baseH = vpH
            baseW = vpH * imgRatio
        }

        val scaledW = baseW * scale
        val scaledH = baseH * scale
        val imgLeft = (vpW - scaledW) / 2f + offset.x
        val imgTop = (vpH - scaledH) / 2f + offset.y

        val normLeft = ((cropRect.left - imgLeft) / scaledW).coerceIn(0f, 1f)
        val normTop = ((cropRect.top - imgTop) / scaledH).coerceIn(0f, 1f)
        val normRight = ((cropRect.right - imgLeft) / scaledW).coerceIn(normLeft + 0.02f, 1f)
        val normBottom = ((cropRect.bottom - imgTop) / scaledH).coerceIn(normTop + 0.02f, 1f)

        val srcX = (normLeft * source.width).roundToInt().coerceIn(0, source.width - 1)
        val srcY = (normTop * source.height).roundToInt().coerceIn(0, source.height - 1)
        val srcW = ((normRight - normLeft) * source.width).roundToInt().coerceIn(1, source.width - srcX)
        val srcH = ((normBottom - normTop) * source.height).roundToInt().coerceIn(1, source.height - srcY)

        val cropped = Bitmap.createBitmap(source, srcX, srcY, srcW, srcH)
        val finalBitmap = Bitmap.createScaledBitmap(cropped, mode.outputWidth, mode.outputHeight, true)
        if (finalBitmap != cropped) cropped.recycle()

        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val outFile = File(dir, "cropped_${mode.name.lowercase()}_${System.currentTimeMillis()}.jpg")
        FileOutputStream(outFile).use { fos ->
            finalBitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
        }
        finalBitmap.recycle()
        outFile
    }

    internal fun computeCropRect(viewportW: Float, viewportH: Float, aspectRatio: Float): Rect {
        val margin = min(viewportW, viewportH) * 0.08f
        val availW = (viewportW - margin * 2f).coerceAtLeast(1f)
        val availH = (viewportH - margin * 2f).coerceAtLeast(1f)
        val rectW: Float
        val rectH: Float
        if (availW / availH > aspectRatio) {
            rectH = availH
            rectW = rectH * aspectRatio
        } else {
            rectW = availW
            rectH = rectW / aspectRatio
        }
        val left = (viewportW - rectW) / 2f
        val top = (viewportH - rectH) / 2f
        return Rect(left, top, left + rectW, top + rectH)
    }
}

@Composable
fun ProfileImageCropDialog(
    sourceUri: Uri,
    cropMode: CropMode,
    onDismiss: () -> Unit,
    onCroppedFile: (File) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bitmap by remember(sourceUri) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(sourceUri) { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    var scale by remember(sourceUri) { mutableFloatStateOf(1.2f) }
    var offset by remember(sourceUri) { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(IntSize(1, 1)) }

    LaunchedEffect(sourceUri) {
        val decoded = withContext(Dispatchers.IO) {
            ProfileImageHelper.decodeOrientedBitmap(context, sourceUri)
        }
        if (decoded == null) {
            loadError = "Unable to load selected image."
        } else {
            bitmap = decoded
        }
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0B0E17)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = { if (!isSaving) onDismiss() },
                        modifier = Modifier.testTag("crop_cancel_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel crop", tint = Color.White)
                    }
                    Text(
                        text = cropMode.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Button(
                        onClick = {
                            val src = bitmap ?: return@Button
                            isSaving = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    ProfileImageHelper.cropAndSaveJpeg(
                                        context = context,
                                        source = src,
                                        mode = cropMode,
                                        viewportSize = viewportSize,
                                        scale = scale,
                                        offset = offset
                                    )
                                }
                                isSaving = false
                                res.onSuccess { onCroppedFile(it) }
                                    .onFailure { loadError = it.message ?: "Failed to crop image." }
                            }
                        },
                        enabled = bitmap != null && !isSaving,
                        modifier = Modifier.testTag("crop_apply_button")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Apply")
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onSizeChanged { viewportSize = it }
                        .pointerInput(sourceUri) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = nextScale
                                val maxOffsetX = max(viewportSize.width * (nextScale - 0.5f), 200f)
                                val maxOffsetY = max(viewportSize.height * (nextScale - 0.5f), 200f)
                                offset = Offset(
                                    x = (offset.x + pan.x).coerceIn(-maxOffsetX, maxOffsetX),
                                    y = (offset.y + pan.y).coerceIn(-maxOffsetY, maxOffsetY)
                                )
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = bitmap
                    if (loadError != null) {
                        Text(loadError.orEmpty(), color = MaterialTheme.colorScheme.error)
                    } else if (bmp == null) {
                        CircularProgressIndicator(color = Color.White)
                    } else {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Image to crop",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offset.x,
                                    translationY = offset.y
                                )
                        )

                        // Translucent mask with crisp crop cutout
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        ) {
                            drawRect(Color.Black.copy(alpha = 0.62f))
                            val rect = ProfileImageHelper.computeCropRect(size.width, size.height, cropMode.aspectRatio)
                            if (cropMode.isCircular) {
                                drawCircle(
                                    color = Color.Transparent,
                                    radius = rect.width / 2f,
                                    center = rect.center,
                                    blendMode = BlendMode.Clear
                                )
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.92f),
                                    radius = rect.width / 2f,
                                    center = rect.center,
                                    style = Stroke(width = 2.dp.toPx())
                                )
                            } else {
                                drawRoundRect(
                                    color = Color.Transparent,
                                    topLeft = rect.topLeft,
                                    size = Size(rect.width, rect.height),
                                    cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                                    blendMode = BlendMode.Clear
                                )
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.92f),
                                    topLeft = rect.topLeft,
                                    size = Size(rect.width, rect.height),
                                    cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                                    style = Stroke(width = 2.dp.toPx())
                                )
                            }
                        }
                    }
                }

                // Precision zoom & reset controls
                Surface(
                    color = Color(0xFF151926),
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Pinch or drag to frame your ${if (cropMode == CropMode.AVATAR) "profile photo" else "cover banner"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            IconButton(
                                onClick = { scale = (scale - 0.25f).coerceAtLeast(1f) },
                                modifier = Modifier.testTag("crop_zoom_out_button")
                            ) {
                                Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out", tint = Color.White)
                            }
                            Slider(
                                value = scale,
                                onValueChange = { scale = it },
                                valueRange = 1f..4.5f,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { scale = (scale + 0.25f).coerceAtMost(4.5f) },
                                modifier = Modifier.testTag("crop_zoom_in_button")
                            ) {
                                Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in", tint = Color.White)
                            }
                            IconButton(
                                onClick = {
                                    scale = 1.2f
                                    offset = Offset.Zero
                                },
                                modifier = Modifier.testTag("crop_reset_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Reset crop", tint = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}
