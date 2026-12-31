package com.cadence.podcast.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.cadence.podcast.data.domain.ListeningStatsCalculator
import com.cadence.podcast.data.model.AppSettings
import com.cadence.podcast.data.model.Bookmark
import com.cadence.podcast.data.model.CuratedPack
import com.cadence.podcast.data.model.DiscoveredPodcast
import com.cadence.podcast.data.model.DownloadStatus
import com.cadence.podcast.data.model.Episode
import com.cadence.podcast.data.model.ListeningStats
import com.cadence.podcast.data.model.PlaybackState
import com.cadence.podcast.data.model.Playlist
import com.cadence.podcast.data.model.PlaylistWithEpisodes
import com.cadence.podcast.data.model.Podcast
import com.cadence.podcast.data.model.SleepTimerOption
import com.cadence.podcast.data.model.SourceConfig
import com.cadence.podcast.data.model.SourceType
import com.cadence.podcast.data.model.StatsPeriod
import com.cadence.podcast.data.repository.PodcastRepository
import com.cadence.podcast.data.sources.CuratedCatalog
import com.cadence.podcast.playback.PlaybackController
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class InboxFilter(val label: String) {
    ALL("All"),
    UNPLAYED("Unplayed"),
    IN_PROGRESS("In progress"),
    DOWNLOADED("Downloaded")
}

data class DiscoverUiState(
    val query: String = "",
    val selectedSource: SourceType? = null,
    val selectedCategory: String = "All",
    val isSearching: Boolean = false,
    val isLoadingCharts: Boolean = false,
    val searchResults: List<DiscoveredPodcast> = emptyList(),
    val topCharts: List<DiscoveredPodcast> = CuratedCatalog.allPodcasts,
    val curatedPacks: List<CuratedPack> = CuratedCatalog.starterPacks,
    val categories: List<String> = CuratedCatalog.categories
)

data class UrlImportState(
    val isActive: Boolean = false,
    val url: String = "",
    val isLoading: Boolean = false,
    val statusMessage: String = "",
    val errorMessage: String? = null,
    val elapsedSeconds: Int = 0
)

class CadenceViewModel(
    private val repository: PodcastRepository,
    val playbackController: PlaybackController
) : ViewModel() {

    val settings: StateFlow<AppSettings> = repository.settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val subscribedPodcasts: StateFlow<List<Podcast>> = repository.subscribedPodcastsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val inboxEpisodes: StateFlow<List<Episode>> = repository.inboxEpisodesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val queueEpisodes: StateFlow<List<Episode>> = repository.queueEpisodesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val downloads: StateFlow<List<Episode>> = repository.downloadsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val savedEpisodes: StateFlow<List<Episode>> = repository.savedEpisodesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlists: StateFlow<List<PlaylistWithEpisodes>> = repository.playlistsWithEpisodesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val downloadedBytes: StateFlow<Long> = repository.downloadedBytesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val sourceConfigs: StateFlow<List<SourceConfig>> = repository.sourceConfigsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playbackState: StateFlow<PlaybackState> = playbackController.state

    private val _selectedStatsPeriod = MutableStateFlow(StatsPeriod.DAYS_7)
    val selectedStatsPeriod: StateFlow<StatsPeriod> = _selectedStatsPeriod.asStateFlow()

    val playbackEvents: StateFlow<List<com.cadence.podcast.data.model.PlaybackEvent>> =
        repository.playbackEventsFlow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val episodeCountsByPodcast: StateFlow<Map<String, Int>> =
        repository.episodeCountsByPodcastFlow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val listeningStats: StateFlow<ListeningStats> = combine(
        playbackEvents,
        _selectedStatsPeriod
    ) { events, period ->
        ListeningStatsCalculator.calculate(events, period)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        ListeningStatsCalculator.calculate(emptyList(), StatsPeriod.DAYS_7)
    )

    private val _inboxFilter = MutableStateFlow(InboxFilter.ALL)
    val inboxFilter: StateFlow<InboxFilter> = _inboxFilter.asStateFlow()

    val filteredInbox: StateFlow<List<Episode>> = combine(inboxEpisodes, _inboxFilter) { eps, filter ->
        when (filter) {
            InboxFilter.ALL -> eps
            InboxFilter.UNPLAYED -> eps.filter { !it.isPlayed }
            InboxFilter.IN_PROGRESS -> eps.filter { it.isInProgress }
            InboxFilter.DOWNLOADED -> eps.filter { it.downloadStatus == DownloadStatus.DOWNLOADED }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val currentBookmarks: StateFlow<List<Bookmark>> = playbackState
        .flatMapLatest { state ->
            val id = state.currentEpisode?.id
            if (id == null) flowOf(emptyList()) else repository.observeBookmarksForEpisode(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _discoverState = MutableStateFlow(DiscoverUiState())
    val discoverState: StateFlow<DiscoverUiState> = _discoverState.asStateFlow()

    private val _urlImportState = MutableStateFlow(UrlImportState())
    val urlImportState: StateFlow<UrlImportState> = _urlImportState.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _refreshingPodcastIds = MutableStateFlow<Set<String>>(emptySet())
    val refreshingPodcastIds: StateFlow<Set<String>> = _refreshingPodcastIds.asStateFlow()

    private val _toast = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val toast = _toast.asSharedFlow()

    private val _queueClearedUndo = MutableSharedFlow<List<String>>(extraBufferCapacity = 4)
    val queueClearedUndo = _queueClearedUndo.asSharedFlow()

    private fun showToast(message: String) {
        _toast.tryEmit(message)
    }

    private var searchJob: Job? = null
    private var urlImportJob: Job? = null
    private var urlTimerJob: Job? = null

    init {
        viewModelScope.launch {
            playbackController.connect()
        }
        refreshTopCharts()
    }

    fun setInboxFilter(filter: InboxFilter) {
        _inboxFilter.value = filter
    }

    fun refreshAllFeeds() {
        viewModelScope.launch {
            _isRefreshing.value = true
            val count = repository.refreshAllSubscriptions(triggerAutoDownload = false)
            _isRefreshing.value = false
            showToast(if (count > 0) "Refreshed $count shows" else "Up to date")
        }
    }

    fun updateSearchQuery(query: String) {
        _discoverState.update { it.copy(query = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _discoverState.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(320L)
            executeSearch(query)
        }
    }

    fun selectDiscoverSource(source: SourceType?) {
        _discoverState.update { it.copy(selectedSource = source) }
        val q = _discoverState.value.query
        if (q.isNotBlank()) {
            searchJob?.cancel()
            searchJob = viewModelScope.launch { executeSearch(q) }
        } else {
            refreshTopCharts()
        }
    }

    fun selectDiscoverCategory(category: String) {
        _discoverState.update { it.copy(selectedCategory = category) }
    }

    private suspend fun executeSearch(query: String) {
        _discoverState.update { it.copy(isSearching = true) }
        val results = repository.searchAcrossSources(
            query = query,
            filterSource = _discoverState.value.selectedSource,
            regionCode = settings.value.regionCode
        )
        _discoverState.update { it.copy(searchResults = results, isSearching = false) }
    }

    fun refreshTopCharts(regionOverride: String? = null) {
        viewModelScope.launch {
            val region = regionOverride ?: settings.value.regionCode
            val sourceFilter = _discoverState.value.selectedSource
            _discoverState.update { it.copy(isLoadingCharts = true) }
            val charts = repository.loadTopCharts(region, sourceFilter)
            _discoverState.update { it.copy(topCharts = charts, isLoadingCharts = false) }
        }
    }

    fun setRegion(regionCode: String) {
        viewModelScope.launch {
            repository.settingsStore.update { it.copy(regionCode = regionCode) }
            refreshTopCharts(regionCode)
        }
    }

    fun openDiscoveredPodcast(discovered: DiscoveredPodcast, onOpened: (String) -> Unit) {
        viewModelScope.launch {
            repository.ensurePreviewRecord(discovered)
                .onSuccess { podcast ->
                    onOpened(podcast.id)
                    viewModelScope.launch {
                        _refreshingPodcastIds.update { it + podcast.id }
                        try {
                            repository.fetchAndStoreFeed(
                                feedUrl = podcast.feedUrl,
                                sourceId = podcast.sourceId,
                                subscribe = podcast.isSubscribed,
                                fallbackArtwork = podcast.artworkUrl,
                                externalId = podcast.externalId
                            ).onFailure { err ->
                                showToast(err.message ?: "Could not load episodes")
                            }
                        } finally {
                            _refreshingPodcastIds.update { it - podcast.id }
                        }
                    }
                }
                .onFailure { showToast(it.message ?: "Unable to open podcast") }
        }
    }

    fun subscribeDiscovered(discovered: DiscoveredPodcast) {
        viewModelScope.launch {
            repository.subscribeToDiscovered(discovered)
                .onSuccess { showToast("Following ${it.title}") }
                .onFailure { showToast(it.message ?: "Could not follow podcast") }
        }
    }

    fun subscribePack(pack: CuratedPack) {
        viewModelScope.launch {
            showToast("Following ${pack.title}…")
            var added = 0
            pack.podcasts.forEach { show ->
                if (repository.subscribeToDiscovered(show).isSuccess) added++
            }
            showToast("Added $added shows from ${pack.title}")
        }
    }

    fun addPodcastByUrl(
        rawUrl: String,
        username: String = "",
        password: String = "",
        onOpened: (String) -> Unit
    ) {
        val extractedLink = com.cadence.podcast.data.sources.YouTubeAudioResolver.extractHttpUrlOnly(rawUrl)
        val trimmedRaw = rawUrl.trim()
        val isPlainProse = extractedLink == null && (trimmedRaw.contains('\n') || trimmedRaw.length > 100)
        val cleanedUrl = extractedLink ?: trimmedRaw
        if (cleanedUrl.isBlank() || isPlainProse) {
            _urlImportState.value = UrlImportState(
                isActive = true,
                url = if (isPlainProse) "" else trimmedRaw,
                isLoading = false,
                errorMessage = "No valid RSS, Apple, Spotify, or YouTube URL found. Copy a link and tap PASTE."
            )
            return
        }

        urlImportJob?.cancel()
        urlTimerJob?.cancel()
        val isSingleYouTube = com.cadence.podcast.data.sources.YouTubeAudioResolver.isYouTubeWatchUrl(cleanedUrl)
        val isYouTubeCollection = com.cadence.podcast.data.sources.YouTubeAudioResolver.isYouTubeCollectionUrl(cleanedUrl)
        val initialStatus = when {
            isSingleYouTube -> "Extracting YouTube audio stream…"
            isYouTubeCollection -> "Extracting YouTube playlist / channel…"
            else -> "Resolving source feed…"
        }
        _urlImportState.value = UrlImportState(
            isActive = true,
            url = cleanedUrl,
            isLoading = true,
            statusMessage = initialStatus,
            errorMessage = null,
            elapsedSeconds = 0
        )

        urlTimerJob = viewModelScope.launch {
            var secs = 0
            while (true) {
                delay(1_000L)
                secs++
                _urlImportState.update { state ->
                    if (!state.isLoading) state else state.copy(elapsedSeconds = secs)
                }
            }
        }

        urlImportJob = viewModelScope.launch {
            try {
                val result = repository.resolveAndPreviewPodcast(cleanedUrl, username, password)
                result
                    .onSuccess { podcast ->
                        repository.setSubscribed(podcast.id, true)
                        urlTimerJob?.cancel()
                        _urlImportState.value = UrlImportState()
                        showToast(if (isSingleYouTube) "Added to YouTube Audio" else "Added ${podcast.title}")
                        onOpened(podcast.id)
                    }
                    .onFailure { err ->
                        urlTimerJob?.cancel()
                        val msg = err.message?.takeIf { it.isNotBlank() } ?: "Failed to add URL (${err.javaClass.simpleName})"
                        _urlImportState.update {
                            it.copy(isLoading = false, statusMessage = "", errorMessage = msg)
                        }
                        showToast(msg)
                    }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (vm: VirtualMachineError) {
                throw vm
            } catch (t: Throwable) {
                urlTimerJob?.cancel()
                val msg = com.cadence.podcast.data.sources.YouTubeAudioResolver.formatExtractionError(t)
                _urlImportState.update {
                    it.copy(isLoading = false, statusMessage = "", errorMessage = msg)
                }
                showToast(msg)
            }
        }
    }

    fun cancelUrlImport() {
        urlImportJob?.cancel()
        urlTimerJob?.cancel()
        _urlImportState.update {
            it.copy(isLoading = false, statusMessage = "", errorMessage = "Cancelled.")
        }
    }

    fun dismissUrlImport() {
        urlImportJob?.cancel()
        urlTimerJob?.cancel()
        _urlImportState.value = UrlImportState()
    }

    private val podcastFlows = BoundedFlowCache<String, StateFlow<Podcast?>>(maxSize = 32)
    private val episodeListFlows = BoundedFlowCache<String, StateFlow<List<Episode>>>(maxSize = 32)
    private val playlistFlows = BoundedFlowCache<String, StateFlow<Playlist?>>(maxSize = 32)
    private val playlistEpisodesFlows = BoundedFlowCache<String, StateFlow<List<Episode>>>(maxSize = 32)
    private val episodePlaylistIdsFlows = BoundedFlowCache<String, StateFlow<Set<String>>>(maxSize = 64)

    fun observePodcast(podcastId: String): StateFlow<Podcast?> =
        podcastFlows.getOrPut(podcastId) {
            repository.observePodcast(podcastId)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
        }

    fun observeEpisodesForPodcast(podcastId: String): StateFlow<List<Episode>> =
        episodeListFlows.getOrPut(podcastId) {
            repository.observeEpisodesForPodcast(podcastId)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
        }

    fun observePlaylist(playlistId: String): StateFlow<Playlist?> =
        playlistFlows.getOrPut(playlistId) {
            repository.observePlaylist(playlistId)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
        }

    fun observeEpisodesForPlaylist(playlistId: String): StateFlow<List<Episode>> =
        playlistEpisodesFlows.getOrPut(playlistId) {
            repository.observeEpisodesForPlaylist(playlistId)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
        }

    fun observePlaylistIdsContaining(episodeId: String): StateFlow<Set<String>> =
        episodePlaylistIdsFlows.getOrPut(episodeId) {
            repository.observePlaylistIdsContaining(episodeId)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
        }

    fun refreshSinglePodcast(podcast: Podcast) {
        if (podcast.feedUrl == "youtube://singles" || podcast.feedUrl.startsWith("local://")) {
            showToast("Share or paste a new link to add more items")
            return
        }
        viewModelScope.launch {
            _refreshingPodcastIds.update { it + podcast.id }
            try {
                repository.fetchAndStoreFeed(podcast.feedUrl, podcast.sourceId, podcast.isSubscribed)
                    .onSuccess { showToast("Refreshed ${it.title}") }
                    .onFailure { showToast(it.message ?: "Refresh failed") }
            } finally {
                _refreshingPodcastIds.update { it - podcast.id }
            }
        }
    }

    fun removeEpisodeFromShelf(episode: Episode) {
        viewModelScope.launch {
            playbackController.onEpisodeRemoved(episode.id)
            repository.removeEpisodeFromShelf(episode.id)
            showToast("Removed \"${episode.title}\"")
        }
    }

    fun toggleSubscription(podcast: Podcast) {
        viewModelScope.launch {
            val next = !podcast.isSubscribed
            repository.setSubscribed(podcast.id, next)
            showToast(if (next) "Following ${podcast.title}" else "Unfollowed ${podcast.title}")
        }
    }

    fun setShowSpeed(podcastId: String, speed: Float?) {
        viewModelScope.launch {
            repository.setPodcastSpeed(podcastId, speed)
            playbackController.setCurrentShowSpeedIfPlaying(podcastId, speed, settings.value.defaultPlaybackSpeed)
        }
    }

    fun setShowAutoDownload(podcastId: String, enabled: Boolean) {
        viewModelScope.launch { repository.setPodcastAutoDownload(podcastId, enabled) }
    }

    fun setShowSkipRules(podcastId: String, introSeconds: Int, outroSeconds: Int) {
        val safeIntro = introSeconds.coerceAtLeast(0)
        val safeOutro = outroSeconds.coerceAtLeast(0)
        viewModelScope.launch {
            repository.setPodcastSkipRules(podcastId, safeIntro, safeOutro)
            playbackController.setCurrentShowOutroIfPlaying(podcastId, safeOutro)
        }
    }

    fun playEpisode(episode: Episode) {
        playbackController.playEpisode(episode)
    }

    fun startOrTogglePlay() {
        val queuedIds = queueEpisodes.value.map { it.id }.toSet()
        val ordered = queueEpisodes.value + inboxEpisodes.value.filterNot { it.id in queuedIds }
        playbackController.startOrTogglePlay(ordered)
    }

    fun playNextEpisode() {
        val queued = queueEpisodes.value
        val fallback = inboxEpisodes.value
        if (!playbackController.playNext(queued, fallback)) {
            viewModelScope.launch { showToast("No next episode in queue") }
        }
    }

    fun playPreviousEpisode() {
        val queuedIds = queueEpisodes.value.map { it.id }.toSet()
        val ordered = queueEpisodes.value + inboxEpisodes.value.filterNot { it.id in queuedIds }
        if (!playbackController.playPrevious(ordered)) {
            viewModelScope.launch { showToast("No previous episode") }
        }
    }

    fun toggleDownload(episode: Episode) {
        viewModelScope.launch {
            when (episode.downloadStatus) {
                DownloadStatus.DOWNLOADED -> {
                    repository.downloadManager.deleteDownload(episode.id)
                    showToast("Download removed")
                }
                DownloadStatus.DOWNLOADING -> repository.downloadManager.cancelDownload(episode.id)
                else -> {
                    repository.downloadManager.enqueueDownload(episode)
                    showToast("Downloading episode…")
                }
            }
        }
    }

    fun addToQueue(episodeId: String, playNext: Boolean = false) {
        viewModelScope.launch {
            repository.addToQueue(episodeId, playNext)
            showToast(if (playNext) "Playing next" else "Added to Up Next")
        }
    }

    fun removeFromQueue(episodeId: String) {
        viewModelScope.launch { repository.removeFromQueue(episodeId) }
    }

    fun clearQueue() {
        val snapshotIds = queueEpisodes.value.map { it.id }
        viewModelScope.launch {
            repository.clearQueue()
            if (snapshotIds.isNotEmpty()) {
                _queueClearedUndo.tryEmit(snapshotIds)
            } else {
                showToast("Queue cleared")
            }
        }
    }

    fun restoreQueue(episodeIds: List<String>) {
        if (episodeIds.isEmpty()) return
        viewModelScope.launch {
            repository.restoreQueue(episodeIds)
            showToast("Restored queue (${episodeIds.size})")
        }
    }

    fun cycleRepeatMode() {
        val next = playbackController.cycleRepeatMode()
        showToast("Repeat: ${next.label}")
    }

    fun moveQueueItem(from: Int, to: Int) {
        viewModelScope.launch { repository.moveQueueItem(from, to) }
    }

    fun createPlaylist(name: String, description: String = "", onCreated: ((Playlist) -> Unit)? = null) {
        viewModelScope.launch {
            val created = repository.createPlaylist(name, description)
            if (created != null) {
                showToast("Created \"${created.name}\"")
                onCreated?.invoke(created)
            } else {
                showToast("Enter a playlist name")
            }
        }
    }

    fun renamePlaylist(playlistId: String, name: String, description: String = "") {
        viewModelScope.launch {
            if (repository.renamePlaylist(playlistId, name, description)) {
                showToast("Playlist updated")
            } else {
                showToast("Enter a valid playlist name")
            }
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
            showToast("Playlist deleted")
        }
    }

    fun toggleEpisodeInPlaylist(playlistId: String, episodeId: String, currentlyInPlaylist: Boolean) {
        viewModelScope.launch {
            if (currentlyInPlaylist) {
                repository.removeEpisodeFromPlaylist(playlistId, episodeId)
                showToast("Removed from playlist")
            } else {
                repository.addEpisodeToPlaylist(playlistId, episodeId)
                showToast("Added to playlist")
            }
        }
    }

    fun addEpisodeToPlaylist(playlistId: String, episodeId: String) {
        viewModelScope.launch {
            repository.addEpisodeToPlaylist(playlistId, episodeId)
            showToast("Added to playlist")
        }
    }

    fun removeEpisodeFromPlaylist(playlistId: String, episodeId: String) {
        viewModelScope.launch {
            repository.removeEpisodeFromPlaylist(playlistId, episodeId)
            showToast("Removed from playlist")
        }
    }

    fun movePlaylistItem(playlistId: String, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            repository.movePlaylistItem(playlistId, fromIndex, toIndex)
        }
    }

    fun queuePlaylist(playlistId: String, replace: Boolean = false) {
        viewModelScope.launch {
            val eps = repository.queuePlaylist(playlistId, replace = replace)
            if (eps.isEmpty()) {
                showToast("Playlist is empty")
            } else {
                showToast(if (replace) "Queue replaced (${eps.size})" else "Queued ${eps.size} episodes")
            }
        }
    }

    fun playPlaylist(playlistId: String) {
        viewModelScope.launch {
            val eps = repository.queuePlaylist(playlistId, replace = true)
            if (eps.isEmpty()) {
                showToast("Playlist is empty")
            } else {
                playbackController.playEpisode(eps.first())
                showToast("Playing playlist (${eps.size})")
            }
        }
    }

    fun queueFavourites(replace: Boolean = false) {
        viewModelScope.launch {
            val eps = repository.queueFavourites(replace = replace)
            if (eps.isEmpty()) {
                showToast("No favourites yet")
            } else {
                showToast(if (replace) "Queue set to favourites (${eps.size})" else "Queued ${eps.size} favourites")
            }
        }
    }

    fun playFavourites() {
        viewModelScope.launch {
            val eps = repository.queueFavourites(replace = true)
            if (eps.isEmpty()) {
                showToast("No favourites yet")
            } else {
                playbackController.playEpisode(eps.first())
                showToast("Playing favourites (${eps.size})")
            }
        }
    }

    fun setStatsPeriod(period: StatsPeriod) {
        _selectedStatsPeriod.value = period
    }

    fun clearPlaybackStats() {
        viewModelScope.launch {
            repository.clearPlaybackStats()
            showToast("Listening stats cleared")
        }
    }

    fun togglePlayed(episode: Episode) {
        viewModelScope.launch { repository.markPlayed(episode.id, !episode.isPlayed) }
    }

    fun toggleSaved(episode: Episode) {
        viewModelScope.launch {
            val next = !episode.isSaved
            repository.toggleSaved(episode.id, next)
            showToast(if (next) "Added to Favourites" else "Removed from Favourites")
        }
    }

    fun addBookmarkAtCurrent(note: String) {
        val state = playbackState.value
        val ep = state.currentEpisode ?: return
        viewModelScope.launch {
            repository.addBookmark(ep.id, state.positionMs, note)
            showToast("Bookmark saved")
        }
    }

    fun deleteBookmark(bookmarkId: String) {
        viewModelScope.launch { repository.deleteBookmark(bookmarkId) }
    }

    fun saveSourceConfig(config: SourceConfig) {
        viewModelScope.launch {
            repository.saveSourceConfig(config)
            showToast("${config.type.displayName} updated")
            if (config.type == SourceType.APPLE_PODCASTS) refreshTopCharts()
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            val previous = settings.value
            val updated = repository.settingsStore.update(transform)
            if (updated.trimSilence != previous.trimSilence) {
                playbackController.setTrimSilence(updated.trimSilence, persist = false)
            }
            if (updated.voiceBoost != previous.voiceBoost) {
                playbackController.setVoiceBoost(updated.voiceBoost, persist = false)
            }
            if (updated.defaultPlaybackSpeed != previous.defaultPlaybackSpeed) {
                playbackController.applyDefaultSpeedIfNoOverride(updated.defaultPlaybackSpeed)
            }
            if (updated.skipBackSeconds != previous.skipBackSeconds ||
                updated.skipForwardSeconds != previous.skipForwardSeconds
            ) {
                playbackController.refreshSkipConfig(updated.skipBackSeconds, updated.skipForwardSeconds)
            }
            if (updated.refreshIntervalHours != previous.refreshIntervalHours) {
                repository.scheduleBackgroundRefresh(updated.refreshIntervalHours)
            }
            if (updated.regionCode != previous.regionCode) {
                refreshTopCharts(updated.regionCode)
            }
        }
    }

    fun syncGPodder() {
        viewModelScope.launch {
            showToast("Syncing subscriptions…")
            repository.syncWithGPodder()
                .onSuccess { showToast(it) }
                .onFailure { showToast(it.message ?: "Sync failed") }
        }
    }

    fun importOpml(xml: String) {
        viewModelScope.launch {
            runCatching { repository.importOpml(xml) }
                .onSuccess { count ->
                    showToast("Imported $count subscriptions. Refreshing feeds…")
                    repository.refreshAllSubscriptions(false)
                }
                .onFailure { showToast("Invalid OPML file") }
        }
    }

    suspend fun exportOpml(): String = repository.exportOpml()

    fun importLocalAudio(uri: Uri) {
        viewModelScope.launch {
            repository.importLocalAudio(uri)
                .onSuccess { showToast("Added \"${it.title}\" to Local Audio") }
                .onFailure { showToast(it.message ?: "Import failed") }
        }
    }

    fun deleteAllDownloads() {
        viewModelScope.launch {
            repository.downloadManager.deleteAllDownloads()
            showToast("Cleared downloaded episodes")
        }
    }

    fun cleanupPlayedDownloads() {
        viewModelScope.launch {
            repository.downloadManager.cleanupPlayedDownloads()
            showToast("Cleaned up played downloads")
        }
    }

    fun setSleepTimer(option: SleepTimerOption) = playbackController.setSleepTimer(option)

    class Factory(
        private val repository: PodcastRepository,
        private val playbackController: PlaybackController
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CadenceViewModel(repository, playbackController) as T
        }
    }
}

internal class BoundedFlowCache<K, V>(private val maxSize: Int) {
    private val map = object : LinkedHashMap<K, V>(maxSize, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
            return size > maxSize
        }
    }

    @Synchronized
    fun getOrPut(key: K, create: () -> V): V {
        map[key]?.let { return it }
        val value = create()
        map[key] = value
        return value
    }

    @Synchronized
    fun size(): Int = map.size
}

