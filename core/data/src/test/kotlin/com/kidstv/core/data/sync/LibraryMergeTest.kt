package com.kidstv.core.data.sync

import com.kidstv.core.model.Channel
import com.kidstv.core.model.ChannelWithVideos
import com.kidstv.core.model.DownloadStatus
import com.kidstv.core.model.ParentalSettings
import com.kidstv.core.model.Video
import com.kidstv.core.model.VideoSourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryMergeTest {

    private fun yt(id: Long, ytId: String, title: String = "Vídeo $id", createdAt: Long = id) = Video(
        id = id,
        title = title,
        channelOrAuthor = "Canal",
        sourceType = VideoSourceType.YOUTUBE,
        youtubeId = ytId,
        thumbnailPathOrUrl = "https://i.ytimg.com/vi/$ytId/hq.jpg",
        durationMs = 60_000L,
        createdAt = createdAt
    )

    private fun local(id: Long) = Video(id = id, title = "Arquivo $id", sourceType = VideoSourceType.LOCAL_FILE, localFilePath = "/data/v$id.mp4", createdAt = id)

    private fun channel(id: Long, name: String, number: Int, videos: List<Video>, icon: String = "tv") =
        ChannelWithVideos(Channel(id = id, name = name, channelNumber = number, iconKey = icon), videos)

    private val a = "aaaaaaaaaaa"
    private val b = "bbbbbbbbbbb"
    private val c = "ccccccccccc"
    private val d = "ddddddddddd"

    private fun sv(ytId: String, rating: Int = 0, downloaded: Boolean = false) =
        SyncVideo(youtubeId = ytId, title = "T $ytId", thumbnailUrl = "https://x/$ytId.jpg", rating = rating, downloaded = downloaded)

    // ---- export (phone) ---------------------------------------------------------------------

    @Test
    fun `export keeps only YouTube videos, in catalog order, and drops local files from channels`() {
        val va = yt(1, a, createdAt = 20)
        val vb = yt(2, b, createdAt = 10)
        val file = local(3)
        val snap = LibraryMerge.export(
            videos = listOf(va, vb, file),
            channels = listOf(channel(9, "Desenhos", 4, listOf(file, va, vb))),
            ratings = mapOf(1L to 1, 2L to -1),
            includeLikes = true,
            settings = null,
            sourceDevice = "Galaxy A23",
            now = 99
        )
        assertEquals(listOf(b, a), snap.videos.map { it.youtubeId })
        assertEquals(listOf(a, b), snap.channels.single().youtubeIds)
        assertEquals(4, snap.channels.single().number)
        assertEquals(mapOf(a to 1, b to -1), snap.videos.associate { it.youtubeId to it.rating })
        assertEquals("Galaxy A23", snap.sourceDevice)
        assertEquals(1, LibraryMerge.localOnlyCount(listOf(va, vb, file)))
    }

    @Test
    fun `export sends a YouTube thumbnail for downloaded videos and no likes when not asked`() {
        val downloaded = yt(1, a).copy(
            downloadStatus = DownloadStatus.DONE,
            localFilePath = "/data/a.mp4",
            thumbnailPathOrUrl = "/data/thumbs/a.jpg"
        )
        val snap = LibraryMerge.export(listOf(downloaded), emptyList(), mapOf(1L to 1), includeLikes = false, settings = null, sourceDevice = "", now = 0)
        val v = snap.videos.single()
        assertTrue(v.downloaded)
        assertEquals("https://img.youtube.com/vi/$a/hqdefault.jpg", v.thumbnailUrl)
        assertEquals(0, v.rating)
    }

    // ---- plan (TV) --------------------------------------------------------------------------

    @Test
    fun `videos match by YouTube id, duplicates and invalid ids are dropped`() {
        val snap = LibrarySnapshot(videos = listOf(sv(a), sv(b), sv(a), SyncVideo(youtubeId = "nope", title = "x")))
        val plan = LibraryMerge.plan(snap, SyncOptions(), tvVideos = listOf(yt(7, b)), tvChannels = emptyList(), tvRatings = emptyMap())
        assertEquals(listOf(a), plan.newVideos.map { it.youtubeId })
        assertEquals(mapOf(b to 7L), plan.existingVideos)
        assertEquals(1, plan.skippedInvalid)
    }

    @Test
    fun `incoming metadata is cleaned`() {
        val snap = LibrarySnapshot(
            videos = listOf(SyncVideo(youtubeId = a, title = "   ", thumbnailUrl = "file:///etc/passwd", durationMs = -5, rating = 9))
        )
        val v = LibraryMerge.plan(snap, SyncOptions(), emptyList(), emptyList(), emptyMap()).newVideos.single()
        assertEquals("Vídeo YouTube ($a)", v.title)
        assertEquals("https://img.youtube.com/vi/$a/hqdefault.jpg", v.thumbnailUrl)
        assertEquals(0L, v.durationMs)
        assertEquals(1, v.rating)
    }

    @Test
    fun `channels merge by name ignoring case and spaces, appending only missing videos in order`() {
        val tvChannel = channel(5, "Desenhos", 1, listOf(yt(7, b)))
        val snap = LibrarySnapshot(
            videos = listOf(sv(a), sv(b), sv(c)),
            channels = listOf(SyncChannel(name = "  desenhos ", number = 3, youtubeIds = listOf(c, b, a)))
        )
        val plan = LibraryMerge.plan(snap, SyncOptions(), listOf(yt(7, b)), listOf(tvChannel), emptyMap())
        assertTrue(plan.newChannels.isEmpty())
        assertEquals(listOf(ChannelAppend(5, "Desenhos", listOf(c, a))), plan.channelAppends)

        // Copying again: the channel already has everything, so there is nothing to report.
        val full = channel(5, "Desenhos", 1, listOf(yt(7, b), yt(8, c), yt(9, a)))
        val again = LibraryMerge.plan(snap, SyncOptions(), listOf(yt(7, b), yt(8, c), yt(9, a)), listOf(full), emptyMap())
        assertTrue(again.channelAppends.isEmpty())
        assertTrue(again.newVideos.isEmpty())
    }

    @Test
    fun `new channels keep their number unless the TV already uses it`() {
        val snap = LibrarySnapshot(
            videos = listOf(sv(a), sv(b)),
            channels = listOf(
                SyncChannel(name = "Música", number = 1, iconKey = "music", youtubeIds = listOf(a)),
                SyncChannel(name = "Animais", number = 2, iconKey = "unknown", youtubeIds = listOf(b, d)),
                SyncChannel(name = "ANIMAIS", number = 6, youtubeIds = listOf(a))
            )
        )
        val tv = listOf(channel(5, "Desenhos", 1, emptyList()))
        val plan = LibraryMerge.plan(snap, SyncOptions(), emptyList(), tv, emptyMap())
        val (musica, animais) = plan.newChannels
        assertNull(musica.number)
        assertEquals("music", musica.iconKey)
        assertEquals(2, animais.number)
        assertEquals("tv", animais.iconKey)
        // d is neither in the snapshot nor on the TV; the duplicate "ANIMAIS" folds into the first.
        assertEquals(listOf(b, a), animais.youtubeIds)
        assertEquals(2, plan.newChannels.size)
    }

    @Test
    fun `likes fill in only where the TV has no rating, and only when asked`() {
        val snap = LibrarySnapshot(videos = listOf(sv(a, rating = 1), sv(b, rating = -1), sv(c, rating = 1)))
        val tvVideos = listOf(yt(7, a), yt(8, b))
        val plan = LibraryMerge.plan(snap, SyncOptions(likes = true), tvVideos, emptyList(), tvRatings = mapOf(7L to -1))
        assertEquals(mapOf(b to -1, c to 1), plan.ratings)

        val noLikes = LibraryMerge.plan(snap, SyncOptions(likes = false), tvVideos, emptyList(), mapOf(7L to -1))
        assertTrue(noLikes.ratings.isEmpty())
    }

    @Test
    fun `downloads are queued only on request and never for videos the TV already has offline`() {
        val snap = LibrarySnapshot(videos = listOf(sv(a, downloaded = true), sv(b, downloaded = true), sv(c, downloaded = true), sv(d)))
        val tvVideos = listOf(
            yt(7, a).copy(downloadStatus = DownloadStatus.DONE, localFilePath = "/x"),
            yt(8, b).copy(downloadStatus = DownloadStatus.QUEUED)
        )
        assertTrue(LibraryMerge.plan(snap, SyncOptions(downloads = false), tvVideos, emptyList(), emptyMap()).downloads.isEmpty())
        assertEquals(listOf(c), LibraryMerge.plan(snap, SyncOptions(downloads = true), tvVideos, emptyList(), emptyMap()).downloads)
    }

    @Test
    fun `settings apply only when asked, clamped, and only with a PBKDF2 PIN`() {
        val settings = SyncSettings(
            storageQuotaMb = 10,
            mobileDataMaxHeight = 4320,
            pin = SyncPin("sha256", "salt", "hash")
        )
        val snap = LibrarySnapshot(settings = settings)
        assertNull(LibraryMerge.plan(snap, SyncOptions(settings = false), emptyList(), emptyList(), emptyMap()).settings)

        val applied = LibraryMerge.plan(snap, SyncOptions(settings = true), emptyList(), emptyList(), emptyMap()).settings!!
        assertEquals(ParentalSettings.MIN_QUOTA_MB, applied.storageQuotaMb)
        assertEquals(1080, applied.mobileDataMaxHeight)
        assertNull(applied.pin)

        val pbkdf2 = SyncPin(LibraryMerge.PBKDF2, "c2FsdA==", "aGFzaA==")
        val withPin = LibraryMerge.plan(LibrarySnapshot(settings = SyncSettings(pin = pbkdf2)), SyncOptions(settings = true), emptyList(), emptyList(), emptyMap())
        assertEquals(pbkdf2, withPin.settings!!.pin)
    }

    // ---- wire format ------------------------------------------------------------------------

    @Test
    fun `request survives the wire and ignores fields from newer versions`() {
        val request = SyncRequest(SyncOptions(likes = false, downloads = true), LibrarySnapshot(sourceDevice = "A23", videos = listOf(sv(a, rating = 1))))
        assertEquals(request, SyncJson.decodeRequest(SyncJson.encodeRequest(request)))

        val newer = """{"snapshot":{"format":1,"videos":[{"youtubeId":"$a","title":"x","stars":5}],"future":true},"options":{}}"""
        assertEquals(a, SyncJson.decodeRequest(newer).snapshot.videos.single().youtubeId)
    }

    @Test
    fun `an incompatible newer format is refused with a message for the parents`() {
        val raw = """{"snapshot":{"format":${LibrarySnapshot.FORMAT + 1}}}"""
        val error = runCatching { SyncJson.decodeRequest(raw) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(error!!.message!!.contains("Atualize"))
        assertFalse(SyncJson.decodeSummary(SyncJson.encodeSummary(SyncSummary(pinApplied = false))).pinApplied)
    }
}
