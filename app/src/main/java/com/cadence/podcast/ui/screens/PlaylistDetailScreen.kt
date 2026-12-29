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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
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
import com.cadence.podcast.data.model.Playlist
import com.cadence.podcast.data.parser.TimeUtils
import com.cadence.podcast.ui.components.ArtworkImage
import com.cadence.podcast.ui.components.CreateEditPlaylistDialog
import com.cadence.podcast.ui.components.EmptyStateMessage
import com.cadence.podcast.ui.theme.LocalCadencePalette
import com.cadence.podcast.ui.theme.MonoStyle

/**
 * Full playlist management screen: rename, delete, play all, queue all,
 * reorder episodes up/down, and remove individual items.
 */
@Composable
fun PlaylistDetailScreen(
    playlist: Playlist?,
    episodes: List<Episode>,
    currentEpisodeId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onQueueAll: (replace: Boolean) -> Unit,
    onRename: (name: String, description: String) -> Unit,
    onDelete: () -> Unit,
    onPlayEpisode: (Episode) -> Unit,
    onMoveEpisode: (fromIndex: Int, toIndex: Int) -> Unit,
    onRemoveEpisode: (String) -> Unit,
    bottomPadding: PaddingValues
) {
    val palette = LocalCadencePalette.current
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val totalDurationMs = remember(episodes) { episodes.sumOf { it.durationMs.coerceAtLeast(0L) } }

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
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.keySurface)
                            .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                            .clickable(onClick = onBack),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", modifier = Modifier.size(18.dp))
                    }

                    if (playlist != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(palette.keySurface)
                                    .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                                    .clickable { showEditDialog = true },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Edit, "Edit playlist", modifier = Modifier.size(16.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(palette.keySurface)
                                    .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                                    .clickable { showDeleteConfirm = true },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, "Delete playlist", tint = palette.signalRed, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "PLAYLIST · ${episodes.size} ITEMS · ${TimeUtils.formatCompactDuration(totalDurationMs).ifBlank { "0M" }.uppercase()}",
                    style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = playlist?.name ?: "Playlist",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!playlist?.description.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = playlist!!.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (episodes.isNotEmpty()) palette.volt else palette.keySurface)
                            .clickable(enabled = episodes.isNotEmpty(), onClick = onPlayAll)
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = "▶ PLAY ALL",
                            style = MonoStyle.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (episodes.isNotEmpty()) palette.onVolt else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(palette.keySurface)
                            .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
                            .clickable(enabled = episodes.isNotEmpty()) { onQueueAll(false) }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = "+ QUEUE ALL",
                            style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.onBackground)
            }
        }

        if (episodes.isEmpty()) {
            item {
                EmptyStateMessage(
                    title = "Playlist is empty",
                    subtitle = "Open any episode menu on Now, Shelf, or a show page and choose Add to Playlist."
                )
            }
        } else {
            itemsIndexed(episodes, key = { _, ep -> ep.id }) { idx, ep ->
                val isCurrent = currentEpisodeId == ep.id
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isCurrent) palette.keySurface else Color.Transparent)
                        .clickable { onPlayEpisode(ep) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isCurrent && isPlaying) "▶" else (idx + 1).toString().padStart(2, '0'),
                            style = MonoStyle.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (isCurrent) palette.signalRed else MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.width(26.dp)
                        )
                        ArtworkImage(
                            url = ep.displayArtwork,
                            title = ep.podcastTitle,
                            modifier = Modifier.size(40.dp),
                            cornerRadius = 5.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ep.title,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${ep.podcastTitle.uppercase()} · ${TimeUtils.formatCompactDuration(ep.durationMs).uppercase()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            OrderKey("▲", enabled = idx > 0) { onMoveEpisode(idx, idx - 1) }
                            OrderKey("▼", enabled = idx < episodes.lastIndex) { onMoveEpisode(idx, idx + 1) }
                            OrderKey("✕", enabled = true, tintSignal = true) { onRemoveEpisode(ep.id) }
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

    if (showEditDialog && playlist != null) {
        CreateEditPlaylistDialog(
            title = "Edit Playlist",
            confirmLabel = "Save",
            initialName = playlist.name,
            initialDescription = playlist.description,
            onDismiss = { showEditDialog = false },
            onConfirm = { name, desc ->
                showEditDialog = false
                onRename(name, desc)
            }
        )
    }

    if (showDeleteConfirm && playlist != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(10.dp),
            title = {
                Text("DELETE PLAYLIST?", style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.signalRed))
            },
            text = {
                Text("Remove \"${playlist.name}\"? Episodes will stay in your library.", style = MaterialTheme.typography.bodyMedium)
            },
            confirmButton = {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.signalRed)
                        .clickable {
                            showDeleteConfirm = false
                            onDelete()
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text("DELETE", style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = Color.White))
                }
            },
            dismissButton = {
                Text(
                    text = "CANCEL",
                    style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                    modifier = Modifier
                        .clickable { showDeleteConfirm = false }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        )
    }
}

@Composable
private fun OrderKey(
    glyph: String,
    enabled: Boolean,
    tintSignal: Boolean = false,
    onClick: () -> Unit
) {
    val palette = LocalCadencePalette.current
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(palette.keySurface)
            .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = glyph,
            style = MonoStyle.copy(
                fontWeight = FontWeight.Bold,
                color = when {
                    !enabled -> palette.hairline
                    tintSignal -> palette.signalRed
                    else -> MaterialTheme.colorScheme.onBackground
                }
            )
        )
    }
}
