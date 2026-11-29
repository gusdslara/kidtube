package com.kidstv.core.data.download

import kotlinx.coroutines.flow.Flow

/** Background downloads of YouTube videos for offline play (implemented with WorkManager). */
interface DownloadScheduler {
    /** Progress (0..1) of running downloads, by video id. */
    val progress: Flow<Map<Long, Float>>

    /** One-off messages for the user ("Baixado: …", failures). */
    val events: Flow<String>

    fun enqueue(videoId: Long)

    /** Cancels and waits until the worker has stopped. */
    suspend fun cancel(videoId: Long)

    /** Re-enqueues downloads that were queued or running when the app was killed. */
    suspend fun resumePending()
}
