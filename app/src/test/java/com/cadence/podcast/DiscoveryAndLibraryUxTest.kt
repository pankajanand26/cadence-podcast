package com.cadence.podcast

import com.cadence.podcast.data.domain.DetectedInputUrlKind
import com.cadence.podcast.data.domain.EpisodeFilterOption
import com.cadence.podcast.data.domain.LibraryAndShowFilterHelper
import com.cadence.podcast.data.domain.ShareHelper
import com.cadence.podcast.data.domain.UrlBannerClassifier
import com.cadence.podcast.data.model.DownloadStatus
import com.cadence.podcast.data.model.Episode
import com.cadence.podcast.data.model.Playlist
import com.cadence.podcast.data.model.PlaylistWithEpisodes
import com.cadence.podcast.data.model.Podcast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryAndLibraryUxTest {

    private fun sampleEpisode(
        id: String,
        podcastId: String = "show1",
        podcastTitle: String = "Tech Daily",
        title: String = "Episode $id",
        description: String = "Notes for $id",
        audioUrl: String = "https://cdn.example.com/$id.mp3",
        linkUrl: String? = "https://example.com/episodes/$id",
        isPlayed: Boolean = false,
        downloadStatus: DownloadStatus = DownloadStatus.NONE
    ) = Episode(
        id = id,
        podcastId = podcastId,
        podcastTitle = podcastTitle,
        podcastArtworkUrl = "",
        guid = id,
        title = title,
        description = description,
        audioUrl = audioUrl,
        publishedAtMs = 1_700_000_000_000L,
        durationMs = 1_800_000L,
        isPlayed = isPlayed,
        downloadStatus = downloadStatus,
        linkUrl = linkUrl
    )

    @Test
    fun filterEpisodesHandlesLargeFeedsWithTextAndStatusFilters() {
        val episodes = (1..250).map { i ->
            sampleEpisode(
                id = "ep$i",
                title = if (i == 210) "Deep Dive into Kotlin Coroutines" else "Weekly Show #$i",
                isPlayed = i % 2 == 0,
                downloadStatus = if (i % 5 == 0) DownloadStatus.DOWNLOADED else DownloadStatus.NONE
            )
        }

        assertEquals(250, LibraryAndShowFilterHelper.filterEpisodes(episodes, "", EpisodeFilterOption.ALL).size)
        assertEquals(125, LibraryAndShowFilterHelper.filterEpisodes(episodes, "", EpisodeFilterOption.UNPLAYED).size)
        assertEquals(50, LibraryAndShowFilterHelper.filterEpisodes(episodes, "", EpisodeFilterOption.DOWNLOADED).size)

        val downloadedAndQuery = LibraryAndShowFilterHelper.filterEpisodes(
            episodes = episodes,
            query = "coroutines",
            filter = EpisodeFilterOption.DOWNLOADED
        )
        assertEquals(listOf("ep210"), downloadedAndQuery.map { it.id })

        val unplayedAndQuery = LibraryAndShowFilterHelper.filterEpisodes(
            episodes = episodes,
            query = "coroutines",
            filter = EpisodeFilterOption.UNPLAYED
        )
        assertTrue(unplayedAndQuery.isEmpty()) // ep210 is even -> played
    }

    @Test
    fun filterPodcastsAndPlaylistsRespectQueryAndStatus() {
        val p1 = Podcast("p1", "Acquired", "Ben & David", "Company histories", "https://acquired.fm/feed", "", genre = "Business", isSubscribed = true)
        val p2 = Podcast("p2", "Hard Fork", "NYT", "AI and tech", "https://nyt.com/rss", "", genre = "Tech", isSubscribed = true)

        val filteredByQuery = LibraryAndShowFilterHelper.filterPodcasts(listOf(p1, p2), "ai")
        assertEquals(listOf("p2"), filteredByQuery.map { it.id })

        val filteredByDownloaded = LibraryAndShowFilterHelper.filterPodcasts(
            podcasts = listOf(p1, p2),
            query = "",
            filter = EpisodeFilterOption.DOWNLOADED,
            downloadedPodcastIds = setOf("p1")
        )
        assertEquals(listOf("p1"), filteredByDownloaded.map { it.id })

        val pl1 = PlaylistWithEpisodes(
            playlist = Playlist("pl1", "Commute Mix", "Morning drives"),
            episodes = listOf(sampleEpisode("e1", title = "Quantum Chips", isPlayed = false, downloadStatus = DownloadStatus.DOWNLOADED))
        )
        val pl2 = PlaylistWithEpisodes(
            playlist = Playlist("pl2", "Archive", "Old eps"),
            episodes = listOf(sampleEpisode("e2", title = "Retro", isPlayed = true, downloadStatus = DownloadStatus.NONE))
        )

        assertEquals(listOf("pl1"), LibraryAndShowFilterHelper.filterPlaylists(listOf(pl1, pl2), "quantum").map { it.playlist.id })
        assertEquals(listOf("pl1"), LibraryAndShowFilterHelper.filterPlaylists(listOf(pl1, pl2), "", EpisodeFilterOption.DOWNLOADED).map { it.playlist.id })
        assertEquals(listOf("pl1"), LibraryAndShowFilterHelper.filterPlaylists(listOf(pl1, pl2), "", EpisodeFilterOption.UNPLAYED).map { it.playlist.id })
    }

    @Test
    fun urlBannerClassifierDistinguishesYouTubeVideosCollectionsAndFeeds() {
        assertEquals(DetectedInputUrlKind.NONE, UrlBannerClassifier.classify("android podcast"))
        assertEquals(
            DetectedInputUrlKind.YOUTUBE_VIDEO,
            UrlBannerClassifier.classify("https://youtu.be/bwkG8GMlc8A?si=zKocoN3RML7LTSkr")
        )
        assertEquals(
            DetectedInputUrlKind.YOUTUBE_COLLECTION,
            UrlBannerClassifier.classify("https://www.youtube.com/playlist?list=PL1234567890")
        )
        assertEquals(
            DetectedInputUrlKind.YOUTUBE_COLLECTION,
            UrlBannerClassifier.classify("https://www.youtube.com/@lexfridman")
        )
        assertEquals(
            DetectedInputUrlKind.GENERIC_SOURCE,
            UrlBannerClassifier.classify("https://feeds.simplecast.com/54nAGcIl")
        )
    }

    @Test
    fun shareHelperResolvesExternalUrlsAndOmitsInternalSchemes() {
        val rssShow = Podcast(
            id = "s1",
            title = "Syntax",
            author = "Wes & Scott",
            description = "",
            feedUrl = "https://feed.syntax.fm/rss",
            artworkUrl = "",
            websiteUrl = "https://syntax.fm"
        )
        val ep = sampleEpisode("e1", podcastId = "s1", podcastTitle = "Syntax", title = "CSS Grid", linkUrl = "https://syntax.fm/css")
        assertEquals("https://syntax.fm/css", ShareHelper.resolveEpisodeShareUrl(ep, rssShow))
        assertTrue(ShareHelper.buildEpisodeShareText(ep, rssShow).contains("https://syntax.fm/css"))
        assertEquals("https://feed.syntax.fm/rss", ShareHelper.resolvePodcastShareUrl(rssShow))

        val ytSinglesShow = Podcast(
            id = "yt_singles",
            title = "YouTube Audio",
            author = "YouTube",
            description = "",
            feedUrl = "youtube://singles",
            artworkUrl = ""
        )
        val ytEp = sampleEpisode(
            id = "yt1",
            podcastId = "yt_singles",
            podcastTitle = "YouTube Audio",
            title = "Talk",
            audioUrl = "https://youtu.be/bwkG8GMlc8A",
            linkUrl = null
        )
        assertEquals("https://www.youtube.com/watch?v=bwkG8GMlc8A", ShareHelper.resolveEpisodeShareUrl(ytEp, ytSinglesShow))
        assertNull(ShareHelper.resolvePodcastShareUrl(ytSinglesShow))

        val ytPlaylistShow = Podcast(
            id = "yt_pl",
            title = "Lecture Series",
            author = "MIT",
            description = "",
            feedUrl = "youtube://playlist/PLrAXtmErZgOdP_8GztsuKi9nrraNbKKp4",
            artworkUrl = ""
        )
        assertEquals(
            "https://www.youtube.com/playlist?list=PLrAXtmErZgOdP_8GztsuKi9nrraNbKKp4",
            ShareHelper.resolvePodcastShareUrl(ytPlaylistShow)
        )

        val localEp = sampleEpisode("loc1", title = "Voice Memo", audioUrl = "local://audio/123", linkUrl = null)
        assertNull(ShareHelper.resolveEpisodeShareUrl(localEp, null))
        assertEquals("Voice Memo — Tech Daily", ShareHelper.buildEpisodeShareText(localEp, null))
    }
}
