package com.kidstv.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.kidstv.core.model.DownloadStatus
import com.kidstv.core.model.VideoSourceType

internal class Converters {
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

/**
 * Schema v3 is the one shipped in 1.3.1; v2.0 keeps it unchanged so the update is in place.
 * Any future change must add a Migration here and a test in DatabaseMigrationTest.
 */
@Database(
    entities = [
        VideoEntity::class,
        PlaylistEntity::class,
        PlaylistVideoCrossRef::class,
        WatchHistoryEntity::class,
        VideoStatsEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class KidsTvDatabase : RoomDatabase() {
    abstract fun videoDao(): VideoDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun historyDao(): HistoryDao
    abstract fun statsDao(): StatsDao

    companion object {
        const val NAME = "kidstv.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlists ADD COLUMN channelNumber INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE playlists ADD COLUMN iconKey TEXT NOT NULL DEFAULT 'tv'")
                db.execSQL("ALTER TABLE playlists ADD COLUMN colorHex INTEGER NOT NULL DEFAULT 4281909240")
                db.execSQL("ALTER TABLE playlists ADD COLUMN lastVideoId INTEGER")
                db.execSQL("ALTER TABLE playlists ADD COLUMN lastPositionMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playlists ADD COLUMN lastWatchedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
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
                    """.trimIndent(),
                )
            }
        }

        val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
    }
}
