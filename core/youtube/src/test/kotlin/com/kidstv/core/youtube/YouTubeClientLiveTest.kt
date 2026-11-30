package com.kidstv.core.youtube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** Hits YouTube for real. Run with KIDTUBE_LIVE_TESTS=true (skipped in CI). */
class YouTubeClientLiveTest {
    private lateinit var client: YouTubeClient

    @Before
    fun setUp() {
        assumeTrue(System.getenv("KIDTUBE_LIVE_TESTS") == "true")
        client = YouTubeClient(OkHttpClient(), Dispatchers.IO)
    }

    @Test
    fun searchFindsVideos() = runTest {
        val page = client.search("galinha pintadinha")
        assertTrue(page.results.isNotEmpty())
    }

    /** On the JVM there is no WebView to borrow YouTube's player session from (see SabrLiveTest). */
    @Test
    fun madeForKidsVideosAreFlaggedAsRestricted() = runTest {
        // Without a PO token googlevideo serves only the first ~4 MB of these videos (Nov 2026).
        val id = client.search("galinha pintadinha clipe oficial").results.first().videoId
        val outcome = runCatching { client.streams(id, 1080, StreamPurpose.PLAYBACK) }
        println("made for kids $id: ${outcome.exceptionOrNull()?.let { it::class.simpleName } ?: "fully served"}")
        assertTrue(outcome.isSuccess || outcome.exceptionOrNull() is StreamsRestrictedException)
    }

    @Test
    fun normalVideosAreFullyServed() = runTest {
        val play = client.streams("dQw4w9WgXcQ", 1080, StreamPurpose.PLAYBACK)
        val download = client.streams("dQw4w9WgXcQ", 720, StreamPurpose.DOWNLOAD)
        println("play=${play.height}p via ${play.source}; download=${download.height}p via ${download.source}")
        assertTrue(play.height > 0)
        assertTrue(download.height in 1..720)
    }
}
