package com.kidstv.core.youtube.internal

import com.kidstv.core.youtube.ResolvedStreams
import com.kidstv.core.youtube.StreamSource
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FullAccessProbeTest {
    private val server = MockWebServer()
    private val probe = FullAccessProbe(OkHttpClient())

    /** Serves the first [freeBytes] of every file and 403s ranges that start after them. */
    private fun serve(freeBytes: Long) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val start = request.headers["Range"]!!.removePrefix("bytes=").substringBefore('-').toLong()
                return MockResponse.Builder().code(if (start < freeBytes) 206 else 403).build()
            }
        }
    }

    @Before fun start() = server.start()

    @After fun stop() = server.close()

    private fun split(videoSize: Long, audioSize: Long) = ResolvedStreams.Split(
        "abc",
        server.url("/v").toString(),
        videoSize,
        server.url("/a").toString(),
        audioSize,
        720,
        StreamSource.APP_CLIENT_IOS,
        Long.MAX_VALUE
    )

    @Test
    fun restrictedWhenTheTailIsRefused() {
        serve(freeBytes = 4L * 1024 * 1024)
        assertFalse(probe.isFullyServed(split(videoSize = 50_000_000, audioSize = 3_000_000)))
        val first = server.takeRequest()
        assertEquals("bytes=49998976-49999999", first.headers["Range"])
        assertEquals(StreamSource.APP_CLIENT_IOS.userAgent, first.headers["User-Agent"])
    }

    @Test
    fun fullyServedWhenEveryRangeAnswers() {
        serve(freeBytes = Long.MAX_VALUE)
        assertTrue(probe.isFullyServed(split(videoSize = 50_000_000, audioSize = 9_000_000)))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun smallFilesAreNotProbed() {
        serve(freeBytes = 0)
        assertTrue(probe.isFullyServed(split(videoSize = 2_000_000, audioSize = 500_000)))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun hlsIsNotProbed() {
        assertTrue(probe.isFullyServed(ResolvedStreams.Hls("abc", "https://x/live.m3u8", StreamSource.NEWPIPE, Long.MAX_VALUE)))
    }
}
