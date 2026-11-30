package com.kidstv.core.youtube.internal.sabr

/*
 * The SABR (server ABR) messages KidTube uses. The field numbers come from LuanRT's googlevideo
 * protos (MIT, https://github.com/LuanRT/googlevideo). Only the fields we read or send are listed.
 */

/** UMP part types (video_streaming/ump_part_id.proto). */
internal object UmpPart {
    const val MEDIA_HEADER = 20
    const val MEDIA = 21
    const val MEDIA_END = 22
    const val NEXT_REQUEST_POLICY = 35
    const val FORMAT_INITIALIZATION_METADATA = 42
    const val SABR_REDIRECT = 43
    const val SABR_ERROR = 44
    const val SABR_SEEK = 45
    const val RELOAD_PLAYER_RESPONSE = 46
    const val SABR_CONTEXT_UPDATE = 57
    const val STREAM_PROTECTION_STATUS = 58
    const val SABR_CONTEXT_SENDING_POLICY = 59
}

internal data class FormatId(val itag: Int, val lastModified: Long, val xtags: String? = null) {
    /** Same key googlevideo uses to match media headers to formats. */
    val key: String get() = "$itag:${xtags.orEmpty()}"

    fun write(w: ProtoWriter) {
        w.int(1, itag)
        w.int(2, lastModified)
        w.string(3, xtags)
    }

    companion object {
        fun read(r: ProtoReader): FormatId {
            var itag = 0
            var lmt = 0L
            var xtags: String? = null
            r.forEach {
                when (it.number) {
                    1 -> itag = it.int
                    2 -> lmt = it.long
                    3 -> xtags = it.string
                }
            }
            return FormatId(itag, lmt, xtags)
        }
    }
}

internal data class MediaHeader(
    val headerId: Int,
    val videoId: String?,
    val itag: Int,
    val lastModified: Long,
    val xtags: String?,
    val byteRangeStart: Long,
    val isInit: Boolean,
    val segmentNum: Int,
    val startMs: Long,
    val durationMs: Long,
    val formatId: FormatId?,
    val contentLength: Long,
    val timeRange: TimeRange?
) {
    val formatKey: String get() = formatId?.key ?: "$itag:${xtags.orEmpty()}"

    val start: Long get() = if (startMs > 0) startMs else timeRange?.startMs ?: 0L
    val duration: Long get() = if (durationMs > 0) durationMs else timeRange?.durationMs ?: 0L

    companion object {
        fun decode(bytes: ByteArray): MediaHeader {
            var headerId = 0
            var videoId: String? = null
            var itag = 0
            var lmt = 0L
            var xtags: String? = null
            var rangeStart = 0L
            var isInit = false
            var seg = 0
            var startMs = 0L
            var durationMs = 0L
            var formatId: FormatId? = null
            var length = 0L
            var timeRange: TimeRange? = null
            ProtoReader(bytes).forEach {
                when (it.number) {
                    1 -> headerId = it.int
                    2 -> videoId = it.string
                    3 -> itag = it.int
                    4 -> lmt = it.long
                    5 -> xtags = it.string
                    6 -> rangeStart = it.long
                    8 -> isInit = it.bool
                    9 -> seg = it.int
                    11 -> startMs = it.long
                    12 -> durationMs = it.long
                    13 -> formatId = FormatId.read(it.message)
                    14 -> length = it.long
                    15 -> timeRange = TimeRange.read(it.message)
                }
            }
            return MediaHeader(headerId, videoId, itag, lmt, xtags, rangeStart, isInit, seg, startMs, durationMs, formatId, length, timeRange)
        }
    }
}

internal data class TimeRange(val startTicks: Long, val durationTicks: Long, val timescale: Int) {
    val startMs: Long get() = if (timescale > 0) startTicks * 1000 / timescale else 0L
    val durationMs: Long get() = if (timescale > 0) (durationTicks * 1000 + timescale - 1) / timescale else 0L

    companion object {
        fun read(r: ProtoReader): TimeRange {
            var s = 0L
            var d = 0L
            var t = 0
            r.forEach {
                when (it.number) {
                    1 -> s = it.long
                    2 -> d = it.long
                    3 -> t = it.int
                }
            }
            return TimeRange(s, d, t)
        }
    }
}

internal data class FormatInitializationMetadata(
    val videoId: String?,
    val formatId: FormatId?,
    val endTimeMs: Long,
    val endSegmentNum: Int,
    val mimeType: String?
) {
    companion object {
        fun decode(bytes: ByteArray): FormatInitializationMetadata {
            var videoId: String? = null
            var formatId: FormatId? = null
            var endTimeMs = 0L
            var endSeg = 0
            var mime: String? = null
            ProtoReader(bytes).forEach {
                when (it.number) {
                    1 -> videoId = it.string
                    2 -> formatId = FormatId.read(it.message)
                    3 -> endTimeMs = it.long
                    4 -> endSeg = it.int
                    5 -> mime = it.string
                }
            }
            return FormatInitializationMetadata(videoId, formatId, endTimeMs, endSeg, mime)
        }
    }
}

internal data class NextRequestPolicy(val backoffTimeMs: Int, val playbackCookie: ByteArray?) {
    companion object {
        fun decode(bytes: ByteArray): NextRequestPolicy {
            var backoff = 0
            var cookie: ByteArray? = null
            ProtoReader(bytes).forEach {
                when (it.number) {
                    4 -> backoff = it.int
                    7 -> cookie = it.bytes
                }
            }
            return NextRequestPolicy(backoff, cookie)
        }
    }

    override fun equals(other: Any?) = other is NextRequestPolicy && other.backoffTimeMs == backoffTimeMs &&
        other.playbackCookie.contentEquals(playbackCookie)

    override fun hashCode() = backoffTimeMs * 31 + playbackCookie.contentHashCode()
}

internal data class SabrContextUpdate(val type: Int, val value: ByteArray, val sendByDefault: Boolean, val keepExisting: Boolean) {
    companion object {
        fun decode(bytes: ByteArray): SabrContextUpdate {
            var type = 0
            var value = ByteArray(0)
            var byDefault = false
            var writePolicy = 0
            ProtoReader(bytes).forEach {
                when (it.number) {
                    1 -> type = it.int
                    3 -> value = it.bytes
                    4 -> byDefault = it.bool
                    5 -> writePolicy = it.int
                }
            }
            // write policy 2 = KEEP_EXISTING
            return SabrContextUpdate(type, value, byDefault, writePolicy == 2)
        }
    }

    override fun equals(other: Any?) = other is SabrContextUpdate && other.type == type && other.value.contentEquals(value)

    override fun hashCode() = type * 31 + value.contentHashCode()
}

internal data class SabrContextSendingPolicy(val start: List<Int>, val stop: List<Int>, val discard: List<Int>) {
    companion object {
        fun decode(bytes: ByteArray): SabrContextSendingPolicy {
            val start = mutableListOf<Int>()
            val stop = mutableListOf<Int>()
            val discard = mutableListOf<Int>()
            ProtoReader(bytes).forEach {
                when (it.number) {
                    1 -> start += it.ints
                    2 -> stop += it.ints
                    3 -> discard += it.ints
                }
            }
            return SabrContextSendingPolicy(start, stop, discard)
        }
    }
}

internal object SimpleParts {
    fun redirectUrl(bytes: ByteArray): String? {
        var url: String? = null
        ProtoReader(bytes).forEach { if (it.number == 1) url = it.string }
        return url
    }

    /** "type - code" of a SABR_ERROR part. */
    fun error(bytes: ByteArray): String {
        var type = ""
        var code = 0
        ProtoReader(bytes).forEach {
            when (it.number) {
                1 -> type = it.string
                2 -> code = it.int
            }
        }
        return "$type - $code"
    }

    /** Stream protection status: 1 OK, 2 pending, 3 rejected (attestation required). */
    fun protectionStatus(bytes: ByteArray): Int {
        var status = 0
        ProtoReader(bytes).forEach { if (it.number == 1) status = it.int }
        return status
    }

    /** Seek target of a SABR_SEEK part, in ms. */
    fun seekMs(bytes: ByteArray): Long {
        var time = 0L
        var scale = 1000
        ProtoReader(bytes).forEach {
            when (it.number) {
                1 -> time = it.long
                2 -> scale = it.int.takeIf { s -> s > 0 } ?: 1000
            }
        }
        return time * 1000 / scale
    }
}

/** What one track has already received, reported back so the server sends what comes next. */
internal data class BufferedRange(val formatId: FormatId, val startMs: Long, val durationMs: Long, val startSegment: Int, val endSegment: Int)

/** ClientInfo inside StreamerContext; [raw] (as YouTube's player sent it) wins over the fields. */
internal data class SabrClientInfo(
    val clientName: Int,
    val clientVersion: String,
    val osName: String? = null,
    val osVersion: String? = null,
    val raw: ByteArray? = null
) {
    override fun equals(other: Any?) = other is SabrClientInfo && other.clientName == clientName && other.clientVersion == clientVersion &&
        other.raw.contentEquals(raw)

    override fun hashCode() = clientName * 31 + clientVersion.hashCode()
}

/** Everything needed to encode one VideoPlaybackAbrRequest. */
internal data class SabrRequest(
    val playerTimeMs: Long,
    val elapsedWallTimeMs: Long,
    val bandwidthEstimate: Long,
    val stickyResolution: Int,
    val audioTrackId: String?,
    val initializedFormats: List<FormatId>,
    val bufferedRanges: List<BufferedRange>,
    val ustreamerConfig: ByteArray,
    val audioFormat: FormatId,
    val videoFormat: FormatId,
    val clientInfo: SabrClientInfo,
    val poToken: ByteArray?,
    val playbackCookie: ByteArray?,
    val sabrContexts: List<SabrContextUpdate>,
    val unsentSabrContexts: List<Int>
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        message(1) {
            // ClientAbrState
            int(16, stickyResolution) // lastManualSelectedResolution
            int(21, stickyResolution)
            bool(22, false) // clientViewportIsFlexible
            int(23, bandwidthEstimate)
            int(28, playerTimeMs)
            int(29, elapsedWallTimeMs) // timeSinceLastSeek
            int(34, 2) // visibility: fullscreen
            int(36, elapsedWallTimeMs)
            int(39, elapsedWallTimeMs) // timeSinceLastActionMs
            int(40, 0) // enabledTrackTypesBitfield: video and audio
            bool(46, false) // drcEnabled
            string(69, audioTrackId)
            bool(71, true) // enableSabrHostFallback
            bool(85, false) // supportsChangeType
        }
        initializedFormats.forEach { f -> message(2) { f.write(this) } }
        bufferedRanges.forEach { b ->
            message(3) {
                message(1) { b.formatId.write(this) }
                if (b.startMs != 0L) int(2, b.startMs)
                int(3, b.durationMs)
                int(4, b.startSegment)
                int(5, b.endSegment)
                message(6) {
                    int(1, b.startMs)
                    int(2, b.durationMs)
                    int(3, 1000)
                }
            }
        }
        bytes(5, ustreamerConfig)
        message(16) { audioFormat.write(this) }
        message(17) { videoFormat.write(this) }
        message(19) {
            // StreamerContext
            if (clientInfo.raw != null) {
                bytes(1, clientInfo.raw)
            } else {
                message(1) {
                    int(16, clientInfo.clientName)
                    string(17, clientInfo.clientVersion)
                    string(18, clientInfo.osName)
                    string(19, clientInfo.osVersion)
                }
            }
            bytes(2, poToken)
            bytes(3, playbackCookie)
            sabrContexts.forEach { c ->
                message(5) {
                    int(1, c.type)
                    bytes(2, c.value)
                }
            }
            packed(6, unsentSabrContexts)
        }
    }.toByteArray()

    override fun equals(other: Any?) = this === other

    override fun hashCode() = System.identityHashCode(this)
}
