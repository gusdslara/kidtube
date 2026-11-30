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
import com.kidstv.core.player.embed.EmbedPlayer
import com.kidstv.core.youtube.StreamResolver
import com.kidstv.core.youtube.StreamsRestrictedException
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
 * ads and no "playback disabled outside YouTube"), downloaded files and device videos. Videos
 * whose streams googlevideo cuts short ("made for kids" without a PO token) play in YouTube's
 * embed ([EmbedPlayer]) behind the same controls and [state]. The phone
 * page, mini-player, fullscreen, the TV and the mirrored screen all attach to this same instance,
 * so switching between them never reloads the video. A MediaSession routes remote/headset keys.
 */
@OptIn(UnstableApi::class)
@Singleton
class KidPlayer @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val resolver: StreamResolver,
    private val sources: MediaSources,
    private val embed: EmbedPlayer,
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
            if (_state.value.embedded) return // ExoPlayer was stopped for the embed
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
            if (_state.value.embedded) return
            _state.update { it.copy(playWhenReady = playWhenReady) }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (_state.value.embedded) return
            val request = current ?: return
            val causes = generateSequence(error.cause) { it.cause }.toList()
            val refused = causes.any { it is HttpDataSource.InvalidResponseCodeException && it.responseCode in setOf(403, 410) }
            val sabrFailed = causes.any { it is SabrStreamException }
            // A SABR stream that broke twice: YouTube's embed is the last resort.
            if (sabrFailed && request.retriedExpired && request.source is PlayableSource.YouTube) {
                startEmbedded(request, player.currentPosition)
                return
            }
            // Stream URLs expire (or are bound to another IP after a network change):
            // resolve again once and continue where the child was.
            if ((refused || sabrFailed) && request.source is PlayableSource.YouTube && !request.retriedExpired) {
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
                    if (_state.value.embedded) {
                        embed.seekTo(startMs.coerceAtLeast(0L))
                        embed.play()
                    } else {
                        player.seekTo(startMs.coerceAtLeast(0L))
                        player.playWhenReady = true
                    }
                    return
                }

                else -> return // same video already loaded (e.g. inline -> fullscreen -> TV mirror)
            }
        }
        current = request
        loadJob?.cancel()
        embed.stop()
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
            } catch (e: StreamsRestrictedException) {
                startEmbedded(request, startMs)
            } catch (e: VideoUnavailableException) {
                fail(PlayerError("Este vídeo não está disponível no YouTube.", unavailable = true))
            } catch (e: Exception) {
                fail(PlayerError("Sem conexão com o YouTube agora. Verifique a internet.", unavailable = false))
            }
        }
    }

    /** Plays [request] in YouTube's embed; it stays in RESOLVING (thumbnail) until it really plays. */
    private fun startEmbedded(request: Request, startMs: Long) {
        val source = request.source as? PlayableSource.YouTube ?: return
        player.stop()
        player.clearMediaItems()
        _state.update { it.copy(embedded = true, phase = PlayerState.Phase.RESOLVING, playWhenReady = true) }
        embed.listener = object : EmbedPlayer.Listener {
            override fun onState(state: Int) {
                if (current !== request) return
                when (state) {
                    EMBED_PLAYING -> _state.update { it.copy(phase = PlayerState.Phase.READY, playWhenReady = true, error = null) }

                    EMBED_PAUSED -> _state.update { it.copy(phase = PlayerState.Phase.READY, playWhenReady = false) }

                    EMBED_BUFFERING -> _state.update {
                        if (it.phase == PlayerState.Phase.RESOLVING) it else it.copy(phase = PlayerState.Phase.BUFFERING)
                    }

                    EMBED_ENDED -> {
                        _state.update { it.copy(phase = PlayerState.Phase.ENDED, playWhenReady = false) }
                        _ended.tryEmit(request.videoId)
                    }
                }
            }

            override fun onProgress(positionMs: Long, durationMs: Long) {
                if (current !== request || positionMs <= 0L) return
                _state.update { it.copy(positionMs = positionMs, durationMs = durationMs.takeIf { d -> d > 0 } ?: it.durationMs) }
            }

            override fun onError(code: Int) {
                if (current !== request) return
                fail(
                    if (code in EmbedPlayer.UNAVAILABLE_CODES) {
                        PlayerError("Este vídeo não pode ser tocado fora do YouTube.", unavailable = true)
                    } else {
                        PlayerError("Não foi possível carregar este vídeo agora.", unavailable = false)
                    }
                )
            }
        }
        embed.load(source.youtubeId, startMs)
    }

    /** Tries the current video again (after an error). */
    fun retry() {
        val request = current ?: return
        current = null
        load(request.videoId, request.source, _state.value.positionMs)
    }

    fun togglePlay() {
        val s = _state.value
        if (s.embedded) {
            when {
                s.phase == PlayerState.Phase.ENDED -> {
                    embed.seekTo(0L)
                    embed.play()
                }

                s.playWhenReady -> embed.pause()

                else -> embed.play()
            }
            _state.update { it.copy(playWhenReady = !s.playWhenReady || s.phase == PlayerState.Phase.ENDED) }
            return
        }
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
        player.playWhenReady = !player.playWhenReady
    }

    fun pause() {
        if (_state.value.embedded) {
            embed.pause()
            _state.update { it.copy(playWhenReady = false) }
        } else {
            player.playWhenReady = false
        }
    }

    fun play() {
        if (_state.value.embedded) {
            embed.play()
            _state.update { it.copy(playWhenReady = true) }
        } else {
            player.playWhenReady = true
        }
    }

    /** Stops and forgets the current video (player closed). */
    fun stop() {
        loadJob?.cancel()
        current = null
        embed.stop()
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
                if (current != null && !_state.value.embedded && (player.isPlaying || player.playbackState == Player.STATE_BUFFERING)) syncPosition()
            }
        }
    }

    companion object {
        private const val TICK_MS = 500L
        private const val EMBED_ENDED = 0
        private const val EMBED_PLAYING = 1
        private const val EMBED_PAUSED = 2
        private const val EMBED_BUFFERING = 3
    }
}
