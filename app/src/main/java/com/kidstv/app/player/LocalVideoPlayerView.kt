package com.kidstv.app.player

import android.net.Uri
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.Flow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.kidstv.app.data.db.VideoEntity
import kotlinx.coroutines.delay
import java.io.File

@OptIn(UnstableApi::class)
@Composable
fun LocalVideoPlayerView(
    filePath: String,
    initialPositionMs: Long = 0L,
    isFullscreen: Boolean,
    onToggleFullscreen: (() -> Unit)?,
    onProgress: (posMs: Long, durationMs: Long) -> Unit,
    onEnded: () -> Unit,
    currentVideoId: Long?,
    title: String?,
    queue: List<VideoEntity>,
    onSelectVideo: (VideoEntity) -> Unit,
    togglePlayRequests: Flow<Unit>?,
    onPlayingChanged: (Boolean) -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    // Callbacks sempre atualizados (antes ficavam presos ao primeiro vídeo tocado)
    val latestOnEnded by rememberUpdatedState(onEnded)
    val latestOnProgress by rememberUpdatedState(onProgress)
    val latestOnPlayingChanged by rememberUpdatedState(onPlayingChanged)

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build()
    }

    LaunchedEffect(filePath, initialPositionMs) {
        val uri = Uri.fromFile(File(filePath))
        exoPlayer.setMediaItem(MediaItem.fromUri(uri))
        exoPlayer.prepare()
        if (initialPositionMs > 0L) {
            exoPlayer.seekTo(initialPositionMs)
        }
        exoPlayer.playWhenReady = true
    }

    var playing by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(initialPositionMs) }
    var durationMs by remember { mutableLongStateOf(0L) }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying || exoPlayer.playWhenReady && exoPlayer.playbackState == Player.STATE_BUFFERING
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                playing = playWhenReady
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    latestOnEnded()
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    val togglePlay: () -> Unit = {
        if (exoPlayer.playbackState == Player.STATE_ENDED) exoPlayer.seekTo(0L)
        exoPlayer.playWhenReady = !exoPlayer.playWhenReady
    }
    LaunchedEffect(togglePlayRequests) {
        togglePlayRequests?.collect { togglePlay() }
    }
    LaunchedEffect(playing) { latestOnPlayingChanged(playing) }

    LaunchedEffect(exoPlayer, filePath) {
        var tick = 0
        while (true) {
            delay(500)
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            if (++tick % 4 == 0 && exoPlayer.isPlaying) {
                latestOnProgress(
                    exoPlayer.currentPosition.coerceAtLeast(0L),
                    exoPlayer.duration.coerceAtLeast(0L)
                )
            }
        }
    }

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    player = exoPlayer
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
            }
        )

        KidPlayerOverlay(
            playing = playing,
            positionMs = positionMs,
            durationMs = durationMs,
            onTogglePlay = togglePlay,
            currentVideoId = currentVideoId,
            title = title,
            queue = queue,
            onSelectVideo = onSelectVideo,
            isFullscreen = isFullscreen,
            onToggleFullscreen = onToggleFullscreen,
            enabled = !compact
        )
    }
}
