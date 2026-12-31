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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cadence.podcast.data.domain.EpisodeFilterOption
import com.cadence.podcast.data.domain.LibraryAndShowFilterHelper
import com.cadence.podcast.data.domain.ListeningStatsCalculator
import com.cadence.podcast.data.model.Episode
import com.cadence.podcast.data.model.PlaybackEvent
import com.cadence.podcast.data.model.Podcast
import com.cadence.podcast.ui.components.ArtworkImage
import com.cadence.podcast.ui.components.TimelineEpisodeRow
import com.cadence.podcast.ui.theme.LocalCadencePalette
import com.cadence.podcast.ui.theme.MonoStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PodcastDetailScreen(
    podcast: Podcast?,
    episodes: List<Episode>,
    playbackEvents: List<PlaybackEvent> = emptyList(),
    isLoadingEpisodes: Boolean = false,
    currentEpisodeId: String?,
    queuedEpisodeIds: Set<String> = emptySet(),
    isPlaying: Boolean,
    onBack: () -> Unit,
    onToggleSubscribe: (Podcast) -> Unit,
    onRefresh: (Podcast) -> Unit,
    onSetShowSpeed: (String, Float?) -> Unit,
    onSetAutoDownload: (String, Boolean) -> Unit,
    onSetSkipRules: (String, Int, Int) -> Unit = { _, _, _ -> },
    onPlayEpisode: (Episode) -> Unit,
    onQueueEpisode: (Episode) -> Unit,
    onPlayNextEpisode: (Episode) -> Unit = {},
    onRemoveFromQueue: (String) -> Unit = {},
    onAddEpisodeToPlaylist: (Episode) -> Unit,
    onDownloadEpisode: (Episode) -> Unit,
    onTogglePlayed: (Episode) -> Unit,
    onToggleSaved: (Episode) -> Unit,
    onRemoveFromShelf: ((Episode) -> Unit)? = null,
    onSharePodcast: (Podcast) -> Unit = {},
    onShareEpisode: (Episode) -> Unit = {},
    bottomPadding: PaddingValues
) {
    val palette = LocalCadencePalette.current
    var showMenu by remember { mutableStateOf(false) }
    var sheetEpisode by remember { mutableStateOf<Episode?>(null) }
    var episodeQuery by remember { mutableStateOf("") }
    var episodeFilter by remember { mutableStateOf(EpisodeFilterOption.ALL) }

    val filteredEpisodes = remember(episodes, episodeQuery, episodeFilter) {
        LibraryAndShowFilterHelper.filterEpisodes(episodes, episodeQuery, episodeFilter)
    }

    val showEvents = remember(podcast?.id, playbackEvents) {
        val id = podcast?.id ?: return@remember emptyList()
        playbackEvents.filter { it.podcastId == id }
    }
    val showListenedMs = remember(showEvents) { showEvents.sumOf { it.durationListenedMs.coerceAtLeast(0L) } }
    val showPlayCount = showEvents.size
    val showCompletedCount = remember(showEvents) { showEvents.count { it.completed } }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = bottomPadding
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.keySurface)
                        .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", modifier = Modifier.size(18.dp))
                }
                if (podcast != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.keySurface)
                                .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                                .clickable { onSharePodcast(podcast) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share show", modifier = Modifier.size(17.dp))
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.keySurface)
                                .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                                .clickable { showMenu = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.MoreHoriz, contentDescription = "Options", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        if (podcast != null) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    ArtworkImage(
                        url = podcast.artworkUrl,
                        title = podcast.title,
                        modifier = Modifier
                            .size(116.dp)
                            .border(1.dp, palette.hairline, RoundedCornerShape(8.dp)),
                        cornerRadius = 8.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(podcast.sourceId.uppercase(), style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold))
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(podcast.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(podcast.author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        Spacer(modifier = Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (podcast.isSubscribed) palette.keySurface else palette.volt)
                                .border(1.dp, if (podcast.isSubscribed) palette.hairline else palette.onVolt, RoundedCornerShape(4.dp))
                                .clickable { onToggleSubscribe(podcast) }
                                .padding(horizontal = 16.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = if (podcast.isSubscribed) "SUBSCRIBED" else "+ FOLLOW",
                                style = MonoStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = if (podcast.isSubscribed) MaterialTheme.colorScheme.onBackground else palette.onVolt
                                )
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.deckSurface)
                        .border(1.dp, palette.deckRule, RoundedCornerShape(6.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${episodes.size} EPS · $showPlayCount PLAYS",
                        style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.volt)
                    )
                    Text(
                        text = "${ListeningStatsCalculator.formatDurationReadable(showListenedMs)} · $showCompletedCount DONE",
                        style = MonoStyle.copy(color = palette.deckInk)
                    )
                }
                Spacer(modifier = Modifier.height(18.dp))
                HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), thickness = 1.dp, color = MaterialTheme.colorScheme.onBackground)
            }
        }

        if (episodes.isNotEmpty() || episodeQuery.isNotBlank() || episodeFilter != EpisodeFilterOption.ALL) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = episodeQuery,
                        onValueChange = { episodeQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Filter episodes…", style = MaterialTheme.typography.bodyMedium) },
                        trailingIcon = {
                            if (episodeQuery.isNotBlank()) {
                                IconButton(onClick = { episodeQuery = "" }) {
                                    Icon(Icons.Rounded.Close, "Clear episode search", modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(6.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.onBackground,
                            unfocusedBorderColor = palette.hairline,
                            focusedContainerColor = palette.keySurface,
                            unfocusedContainerColor = palette.keySurface
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EpisodeFilterOption.entries.forEach { opt ->
                                val active = episodeFilter == opt
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (active) palette.volt else palette.keySurface)
                                        .border(
                                            1.dp,
                                            if (active) palette.onVolt else palette.hairline,
                                            RoundedCornerShape(4.dp)
                                        )
                                        .clickable { episodeFilter = opt }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = opt.label,
                                        style = MonoStyle.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = if (active) palette.onVolt else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    )
                                }
                            }
                        }
                        if (episodeQuery.isNotBlank() || episodeFilter != EpisodeFilterOption.ALL) {
                            Text(
                                text = "${filteredEpisodes.size}/${episodes.size}",
                                style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), thickness = 1.dp, color = palette.hairline)
            }
        }

        if (episodes.isEmpty() && isLoadingEpisodes) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    Text(
                        text = "SYNCING EPISODES…",
                        style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                }
            }
        } else if (episodes.isEmpty() && podcast != null) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("No episodes loaded yet", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(palette.volt)
                            .clickable { onRefresh(podcast) }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text("RETRY SYNC", style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.onVolt))
                    }
                }
            }
        } else if (filteredEpisodes.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("No matching episodes", style = MaterialTheme.typography.titleMedium)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(palette.volt)
                            .clickable {
                                episodeQuery = ""
                                episodeFilter = EpisodeFilterOption.ALL
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text("CLEAR FILTERS", style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.onVolt))
                    }
                }
            }
        } else {
            itemsIndexed(filteredEpisodes, key = { _, ep -> ep.id }) { idx, ep ->
                val isCurrent = currentEpisodeId == ep.id
                TimelineEpisodeRow(
                    index = idx,
                    episode = ep,
                    isCurrent = isCurrent,
                    isPlaying = isCurrent && isPlaying,
                    onLoadClick = { onPlayEpisode(ep) },
                    onOpenDetails = { sheetEpisode = ep },
                    isQueued = ep.id in queuedEpisodeIds,
                    onQueueClick = { onQueueEpisode(ep) }
                )
            }
        }
        item { Spacer(modifier = Modifier.height(144.dp)) }
    }

    sheetEpisode?.let { ep ->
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
                Text(ep.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                val isEpQueued = ep.id in queuedEpisodeIds
                DetailActionLine("LOAD & PLAY") { onPlayEpisode(ep); sheetEpisode = null }
                DetailActionLine("PLAY NEXT") { onPlayNextEpisode(ep); sheetEpisode = null }
                if (isEpQueued) {
                    DetailActionLine("REMOVE FROM QUEUE") { onRemoveFromQueue(ep.id); sheetEpisode = null }
                } else {
                    DetailActionLine("ADD TO QUEUE") { onQueueEpisode(ep); sheetEpisode = null }
                }
                DetailActionLine("ADD TO PLAYLIST") { onAddEpisodeToPlaylist(ep); sheetEpisode = null }
                DetailActionLine(if (ep.isSaved) "REMOVE FAVOURITE" else "ADD TO FAVOURITES") {
                    onToggleSaved(ep); sheetEpisode = null
                }
                DetailActionLine(
                    if (ep.downloadStatus == com.cadence.podcast.data.model.DownloadStatus.DOWNLOADED) "REMOVE OFFLINE" else "DOWNLOAD OFFLINE"
                ) { onDownloadEpisode(ep); sheetEpisode = null }
                DetailActionLine(if (ep.isPlayed) "MARK UNPLAYED" else "MARK DONE") {
                    onTogglePlayed(ep); sheetEpisode = null
                }
                DetailActionLine("SHARE EPISODE") {
                    onShareEpisode(ep)
                    sheetEpisode = null
                }
                val isEditableShelf = podcast?.feedUrl == "youtube://singles" || podcast?.feedUrl == "local://audio"
                if (isEditableShelf && onRemoveFromShelf != null) {
                    DetailActionLine("REMOVE CLIP", tint = palette.signalRed) {
                        onRemoveFromShelf(ep)
                        sheetEpisode = null
                    }
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }

    if (showMenu && podcast != null) {
        ModalBottomSheet(onDismissRequest = { showMenu = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 10.dp)) {
                Text(podcast.title, style = MaterialTheme.typography.titleLarge)
                if (podcast.description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(podcast.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4)
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-download", style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = podcast.autoDownload, onCheckedChange = { onSetAutoDownload(podcast.id, it) })
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text("SPEED OVERRIDE", style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf<Float?>(null, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                        val active = podcast.playbackSpeedOverride == spd
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (active) palette.volt else palette.keySurface)
                                .clickable { onSetShowSpeed(podcast.id, spd) }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = spd?.let { "${it}×" } ?: "AUTO",
                                style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = if (active) palette.onVolt else MaterialTheme.colorScheme.onBackground)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                SkipRuleStepper(
                    label = "SKIP INTRO",
                    seconds = podcast.skipIntroSeconds,
                    onAdjust = { next -> onSetSkipRules(podcast.id, next, podcast.skipOutroSeconds) }
                )
                Spacer(modifier = Modifier.height(10.dp))
                SkipRuleStepper(
                    label = "SKIP OUTRO",
                    seconds = podcast.skipOutroSeconds,
                    onAdjust = { next -> onSetSkipRules(podcast.id, podcast.skipIntroSeconds, next) }
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "REFRESH FEED →",
                        style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.signalRed),
                        modifier = Modifier.clickable { showMenu = false; onRefresh(podcast) }.padding(vertical = 12.dp)
                    )
                    Text(
                        "SHARE SHOW",
                        style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground),
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
                            .clickable { showMenu = false; onSharePodcast(podcast) }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }
}

@Composable
private fun SkipRuleStepper(
    label: String,
    seconds: Int,
    onAdjust: (Int) -> Unit
) {
    val palette = LocalCadencePalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.keySurface)
                    .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
                    .clickable(enabled = seconds > 0) { onAdjust((seconds - 5).coerceAtLeast(0)) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    "-5S",
                    style = MonoStyle.copy(
                        fontWeight = FontWeight.Bold,
                        color = if (seconds > 0) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    )
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (seconds > 0) palette.volt else palette.keySurface)
                    .border(1.dp, if (seconds > 0) palette.onVolt else palette.hairline, RoundedCornerShape(4.dp))
                    .clickable(enabled = seconds > 0) { onAdjust(0) }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "${seconds}S",
                    style = MonoStyle.copy(
                        fontWeight = FontWeight.Bold,
                        color = if (seconds > 0) palette.onVolt else MaterialTheme.colorScheme.onBackground
                    )
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.keySurface)
                    .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
                    .clickable(enabled = seconds < 300) { onAdjust((seconds + 5).coerceAtMost(300)) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text("+5S", style = MonoStyle.copy(fontWeight = FontWeight.Bold))
            }
        }
    }
}

@Composable
private fun DetailActionLine(
    label: String,
    tint: androidx.compose.ui.graphics.Color? = null,
    onClick: () -> Unit
) {
    val palette = LocalCadencePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = tint ?: MaterialTheme.colorScheme.onBackground))
        Text("→", style = MonoStyle.copy(color = palette.signalRed))
    }
    HorizontalDivider(thickness = 1.dp, color = palette.hairline)
}
