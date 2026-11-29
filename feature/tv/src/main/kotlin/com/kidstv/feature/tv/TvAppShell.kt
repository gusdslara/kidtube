package com.kidstv.feature.tv

import android.app.Activity
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.kidstv.core.common.DeviceInfo
import com.kidstv.core.common.Formatters
import com.kidstv.core.common.isDeviceOwner
import com.kidstv.core.designsystem.KidTubeLogo
import com.kidstv.core.designsystem.KidsColors
import com.kidstv.core.model.Channel
import com.kidstv.core.model.ParentInsights
import com.kidstv.core.model.StorageSnapshot
import com.kidstv.core.model.VideoSourceType
import com.kidstv.core.player.ui.KidVideoPlayer
import com.kidstv.core.player.ui.PlayerViewModel
import com.kidstv.core.ui.AddVideoDialog
import com.kidstv.core.ui.CableTvGuideContent
import com.kidstv.core.ui.ChannelEditorDialog
import com.kidstv.core.ui.ChannelLogoBadge
import com.kidstv.core.ui.ChannelNumberJumpDialog
import com.kidstv.core.ui.FeedVideoCard
import com.kidstv.core.ui.HorizontalVideoCard
import com.kidstv.core.ui.LocalDownloadProgress
import com.kidstv.core.ui.PinDialog
import com.kidstv.core.ui.RatingButtons
import com.kidstv.core.ui.StorageStatusCard
import com.kidstv.core.ui.formatChannelNumber
import com.kidstv.feature.home.HomeViewModel
import com.kidstv.feature.parents.ParentInsightsPanel
import com.kidstv.feature.parents.ParentsViewModel
import com.kidstv.feature.parents.ProvideYouTubeLoader
import com.kidstv.feature.parents.YouTubeSearchPanel
import com.kidstv.feature.parents.YouTubeSearchUiState
import com.kidstv.feature.parents.YouTubeSearchViewModel
import com.kidstv.feature.remote.TvPanelViewModel
import com.kidstv.feature.remote.TvQrSessionState
import kotlinx.coroutines.delay

private enum class TvSection(val label: String) {
    CHANNELS("Modo TV (Canais)"),
    FEED("Início"),
    SEARCH("Buscar"),
    PLAYLISTS("Playlists"),
    HISTORY("Histórico"),
    YT_SEARCH("Buscar no YouTube"),
    INSIGHTS("Gostos da criança"),
    QR_SETUP("Configurar c/ Celular"),
    PARENTS("Trava e Pais");

    /** Seções que só abrem com a senha dos pais. */
    val parentOnly: Boolean get() = this == YT_SEARCH || this == INSIGHTS || this == QR_SETUP || this == PARENTS
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvAppShell(
    onPickLocalVideos: (customTitle: String?, playlistId: Long?) -> Unit,
    home: HomeViewModel = hiltViewModel(),
    parents: ParentsViewModel = hiltViewModel(),
    searchVm: YouTubeSearchViewModel = hiltViewModel(),
    playerVm: PlayerViewModel = hiltViewModel(),
    tvPanel: TvPanelViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val activity = context as? Activity

    val parental by parents.parentalState.collectAsState()
    val videos by home.filteredVideos.collectAsState()
    val allVideos by home.allVideos.collectAsState()
    val playlists by home.playlists.collectAsState()
    val history by home.history.collectAsState()
    val storage by parents.storageSnapshot.collectAsState()
    val currentVideo by playerVm.currentVideo.collectAsState()
    val activeChannelId by playerVm.activeChannelId.collectAsState()
    val nowPlaying by playerVm.nowPlaying.collectAsState()
    val playerState by playerVm.state.collectAsState()
    val initialSeekPos = nowPlaying?.startPositionMs ?: 0L
    val activeQueue by playerVm.activeQueue.collectAsState()
    val searchQuery by home.searchQuery.collectAsState()
    val qrState by tvPanel.tvQrState.collectAsState()
    val feedback by home.feedbackMessage.collectAsState()
    val parentUnlocked by parents.parentUnlocked.collectAsState()
    val stats by home.stats.collectAsState()
    val insights by parents.insights.collectAsState()
    val ytSearch by searchVm.state.collectAsState()
    val downloadProgress by home.downloadProgress.collectAsState()
    val recommendedVideos by home.recommendedVideos.collectAsState()
    val canManage = parentUnlocked
    var showParentPinDialog by remember { mutableStateOf(false) }

    var currentSection by remember { mutableStateOf(TvSection.CHANNELS) }
    var showBottomQueue by remember { mutableStateOf(true) }
    var showSetupPinDialog by remember { mutableStateOf(false) }
    var showUnlockDialog by remember { mutableStateOf(false) }
    var pendingSectionAfterUnlock by remember { mutableStateOf<TvSection?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showCreateChannelDialog by remember { mutableStateOf(false) }
    var editingChannel by remember { mutableStateOf<Channel?>(null) }
    var showDialpadDialog by remember { mutableStateOf(false) }
    var typedChannelDigits by remember { mutableStateOf("") }

    val activeChannel = playlists.firstOrNull { it.channel.id == activeChannelId }
    val catalogByYtId = remember(allVideos) {
        allVideos.filter { !it.youtubeId.isNullOrBlank() }.associateBy { it.youtubeId!! }
    }

    // Sessão dos pais expirou: sai das seções protegidas
    LaunchedEffect(parentUnlocked) {
        if (!parentUnlocked && currentSection.parentOnly) currentSection = TvSection.CHANNELS
    }

    LaunchedEffect(currentSection) {
        if (currentSection == TvSection.QR_SETUP) {
            tvPanel.startTvQrServer()
        }
        if (currentSection.parentOnly) parents.touchParentSession()
    }

    // Auto-tune after typing channel digits on TV remote
    LaunchedEffect(typedChannelDigits) {
        if (typedChannelDigits.isNotEmpty()) {
            delay(1100)
            val num = typedChannelDigits.toIntOrNull()
            typedChannelDigits = ""
            if (num != null && num > 0) {
                playerVm.tuneChannelByNumber(num)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { tvPanel.stopTvQrServer() }
    }

    BackHandler(enabled = currentVideo != null || parental.isKidLockActive) {
        when {
            currentVideo != null -> playerVm.closePlayer()
            parental.isKidLockActive -> showUnlockDialog = true
        }
    }

    val remoteKeyModifier = Modifier.onPreviewKeyEvent { keyEvent ->
        if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val native = keyEvent.nativeKeyEvent
        when (native.keyCode) {
            AndroidKeyEvent.KEYCODE_CHANNEL_UP -> {
                playerVm.nextChannel()
                true
            }

            AndroidKeyEvent.KEYCODE_CHANNEL_DOWN -> {
                playerVm.previousChannel()
                true
            }

            in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9 -> {
                val digit = (native.keyCode - AndroidKeyEvent.KEYCODE_0).toString()
                if (typedChannelDigits.length < 3) typedChannelDigits += digit
                true
            }

            in AndroidKeyEvent.KEYCODE_NUMPAD_0..AndroidKeyEvent.KEYCODE_NUMPAD_9 -> {
                val digit = (native.keyCode - AndroidKeyEvent.KEYCODE_NUMPAD_0).toString()
                if (typedChannelDigits.length < 3) typedChannelDigits += digit
                true
            }

            else -> false
        }
    }

    CompositionLocalProvider(LocalDownloadProgress provides downloadProgress) {
        Box(modifier = Modifier.fillMaxSize().then(remoteKeyModifier)) {
            // TV Fullscreen Player + Cable TV OSD + Bottom Horizontal Programming Strip
            if (currentVideo != null) {
                val video = currentVideo!!
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                    nowPlaying?.let { np ->
                        KidVideoPlayer(
                            player = playerVm.player,
                            state = playerState,
                            nowPlaying = np,
                            actions = playerVm.actions(onToggleFullscreen = { showBottomQueue = !showBottomQueue }),
                            isFullscreen = true,
                            modifier = Modifier.fillMaxSize(),
                            showTitle = false
                        )
                    }

                    // Top Cable TV OSD Bar
                    Surface(
                        color = Color.Black.copy(alpha = 0.72f),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                if (activeChannel != null) {
                                    ChannelLogoBadge(
                                        channelNumber = activeChannel.channel.channelNumber,
                                        iconKey = activeChannel.channel.iconKey,
                                        colorHex = activeChannel.channel.colorHex,
                                        size = 44.dp
                                    )
                                }
                                Column {
                                    Text(
                                        text = if (activeChannel != null) {
                                            "CH ${formatChannelNumber(activeChannel.channel.channelNumber)} • ${activeChannel.channel.name}"
                                        } else {
                                            video.title
                                        },
                                        style = MaterialTheme.typography.titleLarge,
                                        color = Color.White
                                    )
                                    Text(
                                        text = if (activeChannel != null) {
                                            if (initialSeekPos > 1000L) {
                                                "${video.title} • Continuando de ${Formatters.formatDuration(initialSeekPos)}"
                                            } else {
                                                video.title
                                            }
                                        } else {
                                            video.channelOrAuthor ?: "KidTube"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = KidsColors.Primary
                                    )
                                }
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                RatingButtons(
                                    rating = stats[video.id]?.rating ?: 0,
                                    onLike = { home.rateVideo(video.id, 1) },
                                    onDislike = { home.rateVideo(video.id, -1) },
                                    buttonSize = 44.dp
                                )
                                if (playlists.any { it.videos.isNotEmpty() }) {
                                    OutlinedButton(onClick = { playerVm.previousChannel() }) {
                                        Icon(Icons.Rounded.SkipPrevious, contentDescription = null)
                                        Text("Canal -")
                                    }
                                    OutlinedButton(onClick = { showDialpadDialog = true }) {
                                        Icon(Icons.Rounded.Dialpad, contentDescription = null)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Nº Canal")
                                    }
                                    OutlinedButton(onClick = { playerVm.nextChannel() }) {
                                        Text("Canal +")
                                        Icon(Icons.Rounded.SkipNext, contentDescription = null)
                                    }
                                }
                                OutlinedButton(onClick = { showBottomQueue = !showBottomQueue }) {
                                    Text(if (showBottomQueue) "Ocultar guia" else "Programação")
                                }
                                OutlinedButton(onClick = { playerVm.closePlayer() }) {
                                    Icon(Icons.Rounded.Close, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Guia")
                                }
                            }
                        }
                    }

                    // Bottom Horizontal Programming Shelf
                    if (showBottomQueue && activeQueue.isNotEmpty()) {
                        Surface(
                            color = Color(0xCC0B0F17),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(vertical = 10.dp)) {
                                Text(
                                    text = if (activeChannel != null) {
                                        "Programação do Canal ${formatChannelNumber(activeChannel.channel.channelNumber)}"
                                    } else {
                                        "Mais para assistir"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = KidsColors.Primary,
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 24.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    items(activeQueue, key = { it.id }) { item ->
                                        HorizontalVideoCard(
                                            video = item,
                                            isSelected = item.id == video.id,
                                            onClick = {
                                                if (activeChannel != null) {
                                                    playerVm.tuneChannel(activeChannel, explicitVideo = item, explicitStartMs = 0L)
                                                } else {
                                                    playerVm.playVideo(item, activeQueue)
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // TV Main 10-foot UI
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(KidsColors.Background)
                ) {
                    Surface(
                        color = KidsColors.Surface,
                        modifier = Modifier
                            .width(236.dp)
                            .fillMaxSize()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(bottom = 8.dp)
                            ) {
                                KidTubeLogo(emblemSize = 34.dp)
                            }

                            TvSection.entries.forEach { section ->
                                val icon = when (section) {
                                    TvSection.CHANNELS -> Icons.Rounded.LiveTv
                                    TvSection.FEED -> Icons.Rounded.Home
                                    TvSection.SEARCH -> Icons.Rounded.Search
                                    TvSection.PLAYLISTS -> Icons.AutoMirrored.Rounded.PlaylistPlay
                                    TvSection.HISTORY -> Icons.Rounded.History
                                    TvSection.YT_SEARCH -> Icons.Rounded.Search
                                    TvSection.INSIGHTS -> Icons.Rounded.ThumbUp
                                    TvSection.QR_SETUP -> Icons.Rounded.QrCode2
                                    TvSection.PARENTS -> if (parental.isKidLockActive) Icons.Rounded.Lock else Icons.Rounded.Settings
                                }
                                val selected = currentSection == section
                                Button(
                                    onClick = {
                                        when {
                                            !section.parentOnly || parentUnlocked -> currentSection = section

                                            !parental.hasPinConfigured -> {
                                                pendingSectionAfterUnlock = section
                                                showSetupPinDialog = true
                                            }

                                            else -> {
                                                pendingSectionAfterUnlock = section
                                                showParentPinDialog = true
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (selected) KidsColors.Primary else KidsColors.SurfaceVariant,
                                        contentColor = if (selected) Color(0xFF041E2E) else KidsColors.TextPrimary
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(icon, contentDescription = null)
                                        Text(section.label, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            if (parentUnlocked) {
                                OutlinedButton(onClick = { parents.lockParent() }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Sair da área dos pais")
                                }
                            }

                            Button(
                                onClick = {
                                    if (parental.isKidLockActive) {
                                        pendingSectionAfterUnlock = null
                                        showUnlockDialog = true
                                    } else if (!parental.hasPinConfigured) {
                                        showSetupPinDialog = true
                                    } else if (activity != null) {
                                        parents.activateKidLock(activity)
                                        if (currentSection.parentOnly) {
                                            currentSection = TvSection.CHANNELS
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (parental.isKidLockActive) KidsColors.Warning else KidsColors.PrimaryContainer,
                                    contentColor = if (parental.isKidLockActive) Color.Black else KidsColors.TextPrimary
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = if (parental.isKidLockActive) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                    contentDescription = null
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(if (parental.isKidLockActive) "Destravar (PIN)" else "Travar TV")
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .padding(24.dp)
                    ) {
                        if (!feedback.isNullOrBlank()) {
                            Surface(
                                color = KidsColors.PrimaryContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(feedback!!, color = Color.White)
                                    OutlinedButton(onClick = { home.clearFeedback() }) { Text("OK") }
                                }
                            }
                        }

                        when (currentSection) {
                            TvSection.CHANNELS -> {
                                CableTvGuideContent(
                                    channels = playlists,
                                    activeChannelId = activeChannelId,
                                    canManage = canManage,
                                    onTuneChannel = { ch -> playerVm.tuneChannel(ch) },
                                    onTuneProgram = { ch, vid ->
                                        playerVm.tuneChannel(ch, explicitVideo = vid, explicitStartMs = 0L)
                                    },
                                    onPreviousChannel = { playerVm.previousChannel() },
                                    onNextChannel = { playerVm.nextChannel() },
                                    onOpenDialpad = { showDialpadDialog = true },
                                    onCreateChannel = { showCreateChannelDialog = true },
                                    onEditChannel = { pl -> editingChannel = pl },
                                    onMoveProgram = { plId, vidId, up -> parents.moveVideoInPlaylist(plId, vidId, up) },
                                    onRemoveProgram = { plId, vidId -> parents.removeVideoFromPlaylist(plId, vidId) },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            TvSection.FEED -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Para você", style = MaterialTheme.typography.headlineSmall)
                                    if (canManage) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            OutlinedButton(onClick = { currentSection = TvSection.QR_SETUP }) {
                                                Icon(Icons.Rounded.QrCode2, contentDescription = null)
                                                Spacer(Modifier.width(6.dp))
                                                Text("Configurar pelo Celular (QR)")
                                            }
                                            Button(onClick = { showAddDialog = true }) {
                                                Icon(Icons.Rounded.Add, contentDescription = null)
                                                Spacer(Modifier.width(6.dp))
                                                Text("Adicionar aqui")
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(16.dp))
                                if (allVideos.isEmpty()) {
                                    TvEmptyState(onOpenQr = { currentSection = TvSection.QR_SETUP })
                                } else {
                                    LazyVerticalGrid(
                                        columns = GridCells.Adaptive(minSize = 260.dp),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        items(recommendedVideos, key = { it.id }) { video ->
                                            FeedVideoCard(
                                                video = video,
                                                playlists = playlists,
                                                canManage = canManage,
                                                onPlay = { playerVm.playVideo(video, recommendedVideos) },
                                                onAddToPlaylist = { plId -> parents.assignVideoToPlaylist(plId, video.id) },
                                                onDelete = { parents.deleteVideo(video.id) },
                                                onDownload = { parents.downloadVideo(video.id) },
                                                onRemoveDownload = { parents.removeDownload(video.id) },
                                                rating = stats[video.id]?.rating ?: 0
                                            )
                                        }
                                    }
                                }
                            }

                            TvSection.SEARCH -> {
                                Text("Pesquisar na TV", style = MaterialTheme.typography.headlineSmall)
                                Spacer(Modifier.height(12.dp))
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { home.updateSearchQuery(it) },
                                    label = { Text("Digite para filtrar vídeos...") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(16.dp))
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = 260.dp),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    items(videos, key = { it.id }) { video ->
                                        FeedVideoCard(
                                            video = video,
                                            playlists = playlists,
                                            canManage = false,
                                            onPlay = { playerVm.playVideo(video, videos) }
                                        )
                                    }
                                }
                            }

                            TvSection.PLAYLISTS -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Playlists / Canais", style = MaterialTheme.typography.headlineSmall)
                                    if (canManage) {
                                        Button(onClick = { showCreateChannelDialog = true }) { Text("Novo Canal / Playlist") }
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    items(playlists, key = { it.channel.id }) { pwv ->
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                ChannelLogoBadge(
                                                    channelNumber = pwv.channel.channelNumber,
                                                    iconKey = pwv.channel.iconKey,
                                                    colorHex = pwv.channel.colorHex,
                                                    size = 38.dp
                                                )
                                                Text(
                                                    text = "CH ${formatChannelNumber(pwv.channel.channelNumber)} • ${pwv.channel.name} (${pwv.videos.size})",
                                                    style = MaterialTheme.typography.titleLarge
                                                )
                                                if (pwv.videos.isNotEmpty()) {
                                                    OutlinedButton(onClick = { playerVm.tuneChannel(pwv) }) {
                                                        Text("Sintonizar canal")
                                                    }
                                                }
                                            }
                                            if (pwv.videos.isEmpty()) {
                                                Text("Sem vídeos nesta programação.", style = MaterialTheme.typography.bodySmall)
                                            } else {
                                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                    items(pwv.videos, key = { it.id }) { video ->
                                                        HorizontalVideoCard(
                                                            video = video,
                                                            isSelected = false,
                                                            onClick = {
                                                                playerVm.tuneChannel(pwv, explicitVideo = video, explicitStartMs = 0L)
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            TvSection.HISTORY -> {
                                Text("Histórico de Assistidos", style = MaterialTheme.typography.headlineSmall)
                                Spacer(Modifier.height(14.dp))
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = 260.dp),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    items(history, key = { it.history.id }) { item ->
                                        FeedVideoCard(
                                            video = item.video,
                                            playlists = playlists,
                                            canManage = false,
                                            onPlay = { playerVm.playVideo(item.video, recommendedVideos) }
                                        )
                                    }
                                }
                            }

                            TvSection.YT_SEARCH -> {
                                Text("Buscar no YouTube (pais)", style = MaterialTheme.typography.headlineSmall)
                                YouTubeSearchPanel(
                                    state = ytSearch,
                                    catalogByYoutubeId = catalogByYtId,
                                    playlists = playlists,
                                    interests = insights.interests,
                                    onSearch = { searchVm.searchYouTube(it) },
                                    onLoadMore = { searchVm.loadMoreYouTube() },
                                    onAdd = { result, download, plId -> parents.addFromYouTubeSearch(result, download, plId) },
                                    onDownloadExisting = { parents.downloadVideo(it) },
                                    onAddLink = { url, plId -> parents.addYouTubeVideo(url, null, plId) },
                                    onPickLocal = null,
                                    modifier = Modifier.fillMaxSize(),
                                    onActivity = { parents.touchParentSession() }
                                )
                            }

                            TvSection.INSIGHTS -> {
                                Text("O que a criança gostou", style = MaterialTheme.typography.headlineSmall)
                                ParentInsightsPanel(
                                    insights = insights,
                                    onClearStats = { parents.clearKidStats() },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            TvSection.QR_SETUP -> {
                                TvQrConfigurationScreen(
                                    hasPinConfigured = parental.hasPinConfigured,
                                    qrState = qrState,
                                    storage = storage,
                                    onRetry = { tvPanel.startTvQrServer() }
                                )
                            }

                            TvSection.PARENTS -> {
                                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    Text("Configurações dos Pais (TV)", style = MaterialTheme.typography.headlineSmall)
                                    StorageStatusCard(
                                        snapshot = storage,
                                        onAdjustQuotaMb = { parents.updateStorageQuotaMb(it) }
                                    )
                                    Card(
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, KidsColors.Border),
                                        colors = CardDefaults.cardColors(containerColor = KidsColors.Surface)
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Text("Senha e Trava da TV", style = MaterialTheme.typography.titleMedium)
                                            Text(
                                                text = if (DeviceInfo.isDeviceOwner(context)) {
                                                    "Device Owner ativo: trava completa da Android TV habilitada."
                                                } else {
                                                    "Trava por Fixação de Tela (LockTask) + bloqueio do botão Voltar e dos menus dos pais."
                                                },
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                OutlinedButton(onClick = { showSetupPinDialog = true }) {
                                                    Text(if (parental.hasPinConfigured) "Alterar senha" else "Criar senha")
                                                }
                                                Button(onClick = { activity?.let { parents.activateKidLock(it) } }) {
                                                    Text("Ativar Trava na TV")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Cable TV Numeric Channel Entry OSD (top-right corner when pressing 0-9 on remote)
            if (typedChannelDigits.isNotEmpty()) {
                Surface(
                    color = Color.Black.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(2.dp, KidsColors.Primary),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(28.dp)
                ) {
                    Text(
                        text = "CH ${typedChannelDigits.padStart(2, '-')}",
                        style = MaterialTheme.typography.headlineSmall,
                        color = KidsColors.Primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddVideoDialog(
            playlists = playlists,
            storageSnapshot = storage,
            onDismiss = { showAddDialog = false },
            onAddYouTube = { url, title, plId -> parents.addYouTubeVideo(url, title, plId) },
            onPickLocalVideos = { title, plId -> onPickLocalVideos(title, plId) }
        )
    }

    if (showCreateChannelDialog) {
        val suggested = (playlists.maxOfOrNull { it.channel.channelNumber } ?: 0) + 1
        ChannelEditorDialog(
            existing = null,
            suggestedChannelNumber = suggested,
            onDismiss = { showCreateChannelDialog = false },
            onSave = { name, number, iconKey ->
                parents.createPlaylist(name = name, channelNumber = number, iconKey = iconKey)
            }
        )
    }

    editingChannel?.let { target ->
        ChannelEditorDialog(
            existing = target,
            suggestedChannelNumber = target.channelNumber,
            onDismiss = { editingChannel = null },
            onSave = { name, number, iconKey ->
                parents.updateChannelInfo(
                    playlistId = target.id,
                    name = name,
                    channelNumber = number,
                    iconKey = iconKey
                )
            }
        )
    }

    if (showDialpadDialog) {
        ChannelNumberJumpDialog(
            channels = playlists,
            onDismiss = { showDialpadDialog = false },
            onTuneNumber = { number -> playerVm.tuneChannelByNumber(number) }
        )
    }

    if (showSetupPinDialog) {
        PinDialog(
            isFirstTimeSetup = !parental.hasPinConfigured,
            requireCurrentPin = parental.hasPinConfigured,
            title = if (parental.hasPinConfigured) "Alterar senha dos pais" else "Criar senha dos pais",
            subtitle = "Esta senha protege a TV e o acesso pelo QR Code do celular.",
            onDismiss = {
                showSetupPinDialog = false
                pendingSectionAfterUnlock = null
            },
            onConfirmSetup = { pin ->
                val ok = parents.setupParentPin(pin)
                if (ok) {
                    showSetupPinDialog = false
                    pendingSectionAfterUnlock?.let {
                        parents.unlockParentAfterSetup()
                        currentSection = it
                    }
                    pendingSectionAfterUnlock = null
                }
                ok
            },
            onVerifyPin = { parents.verifyParentPin(it) }
        )
    }

    if (showParentPinDialog) {
        PinDialog(
            isFirstTimeSetup = false,
            title = "Área dos pais",
            subtitle = "Digite a senha dos pais para buscar no YouTube, baixar vídeos e ver os gostos da criança.",
            onDismiss = {
                showParentPinDialog = false
                pendingSectionAfterUnlock = null
            },
            onVerifyPin = { pin ->
                val ok = parents.unlockParent(pin)
                if (ok) {
                    showParentPinDialog = false
                    pendingSectionAfterUnlock?.let { currentSection = it }
                    pendingSectionAfterUnlock = null
                }
                ok
            }
        )
    }

    if (showUnlockDialog) {
        PinDialog(
            isFirstTimeSetup = false,
            title = "Senha dos pais",
            subtitle = "Digite a senha para destravar a TV.",
            onDismiss = {
                showUnlockDialog = false
                pendingSectionAfterUnlock = null
            },
            onVerifyPin = { pin ->
                val ok = activity?.let { parents.deactivateKidLockWithPin(it, pin) }
                    ?: parents.verifyParentPin(pin)
                if (ok) {
                    showUnlockDialog = false
                    pendingSectionAfterUnlock?.let { currentSection = it }
                    pendingSectionAfterUnlock = null
                }
                ok
            }
        )
    }
}

@Composable
private fun TvEmptyState(onOpenQr: () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, KidsColors.Border),
        colors = CardDefaults.cardColors(containerColor = KidsColors.Surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Nenhum vídeo na TV ainda", style = MaterialTheme.typography.titleLarge)
            Text(
                "Use o celular para enviar vídeos ou colar URLs do YouTube rapidamente via QR Code.",
                style = MaterialTheme.typography.bodyMedium,
                color = KidsColors.TextSecondary
            )
            Button(onClick = onOpenQr) {
                Icon(Icons.Rounded.QrCode2, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Configurar pelo Celular (QR Code)")
            }
        }
    }
}

@Composable
private fun TvQrConfigurationScreen(
    hasPinConfigured: Boolean,
    qrState: TvQrSessionState,
    storage: StorageSnapshot,
    onRetry: () -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wideLayout = maxWidth >= 620.dp
        val qrSize = if (wideLayout) 260.dp else 210.dp
        if (wideLayout) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvQrCardBox(qrState = qrState, sizeDp = qrSize)
                TvQrInfoColumn(
                    hasPinConfigured = hasPinConfigured,
                    qrState = qrState,
                    storage = storage,
                    onRetry = onRetry,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                TvQrCardBox(qrState = qrState, sizeDp = qrSize)
                TvQrInfoColumn(
                    hasPinConfigured = hasPinConfigured,
                    qrState = qrState,
                    storage = storage,
                    onRetry = onRetry,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun TvQrCardBox(qrState: TvQrSessionState, sizeDp: androidx.compose.ui.unit.Dp) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = Modifier.size(sizeDp)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val qrBitmap = qrState.qrBitmap
            if (qrBitmap != null) {
                Image(
                    bitmap = qrBitmap.asImageBitmap(),
                    contentDescription = "QR Code de configuração",
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                )
            } else {
                Text(
                    text = qrState.error ?: "Gerando QR Code...",
                    color = Color.Black,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
    }
}

@Composable
private fun TvQrInfoColumn(
    hasPinConfigured: Boolean,
    qrState: TvQrSessionState,
    storage: StorageSnapshot,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Configurar TV pelo Celular", style = MaterialTheme.typography.headlineSmall)
        Text(
            text = if (!hasPinConfigured) {
                "1. Aponte a câmera do celular para o QR Code.\n" +
                    "2. Como é a primeira vez, o celular vai pedir para criar a senha dos pais.\n" +
                    "3. Depois você poderá colar URLs do YouTube, enviar vídeos do celular e gerenciar canais."
            } else {
                "1. Leia o QR Code no celular (mesmo Wi-Fi da TV).\n" +
                    "2. Digite a senha dos pais para abrir o painel.\n" +
                    "3. Adicione vídeos do YouTube ou envie arquivos do celular controlando o espaço da TV."
            },
            style = MaterialTheme.typography.bodyMedium
        )

        if (qrState.url != null) {
            Surface(
                color = KidsColors.Surface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, KidsColors.Border)
            ) {
                Text(
                    text = qrState.url.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    color = KidsColors.Primary,
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else {
            Button(onClick = onRetry) { Text("Tentar novamente") }
        }

        StorageStatusCard(snapshot = storage)
        Text(
            text = "Espaço disponível para novos uploads: ${Formatters.formatBytes(storage.remainingAllowedBytes)}",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
