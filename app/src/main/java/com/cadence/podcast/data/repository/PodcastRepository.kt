package com.cadence.podcast.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.OpenableColumns
import com.cadence.podcast.data.domain.AutoDownloadPolicyEvaluator
import com.cadence.podcast.data.domain.PlaylistOperations
import com.cadence.podcast.data.domain.QueueOperations
import com.cadence.podcast.data.domain.StreamingPolicyEvaluator
import com.cadence.podcast.data.domain.SubscriptionMatcher
import com.cadence.podcast.data.local.BookmarkDao
import com.cadence.podcast.data.local.BookmarkEntity
import com.cadence.podcast.data.local.EpisodeDao
import com.cadence.podcast.data.local.EpisodeEntity
import com.cadence.podcast.data.local.EpisodeWithPodcastRow
import com.cadence.podcast.data.local.PlaybackEventDao
import com.cadence.podcast.data.local.PlaybackEventEntity
import com.cadence.podcast.data.local.PlaylistDao
import com.cadence.podcast.data.local.PlaylistEntity
import com.cadence.podcast.data.local.PlaylistEpisodeJoinRow
import com.cadence.podcast.data.local.PlaylistItemEntity
import com.cadence.podcast.data.local.PodcastDao
import com.cadence.podcast.data.local.PodcastEntity
import com.cadence.podcast.data.local.QueueDao
import com.cadence.podcast.data.local.QueueItemEntity
import com.cadence.podcast.data.local.SettingsDataStore
import com.cadence.podcast.data.local.SourceConfigDao
import com.cadence.podcast.data.local.SourceConfigEntity
import com.cadence.podcast.data.model.AppSettings
import com.cadence.podcast.data.model.AutoDownloadPolicy
import com.cadence.podcast.data.model.Bookmark
import com.cadence.podcast.data.model.Chapter
import com.cadence.podcast.data.model.DiscoveredPodcast
import com.cadence.podcast.data.model.DownloadStatus
import com.cadence.podcast.data.model.Episode
import com.cadence.podcast.data.model.PlaybackEvent
import com.cadence.podcast.data.model.Playlist
import com.cadence.podcast.data.model.PlaylistWithEpisodes
import com.cadence.podcast.data.model.Podcast
import com.cadence.podcast.data.model.RepeatMode
import com.cadence.podcast.data.model.SourceConfig
import com.cadence.podcast.data.model.SourceType
import com.cadence.podcast.data.model.TranscriptCue
import com.cadence.podcast.data.parser.ChapterAndTranscriptParser
import com.cadence.podcast.data.parser.OpmlProcessor
import com.cadence.podcast.data.parser.RssFeedParser
import com.cadence.podcast.data.parser.TimeUtils
import com.cadence.podcast.data.sources.ApplePodcastsSource
import com.cadence.podcast.data.sources.CuratedCatalog
import com.cadence.podcast.data.sources.FyydSource
import com.cadence.podcast.data.sources.GPodderSyncClient
import com.cadence.podcast.data.sources.ListenNotesSource
import com.cadence.podcast.data.sources.PodcastIndexSource
import com.cadence.podcast.data.sources.PodcastSourceAdapter
import com.cadence.podcast.data.sources.ResolvedFeed
import com.cadence.podcast.data.sources.TaddySource
import com.cadence.podcast.data.sources.UrlAndShareResolver
import com.cadence.podcast.data.sources.YouTubeAudioResolver
import com.cadence.podcast.work.EpisodeDownloadManager
import com.cadence.podcast.work.FeedRefreshWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.UUID

class PodcastRepository(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val podcastDao: PodcastDao,
    private val episodeDao: EpisodeDao,
    private val queueDao: QueueDao,
    private val bookmarkDao: BookmarkDao,
    private val sourceConfigDao: SourceConfigDao,
    private val playlistDao: PlaylistDao,
    private val playbackEventDao: PlaybackEventDao,
    val settingsStore: SettingsDataStore,
    val downloadManager: EpisodeDownloadManager,
    val youTubeAudioResolver: YouTubeAudioResolver = YouTubeAudioResolver(okHttpClient)
) {
    private val appleSource = ApplePodcastsSource(okHttpClient)
    private val fyydSource = FyydSource(okHttpClient)
    private val podcastIndexSource = PodcastIndexSource(okHttpClient)
    private val listenNotesSource = ListenNotesSource(okHttpClient)
    private val taddySource = TaddySource(okHttpClient)
    private val urlResolver = UrlAndShareResolver(okHttpClient, appleSource)
    private val gPodderClient = GPodderSyncClient(okHttpClient)

    private val searchAdapters: List<PodcastSourceAdapter> = listOf(
        appleSource,
        CuratedCatalog,
        fyydSource,
        podcastIndexSource,
        listenNotesSource,
        taddySource
    )

    val subscribedPodcastsFlow: Flow<List<Podcast>> =
        podcastDao.observeSubscribed().map { list -> list.map { it.toDomain() } }

    val inboxEpisodesFlow: Flow<List<Episode>> =
        episodeDao.observeInbox(150).map { list -> list.map { it.toDomain() } }

    val queueEpisodesFlow: Flow<List<Episode>> =
        queueDao.observeQueue().map { list -> list.map { it.toDomain() } }

    val downloadsFlow: Flow<List<Episode>> =
        episodeDao.observeDownloads().map { list -> list.map { it.toDomain() } }

    val savedEpisodesFlow: Flow<List<Episode>> =
        episodeDao.observeSaved().map { list -> list.map { it.toDomain() } }

    val downloadedBytesFlow: Flow<Long> =
        episodeDao.observeDownloadedBytes().map { it ?: 0L }

    val playlistsWithEpisodesFlow: Flow<List<PlaylistWithEpisodes>> =
        combine(
            playlistDao.observeAllPlaylists(),
            playlistDao.observeAllPlaylistEpisodes()
        ) { playlists, joinedRows ->
            val episodesByPlaylist = joinedRows.groupBy(
                keySelector = { it.playlistId },
                valueTransform = { it.toDomain() }
            )
            playlists.map { entity ->
                PlaylistWithEpisodes(
                    playlist = entity.toDomain(),
                    episodes = episodesByPlaylist[entity.id].orEmpty()
                )
            }
        }

    val playbackEventsFlow: Flow<List<PlaybackEvent>> =
        playbackEventDao.observeAll().map { list -> list.map { it.toDomain() } }

    val episodeCountsByPodcastFlow: Flow<Map<String, Int>> =
        episodeDao.observeEpisodeCountsByPodcast().map { rows ->
            rows.associate { it.podcastId to it.episodeCount }
        }

    val sourceConfigsFlow: Flow<List<SourceConfig>> =
        sourceConfigDao.observeAll().map { stored ->
            val byId = stored.associateBy { it.sourceId }
            SourceType.entries.map { type ->
                byId[type.id]?.toDomain(type) ?: SourceConfig(
                    type = type,
                    enabled = type.defaultEnabled,
                    serverUrl = defaultServerUrl(type)
                )
            }
        }

    fun observePodcast(podcastId: String): Flow<Podcast?> =
        podcastDao.observeById(podcastId).map { it?.toDomain() }

    fun observeEpisodesForPodcast(podcastId: String): Flow<List<Episode>> =
        episodeDao.observeByPodcast(podcastId).map { list -> list.map { it.toDomain() } }

    fun observePlaylist(playlistId: String): Flow<Playlist?> =
        playlistDao.observePlaylist(playlistId).map { it?.toDomain() }

    fun observeEpisodesForPlaylist(playlistId: String): Flow<List<Episode>> =
        playlistDao.observeEpisodesForPlaylist(playlistId).map { list -> list.map { it.toDomain() } }

    fun observePlaylistIdsContaining(episodeId: String): Flow<Set<String>> =
        playlistDao.observePlaylistIdsContaining(episodeId).map { it.toSet() }

    fun observeBookmarksForEpisode(episodeId: String): Flow<List<Bookmark>> =
        bookmarkDao.observeForEpisode(episodeId).map { list ->
            list.map { Bookmark(it.id, it.episodeId, it.positionMs, it.note, it.createdAtMs) }
        }

    /**
     * Initializes default source configurations on first launch so every podcast source is pre-configured.
     */
    suspend fun ensureDefaultsInitialized() {
        val defaults = SourceType.entries.map { type ->
            SourceConfigEntity(
                sourceId = type.id,
                enabled = type.defaultEnabled,
                apiKey = "",
                apiSecret = "",
                userId = "",
                serverUrl = defaultServerUrl(type),
                lastSyncMs = 0L
            )
        }
        sourceConfigDao.insertAllIgnore(defaults)
        settingsStore.markSeeded()
    }

    suspend fun saveSourceConfig(config: SourceConfig) {
        sourceConfigDao.upsert(
            SourceConfigEntity(
                sourceId = config.type.id,
                enabled = config.enabled,
                apiKey = config.apiKey.trim(),
                apiSecret = config.apiSecret.trim(),
                userId = config.userId.trim(),
                serverUrl = config.serverUrl.trim(),
                lastSyncMs = config.lastSyncMs
            )
        )
    }

    suspend fun searchAcrossSources(
        query: String,
        filterSource: SourceType? = null,
        regionCode: String = "in"
    ): List<DiscoveredPodcast> = coroutineScope {
        val configs = sourceConfigsFlow.first().associateBy { it.type }
        val activeAdapters = searchAdapters.filter { adapter ->
            val cfg = configs[adapter.type] ?: return@filter false
            val matchesFilter = filterSource == null || adapter.type == filterSource
            matchesFilter && cfg.enabled && cfg.isConfigured
        }
        if (activeAdapters.isEmpty()) return@coroutineScope emptyList()

        val results = activeAdapters.map { adapter ->
            async {
                val cfg = configs[adapter.type] ?: return@async emptyList()
                try {
                    adapter.search(query, cfg, regionCode, limit = 20)
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }.awaitAll().flatten()

        // Deduplicate by feedUrl or normalized title+author while keeping highest-signal source first
        val seen = mutableSetOf<String>()
        results.filter { item ->
            val key = if (item.feedUrl.startsWith("http")) {
                item.feedUrl.lowercase().trimEnd('/')
            } else {
                "${item.title.lowercase().trim()}::${item.author.lowercase().trim()}"
            }
            seen.add(key)
        }
    }

    suspend fun loadTopCharts(
        regionCode: String = "in",
        filterSource: SourceType? = null
    ): List<DiscoveredPodcast> {
        val configs = sourceConfigsFlow.first().associateBy { it.type }
        if (filterSource != null) {
            val cfg = configs[filterSource]
            return when (filterSource) {
                SourceType.APPLE_PODCASTS ->
                    if (cfg?.enabled == true) safeSuspendOrNull { appleSource.topCharts(cfg, regionCode, 25) }.orEmpty() else emptyList()
                SourceType.PODCAST_INDEX ->
                    if (cfg?.enabled == true && cfg.isConfigured) safeSuspendOrNull { podcastIndexSource.topCharts(cfg, regionCode, 25) }.orEmpty() else emptyList()
                SourceType.FYYD ->
                    if (cfg?.enabled == true) safeSuspendOrNull { fyydSource.topCharts(cfg, regionCode, 25) }.orEmpty() else emptyList()
                SourceType.CURATED_RSS ->
                    if (cfg?.enabled == true) CuratedCatalog.allPodcasts else emptyList()
                else -> emptyList()
            }
        }
        val appleCfg = configs[SourceType.APPLE_PODCASTS]
        if (appleCfg?.enabled == true) {
            val appleCharts = safeSuspendOrNull { appleSource.topCharts(appleCfg, regionCode, 25) }
            if (!appleCharts.isNullOrEmpty()) return appleCharts
        }
        val piCfg = configs[SourceType.PODCAST_INDEX]
        if (piCfg?.enabled == true && piCfg.isConfigured) {
            val piCharts = safeSuspendOrNull { podcastIndexSource.topCharts(piCfg, regionCode, 25) }
            if (!piCharts.isNullOrEmpty()) return piCharts
        }
        val fyydCfg = configs[SourceType.FYYD]
        if (fyydCfg?.enabled == true) {
            val fyydCharts = safeSuspendOrNull { fyydSource.topCharts(fyydCfg, regionCode, 25) }
            if (!fyydCharts.isNullOrEmpty()) return fyydCharts
        }
        // Fallback to curated verified RSS catalog if offline or directories unreachable
        return CuratedCatalog.allPodcasts
    }

    suspend fun resolveAndPreviewPodcast(
        rawUrlOrShare: String,
        authUsername: String = "",
        authPassword: String = ""
    ): Result<Podcast> = withContext(Dispatchers.IO) {
        if (YouTubeAudioResolver.isYouTubeWatchUrl(rawUrlOrShare)) {
            return@withContext importSingleYouTubeVideo(rawUrlOrShare)
        }
        if (YouTubeAudioResolver.isYouTubeCollectionUrl(rawUrlOrShare)) {
            val collectionResult = importYouTubeCollection(rawUrlOrShare, subscribe = false)
            if (collectionResult.isSuccess) return@withContext collectionResult
            // Fallback to YouTube Atom RSS if collection page extraction fails and RSS URL is known
            val fallbackRss = UrlAndShareResolver.extractYouTubeRssUrl(rawUrlOrShare)
            if (fallbackRss != null) {
                val rssRes = fetchAndStoreFeed(fallbackRss, SourceType.YOUTUBE_RSS.id, subscribe = false)
                if (rssRes.isSuccess) return@withContext rssRes
            }
            return@withContext collectionResult
        }
        when (val resolved = urlResolver.resolve(rawUrlOrShare)) {
            is ResolvedFeed.DirectRss -> {
                fetchAndStoreFeed(
                    feedUrl = resolved.feedUrl,
                    sourceId = resolved.sourceId,
                    subscribe = false,
                    authUsername = authUsername,
                    authPassword = authPassword
                )
            }
            is ResolvedFeed.NeedsSearch -> {
                val matches = searchAcrossSources(resolved.query)
                val first = matches.firstOrNull()
                    ?: return@withContext Result.failure(IllegalStateException("Could not find an RSS feed for \"${resolved.query}\"."))
                fetchAndStoreFeed(
                    feedUrl = first.feedUrl,
                    sourceId = first.sourceType.id,
                    subscribe = false,
                    authUsername = authUsername,
                    authPassword = authPassword
                )
            }
            is ResolvedFeed.Error -> Result.failure(IllegalStateException(resolved.message))
        }
    }

    suspend fun importYouTubeCollection(
        rawUrl: String,
        subscribe: Boolean = false
    ): Result<Podcast> = withContext(Dispatchers.IO) {
        val resolved = youTubeAudioResolver.resolveCollection(rawUrl).getOrElse {
            return@withContext Result.failure(it)
        }
        val existing = podcastDao.getByFeedUrl(resolved.feedUrl)
            ?: podcastDao.getByFeedUrl(resolved.canonicalWebUrl)
        val podcastId = existing?.id ?: TimeUtils.stableId(resolved.feedUrl.lowercase().trim())
        val now = System.currentTimeMillis()
        val latestMs = resolved.items.maxOfOrNull { it.publishedAtMs } ?: now

        val mergedPodcast = Podcast(
            id = podcastId,
            title = resolved.title,
            author = resolved.author,
            description = resolved.description,
            feedUrl = existing?.feedUrl ?: resolved.feedUrl,
            artworkUrl = resolved.artworkUrl.ifBlank { existing?.artworkUrl.orEmpty() },
            websiteUrl = resolved.canonicalWebUrl,
            genre = "YouTube",
            sourceId = SourceType.YOUTUBE_RSS.id,
            externalId = existing?.externalId?.ifBlank { resolved.externalId } ?: resolved.externalId,
            isSubscribed = existing?.isSubscribed ?: subscribe,
            playbackSpeedOverride = existing?.playbackSpeedOverride,
            autoDownload = existing?.autoDownload ?: false,
            skipIntroSeconds = existing?.skipIntroSeconds ?: 0,
            skipOutroSeconds = existing?.skipOutroSeconds ?: 0,
            fundingUrl = existing?.fundingUrl.orEmpty(),
            authUsername = existing?.authUsername.orEmpty(),
            authPassword = existing?.authPassword.orEmpty(),
            lastUpdatedMs = now,
            latestEpisodeDateMs = latestMs
        )
        podcastDao.upsert(mergedPodcast.toEntity())

        val epEntities = resolved.items.map { item ->
            val epId = TimeUtils.stableId("$podcastId::${item.videoId}")
            EpisodeEntity(
                id = epId,
                podcastId = podcastId,
                guid = item.videoId,
                title = item.title,
                description = if (item.uploaderName.isNotBlank()) item.uploaderName else mergedPodcast.author,
                audioUrl = item.watchUrl,
                mimeType = "audio/mp4",
                publishedAtMs = item.publishedAtMs,
                durationMs = item.durationMs,
                positionMs = 0L,
                isPlayed = false,
                isSaved = false,
                downloadStatus = DownloadStatus.NONE.name,
                localPath = null,
                fileSizeBytes = 0L,
                downloadProgress = 0f,
                chaptersUrl = null,
                transcriptUrl = null,
                transcriptType = null,
                episodeNumber = null,
                seasonNumber = null,
                episodeArtworkUrl = item.artworkUrl.ifBlank { null },
                linkUrl = item.watchUrl
            )
        }
        if (epEntities.isNotEmpty()) {
            episodeDao.insertNewEpisodes(epEntities)
        }
        podcastDao.updateRefreshTimestamps(podcastId, now, latestMs)
        Result.success(mergedPodcast)
    }

    suspend fun removeEpisodeFromShelf(episodeId: String) = withContext(Dispatchers.IO) {
        val ep = episodeDao.getById(episodeId) ?: return@withContext
        downloadManager.deleteDownload(episodeId)
        episodeDao.deleteById(episodeId)
        val latest = episodeDao.getLatestForPodcast(ep.podcastId, 1).firstOrNull()?.publishedAtMs ?: 0L
        podcastDao.updateRefreshTimestamps(ep.podcastId, System.currentTimeMillis(), latest)
    }

    suspend fun importSingleYouTubeVideo(rawUrl: String): Result<Podcast> = withContext(Dispatchers.IO) {
        val resolved = youTubeAudioResolver.resolveAudio(rawUrl).getOrElse {
            return@withContext Result.failure(it)
        }
        val ytPodcastId = "youtube-singles-shelf"
        val now = System.currentTimeMillis()
        podcastDao.insertIgnore(
            PodcastEntity(
                id = ytPodcastId,
                title = "YouTube Audio",
                author = "Audio-Only Clips",
                description = "Single YouTube videos imported to play and download as audio-only podcasts.",
                feedUrl = "youtube://singles",
                artworkUrl = resolved.artworkUrl,
                websiteUrl = "https://www.youtube.com",
                genre = "YouTube",
                sourceId = SourceType.YOUTUBE_RSS.id,
                externalId = "",
                isSubscribed = true,
                playbackSpeedOverride = null,
                autoDownload = false,
                skipIntroSeconds = 0,
                skipOutroSeconds = 0,
                fundingUrl = "",
                authUsername = "",
                authPassword = "",
                lastUpdatedMs = now,
                latestEpisodeDateMs = now
            )
        )
        val epId = TimeUtils.stableId("$ytPodcastId::${resolved.videoId}")
        val epEntity = EpisodeEntity(
            id = epId,
            podcastId = ytPodcastId,
            guid = resolved.videoId,
            title = resolved.title,
            description = "${resolved.author}\n\n${resolved.description}".trim(),
            audioUrl = resolved.watchUrl,
            mimeType = resolved.mimeType,
            publishedAtMs = now,
            durationMs = resolved.durationMs,
            positionMs = 0L,
            isPlayed = false,
            isSaved = false,
            downloadStatus = DownloadStatus.NONE.name,
            localPath = null,
            fileSizeBytes = 0L,
            downloadProgress = 0f,
            chaptersUrl = null,
            transcriptUrl = null,
            transcriptType = null,
            episodeNumber = null,
            seasonNumber = null,
            episodeArtworkUrl = resolved.artworkUrl.ifBlank { null },
            linkUrl = resolved.watchUrl
        )
        episodeDao.insertNewEpisodes(listOf(epEntity))
        podcastDao.updateRefreshTimestamps(ytPodcastId, now, now)
        val stored = podcastDao.getById(ytPodcastId)?.toDomain()
            ?: return@withContext Result.failure(IllegalStateException("Could not save YouTube Audio shelf"))
        Result.success(stored)
    }

    /**
     * Resolves a direct audio-only streaming URI for YouTube episodes (or returns episode unchanged for RSS/local).
     */
    suspend fun resolvePlayableAudioUri(
        episode: Episode,
        forceRefresh: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        val local = episode.localPath?.takeIf {
            it.startsWith("content://") || java.io.File(it).exists()
        }
        if (local != null) return@withContext Result.success(local)

        val settings = settingsStore.settingsFlow.first()
        if (
            StreamingPolicyEvaluator.shouldBlockForCellular(
                hasLocalFile = false,
                audioUrl = episode.audioUrl,
                streamOnCellular = settings.streamOnCellular,
                hasActiveNetwork = hasActiveNetwork(),
                isUnmeteredNetwork = isUnmeteredNetwork()
            )
        ) {
            return@withContext Result.failure(
                IllegalStateException("Cellular streaming is disabled in Sources. Download episode or connect to Wi-Fi.")
            )
        }

        if (!YouTubeAudioResolver.isYouTubeWatchUrl(episode.audioUrl)) {
            return@withContext Result.success(episode.audioUrl)
        }

        youTubeAudioResolver.resolveAudio(episode.audioUrl, forceRefresh = forceRefresh).map { yt ->
            if (yt.durationMs > 0L && episode.durationMs == 0L) {
                episodeDao.updatePosition(episode.id, episode.positionMs, yt.durationMs)
            }
            yt.streamUrl
        }
    }

    suspend fun ensurePreviewRecord(discovered: DiscoveredPodcast): Result<Podcast> = withContext(Dispatchers.IO) {
        try {
            val existingByUrl = if (discovered.feedUrl.startsWith("http")) {
                podcastDao.getByFeedUrl(discovered.feedUrl)
            } else null
            if (existingByUrl != null) {
                val updated = if (existingByUrl.externalId.isBlank() && discovered.externalId.isNotBlank()) {
                    existingByUrl.copy(externalId = discovered.externalId.trim()).also { podcastDao.upsert(it) }
                } else existingByUrl
                return@withContext Result.success(updated.toDomain())
            }

            val allSubs = podcastDao.getSubscribedOnce().map { it.toDomain() }
            val matched = SubscriptionMatcher.findMatchingSubscription(discovered, allSubs)
            if (matched != null) {
                val updated = if (matched.externalId.isBlank() && discovered.externalId.isNotBlank()) {
                    matched.copy(externalId = discovered.externalId.trim()).also { podcastDao.upsert(it.toEntity()) }
                } else matched
                return@withContext Result.success(updated)
            }

            val resolvedFeedUrl = if (discovered.feedUrl.startsWith("apple://id/")) {
                val id = discovered.feedUrl.removePrefix("apple://id/")
                appleSource.lookupFeedUrlById(id)?.feedUrl
                    ?: return@withContext Result.failure(IllegalStateException("Unable to resolve feed for ${discovered.title}"))
            } else discovered.feedUrl

            val existingResolved = podcastDao.getByFeedUrl(resolvedFeedUrl)
            if (existingResolved != null) {
                return@withContext Result.success(existingResolved.toDomain())
            }

            val extId = discovered.externalId.trim().ifBlank {
                SubscriptionMatcher.extractAppleChartId(discovered.feedUrl).orEmpty()
            }
            val placeholder = PodcastEntity(
                id = TimeUtils.stableId(resolvedFeedUrl.lowercase().trim()),
                title = discovered.title.ifBlank { "Untitled Podcast" },
                author = discovered.author,
                description = discovered.description,
                feedUrl = resolvedFeedUrl,
                artworkUrl = discovered.artworkUrl,
                websiteUrl = discovered.websiteUrl,
                genre = discovered.genre,
                sourceId = discovered.sourceType.id,
                externalId = extId,
                isSubscribed = false,
                playbackSpeedOverride = null,
                autoDownload = false,
                skipIntroSeconds = 0,
                skipOutroSeconds = 0,
                fundingUrl = "",
                authUsername = "",
                authPassword = "",
                lastUpdatedMs = 0L,
                latestEpisodeDateMs = discovered.latestReleaseMs
            )
            podcastDao.insertIgnore(placeholder)
            val saved = podcastDao.getByFeedUrl(resolvedFeedUrl) ?: placeholder
            Result.success(saved.toDomain())
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun subscribeToDiscovered(discovered: DiscoveredPodcast): Result<Podcast> = withContext(Dispatchers.IO) {
        val preview = ensurePreviewRecord(discovered).getOrElse { return@withContext Result.failure(it) }
        podcastDao.setSubscribed(preview.id, true)
        fetchAndStoreFeed(
            feedUrl = preview.feedUrl,
            sourceId = preview.sourceId,
            subscribe = true,
            fallbackArtwork = preview.artworkUrl,
            externalId = preview.externalId
        )
        Result.success(preview.copy(isSubscribed = true))
    }

    suspend fun fetchAndStoreFeed(
        feedUrl: String,
        sourceId: String,
        subscribe: Boolean,
        authUsername: String = "",
        authPassword: String = "",
        fallbackArtwork: String = "",
        externalId: String = ""
    ): Result<Podcast> = withContext(Dispatchers.IO) {
        if (YouTubeAudioResolver.isYouTubeCollectionUrl(feedUrl)) {
            val ytResult = importYouTubeCollection(feedUrl, subscribe = subscribe)
            if (ytResult.isSuccess || feedUrl.startsWith("youtube://")) {
                return@withContext ytResult
            }
        }
        try {
            val existing = podcastDao.getByFeedUrl(feedUrl)
            val user = authUsername.ifBlank { existing?.authUsername.orEmpty() }
            val pass = authPassword.ifBlank { existing?.authPassword.orEmpty() }
            val hasStoredEpisodes = existing != null && episodeDao.getLatestForPodcast(existing.id, 1).isNotEmpty()

            val reqBuilder = Request.Builder()
                .url(feedUrl)
                .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
            if (user.isNotBlank() && pass.isNotBlank()) {
                reqBuilder.header("Authorization", Credentials.basic(user, pass))
            }
            if (hasStoredEpisodes && existing != null) {
                if (existing.httpEtag.isNotBlank()) {
                    reqBuilder.header("If-None-Match", existing.httpEtag)
                }
                if (existing.httpLastModified.isNotBlank()) {
                    reqBuilder.header("If-Modified-Since", existing.httpLastModified)
                }
            }

            var notModified = false
            var responseEtag = existing?.httpEtag.orEmpty()
            var responseLastModified = existing?.httpLastModified.orEmpty()

            val parsed = okHttpClient.newCall(reqBuilder.build()).execute().use { res ->
                if (res.code == 304 && existing != null) {
                    notModified = true
                    null
                } else {
                    if (!res.isSuccessful) throw IllegalStateException("Feed returned HTTP ${res.code}")
                    val body = res.body ?: throw IllegalStateException("Empty feed body")
                    responseEtag = res.header("ETag").orEmpty()
                    responseLastModified = res.header("Last-Modified").orEmpty()
                    body.charStream().use { reader ->
                        RssFeedParser.parse(
                            reader = reader,
                            feedUrl = feedUrl,
                            sourceId = sourceId,
                            existingPodcastId = existing?.id
                        )
                    }
                }
            }

            if (notModified && existing != null) {
                val now = System.currentTimeMillis()
                podcastDao.updateLastChecked(existing.id, now)
                return@withContext Result.success(existing.copy(lastUpdatedMs = now).toDomain())
            }

            val parsedFeed = parsed ?: throw IllegalStateException("Empty feed body")
            val mergedPodcast = parsedFeed.podcast.copy(
                artworkUrl = parsedFeed.podcast.artworkUrl.ifBlank { fallbackArtwork.ifBlank { existing?.artworkUrl.orEmpty() } },
                externalId = existing?.externalId?.ifBlank { externalId } ?: externalId,
                isSubscribed = existing?.isSubscribed ?: subscribe,
                playbackSpeedOverride = existing?.playbackSpeedOverride,
                autoDownload = existing?.autoDownload ?: false,
                skipIntroSeconds = existing?.skipIntroSeconds ?: 0,
                skipOutroSeconds = existing?.skipOutroSeconds ?: 0,
                authUsername = user,
                authPassword = pass
            )
            podcastDao.upsert(
                mergedPodcast.toEntity(
                    httpEtag = responseEtag,
                    httpLastModified = responseLastModified
                )
            )
            episodeDao.insertNewEpisodes(parsedFeed.episodes.map { it.toEntity() })
            podcastDao.updateRefreshTimestamps(
                mergedPodcast.id,
                System.currentTimeMillis(),
                mergedPodcast.latestEpisodeDateMs
            )
            Result.success(mergedPodcast)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun refreshAllSubscriptions(triggerAutoDownload: Boolean = false): Int = coroutineScope {
        val subs = podcastDao.getSubscribedOnce().filter {
            !it.feedUrl.startsWith("local://") && it.feedUrl != "youtube://singles"
        }
        val settings = settingsStore.settingsFlow.first()
        val isUnmetered = isUnmeteredNetwork()
        var refreshed = 0
        subs.map { sub ->
            async {
                val res = fetchAndStoreFeed(sub.feedUrl, sub.sourceId, subscribe = true)
                if (res.isSuccess) {
                    refreshed++
                    if (
                        AutoDownloadPolicyEvaluator.shouldAutoDownload(
                            triggerAutoDownload = triggerAutoDownload,
                            showAutoDownloadEnabled = sub.autoDownload,
                            policy = settings.autoDownloadPolicy,
                            isUnmeteredNetwork = isUnmetered
                        )
                    ) {
                        val latest = episodeDao.getLatestForPodcast(sub.id, settings.keepLatestEpisodesPerShow)
                        latest.filter { !it.isPlayed && it.downloadStatus == DownloadStatus.NONE.name }
                            .forEach { entity ->
                                val row = episodeDao.getByIdWithPodcast(entity.id)
                                if (row != null) {
                                    downloadManager.enqueueDownload(
                                        episode = row.toDomain(),
                                        requireUnmetered = settings.autoDownloadPolicy == AutoDownloadPolicy.WIFI_ONLY
                                    )
                                }
                            }
                    }
                }
            }
        }.awaitAll()
        if (settings.autoDeletePlayed) {
            downloadManager.cleanupPlayedDownloads()
        }
        refreshed
    }

    suspend fun setSubscribed(podcastId: String, subscribed: Boolean) {
        podcastDao.setSubscribed(podcastId, subscribed)
    }

    suspend fun setPodcastSpeed(podcastId: String, speed: Float?) {
        podcastDao.setSpeedOverride(podcastId, speed)
    }

    suspend fun setPodcastAutoDownload(podcastId: String, enabled: Boolean) {
        podcastDao.setAutoDownload(podcastId, enabled)
    }

    suspend fun setPodcastSkipRules(podcastId: String, introSeconds: Int, outroSeconds: Int) {
        podcastDao.setSkipRules(podcastId, introSeconds.coerceAtLeast(0), outroSeconds.coerceAtLeast(0))
    }

    suspend fun markPlayed(episodeId: String, played: Boolean) {
        episodeDao.setPlayed(episodeId, played)
        if (played) {
            queueDao.remove(episodeId)
            if (settingsStore.settingsFlow.first().autoDeletePlayed) {
                downloadManager.deleteDownload(episodeId)
            }
        }
    }

    suspend fun toggleSaved(episodeId: String, saved: Boolean) {
        episodeDao.setSaved(episodeId, saved)
    }

    suspend fun updateEpisodePosition(episodeId: String, positionMs: Long, durationMs: Long) {
        episodeDao.updatePosition(episodeId, positionMs, durationMs)
    }

    suspend fun getEpisode(episodeId: String): Episode? =
        episodeDao.getByIdWithPodcast(episodeId)?.toDomain()

    suspend fun getPodcastOnce(podcastId: String): Podcast? =
        podcastDao.getById(podcastId)?.toDomain()

    suspend fun addToQueue(episodeId: String, playNext: Boolean = false) {
        val current = queueDao.getQueueItemsOnce()
        val updatedIds = QueueOperations.add(current.map { it.episodeId }, episodeId, playNext)
        val byId = current.associateBy { it.episodeId }
        val now = System.currentTimeMillis()
        queueDao.replaceQueue(
            updatedIds.mapIndexed { idx, id ->
                byId[id]?.copy(position = idx) ?: QueueItemEntity(id, idx, now)
            }
        )
    }

    suspend fun removeFromQueue(episodeId: String) {
        queueDao.remove(episodeId)
    }

    suspend fun clearQueue() {
        queueDao.clear()
    }

    suspend fun restoreQueue(episodeIds: List<String>) {
        val clean = episodeIds.filter { it.isNotBlank() }.distinct()
        if (clean.isEmpty()) return
        val now = System.currentTimeMillis()
        queueDao.replaceQueue(
            clean.mapIndexed { idx, id ->
                QueueItemEntity(id, idx, now)
            }
        )
    }

    suspend fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val items = queueDao.getQueueItemsOnce()
        val updatedIds = QueueOperations.move(items.map { it.episodeId }, fromIndex, toIndex)
        if (updatedIds == items.map { it.episodeId }) return
        val byId = items.associateBy { it.episodeId }
        queueDao.replaceQueue(updatedIds.mapIndexedNotNull { idx, id -> byId[id]?.copy(position = idx) })
    }

    suspend fun enqueueEpisodes(episodes: List<Episode>, replace: Boolean = false): Int {
        if (episodes.isEmpty()) return 0
        val current = queueDao.getQueueItemsOnce()
        val targetIds = episodes.map { it.id }
        val updatedIds = QueueOperations.enqueuePlaylist(
            currentQueueIds = current.map { it.episodeId },
            playlistEpisodeIds = targetIds,
            replace = replace
        )
        val byId = current.associateBy { it.episodeId }
        val now = System.currentTimeMillis()
        queueDao.replaceQueue(
            updatedIds.mapIndexed { idx, id ->
                byId[id]?.copy(position = idx) ?: QueueItemEntity(id, idx, now)
            }
        )
        return if (replace) updatedIds.size else (updatedIds.size - current.size).coerceAtLeast(0)
    }

    suspend fun resolveNextInQueue(
        finishedEpisodeId: String,
        continuousQueuePlayback: Boolean,
        repeatMode: RepeatMode
    ): Episode? {
        val queueIds = queueDao.getQueueItemsOnce().map { it.episodeId }
        val decision = QueueOperations.resolveAutoAdvance(
            queueIds = queueIds,
            finishedEpisodeId = finishedEpisodeId,
            continuousQueuePlayback = continuousQueuePlayback,
            repeatMode = repeatMode
        )
        if (decision.removeFinishedFromQueue) {
            queueDao.remove(finishedEpisodeId)
        }
        val nextId = decision.nextEpisodeId ?: return null
        return episodeDao.getByIdWithPodcast(nextId)?.toDomain()
    }

    suspend fun createPlaylist(name: String, description: String = ""): Playlist? {
        val cleanName = PlaylistOperations.sanitizeName(name) ?: return null
        val cleanDesc = PlaylistOperations.sanitizeDescription(description)
        val now = System.currentTimeMillis()
        val entity = PlaylistEntity(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            description = cleanDesc,
            createdAtMs = now,
            updatedAtMs = now
        )
        playlistDao.upsertPlaylist(entity)
        return entity.toDomain()
    }

    suspend fun renamePlaylist(playlistId: String, name: String, description: String = ""): Boolean {
        val cleanName = PlaylistOperations.sanitizeName(name) ?: return false
        val cleanDesc = PlaylistOperations.sanitizeDescription(description)
        playlistDao.updatePlaylistMeta(playlistId, cleanName, cleanDesc, System.currentTimeMillis())
        return true
    }

    suspend fun deletePlaylist(playlistId: String) {
        playlistDao.deletePlaylist(playlistId)
    }

    suspend fun addEpisodeToPlaylist(playlistId: String, episodeId: String) {
        val current = playlistDao.getItemsOnce(playlistId)
        if (current.any { it.episodeId == episodeId }) return
        val nextPos = (playlistDao.maxItemPosition(playlistId) ?: -1) + 1
        val now = System.currentTimeMillis()
        playlistDao.insertItemIgnore(
            PlaylistItemEntity(
                playlistId = playlistId,
                episodeId = episodeId,
                position = nextPos,
                addedAtMs = now
            )
        )
        playlistDao.touchPlaylist(playlistId, now)
    }

    suspend fun removeEpisodeFromPlaylist(playlistId: String, episodeId: String) {
        playlistDao.removeItem(playlistId, episodeId)
        val remaining = playlistDao.getItemsOnce(playlistId)
        playlistDao.replacePlaylistItems(
            playlistId = playlistId,
            items = remaining.mapIndexed { idx, item -> item.copy(position = idx) },
            updatedAtMs = System.currentTimeMillis()
        )
    }

    suspend fun movePlaylistItem(playlistId: String, fromIndex: Int, toIndex: Int) {
        val items = playlistDao.getItemsOnce(playlistId)
        val oldIds = items.map { it.episodeId }
        val newIds = PlaylistOperations.reorder(oldIds, fromIndex, toIndex)
        if (newIds == oldIds) return
        val byId = items.associateBy { it.episodeId }
        playlistDao.replacePlaylistItems(
            playlistId = playlistId,
            items = newIds.mapIndexedNotNull { idx, id -> byId[id]?.copy(position = idx) },
            updatedAtMs = System.currentTimeMillis()
        )
    }

    suspend fun queuePlaylist(playlistId: String, replace: Boolean = false): List<Episode> {
        val episodes = playlistDao.getEpisodesForPlaylistOnce(playlistId).map { it.toDomain() }
        if (episodes.isNotEmpty()) {
            enqueueEpisodes(episodes, replace = replace)
        }
        return episodes
    }

    suspend fun queueFavourites(replace: Boolean = false): List<Episode> {
        val favs = episodeDao.observeSaved().first().map { it.toDomain() }
        if (favs.isNotEmpty()) {
            enqueueEpisodes(favs, replace = replace)
        }
        return favs
    }

    suspend fun recordListeningEvent(
        episodeId: String,
        durationListenedMs: Long,
        completed: Boolean,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        val safeDur = durationListenedMs.coerceAtLeast(0L)
        if (safeDur == 0L && !completed) return
        val row = episodeDao.getByIdWithPodcast(episodeId) ?: return
        playbackEventDao.insert(
            PlaybackEventEntity(
                id = UUID.randomUUID().toString(),
                episodeId = row.id,
                podcastId = row.podcastId,
                podcastTitle = row.podcastTitle,
                durationListenedMs = safeDur,
                completed = completed,
                timestampMs = timestampMs
            )
        )
    }

    suspend fun clearPlaybackStats() {
        playbackEventDao.clearAll()
    }

    suspend fun addBookmark(episodeId: String, positionMs: Long, note: String) {
        bookmarkDao.upsert(
            BookmarkEntity(
                id = UUID.randomUUID().toString(),
                episodeId = episodeId,
                positionMs = positionMs.coerceAtLeast(0L),
                note = note.trim().ifBlank { "Saved moment" },
                createdAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteBookmark(bookmarkId: String) {
        bookmarkDao.delete(bookmarkId)
    }

    suspend fun loadChapters(episode: Episode): List<Chapter> = withContext(Dispatchers.IO) {
        if (YouTubeAudioResolver.isYouTubeWatchUrl(episode.audioUrl)) {
            val ytChapters = youTubeAudioResolver.getCachedChapters(episode.audioUrl)
            if (ytChapters.isNotEmpty()) return@withContext ytChapters
        }
        if (!episode.chaptersUrl.isNullOrBlank()) {
            val remote = safeSuspendOrNull {
                val req = Request.Builder().url(episode.chaptersUrl).build()
                okHttpClient.newCall(req).execute().use { res ->
                    if (res.isSuccessful) res.body?.string() else null
                }
            }
            if (!remote.isNullOrBlank()) {
                val parsed = ChapterAndTranscriptParser.parseJsonChapters(remote)
                if (parsed.isNotEmpty()) return@withContext parsed
            }
        }
        ChapterAndTranscriptParser.parseChaptersFromDescription(episode.description)
    }

    suspend fun loadTranscript(episode: Episode): List<TranscriptCue> = withContext(Dispatchers.IO) {
        val url = episode.transcriptUrl ?: return@withContext emptyList()
        safeSuspendOrNull {
            val req = Request.Builder().url(url).build()
            okHttpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList()
                val text = res.body?.string().orEmpty()
                ChapterAndTranscriptParser.parseTranscript(text, episode.transcriptType ?: res.header("Content-Type"))
            }
        } ?: emptyList()
    }

    suspend fun importOpml(xmlContent: String): Int {
        val entries = OpmlProcessor.parse(xmlContent)
        var imported = 0
        for (entry in entries) {
            val existing = podcastDao.getByFeedUrl(entry.feedUrl)
            if (existing != null) {
                podcastDao.setSubscribed(existing.id, true)
                imported++
            } else {
                val placeholderId = TimeUtils.stableId(entry.feedUrl.lowercase().trim())
                podcastDao.insertIgnore(
                    PodcastEntity(
                        id = placeholderId,
                        title = entry.title,
                        author = "Imported via OPML",
                        description = "",
                        feedUrl = entry.feedUrl,
                        artworkUrl = "",
                        websiteUrl = entry.websiteUrl,
                        genre = "Imported",
                        sourceId = SourceType.OPML.id,
                        externalId = "",
                        isSubscribed = true,
                        playbackSpeedOverride = null,
                        autoDownload = false,
                        skipIntroSeconds = 0,
                        skipOutroSeconds = 0,
                        fundingUrl = "",
                        authUsername = "",
                        authPassword = "",
                        lastUpdatedMs = 0L,
                        latestEpisodeDateMs = 0L
                    )
                )
                imported++
            }
        }
        return imported
    }

    suspend fun exportOpml(): String {
        val subs = podcastDao.getSubscribedOnce().filter { !it.feedUrl.startsWith("local://") }.map { it.toDomain() }
        return OpmlProcessor.export(subs)
    }

    suspend fun importLocalAudio(uri: Uri): Result<Episode> = withContext(Dispatchers.IO) {
        try {
            val displayName = queryDisplayName(uri) ?: "Local Audio ${System.currentTimeMillis()}"
            val localPodcastId = "local-audio-shelf"
            podcastDao.insertIgnore(
                PodcastEntity(
                    id = localPodcastId,
                    title = "Local Audio",
                    author = "Device Storage",
                    description = "Imported audiobooks, lectures, and audio files from your device.",
                    feedUrl = "local://audio",
                    artworkUrl = "",
                    websiteUrl = "",
                    genre = "Local",
                    sourceId = SourceType.LOCAL_AUDIO.id,
                    externalId = "",
                    isSubscribed = true,
                    playbackSpeedOverride = null,
                    autoDownload = false,
                    skipIntroSeconds = 0,
                    skipOutroSeconds = 0,
                    fundingUrl = "",
                    authUsername = "",
                    authPassword = "",
                    lastUpdatedMs = System.currentTimeMillis(),
                    latestEpisodeDateMs = System.currentTimeMillis()
                )
            )
            val epId = TimeUtils.stableId("local::$uri")
            val entity = EpisodeEntity(
                id = epId,
                podcastId = localPodcastId,
                guid = uri.toString(),
                title = displayName.substringBeforeLast('.'),
                description = "Local audio file imported from device storage.",
                audioUrl = uri.toString(),
                mimeType = context.contentResolver.getType(uri) ?: "audio/mpeg",
                publishedAtMs = System.currentTimeMillis(),
                durationMs = 0L,
                positionMs = 0L,
                isPlayed = false,
                isSaved = false,
                downloadStatus = DownloadStatus.DOWNLOADED.name,
                localPath = uri.toString(),
                fileSizeBytes = 0L,
                downloadProgress = 1.0f,
                chaptersUrl = null,
                transcriptUrl = null,
                transcriptType = null,
                episodeNumber = null,
                seasonNumber = null,
                episodeArtworkUrl = null,
                linkUrl = null
            )
            episodeDao.insertNewEpisodes(listOf(entity))
            val ep = episodeDao.getByIdWithPodcast(epId)?.toDomain()
                ?: return@withContext Result.failure(IllegalStateException("Could not import local file"))
            Result.success(ep)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun syncWithGPodder(): Result<String> {
        val configs = sourceConfigsFlow.first().associateBy { it.type }
        val cfg = configs[SourceType.GPODDER_SYNC]
            ?: return Result.failure(IllegalStateException("gPodder sync not configured."))
        val localUrls = podcastDao.getSubscribedOnce()
            .filter { it.feedUrl.startsWith("http") }
            .map { it.feedUrl }
        val previousSyncedUrls = settingsStore.gPodderSyncedUrlsFlow.first()
        val sinceTimestampSeconds = settingsStore.gPodderSyncTimestampFlow.first()
        val result = gPodderClient.syncSubscriptions(
            config = cfg,
            localFeedUrls = localUrls,
            previousSyncedFeedUrls = previousSyncedUrls,
            sinceTimestampSeconds = sinceTimestampSeconds
        )
        return result.map { sync ->
            for (url in sync.pulledFeedUrls) {
                val existing = podcastDao.getByFeedUrl(url)
                if (existing == null) {
                    fetchAndStoreFeed(url, SourceType.GPODDER_SYNC.id, subscribe = true)
                } else if (!existing.isSubscribed) {
                    podcastDao.setSubscribed(existing.id, true)
                }
            }
            for (removedUrl in sync.removedFeedUrls) {
                podcastDao.getByFeedUrl(removedUrl)?.let { existing ->
                    if (existing.isSubscribed) {
                        podcastDao.setSubscribed(existing.id, false)
                    }
                }
            }
            settingsStore.saveGPodderSyncState(sync.syncedFeedUrls, sync.nextSyncTimestampSeconds)
            saveSourceConfig(cfg.copy(lastSyncMs = System.currentTimeMillis()))
            sync.message
        }
    }

    fun scheduleBackgroundRefresh(intervalHours: Int) {
        FeedRefreshWorker.schedule(context, intervalHours)
    }

    private fun hasActiveNetwork(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun isUnmeteredNetwork(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private suspend inline fun <T> safeSuspendOrNull(crossinline block: suspend () -> T?): T? {
        return try {
            block()
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    private fun defaultServerUrl(type: SourceType): String = when (type) {
        SourceType.PODCAST_INDEX -> "https://api.podcastindex.org/api/1.0"
        SourceType.LISTEN_NOTES -> "https://listen-api.listennotes.com/api/v2"
        SourceType.TADDY -> "https://api.taddy.org"
        SourceType.GPODDER_SYNC -> "https://gpodder.net"
        else -> ""
    }
}

private fun PodcastEntity.toDomain() = Podcast(
    id, title, author, description, feedUrl, artworkUrl, websiteUrl, genre,
    sourceId, externalId, isSubscribed, playbackSpeedOverride, autoDownload,
    skipIntroSeconds, skipOutroSeconds, fundingUrl, authUsername, authPassword,
    lastUpdatedMs, latestEpisodeDateMs
)

private fun Podcast.toEntity(
    httpEtag: String = "",
    httpLastModified: String = ""
) = PodcastEntity(
    id, title, author, description, feedUrl, artworkUrl, websiteUrl, genre,
    sourceId, externalId, isSubscribed, playbackSpeedOverride, autoDownload,
    skipIntroSeconds, skipOutroSeconds, fundingUrl, authUsername, authPassword,
    lastUpdatedMs, latestEpisodeDateMs, httpEtag, httpLastModified
)

private fun Episode.toEntity() = EpisodeEntity(
    id, podcastId, guid, title, description, audioUrl, mimeType, publishedAtMs,
    durationMs, positionMs, isPlayed, isSaved, downloadStatus.name, localPath,
    fileSizeBytes, downloadProgress, chaptersUrl, transcriptUrl, transcriptType,
    episodeNumber, seasonNumber, episodeArtworkUrl, linkUrl
)

private fun EpisodeWithPodcastRow.toDomain() = Episode(
    id = id,
    podcastId = podcastId,
    podcastTitle = podcastTitle,
    podcastArtworkUrl = podcastArtworkUrl,
    guid = guid,
    title = title,
    description = description,
    audioUrl = audioUrl,
    mimeType = mimeType,
    publishedAtMs = publishedAtMs,
    durationMs = durationMs,
    positionMs = positionMs,
    isPlayed = isPlayed,
    isSaved = isSaved,
    downloadStatus = runCatching { DownloadStatus.valueOf(downloadStatus) }.getOrDefault(DownloadStatus.NONE),
    localPath = localPath,
    fileSizeBytes = fileSizeBytes,
    downloadProgress = downloadProgress,
    chaptersUrl = chaptersUrl,
    transcriptUrl = transcriptUrl,
    transcriptType = transcriptType,
    episodeNumber = episodeNumber,
    seasonNumber = seasonNumber,
    episodeArtworkUrl = episodeArtworkUrl,
    linkUrl = linkUrl
)

private fun PlaylistEpisodeJoinRow.toDomain() = Episode(
    id = id,
    podcastId = podcastId,
    podcastTitle = podcastTitle,
    podcastArtworkUrl = podcastArtworkUrl,
    guid = guid,
    title = title,
    description = description,
    audioUrl = audioUrl,
    mimeType = mimeType,
    publishedAtMs = publishedAtMs,
    durationMs = durationMs,
    positionMs = positionMs,
    isPlayed = isPlayed,
    isSaved = isSaved,
    downloadStatus = runCatching { DownloadStatus.valueOf(downloadStatus) }.getOrDefault(DownloadStatus.NONE),
    localPath = localPath,
    fileSizeBytes = fileSizeBytes,
    downloadProgress = downloadProgress,
    chaptersUrl = chaptersUrl,
    transcriptUrl = transcriptUrl,
    transcriptType = transcriptType,
    episodeNumber = episodeNumber,
    seasonNumber = seasonNumber,
    episodeArtworkUrl = episodeArtworkUrl,
    linkUrl = linkUrl
)

private fun SourceConfigEntity.toDomain(type: SourceType) = SourceConfig(
    type = type,
    enabled = enabled,
    apiKey = apiKey,
    apiSecret = apiSecret,
    userId = userId,
    serverUrl = serverUrl,
    lastSyncMs = lastSyncMs
)

private fun PlaylistEntity.toDomain() = Playlist(
    id = id,
    name = name,
    description = description,
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs
)

private fun PlaybackEventEntity.toDomain() = PlaybackEvent(
    id = id,
    episodeId = episodeId,
    podcastId = podcastId,
    podcastTitle = podcastTitle,
    durationListenedMs = durationListenedMs,
    completed = completed,
    timestampMs = timestampMs
)
