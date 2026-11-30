package com.kidstv.core.youtube.internal

import com.kidstv.core.youtube.ResolvedStreams
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Checks that googlevideo serves the whole file, not just its start. Without a PO token YouTube
 * answers only the first ~4 MB of "made for kids" videos and 403s every range after that, so
 * playback would stop after a minute or two and downloads would fail. One small range request
 * near the end of each track tells the two cases apart.
 */
internal class FullAccessProbe(private val http: OkHttpClient) {

    /** False only when googlevideo refuses the tail of a track; network errors count as served. */
    fun isFullyServed(streams: ResolvedStreams): Boolean {
        val tracks = when (streams) {
            is ResolvedStreams.Muxed -> listOf(streams.url to streams.sizeBytes)
            is ResolvedStreams.Split -> listOf(streams.videoUrl to streams.videoSizeBytes, streams.audioUrl to streams.audioSizeBytes)
            is ResolvedStreams.Hls -> return true
        }
        return tracks.all { (url, size) -> tailServed(url, size, streams.userAgent) }
    }

    private fun tailServed(url: String, sizeBytes: Long, userAgent: String): Boolean {
        val start = if (sizeBytes > 0) sizeBytes - PROBE_BYTES else UNKNOWN_SIZE_OFFSET
        if (start < FREE_PREFIX_BYTES) return true // the whole file fits in what is always served
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Range", "bytes=$start-${start + PROBE_BYTES - 1}")
            .build()
        val code = runCatching { http.newCall(request).execute().use { it.code } }.getOrNull() ?: return true
        return code != 403
    }

    companion object {
        /** googlevideo always serves this much of a restricted file (measured: about 4 MB). */
        const val FREE_PREFIX_BYTES = 3L * 1024 * 1024
        private const val PROBE_BYTES = 1024L

        /** Size unknown: ask past the free prefix; a short file answers 416, which is fine. */
        private const val UNKNOWN_SIZE_OFFSET = 8L * 1024 * 1024
    }
}
