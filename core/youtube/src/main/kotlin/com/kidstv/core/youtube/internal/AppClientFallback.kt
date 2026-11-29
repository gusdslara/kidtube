package com.kidstv.core.youtube.internal

import com.kidstv.core.youtube.StreamSource
import java.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Second opinion for videos NewPipe cannot play. YouTube refuses NewPipe's web client for some
 * videos (many "made for kids" ones, Shorts, some regular uploads) while the iOS and Android app
 * clients get the same video with direct, unciphered URLs. Same technique as Ultratube.
 *
 * Client versions age: when YouTube retires one, update [CLIENTS] (the one place to change).
 */
internal class AppClientFallback(private val http: OkHttpClient) {

    data class Client(
        val name: String,
        val id: Int,
        val version: String,
        val userAgent: String,
        val source: StreamSource,
        val extra: Map<String, Any>
    )

    /** A playable player-API answer from one client. */
    data class Answer(
        val source: StreamSource,
        val userAgent: String,
        val candidates: List<StreamCandidate>,
        val hlsUrl: String?,
        val isLive: Boolean,
        val title: String,
        val author: String,
        val durationSec: Long,
        val thumbnailUrl: String?
    )

    fun resolve(videoId: String): Answer? {
        for (client in CLIENTS) {
            val response = runCatching { player(client, videoId) }.getOrNull() ?: continue
            parse(response, client)?.let { return it }
        }
        return null
    }

    private fun player(client: Client, videoId: String): JsonObject {
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", client.name)
                    put("clientVersion", client.version)
                    put("hl", "pt")
                    put("gl", "BR")
                    client.extra.forEach { (k, v) ->
                        when (v) {
                            is Int -> put(k, v)
                            else -> put(k, v.toString())
                        }
                    }
                }
            }
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }
        val request = Request.Builder()
            .url("https://youtubei.googleapis.com/youtubei/v1/player?prettyPrint=false")
            .header("User-Agent", client.userAgent)
            .header("X-YouTube-Client-Name", client.id.toString())
            .header("X-YouTube-Client-Version", client.version)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(request).execute().use {
            if (!it.isSuccessful) throw IOException("player API ${it.code}")
            return json.parseToJsonElement(it.body.string()).jsonObject
        }
    }

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        val CLIENTS = listOf(
            Client(
                name = "IOS",
                id = 5,
                version = "20.10.4",
                userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
                source = StreamSource.APP_CLIENT_IOS,
                extra = mapOf("deviceMake" to "Apple", "deviceModel" to "iPhone16,2", "osName" to "iPhone", "osVersion" to "18.3.2.22D82")
            ),
            Client(
                name = "ANDROID",
                id = 3,
                version = "20.10.38",
                userAgent = "com.google.android.youtube/20.10.38 (Linux; U; Android 11) gzip",
                source = StreamSource.APP_CLIENT_ANDROID,
                extra = mapOf("androidSdkVersion" to 30, "osName" to "Android", "osVersion" to "11")
            )
        )

        /** Maps a player-API response to candidates; null unless YouTube says it is playable. */
        internal fun parse(response: JsonObject, client: Client): Answer? {
            val status = response["playabilityStatus"]?.jsonObject?.get("status")?.jsonPrimitive?.contentOrNull
            val data = response["streamingData"] as? JsonObject
            if (status != "OK" || data == null) return null
            val details = response["videoDetails"] as? JsonObject
            val candidates = formats(data["formats"] as? JsonArray, muxed = true) +
                formats(data["adaptiveFormats"] as? JsonArray, muxed = false)
            val thumbs = details?.get("thumbnail")?.jsonObject?.get("thumbnails") as? JsonArray
            return Answer(
                source = client.source,
                userAgent = client.userAgent,
                candidates = candidates,
                hlsUrl = data.string("hlsManifestUrl")?.takeIf { it.startsWith("https://") },
                isLive = details?.get("isLive")?.jsonPrimitive?.booleanOrNull ?: false,
                title = details?.string("title").orEmpty(),
                author = details?.string("author").orEmpty(),
                durationSec = details?.string("lengthSeconds")?.toLongOrNull() ?: 0L,
                thumbnailUrl = thumbs?.lastOrNull()?.jsonObject?.string("url")
            )
        }

        private fun formats(array: JsonArray?, muxed: Boolean): List<StreamCandidate> = array.orEmpty().mapNotNull { el ->
            val f = el.jsonObject
            val url = f.string("url")?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null // ciphered
            val mime = f.string("mimeType").orEmpty()
            val isAudio = mime.startsWith("audio/")
            val container = when {
                mime.startsWith("video/mp4") || mime.startsWith("audio/mp4") -> StreamCandidate.Container.MP4
                mime.contains("webm") -> StreamCandidate.Container.WEBM
                else -> StreamCandidate.Container.OTHER
            }
            StreamCandidate(
                url = url,
                kind = when {
                    muxed -> StreamCandidate.Kind.MUXED
                    isAudio -> StreamCandidate.Kind.AUDIO_ONLY
                    else -> StreamCandidate.Kind.VIDEO_ONLY
                },
                container = container,
                codec = Regex("""codecs="([^".]+)""").find(mime)?.groupValues?.get(1),
                width = f["width"]?.jsonPrimitive?.intOrNull ?: 0,
                height = f["height"]?.jsonPrimitive?.intOrNull ?: 0,
                fps = f["fps"]?.jsonPrimitive?.intOrNull ?: 0,
                bitrate = f["bitrate"]?.jsonPrimitive?.longOrNull ?: 0L,
                sizeBytes = f.string("contentLength")?.toLongOrNull() ?: -1L,
                originalAudio = (f["audioTrack"] as? JsonObject)?.get("audioIsDefault")?.jsonPrimitive?.booleanOrNull ?: true,
                drc = f["isDrc"]?.jsonPrimitive?.booleanOrNull ?: false
            )
        }

        private fun JsonObject.string(key: String): String? = (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
    }
}
