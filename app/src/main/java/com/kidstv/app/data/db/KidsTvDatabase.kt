package com.kidstv.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Converters {
    @TypeConverter
    fun fromSourceType(value: VideoSourceType): String = value.name

    @TypeConverter
    fun toSourceType(value: String): VideoSourceType = VideoSourceType.valueOf(value)

    @TypeConverter
    fun fromDownloadStatus(value: DownloadStatus): String = value.name

    @TypeConverter
    fun toDownloadStatus(value: String): DownloadStatus =
        runCatching { DownloadStatus.valueOf(value) }.getOrDefault(DownloadStatus.NONE)
}

@Database(
    entities = [
        VideoEntity::class,
        PlaylistEntity::class,
        PlaylistVideoCrossRef::class,
        WatchHistoryEntity::class,
        VideoStatsEntity::class
    ],
    version = 3,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class KidsTvDatabase : RoomDatabase() {
    abstract fun videoDao(): VideoDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun historyDao(): HistoryDao
    abstract fun statsDao(): StatsDao

    companion object {
        @Volatile
        private var INSTANCE: KidsTvDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlists ADD COLUMN channelNumber INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE playlists ADD COLUMN iconKey TEXT NOT NULL DEFAULT 'tv'")
                db.execSQL("ALTER TABLE playlists ADD COLUMN colorHex INTEGER NOT NULL DEFAULT 4281909240")
                db.execSQL("ALTER TABLE playlists ADD COLUMN lastVideoId INTEGER")
                db.execSQL("ALTER TABLE playlists ADD COLUMN lastPositionMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playlists ADD COLUMN lastWatchedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE videos ADD COLUMN downloadStatus TEXT NOT NULL DEFAULT 'NONE'")
                db.execSQL("ALTER TABLE videos ADD COLUMN downloadError TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS video_stats (
                        videoId INTEGER NOT NULL PRIMARY KEY,
                        rating INTEGER NOT NULL,
                        ratedAt INTEGER NOT NULL,
                        playCount INTEGER NOT NULL,
                        completedCount INTEGER NOT NULL,
                        skipCount INTEGER NOT NULL,
                        totalWatchMs INTEGER NOT NULL,
                        lastPlayedAt INTEGER NOT NULL,
                        FOREIGN KEY(videoId) REFERENCES videos(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): KidsTvDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KidsTvDatabase::class.java,
                    "kidstv.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
