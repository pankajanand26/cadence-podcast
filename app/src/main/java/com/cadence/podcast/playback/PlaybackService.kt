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
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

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

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val app = application as CadenceApplication
        val okHttpFactory = OkHttpDataSource.Factory(app.container.okHttpClient)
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

        exoPlayer.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachLoudnessEnhancer(audioSessionId)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    val finishedId = exoPlayer.currentMediaItem?.mediaId ?: return
                    serviceScope.launch {
                        app.container.repository.markPlayed(finishedId, true)
                        val settings = app.container.settingsStore.settingsFlow.first()
                        if (settings.continuousQueuePlayback) {
                            val next = app.container.repository.popNextInQueue(finishedId)
                            if (next != null) {
                                val nextItem = buildMediaItem(next)
                                exoPlayer.setMediaItem(nextItem)
                                exoPlayer.prepare()
                                exoPlayer.seekTo(next.positionMs)
                                exoPlayer.play()
                            }
                        }
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) startPersistLoop() else saveCurrentPositionOnce()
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
            while (true) {
                saveCurrentPositionOnce()
                delay(4_000L)
            }
        }
    }

    private fun saveCurrentPositionOnce() {
        val exo = player ?: return
        val epId = exo.currentMediaItem?.mediaId ?: return
        val pos = exo.currentPosition.coerceAtLeast(0L)
        val dur = exo.duration.takeIf { it > 0L } ?: 0L
        val app = application as CadenceApplication
        serviceScope.launch(Dispatchers.IO) {
            app.container.repository.updateEpisodePosition(epId, pos, dur)
            app.container.settingsStore.setLastEpisodeId(epId)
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
        saveCurrentPositionOnce()
        persistJob?.cancel()
        serviceScope.cancel()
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
        const val ARG_ENABLED = "enabled"

        @Volatile
        private var voiceBoostEnabled: Boolean = false

        fun buildMediaItem(episode: com.cadence.podcast.data.model.Episode): MediaItem {
            val uriString = episode.localPath?.takeIf {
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
