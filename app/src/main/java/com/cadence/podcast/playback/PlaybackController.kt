package com.cadence.podcast.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.cadence.podcast.data.domain.QueueOperations
import com.cadence.podcast.data.domain.SkipRulesEvaluator
import com.cadence.podcast.data.model.Episode
import com.cadence.podcast.data.model.PlaybackState
import com.cadence.podcast.data.model.SleepTimerOption
import com.cadence.podcast.data.repository.PodcastRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch

class PlaybackController(
    private val context: Context,
    private val repository: PodcastRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private var playJob: Job? = null
    private var metadataJob: Job? = null
    private var progressJob: Job? = null
    private var sleepTimerJob: Job? = null
    private val historyStack = ArrayDeque<String>()

    private val retriedYouTubeIds = mutableSetOf<String>()

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    suspend fun connect() {
        if (controller != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val mc = MediaController.Builder(context, token)
            .setListener(object : MediaController.Listener {
                override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
                    syncSleepExtras(extras)
                }
            })
            .buildAsync()
            .await()
        controller = mc

        mc.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
                if (isPlaying) {
                    _state.value.currentEpisode?.id?.let { retriedYouTubeIds.remove(it) }
                    startProgressTicker()
                } else {
                    progressJob?.cancel()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                _state.update { it.copy(isBuffering = buffering) }
                if (playbackState == Player.STATE_READY) {
                    _state.value.currentEpisode?.id?.let { retriedYouTubeIds.remove(it) }
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                val current = _state.value.currentEpisode
                val isYouTube = current != null &&
                    com.cadence.podcast.data.sources.YouTubeAudioResolver.isYouTubeWatchUrl(current.audioUrl)
                val retryableHttp = isRetryablePlaybackError(error)
                if (isYouTube && current != null && retryableHttp && retriedYouTubeIds.add(current.id)) {
                    // PlaybackService handles automatic 403/410 refresh in background/foreground; show buffering meanwhile
                    _state.update { it.copy(isPlaying = false, isBuffering = true, errorMessage = null) }
                    return
                }
                val detailedMessage = formatPlaybackError(error)
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = detailedMessage
                    )
                }
            }
        })

        // Restore active session or last listened episode without interrupting playback
        val activeMediaId = mc.currentMediaItem?.mediaId
        val lastId = repository.settingsStore.lastEpisodeIdFlow.first()
        val settings = repository.settingsStore.settingsFlow.first()
        _state.update {
            it.copy(
                playbackSpeed = settings.defaultPlaybackSpeed,
                trimSilence = settings.trimSilence,
                voiceBoost = settings.voiceBoost,
                repeatMode = settings.repeatMode
            )
        }
        refreshSkipConfig(settings.skipBackSeconds, settings.skipForwardSeconds)
        syncSleepExtras(mc.sessionExtras)

        val targetId = activeMediaId ?: lastId
        if (targetId != null && _state.value.currentEpisode == null) {
            repository.getEpisode(targetId)?.let { ep ->
                val isLiveItem = activeMediaId == ep.id
                val pos = if (isLiveItem) mc.currentPosition.coerceAtLeast(0L) else ep.positionMs
                val dur = if (isLiveItem && mc.duration > 0L) mc.duration else ep.durationMs
                _state.update {
                    it.copy(
                        currentEpisode = ep,
                        isPlaying = isLiveItem && mc.isPlaying,
                        positionMs = pos,
                        durationMs = dur
                    )
                }
                loadMetadataExtras(ep)
                if (isLiveItem && mc.isPlaying) {
                    startProgressTicker()
                }
            }
        }
    }

    fun playEpisode(
        episode: Episode,
        recordInHistory: Boolean = true,
        forceRefreshYouTube: Boolean = false
    ) {
        if (!forceRefreshYouTube) {
            retriedYouTubeIds.remove(episode.id)
        }
        val prevId = _state.value.currentEpisode?.id
        if (recordInHistory && prevId != null && prevId != episode.id) {
            if (historyStack.lastOrNull() != prevId) {
                historyStack.addLast(prevId)
                while (historyStack.size > 40) historyStack.removeFirst()
            }
        }
        playJob?.cancel()
        metadataJob?.cancel()
        playJob = scope.launch {
            connect()
            val mc = controller ?: return@launch
            val isYouTube = com.cadence.podcast.data.sources.YouTubeAudioResolver.isYouTubeWatchUrl(episode.audioUrl)
            _state.update {
                it.copy(
                    currentEpisode = episode,
                    isPlaying = false,
                    isBuffering = true,
                    positionMs = episode.positionMs,
                    durationMs = episode.durationMs,
                    chapters = emptyList(),
                    transcriptCues = emptyList(),
                    errorMessage = null
                )
            }

            val resolvedUri = repository.resolvePlayableAudioUri(
                episode,
                forceRefresh = forceRefreshYouTube
            ).getOrElse { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = err.message ?: if (isYouTube) "Unable to extract YouTube audio stream" else "Unable to play episode"
                    )
                }
                return@launch
            }

            val settings = repository.settingsStore.settingsFlow.first()
            val show = repository.getPodcastOnce(episode.podcastId)
            val speed = show?.playbackSpeedOverride ?: settings.defaultPlaybackSpeed
            val startPos = SkipRulesEvaluator.resolveStartPositionMs(
                episodePositionMs = episode.positionMs,
                isPlayed = episode.isPlayed,
                durationMs = episode.durationMs,
                skipIntroSeconds = show?.skipIntroSeconds ?: 0
            )

            val mediaItem = PlaybackService.buildMediaItem(episode, overrideUri = resolvedUri)
            mc.setMediaItem(mediaItem)
            mc.playbackParameters = PlaybackParameters(speed)
            sendCustomToggle(PlaybackService.CMD_SET_TRIM_SILENCE, settings.trimSilence)
            sendCustomToggle(PlaybackService.CMD_SET_VOICE_BOOST, settings.voiceBoost)
            sendCustomToggle(
                PlaybackService.CMD_SET_STOP_AT_END_OF_EPISODE,
                _state.value.sleepTimerOption == SleepTimerOption.END_OF_EPISODE
            )
            sendCustomInt(
                PlaybackService.CMD_SET_SKIP_OUTRO_SECONDS,
                PlaybackService.ARG_SECONDS,
                show?.skipOutroSeconds ?: 0
            )
            mc.prepare()
            if (startPos > 0L) mc.seekTo(startPos)
            mc.play()

            repository.settingsStore.setLastEpisodeId(episode.id)
            _state.update {
                it.copy(
                    currentEpisode = episode,
                    isPlaying = true,
                    isBuffering = true,
                    positionMs = startPos,
                    durationMs = episode.durationMs,
                    playbackSpeed = speed,
                    trimSilence = settings.trimSilence,
                    voiceBoost = settings.voiceBoost,
                    repeatMode = settings.repeatMode,
                    chapters = emptyList(),
                    transcriptCues = emptyList(),
                    errorMessage = null
                )
            }
            loadMetadataExtras(episode)
            startProgressTicker()
        }
    }

    fun syncCurrentEpisode(episode: Episode, startPositionMs: Long) {
        _state.update {
            it.copy(
                currentEpisode = episode,
                isPlaying = true,
                isBuffering = true,
                positionMs = startPositionMs,
                durationMs = episode.durationMs,
                chapters = emptyList(),
                transcriptCues = emptyList(),
                errorMessage = null
            )
        }
        loadMetadataExtras(episode)
        startProgressTicker()
    }

    fun cycleRepeatMode(): com.cadence.podcast.data.model.RepeatMode {
        val next = _state.value.repeatMode.next()
        setRepeatMode(next)
        return next
    }

    fun setRepeatMode(mode: com.cadence.podcast.data.model.RepeatMode) {
        _state.update { it.copy(repeatMode = mode) }
        scope.launch {
            repository.settingsStore.update { it.copy(repeatMode = mode) }
        }
    }

    private fun loadMetadataExtras(episode: Episode) {
        metadataJob?.cancel()
        metadataJob = scope.launch {
            launch {
                val chapters = repository.loadChapters(episode)
                _state.update { s -> if (s.currentEpisode?.id == episode.id) s.copy(chapters = chapters) else s }
            }
            launch {
                val cues = repository.loadTranscript(episode)
                _state.update { s -> if (s.currentEpisode?.id == episode.id) s.copy(transcriptCues = cues) else s }
            }
        }
    }

    fun togglePlayPause() {
        val current = _state.value.currentEpisode ?: return
        scope.launch {
            connect()
            val mc = controller ?: return@launch
            if (mc.mediaItemCount == 0 || mc.currentMediaItem?.mediaId != current.id) {
                playEpisode(current, recordInHistory = false)
                return@launch
            }
            if (mc.isPlaying) mc.pause() else mc.play()
        }
    }

    fun startOrTogglePlay(fallbackOrdered: List<Episode> = emptyList()) {
        val current = _state.value.currentEpisode
        if (current != null) {
            togglePlayPause()
        } else {
            fallbackOrdered.firstOrNull()?.let { playEpisode(it) }
        }
    }

    fun playNext(queue: List<Episode>, fallbackFeed: List<Episode> = emptyList()): Boolean {
        val currentId = _state.value.currentEpisode?.id
        val nextId = QueueOperations.nextAfter(
            queueIds = queue.map { it.id },
            currentEpisodeId = currentId,
            fallbackOrderedIds = fallbackFeed.map { it.id },
            repeatMode = _state.value.repeatMode
        ) ?: return false
        if (nextId == currentId && _state.value.repeatMode == com.cadence.podcast.data.model.RepeatMode.REPEAT_ONE) {
            seekTo(0L)
            controller?.play()
            return true
        }
        val nextEp = queue.firstOrNull { it.id == nextId } ?: fallbackFeed.firstOrNull { it.id == nextId }
        if (nextEp != null) {
            playEpisode(nextEp)
            return true
        }
        scope.launch {
            repository.getEpisode(nextId)?.let { playEpisode(it) }
        }
        return true
    }

    fun playPrevious(orderedFeed: List<Episode> = emptyList()): Boolean {
        val currentId = _state.value.currentEpisode?.id
        val posMs = _state.value.positionMs
        val prevId = QueueOperations.previousBefore(
            historyStack = historyStack.toList(),
            currentEpisodeId = currentId,
            orderedIds = orderedFeed.map { it.id },
            repeatMode = _state.value.repeatMode
        )
        if (prevId != null && (posMs < 15_000L || !_state.value.isPlaying)) {
            while (historyStack.isNotEmpty()) {
                val popped = historyStack.removeLast()
                if (popped == prevId) break
            }
            val inMemory = orderedFeed.firstOrNull { it.id == prevId }
            if (inMemory != null) {
                playEpisode(inMemory, recordInHistory = false)
            } else {
                scope.launch {
                    repository.getEpisode(prevId)?.let { playEpisode(it, recordInHistory = false) }
                }
            }
            return true
        }
        if (currentId != null) {
            seekTo(0L)
            return true
        }
        return false
    }

    fun seekTo(positionMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        controller?.seekTo(safePos)
        _state.update { it.copy(positionMs = safePos) }
    }

    fun skipBy(deltaSeconds: Int) {
        val mc = controller ?: return
        val target = (mc.currentPosition + deltaSeconds * 1000L).coerceAtLeast(0L)
        val dur = mc.duration.takeIf { it > 0 }
        val finalPos = if (dur != null) target.coerceAtMost(dur) else target
        mc.seekTo(finalPos)
        _state.update { it.copy(positionMs = finalPos) }
    }

    fun setPlaybackSpeed(speed: Float, applyToCurrentShowOnly: Boolean = false) {
        val clamped = speed.coerceIn(0.5f, 3.0f)
        controller?.playbackParameters = PlaybackParameters(clamped)
        _state.update { it.copy(playbackSpeed = clamped) }
        scope.launch {
            val ep = _state.value.currentEpisode
            if (applyToCurrentShowOnly && ep != null) {
                repository.setPodcastSpeed(ep.podcastId, clamped)
            } else {
                repository.settingsStore.update { it.copy(defaultPlaybackSpeed = clamped) }
            }
        }
    }

    fun applyDefaultSpeedIfNoOverride(defaultSpeed: Float) {
        val clamped = defaultSpeed.coerceIn(0.5f, 3.0f)
        scope.launch {
            val ep = _state.value.currentEpisode
            val showOverride = ep?.let { repository.getPodcastOnce(it.podcastId)?.playbackSpeedOverride }
            if (showOverride == null) {
                controller?.playbackParameters = PlaybackParameters(clamped)
                _state.update { it.copy(playbackSpeed = clamped) }
            }
        }
    }

    fun setCurrentShowSpeedIfPlaying(podcastId: String, speedOverride: Float?, defaultSpeed: Float) {
        if (_state.value.currentEpisode?.podcastId != podcastId) return
        val target = (speedOverride ?: defaultSpeed).coerceIn(0.5f, 3.0f)
        controller?.playbackParameters = PlaybackParameters(target)
        _state.update { it.copy(playbackSpeed = target) }
    }

    fun setCurrentShowOutroIfPlaying(podcastId: String, outroSeconds: Int) {
        if (_state.value.currentEpisode?.podcastId != podcastId) return
        sendCustomInt(
            PlaybackService.CMD_SET_SKIP_OUTRO_SECONDS,
            PlaybackService.ARG_SECONDS,
            outroSeconds.coerceAtLeast(0)
        )
    }

    fun setTrimSilence(enabled: Boolean, persist: Boolean = true) {
        sendCustomToggle(PlaybackService.CMD_SET_TRIM_SILENCE, enabled)
        _state.update { it.copy(trimSilence = enabled) }
        if (persist) {
            scope.launch { repository.settingsStore.update { it.copy(trimSilence = enabled) } }
        }
    }

    fun setVoiceBoost(enabled: Boolean, persist: Boolean = true) {
        sendCustomToggle(PlaybackService.CMD_SET_VOICE_BOOST, enabled)
        _state.update { it.copy(voiceBoost = enabled) }
        if (persist) {
            scope.launch { repository.settingsStore.update { it.copy(voiceBoost = enabled) } }
        }
    }

    fun toggleTrimSilence() = setTrimSilence(!_state.value.trimSilence, persist = true)

    fun toggleVoiceBoost() = setVoiceBoost(!_state.value.voiceBoost, persist = true)

    fun refreshSkipConfig(skipBackSeconds: Int, skipForwardSeconds: Int) {
        val bundle = Bundle().apply {
            putInt(PlaybackService.ARG_SKIP_BACK, skipBackSeconds)
            putInt(PlaybackService.ARG_SKIP_FORWARD, skipForwardSeconds)
        }
        controller?.sendCustomCommand(
            SessionCommand(PlaybackService.CMD_REFRESH_SKIP_CONFIG, Bundle.EMPTY),
            bundle
        )
    }

    fun setSleepTimer(option: SleepTimerOption) {
        scope.launch {
            connect()
            val bundle = Bundle().apply {
                putString(PlaybackService.ARG_SLEEP_OPTION, option.name)
            }
            controller?.sendCustomCommand(
                SessionCommand(PlaybackService.CMD_SET_SLEEP_TIMER, Bundle.EMPTY),
                bundle
            )
            // Optimistic local state while waiting for sessionExtras confirmation
            val endElapsed = when (option) {
                SleepTimerOption.OFF, SleepTimerOption.END_OF_EPISODE -> 0L
                else -> option.durationMs?.let { android.os.SystemClock.elapsedRealtime() + it } ?: 0L
            }
            applySleepTimerUiState(option, endElapsed)
        }
    }

    private fun syncSleepExtras(extras: Bundle) {
        val optionName = extras.getString(PlaybackService.EXTRA_SLEEP_OPTION) ?: return
        val option = runCatching { SleepTimerOption.valueOf(optionName) }.getOrNull() ?: SleepTimerOption.OFF
        val endElapsed = extras.getLong(PlaybackService.EXTRA_SLEEP_END_ELAPSED_MS, 0L)
        applySleepTimerUiState(option, endElapsed)
    }

    private fun applySleepTimerUiState(option: SleepTimerOption, endElapsedMs: Long) {
        sleepTimerJob?.cancel()
        if (option == SleepTimerOption.OFF) {
            _state.update { it.copy(sleepTimerOption = SleepTimerOption.OFF, sleepTimerRemainingMs = null) }
            return
        }
        if (option == SleepTimerOption.END_OF_EPISODE) {
            _state.update { it.copy(sleepTimerOption = SleepTimerOption.END_OF_EPISODE, sleepTimerRemainingMs = null) }
            return
        }
        val initialRemaining = (endElapsedMs - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        if (endElapsedMs <= 0L || initialRemaining == 0L) {
            _state.update { it.copy(sleepTimerOption = SleepTimerOption.OFF, sleepTimerRemainingMs = null) }
            return
        }
        _state.update { it.copy(sleepTimerOption = option, sleepTimerRemainingMs = initialRemaining) }
        sleepTimerJob = scope.launch {
            while (true) {
                val remaining = (endElapsedMs - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                _state.update { it.copy(sleepTimerRemainingMs = remaining) }
                if (remaining <= 0L) break
                delay(1_000L)
            }
        }
    }

    fun onEndOfEpisodeSleepTimerTriggered() {
        sleepTimerJob?.cancel()
        _state.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                sleepTimerOption = SleepTimerOption.OFF,
                sleepTimerRemainingMs = null
            )
        }
    }

    fun onYouTubeStreamRefreshing(episodeId: String) {
        _state.update { s ->
            if (s.currentEpisode?.id == episodeId) s.copy(isPlaying = false, isBuffering = true, errorMessage = null) else s
        }
    }

    fun onPlaybackErrorMessage(episodeId: String, message: String) {
        _state.update { s ->
            if (s.currentEpisode?.id == episodeId) s.copy(isPlaying = false, isBuffering = false, errorMessage = message) else s
        }
    }

    fun onEpisodeRemoved(episodeId: String) {
        if (_state.value.currentEpisode?.id == episodeId) {
            playJob?.cancel()
            metadataJob?.cancel()
            controller?.pause()
            controller?.clearMediaItems()
            _state.update {
                it.copy(
                    currentEpisode = null,
                    isPlaying = false,
                    isBuffering = false,
                    positionMs = 0L,
                    durationMs = 0L,
                    chapters = emptyList(),
                    transcriptCues = emptyList(),
                    errorMessage = null
                )
            }
        }
    }

    fun retryCurrent() {
        val current = _state.value.currentEpisode ?: return
        val isYouTube = com.cadence.podcast.data.sources.YouTubeAudioResolver.isYouTubeWatchUrl(current.audioUrl)
        playEpisode(current, recordInHistory = false, forceRefreshYouTube = isYouTube)
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    private fun sendCustomToggle(action: String, enabled: Boolean) {
        val bundle = Bundle().apply { putBoolean(PlaybackService.ARG_ENABLED, enabled) }
        controller?.sendCustomCommand(SessionCommand(action, Bundle.EMPTY), bundle)
    }

    private fun sendCustomInt(action: String, key: String, value: Int) {
        val bundle = Bundle().apply { putInt(key, value) }
        controller?.sendCustomCommand(SessionCommand(action, Bundle.EMPTY), bundle)
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (true) {
                val mc = controller ?: break
                val playing = mc.isPlaying
                val pos = mc.currentPosition.coerceAtLeast(0L)
                val dur = mc.duration.takeIf { d -> d > 0L } ?: _state.value.durationMs
                val current = _state.value
                if (
                    current.isPlaying != playing ||
                    current.durationMs != dur ||
                    (playing && current.positionMs / 1000L != pos / 1000L)
                ) {
                    _state.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = dur,
                            isPlaying = playing
                        )
                    }
                }
                if (!playing) break
                delay(500L)
            }
        }
    }

    companion object {
        fun isRetryablePlaybackError(error: androidx.media3.common.PlaybackException): Boolean {
            val httpCode = findHttpStatusCode(error)
            if (httpCode != null) {
                return com.cadence.podcast.data.sources.YouTubeAudioResolver.isRetryableHttpCode(httpCode)
            }
            return error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
        }

        fun formatPlaybackError(error: androidx.media3.common.PlaybackException): String {
            val httpCode = findHttpStatusCode(error)
            val base = error.localizedMessage?.takeIf { it.isNotBlank() } ?: error.errorCodeName
            return if (httpCode != null) "Playback error (HTTP $httpCode): $base" else base
        }

        @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
        private fun findHttpStatusCode(error: Throwable?): Int? {
            var cursor = error
            var depth = 0
            while (cursor != null && depth < 8) {
                if (cursor is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
                    return cursor.responseCode
                }
                cursor = cursor.cause
                depth++
            }
            return null
        }
    }
}
