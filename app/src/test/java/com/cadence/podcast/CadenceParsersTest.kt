package com.cadence.podcast

import com.cadence.podcast.data.model.Podcast
import com.cadence.podcast.data.parser.ChapterAndTranscriptParser
import com.cadence.podcast.data.parser.OpmlProcessor
import com.cadence.podcast.data.parser.RssFeedParser
import com.cadence.podcast.data.parser.TimeUtils
import com.cadence.podcast.data.sources.PodcastIndexSource
import com.cadence.podcast.data.sources.UrlAndShareResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CadenceParsersTest {

    @Test
    fun parsesRss2WithPodcasting20Tags() {
        val rss = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd" xmlns:podcast="https://podcastindex.org/namespace/1.0">
              <channel>
                <title>Systems &amp; Design</title>
                <itunes:author>Alex Rivera</itunes:author>
                <description><![CDATA[<p>Weekly deep dives.</p>]]></description>
                <itunes:image href="https://example.com/art.jpg" />
                <itunes:category text="Technology" />
                <podcast:funding url="https://example.com/support">Support</podcast:funding>
                <item>
                  <title>Ep 1: Quiet Interfaces</title>
                  <guid>ep-001</guid>
                  <pubDate>Mon, 28 Dec 2026 08:00:00 +0000</pubDate>
                  <itunes:duration>45:12</itunes:duration>
                  <itunes:episode>1</itunes:episode>
                  <description>00:00 Intro\n05:30 Typography</description>
                  <enclosure url="https://cdn.example.com/ep1.mp3" length="42000000" type="audio/mpeg" />
                  <podcast:chapters url="https://cdn.example.com/ep1-chapters.json" type="application/json+chapters" />
                  <podcast:transcript url="https://cdn.example.com/ep1.vtt" type="text/vtt" />
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val parsed = RssFeedParser.parse(rss, "https://example.com/feed.xml", "rss")
        assertEquals("Systems & Design", parsed.podcast.title)
        assertEquals("Alex Rivera", parsed.podcast.author)
        assertEquals("Technology", parsed.podcast.genre)
        assertEquals("https://example.com/support", parsed.podcast.fundingUrl)
        assertEquals(1, parsed.episodes.size)

        val ep = parsed.episodes.first()
        assertEquals("Ep 1: Quiet Interfaces", ep.title)
        assertEquals(2712_000L, ep.durationMs)
        assertEquals(42000000L, ep.fileSizeBytes)
        assertEquals("https://cdn.example.com/ep1-chapters.json", ep.chaptersUrl)
        assertEquals("https://cdn.example.com/ep1.vtt", ep.transcriptUrl)
        assertEquals(1, ep.episodeNumber)
    }

    @Test
    fun parsesYouTubeAtomFeed() {
        val atom = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns:media="http://search.yahoo.com/mrss/" xmlns="http://www.w3.org/2005/Atom">
              <title>Builder Talks</title>
              <author><name>Builder Studio</name></author>
              <entry>
                <yt:videoId>abc123XYZ</yt:videoId>
                <title>Minimalism in Mobile UX</title>
                <link rel="alternate" href="https://www.youtube.com/watch?v=abc123XYZ" />
                <published>2026-12-20T12:00:00Z</published>
                <media:group>
                  <media:thumbnail url="https://i.ytimg.com/vi/abc123XYZ/hqdefault.jpg" />
                  <media:description>A focused chat on calm interfaces.</media:description>
                </media:group>
              </entry>
            </feed>
        """.trimIndent()

        val parsed = RssFeedParser.parse(atom, "https://www.youtube.com/feeds/videos.xml?channel_id=UC123", "youtube")
        assertEquals("Builder Talks", parsed.podcast.title)
        assertEquals("Builder Studio", parsed.podcast.author)
        assertEquals(1, parsed.episodes.size)
        assertEquals("https://www.youtube.com/watch?v=abc123XYZ", parsed.episodes.first().audioUrl)
        assertEquals("https://i.ytimg.com/vi/abc123XYZ/hqdefault.jpg", parsed.episodes.first().episodeArtworkUrl)
    }

    @Test
    fun parsesJsonAndDescriptionChapters() {
        val jsonChapters = """
            {
              "version": "1.2.0",
              "chapters": [
                { "startTime": 0, "title": "Opening" },
                { "startTime": 125.5, "title": "Main Topic", "url": "https://example.com" }
              ]
            }
        """.trimIndent()
        val ch1 = ChapterAndTranscriptParser.parseJsonChapters(jsonChapters)
        assertEquals(2, ch1.size)
        assertEquals(125_500L, ch1[0].endTimeMs)

        val desc = """
            Show notes:
            (0:00) Introduction
            (01:56) Key Story
            (09:50) Closing Thoughts
        """.trimIndent()
        val ch2 = ChapterAndTranscriptParser.parseChaptersFromDescription(desc)
        assertEquals(3, ch2.size)
        assertEquals(116_000L, ch2[1].startTimeMs)
        assertEquals("Key Story", ch2[1].title)
    }

    @Test
    fun parsesWebVttTranscriptWithSpeakers() {
        val vtt = """
            WEBVTT

            00:00:01.000 --> 00:00:04.500
            Host: Welcome back to Cadence.

            00:00:05.000 --> 00:00:08.000
            Guest: Glad to be here.
        """.trimIndent()
        val cues = ChapterAndTranscriptParser.parseTranscript(vtt, "text/vtt")
        assertEquals(2, cues.size)
        assertEquals("Host", cues[0].speaker)
        assertEquals("Welcome back to Cadence.", cues[0].text)
        assertEquals(1000L, cues[0].startTimeMs)
    }

    @Test
    fun opmlRoundTripPreservesFeedsAndDeduplicates() {
        val shows = listOf(
            Podcast("1", "Acquired", "Ben & David", "", "https://feeds.transistor.fm/acquired", "", "https://acquired.fm"),
            Podcast("2", "99% Invisible", "Roman Mars", "", "https://feeds.simplecast.com/BqbsxVfO", "", "https://99percentinvisible.org")
        )
        val xml = OpmlProcessor.export(shows)
        assertTrue(xml.contains("<opml version=\"2.0\">"))
        val imported = OpmlProcessor.parse(xml)
        assertEquals(2, imported.size)
        assertEquals("99% Invisible", imported[0].title)
        assertEquals("https://feeds.transistor.fm/acquired", imported[1].feedUrl)
    }

    @Test
    fun resolvesSchemesAppleIdsYouTubeAndHtmlLinks() {
        assertEquals("https://example.com/rss", UrlAndShareResolver.normalizeScheme("feed://example.com/rss"))
        assertEquals("https://example.com/rss", UrlAndShareResolver.normalizeScheme("podcast://example.com/rss"))
        assertEquals("1253186678", UrlAndShareResolver.extractAppleId("https://podcasts.apple.com/us/podcast/syntax/id1253186678"))
        assertEquals(
            "https://www.youtube.com/feeds/videos.xml?channel_id=UC29ju8bIPH5as8OGnQzwJyA",
            UrlAndShareResolver.extractYouTubeRssUrl("https://www.youtube.com/channel/UC29ju8bIPH5as8OGnQzwJyA")
        )
        val discovered = UrlAndShareResolver.discoverFeedFromHtml(
            """<html><head><link rel="alternate" type="application/rss+xml" href="/feed/podcast/" /></head></html>""",
            "https://lexfridman.com/podcast/"
        )
        assertNotNull(discovered)
        assertEquals("https://lexfridman.com/feed/podcast/", discovered!!.feedUrl)
    }

    @Test
    fun computesPodcastIndexSha1AuthHeader() {
        val hash = PodcastIndexSource.computeAuthHash("ABC", "SECRET", "1700000000")
        assertEquals(40, hash.length)
        assertTrue(hash.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun formatsDurationsAndStripsHtml() {
        assertEquals(3665_000L, TimeUtils.parseDurationMs("1:01:05"))
        assertEquals("1:01:05", TimeUtils.formatDuration(3665_000L))
        assertEquals("1h 1m", TimeUtils.formatCompactDuration(3665_000L))
        assertEquals("Hello & world\n\nNext", TimeUtils.htmlToPlainText("<p>Hello &amp; <b>world</b></p><p>Next</p>"))
    }
}
