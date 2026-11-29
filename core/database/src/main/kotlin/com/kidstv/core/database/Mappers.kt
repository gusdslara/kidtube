package com.kidstv.core.database

import com.kidstv.core.model.Channel
import com.kidstv.core.model.ChannelWithVideos
import com.kidstv.core.model.HistoryItem
import com.kidstv.core.model.Video
import com.kidstv.core.model.VideoStats
import com.kidstv.core.model.WatchHistoryEntry

fun VideoEntity.asModel() = Video(
    id = id, title = title, channelOrAuthor = channelOrAuthor, sourceType = sourceType, youtubeId = youtubeId,
    youtubeUrl = youtubeUrl, localFilePath = localFilePath, thumbnailPathOrUrl = thumbnailPathOrUrl,
    fileSizeBytes = fileSizeBytes, durationMs = durationMs, addedFrom = addedFrom, createdAt = createdAt,
    downloadStatus = downloadStatus, downloadError = downloadError
)

fun Video.asEntity() = VideoEntity(
    id = id, title = title, channelOrAuthor = channelOrAuthor, sourceType = sourceType, youtubeId = youtubeId,
    youtubeUrl = youtubeUrl, localFilePath = localFilePath, thumbnailPathOrUrl = thumbnailPathOrUrl,
    fileSizeBytes = fileSizeBytes, durationMs = durationMs, addedFrom = addedFrom, createdAt = createdAt,
    downloadStatus = downloadStatus, downloadError = downloadError
)

fun PlaylistEntity.asModel() = Channel(
    id = id, name = name, description = description, channelNumber = channelNumber, iconKey = iconKey,
    colorHex = colorHex, lastVideoId = lastVideoId, lastPositionMs = lastPositionMs, lastWatchedAt = lastWatchedAt,
    createdAt = createdAt
)

fun Channel.asEntity() = PlaylistEntity(
    id = id, name = name, description = description, channelNumber = channelNumber, iconKey = iconKey,
    colorHex = colorHex, lastVideoId = lastVideoId, lastPositionMs = lastPositionMs, lastWatchedAt = lastWatchedAt,
    createdAt = createdAt
)

/** Channel with its videos sorted by programme position (Room's @Relation does not keep order). */
fun PlaylistWithVideos.asModel(positions: Map<Long, Int>) = ChannelWithVideos(
    channel = playlist.asModel(),
    videos = videos.sortedBy { positions[it.id] ?: Int.MAX_VALUE }.map { it.asModel() }
)

fun VideoStatsEntity.asModel() = VideoStats(
    videoId = videoId,
    rating = rating,
    ratedAt = ratedAt,
    playCount = playCount,
    completedCount = completedCount,
    skipCount = skipCount,
    totalWatchMs = totalWatchMs,
    lastPlayedAt = lastPlayedAt
)

fun VideoStats.asEntity() = VideoStatsEntity(
    videoId = videoId,
    rating = rating,
    ratedAt = ratedAt,
    playCount = playCount,
    completedCount = completedCount,
    skipCount = skipCount,
    totalWatchMs = totalWatchMs,
    lastPlayedAt = lastPlayedAt
)

fun WatchHistoryWithVideo.asModel() = HistoryItem(
    history = WatchHistoryEntry(history.id, history.videoId, history.watchedAt, history.lastPositionMs, history.durationMs),
    video = video.asModel()
)
