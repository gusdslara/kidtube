package com.kidstv.core.database.di

import android.content.Context
import androidx.room.Room
import com.kidstv.core.database.HistoryDao
import com.kidstv.core.database.KidsTvDatabase
import com.kidstv.core.database.PlaylistDao
import com.kidstv.core.database.StatsDao
import com.kidstv.core.database.VideoDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): KidsTvDatabase =
        Room.databaseBuilder(context, KidsTvDatabase::class.java, KidsTvDatabase.NAME)
            .addMigrations(*KidsTvDatabase.ALL_MIGRATIONS)
            .build()

    @Provides fun videoDao(db: KidsTvDatabase): VideoDao = db.videoDao()

    @Provides fun playlistDao(db: KidsTvDatabase): PlaylistDao = db.playlistDao()

    @Provides fun historyDao(db: KidsTvDatabase): HistoryDao = db.historyDao()

    @Provides fun statsDao(db: KidsTvDatabase): StatsDao = db.statsDao()
}
