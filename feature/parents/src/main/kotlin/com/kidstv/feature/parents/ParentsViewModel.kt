package com.kidstv.feature.parents

import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kidstv.core.common.DeviceInfo
import com.kidstv.core.data.repository.CatalogInsights
import com.kidstv.core.data.repository.ChannelRepository
import com.kidstv.core.data.repository.KnownYouTubeMetadata
import com.kidstv.core.data.repository.ParentalRepository
import com.kidstv.core.data.repository.StorageRepository
import com.kidstv.core.data.repository.VideoRepository
import com.kidstv.core.data.repository.WatchRepository
import com.kidstv.core.data.session.KidLock
import com.kidstv.core.data.session.ParentSession
import com.kidstv.core.data.session.PinCheck
import com.kidstv.core.data.session.UserMessages
import com.kidstv.core.model.AddedFrom
import com.kidstv.core.model.ChannelIcons
import com.kidstv.core.model.ParentInsights
import com.kidstv.core.model.ParentalSettings
import com.kidstv.core.model.StorageSnapshot
import com.kidstv.core.model.YouTubeVideoSummary
import com.kidstv.core.player.PlaybackManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The parents' area: catalog and channel management, downloads, storage, PIN and child lock. */
@HiltViewModel
class ParentsViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val videos: VideoRepository,
    private val channels: ChannelRepository,
    private val watch: WatchRepository,
    private val parental: ParentalRepository,
    private val session: ParentSession,
    private val kidLock: KidLock,
    private val playback: PlaybackManager,
    private val messages: UserMessages,
    storage: StorageRepository,
    insights: CatalogInsights,
) : ViewModel() {
    private val isTv = DeviceInfo.isAndroidTv(context)

    val parentalState: StateFlow<ParentalSettings> = parental.settings
    val parentUnlocked: StateFlow<Boolean> = session.unlocked

    val storageSnapshot: StateFlow<StorageSnapshot> = storage.snapshot
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StorageSnapshot.EMPTY)

    val insights: StateFlow<ParentInsights> = insights.insights
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ParentInsights())

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    // ---- Catalog ----

    fun addYouTubeVideo(rawUrl: String, customTitle: String?, playlistId: Long?) = parentAction {
        _isBusy.value = true
        val result = videos.addYouTube(rawUrl, customTitle, playlistId, if (isTv) AddedFrom.TV else AddedFrom.MOBILE)
        _isBusy.value = false
        result.fold(
            onSuccess = { messages.show("Adicionado: ${it.title}") },
            onFailure = { messages.show(it.message ?: "Erro ao adicionar vídeo do YouTube.") },
        )
    }

    /** Adds a search result; with [download] it is also saved for offline play. */
    fun addFromYouTubeSearch(result: YouTubeVideoSummary, download: Boolean, playlistId: Long?) = parentAction {
        videos.addYouTube(
            rawUrl = result.videoId,
            channelId = playlistId,
            addedFrom = if (isTv) AddedFrom.TV_SEARCH else AddedFrom.MOBILE_SEARCH,
            download = download,
            known = KnownYouTubeMetadata(result.title, result.channel, result.thumbnailUrl, result.durationSec * 1000L),
        ).fold(
            onSuccess = { messages.show(if (download) "Adicionado e baixando: ${it.title}" else "Adicionado (streaming): ${it.title}") },
            onFailure = { messages.show(it.message ?: "Erro ao adicionar vídeo.") },
        )
    }

    fun importLocalVideos(uris: List<Uri>, customTitle: String?, playlistId: Long?) {
        if (uris.isEmpty()) return
        parentAction {
            _isBusy.value = true
            var added = 0
            var lastError: String? = null
            for (uri in uris) {
                videos.addLocalFromUri(uri, customTitle.takeIf { uris.size == 1 }, playlistId, if (isTv) AddedFrom.TV else AddedFrom.MOBILE)
                    .onSuccess { added++ }
                    .onFailure { lastError = it.message }
            }
            _isBusy.value = false
            messages.show(
                when {
                    added > 0 && lastError == null -> "$added vídeo(s) importado(s) com sucesso!"
                    added > 0 -> "$added importado(s). Aviso: $lastError"
                    else -> lastError ?: "Não foi possível importar o vídeo."
                },
            )
        }
    }

    fun deleteVideo(videoId: Long) = parentAction {
        videos.delete(videoId)
        messages.show("Vídeo removido e espaço liberado.")
    }

    fun downloadVideo(videoId: Long) {
        session.touch()
        videos.download(videoId)
        messages.show("Download iniciado. O vídeo continua tocando por streaming até terminar.")
    }

    fun removeDownload(videoId: Long) = parentAction {
        videos.removeDownload(videoId)
        messages.show("Download apagado. O vídeo volta a tocar por streaming.")
    }

    // ---- Channels ----

    fun createPlaylist(name: String, channelNumber: Int? = null, iconKey: String = ChannelIcons.DEFAULT_KEY) = parentAction {
        if (channels.create(name, channelNumber = channelNumber, iconKey = iconKey) != null) messages.show("Canal '$name' criado.")
    }

    fun updateChannelInfo(playlistId: Long, name: String, channelNumber: Int, iconKey: String) = parentAction {
        channels.update(playlistId, name, channelNumber = channelNumber, iconKey = iconKey)
        messages.show("Canal $channelNumber atualizado.")
    }

    fun deletePlaylist(playlistId: Long) = parentAction {
        if (playback.nowPlaying.value?.channelId == playlistId) playback.close()
        channels.delete(playlistId)
    }

    fun assignVideoToPlaylist(playlistId: Long, videoId: Long) = parentAction {
        channels.addVideo(playlistId, videoId)
        messages.show("Adicionado à programação do canal.")
    }

    fun removeVideoFromPlaylist(playlistId: Long, videoId: Long) = parentAction { channels.removeVideo(playlistId, videoId) }

    fun moveVideoInPlaylist(playlistId: Long, videoId: Long, moveUp: Boolean) = parentAction { channels.moveVideo(playlistId, videoId, moveUp) }

    // ---- History and the child's taste ----

    fun clearHistory() = parentAction {
        watch.clearHistory()
        messages.show("Histórico limpo.")
    }

    fun clearKidStats() = parentAction {
        watch.clearStats()
        messages.show("Curtidas e estatísticas apagadas.")
    }

    fun updateStorageQuotaMb(quotaMb: Int) = parentAction { parental.setStorageQuotaMb(quotaMb) }

    fun setMobileDataMaxHeight(height: Int) = parentAction { parental.setMobileDataMaxHeight(height) }

    // ---- Parents' session and PIN ----

    suspend fun unlockParent(pin: String): Boolean = report(session.unlock(pin))

    suspend fun verifyParentPin(pin: String): Boolean = report(session.checkPin(pin))

    suspend fun setupParentPin(pin: String): Boolean = parental.setPin(pin).also { if (it) messages.show("Senha dos pais configurada.") }

    fun unlockParentAfterSetup() = session.open()

    fun lockParent() = session.lock()

    fun touchParentSession() = session.touch()

    // ---- Child lock (screen pinning) ----

    fun activateKidLock(activity: Activity) = viewModelScope.launch {
        if (kidLock.activate(activity)) {
            session.lock()
            messages.show("Modo Criança travado. Só sai com a senha dos pais.")
        } else {
            messages.show("Configure uma senha dos pais antes de ativar a trava.")
        }
    }

    suspend fun deactivateKidLockWithPin(activity: Activity, pin: String): Boolean {
        if (!verifyParentPin(pin)) return false
        kidLock.deactivate(activity)
        messages.show("Trava desativada.")
        return true
    }

    private fun report(check: PinCheck): Boolean = when (check) {
        PinCheck.Ok -> true
        PinCheck.Wrong -> false
        is PinCheck.LockedOut -> {
            messages.show("Muitas tentativas erradas. Aguarde ${check.secondsLeft} s.")
            false
        }
    }

    private fun parentAction(block: suspend () -> Unit) {
        session.touch()
        viewModelScope.launch { block() }
    }
}
