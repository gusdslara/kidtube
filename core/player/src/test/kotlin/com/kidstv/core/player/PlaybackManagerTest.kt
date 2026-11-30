package com.kidstv.core.player

import com.kidstv.core.data.repository.CatalogInsights
import com.kidstv.core.data.repository.ChannelRepository
import com.kidstv.core.data.repository.VideoRepository
import com.kidstv.core.data.repository.WatchRepository
import com.kidstv.core.data.session.UserMessages
import com.kidstv.core.model.Channel
import com.kidstv.core.model.ChannelWithVideos
import com.kidstv.core.model.Video
import com.kidstv.core.model.VideoSourceType
import com.kidstv.core.model.VideoStats
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class PlaybackManagerTest {
    private fun video(id: Long) = Video(id = id, title = "v$id", sourceType = VideoSourceType.YOUTUBE, youtubeId = "yt%09d".format(id))

    private val videos = (1L..3L).map(::video)
    private val stats = MutableStateFlow<Map<Long, VideoStats>>(emptyMap())
    private val player = mockk<KidPlayer>(relaxed = true) {
        every { state } returns MutableStateFlow(PlayerState())
        every { ended } returns MutableSharedFlow()
    }
    private val channels = mockk<ChannelRepository>(relaxed = true)
    private val insights = mockk<CatalogInsights>(relaxed = true) {
        every { stats } returns this@PlaybackManagerTest.stats
        every { recommended } returns MutableStateFlow(emptyList())
    }
    private val videoRepo = mockk<VideoRepository>(relaxed = true) { every { this@mockk.videos } returns flowOf(this@PlaybackManagerTest.videos) }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun manager(scope: kotlinx.coroutines.CoroutineScope, channelList: List<ChannelWithVideos> = emptyList()): PlaybackManager {
        every { channels.channels } returns flowOf(channelList)
        return PlaybackManager(
            player = player,
            channels = channels,
            watch = mockk<WatchRepository>(relaxed = true),
            videos = videoRepo,
            insights = insights,
            router = { _, _ -> PlaybackRouter.Route.Local },
            messages = UserMessages(),
            appScope = scope
        )
    }

    @Test
    fun tuningAChannelResumesWhereTheChildStopped() = runTest(UnconfinedTestDispatcher()) {
        val channel = ChannelWithVideos(Channel(id = 9, name = "Manhã", lastVideoId = 2, lastPositionMs = 42_000), videos)
        val manager = manager(backgroundScope, listOf(channel))
        manager.tune(channel)
        assertEquals(2L, manager.nowPlaying.value?.video?.id)
        assertEquals(9L, manager.nowPlaying.value?.channelId)
        verify { player.load(2L, PlayableSource.YouTube("yt000000002"), 42_000L) }
        coVerify { channels.savePlaybackState(9, 2, 42_000) }
    }

    @Test
    fun channelsPlayInOrderAndWrapAround() = runTest(UnconfinedTestDispatcher()) {
        val channel = ChannelWithVideos(Channel(id = 9, name = "Manhã"), videos)
        val manager = manager(backgroundScope, listOf(channel))
        manager.tune(channel, explicitVideo = videos[2])
        manager.playNext()
        assertEquals(1L, manager.nowPlaying.value?.video?.id)
    }

    @Test
    fun autoplaySkipsDislikedVideosOutsideChannels() = runTest(UnconfinedTestDispatcher()) {
        stats.value = mapOf(2L to VideoStats(videoId = 2, rating = -1))
        val manager = manager(backgroundScope)
        manager.play(videos[0], videos)
        manager.playNext()
        assertEquals(3L, manager.nowPlaying.value?.video?.id)
    }

    @Test
    fun aDeletedVideoClosesThePlayer() = runTest(UnconfinedTestDispatcher()) {
        val catalog = MutableStateFlow(videos)
        every { videoRepo.videos } returns catalog
        val manager = manager(backgroundScope)
        manager.play(videos[0], videos)
        catalog.value = videos.drop(1) // the parents deleted the video being watched
        assertEquals(null, manager.nowPlaying.value)
        verify { player.stop() }
    }
}
