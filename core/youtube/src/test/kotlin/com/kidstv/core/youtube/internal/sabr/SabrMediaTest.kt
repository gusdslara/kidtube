package com.kidstv.core.youtube.internal.sabr

import java.io.File
import java.nio.file.Files
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SabrMediaTest {
    private val server = MockWebServer()
    private lateinit var dir: File
    private val video = FakeTrack(itag = 136, segments = 12, segmentBytes = 40_000, segmentMs = 5_000, seed = 1)
    private val audio = FakeTrack(itag = FakeTrack.AUDIO_ITAG, segments = 12, segmentBytes = 8_000, segmentMs = 5_000, seed = 2)
    private val fake = FakeSabrServer("vid12345678", listOf(video, audio))
    private var reminted = 0

    @Before
    fun setUp() {
        server.dispatcher = fake
        server.start()
        dir = Files.createTempDirectory("sabr").toFile()
    }

    @After
    fun tearDown() {
        server.close()
        dir.deleteRecursively()
    }

    private fun media(unlimited: Boolean, readahead: Long = SabrMedia.DEFAULT_READAHEAD_BYTES) = SabrMedia(
        videoId = "vid12345678",
        video = video.format,
        audio = audio.format,
        endpoint = SabrEndpoint(server.url("/videoplayback?expire=9999999999&sabr=1").toString(), byteArrayOf(1, 2, 3)),
        clientInfo = SabrClientInfo(1, "2.20261125.00.00"),
        poToken = byteArrayOf(9, 9),
        userAgent = "test",
        http = OkHttpClient(),
        dir = dir,
        callbacks = object : SabrCallbacks {
            override fun reload() = error("no reload expected")

            override fun remintPoToken(): ByteArray {
                reminted++
                return byteArrayOf(7, 7)
            }
        },
        unlimited = unlimited,
        readaheadBytes = readahead,
        nearBytes = 20_000
    )

    @Test
    fun downloadRebuildsBothOriginalFiles() {
        media(unlimited = true).use { m ->
            m.start()
            m.awaitComplete {}
            assertArrayEquals(video.file, m.videoFile.readBytes())
            assertArrayEquals(audio.file, m.audioFile.readBytes())
        }
    }

    @Test
    fun requestsAdvancePlayerTimeAndEchoThePlaybackCookie() {
        media(unlimited = true).use { m ->
            m.start()
            m.awaitComplete {}
        }
        // 12 segments of 5 s, two per response after the first: 0, 10 s, 20 s, ...
        assertEquals(listOf(0L, 10_000L, 20_000L), fake.playerTimes.take(3))
        assertEquals(null, fake.cookies.first())
        assertEquals("cookie-1", fake.cookies[1]?.decodeToString())
        assertArrayEquals(byteArrayOf(9, 9), fake.poTokens.first())
    }

    @Test
    fun rejectedTokenIsRemintedAndStreamingGoesOn() {
        fake.firstProtectionStatus = 3
        media(unlimited = true).use { m ->
            m.start()
            m.awaitComplete {}
        }
        assertEquals(1, reminted)
        assertArrayEquals(byteArrayOf(7, 7), fake.poTokens[1])
    }

    @Test
    fun readerGetsBytesInOrderAndCanJumpAhead() {
        media(unlimited = false, readahead = 100_000).use { m ->
            m.start()
            val head = ByteArray(1000)
            var got = 0
            while (got < head.size) got += m.read(false, got.toLong(), head, got, head.size - got)
            assertArrayEquals(video.file.copyOfRange(0, 1000), head)

            // Jump to the last segment: the stream must seek there instead of fetching everything.
            val lastOffset = video.file.size - video.media.last().size
            val tail = ByteArray(video.media.last().size)
            got = 0
            while (got < tail.size) got += m.read(false, lastOffset.toLong() + got, tail, got, tail.size - got)
            assertArrayEquals(video.media.last(), tail)
            assertTrue("expected a seek, player times ${fake.playerTimes}", fake.playerTimes.any { it >= 50_000L })
            assertTrue("fetched everything instead of seeking: ${fake.playerTimes}", fake.playerTimes.size < 6)
            assertEquals(-1, m.read(false, video.file.size.toLong(), tail, 0, 1))
        }
    }
}
