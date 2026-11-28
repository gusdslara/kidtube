package com.kidstv.app.player

import android.app.Presentation
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.kidstv.app.data.db.VideoEntity
import com.kidstv.app.data.db.VideoSourceType
import com.kidstv.app.ui.theme.KidsTvTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ExternalDisplayMonitor(context: Context) {

    private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private val _externalDisplay = MutableStateFlow(findFirstPresentationDisplay())
    val externalDisplay: StateFlow<Display?> = _externalDisplay.asStateFlow()

    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = refresh()
        override fun onDisplayRemoved(displayId: Int) = refresh()
        override fun onDisplayChanged(displayId: Int) = refresh()
    }

    init {
        displayManager.registerDisplayListener(listener, null)
    }

    fun refresh() {
        _externalDisplay.value = findFirstPresentationDisplay()
    }

    fun release() {
        displayManager.unregisterDisplayListener(listener)
    }

    private fun findFirstPresentationDisplay(): Display? =
        displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull()

    companion object {
        /**
         * Abre a lista de TVs para espelhar. Um app comum não pode procurar nem conectar
         * telas sem fio sozinho (exige a permissão de sistema CONFIGURE_WIFI_DISPLAY), então
         * abrimos o seletor do próprio aparelho:
         * 1. Smart View (Samsung): lista as TVs Miracast/Roku/Samsung e conecta;
         * 2. "Tela sem fio" de outros fabricantes;
         * 3. "Transmitir" do Android (no Samsung essa tela não lista Miracast, por isso fica depois).
         * Ao conectar, a TV vira uma segunda tela e o [ExternalDisplayMonitor] percebe sozinho.
         */
        fun openMiracastSettings(context: Context): Boolean {
            val intents = listOf(
                Intent().setClassName(SMART_VIEW_PACKAGE, "$SMART_VIEW_PACKAGE.CastingActivity"),
                Intent("com.samsung.android.smartmirroring/com.samsung.android.smartmirroring.CastingActivity"),
                Intent("android.settings.WIFI_DISPLAY_SETTINGS"),
                Intent("com.android.settings.WIFI_DISPLAY_SETTINGS"),
                Intent(Settings.ACTION_CAST_SETTINGS),
                Intent(Settings.ACTION_SETTINGS)
            )
            for (intent in intents) {
                try {
                    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return true
                } catch (_: ActivityNotFoundException) {
                    // Tenta o próximo atalho.
                } catch (_: SecurityException) {
                    // Algumas telas de fabricante não podem ser abertas por outros apps.
                }
            }
            return false
        }

        private const val SMART_VIEW_PACKAGE = "com.samsung.android.smartmirroring"
    }
}

class TvMirrorPresentation(
    outerContext: Context,
    display: Display,
    private val lifecycleOwner: LifecycleOwner,
    private val savedStateRegistryOwner: SavedStateRegistryOwner,
    private val video: VideoEntity?,
    private val initialPositionMs: Long = 0L,
    private val onNextVideo: () -> Unit,
    private val onProgress: (Long, Long) -> Unit,
    private val onEnded: () -> Unit,
    private val togglePlayRequests: Flow<Unit>? = null,
    private val onPlayingChanged: (Boolean) -> Unit = {}
) : Presentation(outerContext, display) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(context)
        window?.decorView?.let { decor ->
            decor.setViewTreeLifecycleOwner(lifecycleOwner)
            decor.setViewTreeSavedStateRegistryOwner(savedStateRegistryOwner)
        }
        val composeView = ComposeView(context).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(savedStateRegistryOwner)
            setContent {
                KidsTvTheme {
                    PresentationPlayerContent(
                        video = video,
                        initialPositionMs = initialPositionMs,
                        onNextVideo = onNextVideo,
                        onProgress = onProgress,
                        onEnded = onEnded,
                        togglePlayRequests = togglePlayRequests,
                        onPlayingChanged = onPlayingChanged
                    )
                }
            }
        }
        root.addView(composeView)
        setContentView(root)
    }
}

@Composable
private fun PresentationPlayerContent(
    video: VideoEntity?,
    initialPositionMs: Long,
    onNextVideo: () -> Unit,
    onProgress: (Long, Long) -> Unit,
    onEnded: () -> Unit,
    togglePlayRequests: Flow<Unit>?,
    onPlayingChanged: (Boolean) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        if (video == null) {
            Text(
                text = "Escolha um vídeo ou canal na lista do celular para assistir na TV",
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
                modifier = Modifier.padding(24.dp)
            )
        } else {
            KidVideoPlayer(
                video = video,
                initialPositionMs = initialPositionMs,
                kidLockActive = true,
                isFullscreen = true,
                onToggleFullscreen = {},
                onNextVideo = onNextVideo,
                onProgress = onProgress,
                onEnded = onEnded,
                modifier = Modifier.fillMaxSize(),
                showFullscreenButton = false,
                togglePlayRequests = togglePlayRequests,
                onPlayingChanged = onPlayingChanged,
                autoSkipOnError = true
            )
        }
    }
}
