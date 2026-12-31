package com.cadence.podcast.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PodcastDao {
    @Query("SELECT * FROM podcasts WHERE isSubscribed = 1 ORDER BY latestEpisodeDateMs DESC, title ASC")
    fun observeSubscribed(): Flow<List<PodcastEntity>>

    @Query("SELECT * FROM podcasts WHERE isSubscribed = 1 ORDER BY title ASC")
    suspend fun getSubscribedOnce(): List<PodcastEntity>

    @Query("SELECT * FROM podcasts WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<PodcastEntity?>

    @Query("SELECT * FROM podcasts WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PodcastEntity?

    @Query("SELECT * FROM podcasts WHERE feedUrl = :feedUrl LIMIT 1")
    suspend fun getByFeedUrl(feedUrl: String): PodcastEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(podcast: PodcastEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(podcast: PodcastEntity)

    @Query("UPDATE podcasts SET isSubscribed = :subscribed WHERE id = :id")
    suspend fun setSubscribed(id: String, subscribed: Boolean)

    @Query("UPDATE podcasts SET playbackSpeedOverride = :speed WHERE id = :id")
    suspend fun setSpeedOverride(id: String, speed: Float?)

    @Query("UPDATE podcasts SET autoDownload = :enabled WHERE id = :id")
    suspend fun setAutoDownload(id: String, enabled: Boolean)

    @Query("UPDATE podcasts SET skipIntroSeconds = :intro, skipOutroSeconds = :outro WHERE id = :id")
    suspend fun setSkipRules(id: String, intro: Int, outro: Int)

    @Query("UPDATE podcasts SET lastUpdatedMs = :updatedMs, latestEpisodeDateMs = :latestEpMs WHERE id = :id")
    suspend fun updateRefreshTimestamps(id: String, updatedMs: Long, latestEpMs: Long)

    @Query("UPDATE podcasts SET lastUpdatedMs = :updatedMs WHERE id = :id")
    suspend fun updateLastChecked(id: String, updatedMs: Long)

    @Query("UPDATE podcasts SET httpEtag = :etag, httpLastModified = :lastModified WHERE id = :id")
    suspend fun updateHttpCacheHeaders(id: String, etag: String, lastModified: String)

    @Query("DELETE FROM podcasts WHERE id = :id AND isSubscribed = 0")
    suspend fun deleteIfUnsubscribed(id: String)
}

@Dao
interface EpisodeDao {
    @Query(
        """
        SELECT e.id, e.podcastId, p.title AS podcastTitle, p.artworkUrl AS podcastArtworkUrl,
               e.guid, e.title, e.description, e.audioUrl, e.mimeType, e.publishedAtMs,
               e.durationMs, e.positionMs, e.isPlayed, e.isSaved, e.downloadStatus,
               e.localPath, e.fileSizeBytes, e.downloadProgress, e.chaptersUrl,
               e.transcriptUrl, e.transcriptType, e.episodeNumber, e.seasonNumber,
               e.episodeArtworkUrl, e.linkUrl
        FROM episodes e
        INNER JOIN podcasts p ON e.podcastId = p.id
        WHERE p.isSubscribed = 1
        ORDER BY e.publishedAtMs DESC
        LIMIT :limit
        """
    )
    fun observeInbox(limit: Int = 150): Flow<List<EpisodeWithPodcastRow>>

    @Query(
        """
        SELECT e.id, e.podcastId, p.title AS podcastTitle, p.artworkUrl AS podcastArtworkUrl,
               e.guid, e.title, e.description, e.audioUrl, e.mimeType, e.publishedAtMs,
               e.durationMs, e.positionMs, e.isPlayed, e.isSaved, e.downloadStatus,
               e.localPath, e.fileSizeBytes, e.downloadProgress, e.chaptersUrl,
               e.transcriptUrl, e.transcriptType, e.episodeNumber, e.seasonNumber,
               e.episodeArtworkUrl, e.linkUrl
        FROM episodes e
        INNER JOIN podcasts p ON e.podcastId = p.id
        WHERE e.podcastId = :podcastId
        ORDER BY e.publishedAtMs DESC
        """
    )
    fun observeByPodcast(podcastId: String): Flow<List<EpisodeWithPodcastRow>>

    @Query(
        """
        SELECT e.id, e.podcastId, p.title AS podcastTitle, p.artworkUrl AS podcastArtworkUrl,
               e.guid, e.title, e.description, e.audioUrl, e.mimeType, e.publishedAtMs,
               e.durationMs, e.positionMs, e.isPlayed, e.isSaved, e.downloadStatus,
               e.localPath, e.fileSizeBytes, e.downloadProgress, e.chaptersUrl,
               e.transcriptUrl, e.transcriptType, e.episodeNumber, e.seasonNumber,
               e.episodeArtworkUrl, e.linkUrl
        FROM episodes e
        INNER JOIN podcasts p ON e.podcastId = p.id
        WHERE e.downloadStatus IN ('DOWNLOADING', 'QUEUED', 'DOWNLOADED')
        ORDER BY e.publishedAtMs DESC
        """
    )
    fun observeDownloads(): Flow<List<EpisodeWithPodcastRow>>

    @Query(
        """
        SELECT e.id, e.podcastId, p.title AS podcastTitle, p.artworkUrl AS podcastArtworkUrl,
               e.guid, e.title, e.description, e.audioUrl, e.mimeType, e.publishedAtMs,
               e.durationMs, e.positionMs, e.isPlayed, e.isSaved, e.downloadStatus,
               e.localPath, e.fileSizeBytes, e.downloadProgress, e.chaptersUrl,
               e.transcriptUrl, e.transcriptType, e.episodeNumber, e.seasonNumber,
               e.episodeArtworkUrl, e.linkUrl
        FROM episodes e
        INNER JOIN podcasts p ON e.podcastId = p.id
        WHERE e.isSaved = 1
        ORDER BY e.publishedAtMs DESC
        """
    )
    fun observeSaved(): Flow<List<EpisodeWithPodcastRow>>

    @Query(
        """
        SELECT e.id, e.podcastId, p.title AS podcastTitle, p.artworkUrl AS podcastArtworkUrl,
               e.guid, e.title, e.description, e.audioUrl, e.mimeType, e.publishedAtMs,
               e.durationMs, e.positionMs, e.isPlayed, e.isSaved, e.downloadStatus,
               e.localPath, e.fileSizeBytes, e.downloadProgress, e.chaptersUrl,
               e.transcriptUrl, e.transcriptType, e.episodeNumber, e.seasonNumber,
               e.episodeArtworkUrl, e.linkUrl
        FROM episodes e
        INNER JOIN podcasts p ON e.podcastId = p.id
        WHERE e.id = :id
        LIMIT 1
        """
    )
    suspend fun getByIdWithPodcast(id: String): EpisodeWithPodcastRow?

    @Query("SELECT * FROM episodes WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): EpisodeEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNewEpisodes(episodes: List<EpisodeEntity>): List<Long>

    @Update
    suspend fun update(episode: EpisodeEntity)

    @Query("UPDATE episodes SET positionMs = :positionMs, durationMs = CASE WHEN :durationMs > 0 THEN :durationMs ELSE durationMs END WHERE id = :id")
    suspend fun updatePosition(id: String, positionMs: Long, durationMs: Long)

    @Query("UPDATE episodes SET isPlayed = :played, positionMs = CASE WHEN :played = 1 THEN durationMs ELSE 0 END WHERE id = :id")
    suspend fun setPlayed(id: String, played: Boolean)

    @Query("UPDATE episodes SET isSaved = :saved WHERE id = :id")
    suspend fun setSaved(id: String, saved: Boolean)

    @Query("UPDATE episodes SET downloadStatus = :status, downloadProgress = :progress, localPath = :localPath, fileSizeBytes = :sizeBytes WHERE id = :id")
    suspend fun updateDownloadState(id: String, status: String, progress: Float, localPath: String?, sizeBytes: Long)

    @Query("UPDATE episodes SET downloadStatus = 'NONE', downloadProgress = 0.0, localPath = NULL, fileSizeBytes = 0 WHERE downloadStatus != 'NONE' OR localPath IS NOT NULL OR fileSizeBytes != 0")
    suspend fun clearAllDownloadStates()

    @Query("DELETE FROM episodes WHERE id = :episodeId")
    suspend fun deleteById(episodeId: String)

    @Query("SELECT SUM(fileSizeBytes) FROM episodes WHERE downloadStatus = 'DOWNLOADED'")
    fun observeDownloadedBytes(): Flow<Long?>

    @Query("SELECT * FROM episodes WHERE downloadStatus = 'DOWNLOADED' AND isPlayed = 1")
    suspend fun getPlayedDownloads(): List<EpisodeEntity>

    @Query("SELECT id FROM episodes WHERE downloadStatus IN ('DOWNLOADING', 'QUEUED')")
    suspend fun getInFlightDownloadIds(): List<String>

    @Query("SELECT * FROM episodes WHERE podcastId = :podcastId ORDER BY publishedAtMs DESC LIMIT :limit")
    suspend fun getLatestForPodcast(podcastId: String, limit: Int): List<EpisodeEntity>

    @Query("SELECT podcastId, COUNT(*) AS episodeCount FROM episodes GROUP BY podcastId")
    fun observeEpisodeCountsByPodcast(): Flow<List<PodcastEpisodeCountRow>>
}

data class PodcastEpisodeCountRow(
    val podcastId: String,
    val episodeCount: Int
)

@Dao
interface QueueDao {
    @Query(
        """
        SELECT e.id, e.podcastId, p.title AS podcastTitle, p.artworkUrl AS podcastArtworkUrl,
               e.guid, e.title, e.description, e.audioUrl, e.mimeType, e.publishedAtMs,
               e.durationMs, e.positionMs, e.isPlayed, e.isSaved, e.downloadStatus,
               e.localPath, e.fileSizeBytes, e.downloadProgress, e.chaptersUrl,
               e.transcriptUrl, e.transcriptType, e.episodeNumber, e.seasonNumber,
               e.episodeArtworkUrl, e.linkUrl
        FROM queue_items q
        INNER JOIN episodes e ON q.episodeId = e.id
        INNER JOIN podcasts p ON e.podcastId = p.id
        ORDER BY q.position ASC
        """
    )
    fun observeQueue(): Flow<List<EpisodeWithPodcastRow>>

    @Query("SELECT * FROM queue_items ORDER BY position ASC")
    suspend fun getQueueItemsOnce(): List<QueueItemEntity>

    @Query("SELECT MAX(position) FROM queue_items")
    suspend fun maxPosition(): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: QueueItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<QueueItemEntity>)

    @Query("DELETE FROM queue_items WHERE episodeId = :episodeId")
    suspend fun remove(episodeId: String)

    @Query("DELETE FROM queue_items")
    suspend fun clear()

    @Transaction
    suspend fun replaceQueue(items: List<QueueItemEntity>) {
        clear()
        if (items.isNotEmpty()) {
            upsertAll(items)
        }
    }
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE episodeId = :episodeId ORDER BY positionMs ASC")
    fun observeForEpisode(episodeId: String): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface SourceConfigDao {
    @Query("SELECT * FROM source_configs")
    fun observeAll(): Flow<List<SourceConfigEntity>>

    @Query("SELECT * FROM source_configs")
    suspend fun getAllOnce(): List<SourceConfigEntity>

    @Query("SELECT * FROM source_configs WHERE sourceId = :sourceId LIMIT 1")
    suspend fun getById(sourceId: String): SourceConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(config: SourceConfigEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(configs: List<SourceConfigEntity>)
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY updatedAtMs DESC, name ASC")
    fun observeAllPlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE id = :playlistId LIMIT 1")
    fun observePlaylist(playlistId: String): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlists WHERE id = :playlistId LIMIT 1")
    suspend fun getPlaylistById(playlistId: String): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: PlaylistEntity)

    @Query("UPDATE playlists SET name = :name, description = :description, updatedAtMs = :updatedAtMs WHERE id = :playlistId")
    suspend fun updatePlaylistMeta(playlistId: String, name: String, description: String, updatedAtMs: Long)

    @Query("UPDATE playlists SET updatedAtMs = :updatedAtMs WHERE id = :playlistId")
    suspend fun touchPlaylist(playlistId: String, updatedAtMs: Long)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: String)

    @Query("SELECT * FROM playlist_items ORDER BY playlistId ASC, position ASC")
    fun observeAllItems(): Flow<List<PlaylistItemEntity>>

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY position ASC")
    suspend fun getItemsOnce(playlistId: String): List<PlaylistItemEntity>

    @Query(
        """
        SELECT e.id, e.podcastId, p.title AS podcastTitle, p.artworkUrl AS podcastArtworkUrl,
               e.guid, e.title, e.description, e.audioUrl, e.mimeType, e.publishedAtMs,
               e.durationMs, e.positionMs, e.isPlayed, e.isSaved, e.downloadStatus,
               e.localPath, e.fileSizeBytes, e.downloadProgress, e.chaptersUrl,
               e.transcriptUrl, e.transcriptType, e.episodeNumber, e.seasonNumber,
               e.episodeArtworkUrl, e.linkUrl
        FROM playlist_items pi
        INNER JOIN episodes e ON pi.episodeId = e.id
        INNER JOIN podcasts p ON e.podcastId = p.id
        WHERE pi.playlistId = :playlistId
        ORDER BY pi.position ASC
        """
    )
    fun observeEpisodesForPlaylist(playlistId: String): Flow<List<EpisodeWithPodcastRow>>

    @Query(
        """
        SELECT e.id, e.podcastId, p.title AS podcastTitle, p.artworkUrl AS podcastArtworkUrl,
               e.guid, e.title, e.description, e.audioUrl, e.mimeType, e.publishedAtMs,
               e.durationMs, e.positionMs, e.isPlayed, e.isSaved, e.downloadStatus,
               e.localPath, e.fileSizeBytes, e.downloadProgress, e.chaptersUrl,
               e.transcriptUrl, e.transcriptType, e.episodeNumber, e.seasonNumber,
               e.episodeArtworkUrl, e.linkUrl
        FROM playlist_items pi
        INNER JOIN episodes e ON pi.episodeId = e.id
        INNER JOIN podcasts p ON e.podcastId = p.id
        WHERE pi.playlistId = :playlistId
        ORDER BY pi.position ASC
        """
    )
    suspend fun getEpisodesForPlaylistOnce(playlistId: String): List<EpisodeWithPodcastRow>

    @Query("SELECT MAX(position) FROM playlist_items WHERE playlistId = :playlistId")
    suspend fun maxItemPosition(playlistId: String): Int?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItemIgnore(item: PlaylistItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItems(items: List<PlaylistItemEntity>)

    @Query("DELETE FROM playlist_items WHERE playlistId = :playlistId AND episodeId = :episodeId")
    suspend fun removeItem(playlistId: String, episodeId: String)

    @Query("DELETE FROM playlist_items WHERE playlistId = :playlistId")
    suspend fun clearItems(playlistId: String)

    @Query(
        """
        SELECT pi.playlistId AS playlistId,
               e.id, e.podcastId, p.title AS podcastTitle, p.artworkUrl AS podcastArtworkUrl,
               e.guid, e.title, e.description, e.audioUrl, e.mimeType, e.publishedAtMs,
               e.durationMs, e.positionMs, e.isPlayed, e.isSaved, e.downloadStatus,
               e.localPath, e.fileSizeBytes, e.downloadProgress, e.chaptersUrl,
               e.transcriptUrl, e.transcriptType, e.episodeNumber, e.seasonNumber,
               e.episodeArtworkUrl, e.linkUrl
        FROM playlist_items pi
        INNER JOIN episodes e ON pi.episodeId = e.id
        INNER JOIN podcasts p ON e.podcastId = p.id
        ORDER BY pi.playlistId ASC, pi.position ASC
        """
    )
    fun observeAllPlaylistEpisodes(): Flow<List<PlaylistEpisodeJoinRow>>

    @Query("SELECT playlistId FROM playlist_items WHERE episodeId = :episodeId")
    fun observePlaylistIdsContaining(episodeId: String): Flow<List<String>>

    @Transaction
    suspend fun replacePlaylistItems(playlistId: String, items: List<PlaylistItemEntity>, updatedAtMs: Long) {
        clearItems(playlistId)
        if (items.isNotEmpty()) {
            upsertItems(items)
        }
        touchPlaylist(playlistId, updatedAtMs)
    }
}

@Dao
interface PlaybackEventDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: PlaybackEventEntity)

    @Query("SELECT * FROM playback_events ORDER BY timestampMs DESC")
    fun observeAll(): Flow<List<PlaybackEventEntity>>

    @Query("DELETE FROM playback_events")
    suspend fun clearAll()
}
