package com.kidstv.core.youtube.internal.sabr

import java.io.ByteArrayOutputStream

/**
 * Just enough protobuf for SABR: varints, length-delimited fields and fixed32 floats. The SABR
 * messages are small and few, so a hand-written codec beats pulling in a protobuf runtime.
 */
internal class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun toByteArray(): ByteArray = out.toByteArray()

    private fun varint(value: Long) {
        var v = value
        while (v and 0x7FL.inv() != 0L) {
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
        out.write(v.toInt())
    }

    private fun tag(field: Int, wireType: Int) = varint(((field shl 3) or wireType).toLong())

    fun int(field: Int, value: Long?) {
        if (value == null) return
        tag(field, 0)
        varint(value)
    }

    fun int(field: Int, value: Int?) = int(field, value?.toLong())

    fun bool(field: Int, value: Boolean?) = int(field, value?.let { if (it) 1L else 0L })

    fun bytes(field: Int, value: ByteArray?) {
        if (value == null) return
        tag(field, 2)
        varint(value.size.toLong())
        out.write(value)
    }

    fun string(field: Int, value: String?) = bytes(field, value?.toByteArray())

    fun message(field: Int, build: ProtoWriter.() -> Unit) = bytes(field, ProtoWriter().apply(build).toByteArray())

    /** Packed repeated int32, as the official client sends them. */
    fun packed(field: Int, values: List<Int>) {
        if (values.isEmpty()) return
        bytes(field, ProtoWriter().apply { values.forEach { varint(it.toLong()) } }.toByteArray())
    }
}

/** Reads one message; unknown fields are skipped. */
internal class ProtoReader(private val data: ByteArray, private var pos: Int = 0, private val end: Int = data.size) {

    /** One field: its number, wire type and value (a Long for varints/fixed, a ByteArray for bytes). */
    class Field(val number: Int, val wireType: Int, private val raw: Any) {
        val long: Long get() = raw as? Long ?: 0L
        val int: Int get() = long.toInt()
        val bool: Boolean get() = long != 0L
        val bytes: ByteArray get() = raw as? ByteArray ?: ByteArray(0)
        val string: String get() = bytes.decodeToString()
        val message: ProtoReader get() = ProtoReader(bytes)

        /** Repeated varints arrive packed (one bytes field) or one by one. */
        val ints: List<Int>
            get() = if (raw is ByteArray) {
                val r = ProtoReader(raw)
                buildList { while (r.hasMore()) add(r.readVarint().toInt()) }
            } else {
                listOf(int)
            }
    }

    fun hasMore() = pos < end

    internal fun readVarint(): Long {
        var result = 0L
        var shift = 0
        while (true) {
            if (pos >= end) throw IllegalArgumentException("truncated varint")
            val b = data[pos++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
            if (shift > 63) throw IllegalArgumentException("varint too long")
        }
    }

    fun next(): Field? {
        if (!hasMore()) return null
        val key = readVarint()
        val number = (key ushr 3).toInt()
        val raw: Any = when (val wire = (key and 7).toInt()) {
            0 -> readVarint()

            1 -> fixed(8)

            2 -> {
                val len = readVarint().toInt()
                require(len >= 0 && pos + len <= end) { "truncated bytes field $number" }
                data.copyOfRange(pos, pos + len).also { pos += len }
            }

            5 -> fixed(4)

            else -> throw IllegalArgumentException("unsupported wire type $wire")
        }
        return Field(number, (key and 7).toInt(), raw)
    }

    private fun fixed(bytes: Int): Long {
        require(pos + bytes <= end) { "truncated fixed field" }
        var v = 0L
        for (i in 0 until bytes) v = v or ((data[pos + i].toLong() and 0xFF) shl (8 * i))
        pos += bytes
        return v
    }

    inline fun forEach(block: (Field) -> Unit) {
        while (true) block(next() ?: return)
    }
}
