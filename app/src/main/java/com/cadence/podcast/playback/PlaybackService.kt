package com.cadence.podcast.playback

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.cadence.podcast.CadenceApplication
import com.cadence.podcast.MainActivity
import com.cadence.podcast.R
import com.cadence.podcast.data.domain.PlayerGuidanceHelpers
import com.cadence.podcast.data.domain.SkipRulesEvaluator
import com.cadence.podcast.data.model.Episode
import com.cadence.podcast.data.model.Podcast
import com.cadence.podcast.data.model.RepeatMode
import com.cadence.podcast.data.model.SleepTimerOption
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Background Media3 MediaLibraryService powering:
 * - Gapless background & lock-screen playback
 * - Android Auto / Wear OS browse tree (Queue, Recent, Subscriptions, Favourites) + search
 * - Dynamic notification/lock-screen skip buttons synced with user skip settings
 * - Service-owned sleep timer surviving UI/Activity teardown
 * - Audio focus + automatic pause when headphones disconnect
 * - Trim silence, Voice Boost, Pitch-corrected speed, and Intro/Outro skip enforcement
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {

    private var player: ExoPlayer? = null
    private var mediaSession: MediaLibrarySession? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var persistJob: Job? = null
    private var retryJob: Job? = null
    private var sleepTimerJob: Job? = null
    private val retriedYouTubeIds = mutableSetOf<String>()
    private var activeListenStartElapsedMs: Long? = null
    private var activeListenEpisodeId: String? = null

    @Volatile
    private var stopAtEndOfEpisode: Boolean = false

    @Volatile
    private var activeSleepOption: SleepTimerOption = SleepTimerOption.OFF

    @Volatile
    private var sleepTimerEndElapsedMs: Long = 0L

    @Volatile
    private var currentEpisodeSkipOutroSeconds: Int = 0

    @Volatile
    private var skipBackSeconds: Int = 15

    @Volatile
    private var skipForwardSeconds: Int = 30

    private var outroSkippedEpisodeId: String? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val app = application as CadenceApplication
        val okHttpFactory = OkHttpDataSource.Factory(app.container.mediaHttpClient)
        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(app.container.mediaStreamCache)
            .setUpstreamDataSourceFactory(okHttpFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val dataSourceFactory = DefaultDataSource.Factory(this, cacheDataSourceFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()

        val exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .build()

        exoPlayer.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachLoudnessEnhancer(audioSessionId)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                flushListeningDelta(completed = false)
                outroSkippedEpisodeId = null
                val nextId = mediaItem?.mediaId
                if (nextId != null) {
                    serviceScope.launch {
                        val ep = app.container.repository.getEpisode(nextId)
                        val show = ep?.let { app.container.repository.getPodcastOnce(it.podcastId) }
                        if (player?.currentMediaItem?.mediaId == nextId) {
                            currentEpisodeSkipOutroSeconds = show?.skipOutroSeconds ?: 0
                        }
                    }
                } else {
                    currentEpisodeSkipOutroSeconds = 0
                }
                if (exoPlayer.isPlaying) {
                    activeListenEpisodeId = nextId
                    activeListenStartElapsedMs = SystemClock.elapsedRealtime()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    exoPlayer.currentMediaItem?.mediaId?.let { retriedYouTubeIds.remove(it) }
                }
                if (playbackState == Player.STATE_ENDED) {
                    val finishedId = exoPlayer.currentMediaItem?.mediaId ?: return
                    if (outroSkippedEpisodeId == finishedId) return
                    handleEpisodeCompleted(finishedId = finishedId, fromOutroSkip = false)
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                val failedId = exoPlayer.currentMediaItem?.mediaId ?: return
                if (!PlaybackController.isRetryablePlaybackError(error)) return
                val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
                retryJob?.cancel()
                retryJob = serviceScope.launch {
                    val ep = app.container.repository.getEpisode(failedId) ?: return@launch
                    val isYouTube = com.cadence.podcast.data.sources.YouTubeAudioResolver.isYouTubeWatchUrl(ep.audioUrl)
                    if (!isYouTube || !retriedYouTubeIds.add(ep.id)) return@launch

                    app.container.playbackController.onYouTubeStreamRefreshing(ep.id)
                    val refreshedUri = app.container.repository.resolvePlayableAudioUri(ep, forceRefresh = true)
                        .getOrElse { err ->
                            app.container.playbackController.onPlaybackErrorMessage(
                                ep.id,
                                err.message ?: "Unable to refresh YouTube audio stream"
                            )
                            return@launch
                        }
                    val targetPos = resumePos.takeIf { it > 0L } ?: ep.positionMs
                    exoPlayer.setMediaItem(buildMediaItem(ep, overrideUri = refreshedUri))
                    exoPlayer.prepare()
                    if (targetPos > 0L) exoPlayer.seekTo(targetPos)
                    exoPlayer.play()
                    app.container.playbackController.syncCurrentEpisode(ep, targetPos)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    exoPlayer.currentMediaItem?.mediaId?.let { retriedYouTubeIds.remove(it) }
                    activeListenEpisodeId = exoPlayer.currentMediaItem?.mediaId
                    activeListenStartElapsedMs = SystemClock.elapsedRealtime()
                    startPersistLoop()
                } else {
                    flushListeningDelta(completed = false)
                    saveCurrentPositionOnce()
                }
            }
        })

        player = exoPlayer

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callback = object : MediaLibrarySession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                    .buildUpon()
                    .add(SessionCommand(CMD_SET_TRIM_SILENCE, Bundle.EMPTY))
                    .add(SessionCommand(CMD_SET_VOICE_BOOST, Bundle.EMPTY))
                    .add(SessionCommand(CMD_SET_STOP_AT_END_OF_EPISODE, Bundle.EMPTY))
                    .add(SessionCommand(CMD_SET_SKIP_OUTRO_SECONDS, Bundle.EMPTY))
                    .add(SessionCommand(CMD_SET_SLEEP_TIMER, Bundle.EMPTY))
                    .add(SessionCommand(CMD_REFRESH_SKIP_CONFIG, Bundle.EMPTY))
                    .add(SessionCommand(CMD_SKIP_BACK, Bundle.EMPTY))
                    .add(SessionCommand(CMD_SKIP_FORWARD, Bundle.EMPTY))
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setCustomLayout(buildSkipButtons())
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                when (customCommand.customAction) {
                    CMD_SET_TRIM_SILENCE -> {
                        exoPlayer.skipSilenceEnabled = args.getBoolean(ARG_ENABLED, false)
                    }
                    CMD_SET_VOICE_BOOST -> {
                        applyVoiceBoost(args.getBoolean(ARG_ENABLED, false), exoPlayer.audioSessionId)
                    }
                    CMD_SET_STOP_AT_END_OF_EPISODE -> {
                        val enabled = args.getBoolean(ARG_ENABLED, false)
                        applySleepTimerInService(if (enabled) SleepTimerOption.END_OF_EPISODE else SleepTimerOption.OFF)
                    }
                    CMD_SET_SKIP_OUTRO_SECONDS -> {
                        currentEpisodeSkipOutroSeconds = args.getInt(ARG_SECONDS, 0).coerceAtLeast(0)
                        outroSkippedEpisodeId = null
                    }
                    CMD_SET_SLEEP_TIMER -> {
                        val optionName = args.getString(ARG_SLEEP_OPTION)
                        val opt = optionName?.let { runCatching { SleepTimerOption.valueOf(it) }.getOrNull() }
                            ?: SleepTimerOption.OFF
                        applySleepTimerInService(opt)
                    }
                    CMD_REFRESH_SKIP_CONFIG -> {
                        skipBackSeconds = args.getInt(ARG_SKIP_BACK, skipBackSeconds).coerceIn(1, 300)
                        skipForwardSeconds = args.getInt(ARG_SKIP_FORWARD, skipForwardSeconds).coerceIn(1, 300)
                        updateSkipCustomLayout()
                    }
                    CMD_SKIP_BACK -> seekBySeconds(-skipBackSeconds)
                    CMD_SKIP_FORWARD -> seekBySeconds(skipForwardSeconds)
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            override fun onAddMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: List<MediaItem>
            ): ListenableFuture<List<MediaItem>> {
                return serviceScope.future(Dispatchers.IO) {
                    val repo = app.container.repository
                    val settings = app.container.settingsStore.settingsFlow.first()
                    val resolved = mutableListOf<MediaItem>()
                    mediaItems.forEachIndexed { idx, item ->
                        if (item.localConfiguration != null) {
                            resolved += item
                        } else if (item.mediaId.isNotBlank()) {
                            val ep = repo.getEpisode(item.mediaId)
                            if (ep != null) {
                                val uri = repo.resolvePlayableAudioUri(ep).getOrNull()
                                if (uri != null) {
                                    resolved += buildMediaItem(ep, overrideUri = uri)
                                    if (idx == 0) {
                                        val show = repo.getPodcastOnce(ep.podcastId)
                                        val startPos = SkipRulesEvaluator.resolveStartPositionMs(
                                            episodePositionMs = ep.positionMs,
                                            isPlayed = ep.isPlayed,
                                            durationMs = ep.durationMs,
                                            skipIntroSeconds = show?.skipIntroSeconds ?: 0
                                        )
                                        val speed = show?.playbackSpeedOverride ?: settings.defaultPlaybackSpeed
                                        currentEpisodeSkipOutroSeconds = show?.skipOutroSeconds ?: 0
                                        repo.settingsStore.setLastEpisodeId(ep.id)
                                        withContext(Dispatchers.Main.immediate) {
                                            exoPlayer.playbackParameters = PlaybackParameters(speed)
                                            if (startPos > 0L) exoPlayer.seekTo(startPos)
                                            app.container.playbackController.syncCurrentEpisode(ep, startPos)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    resolved
                }
            }

            override fun onGetLibraryRoot(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<MediaItem>> {
                val root = MediaItem.Builder()
                    .setMediaId(ROOT_ID)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle("Cadence")
                            .setIsBrowsable(true)
                            .setIsPlayable(false)
                            .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                            .build()
                    )
                    .build()
                return Futures.immediateFuture(LibraryResult.ofItem(root, params))
            }

            override fun onGetItem(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                mediaId: String
            ): ListenableFuture<LibraryResult<MediaItem>> {
                return serviceScope.future(Dispatchers.IO) {
                    val repo = app.container.repository
                    val item = when {
                        mediaId == ROOT_ID -> buildFolderItem(ROOT_ID, "Cadence", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                        mediaId == NODE_QUEUE -> buildFolderItem(NODE_QUEUE, "Up Next Queue", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                        mediaId == NODE_RECENT -> buildFolderItem(NODE_RECENT, "Recent Episodes", MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS)
                        mediaId == NODE_SHOWS -> buildFolderItem(NODE_SHOWS, "Subscriptions", MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS)
                        mediaId == NODE_FAVOURITES -> buildFolderItem(NODE_FAVOURITES, "Favourites", MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS)
                        mediaId.startsWith(SHOW_PREFIX) -> {
                            val showId = mediaId.removePrefix(SHOW_PREFIX)
                            repo.getPodcastOnce(showId)?.let { buildBrowsablePodcastItem(it) }
                        }
                        else -> repo.getEpisode(mediaId)?.let { buildBrowsableEpisodeItem(it) }
                    }
                    if (item != null) {
                        LibraryResult.ofItem(item, null)
                    } else {
                        LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
                    }
                }
            }

            override fun onGetChildren(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                parentId: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                return serviceScope.future(Dispatchers.IO) {
                    val repo = app.container.repository
                    val items: List<MediaItem> = when {
                        parentId == ROOT_ID -> listOf(
                            buildFolderItem(NODE_QUEUE, "Up Next Queue", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                            buildFolderItem(NODE_RECENT, "Recent Episodes", MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS),
                            buildFolderItem(NODE_SHOWS, "Subscriptions", MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS),
                            buildFolderItem(NODE_FAVOURITES, "Favourites", MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS)
                        )
                        parentId == NODE_QUEUE -> repo.queueEpisodesFlow.first().map { buildBrowsableEpisodeItem(it) }
                        parentId == NODE_RECENT -> repo.inboxEpisodesFlow.first().take(40).map { buildBrowsableEpisodeItem(it) }
                        parentId == NODE_SHOWS -> repo.subscribedPodcastsFlow.first().map { buildBrowsablePodcastItem(it) }
                        parentId.startsWith(SHOW_PREFIX) -> {
                            val showId = parentId.removePrefix(SHOW_PREFIX)
                            repo.observeEpisodesForPodcast(showId).first().take(80).map { buildBrowsableEpisodeItem(it) }
                        }
                        parentId == NODE_FAVOURITES -> repo.savedEpisodesFlow.first().map { buildBrowsableEpisodeItem(it) }
                        else -> return@future LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
                    }
                    val sliced = PlayerGuidanceHelpers.paginate(items, page, pageSize)
                    LibraryResult.ofItemList(ImmutableList.copyOf(sliced), params)
                }
            }

            override fun onSearch(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                query: String,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<Void>> {
                return serviceScope.future(Dispatchers.IO) {
                    val matches = searchLocalEpisodes(app, query)
                    session.notifySearchResultChanged(browser, query, matches.size, params)
                    LibraryResult.ofVoid()
                }
            }

            override fun onGetSearchResult(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                query: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                return serviceScope.future(Dispatchers.IO) {
                    val matches = searchLocalEpisodes(app, query).map { buildBrowsableEpisodeItem(it) }
                    val sliced = PlayerGuidanceHelpers.paginate(matches, page, pageSize)
                    LibraryResult.ofItemList(ImmutableList.copyOf(sliced), params)
                }
            }
        }

        val session = MediaLibrarySession.Builder(this, exoPlayer, callback)
            .setSessionActivity(openAppIntent)
            .build()
        mediaSession = session
        updateSkipCustomLayout()
        publishSleepExtras()

        serviceScope.launch {
            val s = app.container.settingsStore.settingsFlow.first()
            skipBackSeconds = s.skipBackSeconds.coerceIn(1, 300)
            skipForwardSeconds = s.skipForwardSeconds.coerceIn(1, 300)
            updateSkipCustomLayout()
        }
    }

    private fun buildSkipButtons(): List<CommandButton> {
        val backBtn = CommandButton.Builder()
            .setIconResId(R.drawable.ic_notif_skip_back)
            .setDisplayName("Back ${skipBackSeconds}s")
            .setSessionCommand(SessionCommand(CMD_SKIP_BACK, Bundle.EMPTY))
            .build()
        val fwdBtn = CommandButton.Builder()
            .setIconResId(R.drawable.ic_notif_skip_forward)
            .setDisplayName("Forward ${skipForwardSeconds}s")
            .setSessionCommand(SessionCommand(CMD_SKIP_FORWARD, Bundle.EMPTY))
            .build()
        return listOf(backBtn, fwdBtn)
    }

    private fun updateSkipCustomLayout() {
        mediaSession?.setCustomLayout(buildSkipButtons())
    }

    private fun seekBySeconds(deltaSeconds: Int) {
        val exo = player ?: return
        val target = (exo.currentPosition + deltaSeconds * 1000L).coerceAtLeast(0L)
        val dur = exo.duration.takeIf { it > 0L }
        val finalPos = if (dur != null) target.coerceAtMost(dur) else target
        exo.seekTo(finalPos)
        saveCurrentPositionOnce()
    }

    private fun applySleepTimerInService(option: SleepTimerOption) {
        sleepTimerJob?.cancel()
        activeSleepOption = option
        when (option) {
            SleepTimerOption.OFF -> {
                stopAtEndOfEpisode = false
                sleepTimerEndElapsedMs = 0L
                publishSleepExtras()
            }
            SleepTimerOption.END_OF_EPISODE -> {
                stopAtEndOfEpisode = true
                sleepTimerEndElapsedMs = 0L
                publishSleepExtras()
            }
            else -> {
                stopAtEndOfEpisode = false
                val durationMs = option.durationMs ?: 0L
                if (durationMs <= 0L) {
                    activeSleepOption = SleepTimerOption.OFF
                    sleepTimerEndElapsedMs = 0L
                    publishSleepExtras()
                    return
                }
                sleepTimerEndElapsedMs = SystemClock.elapsedRealtime() + durationMs
                publishSleepExtras()
                sleepTimerJob = serviceScope.launch {
                    delay(durationMs)
                    player?.pause()
                    activeSleepOption = SleepTimerOption.OFF
                    sleepTimerEndElapsedMs = 0L
                    stopAtEndOfEpisode = false
                    publishSleepExtras()
                }
            }
        }
    }

    private fun publishSleepExtras() {
        val bundle = Bundle().apply {
            putString(EXTRA_SLEEP_OPTION, activeSleepOption.name)
            putLong(EXTRA_SLEEP_END_ELAPSED_MS, sleepTimerEndElapsedMs)
        }
        mediaSession?.setSessionExtras(bundle)
    }

    private suspend fun searchLocalEpisodes(app: CadenceApplication, query: String): List<Episode> {
        val clean = query.trim()
        val combined = (app.container.repository.inboxEpisodesFlow.first() +
            app.container.repository.savedEpisodesFlow.first()).distinctBy { it.id }
        if (clean.isBlank()) return combined.take(30)
        return combined.filter { ep ->
            ep.title.contains(clean, ignoreCase = true) ||
                ep.podcastTitle.contains(clean, ignoreCase = true)
        }.take(40)
    }

    private fun buildFolderItem(id: String, title: String, mediaType: Int): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(mediaType)
                    .build()
            )
            .build()

    private fun buildBrowsablePodcastItem(show: Podcast): MediaItem =
        MediaItem.Builder()
            .setMediaId("$SHOW_PREFIX${show.id}")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(show.title)
                    .setArtist(show.author)
                    .setArtworkUri(show.artworkUrl.takeIf { it.isNotBlank() }?.let { Uri.parse(it) })
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST)
                    .build()
            )
            .build()

    private fun buildBrowsableEpisodeItem(episode: Episode): MediaItem =
        MediaItem.Builder()
            .setMediaId(episode.id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(episode.title)
                    .setArtist(episode.podcastTitle)
                    .setAlbumTitle(episode.podcastTitle)
                    .setArtworkUri(episode.displayArtwork.takeIf { it.isNotBlank() }?.let { Uri.parse(it) })
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                    .build()
            )
            .build()

    private fun attachLoudnessEnhancer(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET) return
        runCatching {
            loudnessEnhancer?.release()
            loudnessEnhancer = LoudnessEnhancer(audioSessionId).apply {
                setTargetGain(650) // ~6.5 dB subtle voice boost
                enabled = voiceBoostEnabled
            }
        }
    }

    private fun applyVoiceBoost(enabled: Boolean, sessionId: Int) {
        voiceBoostEnabled = enabled
        if (loudnessEnhancer == null && sessionId != C.AUDIO_SESSION_ID_UNSET) {
            attachLoudnessEnhancer(sessionId)
        }
        runCatching {
            loudnessEnhancer?.enabled = enabled
        }
    }

    private fun startPersistLoop() {
        persistJob?.cancel()
        persistJob = serviceScope.launch {
            var tick = 0
            while (true) {
                val exo = player
                val epId = exo?.currentMediaItem?.mediaId
                val pos = exo?.currentPosition?.coerceAtLeast(0L) ?: 0L
                val dur = exo?.duration?.takeIf { it > 0L } ?: 0L
                if (
                    exo?.isPlaying == true &&
                    epId != null &&
                    epId != outroSkippedEpisodeId &&
                    SkipRulesEvaluator.shouldSkipOutro(pos, dur, currentEpisodeSkipOutroSeconds)
                ) {
                    outroSkippedEpisodeId = epId
                    handleEpisodeCompleted(finishedId = epId, fromOutroSkip = true)
                    break
                }
                if (tick % 4 == 0) {
                    saveCurrentPositionOnce()
                }
                if (tick > 0 && tick % 16 == 0 && exo?.isPlaying == true) {
                    flushListeningDelta(completed = false, keepActiveSession = true)
                }
                tick++
                delay(1_000L)
            }
        }
    }

    private fun handleEpisodeCompleted(finishedId: String, fromOutroSkip: Boolean) {
        val exoPlayer = player ?: return
        val app = application as CadenceApplication
        val shouldStopForSleepTimer = stopAtEndOfEpisode
        if (shouldStopForSleepTimer) {
            stopAtEndOfEpisode = false
            activeSleepOption = SleepTimerOption.OFF
            sleepTimerEndElapsedMs = 0L
            publishSleepExtras()
        }
        flushListeningDelta(completed = true, overrideEpisodeId = finishedId)
        serviceScope.launch {
            val settings = app.container.settingsStore.settingsFlow.first()
            val shouldMarkPlayed = shouldStopForSleepTimer ||
                settings.repeatMode != RepeatMode.REPEAT_ONE
            if (shouldMarkPlayed) {
                app.container.repository.markPlayed(finishedId, true)
            }
            if (shouldStopForSleepTimer) {
                exoPlayer.pause()
                app.container.playbackController.onEndOfEpisodeSleepTimerTriggered()
                return@launch
            }
            if (settings.repeatMode == RepeatMode.REPEAT_ONE) {
                outroSkippedEpisodeId = null
                exoPlayer.seekTo(0L)
                exoPlayer.play()
                return@launch
            }
            val next = app.container.repository.resolveNextInQueue(
                finishedEpisodeId = finishedId,
                continuousQueuePlayback = settings.continuousQueuePlayback,
                repeatMode = settings.repeatMode
            )
            if (next != null) {
                val nextUri = app.container.repository.resolvePlayableAudioUri(next)
                    .getOrElse { err ->
                        exoPlayer.pause()
                        app.container.playbackController.onPlaybackErrorMessage(
                            next.id,
                            err.message ?: "Unable to play next episode"
                        )
                        return@launch
                    }
                val nextShow = app.container.repository.getPodcastOnce(next.podcastId)
                val startPos = SkipRulesEvaluator.resolveStartPositionMs(
                    episodePositionMs = if (settings.repeatMode == RepeatMode.REPEAT_ALL) 0L else next.positionMs,
                    isPlayed = next.isPlayed || settings.repeatMode == RepeatMode.REPEAT_ALL,
                    durationMs = next.durationMs,
                    skipIntroSeconds = nextShow?.skipIntroSeconds ?: 0
                )
                currentEpisodeSkipOutroSeconds = nextShow?.skipOutroSeconds ?: 0
                outroSkippedEpisodeId = null
                val nextItem = buildMediaItem(next, overrideUri = nextUri)
                exoPlayer.setMediaItem(nextItem)
                exoPlayer.prepare()
                if (startPos > 0L) exoPlayer.seekTo(startPos)
                exoPlayer.play()
                app.container.settingsStore.setLastEpisodeId(next.id)
                app.container.playbackController.syncCurrentEpisode(next, startPos)
            } else if (fromOutroSkip) {
                exoPlayer.pause()
            }
        }
    }

    private data class ListeningDeltaSnapshot(
        val episodeId: String,
        val durationMs: Long,
        val completed: Boolean
    )

    private data class PositionSnapshot(
        val episodeId: String,
        val positionMs: Long,
        val durationMs: Long
    )

    private fun consumeListeningDeltaSnapshot(
        completed: Boolean,
        overrideEpisodeId: String? = null,
        keepActiveSession: Boolean = false
    ): ListeningDeltaSnapshot? {
        val nowElapsed = SystemClock.elapsedRealtime()
        val epId = overrideEpisodeId ?: activeListenEpisodeId ?: player?.currentMediaItem?.mediaId ?: return null
        val start = activeListenStartElapsedMs
        val rawDelta = if (start != null && nowElapsed >= start) nowElapsed - start else 0L
        val safeDelta = rawDelta.coerceIn(0L, 6 * 60 * 60_000L)

        if (keepActiveSession) {
            activeListenEpisodeId = epId
            activeListenStartElapsedMs = nowElapsed
        } else {
            activeListenStartElapsedMs = null
            activeListenEpisodeId = null
        }

        return if (safeDelta >= 1_000L || completed) {
            ListeningDeltaSnapshot(epId, safeDelta, completed)
        } else {
            null
        }
    }

    private fun snapshotCurrentPosition(): PositionSnapshot? {
        val exo = player ?: return null
        val epId = exo.currentMediaItem?.mediaId ?: return null
        val pos = exo.currentPosition.coerceAtLeast(0L)
        val dur = exo.duration.takeIf { it > 0L } ?: 0L
        return PositionSnapshot(epId, pos, dur)
    }

    private fun flushListeningDelta(
        completed: Boolean,
        overrideEpisodeId: String? = null,
        keepActiveSession: Boolean = false
    ) {
        val snapshot = consumeListeningDeltaSnapshot(completed, overrideEpisodeId, keepActiveSession) ?: return
        val app = application as CadenceApplication
        serviceScope.launch(Dispatchers.IO) {
            withContext(NonCancellable) {
                app.container.repository.recordListeningEvent(
                    episodeId = snapshot.episodeId,
                    durationListenedMs = snapshot.durationMs,
                    completed = snapshot.completed
                )
            }
        }
    }

    private fun saveCurrentPositionOnce() {
        val snapshot = snapshotCurrentPosition() ?: return
        val app = application as CadenceApplication
        serviceScope.launch(Dispatchers.IO) {
            withContext(NonCancellable) {
                app.container.repository.updateEpisodePosition(snapshot.episodeId, snapshot.positionMs, snapshot.durationMs)
                app.container.settingsStore.setLastEpisodeId(snapshot.episodeId)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        val finalDelta = consumeListeningDeltaSnapshot(completed = false)
        val finalPosition = snapshotCurrentPosition()
        persistJob?.cancel()
        sleepTimerJob?.cancel()
        serviceScope.cancel()
        if (finalDelta != null || finalPosition != null) {
            val app = application as CadenceApplication
            runBlocking(Dispatchers.IO) {
                withTimeoutOrNull(1_500L) {
                    if (finalDelta != null) {
                        app.container.repository.recordListeningEvent(
                            episodeId = finalDelta.episodeId,
                            durationListenedMs = finalDelta.durationMs,
                            completed = finalDelta.completed
                        )
                    }
                    if (finalPosition != null) {
                        app.container.repository.updateEpisodePosition(
                            finalPosition.episodeId,
                            finalPosition.positionMs,
                            finalPosition.durationMs
                        )
                        app.container.settingsStore.setLastEpisodeId(finalPosition.episodeId)
                    }
                }
            }
        }
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        super.onDestroy()
    }

    companion object {
        const val CMD_SET_TRIM_SILENCE = "com.cadence.podcast.SET_TRIM_SILENCE"
        const val CMD_SET_VOICE_BOOST = "com.cadence.podcast.SET_VOICE_BOOST"
        const val CMD_SET_STOP_AT_END_OF_EPISODE = "com.cadence.podcast.SET_STOP_AT_END_OF_EPISODE"
        const val CMD_SET_SKIP_OUTRO_SECONDS = "com.cadence.podcast.SET_SKIP_OUTRO_SECONDS"
        const val CMD_SET_SLEEP_TIMER = "com.cadence.podcast.SET_SLEEP_TIMER"
        const val CMD_REFRESH_SKIP_CONFIG = "com.cadence.podcast.REFRESH_SKIP_CONFIG"
        const val CMD_SKIP_BACK = "com.cadence.podcast.SKIP_BACK"
        const val CMD_SKIP_FORWARD = "com.cadence.podcast.SKIP_FORWARD"

        const val ARG_ENABLED = "enabled"
        const val ARG_SECONDS = "seconds"
        const val ARG_SLEEP_OPTION = "sleep_option"
        const val ARG_SKIP_BACK = "skip_back"
        const val ARG_SKIP_FORWARD = "skip_forward"

        const val EXTRA_SLEEP_OPTION = "sleep_option"
        const val EXTRA_SLEEP_END_ELAPSED_MS = "sleep_end_elapsed_ms"

        const val ROOT_ID = "cadence_root"
        const val NODE_QUEUE = "cadence_queue"
        const val NODE_RECENT = "cadence_recent"
        const val NODE_SHOWS = "cadence_shows"
        const val NODE_FAVOURITES = "cadence_favourites"
        const val SHOW_PREFIX = "show:"

        @Volatile
        private var voiceBoostEnabled: Boolean = false

        fun buildMediaItem(
            episode: Episode,
            overrideUri: String? = null
        ): MediaItem {
            val uriString = overrideUri ?: episode.localPath?.takeIf {
                it.startsWith("content://") || java.io.File(it).exists()
            } ?: episode.audioUrl
            val metadata = MediaMetadata.Builder()
                .setTitle(episode.title)
                .setArtist(episode.podcastTitle)
                .setAlbumTitle(episode.podcastTitle)
                .setArtworkUri(episode.displayArtwork.takeIf { it.isNotBlank() }?.let { Uri.parse(it) })
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                .build()
            return MediaItem.Builder()
                .setMediaId(episode.id)
                .setUri(uriString)
                .setMediaMetadata(metadata)
                .build()
        }
    }
}
