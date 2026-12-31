package com.cadence.podcast.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cadence.podcast.data.model.DownloadStatus
import com.cadence.podcast.data.model.Episode
import com.cadence.podcast.data.model.PlaybackState
import com.cadence.podcast.data.parser.TimeUtils
import com.cadence.podcast.ui.components.EmptyStateMessage
import com.cadence.podcast.ui.components.InteractiveWaveformScrubber
import com.cadence.podcast.ui.components.TimelineEpisodeRow
import com.cadence.podcast.ui.components.VinylPlatterArt
import com.cadence.podcast.ui.theme.LocalCadencePalette
import com.cadence.podcast.ui.theme.MonoStyle
import com.cadence.podcast.ui.viewmodel.InboxFilter

/**
 * Hero Tape Deck + Numbered Editorial Timeline ("NOW"):
 * Immediately breaks away from generic card-list podcast apps by putting a live
 * interactive waveform hardware deck right on the home screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListenScreen(
    episodes: List<Episode>,
    queue: List<Episode>,
    playbackState: PlaybackState,
    isRefreshing: Boolean,
    hasSubscriptions: Boolean,
    isDarkTheme: Boolean,
    inboxFilter: InboxFilter = InboxFilter.ALL,
    onSelectInboxFilter: (InboxFilter) -> Unit = {},
    onToggleTheme: () -> Unit,
    onRefresh: () -> Unit,
    onPlayEpisode: (Episode) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleTrimSilence: () -> Unit,
    onToggleVoiceBoost: () -> Unit,
    onExpandStudio: () -> Unit,
    onQueueEpisode: (Episode) -> Unit,
    onPlayNextEpisode: (Episode) -> Unit = {},
    onRemoveFromQueue: (String) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onClearQueue: () -> Unit,
    onAddEpisodeToPlaylist: (Episode) -> Unit,
    onDownloadEpisode: (Episode) -> Unit,
    onTogglePlayed: (Episode) -> Unit,
    onToggleSaved: (Episode) -> Unit,
    onGoToSearch: () -> Unit,
    onShareEpisode: (Episode) -> Unit = {},
    bottomPadding: PaddingValues
) {
    val palette = LocalCadencePalette.current
    var sheetEpisode by remember { mutableStateOf<Episode?>(null) }
    var showClearQueueConfirm by remember { mutableStateOf(false) }

    val queueIndexById = remember(queue) {
        queue.mapIndexed { index, episode -> episode.id to index }.toMap()
    }
    val orderedFeed = remember(queue, episodes, queueIndexById, inboxFilter) {
        if (inboxFilter == InboxFilter.ALL) {
            queue + episodes.filterNot { it.id in queueIndexById }
        } else {
            episodes
        }
    }
    val deckEpisode = playbackState.currentEpisode ?: orderedFeed.firstOrNull()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = bottomPadding
    ) {
        // Architectural top bar with live readout & Light/Dark switch
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 22.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (playbackState.isPlaying) palette.signalRed else palette.hairline)
                        )
                        Text(
                            text = if (playbackState.isPlaying) "ON AIR · ${playbackState.playbackSpeed}×" else "CADENCE DECK 01",
                            style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HardwareIconKey(
                            onClick = onRefresh,
                            enabled = !isRefreshing
                        ) {
                            if (isRefreshing) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 1.6.dp)
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh",
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        HardwareIconKey(onClick = onToggleTheme) {
                            Icon(
                                imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                contentDescription = "Toggle theme",
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Now",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(14.dp))
            }
        }

        // Tactile Hardware Tape / Waveform Deck
        if (deckEpisode != null) {
            item {
                val isLoadedCurrent = playbackState.currentEpisode?.id == deckEpisode.id
                val posMs = if (isLoadedCurrent) playbackState.positionMs else deckEpisode.positionMs
                val durMs = if (isLoadedCurrent && playbackState.durationMs > 0L) playbackState.durationMs else deckEpisode.durationMs.coerceAtLeast(1L)
                val fraction = (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
                val isPlayingNow = isLoadedCurrent && playbackState.isPlaying

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.deckSurface)
                        .border(1.dp, palette.deckRule, RoundedCornerShape(10.dp))
                        .padding(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        VinylPlatterArt(
                            url = deckEpisode.displayArtwork,
                            title = deckEpisode.podcastTitle,
                            isPlaying = isPlayingNow,
                            modifier = Modifier
                                .size(64.dp)
                                .clickable {
                                    if (isLoadedCurrent) onExpandStudio() else onPlayEpisode(deckEpisode)
                                }
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = deckEpisode.podcastTitle.uppercase(),
                                style = MonoStyle.copy(color = palette.volt),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = deckEpisode.title,
                                style = MaterialTheme.typography.titleMedium.copy(color = palette.deckInk),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        // Chunky Electric Volt tactile Play key
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(palette.volt)
                                .clickable {
                                    if (isLoadedCurrent) onTogglePlayPause() else onPlayEpisode(deckEpisode)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlayingNow) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlayingNow) "Pause" else "Play",
                                tint = palette.onVolt,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    InteractiveWaveformScrubber(
                        seed = deckEpisode.title,
                        progress = fraction,
                        activeColor = palette.volt,
                        inactiveColor = palette.deckRule,
                        playheadColor = palette.signalRed,
                        onSeekFraction = { f ->
                            if (!isLoadedCurrent) onPlayEpisode(deckEpisode)
                            onSeek((f * durMs).toLong())
                        },
                        modifier = Modifier.height(42.dp)
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = TimeUtils.formatDuration(posMs),
                            style = MonoStyle.copy(color = palette.deckInk)
                        )
                        Text(
                            text = "-${TimeUtils.formatDuration((durMs - posMs).coerceAtLeast(0L))}",
                            style = MonoStyle.copy(color = palette.deckMuted)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(thickness = 1.dp, color = palette.deckRule)
                    Spacer(modifier = Modifier.height(12.dp))

                    // Hardware toggle keys row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DeckKeyPill(
                                label = "${playbackState.playbackSpeed}×",
                                active = playbackState.playbackSpeed != 1.0f,
                                onClick = onCycleSpeed
                            )
                            DeckKeyPill(
                                label = "TRIM",
                                active = playbackState.trimSilence,
                                onClick = onToggleTrimSilence
                            )
                            DeckKeyPill(
                                label = "BOOST",
                                active = playbackState.voiceBoost,
                                onClick = onToggleVoiceBoost
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable {
                                    if (isLoadedCurrent) onExpandStudio() else onPlayEpisode(deckEpisode)
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInFull,
                                contentDescription = "Open Studio",
                                tint = palette.deckMuted,
                                modifier = Modifier.size(13.dp)
                            )
                            Text("STUDIO", style = MonoStyle.copy(color = palette.deckMuted))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(26.dp))
            }
        }

        // Section label for numbered timeline queue
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (queue.isNotEmpty()) "QUEUE (${queue.size}) · UP NEXT" else "UP NEXT TIMELINE",
                    style = MonoStyle.copy(
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (queue.isNotEmpty()) {
                        Text(
                            text = "CLEAR QUEUE",
                            style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold),
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { showClearQueueConfirm = true }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "${orderedFeed.size} ITEMS",
                        style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 20.dp),
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InboxFilter.entries.forEach { filterOpt ->
                    val selected = filterOpt == inboxFilter
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (selected) palette.volt else palette.keySurface)
                            .border(
                                1.dp,
                                if (selected) palette.onVolt else palette.hairline,
                                RoundedCornerShape(4.dp)
                            )
                            .clickable { onSelectInboxFilter(filterOpt) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = filterOpt.label.uppercase(),
                            style = MonoStyle.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (selected) palette.onVolt else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }

        if (!hasSubscriptions && queue.isEmpty()) {
            item {
                EmptyStateMessage(
                    title = "Deck is empty",
                    subtitle = "Tune into live directories, YouTube channels, or paste any RSS feed in Find.",
                    actionLabel = "Open tuner",
                    onAction = onGoToSearch
                )
            }
        } else if (orderedFeed.isEmpty() && inboxFilter != InboxFilter.ALL) {
            item {
                EmptyStateMessage(
                    title = "No ${inboxFilter.label.lowercase()} episodes",
                    subtitle = "Switch back to All to see queued and recent episodes.",
                    actionLabel = "Show all",
                    onAction = { onSelectInboxFilter(InboxFilter.ALL) }
                )
            }
        } else if (orderedFeed.isEmpty()) {
            item {
                EmptyStateMessage(
                    title = "All caught up",
                    subtitle = "Refresh feeds to pull fresh episodes into your timeline.",
                    actionLabel = "Refresh",
                    onAction = onRefresh
                )
            }
        } else {
            itemsIndexed(orderedFeed, key = { _, ep -> ep.id }) { idx, ep ->
                val isCurrent = playbackState.currentEpisode?.id == ep.id
                val queueIndex = queueIndexById[ep.id] ?: -1
                val isQueued = queueIndex >= 0
                TimelineEpisodeRow(
                    index = idx,
                    episode = ep,
                    isCurrent = isCurrent,
                    isPlaying = isCurrent && playbackState.isPlaying,
                    onLoadClick = { onPlayEpisode(ep) },
                    onOpenDetails = { sheetEpisode = ep },
                    isQueued = isQueued,
                    onQueueClick = {
                        if (isQueued) onRemoveFromQueue(ep.id) else onQueueEpisode(ep)
                    }
                )
                if (queueIndex >= 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.keySurface.copy(alpha = 0.55f))
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "QUEUED #${queueIndex + 1}",
                            style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "▲",
                                style = MonoStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = if (queueIndex > 0) MaterialTheme.colorScheme.onBackground else palette.hairline
                                ),
                                modifier = Modifier.clickable(enabled = queueIndex > 0) {
                                    onMoveQueueItem(queueIndex, queueIndex - 1)
                                }
                            )
                            Text(
                                text = "▼",
                                style = MonoStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = if (queueIndex < queue.lastIndex) MaterialTheme.colorScheme.onBackground else palette.hairline
                                ),
                                modifier = Modifier.clickable(enabled = queueIndex < queue.lastIndex) {
                                    onMoveQueueItem(queueIndex, queueIndex + 1)
                                }
                            )
                            Text(
                                text = "REMOVE",
                                style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.signalRed),
                                modifier = Modifier.clickable { onRemoveFromQueue(ep.id) }
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), thickness = 1.dp, color = palette.hairline)
                }
            }
        }
        item { Spacer(modifier = Modifier.height(144.dp)) }
    }

    if (showClearQueueConfirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showClearQueueConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(10.dp),
            title = {
                Text("CLEAR QUEUE?", style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.signalRed))
            },
            text = {
                Text("Remove all ${queue.size} queued episodes from Up Next?")
            },
            confirmButton = {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.signalRed)
                        .clickable {
                            showClearQueueConfirm = false
                            onClearQueue()
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text("CLEAR QUEUE", style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = Color.White))
                }
            },
            dismissButton = {
                Text(
                    text = "CANCEL",
                    style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                    modifier = Modifier
                        .clickable { showClearQueueConfirm = false }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        )
    }

    sheetEpisode?.let { ep ->
        val isQueued = queue.any { it.id == ep.id }
        ModalBottomSheet(
            onDismissRequest = { sheetEpisode = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 10.dp)
            ) {
                Text(ep.podcastTitle.uppercase(), style = MonoStyle.copy(color = palette.signalRed))
                Spacer(modifier = Modifier.height(4.dp))
                Text(ep.title, style = MaterialTheme.typography.titleLarge)
                val notes = TimeUtils.htmlToPlainText(ep.description)
                if (notes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(notes, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4)
                }
                Spacer(modifier = Modifier.height(18.dp))
                HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                ActionLine("LOAD & PLAY") { onPlayEpisode(ep); sheetEpisode = null }
                ActionLine("PLAY NEXT") { onPlayNextEpisode(ep); sheetEpisode = null }
                if (isQueued) {
                    ActionLine("REMOVE FROM QUEUE") { onRemoveFromQueue(ep.id); sheetEpisode = null }
                } else {
                    ActionLine("ADD TO QUEUE") { onQueueEpisode(ep); sheetEpisode = null }
                }
                ActionLine("ADD TO PLAYLIST") { onAddEpisodeToPlaylist(ep); sheetEpisode = null }
                ActionLine(if (ep.isSaved) "REMOVE FAVOURITE" else "ADD TO FAVOURITES") {
                    onToggleSaved(ep); sheetEpisode = null
                }
                ActionLine(if (ep.downloadStatus == DownloadStatus.DOWNLOADED) "REMOVE OFFLINE" else "DOWNLOAD OFFLINE") {
                    onDownloadEpisode(ep); sheetEpisode = null
                }
                ActionLine(if (ep.isPlayed) "MARK UNPLAYED" else "MARK DONE") {
                    onTogglePlayed(ep); sheetEpisode = null
                }
                ActionLine("SHARE EPISODE") {
                    onShareEpisode(ep); sheetEpisode = null
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }
}

@Composable
private fun HardwareIconKey(
    onClick: () -> Unit,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val palette = LocalCadencePalette.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(palette.keySurface)
            .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun DeckKeyPill(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalCadencePalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) palette.volt else Color(0xFF1F1F1D))
            .border(1.dp, if (active) palette.volt else palette.deckRule, RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            style = MonoStyle.copy(
                fontWeight = FontWeight.Bold,
                color = if (active) palette.onVolt else palette.deckMuted
            )
        )
    }
}

@Composable
private fun ActionLine(label: String, onClick: () -> Unit) {
    val palette = LocalCadencePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 15.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground))
        Text("→", style = MonoStyle.copy(color = palette.signalRed))
    }
    HorizontalDivider(thickness = 1.dp, color = palette.hairline)
}
