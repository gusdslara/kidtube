package com.kidstv.app.ui.components

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.kidstv.app.data.db.DownloadStatus
import com.kidstv.app.data.db.PlaylistWithVideos
import com.kidstv.app.data.db.VideoEntity
import com.kidstv.app.data.youtube.YouTubePlaybackStreams
import com.kidstv.app.data.youtube.YouTubeSearchResult
import com.kidstv.app.data.youtube.YouTubeService
import com.kidstv.app.data.youtube.YouTubeWatchInfo
import com.kidstv.app.player.YouTubeEmbedPlayer
import com.kidstv.app.ui.theme.KidsColors
import com.kidstv.app.util.Formatters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Tempo segurando/apontando antes da prévia começar (evita disparar ao só rolar a lista). */
private const val PREVIEW_HOVER_DELAY_MS = 450L

/** Carrega (com cache no serviço) os dados do vídeo; null enquanto carrega. */
@Composable
private fun rememberWatchInfo(videoId: String, retry: Int = 0): State<Result<YouTubeWatchInfo>?> =
    produceState<Result<YouTubeWatchInfo>?>(initialValue = null, videoId, retry) {
        value = null
        value = try {
            Result.success(YouTubeService.watchInfo(videoId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

/**
 * Player ExoPlayer para streams do YouTube resolvidos pelo NewPipe.
 * [muted] = prévia (sem som, em loop, sem controles); senão, player completo com controles.
 */
@OptIn(UnstableApi::class)
@Composable
fun YouTubeStreamPlayer(
    streams: YouTubePlaybackStreams,
    muted: Boolean,
    modifier: Modifier = Modifier,
    onReady: () -> Unit = {},
    onError: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val latestOnReady by rememberUpdatedState(onReady)
    val latestOnError by rememberUpdatedState(onError)
    val player = remember(context) { ExoPlayer.Builder(context).build() }

    LaunchedEffect(streams, muted) {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(YouTubeService.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
        val factory = ProgressiveMediaSource.Factory(http)
        val video = factory.createMediaSource(MediaItem.fromUri(streams.videoUrl))
        val source = if (!muted && streams.audioUrl != null) {
            MergingMediaSource(video, factory.createMediaSource(MediaItem.fromUri(streams.audioUrl)))
        } else video
        player.volume = if (muted) 0f else 1f
        player.repeatMode = if (muted) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        player.setMediaSource(source)
        player.prepare()
        player.playWhenReady = true
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() = latestOnReady()
            override fun onPlayerError(error: PlaybackException) = latestOnError(error.errorCodeName)
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    AndroidView(
        modifier = modifier.background(Color.Black),
        factory = { ctx ->
            PlayerView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                useController = !muted
                resizeMode = if (muted) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                this.player = player
            }
        },
        update = { view -> if (view.player !== player) view.player = player }
    )
}

/**
 * Miniatura de um resultado do YouTube com prévia estilo YouTube:
 * segurar o dedo (celular), passar o mouse ou focar com o controle (TV) toca o vídeo sem som
 * dentro da própria miniatura. Toque/OK abre a tela "Assistir".
 */
@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
fun YouTubePreviewThumbnail(
    result: YouTubeSearchResult,
    existing: VideoEntity?,
    previewing: Boolean,
    onPreviewChange: (Boolean) -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val haptics = LocalHapticFeedback.current
    val latestOnPreviewChange by rememberUpdatedState(onPreviewChange)

    // Mouse/foco: começa depois de uma pausa curta e para ao sair.
    LaunchedEffect(hovered, focused) {
        if (hovered || focused) {
            delay(PREVIEW_HOVER_DELAY_MS)
            latestOnPreviewChange(true)
        } else if (previewing) {
            latestOnPreviewChange(false)
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .border(
                BorderStroke(if (focused) 3.dp else 0.dp, if (focused) KidsColors.Primary else Color.Transparent),
                RoundedCornerShape(10.dp)
            )
            .hoverable(interaction)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClickLabel = "Assistir",
                onLongClickLabel = "Prévia sem som",
                onClick = onOpen,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onPreviewChange(true)
                }
            )
            .semantics { contentDescription = "Miniatura de ${result.title}. Toque para assistir, segure para prévia." }
    ) {
        AsyncImage(
            model = result.thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        if (previewing) {
            InlinePreview(result.videoId, onClose = { onPreviewChange(false) })
        } else {
            // Dica de que dá para tocar/segurar
            Icon(
                Icons.Rounded.PlayCircle,
                contentDescription = null,
                tint = Color.White.copy(alpha = if (pressed) 1f else 0.85f),
                modifier = Modifier.align(Alignment.Center).size(36.dp)
            )
        }
        if (result.durationSec > 0) {
            Surface(
                color = Color.Black.copy(alpha = 0.75f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
            ) {
                Text(
                    Formatters.formatDuration(result.durationSec * 1000L),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
        if (existing != null) {
            DownloadBadge(existing, Modifier.align(Alignment.BottomEnd).padding(4.dp))
        }
    }
}

@Composable
private fun InlinePreview(videoId: String, onClose: () -> Unit) {
    val info by rememberWatchInfo(videoId)
    var ready by remember(videoId) { mutableStateOf(false) }
    var streamFailed by remember(videoId) { mutableStateOf(false) }
    var embedFailed by remember(videoId) { mutableStateOf(false) }
    var embedPlaying by remember(videoId) { mutableStateOf(false) }
    // O player incorporado mostra título/canal por ~3 s ao começar: a miniatura cobre até sumir.
    LaunchedEffect(embedPlaying) {
        if (embedPlaying) {
            delay(2800)
            ready = true
        }
    }
    val streams = info?.getOrNull()?.preview
    // Vídeos infantis não saem pelo extrator (NewPipe): aí a prévia usa o player oficial incorporado.
    val useEmbed = info != null && (streams == null || streamFailed)

    Box(Modifier.fillMaxSize()) {
        when {
            streams != null && !streamFailed -> YouTubeStreamPlayer(
                streams = streams,
                muted = true,
                onReady = { ready = true },
                onError = { streamFailed = true; ready = false },
                modifier = Modifier.fillMaxSize()
            )

            useEmbed && !embedFailed -> YouTubeEmbedPlayer(
                videoId = videoId,
                preview = true,
                onPlaying = { embedPlaying = true },
                onError = { embedFailed = true },
                modifier = Modifier.fillMaxSize()
            )
        }
        // Mantém a miniatura por cima até o primeiro quadro (sem "piscar" preto)
        AnimatedVisibility(
            visible = !ready,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(220)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(
                    model = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        when {
            embedFailed -> Surface(
                color = Color.Black.copy(alpha = 0.75f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Text(
                    "Prévia indisponível",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            !ready -> LinearProgressIndicator(
                color = KidsColors.Primary,
                trackColor = Color.Transparent,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp)
            )

            else -> Surface(
                color = Color.Black.copy(alpha = 0.7f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.align(Alignment.TopStart).padding(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Icon(Icons.Rounded.VolumeOff, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Prévia", color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        IconButton(
            onClick = onClose,
            modifier = Modifier.align(Alignment.TopEnd).size(44.dp)
        ) {
            Surface(color = Color.Black.copy(alpha = 0.6f), shape = RoundedCornerShape(999.dp)) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Parar prévia",
                    tint = Color.White,
                    modifier = Modifier.padding(4.dp).size(18.dp)
                )
            }
        }
    }
}

/** Situação de um vídeo no catálogo da criança, em texto curto. */
private fun catalogLabel(existing: VideoEntity): String = when {
    existing.isDownloadedYouTube -> "Salvo e baixado"
    existing.downloadStatus == DownloadStatus.QUEUED ||
        existing.downloadStatus == DownloadStatus.DOWNLOADING -> "Salvo • baixando"
    else -> "Salvo (streaming)"
}

private fun isDownloading(v: VideoEntity) =
    v.downloadStatus == DownloadStatus.QUEUED || v.downloadStatus == DownloadStatus.DOWNLOADING

/**
 * Botões "Salvar" e "Baixar" de um vídeo do YouTube. Depois de salvo, mostram a situação
 * (salvo, baixando, baixado) e "Baixar" continua disponível para quem salvou só por streaming.
 */
@Composable
fun YouTubeSaveActions(
    existing: VideoEntity?,
    onSave: () -> Unit,
    onDownload: () -> Unit,
    onDownloadExisting: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        if (existing == null) {
            OutlinedButton(onClick = onSave, modifier = Modifier.weight(1f).height(48.dp)) {
                Icon(Icons.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Salvar", maxLines = 1)
            }
            Button(onClick = onDownload, modifier = Modifier.weight(1f).height(48.dp)) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Baixar", maxLines = 1)
            }
        } else {
            Surface(
                color = KidsColors.Secondary.copy(alpha = 0.14f),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, KidsColors.Secondary.copy(alpha = 0.5f)),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = KidsColors.Secondary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        catalogLabel(existing),
                        color = KidsColors.Secondary,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            when {
                existing.isDownloadedYouTube -> Unit
                isDownloading(existing) -> Box(
                    Modifier.weight(1f).height(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val progress = LocalDownloadProgress.current[existing.id]
                    if (progress != null && progress > 0f) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                            Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = KidsColors.TextSecondary)
                        }
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
                else -> Button(
                    onClick = { onDownloadExisting(existing.id) },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(
                        if (existing.downloadStatus == DownloadStatus.FAILED) Icons.Rounded.Refresh else Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (existing.downloadStatus == DownloadStatus.FAILED) "Tentar baixar" else "Baixar", maxLines = 1)
                }
            }
        }
    }
}

/**
 * Tela "Assistir" dos pais, no jeito do YouTube: player com som no topo, título, botões
 * Salvar/Baixar e a lista "A seguir" (relacionados) para continuar navegando. Cada vídeo
 * aberto vai para uma pilha; Voltar retorna ao anterior e, no primeiro, fecha a tela.
 */
@Composable
fun YouTubeWatchDialog(
    start: YouTubeSearchResult,
    catalogByYoutubeId: Map<String, VideoEntity>,
    playlists: List<PlaylistWithVideos>,
    targetPlaylistId: Long?,
    onTargetPlaylistChange: (Long?) -> Unit,
    onAdd: (YouTubeSearchResult, download: Boolean, playlistId: Long?) -> Unit,
    onDownloadExisting: (Long) -> Unit,
    onActivity: () -> Unit,
    onDismiss: () -> Unit
) {
    val stack = remember(start.videoId) { mutableStateListOf(start) }
    val current = stack.last()
    val goBack: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) else onDismiss() }

    Dialog(
        onDismissRequest = goBack,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BackHandler(onBack = goBack)
        Surface(color = KidsColors.Background, modifier = Modifier.fillMaxSize()) {
            WatchContent(
                result = current,
                canGoBack = stack.size > 1,
                catalogByYoutubeId = catalogByYoutubeId,
                playlists = playlists,
                targetPlaylistId = targetPlaylistId,
                onTargetPlaylistChange = onTargetPlaylistChange,
                onAdd = onAdd,
                onDownloadExisting = onDownloadExisting,
                onOpenRelated = { onActivity(); stack.add(it) },
                onBack = goBack,
                onClose = onDismiss
            )
        }
    }
}

@Composable
private fun WatchContent(
    result: YouTubeSearchResult,
    canGoBack: Boolean,
    catalogByYoutubeId: Map<String, VideoEntity>,
    playlists: List<PlaylistWithVideos>,
    targetPlaylistId: Long?,
    onTargetPlaylistChange: (Long?) -> Unit,
    onAdd: (YouTubeSearchResult, download: Boolean, playlistId: Long?) -> Unit,
    onDownloadExisting: (Long) -> Unit,
    onOpenRelated: (YouTubeSearchResult) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit
) {
    var retry by remember(result.videoId) { mutableIntStateOf(0) }
    val info by rememberWatchInfo(result.videoId, retry)
    val loaded = info?.getOrNull()
    var playerError by remember(result.videoId, retry) { mutableStateOf<String?>(null) }
    var embedError by remember(result.videoId) { mutableStateOf<Int?>(null) }
    // Sem dados do extrator (vídeos infantis): "A seguir" vira uma busca pelo canal/título.
    val fallbackRelated by produceState<List<YouTubeSearchResult>>(emptyList(), result.videoId, info?.isFailure) {
        value = emptyList()
        if (info?.isFailure == true) {
            value = runCatching { YouTubeService.search(result.channel ?: result.title).results }
                .getOrDefault(emptyList())
                .filter { it.videoId != result.videoId }
        }
    }
    var previewingId by remember(result.videoId) { mutableStateOf<String?>(null) }
    var descExpanded by remember(result.videoId) { mutableStateOf(false) }
    val listState = rememberLazyListState()
    LaunchedEffect(result.videoId) { listState.scrollToItem(0) }
    val existing = catalogByYoutubeId[result.videoId]

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        // Barra superior
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    if (canGoBack) Icons.AutoMirrored.Rounded.ArrowBack else Icons.Rounded.Close,
                    contentDescription = if (canGoBack) "Voltar ao vídeo anterior" else "Fechar e voltar à busca"
                )
            }
            Text(
                "Conferir vídeo",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            if (canGoBack) {
                TextButton(onClick = onClose) { Text("Voltar à busca") }
            }
        }

        // Player (fixo no topo, como no YouTube)
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color.Black)
        ) {
            val streams = loaded?.playback
            when {
                // 1º: o player oficial incorporado, o mesmo do streaming da criança
                embedError == null -> YouTubeEmbedPlayer(
                    videoId = result.videoId,
                    preview = false,
                    onError = { embedError = it },
                    modifier = Modifier.fillMaxSize()
                )

                // Incorporação bloqueada: toca pelo stream direto para os pais conferirem mesmo assim
                streams != null && playerError == null -> YouTubeStreamPlayer(
                    streams = streams,
                    muted = false,
                    onError = { playerError = it },
                    modifier = Modifier.fillMaxSize()
                )

                info == null -> {
                    AsyncImage(
                        model = result.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                }

                else -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxSize().padding(16.dp)
                ) {
                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = KidsColors.Warning, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Não deu para tocar este vídeo aqui (código ${embedError}).",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { embedError = null; retry++ }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Tentar de novo", color = Color.White)
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "head") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        loaded?.title?.takeIf { it.isNotBlank() } ?: result.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildList {
                        add(loaded?.channel ?: result.channel ?: "YouTube")
                        val views = loaded?.viewCount ?: result.viewCount
                        if (views > 0) add("${Formatters.compactCount(views)} visualizações")
                        loaded?.uploadDate?.takeIf { it.isNotBlank() }?.let { add(it) }
                    }.joinToString(" • ")
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = KidsColors.TextSecondary)
                }
            }

            item(key = "actions") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (embedError == 101 || embedError == 150 || embedError == 153) {
                        Surface(
                            color = KidsColors.Warning.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, KidsColors.Warning.copy(alpha = 0.5f))
                        ) {
                            Text(
                                "O dono deste vídeo não deixa ele tocar fora do YouTube. Por streaming, a criança verá erro; " +
                                    "use \"Baixar\" para ela assistir no app.",
                                style = MaterialTheme.typography.bodySmall,
                                color = KidsColors.TextPrimary,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    YouTubeSaveActions(
                        existing = existing,
                        onSave = { onAdd(result, false, targetPlaylistId) },
                        onDownload = { onAdd(result, true, targetPlaylistId) },
                        onDownloadExisting = onDownloadExisting,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (existing == null && playlists.isNotEmpty()) {
                        PlaylistTargetPicker(playlists, targetPlaylistId, onTargetPlaylistChange)
                    }
                    if (existing?.downloadStatus == DownloadStatus.FAILED && existing.downloadError != null) {
                        Text(existing.downloadError, style = MaterialTheme.typography.bodySmall, color = KidsColors.Warning)
                    }
                }
            }

            val description = loaded?.description.orEmpty()
            if (description.isNotBlank()) {
                item(key = "desc") {
                    Surface(
                        color = KidsColors.Surface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().clickable { descExpanded = !descExpanded }
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                description,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = if (descExpanded) Int.MAX_VALUE else 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                if (descExpanded) "Mostrar menos" else "Mostrar mais",
                                style = MaterialTheme.typography.labelMedium,
                                color = KidsColors.Primary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
            }

            val related = loaded?.related?.takeIf { it.isNotEmpty() } ?: fallbackRelated
            if (related.isNotEmpty()) {
                item(key = "next-title") {
                    Text(if (loaded != null) "A seguir" else "Mais de ${result.channel ?: "vídeos parecidos"}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
                }
                items(related, key = { "rel-" + it.videoId }) { rel ->
                    RelatedRow(
                        result = rel,
                        existing = catalogByYoutubeId[rel.videoId],
                        previewing = previewingId == rel.videoId,
                        onPreviewChange = { on ->
                            previewingId = if (on) rel.videoId else previewingId.takeIf { it != rel.videoId }
                        },
                        onOpen = { onOpenRelated(rel) },
                        onSave = { onAdd(rel, false, targetPlaylistId) },
                        onDownload = { onAdd(rel, true, targetPlaylistId) },
                        onDownloadExisting = onDownloadExisting
                    )
                }
            } else if (info == null || info?.isFailure == true) {
                item(key = "loading-rel") {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(28.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistTargetPicker(
    playlists: List<PlaylistWithVideos>,
    targetPlaylistId: Long?,
    onChange: (Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    var open by remember { mutableStateOf(false) }
    val name = playlists.firstOrNull { it.playlist.id == targetPlaylistId }?.playlist?.name
    Box(modifier) {
        TextButton(onClick = { open = true }, contentPadding = PaddingValues(horizontal = 4.dp)) {
            Text(
                if (name != null) "Vai para o canal: $name (trocar)" else "Vai para: só o Início (escolher canal)",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Só no Início (sem canal)") }, onClick = { onChange(null); open = false })
            playlists.forEach { pwv ->
                DropdownMenuItem(
                    text = { Text("Canal ${pwv.playlist.channelNumber} • ${pwv.playlist.name}") },
                    onClick = { onChange(pwv.playlist.id); open = false }
                )
            }
        }
    }
}

@Composable
private fun RelatedRow(
    result: YouTubeSearchResult,
    existing: VideoEntity?,
    previewing: Boolean,
    onPreviewChange: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onSave: () -> Unit,
    onDownload: () -> Unit,
    onDownloadExisting: (Long) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        YouTubePreviewThumbnail(
            result = result,
            existing = existing,
            previewing = previewing,
            onPreviewChange = onPreviewChange,
            onOpen = onOpen,
            modifier = Modifier.width(160.dp).aspectRatio(16f / 9f)
        )
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                result.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable(onClick = onOpen)
            )
            Text(
                result.channel ?: "YouTube",
                style = MaterialTheme.typography.bodySmall,
                color = KidsColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            QuickSaveRow(existing, onSave, onDownload, onDownloadExisting)
        }
    }
}

/** Ações compactas (ícones) para listas: salvar e baixar sem abrir o vídeo. */
@Composable
fun QuickSaveRow(
    existing: VideoEntity?,
    onSave: () -> Unit,
    onDownload: () -> Unit,
    onDownloadExisting: (Long) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (existing == null) {
            IconButton(onClick = onSave, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Rounded.PlaylistAdd, contentDescription = "Salvar para a criança", tint = KidsColors.Primary)
            }
            IconButton(onClick = onDownload, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Rounded.Download, contentDescription = "Salvar e baixar", tint = KidsColors.Primary)
            }
        } else {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = KidsColors.Secondary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(catalogLabel(existing), style = MaterialTheme.typography.labelSmall, color = KidsColors.Secondary)
            if (!existing.isDownloadedYouTube && !isDownloading(existing)) {
                IconButton(onClick = { onDownloadExisting(existing.id) }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Rounded.Download, contentDescription = "Baixar agora", tint = KidsColors.Primary)
                }
            }
        }
    }
}
