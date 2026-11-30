package com.kidstv.core.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.kidstv.core.youtube.ResolvedStreams
import com.kidstv.core.youtube.SabrStreams
import com.kidstv.core.youtube.StreamSource
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.OkHttpClient

/** Builds ExoPlayer sources for our resolved YouTube streams and for files on the device. */
@OptIn(UnstableApi::class)
@Singleton
class MediaSources @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val http: OkHttpClient,
    private val sabr: SabrStreams
) {
    private val factories = ConcurrentHashMap<String, DataSource.Factory>()

    /** One data source per User-Agent: googlevideo wants the UA of the client that unlocked the URL. */
    private fun dataSource(userAgent: String): DataSource.Factory = factories.getOrPut(userAgent) {
        DefaultDataSource.Factory(context, ChunkedDataSource.Factory(OkHttpDataSource.Factory(http).setUserAgent(userAgent)))
    }

    /** [withAudio] false: video track only (muted previews skip downloading the audio). */
    fun create(streams: ResolvedStreams, withAudio: Boolean = true): MediaSource {
        val ua = streams.userAgent
        return when (streams) {
            is ResolvedStreams.Muxed -> progressive(streams.url.toUri(), ua)

            is ResolvedStreams.Split -> if (withAudio) {
                MergingMediaSource(true, true, progressive(streams.videoUrl.toUri(), ua), progressive(streams.audioUrl.toUri(), ua))
            } else {
                progressive(streams.videoUrl.toUri(), ua)
            }

            is ResolvedStreams.Hls -> HlsMediaSource.Factory(dataSource(ua)).setAllowChunklessPreparation(true)
                .createMediaSource(MediaItem.Builder().setUri(streams.url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
        }
    }

    fun file(path: String): MediaSource = progressive(Uri.fromFile(File(path)), StreamSource.NEWPIPE.userAgent)

    private fun progressive(uri: Uri, userAgent: String): MediaSource {
        val factory = if (SabrStreams.isSabr(uri.toString())) SabrDataSource.Factory(sabr) else dataSource(userAgent)
        return ProgressiveMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri(uri))
    }
}
