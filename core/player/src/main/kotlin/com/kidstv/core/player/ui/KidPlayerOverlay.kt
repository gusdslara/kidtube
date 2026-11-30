package com.kidstv.core.player.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kidstv.core.designsystem.KidsColors
import com.kidstv.core.model.Video
import com.kidstv.core.ui.VideoThumbnail
import kotlinx.coroutines.delay

/** Tempo sem mexer até os controles sumirem enquanto o vídeo toca. */
private const val AUTO_HIDE_MS = 3000L

/**
 * Controles do player da criança, no jeito do YouTube Kids:
 * - escondidos enquanto toca; um toque mostra, outro toque (ou 3 s parado) esconde;
 * - só o botão grande de pausar/tocar no centro (sem voltar, avançar ou barra de busca);
 * - uma linha fina, só de leitura, mostra quanto do episódio já passou e "Episódio X de N";
 * - pausado: fundo escuro e a fila/playlist para escolher outro vídeo, até voltar a tocar.
 */
@Composable
fun KidPlayerOverlay(
    playing: Boolean,
    positionMs: Long,
    durationMs: Long,
    onTogglePlay: () -> Unit,
    currentVideoId: Long?,
    title: String?,
    queue: List<Video>,
    onSelectVideo: (Video) -> Unit,
    isFullscreen: Boolean,
    onToggleFullscreen: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** Falso no mini-player: só a linha de progresso, sem toques. */
    enabled: Boolean = true
) {
    if (!enabled) {
        Box(modifier.fillMaxSize()) {
            ProgressLine(
                fraction = fractionOf(positionMs, durationMs),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp)
            )
        }
        return
    }
    var visible by remember { mutableStateOf(false) }
    // Cada interação reinicia o tempo para esconder
    var poke by remember { mutableIntStateOf(0) }
    fun showAndPoke() {
        visible = true
        poke++
    }

    LaunchedEffect(visible, playing, poke) {
        if (visible && playing) {
            delay(AUTO_HIDE_MS)
            visible = false
        }
    }
    // Pausou (inclusive pelo fone/controle): mostra a fila
    LaunchedEffect(playing) { if (!playing) visible = true }

    val showControls = visible || !playing
    val episodeIndex = queue.indexOfFirst { it.id == currentVideoId }
    val toggleInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(interactionSource = toggleInteraction, indication = null) {
                if (showControls && playing) visible = false else showAndPoke()
            }
            // Controle remoto/teclado: OK pausa/toca, qualquer direção mostra os controles
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.nativeKeyEvent.keyCode) {
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER,
                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, AndroidKeyEvent.KEYCODE_SPACE -> {
                        if (!showControls) {
                            showAndPoke()
                            onTogglePlay()
                            true
                        } else {
                            poke++
                            false
                        }
                    }

                    AndroidKeyEvent.KEYCODE_DPAD_UP, AndroidKeyEvent.KEYCODE_DPAD_DOWN,
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                        val wasHidden = !showControls
                        showAndPoke()
                        wasHidden
                    }

                    else -> false
                }
            }
            .focusable()
    ) {
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            // Player pequeno (celular em pé): a fila já aparece embaixo do player, então
            // a pausa mostra só o botão central; com espaço, mostra a fila por cima.
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val showQueue = !playing && queue.size > 1 && maxHeight >= 300.dp
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            if (playing) {
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.55f),
                                    0.3f to Color.Transparent,
                                    0.7f to Color.Transparent,
                                    1f to Color.Black.copy(alpha = 0.6f)
                                )
                            } else {
                                // Pausado cobre também o painel "mais vídeos" do YouTube
                                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.78f), Color.Black.copy(alpha = 0.9f)))
                            }
                        )
                ) {
                    // Topo (como no YouTube Kids): em tela cheia, seta para voltar + título
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .padding(
                                start = if (isFullscreen && onToggleFullscreen != null) 4.dp else 14.dp,
                                end = 14.dp,
                                top = if (isFullscreen) 8.dp else 6.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isFullscreen && onToggleFullscreen != null) {
                            IconButton(
                                onClick = {
                                    poke++
                                    onToggleFullscreen()
                                },
                                modifier = Modifier.size(48.dp),
                                colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White)
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Sair da tela cheia", modifier = Modifier.size(32.dp))
                            }
                        }
                        if (!title.isNullOrBlank()) {
                            Text(
                                text = title,
                                color = Color.White,
                                style = if (isFullscreen) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // Centro: só pausar/tocar
                    PlayPauseButton(
                        playing = playing,
                        large = isFullscreen,
                        onClick = {
                            poke++
                            onTogglePlay()
                        },
                        modifier = Modifier.align(if (showQueue) BiasCenterHigh else Alignment.Center)
                    )

                    // Base: progresso só de leitura + fila quando pausado
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                    ) {
                        if (showQueue) {
                            QueueStrip(
                                queue = queue,
                                currentIndex = episodeIndex,
                                onSelectVideo = onSelectVideo
                            )
                        }
                        EpisodeProgress(
                            positionMs = positionMs,
                            durationMs = durationMs,
                            episodeIndex = episodeIndex,
                            episodeCount = queue.size,
                            isFullscreen = isFullscreen,
                            onToggleFullscreen = onToggleFullscreen?.let { toggle ->
                                {
                                    poke++
                                    toggle()
                                }
                            }
                        )
                    }
                }
            }
        }

        // Escondido: só a linha fininha de progresso na base, como no YouTube Kids
        if (!showControls) {
            ProgressLine(
                fraction = fractionOf(positionMs, durationMs),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }
    }
}

private val BiasCenterHigh = androidx.compose.ui.BiasAlignment(0f, -0.35f)

private fun fractionOf(pos: Long, dur: Long): Float =
    if (dur <= 0L) 0f else (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)

@Composable
private fun PlayPauseButton(playing: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, large: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier = modifier
            .size(if (large) 92.dp else 76.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .border(BorderStroke(if (focused) 3.dp else 0.dp, if (focused) KidsColors.Primary else Color.Transparent), CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = if (playing) "Pausar" else "Tocar",
            tint = Color.White,
            modifier = Modifier.size(if (large) 64.dp else 52.dp)
        )
    }
}

@Composable
private fun EpisodeProgress(
    positionMs: Long,
    durationMs: Long,
    episodeIndex: Int,
    episodeCount: Int,
    isFullscreen: Boolean,
    onToggleFullscreen: (() -> Unit)?
) {
    // Base (como no YouTube Kids): "Episódio X de N" à esquerda, tela cheia à direita,
    // e a barra só de leitura embaixo
    Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, bottom = if (isFullscreen) 14.dp else 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (episodeCount > 1 && episodeIndex >= 0) "Episódio ${episodeIndex + 1} de $episodeCount" else "",
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            if (onToggleFullscreen != null) {
                IconButton(
                    onClick = onToggleFullscreen,
                    modifier = Modifier.size(48.dp),
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White)
                ) {
                    Icon(
                        imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        contentDescription = if (isFullscreen) "Sair da tela cheia" else "Tela cheia",
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
        ProgressLine(
            fraction = fractionOf(positionMs, durationMs),
            modifier = Modifier
                .padding(end = 8.dp)
                .fillMaxWidth()
                .height(if (isFullscreen) 6.dp else 5.dp)
                .clip(RoundedCornerShape(50))
        )
    }
}

/** Barra só de leitura (sem arrastar): quanto do episódio já foi visto. */
@Composable
private fun ProgressLine(fraction: Float, modifier: Modifier = Modifier) {
    Box(modifier.background(Color.White.copy(alpha = 0.3f))) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .fillMaxHeight()
                .background(KidsColors.Primary)
        )
    }
}

@Composable
private fun QueueStrip(queue: List<Video>, currentIndex: Int, onSelectVideo: (Video) -> Unit) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex).coerceAtLeast(0))
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = "Escolha outro vídeo",
            color = Color.White.copy(alpha = 0.85f),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(start = 14.dp, bottom = 6.dp)
        )
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(queue, key = { _, v -> v.id }) { index, video ->
                QueueItem(
                    video = video,
                    number = index + 1,
                    isCurrent = index == currentIndex,
                    onClick = { onSelectVideo(video) }
                )
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun QueueItem(video: Video, number: Int, isCurrent: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val borderColor = when {
        focused -> KidsColors.Primary
        isCurrent -> Color.White
        else -> Color.Transparent
    }
    Column(
        modifier = Modifier
            .width(132.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .border(BorderStroke(2.dp, borderColor), RoundedCornerShape(10.dp))
        ) {
            VideoThumbnail(video = video, showLabel = false, modifier = Modifier.fillMaxSize())
            Surface(
                color = if (isCurrent) KidsColors.Primary else Color.Black.copy(alpha = 0.7f),
                shape = RoundedCornerShape(bottomEnd = 8.dp),
                modifier = Modifier.align(Alignment.TopStart)
            ) {
                Text(
                    text = if (isCurrent) "Agora" else "$number",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
        }
        Text(
            text = video.title,
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}
