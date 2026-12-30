package com.cadence.podcast.data.model

enum class ThemeMode(val label: String) {
    SYSTEM("Auto"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class SourceType(
    val id: String,
    val displayName: String,
    val shortName: String,
    val description: String,
    val requiresCredentials: Boolean,
    val defaultEnabled: Boolean,
    val category: String
) {
    APPLE_PODCASTS(
        id = "apple",
        displayName = "Apple Podcasts",
        shortName = "Apple",
        description = "Live directory search and regional Top Charts across millions of shows. Zero API key needed.",
        requiresCredentials = false,
        defaultEnabled = true,
        category = "Directory"
    ),
    CURATED_RSS(
        id = "curated",
        displayName = "Curated Catalog",
        shortName = "Curated",
        description = "Verified starter catalog of flagship RSS podcasts across tech, news, science, history, and culture.",
        requiresCredentials = false,
        defaultEnabled = true,
        category = "Catalog"
    ),
    FYYD(
        id = "fyyd",
        displayName = "Fyyd Open Directory",
        shortName = "Fyyd",
        description = "Community-curated open podcast search and trending index with no key required.",
        requiresCredentials = false,
        defaultEnabled = true,
        category = "Directory"
    ),
    DIRECT_RSS(
        id = "rss",
        displayName = "RSS / Atom & P2.0",
        shortName = "RSS",
        description = "Direct feed subscription, webpage RSS auto-discovery, chapters, transcripts, and funding tags.",
        requiresCredentials = false,
        defaultEnabled = true,
        category = "Protocol"
    ),
    YOUTUBE_RSS(
        id = "youtube",
        displayName = "YouTube Channels",
        shortName = "YouTube",
        description = "Follow YouTube video-podcasts via official channel and playlist Atom RSS feeds.",
        requiresCredentials = false,
        defaultEnabled = true,
        category = "Protocol"
    ),
    PODCAST_INDEX(
        id = "podcast_index",
        displayName = "Podcast Index",
        shortName = "P.Index",
        description = "Independent Podcasting 2.0 directory with value/chapter/transcript metadata. Uses free API key & secret.",
        requiresCredentials = true,
        defaultEnabled = false,
        category = "Directory"
    ),
    LISTEN_NOTES(
        id = "listen_notes",
        displayName = "Listen Notes",
        shortName = "ListenNotes",
        description = "Full-text episode and show search engine. Requires X-ListenAPI-Key.",
        requiresCredentials = true,
        defaultEnabled = false,
        category = "Directory"
    ),
    TADDY(
        id = "taddy",
        displayName = "Taddy GraphQL",
        shortName = "Taddy",
        description = "Modern GraphQL podcast search & transcripts API. Requires User ID & API Key.",
        requiresCredentials = true,
        defaultEnabled = false,
        category = "Directory"
    ),
    PRIVATE_RSS(
        id = "private_rss",
        displayName = "Private / Auth RSS",
        shortName = "Private",
        description = "Member-only feeds (Patreon, Supercast, Substack, NPR+) with HTTP Basic Auth or token URLs.",
        requiresCredentials = false,
        defaultEnabled = true,
        category = "Protocol"
    ),
    SHARE_LINKS(
        id = "share_links",
        displayName = "Platform Link Resolver",
        shortName = "Links",
        description = "Resolves shared Spotify, Pocket Casts, Overcast, and Apple URLs into open RSS feeds.",
        requiresCredentials = false,
        defaultEnabled = true,
        category = "Resolver"
    ),
    OPML(
        id = "opml",
        displayName = "OPML Import / Export",
        shortName = "OPML",
        description = "Migrate subscriptions seamlessly to and from Pocket Casts, AntennaPod, Overcast, and Apple.",
        requiresCredentials = false,
        defaultEnabled = true,
        category = "Migration"
    ),
    GPODDER_SYNC(
        id = "gpodder",
        displayName = "gPodder / Nextcloud Sync",
        shortName = "Sync",
        description = "Open-source cross-device sync for subscriptions and playback positions.",
        requiresCredentials = true,
        defaultEnabled = false,
        category = "Sync"
    ),
    LOCAL_AUDIO(
        id = "local",
        displayName = "Local Audio Files",
        shortName = "Local",
        description = "Import audiobooks, lectures, and recordings directly from device storage.",
        requiresCredentials = false,
        defaultEnabled = true,
        category = "Local"
    )
}

enum class DownloadStatus {
    NONE,
    QUEUED,
    DOWNLOADING,
    DOWNLOADED,
    FAILED
}

enum class AutoDownloadPolicy(val label: String) {
    OFF("Off"),
    WIFI_ONLY("Wi-Fi only"),
    ALWAYS("Always")
}

enum class SleepTimerOption(val label: String, val durationMs: Long?) {
    OFF("Off", null),
    MIN_5("5 min", 5 * 60_000L),
    MIN_15("15 min", 15 * 60_000L),
    MIN_30("30 min", 30 * 60_000L),
    MIN_45("45 min", 45 * 60_000L),
    MIN_60("60 min", 60 * 60_000L),
    END_OF_EPISODE("End of episode", -1L)
}

data class Podcast(
    val id: String,
    val title: String,
    val author: String,
    val description: String,
    val feedUrl: String,
    val artworkUrl: String,
    val websiteUrl: String = "",
    val genre: String = "General",
    val sourceId: String = SourceType.DIRECT_RSS.id,
    val externalId: String = "",
    val isSubscribed: Boolean = false,
    val playbackSpeedOverride: Float? = null,
    val autoDownload: Boolean = false,
    val skipIntroSeconds: Int = 0,
    val skipOutroSeconds: Int = 0,
    val fundingUrl: String = "",
    val authUsername: String = "",
    val authPassword: String = "",
    val lastUpdatedMs: Long = 0L,
    val latestEpisodeDateMs: Long = 0L
)

data class Chapter(
    val title: String,
    val startTimeMs: Long,
    val endTimeMs: Long? = null,
    val imageUrl: String? = null,
    val url: String? = null
)

data class TranscriptCue(
    val startTimeMs: Long,
    val endTimeMs: Long,
    val text: String,
    val speaker: String? = null
)

data class Episode(
    val id: String,
    val podcastId: String,
    val podcastTitle: String,
    val podcastArtworkUrl: String,
    val guid: String,
    val title: String,
    val description: String,
    val audioUrl: String,
    val mimeType: String = "audio/mpeg",
    val publishedAtMs: Long,
    val durationMs: Long,
    val positionMs: Long = 0L,
    val isPlayed: Boolean = false,
    val isSaved: Boolean = false,
    val downloadStatus: DownloadStatus = DownloadStatus.NONE,
    val localPath: String? = null,
    val fileSizeBytes: Long = 0L,
    val downloadProgress: Float = 0f,
    val chaptersUrl: String? = null,
    val transcriptUrl: String? = null,
    val transcriptType: String? = null,
    val episodeNumber: Int? = null,
    val seasonNumber: Int? = null,
    val episodeArtworkUrl: String? = null,
    val linkUrl: String? = null
) {
    val displayArtwork: String get() = episodeArtworkUrl?.takeIf { it.isNotBlank() } ?: podcastArtworkUrl
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val remainingMs: Long
        get() = (durationMs - positionMs).coerceAtLeast(0L)
    val isInProgress: Boolean
        get() = positionMs > 15_000L && !isPlayed
}

data class Bookmark(
    val id: String,
    val episodeId: String,
    val positionMs: Long,
    val note: String,
    val createdAtMs: Long
)

data class SourceConfig(
    val type: SourceType,
    val enabled: Boolean,
    val apiKey: String = "",
    val apiSecret: String = "",
    val userId: String = "",
    val serverUrl: String = "",
    val lastSyncMs: Long = 0L
) {
    val isConfigured: Boolean
        get() = when (type) {
            SourceType.PODCAST_INDEX -> apiKey.isNotBlank() && apiSecret.isNotBlank()
            SourceType.LISTEN_NOTES -> apiKey.isNotBlank()
            SourceType.TADDY -> apiKey.isNotBlank() && userId.isNotBlank()
            SourceType.GPODDER_SYNC -> serverUrl.isNotBlank() && userId.isNotBlank() && apiSecret.isNotBlank()
            else -> true
        }

    val statusLabel: String
        get() = when {
            !enabled && type.requiresCredentials && !isConfigured -> "Key needed"
            !enabled -> "Disabled"
            type.requiresCredentials && !isConfigured -> "Needs setup"
            else -> "Active"
        }
}

data class DiscoveredPodcast(
    val title: String,
    val author: String,
    val feedUrl: String,
    val artworkUrl: String,
    val description: String = "",
    val genre: String = "Podcast",
    val sourceType: SourceType,
    val externalId: String = "",
    val websiteUrl: String = "",
    val episodeCount: Int? = null,
    val rank: Int? = null,
    val latestReleaseMs: Long = 0L
)

data class CuratedPack(
    val id: String,
    val title: String,
    val subtitle: String,
    val podcasts: List<DiscoveredPodcast>
)

enum class RepeatMode(val shortLabel: String, val label: String) {
    OFF("LOOP OFF", "Off"),
    REPEAT_ALL("LOOP ALL", "Loop Queue"),
    REPEAT_ONE("LOOP ONE", "Loop Episode");

    fun next(): RepeatMode = when (this) {
        OFF -> REPEAT_ALL
        REPEAT_ALL -> REPEAT_ONE
        REPEAT_ONE -> OFF
    }
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val regionCode: String = "in",
    val defaultPlaybackSpeed: Float = 1.0f,
    val skipBackSeconds: Int = 15,
    val skipForwardSeconds: Int = 30,
    val trimSilence: Boolean = false,
    val voiceBoost: Boolean = false,
    val autoDownloadPolicy: AutoDownloadPolicy = AutoDownloadPolicy.WIFI_ONLY,
    val autoDeletePlayed: Boolean = true,
    val refreshIntervalHours: Int = 4,
    val keepLatestEpisodesPerShow: Int = 3,
    val streamOnCellular: Boolean = true,
    val continuousQueuePlayback: Boolean = true,
    val repeatMode: RepeatMode = RepeatMode.OFF
)

data class PlaybackState(
    val currentEpisode: Episode? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val trimSilence: Boolean = false,
    val voiceBoost: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val sleepTimerOption: SleepTimerOption = SleepTimerOption.OFF,
    val sleepTimerRemainingMs: Long? = null,
    val chapters: List<Chapter> = emptyList(),
    val transcriptCues: List<TranscriptCue> = emptyList(),
    val errorMessage: String? = null
)

data class Playlist(
    val id: String,
    val name: String,
    val description: String = "",
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
)

data class PlaylistWithEpisodes(
    val playlist: Playlist,
    val episodes: List<Episode>
) {
    val episodeCount: Int get() = episodes.size
    val totalDurationMs: Long get() = episodes.sumOf { it.durationMs.coerceAtLeast(0L) }
}

data class PlaybackEvent(
    val id: String,
    val episodeId: String,
    val podcastId: String,
    val podcastTitle: String,
    val durationListenedMs: Long,
    val completed: Boolean = false,
    val timestampMs: Long
)

enum class StatsPeriod(val label: String, val shortLabel: String, val dayCount: Int?) {
    TODAY("Today", "TODAY", 1),
    DAYS_7("Last 7 days", "7D", 7),
    DAYS_30("Last 30 days", "30D", 30),
    ALL("All time", "ALL", null)
}

data class DailyListeningStat(
    val dayEpochStartMs: Long,
    val label: String,
    val durationMs: Long,
    val playCount: Int
)

data class ShowListeningStat(
    val podcastId: String,
    val podcastTitle: String,
    val totalDurationMs: Long,
    val playCount: Int,
    val completedCount: Int,
    val shareFraction: Float
)

data class ListeningStats(
    val period: StatsPeriod,
    val totalListenedMs: Long,
    val playCount: Int,
    val completedCount: Int,
    val averageSessionMs: Long,
    val streakDays: Int,
    val dailyBuckets: List<DailyListeningStat>,
    val topShows: List<ShowListeningStat>
)

data class ChartRegion(val code: String, val name: String)

val SUPPORTED_REGIONS = listOf(
    ChartRegion("in", "India"),
    ChartRegion("us", "United States"),
    ChartRegion("gb", "United Kingdom"),
    ChartRegion("ca", "Canada"),
    ChartRegion("au", "Australia"),
    ChartRegion("de", "Germany"),
    ChartRegion("fr", "France"),
    ChartRegion("jp", "Japan"),
    ChartRegion("sg", "Singapore")
)
