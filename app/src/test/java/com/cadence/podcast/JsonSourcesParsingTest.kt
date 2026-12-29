package com.cadence.podcast

import com.cadence.podcast.data.model.SourceType
import com.cadence.podcast.data.sources.ApplePodcastsSource
import com.cadence.podcast.data.sources.FyydSource
import com.cadence.podcast.data.sources.ListenNotesSource
import com.cadence.podcast.data.sources.PodcastIndexSource
import com.cadence.podcast.data.sources.TaddySource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonSourcesParsingTest {

    @Test
    fun parsesAppleSearchResultsAndSkipsIncompleteEntries() {
        val json = """
            {
              "results": [
                {
                  "collectionName": "Syntax",
                  "artistName": "Wes Bos",
                  "feedUrl": "https://feed.syntax.fm/",
                  "artworkUrl600": "https://img.example/600.jpg",
                  "primaryGenreName": "Technology",
                  "collectionId": "1253186678",
                  "collectionViewUrl": "https://podcasts.apple.com/id1253186678",
                  "trackCount": 850
                },
                {
                  "collectionName": "Missing Feed URL"
                }
              ]
            }
        """.trimIndent()
        val parsed = ApplePodcastsSource.parseSearchResults(json)
        assertEquals(1, parsed.size)
        val show = parsed.first()
        assertEquals("Syntax", show.title)
        assertEquals("1253186678", show.externalId)
        assertEquals(850, show.episodeCount)
        assertEquals(SourceType.APPLE_PODCASTS, show.sourceType)
    }

    @Test
    fun parsesAppleTopChartsWithLazyUrlAndUpgradedArtwork() {
        val json = """
            {
              "feed": {
                "results": [
                  {
                    "id": "1050462261",
                    "name": "Acquired",
                    "artistName": "Ben & David",
                    "artworkUrl100": "https://is1-ssl.mzstatic.com/image/thumb/100x100bb.jpg",
                    "genres": [{ "name": "Business" }],
                    "url": "https://podcasts.apple.com/us/podcast/acquired/id1050462261"
                  }
                ]
              }
            }
        """.trimIndent()
        val charts = ApplePodcastsSource.parseChartResults(json)
        assertEquals(1, charts.size)
        assertEquals("apple://id/1050462261", charts[0].feedUrl)
        assertEquals("1050462261", charts[0].externalId)
        assertTrue(charts[0].artworkUrl.contains("600x600bb"))
        assertEquals("Business", charts[0].genre)
        assertEquals(1, charts[0].rank)
    }

    @Test
    fun parsesFyydWithCaseFallbackKeys() {
        val json = """
            {
              "data": [
                {
                  "id": "42",
                  "title": "Open Source Show",
                  "author": "Community",
                  "xmlurl": "https://example.com/fyyd.xml",
                  "thumbImageURL": "https://example.com/thumb.png",
                  "htmlURL": "https://example.com"
                }
              ]
            }
        """.trimIndent()
        val parsed = FyydSource.parseResponseJson(json)
        assertEquals(1, parsed.size)
        assertEquals("https://example.com/fyyd.xml", parsed[0].feedUrl)
        assertEquals("https://example.com/thumb.png", parsed[0].artworkUrl)
        assertEquals(SourceType.FYYD, parsed[0].sourceType)
    }

    @Test
    fun parsesPodcastIndexFeedsWithImageFallback() {
        val json = """
            {
              "feeds": [
                {
                  "id": "99",
                  "title": "Podcasting 2.0",
                  "author": "Adam Curry",
                  "url": "https://mp3s.nashownotes.com/pc20rss.xml",
                  "image": "https://example.com/pi.jpg",
                  "episodeCount": 0
                }
              ]
            }
        """.trimIndent()
        val parsed = PodcastIndexSource.parseFeedsJson(json)
        assertEquals(1, parsed.size)
        assertEquals("https://example.com/pi.jpg", parsed[0].artworkUrl)
        assertNull(parsed[0].episodeCount)
        assertEquals(SourceType.PODCAST_INDEX, parsed[0].sourceType)
    }

    @Test
    fun parsesListenNotesAndTaddyResponses() {
        val lnJson = """
            {
              "results": [
                {
                  "id": "ln1",
                  "title_original": "Darknet Diaries",
                  "publisher_original": "Jack Rhysider",
                  "rss": "https://podcast.darknetdiaries.com/",
                  "thumbnail": "https://example.com/ln.jpg",
                  "total_episodes": 155
                }
              ]
            }
        """.trimIndent()
        val ln = ListenNotesSource.parseSearchJson(lnJson)
        assertEquals(1, ln.size)
        assertEquals("Darknet Diaries", ln[0].title)
        assertEquals(155, ln[0].episodeCount)

        val taddyJson = """
            {
              "data": {
                "searchForTerm": {
                  "podcastSeries": [
                    {
                      "uuid": "td-1",
                      "name": "99% Invisible",
                      "authorName": "Roman Mars",
                      "rssUrl": "https://feeds.simplecast.com/BqbsxVfO",
                      "imageUrl": "https://example.com/taddy.jpg",
                      "totalEpisodesCount": 600
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val taddy = TaddySource.parseSearchJson(taddyJson)
        assertEquals(1, taddy.size)
        assertEquals("td-1", taddy[0].externalId)
        assertEquals(600, taddy[0].episodeCount)
    }

    @Test
    fun mergesAppleChartsWithBatchLookupDetails() {
        val chartsJson = """
            {
              "feed": {
                "results": [
                  {
                    "id": "1050462261",
                    "name": "Acquired",
                    "artistName": "Ben & David",
                    "artworkUrl100": "https://is1-ssl.mzstatic.com/100x100bb.jpg",
                    "genres": [{ "name": "Business" }]
                  }
                ]
              }
            }
        """.trimIndent()
        val lookupJson = """
            {
              "results": [
                {
                  "collectionId": "1050462261",
                  "collectionName": "Acquired",
                  "artistName": "Ben & David",
                  "feedUrl": "https://feeds.transistor.fm/acquired",
                  "artworkUrl600": "https://is1-ssl.mzstatic.com/600x600bb.jpg",
                  "primaryGenreName": "Business",
                  "trackCount": 185,
                  "releaseDate": "2026-12-20T12:00:00Z"
                }
              ]
            }
        """.trimIndent()
        val charts = ApplePodcastsSource.parseChartResults(chartsJson)
        val lookup = ApplePodcastsSource.parseSearchResults(lookupJson)
        val merged = ApplePodcastsSource.mergeChartWithLookup(charts, lookup)
        assertEquals(1, merged.size)
        assertEquals("https://feeds.transistor.fm/acquired", merged[0].feedUrl)
        assertEquals(185, merged[0].episodeCount)
        assertTrue(merged[0].latestReleaseMs > 0L)
        assertEquals(1, merged[0].rank)
    }

    @Test
    fun allJsonParsersHandleMalformedAndEmptyPayloadsGracefully() {
        val badInputs = listOf("", "{}", "{invalid json", """{"data":null}""", """{"results":null}""")
        badInputs.forEach { bad ->
            assertTrue(ApplePodcastsSource.parseSearchResults(bad).isEmpty())
            assertTrue(ApplePodcastsSource.parseChartResults(bad).isEmpty())
            assertTrue(FyydSource.parseResponseJson(bad).isEmpty())
            assertTrue(PodcastIndexSource.parseFeedsJson(bad).isEmpty())
            assertTrue(ListenNotesSource.parseSearchJson(bad).isEmpty())
            assertTrue(TaddySource.parseSearchJson(bad).isEmpty())
        }
    }
}
