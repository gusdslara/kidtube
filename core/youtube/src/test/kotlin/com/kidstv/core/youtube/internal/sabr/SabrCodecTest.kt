package com.kidstv.core.youtube.internal.sabr

import java.io.ByteArrayInputStream
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SabrCodecTest {
    @Test
    fun protoRoundTripsVarintsBytesAndNestedMessages() {
        val bytes = ProtoWriter().apply {
            int(1, 300)
            int(2, 1_700_000_000_123L)
            string(3, "olá")
            message(4) { int(1, 7) }
            packed(5, listOf(1, 2, 300))
            bool(6, true)
        }.toByteArray()
        val seen = mutableMapOf<Int, ProtoReader.Field>()
        ProtoReader(bytes).forEach { seen[it.number] = it }
        assertEquals(300, seen[1]!!.int)
        assertEquals(1_700_000_000_123L, seen[2]!!.long)
        assertEquals("olá", seen[3]!!.string)
        assertEquals(7, seen[4]!!.message.next()!!.int)
        assertEquals(listOf(1, 2, 300), seen[5]!!.ints)
        assertTrue(seen[6]!!.bool)
    }

    @Test
    fun umpVarintsOfEveryLengthRoundTrip() {
        val values = listOf(0L, 127L, 128L, 16_383L, 16_384L, 2_097_151L, 2_097_152L, 268_435_455L, 268_435_456L, 4_000_000_000L)
        val stream = values.fold(ByteArray(0)) { acc, v -> acc + UmpReader.encodeVarint(v) }
        // Read them back as (type, size=0) pairs.
        val paired = values.flatMap { listOf(it, 0L) }.fold(ByteArray(0)) { acc, v -> acc + UmpReader.encodeVarint(v) }
        val reader = UmpReader(ByteArrayInputStream(paired))
        values.forEach { v ->
            val (type, payload) = reader.next()!!
            assertEquals(v.toInt(), type)
            assertEquals(0, payload.size)
        }
        assertNull(reader.next())
        assertTrue(stream.isNotEmpty())
    }

    @Test
    fun umpReaderSplitsParts() {
        val data = UmpReader.part(20, byteArrayOf(1, 2, 3)) + UmpReader.part(21, ByteArray(20_000) { 5 })
        val reader = UmpReader(ByteArrayInputStream(data))
        assertEquals(20, reader.next()!!.first)
        val (type, payload) = reader.next()!!
        assertEquals(21, type)
        assertEquals(20_000, payload.size)
        assertNull(reader.next())
    }

    @Test
    fun mediaHeaderDecodes() {
        val bytes = ProtoWriter().apply {
            int(1, 3)
            string(2, "abc")
            int(3, 137)
            int(6, 12_345L)
            int(9, 4)
            message(13) { FormatId(137, 99L, "x").write(this) }
            int(14, 4096L)
            message(15) {
                int(1, 90_000L)
                int(2, 45_000L)
                int(3, 90_000)
            }
        }.toByteArray()
        val h = MediaHeader.decode(bytes)
        assertEquals(3, h.headerId)
        assertEquals("137:x", h.formatKey)
        assertEquals(12_345L, h.byteRangeStart)
        assertEquals(4096L, h.contentLength)
        assertEquals(1000L, h.start)
        assertEquals(500L, h.duration)
        assertFalse(h.isInit)
    }

    @Test
    fun requestCarriesPlayerTimeFormatsAndToken() {
        val request = SabrRequest(
            playerTimeMs = 42_000, elapsedWallTimeMs = 10, bandwidthEstimate = 1_000_000, stickyResolution = 720,
            audioTrackId = null, initializedFormats = listOf(FormatId(136, 1)), bufferedRanges = emptyList(),
            ustreamerConfig = byteArrayOf(1), audioFormat = FormatId(140, 2), videoFormat = FormatId(136, 1),
            clientInfo = SabrClientInfo(1, "2.x"), poToken = byteArrayOf(8), playbackCookie = byteArrayOf(4),
            sabrContexts = emptyList(), unsentSabrContexts = listOf(5)
        ).encode()
        var playerTime = 0L
        var audioItag = 0
        var token: ByteArray? = null
        ProtoReader(request).forEach { f ->
            when (f.number) {
                1 -> f.message.forEach { if (it.number == 28) playerTime = it.long }
                16 -> audioItag = FormatId.read(f.message).itag
                19 -> f.message.forEach { if (it.number == 2) token = it.bytes }
            }
        }
        assertEquals(42_000L, playerTime)
        assertEquals(140, audioItag)
        assertArrayEquals(byteArrayOf(8), token)
    }

    @Test
    fun sparseFileMergesRangesAndReadsOnlyPresentBytes() {
        val f = Files.createTempFile("sparse", ".part").toFile()
        SparseFile(f, 100).use { s ->
            s.write(10, ByteArray(10) { 1 })
            s.write(30, ByteArray(10) { 3 })
            assertFalse(s.has(0))
            assertEquals(20L, s.contiguousFrom(10))
            s.write(20, ByteArray(10) { 2 })
            assertEquals(40L, s.contiguousFrom(12))
            val buf = ByteArray(50)
            assertEquals(30, s.read(10, buf, 0, 50))
            assertEquals(2, buf[15].toInt())
            assertEquals(0, s.read(0, buf, 0, 5))
            s.write(0, ByteArray(10))
            s.write(40, ByteArray(70)) // clipped at the length
            assertTrue(s.isComplete)
            assertEquals(100L, s.presentBytes)
        }
        f.delete()
    }

    @Test
    fun segmentIndexMapsBytesToSegments() {
        val track = FakeTrack(itag = 136, segments = 4, segmentBytes = 1000, segmentMs = 2000, seed = 3)
        val index = SegmentIndex.parse(track.init)!!
        assertEquals(4, index.segments.size)
        assertEquals(track.init.size.toLong(), index.segments[0].offset)
        assertEquals(6000L, index.segments[3].startMs)
        val third = index.segments[2]
        assertEquals(2, index.indexAt(third.offset + 5))
        assertEquals(-1, index.indexAt(3))
        assertEquals(track.file.size.toLong(), index.segments.last().offset + index.segments.last().size)
    }

    @Test
    fun withParamReplacesOrAppends() {
        assertEquals("https://x/y?a=1&rn=2", SabrMedia.withParam("https://x/y?a=1&rn=1", "rn", "2"))
        assertEquals("https://x/y?a=1&rn=0", SabrMedia.withParam("https://x/y?a=1", "rn", "0"))
    }
}
