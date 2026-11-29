package com.kidstv.core.data.repository

import com.kidstv.core.common.di.Dispatcher
import com.kidstv.core.common.di.KidDispatchers
import com.kidstv.core.data.storage.DeviceStorageManager
import com.kidstv.core.model.StorageSnapshot
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StorageRepository @Inject constructor(
    private val manager: DeviceStorageManager,
    private val parental: ParentalRepository,
    videos: VideoRepository,
    @param:Dispatcher(KidDispatchers.IO) io: CoroutineDispatcher,
) {
    /** Device space and the parents' quota, refreshed whenever local videos or the quota change. */
    val snapshot: Flow<StorageSnapshot> = combine(
        videos.localVideosSizeBytes,
        parental.settings.map { it.storageQuotaMb }.distinctUntilChanged(),
    ) { _, quota -> manager.getSnapshot(quota) }.flowOn(io)

    suspend fun current(): StorageSnapshot = manager.getSnapshot(parental.current().storageQuotaMb)
}
