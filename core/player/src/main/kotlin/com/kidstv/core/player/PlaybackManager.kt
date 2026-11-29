package com.kidstv.core.player

import com.kidstv.core.common.di.ApplicationScope
import com.kidstv.core.data.repository.CatalogInsights
import com.kidstv.core.data.repository.ChannelRepository
import com.kidstv.core.data.repository.VideoRepository
import com.kidstv.core.data.repository.WatchRepository
import com.kidstv.core.data.session.UserMessages
import com.kidstv.core.model.ChannelWithVideos
import com.kidstv.core.model.Video
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** The video on screen, the queue it came from and the channel it belongs to (if any). */
data class NowPlaying(
    val video: Video,
    val queue: List<Video>,
    val channelId: Long?,
    val startPositionMs: Long,
) {
    val episodeIndex: Int get() = queue.indexOfFirst { it.id == video.id }
}

/** Decides where a video plays on a phone in TV mode (mirror, paired Android TV or nowhere). */
fun interface PlaybackRouter {
    sealed interface Route {
        data object Local : Route

        /** Played elsewhere (or refused); [clearCurrent] closes the local player. */
        data class Handled(val clearCurrent: Boolean) : Route
    }

    suspend fun route(video: Video, startMs: Long): Route
}

/**
 * Queue, cable-TV channels and the child's watch signals. Channels resume exactly where the
 * child stopped them; outside channels autoplay skips videos the child disliked.
 */
@Singleton
class PlaybackManager @Inject constructor(
    private val player: KidPlayer,
    private val channels: ChannelRepository,
    private val watch: WatchRepository,
    videos: VideoRepository,
    private val insights: CatalogInsights,
    private val router: PlaybackRouter,
    private val messages: UserMessages,
    @ApplicationScope appScope: CoroutineScope,
) {
    private val scope = CoroutineScope(appScope.coroutineContext + Dispatchers.Main.immediate)
    private val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying.asStateFlow()

    private val allChannels: StateFlow<List<ChannelWithVideos>> =
        channels.channels.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private var session: WatchSession? = null
    private var lastHistoryWriteMs = 0L
    private var lastChannelWriteMs = 0L

    /** Tracks one viewing of a video to learn what the child likes. */
    private class WatchSession(val videoId: Long, startMs: Long) {
        var watchedMs = 0L
        var lastPosMs = startMs
        var maxPosMs = startMs
        var durationMs = 0L
        var ended = false
        var progressed = false
    }

    init {
        scope.launch { player.state.collect(::onPlayerState) }
        scope.launch { player.ended.collect { onEnded(it) } }
        scope.launch { videos.videos.collect(::onCatalogChanged) }
    }

    fun play(video: Video, queue: List<Video> = insights.recommended.value.map { it.video }) {
        flushChannel()
        start(video, queue, channelId = null, startMs = 0L)
    }

    /**
     * Tunes a channel like cable TV: resumes the video and position where the child stopped it,
     * unless a specific programme was chosen.
     */
    fun tune(channel: ChannelWithVideos, explicitVideo: Video? = null, explicitStartMs: Long? = null) {
        if (channel.videos.isEmpty()) {
            messages.show("Canal ${channel.channel.channelNumber} (${channel.channel.name}) está vazio.")
            return
        }
        flushChannel()
        val saved = channel.channel.lastVideoId?.let { id -> channel.videos.firstOrNull { it.id == id } }
        val (target, startMs) = when {
            explicitVideo != null -> explicitVideo to (explicitStartMs ?: 0L)
            saved != null -> saved to channel.channel.lastPositionMs.coerceAtLeast(0L)
            else -> channel.videos.first() to 0L
        }
        scope.launch { channels.savePlaybackState(channel.channel.id, target.id, startMs) }
        start(target, channel.videos, channel.channel.id, startMs)
    }

    fun tuneNumber(number: Int): Boolean {
        val match = allChannels.value.firstOrNull { it.channel.channelNumber == number }
        if (match == null) {
            messages.show("Canal $number não encontrado.")
            return false
        }
        tune(match)
        return true
    }

    fun nextChannel() = zap(+1)

    fun previousChannel() = zap(-1)

    private fun zap(step: Int) {
        val list = allChannels.value.filter { it.videos.isNotEmpty() }.sortedBy { it.channel.channelNumber }
        if (list.isEmpty()) {
            messages.show("Nenhum canal com vídeos cadastrado.")
            return
        }
        val index = list.indexOfFirst { it.channel.id == _nowPlaying.value?.channelId }
        val target = when {
            index < 0 -> if (step > 0) list.first() else list.last()
            else -> list[(index + step + list.size) % list.size]
        }
        tune(target)
    }

    fun playNext() {
        val now = _nowPlaying.value ?: return
        val queue = now.queue
        if (queue.isEmpty()) return
        val index = queue.indexOfFirst { it.id == now.video.id }
        if (now.channelId != null) {
            val next = if (index >= 0 && index + 1 < queue.size) queue[index + 1] else queue.first()
            scope.launch { channels.savePlaybackState(now.channelId, next.id, 0L) }
            start(next, queue, now.channelId, 0L)
            return
        }
        // Outside channels the automatic queue skips videos the child disliked.
        val stats = insights.stats.value
        val ordered = if (index >= 0) queue.drop(index + 1) + queue.take(index) else queue
        val next = ordered.firstOrNull { (stats[it.id]?.rating ?: 0) >= 0 } ?: ordered.firstOrNull()
        if (next != null && next.id != now.video.id) play(next, queue)
    }

    /** The child picked another video from the queue shown while paused. */
    fun select(video: Video) {
        val now = _nowPlaying.value
        if (now?.channelId != null) {
            allChannels.value.firstOrNull { it.channel.id == now.channelId }?.let { tune(it, video, 0L) }
        } else {
            play(video, now?.queue ?: listOf(video))
        }
    }

    fun close() {
        finishSession()
        flushChannel()
        player.stop()
        _nowPlaying.value = null
    }

    /** Saves the channel position now (app going to background). */
    fun flushChannel() {
        val now = _nowPlaying.value ?: return
        val channelId = now.channelId ?: return
        val position = player.state.value.positionMs.takeIf { player.state.value.videoId == now.video.id } ?: return
        scope.launch { channels.savePlaybackState(channelId, now.video.id, position) }
    }

    /** A video in the queue was deleted or changed (e.g. finished downloading). */
    private fun onCatalogChanged(videos: List<Video>) {
        val now = _nowPlaying.value ?: return
        val byId = videos.associateBy { it.id }
        val fresh = byId[now.video.id] ?: return close()
        _nowPlaying.value = now.copy(video = fresh, queue = now.queue.mapNotNull { byId[it.id] })
    }

    private fun start(video: Video, queue: List<Video>, channelId: Long?, startMs: Long) {
        scope.launch {
            when (val route = router.route(video, startMs)) {
                is PlaybackRouter.Route.Handled -> {
                    if (route.clearCurrent) close()
                    return@launch
                }
                PlaybackRouter.Route.Local -> Unit
            }
            finishSession()
            session = WatchSession(video.id, startMs)
            _nowPlaying.value = NowPlaying(video, queue.ifEmpty { listOf(video) }, channelId, startMs)
            val local = video.playableLocalFile()
            val source = when {
                local != null -> PlayableSource.LocalFile(local)
                video.isYouTube -> PlayableSource.YouTube(video.youtubeId!!)
                else -> null
            }
            if (source == null) {
                messages.show("Arquivo do vídeo não encontrado no aparelho.")
                return@launch
            }
            player.load(video.id, source, startMs)
            watch.recordProgress(video.id, startMs, video.durationMs)
        }
    }

    private fun onPlayerState(state: PlayerState) {
        val now = _nowPlaying.value ?: return
        if (state.videoId != now.video.id) return
        val s = session?.takeIf { it.videoId == now.video.id } ?: return
        val pos = state.positionMs
        val delta = pos - s.lastPosMs
        if (delta in 1..6_000) s.watchedMs += delta
        s.lastPosMs = pos
        s.maxPosMs = maxOf(s.maxPosMs, pos)
        if (state.durationMs > 0) s.durationMs = state.durationMs
        if (pos > 0) s.progressed = true

        val t = System.currentTimeMillis()
        if (state.phase == PlayerState.Phase.READY && t - lastHistoryWriteMs >= HISTORY_EVERY_MS) {
            lastHistoryWriteMs = t
            scope.launch { watch.recordProgress(now.video.id, pos, state.durationMs) }
        }
        if (now.channelId != null && t - lastChannelWriteMs >= CHANNEL_EVERY_MS) {
            lastChannelWriteMs = t
            scope.launch { channels.savePlaybackState(now.channelId, now.video.id, pos) }
        }
    }

    private fun onEnded(videoId: Long) {
        if (_nowPlaying.value?.video?.id != videoId) return
        session?.ended = true
        playNext()
    }

    private fun finishSession() {
        val s = session ?: return
        session = null
        if (!s.progressed && !s.ended) return // never really played (error, sent to the TV…)
        val completed = s.ended || (s.durationMs > 0L && s.maxPosMs >= s.durationMs * 9 / 10)
        val skipped = !completed && s.watchedMs < 20_000L && (s.durationMs <= 0L || s.watchedMs < s.durationMs / 2)
        scope.launch { watch.recordSession(s.videoId, s.watchedMs, completed, skipped) }
    }

    companion object {
        private const val HISTORY_EVERY_MS = 5_000L
        private const val CHANNEL_EVERY_MS = 2_500L
    }
}
