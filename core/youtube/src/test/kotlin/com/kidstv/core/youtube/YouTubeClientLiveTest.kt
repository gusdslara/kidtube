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

    @Test
    fun resolvesPlaybackAndDownloadStreamsForAMadeForKidsVideo() = runTest {
        val id = client.search("galinha pintadinha clipe oficial").results.first().videoId
        val play = client.streams(id, 1080, StreamPurpose.PLAYBACK)
        val download = client.streams(id, 720, StreamPurpose.DOWNLOAD)
        println("play=${play::class.simpleName} ${play.height}p via ${play.source}; download=${download.height}p via ${download.source}")
        assertTrue(play.height > 0)
        assertTrue(download.height in 1..720)
        // googlevideo must actually serve the bytes (a URL that exists but answers 403 is useless).
        val urls = when (download) {
            is ResolvedStreams.Split -> listOf(download.videoUrl, download.audioUrl)
            is ResolvedStreams.Muxed -> listOf(download.url)
            is ResolvedStreams.Hls -> listOf(download.url)
        }
        // and the player's streams too, with the User-Agent the player sends
        val playUrls = when (play) {
            is ResolvedStreams.Split -> listOf(play.videoUrl, play.audioUrl)
            is ResolvedStreams.Muxed -> listOf(play.url)
            is ResolvedStreams.Hls -> listOf(play.url)
        }
        playUrls.forEach { url ->
            val code = OkHttpClient().newCall(okhttp3.Request.Builder().url(url).header("Range", "bytes=0-1023").header("User-Agent", play.userAgent).build()).execute().use { it.code }
            assertTrue("play HTTP $code", code == 206 || code == 200)
        }
        urls.forEach { url ->
            val code = OkHttpClient().newCall(okhttp3.Request.Builder().url(url).header("Range", "bytes=0-1023").header("User-Agent", download.userAgent).build()).execute().use { it.code }
            assertTrue("HTTP $code for $url", code == 206 || code == 200)
        }
    }
}
