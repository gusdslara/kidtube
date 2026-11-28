package com.kidstv.app.data.youtube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.util.concurrent.TimeUnit

/** Um resultado da busca no YouTube (feita pelos pais). */
data class YouTubeSearchResult(
    val videoId: String,
    val title: String,
    val channel: String?,
    val durationSec: Long,
    val thumbnailUrl: String?,
    val viewCount: Long
)

/** Streams para tocar um vídeo dentro do app (prévia muda ou a tela "Assistir" dos pais). */
data class YouTubePlaybackStreams(
    /** Vídeo (com áudio quando [audioUrl] é nulo). */
    val videoUrl: String,
    /** Áudio separado, juntado ao vídeo no player. */
    val audioUrl: String?,
    val height: Int
)

/** Detalhes de um vídeo para a tela "Assistir" dos pais: dados, streams e vídeos relacionados. */
data class YouTubeWatchInfo(
    val videoId: String,
    val title: String,
    val channel: String?,
    val description: String,
    val viewCount: Long,
    val likeCount: Long,
    val uploadDate: String?,
    val durationSec: Long,
    val thumbnailUrl: String?,
    /** Stream leve (até 360p, sem precisar de áudio) para a prévia muda. */
    val preview: YouTubePlaybackStreams?,
    /** Melhor stream até 720p com áudio, para assistir de verdade. */
    val playback: YouTubePlaybackStreams?,
    val related: List<YouTubeSearchResult>
)

data class YouTubeSearchPage(
    val results: List<YouTubeSearchResult>,
    val nextPage: Page?
)

/** URLs diretas para baixar um vídeo. Quando [audioUrl] existe, o vídeo vem sem áudio e é juntado depois. */
data class YouTubeDownloadPlan(
    val title: String,
    val channel: String?,
    val durationMs: Long,
    val thumbnailUrl: String?,
    val videoUrl: String,
    val videoSizeBytes: Long,
    val audioUrl: String?,
    val audioSizeBytes: Long,
    val height: Int
)

/**
 * Busca e extração de streams do YouTube via NewPipeExtractor (sem chave de API).
 * Usado só no modo dos pais: a criança nunca vê a busca do YouTube.
 */
object YouTubeService {

    /** User-Agent usado nas requisições ao YouTube e aos servidores de vídeo. */
    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

    @Volatile
    private var initialized = false

    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    @Synchronized
    fun ensureInitialized() {
        if (initialized) return
        NewPipe.init(OkHttpNewPipeDownloader(httpClient), Localization("pt", "BR"), ContentCountry("BR"))
        initialized = true
    }

    suspend fun search(query: String, page: Page? = null): YouTubeSearchPage = withContext(Dispatchers.IO) {
        ensureInitialized()
        val service = ServiceList.YouTube
        val handler = service.searchQHFactory.fromQuery(
            query.trim(),
            listOf(YoutubeSearchQueryHandlerFactory.VIDEOS),
            ""
        )
        val (items, next) = if (page == null) {
            val info = SearchInfo.getInfo(service, handler)
            info.relatedItems to info.nextPage
        } else {
            val more = SearchInfo.getMoreItems(service, handler, page)
            more.items to more.nextPage
        }
        YouTubeSearchPage(
            results = items.mapNotNull { it.toResult() }.distinctBy { it.videoId },
            nextPage = next?.takeIf { Page.isValid(it) }
        )
    }

    private fun InfoItem.toResult(): YouTubeSearchResult? {
        val item = this as? StreamInfoItem ?: return null
        if (item.streamType != StreamType.VIDEO_STREAM) return null
        val id = extractId(item.url) ?: return null
        return YouTubeSearchResult(
            videoId = id,
            title = item.name.orEmpty(),
            channel = item.uploaderName,
            durationSec = item.duration.coerceAtLeast(0L),
            thumbnailUrl = item.thumbnails.maxByOrNull { it.height }?.url
                ?: "https://img.youtube.com/vi/$id/hqdefault.jpg",
            viewCount = item.viewCount
        )
    }

    private fun extractId(url: String?): String? {
        if (url == null) return null
        return Regex("""[?&]v=([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)
            ?: Regex("""(?:shorts/|youtu\.be/)([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)
    }

    /** Cache curto de [StreamInfo]: a prévia e a tela "Assistir" pedem o mesmo vídeo várias vezes. */
    private const val INFO_TTL_MS = 30 * 60 * 1000L
    private val infoCache = object : LinkedHashMap<String, Pair<Long, StreamInfo>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, StreamInfo>>?) = size > 30
    }

    private fun streamInfo(videoId: String): StreamInfo {
        val now = System.currentTimeMillis()
        synchronized(infoCache) {
            infoCache[videoId]?.let { (at, info) -> if (now - at < INFO_TTL_MS) return info }
        }
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
        synchronized(infoCache) { infoCache[videoId] = now to info }
        return info
    }

    /** Dados, streams tocáveis e relacionados de um vídeo (para prévia e tela "Assistir"). */
    suspend fun watchInfo(videoId: String): YouTubeWatchInfo = withContext(Dispatchers.IO) {
        ensureInitialized()
        val info = streamInfo(videoId)
        val progressiveMp4 = info.videoStreams.filter {
            it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.format == MediaFormat.MPEG_4
        }
        val previewMuxed = progressiveMp4.filter { it.height in 1..360 }.maxByOrNull { it.height }
            ?: progressiveMp4.minByOrNull { it.height }
        val previewVideoOnly = info.videoOnlyStreams
            .filter {
                it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.format == MediaFormat.MPEG_4 &&
                    (it.codec?.startsWith("avc1") ?: true) && it.height in 1..360
            }
            .maxByOrNull { it.height }
        val preview = when {
            previewMuxed != null -> YouTubePlaybackStreams(previewMuxed.content, null, previewMuxed.height)
            previewVideoOnly != null -> YouTubePlaybackStreams(previewVideoOnly.content, null, previewVideoOnly.height)
            else -> null
        }
        val playback = runCatching { pickStreams(info, 720) }.getOrNull()
            ?.let { YouTubePlaybackStreams(it.videoUrl, it.audioUrl, it.height) }
        YouTubeWatchInfo(
            videoId = videoId,
            title = info.name.orEmpty(),
            channel = info.uploaderName,
            description = info.description?.content.orEmpty()
                .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("<[^>]+>"), "")
                .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&lt;", "<").replace("&gt;", ">")
                .trim(),
            viewCount = info.viewCount,
            likeCount = info.likeCount,
            uploadDate = runCatching {
                info.uploadDate?.offsetDateTime()?.format(
                    java.time.format.DateTimeFormatter.ofPattern("d 'de' MMM 'de' yyyy", java.util.Locale.forLanguageTag("pt-BR"))
                )
            }.getOrNull() ?: info.textualUploadDate?.takeUnless { Regex("""^\d{4}-\d{2}-\d{2}T""").containsMatchIn(it) },
            durationSec = info.duration.coerceAtLeast(0L),
            thumbnailUrl = info.thumbnails.maxByOrNull { it.height }?.url
                ?: "https://img.youtube.com/vi/$videoId/hqdefault.jpg",
            preview = preview,
            playback = playback,
            related = info.relatedItems.mapNotNull { it.toResult() }.distinctBy { it.videoId }
                .filter { it.videoId != videoId }
        )
    }

    /**
     * Escolhe os melhores streams para baixar, até [maxHeight] (720p por padrão):
     * vídeo MP4 (H.264) sem áudio + áudio M4A, juntados depois; ou o MP4 que já vem com áudio.
     */
    suspend fun resolveDownloadPlan(videoId: String, maxHeight: Int = 720): YouTubeDownloadPlan =
        withContext(Dispatchers.IO) {
            ensureInitialized()
            pickStreams(StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId"), maxHeight)
        }

    private fun pickStreams(info: StreamInfo, maxHeight: Int): YouTubeDownloadPlan {
            val thumb = info.thumbnails.maxByOrNull { it.height }?.url

            val videoOnly = info.videoOnlyStreams
                .filter {
                    it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
                        it.format == MediaFormat.MPEG_4 &&
                        (it.codec?.startsWith("avc1") ?: true) &&
                        it.height in 1..maxHeight
                }
                .maxByOrNull { it.height * 1000 + it.fps }
            val audio = info.audioStreams
                .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.format == MediaFormat.M4A }
                .filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }
                .maxByOrNull { it.averageBitrate }
            val muxed = info.videoStreams
                .filter {
                    it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
                        it.format == MediaFormat.MPEG_4 && it.height <= maxHeight
                }
                .maxByOrNull { it.height }

            val durationMs = info.duration * 1000L
            return when {
                videoOnly != null && audio != null && (muxed == null || videoOnly.height > muxed.height) ->
                    YouTubeDownloadPlan(
                        title = info.name,
                        channel = info.uploaderName,
                        durationMs = durationMs,
                        thumbnailUrl = thumb,
                        videoUrl = videoOnly.content,
                        videoSizeBytes = videoOnly.itagItem?.contentLength ?: -1L,
                        audioUrl = audio.content,
                        audioSizeBytes = audio.itagItem?.contentLength ?: -1L,
                        height = videoOnly.height
                    )

                muxed != null -> YouTubeDownloadPlan(
                    title = info.name,
                    channel = info.uploaderName,
                    durationMs = durationMs,
                    thumbnailUrl = thumb,
                    videoUrl = muxed.content,
                    videoSizeBytes = muxed.itagItem?.contentLength ?: -1L,
                    audioUrl = null,
                    audioSizeBytes = 0L,
                    height = muxed.height
                )

                else -> throw IllegalStateException("Nenhum formato MP4 disponível para baixar este vídeo.")
            }
    }
}

/** Ponte HTTP do NewPipeExtractor usando OkHttp. */
class OkHttpNewPipeDownloader(private val client: OkHttpClient) : Downloader() {
    override fun execute(request: Request): Response {
        val body = request.dataToSend()?.toRequestBody()
        val builder = okhttp3.Request.Builder()
            .method(request.httpMethod(), body)
            .url(request.url())
            .header("User-Agent", YouTubeService.USER_AGENT)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        client.newCall(builder.build()).execute().use { resp ->
            if (resp.code == 429) {
                throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            }
            val text = resp.body?.string()
            return Response(resp.code, resp.message, resp.headers.toMultimap(), text, resp.request.url.toString())
        }
    }
}
