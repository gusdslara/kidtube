package com.kidstv.core.data.sync

import com.kidstv.core.common.YouTubeIds
import com.kidstv.core.model.ChannelIcons
import com.kidstv.core.model.ChannelWithVideos
import com.kidstv.core.model.ParentalSettings
import com.kidstv.core.model.Rating
import com.kidstv.core.model.StreamQuality
import com.kidstv.core.model.Video
import java.util.Locale

/** A channel the TV does not have yet. [number] null = the next free number on the TV. */
data class NewChannel(
    val name: String,
    val description: String,
    val number: Int?,
    val iconKey: String,
    val youtubeIds: List<String>
)

/** Videos to append, in the phone's order, to a channel the TV already has (same name). */
data class ChannelAppend(val channelId: Long, val name: String, val youtubeIds: List<String>)

/** Everything the TV will change, decided before touching the database. */
data class ImportPlan(
    val sourceDevice: String,
    /** Videos the TV does not have, in the phone's order. */
    val newVideos: List<SyncVideo>,
    /** YouTube id → TV video id, for videos the TV already has. */
    val existingVideos: Map<String, Long>,
    val newChannels: List<NewChannel>,
    val channelAppends: List<ChannelAppend>,
    /** YouTube id → rating to save on the TV. */
    val ratings: Map<String, Int>,
    /** YouTube ids the TV should download. */
    val downloads: List<String>,
    val settings: SyncSettings?,
    val skippedInvalid: Int
)

/**
 * The pure rules of "Copy the library to the TV": what the phone sends and how the TV merges it.
 * The TV never loses anything: videos are matched by YouTube id and channels by name, the TV's own
 * likes and download states win, and nothing on the TV is deleted or reordered.
 */
object LibraryMerge {
    const val MAX_VIDEOS = 5_000
    const val MAX_CHANNELS = 200
    private const val MAX_TITLE = 300
    private const val MAX_NAME = 80
    private val YOUTUBE_ID = Regex("^[A-Za-z0-9_-]{11}$")

    // ---- Phone side ------------------------------------------------------------------------

    /**
     * The phone's library as a snapshot. Videos stored on the phone (not from YouTube) are left
     * out, also from the channels; downloaded YouTube videos travel as links with a thumbnail URL.
     */
    fun export(
        videos: List<Video>,
        channels: List<ChannelWithVideos>,
        ratings: Map<Long, Int>,
        includeLikes: Boolean,
        settings: SyncSettings?,
        sourceDevice: String,
        now: Long
    ): LibrarySnapshot {
        val seen = HashSet<String>()
        val syncVideos = videos.sortedBy { it.createdAt }.mapNotNull { v ->
            val id = v.youtubeId?.takeIf { v.isYouTube && it.matches(YOUTUBE_ID) } ?: return@mapNotNull null
            if (!seen.add(id)) return@mapNotNull null
            SyncVideo(
                youtubeId = id,
                title = v.title,
                channel = v.channelOrAuthor,
                // A downloaded video's thumbnail is a file on the phone: send the YouTube one.
                thumbnailUrl = v.thumbnailPathOrUrl?.takeIf { it.startsWith("https://") } ?: YouTubeIds.thumbnailUrl(id),
                durationMs = v.durationMs.coerceAtLeast(0L),
                rating = if (includeLikes) ratings[v.id]?.coerceIn(Rating.DISLIKE, Rating.LIKE) ?: Rating.NONE else Rating.NONE,
                downloaded = v.isDownloadedYouTube
            )
        }
        val syncChannels = channels.sortedBy { it.channel.channelNumber }.map { cwv ->
            SyncChannel(
                name = cwv.channel.name,
                description = cwv.channel.description,
                number = cwv.channel.channelNumber,
                iconKey = cwv.channel.iconKey,
                youtubeIds = cwv.videos.mapNotNull { v -> v.youtubeId?.takeIf { v.isYouTube && it in seen } }.distinct()
            )
        }
        return LibrarySnapshot(
            exportedAt = now,
            sourceDevice = sourceDevice,
            videos = syncVideos,
            channels = syncChannels,
            settings = settings
        )
    }

    /** How many phone videos stay behind (stored on the phone, not YouTube links). */
    fun localOnlyCount(videos: List<Video>): Int = videos.count { !it.isYouTube }

    // ---- TV side ---------------------------------------------------------------------------

    fun plan(
        snapshot: LibrarySnapshot,
        options: SyncOptions,
        tvVideos: List<Video>,
        tvChannels: List<ChannelWithVideos>,
        tvRatings: Map<Long, Int>
    ): ImportPlan {
        var invalid = 0
        // 1. Clean what came over the network; first occurrence of a YouTube id wins.
        val incoming = LinkedHashMap<String, SyncVideo>()
        snapshot.videos.forEach { raw ->
            val clean = sanitize(raw)
            when {
                clean == null -> invalid++
                incoming.size >= MAX_VIDEOS -> invalid++
                else -> incoming.putIfAbsent(clean.youtubeId, clean)
            }
        }

        // 2. Match with the TV's catalog by YouTube id.
        val tvByYoutubeId = tvVideos.filter { it.isYouTube }.associateBy { it.youtubeId!! }
        val existing = LinkedHashMap<String, Long>()
        val newVideos = ArrayList<SyncVideo>()
        incoming.values.forEach { v ->
            val onTv = tvByYoutubeId[v.youtubeId]
            if (onTv != null) existing[v.youtubeId] = onTv.id else newVideos += v
        }

        // 3. Channels: same name (ignoring case and spaces) = same channel.
        val tvChannelByKey = tvChannels.associateBy { channelKey(it.channel.name) }
        val usedNumbers = tvChannels.map { it.channel.channelNumber }.toHashSet()
        val newChannels = LinkedHashMap<String, NewChannel>()
        val appends = LinkedHashMap<Long, ChannelAppend>()
        snapshot.channels.take(MAX_CHANNELS).forEach { raw ->
            val name = raw.name.trim().replace(Regex("\\s+"), " ").take(MAX_NAME)
            if (name.isEmpty()) {
                invalid++
                return@forEach
            }
            val ids = raw.youtubeIds.filter { it in incoming || it in tvByYoutubeId }.distinct()
            val key = channelKey(name)
            val onTv = tvChannelByKey[key]
            if (onTv != null) {
                val already = onTv.videos.mapNotNull { it.youtubeId }.toSet() + appends[onTv.channel.id]?.youtubeIds.orEmpty()
                val missing = ids.filter { it !in already }
                val previous = appends[onTv.channel.id]
                appends[onTv.channel.id] = ChannelAppend(onTv.channel.id, onTv.channel.name, previous?.youtubeIds.orEmpty() + missing)
            } else {
                val previous = newChannels[key]
                if (previous != null) {
                    newChannels[key] = previous.copy(youtubeIds = (previous.youtubeIds + ids).distinct())
                } else {
                    val number = raw.number.takeIf { it > 0 && usedNumbers.add(it) }
                    val icon = raw.iconKey.takeIf { k -> ChannelIcons.OPTIONS.any { it.key == k } } ?: ChannelIcons.DEFAULT_KEY
                    newChannels[key] = NewChannel(name, raw.description.trim().take(MAX_TITLE), number, icon, ids)
                }
            }
        }

        // 4. Likes: the TV's own likes win; the phone fills in the rest.
        val ratings = LinkedHashMap<String, Int>()
        if (options.likes) {
            incoming.values.filter { it.rating == Rating.LIKE || it.rating == Rating.DISLIKE }.forEach { v ->
                val tvId = existing[v.youtubeId]
                val tvRating = tvId?.let { tvRatings[it] } ?: Rating.NONE
                if (tvRating == Rating.NONE) ratings[v.youtubeId] = v.rating
            }
        }

        // 5. Downloads: only on request, never twice.
        val downloads = if (options.downloads) {
            incoming.values.filter { v ->
                v.downloaded && tvByYoutubeId[v.youtubeId]?.let { !it.isDownloadedYouTube && !it.isDownloading } ?: true
            }.map { it.youtubeId }
        } else {
            emptyList()
        }

        return ImportPlan(
            sourceDevice = snapshot.sourceDevice.trim().take(MAX_NAME),
            newVideos = newVideos,
            existingVideos = existing,
            newChannels = newChannels.values.toList(),
            channelAppends = appends.values.filter { it.youtubeIds.isNotEmpty() },
            ratings = ratings,
            downloads = downloads,
            settings = if (options.settings) snapshot.settings?.let(::sanitize) else null,
            skippedInvalid = invalid
        )
    }

    internal fun channelKey(name: String): String = name.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    private fun sanitize(v: SyncVideo): SyncVideo? {
        val id = v.youtubeId.trim().takeIf { it.matches(YOUTUBE_ID) } ?: return null
        return SyncVideo(
            youtubeId = id,
            title = v.title.trim().take(MAX_TITLE).ifEmpty { "Vídeo YouTube ($id)" },
            channel = v.channel?.trim()?.take(MAX_NAME)?.takeIf(String::isNotEmpty),
            thumbnailUrl = v.thumbnailUrl?.takeIf { it.startsWith("https://") } ?: YouTubeIds.thumbnailUrl(id),
            durationMs = v.durationMs.coerceIn(0L, 24L * 3600 * 1000),
            rating = v.rating.coerceIn(Rating.DISLIKE, Rating.LIKE),
            downloaded = v.downloaded
        )
    }

    private fun sanitize(s: SyncSettings): SyncSettings? {
        val clean = SyncSettings(
            storageQuotaMb = s.storageQuotaMb?.coerceIn(ParentalSettings.MIN_QUOTA_MB, ParentalSettings.MAX_QUOTA_MB),
            mobileDataMaxHeight = s.mobileDataMaxHeight?.coerceIn(144, StreamQuality.WIFI_MAX_HEIGHT),
            pin = s.pin?.takeIf { it.algorithm == PBKDF2 && it.salt.isNotBlank() && it.hash.isNotBlank() }
        )
        return clean.takeIf { it.storageQuotaMb != null || it.mobileDataMaxHeight != null || it.pin != null }
    }

    /** Same value as PinHasher.ALGO_PBKDF2; only PBKDF2 hashes are copied. */
    const val PBKDF2 = "pbkdf2-sha256"
}
