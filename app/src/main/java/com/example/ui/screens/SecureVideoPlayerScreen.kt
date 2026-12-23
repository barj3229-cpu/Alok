package com.example.ui.screens

import android.media.MediaPlayer
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.local.VaultFileEntity
import com.example.security.EncryptedMediaDataSource
import com.example.ui.components.SecurityBadge
import com.example.ui.theme.ThreatRed
import com.example.ui.util.FormattingUtils
import kotlinx.coroutines.delay

/**
 * Plays AES-256-GCM encrypted videos directly from memory via [EncryptedMediaDataSource]
 * without writing any unencrypted video file to device storage.
 */
@Composable
fun SecureVideoPlayerScreen(
    video: VaultFileEntity,
    openVideoSource: (VaultFileEntity) -> Result<EncryptedMediaDataSource>,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var dataSource by remember { mutableStateOf<EncryptedMediaDataSource?>(null) }
    var isPrepared by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableIntStateOf(0) }
    var durationMs by remember { mutableIntStateOf(video.durationMs.toInt()) }
    var fullScreen by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isPlaying, isPrepared) {
        while (isPlaying && isPrepared) {
            runCatching { positionMs = mediaPlayer?.currentPosition ?: positionMs }
            delay(400L)
        }
    }

    DisposableEffect(video.id) {
        onDispose {
            runCatching {
                mediaPlayer?.stop()
                mediaPlayer?.release()
            }
            mediaPlayer = null
            runCatching { dataSource?.close() }
            dataSource = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            if (mediaPlayer != null) {
                                runCatching { mediaPlayer?.setDisplay(holder) }
                                return
                            }
                            val srcRes = openVideoSource(video)
                            srcRes.onSuccess { src ->
                                dataSource = src
                                runCatching {
                                    val player = MediaPlayer().apply {
                                        setDataSource(src)
                                        setDisplay(holder)
                                        setOnPreparedListener { mp ->
                                            durationMs = mp.duration.coerceAtLeast(1)
                                            isPrepared = true
                                            mp.start()
                                            isPlaying = true
                                        }
                                        setOnCompletionListener { isPlaying = false }
                                        setOnErrorListener { _, what, extra ->
                                            errorMsg = "Playback error ($what/$extra)"
                                            true
                                        }
                                        prepareAsync()
                                    }
                                    mediaPlayer = player
                                }.onFailure {
                                    errorMsg = it.localizedMessage ?: "Unable to initialize encrypted player."
                                }
                            }.onFailure {
                                errorMsg = it.localizedMessage ?: "Failed to decrypt video stream."
                            }
                        }

                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            runCatching { mediaPlayer?.setDisplay(null) }
                        }
                    })
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (!isPrepared && errorMsg == null) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.primary)
        }
        errorMsg?.let { msg ->
            Text(msg, color = ThreatRed, modifier = Modifier.align(Alignment.Center).padding(24.dp))
        }

        // Top bar
        if (!fullScreen) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(video.name, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                SecurityBadge(label = "IN-MEMORY STREAM")
                Spacer(Modifier.width(8.dp))
            }
        }

        // Controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.72f))
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Slider(
                value = if (durationMs > 0) positionMs.toFloat() / durationMs.toFloat() else 0f,
                onValueChange = { frac ->
                    val target = (frac * durationMs).toInt()
                    positionMs = target
                    runCatching { mediaPlayer?.seekTo(target) }
                },
                enabled = isPrepared
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(FormattingUtils.formatDuration(positionMs.toLong()), color = Color.White, style = MaterialTheme.typography.labelSmall)
                IconButton(
                    onClick = {
                        val mp = mediaPlayer ?: return@IconButton
                        if (isPlaying) { mp.pause(); isPlaying = false }
                        else { mp.start(); isPlaying = true }
                    },
                    enabled = isPrepared
                ) {
                    Icon(
                        if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(FormattingUtils.formatDuration(durationMs.toLong()), color = Color.White, style = MaterialTheme.typography.labelSmall)
                    IconButton(onClick = { fullScreen = !fullScreen }) {
                        Icon(
                            if (fullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            contentDescription = "Toggle fullscreen",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}
