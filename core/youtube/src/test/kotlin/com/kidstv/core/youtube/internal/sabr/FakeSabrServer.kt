package com.kidstv.core.youtube.internal.sabr

import java.io.ByteArrayOutputStream
import kotlin.random.Random
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import okio.Buffer

/** An fMP4-like track: an init segment holding a `sidx`, then [segments] media segments. */
internal class FakeTrack(val itag: Int, segments: Int, segmentBytes: Int, val segmentMs: Long, seed: Int) {
    val init: ByteArray
    val media: List<ByteArray>
    val file: ByteArray

    init {
        val random = Random(seed)
        media = List(segments) { random.nextBytes(segmentBytes + random.nextInt(0, 512)) }
        val ftyp = box("ftyp", ByteArray(8))
        val sidx = ByteArrayOutputStream().apply {
            write(ByteArray(4)) // version 0 + flags
            u32(1) // reference id
            u32(1000) // timescale
            u32(0) // earliest presentation time
            u32(0) // first offset: segments start right after the sidx
            write(byteArrayOf(0, 0)) // reserved
            write(byteArrayOf((segments shr 8).toByte(), segments.toByte()))
            media.forEach {
                u32(it.size.toLong())
                u32(segmentMs)
                u32(0x90000000)
            }
        }.toByteArray()
        init = ftyp + box("sidx", sidx)
        file = media.fold(init) { acc, s -> acc + s }
    }

    val formatId get() = FormatId(itag, 1_700_000_000_000L)
    val format get() = SabrFormat(formatId, itag == AUDIO_ITAG, file.size.toLong(), media.size * segmentMs, if (itag == AUDIO_ITAG) 0 else 720)

    companion object {
        const val AUDIO_ITAG = 140

        private fun ByteArrayOutputStream.u32(v: Long) = write(byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte()))

        fun box(type: String, payload: ByteArray): ByteArray = ByteArrayOutputStream().apply {
            u32(8L + payload.size)
            write(type.toByteArray())
            write(payload)
        }.toByteArray()
    }
}

/** Plays googlevideo's part: answers each SABR request with the segments after its player time. */
internal class FakeSabrServer(
    private val videoId: String,
    private val tracks: List<FakeTrack>,
    private val segmentsPerResponse: Int = 2
) : Dispatcher() {
    val playerTimes = mutableListOf<Long>()
    val cookies = mutableListOf<ByteArray?>()
    val poTokens = mutableListOf<ByteArray?>()

    /** Status to send in STREAM_PROTECTION_STATUS on the first request (3 = token rejected). */
    var firstProtectionStatus = 1
    private var requests = 0

    override fun dispatch(request: RecordedRequest): MockResponse {
        val body = request.body!!.toByteArray()
        var playerTime = 0L
        var cookie: ByteArray? = null
        var pot: ByteArray? = null
        ProtoReader(body).forEach { f ->
            when (f.number) {
                1 -> f.message.forEach { if (it.number == 28) playerTime = it.long }

                19 -> f.message.forEach {
                    when (it.number) {
                        2 -> pot = it.bytes
                        3 -> cookie = it.bytes
                    }
                }
            }
        }
        synchronized(this) {
            playerTimes += playerTime
            cookies += cookie
            poTokens += pot
        }
        val out = ByteArrayOutputStream()
        var headerId = 0
        fun segment(track: FakeTrack, num: Int, data: ByteArray, isInit: Boolean) {
            val id = headerId++
            val header = ProtoWriter().apply {
                int(1, id)
                string(2, videoId)
                int(3, track.itag)
                int(4, track.formatId.lastModified)
                bool(8, isInit)
                if (!isInit) int(9, num)
                if (!isInit) int(11, (num - 1) * track.segmentMs)
                if (!isInit) int(12, track.segmentMs)
                message(13) { track.formatId.write(this) }
                int(14, data.size.toLong())
            }.toByteArray()
            out.write(UmpReader.part(UmpPart.MEDIA_HEADER, header))
            // Split the payload in two MEDIA parts, as googlevideo does for big segments.
            val half = data.size / 2
            out.write(UmpReader.part(UmpPart.MEDIA, byteArrayOf(id.toByte()) + data.copyOfRange(0, half)))
            out.write(UmpReader.part(UmpPart.MEDIA, byteArrayOf(id.toByte()) + data.copyOfRange(half, data.size)))
            out.write(UmpReader.part(UmpPart.MEDIA_END, byteArrayOf(id.toByte())))
        }
        val first = synchronized(this) { requests++ == 0 }
        if (first) {
            out.write(UmpReader.part(UmpPart.STREAM_PROTECTION_STATUS, ProtoWriter().apply { int(1, firstProtectionStatus) }.toByteArray()))
            tracks.forEach { t ->
                val fim = ProtoWriter().apply {
                    string(1, videoId)
                    message(2) { t.formatId.write(this) }
                    int(3, t.media.size * t.segmentMs)
                    int(4, t.media.size)
                    string(5, if (t.itag == FakeTrack.AUDIO_ITAG) "audio/mp4" else "video/mp4")
                }.toByteArray()
                out.write(UmpReader.part(UmpPart.FORMAT_INITIALIZATION_METADATA, fim))
                segment(t, 0, t.init, isInit = true)
            }
        }
        tracks.forEach { t ->
            val firstSeg = (playerTime / t.segmentMs).toInt() + 1
            for (num in firstSeg until minOf(firstSeg + segmentsPerResponse, t.media.size + 1)) segment(t, num, t.media[num - 1], isInit = false)
        }
        val policy = ProtoWriter().apply {
            int(4, 0)
            bytes(7, "cookie-$requests".toByteArray())
        }.toByteArray()
        out.write(UmpReader.part(UmpPart.NEXT_REQUEST_POLICY, policy))
        return MockResponse.Builder()
            .code(200)
            .addHeader("Content-Type", "application/vnd.yt-ump")
            .body(Buffer().write(out.toByteArray()))
            .build()
    }
}
