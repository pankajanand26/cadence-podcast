package com.cadence.podcast

import com.cadence.podcast.data.domain.DiscoverPodcastStats
import com.cadence.podcast.data.domain.DiscoverSortHelper
import com.cadence.podcast.data.domain.DiscoverSortOption
import com.cadence.podcast.data.model.DiscoveredPodcast
import com.cadence.podcast.data.model.PlaybackEvent
import com.cadence.podcast.data.model.Podcast
import com.cadence.podcast.data.model.SourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverSortHelperTest {

    private val showA = DiscoveredPodcast(
        title = "Zeta Tech",
        author = "Host Z",
        feedUrl = "apple://id/101",
        artworkUrl = "",
        sourceType = SourceType.APPLE_PODCASTS,
        externalId = "101",
        rank = 3,
        episodeCount = null
    )
    private val showB = DiscoveredPodcast(
        title = "Alpha Design",
        author = "Host A",
        feedUrl = "https://feeds.example.com/alpha",
        artworkUrl = "",
        sourceType = SourceType.CURATED_RSS,
        rank = 1,
        episodeCount = 240
    )
    private val showC = DiscoveredPodcast(
        title = "Mid History",
        author = "Host M",
        feedUrl = "https://feeds.example.com/mid",
        artworkUrl = "",
        sourceType = SourceType.FYYD,
        rank = 2,
        episodeCount = 80
    )

    private val subscribed = listOf(
        Podcast(
            id = "p-zeta",
            title = "Zeta Tech",
            author = "Host Z",
            description = "",
            feedUrl = "https://real.example.com/zeta.xml",
            artworkUrl = "",
            externalId = "101",
            isSubscribed = true
        ),
        Podcast(
            id = "p-mid",
            title = "Mid History",
            author = "Host M",
            description = "",
            feedUrl = "https://feeds.example.com/mid",
            artworkUrl = "",
            isSubscribed = true
        )
    )

    private val events = listOf(
        PlaybackEvent("1", "e1", "p-zeta", "Zeta Tech", durationListenedMs = 45 * 60_000L, completed = true, timestampMs = 1_000L),
        PlaybackEvent("2", "e2", "p-zeta", "Zeta Tech", durationListenedMs = 15 * 60_000L, completed = true, timestampMs = 2_000L),
        PlaybackEvent("3", "e3", "p-mid", "Mid History", durationListenedMs = 90 * 60_000L, completed = false, timestampMs = 3_000L)
    )

    private val localEpisodeCounts = mapOf("p-zeta" to 310)

    @Test
    fun buildStatsMapMergesSubscriptionsEventsAndEpisodeCountFallbacks() {
        val map = DiscoverSortHelper.buildStatsMap(
            shows = listOf(showA, showB, showC),
            subscribedPodcasts = subscribed,
            playbackEvents = events,
            episodeCountsByPodcastId = localEpisodeCounts
        )

        val statsA = map[DiscoverSortHelper.statsKey(showA)]!!
        assertTrue(statsA.isSubscribed)
        assertEquals(3, statsA.rank)
        assertEquals(310, statsA.episodeCount) // falls back to local DB count for Apple chart item
        assertEquals(60 * 60_000L, statsA.listenedMs)
        assertEquals(2, statsA.playCount)
        assertEquals(2, statsA.completedCount)
        assertTrue(statsA.hasListeningHistory)

        val statsB = map[DiscoverSortHelper.statsKey(showB)]!!
        assertFalse(statsB.isSubscribed)
        assertEquals(240, statsB.episodeCount)
        assertEquals(0L, statsB.listenedMs)
        assertFalse(statsB.hasListeningHistory)

        val statsC = map[DiscoverSortHelper.statsKey(showC)]!!
        assertTrue(statsC.isSubscribed)
        assertEquals(80, statsC.episodeCount) // prefers directory episodeCount when present
        assertEquals(90 * 60_000L, statsC.listenedMs)
        assertEquals(1, statsC.playCount)
        assertEquals(0, statsC.completedCount)
    }

    @Test
    fun sortsByRankTimePlaysCompletedEpisodesSubscribedAndTitle() {
        val shows = listOf(showA, showB, showC)
        val map = DiscoverSortHelper.buildStatsMap(shows, subscribed, events, localEpisodeCounts)

        assertEquals(
            listOf("Alpha Design", "Mid History", "Zeta Tech"),
            DiscoverSortHelper.sort(shows, DiscoverSortOption.DEFAULT, map).map { it.title }
        )
        assertEquals(
            listOf("Mid History", "Zeta Tech", "Alpha Design"),
            DiscoverSortHelper.sort(shows, DiscoverSortOption.MOST_LISTENED, map).map { it.title }
        )
        assertEquals(
            listOf("Zeta Tech", "Mid History", "Alpha Design"),
            DiscoverSortHelper.sort(shows, DiscoverSortOption.MOST_PLAYED, map).map { it.title }
        )
        assertEquals(
            listOf("Zeta Tech", "Mid History", "Alpha Design"),
            DiscoverSortHelper.sort(shows, DiscoverSortOption.MOST_COMPLETED, map).map { it.title }
        )
        assertEquals(
            listOf("Zeta Tech", "Alpha Design", "Mid History"),
            DiscoverSortHelper.sort(shows, DiscoverSortOption.EPISODES, map).map { it.title }
        )
        assertEquals(
            listOf("Mid History", "Zeta Tech", "Alpha Design"),
            DiscoverSortHelper.sort(shows, DiscoverSortOption.SUBSCRIBED_FIRST, map).map { it.title }
        )
        assertEquals(
            listOf("Alpha Design", "Mid History", "Zeta Tech"),
            DiscoverSortHelper.sort(shows, DiscoverSortOption.TITLE_AZ, map).map { it.title }
        )
    }

    @Test
    fun ascendingToggleReversesOrder() {
        val shows = listOf(showA, showB, showC)
        val map = DiscoverSortHelper.buildStatsMap(shows, subscribed, events, localEpisodeCounts)

        assertEquals(
            listOf("Zeta Tech", "Mid History", "Alpha Design"),
            DiscoverSortHelper.sort(shows, DiscoverSortOption.TITLE_AZ, map, ascending = true).map { it.title }
        )
        assertEquals(
            listOf("Alpha Design", "Zeta Tech", "Mid History"),
            DiscoverSortHelper.sort(shows, DiscoverSortOption.MOST_LISTENED, map, ascending = true).map { it.title }
        )
    }

    @Test
    fun formatsCompactStatsSummaryCleanly() {
        val full = DiscoverPodcastStats(
            rank = 4,
            episodeCount = 120,
            listenedMs = 95 * 60_000L,
            playCount = 3,
            completedCount = 1,
            isSubscribed = true
        )
        assertEquals("#04 · 120 EPS · 1h 35m · 3 PLAYS · 1 DONE", DiscoverSortHelper.formatStatsSummary(full))

        val singlePlay = DiscoverPodcastStats(playCount = 1, listenedMs = 60_000L)
        assertEquals("1m · 1 PLAY", DiscoverSortHelper.formatStatsSummary(singlePlay))

        assertEquals("", DiscoverSortHelper.formatStatsSummary(DiscoverPodcastStats()))
    }
}
