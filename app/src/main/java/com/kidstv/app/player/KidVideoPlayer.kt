package com.kidstv.app.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kidstv.app.data.db.VideoEntity
import com.kidstv.app.data.db.VideoSourceType
import kotlinx.coroutines.flow.Flow

/**
 * Escolhe o player certo para o vídeo: se existe arquivo no aparelho (vídeo local ou
 * YouTube já baixado), toca o arquivo; senão, faz streaming pelo player do YouTube.
 * Os dois usam os mesmos controles infantis ([KidPlayerOverlay]); [kidLockActive] fica
 * só por compatibilidade, já que a criança nunca vê os controles do YouTube.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun KidVideoPlayer(
    video: VideoEntity,
    initialPositionMs: Long,
    kidLockActive: Boolean,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onNextVideo: () -> Unit,
    onProgress: (Long, Long) -> Unit,
    onEnded: () -> Unit,
    modifier: Modifier = Modifier,
    /** Fila/playlist atual: aparece ao pausar e dá o "Episódio X de N". */
    queue: List<VideoEntity> = emptyList(),
    onSelectVideo: (VideoEntity) -> Unit = {},
    /** Falso quando a tela já tem seu próprio título (OSD da TV). */
    showTitle: Boolean = true,
    showFullscreenButton: Boolean = true,
    /** Pedidos de tocar/pausar vindos de fora (mini-player, controle da TV no celular). */
    togglePlayRequests: Flow<Unit>? = null,
    onPlayingChanged: (Boolean) -> Unit = {},
    /** Mini-player: sem controles na tela (só a linha de progresso). */
    compact: Boolean = false,
    /** Na TV ninguém aperta os botões do erro: vídeo bloqueado pula sozinho para o próximo. */
    autoSkipOnError: Boolean = false
) {
    val title = video.title.takeIf { showTitle }
    val fullscreenAction = onToggleFullscreen.takeIf { showFullscreenButton }
    val localFile = remember(video.id, video.localFilePath, video.downloadStatus) { video.playableLocalFile() }
    when {
        localFile != null -> LocalVideoPlayerView(
            filePath = localFile,
            initialPositionMs = initialPositionMs,
            isFullscreen = isFullscreen,
            onToggleFullscreen = fullscreenAction,
            onProgress = onProgress,
            onEnded = onEnded,
            currentVideoId = video.id,
            title = title,
            queue = queue,
            onSelectVideo = onSelectVideo,
            togglePlayRequests = togglePlayRequests,
            onPlayingChanged = onPlayingChanged,
            compact = compact,
            modifier = modifier
        )

        video.sourceType == VideoSourceType.YOUTUBE && !video.youtubeId.isNullOrBlank() -> YouTubePlayerView(
            youtubeId = video.youtubeId,
            initialPositionMs = initialPositionMs,
            isFullscreen = isFullscreen,
            onToggleFullscreen = fullscreenAction,
            onNextVideo = onNextVideo,
            onProgress = onProgress,
            onEnded = onEnded,
            currentVideoId = video.id,
            title = title,
            queue = queue,
            onSelectVideo = onSelectVideo,
            togglePlayRequests = togglePlayRequests,
            onPlayingChanged = onPlayingChanged,
            compact = compact,
            autoSkipOnError = autoSkipOnError,
            modifier = modifier
        )

        else -> Box(modifier = modifier.background(Color.Black), contentAlignment = Alignment.Center) {
            Text(
                "Arquivo do vídeo não encontrado no aparelho.",
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(16.dp)
            )
        }
    }
}
