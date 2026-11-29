package com.kidstv.core.data.repository

import android.net.Uri
import com.kidstv.core.common.YouTubeIds
import com.kidstv.core.data.download.DownloadScheduler
import com.kidstv.core.data.storage.DeviceStorageManager
import com.kidstv.core.data.storage.ImportedLocalVideo
import com.kidstv.core.database.PlaylistDao
import com.kidstv.core.database.VideoDao
import com.kidstv.core.database.asEntity
import com.kidstv.core.database.asModel
import com.kidstv.core.model.AddedFrom
import com.kidstv.core.model.DownloadStatus
import com.kidstv.core.model.Video
import com.kidstv.core.model.VideoSourceType
import com.kidstv.core.youtube.YouTubeClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** What parents know about a YouTube video when adding it (skips a metadata request). */
data class KnownYouTubeMetadata(
    val title: String,
    val channel: String?,
    val thumbnailUrl: String?,
    val durationMs: Long,
)

/** The family catalog: YouTube videos (streamed or downloaded) and files on the device. */
@Singleton
class VideoRepository @Inject constructor(
    private val videoDao: VideoDao,
    private val playlistDao: PlaylistDao,
    private val storage: DeviceStorageManager,
    private val parental: ParentalRepository,
    private val downloads: DownloadScheduler,
    private val youtube: YouTubeClient,
) {
    val videos: Flow<List<Video>> = videoDao.observeAll().map { list -> list.map { it.asModel() } }

    val localVideosSizeBytes: Flow<Long> = videoDao.observeLocalVideosSizeBytes()

    fun observe(id: Long): Flow<Video?> = videoDao.observeById(id).map { it?.asModel() }

    suspend fun get(id: Long): Video? = videoDao.getById(id)?.asModel()

    suspend fun getByYoutubeId(youtubeId: String): Video? = videoDao.getByYoutubeId(youtubeId)?.asModel()

    suspend fun getAll(): List<Video> = videoDao.getAllOnce().map { it.asModel() }

    /**
     * Adds a YouTube link or id. An existing video is not duplicated: it is only put in the
     * channel and/or downloaded.
     */
    suspend fun addYouTube(
        rawUrl: String,
        customTitle: String? = null,
        channelId: Long? = null,
        addedFrom: String = AddedFrom.MOBILE,
        download: Boolean = false,
        known: KnownYouTubeMetadata? = null,
    ): Result<Video> {
        val videoId = YouTubeIds.extractVideoId(rawUrl)
            ?: return Result.failure(IllegalArgumentException("URL ou ID do YouTube inválido."))

        videoDao.getByYoutubeId(videoId)?.asModel()?.let { existing ->
            if (channelId != null) playlistDao.appendVideo(channelId, existing.id, System.currentTimeMillis())
            if (download && !existing.isDownloadedYouTube) downloads.enqueue(existing.id)
            return Result.success(existing)
        }

        val meta = known ?: runCatching { youtube.details(videoId) }.getOrNull()?.let {
            KnownYouTubeMetadata(it.title, it.channel, it.thumbnailUrl, it.durationSec * 1000L)
        }
        val video = Video(
            title = customTitle?.trim()?.takeIf(String::isNotEmpty) ?: meta?.title?.takeIf(String::isNotBlank)
                ?: "Vídeo YouTube ($videoId)",
            channelOrAuthor = meta?.channel ?: "YouTube",
            sourceType = VideoSourceType.YOUTUBE,
            youtubeId = videoId,
            youtubeUrl = YouTubeIds.watchUrl(videoId),
            thumbnailPathOrUrl = meta?.thumbnailUrl ?: YouTubeIds.thumbnailUrl(videoId),
            durationMs = meta?.durationMs ?: 0L,
            addedFrom = addedFrom,
            downloadStatus = if (download) DownloadStatus.QUEUED else DownloadStatus.NONE,
        )
        val saved = video.copy(id = videoDao.insert(video.asEntity()))
        if (channelId != null) playlistDao.appendVideo(channelId, saved.id, System.currentTimeMillis())
        if (download) downloads.enqueue(saved.id)
        return Result.success(saved)
    }

    suspend fun addLocalFromUri(uri: Uri, customTitle: String?, channelId: Long?, addedFrom: String): Result<Video> =
        storage.importFromUri(uri, customTitle, quotaMb()).mapCatching { insertLocal(it, "Dispositivo", addedFrom, channelId) }

    suspend fun addUploadedFile(tempFile: File, originalFileName: String, customTitle: String?, channelId: Long?): Result<Video> =
        storage.ingestUploadedFile(tempFile, originalFileName, customTitle, quotaMb())
            .mapCatching { insertLocal(it, "Enviado pelo celular", AddedFrom.TV_QR_WEB, channelId) }

    private suspend fun insertLocal(imported: ImportedLocalVideo, author: String, addedFrom: String, channelId: Long?): Video {
        val video = Video(
            title = imported.title,
            channelOrAuthor = author,
            sourceType = VideoSourceType.LOCAL_FILE,
            localFilePath = imported.filePath,
            thumbnailPathOrUrl = imported.thumbnailPath,
            fileSizeBytes = imported.fileSizeBytes,
            durationMs = imported.durationMs,
            addedFrom = addedFrom,
        )
        val saved = video.copy(id = videoDao.insert(video.asEntity()))
        if (channelId != null) playlistDao.appendVideo(channelId, saved.id, System.currentTimeMillis())
        return saved
    }

    suspend fun delete(videoId: Long) {
        val existing = videoDao.getById(videoId) ?: return
        downloads.cancel(videoId)
        storage.deleteLocalAssets(existing.localFilePath, existing.thumbnailPathOrUrl)
        videoDao.deleteById(videoId)
    }

    fun download(videoId: Long) = downloads.enqueue(videoId)

    /** Deletes the downloaded file; the video goes back to streaming. */
    suspend fun removeDownload(videoId: Long) {
        downloads.cancel(videoId)
        val video = videoDao.getById(videoId)?.asModel() ?: return
        if (video.sourceType != VideoSourceType.YOUTUBE) return
        storage.deleteLocalAssets(video.localFilePath, video.thumbnailPathOrUrl)
        videoDao.update(
            video.copy(
                localFilePath = null,
                fileSizeBytes = 0L,
                thumbnailPathOrUrl = video.youtubeId?.let(YouTubeIds::thumbnailUrl),
                downloadStatus = DownloadStatus.NONE,
                downloadError = null,
            ).asEntity(),
        )
    }

    suspend fun update(video: Video) = videoDao.update(video.asEntity())

    suspend fun setDownloadStatus(videoId: Long, status: DownloadStatus, error: String? = null) =
        videoDao.updateDownloadStatus(videoId, status, error)

    suspend fun pendingDownloads(): List<Video> = videoDao.getPendingDownloads().map { it.asModel() }

    private suspend fun quotaMb() = parental.current().storageQuotaMb
}
