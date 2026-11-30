package com.kidstv.core.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.kidstv.core.youtube.SabrStreams
import java.io.IOException

/** The SABR stream behind a sabr:// URI failed or is gone; resolving the video again may help. */
class SabrStreamException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Reads a sabr:// track ([SabrStreams]) as if it were the original googlevideo file: the SABR
 * session rebuilds that file on disk and this blocks until the bytes asked for are there.
 */
@OptIn(UnstableApi::class)
internal class SabrDataSource(private val streams: SabrStreams) : BaseDataSource(true) {
    private var track: SabrStreams.Track? = null
    private var uri: Uri? = null
    private var position = 0L
    private var remaining = 0L

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        val t = streams.track(dataSpec.uri.toString()) ?: throw SabrStreamException("SABR stream ${dataSpec.uri} is gone")
        track = t
        position = dataSpec.position
        val available = t.length - position
        if (available < 0) throw SabrStreamException("Position $position beyond ${t.length}")
        remaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) minOf(dataSpec.length, available) else available
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val t = track ?: throw SabrStreamException("not open")
        val n = try {
            t.read(position, buffer, offset, minOf(length.toLong(), remaining).toInt())
        } catch (e: IOException) {
            throw SabrStreamException(e.message ?: "SABR read failed", e)
        }
        if (n < 0) return C.RESULT_END_OF_INPUT
        position += n
        remaining -= n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        if (track != null) {
            track = null
            transferEnded()
        }
    }

    class Factory(private val streams: SabrStreams) : DataSource.Factory {
        override fun createDataSource(): DataSource = SabrDataSource(streams)
    }
}
