package com.cadence.podcast

import com.cadence.podcast.data.domain.ListeningStatsCalculator
import com.cadence.podcast.data.model.PlaybackEvent
import com.cadence.podcast.data.model.StatsPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ListeningStatsCalculatorTest {

    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 29)
    private val nowMs = today.atTime(15, 0).atZone(zone).toInstant().toEpochMilli()

    private fun msDaysAgo(daysAgo: Long, hour: Int = 10): Long =
        today.minusDays(daysAgo).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun event(
        id: String,
        podcastId: String = "p1",
        podcastTitle: String = "Acquired",
        durationMs: Long = 600_000L,
        completed: Boolean = false,
        timestampMs: Long = nowMs - 3_600_000L
    ) = PlaybackEvent(
        id = id,
        episodeId = "ep-$id",
        podcastId = podcastId,
        podcastTitle = podcastTitle,
        durationListenedMs = durationMs,
        completed = completed,
        timestampMs = timestampMs
    )

    @Test
    fun emptyEventsReturnZeroedStatsWithExpectedBuckets() {
        val todayStats = ListeningStatsCalculator.calculate(emptyList(), StatsPeriod.TODAY, nowMs, zone)
        assertEquals(0L, todayStats.totalListenedMs)
        assertEquals(0, todayStats.playCount)
        assertEquals(0, todayStats.completedCount)
        assertEquals(0L, todayStats.averageSessionMs)
        assertEquals(0, todayStats.streakDays)
        assertEquals(1, todayStats.dailyBuckets.size)
        assertTrue(todayStats.topShows.isEmpty())

        assertEquals(7, ListeningStatsCalculator.calculate(emptyList(), StatsPeriod.DAYS_7, nowMs, zone).dailyBuckets.size)
        assertEquals(30, ListeningStatsCalculator.calculate(emptyList(), StatsPeriod.DAYS_30, nowMs, zone).dailyBuckets.size)
    }

    @Test
    fun filtersCorrectlyAcrossToday7d30dAndAll() {
        val events = listOf(
            event("t1", durationMs = 10 * 60_000L, completed = true, timestampMs = msDaysAgo(0, 9)),
            event("d3", durationMs = 20 * 60_000L, completed = false, timestampMs = msDaysAgo(3, 12)),
            event("d15", durationMs = 30 * 60_000L, completed = true, timestampMs = msDaysAgo(15, 8)),
            event("d60", durationMs = 40 * 60_000L, completed = true, timestampMs = msDaysAgo(60, 18))
        )

        val todayStats = ListeningStatsCalculator.calculate(events, StatsPeriod.TODAY, nowMs, zone)
        assertEquals(10 * 60_000L, todayStats.totalListenedMs)
        assertEquals(1, todayStats.playCount)
        assertEquals(1, todayStats.completedCount)

        val stats7 = ListeningStatsCalculator.calculate(events, StatsPeriod.DAYS_7, nowMs, zone)
        assertEquals(30 * 60_000L, stats7.totalListenedMs)
        assertEquals(2, stats7.playCount)
        assertEquals(15 * 60_000L, stats7.averageSessionMs)

        val stats30 = ListeningStatsCalculator.calculate(events, StatsPeriod.DAYS_30, nowMs, zone)
        assertEquals(60 * 60_000L, stats30.totalListenedMs)
        assertEquals(3, stats30.playCount)

        val statsAll = ListeningStatsCalculator.calculate(events, StatsPeriod.ALL, nowMs, zone)
        assertEquals(100 * 60_000L, statsAll.totalListenedMs)
        assertEquals(4, statsAll.playCount)
        assertEquals(3, statsAll.completedCount)
        assertEquals(25 * 60_000L, statsAll.averageSessionMs)
    }

    @Test
    fun excludesFutureEventsFromBoundedPeriods() {
        val future = nowMs + 86_400_000L
        val events = listOf(event("f1", durationMs = 600_000L, timestampMs = future))
        assertEquals(0, ListeningStatsCalculator.calculate(events, StatsPeriod.TODAY, nowMs, zone).playCount)
        assertEquals(0, ListeningStatsCalculator.calculate(events, StatsPeriod.DAYS_7, nowMs, zone).playCount)
        assertEquals(1, ListeningStatsCalculator.calculate(events, StatsPeriod.ALL, nowMs, zone).playCount)
    }

    @Test
    fun computesConsecutiveDayStreaksAccurately() {
        val consecutive = listOf(
            event("a", timestampMs = msDaysAgo(0, 8)),
            event("b", timestampMs = msDaysAgo(0, 12)), // duplicate day counts once
            event("c", timestampMs = msDaysAgo(1, 9)),
            event("d", timestampMs = msDaysAgo(2, 19)),
            event("e", timestampMs = msDaysAgo(4, 10)) // gap at day 3
        )
        assertEquals(3, ListeningStatsCalculator.computeStreakDays(consecutive, today, zone))

        val yesterdayActive = listOf(
            event("y1", timestampMs = msDaysAgo(1, 9)),
            event("y2", timestampMs = msDaysAgo(2, 9))
        )
        assertEquals(2, ListeningStatsCalculator.computeStreakDays(yesterdayActive, today, zone))

        val broken = listOf(event("old", timestampMs = msDaysAgo(2, 9)))
        assertEquals(0, ListeningStatsCalculator.computeStreakDays(broken, today, zone))
    }

    @Test
    fun ranksTopShowsAndComputesShares() {
        val events = listOf(
            event("1", podcastId = "p1", podcastTitle = "Acquired", durationMs = 45 * 60_000L, completed = true),
            event("2", podcastId = "p2", podcastTitle = "Syntax", durationMs = 15 * 60_000L, completed = false),
            event("3", podcastId = "p1", podcastTitle = "Acquired", durationMs = 30 * 60_000L, completed = false)
        )
        val stats = ListeningStatsCalculator.calculate(events, StatsPeriod.DAYS_7, nowMs, zone)
        assertEquals(2, stats.topShows.size)
        assertEquals("Acquired", stats.topShows[0].podcastTitle)
        assertEquals(75 * 60_000L, stats.topShows[0].totalDurationMs)
        assertEquals(2, stats.topShows[0].playCount)
        assertEquals(1, stats.topShows[0].completedCount)
        assertEquals(75f / 90f, stats.topShows[0].shareFraction, 0.001f)
        assertEquals("Syntax", stats.topShows[1].podcastTitle)
        assertEquals(15f / 90f, stats.topShows[1].shareFraction, 0.001f)
    }

    @Test
    fun clampsNegativeAndZeroDurationNoiseEvents() {
        val events = listOf(
            event("neg", durationMs = -5000L, completed = false),
            event("zero", durationMs = 0L, completed = false),
            event("doneOnly", durationMs = 0L, completed = true)
        )
        val stats = ListeningStatsCalculator.calculate(events, StatsPeriod.ALL, nowMs, zone)
        assertEquals(1, stats.playCount)
        assertEquals(0L, stats.totalListenedMs)
        assertEquals(1, stats.completedCount)
    }

    @Test
    fun formatsReadableDurations() {
        assertEquals("0s", ListeningStatsCalculator.formatDurationReadable(-100L))
        assertEquals("42s", ListeningStatsCalculator.formatDurationReadable(42_000L))
        assertEquals("14m", ListeningStatsCalculator.formatDurationReadable(14 * 60_000L))
        assertEquals("2h 5m", ListeningStatsCalculator.formatDurationReadable(125 * 60_000L))
    }
}
