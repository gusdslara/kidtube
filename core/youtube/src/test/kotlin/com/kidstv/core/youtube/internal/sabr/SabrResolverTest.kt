package com.kidstv.core.youtube.internal.sabr

import com.kidstv.core.youtube.StreamPurpose
import java.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class SabrResolverTest {
    private fun format(itag: Int, mime: String, height: Int = 0, size: Long = 1000) = WebFormat(
        itag, 1L, null, mime, height * 16 / 9, height, 30, 1000L * height + itag, size, 60_000, null, true, false
    )

    private val formats = listOf(
        format(137, "video/mp4; codecs=\"avc1.640028\"", 1080),
        format(136, "video/mp4; codecs=\"avc1.4d401f\"", 720),
        format(248, "video/webm; codecs=\"vp9\"", 1080),
        format(140, "audio/mp4; codecs=\"mp4a.40.2\""),
        format(251, "audio/webm; codecs=\"opus\"")
    )

    @Test
    fun choosesMp4UpToTheMaxHeight() {
        val (v, a) = SabrResolver.choose("x", formats, 720, StreamPurpose.PLAYBACK)!!
        assertEquals(136, v.itag)
        assertEquals(140, a.itag)
        assertEquals(137, SabrResolver.choose("x", formats, 1080, StreamPurpose.DOWNLOAD)!!.first.itag)
    }

    @Test
    fun harvestedRequestBodyYieldsTokenAndClientInfo() {
        val body = ProtoWriter().apply {
            message(1) { int(28, 5097L) }
            bytes(5, byteArrayOf(1, 2, 3))
            message(19) {
                message(1) {
                    int(16, 2)
                    string(17, "2.20261125.00.00")
                }
                bytes(2, ByteArray(85) { 7 })
            }
        }.toByteArray()
        assertEquals(85, PlayerHarvester.tokenOf(body)!!.size)
        assertArrayEquals(byteArrayOf(1, 2, 3), PlayerHarvester.field(body, 5))
        val client = PlayerHarvester.field(PlayerHarvester.field(body, 19)!!, 1)!!
        var name = 0
        ProtoReader(client).forEach { if (it.number == 16) name = it.int }
        assertEquals(2, name)
    }

    @Test
    fun tvUserAgentsBecomePhoneOnes() {
        val tv = "Mozilla/5.0 (Linux; Android 11; AFTKA Build/RS8101; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/130.0.0.0 Safari/537.36"
        assertEquals(
            "Mozilla/5.0 (Linux; Android 11; AFTKA Build/RS8101; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/130.0.0.0 Mobile Safari/537.36",
            PlayerHarvester.phoneUserAgent(tv)
        )
        val phone = "Mozilla/5.0 (Linux; Android 14; SM-A235M Build/UP1A; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/142.0.0.0 Mobile Safari/537.36"
        assertEquals(phone, PlayerHarvester.phoneUserAgent(phone))
    }

    @Test
    fun rawClientInfoIsSentVerbatim() {
        val raw = ProtoWriter().apply { int(16, 2) }.toByteArray()
        val request = SabrRequest(
            0, 0, 1, 360, null, emptyList(), emptyList(), byteArrayOf(), FormatId(140, 1), FormatId(134, 1),
            SabrClientInfo(0, "", raw = raw), null, null, emptyList(), emptyList()
        ).encode()
        val streamer = PlayerHarvester.field(request, 19)!!
        assertArrayEquals(raw, PlayerHarvester.field(streamer, 1))
    }

    @Test
    fun parsesTheWebPlayerResponse() {
        val json = Json.parseToJsonElement(
            """{"playabilityStatus":{"status":"OK"},"streamingData":{"expiresInSeconds":"21540",
            "serverAbrStreamingUrl":"https://rr1.googlevideo.com/videoplayback?n=q&sabr=1",
            "adaptiveFormats":[{"itag":137,"mimeType":"video/mp4; codecs=\"avc1.640028\"","bitrate":4338985,"width":1920,"height":1080,
            "lastModified":"1794650940954908","contentLength":"16770436","approxDurationMs":"67300","fps":30},
            {"itag":140,"mimeType":"audio/mp4; codecs=\"mp4a.40.2\"","bitrate":130000,"lastModified":"1","contentLength":"1090948",
            "approxDurationMs":"67361","audioTrack":{"id":"pt.4","audioIsDefault":true}}]},
            "playerConfig":{"mediaCommonConfig":{"mediaUstreamerRequestConfig":{"videoPlaybackUstreamerConfig":"AQID"}}},
            "videoDetails":{"title":"Galinha"}}"""
        ).jsonObject
        val answer = PlayerResponse.parse(json)
        assertEquals(2, answer.formats.size)
        assertEquals(1794650940954908L, answer.formats[0].lastModified)
        assertEquals(1080, answer.formats[0].toSabr().height)
        assertEquals("pt.4", answer.formats[1].audioTrackId)
        assertArrayEquals(byteArrayOf(1, 2, 3), answer.ustreamerConfig)
        assertEquals(21540L, answer.expiresInSeconds)
    }

    @Test(expected = IOException::class)
    fun unplayableResponsesThrowWithTheReason() {
        PlayerResponse.parse(Json.parseToJsonElement("""{"playabilityStatus":{"status":"UNPLAYABLE","reason":"x"}}""").jsonObject)
    }
}
