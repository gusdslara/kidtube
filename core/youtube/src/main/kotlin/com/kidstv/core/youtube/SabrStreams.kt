package com.kidstv.core.youtube

import android.content.Context
import com.kidstv.core.youtube.internal.sabr.SabrMedia
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Unlocks videos whose plain googlevideo URLs are cut short ("made for kids" without a PO token).
 * The app's implementation streams them over SABR with on-device PO tokens; null means it could not.
 */
fun interface RestrictedStreams {
    suspend fun unlock(videoId: String, maxHeight: Int, purpose: StreamPurpose): ResolvedStreams?

    companion object {
        val NONE = RestrictedStreams { _, _, _ -> null }
    }
}

/**
 * The SABR streams in use, addressed by `sabr://<key>/video` and `sabr://<key>/audio` URIs that
 * [ResolvedStreams.Split] carries like ordinary URLs. The player reads them through
 * [track]; the downloader copies them with [download]. Keeps the last few, deleting older files.
 */
@Singleton
class SabrStreams internal constructor(private val dir: File) {
    @Inject constructor(@ApplicationContext context: Context) : this(File(context.cacheDir, "sabr"))

    private val medias = LinkedHashMap<String, SabrMedia>()

    /** Keys of download streams: never evicted, released by the downloader. */
    private val pinned = mutableSetOf<String>()

    init {
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() } // leftovers from a killed process
    }

    internal val directory: File get() = dir

    /** Registers [media] and returns its key. Starts it. */
    internal fun register(media: SabrMedia, pin: Boolean): String = synchronized(medias) {
        val key = UUID.randomUUID().toString()
        medias[key] = media
        if (pin) pinned += key
        while (medias.keys.count { it !in pinned } > MAX_MEDIAS) {
            val oldest = medias.keys.first { it !in pinned }
            medias.remove(oldest)?.discard()
        }
        media.start()
        key
    }

    private fun media(uri: String): Pair<SabrMedia, Boolean>? {
        if (!isSabr(uri)) return null
        val rest = uri.removePrefix(SCHEME)
        val key = rest.substringBefore('/')
        val audio = rest.substringAfter('/') == "audio"
        return synchronized(medias) { medias[key] }?.let { it to audio }
    }

    /** A readable view of one track, or null when that stream was dropped (resolve again). */
    fun track(uri: String): Track? = media(uri)?.let { (media, audio) -> Track(media, audio) }

    /**
     * Fetches the whole stream behind [uri] and copies that track into [dest], reporting new bytes
     * of this track through [onBytes].
     */
    fun download(uri: String, dest: File, onBytes: (Long) -> Unit) {
        val (media, audio) = media(uri) ?: throw IOException("O vídeo precisa ser preparado de novo.")
        val format = if (audio) media.audio else media.video
        var reported = 0L
        media.awaitComplete { total ->
            // Split progress between the tracks by size; good enough for a progress bar.
            val mine = total * format.contentLength / maxOf(1L, media.video.contentLength + media.audio.contentLength)
            if (mine > reported) {
                onBytes(mine - reported)
                reported = mine
            }
        }
        if (format.contentLength > reported) onBytes(format.contentLength - reported)
        val source = if (audio) media.audioFile else media.videoFile
        source.inputStream().use { input -> dest.outputStream().use { input.copyTo(it, 256 * 1024) } }
    }

    /** Drops a stream and its files (after a download finished). */
    fun release(uri: String) {
        if (!isSabr(uri)) return
        val key = uri.removePrefix(SCHEME).substringBefore('/')
        synchronized(medias) {
            pinned -= key
            medias.remove(key)
        }?.discard()
    }

    class Track internal constructor(private val media: SabrMedia, private val audio: Boolean) {
        val length: Long get() = if (audio) media.audio.contentLength else media.video.contentLength

        /** Blocking read of present bytes at [position]; -1 at the end. */
        fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int = media.read(audio, position, buffer, offset, length)
    }

    companion object {
        const val SCHEME = "sabr://"
        private const val MAX_MEDIAS = 3

        fun isSabr(uri: String): Boolean = uri.startsWith(SCHEME)

        internal fun uri(key: String, audio: Boolean) = "$SCHEME$key/${if (audio) "audio" else "video"}"
    }
}
