package com.cadence.podcast.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cadence.podcast.data.domain.ListeningStatsCalculator
import com.cadence.podcast.data.model.DailyListeningStat
import com.cadence.podcast.data.model.ListeningStats
import com.cadence.podcast.data.model.StatsPeriod
import com.cadence.podcast.ui.components.EmptyStateMessage
import com.cadence.podcast.ui.theme.LocalCadencePalette
import com.cadence.podcast.ui.theme.MonoStyle

/**
 * Swiss hardware listening analytics dashboard:
 * Multi-duration tabs (TODAY / 7D / 30D / ALL), monospaced KPI readouts,
 * Canvas daily bar chart (Volt bars + Signal Red peak), and Top Shows breakdown.
 */
@Composable
fun StatsScreen(
    stats: ListeningStats,
    selectedPeriod: StatsPeriod,
    onSelectPeriod: (StatsPeriod) -> Unit,
    onClearStats: () -> Unit,
    onBack: () -> Unit,
    onOpenPodcast: (String) -> Unit,
    bottomPadding: PaddingValues
) {
    val palette = LocalCadencePalette.current
    var showClearConfirm by remember { mutableStateOf(false) }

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
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Text(
                        text = "CLEAR LOG",
                        style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold),
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
                            .clickable { showClearConfirm = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "LISTENING TELEMETRY",
                    style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Stats",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(16.dp))

                // Duration selector strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatsPeriod.entries.forEach { period ->
                        val active = period == selectedPeriod
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (active) palette.volt else palette.keySurface)
                                .border(
                                    1.dp,
                                    if (active) palette.onVolt else palette.hairline,
                                    RoundedCornerShape(4.dp)
                                )
                                .clickable { onSelectPeriod(period) }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = period.shortLabel,
                                style = MonoStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) palette.onVolt else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))

                // Hero dark deck total readout
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.deckSurface)
                        .border(1.dp, palette.deckRule, RoundedCornerShape(10.dp))
                        .padding(18.dp)
                ) {
                    Text(
                        text = selectedPeriod.label.uppercase(),
                        style = MonoStyle.copy(color = palette.volt, fontWeight = FontWeight.Bold)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = ListeningStatsCalculator.formatDurationReadable(stats.totalListenedMs),
                        style = MaterialTheme.typography.displaySmall.copy(color = palette.deckInk)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(thickness = 1.dp, color = palette.deckRule)
                    Spacer(modifier = Modifier.height(14.dp))

                    // Daily bar chart
                    DailyBarChart(
                        buckets = stats.dailyBuckets,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 2x2 KPI grid
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiCell(
                        label = "PLAYS",
                        value = stats.playCount.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    KpiCell(
                        label = "COMPLETED",
                        value = stats.completedCount.toString(),
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiCell(
                        label = "AVG SESSION",
                        value = ListeningStatsCalculator.formatDurationReadable(stats.averageSessionMs),
                        modifier = Modifier.weight(1f)
                    )
                    KpiCell(
                        label = "STREAK",
                        value = "${stats.streakDays}D",
                        accent = stats.streakDays > 0,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(26.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "TOP SHOWS",
                        style = MonoStyle.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                    Text(
                        text = "${stats.topShows.size}",
                        style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.onBackground)
            }
        }

        if (stats.topShows.isEmpty()) {
            item {
                EmptyStateMessage(
                    title = "No plays recorded yet",
                    subtitle = "Listen to any episode and your duration breakdown, streaks, and top shows will appear here."
                )
            }
        } else {
            itemsIndexed(stats.topShows, key = { _, show -> show.podcastId }) { idx, show ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenPodcast(show.podcastId) }
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = (idx + 1).toString().padStart(2, '0'),
                            style = MonoStyle.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (idx == 0) palette.signalRed else MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.width(26.dp)
                        )
                        Text(
                            text = show.podcastTitle,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = ListeningStatsCalculator.formatDurationReadable(show.totalDurationMs),
                            style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(palette.keySurface)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(show.shareFraction.coerceIn(0.03f, 1f))
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (idx == 0) palette.signalRed else palette.volt)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${show.playCount} PLAYS · ${show.completedCount} DONE · ${(show.shareFraction * 100).toInt()}%",
                        style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                }
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    thickness = 1.dp,
                    color = palette.hairline
                )
            }
        }

        item { Spacer(modifier = Modifier.height(144.dp)) }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(10.dp),
            title = {
                Text("CLEAR STATS?", style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.signalRed))
            },
            text = {
                Text("This permanently resets all recorded listening durations and play counts.", style = MaterialTheme.typography.bodyMedium)
            },
            confirmButton = {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.signalRed)
                        .clickable {
                            showClearConfirm = false
                            onClearStats()
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text("CLEAR", style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.White))
                }
            },
            dismissButton = {
                Text(
                    text = "CANCEL",
                    style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                    modifier = Modifier
                        .clickable { showClearConfirm = false }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        )
    }
}

@Composable
private fun KpiCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false
) {
    val palette = LocalCadencePalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (accent) palette.volt else palette.keySurface)
            .border(1.dp, if (accent) palette.onVolt else palette.hairline, RoundedCornerShape(8.dp))
            .padding(horizontal = 14.dp, vertical = 14.dp)
    ) {
        Text(
            text = label,
            style = MonoStyle.copy(
                color = if (accent) palette.onVolt else MaterialTheme.colorScheme.onSurfaceVariant
            )
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium.copy(
                color = if (accent) palette.onVolt else MaterialTheme.colorScheme.onBackground
            )
        )
    }
}

@Composable
private fun DailyBarChart(
    buckets: List<DailyListeningStat>,
    modifier: Modifier = Modifier
) {
    val palette = LocalCadencePalette.current
    val maxVal = buckets.maxOfOrNull { it.durationMs }?.coerceAtLeast(1L) ?: 1L
    val peakIdx = buckets.indices.maxByOrNull { buckets[it].durationMs } ?: -1

    Column(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            if (buckets.isEmpty()) return@Canvas
            val slotW = size.width / buckets.size.toFloat()
            val barW = (slotW * 0.56f).coerceIn(4f, 36f)
            val maxBarH = size.height - 8f

            buckets.forEachIndexed { idx, bucket ->
                val frac = (bucket.durationMs.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                val barH = if (bucket.durationMs > 0L) (maxBarH * frac).coerceAtLeast(8f) else 4f
                val x = idx * slotW + (slotW - barW) / 2f
                val y = size.height - barH
                val color = when {
                    bucket.durationMs == 0L -> palette.deckRule
                    idx == peakIdx -> palette.signalRed
                    else -> palette.volt
                }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, y),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(3f, 3f)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        val showEvery = when {
            buckets.size <= 7 -> 1
            buckets.size <= 14 -> 2
            else -> 5
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            buckets.forEachIndexed { idx, bucket ->
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (idx % showEvery == 0 || idx == buckets.lastIndex) {
                        Text(
                            text = bucket.label,
                            style = MonoStyle.copy(color = palette.deckMuted),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
