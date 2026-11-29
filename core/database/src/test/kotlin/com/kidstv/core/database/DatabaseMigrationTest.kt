package com.kidstv.core.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.kidstv.core.model.DownloadStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Families update in place: a database written by v1.0 (schema 1) or v1.2 (schema 2) must open in
 * v2 with every video, channel and history entry intact. Room validates the migrated schema
 * against the exported v3 schema when it opens, so a wrong migration fails here.
 */
@RunWith(RobolectricTestRunner::class)
class DatabaseMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "migration-test.db"

    @After
    fun tearDown() {
        context.deleteDatabase(name)
    }

    private fun createLegacy(version: Int, schema: List<String>, seed: SupportSQLiteDatabase.() -> Unit) {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(
                object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        schema.forEach(db::execSQL)
                        db.seed()
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                },
            ).build(),
        )
        helper.writableDatabase.close()
        helper.close()
    }

    private fun open() = Room.databaseBuilder(context, KidsTvDatabase::class.java, name)
        .addMigrations(*KidsTvDatabase.ALL_MIGRATIONS)
        .allowMainThreadQueries()
        .build()

    @Test
    fun migratesVersion1WithAllData() = runTest {
        createLegacy(1, V1_SCHEMA) {
            execSQL("INSERT INTO videos VALUES (1,'Cartoon','Kids','YOUTUBE','abc12345678','https://youtu.be/abc12345678',NULL,NULL,0,60000,'MOBILE',1000)")
            execSQL("INSERT INTO playlists VALUES (1,'Manhã','',2000)")
            execSQL("INSERT INTO playlist_videos VALUES (1,1,0,2000)")
            execSQL("INSERT INTO watch_history VALUES (1,1,3000,15000,60000)")
        }
        val db = open()
        val video = db.videoDao().getById(1)!!
        assertEquals("Cartoon", video.title)
        assertEquals(DownloadStatus.NONE, video.downloadStatus)
        assertNull(video.downloadError)
        val channel = db.playlistDao().getAllWithVideosOnce().single()
        assertEquals(1, channel.playlist.channelNumber)
        assertEquals("tv", channel.playlist.iconKey)
        assertEquals(listOf(1L), channel.videos.map { it.id })
        assertEquals(15_000L, db.historyDao().getForVideo(1)!!.lastPositionMs)
        assertEquals(emptyList<VideoStatsEntity>(), db.statsDao().observeAll().first())
        db.close()
    }

    @Test
    fun migratesVersion2KeepingChannelState() = runTest {
        createLegacy(2, V2_SCHEMA) {
            execSQL("INSERT INTO videos VALUES (7,'Song','Kids','YOUTUBE','xyz12345678',NULL,NULL,NULL,0,0,'TV',1000)")
            execSQL("INSERT INTO playlists VALUES (3,'Música','',5,'music',4293673033,7,42000,9000,2000)")
        }
        val db = open()
        val channel = db.playlistDao().getPlaylistById(3)!!
        assertEquals(5, channel.channelNumber)
        assertEquals(7L, channel.lastVideoId)
        assertEquals(42_000L, channel.lastPositionMs)
        db.statsDao().upsert(VideoStatsEntity(videoId = 7, rating = 1))
        assertEquals(1, db.statsDao().get(7)!!.rating)
        db.close()
    }

    @Test
    fun moveVideoRenumbersTheProgramme() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, KidsTvDatabase::class.java).allowMainThreadQueries().build()
        val videoIds = (1..3).map { db.videoDao().insert(VideoEntity(title = "v$it", sourceType = com.kidstv.core.model.VideoSourceType.YOUTUBE)) }
        val channel = db.playlistDao().insertPlaylist(PlaylistEntity(name = "c"))
        videoIds.forEach { db.playlistDao().appendVideo(channel, it, 0L) }
        db.playlistDao().moveVideo(channel, videoIds[2], moveUp = true)
        assertEquals(listOf(videoIds[0], videoIds[2], videoIds[1]), db.playlistDao().getCrossRefsForPlaylist(channel).map { it.videoId })
        db.close()
    }

    private companion object {
        val SHARED = listOf(
            "CREATE TABLE playlist_videos (playlistId INTEGER NOT NULL, videoId INTEGER NOT NULL, position INTEGER NOT NULL, addedAt INTEGER NOT NULL, PRIMARY KEY(playlistId, videoId), FOREIGN KEY(playlistId) REFERENCES playlists(id) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(videoId) REFERENCES videos(id) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX index_playlist_videos_videoId ON playlist_videos (videoId)",
            "CREATE INDEX index_playlist_videos_playlistId ON playlist_videos (playlistId)",
            "CREATE TABLE watch_history (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, videoId INTEGER NOT NULL, watchedAt INTEGER NOT NULL, lastPositionMs INTEGER NOT NULL, durationMs INTEGER NOT NULL, FOREIGN KEY(videoId) REFERENCES videos(id) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE UNIQUE INDEX index_watch_history_videoId ON watch_history (videoId)",
        )
        const val VIDEOS_V1 = "CREATE TABLE videos (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, channelOrAuthor TEXT, sourceType TEXT NOT NULL, youtubeId TEXT, youtubeUrl TEXT, localFilePath TEXT, thumbnailPathOrUrl TEXT, fileSizeBytes INTEGER NOT NULL, durationMs INTEGER NOT NULL, addedFrom TEXT NOT NULL, createdAt INTEGER NOT NULL)"
        val V1_SCHEMA = listOf(
            VIDEOS_V1,
            "CREATE TABLE playlists (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, description TEXT NOT NULL, createdAt INTEGER NOT NULL)",
        ) + SHARED
        val V2_SCHEMA = listOf(
            VIDEOS_V1,
            "CREATE TABLE playlists (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, description TEXT NOT NULL, channelNumber INTEGER NOT NULL, iconKey TEXT NOT NULL, colorHex INTEGER NOT NULL, lastVideoId INTEGER, lastPositionMs INTEGER NOT NULL, lastWatchedAt INTEGER NOT NULL, createdAt INTEGER NOT NULL)",
        ) + SHARED
    }
}
