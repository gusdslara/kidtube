package com.kidstv.app.ui

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.view.Display
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kidstv.app.KidsTvApplication
import com.kidstv.app.data.db.PlaylistWithVideos
import com.kidstv.app.data.db.VideoEntity
import com.kidstv.app.data.db.VideoStatsEntity
import com.kidstv.app.data.recommend.Recommender
import com.kidstv.app.data.recommend.ScoredVideo
import com.kidstv.app.data.recommend.TasteProfile
import com.kidstv.app.data.youtube.YouTubeSearchResult
import com.kidstv.app.data.youtube.YouTubeService
import org.schabi.newpipe.extractor.Page
import com.kidstv.app.data.db.VideoSourceType
import com.kidstv.app.data.db.WatchHistoryWithVideo
import com.kidstv.app.data.security.KioskLockController
import com.kidstv.app.data.security.ParentalState
import com.kidstv.app.data.storage.StorageSnapshot
import com.kidstv.app.player.ExternalDisplayMonitor
import com.kidstv.app.server.DiscoveredTv
import com.kidstv.app.server.TvLocalServer
import com.kidstv.app.server.TvRemoteClient
import com.kidstv.app.server.TvRemoteCommand
import com.kidstv.app.util.DeviceUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TvQrSessionState(
    val isRunning: Boolean = false,
    val url: String? = null,
    val qrBitmap: Bitmap? = null,
    val error: String? = null
)

data class YouTubeSearchUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val results: List<YouTubeSearchResult> = emptyList(),
    val nextPage: Page? = null,
    val error: String? = null,
    val searched: Boolean = false
)

/** O que os pais veem sobre o gosto da criança. */
data class ParentInsights(
    val liked: List<VideoEntity> = emptyList(),
    val disliked: List<VideoEntity> = emptyList(),
    val mostWatched: List<Pair<VideoEntity, VideoStatsEntity>> = emptyList(),
    val oftenSkipped: List<Pair<VideoEntity, VideoStatsEntity>> = emptyList(),
    val topRecommended: List<ScoredVideo> = emptyList(),
    val interests: List<String> = emptyList(),
    val totalWatchMs: Long = 0L,
    val totalPlays: Int = 0
)

/** Acompanha uma "sessão" de assistir um vídeo para aprender do que a criança gosta. */
private class PlaybackSession(val videoId: Long) {
    var watchedMs = 0L
    var lastPosMs = -1L
    var maxPosMs = 0L
    var durationMs = 0L
    var ended = false
    var receivedProgress = false
}

class KidsTvViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = (application as KidsTvApplication).repository
    private val displayMonitor = ExternalDisplayMonitor(application)
    private val tvRemoteClient = TvRemoteClient(application)
    private var localServer: TvLocalServer? = null

    val isAndroidTv: Boolean = DeviceUtils.isAndroidTv(application)

    val parentalState: StateFlow<ParentalState> = repo.parentalPrefs.state
    val externalDisplay: StateFlow<Display?> = displayMonitor.externalDisplay
    val discoveredTvs: StateFlow<List<DiscoveredTv>> = tvRemoteClient.discoveredTvs

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val allVideos: StateFlow<List<VideoEntity>> = repo.allVideos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val stats: StateFlow<Map<Long, VideoStatsEntity>> = repo.allStats
        .map { list -> list.associateBy { it.videoId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** Catálogo ordenado pelo algoritmo de recomendação (o que a criança vê no Início). */
    val recommended: StateFlow<List<ScoredVideo>> = combine(allVideos, stats) { videos, st ->
        Recommender.rank(videos, st)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val recommendedVideos: StateFlow<List<VideoEntity>> = recommended
        .map { list -> list.map { it.video } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val tasteProfile: StateFlow<TasteProfile> = combine(allVideos, stats) { videos, st ->
        Recommender.buildProfile(videos, st)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TasteProfile(emptyMap(), emptyMap()))

    val insights: StateFlow<ParentInsights> = combine(allVideos, stats, recommended) { videos, st, rec ->
        val byId = videos.associateBy { it.id }
        val withStats = st.values.mapNotNull { s -> byId[s.videoId]?.let { it to s } }
        ParentInsights(
            liked = withStats.filter { it.second.rating > 0 }.sortedByDescending { it.second.ratedAt }.map { it.first },
            disliked = withStats.filter { it.second.rating < 0 }.sortedByDescending { it.second.ratedAt }.map { it.first },
            mostWatched = withStats.filter { it.second.totalWatchMs > 0 }
                .sortedByDescending { it.second.totalWatchMs }.take(10),
            oftenSkipped = withStats.filter { it.second.playCount >= 2 && it.second.skipCount * 2 >= it.second.playCount }
                .sortedByDescending { it.second.skipCount }.take(10),
            topRecommended = rec.filter { (st[it.video.id]?.rating ?: 0) >= 0 }.take(8),
            interests = Recommender.buildProfile(videos, st).topInterests(),
            totalWatchMs = withStats.sumOf { it.second.totalWatchMs },
            totalPlays = withStats.sumOf { it.second.playCount }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ParentInsights())

    val downloadProgress: StateFlow<Map<Long, Float>> = repo.downloads.progress

    val filteredVideos: StateFlow<List<VideoEntity>> = combine(recommendedVideos, _searchQuery) { list, q ->
        val clean = q.trim()
        if (clean.isEmpty()) list
        else list.filter {
            it.title.contains(clean, ignoreCase = true) ||
                (it.channelOrAuthor?.contains(clean, ignoreCase = true) == true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlists: StateFlow<List<PlaylistWithVideos>> = repo.allPlaylists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<WatchHistoryWithVideo>> = repo.recentHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _storageSnapshot = MutableStateFlow(repo.getStorageSnapshot())
    val storageSnapshot: StateFlow<StorageSnapshot> = _storageSnapshot.asStateFlow()

    private val _currentVideo = MutableStateFlow<VideoEntity?>(null)
    val currentVideo: StateFlow<VideoEntity?> = _currentVideo.asStateFlow()

    private val _activeChannelId = MutableStateFlow<Long?>(null)
    val activeChannelId: StateFlow<Long?> = _activeChannelId.asStateFlow()

    private val _initialSeekPositionMs = MutableStateFlow(0L)
    val initialSeekPositionMs: StateFlow<Long> = _initialSeekPositionMs.asStateFlow()

    private val _activeQueue = MutableStateFlow<List<VideoEntity>>(emptyList())
    val activeQueue: StateFlow<List<VideoEntity>> = _activeQueue.asStateFlow()

    private val _isFullscreen = MutableStateFlow(false)
    val isFullscreen: StateFlow<Boolean> = _isFullscreen.asStateFlow()

    private val _tvQrState = MutableStateFlow(TvQrSessionState())
    val tvQrState: StateFlow<TvQrSessionState> = _tvQrState.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private var livePlaybackPosMs: Long = 0L
    private var lastSavedChannelPersistTimeMs: Long = 0L
    private var playbackSession: PlaybackSession? = null

    // ---- Sessão dos pais (liberada com o PIN, expira sozinha) ----
    private val _parentUnlocked = MutableStateFlow(false)
    val parentUnlocked: StateFlow<Boolean> = _parentUnlocked.asStateFlow()
    private var parentTimeoutJob: Job? = null

    // ---- Busca no YouTube (só pais) ----
    private val _ytSearch = MutableStateFlow(YouTubeSearchUiState())
    val ytSearch: StateFlow<YouTubeSearchUiState> = _ytSearch.asStateFlow()
    private var ytSearchJob: Job? = null

    private val tvPrefs = application.getSharedPreferences("kidtube_tv", android.content.Context.MODE_PRIVATE)
    private val _lastTvName = MutableStateFlow(tvPrefs.getString(KEY_LAST_TV, null))
    /** Nome da última TV usada no modo TV (para "Reconectar à …"). */
    val lastTvName: StateFlow<String?> = _lastTvName.asStateFlow()
    // Abriu o app com o Modo TV ligado, sem TV, mas já houve uma TV: também tenta reconectar
    private val _tvConnectionLost = MutableStateFlow(
        !isAndroidTv && repo.parentalPrefs.state.value.forceTvListOnlyMode &&
            externalDisplay.value == null && tvPrefs.getString(KEY_LAST_TV, null) != null
    )
    /** Modo TV ligado e a TV caiu sem os pais desligarem: o app tenta reconectar na última. */
    val tvConnectionLost: StateFlow<Boolean> = _tvConnectionLost.asStateFlow()
    private var intentionalTvDisconnect = false

    init {
        viewModelScope.launch {
            repo.downloads.events.collect { msg ->
                if (msg != null) {
                    _feedbackMessage.value = msg
                    repo.downloads.consumeEvent()
                    refreshStorageSnapshot()
                }
            }
        }
        viewModelScope.launch {
            repo.localVideosSizeBytes.collect { refreshStorageSnapshot() }
        }
        viewModelScope.launch {
            parentalState.collect { refreshStorageSnapshot() }
        }
        if (!isAndroidTv) {
            tvRemoteClient.startDiscovery()
        }
        // Modo TV: lembra a última TV e percebe quando a conexão cai sem ninguém ter desligado
        viewModelScope.launch {
            var wasConnected = externalDisplay.value != null
            externalDisplay.collect { display ->
                if (display != null) {
                    display.name?.takeIf { it.isNotBlank() }?.let { name ->
                        _lastTvName.value = name
                        tvPrefs.edit().putString(KEY_LAST_TV, name).apply()
                    }
                    _tvConnectionLost.value = false
                } else if (wasConnected && parentalState.value.forceTvListOnlyMode && !intentionalTvDisconnect) {
                    _tvConnectionLost.value = true
                }
                if (display == null) intentionalTvDisconnect = false
                wasConnected = display != null
            }
        }
    }


    fun refreshStorageSnapshot() {
        _storageSnapshot.value = repo.getStorageSnapshot()
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    fun showFeedback(message: String) {
        _feedbackMessage.value = message
    }

    fun playVideo(video: VideoEntity, queue: List<VideoEntity> = recommendedVideos.value) {
        flushActiveChannelState()
        _activeChannelId.value = null
        _initialSeekPositionMs.value = 0L
        livePlaybackPosMs = 0L
        playVideoInternal(video, queue, startMs = 0L)
    }

    /**
     * Cable TV Channel Mode:
     * Tunes a playlist as a TV channel. Resumes strictly from the video and timestamp
     * where the user stopped watching that channel (unless an explicit program is chosen).
     */
    fun tuneChannel(
        channel: PlaylistWithVideos,
        explicitVideo: VideoEntity? = null,
        explicitStartMs: Long? = null
    ) {
        if (channel.videos.isEmpty()) {
            _feedbackMessage.value = "Canal ${channel.playlist.channelNumber} (${channel.playlist.name}) está vazio."
            return
        }

        // Persist outgoing channel's exact stopped position before switching
        flushActiveChannelState()

        val targetVideo: VideoEntity
        val resumeMs: Long
        if (explicitVideo != null) {
            targetVideo = explicitVideo
            resumeMs = explicitStartMs ?: 0L
        } else {
            val savedId = channel.playlist.lastVideoId
            val savedMatch = savedId?.let { id -> channel.videos.firstOrNull { it.id == id } }
            if (savedMatch != null) {
                targetVideo = savedMatch
                resumeMs = channel.playlist.lastPositionMs.coerceAtLeast(0L)
            } else {
                targetVideo = channel.videos.first()
                resumeMs = 0L
            }
        }

        _activeChannelId.value = channel.playlist.id
        _initialSeekPositionMs.value = resumeMs
        livePlaybackPosMs = resumeMs

        viewModelScope.launch {
            repo.saveChannelPlaybackState(channel.playlist.id, targetVideo.id, resumeMs)
        }
        playVideoInternal(targetVideo, channel.videos, startMs = resumeMs)
    }

    fun tuneChannelByNumber(channelNumber: Int): Boolean {
        val match = playlists.value.firstOrNull { it.playlist.channelNumber == channelNumber }
        if (match == null) {
            _feedbackMessage.value = "Canal $channelNumber não encontrado."
            return false
        }
        tuneChannel(match)
        return true
    }

    fun nextChannel() {
        val channels = playlists.value.filter { it.videos.isNotEmpty() }
            .sortedBy { it.playlist.channelNumber }
        if (channels.isEmpty()) {
            _feedbackMessage.value = "Nenhum canal com vídeos cadastrado."
            return
        }
        val currentChId = _activeChannelId.value
        val idx = channels.indexOfFirst { it.playlist.id == currentChId }
        val next = if (idx < 0) channels.first() else channels[(idx + 1) % channels.size]
        tuneChannel(next)
    }

    fun previousChannel() {
        val channels = playlists.value.filter { it.videos.isNotEmpty() }
            .sortedBy { it.playlist.channelNumber }
        if (channels.isEmpty()) {
            _feedbackMessage.value = "Nenhum canal com vídeos cadastrado."
            return
        }
        val currentChId = _activeChannelId.value
        val idx = channels.indexOfFirst { it.playlist.id == currentChId }
        val prev = if (idx < 0) channels.last() else channels[(idx - 1 + channels.size) % channels.size]
        tuneChannel(prev)
    }

    private fun playVideoInternal(video: VideoEntity, queue: List<VideoEntity>, startMs: Long) {
        finishPlaybackSession()
        playbackSession = PlaybackSession(video.id).apply { lastPosMs = startMs; maxPosMs = startMs }
        val pState = parentalState.value
        val hasExternalDisplay = externalDisplay.value != null

        if (!isAndroidTv && pState.forceTvListOnlyMode) {
            when {
                hasExternalDisplay -> {
                    _currentVideo.value = video
                    _playbackProgress.value = startMs to video.durationMs
                    _activeQueue.value = if (queue.isNotEmpty()) queue else listOf(video)
                    viewModelScope.launch { repo.recordWatchProgress(video.id, startMs, video.durationMs) }
                }
                !pState.pairedTvBaseUrl.isNullOrBlank() -> {
                    if (video.sourceType != VideoSourceType.YOUTUBE) {
                        _currentVideo.value = null
                        _feedbackMessage.value =
                            "Vídeos locais do celular tocam na TV via Miracast ou após enviar para a TV via QR Code."
                        return
                    }
                    viewModelScope.launch {
                        val res = tvRemoteClient.sendPlayYouTubeToTv(
                            baseUrl = pState.pairedTvBaseUrl,
                            youtubeUrl = video.youtubeUrl ?: video.youtubeId.orEmpty(),
                            title = video.title
                        )
                        res.fold(
                            onSuccess = {
                                _feedbackMessage.value = "Enviado para a Android TV: ${video.title}"
                                repo.recordWatchProgress(video.id, startMs, video.durationMs)
                            },
                            onFailure = {
                                _feedbackMessage.value = it.message ?: "Não foi possível enviar para a TV."
                            }
                        )
                    }
                }
                else -> {
                    _currentVideo.value = null
                    _feedbackMessage.value =
                        "Modo Só TV ativo: conecte o Miracast ou pareie sua Android TV para reproduzir na TV."
                }
            }
            return
        }

        _currentVideo.value = video
        _playbackProgress.value = startMs to video.durationMs
        _activeQueue.value = if (queue.isNotEmpty()) queue else listOf(video)
        viewModelScope.launch {
            repo.recordWatchProgress(video.id, startMs, video.durationMs)
        }
    }

    fun playNextInQueue() {
        val current = _currentVideo.value ?: return
        val queue = _activeQueue.value
        if (queue.isEmpty()) return
        val idx = queue.indexOfFirst { it.id == current.id }
        val chId = _activeChannelId.value
        val next = if (chId != null) {
            if (idx >= 0 && idx + 1 < queue.size) queue[idx + 1] else queue.firstOrNull()
        } else {
            // Fora dos canais, a fila automática pula vídeos marcados com "não gostei"
            val st = stats.value
            val ordered = if (idx >= 0) queue.drop(idx + 1) + queue.take(idx) else queue
            ordered.firstOrNull { (st[it.id]?.rating ?: 0) >= 0 } ?: ordered.firstOrNull()
        }

        if (chId != null && next != null) {
            val channel = playlists.value.firstOrNull { it.playlist.id == chId }
            if (channel != null) {
                _initialSeekPositionMs.value = 0L
                livePlaybackPosMs = 0L
                viewModelScope.launch {
                    repo.saveChannelPlaybackState(chId, next.id, 0L)
                }
                playVideoInternal(next, queue, startMs = 0L)
                return
            }
        }

        if (next != null && next.id != current.id) {
            playVideo(next, queue)
        }
    }

    /** O player avisou que o vídeo terminou: conta como "assistiu até o fim" e segue a fila. */
    fun onVideoEnded() {
        playbackSession?.ended = true
        playNextInQueue()
    }

    private fun finishPlaybackSession() {
        val s = playbackSession ?: return
        playbackSession = null
        if (!s.receivedProgress && !s.ended) return // não chegou a tocar (erro, só enviado à TV etc.)
        val completed = s.ended || (s.durationMs > 0L && s.maxPosMs >= s.durationMs * 9 / 10)
        val skipped = !completed && s.watchedMs < 20_000L &&
            (s.durationMs <= 0L || s.watchedMs < s.durationMs / 2)
        viewModelScope.launch {
            repo.recordPlaybackSession(s.videoId, s.watchedMs, completed, skipped)
        }
    }

    fun closePlayer() {
        finishPlaybackSession()
        flushActiveChannelState()
        _currentVideo.value = null
        _activeChannelId.value = null
        _initialSeekPositionMs.value = 0L
        _isFullscreen.value = false
    }

    fun toggleFullscreen() {
        _isFullscreen.value = !_isFullscreen.value
    }

    fun setFullscreen(fullscreen: Boolean) {
        _isFullscreen.value = fullscreen
    }

    // Comandos para o player que estiver tocando (mini-player do celular ou a TV via Miracast)
    private val _playerCommands = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    /** Cada emissão alterna tocar/pausar no player ativo. */
    val playerToggleRequests: SharedFlow<Unit> = _playerCommands.asSharedFlow()
    private val _playerPlaying = MutableStateFlow(true)
    val playerPlaying: StateFlow<Boolean> = _playerPlaying.asStateFlow()

    // Posição/duração do vídeo atual (para a barra "tocando" e o controle da TV)
    private val _playbackProgress = MutableStateFlow(0L to 0L)
    val playbackProgress: StateFlow<Pair<Long, Long>> = _playbackProgress.asStateFlow()

    fun togglePlayerPlayback() {
        _playerCommands.tryEmit(Unit)
    }

    fun onPlayerPlayingChanged(playing: Boolean) {
        _playerPlaying.value = playing
    }

    fun onVideoProgress(videoId: Long, positionMs: Long, durationMs: Long) {
        if (videoId != _currentVideo.value?.id) return // callback atrasado de um vídeo anterior
        _playbackProgress.value = positionMs.coerceAtLeast(0L) to durationMs.coerceAtLeast(0L)
        playbackSession?.takeIf { it.videoId == videoId }?.let { s ->
            if (s.lastPosMs >= 0L) {
                val delta = positionMs - s.lastPosMs
                if (delta in 1..6_000) s.watchedMs += delta
            }
            s.lastPosMs = positionMs
            s.maxPosMs = maxOf(s.maxPosMs, positionMs)
            if (durationMs > 0L) s.durationMs = durationMs
            if (positionMs > 0L) s.receivedProgress = true
        }
        livePlaybackPosMs = positionMs.coerceAtLeast(0L)
        val chId = _activeChannelId.value
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            repo.recordWatchProgress(videoId, positionMs, durationMs)
            if (chId != null && now - lastSavedChannelPersistTimeMs >= 2500L) {
                lastSavedChannelPersistTimeMs = now
                repo.saveChannelPlaybackState(chId, videoId, livePlaybackPosMs)
            }
        }
    }

    fun flushChannelProgressNow() {
        flushActiveChannelState()
    }

    private fun flushActiveChannelState() {
        val chId = _activeChannelId.value ?: return
        val vidId = _currentVideo.value?.id ?: return
        val pos = livePlaybackPosMs.coerceAtLeast(0L)
        viewModelScope.launch {
            repo.saveChannelPlaybackState(chId, vidId, pos)
        }
    }

    fun addYouTubeVideo(rawUrl: String, customTitle: String?, playlistId: Long?) {
        touchParentSession()
        viewModelScope.launch {
            _isBusy.value = true
            val res = repo.addYouTubeVideo(
                rawUrl = rawUrl,
                customTitle = customTitle,
                playlistId = playlistId,
                addedFrom = if (isAndroidTv) "TV" else "MOBILE"
            )
            _isBusy.value = false
            res.fold(
                onSuccess = { _feedbackMessage.value = "Adicionado: ${it.title}" },
                onFailure = { _feedbackMessage.value = it.message ?: "Erro ao adicionar vídeo do YouTube." }
            )
        }
    }

    fun importLocalVideos(uris: List<Uri>, customTitle: String?, playlistId: Long?) {
        touchParentSession()
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            var addedCount = 0
            var lastError: String? = null
            for (uri in uris) {
                val res = repo.addLocalVideoFromUri(
                    uri = uri,
                    customTitle = if (uris.size == 1) customTitle else null,
                    playlistId = playlistId,
                    addedFrom = if (isAndroidTv) "TV" else "MOBILE"
                )
                res.onSuccess { addedCount++ }
                res.onFailure { lastError = it.message }
            }
            refreshStorageSnapshot()
            _isBusy.value = false
            _feedbackMessage.value = when {
                addedCount > 0 && lastError == null -> "$addedCount vídeo(s) importado(s) com sucesso!"
                addedCount > 0 -> "$addedCount importado(s). Aviso: $lastError"
                else -> lastError ?: "Não foi possível importar o vídeo."
            }
        }
    }

    fun deleteVideo(videoId: Long) {
        touchParentSession()
        viewModelScope.launch {
            if (_currentVideo.value?.id == videoId) {
                closePlayer()
            }
            repo.deleteVideo(videoId)
            refreshStorageSnapshot()
            _feedbackMessage.value = "Vídeo removido e espaço liberado."
        }
    }

    fun createPlaylist(
        name: String,
        channelNumber: Int? = null,
        iconKey: String = "tv"
    ) {
        viewModelScope.launch {
            val id = repo.createPlaylist(name = name, channelNumber = channelNumber, iconKey = iconKey)
            if (id != null) {
                _feedbackMessage.value = "Canal '$name' criado."
            }
        }
    }

    fun updateChannelInfo(
        playlistId: Long,
        name: String,
        channelNumber: Int,
        iconKey: String
    ) {
        viewModelScope.launch {
            repo.updateChannelInfo(
                playlistId = playlistId,
                name = name,
                channelNumber = channelNumber,
                iconKey = iconKey
            )
            _feedbackMessage.value = "Canal $channelNumber atualizado."
        }
    }

    fun moveVideoInPlaylist(playlistId: Long, videoId: Long, moveUp: Boolean) {
        touchParentSession()
        viewModelScope.launch {
            repo.moveVideoInPlaylist(playlistId, videoId, moveUp)
        }
    }

    fun deletePlaylist(playlistId: Long) {
        touchParentSession()
        viewModelScope.launch {
            if (_activeChannelId.value == playlistId) {
                closePlayer()
            }
            repo.deletePlaylist(playlistId)
        }
    }

    fun assignVideoToPlaylist(playlistId: Long, videoId: Long) {
        touchParentSession()
        viewModelScope.launch {
            repo.addVideoToPlaylist(playlistId, videoId)
            _feedbackMessage.value = "Adicionado à programação do canal."
        }
    }

    fun removeVideoFromPlaylist(playlistId: Long, videoId: Long) {
        touchParentSession()
        viewModelScope.launch {
            repo.removeVideoFromPlaylist(playlistId, videoId)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repo.clearHistory()
            _feedbackMessage.value = "Histórico limpo."
        }
    }

    // ---------- Gostei / não gostei ----------

    fun rateVideo(videoId: Long, rating: Int) {
        viewModelScope.launch {
            val result = repo.toggleRating(videoId, rating)
            _feedbackMessage.value = when (result) {
                1 -> "Você gostou deste vídeo!"
                -1 -> "Ok, vamos mostrar menos vídeos assim."
                else -> null
            }
        }
    }

    fun clearKidStats() {
        touchParentSession()
        viewModelScope.launch {
            repo.clearStats()
            _feedbackMessage.value = "Curtidas e estatísticas apagadas."
        }
    }

    // ---------- Downloads ----------

    fun downloadVideo(videoId: Long) {
        touchParentSession()
        repo.startDownload(videoId)
        _feedbackMessage.value = "Download iniciado. O vídeo continua tocando por streaming até terminar."
    }

    fun removeDownload(videoId: Long) {
        touchParentSession()
        viewModelScope.launch {
            repo.removeDownload(videoId)
            refreshStorageSnapshot()
            _feedbackMessage.value = "Download apagado. O vídeo volta a tocar por streaming."
        }
    }

    // ---------- Sessão dos pais ----------

    /** Libera a área dos pais com o PIN (não destrava a fixação de tela da criança). */
    fun unlockParent(pin: String): Boolean {
        if (!repo.parentalPrefs.verifyPin(pin)) return false
        _parentUnlocked.value = true
        touchParentSession()
        return true
    }

    /** Depois de criar a senha, o pai já entra liberado. */
    fun unlockParentAfterSetup() {
        _parentUnlocked.value = true
        touchParentSession()
    }

    fun lockParent() {
        parentTimeoutJob?.cancel()
        _parentUnlocked.value = false
    }

    /** Cada ação dos pais renova o prazo; sem uso por 10 min, volta a pedir a senha. */
    fun touchParentSession() {
        if (!_parentUnlocked.value) return
        parentTimeoutJob?.cancel()
        parentTimeoutJob = viewModelScope.launch {
            delay(PARENT_SESSION_TIMEOUT_MS)
            _parentUnlocked.value = false
        }
    }

    // ---------- Busca no YouTube (pais) ----------

    fun searchYouTube(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        touchParentSession()
        ytSearchJob?.cancel()
        _ytSearch.value = YouTubeSearchUiState(query = clean, isLoading = true, searched = true)
        ytSearchJob = viewModelScope.launch {
            try {
                val page = YouTubeService.search(clean)
                _ytSearch.value = _ytSearch.value.copy(
                    isLoading = false, results = page.results, nextPage = page.nextPage, error = null
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _ytSearch.value = _ytSearch.value.copy(
                    isLoading = false,
                    error = "Não foi possível buscar no YouTube. Verifique a internet e tente de novo."
                )
            }
        }
    }

    fun loadMoreYouTube() {
        val state = _ytSearch.value
        val next = state.nextPage ?: return
        if (state.isLoading || state.isLoadingMore) return
        touchParentSession()
        _ytSearch.value = state.copy(isLoadingMore = true)
        ytSearchJob = viewModelScope.launch {
            try {
                val page = YouTubeService.search(state.query, next)
                val cur = _ytSearch.value
                _ytSearch.value = cur.copy(
                    isLoadingMore = false,
                    results = (cur.results + page.results).distinctBy { it.videoId },
                    nextPage = page.nextPage
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _ytSearch.value = _ytSearch.value.copy(isLoadingMore = false, nextPage = null)
            }
        }
    }

    fun clearYouTubeSearch() {
        ytSearchJob?.cancel()
        _ytSearch.value = YouTubeSearchUiState()
    }

    /** Adiciona um resultado da busca ao catálogo; com [download] também baixa para tocar offline. */
    fun addFromYouTubeSearch(result: YouTubeSearchResult, download: Boolean, playlistId: Long?) {
        touchParentSession()
        viewModelScope.launch {
            val res = repo.addYouTubeVideo(
                rawUrl = result.videoId,
                playlistId = playlistId,
                addedFrom = if (isAndroidTv) "TV_SEARCH" else "MOBILE_SEARCH",
                download = download,
                knownTitle = result.title,
                knownChannel = result.channel,
                knownThumbnailUrl = result.thumbnailUrl,
                knownDurationMs = result.durationSec * 1000L
            )
            res.fold(
                onSuccess = {
                    _feedbackMessage.value = if (download) "Adicionado e baixando: ${it.title}"
                    else "Adicionado (streaming): ${it.title}"
                },
                onFailure = { _feedbackMessage.value = it.message ?: "Erro ao adicionar vídeo." }
            )
        }
    }

    fun updateStorageQuotaMb(quotaMb: Int) {
        repo.parentalPrefs.setStorageQuotaMb(quotaMb)
        refreshStorageSnapshot()
    }

    fun setupParentPin(rawPin: String): Boolean {
        val ok = repo.parentalPrefs.setPin(rawPin)
        if (ok) _feedbackMessage.value = "Senha dos pais configurada."
        return ok
    }

    fun verifyParentPin(rawPin: String): Boolean =
        repo.parentalPrefs.verifyPin(rawPin)

    fun activateKidLock(activity: Activity) {
        if (!repo.parentalPrefs.hasPinConfigured()) {
            _feedbackMessage.value = "Configure uma senha dos pais antes de ativar a trava."
            return
        }
        repo.parentalPrefs.setKidLockActive(true)
        lockParent()
        KioskLockController.enterLockTask(activity)
        _feedbackMessage.value = "Modo Criança travado. Só sai com a senha dos pais."
    }

    fun deactivateKidLockWithPin(activity: Activity, pin: String): Boolean {
        if (!repo.parentalPrefs.verifyPin(pin)) return false
        repo.parentalPrefs.setKidLockActive(false)
        KioskLockController.exitLockTask(activity)
        _feedbackMessage.value = "Trava desativada."
        return true
    }

    // Fixação solta de propósito (pais conectando a TV): não fixa de novo até o app voltar
    private var lockSuspendedAt = 0L
    private var pausedWhileSuspended = false

    fun onHostPaused() {
        if (lockSuspendedAt != 0L) pausedWhileSuspended = true
    }

    /**
     * Trava ligada mas a fixação de tela foi desfeita (gesto Voltar + Recentes do Android,
     * que não pede a senha dos pais): fixa de novo. Chamado ao voltar para o app e a cada
     * instante enquanto ele está na frente.
     */
    fun reassertKidLock(activity: Activity, fromResume: Boolean = false) {
        if (!parentalState.value.isKidLockActive) return
        if (lockSuspendedAt != 0L) {
            val expired = System.currentTimeMillis() - lockSuspendedAt > 120_000L
            if ((fromResume && pausedWhileSuspended) || expired) {
                lockSuspendedAt = 0L
                pausedWhileSuspended = false
            } else {
                return
            }
        }
        if (!KioskLockController.isInLockTaskMode(activity)) {
            KioskLockController.enterLockTask(activity)
        }
    }

    /**
     * Pais (com senha) saem do modo Só TV. Se a trava estiver ligada, ela continua ligada:
     * só o vídeo volta a aparecer no celular.
     */
    fun exitForceTvModeWithPin(pin: String): Boolean {
        return disableTvModeWithPin(pin)
    }

    /**
     * Para conectar a TV com a trava ligada: a fixação de tela impede abrir o Smart View,
     * então os pais (com senha) soltam a fixação só durante a conexão; ao voltar para o
     * app, [reassertKidLock] fixa de novo.
     */
    fun openMiracastWithPin(activity: Activity, pin: String): Boolean {
        if (!repo.parentalPrefs.verifyPin(pin)) return false
        lockSuspendedAt = System.currentTimeMillis()
        pausedWhileSuspended = false
        KioskLockController.exitLockTask(activity)
        if (!openMiracastSettings()) lockSuspendedAt = 0L
        return true
    }

    /** Liga o modo TV (sem senha: é mais restritivo). Sem TV conectada, já abre a lista de TVs. */
    fun enableTvMode() {
        setForceTvListOnlyMode(true)
        if (externalDisplay.value == null) openMiracastSettings()
    }

    /**
     * Pais desligam o modo TV de propósito: desliga, não tenta reconectar e, se a TV ainda
     * estiver espelhando, abre o Smart View para tocar em "Desconectar".
     */
    fun disableTvModeWithPin(pin: String?): Boolean {
        if (repo.parentalPrefs.hasPinConfigured() && (pin == null || !repo.parentalPrefs.verifyPin(pin))) return false
        intentionalTvDisconnect = true
        _tvConnectionLost.value = false
        setForceTvListOnlyMode(false)
        if (externalDisplay.value != null) {
            openMiracastSettings()
            _feedbackMessage.value = "Modo TV desligado. No Smart View, toque na TV para desconectar o espelhamento."
        } else {
            intentionalTvDisconnect = false
            _feedbackMessage.value = "Modo TV desligado. O vídeo volta a tocar no celular."
        }
        return true
    }

    fun setForceTvListOnlyMode(enabled: Boolean) {
        repo.parentalPrefs.setForceTvListOnlyMode(enabled)
        if (!enabled) _tvConnectionLost.value = false
        if (enabled && !isAndroidTv && externalDisplay.value == null) {
            _currentVideo.value = null
        }
    }

    fun openMiracastSettings(): Boolean {
        val opened = ExternalDisplayMonitor.openMiracastSettings(getApplication())
        if (!opened) {
            _feedbackMessage.value = "Abra o painel rápido ou as configurações e procure Smart View, Transmitir ou Tela sem fio."
        }
        return opened
    }

    fun pairWithTv(baseUrl: String, pin: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = tvRemoteClient.authenticateOnTv(baseUrl, pin)
            _isBusy.value = false
            res.fold(
                onSuccess = {
                    repo.parentalPrefs.setPairedTvBaseUrl(baseUrl)
                    _feedbackMessage.value = "Conectado à Android TV ($baseUrl)!"
                },
                onFailure = {
                    _feedbackMessage.value = it.message ?: "Erro ao conectar na Android TV."
                }
            )
        }
    }

    fun unpairTv() {
        repo.parentalPrefs.setPairedTvBaseUrl(null)
        _feedbackMessage.value = "TV desconectada."
    }

    fun startTvQrServer() {
        viewModelScope.launch {
            try {
                if (localServer == null) {
                    val srv = TvLocalServer(getApplication(), repo)
                    localServer = srv
                    launch {
                        srv.remoteCommands.collect { cmd ->
                            when (cmd) {
                                is TvRemoteCommand.PlayVideo -> {
                                    val video = repo.getVideoById(cmd.videoId)
                                    if (video != null) playVideo(video)
                                }
                                is TvRemoteCommand.PlayYouTubeUrl -> {
                                    val added = repo.addYouTubeVideo(
                                        rawUrl = cmd.url,
                                        customTitle = cmd.title,
                                        addedFrom = "MOBILE_REMOTE"
                                    )
                                    added.onSuccess { playVideo(it) }
                                }
                            }
                        }
                    }
                }
                val url = localServer?.startServerAndRegister()
                if (url == null) {
                    _tvQrState.value = TvQrSessionState(
                        isRunning = false,
                        error = "Conecte a TV ao Wi-Fi ou cabo de rede para gerar o QR Code."
                    )
                } else {
                    val bmp = DeviceUtils.generateQrCodeBitmap(url, 640)
                    _tvQrState.value = TvQrSessionState(
                        isRunning = true,
                        url = url,
                        qrBitmap = bmp,
                        error = null
                    )
                }
            } catch (e: Exception) {
                _tvQrState.value = TvQrSessionState(
                    isRunning = false,
                    error = e.message ?: "Não foi possível iniciar o servidor local."
                )
            }
        }
    }

    companion object {
        private const val KEY_LAST_TV = "last_tv_name"
        private const val PARENT_SESSION_TIMEOUT_MS = 10 * 60 * 1000L
    }

    fun stopTvQrServer() {
        localServer?.stopServer()
        _tvQrState.value = TvQrSessionState(isRunning = false)
    }

    override fun onCleared() {
        finishPlaybackSession()
        flushActiveChannelState()
        super.onCleared()
        displayMonitor.release()
        tvRemoteClient.stopDiscovery()
        localServer?.stopServer()
    }
}
