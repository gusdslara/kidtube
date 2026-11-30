package com.kidstv.core.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.kidstv.core.data.repository.ParentalRepository
import com.kidstv.core.data.repository.VideoRepository
import com.kidstv.core.data.storage.DeviceStorageManager
import com.kidstv.core.model.DownloadStatus
import com.kidstv.core.model.StreamQuality
import com.kidstv.core.youtube.ResolvedStreams
import com.kidstv.core.youtube.StreamPurpose
import com.kidstv.core.youtube.StreamResolver
import com.kidstv.core.youtube.StreamsRestrictedException
import com.kidstv.core.youtube.VideoUnavailableException
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Downloads one YouTube video (up to 720p, MP4) for offline play. Runs in the foreground with a
 * progress notification, survives the app being closed and resumes partial files on retry.
 */
@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val videos: VideoRepository,
    private val parental: ParentalRepository,
    private val storage: DeviceStorageManager,
    private val resolver: StreamResolver,
    private val engine: DownloadEngine
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val videoId = inputData.getLong(KEY_VIDEO_ID, -1L)
        val video = videos.get(videoId) ?: return Result.success()
        val ytId = video.youtubeId ?: return Result.success()
        if (video.isDownloadedYouTube && video.playableLocalFile() != null) return Result.success()

        return parallelism.withPermit {
            runCatching { setForeground(foregroundInfo(video.title, 0f)) }
            videos.setDownloadStatus(videoId, DownloadStatus.DOWNLOADING)
            val tempDir = storage.downloadTempDir()
            val videoPart = File(tempDir, "${ytId}_v.part")
            val audioPart = File(tempDir, "${ytId}_a.part")
            var out: File? = null
            var sabrUrl: String? = null
            try {
                val streams = resolver.resolve(ytId, StreamQuality.DOWNLOAD_MAX_HEIGHT, StreamPurpose.DOWNLOAD)
                val quota = parental.current().storageQuotaMb
                val (videoUrl, videoSize, audioUrl, audioSize) = when (streams) {
                    is ResolvedStreams.Split -> Parts(streams.videoUrl, streams.videoSizeBytes, streams.audioUrl, streams.audioSizeBytes)
                    is ResolvedStreams.Muxed -> Parts(streams.url, streams.sizeBytes, null, 0L)
                    is ResolvedStreams.Hls -> throw IOException("Transmissões ao vivo não podem ser baixadas.")
                }
                sabrUrl = videoUrl.takeIf { com.kidstv.core.youtube.SabrStreams.isSabr(it) }
                val expected = videoSize.coerceAtLeast(0L) + audioSize.coerceAtLeast(0L)
                val (fits, reason) = storage.canFitNewFile(expected, quota)
                if (!fits) throw IOException(reason ?: "Sem espaço para baixar.")
                val maxBytes = storage.getSnapshot(quota).remainingAllowedBytes

                val total = expected.takeIf { it > 0L } ?: 1L
                var done = 0L
                var lastReported = -1
                val onBytes: (Long) -> Unit = { n ->
                    done += n
                    val percent = (done * 100 / total).toInt().coerceIn(0, 99)
                    if (percent != lastReported) {
                        lastReported = percent
                        setProgressAsync(workDataOf(KEY_VIDEO_ID to videoId, KEY_PROGRESS to percent / 100f))
                        runCatching { notificationManager().notify(videoId.toInt(), notification(video.title, percent / 100f)) }
                    }
                }
                engine.fetch(videoUrl, streams.userAgent, videoSize, videoPart, maxBytes, onBytes)
                val file = storage.newVideoFile("yt_$ytId").also { out = it }
                if (audioUrl != null) {
                    engine.fetch(audioUrl, streams.userAgent, audioSize, audioPart, maxBytes, onBytes)
                    engine.mux(videoPart, audioPart, file)
                } else {
                    videoPart.copyTo(file, overwrite = true)
                }
                videoPart.delete()
                audioPart.delete()
                engine.release(sabrUrl)

                val thumb = video.youtubeId.let { engine.fetchThumbnail("https://i.ytimg.com/vi/$it/hqdefault.jpg", "yt_$it.jpg") }
                val fresh = videos.get(videoId) ?: run {
                    file.delete()
                    return@withPermit Result.success()
                }
                videos.update(
                    fresh.copy(
                        localFilePath = file.absolutePath,
                        fileSizeBytes = file.length(),
                        thumbnailPathOrUrl = thumb ?: fresh.thumbnailPathOrUrl,
                        downloadStatus = DownloadStatus.DONE,
                        downloadError = null
                    )
                )
                Result.success(workDataOf(KEY_MESSAGE to "Baixado: ${fresh.title}"))
            } catch (e: CancellationException) {
                // Stopped by the system (WorkManager runs it again, resuming the .part files) or
                // cancelled by the parents (the repository resets the status after the cancel).
                out?.delete()
                engine.release(sabrUrl)
                throw e
            } catch (e: Exception) {
                out?.delete()
                engine.release(sabrUrl)
                if (sabrUrl != null) resolver.invalidate(ytId)
                val transient = e is IOException && e !is DownloadEngine.QuotaExceededException &&
                    (e as? DownloadEngine.HttpStatusException)?.code?.let { it >= 500 } != false
                if (transient && runAttemptCount < MAX_ATTEMPTS - 1) {
                    if (e is DownloadEngine.HttpStatusException) resolver.invalidate(ytId)
                    videos.setDownloadStatus(videoId, DownloadStatus.QUEUED)
                    return@withPermit Result.retry()
                }
                videoPart.delete()
                audioPart.delete()
                val message = when (e) {
                    is StreamsRestrictedException -> "O YouTube não liberou o download deste vídeo (feito para crianças) agora. Tente de novo mais tarde."
                    is VideoUnavailableException -> "O YouTube não liberou este vídeo para download. Ele continua disponível por streaming."
                    else -> e.message ?: "Falha no download."
                }
                videos.setDownloadStatus(videoId, DownloadStatus.FAILED, message)
                Result.failure(workDataOf(KEY_MESSAGE to "Não foi possível baixar \"${video.title}\": $message"))
            }
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(applicationContext.getString(R.string.download_notification_title), 0f)

    private fun foregroundInfo(title: String, progress: Float): ForegroundInfo {
        val id = inputData.getLong(KEY_VIDEO_ID, 0L).toInt()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(id, notification(title, progress), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(id, notification(title, progress))
        }
    }

    private fun notification(title: String, progress: Float) = run {
        ensureChannel()
        NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(applicationContext.getString(R.string.download_notification_title))
            .setContentText(title)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(100, (progress * 100).toInt(), progress <= 0f)
            .build()
    }

    private fun ensureChannel() {
        val channel = NotificationChannel(CHANNEL_ID, applicationContext.getString(R.string.download_channel_name), NotificationManager.IMPORTANCE_LOW)
            .apply { description = applicationContext.getString(R.string.download_channel_description) }
        notificationManager().createNotificationChannel(channel)
    }

    private fun notificationManager() = applicationContext.getSystemService(NotificationManager::class.java)

    private data class Parts(val videoUrl: String, val videoSize: Long, val audioUrl: String?, val audioSize: Long)

    companion object {
        const val KEY_VIDEO_ID = "videoId"
        const val KEY_PROGRESS = "progress"
        const val KEY_MESSAGE = "message"
        const val MAX_ATTEMPTS = 4
        private const val CHANNEL_ID = "downloads"

        /** At most two downloads at a time: YouTube throttles parallel connections. */
        private val parallelism = Semaphore(2)
    }
}
