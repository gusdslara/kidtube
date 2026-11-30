package com.kidstv.core.youtube.internal.sabr

import java.io.IOException
import java.util.Base64
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** What a WEB player response gives SABR. */
internal data class WebPlayerAnswer(
    val streamingUrl: String,
    val ustreamerConfig: ByteArray,
    val formats: List<WebFormat>,
    val expiresInSeconds: Long,
    val title: String
) {
    override fun equals(other: Any?) = this === other

    override fun hashCode() = streamingUrl.hashCode()
}

/** One adaptive format of the WEB player response. */
internal data class WebFormat(
    val itag: Int,
    val lastModified: Long,
    val xtags: String?,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrate: Long,
    val contentLength: Long,
    val approxDurationMs: Long,
    val audioTrackId: String?,
    val originalAudio: Boolean,
    val drc: Boolean
) {
    val isAudio: Boolean get() = mimeType.startsWith("audio/")
    val codec: String? get() = Regex("""codecs="([^".]+)""").find(mimeType)?.groupValues?.get(1)
    val isMp4: Boolean get() = mimeType.startsWith("video/mp4") || mimeType.startsWith("audio/mp4")

    fun toSabr() = SabrFormat(FormatId(itag, lastModified, xtags), isAudio, contentLength, approxDurationMs, minOf(width, height).takeIf { it > 0 } ?: height, audioTrackId)
}

/** Reads YouTube player responses (the JSON the watch page's player was given). */
internal object PlayerResponse {
    private val json = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(text: String): WebPlayerAnswer = parse(json.parseToJsonElement(text) as JsonObject)

    /** Maps a player response; throws with YouTube's reason when it is not playable over SABR. */
    fun parse(response: JsonObject): WebPlayerAnswer {
        val playability = response["playabilityStatus"] as? JsonObject
        val status = playability?.string("status")
        if (status != "OK") throw IOException("player response: $status ${playability?.string("reason").orEmpty()}".trim())
        val data = response["streamingData"] as? JsonObject ?: throw IOException("player response: no streamingData")
        val url = data.string("serverAbrStreamingUrl") ?: throw IOException("player response: no SABR URL")
        val config = (response["playerConfig"] as? JsonObject)?.obj("mediaCommonConfig")?.obj("mediaUstreamerRequestConfig")
            ?.string("videoPlaybackUstreamerConfig") ?: throw IOException("player response: no ustreamer config")
        val formats = (data["adaptiveFormats"] as? JsonArray).orEmpty().mapNotNull { el ->
            val f = el as? JsonObject ?: return@mapNotNull null
            WebFormat(
                itag = f.int("itag") ?: return@mapNotNull null,
                lastModified = f.string("lastModified")?.toLongOrNull() ?: 0L,
                xtags = f.string("xtags"),
                mimeType = f.string("mimeType").orEmpty(),
                width = f.int("width") ?: 0,
                height = f.int("height") ?: 0,
                fps = f.int("fps") ?: 0,
                bitrate = f.string("bitrate")?.toLongOrNull() ?: f.int("bitrate")?.toLong() ?: 0L,
                contentLength = f.string("contentLength")?.toLongOrNull() ?: -1L,
                approxDurationMs = f.string("approxDurationMs")?.toLongOrNull() ?: 0L,
                audioTrackId = f.obj("audioTrack")?.string("id"),
                originalAudio = (f.obj("audioTrack")?.get("audioIsDefault") as? JsonPrimitive)?.booleanOrNull ?: true,
                drc = (f["isDrc"] as? JsonPrimitive)?.booleanOrNull ?: false
            )
        }
        return WebPlayerAnswer(
            streamingUrl = url,
            ustreamerConfig = base64ToBytes(config),
            formats = formats,
            expiresInSeconds = data.string("expiresInSeconds")?.toLongOrNull() ?: 21_540L,
            title = (response["videoDetails"] as? JsonObject)?.string("title").orEmpty()
        )
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toIntOrNull() }
    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    /** Base64 (standard or URL-safe, padded or not) -> bytes. */
    fun base64ToBytes(base64: String): ByteArray {
        val normalized = base64.replace('-', '+').replace('_', '/').replace('.', '=').trimEnd('=')
        return Base64.getDecoder().decode(normalized.padEnd((normalized.length + 3) / 4 * 4, '='))
    }
}
