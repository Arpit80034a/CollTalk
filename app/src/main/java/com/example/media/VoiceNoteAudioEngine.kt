package com.example.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.LocalCollTalkColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

data class RecordedVoiceNote(
    val file: File,
    val durationMs: Long
)

/**
 * Real Android AAC Voice Note recorder controller using [MediaRecorder] (`MPEG_4` / `AAC`),
 * AudioManager focus handling, amplitude sampling, and safe cleanup on interruption or cancel.
 */
class VoiceNoteRecorderController(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startTimeMs: Long = 0L
    private var audioFocusRequest: AudioFocusRequest? = null
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    var isRecording: Boolean = false
        private set

    fun startRecording(onFocusLost: () -> Unit): Result<File> {
        return try {
            releaseRecorder()
            requestAudioFocus(onFocusLost)
            val voiceDir = File(context.cacheDir, "voice").apply { mkdirs() }
            val file = File(voiceDir, "vn_${System.currentTimeMillis()}.m4a")
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(96_000)
                setAudioSamplingRate(44_100)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = mr
            outputFile = file
            startTimeMs = System.currentTimeMillis()
            isRecording = true
            Result.success(file)
        } catch (e: Exception) {
            releaseRecorder()
            Result.failure(e)
        }
    }

    fun currentAmplitudeNormalized(): Float {
        if (!isRecording) return 0.1f
        val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
        return (amp.toFloat() / 18_000f).coerceIn(0.12f, 1.0f)
    }

    fun elapsedMs(): Long {
        if (!isRecording || startTimeMs <= 0L) return 0L
        return (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
    }

    fun stopForPreview(): RecordedVoiceNote? {
        if (!isRecording) return null
        val duration = elapsedMs().coerceAtLeast(500L)
        val file = outputFile
        isRecording = false
        runCatching {
            recorder?.stop()
        }.onFailure {
            file?.delete()
            releaseRecorder()
            return null
        }
        releaseRecorder()
        return if (file != null && file.exists() && file.length() > 0L) {
            RecordedVoiceNote(file = file, durationMs = duration)
        } else {
            null
        }
    }

    fun cancelAndDelete() {
        val file = outputFile
        isRecording = false
        runCatching { recorder?.stop() }
        releaseRecorder()
        file?.delete()
        outputFile = null
    }

    fun release() {
        if (isRecording) {
            cancelAndDelete()
        } else {
            releaseRecorder()
        }
    }

    private fun releaseRecorder() {
        runCatching { recorder?.reset() }
        runCatching { recorder?.release() }
        recorder = null
        abandonAudioFocus()
    }

    private fun requestAudioFocus(onFocusLost: () -> Unit) {
        val am = audioManager ?: return
        val listener = AudioManager.OnAudioFocusChangeListener { change ->
            if (change == AudioManager.AUDIOFOCUS_LOSS ||
                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
            ) {
                onFocusLost()
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener(listener)
                .build()
            audioFocusRequest = req
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            audioFocusRequest = null
        }
    }
}

fun formatDurationMs(durationMs: Long): String {
    val totalSec = (durationMs.coerceAtLeast(0L) / 1000L).toInt()
    val min = totalSec / 60
    val sec = totalSec % 60
    return String.format(Locale.US, "%d:%02d", min, sec)
}

/**
 * Inline voice note recorder bar placed directly in the conversation composer.
 * Supports live waveform amplitude, duration timer, lock toggle, cancel, stop-to-preview,
 * local playback preview, delete, and send.
 */
@Composable
fun VoiceNoteRecorderBar(
    controller: VoiceNoteRecorderController,
    onCancel: () -> Unit,
    onSendVoiceNote: (RecordedVoiceNote) -> Unit,
    onError: (String) -> Unit
) {
    val ext = LocalCollTalkColors.current
    var recording by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var previewNote by remember { mutableStateOf<RecordedVoiceNote?>(null) }
    val waveform = remember { mutableStateListOf<Float>() }

    LaunchedEffect(Unit) {
        val started = controller.startRecording(onFocusLost = {
            if (controller.isRecording) {
                previewNote = controller.stopForPreview()
                recording = false
            }
        })
        started.onSuccess {
            recording = true
        }.onFailure { err ->
            onError(err.localizedMessage ?: "Microphone unavailable.")
            onCancel()
        }
    }

    LaunchedEffect(recording) {
        while (recording) {
            elapsedMs = controller.elapsedMs()
            waveform.add(controller.currentAmplitudeNormalized())
            if (waveform.size > 28) {
                waveform.removeAt(0)
            }
            delay(120L)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (controller.isRecording) {
                controller.cancelAndDelete()
            }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("voice_recorder_bar")
    ) {
        if (previewNote != null) {
            val note = previewNote!!
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = {
                        note.file.delete()
                        previewNote = null
                        onCancel()
                    },
                    modifier = Modifier.testTag("voice_delete_draft_button")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete voice note", tint = MaterialTheme.colorScheme.error)
                }
                Box(modifier = Modifier.weight(1f)) {
                    VoiceNotePlayerBubble(
                        durationMs = note.durationMs,
                        localFile = note.file,
                        isSelf = true,
                        onResolveFile = { note.file }
                    )
                }
                IconButton(
                    onClick = { onSendVoiceNote(note) },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(BrandPrimary)
                        .testTag("voice_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send voice note", tint = Color.White)
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = {
                        recording = false
                        controller.cancelAndDelete()
                        onCancel()
                    },
                    modifier = Modifier.testTag("voice_cancel_button")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Cancel recording", tint = MaterialTheme.colorScheme.error)
                }

                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.error)
                )
                Text(
                    text = formatDurationMs(elapsedMs),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val bars = if (waveform.isEmpty()) List(14) { 0.2f } else waveform.takeLast(22)
                    bars.forEach { level ->
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height((6 + (level * 20)).dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(BrandPrimary)
                        )
                    }
                }

                IconButton(
                    onClick = { locked = !locked },
                    modifier = Modifier.testTag("voice_lock_button")
                ) {
                    Icon(
                        imageVector = if (locked) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = if (locked) "Recording locked" else "Lock recording",
                        tint = if (locked) BrandPrimary else ext.textSecondary
                    )
                }

                IconButton(
                    onClick = {
                        recording = false
                        val stopped = controller.stopForPreview()
                        if (stopped != null) {
                            previewNote = stopped
                        } else {
                            onError("Recording was too short.")
                            onCancel()
                        }
                    },
                    modifier = Modifier.testTag("voice_stop_preview_button")
                ) {
                    Icon(Icons.Default.Stop, contentDescription = "Stop and preview", tint = MaterialTheme.colorScheme.onSurface)
                }

                IconButton(
                    onClick = {
                        recording = false
                        val stopped = controller.stopForPreview()
                        if (stopped != null) {
                            onSendVoiceNote(stopped)
                        } else {
                            onError("Recording was too short.")
                            onCancel()
                        }
                    },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(BrandPrimary)
                        .testTag("voice_quick_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send voice note", tint = Color.White)
                }
            }
        }
    }
}

/**
 * Playable voice note bubble powered by [MediaPlayer] with seek bar, duration counter,
 * playback speed (`1x` / `1.5x` / `2x`), and on-demand authenticated Storage file loading.
 */
@Composable
fun VoiceNotePlayerBubble(
    durationMs: Long,
    localFile: File? = null,
    isSelf: Boolean,
    onResolveFile: suspend () -> File?
) {
    val scope = rememberCoroutineScope()
    val ext = LocalCollTalkColors.current

    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var resolvedFile by remember(localFile) { mutableStateOf(localFile) }
    var totalDurationMs by remember(durationMs) { mutableLongStateOf(durationMs.coerceAtLeast(1_000L)) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1.0f) }
    var playError by remember { mutableStateOf<String?>(null) }

    val primaryColor = if (isSelf) MaterialTheme.colorScheme.onPrimaryContainer else BrandPrimary
    val secondaryColor = if (isSelf) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f) else ext.textSecondary

    LaunchedEffect(isPlaying, player) {
        while (isPlaying && player != null) {
            val mp = player ?: break
            runCatching {
                if (mp.isPlaying) {
                    positionMs = mp.currentPosition.toLong()
                    if (mp.duration > 0) totalDurationMs = mp.duration.toLong()
                }
            }
            delay(180L)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                player?.stop()
                player?.release()
            }
            player = null
        }
    }

    fun applySpeed(mp: MediaPlayer, newSpeed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                mp.playbackParams = mp.playbackParams.setSpeed(newSpeed)
            }
        }
    }

    fun togglePlayback() {
        val currentPlayer = player
        if (currentPlayer != null) {
            if (isPlaying) {
                runCatching { currentPlayer.pause() }
                isPlaying = false
            } else {
                applySpeed(currentPlayer, speed)
                runCatching { currentPlayer.start() }
                isPlaying = true
            }
            return
        }

        scope.launch {
            isLoading = true
            playError = null
            val file = resolvedFile?.takeIf { it.exists() && it.length() > 0L } ?: onResolveFile()
            resolvedFile = file
            isLoading = false
            if (file == null || !file.exists()) {
                playError = "Audio unavailable"
                return@launch
            }
            runCatching {
                val mp = MediaPlayer().apply {
                    setDataSource(file.absolutePath)
                    prepare()
                    setOnCompletionListener {
                        isPlaying = false
                        positionMs = 0L
                        runCatching { seekTo(0) }
                    }
                }
                if (mp.duration > 0) totalDurationMs = mp.duration.toLong()
                applySpeed(mp, speed)
                mp.start()
                player = mp
                isPlaying = true
            }.onFailure {
                playError = "Playback failed"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .testTag("voice_note_bubble")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(primaryColor.copy(alpha = 0.16f))
                    .clickable(enabled = !isLoading) { togglePlayback() },
                contentAlignment = Alignment.Center
            ) {
                if (isLoading) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp), color = primaryColor)
                } else {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pause voice note" else "Play voice note",
                        tint = primaryColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Slider(
                    value = if (totalDurationMs > 0L) {
                        (positionMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
                    } else 0f,
                    onValueChange = { fraction ->
                        val target = (fraction * totalDurationMs).toLong()
                        positionMs = target
                        runCatching { player?.seekTo(target.toInt()) }
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = primaryColor,
                        activeTrackColor = primaryColor,
                        inactiveTrackColor = primaryColor.copy(alpha = 0.25f)
                    ),
                    modifier = Modifier.height(24.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(
                            imageVector = Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = secondaryColor,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isPlaying || positionMs > 0L) {
                                "${formatDurationMs(positionMs)} / ${formatDurationMs(totalDurationMs)}"
                            } else {
                                formatDurationMs(totalDurationMs)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = secondaryColor
                        )
                    }
                    Surface(
                        color = primaryColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                speed = when (speed) {
                                    1.0f -> 1.5f
                                    1.5f -> 2.0f
                                    else -> 1.0f
                                }
                                player?.let { applySpeed(it, speed) }
                            }
                            .testTag("voice_speed_toggle")
                    ) {
                        Text(
                            text = if (speed == 1.0f) "1x" else if (speed == 1.5f) "1.5x" else "2x",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
        if (playError != null) {
            Text(
                text = playError!!,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}
