package com.cadence.podcast.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "podcasts",
    indices = [Index(value = ["feedUrl"], unique = true)]
)
data class PodcastEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String,
    val description: String,
    val feedUrl: String,
    val artworkUrl: String,
    val websiteUrl: String,
    val genre: String,
    val sourceId: String,
    val externalId: String,
    val isSubscribed: Boolean,
    val playbackSpeedOverride: Float?,
    val autoDownload: Boolean,
    val skipIntroSeconds: Int,
    val skipOutroSeconds: Int,
    val fundingUrl: String,
    val authUsername: String,
    val authPassword: String,
    val lastUpdatedMs: Long,
    val latestEpisodeDateMs: Long,
    val httpEtag: String = "",
    val httpLastModified: String = ""
)

@Entity(
    tableName = "episodes",
    foreignKeys = [
        ForeignKey(
            entity = PodcastEntity::class,
            parentColumns = ["id"],
            childColumns = ["podcastId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["podcastId"]),
        Index(value = ["publishedAtMs"]),
        Index(value = ["guid"])
    ]
)
data class EpisodeEntity(
    @PrimaryKey val id: String,
    val podcastId: String,
    val guid: String,
    val title: String,
    val description: String,
    val audioUrl: String,
    val mimeType: String,
    val publishedAtMs: Long,
    val durationMs: Long,
    val positionMs: Long,
    val isPlayed: Boolean,
    val isSaved: Boolean,
    val downloadStatus: String,
    val localPath: String?,
    val fileSizeBytes: Long,
    val downloadProgress: Float,
    val chaptersUrl: String?,
    val transcriptUrl: String?,
    val transcriptType: String?,
    val episodeNumber: Int?,
    val seasonNumber: Int?,
    val episodeArtworkUrl: String?,
    val linkUrl: String?
)

@Entity(
    tableName = "queue_items",
    foreignKeys = [
        ForeignKey(
            entity = EpisodeEntity::class,
            parentColumns = ["id"],
            childColumns = ["episodeId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["position"])]
)
data class QueueItemEntity(
    @PrimaryKey val episodeId: String,
    val position: Int,
    val addedAtMs: Long
)

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = EpisodeEntity::class,
            parentColumns = ["id"],
            childColumns = ["episodeId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["episodeId"])]
)
data class BookmarkEntity(
    @PrimaryKey val id: String,
    val episodeId: String,
    val positionMs: Long,
    val note: String,
    val createdAtMs: Long
)

@Entity(tableName = "source_configs")
data class SourceConfigEntity(
    @PrimaryKey val sourceId: String,
    val enabled: Boolean,
    val apiKey: String,
    val apiSecret: String,
    val userId: String,
    val serverUrl: String,
    val lastSyncMs: Long
)

data class EpisodeWithPodcastRow(
    val id: String,
    val podcastId: String,
    val podcastTitle: String,
    val podcastArtworkUrl: String,
    val guid: String,
    val title: String,
    val description: String,
    val audioUrl: String,
    val mimeType: String,
    val publishedAtMs: Long,
    val durationMs: Long,
    val positionMs: Long,
    val isPlayed: Boolean,
    val isSaved: Boolean,
    val downloadStatus: String,
    val localPath: String?,
    val fileSizeBytes: Long,
    val downloadProgress: Float,
    val chaptersUrl: String?,
    val transcriptUrl: String?,
    val transcriptType: String?,
    val episodeNumber: Int?,
    val seasonNumber: Int?,
    val episodeArtworkUrl: String?,
    val linkUrl: String?
)

data class PlaylistEpisodeJoinRow(
    val playlistId: String,
    val id: String,
    val podcastId: String,
    val podcastTitle: String,
    val podcastArtworkUrl: String,
    val guid: String,
    val title: String,
    val description: String,
    val audioUrl: String,
    val mimeType: String,
    val publishedAtMs: Long,
    val durationMs: Long,
    val positionMs: Long,
    val isPlayed: Boolean,
    val isSaved: Boolean,
    val downloadStatus: String,
    val localPath: String?,
    val fileSizeBytes: Long,
    val downloadProgress: Float,
    val chaptersUrl: String?,
    val transcriptUrl: String?,
    val transcriptType: String?,
    val episodeNumber: Int?,
    val seasonNumber: Int?,
    val episodeArtworkUrl: String?,
    val linkUrl: String?
)

@Entity(
    tableName = "playlists",
    indices = [Index(value = ["updatedAtMs"])]
)
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Entity(
    tableName = "playlist_items",
    primaryKeys = ["playlistId", "episodeId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = EpisodeEntity::class,
            parentColumns = ["id"],
            childColumns = ["episodeId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["playlistId", "position"]),
        Index(value = ["episodeId"])
    ]
)
data class PlaylistItemEntity(
    val playlistId: String,
    val episodeId: String,
    val position: Int,
    val addedAtMs: Long
)

@Entity(
    tableName = "playback_events",
    indices = [
        Index(value = ["timestampMs"]),
        Index(value = ["podcastId"])
    ]
)
data class PlaybackEventEntity(
    @PrimaryKey val id: String,
    val episodeId: String,
    val podcastId: String,
    val podcastTitle: String,
    val durationListenedMs: Long,
    val completed: Boolean,
    val timestampMs: Long
)
