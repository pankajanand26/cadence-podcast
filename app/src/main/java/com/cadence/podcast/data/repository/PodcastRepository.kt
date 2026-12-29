package com.cadence.podcast.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.cadence.podcast.data.local.BookmarkDao
import com.cadence.podcast.data.local.BookmarkEntity
import com.cadence.podcast.data.local.EpisodeDao
import com.cadence.podcast.data.local.EpisodeEntity
import com.cadence.podcast.data.local.EpisodeWithPodcastRow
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
import com.cadence.podcast.data.model.Podcast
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
import com.cadence.podcast.work.EpisodeDownloadManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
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
    val settingsStore: SettingsDataStore,
    val downloadManager: EpisodeDownloadManager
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

    val inProgressFlow: Flow<List<Episode>> =
        episodeDao.observeInProgress().map { list -> list.map { it.toDomain() } }

    val savedEpisodesFlow: Flow<List<Episode>> =
        episodeDao.observeSaved().map { list -> list.map { it.toDomain() } }

    val downloadedBytesFlow: Flow<Long> =
        episodeDao.observeDownloadedBytes().map { it ?: 0L }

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
                runCatching { adapter.search(query, cfg, regionCode, limit = 20) }
                    .getOrDefault(emptyList())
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

    suspend fun loadTopCharts(regionCode: String = "in"): List<DiscoveredPodcast> {
        val configs = sourceConfigsFlow.first().associateBy { it.type }
        val appleCfg = configs[SourceType.APPLE_PODCASTS]
        if (appleCfg?.enabled == true) {
            val appleCharts = runCatching { appleSource.topCharts(appleCfg, regionCode, 25) }.getOrNull()
            if (!appleCharts.isNullOrEmpty()) return appleCharts
        }
        val piCfg = configs[SourceType.PODCAST_INDEX]
        if (piCfg?.enabled == true && piCfg.isConfigured) {
            val piCharts = runCatching { podcastIndexSource.topCharts(piCfg, regionCode, 25) }.getOrNull()
            if (!piCharts.isNullOrEmpty()) return piCharts
        }
        val fyydCfg = configs[SourceType.FYYD]
        if (fyydCfg?.enabled == true) {
            val fyydCharts = runCatching { fyydSource.topCharts(fyydCfg, regionCode, 25) }.getOrNull()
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

    suspend fun openOrPreviewDiscovered(discovered: DiscoveredPodcast): Result<Podcast> {
        val existing = if (discovered.feedUrl.startsWith("http")) {
            podcastDao.getByFeedUrl(discovered.feedUrl)
        } else null
        if (existing != null) {
            return Result.success(existing.toDomain())
        }
        val resolvedFeedUrl = if (discovered.feedUrl.startsWith("apple://id/")) {
            val id = discovered.feedUrl.removePrefix("apple://id/")
            appleSource.lookupFeedUrlById(id)?.feedUrl
                ?: return Result.failure(IllegalStateException("Unable to resolve feed for ${discovered.title}"))
        } else discovered.feedUrl

        val fetched = fetchAndStoreFeed(
            feedUrl = resolvedFeedUrl,
            sourceId = discovered.sourceType.id,
            subscribe = false,
            fallbackArtwork = discovered.artworkUrl
        )
        return fetched
    }

    suspend fun subscribeToDiscovered(discovered: DiscoveredPodcast): Result<Podcast> {
        val preview = openOrPreviewDiscovered(discovered)
        return preview.map { podcast ->
            podcastDao.setSubscribed(podcast.id, true)
            podcast.copy(isSubscribed = true)
        }
    }

    suspend fun fetchAndStoreFeed(
        feedUrl: String,
        sourceId: String,
        subscribe: Boolean,
        authUsername: String = "",
        authPassword: String = "",
        fallbackArtwork: String = ""
    ): Result<Podcast> = withContext(Dispatchers.IO) {
        try {
            val existing = podcastDao.getByFeedUrl(feedUrl)
            val user = authUsername.ifBlank { existing?.authUsername.orEmpty() }
            val pass = authPassword.ifBlank { existing?.authPassword.orEmpty() }

            val reqBuilder = Request.Builder()
                .url(feedUrl)
                .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
            if (user.isNotBlank() && pass.isNotBlank()) {
                reqBuilder.header("Authorization", Credentials.basic(user, pass))
            }

            val xml = okHttpClient.newCall(reqBuilder.build()).execute().use { res ->
                if (!res.isSuccessful) throw IllegalStateException("Feed returned HTTP ${res.code}")
                res.body?.string() ?: throw IllegalStateException("Empty feed body")
            }

            val parsed = RssFeedParser.parse(
                xmlContent = xml,
                feedUrl = feedUrl,
                sourceId = sourceId,
                existingPodcastId = existing?.id
            )
            val mergedPodcast = parsed.podcast.copy(
                artworkUrl = parsed.podcast.artworkUrl.ifBlank { fallbackArtwork.ifBlank { existing?.artworkUrl.orEmpty() } },
                isSubscribed = existing?.isSubscribed ?: subscribe,
                playbackSpeedOverride = existing?.playbackSpeedOverride,
                autoDownload = existing?.autoDownload ?: false,
                skipIntroSeconds = existing?.skipIntroSeconds ?: 0,
                skipOutroSeconds = existing?.skipOutroSeconds ?: 0,
                authUsername = user,
                authPassword = pass
            )
            podcastDao.upsert(mergedPodcast.toEntity())
            episodeDao.insertNewEpisodes(parsed.episodes.map { it.toEntity() })
            podcastDao.updateRefreshTimestamps(
                mergedPodcast.id,
                System.currentTimeMillis(),
                mergedPodcast.latestEpisodeDateMs
            )
            Result.success(mergedPodcast)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun refreshAllSubscriptions(triggerAutoDownload: Boolean = false): Int = coroutineScope {
        val subs = podcastDao.getSubscribedOnce().filter { !it.feedUrl.startsWith("local://") }
        val settings = settingsStore.settingsFlow.first()
        var refreshed = 0
        subs.map { sub ->
            async {
                val res = fetchAndStoreFeed(sub.feedUrl, sub.sourceId, subscribe = true)
                if (res.isSuccess) {
                    refreshed++
                    if (triggerAutoDownload && (sub.autoDownload || settings.autoDownloadPolicy != AutoDownloadPolicy.OFF)) {
                        val latest = episodeDao.getLatestForPodcast(sub.id, settings.keepLatestEpisodesPerShow)
                        latest.filter { !it.isPlayed && it.downloadStatus == DownloadStatus.NONE.name }
                            .forEach { entity ->
                                val row = episodeDao.getByIdWithPodcast(entity.id)
                                if (row != null) downloadManager.enqueueDownload(row.toDomain())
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
        if (current.any { it.episodeId == episodeId } && !playNext) return
        val filtered = current.filterNot { it.episodeId == episodeId }
        val updated = if (playNext) {
            listOf(QueueItemEntity(episodeId, 0, System.currentTimeMillis())) + filtered
        } else {
            filtered + QueueItemEntity(episodeId, filtered.size, System.currentTimeMillis())
        }
        queueDao.clear()
        queueDao.upsertAll(updated.mapIndexed { idx, item -> item.copy(position = idx) })
    }

    suspend fun removeFromQueue(episodeId: String) {
        queueDao.remove(episodeId)
    }

    suspend fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val items = queueDao.getQueueItemsOnce().toMutableList()
        if (fromIndex !in items.indices || toIndex !in items.indices) return
        val moved = items.removeAt(fromIndex)
        items.add(toIndex, moved)
        queueDao.clear()
        queueDao.upsertAll(items.mapIndexed { idx, item -> item.copy(position = idx) })
    }

    suspend fun popNextInQueue(currentEpisodeId: String): Episode? {
        queueDao.remove(currentEpisodeId)
        val nextItem = queueDao.getQueueItemsOnce().firstOrNull() ?: return null
        return episodeDao.getByIdWithPodcast(nextItem.episodeId)?.toDomain()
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
        if (!episode.chaptersUrl.isNullOrBlank()) {
            val remote = runCatching {
                val req = Request.Builder().url(episode.chaptersUrl).build()
                okHttpClient.newCall(req).execute().use { res ->
                    if (res.isSuccessful) res.body?.string() else null
                }
            }.getOrNull()
            if (!remote.isNullOrBlank()) {
                val parsed = ChapterAndTranscriptParser.parseJsonChapters(remote)
                if (parsed.isNotEmpty()) return@withContext parsed
            }
        }
        ChapterAndTranscriptParser.parseChaptersFromDescription(episode.description)
    }

    suspend fun loadTranscript(episode: Episode): List<TranscriptCue> = withContext(Dispatchers.IO) {
        val url = episode.transcriptUrl ?: return@withContext emptyList()
        runCatching {
            val req = Request.Builder().url(url).build()
            okHttpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList()
                val text = res.body?.string().orEmpty()
                ChapterAndTranscriptParser.parseTranscript(text, episode.transcriptType ?: res.header("Content-Type"))
            }
        }.getOrDefault(emptyList())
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
        val result = gPodderClient.syncSubscriptions(cfg, localUrls)
        return result.map { sync ->
            for (url in sync.pulledFeedUrls) {
                if (podcastDao.getByFeedUrl(url) == null) {
                    fetchAndStoreFeed(url, SourceType.GPODDER_SYNC.id, subscribe = true)
                }
            }
            saveSourceConfig(cfg.copy(lastSyncMs = System.currentTimeMillis()))
            sync.message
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

private fun Podcast.toEntity() = PodcastEntity(
    id, title, author, description, feedUrl, artworkUrl, websiteUrl, genre,
    sourceId, externalId, isSubscribed, playbackSpeedOverride, autoDownload,
    skipIntroSeconds, skipOutroSeconds, fundingUrl, authUsername, authPassword,
    lastUpdatedMs, latestEpisodeDateMs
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

private fun SourceConfigEntity.toDomain(type: SourceType) = SourceConfig(
    type = type,
    enabled = enabled,
    apiKey = apiKey,
    apiSecret = apiSecret,
    userId = userId,
    serverUrl = serverUrl,
    lastSyncMs = lastSyncMs
)
