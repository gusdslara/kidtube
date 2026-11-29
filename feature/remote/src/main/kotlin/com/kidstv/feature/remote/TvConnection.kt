package com.kidstv.feature.remote

import android.content.Context
import android.view.Display
import com.kidstv.core.common.DeviceInfo
import com.kidstv.core.common.di.ApplicationScope
import com.kidstv.core.data.repository.ParentalRepository
import com.kidstv.core.data.session.UserMessages
import com.kidstv.core.player.mirror.ExternalDisplays
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * TV mode on the phone: the mirrored TV (Miracast/Smart View), remembering the last TV and
 * noticing when it drops without the parents turning TV mode off (the app then offers to reconnect).
 */
@Singleton
class TvConnection @Inject constructor(
    @ApplicationContext context: Context,
    private val displays: ExternalDisplays,
    private val parental: ParentalRepository,
    private val messages: UserMessages,
    @ApplicationScope private val scope: CoroutineScope,
) {
    val isAndroidTv: Boolean = DeviceInfo.isAndroidTv(context)
    val display: StateFlow<Display?> = displays.display

    private val _connectionLost = MutableStateFlow(false)
    val connectionLost: StateFlow<Boolean> = _connectionLost.asStateFlow()
    private var intentionalDisconnect = false

    init {
        scope.launch {
            val settings = parental.current()
            // Opened with TV mode on, no TV, but a TV was used before: also offer to reconnect.
            _connectionLost.value = !isAndroidTv && settings.forceTvListOnlyMode && display.value == null && settings.lastTvName != null
            var wasConnected = display.value != null
            display.collect { d ->
                if (d != null) {
                    d.name?.takeIf(String::isNotBlank)?.let { parental.setLastTvName(it) }
                    _connectionLost.value = false
                } else if (wasConnected && parental.settings.value.forceTvListOnlyMode && !intentionalDisconnect) {
                    _connectionLost.value = true
                }
                if (d == null) intentionalDisconnect = false
                wasConnected = d != null
            }
        }
    }

    fun openTvPicker(): Boolean = displays.openTvPicker().also { opened ->
        if (!opened) messages.show("Abra o painel rápido ou as configurações e procure Smart View, Transmitir ou Tela sem fio.")
    }

    suspend fun setTvMode(enabled: Boolean) {
        parental.setForceTvListOnlyMode(enabled)
        if (!enabled) _connectionLost.value = false
    }

    /** Parents turn TV mode off on purpose: no reconnect; if still mirroring, open Smart View to disconnect. */
    suspend fun disableOnPurpose() {
        intentionalDisconnect = true
        _connectionLost.value = false
        setTvMode(false)
        if (display.value != null) {
            displays.openTvPicker()
            messages.show("Modo TV desligado. No Smart View, toque na TV para desconectar o espelhamento.")
        } else {
            intentionalDisconnect = false
            messages.show("Modo TV desligado. O vídeo volta a tocar no celular.")
        }
    }
}
