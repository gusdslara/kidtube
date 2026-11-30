package com.kidstv.core.model

import java.io.File

enum class VideoSourceType { YOUTUBE, LOCAL_FILE }

/** Download state of a YouTube video kept on the device to play offline. */
enum class DownloadStatus { NONE, QUEUED, DOWNLOADING, DONE, FAILED }

/** Where a video was added from (kept as the raw string stored since v1). */
object AddedFrom {
    const val MOBILE = "MOBILE"
    const val MOBILE_SEARCH = "MOBILE_SEARCH"
    const val MOBILE_REMOTE = "MOBILE_REMOTE"
    const val TV = "TV"
    const val TV_SEARCH = "TV_SEARCH"
    const val TV_QR_WEB = "TV_QR_WEB"
    const val TV_PHONE_SYNC = "TV_PHONE_SYNC"
}

/** A video in the family catalog: a YouTube video (streamed or downloaded) or a file on the device. */
data class Video(
    val id: Long = 0L,
    val title: String,
    val channelOrAuthor: String? = null,
    val sourceType: VideoSourceType,
    val youtubeId: String? = null,
    val youtubeUrl: String? = null,
    val localFilePath: String? = null,
    val thumbnailPathOrUrl: String? = null,
    val fileSizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val addedFrom: String = AddedFrom.MOBILE,
    val createdAt: Long = System.currentTimeMillis(),
    val downloadStatus: DownloadStatus = DownloadStatus.NONE,
    val downloadError: String? = null
) {
    val isYouTube: Boolean get() = sourceType == VideoSourceType.YOUTUBE && !youtubeId.isNullOrBlank()

    /** YouTube video already saved on the device (plays the file instead of streaming). */
    val isDownloadedYouTube: Boolean
        get() = sourceType == VideoSourceType.YOUTUBE && downloadStatus == DownloadStatus.DONE &&
            !localFilePath.isNullOrBlank()

    val canDownload: Boolean get() = isYouTube

    val isDownloading: Boolean
        get() = downloadStatus == DownloadStatus.QUEUED || downloadStatus == DownloadStatus.DOWNLOADING

    /** The local file to play, if it exists (device video or downloaded YouTube video). */
    fun playableLocalFile(): String? {
        val path = localFilePath?.takeIf { it.isNotBlank() } ?: return null
        if (sourceType == VideoSourceType.YOUTUBE && downloadStatus != DownloadStatus.DONE) return null
        return path.takeIf { File(it).exists() }
    }
}
