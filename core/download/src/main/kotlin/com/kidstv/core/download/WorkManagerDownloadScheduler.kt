package com.kidstv.core.download

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import com.kidstv.core.common.di.ApplicationScope
import com.kidstv.core.data.download.DownloadScheduler
import com.kidstv.core.data.repository.VideoRepository
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn

@Singleton
class WorkManagerDownloadScheduler @Inject constructor(
    @ApplicationContext context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    // Lazy: VideoRepository itself depends on the scheduler.
    private val videos: Lazy<VideoRepository>
) : DownloadScheduler {
    private val workManager = WorkManager.getInstance(context)
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val events: Flow<String> = _events.asSharedFlow()

    /** States seen running in this process: only their endings become messages (no stale toasts). */
    private val active = mutableSetOf<String>()

    private val infos = workManager.getWorkInfosByTagFlow(TAG)
        .onEach { list ->
            list.forEach { info ->
                val key = info.id.toString()
                if (!info.state.isFinished) {
                    active += key
                } else if (active.remove(key)) {
                    info.outputData.getString(DownloadWorker.KEY_MESSAGE)?.let(_events::tryEmit)
                }
            }
        }
        .shareIn(scope, SharingStarted.Eagerly, replay = 1)

    override val progress: Flow<Map<Long, Float>> = infos.map { list ->
        list.filter { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }
            .mapNotNull { info -> videoIdOf(info)?.let { it to info.progress.getFloat(DownloadWorker.KEY_PROGRESS, 0f) } }
            .toMap()
    }

    override fun enqueue(videoId: Long) {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_VIDEO_ID to videoId))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresStorageNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(TAG)
            .addTag(videoTag(videoId))
            .build()
        // KEEP: tapping "download" twice does not restart a running download.
        workManager.enqueueUniqueWork(uniqueName(videoId), ExistingWorkPolicy.KEEP, request)
    }

    override suspend fun cancel(videoId: Long) {
        workManager.cancelUniqueWork(uniqueName(videoId)).await()
    }

    override suspend fun resumePending() {
        // v1 kept its own queue: anything it left queued or running is handed to WorkManager.
        videos.get().pendingDownloads().forEach { enqueue(it.id) }
    }

    private fun videoIdOf(info: WorkInfo): Long? =
        info.tags.firstOrNull { it.startsWith(VIDEO_TAG_PREFIX) }?.removePrefix(VIDEO_TAG_PREFIX)?.toLongOrNull()

    companion object {
        private const val TAG = "kidtube-download"
        private const val VIDEO_TAG_PREFIX = "video:"
        private fun videoTag(id: Long) = "$VIDEO_TAG_PREFIX$id"
        private fun uniqueName(id: Long) = "download-$id"
    }
}
