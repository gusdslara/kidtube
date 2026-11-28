package com.kidstv.app.data.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaMuxer
import com.kidstv.app.data.db.DownloadStatus
import com.kidstv.app.data.db.VideoDao
import com.kidstv.app.data.db.VideoEntity
import com.kidstv.app.data.db.VideoSourceType
import com.kidstv.app.data.security.ParentalPrefs
import com.kidstv.app.data.storage.DeviceStorageManager
import com.kidstv.app.data.youtube.YouTubeService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Request
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * Baixa vídeos do YouTube para tocar offline. Roda no escopo do app (sobrevive à troca de tela),
 * no máximo 2 downloads ao mesmo tempo, e retoma pendentes quando o app abre de novo.
 */
class VideoDownloadManager(
    private val videoDao: VideoDao,
    private val storage: DeviceStorageManager,
    private val prefs: ParentalPrefs
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val semaphore = Semaphore(2)
    private val jobs = ConcurrentHashMap<Long, Job>()

    /** Progresso (0..1) dos downloads em andamento, por id do vídeo. */
    private val _progress = MutableStateFlow<Map<Long, Float>>(emptyMap())
    val progress: StateFlow<Map<Long, Float>> = _progress.asStateFlow()

    /** Mensagens para mostrar ao usuário (fim ou falha de download). */
    private val _events = MutableStateFlow<String?>(null)
    val events: StateFlow<String?> = _events.asStateFlow()

    fun consumeEvent() {
        _events.value = null
    }

    fun resumePending() {
        scope.launch {
            videoDao.getPendingDownloads().forEach { enqueue(it.id) }
        }
    }

    fun enqueue(videoId: Long) {
        if (jobs[videoId]?.isActive == true) return
        val job = scope.launch {
            videoDao.updateDownloadStatus(videoId, DownloadStatus.QUEUED, null)
            _progress.update { it + (videoId to 0f) }
            try {
                semaphore.withPermit { download(videoId) }
            } finally {
                _progress.update { it - videoId }
                jobs.remove(videoId)
            }
        }
        jobs[videoId] = job
    }

    fun cancel(videoId: Long) {
        jobs.remove(videoId)?.cancel()
        _progress.update { it - videoId }
    }

    /** Apaga o arquivo baixado e volta o vídeo para streaming. */
    suspend fun removeDownload(videoId: Long) {
        cancel(videoId)
        val video = videoDao.getById(videoId) ?: return
        if (video.sourceType != VideoSourceType.YOUTUBE) return
        storage.deleteLocalAssets(video.localFilePath, video.thumbnailPathOrUrl)
        videoDao.update(
            video.copy(
                localFilePath = null,
                fileSizeBytes = 0L,
                thumbnailPathOrUrl = video.youtubeId?.let { "https://img.youtube.com/vi/$it/hqdefault.jpg" },
                downloadStatus = DownloadStatus.NONE,
                downloadError = null
            )
        )
    }

    private suspend fun download(videoId: Long) {
        val video = videoDao.getById(videoId) ?: return
        val ytId = video.youtubeId ?: return
        if (video.isDownloadedYouTube && video.playableLocalFile() != null) return
        videoDao.updateDownloadStatus(videoId, DownloadStatus.DOWNLOADING, null)

        val tempDir = storage.downloadTempDir()
        val videoPart = File(tempDir, "${ytId}_v.part")
        val audioPart = File(tempDir, "${ytId}_a.part")
        var finalFile: File? = null
        try {
            val plan = YouTubeService.resolveDownloadPlan(ytId)
            val quotaMb = prefs.state.value.storageQuotaMb
            val expected = plan.videoSizeBytes.coerceAtLeast(0L) + plan.audioSizeBytes.coerceAtLeast(0L)
            val (fits, reason) = storage.canFitNewFile(expected, quotaMb)
            if (!fits) throw IOException(reason ?: "Sem espaço para baixar.")

            val totalBytes = expected.takeIf { it > 0L } ?: 1L
            var doneBytes = 0L
            val onBytes: (Long) -> Unit = { n ->
                doneBytes += n
                val ratio = (doneBytes.toFloat() / totalBytes).coerceIn(0f, 0.99f)
                _progress.update { it + (videoId to ratio) }
            }

            val maxBytes = storage.getSnapshot(quotaMb).remainingAllowedBytes
            downloadRanged(plan.videoUrl, plan.videoSizeBytes, videoPart, maxBytes, onBytes)
            val out = storage.newVideoFile("yt_$ytId")
            finalFile = out
            if (plan.audioUrl != null) {
                downloadRanged(plan.audioUrl, plan.audioSizeBytes, audioPart, maxBytes, onBytes)
                muxAudioVideo(videoPart, audioPart, out)
            } else {
                videoPart.copyTo(out, overwrite = true)
            }
            coroutineContext.ensureActive()

            val thumbPath = plan.thumbnailUrl?.let { downloadThumbnail(it, ytId) }
            val fresh = videoDao.getById(videoId) ?: run { out.delete(); return }
            videoDao.update(
                fresh.copy(
                    localFilePath = out.absolutePath,
                    fileSizeBytes = out.length(),
                    durationMs = fresh.durationMs.takeIf { it > 0L } ?: plan.durationMs,
                    thumbnailPathOrUrl = thumbPath ?: fresh.thumbnailPathOrUrl,
                    downloadStatus = DownloadStatus.DONE,
                    downloadError = null
                )
            )
            _events.value = "Baixado: ${fresh.title}"
        } catch (e: CancellationException) {
            finalFile?.delete()
            runCatching { videoDao.updateDownloadStatus(videoId, DownloadStatus.NONE, null) }
            throw e
        } catch (e: Exception) {
            finalFile?.delete()
            val msg = when (e) {
                is ContentNotAvailableException ->
                    "O YouTube não libera download deste vídeo (comum em vídeos marcados como infantis). Ele continua disponível por streaming."
                else -> e.message ?: "Falha no download."
            }
            videoDao.updateDownloadStatus(videoId, DownloadStatus.FAILED, msg)
            _events.value = "Não foi possível baixar \"${video.title}\": $msg"
        } finally {
            videoPart.delete()
            audioPart.delete()
        }
    }

    /** Baixa em pedaços com o cabeçalho Range (o YouTube limita a velocidade de downloads inteiros). */
    private suspend fun downloadRanged(
        url: String,
        knownSize: Long,
        dest: File,
        maxBytes: Long,
        onBytes: (Long) -> Unit
    ) {
        dest.delete()
        val client = YouTubeService.httpClient
        var position = 0L
        var total = knownSize
        FileOutputStream(dest).use { out ->
            val buffer = ByteArray(64 * 1024)
            while (total <= 0L || position < total) {
                coroutineContext.ensureActive()
                val end = if (total > 0L) minOf(position + CHUNK - 1, total - 1) else position + CHUNK - 1
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", YouTubeService.USER_AGENT)
                    .header("Range", "bytes=$position-$end")
                    .build()
                var attempt = 0
                while (true) {
                    try {
                        client.newCall(req).execute().use { resp ->
                            if (resp.code == 416) {
                                total = position
                                return@use
                            }
                            if (!resp.isSuccessful) throw IOException("Servidor do vídeo respondeu HTTP ${resp.code}.")
                            if (total <= 0L) {
                                total = resp.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: -1L
                            }
                            val body = resp.body ?: throw IOException("Resposta vazia.")
                            body.byteStream().use { input ->
                                var chunkRead = 0L
                                while (true) {
                                    val n = input.read(buffer)
                                    if (n <= 0) break
                                    out.write(buffer, 0, n)
                                    chunkRead += n
                                    onBytes(n.toLong())
                                }
                                position += chunkRead
                                if (resp.code == 200) total = position // servidor ignorou o Range: veio tudo
                                if (chunkRead == 0L && total <= 0L) total = position
                            }
                        }
                        break
                    } catch (e: IOException) {
                        if (++attempt >= 3) throw e
                        kotlinx.coroutines.delay(1500L * attempt)
                    }
                }
                if (position > maxBytes) throw IOException("O vídeo ultrapassa o espaço/cota disponível para vídeos.")
                if (total > 0L && position >= total) break
            }
        }
    }

    private fun downloadThumbnail(url: String, ytId: String): String? = runCatching {
        val req = Request.Builder().url(url).header("User-Agent", YouTubeService.USER_AGENT).build()
        YouTubeService.httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val file = storage.thumbFile("yt_$ytId.jpg")
            resp.body?.byteStream()?.use { input -> file.outputStream().use { input.copyTo(it) } }
            file.absolutePath
        }
    }.getOrNull()

    /** Junta a faixa de vídeo (sem som) e a de áudio num único MP4, sem recodificar. */
    private fun muxAudioVideo(videoFile: File, audioFile: File, out: File) {
        val vEx = MediaExtractor()
        val aEx = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            vEx.setDataSource(videoFile.absolutePath)
            aEx.setDataSource(audioFile.absolutePath)
            val vIdx = (0 until vEx.trackCount).first {
                vEx.getTrackFormat(it).getString(android.media.MediaFormat.KEY_MIME)?.startsWith("video/") == true
            }
            val aIdx = (0 until aEx.trackCount).first {
                aEx.getTrackFormat(it).getString(android.media.MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
            vEx.selectTrack(vIdx)
            aEx.selectTrack(aIdx)
            val m = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            val vTrack = m.addTrack(vEx.getTrackFormat(vIdx))
            val aTrack = m.addTrack(aEx.getTrackFormat(aIdx))
            m.start()

            val buffer = ByteBuffer.allocate(4 * 1024 * 1024)
            val info = MediaCodec.BufferInfo()
            var vDone = false
            var aDone = false
            // Intercala pelas marcas de tempo para o arquivo ficar bem formado
            while (!vDone || !aDone) {
                val useVideo = when {
                    vDone -> false
                    aDone -> true
                    else -> vEx.sampleTime <= aEx.sampleTime
                }
                val ex = if (useVideo) vEx else aEx
                buffer.clear()
                val size = ex.readSampleData(buffer, 0)
                if (size < 0) {
                    if (useVideo) vDone = true else aDone = true
                    continue
                }
                var flags = 0
                if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) flags = flags or MediaCodec.BUFFER_FLAG_KEY_FRAME
                info.set(0, size, ex.sampleTime, flags)
                m.writeSampleData(if (useVideo) vTrack else aTrack, buffer, info)
                ex.advance()
            }
            m.stop()
        } catch (e: Exception) {
            out.delete()
            throw IOException("Falha ao juntar áudio e vídeo: ${e.message}", e)
        } finally {
            runCatching { muxer?.release() }
            vEx.release()
            aEx.release()
        }
    }

    companion object {
        private const val CHUNK = 8L * 1024 * 1024
    }
}

/** Ajuda para a UI: o vídeo pode ser baixado? */
val VideoEntity.canDownload: Boolean
    get() = sourceType == VideoSourceType.YOUTUBE && !youtubeId.isNullOrBlank()
