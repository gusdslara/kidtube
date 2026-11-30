package com.kidstv.core.data.sync

import com.kidstv.core.data.repository.ChannelRepository
import com.kidstv.core.data.repository.KnownYouTubeMetadata
import com.kidstv.core.data.repository.ParentalRepository
import com.kidstv.core.data.repository.VideoRepository
import com.kidstv.core.data.repository.WatchRepository
import com.kidstv.core.model.AddedFrom
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the phone is about to send, shown before copying. */
data class LibraryPreview(val videos: Int, val channels: Int, val likes: Int, val downloaded: Int, val stayBehind: Int)

/** Builds the snapshot on the phone and applies it on the TV ([LibraryMerge] holds the rules). */
@Singleton
class LibrarySync @Inject constructor(
    private val videos: VideoRepository,
    private val channels: ChannelRepository,
    private val watch: WatchRepository,
    private val parental: ParentalRepository
) {
    private val importLock = Mutex()

    suspend fun preview(): LibraryPreview {
        val all = videos.getAll()
        val snapshot = LibraryMerge.export(all, channels.getAll(), watch.ratings(), includeLikes = true, settings = null, sourceDevice = "", now = 0L)
        return LibraryPreview(
            videos = snapshot.videos.size,
            channels = snapshot.channels.size,
            likes = snapshot.videos.count { it.rating != 0 },
            downloaded = snapshot.videos.count { it.downloaded },
            stayBehind = LibraryMerge.localOnlyCount(all)
        )
    }

    suspend fun export(options: SyncOptions, sourceDevice: String): LibrarySnapshot {
        val settings = if (options.settings) {
            val current = parental.current()
            SyncSettings(
                storageQuotaMb = current.storageQuotaMb,
                mobileDataMaxHeight = current.mobileDataMaxHeight,
                pin = parental.pinForSync()
            )
        } else {
            null
        }
        return LibraryMerge.export(
            videos = videos.getAll(),
            channels = channels.getAll(),
            ratings = if (options.likes) watch.ratings() else emptyMap(),
            includeLikes = options.likes,
            settings = settings,
            sourceDevice = sourceDevice,
            now = System.currentTimeMillis()
        )
    }

    /** Merges a phone's library into this device. One import at a time. */
    suspend fun import(request: SyncRequest): SyncSummary = importLock.withLock {
        val plan = LibraryMerge.plan(
            snapshot = request.snapshot,
            options = request.options,
            tvVideos = videos.getAll(),
            tvChannels = channels.getAll(),
            tvRatings = watch.ratings()
        )
        apply(plan)
    }

    private suspend fun apply(plan: ImportPlan): SyncSummary {
        val ids = HashMap(plan.existingVideos)
        var added = 0
        plan.newVideos.forEach { v ->
            videos.addYouTube(
                rawUrl = v.youtubeId,
                addedFrom = AddedFrom.TV_PHONE_SYNC,
                known = KnownYouTubeMetadata(v.title, v.channel, v.thumbnailUrl, v.durationMs)
            ).onSuccess {
                ids[v.youtubeId] = it.id
                added++
            }
        }

        var created = 0
        plan.newChannels.forEach { ch ->
            val channelId = channels.create(ch.name, ch.description, ch.number, ch.iconKey) ?: return@forEach
            created++
            ch.youtubeIds.forEach { yt -> ids[yt]?.let { channels.addVideo(channelId, it) } }
        }
        plan.channelAppends.forEach { ap ->
            ap.youtubeIds.forEach { yt -> ids[yt]?.let { channels.addVideo(ap.channelId, it) } }
        }

        var rated = 0
        plan.ratings.forEach { (yt, rating) ->
            ids[yt]?.let {
                watch.setRating(it, rating)
                rated++
            }
        }

        var queued = 0
        plan.downloads.forEach { yt ->
            ids[yt]?.let {
                videos.download(it)
                queued++
            }
        }

        var pinApplied = false
        plan.settings?.let { s ->
            s.storageQuotaMb?.let { parental.setStorageQuotaMb(it) }
            s.mobileDataMaxHeight?.let { parental.setMobileDataMaxHeight(it) }
            s.pin?.let { pinApplied = parental.setPinFromSync(it) }
        }

        return SyncSummary(
            sourceDevice = plan.sourceDevice,
            videosAdded = added,
            videosAlreadyOnTv = plan.existingVideos.size,
            channelsCreated = created,
            channelsMerged = plan.channelAppends.size,
            ratingsApplied = rated,
            downloadsQueued = queued,
            settingsApplied = plan.settings != null,
            pinApplied = pinApplied,
            skippedInvalid = plan.skippedInvalid
        )
    }
}
