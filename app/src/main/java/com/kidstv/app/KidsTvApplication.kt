package com.kidstv.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.kidstv.core.common.di.ApplicationScope
import com.kidstv.core.data.download.DownloadScheduler
import com.kidstv.core.data.session.UserMessages
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@HiltAndroidApp
class KidsTvApplication : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var downloads: DownloadScheduler

    @Inject lateinit var messages: UserMessages

    @Inject @ApplicationScope
    lateinit var appScope: CoroutineScope

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            // Downloads v1 left queued or running continue under WorkManager.
            downloads.resumePending()
        }
        appScope.launch { downloads.events.collect(messages::show) }
    }
}
