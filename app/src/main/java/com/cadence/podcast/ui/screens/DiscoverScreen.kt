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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cadence.podcast.data.domain.DetectedInputUrlKind
import com.cadence.podcast.data.domain.DiscoverSortHelper
import com.cadence.podcast.data.domain.DiscoverSortOption
import com.cadence.podcast.data.domain.ListeningStatsCalculator
import com.cadence.podcast.data.domain.UrlBannerClassifier
import com.cadence.podcast.data.model.DiscoveredPodcast
import com.cadence.podcast.data.model.PlaybackEvent
import com.cadence.podcast.data.model.Podcast
import com.cadence.podcast.data.model.SUPPORTED_REGIONS
import com.cadence.podcast.data.model.SourceConfig
import com.cadence.podcast.data.model.SourceType
import com.cadence.podcast.data.sources.YouTubeAudioResolver
import com.cadence.podcast.ui.components.ArtworkImage
import com.cadence.podcast.ui.theme.LocalCadencePalette
import com.cadence.podcast.ui.theme.MonoStyle
import com.cadence.podcast.ui.viewmodel.DiscoverUiState
import com.cadence.podcast.ui.viewmodel.UrlImportState

private val RadioBands = listOf("TECH", "NEWS", "BUSINESS", "DESIGN", "HISTORY", "SCIENCE", "SECURITY")
private val SearchableSourceTypes = setOf(
    SourceType.APPLE_PODCASTS,
    SourceType.CURATED_RSS,
    SourceType.FYYD,
    SourceType.PODCAST_INDEX,
    SourceType.LISTEN_NOTES,
    SourceType.TADDY
)

/**
 * Tactile Radio Tuner Search ("FIND"):
 * Oversized hairline input + source filters + region picker + radio band presets +
 * sort bar (by stats & attributes) + per-podcast listening/directory stats.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    state: DiscoverUiState,
    subscribedPodcasts: List<Podcast>,
    playbackEvents: List<PlaybackEvent>,
    episodeCountsByPodcast: Map<String, Int>,
    sourceConfigs: List<SourceConfig> = emptyList(),
    regionCode: String = "in",
    onSelectSource: (SourceType?) -> Unit = {},
    onSelectRegion: (String) -> Unit = {},
    onQueryChange: (String) -> Unit,
    onOpenPodcast: (DiscoveredPodcast) -> Unit,
    onSubscribe: (DiscoveredPodcast) -> Unit,
    onAddUrl: (url: String, user: String, pass: String) -> Unit,
    urlImportState: UrlImportState = UrlImportState(),
    onCancelUrlImport: () -> Unit = {},
    onDismissUrlImport: () -> Unit = {},
    bottomPadding: PaddingValues
) {
    val palette = LocalCadencePalette.current
    val clipboard = LocalClipboardManager.current
    var showAddUrlSheet by remember { mutableStateOf(urlImportState.isActive) }
    var showRegionSheet by remember { mutableStateOf(false) }
    var sortOption by remember { mutableStateOf(DiscoverSortOption.DEFAULT) }
    var sortAscending by remember { mutableStateOf(DiscoverSortOption.DEFAULT.defaultAscending) }

    androidx.compose.runtime.LaunchedEffect(urlImportState.isActive) {
        if (urlImportState.isActive) {
            showAddUrlSheet = true
        }
    }

    val activeSearchSources = remember(sourceConfigs) {
        sourceConfigs.filter { it.type in SearchableSourceTypes && it.enabled && it.isConfigured }
    }
    val rawShows = if (state.query.isNotBlank()) state.searchResults else state.topCharts
    val detectedQueryUrl = remember(state.query) {
        val candidate = YouTubeAudioResolver.extractFirstUrl(state.query)
        candidate.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
    }
    val detectedUrlKind = remember(detectedQueryUrl) {
        if (detectedQueryUrl != null) UrlBannerClassifier.classify(detectedQueryUrl) else DetectedInputUrlKind.NONE
    }

    val statsByKey = remember(rawShows, subscribedPodcasts, playbackEvents, episodeCountsByPodcast) {
        DiscoverSortHelper.buildStatsMap(
            shows = rawShows,
            subscribedPodcasts = subscribedPodcasts,
            playbackEvents = playbackEvents,
            episodeCountsByPodcastId = episodeCountsByPodcast
        )
    }

    val displayedShows = remember(rawShows, sortOption, sortAscending, statsByKey) {
        DiscoverSortHelper.sort(
            shows = rawShows.distinctBy { DiscoverSortHelper.statsKey(it) },
            option = sortOption,
            statsByKey = statsByKey,
            ascending = sortAscending
        )
    }

    val summarySubscribed = remember(statsByKey) { statsByKey.values.count { it.isSubscribed } }
    val summaryTotalEpisodes = remember(statsByKey) { statsByKey.values.sumOf { it.episodeCount ?: 0 } }
    val summaryTotalMs = remember(statsByKey) { statsByKey.values.sumOf { it.listenedMs } }
    val summaryTotalPlays = remember(statsByKey) { statsByKey.values.sumOf { it.playCount } }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = bottomPadding
    ) {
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
                    val activeLabel = state.selectedSource?.let {
                        "SOURCE · ${it.shortName.uppercase()}"
                    } ?: if (activeSearchSources.isNotEmpty()) {
                        "${activeSearchSources.size} SOURCES ACTIVE"
                    } else {
                        "ALL SOURCES ACTIVE"
                    }
                    Text(
                        text = activeLabel,
                        style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.keySurface)
                                .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
                                .clickable { showRegionSheet = true }
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "${regionCode.uppercase()} ▾",
                                style = MonoStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.volt)
                                .clickable {
                                    onDismissUrlImport()
                                    showAddUrlSheet = true
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "+ RSS / LINK",
                                style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.onVolt)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Find",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Tune show, host, topic, or link…", style = MaterialTheme.typography.bodyLarge) },
                    trailingIcon = {
                        if (state.query.isNotBlank()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(Icons.Rounded.Close, "Clear", modifier = Modifier.size(18.dp))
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
                if (detectedQueryUrl != null && detectedUrlKind != DetectedInputUrlKind.NONE) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.volt)
                            .border(1.dp, palette.onVolt, RoundedCornerShape(6.dp))
                            .clickable { onAddUrl(detectedQueryUrl, "", "") }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = detectedUrlKind.bannerTitle,
                            style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.onVolt),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = detectedUrlKind.actionLabel,
                            style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.onVolt)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }

        // Source Filter Strip
        if (activeSearchSources.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val allSelected = state.selectedSource == null
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (allSelected) palette.volt else palette.keySurface)
                            .border(
                                1.dp,
                                if (allSelected) palette.onVolt else palette.hairline,
                                RoundedCornerShape(4.dp)
                            )
                            .clickable { onSelectSource(null) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "ALL SOURCES",
                            style = MonoStyle.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (allSelected) palette.onVolt else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                    activeSearchSources.forEach { cfg ->
                        val active = state.selectedSource == cfg.type
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (active) palette.volt else palette.keySurface)
                                .border(
                                    1.dp,
                                    if (active) palette.onVolt else palette.hairline,
                                    RoundedCornerShape(4.dp)
                                )
                                .clickable { onSelectSource(if (active) null else cfg.type) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = cfg.type.shortName.uppercase(),
                                style = MonoStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) palette.onVolt else MaterialTheme.colorScheme.onBackground
                                )
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }

        // Tactile Radio Band preset dial
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RadioBands.forEach { band ->
                    val selected = state.query.equals(band, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (selected) palette.volt else palette.keySurface)
                            .border(
                                1.dp,
                                if (selected) palette.onVolt else palette.hairline,
                                RoundedCornerShape(4.dp)
                            )
                            .clickable { onQueryChange(if (selected) "" else band.lowercase()) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = band,
                            style = MonoStyle.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (selected) palette.onVolt else MaterialTheme.colorScheme.onBackground
                            )
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        // Sort strip based on stats & podcast attributes
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "SORT BY",
                        style = MonoStyle.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                    Text(
                        text = if (sortAscending) "↑ ASC" else "↓ DESC",
                        style = MonoStyle.copy(
                            fontWeight = FontWeight.Bold,
                            color = palette.signalRed
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
                            .clickable { sortAscending = !sortAscending }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DiscoverSortOption.entries.forEach { opt ->
                        val active = sortOption == opt
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (active) MaterialTheme.colorScheme.onBackground else palette.keySurface)
                                .border(
                                    1.dp,
                                    if (active) MaterialTheme.colorScheme.onBackground else palette.hairline,
                                    RoundedCornerShape(4.dp)
                                )
                                .clickable {
                                    if (sortOption == opt) {
                                        sortAscending = !sortAscending
                                    } else {
                                        sortOption = opt
                                        sortAscending = opt.defaultAscending
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = opt.label,
                                style = MonoStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        }

        if (state.isSearching || (state.query.isBlank() && state.isLoadingCharts && displayedShows.isEmpty())) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                }
            }
        } else if (displayedShows.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (state.query.isNotBlank()) {
                            "No shows found"
                        } else {
                            state.selectedSource?.let { "Search ${it.displayName}" } ?: "No charts available"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = if (state.query.isNotBlank()) {
                            "Try another keyword, clear source filter, or paste an RSS / YouTube link."
                        } else {
                            "Enter a query or pick a radio band above to search this source."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            item {
                // Compact aggregate telemetry bar for the current Find list
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.deckSurface)
                        .border(1.dp, palette.deckRule, RoundedCornerShape(6.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val epLabel = if (summaryTotalEpisodes > 0) " · $summaryTotalEpisodes EPS" else ""
                    Text(
                        text = "${displayedShows.size} SHOWS$epLabel · $summarySubscribed SUB",
                        style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.volt),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${ListeningStatsCalculator.formatDurationReadable(summaryTotalMs)} · $summaryTotalPlays PLAYS",
                        style = MonoStyle.copy(color = palette.deckInk),
                        maxLines = 1
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (state.query.isNotBlank()) "RESULTS" else "TOP FREQUENCIES · ${regionCode.uppercase()}",
                        style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    Text(
                        text = "${sortOption.label} ${if (sortAscending) "↑" else "↓"}",
                        style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold)
                    )
                }
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            itemsIndexed(
                displayedShows,
                key = { _, it -> DiscoverSortHelper.statsKey(it) }
            ) { idx, show ->
                val stats = statsByKey[DiscoverSortHelper.statsKey(show)]
                val isSub = stats?.isSubscribed == true
                val statsSummary = remember(stats) {
                    if (stats != null) DiscoverSortHelper.formatStatsSummary(stats) else ""
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenPodcast(show) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = (idx + 1).toString().padStart(2, '0'),
                            style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                            modifier = Modifier.width(26.dp)
                        )
                        ArtworkImage(
                            url = show.artworkUrl,
                            title = show.title,
                            modifier = Modifier.size(48.dp),
                            cornerRadius = 6.dp
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = show.title,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${show.genre.uppercase()} · ${show.sourceType.shortName.uppercase()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (statsSummary.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = statsSummary,
                                    style = MonoStyle.copy(
                                        fontWeight = if (stats?.hasListeningHistory == true) FontWeight.Bold else FontWeight.Medium,
                                        color = if (stats?.hasListeningHistory == true) palette.signalRed else MaterialTheme.colorScheme.onBackground
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isSub) palette.volt else palette.keySurface)
                                .border(1.dp, if (isSub) palette.onVolt else palette.hairline, RoundedCornerShape(6.dp))
                                .clickable { if (isSub) onOpenPodcast(show) else onSubscribe(show) }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isSub) Icons.Rounded.Check else Icons.Rounded.Add,
                                contentDescription = if (isSub) "Subscribed" else "Subscribe",
                                tint = if (isSub) palette.onVolt else MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (isSub) "SUBSCRIBED" else "FOLLOW",
                                style = MonoStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSub) palette.onVolt else MaterialTheme.colorScheme.onBackground
                                )
                            )
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        thickness = 1.dp,
                        color = palette.hairline
                    )
                }
            }
        }
        item { Spacer(modifier = Modifier.height(144.dp)) }
    }

    if (showRegionSheet) {
        ModalBottomSheet(
            onDismissRequest = { showRegionSheet = false },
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
                Text(
                    text = "CHARTS REGION",
                    style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Select regional store charts and discovery localization.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                SUPPORTED_REGIONS.forEach { region ->
                    val active = region.code.equals(regionCode, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (active) palette.volt.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable {
                                showRegionSheet = false
                                onSelectRegion(region.code)
                            }
                            .padding(vertical = 13.dp, horizontal = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${region.code.uppercase()} · ${region.name}",
                            style = MonoStyle.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        )
                        if (active) {
                            Text(
                                text = "ACTIVE",
                                style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.signalRed)
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }

    if (showAddUrlSheet) {
        var url by remember { mutableStateOf(urlImportState.url) }
        var showAuth by remember { mutableStateOf(false) }
        var user by remember { mutableStateOf("") }
        var pass by remember { mutableStateOf("") }
        var sawActive by remember { mutableStateOf(urlImportState.isActive) }

        androidx.compose.runtime.LaunchedEffect(urlImportState.url) {
            if (urlImportState.url.isNotBlank()) {
                url = urlImportState.url
            }
        }
        androidx.compose.runtime.LaunchedEffect(urlImportState.isActive, urlImportState.isLoading, urlImportState.errorMessage) {
            if (urlImportState.isActive) sawActive = true
            if (sawActive && !urlImportState.isActive && !urlImportState.isLoading && urlImportState.errorMessage == null) {
                showAddUrlSheet = false
            }
        }

        ModalBottomSheet(
            onDismissRequest = {
                if (urlImportState.isLoading) onCancelUrlImport()
                onDismissUrlImport()
                showAddUrlSheet = false
            },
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
                var clipboardHint by remember { mutableStateOf<String?>(null) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "CONNECT SOURCE URL",
                        style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "PASTE",
                        style = MonoStyle.copy(color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold),
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
                            .clickable(enabled = !urlImportState.isLoading) {
                                val pasted = clipboard.getText()?.text.orEmpty()
                                val found = YouTubeAudioResolver.extractHttpUrlOnly(pasted)
                                if (found != null) {
                                    url = found
                                    clipboardHint = null
                                } else {
                                    clipboardHint = "No URL found on clipboard — copy a YouTube, RSS, Apple, or Spotify link."
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    clipboardHint ?: "RSS, Atom, YouTube video/channel/playlist (audio-only), Apple, Spotify, or Pocket Casts link.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (clipboardHint != null) palette.signalRed else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        clipboardHint = null
                    },
                    placeholder = { Text("https://...") },
                    enabled = !urlImportState.isLoading,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(6.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = if (showAuth) "HIDE CREDENTIALS" else "+ PRIVATE FEED AUTH",
                    style = MonoStyle.copy(color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold),
                    modifier = Modifier
                        .clickable { showAuth = !showAuth }
                        .padding(vertical = 8.dp)
                )
                if (showAuth) {
                    OutlinedTextField(
                        value = user,
                        onValueChange = { user = it },
                        label = { Text("Username") },
                        enabled = !urlImportState.isLoading,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(6.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("Password / Token") },
                        enabled = !urlImportState.isLoading,
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(6.dp)
                    )
                }

                if (urlImportState.isLoading) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.keySurface)
                            .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Text(
                            text = "${urlImportState.statusMessage} (${urlImportState.elapsedSeconds}s)",
                            style = MonoStyle.copy(color = MaterialTheme.colorScheme.onBackground),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "CANCEL",
                            style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold),
                            modifier = Modifier
                                .clickable(onClick = onCancelUrlImport)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                } else if (!urlImportState.errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.signalRed.copy(alpha = 0.12f))
                            .border(1.dp, palette.signalRed, RoundedCornerShape(6.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SelectionContainer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = urlImportState.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.signalRed
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "COPY ERROR",
                                style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .border(1.dp, palette.signalRed, RoundedCornerShape(4.dp))
                                    .clickable {
                                        clipboard.setText(AnnotatedString(urlImportState.errorMessage))
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = {
                        val target = url.trim()
                        if (target.isNotBlank()) {
                            sawActive = true
                            onAddUrl(target, user, pass)
                        }
                    },
                    enabled = url.isNotBlank() && !urlImportState.isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.volt, contentColor = palette.onVolt)
                ) {
                    Text(
                        text = when {
                            urlImportState.isLoading -> "WORKING…"
                            !urlImportState.errorMessage.isNullOrBlank() -> "RETRY"
                            else -> "TUNE IN"
                        },
                        style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.onVolt)
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}
