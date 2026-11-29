package com.kidstv.core.data.repository

import com.kidstv.core.common.di.ApplicationScope
import com.kidstv.core.data.recommend.Recommender
import com.kidstv.core.model.ParentInsights
import com.kidstv.core.model.ScoredVideo
import com.kidstv.core.model.TasteProfile
import com.kidstv.core.model.VideoStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/** The child's home order (on-device recommender) and what parents see about the child's taste. */
@Singleton
class CatalogInsights @Inject constructor(
    videos: VideoRepository,
    watch: WatchRepository,
    @ApplicationScope scope: CoroutineScope,
) {
    val stats: StateFlow<Map<Long, VideoStats>> = watch.stats.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    val recommended: StateFlow<List<ScoredVideo>> = combine(videos.videos, stats) { list, st -> Recommender.rank(list, st) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val tasteProfile: Flow<TasteProfile> = combine(videos.videos, stats) { list, st -> Recommender.buildProfile(list, st) }

    val insights: Flow<ParentInsights> = combine(videos.videos, stats, recommended) { list, st, rec ->
        val byId = list.associateBy { it.id }
        val withStats = st.values.mapNotNull { s -> byId[s.videoId]?.let { it to s } }
        ParentInsights(
            liked = withStats.filter { it.second.rating > 0 }.sortedByDescending { it.second.ratedAt }.map { it.first },
            disliked = withStats.filter { it.second.rating < 0 }.sortedByDescending { it.second.ratedAt }.map { it.first },
            mostWatched = withStats.filter { it.second.totalWatchMs > 0 }.sortedByDescending { it.second.totalWatchMs }.take(10),
            oftenSkipped = withStats.filter { it.second.playCount >= 2 && it.second.skipCount * 2 >= it.second.playCount }
                .sortedByDescending { it.second.skipCount }.take(10),
            topRecommended = rec.filter { (st[it.video.id]?.rating ?: 0) >= 0 }.take(8),
            interests = Recommender.buildProfile(list, st).topInterests(),
            totalWatchMs = withStats.sumOf { it.second.totalWatchMs },
            totalPlays = withStats.sumOf { it.second.playCount },
        )
    }

    val recommendedVideos = recommended.map { list -> list.map { it.video } }
}
