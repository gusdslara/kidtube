package com.kidstv.core.youtube

/** Playable URLs for one video, ready for ExoPlayer or the downloader. */
sealed interface ResolvedStreams {
    val videoId: String
    val height: Int
    val source: StreamSource

    /** User-Agent to send when fetching these URLs. */
    val userAgent: String get() = source.userAgent

    /** Wall-clock time (ms) when googlevideo stops accepting these URLs. */
    val expiresAtMs: Long

    /** One file with video and audio (YouTube serves these up to 360p). */
    data class Muxed(
        override val videoId: String,
        val url: String,
        val sizeBytes: Long,
        override val height: Int,
        override val source: StreamSource,
        override val expiresAtMs: Long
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
        override val expiresAtMs: Long
    ) : ResolvedStreams

    /** Live streams. */
    data class Hls(
        override val videoId: String,
        val url: String,
        override val source: StreamSource,
        override val expiresAtMs: Long
    ) : ResolvedStreams {
        override val height: Int get() = 0
    }
}

/**
 * Who unlocked the URLs. googlevideo checks that media requests come from the same kind of client
 * that asked for them (an iOS-client URL fetched with a browser User-Agent answers 403), so the
 * player and the downloader send [userAgent].
 */
enum class StreamSource(val userAgent: String) {
    NEWPIPE("Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"),
    APP_CLIENT_IOS("com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"),
    APP_CLIENT_ANDROID("com.google.android.youtube/20.10.38 (Linux; U; Android 11) gzip"),

    /** sabr:// streams of the WEB client with on-device PO tokens (see [SabrStreams]). */
    SABR("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
}

/** What the stream is for: playback can use any codec ExoPlayer handles, downloads need MP4/M4A. */
enum class StreamPurpose { PLAYBACK, DOWNLOAD }

/** Thrown when neither NewPipe nor the app clients can play a video (removed, private, blocked). */
open class VideoUnavailableException(val videoId: String, message: String, cause: Throwable? = null) :
    Exception(message, cause)

/**
 * The URLs resolved, but googlevideo serves only their first few MB. YouTube does this to "made
 * for kids" videos requested without a PO token. KidTube then streams them over SABR with tokens
 * minted on the device ([RestrictedStreams]); this is thrown only when that fails too, and the
 * player falls back to the YouTube embed.
 */
class StreamsRestrictedException(videoId: String) :
    VideoUnavailableException(videoId, "O YouTube só libera este vídeo pelo player dele.")
