package com.kidstv.feature.remote

import com.kidstv.core.data.repository.ParentalRepository
import com.kidstv.core.data.repository.WatchRepository
import com.kidstv.core.data.session.UserMessages
import com.kidstv.core.model.Video
import com.kidstv.core.network.TvRemoteClient
import com.kidstv.core.player.PlaybackRouter
import com.kidstv.core.player.PlaybackRouter.Route
import javax.inject.Inject

/**
 * On a phone in TV mode videos never play on the phone: they play on the mirrored TV, or are
 * sent to a paired KidTube Android TV; with neither, the parents are told how to connect one.
 */
class TvModePlaybackRouter @Inject constructor(
    private val connection: TvConnection,
    private val parental: ParentalRepository,
    private val remote: TvRemoteClient,
    private val watch: WatchRepository,
    private val messages: UserMessages,
) : PlaybackRouter {
    override suspend fun route(video: Video, startMs: Long): Route {
        val settings = parental.settings.value
        if (connection.isAndroidTv || !settings.forceTvListOnlyMode) return Route.Local
        if (connection.display.value != null) return Route.Local
        val tvUrl = settings.pairedTvBaseUrl
        if (tvUrl.isNullOrBlank()) {
            messages.show("Modo Só TV ativo: conecte o Miracast ou pareie sua Android TV para reproduzir na TV.")
            return Route.Handled(clearCurrent = true)
        }
        if (!video.isYouTube) {
            messages.show("Vídeos locais do celular tocam na TV via Miracast ou após enviar para a TV via QR Code.")
            return Route.Handled(clearCurrent = true)
        }
        remote.playYouTubeOnTv(tvUrl, video.youtubeUrl ?: video.youtubeId.orEmpty(), video.title).fold(
            onSuccess = {
                messages.show("Enviado para a Android TV: ${video.title}")
                watch.recordProgress(video.id, startMs, video.durationMs)
            },
            onFailure = { messages.show(it.message ?: "Não foi possível enviar para a TV.") },
        )
        return Route.Handled(clearCurrent = false)
    }
}
