package com.kidstv.core.model

/** A numbered channel (playlist) the parents put together, like cable TV. */
data class Channel(
    val id: Long = 0L,
    val name: String,
    val description: String = "",
    val channelNumber: Int = 1,
    val iconKey: String = ChannelIcons.DEFAULT_KEY,
    val colorHex: Long = ChannelIcons.DEFAULT_COLOR,
    /** Where the child stopped watching this channel (resumed on tune-in). */
    val lastVideoId: Long? = null,
    val lastPositionMs: Long = 0L,
    val lastWatchedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
)

/** A channel with its videos in programme order. */
data class ChannelWithVideos(
    val channel: Channel,
    val videos: List<Video>,
)

object ChannelIcons {
    const val DEFAULT_KEY = "tv"
    const val DEFAULT_COLOR = 0xFF38BDF8

    data class Option(val key: String, val label: String, val defaultColorHex: Long)

    val OPTIONS: List<Option> = listOf(
        Option("tv", "TV", 0xFF38BDF8),
        Option("star", "Favoritos", 0xFFF59E0B),
        Option("rocket", "Aventura", 0xFF818CF8),
        Option("music", "Música", 0xFFEC4899),
        Option("pets", "Animais", 0xFF22C55E),
        Option("book", "Histórias", 0xFFA855F7),
        Option("palette", "Arte", 0xFFF97316),
        Option("science", "Ciência", 0xFF14B8A6),
        Option("sports", "Esportes", 0xFFEF4444),
        Option("bedtime", "Dormir", 0xFF6366F1),
    )

    fun colorForKey(iconKey: String): Long = OPTIONS.firstOrNull { it.key == iconKey }?.defaultColorHex ?: DEFAULT_COLOR
}
