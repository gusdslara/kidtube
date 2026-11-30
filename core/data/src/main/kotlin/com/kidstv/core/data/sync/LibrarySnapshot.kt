package com.kidstv.core.data.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The child's library as one device sends it to another over the local network ("Copy to the TV").
 * Only YouTube videos travel: downloaded files and videos stored on the device stay where they are,
 * and the receiving TV streams the videos or downloads its own copies.
 */
@Serializable
data class LibrarySnapshot(
    val format: Int = FORMAT,
    val exportedAt: Long = 0L,
    /** Shown on the TV ("Copied from Galaxy A23"). */
    val sourceDevice: String = "",
    val videos: List<SyncVideo> = emptyList(),
    val channels: List<SyncChannel> = emptyList(),
    /** Present only when the parents chose to copy their settings. */
    val settings: SyncSettings? = null
) {
    companion object {
        /** Bump only for changes older receivers cannot read; new optional fields keep the same format. */
        const val FORMAT = 1
    }
}

@Serializable
data class SyncVideo(
    val youtubeId: String,
    val title: String,
    val channel: String? = null,
    val thumbnailUrl: String? = null,
    val durationMs: Long = 0L,
    /** 1 = liked, -1 = disliked, 0 = not rated (always 0 when likes are not copied). */
    val rating: Int = 0,
    /** Downloaded on the sending device: the TV may download its own copy if the parents ask. */
    val downloaded: Boolean = false
)

/** A numbered channel (playlist) with its programme, in order, as YouTube ids. */
@Serializable
data class SyncChannel(
    val name: String,
    val description: String = "",
    val number: Int = 0,
    val iconKey: String = "tv",
    val youtubeIds: List<String> = emptyList()
)

@Serializable
data class SyncSettings(
    val storageQuotaMb: Int? = null,
    val mobileDataMaxHeight: Int? = null,
    /** The parents' PIN as its PBKDF2 hash (the PIN itself never leaves the phone). */
    val pin: SyncPin? = null
)

@Serializable
data class SyncPin(
    @SerialName("algorithm") val algorithm: String,
    val salt: String,
    val hash: String
)

/** What the parents chose to copy. Videos and channels are always copied. */
@Serializable
data class SyncOptions(
    val likes: Boolean = true,
    val settings: Boolean = false,
    /** Download on the TV the videos that are downloaded on the phone. */
    val downloads: Boolean = false
)

/** The request body of `POST /api/sync/import`. */
@Serializable
data class SyncRequest(val options: SyncOptions = SyncOptions(), val snapshot: LibrarySnapshot)

/** What the TV did with the library; shown on both screens. */
@Serializable
data class SyncSummary(
    val sourceDevice: String = "",
    val videosAdded: Int = 0,
    val videosAlreadyOnTv: Int = 0,
    val channelsCreated: Int = 0,
    val channelsMerged: Int = 0,
    val ratingsApplied: Int = 0,
    val downloadsQueued: Int = 0,
    val settingsApplied: Boolean = false,
    val pinApplied: Boolean = false,
    val skippedInvalid: Int = 0
) {
    val totalVideos: Int get() = videosAdded + videosAlreadyOnTv
}

object SyncJson {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    fun encodeRequest(request: SyncRequest): String = json.encodeToString(SyncRequest.serializer(), request)

    /** Fails with a message for the parents when the sender is a newer, incompatible KidTube. */
    fun decodeRequest(raw: String): SyncRequest {
        val request = json.decodeFromString(SyncRequest.serializer(), raw)
        require(request.snapshot.format <= LibrarySnapshot.FORMAT) {
            "Atualize o KidTube da TV para copiar a biblioteca deste celular."
        }
        return request
    }

    fun encodeSummary(summary: SyncSummary): String = json.encodeToString(SyncSummary.serializer(), summary)

    fun decodeSummary(raw: String): SyncSummary = json.decodeFromString(SyncSummary.serializer(), raw)
}
