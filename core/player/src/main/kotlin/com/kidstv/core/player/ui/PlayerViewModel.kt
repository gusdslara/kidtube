package com.kidstv.core.player.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.kidstv.core.model.ChannelWithVideos
import com.kidstv.core.model.Video
import com.kidstv.core.player.KidPlayer
import com.kidstv.core.player.NowPlaying
import com.kidstv.core.player.PlaybackManager
import com.kidstv.core.player.PlayerState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Screen-side handle on the app's player: what is playing, its state and the child's actions. */
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val kidPlayer: KidPlayer,
    private val playback: PlaybackManager,
) : ViewModel() {
    val state: StateFlow<PlayerState> = kidPlayer.state
    val nowPlaying: StateFlow<NowPlaying?> = playback.nowPlaying
    val player: Player get() = kidPlayer.player

    val currentVideo: StateFlow<Video?> = nowPlaying.map { it?.video }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val activeQueue: StateFlow<List<Video>> = nowPlaying.map { it?.queue.orEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val activeChannelId: StateFlow<Long?> = nowPlaying.map { it?.channelId }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val playerPlaying: StateFlow<Boolean> = state.map { it.playWhenReady }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val playbackProgress: StateFlow<Pair<Long, Long>> = state.map { it.positionMs to it.durationMs }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0L to 0L)

    private val _isFullscreen = MutableStateFlow(false)
    val isFullscreen: StateFlow<Boolean> = _isFullscreen.asStateFlow()

    fun actions(onToggleFullscreen: (() -> Unit)? = null) = PlayerActions(
        onTogglePlay = kidPlayer::togglePlay,
        onRetry = kidPlayer::retry,
        onNext = playback::playNext,
        onSelectVideo = playback::select,
        onToggleFullscreen = onToggleFullscreen,
    )

    fun playVideo(video: Video, queue: List<Video>? = null) = if (queue == null) playback.play(video) else playback.play(video, queue)

    fun tuneChannel(channel: ChannelWithVideos, explicitVideo: Video? = null, explicitStartMs: Long? = null) =
        playback.tune(channel, explicitVideo, explicitStartMs)

    fun tuneChannelByNumber(number: Int): Boolean = playback.tuneNumber(number)

    fun nextChannel() = playback.nextChannel()

    fun previousChannel() = playback.previousChannel()

    fun playNextInQueue() = playback.playNext()

    fun togglePlayerPlayback() = kidPlayer.togglePlay()

    fun closePlayer() {
        playback.close()
        _isFullscreen.value = false
    }

    fun setFullscreen(fullscreen: Boolean) {
        _isFullscreen.value = fullscreen
    }

    fun flushChannelProgressNow() = playback.flushChannel()
}
