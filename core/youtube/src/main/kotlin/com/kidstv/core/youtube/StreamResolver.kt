package com.kidstv.core.youtube

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resolves and caches stream URLs until shortly before googlevideo expires them, so replaying a
 * video, the mini-player and the TV mirror do not re-extract. One extraction per video at a time.
 */
@Singleton
class StreamResolver @Inject constructor(private val client: YouTubeClient) {
    private data class Key(val videoId: String, val maxHeight: Int, val purpose: StreamPurpose)

    private val cache = ConcurrentHashMap<Key, ResolvedStreams>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    suspend fun resolve(
        videoId: String,
        maxHeight: Int,
        purpose: StreamPurpose = StreamPurpose.PLAYBACK,
        nowMs: Long = System.currentTimeMillis(),
    ): ResolvedStreams {
        val key = Key(videoId, maxHeight, purpose)
        cache[key]?.takeIf { it.expiresAtMs - SAFETY_MS > nowMs }?.let { return it }
        return locks.getOrPut(videoId) { Mutex() }.withLock {
            cache[key]?.takeIf { it.expiresAtMs - SAFETY_MS > nowMs }
                ?: client.streams(videoId, maxHeight, purpose).also { cache[key] = it }
        }
    }

    /** Drops cached URLs (the player got a 403: they expired early or were bound to another IP). */
    fun invalidate(videoId: String) {
        cache.keys.removeAll { it.videoId == videoId }
    }

    companion object {
        private const val SAFETY_MS = 10 * 60 * 1000L
    }
}
