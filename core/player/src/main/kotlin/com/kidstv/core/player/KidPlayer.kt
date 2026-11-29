package com.kidstv.core.player

import android.content.Context
import android.net.ConnectivityManager
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import com.kidstv.core.common.di.ApplicationScope
import com.kidstv.core.data.repository.ParentalRepository
import com.kidstv.core.model.StreamQuality
import com.kidstv.core.youtube.StreamResolver
import com.kidstv.core.youtube.VideoUnavailableException
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The app's one video player. ExoPlayer plays our own extracted streams (no YouTube embed, so no
 * ads and no "playback disabled outside YouTube"), downloaded files and device videos. The phone
 * page, mini-player, fullscreen, the TV and the mirrored screen all attach to this same instance,
 * so switching between them never reloads the video. A MediaSession routes remote/headset keys.
 */
@OptIn(UnstableApi::class)
@Singleton
class KidPlayer @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val resolver: StreamResolver,
    private val sources: MediaSources,
    private val parental: ParentalRepository,
    @ApplicationScope appScope: CoroutineScope
) {
    private val scope = CoroutineScope(appScope.coroutineContext + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val _ended = MutableSharedFlow<Long>(extraBufferCapacity = 4)

    /** Emits the catalog id of each video that played to the end. */
    val ended: SharedFlow<Long> = _ended.asSharedFlow()

    private var loadJob: Job? = null
    private var current: Request? = null
    private var session: MediaSession? = null

    private data class Request(val videoId: Long, val source: PlayableSource, var retriedExpired: Boolean = false)

    /** Created on first use, on the main thread (ExoPlayer's application looper). */
    val player: ExoPlayer by lazy {
        ExoPlayer.Builder(context)
            .setSeekForwardIncrementMs(10_000)
            .build().apply {
                setAudioAttributes(
                    AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                    true
                )
                setHandleAudioBecomingNoisy(true)
                setWakeMode(C.WAKE_MODE_NETWORK)
                addListener(listener)
                session = MediaSession.Builder(context, this).setId("kidtube").build()
                startTicker()
            }
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val phase = when (playbackState) {
                Player.STATE_BUFFERING -> PlayerState.Phase.BUFFERING

                Player.STATE_READY -> PlayerState.Phase.READY

                Player.STATE_ENDED -> PlayerState.Phase.ENDED

                else -> _state.value.phase.takeIf { it == PlayerState.Phase.RESOLVING || it == PlayerState.Phase.ERROR }
                    ?: PlayerState.Phase.IDLE
            }
            _state.update { it.copy(phase = phase) }
            syncPosition()
            if (playbackState == Player.STATE_ENDED) current?.videoId?.let(_ended::tryEmit)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            _state.update { it.copy(playWhenReady = playWhenReady) }
        }

        override fun onPlayerError(error: PlaybackException) {
            val request = current ?: return
            val refused = generateSequence(error.cause) { it.cause }
                .any { it is HttpDataSource.InvalidResponseCodeException && it.responseCode in setOf(403, 410) }
            // Stream URLs expire (or are bound to another IP after a network change):
            // resolve again once and continue where the child was.
            if (refused && request.source is PlayableSource.YouTube && !request.retriedExpired) {
                request.retriedExpired = true
                resolver.invalidate(request.source.youtubeId)
                load(request.videoId, request.source, player.currentPosition, keepRequest = request)
                return
            }
            fail(PlayerError("Não foi possível carregar este vídeo agora.", unavailable = false))
        }
    }

    /** Loads [source] for catalog video [videoId] and starts playing at [startMs]. */
    fun load(videoId: Long, source: PlayableSource, startMs: Long = 0L) = load(videoId, source, startMs, keepRequest = null)

    private fun load(videoId: Long, source: PlayableSource, startMs: Long, keepRequest: Request?) {
        val request = keepRequest ?: Request(videoId, source)
        if (keepRequest == null && current == request) {
            when (_state.value.phase) {
                PlayerState.Phase.ERROR, PlayerState.Phase.IDLE -> Unit

                PlayerState.Phase.ENDED -> {
                    player.seekTo(startMs.coerceAtLeast(0L))
                    player.playWhenReady = true
                    return
                }

                else -> return // same video already loaded (e.g. inline -> fullscreen -> TV mirror)
            }
        }
        current = request
        loadJob?.cancel()
        _state.value = PlayerState(videoId = videoId, phase = PlayerState.Phase.RESOLVING, playWhenReady = true, positionMs = startMs)
        loadJob = scope.launch {
            try {
                val mediaSource = when (source) {
                    is PlayableSource.LocalFile -> sources.file(source.path)
                    is PlayableSource.YouTube -> sources.create(resolver.resolve(source.youtubeId, maxHeight()))
                }
                player.setMediaSource(mediaSource, startMs.coerceAtLeast(0L))
                player.prepare()
                player.playWhenReady = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: VideoUnavailableException) {
                fail(PlayerError("Este vídeo não está disponível no YouTube.", unavailable = true))
            } catch (e: Exception) {
                fail(PlayerError("Sem conexão com o YouTube agora. Verifique a internet.", unavailable = false))
            }
        }
    }

    /** Tries the current video again (after an error). */
    fun retry() {
        val request = current ?: return
        current = null
        load(request.videoId, request.source, _state.value.positionMs)
    }

    fun togglePlay() {
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
        player.playWhenReady = !player.playWhenReady
    }

    fun pause() {
        player.playWhenReady = false
    }

    fun play() {
        player.playWhenReady = true
    }

    /** Stops and forgets the current video (player closed). */
    fun stop() {
        loadJob?.cancel()
        current = null
        player.stop()
        player.clearMediaItems()
        _state.value = PlayerState()
    }

    private fun fail(error: PlayerError) {
        _state.update { it.copy(phase = PlayerState.Phase.ERROR, error = error, playWhenReady = false) }
    }

    /** 1080p on Wi-Fi/Ethernet; the parents' limit (480p by default) on mobile data. */
    private fun maxHeight(): Int {
        val metered = context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: false
        return if (metered) parental.settings.value.mobileDataMaxHeight else StreamQuality.WIFI_MAX_HEIGHT
    }

    private fun syncPosition() {
        val p = player
        _state.update {
            it.copy(
                positionMs = p.currentPosition.coerceAtLeast(0L),
                durationMs = p.duration.takeIf { d -> d != C.TIME_UNSET }?.coerceAtLeast(0L) ?: it.durationMs
            )
        }
    }

    private fun startTicker() {
        scope.launch {
            while (isActive) {
                delay(TICK_MS)
                if (current != null && (player.isPlaying || player.playbackState == Player.STATE_BUFFERING)) syncPosition()
            }
        }
    }

    companion object {
        private const val TICK_MS = 500L
    }
}
