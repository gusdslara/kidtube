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
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.OkHttpClient

/** Builds ExoPlayer sources for our resolved YouTube streams and for files on the device. */
@OptIn(UnstableApi::class)
@Singleton
class MediaSources @Inject constructor(@param:ApplicationContext context: Context, http: OkHttpClient) {
    private val dataSource: DataSource.Factory =
        DefaultDataSource.Factory(context, OkHttpDataSource.Factory(http).setUserAgent(USER_AGENT))

    /** [withAudio] false: video track only (muted previews skip downloading the audio). */
    fun create(streams: ResolvedStreams, withAudio: Boolean = true): MediaSource = when (streams) {
        is ResolvedStreams.Muxed -> progressive(streams.url.toUri())

        is ResolvedStreams.Split -> if (withAudio) {
            MergingMediaSource(true, true, progressive(streams.videoUrl.toUri()), progressive(streams.audioUrl.toUri()))
        } else {
            progressive(streams.videoUrl.toUri())
        }

        is ResolvedStreams.Hls -> HlsMediaSource.Factory(dataSource).setAllowChunklessPreparation(true)
            .createMediaSource(MediaItem.Builder().setUri(streams.url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
    }

    fun file(path: String): MediaSource = progressive(Uri.fromFile(File(path)))

    private fun progressive(uri: Uri): MediaSource = ProgressiveMediaSource.Factory(dataSource).createMediaSource(MediaItem.fromUri(uri))

    companion object {
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
    }
}
