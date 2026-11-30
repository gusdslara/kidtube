package com.kidstv.core.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import com.kidstv.core.data.storage.DeviceStorageManager
import com.kidstv.core.youtube.SabrStreams
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request

/** HTTP range downloads (resumable) and the MP4 mux of separate video and audio tracks. */
@Singleton
class DownloadEngine @Inject constructor(
    private val http: OkHttpClient,
    private val storage: DeviceStorageManager,
    private val sabr: SabrStreams
) {
    /**
     * Downloads [url] into [dest] in 8 MB ranges (YouTube throttles whole-file requests).
     * A partial file from an earlier attempt of the same size is resumed, not restarted.
     * sabr:// URLs ("made for kids" videos) are streamed whole over SABR instead.
     */
    suspend fun fetch(url: String, userAgent: String, knownSize: Long, dest: File, maxBytes: Long, onBytes: (Long) -> Unit) {
        if (SabrStreams.isSabr(url)) {
            if (knownSize > maxBytes) throw QuotaExceededException()
            runInterruptible(Dispatchers.IO) { sabr.download(url, dest, onBytes) }
            return
        }
        val sizeTag = File(dest.path + ".len")
        val resumable = knownSize > 0 && dest.exists() && sizeTag.exists() && sizeTag.readText().toLongOrNull() == knownSize
        if (!resumable) {
            dest.delete()
            if (knownSize > 0) sizeTag.writeText(knownSize.toString()) else sizeTag.delete()
        }
        var position = if (resumable) dest.length() else 0L
        if (position > 0) onBytes(position)
        var total = knownSize
        FileOutputStream(dest, true).use { out ->
            val buffer = ByteArray(64 * 1024)
            while (total <= 0L || position < total) {
                currentCoroutineContext().ensureActive()
                val end = if (total > 0L) minOf(position + CHUNK - 1, total - 1) else position + CHUNK - 1
                val request = Request.Builder().url(url)
                    .header("User-Agent", userAgent)
                    .header("Range", "bytes=$position-$end")
                    .build()
                var attempt = 0
                while (true) {
                    try {
                        http.newCall(request).execute().use { resp ->
                            if (resp.code == 416) {
                                total = position
                                return@use
                            }
                            if (!resp.isSuccessful) throw HttpStatusException(resp.code)
                            if (total <= 0L) total = resp.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: -1L
                            var read = 0L
                            resp.body.byteStream().use { input ->
                                while (true) {
                                    val n = input.read(buffer)
                                    if (n <= 0) break
                                    out.write(buffer, 0, n)
                                    read += n
                                    onBytes(n.toLong())
                                }
                            }
                            position += read
                            if (resp.code == 200) total = position // server ignored Range: whole file
                            if (read == 0L && total <= 0L) total = position
                        }
                        break
                    } catch (e: IOException) {
                        if (e is HttpStatusException || ++attempt >= 3) throw e
                        delay(1500L * attempt)
                    }
                }
                if (position > maxBytes) throw QuotaExceededException()
                if (total > 0L && position >= total) break
            }
        }
        sizeTag.delete()
    }

    /** Frees a SABR stream once its tracks are on disk (or the download gave up). */
    fun release(url: String?) {
        if (url != null) sabr.release(url)
    }

    fun fetchThumbnail(url: String, name: String): String? = runCatching {
        http.newCall(Request.Builder().url(url).header("User-Agent", USER_AGENT).build()).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val file = storage.thumbFile(name)
            resp.body.byteStream().use { input -> file.outputStream().use(input::copyTo) }
            file.absolutePath
        }
    }.getOrNull()

    /** Joins the video-only and audio-only tracks into one MP4, without re-encoding. */
    fun mux(videoFile: File, audioFile: File, out: File) {
        val video = MediaExtractor()
        val audio = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            video.setDataSource(videoFile.absolutePath)
            audio.setDataSource(audioFile.absolutePath)
            val vIdx = video.trackIndex("video/")
            val aIdx = audio.trackIndex("audio/")
            video.selectTrack(vIdx)
            audio.selectTrack(aIdx)
            val m = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { muxer = it }
            val vTrack = m.addTrack(video.getTrackFormat(vIdx))
            val aTrack = m.addTrack(audio.getTrackFormat(aIdx))
            m.start()
            val buffer = ByteBuffer.allocate(4 * 1024 * 1024)
            val info = MediaCodec.BufferInfo()
            var vDone = false
            var aDone = false
            // Interleave by timestamp so the file is well formed and streams from the start.
            while (!vDone || !aDone) {
                val useVideo = when {
                    vDone -> false
                    aDone -> true
                    else -> video.sampleTime <= audio.sampleTime
                }
                val ex = if (useVideo) video else audio
                buffer.clear()
                val size = ex.readSampleData(buffer, 0)
                if (size < 0) {
                    if (useVideo) vDone = true else aDone = true
                    continue
                }
                val flags = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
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
            video.release()
            audio.release()
        }
    }

    private fun MediaExtractor.trackIndex(mimePrefix: String): Int =
        (0 until trackCount).first { getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith(mimePrefix) == true }

    class HttpStatusException(val code: Int) : IOException("Servidor do vídeo respondeu HTTP $code.")

    class QuotaExceededException : IOException("O vídeo ultrapassa o espaço/cota disponível para vídeos.")

    companion object {
        private const val CHUNK = 8L * 1024 * 1024
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
    }
}
