package com.kidstv.feature.parents

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.exoplayer.source.MediaSource
import com.kidstv.core.data.session.ParentSession
import com.kidstv.core.model.StreamQuality
import com.kidstv.core.model.YouTubeVideoSummary
import com.kidstv.core.player.MediaSources
import com.kidstv.core.youtube.ResolvedStreams
import com.kidstv.core.youtube.StreamPurpose
import com.kidstv.core.youtube.StreamResolver
import com.kidstv.core.youtube.StreamsRestrictedException
import com.kidstv.core.youtube.YouTubeClient
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class YouTubeSearchUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val results: List<YouTubeVideoSummary> = emptyList(),
    val nextToken: String? = null,
    val error: String? = null,
    val searched: Boolean = false
)

/** Parents-only YouTube search (the child never sees it) and the "Watch" page loader. */
@HiltViewModel
class YouTubeSearchViewModel @Inject constructor(
    private val youtube: YouTubeClient,
    private val resolver: StreamResolver,
    private val sources: MediaSources,
    private val session: ParentSession
) : ViewModel(), YouTubeLoader {
    private val _state = MutableStateFlow(YouTubeSearchUiState())
    val state: StateFlow<YouTubeSearchUiState> = _state.asStateFlow()
    private var job: Job? = null

    fun searchYouTube(query: String) {
        val clean = query.trim().takeIf(String::isNotEmpty) ?: return
        session.touch()
        job?.cancel()
        _state.value = YouTubeSearchUiState(query = clean, isLoading = true, searched = true)
        job = viewModelScope.launch {
            try {
                val page = youtube.search(clean)
                _state.update { it.copy(isLoading = false, results = page.results, nextToken = page.nextToken, error = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, error = "Não foi possível buscar no YouTube. Verifique a internet e tente de novo.") }
            }
        }
    }

    fun loadMoreYouTube() {
        val current = _state.value
        val token = current.nextToken ?: return
        if (current.isLoading || current.isLoadingMore) return
        session.touch()
        _state.value = current.copy(isLoadingMore = true)
        job = viewModelScope.launch {
            try {
                val page = youtube.search(current.query, token)
                _state.update { it.copy(isLoadingMore = false, results = (it.results + page.results).distinctBy { r -> r.videoId }, nextToken = page.nextToken) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(isLoadingMore = false, nextToken = null) }
            }
        }
    }

    fun clear() {
        job?.cancel()
        _state.value = YouTubeSearchUiState()
    }

    override suspend fun watchInfo(videoId: String): YouTubeWatchInfo = coroutineScope {
        val details = async { youtube.details(videoId) }
        val preview = async { runCatching { resolver.resolve(videoId, PREVIEW_HEIGHT) } }
        val playback = async { runCatching { resolver.resolve(videoId, StreamQuality.DOWNLOAD_MAX_HEIGHT, StreamPurpose.PLAYBACK) } }
        val (p, full) = preview.await() to playback.await()
        YouTubeWatchInfo(
            details = details.await(),
            preview = p.getOrNull(),
            playback = full.getOrNull(),
            embedOnly = listOf(p, full).any { it.exceptionOrNull() is StreamsRestrictedException }
        )
    }

    override suspend fun search(query: String): List<YouTubeVideoSummary> = youtube.search(query).results

    override fun mediaSource(streams: ResolvedStreams, withAudio: Boolean): MediaSource = sources.create(streams, withAudio)

    companion object {
        private const val PREVIEW_HEIGHT = 360
    }
}

/** Makes the YouTube loader available to the parents' search and "Watch" screens. */
@Composable
fun ProvideYouTubeLoader(viewModel: YouTubeSearchViewModel = hiltViewModel(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalYouTubeLoader provides viewModel, content = content)
}
