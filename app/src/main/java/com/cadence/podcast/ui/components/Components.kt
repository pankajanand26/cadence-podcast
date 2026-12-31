package com.cadence.podcast.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import com.cadence.podcast.data.model.PlaybackState
import com.cadence.podcast.data.model.RepeatMode as CadenceRepeatMode
import com.cadence.podcast.data.sources.YouTubeAudioResolver
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import com.cadence.podcast.data.model.Episode
import com.cadence.podcast.data.parser.TimeUtils
import com.cadence.podcast.ui.theme.LocalCadencePalette
import com.cadence.podcast.ui.theme.MonoStyle
import com.cadence.podcast.ui.theme.posterSpecFor
import kotlin.math.abs
import kotlin.math.sin

/**
 * Renders remote podcast art when available, or a bespoke Canvas-drawn Bauhaus / vinyl /
 * signal-bar poster unique to each show (6 geometric compositions, zero generic monogram boxes).
 * Uses plain AsyncImage layered over a stable poster backdrop (never SubcomposeAsyncImage) to
 * eliminate subcomposition flashing and scroll/recomposition flicker.
 */
@Composable
fun ArtworkImage(
    url: String,
    title: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 6.dp
) {
    val shape = RoundedCornerShape(cornerRadius)
    if (url.isBlank()) {
        GeometricPosterArt(seed = title, modifier = modifier.clip(shape))
    } else {
        val context = LocalContext.current
        val request = remember(url) {
            ImageRequest.Builder(context)
                .data(url)
                .memoryCacheKey(url)
                .diskCacheKey(url)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .crossfade(false)
                .build()
        }
        var loaded by remember(url) { mutableStateOf(false) }
        Box(modifier = modifier.clip(shape)) {
            if (!loaded) {
                GeometricPosterArt(seed = title, modifier = Modifier.fillMaxSize())
            }
            AsyncImage(
                model = request,
                imageLoader = context.imageLoader,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
                onError = { loaded = false },
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (loaded) 1f else 0f)
            )
        }
    }
}

@Composable
fun GeometricPosterArt(
    seed: String,
    modifier: Modifier = Modifier
) {
    val spec = remember(seed) { posterSpecFor(seed) }
    Canvas(modifier = modifier.background(spec.bg)) {
        val w = size.width
        val h = size.height
        val minDim = minOf(w, h)
        when (spec.patternIndex) {
            0 -> {
                // Concentric vinyl grooves + off-center signal dot
                val center = Offset(w * 0.5f, h * 0.5f)
                val radii = listOf(0.46f, 0.36f, 0.26f, 0.16f)
                radii.forEach { r ->
                    drawCircle(
                        color = spec.fg,
                        radius = minDim * r,
                        center = center,
                        style = Stroke(width = (minDim * 0.032f).coerceAtLeast(1.5f))
                    )
                }
                drawCircle(color = spec.accent, radius = minDim * 0.11f, center = center)
            }
            1 -> {
                // Bauhaus giant quarter-arc + floating disc
                drawArc(
                    color = spec.fg,
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(-w * 0.1f, -h * 0.45f),
                    size = Size(w * 1.2f, h * 1.1f)
                )
                drawCircle(
                    color = spec.accent,
                    radius = minDim * 0.22f,
                    center = Offset(w * 0.5f, h * 0.72f)
                )
            }
            2 -> {
                // Bold diagonal signal stripes
                val stripeW = w * 0.14f
                for (i in -2..6) {
                    val x = i * stripeW * 1.55f
                    drawLine(
                        color = if (i % 3 == 0) spec.accent else spec.fg,
                        start = Offset(x, h * 1.1f),
                        end = Offset(x + w * 0.75f, -h * 0.1f),
                        strokeWidth = stripeW
                    )
                }
            }
            3 -> {
                // Vertical synthesizer soundbars
                val bars = 7
                val gap = w * 0.06f
                val barW = (w - gap * (bars + 1)) / bars
                val heights = listOf(0.32f, 0.68f, 0.48f, 0.86f, 0.56f, 0.74f, 0.36f)
                heights.forEachIndexed { idx, frac ->
                    val bh = h * frac
                    drawRoundRect(
                        color = if (idx == 3) spec.accent else spec.fg,
                        topLeft = Offset(gap + idx * (barW + gap), (h - bh) / 2f),
                        size = Size(barW, bh),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }
            }
            4 -> {
                // Split horizon / dual hemisphere
                drawRect(
                    color = spec.fg,
                    topLeft = Offset(0f, h * 0.5f),
                    size = Size(w, h * 0.5f)
                )
                drawArc(
                    color = spec.accent,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(w * 0.14f, h * 0.14f),
                    size = Size(w * 0.72f, h * 0.72f)
                )
                drawCircle(
                    color = spec.bg,
                    radius = minDim * 0.14f,
                    center = Offset(w * 0.5f, h * 0.74f)
                )
            }
            else -> {
                // Precision dot-matrix grid
                val cols = 4
                val cellW = w / (cols + 1)
                val cellH = h / (cols + 1)
                for (r in 1..cols) {
                    for (c in 1..cols) {
                        val isAccent = (r + c) == 5 || (r == 2 && c == 2)
                        val radius = if (isAccent) minDim * 0.088f else minDim * 0.052f
                        drawCircle(
                            color = if (isAccent) spec.accent else spec.fg,
                            radius = radius,
                            center = Offset(c * cellW, r * cellH)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Spinning vinyl platter artwork for the tactile Studio player.
 */
@Composable
fun VinylPlatterArt(
    url: String,
    title: String,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            val start = rotation.value % 360f
            rotation.snapTo(start)
            rotation.animateTo(
                targetValue = start + 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 12_000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                )
            )
        } else {
            rotation.stop()
        }
    }
    val palette = LocalCadencePalette.current
    val spec = remember(title) { posterSpecFor(title) }

    Box(
        modifier = modifier
            .graphicsLayer { rotationZ = rotation.value }
            .clip(CircleShape)
            .background(Color(0xFF101010))
            .border(1.5.dp, palette.deckRule, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        // Concentric record grooves
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension / 2f
            listOf(0.92f, 0.84f, 0.76f, 0.68f, 0.60f).forEach { frac ->
                drawCircle(
                    color = Color.White.copy(alpha = 0.09f),
                    radius = maxR * frac,
                    center = c,
                    style = Stroke(width = 1.5f)
                )
            }
            // Subtle reflection arc
            drawArc(
                color = Color.White.copy(alpha = 0.14f),
                startAngle = 25f,
                sweepAngle = 55f,
                useCenter = false,
                topLeft = Offset(maxR * 0.22f, maxR * 0.22f),
                size = Size(maxR * 1.56f, maxR * 1.56f),
                style = Stroke(width = maxR * 0.06f)
            )
        }
        // Center record label
        ArtworkImage(
            url = url,
            title = title,
            modifier = Modifier
                .fillMaxSize(0.46f)
                .clip(CircleShape)
                .border(2.dp, spec.accent, CircleShape),
            cornerRadius = 999.dp
        )
        // Spindle hole
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(Color(0xFF0A0A0A))
                .border(1.5.dp, Color.White.copy(alpha = 0.65f), CircleShape)
        )
    }
}

/**
 * Interactive vertical-bar waveform scrubber (tap or drag horizontally to seek).
 * Inspired by pocket field recorders and studio tape decks.
 */
@Composable
fun InteractiveWaveformScrubber(
    seed: String,
    progress: Float,
    activeColor: Color,
    inactiveColor: Color,
    playheadColor: Color,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
    barCount: Int = 48,
    chapterMarkers: List<Float> = emptyList()
) {
    val amplitudes = remember(seed, barCount) {
        val baseHash = abs(seed.hashCode())
        List(barCount) { idx ->
            val wave = sin((idx + baseHash % 13) * 0.52) * 0.30 +
                sin((idx * 1.37) + baseHash % 7) * 0.22
            val pseudo = ((baseHash + idx * 31) % 19) / 19f
            (0.24f + abs(wave.toFloat()) * 0.9f + pseudo * 0.22f).coerceIn(0.18f, 1.0f)
        }
    }

    val safeProgress = progress.coerceIn(0f, 1f)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(seed) {
                detectTapGestures { offset ->
                    onSeekFraction((offset.x / size.width.toFloat()).coerceIn(0f, 1f))
                }
            }
            .pointerInput(seed) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    onSeekFraction((change.position.x / size.width.toFloat()).coerceIn(0f, 1f))
                }
            }
    ) {
        val totalW = size.width
        val totalH = size.height
        val slotW = totalW / barCount
        val barW = (slotW * 0.56f).coerceAtLeast(2f)
        val playheadX = totalW * safeProgress

        amplitudes.forEachIndexed { idx, amp ->
            val x = idx * slotW + (slotW - barW) / 2f
            val bh = (totalH * 0.86f * amp).coerceAtLeast(4f)
            val top = (totalH - bh) / 2f
            val isPlayed = (idx.toFloat() / barCount) <= safeProgress
            drawRoundRect(
                color = if (isPlayed) activeColor else inactiveColor,
                topLeft = Offset(x, top),
                size = Size(barW, bh),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }

        // Subtle chapter boundary ticks along top & bottom edges
        chapterMarkers.forEach { frac ->
            val cx = totalW * frac.coerceIn(0f, 1f)
            drawLine(
                color = playheadColor.copy(alpha = 0.55f),
                start = Offset(cx, 0f),
                end = Offset(cx, totalH * 0.22f),
                strokeWidth = 2f
            )
            drawLine(
                color = playheadColor.copy(alpha = 0.55f),
                start = Offset(cx, totalH * 0.78f),
                end = Offset(cx, totalH),
                strokeWidth = 2f
            )
        }

        // Razor-sharp Signal Red vertical playhead line
        drawLine(
            color = playheadColor,
            start = Offset(playheadX, 0f),
            end = Offset(playheadX, totalH),
            strokeWidth = 3f
        )
    }
}

/**
 * Editorial numbered timeline row: "01", color-coded show dot, crisp title, monospace duration.
 * Zero cards, zero nested boxes — pure architectural typography.
 */
@Composable
fun TimelineEpisodeRow(
    index: Int,
    episode: Episode,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onLoadClick: () -> Unit,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier,
    isQueued: Boolean = false,
    onQueueClick: (() -> Unit)? = null
) {
    val palette = LocalCadencePalette.current
    val spec = remember(episode.podcastTitle) { posterSpecFor(episode.podcastTitle) }
    val num = (index + 1).toString().padStart(2, '0')
    val isYouTube = remember(episode.audioUrl) { YouTubeAudioResolver.isYouTubeWatchUrl(episode.audioUrl) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(if (isCurrent) palette.keySurface else Color.Transparent)
            .clickable(onClick = onLoadClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isCurrent && isPlaying) "▶" else num,
                style = MonoStyle.copy(
                    fontWeight = FontWeight.Bold,
                    color = if (isCurrent) palette.signalRed else MaterialTheme.colorScheme.onSurfaceVariant
                ),
                modifier = Modifier.width(30.dp)
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = episode.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (episode.isPlayed) FontWeight.Normal else FontWeight.Bold
                    ),
                    color = if (episode.isPlayed) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onBackground
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (isYouTube) palette.signalRed else spec.bg)
                            .border(0.5.dp, Color.Black.copy(alpha = 0.2f), CircleShape)
                    )
                    Text(
                        text = if (isYouTube) "YOUTUBE · ${episode.podcastTitle.uppercase()}" else episode.podcastTitle.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isYouTube) palette.signalRed else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (onQueueClick != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (isQueued) palette.volt else palette.keySurface)
                        .border(1.dp, if (isQueued) palette.onVolt else palette.hairline, RoundedCornerShape(4.dp))
                        .clickable(onClick = onQueueClick)
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (isQueued) "IN Q" else "+Q",
                        style = MonoStyle.copy(
                            fontWeight = FontWeight.Bold,
                            color = if (isQueued) palette.onVolt else MaterialTheme.colorScheme.onBackground
                        )
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
            }

            val durLabel = when {
                episode.isPlayed -> "DONE"
                episode.isInProgress -> "${TimeUtils.formatCompactDuration(episode.remainingMs).uppercase()}"
                else -> TimeUtils.formatCompactDuration(episode.durationMs).uppercase()
            }
            Text(
                text = durLabel.ifBlank { "—" },
                style = MonoStyle.copy(
                    color = if (isCurrent) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClick = onOpenDetails)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 20.dp),
            thickness = 1.dp,
            color = palette.hairline
        )
    }
}

/**
 * Floating pill dock replacing generic Material full-width bottom navigation bars.
 */
@Composable
fun FloatingPillDock(
    labels: List<Pair<String, String>>,
    selectedRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalCadencePalette.current
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(if (palette.isDark) Color(0xFF1A1A18) else Color(0xFF111111))
            .border(1.dp, if (palette.isDark) Color(0xFF333330) else Color(0xFF111111), CircleShape)
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        labels.forEach { (route, label) ->
            val selected = route == selectedRoute
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (selected) palette.volt else Color.Transparent)
                    .clickable { onSelect(route) }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label.uppercase(),
                    style = MonoStyle.copy(
                        fontWeight = FontWeight.Bold,
                        color = if (selected) palette.onVolt else Color(0xFFAFAFA8)
                    )
                )
            }
        }
    }
}

@Composable
fun EmptyStateMessage(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val palette = LocalCadencePalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(palette.volt)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, null, tint = palette.onVolt, modifier = Modifier.size(16.dp))
                Text(
                    text = actionLabel.uppercase(),
                    style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.onVolt)
                )
            }
        }
    }
}

/**
 * Full-width tactile Mini-Player Strip pinned at the bottom of the app:
 * - Hairline Signal Red playback progress bar along the top edge
 * - Left: Queue button (with live item count & loop highlight) opening QueueModalSheet
 * - Center (clickable): artwork + title + source/time -> opens full NowPlayingModal
 * - Right: Electric Volt Play/Pause + Next controls
 */
@Composable
fun BottomPlayerStrip(
    playbackState: PlaybackState,
    queueCount: Int,
    onOpenQueue: () -> Unit,
    onOpenPlayer: () -> Unit,
    onStartOrTogglePlay: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalCadencePalette.current
    val episode = playbackState.currentEpisode
    val isYouTube = remember(episode?.audioUrl) {
        episode != null && YouTubeAudioResolver.isYouTubeWatchUrl(episode.audioUrl)
    }
    val shellBg = if (palette.isDark) Color(0xFF1A1A18) else Color(0xFF111111)
    val shellBorder = if (palette.isDark) Color(0xFF333330) else Color(0xFF111111)
    val primaryInk = Color(0xFFF5F5F0)
    val mutedInk = Color(0xFFAFAFA8)

    val progress = if (episode != null && playbackState.durationMs > 0L) {
        (playbackState.positionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(shellBg)
            .border(1.dp, shellBorder, RoundedCornerShape(12.dp))
    ) {
        // Hairline top progress bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(Color(0xFF2B2B27))
        ) {
            if (progress > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(2.5.dp)
                        .background(if (playbackState.repeatMode != CadenceRepeatMode.OFF) palette.volt else palette.signalRed)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // LEFT: Queue button with item count & loop badge
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (playbackState.repeatMode != CadenceRepeatMode.OFF) palette.volt else Color(0xFF242420))
                    .border(
                        1.dp,
                        if (playbackState.repeatMode != CadenceRepeatMode.OFF) palette.onVolt else Color(0xFF3A3A35),
                        RoundedCornerShape(8.dp)
                    )
                    .clickable(onClick = onOpenQueue)
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val qTint = if (playbackState.repeatMode != CadenceRepeatMode.OFF) palette.onVolt else primaryInk
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = "Open queue",
                        tint = qTint,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = queueCount.toString(),
                        style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = qTint)
                    )
                }
            }

            // CENTER: Tap anywhere to expand full-fledged seekable player
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onOpenPlayer)
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (episode != null) {
                    ArtworkImage(
                        url = episode.displayArtwork,
                        title = episode.podcastTitle,
                        modifier = Modifier.size(36.dp),
                        cornerRadius = 6.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = episode.title,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = primaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val timeText = if (playbackState.durationMs > 0L) {
                            "${TimeUtils.formatDuration(playbackState.positionMs)} / ${TimeUtils.formatDuration(playbackState.durationMs)}"
                        } else {
                            TimeUtils.formatDuration(playbackState.positionMs)
                        }
                        val sourcePrefix = if (isYouTube) "YT" else episode.podcastTitle.uppercase().take(16)
                        Text(
                            text = "$sourcePrefix · $timeText",
                            style = MonoStyle.copy(
                                color = if (isYouTube) palette.signalRed else mutedInk
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Nothing playing",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = primaryInk,
                            maxLines = 1
                        )
                        Text(
                            text = "TAP TO START · QUEUE ON LEFT",
                            style = MonoStyle.copy(color = mutedInk),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // RIGHT: Electric Volt Play/Pause + Next
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(palette.volt)
                    .clickable(onClick = onStartOrTogglePlay),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                    tint = palette.onVolt,
                    modifier = Modifier.size(22.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onNext),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next episode",
                    tint = primaryInk,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/**
 * Shared Up Next Queue modal supporting mixed Podcast + YouTube items, reordering,
 * removal, clear, and Repeat/Loop mode toggle (OFF / LOOP ALL / LOOP ONE).
 */
@androidx.compose.material3.ExperimentalMaterial3Api
@Composable
fun QueueModalSheet(
    currentEpisode: Episode?,
    isPlaying: Boolean,
    queue: List<Episode>,
    repeatMode: CadenceRepeatMode,
    onCycleRepeatMode: () -> Unit,
    onPlayEpisode: (Episode) -> Unit,
    onOpenPlayer: () -> Unit,
    onMoveItem: (from: Int, to: Int) -> Unit,
    onRemoveItem: (String) -> Unit,
    onClearQueue: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalCadencePalette.current
    val loopActive = repeatMode != CadenceRepeatMode.OFF
    var showClearConfirm by remember { mutableStateOf(false) }

    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "QUEUE · ${queue.size}",
                    style = MonoStyle.copy(color = palette.signalRed, fontWeight = FontWeight.Bold)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (loopActive) palette.volt else palette.keySurface)
                            .border(1.dp, if (loopActive) palette.onVolt else palette.hairline, RoundedCornerShape(4.dp))
                            .clickable(onClick = onCycleRepeatMode)
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (repeatMode == CadenceRepeatMode.REPEAT_ONE) {
                                Icons.Rounded.RepeatOne
                            } else {
                                Icons.Rounded.Repeat
                            },
                            contentDescription = repeatMode.label,
                            tint = if (loopActive) palette.onVolt else MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = repeatMode.shortLabel,
                            style = MonoStyle.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (loopActive) palette.onVolt else MaterialTheme.colorScheme.onBackground
                            )
                        )
                    }
                    if (queue.isNotEmpty()) {
                        Text(
                            text = "CLEAR",
                            style = MonoStyle.copy(
                                fontWeight = FontWeight.Bold,
                                color = palette.signalRed
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .border(1.dp, palette.signalRed.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                                .clickable { showClearConfirm = true }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            if (currentEpisode != null) {
                val curYt = remember(currentEpisode.audioUrl) {
                    YouTubeAudioResolver.isYouTubeWatchUrl(currentEpisode.audioUrl)
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.deckSurface)
                        .border(1.dp, palette.deckRule, RoundedCornerShape(8.dp))
                        .clickable {
                            onDismiss()
                            onOpenPlayer()
                        }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ArtworkImage(
                        url = currentEpisode.displayArtwork,
                        title = currentEpisode.podcastTitle,
                        modifier = Modifier.size(40.dp),
                        cornerRadius = 6.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = (if (isPlaying) "NOW PLAYING" else "LOADED") +
                                if (curYt) " · YOUTUBE" else "",
                            style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.volt)
                        )
                        Text(
                            text = currentEpisode.title,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = palette.deckInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "OPEN →",
                        style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.volt)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(thickness = 1.dp, color = palette.hairline)

            if (queue.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Queue is empty", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Tap +Q on any podcast episode or YouTube audio video to queue them sequentially.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                ) {
                    itemsIndexed(queue, key = { _, ep -> "q_${ep.id}" }) { idx, ep ->
                        val isCurrent = currentEpisode?.id == ep.id
                        val isYt = remember(ep.audioUrl) { YouTubeAudioResolver.isYouTubeWatchUrl(ep.audioUrl) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isCurrent) palette.keySurface else Color.Transparent)
                                .clickable { onPlayEpisode(ep) }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = (idx + 1).toString().padStart(2, '0'),
                                style = MonoStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = if (isCurrent) palette.signalRed else MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.width(24.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ep.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isYt) "YOUTUBE · AUDIO" else ep.podcastTitle.uppercase(),
                                    style = MonoStyle.copy(
                                        color = if (isYt) palette.signalRed else MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (idx > 0) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = "Move up",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .clickable { onMoveItem(idx, idx - 1) }
                                        .padding(4.dp)
                                )
                            }
                            if (idx < queue.lastIndex) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDownward,
                                    contentDescription = "Move down",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .clickable { onMoveItem(idx, idx + 1) }
                                        .padding(4.dp)
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Remove",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable { onRemoveItem(ep.id) }
                                    .padding(4.dp)
                            )
                        }
                        HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }

    if (showClearConfirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(10.dp),
            title = {
                Text(
                    text = "CLEAR QUEUE?",
                    style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.signalRed)
                )
            },
            text = {
                Text(
                    text = "Remove all ${queue.size} queued items from Up Next?",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.signalRed)
                        .clickable {
                            showClearConfirm = false
                            onClearQueue()
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "CLEAR QUEUE",
                        style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = Color.White)
                    )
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
fun CreateEditPlaylistDialog(
    title: String,
    confirmLabel: String,
    initialName: String = "",
    initialDescription: String = "",
    onDismiss: () -> Unit,
    onConfirm: (name: String, description: String) -> Unit
) {
    val palette = LocalCadencePalette.current
    var name by remember(initialName) { mutableStateOf(initialName) }
    var description by remember(initialDescription) { mutableStateOf(initialDescription) }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        title = {
            Text(
                text = title.uppercase(),
                style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.signalRed)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.material3.OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist name") },
                    singleLine = true,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                androidx.compose.material3.OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    maxLines = 2,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (name.isNotBlank()) palette.volt else palette.keySurface)
                    .clickable(enabled = name.isNotBlank()) {
                        onConfirm(name.trim(), description.trim())
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = confirmLabel.uppercase(),
                    style = MonoStyle.copy(
                        fontWeight = FontWeight.Bold,
                        color = if (name.isNotBlank()) palette.onVolt else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        },
        dismissButton = {
            Text(
                text = "CANCEL",
                style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                modifier = Modifier
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    )
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PlaylistPickerSheet(
    episode: Episode,
    playlists: List<com.cadence.podcast.data.model.PlaylistWithEpisodes>,
    onToggleInPlaylist: (playlistId: String, currentlyIn: Boolean) -> Unit,
    onCreatePlaylistWithEpisode: (name: String, description: String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalCadencePalette.current
    var showCreate by remember { mutableStateOf(false) }

    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 10.dp)
        ) {
            Text("ADD TO PLAYLIST", style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.signalRed))
            Spacer(modifier = Modifier.height(4.dp))
            Text(episode.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(modifier = Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.volt)
                    .clickable { showCreate = true }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+ NEW PLAYLIST",
                    style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.onVolt)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(thickness = 1.dp, color = palette.hairline)

            if (playlists.isEmpty()) {
                Text(
                    text = "No playlists yet. Create one above to organize episodes.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            } else {
                playlists.forEach { pwe ->
                    val included = pwe.episodes.any { it.id == episode.id }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleInPlaylist(pwe.playlist.id, included) }
                            .padding(vertical = 13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pwe.playlist.name,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${pwe.episodeCount} EPISODES",
                                style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (included) palette.volt else palette.keySurface)
                                .border(1.dp, if (included) palette.onVolt else palette.hairline, RoundedCornerShape(4.dp))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (included) "✓ ADDED" else "+ ADD",
                                style = MonoStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = if (included) palette.onVolt else MaterialTheme.colorScheme.onBackground
                                )
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                }
            }
            Spacer(modifier = Modifier.height(22.dp))
        }
    }

    if (showCreate) {
        CreateEditPlaylistDialog(
            title = "New Playlist",
            confirmLabel = "Create & Add",
            onDismiss = { showCreate = false },
            onConfirm = { name, desc ->
                showCreate = false
                onCreatePlaylistWithEpisode(name, desc)
            }
        )
    }
}
