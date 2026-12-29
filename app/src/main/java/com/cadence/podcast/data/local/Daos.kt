package com.cadence.podcast.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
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
        WHERE e.positionMs > 15000 AND e.isPlayed = 0
        ORDER BY e.publishedAtMs DESC
        """
    )
    fun observeInProgress(): Flow<List<EpisodeWithPodcastRow>>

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

    @Query("SELECT SUM(fileSizeBytes) FROM episodes WHERE downloadStatus = 'DOWNLOADED'")
    fun observeDownloadedBytes(): Flow<Long?>

    @Query("SELECT * FROM episodes WHERE downloadStatus = 'DOWNLOADED' AND isPlayed = 1")
    suspend fun getPlayedDownloads(): List<EpisodeEntity>

    @Query("SELECT * FROM episodes WHERE podcastId = :podcastId ORDER BY publishedAtMs DESC LIMIT :limit")
    suspend fun getLatestForPodcast(podcastId: String, limit: Int): List<EpisodeEntity>
}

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
