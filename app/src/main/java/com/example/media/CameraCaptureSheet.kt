package com.example.media

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.provider.Settings
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.BrandPrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private enum class CropAspect(val label: String) {
    ORIGINAL("Original"),
    SQUARE("1:1"),
    FOUR_THREE("4:3")
}

/**
 * Real CameraX capture modal triggered directly from the conversation composer.
 *
 * Supports:
 * - Front / rear camera switching
 * - Real JPEG capture to app-private `cacheDir/camera/` (compatible with FileProvider)
 * - Preview, retake, aspect crop (Original / 1:1 / 4:3), optional caption, and send
 * - Graceful permission denial state with direct App Settings shortcut
 */
@Composable
fun CameraCaptureDialog(
    hasCameraPermission: Boolean,
    onRequestPermission: () -> Unit,
    onDismiss: () -> Unit,
    onSendCapturedPhoto: (File, String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var capturedFile by remember { mutableStateOf<File?>(null) }
    var workingFile by remember { mutableStateOf<File?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var selectedCrop by remember { mutableStateOf(CropAspect.ORIGINAL) }
    var caption by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var capturing by remember { mutableStateOf(false) }

    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }

    LaunchedEffect(capturedFile, selectedCrop) {
        val original = capturedFile
        if (original == null || !original.exists()) {
            previewBitmap = null
            workingFile = null
            return@LaunchedEffect
        }
        val processed = withContext(Dispatchers.IO) {
            processCapturedBitmap(context, original, selectedCrop)
        }
        workingFile = processed.first
        previewBitmap = processed.second
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black
        ) {
            if (!hasCameraPermission) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoCamera,
                        contentDescription = "Camera permission needed",
                        tint = Color.White,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "Camera permission required",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "CollTalk uses your camera only when you choose to take a photo inside a chat.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = onDismiss) {
                            Text("Cancel", color = Color.White)
                        }
                        Button(onClick = onRequestPermission) {
                            Text("Grant Camera")
                        }
                        OutlinedButton(onClick = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            )
                            context.startActivity(intent)
                        }) {
                            Text("Settings", color = Color.White)
                        }
                    }
                }
            } else if (capturedFile != null && previewBitmap != null) {
                // Captured Photo Preview, Crop, Retake & Caption Screen
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        bitmap = previewBitmap!!.asImageBitmap(),
                        contentDescription = "Captured photo preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 84.dp)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                capturedFile?.delete()
                                workingFile?.takeIf { it != capturedFile }?.delete()
                                capturedFile = null
                                workingFile = null
                                selectedCrop = CropAspect.ORIGINAL
                            },
                            modifier = Modifier.testTag("camera_retake_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Retake photo", tint = Color.White)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CropAspect.entries.forEach { aspect ->
                                FilterChip(
                                    selected = selectedCrop == aspect,
                                    onClick = { selectedCrop = aspect },
                                    label = { Text(aspect.label) },
                                    leadingIcon = if (aspect != CropAspect.ORIGINAL) {
                                        { Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                    } else null
                                )
                            }
                        }

                        IconButton(onClick = {
                            capturedFile?.delete()
                            workingFile?.takeIf { it != capturedFile }?.delete()
                            onDismiss()
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Close camera", tint = Color.White)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.72f))
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = caption,
                            onValueChange = { caption = it.take(500) },
                            placeholder = { Text("Add a caption...", color = Color.White.copy(alpha = 0.7f)) },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = BrandPrimary,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("camera_caption_input")
                        )
                        Button(
                            onClick = {
                                val fileToSend = workingFile ?: capturedFile
                                if (fileToSend != null && fileToSend.exists()) {
                                    onSendCapturedPhoto(fileToSend, caption.trim())
                                }
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                            modifier = Modifier
                                .size(50.dp)
                                .testTag("camera_send_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send photo", tint = Color.White)
                        }
                    }
                }
            } else {
                // Live CameraX Preview Screen
                var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }
                DisposableEffect(Unit) {
                    onDispose {
                        runCatching { cameraProviderRef?.unbindAll() }
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            PreviewView(ctx).apply {
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                            }
                        },
                        update = { previewView ->
                            val future = ProcessCameraProvider.getInstance(context)
                            future.addListener(
                                {
                                    runCatching {
                                        val provider = future.get()
                                        cameraProviderRef = provider
                                        val preview = Preview.Builder().build().also {
                                            it.surfaceProvider = previewView.surfaceProvider
                                        }
                                        val selector = CameraSelector.Builder()
                                            .requireLensFacing(lensFacing)
                                            .build()
                                        provider.unbindAll()
                                        provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
                                        errorMessage = null
                                    }.onFailure { err ->
                                        errorMessage = err.localizedMessage ?: "Camera unavailable on this device."
                                    }
                                },
                                ContextCompat.getMainExecutor(context)
                            )
                        }
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close camera", tint = Color.White)
                        }
                        IconButton(
                            onClick = {
                                lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                                    CameraSelector.LENS_FACING_FRONT
                                } else {
                                    CameraSelector.LENS_FACING_BACK
                                }
                            },
                            modifier = Modifier.testTag("camera_switch_lens_button")
                        ) {
                            Icon(Icons.Default.Cameraswitch, contentDescription = "Switch camera", tint = Color.White)
                        }
                    }

                    if (errorMessage != null) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.78f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp)
                        ) {
                            Text(
                                text = errorMessage!!,
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 28.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(74.dp)
                                .clip(CircleShape)
                                .border(4.dp, Color.White, CircleShape)
                                .padding(6.dp)
                                .clip(CircleShape)
                                .background(if (capturing) Color.Gray else Color.White)
                                .clickable(enabled = !capturing) {
                                    capturing = true
                                    val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }
                                    val outFile = File(cameraDir, "cap_${System.currentTimeMillis()}.jpg")
                                    val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
                                    imageCapture.takePicture(
                                        outputOptions,
                                        ContextCompat.getMainExecutor(context),
                                        object : ImageCapture.OnImageSavedCallback {
                                            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                                capturing = false
                                                capturedFile = outFile
                                                scope.launch(Dispatchers.Main) {
                                                    errorMessage = null
                                                }
                                            }

                                            override fun onError(exception: ImageCaptureException) {
                                                capturing = false
                                                outFile.delete()
                                                errorMessage = exception.localizedMessage ?: "Could not capture photo."
                                            }
                                        }
                                    )
                                }
                                .testTag("camera_shutter_button")
                        )
                    }
                }
            }
        }
    }
}

private fun processCapturedBitmap(
    context: Context,
    sourceFile: File,
    crop: CropAspect
): Pair<File, Bitmap?> {
    val opts = BitmapFactory.Options().apply { inSampleSize = 1 }
    val raw = BitmapFactory.decodeFile(sourceFile.absolutePath, opts) ?: return sourceFile to null
    val scaled = if (raw.width > 1920 || raw.height > 1920) {
        val ratio = 1920f / maxOf(raw.width, raw.height).toFloat()
        val matrix = Matrix().apply { postScale(ratio, ratio) }
        Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
    } else {
        raw
    }

    val cropped = when (crop) {
        CropAspect.ORIGINAL -> scaled
        CropAspect.SQUARE -> {
            val side = minOf(scaled.width, scaled.height)
            val x = (scaled.width - side) / 2
            val y = (scaled.height - side) / 2
            Bitmap.createBitmap(scaled, x, y, side, side)
        }
        CropAspect.FOUR_THREE -> {
            val targetRatio = 4f / 3f
            val currentRatio = scaled.width.toFloat() / scaled.height.toFloat()
            if (currentRatio > targetRatio) {
                val newW = (scaled.height * targetRatio).toInt().coerceAtLeast(1)
                val x = (scaled.width - newW) / 2
                Bitmap.createBitmap(scaled, x, 0, newW, scaled.height)
            } else {
                val newH = (scaled.width / targetRatio).toInt().coerceAtLeast(1)
                val y = (scaled.height - newH) / 2
                Bitmap.createBitmap(scaled, 0, y, scaled.width, newH)
            }
        }
    }

    if (crop == CropAspect.ORIGINAL && scaled === raw) {
        return sourceFile to cropped
    }

    val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }
    val outFile = File(cameraDir, "crop_${System.currentTimeMillis()}.jpg")
    FileOutputStream(outFile).use { stream ->
        cropped.compress(Bitmap.CompressFormat.JPEG, 88, stream)
    }
    return outFile to cropped
}
