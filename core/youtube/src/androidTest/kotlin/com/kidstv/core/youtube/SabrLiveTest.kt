package com.kidstv.core.youtube

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kidstv.core.youtube.internal.sabr.PlayerHarvester
import com.kidstv.core.youtube.internal.sabr.SabrResolver
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Hits YouTube for real on a device: YouTube's player in a hidden WebView hands its SABR session
 * to KidTube's SABR client. Run with `./gradlew :core:youtube:connectedDebugAndroidTest`
 * (optional `-Pandroid.testInstrumentationRunnerArguments.sabrVideo=<id>`, `sabrHeight=<p>`).
 */
@RunWith(AndroidJUnit4::class)
class SabrLiveTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val http = OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build()
    private val sabr = SabrStreams(File(context.cacheDir, "sabr-test"))
    private val client = YouTubeClient(
        http,
        Dispatchers.IO,
        SabrResolver(http, PlayerHarvester(context), sabr) { android.util.Log.i("KidTubeSabr", it) }
    )

    @Test
    fun madeForKidsVideoIsFullyServedOverSabr() = runBlocking {
        SabrResolver.DEBUG = args.getString("sabrDebug") == "true"
        // Without a PO token googlevideo serves only the first ~4 MB of these (Nov 2026).
        val id = args.getString("sabrVideo") ?: client.search("galinha pintadinha clipe oficial").results.first().videoId
        val streams = client.streams(id, args.getString("sabrHeight")?.toInt() ?: 720, StreamPurpose.DOWNLOAD)
        assertEquals(StreamSource.SABR, streams.source)
        val split = streams as ResolvedStreams.Split
        val video = File(context.cacheDir, "sabr-live-video.mp4")
        val audio = File(context.cacheDir, "sabr-live-audio.m4a")
        try {
            val started = System.currentTimeMillis()
            sabr.download(split.videoUrl, video) {}
            sabr.download(split.audioUrl, audio) {}
            println("made for kids $id: ${split.height}p video ${video.length()} B, audio ${audio.length()} B in ${System.currentTimeMillis() - started} ms")
            assertEquals(split.videoSizeBytes, video.length())
            assertEquals(split.audioSizeBytes, audio.length())
            assertTrue("expected more than the 4 MB googlevideo gives without a token", video.length() + audio.length() > 4L * 1024 * 1024)
            assertEquals("ftyp", String(video.readBytes().copyOfRange(4, 8)))
        } finally {
            sabr.release(split.videoUrl)
            video.delete()
            audio.delete()
        }
    }
}
