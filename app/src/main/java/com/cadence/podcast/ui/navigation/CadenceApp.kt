package com.cadence.podcast.ui.navigation

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.cadence.podcast.data.domain.ShareHelper
import com.cadence.podcast.data.model.Episode
import com.cadence.podcast.data.model.Podcast
import com.cadence.podcast.data.model.ThemeMode
import com.cadence.podcast.ui.components.BottomPlayerStrip
import com.cadence.podcast.ui.components.FloatingPillDock
import com.cadence.podcast.ui.components.PlaylistPickerSheet
import com.cadence.podcast.ui.components.QueueModalSheet
import com.cadence.podcast.ui.screens.DiscoverScreen
import com.cadence.podcast.ui.screens.LibraryScreen
import com.cadence.podcast.ui.screens.ListenScreen
import com.cadence.podcast.ui.screens.NowPlayingModal
import com.cadence.podcast.ui.screens.PlaylistDetailScreen
import com.cadence.podcast.ui.screens.PodcastDetailScreen
import com.cadence.podcast.ui.screens.SourcesScreen
import com.cadence.podcast.ui.screens.StatsScreen
import com.cadence.podcast.ui.theme.CadenceTheme
import com.cadence.podcast.ui.viewmodel.CadenceViewModel
import kotlinx.coroutines.launch

private val DockTabs = listOf(
    "now" to "Now",
    "shelf" to "Shelf",
    "find" to "Find"
)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CadenceApp(
    viewModel: CadenceViewModel,
    incomingSharedUrl: String? = null,
    incomingSharedNonce: Long = 0L,
    onConsumeSharedUrl: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsState()
    val subscribedPodcasts by viewModel.subscribedPodcasts.collectAsState()
    val inboxEpisodes by viewModel.inboxEpisodes.collectAsState()
    val filteredInbox by viewModel.filteredInbox.collectAsState()
    val inboxFilter by viewModel.inboxFilter.collectAsState()
    val queueEpisodes by viewModel.queueEpisodes.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val savedEpisodes by viewModel.savedEpisodes.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val downloadedBytes by viewModel.downloadedBytes.collectAsState()
    val sourceConfigs by viewModel.sourceConfigs.collectAsState()
    val playbackState by viewModel.playbackState.collectAsState()
    val bookmarks by viewModel.currentBookmarks.collectAsState()
    val discoverState by viewModel.discoverState.collectAsState()
    val urlImportState by viewModel.urlImportState.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val selectedStatsPeriod by viewModel.selectedStatsPeriod.collectAsState()
    val listeningStats by viewModel.listeningStats.collectAsState()
    val playbackEvents by viewModel.playbackEvents.collectAsState()
    val episodeCountsByPodcast by viewModel.episodeCountsByPodcast.collectAsState()

    var playerExpanded by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var playlistPickerEpisode by remember { mutableStateOf<Episode?>(null) }
    val queuedEpisodeIds = remember(queueEpisodes) { queueEpisodes.map { it.id }.toSet() }
    val podcastsById = remember(subscribedPodcasts) { subscribedPodcasts.associateBy { it.id } }
    val unplayedPodcastIds = remember(inboxEpisodes) {
        inboxEpisodes.filter { !it.isPlayed }.map { it.podcastId }.toSet().takeIf { inboxEpisodes.isNotEmpty() }
    }

    fun launchShareText(subject: String, text: String) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(sendIntent, "Share via")
        context.startActivity(chooser)
    }

    fun shareEpisode(episode: Episode, podcastOverride: Podcast? = null) {
        val show = podcastOverride ?: podcastsById[episode.podcastId]
        launchShareText(episode.title, ShareHelper.buildEpisodeShareText(episode, show))
    }

    fun sharePodcast(podcast: Podcast) {
        launchShareText(podcast.title, ShareHelper.buildPodcastShareText(podcast))
    }

    val opmlImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { xml -> viewModel.importOpml(xml) }
        }
    }

    val opmlExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/x-opml")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val opml = viewModel.exportOpml()
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(opml) }
                snackbarHostState.showSnackbar("Exported OPML")
            }
        }
    }

    val localAudioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.importLocalAudio(uri)
        }
    }

    LaunchedEffect(Unit) {
        var currentSnackbarJob: kotlinx.coroutines.Job? = null
        launch {
            viewModel.toast.collect { msg ->
                currentSnackbarJob?.cancel()
                currentSnackbarJob = launch {
                    snackbarHostState.showSnackbar(msg)
                }
            }
        }
        launch {
            viewModel.queueClearedUndo.collect { snapshotIds ->
                currentSnackbarJob?.cancel()
                currentSnackbarJob = launch {
                    val res = snackbarHostState.showSnackbar(
                        message = "Queue cleared (${snapshotIds.size})",
                        actionLabel = "UNDO",
                        duration = SnackbarDuration.Short
                    )
                    if (res == SnackbarResult.ActionPerformed) {
                        viewModel.restoreQueue(snapshotIds)
                    }
                }
            }
        }
    }

    LaunchedEffect(playbackState.errorMessage) {
        val err = playbackState.errorMessage
        if (!err.isNullOrBlank() && !playerExpanded) {
            snackbarHostState.showSnackbar(err)
        }
    }

    val navBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStack?.destination?.route ?: "now"
    fun navigateDockTab(route: String) {
        if (currentRoute == route) return
        navController.navigate(route) {
            popUpTo("now") { inclusive = false }
            launchSingleTop = true
        }
    }

    LaunchedEffect(incomingSharedUrl, incomingSharedNonce) {
        if (!incomingSharedUrl.isNullOrBlank()) {
            navigateDockTab("find")
            viewModel.addPodcastByUrl(incomingSharedUrl) { podcastId ->
                navController.navigate("podcast/$podcastId")
            }
            onConsumeSharedUrl()
        }
    }
    val isSystemDark = isSystemInDarkTheme()
    val isCurrentlyDark = when (settings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemDark
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insets = WindowCompat.getInsetsController(window, view)
            insets.isAppearanceLightStatusBars = !isCurrentlyDark
            insets.isAppearanceLightNavigationBars = !isCurrentlyDark
        }
    }

    val showDock = currentRoute in setOf("now", "shelf", "find")
    val showTransportCluster = !playerExpanded && currentRoute != "settings"

    CadenceTheme(themeMode = settings.themeMode) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .navigationBarsPadding()
                            .padding(bottom = if (showDock) 144.dp else 86.dp)
                    )
                }
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = "now",
                    enterTransition = { EnterTransition.None },
                    exitTransition = { ExitTransition.None },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = { ExitTransition.None },
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    composable("now") {
                        ListenScreen(
                            episodes = filteredInbox,
                            queue = queueEpisodes,
                            playbackState = playbackState,
                            isRefreshing = isRefreshing,
                            hasSubscriptions = subscribedPodcasts.isNotEmpty(),
                            isDarkTheme = isCurrentlyDark,
                            inboxFilter = inboxFilter,
                            onSelectInboxFilter = viewModel::setInboxFilter,
                            onToggleTheme = {
                                val next = if (isCurrentlyDark) ThemeMode.LIGHT else ThemeMode.DARK
                                viewModel.updateSettings { it.copy(themeMode = next) }
                            },
                            onRefresh = viewModel::refreshAllFeeds,
                            onPlayEpisode = viewModel::playEpisode,
                            onTogglePlayPause = { viewModel.playbackController.togglePlayPause() },
                            onSeek = { viewModel.playbackController.seekTo(it) },
                            onCycleSpeed = {
                                val steps = listOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
                                val idx = steps.indexOf(playbackState.playbackSpeed)
                                val next = steps[(idx + 1) % steps.size]
                                viewModel.playbackController.setPlaybackSpeed(next)
                            },
                            onToggleTrimSilence = { viewModel.playbackController.toggleTrimSilence() },
                            onToggleVoiceBoost = { viewModel.playbackController.toggleVoiceBoost() },
                            onExpandStudio = { playerExpanded = true },
                            onQueueEpisode = { viewModel.addToQueue(it.id, playNext = false) },
                            onPlayNextEpisode = { viewModel.addToQueue(it.id, playNext = true) },
                            onRemoveFromQueue = viewModel::removeFromQueue,
                            onMoveQueueItem = viewModel::moveQueueItem,
                            onClearQueue = viewModel::clearQueue,
                            onAddEpisodeToPlaylist = { playlistPickerEpisode = it },
                            onDownloadEpisode = viewModel::toggleDownload,
                            onTogglePlayed = viewModel::togglePlayed,
                            onToggleSaved = viewModel::toggleSaved,
                            onGoToSearch = { navigateDockTab("find") },
                            onShareEpisode = { ep -> shareEpisode(ep) },
                            bottomPadding = PaddingValues(
                                top = innerPadding.calculateTopPadding(),
                                bottom = innerPadding.calculateBottomPadding()
                            )
                        )
                    }

                    composable("shelf") {
                        LibraryScreen(
                            podcasts = subscribedPodcasts,
                            downloads = downloads,
                            favourites = savedEpisodes,
                            playlists = playlists,
                            downloadedBytes = downloadedBytes,
                            unplayedPodcastIds = unplayedPodcastIds,
                            onOpenPodcast = { id -> navController.navigate("podcast/$id") },
                            onOpenPlaylist = { id -> navController.navigate("playlist/$id") },
                            onOpenStats = { navController.navigate("stats") },
                            onOpenSettings = { navController.navigate("settings") },
                            onPlayEpisode = viewModel::playEpisode,
                            onToggleFavourite = viewModel::toggleSaved,
                            onPlayFavourites = viewModel::playFavourites,
                            onQueueFavourites = { viewModel.queueFavourites(replace = false) },
                            onAddEpisodeToPlaylist = { playlistPickerEpisode = it },
                            onCreatePlaylist = { name, desc -> viewModel.createPlaylist(name, desc) },
                            onPlayPlaylist = viewModel::playPlaylist,
                            onQueuePlaylist = viewModel::queuePlaylist,
                            onImportLocalAudio = { localAudioLauncher.launch(arrayOf("audio/*")) },
                            onGoToSearch = { navigateDockTab("find") },
                            onSharePodcast = { show -> sharePodcast(show) },
                            onShareEpisode = { ep -> shareEpisode(ep) },
                            bottomPadding = PaddingValues(
                                top = innerPadding.calculateTopPadding(),
                                bottom = innerPadding.calculateBottomPadding()
                            )
                        )
                    }

                    composable("find") {
                        DiscoverScreen(
                            state = discoverState,
                            subscribedPodcasts = subscribedPodcasts,
                            playbackEvents = playbackEvents,
                            episodeCountsByPodcast = episodeCountsByPodcast,
                            sourceConfigs = sourceConfigs,
                            regionCode = settings.regionCode,
                            onSelectSource = viewModel::selectDiscoverSource,
                            onSelectRegion = viewModel::setRegion,
                            onQueryChange = viewModel::updateSearchQuery,
                            onOpenPodcast = { show ->
                                viewModel.openDiscoveredPodcast(show) { id ->
                                    navController.navigate("podcast/$id")
                                }
                            },
                            onSubscribe = viewModel::subscribeDiscovered,
                            onAddUrl = { url, user, pass ->
                                viewModel.addPodcastByUrl(url, user, pass) { id ->
                                    navController.navigate("podcast/$id")
                                }
                            },
                            urlImportState = urlImportState,
                            onCancelUrlImport = viewModel::cancelUrlImport,
                            onDismissUrlImport = viewModel::dismissUrlImport,
                            bottomPadding = PaddingValues(
                                top = innerPadding.calculateTopPadding(),
                                bottom = innerPadding.calculateBottomPadding()
                            )
                        )
                    }

                    composable("stats") {
                        StatsScreen(
                            stats = listeningStats,
                            selectedPeriod = selectedStatsPeriod,
                            onSelectPeriod = viewModel::setStatsPeriod,
                            onClearStats = viewModel::clearPlaybackStats,
                            onBack = { navController.popBackStack() },
                            onOpenPodcast = { id -> navController.navigate("podcast/$id") },
                            bottomPadding = PaddingValues(
                                top = innerPadding.calculateTopPadding(),
                                bottom = innerPadding.calculateBottomPadding()
                            )
                        )
                    }

                    composable("settings") {
                        SourcesScreen(
                            sources = sourceConfigs,
                            settings = settings,
                            downloadedBytes = downloadedBytes,
                            onBack = { navController.popBackStack() },
                            onSaveSource = viewModel::saveSourceConfig,
                            onUpdateSettings = viewModel::updateSettings,
                            onSyncGPodder = viewModel::syncGPodder,
                            onImportOpml = {
                                opmlImportLauncher.launch(arrayOf("text/x-opml", "text/xml", "application/xml", "*/*"))
                            },
                            onExportOpml = { opmlExportLauncher.launch("cadence-subscriptions.opml") },
                            onImportLocalAudio = { localAudioLauncher.launch(arrayOf("audio/*")) },
                            onCleanupPlayed = viewModel::cleanupPlayedDownloads,
                            onClearAllDownloads = viewModel::deleteAllDownloads,
                            bottomPadding = PaddingValues(
                                top = innerPadding.calculateTopPadding(),
                                bottom = innerPadding.calculateBottomPadding()
                            )
                        )
                    }

                    composable(
                        route = "podcast/{podcastId}",
                        arguments = listOf(navArgument("podcastId") { type = NavType.StringType })
                    ) { backStackEntry ->
                        val podcastId = backStackEntry.arguments?.getString("podcastId").orEmpty()
                        val podcastFlow = remember(podcastId) { viewModel.observePodcast(podcastId) }
                        val episodesFlow = remember(podcastId) { viewModel.observeEpisodesForPodcast(podcastId) }
                        val podcast by podcastFlow.collectAsState()
                        val episodes by episodesFlow.collectAsState()
                        val refreshingIds by viewModel.refreshingPodcastIds.collectAsState()

                        PodcastDetailScreen(
                            podcast = podcast,
                            episodes = episodes,
                            playbackEvents = playbackEvents,
                            isLoadingEpisodes = podcastId in refreshingIds,
                            currentEpisodeId = playbackState.currentEpisode?.id,
                            queuedEpisodeIds = queuedEpisodeIds,
                            isPlaying = playbackState.isPlaying,
                            onBack = { navController.popBackStack() },
                            onToggleSubscribe = viewModel::toggleSubscription,
                            onRefresh = viewModel::refreshSinglePodcast,
                            onSetShowSpeed = viewModel::setShowSpeed,
                            onSetAutoDownload = viewModel::setShowAutoDownload,
                            onSetSkipRules = viewModel::setShowSkipRules,
                            onPlayEpisode = viewModel::playEpisode,
                            onQueueEpisode = { ep ->
                                if (ep.id in queuedEpisodeIds) {
                                    viewModel.removeFromQueue(ep.id)
                                } else {
                                    viewModel.addToQueue(ep.id, playNext = false)
                                }
                            },
                            onPlayNextEpisode = { ep -> viewModel.addToQueue(ep.id, playNext = true) },
                            onRemoveFromQueue = viewModel::removeFromQueue,
                            onAddEpisodeToPlaylist = { playlistPickerEpisode = it },
                            onDownloadEpisode = viewModel::toggleDownload,
                            onTogglePlayed = viewModel::togglePlayed,
                            onToggleSaved = viewModel::toggleSaved,
                            onRemoveFromShelf = viewModel::removeEpisodeFromShelf,
                            onSharePodcast = { show -> sharePodcast(show) },
                            onShareEpisode = { ep -> shareEpisode(ep, podcast) },
                            bottomPadding = PaddingValues(
                                top = innerPadding.calculateTopPadding(),
                                bottom = innerPadding.calculateBottomPadding()
                            )
                        )
                    }

                    composable(
                        route = "playlist/{playlistId}",
                        arguments = listOf(navArgument("playlistId") { type = NavType.StringType })
                    ) { backStackEntry ->
                        val playlistId = backStackEntry.arguments?.getString("playlistId").orEmpty()
                        val playlistFlow = remember(playlistId) { viewModel.observePlaylist(playlistId) }
                        val episodesFlow = remember(playlistId) { viewModel.observeEpisodesForPlaylist(playlistId) }
                        val playlist by playlistFlow.collectAsState()
                        val episodes by episodesFlow.collectAsState()

                        PlaylistDetailScreen(
                            playlist = playlist,
                            episodes = episodes,
                            currentEpisodeId = playbackState.currentEpisode?.id,
                            isPlaying = playbackState.isPlaying,
                            onBack = { navController.popBackStack() },
                            onPlayAll = { viewModel.playPlaylist(playlistId) },
                            onQueueAll = { replace -> viewModel.queuePlaylist(playlistId, replace) },
                            onRename = { name, desc -> viewModel.renamePlaylist(playlistId, name, desc) },
                            onDelete = {
                                viewModel.deletePlaylist(playlistId)
                                navController.popBackStack()
                            },
                            onPlayEpisode = viewModel::playEpisode,
                            onMoveEpisode = { from, to -> viewModel.movePlaylistItem(playlistId, from, to) },
                            onRemoveEpisode = { epId -> viewModel.removeEpisodeFromPlaylist(playlistId, epId) },
                            bottomPadding = PaddingValues(
                                top = innerPadding.calculateTopPadding(),
                                bottom = innerPadding.calculateBottomPadding()
                            )
                        )
                    }
                }
            }

            // Full-width tactile Mini-Player Strip (Queue on left / tap center to open full player / Play-Pause & Next on right)
            if (showTransportCluster) {
                BottomPlayerStrip(
                    playbackState = playbackState,
                    queueCount = queueEpisodes.size,
                    onOpenQueue = { showQueueSheet = true },
                    onOpenPlayer = {
                        if (playbackState.currentEpisode != null) {
                            playerExpanded = true
                        } else {
                            viewModel.startOrTogglePlay()
                        }
                    },
                    onStartOrTogglePlay = viewModel::startOrTogglePlay,
                    onNext = viewModel::playNextEpisode,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .zIndex(1f)
                        .navigationBarsPadding()
                        .padding(start = 12.dp, end = 12.dp, bottom = if (showDock) 74.dp else 14.dp)
                )
            }

            // Floating hardware pill dock (NOW / SHELF / FIND)
            if (showDock) {
                FloatingPillDock(
                    labels = DockTabs,
                    selectedRoute = currentRoute,
                    onSelect = ::navigateDockTab,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .zIndex(2f)
                        .navigationBarsPadding()
                        .padding(bottom = 14.dp)
                )
            }

            BackHandler(enabled = playerExpanded && playbackState.currentEpisode != null) {
                playerExpanded = false
            }

            AnimatedVisibility(
                visible = playerExpanded && playbackState.currentEpisode != null,
                enter = slideInVertically { it },
                exit = slideOutVertically { it }
            ) {
                NowPlayingModal(
                    state = playbackState,
                    bookmarks = bookmarks,
                    queue = queueEpisodes,
                    skipBackSeconds = settings.skipBackSeconds,
                    skipForwardSeconds = settings.skipForwardSeconds,
                    onDismiss = { playerExpanded = false },
                    onTogglePlay = { viewModel.playbackController.togglePlayPause() },
                    onPrevious = viewModel::playPreviousEpisode,
                    onNext = viewModel::playNextEpisode,
                    onToggleFavourite = viewModel::toggleSaved,
                    onAddToPlaylist = { ep -> playlistPickerEpisode = ep },
                    onSeek = { viewModel.playbackController.seekTo(it) },
                    onSkipBy = { viewModel.playbackController.skipBy(it) },
                    onSpeedChange = { viewModel.playbackController.setPlaybackSpeed(it) },
                    onToggleTrimSilence = { viewModel.playbackController.toggleTrimSilence() },
                    onToggleVoiceBoost = { viewModel.playbackController.toggleVoiceBoost() },
                    onSetSleepTimer = viewModel::setSleepTimer,
                    onAddBookmark = viewModel::addBookmarkAtCurrent,
                    onDeleteBookmark = viewModel::deleteBookmark,
                    onPlayQueueItem = viewModel::playEpisode,
                    onRemoveQueueItem = viewModel::removeFromQueue,
                    onOpenShow = { id -> navController.navigate("podcast/$id") },
                    onRetry = { viewModel.playbackController.retryCurrent() },
                    onOpenQueue = { showQueueSheet = true },
                    onCycleRepeatMode = viewModel::cycleRepeatMode,
                    onShareEpisode = { ep -> shareEpisode(ep) }
                )
            }

            if (showQueueSheet) {
                QueueModalSheet(
                    currentEpisode = playbackState.currentEpisode,
                    isPlaying = playbackState.isPlaying,
                    queue = queueEpisodes,
                    repeatMode = playbackState.repeatMode,
                    onCycleRepeatMode = viewModel::cycleRepeatMode,
                    onPlayEpisode = { ep ->
                        viewModel.playEpisode(ep)
                    },
                    onOpenPlayer = {
                        if (playbackState.currentEpisode != null) {
                            playerExpanded = true
                        }
                    },
                    onMoveItem = viewModel::moveQueueItem,
                    onRemoveItem = viewModel::removeFromQueue,
                    onClearQueue = viewModel::clearQueue,
                    onDismiss = { showQueueSheet = false }
                )
            }

            playlistPickerEpisode?.let { ep ->
                PlaylistPickerSheet(
                    episode = ep,
                    playlists = playlists,
                    onToggleInPlaylist = { playlistId, currentlyIn ->
                        viewModel.toggleEpisodeInPlaylist(playlistId, ep.id, currentlyIn)
                    },
                    onCreatePlaylistWithEpisode = { name, desc ->
                        viewModel.createPlaylist(name, desc) { created ->
                            viewModel.addEpisodeToPlaylist(created.id, ep.id)
                        }
                    },
                    onDismiss = { playlistPickerEpisode = null }
                )
            }
        }
    }
}
