package com.kidstv.core.data.repository

import com.kidstv.core.database.HistoryDao
import com.kidstv.core.database.StatsDao
import com.kidstv.core.database.VideoDao
import com.kidstv.core.database.WatchHistoryEntity
import com.kidstv.core.database.asEntity
import com.kidstv.core.database.asModel
import com.kidstv.core.model.HistoryItem
import com.kidstv.core.model.VideoStats
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Watch history and what the child liked, finished or skipped. It stays on the device, except likes
 * when the parents copy the library to their TV (Parents › Copy library to the TV).
 */
@Singleton
class WatchRepository @Inject constructor(
    private val historyDao: HistoryDao,
    private val statsDao: StatsDao,
    private val videoDao: VideoDao
) {
    val history: Flow<List<HistoryItem>> = historyDao.observeRecent().map { list -> list.map { it.asModel() } }

    val stats: Flow<Map<Long, VideoStats>> = statsDao.observeAll().map { list -> list.associate { it.videoId to it.asModel() } }

    suspend fun recordProgress(videoId: Long, positionMs: Long, durationMs: Long) {
        val existing = historyDao.getForVideo(videoId)
        historyDao.upsert(
            WatchHistoryEntity(
                id = existing?.id ?: 0L,
                videoId = videoId,
                watchedAt = System.currentTimeMillis(),
                lastPositionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs.coerceAtLeast(existing?.durationMs ?: 0L)
            )
        )
    }

    suspend fun clearHistory() = historyDao.clearAll()

    /** Like (1) / dislike (-1). Pressing the same button again clears it (0). Returns the new rating. */
    suspend fun toggleRating(videoId: Long, rating: Int): Int {
        val current = statsDao.get(videoId)?.asModel() ?: VideoStats(videoId = videoId)
        val newRating = if (current.rating == rating) 0 else rating.coerceIn(-1, 1)
        statsDao.upsert(current.copy(rating = newRating, ratedAt = System.currentTimeMillis()).asEntity())
        return newRating
    }

    /** Video id → like (1) / dislike (-1), for the videos the child rated. */
    suspend fun ratings(): Map<Long, Int> = statsDao.getAllOnce().filter { it.rating != 0 }.associate { it.videoId to it.rating }

    /** Sets a like/dislike as is (copying a library), keeping the video's other stats. */
    suspend fun setRating(videoId: Long, rating: Int) {
        val current = statsDao.get(videoId)?.asModel() ?: VideoStats(videoId = videoId)
        statsDao.upsert(current.copy(rating = rating.coerceIn(-1, 1), ratedAt = System.currentTimeMillis()).asEntity())
    }

    /** One viewing "session": how long the child watched, whether they finished or skipped it. */
    suspend fun recordSession(videoId: Long, watchedMs: Long, completed: Boolean, skipped: Boolean) {
        if (videoDao.getById(videoId) == null) return
        val current = statsDao.get(videoId)?.asModel() ?: VideoStats(videoId = videoId)
        statsDao.upsert(
            current.copy(
                playCount = current.playCount + 1,
                completedCount = current.completedCount + if (completed) 1 else 0,
                skipCount = current.skipCount + if (skipped) 1 else 0,
                totalWatchMs = current.totalWatchMs + watchedMs.coerceAtLeast(0L),
                lastPlayedAt = System.currentTimeMillis()
            ).asEntity()
        )
    }

    suspend fun clearStats() = statsDao.clearAll()
}
