package com.kidstv.core.youtube

import com.kidstv.core.common.YouTubeIds
import com.kidstv.core.common.di.Dispatcher
import com.kidstv.core.common.di.KidDispatchers
import com.kidstv.core.model.YouTubeVideoDetails
import com.kidstv.core.model.YouTubeVideoSummary
import com.kidstv.core.youtube.internal.AppClientFallback
import com.kidstv.core.youtube.internal.FullAccessProbe
import com.kidstv.core.youtube.internal.OkHttpNewPipeDownloader
import com.kidstv.core.youtube.internal.StreamCandidate
import com.kidstv.core.youtube.internal.StreamSelector
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

/** One page of YouTube search results; [nextToken] fetches the next page. */
data class YouTubeSearchPage(val results: List<YouTubeVideoSummary>, val nextToken: String?)

/**
 * YouTube access without an API key: NewPipeExtractor for search, details and streams, with the
 * app-client fallback for videos NewPipe cannot play. Parents only: the child never sees search.
 */
@Singleton
class YouTubeClient @Inject constructor(
    private val http: OkHttpClient,
    @param:Dispatcher(KidDispatchers.IO) private val io: CoroutineDispatcher,
    private val restricted: RestrictedStreams = RestrictedStreams.NONE
) {
    private val service = ServiceList.YouTube
    private val fallback = AppClientFallback(http)
    private val probe = FullAccessProbe(http)
    private val pages = ConcurrentHashMap<String, Pair<String, Page>>()

    init {
        NewPipe.init(OkHttpNewPipeDownloader(http), Localization("pt", "BR"), ContentCountry("BR"))
    }

    suspend fun search(query: String, nextToken: String? = null): YouTubeSearchPage = withContext(io) {
        val clean = query.trim()
        val handler = service.searchQHFactory.fromQuery(clean, listOf(YoutubeSearchQueryHandlerFactory.VIDEOS), "")
        val continuation = nextToken?.let { pages.remove(it) }
        val (items, next) = if (continuation == null) {
            val info = SearchInfo.getInfo(service, handler)
            info.relatedItems to info.nextPage
        } else {
            val more = SearchInfo.getMoreItems(service, handler, continuation.second)
            more.items to more.nextPage
        }
        val token = next?.takeIf { Page.isValid(it) }?.let { page ->
            UUID.randomUUID().toString().also { pages[it] = clean to page }
        }
        YouTubeSearchPage(items.mapNotNull { it.toSummary() }.distinctBy { it.videoId }, token)
    }

    /** Video page for the parents' "Watch" screen. */
    suspend fun details(videoId: String): YouTubeVideoDetails = withContext(io) {
        val info = try {
            StreamInfo.getInfo(service, YouTubeIds.watchUrl(videoId))
        } catch (e: ExtractionException) {
            val answer = fallback.resolve(videoId) ?: throw VideoUnavailableException(videoId, e.message ?: "Vídeo indisponível", e)
            return@withContext YouTubeVideoDetails(
                videoId = videoId, title = answer.title, channel = answer.author, description = "",
                viewCount = -1, likeCount = -1, uploadDate = null, durationSec = answer.durationSec,
                thumbnailUrl = answer.thumbnailUrl ?: YouTubeIds.thumbnailUrl(videoId), related = emptyList()
            )
        }
        YouTubeVideoDetails(
            videoId = videoId,
            title = info.name.orEmpty(),
            channel = info.uploaderName,
            description = info.description?.content.orEmpty().htmlToText(),
            viewCount = info.viewCount,
            likeCount = info.likeCount,
            uploadDate = runCatching {
                info.uploadDate?.offsetDateTime()?.format(DateTimeFormatter.ofPattern("d 'de' MMM 'de' yyyy", Locale.forLanguageTag("pt-BR")))
            }.getOrNull() ?: info.textualUploadDate?.takeUnless { Regex("""^\d{4}-\d{2}-\d{2}T""").containsMatchIn(it) },
            durationSec = info.duration.coerceAtLeast(0L),
            thumbnailUrl = info.thumbnails.maxByOrNull { it.height }?.url ?: YouTubeIds.thumbnailUrl(videoId),
            related = info.relatedItems.mapNotNull { it.toSummary() }.distinctBy { it.videoId }.filter { it.videoId != videoId }
        )
    }

    /**
     * Playable streams up to [maxHeight]. NewPipe first; when it refuses the video (made for kids,
     * age gate, "not available") the iOS/Android app clients are asked for direct URLs. When
     * googlevideo would cut those short, or nobody could resolve them, [restricted] streams the
     * video over SABR with on-device PO tokens.
     *
     * @throws StreamsRestrictedException when googlevideo would cut the streams short and SABR failed.
     */
    suspend fun streams(videoId: String, maxHeight: Int, purpose: StreamPurpose): ResolvedStreams = withContext(io) {
        val direct = runCatching { resolveStreams(videoId, maxHeight, purpose) }
        direct.getOrNull()?.takeIf { probe.isFullyServed(it) }?.let { return@withContext it }
        restricted.unlock(videoId, maxHeight, purpose)?.let { return@withContext it }
        throw direct.exceptionOrNull() ?: StreamsRestrictedException(videoId)
    }

    private fun resolveStreams(videoId: String, maxHeight: Int, purpose: StreamPurpose): ResolvedStreams {
        val viaNewPipe = runCatching { newPipeStreams(videoId, maxHeight, purpose) }
        viaNewPipe.getOrNull()?.let { return it }
        val answer = fallback.resolve(videoId)
        val viaApp = answer?.let {
            StreamSelector.select(videoId, it.candidates, it.hlsUrl, it.isLive, maxHeight, purpose, it.source)
        }
        return viaApp ?: throw VideoUnavailableException(
            videoId,
            viaNewPipe.exceptionOrNull()?.message ?: "Nenhum formato disponível para este vídeo.",
            viaNewPipe.exceptionOrNull()
        )
    }

    private fun newPipeStreams(videoId: String, maxHeight: Int, purpose: StreamPurpose): ResolvedStreams {
        val info = StreamInfo.getInfo(service, YouTubeIds.watchUrl(videoId))
        val live = info.streamType == StreamType.LIVE_STREAM || info.streamType == StreamType.AUDIO_LIVE_STREAM
        val candidates = buildList {
            info.videoStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }.forEach {
                add(StreamCandidate(it.content, StreamCandidate.Kind.MUXED, it.format.container(), it.codec, it.width, it.height, it.fps, it.bitrate.toLong(), it.itagItem?.contentLength ?: -1L))
            }
            info.videoOnlyStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }.forEach {
                add(StreamCandidate(it.content, StreamCandidate.Kind.VIDEO_ONLY, it.format.container(), it.codec, it.width, it.height, it.fps, it.bitrate.toLong(), it.itagItem?.contentLength ?: -1L))
            }
            info.audioStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }.forEach {
                add(
                    StreamCandidate(
                        url = it.content,
                        kind = StreamCandidate.Kind.AUDIO_ONLY,
                        container = if (it.format == MediaFormat.M4A) StreamCandidate.Container.MP4 else it.format.container(),
                        codec = it.codec,
                        bitrate = it.averageBitrate.toLong(),
                        sizeBytes = it.itagItem?.contentLength ?: -1L,
                        originalAudio = it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL
                    )
                )
            }
        }
        return StreamSelector.select(videoId, candidates, info.hlsUrl?.takeIf { it.startsWith("https://") }, live, maxHeight, purpose, StreamSource.NEWPIPE)
            ?: throw VideoUnavailableException(videoId, "Nenhum formato disponível para este vídeo.")
    }

    private fun MediaFormat?.container() = when (this) {
        MediaFormat.MPEG_4, MediaFormat.M4A -> StreamCandidate.Container.MP4
        MediaFormat.WEBM, MediaFormat.WEBMA, MediaFormat.WEBMA_OPUS -> StreamCandidate.Container.WEBM
        else -> StreamCandidate.Container.OTHER
    }

    private fun InfoItem.toSummary(): YouTubeVideoSummary? {
        val item = this as? StreamInfoItem ?: return null
        if (item.streamType != StreamType.VIDEO_STREAM) return null
        val id = YouTubeIds.extractVideoId(item.url ?: return null) ?: return null
        return YouTubeVideoSummary(
            videoId = id,
            title = item.name.orEmpty(),
            channel = item.uploaderName,
            durationSec = item.duration.coerceAtLeast(0L),
            thumbnailUrl = item.thumbnails.maxByOrNull { it.height }?.url ?: YouTubeIds.thumbnailUrl(id),
            viewCount = item.viewCount
        )
    }

    private fun String.htmlToText(): String = replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">")
        .trim()
}
