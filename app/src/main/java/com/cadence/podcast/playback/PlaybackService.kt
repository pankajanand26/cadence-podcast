package com.cadence.podcast.playback

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.LoudnessEnhancer
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.cadence.podcast.CadenceApplication
import com.cadence.podcast.MainActivity
import com.cadence.podcast.data.domain.SkipRulesEvaluator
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Background Media3 MediaSessionService powering:
 * - Gapless background & lock-screen playback
 * - Audio focus + automatic pause when headphones disconnect
 * - Trim silence (ExoPlayer skipSilenceEnabled)
 * - Voice Boost (Android LoudnessEnhancer gain boost)
 * - Pitch-corrected playback speed (0.5x - 3.0x)
 * - Automatic position persistence & continuous Up Next queue advancement
 */
class PlaybackService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var persistJob: Job? = null
    private var retryJob: Job? = null
    private val retriedYouTubeIds = mutableSetOf<String>()
    private var activeListenStartElapsedMs: Long? = null
    private var activeListenEpisodeId: String? = null

    @Volatile
    private var stopAtEndOfEpisode: Boolean = false

    @Volatile
    private var currentEpisodeSkipOutroSeconds: Int = 0

    private var outroSkippedEpisodeId: String? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val app = application as CadenceApplication
        val okHttpFactory = OkHttpDataSource.Factory(app.container.mediaHttpClient)
        val dataSourceFactory = DefaultDataSource.Factory(this, okHttpFactory)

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
                    activeListenStartElapsedMs = android.os.SystemClock.elapsedRealtime()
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
                    activeListenStartElapsedMs = android.os.SystemClock.elapsedRealtime()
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

        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(openAppIntent)
            .setCallback(object : MediaSession.Callback {
                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle
                ): ListenableFuture<SessionResult> {
                    when (customCommand.customAction) {
                        CMD_SET_TRIM_SILENCE -> {
                            val enabled = args.getBoolean(ARG_ENABLED, false)
                            exoPlayer.skipSilenceEnabled = enabled
                        }
                        CMD_SET_VOICE_BOOST -> {
                            val enabled = args.getBoolean(ARG_ENABLED, false)
                            applyVoiceBoost(enabled, exoPlayer.audioSessionId)
                        }
                        CMD_SET_STOP_AT_END_OF_EPISODE -> {
                            stopAtEndOfEpisode = args.getBoolean(ARG_ENABLED, false)
                        }
                        CMD_SET_SKIP_OUTRO_SECONDS -> {
                            currentEpisodeSkipOutroSeconds = args.getInt(ARG_SECONDS, 0).coerceAtLeast(0)
                            outroSkippedEpisodeId = null
                        }
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            })
            .build()
    }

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
        }
        flushListeningDelta(completed = true, overrideEpisodeId = finishedId)
        serviceScope.launch {
            val settings = app.container.settingsStore.settingsFlow.first()
            val shouldMarkPlayed = shouldStopForSleepTimer ||
                settings.repeatMode != com.cadence.podcast.data.model.RepeatMode.REPEAT_ONE
            if (shouldMarkPlayed) {
                app.container.repository.markPlayed(finishedId, true)
            }
            if (shouldStopForSleepTimer) {
                exoPlayer.pause()
                app.container.playbackController.onEndOfEpisodeSleepTimerTriggered()
                return@launch
            }
            if (settings.repeatMode == com.cadence.podcast.data.model.RepeatMode.REPEAT_ONE) {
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
                    episodePositionMs = if (settings.repeatMode == com.cadence.podcast.data.model.RepeatMode.REPEAT_ALL) 0L else next.positionMs,
                    isPlayed = next.isPlayed || settings.repeatMode == com.cadence.podcast.data.model.RepeatMode.REPEAT_ALL,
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
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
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

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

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
        const val ARG_ENABLED = "enabled"
        const val ARG_SECONDS = "seconds"

        @Volatile
        private var voiceBoostEnabled: Boolean = false

        fun buildMediaItem(
            episode: com.cadence.podcast.data.model.Episode,
            overrideUri: String? = null
        ): MediaItem {
            val uriString = overrideUri ?: episode.localPath?.takeIf {
                it.startsWith("content://") || java.io.File(it).exists()
            } ?: episode.audioUrl
            val metadata = MediaMetadata.Builder()
                .setTitle(episode.title)
                .setArtist(episode.podcastTitle)
                .setAlbumTitle(episode.podcastTitle)
                .setArtworkUri(episode.displayArtwork.takeIf { it.isNotBlank() }?.let { android.net.Uri.parse(it) })
                .build()
            return MediaItem.Builder()
                .setMediaId(episode.id)
                .setUri(uriString)
                .setMediaMetadata(metadata)
                .build()
        }
    }
}
