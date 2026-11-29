package com.kidstv.core.model

/** What the child thought of a video: explicit like/dislike plus implicit signals. */
data class VideoStats(
    val videoId: Long,
    /** 1 = liked, -1 = disliked, 0 = not rated. */
    val rating: Int = 0,
    val ratedAt: Long = 0L,
    val playCount: Int = 0,
    val completedCount: Int = 0,
    val skipCount: Int = 0,
    val totalWatchMs: Long = 0L,
    val lastPlayedAt: Long = 0L,
)

object Rating {
    const val LIKE = 1
    const val NONE = 0
    const val DISLIKE = -1
}

data class WatchHistoryEntry(
    val id: Long = 0L,
    val videoId: Long,
    val watchedAt: Long,
    val lastPositionMs: Long,
    val durationMs: Long,
)

data class HistoryItem(val history: WatchHistoryEntry, val video: Video)

data class ScoredVideo(
    val video: Video,
    val score: Double,
    /** Short explanation shown to parents. */
    val reason: String,
)

/** The child's taste profile, from likes and what they watch to the end. */
data class TasteProfile(
    val tokenWeights: Map<String, Double>,
    val channelWeights: Map<String, Double>,
) {
    /** Words and channels the child likes most (search ideas for parents). */
    fun topInterests(limit: Int = 8): List<String> {
        val channels = channelWeights.filterValues { it > 0.5 }.entries.sortedByDescending { it.value }.map { it.key }
        val tokens = tokenWeights.filterValues { it > 0.5 }.entries.sortedByDescending { it.value }.map { it.key }
        return (channels.take(limit / 2) + tokens).distinct().take(limit)
    }

    companion object {
        val EMPTY = TasteProfile(emptyMap(), emptyMap())
    }
}

/** What parents see about the child's taste. */
data class ParentInsights(
    val liked: List<Video> = emptyList(),
    val disliked: List<Video> = emptyList(),
    val mostWatched: List<Pair<Video, VideoStats>> = emptyList(),
    val oftenSkipped: List<Pair<Video, VideoStats>> = emptyList(),
    val topRecommended: List<ScoredVideo> = emptyList(),
    val interests: List<String> = emptyList(),
    val totalWatchMs: Long = 0L,
    val totalPlays: Int = 0,
)
