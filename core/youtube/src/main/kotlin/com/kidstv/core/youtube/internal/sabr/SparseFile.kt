package com.kidstv.core.youtube.internal.sabr

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.TreeMap

/**
 * A file of known [length] filled in out of order. SABR delivers segments of the original
 * googlevideo file; writing each at its byte offset rebuilds that file, so the player and the
 * muxer read an ordinary MP4. Tracks which byte ranges are present. Not synchronized on its own:
 * the owner ([SabrMedia]) guards the range bookkeeping; positional file I/O is thread-safe.
 */
internal class SparseFile(val file: File, val length: Long) : AutoCloseable {
    private val raf = RandomAccessFile(file, "rw").apply { setLength(length) }
    private val channel: FileChannel = raf.channel

    /** Present ranges, start -> end (exclusive), never overlapping or touching. */
    private val ranges = TreeMap<Long, Long>()

    fun write(position: Long, bytes: ByteArray) {
        if (bytes.isEmpty() || position >= length) return
        val len = minOf(bytes.size.toLong(), length - position).toInt()
        val buffer = ByteBuffer.wrap(bytes, 0, len)
        var at = position
        while (buffer.hasRemaining()) at += channel.write(buffer, at)
        add(position, position + len)
    }

    /** Copies up to [len] present bytes at [position] into [dest]; 0 when that byte is missing. */
    fun read(position: Long, dest: ByteArray, offset: Int, len: Int): Int {
        val available = contiguousFrom(position) - position
        if (available <= 0) return 0
        val n = minOf(len.toLong(), available).toInt()
        val buffer = ByteBuffer.wrap(dest, offset, n)
        var at = position
        while (buffer.hasRemaining()) {
            val r = channel.read(buffer, at)
            if (r < 0) break
            at += r
        }
        return n - buffer.remaining()
    }

    /** End of the present run that contains [position], or [position] itself when it is missing. */
    fun contiguousFrom(position: Long): Long {
        val entry = ranges.floorEntry(position) ?: return position
        return if (entry.value > position) entry.value else position
    }

    fun has(position: Long): Boolean = contiguousFrom(position) > position

    val isComplete: Boolean get() = ranges.size == 1 && ranges.firstKey() == 0L && ranges.firstEntry()!!.value >= length

    val presentBytes: Long get() = ranges.entries.sumOf { it.value - it.key }

    internal fun rangesSnapshot(): Map<Long, Long> = TreeMap(ranges)

    private fun add(start: Long, end: Long) {
        var s = start
        var e = end
        ranges.floorEntry(s)?.let {
            if (it.value >= s) {
                s = it.key
                e = maxOf(e, it.value)
            }
        }
        while (true) {
            val next = ranges.ceilingEntry(s) ?: break
            if (next.key > e) break
            e = maxOf(e, next.value)
            ranges.remove(next.key)
        }
        ranges[s] = e
    }

    override fun close() {
        runCatching { channel.close() }
        runCatching { raf.close() }
    }
}

/** Segment index of a fragmented MP4 (its `sidx` box): byte offset and time of every segment. */
internal class SegmentIndex(val segments: List<Segment>) {
    data class Segment(val offset: Long, val size: Long, val startMs: Long, val durationMs: Long)

    /** Segment containing byte [position] (0-based index), or -1 before the first one. */
    fun indexAt(position: Long): Int {
        var lo = 0
        var hi = segments.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (segments[mid].offset <= position) {
                found = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found
    }

    companion object {
        /** Parses the first top-level `sidx` box in [data] (the init segment); null if there is none. */
        fun parse(data: ByteArray): SegmentIndex? {
            var pos = 0L
            while (pos + 8 <= data.size) {
                var size = u32(data, pos.toInt())
                val type = String(data, pos.toInt() + 4, 4, Charsets.ISO_8859_1)
                var header = 8
                if (size == 1L) {
                    if (pos + 16 > data.size) return null
                    size = u64(data, pos.toInt() + 8)
                    header = 16
                } else if (size == 0L) {
                    size = data.size - pos
                }
                if (size < header) return null
                if (type == "sidx") return parseSidx(data, (pos + header).toInt(), pos + size)
                pos += size
            }
            return null
        }

        private fun parseSidx(d: ByteArray, start: Int, boxEnd: Long): SegmentIndex? {
            var p = start
            if (p + 12 > d.size) return null
            val version = d[p].toInt()
            p += 4 // version + flags
            p += 4 // reference_ID
            val timescale = u32(d, p).also { p += 4 }
            if (timescale <= 0) return null
            val earliest: Long
            val firstOffset: Long
            if (version == 0) {
                earliest = u32(d, p)
                firstOffset = u32(d, p + 4)
                p += 8
            } else {
                earliest = u64(d, p)
                firstOffset = u64(d, p + 8)
                p += 16
            }
            p += 2 // reserved
            val count = ((d[p].toInt() and 0xFF) shl 8) or (d[p + 1].toInt() and 0xFF)
            p += 2
            var offset = boxEnd + firstOffset
            var time = earliest
            val segments = ArrayList<Segment>(count)
            for (i in 0 until count) {
                if (p + 12 > d.size) return null
                val size = u32(d, p) and 0x7FFFFFFF
                val duration = u32(d, p + 4)
                segments += Segment(offset, size, time * 1000 / timescale, duration * 1000 / timescale)
                offset += size
                time += duration
                p += 12
            }
            return SegmentIndex(segments)
        }

        private fun u32(d: ByteArray, p: Int): Long = ((d[p].toLong() and 0xFF) shl 24) or ((d[p + 1].toLong() and 0xFF) shl 16) or
            ((d[p + 2].toLong() and 0xFF) shl 8) or (d[p + 3].toLong() and 0xFF)

        private fun u64(d: ByteArray, p: Int): Long = (u32(d, p) shl 32) or u32(d, p + 4)
    }
}
