package com.kidstv.core.youtube.internal.sabr

import android.util.Log
import com.kidstv.core.youtube.ResolvedStreams
import com.kidstv.core.youtube.RestrictedStreams
import com.kidstv.core.youtube.SabrStreams
import com.kidstv.core.youtube.StreamPurpose
import com.kidstv.core.youtube.StreamSource
import com.kidstv.core.youtube.internal.StreamCandidate
import com.kidstv.core.youtube.internal.StreamSelector
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient

/**
 * Plays "made for kids" videos the way YouTube's own player does: SABR streaming with a PO token.
 * [harvester] borrows the streaming URL, token and client info from YouTube's player running in
 * a hidden WebView; [SabrMedia] then streams the chosen MP4 formats itself. Returns sabr:// URIs
 * ([SabrStreams]) in a [ResolvedStreams.Split], or null when YouTube's player could not start.
 */
@Singleton
internal class SabrResolver(
    private val http: OkHttpClient,
    private val harvester: SessionHarvester,
    private val streams: SabrStreams,
    private val log: (String) -> Unit
) : RestrictedStreams {

    @Inject constructor(http: OkHttpClient, harvester: PlayerHarvester, streams: SabrStreams) :
        this(http, harvester, streams, { Log.i(TAG, it) })

    override suspend fun unlock(videoId: String, maxHeight: Int, purpose: StreamPurpose): ResolvedStreams? {
        val (session, answer) = try {
            open(videoId)
        } catch (e: Exception) {
            log("SABR unavailable for $videoId: $e")
            return null
        }
        val (videoFormat, audioFormat) = choose(videoId, answer.formats, maxHeight, purpose) ?: run {
            log("no MP4 formats for $videoId over SABR")
            return null
        }
        val media = SabrMedia(
            videoId = videoId,
            video = videoFormat.toSabr(),
            audio = audioFormat.toSabr(),
            endpoint = SabrEndpoint(session.url, session.ustreamerConfig),
            clientInfo = SabrClientInfo(0, "", raw = session.clientInfo),
            poToken = session.poToken,
            userAgent = session.userAgent,
            http = http,
            dir = streams.directory,
            callbacks = object : SabrCallbacks {
                // A fresh session from YouTube's player: new URL, config and token.
                override fun reload(): SabrEndpoint = runBlocking { open(videoId).first.let { SabrEndpoint(it.url, it.ustreamerConfig) } }

                override fun remintPoToken(): ByteArray? = runBlocking { runCatching { open(videoId).first.poToken }.getOrNull() }
            },
            unlimited = purpose == StreamPurpose.DOWNLOAD,
            log = { log("[$videoId] $it") },
            verbose = DEBUG
        )
        val key = streams.register(media, pin = purpose == StreamPurpose.DOWNLOAD)
        log("SABR $videoId: itag ${videoFormat.itag} (${videoFormat.height}p) + ${audioFormat.itag}")
        return ResolvedStreams.Split(
            videoId = videoId,
            videoUrl = SabrStreams.uri(key, audio = false),
            videoSizeBytes = videoFormat.contentLength,
            audioUrl = SabrStreams.uri(key, audio = true),
            audioSizeBytes = audioFormat.contentLength,
            height = minOf(videoFormat.width, videoFormat.height).takeIf { it > 0 } ?: videoFormat.height,
            source = StreamSource.SABR,
            expiresAtMs = System.currentTimeMillis() + answer.expiresInSeconds * 1000
        )
    }

    private suspend fun open(videoId: String): Pair<HarvestedSession, WebPlayerAnswer> {
        val session = harvester.harvest(videoId)
        return session to PlayerResponse.parse(session.playerResponse)
    }

    companion object {
        private const val TAG = "KidTubeSabr"

        /** Logs every segment (diagnostics, live tests). */
        @Volatile internal var DEBUG = false

        /**
         * MP4 only: the `sidx` index maps SABR segments to file offsets, and downloads must be MP4/M4A
         * anyway. Same preference rules as every other source ([StreamSelector]).
         */
        internal fun choose(videoId: String, formats: List<WebFormat>, maxHeight: Int, purpose: StreamPurpose): Pair<WebFormat, WebFormat>? {
            val mp4 = formats.filter { it.isMp4 && it.contentLength > 0 }
            val byItag = mp4.associateBy { it.itag.toString() }
            val candidates = mp4.map {
                StreamCandidate(
                    url = it.itag.toString(),
                    kind = if (it.isAudio) StreamCandidate.Kind.AUDIO_ONLY else StreamCandidate.Kind.VIDEO_ONLY,
                    container = StreamCandidate.Container.MP4,
                    codec = it.codec,
                    width = it.width,
                    height = it.height,
                    fps = it.fps,
                    bitrate = it.bitrate,
                    sizeBytes = it.contentLength,
                    originalAudio = it.originalAudio,
                    drc = it.drc
                )
            }
            val split = StreamSelector.select(videoId, candidates, null, false, maxHeight, purpose, StreamSource.SABR) as? ResolvedStreams.Split
                ?: return null
            return (byItag[split.videoUrl] ?: return null) to (byItag[split.audioUrl] ?: return null)
        }
    }
}
