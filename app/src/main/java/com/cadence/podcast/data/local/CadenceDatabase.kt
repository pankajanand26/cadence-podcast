package com.cadence.podcast.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PodcastEntity::class,
        EpisodeEntity::class,
        QueueItemEntity::class,
        BookmarkEntity::class,
        SourceConfigEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        PlaybackEventEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class CadenceDatabase : RoomDatabase() {
    abstract fun podcastDao(): PodcastDao
    abstract fun episodeDao(): EpisodeDao
    abstract fun queueDao(): QueueDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun sourceConfigDao(): SourceConfigDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun playbackEventDao(): PlaybackEventDao

    companion object {
        @Volatile
        private var instance: CadenceDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playlists` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_playlists_updatedAtMs` ON `playlists` (`updatedAtMs`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playlist_items` (
                        `playlistId` TEXT NOT NULL,
                        `episodeId` TEXT NOT NULL,
                        `position` INTEGER NOT NULL,
                        `addedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`playlistId`, `episodeId`),
                        FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`episodeId`) REFERENCES `episodes`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_playlist_items_playlistId_position` ON `playlist_items` (`playlistId`, `position`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_playlist_items_episodeId` ON `playlist_items` (`episodeId`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playback_events` (
                        `id` TEXT NOT NULL,
                        `episodeId` TEXT NOT NULL,
                        `podcastId` TEXT NOT NULL,
                        `podcastTitle` TEXT NOT NULL,
                        `durationListenedMs` INTEGER NOT NULL,
                        `completed` INTEGER NOT NULL,
                        `timestampMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_playback_events_timestampMs` ON `playback_events` (`timestampMs`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_playback_events_podcastId` ON `playback_events` (`podcastId`)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `podcasts` ADD COLUMN `httpEtag` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `podcasts` ADD COLUMN `httpLastModified` TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): CadenceDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CadenceDatabase::class.java,
                    "cadence.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
