package com.cadence.podcast

import com.cadence.podcast.data.model.Episode
import com.cadence.podcast.data.model.Playlist
import com.cadence.podcast.data.model.PlaylistWithEpisodes
import com.cadence.podcast.data.model.SUPPORTED_REGIONS
import com.cadence.podcast.data.model.SourceConfig
import com.cadence.podcast.data.model.SourceType
import com.cadence.podcast.data.sources.CuratedCatalog
import com.cadence.podcast.ui.theme.posterSpecFor
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsAndCatalogTest {

    private fun episode(
        id: String = "e1",
        durationMs: Long = 3_600_000L,
        positionMs: Long = 0L,
        isPlayed: Boolean = false,
        podcastArt: String = "https://img.example/show.jpg",
        epArt: String? = null
    ) = Episode(
        id = id,
        podcastId = "p1",
        podcastTitle = "Show",
        podcastArtworkUrl = podcastArt,
        guid = id,
        title = "Ep $id",
        description = "",
        audioUrl = "https://cdn.example/$id.mp3",
        publishedAtMs = 1_000L,
        durationMs = durationMs,
        positionMs = positionMs,
        isPlayed = isPlayed,
        episodeArtworkUrl = epArt
    )

    @Test
    fun episodeComputedPropertiesBehaveCorrectly() {
        val ep = episode(positionMs = 900_000L, durationMs = 3_600_000L, epArt = "https://img.example/ep.jpg")
        assertEquals("https://img.example/ep.jpg", ep.displayArtwork)
        assertEquals(0.25f, ep.progressFraction, 0.001f)
        assertEquals(2_700_000L, ep.remainingMs)
        assertTrue(ep.isInProgress)

        val blankEpArt = episode(epArt = "  ")
        assertEquals("https://img.example/show.jpg", blankEpArt.displayArtwork)
        assertFalse(blankEpArt.isInProgress)

        val zeroDur = episode(durationMs = 0L, positionMs = 500_000L)
        assertEquals(0f, zeroDur.progressFraction, 0.001f)
        assertEquals(0L, zeroDur.remainingMs)

        val played = episode(positionMs = 200_000L, isPlayed = true)
        assertFalse(played.isInProgress)
    }

    @Test
    fun playlistWithEpisodesComputesTotalsSafely() {
        val pwe = PlaylistWithEpisodes(
            playlist = Playlist("pl1", "Commute"),
            episodes = listOf(episode("1", durationMs = 600_000L), episode("2", durationMs = -10L), episode("3", durationMs = 900_000L))
        )
        assertEquals(3, pwe.episodeCount)
        assertEquals(1_500_000L, pwe.totalDurationMs)
    }

    @Test
    fun sourceConfigsValidateCredentialsAcrossAll13Sources() {
        assertEquals(13, SourceType.entries.size)

        val piEmpty = SourceConfig(SourceType.PODCAST_INDEX, enabled = true)
        assertFalse(piEmpty.isConfigured)
        assertEquals("Needs setup", piEmpty.statusLabel)
        val piReady = SourceConfig(SourceType.PODCAST_INDEX, enabled = true, apiKey = "k", apiSecret = "s")
        assertTrue(piReady.isConfigured)
        assertEquals("Active", piReady.statusLabel)

        val lnOff = SourceConfig(SourceType.LISTEN_NOTES, enabled = false)
        assertEquals("Key needed", lnOff.statusLabel)
        assertTrue(SourceConfig(SourceType.LISTEN_NOTES, enabled = true, apiKey = "key").isConfigured)

        assertFalse(SourceConfig(SourceType.TADDY, enabled = true, apiKey = "k").isConfigured)
        assertTrue(SourceConfig(SourceType.TADDY, enabled = true, apiKey = "k", userId = "u").isConfigured)

        assertFalse(SourceConfig(SourceType.GPODDER_SYNC, enabled = true, serverUrl = "https://gpodder.net", userId = "u").isConfigured)
        assertTrue(SourceConfig(SourceType.GPODDER_SYNC, enabled = true, serverUrl = "https://gpodder.net", userId = "u", apiSecret = "p").isConfigured)

        val appleOff = SourceConfig(SourceType.APPLE_PODCASTS, enabled = false)
        assertTrue(appleOff.isConfigured)
        assertEquals("Disabled", appleOff.statusLabel)
    }

    @Test
    fun curatedCatalogHasUniqueHttpsFeedsAndWorkingSearch() = runTest {
        val all = CuratedCatalog.allPodcasts
        assertTrue(all.size >= 10)
        assertTrue(all.all { it.feedUrl.startsWith("https://") })
        assertEquals(all.size, all.map { it.feedUrl.lowercase() }.distinct().size)
        assertTrue(CuratedCatalog.starterPacks.isNotEmpty())
        assertTrue(CuratedCatalog.categories.contains("All"))

        val cfg = SourceConfig(SourceType.CURATED_RSS, enabled = true)
        val security = CuratedCatalog.search("darknet", cfg, "in", 10)
        assertEquals(1, security.size)
        assertEquals("Darknet Diaries", security.first().title)

        val limited = CuratedCatalog.topCharts(cfg, "us", 5)
        assertEquals(5, limited.size)
    }

    @Test
    fun supportedRegionsAndPosterSpecsAreDeterministicAndBounded() {
        assertTrue(SUPPORTED_REGIONS.any { it.code == "in" })
        assertEquals(SUPPORTED_REGIONS.size, SUPPORTED_REGIONS.map { it.code }.distinct().size)

        val spec1 = posterSpecFor("Cadence Radio")
        val spec2 = posterSpecFor("Cadence Radio")
        assertEquals(spec1, spec2)
        assertTrue(spec1.patternIndex in 0..5)
    }

    @Test
    fun autoDownloadPolicyRespectsShowOptOutAndWifiOnly() {
        val evaluator = com.cadence.podcast.data.domain.AutoDownloadPolicyEvaluator
        val wifiOnly = com.cadence.podcast.data.model.AutoDownloadPolicy.WIFI_ONLY
        val always = com.cadence.podcast.data.model.AutoDownloadPolicy.ALWAYS
        val off = com.cadence.podcast.data.model.AutoDownloadPolicy.OFF

        assertFalse(evaluator.shouldAutoDownload(triggerAutoDownload = false, showAutoDownloadEnabled = true, policy = always, isUnmeteredNetwork = true))
        assertFalse(evaluator.shouldAutoDownload(triggerAutoDownload = true, showAutoDownloadEnabled = false, policy = always, isUnmeteredNetwork = true))
        assertFalse(evaluator.shouldAutoDownload(triggerAutoDownload = true, showAutoDownloadEnabled = true, policy = off, isUnmeteredNetwork = true))
        assertFalse(evaluator.shouldAutoDownload(triggerAutoDownload = true, showAutoDownloadEnabled = true, policy = wifiOnly, isUnmeteredNetwork = false))
        assertTrue(evaluator.shouldAutoDownload(triggerAutoDownload = true, showAutoDownloadEnabled = true, policy = wifiOnly, isUnmeteredNetwork = true))
        assertTrue(evaluator.shouldAutoDownload(triggerAutoDownload = true, showAutoDownloadEnabled = true, policy = always, isUnmeteredNetwork = false))
    }
}
