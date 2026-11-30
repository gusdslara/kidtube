package com.kidstv.feature.phone

import android.app.Activity
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.kidstv.core.common.DeviceInfo
import com.kidstv.core.common.Formatters
import com.kidstv.core.common.isDeviceOwner
import com.kidstv.core.designsystem.KidTubeEmblem
import com.kidstv.core.designsystem.KidTubeLogo
import com.kidstv.core.designsystem.KidsColors
import com.kidstv.core.model.Channel
import com.kidstv.core.model.ChannelWithVideos
import com.kidstv.core.model.HistoryItem
import com.kidstv.core.model.ParentInsights
import com.kidstv.core.model.StorageSnapshot
import com.kidstv.core.model.Video
import com.kidstv.core.model.VideoSourceType
import com.kidstv.core.model.VideoStats
import com.kidstv.core.player.ui.KidVideoPlayer
import com.kidstv.core.player.ui.PlayerViewModel
import com.kidstv.core.ui.CableTvGuideContent
import com.kidstv.core.ui.ChannelEditorDialog
import com.kidstv.core.ui.ChannelLogoBadge
import com.kidstv.core.ui.ChannelNumberJumpDialog
import com.kidstv.core.ui.ChannelZapperBar
import com.kidstv.core.ui.FeedVideoCard
import com.kidstv.core.ui.HorizontalVideoCard
import com.kidstv.core.ui.LocalDownloadProgress
import com.kidstv.core.ui.PinDialog
import com.kidstv.core.ui.RatingButtons
import com.kidstv.core.ui.StorageStatusCard
import com.kidstv.core.ui.VideoThumbnail
import com.kidstv.core.ui.formatChannelNumber
import com.kidstv.feature.home.HomeViewModel
import com.kidstv.feature.parents.ParentInsightsPanel
import com.kidstv.feature.parents.ParentsViewModel
import com.kidstv.feature.parents.ProvideYouTubeLoader
import com.kidstv.feature.parents.YouTubeSearchPanel
import com.kidstv.feature.parents.YouTubeSearchUiState
import com.kidstv.feature.parents.YouTubeSearchViewModel
import com.kidstv.feature.remote.TvModeViewModel
import com.kidstv.feature.remote.TvSyncLink
import com.kidstv.feature.remote.TvSyncViewModel
import kotlinx.coroutines.launch

private enum class MobileTab(val label: String) {
    FEED("Início"),
    CHANNELS("Canais"),
    PLAYLISTS("Listas"),
    HISTORY("Histórico"),
    PARENTS("Pais")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileAppShell(
    onPickLocalVideos: (customTitle: String?, playlistId: Long?) -> Unit,
    home: HomeViewModel = hiltViewModel(),
    parents: ParentsViewModel = hiltViewModel(),
    searchVm: YouTubeSearchViewModel = hiltViewModel(),
    playerVm: PlayerViewModel = hiltViewModel(),
    tvMode: TvModeViewModel = hiltViewModel(),
    tvSync: TvSyncViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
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
    val isFullscreen by playerVm.isFullscreen.collectAsState()
    val searchQuery by home.searchQuery.collectAsState()
    val externalDisplay by tvMode.externalDisplay.collectAsState()
    val discoveredTvs by tvMode.discoveredTvs.collectAsState()
    val feedback by home.feedbackMessage.collectAsState()
    val isBusy by parents.isBusy.collectAsState()
    val parentUnlocked by parents.parentUnlocked.collectAsState()
    val stats by home.stats.collectAsState()
    val insights by parents.insights.collectAsState()
    val ytSearch by searchVm.state.collectAsState()
    val downloadProgress by home.downloadProgress.collectAsState()
    var showParentPinDialog by remember { mutableStateOf(false) }
    var enterParentsAfterSetup by remember { mutableStateOf(false) }
    val canManage = parentUnlocked

    var currentTab by remember { mutableStateOf(MobileTab.FEED) }
    var showSearchBar by remember { mutableStateOf(false) }
    var parentSection by remember { mutableStateOf(ParentSection.ADD) }
    var editingChannel by remember { mutableStateOf<Channel?>(null) }
    var showCreateChannelDialog by remember { mutableStateOf(false) }
    var showDialpadDialog by remember { mutableStateOf(false) }
    var showSetupPinDialog by remember { mutableStateOf(false) }
    var showUnlockDialog by remember { mutableStateOf(false) }
    var pendingTabAfterUnlock by remember { mutableStateOf<MobileTab?>(null) }
    var showPairTvDialog by remember { mutableStateOf(false) }
    var showTvSync by remember { mutableStateOf(false) }
    var tvSyncInitialUrl by remember { mutableStateOf<String?>(null) }
    val tvSyncState by tvSync.state.collectAsState()
    val tvSyncPreview by tvSync.preview.collectAsState()
    val tvSyncTvs by tvSync.discoveredTvs.collectAsState()
    val tvSyncLink by TvSyncLink.pending.collectAsState()
    var showMirrorGuide by remember { mutableStateOf(false) }
    var mirrorSettingsUnavailable by remember { mutableStateOf(false) }
    var selectedPlaylistId by remember { mutableStateOf<Long?>(null) }
    var playerMinimized by remember { mutableStateOf(false) }
    var showExitTvPin by remember { mutableStateOf(false) }
    var showMiracastPin by remember { mutableStateOf(false) }
    var showTvRemote by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    val lastTvName by tvMode.lastTvName.collectAsState()
    val tvLost by tvMode.tvConnectionLost.collectAsState()
    val playbackProgress by playerVm.playbackProgress.collectAsState()
    val playerPlaying by playerVm.playerPlaying.collectAsState()
    val expandPlayer: () -> Unit = { playerMinimized = false }
    val openParents: () -> Unit = {
        when {
            parentUnlocked -> currentTab = MobileTab.PARENTS

            !parental.hasPinConfigured -> {
                enterParentsAfterSetup = true
                showSetupPinDialog = true
            }

            else -> showParentPinDialog = true
        }
    }
    val openTvSync: (String?) -> Unit = { url ->
        tvSyncInitialUrl = url
        tvSync.open()
        showTvSync = true
    }
    // Link da página da TV (QR Code) aberto neste celular: pede a senha dos pais e abre a cópia
    LaunchedEffect(tvSyncLink, parentUnlocked) {
        val url = tvSyncLink ?: return@LaunchedEffect
        if (parentUnlocked) {
            TvSyncLink.consume()
            currentTab = MobileTab.PARENTS
            openTvSync(url)
        } else if (!showParentPinDialog && !showSetupPinDialog) {
            openParents()
        }
    }
    // Trocar de aba com o vídeo aberto encolhe o player (como no YouTube) em vez de esconder a aba
    val onTabClick: (MobileTab) -> Unit = { tab ->
        if (currentVideo != null) playerMinimized = true
        if (tab == MobileTab.PARENTS) openParents() else currentTab = tab
    }
    // Com a trava ligada, conectar a TV pede a senha (o Smart View fica fora do app fixado)
    // A janela "Assistir na TV" (status, modo TV liga/desliga, passo a passo)
    val openTvPicker: () -> Unit = { showMirrorGuide = true }
    // Abre a lista de TVs (Smart View). Com a trava ligada pede a senha antes (sai do app fixado)
    val connectTv: () -> Unit = {
        if (parental.isKidLockActive && parental.hasPinConfigured) {
            showMiracastPin = true
        } else {
            mirrorSettingsUnavailable = !tvMode.openMiracastSettings()
        }
    }
    val requestDisableTvMode: () -> Unit = {
        if (parental.hasPinConfigured) showExitTvPin = true else scope.launch { tvMode.disableTvModeWithPin(null) }
    }
    val toggleKidLock: () -> Unit = {
        if (parental.isKidLockActive) {
            pendingTabAfterUnlock = null
            showUnlockDialog = true
        } else if (!parental.hasPinConfigured) {
            showSetupPinDialog = true
        } else if (activity != null) {
            parents.activateKidLock(activity)
            if (currentTab == MobileTab.PARENTS) currentTab = MobileTab.FEED
        }
    }

    // Adicionar vídeos tem um lugar só: Pais > Adicionar (busca, link e aparelho)
    val openAddVideos: () -> Unit = {
        parentSection = ParentSection.ADD
        openParents()
    }

    // A busca da barra superior só filtra o Início: some (e limpa) nas outras abas
    LaunchedEffect(currentTab) {
        if (currentTab != MobileTab.FEED) {
            showSearchBar = false
            if (searchQuery.isNotEmpty()) home.updateSearchQuery("")
        }
    }

    // Se a sessão dos pais expirar com a aba Pais aberta, volta ao Início
    LaunchedEffect(parentUnlocked) {
        if (!parentUnlocked && currentTab == MobileTab.PARENTS) currentTab = MobileTab.FEED
    }

    val activeChannel = playlists.firstOrNull { it.channel.id == activeChannelId }
    val snackbarHostState = remember { SnackbarHostState() }
    val configuration = LocalConfiguration.current
    val isLandscapeOrTablet = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp >= 600

    LaunchedEffect(feedback) {
        val msg = feedback
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            home.clearFeedback()
        }
    }

    LaunchedEffect(externalDisplay) {
        if (externalDisplay != null && showMirrorGuide) {
            showMirrorGuide = false
            snackbarHostState.showSnackbar("TV conectada. Escolha um vídeo para assistir na tela grande.")
        }
    }

    LaunchedEffect(showMirrorGuide) {
        if (showMirrorGuide) mirrorSettingsUnavailable = false
    }

    // Modo TV ligado e a TV caiu: tenta reconectar na última TV abrindo a lista (até 3 vezes,
    // cada vez que o app volta para a frente). Um app comum não pode conectar sozinho.
    var reconnectCountdown by remember { mutableIntStateOf(0) }
    var reconnectAttempts by remember { mutableIntStateOf(0) }
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    val autoReconnect = tvLost && parental.forceTvListOnlyMode && !parental.isKidLockActive
    LaunchedEffect(tvLost) { if (!tvLost) reconnectAttempts = 0 }
    LaunchedEffect(autoReconnect, resumeTick) {
        reconnectCountdown = 0
        if (!autoReconnect || reconnectAttempts >= 3) return@LaunchedEffect
        for (i in 5 downTo 1) {
            reconnectCountdown = i
            kotlinx.coroutines.delay(1000)
        }
        reconnectCountdown = 0
        reconnectAttempts++
        tvMode.openMiracastSettings()
    }

    val playingOnPhone = currentVideo != null && !parental.forceTvListOnlyMode
    val fullscreenPlayer = playingOnPhone && isFullscreen
    val watchExpanded = playingOnPhone && !isFullscreen && !playerMinimized

    // Celular girado deitado na página do vídeo: entra em tela cheia (como no YouTube Kids)
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    LaunchedEffect(isLandscape) {
        if (isLandscape && watchExpanded && configuration.smallestScreenWidthDp < 600) {
            playerVm.setFullscreen(true)
        }
    }

    BackHandler(enabled = parental.isKidLockActive || isFullscreen || currentVideo != null) {
        when {
            isFullscreen -> playerVm.setFullscreen(false)
            watchExpanded -> playerMinimized = true
            currentVideo != null && !parental.isKidLockActive -> playerVm.closePlayer()
            parental.isKidLockActive -> showUnlockDialog = true
            else -> playerVm.closePlayer()
        }
    }

    // Um player só, que muda de lugar (página, mini-player, tela cheia) sem recarregar o vídeo
    val moviePlayer = remember {
        movableContentOf { video: Video, mode: PlayerMode, mod: Modifier ->
            val channel = playlists.firstOrNull { it.channel.id == activeChannelId }
            val np = nowPlaying ?: return@movableContentOf
            KidVideoPlayer(
                player = playerVm.player,
                state = playerState,
                nowPlaying = np,
                actions = playerVm.actions(onToggleFullscreen = { playerVm.setFullscreen(mode != PlayerMode.FULLSCREEN) }),
                isFullscreen = mode == PlayerMode.FULLSCREEN,
                modifier = mod,
                compact = mode == PlayerMode.MINI
            )
        }
    }

    CompositionLocalProvider(LocalDownloadProgress provides downloadProgress) {
        Scaffold(
            containerColor = KidsColors.Background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                if (!fullscreenPlayer) {
                    Column {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = KidsColors.Surface),
                            title = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    KidTubeLogo(emblemSize = 28.dp)
                                    // Selos de estado: tocar abre o ajuste correspondente
                                    if (parental.forceTvListOnlyMode) {
                                        StatusChip(
                                            icon = if (externalDisplay != null) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                                            label = "TV",
                                            warning = externalDisplay == null,
                                            contentDescription = if (externalDisplay != null) "Modo TV ligado e conectado" else "Modo TV ligado, sem TV conectada",
                                            onClick = openTvPicker
                                        )
                                    }
                                    if (parental.isKidLockActive) {
                                        StatusChip(
                                            icon = Icons.Rounded.Lock,
                                            label = "Travado",
                                            warning = true,
                                            contentDescription = "Tela travada. Toque para destravar com a senha dos pais",
                                            onClick = toggleKidLock
                                        )
                                    }
                                }
                            },
                            actions = {
                                if (parentUnlocked) {
                                    IconButton(onClick = { parents.lockParent() }) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                                            contentDescription = "Sair da área dos pais",
                                            tint = KidsColors.Warning
                                        )
                                    }
                                }
                                if (currentTab == MobileTab.FEED) {
                                    IconButton(onClick = {
                                        if (showSearchBar) home.updateSearchQuery("")
                                        showSearchBar = !showSearchBar
                                    }) {
                                        Icon(
                                            imageVector = if (showSearchBar) Icons.Rounded.Close else Icons.Rounded.Search,
                                            contentDescription = if (showSearchBar) "Fechar filtro" else "Filtrar meus vídeos"
                                        )
                                    }
                                }
                                Box {
                                    IconButton(onClick = { showMoreMenu = true }) {
                                        Icon(Icons.Rounded.MoreVert, contentDescription = "Mais opções")
                                    }
                                    MoreOptionsMenu(
                                        expanded = showMoreMenu,
                                        onDismiss = { showMoreMenu = false },
                                        tvModeOn = parental.forceTvListOnlyMode,
                                        tvConnected = externalDisplay != null,
                                        tvName = externalDisplay?.name ?: lastTvName,
                                        kidLockActive = parental.isKidLockActive,
                                        onOpenTv = {
                                            showMoreMenu = false
                                            openTvPicker()
                                        },
                                        onToggleLock = {
                                            showMoreMenu = false
                                            toggleKidLock()
                                        }
                                    )
                                }
                            }
                        )

                        if (showSearchBar && currentTab == MobileTab.FEED) {
                            Surface(color = KidsColors.Surface) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { home.updateSearchQuery(it) },
                                    placeholder = { Text("Filtrar meus vídeos...") },
                                    singleLine = true,
                                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                    trailingIcon = {
                                        if (searchQuery.isNotEmpty()) {
                                            IconButton(onClick = { home.updateSearchQuery("") }) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Limpar")
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            },
            floatingActionButton = {
                if (canManage && !playingOnPhone &&
                    (currentTab == MobileTab.FEED || currentTab == MobileTab.PLAYLISTS || currentTab == MobileTab.CHANNELS)
                ) {
                    FloatingActionButton(
                        onClick = {
                            if (currentTab == MobileTab.PLAYLISTS || currentTab == MobileTab.CHANNELS) {
                                showCreateChannelDialog = true
                            } else {
                                openAddVideos()
                            }
                        },
                        containerColor = KidsColors.Primary,
                        contentColor = Color(0xFF041E2E)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Adicionar")
                    }
                }
            },
            bottomBar = {
                Column {
                    // Modo Só TV: o que toca na TV fica embaixo (como o mini-player), acima da navegação
                    if (parental.forceTvListOnlyMode && !fullscreenPlayer) {
                        NowOnTvBar(
                            hasExternalDisplay = externalDisplay != null,
                            tvName = externalDisplay?.name,
                            pairedTvUrl = parental.pairedTvBaseUrl,
                            playing = currentVideo,
                            isPlaying = playerPlaying,
                            progress = playbackProgress,
                            onOpenRemote = { if (externalDisplay != null) showTvRemote = true else openTvPicker() },
                            onConnect = connectTv,
                            connectionLost = tvLost,
                            lastTvName = lastTvName,
                            reconnectCountdown = reconnectCountdown,
                            kidLockActive = parental.isKidLockActive,
                            onTogglePlay = { playerVm.togglePlayerPlayback() },
                            onNext = { playerVm.playNextInQueue() }
                        )
                    }
                    if (!isLandscapeOrTablet && !fullscreenPlayer) {
                        NavigationBar(containerColor = KidsColors.Surface) {
                            MobileTab.entries.forEach { tab ->
                                val icon = when (tab) {
                                    MobileTab.FEED -> Icons.Rounded.Home
                                    MobileTab.CHANNELS -> Icons.Rounded.LiveTv
                                    MobileTab.PLAYLISTS -> Icons.AutoMirrored.Rounded.PlaylistPlay
                                    MobileTab.HISTORY -> Icons.Rounded.History
                                    MobileTab.PARENTS -> Icons.Rounded.Settings
                                }
                                NavigationBarItem(
                                    selected = currentTab == tab,
                                    onClick = { onTabClick(tab) },
                                    icon = { Icon(icon, contentDescription = tab.label) },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        ) { padding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                if (isLandscapeOrTablet && !fullscreenPlayer) {
                    NavigationRail(
                        containerColor = KidsColors.Surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        // Celular deitado tem pouca altura: rótulo só no item ativo e rolagem,
                        // para "Pais" nunca ficar escondido embaixo da tela
                        val shortScreen = configuration.screenHeightDp < 480
                        Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            MobileTab.entries.forEach { tab ->
                                val icon = when (tab) {
                                    MobileTab.FEED -> Icons.Rounded.Home
                                    MobileTab.CHANNELS -> Icons.Rounded.LiveTv
                                    MobileTab.PLAYLISTS -> Icons.AutoMirrored.Rounded.PlaylistPlay
                                    MobileTab.HISTORY -> Icons.Rounded.History
                                    MobileTab.PARENTS -> Icons.Rounded.Settings
                                }
                                if (shortScreen) {
                                    val selected = currentTab == tab
                                    IconButton(
                                        onClick = { onTabClick(tab) },
                                        modifier = Modifier
                                            .padding(vertical = 2.dp)
                                            .size(48.dp)
                                            .background(
                                                if (selected) KidsColors.PrimaryContainer else Color.Transparent,
                                                RoundedCornerShape(16.dp)
                                            )
                                    ) {
                                        Icon(
                                            icon,
                                            contentDescription = tab.label,
                                            tint = if (selected) Color.White else KidsColors.TextSecondary
                                        )
                                    }
                                } else {
                                    NavigationRailItem(
                                        selected = currentTab == tab,
                                        onClick = { onTabClick(tab) },
                                        icon = { Icon(icon, contentDescription = tab.label) },
                                        label = { Text(tab.label, maxLines = 1, softWrap = false) }
                                    )
                                }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    if (isBusy && !fullscreenPlayer) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    when {
                        fullscreenPlayer -> Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black)
                        ) {
                            moviePlayer(currentVideo!!, PlayerMode.FULLSCREEN, Modifier.fillMaxSize())
                        }

                        watchExpanded -> {
                            val video = currentVideo!!
                            MobileWatchPage(
                                video = video,
                                landscape = isLandscapeOrTablet,
                                activeChannel = activeChannel,
                                initialPositionMs = initialSeekPos,
                                queue = activeQueue.ifEmpty { allVideos },
                                rating = stats[video.id]?.rating ?: 0,
                                onRate = { r -> home.rateVideo(video.id, r) },
                                onMinimize = { playerMinimized = true },
                                onClose = { playerVm.closePlayer() },
                                onSelectVideo = { next ->
                                    if (activeChannel != null) {
                                        playerVm.tuneChannel(activeChannel, explicitVideo = next, explicitStartMs = 0L)
                                    } else {
                                        playerVm.playVideo(next, activeQueue)
                                    }
                                },
                                onPreviousChannel = { playerVm.previousChannel() },
                                onNextChannel = { playerVm.nextChannel() },
                                onOpenDialpad = { showDialpadDialog = true },
                                player = { m -> moviePlayer(video, PlayerMode.INLINE, m) }
                            )
                        }

                        else -> {
                            Box(modifier = Modifier.weight(1f)) {
                                when (currentTab) {
                                    MobileTab.FEED -> {
                                        FeedTabContent(
                                            videos = videos,
                                            playlists = playlists,
                                            canManage = canManage,
                                            onPlay = { video ->
                                                expandPlayer()
                                                playerVm.playVideo(video, videos)
                                            },
                                            onAddToPlaylist = { plId, vidId -> parents.assignVideoToPlaylist(plId, vidId) },
                                            onDelete = { vidId -> parents.deleteVideo(vidId) },
                                            onAddFirstVideo = openAddVideos,
                                            stats = stats,
                                            onDownload = { parents.downloadVideo(it) },
                                            onRemoveDownload = { parents.removeDownload(it) }
                                        )
                                    }

                                    MobileTab.CHANNELS -> {
                                        CableTvGuideContent(
                                            channels = playlists,
                                            activeChannelId = activeChannelId,
                                            canManage = canManage,
                                            onTuneChannel = { ch ->
                                                expandPlayer()
                                                playerVm.tuneChannel(ch)
                                            },
                                            onTuneProgram = { ch, vid ->
                                                expandPlayer()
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

                                    MobileTab.PLAYLISTS -> {
                                        PlaylistsTabContent(
                                            playlists = playlists,
                                            selectedPlaylistId = selectedPlaylistId,
                                            canManage = canManage,
                                            onSelectPlaylist = { selectedPlaylistId = it },
                                            onTuneChannel = { pwv ->
                                                expandPlayer()
                                                playerVm.tuneChannel(pwv)
                                            },
                                            onPlayProgram = { pwv, vid ->
                                                expandPlayer()
                                                playerVm.tuneChannel(pwv, explicitVideo = vid, explicitStartMs = 0L)
                                            },
                                            onEditChannel = { pl -> editingChannel = pl },
                                            onDeletePlaylist = { parents.deletePlaylist(it) },
                                            onCreatePlaylist = { showCreateChannelDialog = true }
                                        )
                                    }

                                    MobileTab.HISTORY -> {
                                        HistoryTabContent(
                                            history = history,
                                            canClear = canManage,
                                            onPlay = { video ->
                                                expandPlayer()
                                                playerVm.playVideo(video, allVideos)
                                            },
                                            onClearHistory = { parents.clearHistory() }
                                        )
                                    }

                                    MobileTab.PARENTS -> {
                                        ParentArea(
                                            parents = parents,
                                            searchVm = searchVm,
                                            insights = insights,
                                            ytSearch = ytSearch,
                                            allVideos = allVideos,
                                            playlists = playlists,
                                            section = parentSection,
                                            onSectionChange = { parentSection = it },
                                            onPickLocalVideos = { plId -> onPickLocalVideos(null, plId) }
                                        ) {
                                            ParentsTabContent(
                                                hasPin = parental.hasPinConfigured,
                                                isKidLockActive = parental.isKidLockActive,
                                                forceTvListOnly = parental.forceTvListOnlyMode,
                                                hasExternalDisplay = externalDisplay != null,
                                                pairedTvUrl = parental.pairedTvBaseUrl,
                                                storage = storage,
                                                isDeviceOwner = DeviceInfo.isDeviceOwner(context),
                                                onOpenAddVideo = { parentSection = ParentSection.ADD },
                                                onOpenCreatePlaylist = { showCreateChannelDialog = true },
                                                onConfigurePin = { showSetupPinDialog = true },
                                                onActivateKidLock = { activity?.let { parents.activateKidLock(it) } },
                                                onToggleForceTvOnly = { on -> if (on) tvMode.enableTvMode() else requestDisableTvMode() },
                                                onOpenMiracast = openTvPicker,
                                                onOpenPairTv = { showPairTvDialog = true },
                                                onUnpairTv = { tvMode.unpairTv() },
                                                onCopyLibraryToTv = { openTvSync(null) },
                                                onAdjustQuotaMb = { parents.updateStorageQuotaMb(it) }
                                            )
                                        }
                                    }
                                }
                            }

                            if (playingOnPhone && playerMinimized) {
                                val video = currentVideo!!
                                MiniPlayerBar(
                                    video = video,
                                    isPlaying = playerPlaying,
                                    progress = playbackProgress,
                                    onExpand = { playerMinimized = false },
                                    onTogglePlay = { playerVm.togglePlayerPlayback() },
                                    onClose = { playerVm.closePlayer() },
                                    player = { m -> moviePlayer(video, PlayerMode.MINI, m) }
                                )
                            }
                        }
                    }
                }
            }
        }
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
            subtitle = "Essa senha protege as configurações e impede que a criança saia da trava de tela.",
            onDismiss = {
                showSetupPinDialog = false
                enterParentsAfterSetup = false
            },
            onConfirmSetup = { pin ->
                val ok = parents.setupParentPin(pin)
                if (ok) {
                    showSetupPinDialog = false
                    if (enterParentsAfterSetup) {
                        parents.unlockParentAfterSetup()
                        currentTab = MobileTab.PARENTS
                    }
                    enterParentsAfterSetup = false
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
            subtitle = "Digite a senha dos pais para buscar vídeos, baixar e ver o que a criança gostou.",
            onDismiss = { showParentPinDialog = false },
            onVerifyPin = { pin ->
                val ok = parents.unlockParent(pin)
                if (ok) {
                    showParentPinDialog = false
                    currentTab = MobileTab.PARENTS
                }
                ok
            }
        )
    }

    if (showUnlockDialog) {
        PinDialog(
            isFirstTimeSetup = false,
            title = "Desbloquear tela dos pais",
            subtitle = "Digite a senha dos pais para destravar o aparelho e liberar os ajustes.",
            onDismiss = {
                showUnlockDialog = false
                pendingTabAfterUnlock = null
            },
            onVerifyPin = { pin ->
                val ok = activity?.let { parents.deactivateKidLockWithPin(it, pin) }
                    ?: parents.verifyParentPin(pin)
                if (ok) {
                    showUnlockDialog = false
                    pendingTabAfterUnlock?.let { currentTab = it }
                    pendingTabAfterUnlock = null
                }
                ok
            }
        )
    }

    if (showTvRemote && parental.forceTvListOnlyMode) {
        TvRemoteSheet(
            hasExternalDisplay = externalDisplay != null,
            tvName = externalDisplay?.name,
            pairedTvUrl = parental.pairedTvBaseUrl,
            playing = currentVideo,
            isPlaying = playerPlaying,
            progress = playbackProgress,
            onDismiss = { showTvRemote = false },
            onConnect = {
                showTvRemote = false
                connectTv()
            },
            onTogglePlay = { playerVm.togglePlayerPlayback() },
            onNext = { playerVm.playNextInQueue() },
            onStop = { playerVm.closePlayer() },
            onExitTvMode = {
                showTvRemote = false
                requestDisableTvMode()
            }
        )
    }

    if (showExitTvPin) {
        PinDialog(
            isFirstTimeSetup = false,
            title = "Desligar modo TV",
            subtitle = "Digite a senha dos pais. O vídeo volta a tocar no celular e, se a TV ainda estiver espelhando, abrimos o Smart View para desconectar.",
            onDismiss = { showExitTvPin = false },
            onVerifyPin = { pin ->
                val ok = tvMode.disableTvModeWithPin(pin)
                if (ok) showExitTvPin = false
                ok
            }
        )
    }

    if (showMiracastPin) {
        PinDialog(
            isFirstTimeSetup = false,
            title = "Conectar a TV",
            subtitle = "A tela está travada. Digite a senha dos pais para abrir a lista de TVs; a trava volta sozinha ao retornar ao KidTube.",
            onDismiss = { showMiracastPin = false },
            onVerifyPin = { pin ->
                val ok = activity?.let { tvMode.openMiracastWithPin(it, pin) } ?: false
                if (ok) showMiracastPin = false
                ok
            }
        )
    }

    if (showPairTvDialog) {
        PairTvDialog(
            discoveredTvs = discoveredTvs.map { it.name to it.baseUrl },
            onDismiss = { showPairTvDialog = false },
            onPair = { url, pin ->
                tvMode.pairWithTv(url, pin)
                showPairTvDialog = false
            }
        )
    }

    if (showTvSync) {
        TvSyncDialog(
            state = tvSyncState,
            preview = tvSyncPreview,
            discoveredTvs = tvSyncTvs,
            initialTvUrl = tvSyncInitialUrl,
            onCopy = { url, pin, options -> tvSync.copyTo(url, pin, options) },
            onDismiss = {
                showTvSync = false
                tvSync.reset()
            }
        )
    }

    if (showMirrorGuide) {
        TvModeSheet(
            onDismiss = { showMirrorGuide = false },
            settingsUnavailable = mirrorSettingsUnavailable,
            tvModeOn = parental.forceTvListOnlyMode,
            connected = externalDisplay != null,
            tvName = externalDisplay?.name,
            lastTvName = lastTvName,
            connectionLost = tvLost,
            kidLockActive = parental.isKidLockActive,
            onEnableTvMode = { tvMode.enableTvMode() },
            onDisableTvMode = {
                showMirrorGuide = false
                requestDisableTvMode()
            },
            onConnect = {
                showMirrorGuide = false
                connectTv()
            }
        )
    }
}

/** Onde o player único está sendo mostrado. */
private enum class PlayerMode { INLINE, MINI, FULLSCREEN }

/**
 * Página do vídeo (como no YouTube): player fixo e, embaixo, uma rolagem só com título,
 * ações e a fila. Deitado/tablet: player à esquerda e fila à direita.
 */
@Composable
private fun MobileWatchPage(
    video: Video,
    landscape: Boolean,
    activeChannel: ChannelWithVideos?,
    initialPositionMs: Long,
    queue: List<Video>,
    rating: Int,
    onRate: (Int) -> Unit,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    onSelectVideo: (Video) -> Unit,
    onPreviousChannel: () -> Unit,
    onNextChannel: () -> Unit,
    onOpenDialpad: () -> Unit,
    player: @Composable (Modifier) -> Unit
) {
    val info: @Composable () -> Unit = {
        WatchInfoRow(video = video, rating = rating, onRate = onRate, onMinimize = onMinimize, onClose = onClose)
    }
    val queueItems: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        if (activeChannel != null) {
            item(key = "zapper") {
                ChannelZapperBar(
                    activeChannel = activeChannel,
                    resumedFromMs = initialPositionMs,
                    onPreviousChannel = onPreviousChannel,
                    onNextChannel = onNextChannel,
                    onOpenDialpad = onOpenDialpad,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
        if (queue.isNotEmpty()) {
            item(key = "queue-title") {
                Text(
                    text = if (activeChannel != null) "Programação do canal" else "A seguir",
                    style = MaterialTheme.typography.titleSmall,
                    color = KidsColors.Primary,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp)
                )
            }
            itemsIndexed(queue, key = { _, it -> "q-${it.id}" }) { index, item ->
                WatchQueueRow(
                    video = item,
                    number = index + 1,
                    isCurrent = item.id == video.id,
                    onClick = { onSelectVideo(item) }
                )
            }
        }
    }

    if (landscape) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1.4f)
                    .fillMaxHeight()
                    .background(KidsColors.Surface, RoundedCornerShape(12.dp))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    player(Modifier.fillMaxHeight().aspectRatio(16f / 9f, matchHeightConstraintsFirst = true))
                }
                info()
            }
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(bottom = 12.dp),
                content = queueItems
            )
        }
    } else {
        Column(modifier = Modifier.fillMaxSize().background(KidsColors.Background)) {
            player(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                item(key = "info") { info() }
                queueItems()
            }
        }
    }
}

@Composable
private fun WatchInfoRow(
    video: Video,
    rating: Int,
    onRate: (Int) -> Unit,
    onMinimize: () -> Unit,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = video.channelOrAuthor ?: "KidTube",
                style = MaterialTheme.typography.bodySmall,
                color = KidsColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        RatingButtons(
            rating = rating,
            onLike = { onRate(1) },
            onDislike = { onRate(-1) },
            buttonSize = 44.dp
        )
        IconButton(onClick = onMinimize, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.ExpandMore, contentDescription = "Minimizar player")
        }
        IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = "Fechar player")
        }
    }
}

@Composable
private fun WatchQueueRow(
    video: Video,
    number: Int,
    isCurrent: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isCurrent) KidsColors.PrimaryContainer.copy(alpha = 0.45f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .width(132.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
        ) {
            VideoThumbnail(video = video, showLabel = false, modifier = Modifier.fillMaxSize())
            Surface(
                color = if (isCurrent) KidsColors.Primary else Color.Black.copy(alpha = 0.7f),
                shape = RoundedCornerShape(bottomEnd = 8.dp),
                modifier = Modifier.align(Alignment.TopStart)
            ) {
                Text(
                    text = if (isCurrent) "Tocando" else "$number",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = video.channelOrAuthor ?: "KidTube",
                style = MaterialTheme.typography.bodySmall,
                color = KidsColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Player encolhido acima da navegação, enquanto a criança/os pais olham outra aba. */
@Composable
private fun MiniPlayerBar(
    video: Video,
    isPlaying: Boolean,
    progress: Pair<Long, Long>,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    onClose: () -> Unit,
    player: @Composable (Modifier) -> Unit
) {
    Surface(color = KidsColors.Surface, tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Column {
            PlaybackLine(progress)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onExpand)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(112.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black)
                ) {
                    player(Modifier.fillMaxSize())
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = video.channelOrAuthor ?: "KidTube",
                        style = MaterialTheme.typography.bodySmall,
                        color = KidsColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onTogglePlay, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pausar" else "Tocar"
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Fechar player")
                }
            }
        }
    }
}

/** Linha fina de progresso (só leitura) no topo das barras "tocando". */
@Composable
private fun PlaybackLine(progress: Pair<Long, Long>) {
    val (pos, dur) = progress
    val fraction = if (dur > 0L) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    Box(
        Modifier
            .fillMaxWidth()
            .height(2.dp)
            .background(KidsColors.Border)
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .fillMaxHeight()
                .background(KidsColors.Primary)
        )
    }
}

/**
 * Modo Só TV: barra "tocando na TV" embaixo, acima da navegação (mesmo lugar do mini-player).
 * Tocar nela abre o controle completo; tocar/pausar e próximo ficam à mão na própria barra.
 */
@Composable
private fun NowOnTvBar(
    connectionLost: Boolean,
    lastTvName: String?,
    reconnectCountdown: Int,
    kidLockActive: Boolean,
    hasExternalDisplay: Boolean,
    tvName: String?,
    pairedTvUrl: String?,
    playing: Video?,
    isPlaying: Boolean,
    progress: Pair<Long, Long>,
    onOpenRemote: () -> Unit,
    onConnect: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit
) {
    val pairedOnly = !hasExternalDisplay && !pairedTvUrl.isNullOrBlank()
    val disconnected = !hasExternalDisplay && !pairedOnly
    Surface(color = KidsColors.Surface, tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Column {
            if (hasExternalDisplay && playing != null) {
                PlaybackLine(progress)
            } else {
                Box(Modifier.fillMaxWidth().height(1.dp).background(KidsColors.Border))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable(onClick = onOpenRemote)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Miniatura do que toca, com selo de TV; sem vídeo, só o ícone
                Box(
                    modifier = Modifier
                        .width(88.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (disconnected) Color(0xFF422006) else KidsColors.PrimaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    if (hasExternalDisplay && playing != null) {
                        VideoThumbnail(video = playing, showLabel = false, modifier = Modifier.fillMaxSize())
                        Surface(
                            color = Color.Black.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(topStart = 6.dp),
                            modifier = Modifier.align(Alignment.BottomEnd)
                        ) {
                            Icon(
                                Icons.Rounded.CastConnected,
                                contentDescription = null,
                                tint = KidsColors.Primary,
                                modifier = Modifier.padding(3.dp).size(14.dp)
                            )
                        }
                    } else {
                        Icon(
                            imageVector = when {
                                disconnected -> Icons.Rounded.Cast
                                else -> Icons.Rounded.CastConnected
                            },
                            contentDescription = null,
                            tint = if (disconnected) KidsColors.Warning else KidsColors.Primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            hasExternalDisplay && playing != null -> playing.title
                            hasExternalDisplay -> "TV conectada"
                            pairedOnly -> "Android TV pareada"
                            connectionLost -> "A TV desconectou"
                            else -> "Nenhuma TV conectada"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            hasExternalDisplay && playing != null -> "Na TV · ${tvName ?: "tela sem fio"}"

                            hasExternalDisplay -> "${tvName ?: "Tela sem fio"} · escolha um vídeo"

                            pairedOnly -> "Toque um vídeo para enviar à TV"

                            connectionLost && kidLockActive -> "Peça a um adulto para reconectar"

                            connectionLost && reconnectCountdown > 0 ->
                                "Reconectando à ${lastTvName ?: "TV"} em $reconnectCountdown s…"

                            connectionLost -> "Toque em Reconectar e escolha ${lastTvName ?: "a TV"}"

                            else -> "Modo TV: o vídeo só aparece na TV"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (disconnected) KidsColors.Warning else KidsColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                when {
                    hasExternalDisplay && playing != null -> {
                        IconButton(onClick = onTogglePlay, modifier = Modifier.size(48.dp)) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pausar na TV" else "Tocar na TV"
                            )
                        }
                        IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "Próximo vídeo na TV")
                        }
                    }

                    disconnected -> {
                        FilledTonalButton(onClick = onConnect, modifier = Modifier.heightIn(min = 44.dp)) {
                            Text(if (connectionLost) "Reconectar" else "Escolher TV")
                        }
                    }

                    else -> {
                        Icon(
                            Icons.Rounded.KeyboardArrowUp,
                            contentDescription = "Abrir controle da TV",
                            tint = KidsColors.TextSecondary,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

/** Controle completo da TV: o que toca, tempo, tocar/pausar, próximo, parar, trocar e sair. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TvRemoteSheet(
    hasExternalDisplay: Boolean,
    tvName: String?,
    pairedTvUrl: String?,
    playing: Video?,
    isPlaying: Boolean,
    progress: Pair<Long, Long>,
    onDismiss: () -> Unit,
    onConnect: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onStop: () -> Unit,
    onExitTvMode: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = KidsColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (hasExternalDisplay) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                    contentDescription = null,
                    tint = if (hasExternalDisplay) KidsColors.Primary else KidsColors.Warning
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Controle da TV", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = when {
                            hasExternalDisplay -> "Conectado a ${tvName ?: "tela sem fio"}"
                            !pairedTvUrl.isNullOrBlank() -> "Android TV pareada pela rede"
                            else -> "Nenhuma TV conectada"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = KidsColors.TextSecondary
                    )
                }
            }

            if (hasExternalDisplay && playing != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(12.dp))
                ) {
                    VideoThumbnail(video = playing, showLabel = false, modifier = Modifier.fillMaxSize())
                }
                Column {
                    Text(playing.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        playing.channelOrAuthor ?: "KidTube",
                        style = MaterialTheme.typography.bodySmall,
                        color = KidsColors.TextSecondary
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val (pos, dur) = progress
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50))) { PlaybackLine(progress) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(Formatters.formatDuration(pos), style = MaterialTheme.typography.labelSmall, color = KidsColors.TextSecondary)
                        Text(if (dur > 0L) Formatters.formatDuration(dur) else "--:--", style = MaterialTheme.typography.labelSmall, color = KidsColors.TextSecondary)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalIconButton(onClick = onStop, modifier = Modifier.size(56.dp)) {
                        Icon(Icons.Rounded.Stop, contentDescription = "Parar")
                    }
                    FilledIconButton(onClick = onTogglePlay, modifier = Modifier.size(72.dp)) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pausar" else "Tocar",
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    FilledTonalIconButton(onClick = onNext, modifier = Modifier.size(56.dp)) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Próximo")
                    }
                }
            } else {
                Text(
                    text = if (hasExternalDisplay || !pairedTvUrl.isNullOrBlank()) {
                        "Escolha um vídeo ou canal na lista para tocar na TV."
                    } else {
                        "No modo Só TV o vídeo e o som vão só para a TV. Conecte uma TV com espelhamento sem fio (Smart View / Miracast)."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = KidsColors.TextSecondary
                )
            }

            HorizontalDivider(color = KidsColors.Border)
            OutlinedButton(onClick = onConnect, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.Cast, contentDescription = null, tint = KidsColors.TextPrimary)
                Spacer(Modifier.width(8.dp))
                Text(if (hasExternalDisplay) "Trocar de TV" else "Escolher TV", color = KidsColors.TextPrimary)
            }
            TextButton(onClick = onExitTvMode, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp), tint = KidsColors.Warning)
                Spacer(Modifier.width(8.dp))
                Text("Desligar modo TV (senha dos pais)", color = KidsColors.Warning)
            }
        }
    }
}

/** Selo pequeno de estado no topo (Modo TV, Travado). */
@Composable
private fun StatusChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    warning: Boolean,
    contentDescription: String,
    onClick: () -> Unit
) {
    val tint = if (warning) KidsColors.Warning else KidsColors.Primary
    Surface(
        onClick = onClick,
        color = tint.copy(alpha = 0.16f),
        shape = RoundedCornerShape(999.dp),
        modifier = Modifier
            .heightIn(min = 32.dp)
            .semantics { this.contentDescription = contentDescription }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = tint)
        }
    }
}

/** Menu ⋮ "Mais opções": TV (Miracast) e Travar tela, cada um com o estado atual. */
@Composable
private fun MoreOptionsMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    tvModeOn: Boolean,
    tvConnected: Boolean,
    tvName: String?,
    kidLockActive: Boolean,
    onOpenTv: () -> Unit,
    onToggleLock: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = KidsColors.Surface
    ) {
        MenuOption(
            icon = if (tvConnected) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
            iconTint = when {
                tvModeOn && tvConnected -> KidsColors.Primary
                tvModeOn -> KidsColors.Warning
                else -> KidsColors.TextPrimary
            },
            title = "Assistir na TV",
            subtitle = when {
                tvModeOn && tvConnected -> "Modo TV ligado · ${tvName ?: "conectado"}"
                tvModeOn -> "Modo TV ligado · sem TV conectada"
                tvConnected -> "Espelhando em ${tvName ?: "uma TV"} · modo TV desligado"
                else -> "Desligado · Miracast / Smart View"
            },
            onClick = onOpenTv
        )
        HorizontalDivider(color = KidsColors.Border)
        MenuOption(
            icon = if (kidLockActive) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
            iconTint = if (kidLockActive) KidsColors.Warning else KidsColors.TextPrimary,
            title = if (kidLockActive) "Destravar tela" else "Travar tela",
            subtitle = if (kidLockActive) {
                "Travada: só sai do app com a senha dos pais"
            } else {
                "Não deixa sair do app até digitar a senha dos pais"
            },
            onClick = onToggleLock
        )
    }
}

@Composable
private fun MenuOption(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        leadingIcon = { Icon(icon, contentDescription = null, tint = iconTint) },
        text = {
            Column(Modifier.padding(vertical = 6.dp).widthIn(max = 260.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = KidsColors.TextSecondary)
            }
        },
        onClick = onClick,
        modifier = Modifier.heightIn(min = 56.dp)
    )
}

/**
 * "Assistir na TV": mostra se há TV conectada, liga/desliga o Modo TV num interruptor bem
 * visível (desligar pede a senha) e explica, passo a passo, como conectar pelo espelhamento.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TvModeSheet(
    onDismiss: () -> Unit,
    settingsUnavailable: Boolean,
    tvModeOn: Boolean,
    connected: Boolean,
    tvName: String?,
    lastTvName: String?,
    connectionLost: Boolean,
    kidLockActive: Boolean,
    onEnableTvMode: () -> Unit,
    onDisableTvMode: () -> Unit,
    onConnect: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = KidsColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Assistir na TV", style = MaterialTheme.typography.titleLarge)

            // 1) Situação agora
            val (statusIcon, statusColor, statusTitle, statusText) = when {
                connected -> TvStatus(
                    Icons.Rounded.CheckCircle,
                    KidsColors.Secondary,
                    "Conectado a ${tvName ?: "uma TV"}",
                    if (tvModeOn) "O vídeo e o som estão indo só para a TV." else "A TV está espelhando a tela inteira do celular. Ligue o Modo TV para o vídeo ir só para a TV."
                )

                connectionLost -> TvStatus(
                    Icons.Rounded.WarningAmber,
                    KidsColors.Warning,
                    "A TV desconectou",
                    if (kidLockActive) "Peça a um adulto para reconectar (pede a senha)." else "Vamos tentar reconectar à ${lastTvName ?: "última TV"}. Toque em “Reconectar” e escolha a TV na lista."
                )

                else -> TvStatus(
                    Icons.Rounded.Cast,
                    KidsColors.TextSecondary,
                    "Nenhuma TV conectada",
                    if (tvModeOn) "Com o Modo TV ligado nada toca no celular: conecte uma TV para assistir." else "Conecte uma TV para assistir na tela grande."
                )
            }
            Surface(
                color = statusColor.copy(alpha = 0.14f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(statusIcon, contentDescription = null, tint = statusColor, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(statusTitle, style = MaterialTheme.typography.titleSmall, color = KidsColors.TextPrimary)
                        Text(statusText, style = MaterialTheme.typography.bodySmall, color = KidsColors.TextSecondary)
                    }
                }
            }

            // 2) Interruptor do Modo TV
            Surface(
                color = KidsColors.Background,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (tvModeOn) KidsColors.Primary else KidsColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { if (tvModeOn) onDisableTvMode() else onEnableTvMode() }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (tvModeOn) "Modo TV: LIGADO" else "Modo TV: desligado",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (tvModeOn) KidsColors.Primary else KidsColors.TextPrimary
                        )
                        Text(
                            if (tvModeOn) {
                                "Vídeo e som só na TV; o celular vira controle. Para desligar, toque aqui (pede a senha dos pais)."
                            } else {
                                "Ligue para o vídeo e o som irem só para a TV e o celular virar controle remoto."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = KidsColors.TextSecondary
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = tvModeOn,
                        onCheckedChange = { on -> if (on) onEnableTvMode() else onDisableTvMode() }
                    )
                }
            }

            // 3) Ação principal
            Button(
                onClick = onConnect,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) {
                Icon(Icons.Rounded.Cast, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    when {
                        connected -> "Trocar de TV"
                        connectionLost && lastTvName != null -> "Reconectar à $lastTvName"
                        else -> "Escolher TV"
                    } + if (kidLockActive) " (senha)" else ""
                )
            }
            if (tvModeOn) {
                OutlinedButton(
                    onClick = onDisableTvMode,
                    border = BorderStroke(1.dp, KidsColors.Warning),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = KidsColors.Warning, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (connected) "Desligar modo TV e desconectar" else "Desligar modo TV",
                        color = KidsColors.Warning
                    )
                }
            }

            // 4) Passo a passo
            Text("Como conectar", style = MaterialTheme.typography.titleSmall)
            TvStep(
                Icons.Rounded.Tv,
                "1. Ligue a TV",
                "Smart TV, Roku, Fire TV ou adaptador com Espelhamento de tela (Miracast). Na Roku: Configurações › Sistema › Espelhamento de tela › Sempre permitir."
            )
            TvStep(
                Icons.Rounded.Wifi,
                "2. Wi-Fi ligado e TV por perto",
                "O celular conecta direto na TV; deixe o Wi-Fi do celular ligado."
            )
            TvStep(
                Icons.Rounded.Cast,
                "3. Toque em “Escolher TV”",
                "Na lista do Smart View, toque em ${lastTvName ?: "sua TV"}. Se a TV perguntar, aceite no controle dela."
            )
            TvStep(
                Icons.Rounded.CheckCircle,
                "4. Pronto",
                "Volte ao KidTube. A barra embaixo mostra o que toca na TV, com pausar e próximo."
            )

            // 5) Avisos
            Surface(
                color = KidsColors.Warning.copy(alpha = 0.12f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = KidsColors.Warning, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Importante", style = MaterialTheme.typography.titleSmall, color = KidsColors.Warning)
                    }
                    Text("• Com o Modo TV ligado, o vídeo NUNCA aparece no celular. Sem TV conectada, nada toca.", style = MaterialTheme.typography.bodySmall)
                    Text("• Se a conexão cair, o KidTube abre a lista de TVs para reconectar à última TV.", style = MaterialTheme.typography.bodySmall)
                    Text("• Para parar de vez: “Desligar modo TV” (senha dos pais) e toque em Desconectar no Smart View.", style = MaterialTheme.typography.bodySmall)
                    Text("• Chromecast/Google Cast é outra tecnologia e não aparece nesta lista.", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (settingsUnavailable) {
                Text(
                    "Não foi possível abrir a lista de TVs. Abra o painel rápido do celular e toque em Smart View, Transmitir ou Tela sem fio.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

private data class TvStatus(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val color: Color,
    val title: String,
    val text: String
)

@Composable
private fun TvStep(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .size(36.dp)
                .background(KidsColors.PrimaryContainer, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = KidsColors.Primary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(text, style = MaterialTheme.typography.bodySmall, color = KidsColors.TextSecondary)
        }
    }
}

@Composable
private fun FeedTabContent(
    videos: List<Video>,
    playlists: List<ChannelWithVideos>,
    canManage: Boolean,
    onPlay: (Video) -> Unit,
    onAddToPlaylist: (Long, Long) -> Unit,
    onDelete: (Long) -> Unit,
    onAddFirstVideo: () -> Unit,
    stats: Map<Long, VideoStats>,
    onDownload: (Long) -> Unit,
    onRemoveDownload: (Long) -> Unit
) {
    if (videos.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                KidTubeEmblem(size = 64.dp)
                Text("Nenhum vídeo no catálogo", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Adicione links do YouTube ou escolha vídeos salvos no aparelho para montar o feed seguro.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (canManage) {
                    Button(onClick = onAddFirstVideo) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Adicionar primeiro vídeo")
                    }
                } else {
                    OutlinedButton(onClick = onAddFirstVideo) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Área dos pais")
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(videos, key = { it.id }) { video ->
            FeedVideoCard(
                video = video,
                playlists = playlists,
                canManage = canManage,
                onPlay = { onPlay(video) },
                onAddToPlaylist = { plId -> onAddToPlaylist(plId, video.id) },
                onDelete = { onDelete(video.id) },
                onDownload = { onDownload(video.id) },
                onRemoveDownload = { onRemoveDownload(video.id) },
                rating = stats[video.id]?.rating ?: 0
            )
        }
    }
}

@Composable
private fun PlaylistsTabContent(
    playlists: List<ChannelWithVideos>,
    selectedPlaylistId: Long?,
    canManage: Boolean,
    onSelectPlaylist: (Long?) -> Unit,
    onTuneChannel: (ChannelWithVideos) -> Unit,
    onPlayProgram: (ChannelWithVideos, Video) -> Unit,
    onEditChannel: (Channel) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    onCreatePlaylist: () -> Unit
) {
    val active = playlists.firstOrNull { it.channel.id == selectedPlaylistId }
    if (active != null) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChannelLogoBadge(
                        channelNumber = active.channel.channelNumber,
                        iconKey = active.channel.iconKey,
                        colorHex = active.channel.colorHex,
                        size = 40.dp
                    )
                    Column {
                        Text(active.channel.name, style = MaterialTheme.typography.titleLarge)
                        Text("Canal ${formatChannelNumber(active.channel.channelNumber)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                TextButton(onClick = { onSelectPlaylist(null) }) { Text("Todas") }
            }
            if (active.videos.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Playlist vazia. Adicione vídeos no Feed.", style = MaterialTheme.typography.bodySmall)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(active.videos, key = { it.id }) { vid ->
                        FeedVideoCard(
                            video = vid,
                            playlists = playlists,
                            canManage = false,
                            onPlay = { onPlayProgram(active, vid) }
                        )
                    }
                }
            }
        }
        return
    }

    if (playlists.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Nenhuma playlist/canal criado", style = MaterialTheme.typography.titleLarge)
                if (canManage) {
                    Button(onClick = onCreatePlaylist) { Text("Criar canal / playlist") }
                }
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(playlists, key = { it.channel.id }) { pwv ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectPlaylist(pwv.channel.id) },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, KidsColors.Border),
                colors = CardDefaults.cardColors(containerColor = KidsColors.Surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            ChannelLogoBadge(
                                channelNumber = pwv.channel.channelNumber,
                                iconKey = pwv.channel.iconKey,
                                colorHex = pwv.channel.colorHex,
                                size = 44.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pwv.channel.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "Canal ${formatChannelNumber(pwv.channel.channelNumber)} • ${pwv.videos.size} vídeo(s)",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        if (canManage) {
                            IconButton(onClick = { onEditChannel(pwv.channel) }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Editar canal", tint = KidsColors.TextSecondary)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (pwv.videos.isNotEmpty()) {
                            TextButton(onClick = { onTuneChannel(pwv) }) {
                                Text("Sintonizar")
                            }
                        }
                        if (canManage) {
                            TextButton(onClick = { onDeletePlaylist(pwv.channel.id) }) {
                                Text("Excluir", color = KidsColors.Danger)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryTabContent(
    history: List<HistoryItem>,
    canClear: Boolean,
    onPlay: (Video) -> Unit,
    onClearHistory: () -> Unit
) {
    if (history.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Nenhum vídeo assistido ainda.", style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    Column(modifier = Modifier.fillMaxSize()) {
        if (canClear) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onClearHistory) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Limpar histórico")
                }
            }
        }
        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(history, key = { it.history.id }) { item ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPlay(item.video) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, KidsColors.Border),
                    colors = CardDefaults.cardColors(containerColor = KidsColors.Surface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.video.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "Assistido em ${Formatters.formatTimestamp(item.history.watchedAt)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        TextButton(onClick = { onPlay(item.video) }) { Text("Assistir") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ParentsTabContent(
    hasPin: Boolean,
    isKidLockActive: Boolean,
    forceTvListOnly: Boolean,
    hasExternalDisplay: Boolean,
    pairedTvUrl: String?,
    storage: StorageSnapshot,
    isDeviceOwner: Boolean,
    onOpenAddVideo: () -> Unit,
    onOpenCreatePlaylist: () -> Unit,
    onConfigurePin: () -> Unit,
    onActivateKidLock: () -> Unit,
    onToggleForceTvOnly: (Boolean) -> Unit,
    onOpenMiracast: () -> Unit,
    onOpenPairTv: () -> Unit,
    onUnpairTv: () -> Unit,
    onCopyLibraryToTv: () -> Unit,
    onAdjustQuotaMb: (Int) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, KidsColors.Border),
                colors = CardDefaults.cardColors(containerColor = KidsColors.Surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Trava Parental (Modo Criança)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (isDeviceOwner) {
                            "Modo Kiosk completo (Device Owner ativo): bloqueia saída até com botão Home."
                        } else {
                            "Usa Fixação de Tela do Android (startLockTask) + senha dos pais para não sair nem mexer nos ajustes."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onConfigurePin,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (hasPin) "Alterar senha" else "Criar senha", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Button(
                            onClick = onActivateKidLock,
                            colors = ButtonDefaults.buttonColors(containerColor = KidsColors.Warning, contentColor = Color.Black),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Travar tela", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (!isDeviceOwner) {
                        val ctx = LocalContext.current
                        Text(
                            "Travada, a tela só destrava com a senha dos pais, e o KidTube volta a se fixar " +
                                "se alguém desafixar pelo gesto do Android. Para fechar de vez esse atalho, " +
                                "ligue “Pedir PIN antes de desafixar” em Segurança > Fixar aplicativos.",
                            style = MaterialTheme.typography.bodySmall,
                            color = KidsColors.TextSecondary
                        )
                        TextButton(onClick = {
                            runCatching {
                                ctx.startActivity(
                                    android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)
                                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }) {
                            Text("Abrir ajustes de segurança do Android")
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, KidsColors.Border),
                colors = CardDefaults.cardColors(containerColor = KidsColors.Surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("TV & Espelhamento Miracast", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Modo TV (vídeo só na TV)", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Ligado: vídeo e som só na TV (espelhamento Miracast/Smart View ou Android TV pareada) e o celular vira controle. Desligar pede a senha.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Switch(checked = forceTvListOnly, onCheckedChange = onToggleForceTvOnly)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onOpenMiracast,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Cast, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (hasExternalDisplay) "Miracast ativo" else "Miracast", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (pairedTvUrl == null) {
                            OutlinedButton(
                                onClick = onOpenPairTv,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Conectar TV", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        } else {
                            OutlinedButton(
                                onClick = onUnpairTv,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Desconectar", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, KidsColors.Border),
                colors = CardDefaults.cardColors(containerColor = KidsColors.Surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Levar para a TV", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Copie os vídeos, canais e curtidas deste celular para a TV com KidTube, pelo Wi-Fi. " +
                            "Na TV, abra Configurar c/ Celular.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(onClick = onCopyLibraryToTv, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Tv, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copiar biblioteca para a TV", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, KidsColors.Border),
                colors = CardDefaults.cardColors(containerColor = KidsColors.Surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Catálogo e Canais", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onOpenAddVideo,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("+ Vídeo", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onOpenCreatePlaylist,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("+ Canal / Lista", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        item {
            StorageStatusCard(
                snapshot = storage,
                onAdjustQuotaMb = onAdjustQuotaMb
            )
        }
    }
}

@Composable
private fun PairTvDialog(
    discoveredTvs: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onPair: (url: String, pin: String) -> Unit
) {
    var selectedTvUrl by remember(discoveredTvs) { mutableStateOf(discoveredTvs.firstOrNull()?.second) }
    var manualEntry by remember { mutableStateOf(false) }
    var tvUrl by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Conectar na Android TV") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                if (discoveredTvs.isNotEmpty()) {
                    Text("Escolha sua TV na rede:", style = MaterialTheme.typography.bodySmall)
                    discoveredTvs.forEach { (name, url) ->
                        OutlinedButton(onClick = {
                            selectedTvUrl = url
                            manualEntry = false
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (selectedTvUrl == url) "✓ $name" else name)
                        }
                    }
                    TextButton(onClick = { manualEntry = !manualEntry }) {
                        Text(if (manualEntry) "Escolher TV encontrada" else "TV não aparece? Digitar endereço")
                    }
                } else {
                    Text(
                        "Deixe a TV e o celular na mesma rede Wi-Fi. Abra Configurar pelo Celular na TV; ela aparecerá aqui automaticamente.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(onClick = { manualEntry = !manualEntry }) {
                        Text(if (manualEntry) "Voltar" else "Digitar endereço da TV")
                    }
                }
                if (manualEntry) {
                    OutlinedTextField(
                        value = tvUrl,
                        onValueChange = { tvUrl = it },
                        label = { Text("Endereço da TV") },
                        placeholder = { Text("http://192.168.1.50:8787") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it },
                    label = { Text("Senha dos pais da TV") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val targetUrl = if (manualEntry) tvUrl.trim() else selectedTvUrl.orEmpty()
                    if (targetUrl.startsWith("http") && pin.length >= 4) {
                        onPair(targetUrl, pin.trim())
                    }
                }
            ) { Text("Conectar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

private enum class ParentSection(val label: String) {
    ADD("Adicionar"),
    INSIGHTS("Gostos"),
    SETTINGS("Ajustes")
}

/** Área dos pais (liberada pelo PIN): adicionar vídeos, o que a criança gostou e ajustes. */
@Composable
private fun ParentArea(
    parents: ParentsViewModel,
    searchVm: YouTubeSearchViewModel,
    insights: ParentInsights,
    ytSearch: YouTubeSearchUiState,
    allVideos: List<Video>,
    playlists: List<ChannelWithVideos>,
    section: ParentSection,
    onSectionChange: (ParentSection) -> Unit,
    onPickLocalVideos: (playlistId: Long?) -> Unit,
    settingsContent: @Composable () -> Unit
) {
    val catalogByYtId = remember(allVideos) {
        allVideos.filter { !it.youtubeId.isNullOrBlank() }.associateBy { it.youtubeId!! }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        androidx.compose.material3.TabRow(
            selectedTabIndex = section.ordinal,
            containerColor = KidsColors.Surface
        ) {
            ParentSection.entries.forEach { s ->
                androidx.compose.material3.Tab(
                    selected = section == s,
                    onClick = {
                        onSectionChange(s)
                        parents.touchParentSession()
                    },
                    text = { Text(s.label, maxLines = 1) },
                    icon = {
                        Icon(
                            imageVector = when (s) {
                                ParentSection.ADD -> Icons.Rounded.Add
                                ParentSection.INSIGHTS -> Icons.Rounded.ThumbUp
                                ParentSection.SETTINGS -> Icons.Rounded.Settings
                            },
                            contentDescription = null
                        )
                    }
                )
            }
        }
        Box(modifier = Modifier.weight(1f)) {
            when (section) {
                ParentSection.ADD -> YouTubeSearchPanel(
                    state = ytSearch,
                    catalogByYoutubeId = catalogByYtId,
                    playlists = playlists,
                    interests = insights.interests,
                    onSearch = { searchVm.searchYouTube(it) },
                    onLoadMore = { searchVm.loadMoreYouTube() },
                    onAdd = { result, download, plId -> parents.addFromYouTubeSearch(result, download, plId) },
                    onDownloadExisting = { parents.downloadVideo(it) },
                    onAddLink = { url, plId -> parents.addYouTubeVideo(url, null, plId) },
                    onPickLocal = onPickLocalVideos,
                    modifier = Modifier.fillMaxSize(),
                    onActivity = { parents.touchParentSession() }
                )

                ParentSection.INSIGHTS -> ParentInsightsPanel(
                    insights = insights,
                    onClearStats = { parents.clearKidStats() },
                    modifier = Modifier.fillMaxSize()
                )

                ParentSection.SETTINGS -> settingsContent()
            }
        }
    }
}
