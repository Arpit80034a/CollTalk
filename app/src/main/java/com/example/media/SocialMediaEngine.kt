package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.data.repository.StorageRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class LocalMediaMeta(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long = 0L,
    val isVideo: Boolean = mimeType.startsWith("video/", ignoreCase = true)
)

object SocialMediaEngine {

    /**
     * Reads display name, MIME type, size in bytes, and (for video) duration in milliseconds
     * from an Android content/file URI without requesting legacy external storage permissions.
     */
    suspend fun readMediaMetadata(context: Context, uri: Uri): LocalMediaMeta = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val detectedMime = resolver.getType(uri) ?: inferMime(uri)
        var displayName = "media_${UUID.randomUUID().toString().take(8)}"
        var sizeBytes = 0L

        if (uri.scheme == "file") {
            val file = File(uri.path.orEmpty())
            if (file.exists()) {
                displayName = file.name
                sizeBytes = file.length()
            }
        } else {
            runCatching {
                resolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) {
                            cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            sizeBytes = cursor.getLong(sizeIdx)
                        }
                    }
                }
            }
            if (sizeBytes <= 0L) {
                runCatching {
                    resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                        if (afd.length > 0L) sizeBytes = afd.length
                    }
                }
            }
        }

        val isVideo = detectedMime.startsWith("video/", ignoreCase = true)
        var durationMs = 0L
        if (isVideo) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
            } catch (_: Throwable) {
                durationMs = 0L
            } finally {
                runCatching { retriever.release() }
            }
        }

        LocalMediaMeta(
            uri = uri,
            displayName = displayName,
            mimeType = detectedMime,
            sizeBytes = sizeBytes,
            durationMs = durationMs,
            isVideo = isVideo
        )
    }

    /**
     * Generates a compact JPEG thumbnail in `cacheDir/thumbnails/` for either a local image or video.
     */
    suspend fun extractLocalThumbnail(
        context: Context,
        uri: Uri,
        isVideo: Boolean,
        maxDimensionPx: Int = 540
    ): File? = withContext(Dispatchers.IO) {
        val thumbDir = File(context.cacheDir, "thumbnails").apply { mkdirs() }
        val outFile = File(thumbDir, "thumb_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg")
        val bitmap: Bitmap? = if (isVideo) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val frame = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
                frame?.let { scaleDownBitmap(it, maxDimensionPx) }
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        } else {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                val sampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, decodeOpts)
                }?.let { scaleDownBitmap(it, maxDimensionPx) }
            }.getOrNull()
        }

        if (bitmap == null) return@withContext null
        return@withContext try {
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, fos)
            }
            bitmap.recycle()
            if (outFile.exists() && outFile.length() > 0L) outFile else null
        } catch (_: Throwable) {
            runCatching { outFile.delete() }
            null
        }
    }

    private fun calculateSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSample = 1
        val largest = maxOf(width, height)
        while (largest / inSample > maxDim * 2) {
            inSample *= 2
        }
        return inSample.coerceAtLeast(1)
    }

    private fun scaleDownBitmap(source: Bitmap, maxDim: Int): Bitmap {
        val largest = maxOf(source.width, source.height)
        if (largest <= maxDim || largest <= 0) return source
        val ratio = maxDim.toFloat() / largest.toFloat()
        val w = (source.width * ratio).toInt().coerceAtLeast(1)
        val h = (source.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, w, h, true)
        if (scaled !== source) {
            source.recycle()
        }
        return scaled
    }

    private fun inferMime(uri: Uri): String {
        val lower = uri.toString().lowercase()
        return when {
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".mp4") -> "video/mp4"
            lower.endsWith(".mov") -> "video/quicktime"
            lower.endsWith(".webm") -> "video/webm"
            else -> "image/jpeg"
        }
    }
}

/**
 * Renders an authorized CollTalk image from either a direct public URL or an authenticated private
 * Firebase Storage path (downloaded safely into app cache via [StorageRepository]).
 * Shows clean loading and failure states without ever substituting fake demo drawables.
 */
@Composable
fun AuthorizedMediaImage(
    mediaUrl: String,
    storagePath: String,
    contentDescription: String,
    storageRepository: StorageRepository,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val context = LocalContext.current
    var resolvedModel by remember(mediaUrl, storagePath) {
        mutableStateOf<Any?>(mediaUrl.takeIf { it.isNotBlank() })
    }
    var isLoading by remember(mediaUrl, storagePath) {
        mutableStateOf(mediaUrl.isBlank() && storagePath.isNotBlank())
    }
    var loadFailed by remember(mediaUrl, storagePath) { mutableStateOf(false) }

    LaunchedEffect(mediaUrl, storagePath) {
        if (mediaUrl.isNotBlank()) {
            resolvedModel = mediaUrl
            isLoading = false
            loadFailed = false
        } else if (storagePath.isNotBlank()) {
            isLoading = true
            loadFailed = false
            val downloaded = storageRepository.downloadAuthenticatedToCacheFile(context, storagePath)
            if (downloaded.isSuccess) {
                resolvedModel = downloaded.getOrNull()
                isLoading = false
            } else {
                isLoading = false
                loadFailed = true
            }
        } else {
            isLoading = false
            loadFailed = true
        }
    }

    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        when {
            isLoading -> {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
            }
            loadFailed || resolvedModel == null -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BrokenImage,
                        contentDescription = contentDescription,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Media unavailable",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            else -> {
                AsyncImage(
                    model = resolvedModel,
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    onError = { loadFailed = true },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

/**
 * Lifecycle-aware short-form video player supporting both direct URLs and private Firebase Storage paths.
 * Provides tap-to-pause/play, mute/unmute, buffering indicator, and graceful media failure state.
 */
@Composable
fun ShortVideoPlayerView(
    mediaUrl: String,
    storagePath: String,
    thumbnailUrl: String,
    thumbnailStoragePath: String,
    storageRepository: StorageRepository,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var resolvedVideoUri by remember(mediaUrl, storagePath) {
        mutableStateOf<Uri?>(mediaUrl.takeIf { it.isNotBlank() }?.let { Uri.parse(it) })
    }
    var isResolving by remember(mediaUrl, storagePath) {
        mutableStateOf(mediaUrl.isBlank() && storagePath.isNotBlank())
    }
    var isBuffering by remember(mediaUrl, storagePath) { mutableStateOf(true) }
    var hasError by remember(mediaUrl, storagePath) { mutableStateOf(false) }
    var isPausedByUser by remember(mediaUrl, storagePath) { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var mediaPlayerRef by remember { mutableStateOf<MediaPlayer?>(null) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }

    LaunchedEffect(mediaUrl, storagePath) {
        if (mediaUrl.isNotBlank()) {
            resolvedVideoUri = Uri.parse(mediaUrl)
            isResolving = false
            hasError = false
        } else if (storagePath.isNotBlank()) {
            isResolving = true
            hasError = false
            val cached = storageRepository.downloadAuthenticatedToCacheFile(context, storagePath)
            if (cached.isSuccess && cached.getOrNull() != null) {
                resolvedVideoUri = Uri.fromFile(cached.getOrNull()!!)
                isResolving = false
            } else {
                isResolving = false
                hasError = true
            }
        } else {
            isResolving = false
            hasError = true
        }
    }

    LaunchedEffect(isMuted, mediaPlayerRef) {
        runCatching {
            val vol = if (isMuted) 0f else 1f
            mediaPlayerRef?.setVolume(vol, vol)
        }
    }

    LaunchedEffect(isActive, isPausedByUser, videoViewRef) {
        val vv = videoViewRef ?: return@LaunchedEffect
        runCatching {
            if (isActive && !isPausedByUser) {
                if (!vv.isPlaying) vv.start()
            } else {
                if (vv.isPlaying) vv.pause()
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                runCatching { videoViewRef?.pause() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { videoViewRef?.stopPlayback() }
            mediaPlayerRef = null
            videoViewRef = null
        }
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .clickable {
                isPausedByUser = !isPausedByUser
            },
        contentAlignment = Alignment.Center
    ) {
        if (resolvedVideoUri != null && !hasError) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setOnPreparedListener { mp ->
                            mediaPlayerRef = mp
                            mp.isLooping = true
                            val vol = if (isMuted) 0f else 1f
                            mp.setVolume(vol, vol)
                            isBuffering = false
                            if (isActive && !isPausedByUser) {
                                start()
                            }
                        }
                        setOnErrorListener { _, _, _ ->
                            isBuffering = false
                            hasError = true
                            true
                        }
                        videoViewRef = this
                        setVideoURI(resolvedVideoUri)
                    }
                },
                update = { view ->
                    videoViewRef = view
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Poster frame underneath while buffering or on error
        if ((isResolving || isBuffering) && (thumbnailUrl.isNotBlank() || thumbnailStoragePath.isNotBlank())) {
            AuthorizedMediaImage(
                mediaUrl = thumbnailUrl,
                storagePath = thumbnailStoragePath,
                contentDescription = "Video thumbnail",
                storageRepository = storageRepository,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (isResolving || (isBuffering && !hasError)) {
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.size(36.dp)
            )
        }

        if (hasError) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BrokenImage,
                        contentDescription = "Video unavailable",
                        tint = Color.White
                    )
                    Text(
                        text = "Unable to play this video right now.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White
                    )
                }
            }
        }

        if (isPausedByUser && !hasError && !isResolving) {
            Surface(
                color = Color.Black.copy(alpha = 0.55f),
                shape = CircleShape,
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Resume video",
                        tint = Color.White,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }
        }

        // Top-right playback controls (Play/Pause + Mute/Unmute)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.55f),
                shape = CircleShape
            ) {
                IconButton(
                    onClick = { isPausedByUser = !isPausedByUser },
                    modifier = Modifier.testTag("short_video_play_pause")
                ) {
                    Icon(
                        imageVector = if (isPausedByUser) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = if (isPausedByUser) "Play video" else "Pause video",
                        tint = Color.White
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                color = Color.Black.copy(alpha = 0.55f),
                shape = CircleShape
            ) {
                IconButton(
                    onClick = { isMuted = !isMuted },
                    modifier = Modifier.testTag("short_video_mute_toggle")
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = if (isMuted) "Unmute video" else "Mute video",
                        tint = Color.White
                    )
                }
            }
        }
    }
}
