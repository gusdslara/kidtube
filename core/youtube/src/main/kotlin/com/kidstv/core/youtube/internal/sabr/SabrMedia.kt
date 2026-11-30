package com.kidstv.core.youtube.internal.sabr

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.TreeMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** One adaptive format as the player response lists it, reduced to what SABR needs. */
internal data class SabrFormat(
    val formatId: FormatId,
    val isAudio: Boolean,
    val contentLength: Long,
    val approxDurationMs: Long,
    val height: Int = 0,
    val audioTrackId: String? = null
)

/** The streaming URL and its config; both are replaced when YouTube asks for a reload. */
internal data class SabrEndpoint(val url: String, val ustreamerConfig: ByteArray) {
    override fun equals(other: Any?) = other is SabrEndpoint && other.url == url && other.ustreamerConfig.contentEquals(ustreamerConfig)

    override fun hashCode() = url.hashCode()
}

internal interface SabrCallbacks {
    /** A fresh player response (the URL expired or the server asked to reload). */
    fun reload(): SabrEndpoint

    /** A new streaming PO token after googlevideo rejected the current one; null if none. */
    fun remintPoToken(): ByteArray?
}

/**
 * Streams one video (one video + one audio format) over SABR, the protocol YouTube's web player
 * uses, and rebuilds the two original googlevideo files on disk as segments arrive. Readers ask
 * for bytes by position and block until they are there; a read far from what is being fetched
 * moves the stream there (a seek). Port of the request loop of LuanRT's googlevideo SabrStream (MIT).
 *
 * [unlimited] false (playback): fetch only [readaheadBytes] ahead of the readers.
 * [unlimited] true (download): fetch until both files are complete.
 */
internal class SabrMedia(
    val videoId: String,
    val video: SabrFormat,
    val audio: SabrFormat,
    endpoint: SabrEndpoint,
    private val clientInfo: SabrClientInfo,
    poToken: ByteArray?,
    private val userAgent: String,
    private val http: OkHttpClient,
    dir: File,
    private val callbacks: SabrCallbacks,
    @Volatile var unlimited: Boolean = false,
    private val readaheadBytes: Long = DEFAULT_READAHEAD_BYTES,
    /** A read this close past what is being fetched waits instead of seeking. */
    private val nearBytes: Long = NEAR_BYTES,
    private val log: (String) -> Unit = {},
    private val verbose: Boolean = false,
    private val clock: () -> Long = System::currentTimeMillis
) : AutoCloseable {

    private inner class Track(val format: SabrFormat, val file: SparseFile) {
        var initialized = false
        var endSegmentNum = 0
        var index: SegmentIndex? = null

        /** Segments received since the last seek: number -> (startMs, endMs). */
        val tracked = TreeMap<Int, LongArray>()

        /** End of the last segment written since the last seek. */
        var frontierByte = 0L

        /** Last position a reader asked for. */
        var readerPos = 0L

        val regionDone: Boolean get() = endSegmentNum > 0 && tracked.containsKey(endSegmentNum)

        fun bufferedRange(): BufferedRange? {
            val first = tracked.firstEntry() ?: return null
            val last = tracked.lastEntry()!!
            return BufferedRange(format.formatId, first.value[0], maxOf(0L, last.value[1] - first.value[0]), first.key, last.key)
        }
    }

    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private val videoTrack = Track(video, SparseFile(File(dir, "$videoId-${video.formatId.itag}.part"), video.contentLength))
    private val audioTrack = Track(audio, SparseFile(File(dir, "$videoId-${audio.formatId.itag}.part"), audio.contentLength))
    private val tracks = listOf(videoTrack, audioTrack)

    private var endpoint = endpoint
    private var poToken = poToken
    private var playerTimeMs = 0L
    private var pendingSeekMs: Long? = null
    private var requestNumber = 0
    private var playbackCookie: ByteArray? = null
    private var backoffMs = 0L
    private var bandwidthBps = 5_000_000L
    private var rejectedTokens = 0

    @Volatile private var lastProtectionStatus = 0
    private var lastRemintMs = Long.MIN_VALUE / 2
    private val contexts = LinkedHashMap<Int, SabrContextUpdate>()
    private val activeContexts = mutableSetOf<Int>()
    private val sessionStartMs = clock()

    @Volatile private var closed = false

    @Volatile var failure: IOException? = null
        private set

    private var worker: Thread? = null

    val videoFile: File get() = videoTrack.file.file
    val audioFile: File get() = audioTrack.file.file
    val isComplete: Boolean get() = lock.withLock { tracks.all { it.file.isComplete } }
    val downloadedBytes: Long get() = lock.withLock { tracks.sumOf { it.file.presentBytes } }

    fun start() = lock.withLock {
        if (worker != null) return
        worker = Thread(::run, "sabr-$videoId").apply {
            isDaemon = true
            start()
        }
    }

    /** Wakes the loop (e.g. after switching to [unlimited]). */
    fun poke() = lock.withLock { changed.signalAll() }

    /**
     * Reads present bytes of the [audio] or video file at [position]: blocks until some are there.
     * Returns -1 at the end of the file.
     */
    fun read(audio: Boolean, position: Long, buffer: ByteArray, offset: Int, length: Int, timeoutMs: Long = READ_TIMEOUT_MS): Int {
        val track = if (audio) audioTrack else videoTrack
        if (position >= track.file.length) return -1
        if (length == 0) return 0
        var waitNs = TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        lock.withLock {
            track.readerPos = position
            while (true) {
                failure?.let { throw IOException("SABR stream failed: ${it.message}", it) }
                if (closed) throw IOException("SABR stream closed")
                val n = track.file.read(position, buffer, offset, length)
                if (n > 0) {
                    if (!unlimited && track.file.contiguousFrom(position) - position < readaheadFor(track) / 2) changed.signalAll()
                    return n
                }
                seekIfFar(track, position)
                changed.signalAll()
                if (waitNs <= 0) throw IOException("Timed out waiting for SABR data at $position of ${track.file.length}")
                waitNs = changed.awaitNanos(waitNs)
            }
        }
    }

    /** Waits until both files are complete (download mode), reporting downloaded bytes. */
    fun awaitComplete(onProgress: (Long) -> Unit) {
        unlimited = true
        poke()
        lock.withLock {
            while (!tracks.all { it.file.isComplete }) {
                failure?.let { throw IOException("SABR download failed: ${it.message}", it) }
                if (closed) throw IOException("SABR stream closed")
                changed.await(1, TimeUnit.SECONDS)
                onProgress(tracks.sumOf { it.file.presentBytes })
            }
        }
        onProgress(tracks.sumOf { it.file.presentBytes })
    }

    override fun close() {
        lock.withLock {
            closed = true
            changed.signalAll()
        }
        worker?.interrupt()
        tracks.forEach { it.file.close() }
    }

    /** Closes and deletes the partial files. */
    fun discard() {
        close()
        tracks.forEach { it.file.file.delete() }
    }

    // region Loop

    private fun run() {
        var failures = 0
        var stalls = 0
        while (!closed) {
            val wait = lock.withLock {
                while (!closed && !needsFetch()) changed.await(500, TimeUnit.MILLISECONDS)
                if (closed) return
                pendingSeekMs?.let { seek ->
                    log("seek to ${seek}ms")
                    playerTimeMs = seek
                    tracks.forEach {
                        it.tracked.clear()
                        it.frontierByte = 0L
                    }
                    pendingSeekMs = null
                }
                backoffMs.also { backoffMs = 0 }
            }
            if (wait > 0) sleep(wait)
            try {
                if (fetchOnce()) {
                    failures = 0
                    stalls = 0
                } else if (++stalls >= MAX_STALLS) {
                    lock.withLock { tracks.forEach { log("itag ${it.format.formatId.itag}: ${it.file.presentBytes}/${it.file.length} B, ranges ${it.file.rangesSnapshot()}, playerTime $playerTimeMs") } }
                    fail(IOException("googlevideo stopped sending media (protection status $lastProtectionStatus)"))
                    return
                }
            } catch (e: Exception) {
                if (closed) return
                failures++
                log("request failed ($failures/$MAX_RETRIES): $e")
                if (failures > MAX_RETRIES) {
                    fail(e as? IOException ?: IOException(e.message, e))
                    return
                }
                sleep(minOf(500L shl (failures - 1), 5_000L))
            }
        }
    }

    private fun fail(e: IOException) = lock.withLock {
        failure = e
        changed.signalAll()
    }

    private fun sleep(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
            // closing
        }
    }

    /** Called with the lock held. */
    private fun needsFetch(): Boolean {
        if (pendingSeekMs != null) return true
        if (tracks.all { it.file.isComplete }) return false
        if (tracks.all { it.regionDone }) {
            // Reached the end of the video. A download still missing bytes goes back for them.
            if (unlimited) firstMissingTimeMs()?.let { pendingSeekMs = it }
            return pendingSeekMs != null
        }
        if (unlimited) return true
        return tracks.any { t ->
            val ahead = t.file.contiguousFrom(t.readerPos)
            ahead < t.file.length && ahead - t.readerPos < readaheadFor(t)
        }
    }

    /** Each track's share of [readaheadBytes], by size (audio is a small part of the bytes). */
    private fun readaheadFor(t: Track): Long = maxOf(readaheadBytes / 16, readaheadBytes * t.file.length / maxOf(1L, totalLength()))

    private fun totalLength() = tracks.sumOf { it.file.length }

    /** A reader wants [position]: if the stream is not heading there, seek. Lock held. */
    private fun seekIfFar(track: Track, position: Long) {
        if (pendingSeekMs != null) return
        val index = track.index ?: return // init segment not here yet: it comes first anyway
        val near = !track.regionDone && position >= track.frontierByte && position - track.frontierByte <= nearBytes
        if (near) return
        val i = index.indexAt(position)
        if (i < 0) return // inside the init segment, which is fetched first
        pendingSeekMs = index.segments[i].startMs
    }

    /** Start time of the earliest segment either file still misses. Lock held. */
    private fun firstMissingTimeMs(): Long? = tracks.mapNotNull { t ->
        val index = t.index ?: return@mapNotNull 0L
        index.segments.firstOrNull { !t.file.has(it.offset) || t.file.contiguousFrom(it.offset) < it.offset + it.size }?.startMs
    }.minOrNull()

    private fun fetchOnce(): Boolean {
        val (url, body) = lock.withLock { buildRequest() }
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "application/vnd.yt-ump")
            .header("Accept-Encoding", "identity")
            .post(body.toRequestBody("application/x-protobuf".toMediaType()))
            .build()
        val started = clock()
        var bytes = 0L
        var progressed = false
        http.newCall(request).execute().use { resp ->
            if (resp.code == 403 && expired(url)) {
                reload()
                return false
            }
            if (!resp.isSuccessful) throw IOException("SABR HTTP ${resp.code}")
            val type = resp.header("Content-Type").orEmpty()
            if (!type.startsWith("application/vnd.yt-ump")) throw IOException("SABR answered $type")
            val reader = UmpReader(resp.body.byteStream())
            val pending = HashMap<Int, Pair<MediaHeader, ByteArrayOutputStream>>()
            var serverSeek = false
            while (!closed) {
                val (partType, payload) = reader.next() ?: break
                bytes += payload.size
                when (partType) {
                    UmpPart.FORMAT_INITIALIZATION_METADATA -> lock.withLock { onFormatInit(FormatInitializationMetadata.decode(payload)) }

                    UmpPart.MEDIA_HEADER -> {
                        val header = MediaHeader.decode(payload)
                        if (header.videoId == null || header.videoId == videoId) pending[header.headerId] = header to ByteArrayOutputStream()
                    }

                    UmpPart.MEDIA -> if (payload.isNotEmpty()) pending[payload[0].toInt() and 0xFF]?.second?.write(payload, 1, payload.size - 1)

                    UmpPart.MEDIA_END -> if (payload.isNotEmpty()) {
                        pending.remove(payload[0].toInt() and 0xFF)?.let { (header, data) ->
                            if (lock.withLock { onSegment(header, data.toByteArray()) }) progressed = true
                        }
                    }

                    UmpPart.NEXT_REQUEST_POLICY -> NextRequestPolicy.decode(payload).let { p ->
                        lock.withLock {
                            p.playbackCookie?.let { playbackCookie = it }
                            backoffMs = p.backoffTimeMs.toLong()
                        }
                    }

                    UmpPart.SABR_REDIRECT -> SimpleParts.redirectUrl(payload)?.let { u ->
                        lock.withLock { endpoint = endpoint.copy(url = u) }
                        log("redirect")
                    }

                    UmpPart.SABR_ERROR -> throw IOException("SABR error ${SimpleParts.error(payload)}")

                    UmpPart.SABR_SEEK -> {
                        val to = SimpleParts.seekMs(payload)
                        lock.withLock { playerTimeMs = to }
                        serverSeek = true
                    }

                    UmpPart.RELOAD_PLAYER_RESPONSE -> reload()

                    UmpPart.STREAM_PROTECTION_STATUS -> onProtectionStatus(SimpleParts.protectionStatus(payload))

                    UmpPart.SABR_CONTEXT_UPDATE -> SabrContextUpdate.decode(payload).let { u ->
                        lock.withLock {
                            if (u.value.isNotEmpty() && !(u.keepExisting && contexts.containsKey(u.type))) {
                                contexts[u.type] = u
                                if (u.sendByDefault) activeContexts += u.type
                            }
                        }
                    }

                    UmpPart.SABR_CONTEXT_SENDING_POLICY -> SabrContextSendingPolicy.decode(payload).let { p ->
                        lock.withLock {
                            activeContexts += p.start
                            activeContexts -= p.stop.toSet()
                            p.discard.forEach { contexts.remove(it) }
                        }
                    }
                }
            }
            lock.withLock {
                if (!serverSeek) bufferedUntilMs()?.let { playerTimeMs = maxOf(playerTimeMs, it) }
                val seconds = (clock() - started).coerceAtLeast(1L) / 1000.0
                if (bytes > 256 * 1024) bandwidthBps = (bytes * 8 / seconds).toLong()
                changed.signalAll()
            }
        }
        return progressed
    }

    /** Lock held. */
    private fun buildRequest(): Pair<String, ByteArray> {
        val url = withParam(endpoint.url, "rn", (requestNumber++).toString())
        val elapsed = clock() - sessionStartMs
        val body = SabrRequest(
            playerTimeMs = playerTimeMs,
            elapsedWallTimeMs = elapsed,
            bandwidthEstimate = bandwidthBps,
            stickyResolution = video.height,
            audioTrackId = audio.audioTrackId,
            initializedFormats = tracks.filter { it.initialized }.map { it.format.formatId },
            bufferedRanges = tracks.mapNotNull { it.bufferedRange() },
            ustreamerConfig = endpoint.ustreamerConfig,
            audioFormat = audio.formatId,
            videoFormat = video.formatId,
            clientInfo = clientInfo,
            poToken = poToken,
            playbackCookie = playbackCookie,
            sabrContexts = contexts.values.filter { it.type in activeContexts },
            unsentSabrContexts = contexts.keys.filter { it !in activeContexts }
        ).encode()
        return url to body
    }

    private fun trackFor(itag: Int): Track? = tracks.firstOrNull { it.format.formatId.itag == itag }

    /** Lock held. */
    private fun onFormatInit(meta: FormatInitializationMetadata) {
        if (meta.videoId != null && meta.videoId != videoId) return
        val track = trackFor(meta.formatId?.itag ?: return) ?: return
        track.initialized = true
        if (meta.endSegmentNum > 0) track.endSegmentNum = meta.endSegmentNum
    }

    /** Writes one finished segment where it belongs in the original file. Lock held. */
    private fun onSegment(header: MediaHeader, data: ByteArray): Boolean {
        val track = trackFor(header.formatId?.itag ?: header.itag) ?: return false
        if (header.contentLength > 0 && header.contentLength != data.size.toLong()) {
            log("partial segment ${header.segmentNum} of itag ${header.itag}: ${data.size}/${header.contentLength}")
            return false
        }
        if (header.isInit) {
            track.file.write(0L, data)
            if (track.index == null) track.index = SegmentIndex.parse(data)
            if (track.index == null) log("no sidx in init of itag ${header.itag}")
            changed.signalAll()
            return false
        }
        val fromIndex = track.index?.segments?.getOrNull(header.segmentNum - 1)
        val offset = when {
            fromIndex != null -> {
                if (header.byteRangeStart > 0 && header.byteRangeStart != fromIndex.offset) {
                    log("segment ${header.segmentNum}: header offset ${header.byteRangeStart} != sidx ${fromIndex.offset}")
                }
                fromIndex.offset
            }

            header.byteRangeStart > 0 -> header.byteRangeStart

            else -> return false
        }
        track.file.write(offset, data)
        if (verbose || header.segmentNum <= 2 || header.segmentNum % 20 == 0) log("itag ${header.itag} segment ${header.segmentNum}/${track.endSegmentNum} at $offset (${data.size} B)")
        track.frontierByte = maxOf(track.frontierByte, offset + data.size)
        val start = fromIndex?.startMs ?: header.start
        val duration = fromIndex?.durationMs ?: header.duration
        track.tracked[header.segmentNum] = longArrayOf(start, start + duration)
        while (track.tracked.size > MAX_TRACKED_SEGMENTS) track.tracked.pollFirstEntry()
        changed.signalAll()
        return true
    }

    /** Lock held. Earliest end of what both tracks have buffered since the last seek. */
    private fun bufferedUntilMs(): Long? {
        var until = Long.MAX_VALUE
        for (t in tracks) {
            val last = t.tracked.lastEntry() ?: return null
            until = minOf(until, last.value[1])
        }
        return until
    }

    /**
     * googlevideo reports attestation as pending (2) or rejected (3) but keeps serving media for
     * a long while, so neither is fatal: re-mint now and then and carry on while media arrives
     * (the stall check stops a stream that really dried up).
     */
    private fun onProtectionStatus(status: Int) {
        if (status != lastProtectionStatus) log("stream protection status $status")
        lastProtectionStatus = status
        if (status != 2 && status != 3) return
        val now = clock()
        val due = lock.withLock {
            if (status == 3) rejectedTokens++
            (now - lastRemintMs >= REMINT_INTERVAL_MS).also { if (it) lastRemintMs = now }
        }
        if (!due) return
        log("stream protection status $status (rejected $rejectedTokens), re-minting")
        val fresh = callbacks.remintPoToken()
        if (fresh != null) lock.withLock { poToken = fresh }
    }

    private fun reload() {
        val fresh = callbacks.reload()
        lock.withLock {
            endpoint = fresh
            contexts.clear()
            activeContexts.clear()
        }
        log("reloaded the streaming URL")
    }

    private fun expired(url: String): Boolean {
        val expire = Regex("""[?&]expire=(\d+)""").find(url)?.groupValues?.get(1)?.toLongOrNull() ?: return false
        return expire * 1000 <= clock()
    }

    // endregion

    companion object {
        const val DEFAULT_READAHEAD_BYTES = 24L * 1024 * 1024
        const val READ_TIMEOUT_MS = 45_000L
        private const val NEAR_BYTES = 4L * 1024 * 1024
        private const val MAX_RETRIES = 6
        private const val MAX_STALLS = 6
        private const val REMINT_INTERVAL_MS = 30_000L
        private const val MAX_TRACKED_SEGMENTS = 64

        internal fun withParam(url: String, key: String, value: String): String {
            val re = Regex("""([?&])$key=[^&]*""")
            return if (re.containsMatchIn(url)) url.replace(re, "$1$key=$value") else url + (if ('?' in url) "&" else "?") + "$key=$value"
        }
    }
}
