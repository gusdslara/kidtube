package com.kidstv.core.player.mirror

import android.app.Presentation
import android.content.Context
import android.os.Bundle
import android.view.Display
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.kidstv.core.designsystem.KidsTvTheme
import com.kidstv.core.player.KidPlayer
import com.kidstv.core.player.PlaybackManager
import com.kidstv.core.player.ui.KidVideoPlayer
import com.kidstv.core.player.ui.PlayerActions

/**
 * The mirrored TV (TV mode on the phone): shows the app's player full screen on the second
 * display while the phone becomes the list and the remote. Same player instance, no reload.
 */
class TvMirrorPresentation(
    outerContext: Context,
    display: Display,
    private val lifecycleOwner: LifecycleOwner,
    private val savedStateRegistryOwner: SavedStateRegistryOwner,
    private val kidPlayer: KidPlayer,
    private val playback: PlaybackManager,
) : Presentation(outerContext, display) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.decorView?.let { decor ->
            decor.setViewTreeLifecycleOwner(lifecycleOwner)
            decor.setViewTreeSavedStateRegistryOwner(savedStateRegistryOwner)
        }
        val content = ComposeView(context).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(savedStateRegistryOwner)
            setContent {
                KidsTvTheme {
                    val nowPlaying by playback.nowPlaying.collectAsStateWithLifecycle()
                    val state by kidPlayer.state.collectAsStateWithLifecycle()
                    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                        val current = nowPlaying
                        if (current == null) {
                            Text(
                                text = "Escolha um vídeo ou canal na lista do celular para assistir na TV",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                                modifier = Modifier.padding(24.dp),
                            )
                        } else {
                            KidVideoPlayer(
                                player = kidPlayer.player,
                                state = state,
                                nowPlaying = current,
                                actions = PlayerActions(kidPlayer::togglePlay, kidPlayer::retry, playback::playNext, playback::select),
                                isFullscreen = true,
                                modifier = Modifier.fillMaxSize(),
                                autoSkipOnError = true,
                            )
                        }
                    }
                }
            }
        }
        setContentView(content)
    }
}
