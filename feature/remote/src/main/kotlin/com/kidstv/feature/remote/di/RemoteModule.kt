package com.kidstv.feature.remote.di

import com.kidstv.core.player.PlaybackRouter
import com.kidstv.feature.remote.TvModePlaybackRouter
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
interface RemoteModule {
    @Binds
    fun playbackRouter(impl: TvModePlaybackRouter): PlaybackRouter
}
