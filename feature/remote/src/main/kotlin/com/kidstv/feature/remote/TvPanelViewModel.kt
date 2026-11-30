package com.kidstv.feature.remote

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kidstv.core.data.repository.VideoRepository
import com.kidstv.core.model.AddedFrom
import com.kidstv.core.network.QrCodes
import com.kidstv.core.network.TvLocalServer
import com.kidstv.core.network.TvRemoteCommand
import com.kidstv.core.network.TvSyncState
import com.kidstv.core.player.PlaybackManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TvQrSessionState(
    val isRunning: Boolean = false,
    val url: String? = null,
    val qrBitmap: Bitmap? = null,
    val error: String? = null
)

/** TV side: the Parents' panel server shown as a QR code, videos sent from a phone and copied libraries. */
@HiltViewModel
class TvPanelViewModel @Inject constructor(
    private val server: TvLocalServer,
    private val videos: VideoRepository,
    private val playback: PlaybackManager
) : ViewModel() {
    private val _tvQrState = MutableStateFlow(TvQrSessionState())
    val tvQrState: StateFlow<TvQrSessionState> = _tvQrState.asStateFlow()

    /** A phone copying its library here ("Copy library to the TV"). */
    val syncState: StateFlow<TvSyncState> = server.syncState

    /** How phones list this TV. */
    val tvName: String get() = server.deviceName

    init {
        viewModelScope.launch {
            server.remoteCommands.collect { command ->
                when (command) {
                    is TvRemoteCommand.PlayVideo -> videos.get(command.videoId)?.let { playback.play(it) }

                    is TvRemoteCommand.PlayYouTubeUrl ->
                        videos.addYouTube(command.url, command.title, addedFrom = AddedFrom.MOBILE_REMOTE).onSuccess { playback.play(it) }
                }
            }
        }
    }

    fun startTvQrServer() = viewModelScope.launch {
        _tvQrState.value = try {
            val url = withContext(Dispatchers.IO) { server.startServerAndRegister() }
            if (url == null) {
                TvQrSessionState(error = "Conecte a TV ao Wi-Fi ou cabo de rede para gerar o QR Code.")
            } else {
                TvQrSessionState(isRunning = true, url = url, qrBitmap = withContext(Dispatchers.Default) { QrCodes.bitmap(url, 640) })
            }
        } catch (e: Exception) {
            TvQrSessionState(error = e.message ?: "Não foi possível iniciar o servidor local.")
        }
    }

    fun stopTvQrServer() {
        server.stopServer()
        _tvQrState.value = TvQrSessionState()
    }

    override fun onCleared() {
        server.stopServer()
    }
}
