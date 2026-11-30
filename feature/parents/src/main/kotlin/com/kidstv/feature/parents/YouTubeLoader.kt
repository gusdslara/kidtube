package com.kidstv.feature.parents

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.media3.exoplayer.source.MediaSource
import com.kidstv.core.model.YouTubeVideoDetails
import com.kidstv.core.model.YouTubeVideoSummary
import com.kidstv.core.youtube.ResolvedStreams

/** The parents' "Watch" page: details plus a muted preview stream and a full playback stream. */
data class YouTubeWatchInfo(
    val details: YouTubeVideoDetails,
    val preview: ResolvedStreams?,
    val playback: ResolvedStreams?,
    /** Only YouTube's embed can play it (googlevideo cuts our streams short); no download yet. */
    val embedOnly: Boolean = false
) {
    val title: String get() = details.title
    val channel: String? get() = details.channel
    val description: String get() = details.description
    val viewCount: Long get() = details.viewCount
    val uploadDate: String? get() = details.uploadDate
    val related: List<YouTubeVideoSummary> get() = details.related
}

/** What the parents' YouTube screens need from the data layer (provided by [YouTubeSearchViewModel]). */
interface YouTubeLoader {
    suspend fun watchInfo(videoId: String): YouTubeWatchInfo

    suspend fun search(query: String): List<YouTubeVideoSummary>

    fun mediaSource(streams: ResolvedStreams, withAudio: Boolean): MediaSource
}

val LocalYouTubeLoader = staticCompositionLocalOf<YouTubeLoader> {
    error("LocalYouTubeLoader not provided: wrap the parents' screens in ProvideYouTubeLoader")
}
