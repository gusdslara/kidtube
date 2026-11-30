package com.kidstv.core.download.di

import com.kidstv.core.data.download.DownloadScheduler
import com.kidstv.core.download.WorkManagerDownloadScheduler
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
interface DownloadModule {
    @Binds
    fun scheduler(impl: WorkManagerDownloadScheduler): DownloadScheduler
}
