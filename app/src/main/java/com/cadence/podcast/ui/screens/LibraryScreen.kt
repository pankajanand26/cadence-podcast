package com.cadence.podcast.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cadence.podcast.data.model.Episode
import com.cadence.podcast.data.model.Podcast
import com.cadence.podcast.data.parser.TimeUtils
import com.cadence.podcast.ui.components.ArtworkImage
import com.cadence.podcast.ui.components.EmptyStateMessage
import com.cadence.podcast.ui.theme.LocalCadencePalette
import com.cadence.podcast.ui.theme.MonoStyle

private enum class ShelfFilter(val label: String) {
    SHOWS("SHOWS"),
    OFFLINE("OFFLINE"),
    SAVED("SAVED")
}

/**
 * Asymmetric Bauhaus / Magazine Poster Wall ("SHELF"):
 * Featured hero banner show + sharp editorial 2-column poster tiles + clean Sources trigger.
 */
@Composable
fun LibraryScreen(
    podcasts: List<Podcast>,
    downloads: List<Episode>,
    saved: List<Episode>,
    downloadedBytes: Long,
    onOpenPodcast: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onPlayEpisode: (Episode) -> Unit,
    onImportLocalAudio: () -> Unit,
    onGoToSearch: () -> Unit,
    bottomPadding: PaddingValues
) {
    val palette = LocalCadencePalette.current
    var filter by remember { mutableStateOf(ShelfFilter.SHOWS) }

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
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.keySurface)
                            .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                            .clickable(onClick = onOpenSettings)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Shelf",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(14.dp))

                // Sharp editorial filter strip
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShelfFilter.entries.forEach { tab ->
                        val active = filter == tab
                        val count = when (tab) {
                            ShelfFilter.SHOWS -> podcasts.size
                            ShelfFilter.OFFLINE -> downloads.size
                            ShelfFilter.SAVED -> saved.size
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
                    // Featured asymmetric hero poster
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

                    // Crisp 2-column magazine poster grid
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
                        ShelfEpisodeLine(ep) { onPlayEpisode(ep) }
                    }
                }
            }
            ShelfFilter.SAVED -> {
                if (saved.isEmpty()) {
                    item {
                        EmptyStateMessage(
                            title = "No saved episodes",
                            subtitle = "Bookmark standout episodes to revisit them anytime."
                        )
                    }
                } else {
                    items(saved, key = { "sv_${it.id}" }) { ep ->
                        ShelfEpisodeLine(ep) { onPlayEpisode(ep) }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(96.dp)) }
    }
}

@Composable
private fun ShelfEpisodeLine(ep: Episode, onClick: () -> Unit) {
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
            Text("▶", style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold))
        }
        HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), thickness = 1.dp, color = palette.hairline)
    }
}
