package com.kidstv.core.player

/** What the kid player is doing, for the overlay and the "now playing" bars. */
data class PlayerState(
    /** Catalog id of the loaded video, or null when nothing is loaded. */
    val videoId: Long? = null,
    val phase: Phase = Phase.IDLE,
    /** The child (or the remote) wants it playing; buffering keeps this true. */
    val playWhenReady: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val error: PlayerError? = null,
    /**
     * Playing in YouTube's embed instead of our player: googlevideo only serves the start of this
     * video's streams (see [com.kidstv.core.youtube.StreamsRestrictedException]). YouTube may show ads.
     */
    val embedded: Boolean = false
) {
    enum class Phase { IDLE, RESOLVING, BUFFERING, READY, ENDED, ERROR }

    val isLoading: Boolean get() = phase == Phase.RESOLVING || phase == Phase.BUFFERING
}

data class PlayerError(val message: String, val unavailable: Boolean)

/** What to play: a file on the device, or a YouTube video resolved by our extractor. */
sealed interface PlayableSource {
    data class LocalFile(val path: String) : PlayableSource
    data class YouTube(val youtubeId: String) : PlayableSource
}
