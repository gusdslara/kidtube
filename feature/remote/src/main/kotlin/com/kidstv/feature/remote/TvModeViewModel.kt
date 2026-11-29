package com.kidstv.feature.remote

import android.app.Activity
import android.view.Display
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kidstv.core.data.repository.ParentalRepository
import com.kidstv.core.data.session.KidLock
import com.kidstv.core.data.session.ParentSession
import com.kidstv.core.data.session.PinCheck
import com.kidstv.core.data.session.UserMessages
import com.kidstv.core.network.DiscoveredTv
import com.kidstv.core.network.TvRemoteClient
import com.kidstv.core.player.PlaybackManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Phone side of "Watch on TV": TV mode, mirroring, pairing with a KidTube Android TV. */
@HiltViewModel
class TvModeViewModel @Inject constructor(
    private val connection: TvConnection,
    private val remote: TvRemoteClient,
    private val parental: ParentalRepository,
    private val session: ParentSession,
    private val kidLock: KidLock,
    private val playback: PlaybackManager,
    private val messages: UserMessages,
) : ViewModel() {
    val externalDisplay: StateFlow<Display?> = connection.display
    val discoveredTvs: StateFlow<List<DiscoveredTv>> = remote.discovered
    val tvConnectionLost: StateFlow<Boolean> = connection.connectionLost
    val lastTvName: StateFlow<String?> = parental.settings.map { it.lastTvName }
        .stateIn(viewModelScope, SharingStarted.Eagerly, parental.settings.value.lastTvName)

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    init {
        if (!connection.isAndroidTv) remote.startDiscovery()
    }

    /** Turns TV mode on (no PIN: it is more restrictive). Without a TV, opens the TV list. */
    fun enableTvMode() = viewModelScope.launch {
        connection.setTvMode(true)
        if (externalDisplay.value == null) {
            playback.close()
            connection.openTvPicker()
        }
    }

    /** Parents turn TV mode off; [pin] is required once a PIN exists. */
    suspend fun disableTvModeWithPin(pin: String?): Boolean {
        if (parental.settings.value.hasPinConfigured && (pin == null || !checkPin(pin))) return false
        connection.disableOnPurpose()
        return true
    }

    fun openMiracastSettings(): Boolean = connection.openTvPicker()

    /** With the child lock on, screen pinning blocks Smart View: parents unpin it briefly with the PIN. */
    suspend fun openMiracastWithPin(activity: Activity, pin: String): Boolean {
        if (!checkPin(pin)) return false
        kidLock.suspendFor(activity)
        if (!connection.openTvPicker()) kidLock.cancelSuspension()
        return true
    }

    fun pairWithTv(baseUrl: String, pin: String) = viewModelScope.launch {
        _isBusy.value = true
        val result = remote.authenticate(baseUrl, pin)
        _isBusy.value = false
        result.fold(
            onSuccess = {
                parental.setPairedTvBaseUrl(baseUrl)
                messages.show("Conectado à Android TV ($baseUrl)!")
            },
            onFailure = { messages.show(it.message ?: "Erro ao conectar na Android TV.") },
        )
    }

    fun unpairTv() = viewModelScope.launch {
        parental.setPairedTvBaseUrl(null)
        messages.show("TV desconectada.")
    }

    private suspend fun checkPin(pin: String): Boolean = when (val check = session.checkPin(pin)) {
        PinCheck.Ok -> true
        PinCheck.Wrong -> false
        is PinCheck.LockedOut -> {
            messages.show("Muitas tentativas erradas. Aguarde ${check.secondsLeft} s.")
            false
        }
    }

    override fun onCleared() {
        remote.stopDiscovery()
    }
}
