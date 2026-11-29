package com.kidstv.core.model

/** A YouTube search result (parents only: the child never sees YouTube search). */
data class YouTubeVideoSummary(
    val videoId: String,
    val title: String,
    val channel: String?,
    val durationSec: Long,
    val thumbnailUrl: String?,
    val viewCount: Long,
)

/** Video page details for the parents' "Watch" screen. */
data class YouTubeVideoDetails(
    val videoId: String,
    val title: String,
    val channel: String?,
    val description: String,
    val viewCount: Long,
    val likeCount: Long,
    val uploadDate: String?,
    val durationSec: Long,
    val thumbnailUrl: String?,
    val related: List<YouTubeVideoSummary>,
)
