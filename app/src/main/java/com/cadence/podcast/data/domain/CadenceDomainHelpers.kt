package com.cadence.podcast.data.domain

import com.cadence.podcast.data.model.AutoDownloadPolicy
import com.cadence.podcast.data.model.Chapter
import com.cadence.podcast.data.model.DailyListeningStat
import com.cadence.podcast.data.model.DiscoveredPodcast
import com.cadence.podcast.data.model.DownloadStatus
import com.cadence.podcast.data.model.Episode
import com.cadence.podcast.data.model.ListeningStats
import com.cadence.podcast.data.model.PlaybackEvent
import com.cadence.podcast.data.model.PlaylistWithEpisodes
import com.cadence.podcast.data.model.Podcast
import com.cadence.podcast.data.model.RepeatMode
import com.cadence.podcast.data.model.ShowListeningStat
import com.cadence.podcast.data.model.StatsPeriod
import com.cadence.podcast.data.model.TranscriptCue
import com.cadence.podcast.data.parser.TimeUtils
import com.cadence.podcast.data.sources.YouTubeAudioResolver
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

enum class DiscoverSortOption(val label: String, val defaultAscending: Boolean) {
    DEFAULT("RANK", true),
    EPISODES("EPISODES", false),
    NEWEST("LATEST", false),
    MOST_LISTENED("TIME", false),
    MOST_PLAYED("PLAYS", false),
    MOST_COMPLETED("DONE", false),
    SUBSCRIBED_FIRST("SUBSCRIBED", false),
    GENRE("GENRE", true),
    TITLE_AZ("A–Z", true)
}

data class DiscoverPodcastStats(
    val rank: Int? = null,
    val episodeCount: Int? = null,
    val listenedMs: Long = 0L,
    val playCount: Int = 0,
    val completedCount: Int = 0,
    val isSubscribed: Boolean = false,
    val matchedPodcastId: String? = null,
    val latestEpisodeDateMs: Long = 0L
) {
    val hasListeningHistory: Boolean get() = playCount > 0 || listenedMs > 0L || completedCount > 0
}

/**
 * Pure-Kotlin helper that joins Find directory entries with local subscription,
 * episode-count, and playback-event stats, and sorts them by any chosen attribute.
 */
object DiscoverSortHelper {

    fun statsKey(show: DiscoveredPodcast): String =
        "${show.sourceType.id}::${show.feedUrl.lowercase(Locale.US).trim()}::${show.externalId.trim()}"

    fun buildStatsMap(
        shows: List<DiscoveredPodcast>,
        subscribedPodcasts: List<Podcast>,
        playbackEvents: List<PlaybackEvent>,
        episodeCountsByPodcastId: Map<String, Int> = emptyMap()
    ): Map<String, DiscoverPodcastStats> {
        val eventsByPodcast = playbackEvents.groupBy { it.podcastId }
        return shows.associate { show ->
            val matched = SubscriptionMatcher.findMatchingSubscription(show, subscribedPodcasts)
            val podcastEvents = matched?.let { eventsByPodcast[it.id].orEmpty() }.orEmpty()
            val localEpCount = matched?.let { episodeCountsByPodcastId[it.id] }?.takeIf { it > 0 }
            val dirEpCount = show.episodeCount?.takeIf { it > 0 }
            val latestMs = maxOf(show.latestReleaseMs, matched?.latestEpisodeDateMs ?: 0L)
            statsKey(show) to DiscoverPodcastStats(
                rank = show.rank?.takeIf { it > 0 },
                episodeCount = dirEpCount ?: localEpCount,
                listenedMs = podcastEvents.sumOf { it.durationListenedMs.coerceAtLeast(0L) },
                playCount = podcastEvents.size,
                completedCount = podcastEvents.count { it.completed },
                isSubscribed = matched != null,
                matchedPodcastId = matched?.id,
                latestEpisodeDateMs = latestMs
            )
        }
    }

    fun sort(
        shows: List<DiscoveredPodcast>,
        option: DiscoverSortOption,
        statsByKey: Map<String, DiscoverPodcastStats>,
        ascending: Boolean = option.defaultAscending
    ): List<DiscoveredPodcast> {
        val indexed = shows.withIndex().toList()
        // Base comparators always represent the natural primary direction for each option
        val comparator: Comparator<IndexedValue<DiscoveredPodcast>> = when (option) {
            // Default natural order: ascending (#01, #02, ...)
            DiscoverSortOption.DEFAULT -> Comparator { a, b ->
                val ra = statsByKey[statsKey(a.value)]?.rank ?: Int.MAX_VALUE
                val rb = statsByKey[statsKey(b.value)]?.rank ?: Int.MAX_VALUE
                val byRank = ra.compareTo(rb)
                if (byRank != 0) byRank else a.index.compareTo(b.index)
            }
            // Default natural order: descending (highest first)
            DiscoverSortOption.EPISODES -> compareByDescending<IndexedValue<DiscoveredPodcast>> {
                statsByKey[statsKey(it.value)]?.episodeCount ?: -1
            }.thenBy {
                statsByKey[statsKey(it.value)]?.rank ?: Int.MAX_VALUE
            }.thenBy { it.index }
            DiscoverSortOption.NEWEST -> compareByDescending<IndexedValue<DiscoveredPodcast>> {
                statsByKey[statsKey(it.value)]?.latestEpisodeDateMs ?: 0L
            }.thenBy {
                statsByKey[statsKey(it.value)]?.rank ?: Int.MAX_VALUE
            }.thenBy { it.index }
            DiscoverSortOption.MOST_LISTENED -> compareByDescending<IndexedValue<DiscoveredPodcast>> {
                statsByKey[statsKey(it.value)]?.listenedMs ?: 0L
            }.thenByDescending {
                statsByKey[statsKey(it.value)]?.playCount ?: 0
            }.thenBy { it.index }
            DiscoverSortOption.MOST_PLAYED -> compareByDescending<IndexedValue<DiscoveredPodcast>> {
                statsByKey[statsKey(it.value)]?.playCount ?: 0
            }.thenByDescending {
                statsByKey[statsKey(it.value)]?.listenedMs ?: 0L
            }.thenBy { it.index }
            DiscoverSortOption.MOST_COMPLETED -> compareByDescending<IndexedValue<DiscoveredPodcast>> {
                statsByKey[statsKey(it.value)]?.completedCount ?: 0
            }.thenByDescending {
                statsByKey[statsKey(it.value)]?.listenedMs ?: 0L
            }.thenBy { it.index }
            DiscoverSortOption.SUBSCRIBED_FIRST -> compareByDescending<IndexedValue<DiscoveredPodcast>> {
                if (statsByKey[statsKey(it.value)]?.isSubscribed == true) 1 else 0
            }.thenByDescending {
                statsByKey[statsKey(it.value)]?.listenedMs ?: 0L
            }.thenBy {
                statsByKey[statsKey(it.value)]?.rank ?: Int.MAX_VALUE
            }.thenBy { it.index }
            // Default natural order: ascending (A -> Z)
            DiscoverSortOption.GENRE -> compareBy<IndexedValue<DiscoveredPodcast>> {
                it.value.genre.lowercase(Locale.US)
            }.thenBy {
                it.value.title.lowercase(Locale.US)
            }.thenBy { it.index }
            DiscoverSortOption.TITLE_AZ -> compareBy<IndexedValue<DiscoveredPodcast>> {
                it.value.title.lowercase(Locale.US)
            }.thenBy { it.index }
        }

        val sorted = indexed.sortedWith(comparator).map { it.value }
        return if (ascending != option.defaultAscending) sorted.reversed() else sorted
    }

    fun formatStatsSummary(stats: DiscoverPodcastStats, nowMs: Long = System.currentTimeMillis()): String {
        val parts = mutableListOf<String>()
        stats.rank?.let { parts += "#${it.toString().padStart(2, '0')}" }
        stats.episodeCount?.let { parts += "$it EPS" }
        if (stats.latestEpisodeDateMs > 0L) {
            val rel = TimeUtils.formatRelativeDate(stats.latestEpisodeDateMs, nowMs)
            if (rel.isNotBlank()) parts += rel.uppercase(Locale.US)
        }
        if (stats.listenedMs > 0L) {
            parts += ListeningStatsCalculator.formatDurationReadable(stats.listenedMs)
        }
        if (stats.playCount > 0) {
            parts += if (stats.playCount == 1) "1 PLAY" else "${stats.playCount} PLAYS"
        }
        if (stats.completedCount > 0) {
            parts += "${stats.completedCount} DONE"
        }
        return parts.joinToString(" · ")
    }
}

/**
 * Pure-Kotlin matching engine that determines whether a discovered podcast
 * (including lazy Apple Top Chart entries with `apple://id/{id}` URLs) is already subscribed.
 */
object SubscriptionMatcher {

    fun normalizeFeedUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return ""
        val lower = trimmed.lowercase(Locale.US)
        val withoutScheme = when {
            lower.startsWith("https://") -> lower.removePrefix("https://")
            lower.startsWith("http://") -> lower.removePrefix("http://")
            lower.startsWith("feed://") -> lower.removePrefix("feed://")
            lower.startsWith("podcast://") -> lower.removePrefix("podcast://")
            else -> lower
        }
        val withoutFragment = withoutFragment(withoutScheme)
        val withoutDefaultPort = withoutFragment
            .replace(":443/", "/")
            .replace(":80/", "/")
        return withoutDefaultPort.trimEnd('/')
    }

    private fun withoutFragment(url: String): String {
        val hashIdx = url.indexOf('#')
        return if (hashIdx >= 0) url.substring(0, hashIdx) else url
    }

    fun normalizeText(value: String): String {
        return value
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
    }

    fun extractAppleChartId(feedUrl: String): String? {
        val trimmed = feedUrl.trim()
        if (!trimmed.startsWith("apple://id/", ignoreCase = true)) return null
        return trimmed.substring(11).takeWhile { it.isDigit() }.takeIf { it.isNotBlank() }
    }

    fun findMatchingSubscription(
        discovered: DiscoveredPodcast,
        subscribedPodcasts: List<Podcast>
    ): Podcast? {
        val activeSubs = subscribedPodcasts.filter { it.isSubscribed }
        if (activeSubs.isEmpty()) return null

        val discoveredNormUrl = normalizeFeedUrl(discovered.feedUrl)
        val isLazyApple = discovered.feedUrl.startsWith("apple://id/", ignoreCase = true)

        // 1. Direct normalized feed URL match (skip placeholder apple://id/ URLs against real feeds)
        if (!isLazyApple && discoveredNormUrl.isNotBlank()) {
            activeSubs.firstOrNull { normalizeFeedUrl(it.feedUrl) == discoveredNormUrl }?.let { return it }
        }

        // 2. External ID match (crucial for Apple Top Charts lazy entries)
        val discoveredExtId = discovered.externalId.trim().ifBlank {
            extractAppleChartId(discovered.feedUrl).orEmpty()
        }
        if (discoveredExtId.isNotBlank()) {
            activeSubs.firstOrNull {
                it.externalId.isNotBlank() && it.externalId.trim() == discoveredExtId
            }?.let { return it }
        }

        // 3. Normalized title + author fallback (handles redirects or feeds subscribed before externalId was saved)
        val dTitle = normalizeText(discovered.title)
        val dAuthor = normalizeText(discovered.author)
        if (dTitle.isNotBlank() && dAuthor.isNotBlank()) {
            activeSubs.firstOrNull {
                normalizeText(it.title) == dTitle && normalizeText(it.author) == dAuthor
            }?.let { return it }
        }

        // 4. Title-only fallback when author is blank on one side
        if (dTitle.isNotBlank() && dAuthor.isBlank()) {
            val matches = activeSubs.filter { normalizeText(it.title) == dTitle }
            if (matches.size == 1) return matches.first()
        }

        return null
    }

    fun isSubscribed(
        discovered: DiscoveredPodcast,
        subscribedPodcasts: List<Podcast>
    ): Boolean = findMatchingSubscription(discovered, subscribedPodcasts) != null
}

/**
 * Pure list transformations for Up Next queue operations and transport navigation.
 */
object QueueOperations {

    fun add(currentQueueIds: List<String>, episodeId: String, playNext: Boolean = false): List<String> {
        if (episodeId.isBlank()) return currentQueueIds
        if (!playNext && episodeId in currentQueueIds) return currentQueueIds
        val without = currentQueueIds.filterNot { it == episodeId }
        return if (playNext) {
            listOf(episodeId) + without
        } else {
            without + episodeId
        }
    }

    fun remove(currentQueueIds: List<String>, episodeId: String): List<String> =
        currentQueueIds.filterNot { it == episodeId }

    fun move(currentQueueIds: List<String>, fromIndex: Int, toIndex: Int): List<String> {
        if (fromIndex !in currentQueueIds.indices || toIndex !in currentQueueIds.indices) {
            return currentQueueIds
        }
        if (fromIndex == toIndex) return currentQueueIds
        val mutable = currentQueueIds.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        return mutable
    }

    fun moveUp(currentQueueIds: List<String>, index: Int): List<String> =
        if (index > 0) move(currentQueueIds, index, index - 1) else currentQueueIds

    fun moveDown(currentQueueIds: List<String>, index: Int): List<String> =
        if (index in 0 until currentQueueIds.lastIndex) move(currentQueueIds, index, index + 1) else currentQueueIds

    fun clear(): List<String> = emptyList()

    fun enqueuePlaylist(
        currentQueueIds: List<String>,
        playlistEpisodeIds: List<String>,
        replace: Boolean = false
    ): List<String> {
        val uniquePlaylist = playlistEpisodeIds.filter { it.isNotBlank() }.distinct()
        if (replace) return uniquePlaylist
        val existing = currentQueueIds.toMutableSet()
        val toAppend = uniquePlaylist.filter { existing.add(it) }
        return currentQueueIds + toAppend
    }

    fun nextAfter(
        queueIds: List<String>,
        currentEpisodeId: String?,
        fallbackOrderedIds: List<String> = emptyList(),
        repeatMode: RepeatMode = RepeatMode.OFF
    ): String? {
        val combined = (queueIds + fallbackOrderedIds.filterNot { it in queueIds }).distinct()
        if (combined.isEmpty()) return null
        if (repeatMode == RepeatMode.REPEAT_ONE && currentEpisodeId != null) {
            return currentEpisodeId
        }
        if (currentEpisodeId == null) return combined.first()
        val idx = combined.indexOf(currentEpisodeId)
        return when {
            idx >= 0 && idx + 1 < combined.size -> combined[idx + 1]
            idx >= 0 && repeatMode == RepeatMode.REPEAT_ALL -> combined.first()
            idx == -1 -> combined.first()
            else -> null
        }
    }

    fun previousBefore(
        historyStack: List<String>,
        currentEpisodeId: String?,
        orderedIds: List<String> = emptyList(),
        repeatMode: RepeatMode = RepeatMode.OFF
    ): String? {
        val fromHistory = historyStack.lastOrNull { it != currentEpisodeId }
        if (fromHistory != null) return fromHistory
        if (orderedIds.isEmpty()) return null
        if (currentEpisodeId == null) return orderedIds.first()
        val idx = orderedIds.indexOf(currentEpisodeId)
        return when {
            idx > 0 -> orderedIds[idx - 1]
            idx == 0 && repeatMode == RepeatMode.REPEAT_ALL -> orderedIds.last()
            else -> null
        }
    }

    data class AutoAdvanceResult(
        val nextEpisodeId: String?,
        val removeFinishedFromQueue: Boolean
    )

    fun resolveAutoAdvance(
        queueIds: List<String>,
        finishedEpisodeId: String,
        continuousQueuePlayback: Boolean,
        repeatMode: RepeatMode
    ): AutoAdvanceResult {
        return when (repeatMode) {
            RepeatMode.REPEAT_ONE -> AutoAdvanceResult(
                nextEpisodeId = finishedEpisodeId,
                removeFinishedFromQueue = false
            )
            RepeatMode.REPEAT_ALL -> {
                if (queueIds.isEmpty()) {
                    AutoAdvanceResult(nextEpisodeId = finishedEpisodeId, removeFinishedFromQueue = false)
                } else {
                    val idx = queueIds.indexOf(finishedEpisodeId)
                    val nextId = if (idx >= 0 && idx + 1 < queueIds.size) {
                        queueIds[idx + 1]
                    } else {
                        queueIds.first()
                    }
                    AutoAdvanceResult(nextEpisodeId = nextId, removeFinishedFromQueue = false)
                }
            }
            RepeatMode.OFF -> {
                if (!continuousQueuePlayback) {
                    AutoAdvanceResult(nextEpisodeId = null, removeFinishedFromQueue = false)
                } else {
                    val remaining = queueIds.filterNot { it == finishedEpisodeId }
                    AutoAdvanceResult(
                        nextEpisodeId = remaining.firstOrNull(),
                        removeFinishedFromQueue = finishedEpisodeId in queueIds
                    )
                }
            }
        }
    }
}

/**
 * Pure validation and ordering helpers for Playlist management.
 */
object PlaylistOperations {
    const val MAX_NAME_LENGTH = 60
    const val MAX_DESCRIPTION_LENGTH = 240

    fun sanitizeName(raw: String): String? {
        val trimmed = raw.trim().replace(Regex("\\s+"), " ")
        if (trimmed.isBlank()) return null
        return trimmed.take(MAX_NAME_LENGTH)
    }

    fun sanitizeDescription(raw: String): String =
        raw.trim().take(MAX_DESCRIPTION_LENGTH)

    fun addEpisode(currentIds: List<String>, episodeId: String): List<String> {
        if (episodeId.isBlank() || episodeId in currentIds) return currentIds
        return currentIds + episodeId
    }

    fun removeEpisode(currentIds: List<String>, episodeId: String): List<String> =
        currentIds.filterNot { it == episodeId }

    fun reorder(currentIds: List<String>, fromIndex: Int, toIndex: Int): List<String> =
        QueueOperations.move(currentIds, fromIndex, toIndex)

    fun moveUp(currentIds: List<String>, index: Int): List<String> =
        QueueOperations.moveUp(currentIds, index)

    fun moveDown(currentIds: List<String>, index: Int): List<String> =
        QueueOperations.moveDown(currentIds, index)
}

/**
 * Pure listening analytics engine computing totals, sessions, completions, streaks,
 * daily bar-chart buckets, and top shows across TODAY / 7D / 30D / ALL.
 */
object ListeningStatsCalculator {

    private const val DAY_MS = 86_400_000L

    fun calculate(
        events: List<PlaybackEvent>,
        period: StatsPeriod,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ListeningStats {
        val sanitized = events.mapNotNull { ev ->
            val dur = ev.durationListenedMs.coerceAtLeast(0L)
            if (dur == 0L && !ev.completed) null else ev.copy(durationListenedMs = dur)
        }

        val today = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
        val cutoffMs: Long? = when (period) {
            StatsPeriod.TODAY -> today.atStartOfDay(zoneId).toInstant().toEpochMilli()
            StatsPeriod.DAYS_7 -> today.minusDays(6).atStartOfDay(zoneId).toInstant().toEpochMilli()
            StatsPeriod.DAYS_30 -> today.minusDays(29).atStartOfDay(zoneId).toInstant().toEpochMilli()
            StatsPeriod.ALL -> null
        }

        val filtered = if (cutoffMs == null) {
            sanitized
        } else {
            sanitized.filter { it.timestampMs in cutoffMs..nowMs }
        }

        val totalMs = filtered.sumOf { it.durationListenedMs }
        val playCount = filtered.size
        val completedCount = filtered.count { it.completed }
        val avgSessionMs = if (playCount > 0) totalMs / playCount else 0L
        val streakDays = computeStreakDays(sanitized, today, zoneId)
        val dailyBuckets = buildDailyBuckets(filtered, period, today, zoneId)
        val topShows = buildTopShows(filtered, totalMs)

        return ListeningStats(
            period = period,
            totalListenedMs = totalMs,
            playCount = playCount,
            completedCount = completedCount,
            averageSessionMs = avgSessionMs,
            streakDays = streakDays,
            dailyBuckets = dailyBuckets,
            topShows = topShows
        )
    }

    internal fun computeStreakDays(
        allEvents: List<PlaybackEvent>,
        today: LocalDate,
        zoneId: ZoneId
    ): Int {
        if (allEvents.isEmpty()) return 0
        val activeDays = allEvents
            .filter { it.durationListenedMs > 0L || it.completed }
            .map { Instant.ofEpochMilli(it.timestampMs).atZone(zoneId).toLocalDate() }
            .toSet()

        var cursor = if (today in activeDays) {
            today
        } else if (today.minusDays(1) in activeDays) {
            today.minusDays(1)
        } else {
            return 0
        }

        var streak = 0
        while (cursor in activeDays) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    private fun buildDailyBuckets(
        events: List<PlaybackEvent>,
        period: StatsPeriod,
        today: LocalDate,
        zoneId: ZoneId
    ): List<DailyListeningStat> {
        val byDay = events.groupBy {
            Instant.ofEpochMilli(it.timestampMs).atZone(zoneId).toLocalDate()
        }

        val dates: List<LocalDate> = when (period) {
            StatsPeriod.TODAY -> listOf(today)
            StatsPeriod.DAYS_7 -> (6 downTo 0).map { today.minusDays(it.toLong()) }
            StatsPeriod.DAYS_30 -> (29 downTo 0).map { today.minusDays(it.toLong()) }
            StatsPeriod.ALL -> {
                if (byDay.isEmpty()) {
                    (6 downTo 0).map { today.minusDays(it.toLong()) }
                } else {
                    val earliest = byDay.keys.minOrNull() ?: today
                    val spanDays = ((today.toEpochDay() - earliest.toEpochDay()).coerceIn(0L, 13L)).toInt()
                    val count = maxOf(7, spanDays + 1)
                    (count - 1 downTo 0).map { today.minusDays(it.toLong()) }
                }
            }
        }

        return dates.map { date ->
            val dayEvents = byDay[date].orEmpty()
            val label = when (period) {
                StatsPeriod.TODAY -> "TODAY"
                StatsPeriod.DAYS_7 -> date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US).uppercase(Locale.US)
                else -> "${date.dayOfMonth}"
            }
            DailyListeningStat(
                dayEpochStartMs = date.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                label = label,
                durationMs = dayEvents.sumOf { it.durationListenedMs },
                playCount = dayEvents.size
            )
        }
    }

    private fun buildTopShows(
        events: List<PlaybackEvent>,
        totalMs: Long
    ): List<ShowListeningStat> {
        if (events.isEmpty()) return emptyList()
        return events.groupBy { it.podcastId }
            .map { (podcastId, showEvents) ->
                val showMs = showEvents.sumOf { it.durationListenedMs }
                val share = if (totalMs > 0L) (showMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f) else 0f
                ShowListeningStat(
                    podcastId = podcastId,
                    podcastTitle = showEvents.first().podcastTitle.ifBlank { "Unknown Show" },
                    totalDurationMs = showMs,
                    playCount = showEvents.size,
                    completedCount = showEvents.count { it.completed },
                    shareFraction = share
                )
            }
            .sortedWith(compareByDescending<ShowListeningStat> { it.totalDurationMs }.thenByDescending { it.playCount })
    }

    fun formatDurationReadable(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalMinutes = safe / 60_000L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        val seconds = (safe / 1_000L) % 60L
        return when {
            hours > 0L -> "${hours}h ${minutes}m"
            minutes > 0L -> "${minutes}m"
            else -> "${seconds}s"
        }
    }

    @Suppress("unused")
    fun dayMs(): Long = DAY_MS
}

object AutoDownloadPolicyEvaluator {
    fun shouldAutoDownload(
        triggerAutoDownload: Boolean,
        showAutoDownloadEnabled: Boolean,
        policy: AutoDownloadPolicy,
        isUnmeteredNetwork: Boolean
    ): Boolean {
        if (!triggerAutoDownload || !showAutoDownloadEnabled) return false
        return when (policy) {
            AutoDownloadPolicy.OFF -> false
            AutoDownloadPolicy.WIFI_ONLY -> isUnmeteredNetwork
            AutoDownloadPolicy.ALWAYS -> true
        }
    }
}

object StreamingPolicyEvaluator {
    fun shouldBlockForCellular(
        hasLocalFile: Boolean,
        audioUrl: String,
        streamOnCellular: Boolean,
        hasActiveNetwork: Boolean,
        isUnmeteredNetwork: Boolean
    ): Boolean {
        if (hasLocalFile ||
            audioUrl.startsWith("local://", ignoreCase = true) ||
            audioUrl.startsWith("content://", ignoreCase = true)
        ) {
            return false
        }
        if (streamOnCellular) return false
        return hasActiveNetwork && !isUnmeteredNetwork
    }
}

object SkipRulesEvaluator {
    fun resolveStartPositionMs(
        episodePositionMs: Long,
        isPlayed: Boolean,
        durationMs: Long,
        skipIntroSeconds: Int
    ): Long {
        if (episodePositionMs > 0L && !isPlayed) return episodePositionMs
        val introMs = skipIntroSeconds.coerceAtLeast(0) * 1000L
        if (introMs <= 0L) return 0L
        return if (durationMs > 0L && introMs >= durationMs) 0L else introMs
    }

    fun shouldSkipOutro(
        positionMs: Long,
        durationMs: Long,
        skipOutroSeconds: Int
    ): Boolean {
        val outroMs = skipOutroSeconds.coerceAtLeast(0) * 1000L
        if (outroMs <= 0L || durationMs <= 0L) return false
        val cutoffMs = (durationMs - outroMs).coerceAtLeast(0L)
        return cutoffMs > 0L && positionMs >= cutoffMs
    }
}

object PlayerGuidanceHelpers {
    fun findActiveChapter(chapters: List<Chapter>, positionMs: Long): Chapter? {
        if (chapters.isEmpty()) return null
        val safePos = positionMs.coerceAtLeast(0L)
        return chapters
            .filter { ch ->
                ch.startTimeMs <= safePos && (ch.endTimeMs == null || safePos < ch.endTimeMs)
            }
            .maxByOrNull { it.startTimeMs }
    }

    fun chapterMarkerFractions(chapters: List<Chapter>, durationMs: Long): List<Float> {
        if (chapters.isEmpty() || durationMs <= 0L) return emptyList()
        return chapters.mapNotNull { ch ->
            val frac = ch.startTimeMs.toFloat() / durationMs.toFloat()
            if (frac > 0.005f && frac < 0.995f) frac else null
        }.distinct()
    }

    fun findActiveCueIndex(cues: List<TranscriptCue>, positionMs: Long): Int {
        if (cues.isEmpty()) return -1
        val safePos = positionMs.coerceAtLeast(0L)
        val exact = cues.indexOfFirst { cue ->
            safePos >= cue.startTimeMs && safePos < cue.endTimeMs
        }
        if (exact >= 0) return exact
        return cues.indexOfLast { it.startTimeMs <= safePos }
    }

    fun filterTranscriptCues(cues: List<TranscriptCue>, query: String): List<TranscriptCue> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return cues
        return cues.filter { cue ->
            cue.text.contains(trimmed, ignoreCase = true) ||
                (cue.speaker?.contains(trimmed, ignoreCase = true) == true)
        }
    }

    fun <T> paginate(items: List<T>, page: Int, pageSize: Int): List<T> {
        if (items.isEmpty()) return emptyList()
        if (page < 0 || pageSize <= 0 || pageSize == Int.MAX_VALUE) return items
        val from = (page.toLong() * pageSize.toLong()).coerceAtMost(items.size.toLong()).toInt()
        val to = (from.toLong() + pageSize.toLong()).coerceAtMost(items.size.toLong()).toInt()
        return if (from >= to) emptyList() else items.subList(from, to)
    }
}

enum class EpisodeFilterOption(val label: String) {
    ALL("ALL"),
    UNPLAYED("UNPLAYED"),
    DOWNLOADED("DOWNLOADED")
}

object LibraryAndShowFilterHelper {
    fun filterEpisodes(
        episodes: List<Episode>,
        query: String,
        filter: EpisodeFilterOption = EpisodeFilterOption.ALL
    ): List<Episode> {
        val trimmed = query.trim()
        return episodes.filter { ep ->
            val matchesFilter = when (filter) {
                EpisodeFilterOption.ALL -> true
                EpisodeFilterOption.UNPLAYED -> !ep.isPlayed
                EpisodeFilterOption.DOWNLOADED -> ep.downloadStatus == DownloadStatus.DOWNLOADED
            }
            if (!matchesFilter) return@filter false
            if (trimmed.isBlank()) return@filter true
            ep.title.contains(trimmed, ignoreCase = true) ||
                ep.podcastTitle.contains(trimmed, ignoreCase = true) ||
                ep.description.contains(trimmed, ignoreCase = true)
        }
    }

    fun filterPodcasts(
        podcasts: List<Podcast>,
        query: String,
        filter: EpisodeFilterOption = EpisodeFilterOption.ALL,
        downloadedPodcastIds: Set<String> = emptySet(),
        unplayedPodcastIds: Set<String>? = null
    ): List<Podcast> {
        val trimmed = query.trim()
        return podcasts.filter { show ->
            val matchesFilter = when (filter) {
                EpisodeFilterOption.ALL -> true
                EpisodeFilterOption.DOWNLOADED -> show.id in downloadedPodcastIds
                EpisodeFilterOption.UNPLAYED -> unplayedPodcastIds == null || show.id in unplayedPodcastIds
            }
            if (!matchesFilter) return@filter false
            if (trimmed.isBlank()) return@filter true
            show.title.contains(trimmed, ignoreCase = true) ||
                show.author.contains(trimmed, ignoreCase = true) ||
                show.genre.contains(trimmed, ignoreCase = true) ||
                show.description.contains(trimmed, ignoreCase = true)
        }
    }

    fun filterPlaylists(
        playlists: List<PlaylistWithEpisodes>,
        query: String,
        filter: EpisodeFilterOption = EpisodeFilterOption.ALL
    ): List<PlaylistWithEpisodes> {
        val trimmed = query.trim()
        return playlists.filter { pwe ->
            val matchesFilter = when (filter) {
                EpisodeFilterOption.ALL -> true
                EpisodeFilterOption.UNPLAYED -> pwe.episodes.any { !it.isPlayed }
                EpisodeFilterOption.DOWNLOADED -> pwe.episodes.any { it.downloadStatus == DownloadStatus.DOWNLOADED }
            }
            if (!matchesFilter) return@filter false
            if (trimmed.isBlank()) return@filter true
            pwe.playlist.name.contains(trimmed, ignoreCase = true) ||
                pwe.playlist.description.contains(trimmed, ignoreCase = true) ||
                pwe.episodes.any {
                    it.title.contains(trimmed, ignoreCase = true) ||
                        it.podcastTitle.contains(trimmed, ignoreCase = true)
                }
        }
    }
}

enum class DetectedInputUrlKind(
    val bannerTitle: String,
    val actionLabel: String
) {
    NONE("", ""),
    YOUTUBE_VIDEO("YOUTUBE VIDEO DETECTED", "OPEN AUDIO →"),
    YOUTUBE_COLLECTION("YOUTUBE PLAYLIST / CHANNEL DETECTED", "IMPORT AUDIO →"),
    GENERIC_SOURCE("SOURCE URL DETECTED", "TUNE IN →")
}

object UrlBannerClassifier {
    fun classify(rawUrl: String?): DetectedInputUrlKind {
        val candidate = YouTubeAudioResolver.extractFirstUrl(rawUrl)
        if (!candidate.startsWith("http://", ignoreCase = true) &&
            !candidate.startsWith("https://", ignoreCase = true)
        ) {
            return DetectedInputUrlKind.NONE
        }
        return when {
            YouTubeAudioResolver.isYouTubeWatchUrl(candidate) -> DetectedInputUrlKind.YOUTUBE_VIDEO
            YouTubeAudioResolver.isYouTubeCollectionUrl(candidate) -> DetectedInputUrlKind.YOUTUBE_COLLECTION
            else -> DetectedInputUrlKind.GENERIC_SOURCE
        }
    }
}

object ShareHelper {
    private fun isHttpUrl(url: String?): Boolean =
        !url.isNullOrBlank() && (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true))

    fun resolvePodcastShareUrl(podcast: Podcast?): String? {
        if (podcast == null) return null
        val feed = podcast.feedUrl.trim()
        val site = podcast.websiteUrl.trim()
        if (feed.startsWith("youtube://playlist/", ignoreCase = true)) {
            val playlistId = feed.substringAfter("youtube://playlist/").trim()
            if (playlistId.isNotBlank()) return "https://www.youtube.com/playlist?list=$playlistId"
        }
        if (YouTubeAudioResolver.isYouTubeCollectionUrl(site)) return site
        if (feed.equals("youtube://singles", ignoreCase = true) || feed.startsWith("local://", ignoreCase = true)) {
            return site.takeIf(::isHttpUrl)
        }
        if (isHttpUrl(site) && feed.startsWith("https://www.youtube.com/feeds/", ignoreCase = true)) {
            return site
        }
        return feed.takeIf(::isHttpUrl) ?: site.takeIf(::isHttpUrl)
    }

    fun resolveEpisodeShareUrl(episode: Episode, podcast: Podcast? = null): String? {
        val videoId = YouTubeAudioResolver.extractVideoId(episode.audioUrl)
            ?: YouTubeAudioResolver.extractVideoId(episode.linkUrl)
        if (!videoId.isNullOrBlank()) {
            return YouTubeAudioResolver.canonicalWatchUrl(videoId)
        }
        return episode.linkUrl?.trim()?.takeIf(::isHttpUrl)
            ?: episode.audioUrl.trim().takeIf(::isHttpUrl)
            ?: resolvePodcastShareUrl(podcast)
    }

    fun buildPodcastShareText(podcast: Podcast): String {
        val header = listOf(podcast.title, podcast.author).filter { it.isNotBlank() }.joinToString(" — ")
        val url = resolvePodcastShareUrl(podcast)
        return if (url != null) "$header\n$url" else header
    }

    fun buildEpisodeShareText(episode: Episode, podcast: Podcast? = null): String {
        val header = listOf(episode.title, episode.podcastTitle).filter { it.isNotBlank() }.joinToString(" — ")
        val url = resolveEpisodeShareUrl(episode, podcast)
        return if (url != null) "$header\n$url" else header
    }
}

data class HttpRangeDecision(
    val startByteOffset: Long,
    val appendToPartFile: Boolean,
    val totalBytes: Long
)

object DownloadResumeHelper {
    private val CONTENT_RANGE_TOTAL_REGEX = Regex("""bytes\s+(?:\d+-\d+|\*)/(\d+)""", RegexOption.IGNORE_CASE)
    private val CONTENT_RANGE_START_REGEX = Regex("""bytes\s+(\d+)-\d+/(?:\d+|\*)""", RegexOption.IGNORE_CASE)

    fun buildRangeHeaderValue(existingPartBytes: Long): String? =
        if (existingPartBytes > 0L) "bytes=$existingPartBytes-" else null

    fun parseContentRangeTotalBytes(contentRangeHeader: String?): Long? {
        if (contentRangeHeader.isNullOrBlank()) return null
        return CONTENT_RANGE_TOTAL_REGEX.find(contentRangeHeader.trim())
            ?.groupValues?.getOrNull(1)
            ?.toLongOrNull()
            ?.takeIf { it > 0L }
    }

    fun parseContentRangeStartByte(contentRangeHeader: String?): Long? {
        if (contentRangeHeader.isNullOrBlank()) return null
        return CONTENT_RANGE_START_REGEX.find(contentRangeHeader.trim())
            ?.groupValues?.getOrNull(1)
            ?.toLongOrNull()
            ?.takeIf { it >= 0L }
    }

    fun resolveHttpResponse(
        responseCode: Int,
        requestedOffset: Long,
        contentLength: Long,
        contentRangeHeader: String?
    ): HttpRangeDecision {
        val safeContentLength = contentLength.coerceAtLeast(0L)
        if (responseCode == 206 && requestedOffset > 0L) {
            val serverStart = parseContentRangeStartByte(contentRangeHeader)
            if (serverStart == null || serverStart == requestedOffset) {
                val total = parseContentRangeTotalBytes(contentRangeHeader)
                    ?: if (safeContentLength > 0L) requestedOffset + safeContentLength else 0L
                return HttpRangeDecision(
                    startByteOffset = requestedOffset,
                    appendToPartFile = true,
                    totalBytes = total
                )
            }
        }
        val total = parseContentRangeTotalBytes(contentRangeHeader) ?: safeContentLength
        return HttpRangeDecision(
            startByteOffset = 0L,
            appendToPartFile = false,
            totalBytes = total
        )
    }

    fun computeProgress(downloadedBytes: Long, totalBytes: Long): Float {
        if (totalBytes <= 0L) return if (downloadedBytes > 0L) 0.5f else 0f
        return (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
    }

    fun guessAudioExtension(url: String, mimeType: String): String = when {
        mimeType.contains("mp4", true) || mimeType.contains("m4a", true) || url.contains(".m4a", true) -> "m4a"
        mimeType.contains("ogg", true) || url.contains(".ogg", true) -> "ogg"
        mimeType.contains("opus", true) || url.contains(".opus", true) -> "opus"
        mimeType.contains("aac", true) || url.contains(".aac", true) -> "aac"
        mimeType.contains("wav", true) || url.contains(".wav", true) -> "wav"
        else -> "mp3"
    }

    fun collectOrphanPartFiles(
        episodesRoot: java.io.File,
        activeEpisodeIds: Set<String>
    ): List<java.io.File> {
        if (!episodesRoot.exists() || !episodesRoot.isDirectory) return emptyList()
        return episodesRoot.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".part", ignoreCase = true) }
            .filter { file ->
                val epId = file.name.substringBefore('.')
                epId.isBlank() || epId !in activeEpisodeIds
            }
            .toList()
    }
}

