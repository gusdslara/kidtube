package com.kidstv.core.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

/**
 * googlevideo answers 403 to whole-file requests (`Range: bytes=0-` or no Range) and serves only
 * bounded ranges. ExoPlayer asks for open-ended ranges, so this splits each read of a googlevideo
 * URL into consecutive [chunkBytes] requests over the same connection pool. Other URLs pass through.
 */
@OptIn(UnstableApi::class)
internal class ChunkedDataSource(
    private val upstream: DataSource,
    private val chunkBytes: Long = DEFAULT_CHUNK_BYTES
) : DataSource {
    private var spec: DataSpec? = null
    private var chunked = false
    private var position = 0L

    /** Bytes still wanted by the caller, or [C.LENGTH_UNSET] for "until the end". */
    private var remaining = C.LENGTH_UNSET.toLong()

    /** Bytes left in the chunk currently open upstream. */
    private var chunkLeft = 0L

    /** Total size of the resource, from Content-Range, once known. */
    private var total = C.LENGTH_UNSET.toLong()
    private var upstreamOpen = false

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        chunked = isGoogleVideo(dataSpec.uri)
        if (!chunked) return upstream.open(dataSpec).also { upstreamOpen = true }
        spec = dataSpec
        position = dataSpec.position
        remaining = dataSpec.length
        total = C.LENGTH_UNSET.toLong()
        openChunk()
        return when {
            remaining != C.LENGTH_UNSET.toLong() -> remaining
            total != C.LENGTH_UNSET.toLong() -> total - position
            else -> C.LENGTH_UNSET.toLong()
        }
    }

    private fun openChunk() {
        val want = if (remaining == C.LENGTH_UNSET.toLong()) chunkBytes else minOf(chunkBytes, remaining)
        val chunkSpec = spec!!.buildUpon().setPosition(position).setLength(want).build()
        val opened = upstream.open(chunkSpec)
        upstreamOpen = true
        chunkLeft = if (opened == C.LENGTH_UNSET.toLong()) want else opened
        if (total == C.LENGTH_UNSET.toLong()) {
            total = upstream.responseHeaders.entries.firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
                ?.value?.firstOrNull()?.substringAfter('/')?.toLongOrNull() ?: C.LENGTH_UNSET.toLong()
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (!chunked) return upstream.read(buffer, offset, length)
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        if (chunkLeft == 0L) {
            closeUpstream()
            if (total != C.LENGTH_UNSET.toLong() && position >= total) return C.RESULT_END_OF_INPUT
            openChunk()
        }
        val toRead = minOf(length.toLong(), chunkLeft).toInt()
        val read = upstream.read(buffer, offset, toRead)
        if (read == C.RESULT_END_OF_INPUT) {
            // The server sent less than asked: that was the end of the file.
            chunkLeft = 0L
            if (total == C.LENGTH_UNSET.toLong() || position >= total) return C.RESULT_END_OF_INPUT
            return read(buffer, offset, length)
        }
        position += read
        chunkLeft -= read
        if (remaining != C.LENGTH_UNSET.toLong()) remaining -= read
        return read
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() = closeUpstream()

    private fun closeUpstream() {
        if (upstreamOpen) {
            upstreamOpen = false
            upstream.close()
        }
    }

    class Factory(private val upstream: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = ChunkedDataSource(upstream.createDataSource())
    }

    companion object {
        const val DEFAULT_CHUNK_BYTES = 4L * 1024 * 1024

        fun isGoogleVideo(uri: Uri): Boolean =
            uri.host?.endsWith(".googlevideo.com") == true && uri.path?.contains("videoplayback") == true
    }
}
