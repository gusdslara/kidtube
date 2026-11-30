package com.kidstv.feature.remote

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kidstv.core.common.DeviceInfo
import com.kidstv.core.common.displayName
import com.kidstv.core.data.repository.ParentalRepository
import com.kidstv.core.data.sync.LibraryPreview
import com.kidstv.core.data.sync.LibrarySync
import com.kidstv.core.data.sync.SyncOptions
import com.kidstv.core.data.sync.SyncRequest
import com.kidstv.core.data.sync.SyncSummary
import com.kidstv.core.network.DiscoveredTv
import com.kidstv.core.network.TvRemoteClient
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface TvSyncUiState {
    data object Idle : TvSyncUiState
    data class Working(val step: String) : TvSyncUiState
    data class Done(val tvUrl: String, val summary: SyncSummary) : TvSyncUiState
    data class Failed(val message: String) : TvSyncUiState
}

/** Phone side of "Copy library to the TV": preview, PIN on the TV, send, result. */
@HiltViewModel
class TvSyncViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val remote: TvRemoteClient,
    private val sync: LibrarySync,
    private val parental: ParentalRepository
) : ViewModel() {
    val discoveredTvs: StateFlow<List<DiscoveredTv>> = remote.discovered

    private val _preview = MutableStateFlow<LibraryPreview?>(null)
    val preview: StateFlow<LibraryPreview?> = _preview.asStateFlow()

    private val _state = MutableStateFlow<TvSyncUiState>(TvSyncUiState.Idle)
    val state: StateFlow<TvSyncUiState> = _state.asStateFlow()

    /** Opening the dialog: count what will travel and look for TVs. */
    fun open() {
        _state.value = TvSyncUiState.Idle
        remote.startDiscovery()
        viewModelScope.launch { _preview.value = sync.preview() }
    }

    fun reset() {
        _state.value = TvSyncUiState.Idle
    }

    fun copyTo(tvUrl: String, tvPin: String, options: SyncOptions) {
        if (_state.value is TvSyncUiState.Working) return
        val url = normalizeTvUrl(tvUrl) ?: run {
            _state.value = TvSyncUiState.Failed("Endereço da TV inválido. Exemplo: http://192.168.1.50:8787")
            return
        }
        viewModelScope.launch {
            _state.value = TvSyncUiState.Working("Conectando à TV…")
            val auth = remote.authenticate(url, tvPin.trim())
            if (auth.isFailure) {
                _state.value = TvSyncUiState.Failed(auth.exceptionOrNull()?.message ?: "Não foi possível conectar à TV.")
                return@launch
            }
            _state.value = TvSyncUiState.Working("Copiando a biblioteca…")
            val snapshot = sync.export(options, DeviceInfo.displayName(context))
            remote.copyLibrary(url, SyncRequest(options, snapshot)).fold(
                onSuccess = { summary ->
                    // The TV is now known: "Watch on TV" in TV mode can send videos to it.
                    parental.setPairedTvBaseUrl(url)
                    _state.value = TvSyncUiState.Done(url, summary)
                },
                onFailure = { _state.value = TvSyncUiState.Failed(it.message ?: "Não foi possível copiar para a TV.") }
            )
        }
    }

    companion object {
        /** "192.168.1.50" → "http://192.168.1.50:8787"; only addresses on the home network are accepted. */
        fun normalizeTvUrl(raw: String): String? {
            var s = raw.trim().trimEnd('/')
            if (s.isEmpty()) return null
            if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://$s"
            val uri = runCatching { java.net.URI(s) }.getOrNull() ?: return null
            val host = uri.host ?: return null
            if (!isLocalHost(host)) return null
            val port = if (uri.port > 0) uri.port else 8787
            return "${uri.scheme}://$host:$port"
        }

        private fun isLocalHost(host: String): Boolean {
            if (host == "localhost" || host.endsWith(".local")) return true
            val parts = host.split('.').mapNotNull { it.toIntOrNull() }
            if (parts.size != 4 || parts.any { it !in 0..255 }) return false
            return when {
                parts[0] == 10 || parts[0] == 127 -> true
                parts[0] == 192 && parts[1] == 168 -> true
                parts[0] == 172 && parts[1] in 16..31 -> true
                parts[0] == 169 && parts[1] == 254 -> true
                else -> false
            }
        }
    }
}
