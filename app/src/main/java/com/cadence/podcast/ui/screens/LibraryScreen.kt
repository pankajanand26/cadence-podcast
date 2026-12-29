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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import com.cadence.podcast.data.model.Episode
import com.cadence.podcast.data.model.PlaylistWithEpisodes
import com.cadence.podcast.data.model.Podcast
import com.cadence.podcast.data.parser.TimeUtils
import com.cadence.podcast.ui.components.ArtworkImage
import com.cadence.podcast.ui.components.CreateEditPlaylistDialog
import com.cadence.podcast.ui.components.EmptyStateMessage
import com.cadence.podcast.ui.theme.LocalCadencePalette
import com.cadence.podcast.ui.theme.MonoStyle

private enum class ShelfFilter(val label: String) {
    SHOWS("SHOWS"),
    FAVOURITES("FAVOURITES"),
    PLAYLISTS("PLAYLISTS"),
    OFFLINE("OFFLINE")
}

/**
 * Asymmetric Bauhaus / Magazine Poster Wall ("SHELF"):
 * Shows, dedicated Favourites list (Play All / Queue All), Playlists management,
 * Offline downloads, and quick access to Listening Stats & Sources.
 */
@Composable
fun LibraryScreen(
    podcasts: List<Podcast>,
    downloads: List<Episode>,
    favourites: List<Episode>,
    playlists: List<PlaylistWithEpisodes>,
    downloadedBytes: Long,
    onOpenPodcast: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenStats: () -> Unit,
    onOpenSettings: () -> Unit,
    onPlayEpisode: (Episode) -> Unit,
    onToggleFavourite: (Episode) -> Unit,
    onPlayFavourites: () -> Unit,
    onQueueFavourites: () -> Unit,
    onAddEpisodeToPlaylist: (Episode) -> Unit,
    onCreatePlaylist: (name: String, description: String) -> Unit,
    onPlayPlaylist: (String) -> Unit,
    onQueuePlaylist: (String, Boolean) -> Unit,
    onImportLocalAudio: () -> Unit,
    onGoToSearch: () -> Unit,
    bottomPadding: PaddingValues
) {
    val palette = LocalCadencePalette.current
    var filter by remember { mutableStateOf(ShelfFilter.SHOWS) }
    var showCreatePlaylist by remember { mutableStateOf(false) }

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
                    Text(
                        text = "${podcasts.size} FOLLOWS · ${TimeUtils.formatFileSize(downloadedBytes)}",
                        style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.volt)
                                .clickable(onClick = onOpenStats)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BarChart,
                                contentDescription = "Listening stats",
                                tint = palette.onVolt,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "STATS",
                                style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.onVolt)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.keySurface)
                                .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                                .clickable(onClick = onOpenSettings)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Sources & Settings",
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "SOURCES",
                                style = MonoStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Shelf",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(14.dp))

                // Sharp editorial scrollable filter strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ShelfFilter.entries.forEach { tab ->
                        val active = filter == tab
                        val count = when (tab) {
                            ShelfFilter.SHOWS -> podcasts.size
                            ShelfFilter.FAVOURITES -> favourites.size
                            ShelfFilter.PLAYLISTS -> playlists.size
                            ShelfFilter.OFFLINE -> downloads.size
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (active) palette.volt else palette.keySurface)
                                .border(
                                    1.dp,
                                    if (active) palette.onVolt else palette.hairline,
                                    RoundedCornerShape(4.dp)
                                )
                                .clickable { filter = tab }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "${tab.label} $count",
                                style = MonoStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) palette.onVolt else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))
            }
        }

        when (filter) {
            ShelfFilter.SHOWS -> {
                if (podcasts.isEmpty()) {
                    item {
                        EmptyStateMessage(
                            title = "Shelf is open",
                            subtitle = "Collect shows from Find, paste an RSS link, or import your OPML file.",
                            actionLabel = "Open tuner",
                            onAction = onGoToSearch
                        )
                    }
                } else {
                    val hero = podcasts.first()
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, palette.hairline, RoundedCornerShape(8.dp))
                                .background(palette.keySurface)
                                .clickable { onOpenPodcast(hero.id) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            ArtworkImage(
                                url = hero.artworkUrl,
                                title = hero.title,
                                modifier = Modifier.size(92.dp),
                                cornerRadius = 6.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("FEATURED", style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold))
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(hero.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(hero.author.uppercase(), style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant), maxLines = 1)
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    val rest = podcasts.drop(1).chunked(2)
                    items(rest) { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            pair.forEach { podcast ->
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onOpenPodcast(podcast.id) }
                                ) {
                                    ArtworkImage(
                                        url = podcast.artworkUrl,
                                        title = podcast.title,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .border(1.dp, palette.hairline, RoundedCornerShape(8.dp)),
                                        cornerRadius = 8.dp
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = podcast.title,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = podcast.author.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            ShelfFilter.FAVOURITES -> {
                if (favourites.isEmpty()) {
                    item {
                        EmptyStateMessage(
                            title = "No favourites yet",
                            subtitle = "Tap Favourite on any episode to collect your all-time picks here."
                        )
                    }
                } else {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(palette.volt)
                                    .clickable(onClick = onPlayFavourites)
                                    .padding(horizontal = 14.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = "▶ PLAY ALL",
                                    style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.onVolt)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(palette.keySurface)
                                    .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
                                    .clickable(onClick = onQueueFavourites)
                                    .padding(horizontal = 14.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = "+ QUEUE ALL",
                                    style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), thickness = 1.dp, color = MaterialTheme.colorScheme.onBackground)
                    }
                    items(favourites, key = { "fav_${it.id}" }) { ep ->
                        ShelfEpisodeLine(
                            ep = ep,
                            trailing = {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "+LIST",
                                        style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable { onAddEpisodeToPlaylist(ep) }
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.Favorite,
                                        contentDescription = "Remove favourite",
                                        tint = palette.signalRed,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clickable { onToggleFavourite(ep) }
                                    )
                                }
                            },
                            onClick = { onPlayEpisode(ep) }
                        )
                    }
                }
            }

            ShelfFilter.PLAYLISTS -> {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "YOUR PLAYLISTS",
                            style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.volt)
                                .clickable { showCreatePlaylist = true }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "+ NEW",
                                style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.onVolt)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), thickness = 1.dp, color = MaterialTheme.colorScheme.onBackground)
                }

                if (playlists.isEmpty()) {
                    item {
                        EmptyStateMessage(
                            title = "No playlists yet",
                            subtitle = "Group episodes into themed playlists, reorder them, and queue an entire playlist into Up Next.",
                            actionLabel = "Create playlist",
                            onAction = { showCreatePlaylist = true }
                        )
                    }
                } else {
                    items(playlists, key = { "pl_${it.playlist.id}" }) { pwe ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenPlaylist(pwe.playlist.id) }
                                .padding(horizontal = 20.dp, vertical = 12.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.keySurface)
                                    .border(1.dp, palette.hairline, RoundedCornerShape(8.dp))
                                    .padding(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = pwe.playlist.name,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${pwe.episodeCount} EPS · ${TimeUtils.formatCompactDuration(pwe.totalDurationMs).ifBlank { "0M" }.uppercase()}",
                                        style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold)
                                    )
                                }
                                if (pwe.playlist.description.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = pwe.playlist.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(palette.volt)
                                            .clickable(enabled = pwe.episodes.isNotEmpty()) { onPlayPlaylist(pwe.playlist.id) }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "▶ PLAY",
                                            style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.onVolt)
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(MaterialTheme.colorScheme.surface)
                                            .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
                                            .clickable(enabled = pwe.episodes.isNotEmpty()) { onQueuePlaylist(pwe.playlist.id, false) }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "+ QUEUE",
                                            style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(MaterialTheme.colorScheme.surface)
                                            .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
                                            .clickable { onOpenPlaylist(pwe.playlist.id) }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "MANAGE",
                                            style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            ShelfFilter.OFFLINE -> {
                if (downloads.isEmpty()) {
                    item {
                        EmptyStateMessage(
                            title = "No offline files",
                            subtitle = "Download episodes from your deck or import local audio files.",
                            actionLabel = "Import audio",
                            onAction = onImportLocalAudio
                        )
                    }
                } else {
                    items(downloads, key = { "dl_${it.id}" }) { ep ->
                        ShelfEpisodeLine(ep = ep, onClick = { onPlayEpisode(ep) })
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(144.dp)) }
    }

    if (showCreatePlaylist) {
        CreateEditPlaylistDialog(
            title = "New Playlist",
            confirmLabel = "Create",
            onDismiss = { showCreatePlaylist = false },
            onConfirm = { name, desc ->
                showCreatePlaylist = false
                onCreatePlaylist(name, desc)
            }
        )
    }
}

@Composable
private fun ShelfEpisodeLine(
    ep: Episode,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val palette = LocalCadencePalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ArtworkImage(url = ep.displayArtwork, title = ep.podcastTitle, modifier = Modifier.size(44.dp), cornerRadius = 6.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(ep.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(ep.podcastTitle.uppercase(), style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant), maxLines = 1)
            }
            if (trailing != null) {
                trailing()
            } else {
                Text("▶", style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold))
            }
        }
        HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), thickness = 1.dp, color = palette.hairline)
    }
}
