package com.kidstv.core.youtube

/** Playable URLs for one video, ready for ExoPlayer or the downloader. */
sealed interface ResolvedStreams {
    val videoId: String
    val height: Int
    val source: StreamSource

    /** Wall-clock time (ms) when googlevideo stops accepting these URLs. */
    val expiresAtMs: Long

    /** One file with video and audio (YouTube serves these up to 360p). */
    data class Muxed(
        override val videoId: String,
        val url: String,
        val sizeBytes: Long,
        override val height: Int,
        override val source: StreamSource,
        override val expiresAtMs: Long,
    ) : ResolvedStreams

    /** Separate video-only and audio-only tracks, merged by the player or muxed after download. */
    data class Split(
        override val videoId: String,
        val videoUrl: String,
        val videoSizeBytes: Long,
        val audioUrl: String,
        val audioSizeBytes: Long,
        override val height: Int,
        override val source: StreamSource,
        override val expiresAtMs: Long,
    ) : ResolvedStreams

    /** Live streams. */
    data class Hls(
        override val videoId: String,
        val url: String,
        override val source: StreamSource,
        override val expiresAtMs: Long,
    ) : ResolvedStreams {
        override val height: Int get() = 0
    }
}

enum class StreamSource { NEWPIPE, APP_CLIENT_IOS, APP_CLIENT_ANDROID }

/** What the stream is for: playback can use any codec ExoPlayer handles, downloads need MP4/M4A. */
enum class StreamPurpose { PLAYBACK, DOWNLOAD }

/** Thrown when neither NewPipe nor the app clients can play a video (removed, private, blocked). */
class VideoUnavailableException(val videoId: String, message: String, cause: Throwable? = null) :
    Exception(message, cause)
