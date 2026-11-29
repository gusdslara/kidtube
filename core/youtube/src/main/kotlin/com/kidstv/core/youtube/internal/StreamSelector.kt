package com.kidstv.core.youtube.internal

import com.kidstv.core.youtube.ResolvedStreams
import com.kidstv.core.youtube.StreamPurpose
import com.kidstv.core.youtube.StreamSource

/** A stream as either extractor describes it; one selection rule for both. */
internal data class StreamCandidate(
    val url: String,
    val kind: Kind,
    val container: Container,
    val codec: String?,
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 0,
    val bitrate: Long = 0L,
    val sizeBytes: Long = -1L,
    /** Original-language audio (multi-language videos also list dubbed tracks). */
    val originalAudio: Boolean = true,
    /** "Stable volume" (DRC) copies of the audio track. */
    val drc: Boolean = false
) {
    enum class Kind { MUXED, VIDEO_ONLY, AUDIO_ONLY }
    enum class Container { MP4, WEBM, OTHER }

    /** Quality as YouTube labels it: the short side (1080 for 1920x1080 and 1080x1920). */
    val quality: Int get() = if (width > 0 && height > 0) minOf(width, height) else height
    val isH264: Boolean get() = codec?.startsWith("avc1") ?: (container == Container.MP4)
}

internal object StreamSelector {
    /**
     * Picks the best playable combination up to [maxHeight]:
     * H.264/MP4 first (hardware-decoded on every TV box), then quality and frame rate.
     * A video-only track + audio wins over a muxed file only when it is sharper.
     */
    fun select(
        videoId: String,
        candidates: List<StreamCandidate>,
        hlsUrl: String?,
        isLive: Boolean,
        maxHeight: Int,
        purpose: StreamPurpose,
        source: StreamSource,
        nowMs: Long = System.currentTimeMillis()
    ): ResolvedStreams? {
        val mp4Only = purpose == StreamPurpose.DOWNLOAD
        fun allowed(c: StreamCandidate) = !mp4Only || c.container == StreamCandidate.Container.MP4

        if (isLive) {
            return hlsUrl?.takeIf { purpose == StreamPurpose.PLAYBACK }
                ?.let { ResolvedStreams.Hls(videoId, it, source, expiryOf(it, nowMs)) }
        }

        val audios = candidates.filter { it.kind == StreamCandidate.Kind.AUDIO_ONLY && allowed(it) }
            .let { all -> all.filter { it.originalAudio && !it.drc }.ifEmpty { all } }
        val audio = audios.maxWithOrNull(
            compareBy<StreamCandidate>({ if (it.container == StreamCandidate.Container.MP4) 1 else 0 }, { it.bitrate })
        )
        val videoOnly = candidates
            .filter { it.kind == StreamCandidate.Kind.VIDEO_ONLY && it.quality in 1..maxHeight && allowed(it) }
            .maxWithOrNull(compareBy({ if (it.isH264) 1 else 0 }, { it.quality }, { it.fps }))
        val muxed = candidates
            .filter { it.kind == StreamCandidate.Kind.MUXED && it.quality <= maxHeight && allowed(it) }
            .maxWithOrNull(compareBy({ it.quality }, { if (it.container == StreamCandidate.Container.MP4) 1 else 0 }))

        return when {
            videoOnly != null && audio != null && videoOnly.quality > (muxed?.quality ?: 0) -> ResolvedStreams.Split(
                videoId = videoId,
                videoUrl = videoOnly.url,
                videoSizeBytes = videoOnly.sizeBytes,
                audioUrl = audio.url,
                audioSizeBytes = audio.sizeBytes,
                height = videoOnly.quality,
                source = source,
                expiresAtMs = minOf(expiryOf(videoOnly.url, nowMs), expiryOf(audio.url, nowMs))
            )

            muxed != null -> ResolvedStreams.Muxed(
                videoId,
                muxed.url,
                muxed.sizeBytes,
                muxed.quality,
                source,
                expiryOf(muxed.url, nowMs)
            )

            hlsUrl != null && purpose == StreamPurpose.PLAYBACK ->
                ResolvedStreams.Hls(videoId, hlsUrl, source, expiryOf(hlsUrl, nowMs))

            else -> null
        }
    }

    /** googlevideo URLs carry `expire=<epoch seconds>`; without it assume 6 hours. */
    fun expiryOf(url: String, nowMs: Long): Long {
        val seconds = Regex("""[?&/]expire[=/](\d{9,11})""").find(url)?.groupValues?.get(1)?.toLongOrNull()
        return seconds?.times(1000L) ?: (nowMs + DEFAULT_TTL_MS)
    }

    const val DEFAULT_TTL_MS = 6 * 60 * 60 * 1000L
}
