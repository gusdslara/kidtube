package com.kidstv.app.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

object Formatters {

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.getDefault(), "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.getDefault(), "%.1f MB", bytes / mb)
            else -> "${(bytes / kb).roundToInt().coerceAtLeast(1)} KB"
        }
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "0:00"
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatTimestamp(timestampMs: Long): String {
        val sdf = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
        return sdf.format(Date(timestampMs))
    }

    /** Contagem curta no estilo do YouTube em pt-BR: 950, 1,2 mil, 3,4 mi, 1,1 bi. */
    fun compactCount(n: Long): String {
        val br = Locale.forLanguageTag("pt-BR")
        fun fmt(v: Double, suffix: String) =
            (if (v < 10) String.format(br, "%.1f", v).removeSuffix(",0") else v.toLong().toString()) + " " + suffix
        return when {
            n >= 1_000_000_000L -> fmt(n / 1e9, "bi")
            n >= 1_000_000L -> fmt(n / 1e6, "mi")
            n >= 1_000L -> fmt(n / 1e3, "mil")
            else -> n.coerceAtLeast(0).toString()
        }
    }
}
