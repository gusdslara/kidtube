package com.kidstv.app

import android.content.pm.ActivityInfo
import android.net.Uri
import android.provider.Settings
import android.view.OrientationEventListener
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.kidstv.app.player.TvMirrorPresentation
import com.kidstv.app.ui.KidsTvViewModel
import com.kidstv.app.ui.mobile.MobileAppShell
import com.kidstv.app.ui.theme.KidsTvTheme
import com.kidstv.app.ui.tv.TvAppShell

class MainActivity : ComponentActivity() {

    private val viewModel: KidsTvViewModel by viewModels()

    private var pendingImportTitle: String? = null
    private var pendingImportPlaylistId: Long? = null
    private var activePresentation: TvMirrorPresentation? = null

    private val pickVideosLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.importLocalVideos(
                uris = uris,
                customTitle = pendingImportTitle,
                playlistId = pendingImportPlaylistId
            )
        }
        pendingImportTitle = null
        pendingImportPlaylistId = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Vigia da trava: se a fixação de tela for desfeita pelo gesto do Android, fixa de novo
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(700)
                    viewModel.reassertKidLock(this@MainActivity)
                }
            }
        }

        setContent {
            KidsTvTheme {
                val parental by viewModel.parentalState.collectAsState()
                val externalDisplay by viewModel.externalDisplay.collectAsState()
                val currentVideo by viewModel.currentVideo.collectAsState()
                val initialSeekPos by viewModel.initialSeekPositionMs.collectAsState()
                val isFullscreen by viewModel.isFullscreen.collectAsState()

                // Immersive bars when Kid Lock or Fullscreen is active
                LaunchedEffect(parental.isKidLockActive, isFullscreen) {
                    applySystemBarsVisibility(hide = parental.isKidLockActive || isFullscreen)
                }

                // Tela cheia é sempre na horizontal (como no YouTube Kids); ao sair, volta em pé
                val playingHere = currentVideo != null && !parental.forceTvListOnlyMode
                LaunchedEffect(isFullscreen, playingHere) {
                    if (viewModel.isAndroidTv) return@LaunchedEffect
                    if (isFullscreen && playingHere) {
                        enterLandscapeFullscreen()
                    } else if (requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) {
                        returnToPortrait()
                    }
                }

                // Manage Presentation window when Miracast / External Display is connected + Force TV mode is ON
                LaunchedEffect(externalDisplay, currentVideo, initialSeekPos, parental.forceTvListOnlyMode) {
                    activePresentation?.dismiss()
                    activePresentation = null

                    val display = externalDisplay
                    if (!viewModel.isAndroidTv && display != null && parental.forceTvListOnlyMode) {
                        val pres = TvMirrorPresentation(
                            outerContext = this@MainActivity,
                            display = display,
                            lifecycleOwner = this@MainActivity,
                            savedStateRegistryOwner = this@MainActivity,
                            video = currentVideo,
                            // Reconectou a TV no meio do vídeo: continua de onde parou
                            initialPositionMs = viewModel.playbackProgress.value.first
                                .takeIf { it > 1000L } ?: initialSeekPos,
                            onNextVideo = { viewModel.playNextInQueue() },
                            onProgress = { pos, dur ->
                                currentVideo?.let { viewModel.onVideoProgress(it.id, pos, dur) }
                            },
                            onEnded = { viewModel.onVideoEnded() },
                            togglePlayRequests = viewModel.playerToggleRequests,
                            onPlayingChanged = { viewModel.onPlayerPlayingChanged(it) }
                        )
                        runCatching {
                            pres.show()
                            activePresentation = pres
                        }
                    }
                }

                val pickHandler: (String?, Long?) -> Unit = { title, plId ->
                    pendingImportTitle = title
                    pendingImportPlaylistId = plId
                    pickVideosLauncher.launch(arrayOf("video/*"))
                }

                if (viewModel.isAndroidTv) {
                    TvAppShell(viewModel = viewModel, onPickLocalVideos = pickHandler)
                } else {
                    MobileAppShell(viewModel = viewModel, onPickLocalVideos = pickHandler)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // A fixação de tela pode ter sido desfeita pelo gesto do Android ou para conectar a TV
        viewModel.reassertKidLock(this, fromResume = true)
    }

    override fun onPause() {
        viewModel.onHostPaused()
        viewModel.flushChannelProgressNow()
        super.onPause()
    }

    override fun onDestroy() {
        uprightWatcher?.disable()
        activePresentation?.dismiss()
        activePresentation = null
        super.onDestroy()
    }

    private var uprightWatcher: OrientationEventListener? = null

    private fun enterLandscapeFullscreen() {
        uprightWatcher?.disable()
        uprightWatcher = null
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        // Como no YouTube: com a rotação automática ligada, deitar o celular e depois pôr em pé
        // de novo sai da tela cheia (só depois de ter visto o aparelho deitado de verdade)
        val autoRotate = runCatching {
            Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION) == 1
        }.getOrDefault(false)
        if (!autoRotate) return
        var seenLandscape = false
        uprightWatcher = object : OrientationEventListener(this) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == ORIENTATION_UNKNOWN) return
                if (degrees in 60..120 || degrees in 240..300) seenLandscape = true
                if (seenLandscape && (degrees <= 15 || degrees >= 345)) {
                    disable()
                    uprightWatcher = null
                    viewModel.setFullscreen(false)
                }
            }
        }.also { if (it.canDetectOrientation()) it.enable() }
    }

    /**
     * Saiu da tela cheia: volta em pé (no tablet, solta direto). Fica em pé até o aparelho
     * estar de fato em pé, e aí libera a rotação automática de novo, como o YouTube faz.
     */
    private fun returnToPortrait() {
        if (resources.configuration.smallestScreenWidthDp >= 600) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            return
        }
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        uprightWatcher?.disable()
        uprightWatcher = object : OrientationEventListener(this) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == ORIENTATION_UNKNOWN) return
                if (degrees <= 20 || degrees >= 340) {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    disable()
                    uprightWatcher = null
                }
            }
        }.also { if (it.canDetectOrientation()) it.enable() else requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    private fun applySystemBarsVisibility(hide: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hide) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}
