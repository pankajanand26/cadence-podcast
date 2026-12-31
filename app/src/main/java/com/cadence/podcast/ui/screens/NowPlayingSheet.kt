package com.cadence.podcast.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cadence.podcast.data.domain.PlayerGuidanceHelpers
import com.cadence.podcast.data.model.Bookmark
import com.cadence.podcast.data.model.Episode
import com.cadence.podcast.data.model.PlaybackState
import com.cadence.podcast.data.model.RepeatMode
import com.cadence.podcast.data.model.SleepTimerOption
import com.cadence.podcast.data.parser.TimeUtils
import com.cadence.podcast.ui.components.InteractiveWaveformScrubber
import com.cadence.podcast.ui.components.VinylPlatterArt
import com.cadence.podcast.ui.theme.LocalCadencePalette
import com.cadence.podcast.ui.theme.MonoStyle

private enum class DetailsPaneTab(val label: String) {
    NOTES("NOTES"),
    CHAPTERS("CHPT"),
    TRANSCRIPT("TEXT"),
    BOOKMARKS("MARKS")
}

/**
 * Full-screen Tactile Studio Player:
 * Adaptive portrait & landscape layout, dynamic skip interval keys, chapter waveform markers,
 * live active chapter readout, and searchable full-length transcripts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingModal(
    state: PlaybackState,
    bookmarks: List<Bookmark>,
    queue: List<Episode>,
    skipBackSeconds: Int,
    skipForwardSeconds: Int,
    onDismiss: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleFavourite: (Episode) -> Unit,
    onAddToPlaylist: (Episode) -> Unit,
    onSeek: (Long) -> Unit,
    onSkipBy: (Int) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onToggleTrimSilence: () -> Unit,
    onToggleVoiceBoost: () -> Unit,
    onSetSleepTimer: (SleepTimerOption) -> Unit,
    onAddBookmark: (String) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onPlayQueueItem: (Episode) -> Unit,
    onRemoveQueueItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onRetry: () -> Unit = {},
    onOpenQueue: () -> Unit = {},
    onCycleRepeatMode: () -> Unit = {},
    onShareEpisode: (Episode) -> Unit = {}
) {
    val episode = state.currentEpisode ?: return
    val palette = LocalCadencePalette.current

    var showAudioSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showBookmarkSheet by remember { mutableStateOf(false) }
    var showDetailsSheet by remember { mutableStateOf(false) }
    var detailsTab by remember { mutableStateOf(DetailsPaneTab.NOTES) }

    val durationMs = state.durationMs.coerceAtLeast(1L)
    val fraction = (state.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    val activeChapter = remember(state.chapters, state.positionMs) {
        PlayerGuidanceHelpers.findActiveChapter(state.chapters, state.positionMs)
    }
    val chapterMarkers = remember(state.chapters, state.durationMs) {
        PlayerGuidanceHelpers.chapterMarkerFractions(state.chapters, state.durationMs)
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            val isLandscape = maxWidth > maxHeight
            val isCompactHeight = maxHeight < 680.dp

            Column(modifier = Modifier.fillMaxSize()) {
                // Top studio header bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.keySurface)
                            .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Close", modifier = Modifier.size(22.dp))
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (state.isPlaying) palette.signalRed else palette.hairline)
                        )
                        Text(
                            text = if (state.isPlaying) "STUDIO · PLAYING" else "STUDIO · STANDBY",
                            style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.keySurface)
                                .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                                .clickable { onShareEpisode(episode) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share episode", modifier = Modifier.size(16.dp))
                        }
                        Text(
                            text = "${state.playbackSpeed}×",
                            style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground),
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.keySurface)
                                .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
                                .clickable { showAudioSheet = true }
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                        )
                    }
                }

                if (!state.errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.signalRed.copy(alpha = 0.12f))
                            .border(1.dp, palette.signalRed, RoundedCornerShape(6.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.signalRed,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "RETRY",
                            style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold),
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .border(1.dp, palette.signalRed, RoundedCornerShape(4.dp))
                                .clickable(onClick = onRetry)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                if (isLandscape) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val platterSize = (this@BoxWithConstraints.maxHeight * 0.56f).coerceIn(110.dp, 210.dp)
                        Column(
                            modifier = Modifier
                                .weight(0.42f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            VinylPlatterArt(
                                url = episode.displayArtwork,
                                title = episode.podcastTitle,
                                isPlaying = state.isPlaying,
                                modifier = Modifier.size(platterSize)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            ShowAndTitleHeader(
                                episode = episode,
                                activeChapterTitle = activeChapter?.title,
                                onOpenShow = {
                                    onDismiss()
                                    onOpenShow(episode.podcastId)
                                },
                                onOpenChapters = {
                                    detailsTab = DetailsPaneTab.CHAPTERS
                                    showDetailsSheet = true
                                }
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(0.58f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            StudioControlsBlock(
                                episode = episode,
                                state = state,
                                fraction = fraction,
                                durationMs = durationMs,
                                chapterMarkers = chapterMarkers,
                                queueCount = queue.size,
                                bookmarksCount = bookmarks.size,
                                skipBackSeconds = skipBackSeconds,
                                skipForwardSeconds = skipForwardSeconds,
                                compact = true,
                                onSeek = onSeek,
                                onPrevious = onPrevious,
                                onSkipBy = onSkipBy,
                                onTogglePlay = onTogglePlay,
                                onNext = onNext,
                                onOpenQueue = onOpenQueue,
                                onCycleRepeatMode = onCycleRepeatMode,
                                onToggleFavourite = { onToggleFavourite(episode) },
                                onAddToPlaylist = { onAddToPlaylist(episode) },
                                onOpenAudio = { showAudioSheet = true },
                                onOpenSleep = { showSleepSheet = true },
                                onOpenMark = { showBookmarkSheet = true },
                                onOpenIndex = {
                                    detailsTab = DetailsPaneTab.NOTES
                                    showDetailsSheet = true
                                }
                            )
                        }
                    }
                } else {
                    val platterSize = if (isCompactHeight) {
                        (this@BoxWithConstraints.maxHeight * 0.28f).coerceIn(124.dp, 210.dp)
                    } else {
                        minOf(
                            this@BoxWithConstraints.maxWidth * 0.64f,
                            this@BoxWithConstraints.maxHeight * 0.34f
                        ).coerceIn(170.dp, 270.dp)
                    }
                    val blockGap = if (isCompactHeight) 12.dp else 20.dp

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Spacer(modifier = Modifier.height(if (isCompactHeight) 8.dp else 14.dp))
                        VinylPlatterArt(
                            url = episode.displayArtwork,
                            title = episode.podcastTitle,
                            isPlaying = state.isPlaying,
                            modifier = Modifier.size(platterSize)
                        )
                        Spacer(modifier = Modifier.height(blockGap))
                        ShowAndTitleHeader(
                            episode = episode,
                            activeChapterTitle = activeChapter?.title,
                            onOpenShow = {
                                onDismiss()
                                onOpenShow(episode.podcastId)
                            },
                            onOpenChapters = {
                                detailsTab = DetailsPaneTab.CHAPTERS
                                showDetailsSheet = true
                            }
                        )
                        Spacer(modifier = Modifier.height(blockGap))
                        StudioControlsBlock(
                            episode = episode,
                            state = state,
                            fraction = fraction,
                            durationMs = durationMs,
                            chapterMarkers = chapterMarkers,
                            queueCount = queue.size,
                            bookmarksCount = bookmarks.size,
                            skipBackSeconds = skipBackSeconds,
                            skipForwardSeconds = skipForwardSeconds,
                            compact = isCompactHeight,
                            onSeek = onSeek,
                            onPrevious = onPrevious,
                            onSkipBy = onSkipBy,
                            onTogglePlay = onTogglePlay,
                            onNext = onNext,
                            onOpenQueue = onOpenQueue,
                            onCycleRepeatMode = onCycleRepeatMode,
                            onToggleFavourite = { onToggleFavourite(episode) },
                            onAddToPlaylist = { onAddToPlaylist(episode) },
                            onOpenAudio = { showAudioSheet = true },
                            onOpenSleep = { showSleepSheet = true },
                            onOpenMark = { showBookmarkSheet = true },
                            onOpenIndex = {
                                detailsTab = DetailsPaneTab.NOTES
                                showDetailsSheet = true
                            }
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
            }
        }
    }

    if (showAudioSheet) {
        ModalBottomSheet(onDismissRequest = { showAudioSheet = false }, sheetState = rememberModalBottomSheetState()) {
            Column(modifier = Modifier.navigationBarsPadding().padding(horizontal = 24.dp, vertical = 10.dp)) {
                Text("AUDIO & SPEED", style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.signalRed))
                Spacer(modifier = Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f).forEach { spd ->
                        val active = state.playbackSpeed == spd
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (active) palette.volt else palette.keySurface)
                                .border(1.dp, if (active) palette.onVolt else palette.hairline, RoundedCornerShape(4.dp))
                                .clickable { onSpeedChange(spd) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${spd}×", style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = if (active) palette.onVolt else MaterialTheme.colorScheme.onBackground))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Trim silence", style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = state.trimSilence, onCheckedChange = { onToggleTrimSilence() })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Voice boost", style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = state.voiceBoost, onCheckedChange = { onToggleVoiceBoost() })
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }

    if (showSleepSheet) {
        ModalBottomSheet(onDismissRequest = { showSleepSheet = false }, sheetState = rememberModalBottomSheetState()) {
            Column(modifier = Modifier.navigationBarsPadding().padding(horizontal = 24.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("SLEEP TIMER", style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.signalRed))
                    val remaining = state.sleepTimerRemainingMs
                    if (remaining != null && remaining > 0L) {
                        Text(
                            text = TimeUtils.formatDuration(remaining),
                            style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                SleepTimerOption.entries.forEach { opt ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSetSleepTimer(opt); showSleepSheet = false }
                            .padding(vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(opt.label, style = MaterialTheme.typography.bodyLarge)
                        if (state.sleepTimerOption == opt) Text("ON", style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold))
                    }
                    HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                }
                Spacer(modifier = Modifier.height(18.dp))
            }
        }
    }

    if (showBookmarkSheet) {
        var note by remember { mutableStateOf("") }
        ModalBottomSheet(onDismissRequest = { showBookmarkSheet = false }, sheetState = rememberModalBottomSheetState()) {
            Column(modifier = Modifier.navigationBarsPadding().padding(horizontal = 24.dp, vertical = 10.dp)) {
                Text("BOOKMARK · ${TimeUtils.formatDuration(state.positionMs)}", style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.signalRed))
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(value = note, onValueChange = { note = it }, placeholder = { Text("Short note…") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp))
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = { onAddBookmark(note); showBookmarkSheet = false },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.volt, contentColor = palette.onVolt)
                ) { Text("SAVE MARK", style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.onVolt)) }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }

    if (showDetailsSheet) {
        var transcriptQuery by remember { mutableStateOf("") }
        val filteredCues = remember(state.transcriptCues, transcriptQuery) {
            PlayerGuidanceHelpers.filterTranscriptCues(state.transcriptCues, transcriptQuery)
        }
        val activeCueIndex = remember(filteredCues, state.positionMs) {
            PlayerGuidanceHelpers.findActiveCueIndex(filteredCues, state.positionMs)
        }
        val transcriptListState = rememberLazyListState()

        LaunchedEffect(showDetailsSheet, detailsTab) {
            if (
                showDetailsSheet &&
                detailsTab == DetailsPaneTab.TRANSCRIPT &&
                transcriptQuery.isBlank() &&
                activeCueIndex > 0 &&
                activeCueIndex < filteredCues.size
            ) {
                transcriptListState.scrollToItem(activeCueIndex)
            }
        }

        ModalBottomSheet(onDismissRequest = { showDetailsSheet = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DetailsPaneTab.entries.forEach { t ->
                        val active = detailsTab == t
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (active) palette.volt else palette.keySurface)
                                .clickable { detailsTab = t }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(t.label, style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = if (active) palette.onVolt else MaterialTheme.colorScheme.onSurfaceVariant))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                if (detailsTab == DetailsPaneTab.TRANSCRIPT && state.transcriptCues.isNotEmpty()) {
                    OutlinedTextField(
                        value = transcriptQuery,
                        onValueChange = { transcriptQuery = it },
                        placeholder = { Text("Search ${state.transcriptCues.size} cues…") },
                        singleLine = true,
                        trailingIcon = {
                            if (transcriptQuery.isNotBlank()) {
                                IconButton(onClick = { transcriptQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                                }
                            }
                        },
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                LazyColumn(
                    state = transcriptListState,
                    modifier = Modifier.height(340.dp)
                ) {
                    when (detailsTab) {
                        DetailsPaneTab.NOTES -> item {
                            Text(
                                TimeUtils.htmlToPlainText(episode.description).ifBlank { "No show notes." },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                        DetailsPaneTab.CHAPTERS -> {
                            if (state.chapters.isEmpty()) {
                                item { Text("No chapters attached.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp)) }
                            } else {
                                items(state.chapters) { ch ->
                                    val isCurrentChapter = activeChapter?.startTimeMs == ch.startTimeMs && activeChapter?.title == ch.title
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .background(if (isCurrentChapter) palette.keySurface else Color.Transparent)
                                            .clickable { onSeek(ch.startTimeMs); showDetailsSheet = false }
                                            .padding(horizontal = 6.dp, vertical = 12.dp)
                                    ) {
                                        Text(
                                            TimeUtils.formatDuration(ch.startTimeMs),
                                            style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold),
                                            modifier = Modifier.width(64.dp)
                                        )
                                        Text(
                                            ch.title,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = if (isCurrentChapter) FontWeight.Bold else FontWeight.Normal
                                            )
                                        )
                                    }
                                    HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                                }
                            }
                        }
                        DetailsPaneTab.TRANSCRIPT -> {
                            if (state.transcriptCues.isEmpty()) {
                                item { Text("No transcript attached.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp)) }
                            } else if (filteredCues.isEmpty()) {
                                item { Text("No matching cues for \"$transcriptQuery\".", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp)) }
                            } else {
                                itemsIndexed(filteredCues) { idx, cue ->
                                    val isActiveCue = idx == activeCueIndex
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .background(if (isActiveCue) palette.keySurface else Color.Transparent)
                                            .clickable { onSeek(cue.startTimeMs); showDetailsSheet = false }
                                            .padding(horizontal = 8.dp, vertical = 8.dp)
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                TimeUtils.formatDuration(cue.startTimeMs),
                                                style = MonoStyle.copy(
                                                    color = if (isActiveCue) palette.signalRed else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    fontWeight = if (isActiveCue) FontWeight.Bold else FontWeight.Normal
                                                )
                                            )
                                            if (!cue.speaker.isNullOrBlank()) {
                                                Text(
                                                    cue.speaker.uppercase(),
                                                    style = MonoStyle.copy(color = palette.signalRed)
                                                )
                                            }
                                        }
                                        Text(
                                            cue.text,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = if (isActiveCue) FontWeight.Bold else FontWeight.Normal
                                            )
                                        )
                                    }
                                    HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                                }
                            }
                        }
                        DetailsPaneTab.BOOKMARKS -> {
                            if (bookmarks.isEmpty()) {
                                item { Text("No bookmarks yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp)) }
                            } else {
                                items(bookmarks, key = { it.id }) { bm ->
                                    Row(Modifier.fillMaxWidth().clickable { onSeek(bm.positionMs); showDetailsSheet = false }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(TimeUtils.formatDuration(bm.positionMs), style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold), modifier = Modifier.width(64.dp))
                                        Text(bm.note, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                        IconButton(onClick = { onDeleteBookmark(bm.id) }) { Icon(Icons.Outlined.DeleteOutline, "Delete", modifier = Modifier.size(18.dp)) }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ShowAndTitleHeader(
    episode: Episode,
    activeChapterTitle: String?,
    onOpenShow: () -> Unit,
    onOpenChapters: () -> Unit
) {
    val palette = LocalCadencePalette.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = episode.podcastTitle.uppercase(),
            style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable(onClick = onOpenShow)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = episode.title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (!activeChapterTitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "CH · $activeChapterTitle",
                style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.keySurface)
                    .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
                    .clickable(onClick = onOpenChapters)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun StudioControlsBlock(
    episode: Episode,
    state: PlaybackState,
    fraction: Float,
    durationMs: Long,
    chapterMarkers: List<Float>,
    queueCount: Int,
    bookmarksCount: Int,
    skipBackSeconds: Int,
    skipForwardSeconds: Int,
    compact: Boolean,
    onSeek: (Long) -> Unit,
    onPrevious: () -> Unit,
    onSkipBy: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onOpenQueue: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    onToggleFavourite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onOpenAudio: () -> Unit,
    onOpenSleep: () -> Unit,
    onOpenMark: () -> Unit,
    onOpenIndex: () -> Unit
) {
    val palette = LocalCadencePalette.current
    val playSize = if (compact) 64.dp else 74.dp

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        InteractiveWaveformScrubber(
            seed = episode.title,
            progress = fraction,
            activeColor = MaterialTheme.colorScheme.onBackground,
            inactiveColor = palette.hairline,
            playheadColor = palette.signalRed,
            onSeekFraction = { f -> onSeek((f * durationMs).toLong()) },
            modifier = Modifier.height(if (compact) 40.dp else 50.dp),
            barCount = 52,
            chapterMarkers = chapterMarkers
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(TimeUtils.formatDuration(state.positionMs), style = MonoStyle.copy(fontWeight = FontWeight.Bold))
            Text(
                "-${TimeUtils.formatDuration((state.durationMs - state.positionMs).coerceAtLeast(0L))}",
                style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
            )
        }

        Spacer(modifier = Modifier.height(if (compact) 12.dp else 18.dp))

        // Tactile transport keys (Prev / Dynamic Back / Play-Pause / Dynamic Forward / Next)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.keySurface)
                    .border(1.dp, palette.hairline, RoundedCornerShape(8.dp))
                    .clickable(onClick = onPrevious),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.SkipPrevious, "Previous", modifier = Modifier.size(22.dp))
            }
            SkipStepKey(
                seconds = skipBackSeconds,
                isForward = false,
                onClick = { onSkipBy(-skipBackSeconds) }
            )
            Box(
                modifier = Modifier
                    .size(playSize)
                    .clip(CircleShape)
                    .background(palette.volt)
                    .border(1.5.dp, palette.onVolt, CircleShape)
                    .clickable(onClick = onTogglePlay),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                    tint = palette.onVolt,
                    modifier = Modifier.size(if (compact) 32.dp else 38.dp)
                )
            }
            SkipStepKey(
                seconds = skipForwardSeconds,
                isForward = true,
                onClick = { onSkipBy(skipForwardSeconds) }
            )
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.keySurface)
                    .border(1.dp, palette.hairline, RoundedCornerShape(8.dp))
                    .clickable(onClick = onNext),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.SkipNext, "Next", modifier = Modifier.size(22.dp))
            }
        }

        Spacer(modifier = Modifier.height(if (compact) 12.dp else 18.dp))

        // Quick Queue (left) + Loop/Repeat + Favourite & Playlist bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StudioKey(
                label = "QUEUE $queueCount",
                active = queueCount > 0,
                modifier = Modifier.weight(1f),
                standalone = true,
                onClick = onOpenQueue
            )
            StudioKey(
                label = state.repeatMode.shortLabel,
                active = state.repeatMode != RepeatMode.OFF,
                modifier = Modifier.weight(1f),
                standalone = true,
                onClick = onCycleRepeatMode
            )
            StudioKey(
                label = if (episode.isSaved) "★ FAV" else "☆ FAV",
                active = episode.isSaved,
                modifier = Modifier.weight(0.85f),
                standalone = true,
                onClick = onToggleFavourite
            )
            StudioKey(
                label = "+ LIST",
                active = false,
                modifier = Modifier.weight(0.85f),
                standalone = true,
                onClick = onAddToPlaylist
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Sharp 4-key instrument strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, palette.hairline, RoundedCornerShape(8.dp))
                .background(palette.keySurface)
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val sleepLabel = when {
                state.sleepTimerOption == SleepTimerOption.OFF -> "SLEEP"
                state.sleepTimerRemainingMs != null && state.sleepTimerRemainingMs > 0L ->
                    TimeUtils.formatDuration(state.sleepTimerRemainingMs)
                else -> "TIMER"
            }
            StudioKey("AUDIO", active = state.trimSilence || state.voiceBoost, Modifier.weight(1f), onClick = onOpenAudio)
            StudioKey(sleepLabel, active = state.sleepTimerOption != SleepTimerOption.OFF, Modifier.weight(1f), onClick = onOpenSleep)
            StudioKey("MARK", active = bookmarksCount > 0, Modifier.weight(1f), onClick = onOpenMark)
            StudioKey("INDEX", active = false, Modifier.weight(1f), onClick = onOpenIndex)
        }
    }
}

@Composable
private fun SkipStepKey(
    seconds: Int,
    isForward: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalCadencePalette.current
    Column(
        modifier = Modifier
            .width(54.dp)
            .height(50.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(palette.keySurface)
            .border(1.dp, palette.hairline, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (isForward) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
            contentDescription = if (isForward) "Forward ${seconds}s" else "Back ${seconds}s",
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = if (isForward) "+${seconds}S" else "-${seconds}S",
            style = MonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold)
        )
    }
}

@Composable
private fun StudioKey(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    standalone: Boolean = false,
    onClick: () -> Unit
) {
    val palette = LocalCadencePalette.current
    val bg = when {
        active -> palette.volt
        standalone -> palette.keySurface
        else -> MaterialTheme.colorScheme.surface
    }
    val borderColor = when {
        active -> palette.onVolt
        standalone -> palette.hairline
        else -> palette.hairline.copy(alpha = 0.45f)
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MonoStyle.copy(
                fontWeight = FontWeight.Bold,
                color = if (active) palette.onVolt else MaterialTheme.colorScheme.onBackground
            )
        )
    }
}
