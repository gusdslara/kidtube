package com.kidstv.core.youtube.internal

import com.kidstv.core.youtube.ResolvedStreams
import com.kidstv.core.youtube.StreamPurpose
import com.kidstv.core.youtube.StreamSource
import com.kidstv.core.youtube.internal.StreamCandidate.Container
import com.kidstv.core.youtube.internal.StreamCandidate.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamSelectorTest {
    private val now = 1_700_000_000_000L
    private fun url(tag: String) = "https://rr1.googlevideo.com/videoplayback?expire=1700021600&itag=$tag"

    private val candidates = listOf(
        StreamCandidate(url("18"), Kind.MUXED, Container.MP4, "avc1.42001E", 640, 360),
        StreamCandidate(url("137"), Kind.VIDEO_ONLY, Container.MP4, "avc1.640028", 1920, 1080, fps = 30),
        StreamCandidate(url("248"), Kind.VIDEO_ONLY, Container.WEBM, "vp9", 1920, 1080, fps = 30),
        StreamCandidate(url("136"), Kind.VIDEO_ONLY, Container.MP4, "avc1.4d401f", 1280, 720, fps = 30),
        StreamCandidate(url("140"), Kind.AUDIO_ONLY, Container.MP4, "mp4a", bitrate = 128_000),
        StreamCandidate(url("251"), Kind.AUDIO_ONLY, Container.WEBM, "opus", bitrate = 160_000),
        StreamCandidate(url("140-dub"), Kind.AUDIO_ONLY, Container.MP4, "mp4a", bitrate = 256_000, originalAudio = false),
    )

    private fun select(max: Int, purpose: StreamPurpose = StreamPurpose.PLAYBACK) =
        StreamSelector.select("id", candidates, null, false, max, purpose, StreamSource.NEWPIPE, now)

    @Test
    fun prefersH264VideoOnlyPlusOriginalAudioUpToTheLimit() {
        val r = select(1080) as ResolvedStreams.Split
        assertEquals(url("137"), r.videoUrl)
        assertEquals(url("140"), r.audioUrl)
        assertEquals(1080, r.height)
    }

    @Test
    fun respectsMobileDataLimit() {
        val r = select(480)
        assertTrue(r is ResolvedStreams.Muxed)
        assertEquals(360, r!!.height)
    }

    @Test
    fun downloadsUseMp4Only() {
        val r = select(720, StreamPurpose.DOWNLOAD) as ResolvedStreams.Split
        assertEquals(url("136"), r.videoUrl)
        assertEquals(url("140"), r.audioUrl)
    }

    @Test
    fun verticalVideosUseTheShortSideAsQuality() {
        val shorts = listOf(
            StreamCandidate(url("v"), Kind.VIDEO_ONLY, Container.MP4, "avc1", 1080, 1920),
            StreamCandidate(url("a"), Kind.AUDIO_ONLY, Container.MP4, "mp4a", bitrate = 1),
        )
        val r = StreamSelector.select("id", shorts, null, false, 1080, StreamPurpose.PLAYBACK, StreamSource.NEWPIPE, now)
        assertEquals(1080, r!!.height)
    }

    @Test
    fun liveUsesHlsForPlaybackAndCannotBeDownloaded() {
        val hls = "https://manifest.googlevideo.com/api/manifest/hls_variant/expire/1700021600/x"
        assertTrue(StreamSelector.select("id", emptyList(), hls, true, 1080, StreamPurpose.PLAYBACK, StreamSource.NEWPIPE, now) is ResolvedStreams.Hls)
        assertNull(StreamSelector.select("id", emptyList(), hls, true, 1080, StreamPurpose.DOWNLOAD, StreamSource.NEWPIPE, now))
    }

    @Test
    fun expiryComesFromTheUrl() {
        assertEquals(1_700_021_600_000L, StreamSelector.expiryOf(url("18"), now))
        assertEquals(now + StreamSelector.DEFAULT_TTL_MS, StreamSelector.expiryOf("https://x/y", now))
    }
}
