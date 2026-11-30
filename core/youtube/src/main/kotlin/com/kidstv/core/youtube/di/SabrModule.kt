package com.kidstv.core.youtube.di

import com.kidstv.core.youtube.RestrictedStreams
import com.kidstv.core.youtube.internal.sabr.SabrResolver
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class SabrModule {
    @Binds abstract fun restrictedStreams(impl: SabrResolver): RestrictedStreams
}
