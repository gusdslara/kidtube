package com.kidstv.app

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.OrientationEventListener
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.kidstv.core.common.DeviceInfo
import com.kidstv.core.data.repository.ParentalRepository
import com.kidstv.core.data.session.KidLock
import com.kidstv.core.designsystem.KidsTvTheme
import com.kidstv.core.player.KidPlayer
import com.kidstv.core.player.PlaybackManager
import com.kidstv.core.player.mirror.TvMirrorPresentation
import com.kidstv.core.player.ui.PlayerViewModel
import com.kidstv.feature.parents.ParentsViewModel
import com.kidstv.feature.parents.ProvideYouTubeLoader
import com.kidstv.feature.phone.MobileAppShell
import com.kidstv.feature.remote.TvConnection
import com.kidstv.feature.remote.TvSyncLink
import com.kidstv.feature.tv.TvAppShell
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var parental: ParentalRepository

    @Inject lateinit var kidLock: KidLock

    @Inject lateinit var tvConnection: TvConnection

    @Inject lateinit var kidPlayer: KidPlayer

    @Inject lateinit var playback: PlaybackManager

    private val playerVm: PlayerViewModel by viewModels()
    private val parentsVm: ParentsViewModel by viewModels()

    private val isAndroidTv by lazy { DeviceInfo.isAndroidTv(this) }
    private var pendingImport: Pair<String?, Long?> = null to null
    private var mirror: TvMirrorPresentation? = null
    private var orientationWatcher: OrientationEventListener? = null

    private val pickVideos = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        val (title, channelId) = pendingImport
        if (uris.isNotEmpty()) parentsVm.importLocalVideos(uris, title, channelId)
        pendingImport = null to null
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Keep the splash until the parental settings are read: the child lock must hold from frame one.
        installSplashScreen().setKeepOnScreenCondition { !parental.isLoaded.value }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        askNotificationPermission()
        if (savedInstanceState == null) handleLink(intent)

        // Child lock watchdog: Android lets Back + Recents unpin without a PIN, so pin again.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(700)
                    kidLock.reassert(this@MainActivity)
                }
            }
        }

        setContent {
            KidsTvTheme {
                val settings by parental.settings.collectAsStateWithLifecycle()
                val display by tvConnection.display.collectAsStateWithLifecycle()
                val nowPlaying by playerVm.nowPlaying.collectAsStateWithLifecycle()
                val isFullscreen by playerVm.isFullscreen.collectAsStateWithLifecycle()

                LaunchedEffect(settings.isKidLockActive, isFullscreen) {
                    setSystemBarsHidden(settings.isKidLockActive || isFullscreen)
                }

                // Fullscreen is always landscape (like YouTube Kids); leaving it goes back upright.
                val playingHere = nowPlaying != null && !settings.forceTvListOnlyMode
                LaunchedEffect(isFullscreen, playingHere) {
                    if (isAndroidTv) return@LaunchedEffect
                    if (isFullscreen && playingHere) {
                        enterLandscapeFullscreen()
                    } else if (requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) {
                        returnToPortrait()
                    }
                }

                // TV mode with a mirrored TV: the player goes full screen on the second display.
                LaunchedEffect(display, settings.forceTvListOnlyMode) {
                    mirror?.dismiss()
                    mirror = null
                    val target = display
                    if (!isAndroidTv && target != null && settings.forceTvListOnlyMode) {
                        val presentation = TvMirrorPresentation(this@MainActivity, target, this@MainActivity, this@MainActivity, kidPlayer, playback)
                        runCatching { presentation.show() }.onSuccess { mirror = presentation }
                    }
                }

                val pickHandler: (String?, Long?) -> Unit = { title, channelId ->
                    pendingImport = title to channelId
                    pickVideos.launch(arrayOf("video/*"))
                }
                // The parents' search previews and "Watch" page load through this, on phone and TV.
                ProvideYouTubeLoader {
                    if (isAndroidTv) TvAppShell(onPickLocalVideos = pickHandler) else MobileAppShell(onPickLocalVideos = pickHandler)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    /** kidtube://tv-sync?tv=… from the TV's QR page: "Copy library to the TV" (phones only). */
    private fun handleLink(intent: Intent?) {
        val uri = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return
        if (isAndroidTv) return
        TvSyncLink.offer(uri.scheme, uri.host, uri.getQueryParameter("tv"))
    }

    override fun onResume() {
        super.onResume()
        kidLock.reassert(this, fromResume = true)
    }

    override fun onPause() {
        kidLock.onHostPaused()
        playback.flushChannel()
        super.onPause()
    }

    override fun onDestroy() {
        orientationWatcher?.disable()
        mirror?.dismiss()
        mirror = null
        super.onDestroy()
    }

    private fun askNotificationPermission() {
        if (isAndroidTv || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun enterLandscapeFullscreen() {
        orientationWatcher?.disable()
        orientationWatcher = null
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        // As on YouTube: with auto-rotate on, lying the phone down and standing it up again leaves
        // fullscreen (only after the device was really seen in landscape).
        val autoRotate = runCatching { Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION) == 1 }.getOrDefault(false)
        if (!autoRotate) return
        var seenLandscape = false
        orientationWatcher = object : OrientationEventListener(this) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == ORIENTATION_UNKNOWN) return
                if (degrees in 60..120 || degrees in 240..300) seenLandscape = true
                if (seenLandscape && (degrees <= 15 || degrees >= 345)) {
                    disable()
                    orientationWatcher = null
                    playerVm.setFullscreen(false)
                }
            }
        }.also { if (it.canDetectOrientation()) it.enable() }
    }

    /** Back upright after fullscreen (tablets: free); auto-rotate returns once the phone is upright. */
    private fun returnToPortrait() {
        if (resources.configuration.smallestScreenWidthDp >= 600) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            return
        }
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        orientationWatcher?.disable()
        orientationWatcher = object : OrientationEventListener(this) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == ORIENTATION_UNKNOWN) return
                if (degrees <= 20 || degrees >= 340) {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    disable()
                    orientationWatcher = null
                }
            }
        }.also { if (it.canDetectOrientation()) it.enable() else requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    private fun setSystemBarsHidden(hide: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hide) controller.hide(WindowInsetsCompat.Type.systemBars()) else controller.show(WindowInsetsCompat.Type.systemBars())
    }
}
