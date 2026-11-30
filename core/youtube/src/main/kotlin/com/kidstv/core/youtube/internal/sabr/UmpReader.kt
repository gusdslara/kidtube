package com.kidstv.core.youtube.internal.sabr

import java.io.EOFException
import java.io.InputStream

/**
 * Reads the UMP stream googlevideo answers SABR requests with: a sequence of parts, each a
 * (type, size) header in UMP's own varint encoding followed by `size` payload bytes. Based on
 * googlevideo's UmpReader (MIT).
 */
internal class UmpReader(private val input: InputStream) {

    /** Next part as (type, payload), or null at the end of the stream. */
    fun next(): Pair<Int, ByteArray>? {
        val type = readVarint(allowEof = true) ?: return null
        val size = readVarint(allowEof = false)!!
        require(size in 0..MAX_PART_BYTES) { "UMP part too large: $size" }
        val payload = ByteArray(size.toInt())
        var read = 0
        while (read < payload.size) {
            val n = input.read(payload, read, payload.size - read)
            if (n < 0) throw EOFException("UMP part truncated ($read of $size)")
            read += n
        }
        return type.toInt() to payload
    }

    private fun byte(allowEof: Boolean): Int? {
        val b = input.read()
        if (b < 0) {
            if (allowEof) return null
            throw EOFException("UMP header truncated")
        }
        return b
    }

    /** UMP varint: the leading bits of the first byte give the length (1 to 5 bytes), little endian. */
    private fun readVarint(allowEof: Boolean): Long? {
        val first = byte(allowEof) ?: return null
        fun b() = byte(false)!!.toLong()
        return when {
            first < 0x80 -> first.toLong()
            first < 0xC0 -> (first and 0x3F).toLong() or (b() shl 6)
            first < 0xE0 -> (first and 0x1F).toLong() or (b() shl 5) or (b() shl 13)
            first < 0xF0 -> (first and 0x0F).toLong() or (b() shl 4) or (b() shl 12) or (b() shl 20)
            else -> b() or (b() shl 8) or (b() shl 16) or (b() shl 24)
        }
    }

    companion object {
        private const val MAX_PART_BYTES = 64L * 1024 * 1024

        /** Encodes a UMP varint (tests, and anything that needs to fake a server). */
        fun encodeVarint(value: Long): ByteArray = when {
            value < 0x80 -> byteArrayOf(value.toByte())

            value < 0x4000 -> byteArrayOf(((value and 0x3F) or 0x80).toByte(), (value shr 6).toByte())

            value < 0x200000 -> byteArrayOf(((value and 0x1F) or 0xC0).toByte(), (value shr 5).toByte(), (value shr 13).toByte())

            value < 0x10000000 -> byteArrayOf(
                ((value and 0x0F) or 0xE0).toByte(),
                (value shr 4).toByte(),
                (value shr 12).toByte(),
                (value shr 20).toByte()
            )

            else -> byteArrayOf(0xF0.toByte(), value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte())
        }

        fun part(type: Int, payload: ByteArray): ByteArray = encodeVarint(type.toLong()) + encodeVarint(payload.size.toLong()) + payload
    }
}
