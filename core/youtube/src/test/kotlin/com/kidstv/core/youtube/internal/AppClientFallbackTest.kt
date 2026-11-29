package com.kidstv.core.youtube.internal

import com.kidstv.core.youtube.StreamSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class AppClientFallbackTest {
    private val client = AppClientFallback.CLIENTS.first()

    @Test
    fun mapsAPlayableAnswer() {
        val json = """
            {"playabilityStatus":{"status":"OK"},
             "videoDetails":{"videoId":"abc","title":"Cartoon","author":"Kids Channel","lengthSeconds":"125","isLive":false,
               "thumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/small.jpg"},{"url":"https://i.ytimg.com/big.jpg"}]}},
             "streamingData":{
               "formats":[{"url":"https://v/18","mimeType":"video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"","width":640,"height":360}],
               "adaptiveFormats":[
                 {"url":"https://v/137","mimeType":"video/mp4; codecs=\"avc1.640028\"","width":1920,"height":1080,"fps":30,"contentLength":"1000"},
                 {"signatureCipher":"s=x","mimeType":"video/mp4; codecs=\"avc1.640028\"","width":1920,"height":1080},
                 {"url":"https://v/140","mimeType":"audio/mp4; codecs=\"mp4a.40.2\"","bitrate":130000,"audioTrack":{"audioIsDefault":true}}
               ]}}
        """.trimIndent()
        val answer = AppClientFallback.parse(Json.parseToJsonElement(json).jsonObject, client)!!
        assertEquals(StreamSource.APP_CLIENT_IOS, answer.source)
        assertEquals("Cartoon", answer.title)
        assertEquals(125L, answer.durationSec)
        assertEquals("https://i.ytimg.com/big.jpg", answer.thumbnailUrl)
        assertEquals(3, answer.candidates.size) // the ciphered format is skipped
        assertEquals("avc1", answer.candidates.first { it.url == "https://v/137" }.codec)
        assertFalse(answer.isLive)
    }

    @Test
    fun refusedAnswersAreNull() {
        val json = """{"playabilityStatus":{"status":"UNPLAYABLE","reason":"not available"}}"""
        assertNull(AppClientFallback.parse(Json.parseToJsonElement(json).jsonObject, client))
    }
}
