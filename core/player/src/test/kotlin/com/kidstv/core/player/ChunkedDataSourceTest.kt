package com.kidstv.core.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.ByteArrayOutputStream
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChunkedDataSourceTest {
    /** Serves [data] like googlevideo: only bounded ranges, with Content-Range. */
    private class FakeGoogleVideo(private val data: ByteArray) : DataSource {
        val requests = mutableListOf<Pair<Long, Long>>()
        private var pos = 0
        private var end = 0
        private var uri: Uri? = null

        override fun addTransferListener(transferListener: TransferListener) = Unit
        override fun open(dataSpec: DataSpec): Long {
            check(dataSpec.length != C.LENGTH_UNSET.toLong()) { "403: open-ended range" }
            requests += dataSpec.position to dataSpec.length
            uri = dataSpec.uri
            pos = dataSpec.position.toInt()
            end = minOf(data.size.toLong(), dataSpec.position + dataSpec.length).toInt()
            return (end - pos).toLong()
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (pos >= end) return C.RESULT_END_OF_INPUT
            val n = minOf(length, end - pos)
            System.arraycopy(data, pos, buffer, offset, n)
            pos += n
            return n
        }
        override fun getUri(): Uri? = uri
        override fun getResponseHeaders() = mapOf("Content-Range" to listOf("bytes 0-0/${data.size}"))
        override fun close() = Unit
    }

    private val data = Random(7).nextBytes(10_500)
    private val url = Uri.parse("https://rr3---sn-x.googlevideo.com/videoplayback?itag=136")

    private fun readAll(source: DataSource): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(700)
        while (true) {
            val n = source.read(buf, 0, buf.size)
            if (n == C.RESULT_END_OF_INPUT) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    @Test
    fun readsAnOpenEndedRequestInBoundedChunks() {
        val fake = FakeGoogleVideo(data)
        val source = ChunkedDataSource(fake, chunkBytes = 4_000)
        assertEquals(10_500L, source.open(DataSpec(url)))
        assertArrayEquals(data, readAll(source))
        assertEquals(listOf(0L to 4_000L, 4_000L to 4_000L, 8_000L to 4_000L), fake.requests)
    }

    @Test
    fun honoursAnExplicitRangeFromTheMiddle() {
        val fake = FakeGoogleVideo(data)
        val source = ChunkedDataSource(fake, chunkBytes = 4_000)
        assertEquals(5_000L, source.open(DataSpec.Builder().setUri(url).setPosition(2_000).setLength(5_000).build()))
        assertArrayEquals(data.copyOfRange(2_000, 7_000), readAll(source))
        assertTrue(fake.requests.all { it.second <= 4_000 })
    }

    @Test
    fun otherHostsPassThrough() {
        assertTrue(!ChunkedDataSource.isGoogleVideo(Uri.parse("https://example.com/videoplayback")))
        assertTrue(ChunkedDataSource.isGoogleVideo(url))
    }
}
