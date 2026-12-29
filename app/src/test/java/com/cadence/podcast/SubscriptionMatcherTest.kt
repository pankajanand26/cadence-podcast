package com.cadence.podcast

import com.cadence.podcast.data.domain.SubscriptionMatcher
import com.cadence.podcast.data.model.DiscoveredPodcast
import com.cadence.podcast.data.model.Podcast
import com.cadence.podcast.data.model.SourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionMatcherTest {

    private fun podcast(
        id: String = "p1",
        title: String = "Acquired",
        author: String = "Ben Gilbert & David Rosenthal",
        feedUrl: String = "https://feeds.transistor.fm/acquired",
        externalId: String = "",
        subscribed: Boolean = true
    ) = Podcast(
        id = id,
        title = title,
        author = author,
        description = "",
        feedUrl = feedUrl,
        artworkUrl = "",
        externalId = externalId,
        isSubscribed = subscribed
    )

    private fun discovered(
        title: String = "Acquired",
        author: String = "Ben Gilbert & David Rosenthal",
        feedUrl: String = "https://feeds.transistor.fm/acquired",
        externalId: String = "",
        sourceType: SourceType = SourceType.APPLE_PODCASTS
    ) = DiscoveredPodcast(
        title = title,
        author = author,
        feedUrl = feedUrl,
        artworkUrl = "",
        sourceType = sourceType,
        externalId = externalId
    )

    @Test
    fun normalizesFeedUrlSchemesPortsTrailingSlashesAndFragments() {
        assertEquals(
            SubscriptionMatcher.normalizeFeedUrl("https://feeds.example.com/rss/"),
            SubscriptionMatcher.normalizeFeedUrl("http://FEEDS.EXAMPLE.COM/rss#top")
        )
        assertEquals(
            SubscriptionMatcher.normalizeFeedUrl("feed://example.com:443/podcast.xml/"),
            SubscriptionMatcher.normalizeFeedUrl("podcast://example.com:80/podcast.xml")
        )
        assertEquals("", SubscriptionMatcher.normalizeFeedUrl("   "))
    }

    @Test
    fun extractsAppleChartIdsSafely() {
        assertEquals("1050462261", SubscriptionMatcher.extractAppleChartId("apple://id/1050462261"))
        assertEquals("1050462261", SubscriptionMatcher.extractAppleChartId("APPLE://ID/1050462261?foo=bar"))
        assertNull(SubscriptionMatcher.extractAppleChartId("https://feeds.example.com/1050462261"))
        assertNull(SubscriptionMatcher.extractAppleChartId("apple://id/abc"))
    }

    @Test
    fun matchesNormalizedFeedUrls() {
        val subs = listOf(podcast(feedUrl = "https://feeds.transistor.fm/acquired"))
        val match = discovered(feedUrl = "http://feeds.transistor.fm/acquired/")
        assertTrue(SubscriptionMatcher.isSubscribed(match, subs))
    }

    @Test
    fun matchesLazyAppleChartEntryByExternalId() {
        val subs = listOf(
            podcast(
                title = "Some Renamed Feed Title",
                author = "Some Host",
                feedUrl = "https://feeds.real-host.example/rss.xml",
                externalId = "1050462261"
            )
        )
        val chartItem = discovered(
            title = "Different Title",
            author = "Different Host",
            feedUrl = "apple://id/1050462261",
            externalId = ""
        )
        val found = SubscriptionMatcher.findMatchingSubscription(chartItem, subs)
        assertNotNull(found)
        assertEquals("p1", found!!.id)
    }

    @Test
    fun matchesLazyAppleChartEntryByNormalizedTitleAndAuthorFallback() {
        val subs = listOf(
            podcast(
                title = "99% Invisible",
                author = "Roman Mars",
                feedUrl = "https://feeds.simplecast.com/BqbsxVfO",
                externalId = ""
            )
        )
        val chartItem = discovered(
            title = "99 invisible",
            author = "roman  mars",
            feedUrl = "apple://id/394775318",
            externalId = "394775318"
        )
        assertTrue(SubscriptionMatcher.isSubscribed(chartItem, subs))
    }

    @Test
    fun ignoresUnsubscribedRecords() {
        val subs = listOf(podcast(subscribed = false))
        assertFalse(SubscriptionMatcher.isSubscribed(discovered(), subs))
    }

    @Test
    fun blankAuthorFallbackMatchesOnlyWhenUnique() {
        val unique = listOf(podcast(id = "u1", title = "Syntax", author = "Wes Bos"))
        assertTrue(SubscriptionMatcher.isSubscribed(discovered(title = "Syntax", author = "", feedUrl = "apple://id/1"), unique))

        val ambiguous = listOf(
            podcast(id = "a1", title = "Daily News", author = "Network A", feedUrl = "https://a.example/rss"),
            podcast(id = "a2", title = "Daily News", author = "Network B", feedUrl = "https://b.example/rss")
        )
        assertFalse(SubscriptionMatcher.isSubscribed(discovered(title = "Daily News", author = "", feedUrl = "apple://id/2"), ambiguous))
    }

    @Test
    fun returnsFalseWhenNoSubscriptionMatches() {
        val subs = listOf(podcast(title = "Acquired", author = "Ben & David", feedUrl = "https://acquired.fm/rss"))
        val other = discovered(title = "Darknet Diaries", author = "Jack Rhysider", feedUrl = "https://podcast.darknetdiaries.com/")
        assertFalse(SubscriptionMatcher.isSubscribed(other, subs))
        assertFalse(SubscriptionMatcher.isSubscribed(other, emptyList()))
    }
}
