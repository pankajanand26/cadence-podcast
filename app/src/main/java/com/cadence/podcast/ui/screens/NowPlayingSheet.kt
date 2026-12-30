package com.cadence.podcast.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cadence.podcast.data.model.Bookmark
import com.cadence.podcast.data.model.Episode
import com.cadence.podcast.data.model.PlaybackState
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
 * Giant spinning vinyl platter + draggable 52-bar waveform scrubber + Electric Volt play key +
 * razor-sharp hardware bottom strip for Audio, Sleep, Mark, and Notes/Chapters/Transcript.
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
    onCycleRepeatMode: () -> Unit = {}
) {
    val episode = state.currentEpisode ?: return
    val palette = LocalCadencePalette.current

    var showAudioSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showBookmarkSheet by remember { mutableStateOf(false) }
    var showDetailsSheet by remember { mutableStateOf(false) }

    val durationMs = state.durationMs.coerceAtLeast(1L)
    val fraction = (state.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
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

            if (!state.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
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

            Spacer(modifier = Modifier.weight(1f))

            // Spinning vinyl platter with bespoke geometric center label
            VinylPlatterArt(
                url = episode.displayArtwork,
                title = episode.podcastTitle,
                isPlaying = state.isPlaying,
                modifier = Modifier
                    .fillMaxWidth(0.68f)
                    .aspectRatio(1f)
            )

            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = episode.podcastTitle.uppercase(),
                style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold),
                modifier = Modifier.clickable {
                    onDismiss()
                    onOpenShow(episode.podcastId)
                }
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = episode.title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(28.dp))

            InteractiveWaveformScrubber(
                seed = episode.title,
                progress = fraction,
                activeColor = MaterialTheme.colorScheme.onBackground,
                inactiveColor = palette.hairline,
                playheadColor = palette.signalRed,
                onSeekFraction = { f -> onSeek((f * durationMs).toLong()) },
                modifier = Modifier.height(52.dp),
                barCount = 52
            )
            Spacer(modifier = Modifier.height(10.dp))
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

            Spacer(modifier = Modifier.height(22.dp))

            // Tactile transport keys (Prev / Back / Play-Pause / Forward / Next)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.keySurface)
                        .border(1.dp, palette.hairline, RoundedCornerShape(8.dp))
                        .clickable(onClick = onPrevious),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.SkipPrevious, "Previous", modifier = Modifier.size(22.dp))
                }
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.keySurface)
                        .border(1.dp, palette.hairline, RoundedCornerShape(8.dp))
                        .clickable { onSkipBy(-skipBackSeconds) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Replay10, "Back", modifier = Modifier.size(24.dp))
                }
                Box(
                    modifier = Modifier
                        .size(76.dp)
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
                        modifier = Modifier.size(38.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.keySurface)
                        .border(1.dp, palette.hairline, RoundedCornerShape(8.dp))
                        .clickable { onSkipBy(skipForwardSeconds) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Forward30, "Forward", modifier = Modifier.size(24.dp))
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.keySurface)
                        .border(1.dp, palette.hairline, RoundedCornerShape(8.dp))
                        .clickable(onClick = onNext),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.SkipNext, "Next", modifier = Modifier.size(22.dp))
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Quick Queue (left) + Loop/Repeat + Favourite & Playlist bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StudioKey(
                    label = "QUEUE ${queue.size}",
                    active = queue.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                    standalone = true
                ) { onOpenQueue() }
                StudioKey(
                    label = state.repeatMode.shortLabel,
                    active = state.repeatMode != com.cadence.podcast.data.model.RepeatMode.OFF,
                    modifier = Modifier.weight(1f),
                    standalone = true
                ) { onCycleRepeatMode() }
                StudioKey(
                    label = if (episode.isSaved) "★ FAV" else "☆ FAV",
                    active = episode.isSaved,
                    modifier = Modifier.weight(0.85f),
                    standalone = true
                ) { onToggleFavourite(episode) }
                StudioKey(
                    label = "+ LIST",
                    active = false,
                    modifier = Modifier.weight(0.85f),
                    standalone = true
                ) { onAddToPlaylist(episode) }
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
                StudioKey("AUDIO", active = state.trimSilence || state.voiceBoost, Modifier.weight(1f)) { showAudioSheet = true }
                StudioKey(
                    if (state.sleepTimerOption == SleepTimerOption.OFF) "SLEEP" else "TIMER",
                    active = state.sleepTimerOption != SleepTimerOption.OFF,
                    Modifier.weight(1f)
                ) { showSleepSheet = true }
                StudioKey("MARK", active = bookmarks.isNotEmpty(), Modifier.weight(1f)) { showBookmarkSheet = true }
                StudioKey("INDEX", active = false, Modifier.weight(1f)) { showDetailsSheet = true }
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
                Text("SLEEP TIMER", style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.signalRed))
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
        var tab by remember { mutableStateOf(DetailsPaneTab.NOTES) }
        ModalBottomSheet(onDismissRequest = { showDetailsSheet = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DetailsPaneTab.entries.forEach { t ->
                        val active = tab == t
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (active) palette.volt else palette.keySurface)
                                .clickable { tab = t }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(t.label, style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = if (active) palette.onVolt else MaterialTheme.colorScheme.onSurfaceVariant))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                LazyColumn(modifier = Modifier.height(320.dp)) {
                    when (tab) {
                        DetailsPaneTab.NOTES -> item {
                            Text(TimeUtils.htmlToPlainText(episode.description).ifBlank { "No show notes." }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
                        }
                        DetailsPaneTab.CHAPTERS -> {
                            if (state.chapters.isEmpty()) item { Text("No chapters attached.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp)) }
                            else items(state.chapters) { ch ->
                                Row(Modifier.fillMaxWidth().clickable { onSeek(ch.startTimeMs); showDetailsSheet = false }.padding(vertical = 12.dp)) {
                                    Text(TimeUtils.formatDuration(ch.startTimeMs), style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold), modifier = Modifier.width(64.dp))
                                    Text(ch.title, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        DetailsPaneTab.TRANSCRIPT -> {
                            if (state.transcriptCues.isEmpty()) item { Text("No transcript attached.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp)) }
                            else items(state.transcriptCues.take(150)) { cue ->
                                Column(Modifier.fillMaxWidth().clickable { onSeek(cue.startTimeMs); showDetailsSheet = false }.padding(vertical = 8.dp)) {
                                    Text(TimeUtils.formatDuration(cue.startTimeMs), style = MonoStyle.copy(color = palette.signalRed))
                                    Text(cue.text, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        DetailsPaneTab.BOOKMARKS -> {
                            if (bookmarks.isEmpty()) item { Text("No bookmarks yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp)) }
                            else items(bookmarks, key = { it.id }) { bm ->
                                Row(Modifier.fillMaxWidth().clickable { onSeek(bm.positionMs); showDetailsSheet = false }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(TimeUtils.formatDuration(bm.positionMs), style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold), modifier = Modifier.width(64.dp))
                                    Text(bm.note, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    IconButton(onClick = { onDeleteBookmark(bm.id) }) { Icon(Icons.Outlined.DeleteOutline, "Delete", modifier = Modifier.size(18.dp)) }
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
            style = MonoStyle.copy(
                fontWeight = FontWeight.Bold,
                color = if (active) palette.onVolt else MaterialTheme.colorScheme.onBackground
            )
        )
    }
}
