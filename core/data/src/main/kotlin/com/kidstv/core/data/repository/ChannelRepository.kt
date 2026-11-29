package com.kidstv.core.data.repository

import com.kidstv.core.database.PlaylistDao
import com.kidstv.core.database.PlaylistEntity
import com.kidstv.core.database.asModel
import com.kidstv.core.model.ChannelIcons
import com.kidstv.core.model.ChannelWithVideos
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject
import javax.inject.Singleton

/** Numbered channels (playlists) and their programme order. */
@Singleton
class ChannelRepository @Inject constructor(private val dao: PlaylistDao) {

    val channels: Flow<List<ChannelWithVideos>> = combine(dao.observeAllWithVideos(), dao.observeAllCrossRefs()) { playlists, refs ->
        val byPlaylist = refs.groupBy { it.playlistId }
        playlists.map { pwv ->
            pwv.asModel(byPlaylist[pwv.playlist.id].orEmpty().associate { it.videoId to it.position })
        }
    }

    suspend fun getAll(): List<ChannelWithVideos> = dao.getAllWithVideosOnce().map { pwv ->
        pwv.asModel(dao.getCrossRefsForPlaylist(pwv.playlist.id).associate { it.videoId to it.position })
    }

    /** Creates a channel; without a number it takes the next free one. Returns its id. */
    suspend fun create(name: String, description: String = "", channelNumber: Int? = null, iconKey: String = ChannelIcons.DEFAULT_KEY): Long? {
        val clean = name.trim().takeIf(String::isNotEmpty) ?: return null
        val number = channelNumber?.takeIf { it > 0 } ?: (dao.getMaxChannelNumber() + 1)
        return dao.insertPlaylist(
            PlaylistEntity(
                name = clean,
                description = description.trim(),
                channelNumber = number,
                iconKey = iconKey,
                colorHex = ChannelIcons.colorForKey(iconKey),
            ),
        )
    }

    suspend fun update(channelId: Long, name: String, description: String = "", channelNumber: Int, iconKey: String) {
        val clean = name.trim().takeIf(String::isNotEmpty) ?: return
        dao.updateChannelInfo(channelId, clean, description.trim(), channelNumber.coerceAtLeast(1), iconKey, ChannelIcons.colorForKey(iconKey))
    }

    suspend fun delete(channelId: Long) = dao.deletePlaylist(channelId)

    suspend fun addVideo(channelId: Long, videoId: Long) = dao.appendVideo(channelId, videoId, System.currentTimeMillis())

    suspend fun removeVideo(channelId: Long, videoId: Long) = dao.removeVideoFromPlaylist(channelId, videoId)

    suspend fun moveVideo(channelId: Long, videoId: Long, moveUp: Boolean) = dao.moveVideo(channelId, videoId, moveUp)

    /** Remembers where the child stopped watching this channel. */
    suspend fun savePlaybackState(channelId: Long, videoId: Long?, positionMs: Long) =
        dao.updateChannelPlaybackState(channelId, videoId, positionMs.coerceAtLeast(0L), System.currentTimeMillis())
}
