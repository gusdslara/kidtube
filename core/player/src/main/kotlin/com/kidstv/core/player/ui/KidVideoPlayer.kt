package com.kidstv.core.player.ui

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.kidstv.core.designsystem.KidsColors
import com.kidstv.core.model.Video
import com.kidstv.core.player.NowPlaying
import com.kidstv.core.player.PlayerState
import com.kidstv.core.player.embed.EmbedSurface
import com.kidstv.core.ui.VideoThumbnail
import kotlinx.coroutines.delay

/** What the child can do with the player. */
data class PlayerActions(
    val onTogglePlay: () -> Unit,
    val onRetry: () -> Unit,
    val onNext: () -> Unit,
    val onSelectVideo: (Video) -> Unit,
    val onToggleFullscreen: (() -> Unit)? = null
)

/**
 * The kid player: our ExoPlayer (or, for videos only YouTube's embed can play, the embed) on screen plus the YouTube Kids-style controls (big pause,
 * read-only progress, "Episode X of N", queue while paused). Every screen that shows the
 * current video uses this with the same [player], so moving between them never reloads it.
 */
@Composable
fun KidVideoPlayer(
    player: Player,
    state: PlayerState,
    nowPlaying: NowPlaying,
    actions: PlayerActions,
    isFullscreen: Boolean,
    modifier: Modifier = Modifier,
    /** False when the screen shows its own title (TV OSD). */
    showTitle: Boolean = true,
    /** Mini-player: no touch controls, only the progress line. */
    compact: Boolean = false,
    /** On the TV nobody taps the error buttons: an unavailable video skips by itself. */
    autoSkipOnError: Boolean = false
) {
    val video = nowPlaying.video
    val latestNext by rememberUpdatedState(actions.onNext)
    LaunchedEffect(state.error, autoSkipOnError) {
        if (autoSkipOnError && state.error != null) {
            delay(4_000)
            latestNext()
        }
    }

    Box(modifier.background(Color.Black)) {
        if (state.embedded && state.videoId == video.id) {
            EmbedSurface(Modifier.fillMaxSize())
        } else {
            PlayerSurface(player, Modifier.fillMaxSize())
        }

        when {
            state.phase == PlayerState.Phase.RESOLVING && state.videoId == video.id -> {
                VideoThumbnail(video = video, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            }

            state.error != null -> PlayerErrorPanel(
                message = state.error.message,
                autoSkip = autoSkipOnError,
                onRetry = actions.onRetry.takeUnless { state.error.unavailable },
                onNext = actions.onNext,
                compact = compact
            )

            else -> {
                if (state.phase == PlayerState.Phase.BUFFERING && !compact) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center).size(40.dp))
                }
                KidPlayerOverlay(
                    playing = state.playWhenReady && state.phase != PlayerState.Phase.ENDED,
                    positionMs = state.positionMs,
                    durationMs = state.durationMs.takeIf { it > 0 } ?: video.durationMs,
                    onTogglePlay = actions.onTogglePlay,
                    currentVideoId = video.id,
                    title = video.title.takeIf { showTitle },
                    queue = nowPlaying.queue,
                    onSelectVideo = actions.onSelectVideo,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = actions.onToggleFullscreen,
                    enabled = !compact
                )
            }
        }
    }
}

/** ExoPlayer's surface. Several screens may attach to the same player; the newest one wins. */
@OptIn(UnstableApi::class)
@Composable
fun PlayerSurface(player: Player, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                isFocusable = false
                this.player = player
            }
        },
        update = { view -> if (view.player !== player) view.player = player },
        onRelease = { view -> view.player = null }
    )
}

@Composable
private fun PlayerErrorPanel(message: String, autoSkip: Boolean, onRetry: (() -> Unit)?, onNext: () -> Unit, compact: Boolean) {
    Box(
        modifier = Modifier.fillMaxSize().background(Color(0xE60B0F17)).padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = KidsColors.Warning, modifier = Modifier.size(36.dp))
            if (compact) return@Column
            Spacer(Modifier.height(8.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = Color.White, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            if (autoSkip) {
                Text("Indo para o próximo vídeo...", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onRetry != null) OutlinedButton(onClick = onRetry) { Text("Tentar de novo", color = Color.White) }
                    Button(onClick = onNext) { Text("Próximo") }
                }
            }
        }
    }
}
