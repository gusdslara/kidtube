package com.kidstv.app.data.recommend

import com.kidstv.app.data.db.VideoEntity
import com.kidstv.app.data.db.VideoSourceType
import com.kidstv.app.data.db.VideoStatsEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommenderTest {

    private val now = 1_000_000_000_000L
    private val old = now - 30L * 24 * 3600 * 1000

    private fun video(id: Long, title: String, channel: String) = VideoEntity(
        id = id, title = title, channelOrAuthor = channel,
        sourceType = VideoSourceType.YOUTUBE, youtubeId = "x$id", createdAt = old
    )

    private val dinoA = video(1, "Dinossauros gigantes", "Canal Dino")
    private val dinoB = video(2, "Os dinossauros e o vulcão", "Canal Dino")
    private val carA = video(3, "Carros de corrida", "Canal Carro")
    private val carB = video(4, "Carros de bombeiro", "Canal Carro")
    private val all = listOf(dinoA, dinoB, carA, carB)

    @Test
    fun tokenizeRemovesAccentsAndStopwords() {
        assertEquals(listOf("cancao", "galinha"), Recommender.tokenize("Canção da Galinha oficial"))
    }

    @Test
    fun likedThemeRanksSimilarUnseenVideoAboveDislikedTheme() {
        val stats = mapOf(
            1L to VideoStatsEntity(videoId = 1, rating = 1, playCount = 2, completedCount = 2, lastPlayedAt = old),
            3L to VideoStatsEntity(videoId = 3, rating = -1, playCount = 2, skipCount = 2, lastPlayedAt = old)
        )
        val ranked = Recommender.rank(all, stats, now).map { it.video.id }
        assertTrue("dino B (parecido com o curtido) antes de carro B", ranked.indexOf(2L) < ranked.indexOf(4L))
        assertEquals("o vídeo com 'não gostei' fica por último", 3L, ranked.last())
    }

    @Test
    fun recentlyWatchedVideoDropsToAvoidRepetition() {
        val statsOld = mapOf(1L to VideoStatsEntity(videoId = 1, playCount = 1, completedCount = 1, lastPlayedAt = old))
        val statsNow = mapOf(1L to VideoStatsEntity(videoId = 1, playCount = 1, completedCount = 1, lastPlayedAt = now - 60_000))
        val before = Recommender.rank(all, statsOld, now).first { it.video.id == 1L }.score
        val after = Recommender.rank(all, statsNow, now).first { it.video.id == 1L }.score
        assertTrue(after < before)
    }

    @Test
    fun profileListsLikedChannelAsInterest() {
        val stats = mapOf(1L to VideoStatsEntity(videoId = 1, rating = 1))
        val interests = Recommender.buildProfile(all, stats).topInterests()
        assertTrue(interests.contains("Canal Dino"))
    }
}
