package com.kidstv.core.youtube

import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Resolves and caches stream URLs until shortly before googlevideo expires them, so replaying a
 * video, the mini-player and the TV mirror do not re-extract. One extraction per video at a time.
 */
@Singleton
class StreamResolver @Inject constructor(private val client: YouTubeClient) {
    private data class Key(val videoId: String, val maxHeight: Int, val purpose: StreamPurpose)

    private val cache = ConcurrentHashMap<Key, ResolvedStreams>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    /** Videos whose streams googlevideo cuts short, and when we found out (see [StreamsRestrictedException]). */
    private val restricted = ConcurrentHashMap<String, Long>()

    suspend fun resolve(
        videoId: String,
        maxHeight: Int,
        purpose: StreamPurpose = StreamPurpose.PLAYBACK,
        nowMs: Long = System.currentTimeMillis()
    ): ResolvedStreams {
        val key = Key(videoId, maxHeight, purpose)
        cache[key]?.takeIf { it.expiresAtMs - SAFETY_MS > nowMs }?.let { return it }
        return locks.getOrPut(videoId) { Mutex() }.withLock {
            restricted[videoId]?.takeIf { nowMs - it < RESTRICTED_TTL_MS }?.let { throw StreamsRestrictedException(videoId) }
            cache[key]?.takeIf { it.expiresAtMs - SAFETY_MS > nowMs }
                ?: try {
                    client.streams(videoId, maxHeight, purpose).also {
                        // A SABR download stream is used once and released by the downloader.
                        if (!(it.source == StreamSource.SABR && purpose == StreamPurpose.DOWNLOAD)) cache[key] = it
                    }
                } catch (e: StreamsRestrictedException) {
                    restricted[videoId] = nowMs
                    throw e
                }
        }
    }

    /** Drops cached URLs (the player got a 403: they expired early or were bound to another IP). */
    fun invalidate(videoId: String) {
        cache.keys.removeAll { it.videoId == videoId }
        restricted.remove(videoId)
    }

    companion object {
        private const val SAFETY_MS = 10 * 60 * 1000L

        /** How long to remember that a video only plays in the embed before checking again. */
        private const val RESTRICTED_TTL_MS = 30 * 60 * 1000L
    }
}
