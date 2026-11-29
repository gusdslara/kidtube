package com.kidstv.core.player.mirror

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.provider.Settings
import android.view.Display
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Watches for a mirrored TV (Miracast / Smart View) connected as a second screen. */
@Singleton
class ExternalDisplays @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val displayManager = context.getSystemService(DisplayManager::class.java)
    private val _display = MutableStateFlow(findPresentationDisplay())
    val display: StateFlow<Display?> = _display.asStateFlow()

    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = refresh()
        override fun onDisplayRemoved(displayId: Int) = refresh()
        override fun onDisplayChanged(displayId: Int) = refresh()
    }

    init {
        displayManager.registerDisplayListener(listener, null)
    }

    fun refresh() {
        _display.value = findPresentationDisplay()
    }

    private fun findPresentationDisplay(): Display? =
        displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull()

    /**
     * Opens the device's own TV picker. A regular app cannot search for or connect to wireless
     * displays itself (CONFIGURE_WIFI_DISPLAY is a system permission), so we open, in order:
     * Samsung Smart View, other makers' "Wireless display", then Android's "Cast" screen.
     * Once connected the TV becomes a second screen and [display] notices it.
     */
    fun openTvPicker(): Boolean {
        val intents = listOf(
            Intent().setClassName(SMART_VIEW_PACKAGE, "$SMART_VIEW_PACKAGE.CastingActivity"),
            Intent("com.samsung.android.smartmirroring/com.samsung.android.smartmirroring.CastingActivity"),
            Intent("android.settings.WIFI_DISPLAY_SETTINGS"),
            Intent("com.android.settings.WIFI_DISPLAY_SETTINGS"),
            Intent(Settings.ACTION_CAST_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in intents) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: ActivityNotFoundException) {
                // try the next shortcut
            } catch (_: SecurityException) {
                // some maker screens cannot be opened by other apps
            }
        }
        return false
    }

    companion object {
        private const val SMART_VIEW_PACKAGE = "com.samsung.android.smartmirroring"
    }
}
