package com.kidstv.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kidstv.core.data.download.DownloadScheduler
import com.kidstv.core.data.repository.CatalogInsights
import com.kidstv.core.data.repository.ChannelRepository
import com.kidstv.core.data.repository.VideoRepository
import com.kidstv.core.data.repository.WatchRepository
import com.kidstv.core.data.session.UserMessages
import com.kidstv.core.model.ChannelWithVideos
import com.kidstv.core.model.HistoryItem
import com.kidstv.core.model.Rating
import com.kidstv.core.model.Video
import com.kidstv.core.model.VideoStats
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the child sees: the recommended feed, channels, history, likes; plus the app's snackbar. */
@HiltViewModel
class HomeViewModel @Inject constructor(
    videos: VideoRepository,
    channels: ChannelRepository,
    private val watch: WatchRepository,
    private val messages: UserMessages,
    insights: CatalogInsights,
    downloads: DownloadScheduler,
) : ViewModel() {
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val allVideos: StateFlow<List<Video>> = videos.videos.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The catalog in the order the on-device recommender picked. */
    val recommendedVideos: StateFlow<List<Video>> = insights.recommendedVideos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val filteredVideos: StateFlow<List<Video>> = combine(recommendedVideos, _searchQuery) { list, q ->
        val clean = q.trim()
        if (clean.isEmpty()) {
            list
        } else {
            list.filter { it.title.contains(clean, ignoreCase = true) || it.channelOrAuthor?.contains(clean, ignoreCase = true) == true }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlists: StateFlow<List<ChannelWithVideos>> = channels.channels
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val history: StateFlow<List<HistoryItem>> = watch.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val stats: StateFlow<Map<Long, VideoStats>> = insights.stats

    val downloadProgress: StateFlow<Map<Long, Float>> = downloads.progress
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _feedbackMessage = MutableStateFlow<String?>(null)

    /** The message the snackbar is showing now (cleared by [clearFeedback]). */
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    init {
        viewModelScope.launch { messages.messages.collect { _feedbackMessage.value = it } }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    fun showFeedback(message: String) = messages.show(message)

    fun rateVideo(videoId: Long, rating: Int) {
        viewModelScope.launch {
            when (watch.toggleRating(videoId, rating)) {
                Rating.LIKE -> messages.show("Você gostou deste vídeo!")
                Rating.DISLIKE -> messages.show("Ok, vamos mostrar menos vídeos assim.")
            }
        }
    }
}
