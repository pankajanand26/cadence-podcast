package com.cadence.podcast

import com.cadence.podcast.data.sources.AudioStreamCandidate
import com.cadence.podcast.data.sources.UrlAndShareResolver
import com.cadence.podcast.data.sources.VideoFallbackCandidate
import com.cadence.podcast.data.sources.YouTubeAudioResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeAudioResolverTest {

    @Test
    fun extractsVideoIdFromAllCommonYouTubeVideoUrls() {
        assertEquals("dQw4w9WgXcQ", YouTubeAudioResolver.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeAudioResolver.extractVideoId("https://m.youtube.com/watch?v=dQw4w9WgXcQ&t=120s"))
        assertEquals("dQw4w9WgXcQ", YouTubeAudioResolver.extractVideoId("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RD123"))
        assertEquals("dQw4w9WgXcQ", YouTubeAudioResolver.extractVideoId("https://youtu.be/dQw4w9WgXcQ?si=abcdef"))
        assertEquals("bwkG8GMlc8A", YouTubeAudioResolver.extractVideoId("https://youtu.be/bwkG8GMlc8A?si=zKocoN3RML7LTSkr"))
        assertEquals("dQw4w9WgXcQ", YouTubeAudioResolver.extractVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeAudioResolver.extractVideoId("https://www.youtube.com/live/dQw4w9WgXcQ?feature=share"))
        assertEquals("dQw4w9WgXcQ", YouTubeAudioResolver.extractVideoId("https://www.youtube.com/embed/dQw4w9WgXcQ"))
    }

    @Test
    fun rejectsChannelsPlaylistsFeedsAndNonYouTubeUrls() {
        assertNull(YouTubeAudioResolver.extractVideoId("https://www.youtube.com/channel/UC29ju8bIPH5as8OGnQzwJyA"))
        assertNull(YouTubeAudioResolver.extractVideoId("https://www.youtube.com/@lexfridman"))
        assertNull(YouTubeAudioResolver.extractVideoId("https://www.youtube.com/playlist?list=PL1234567890abcdef"))
        assertNull(YouTubeAudioResolver.extractVideoId("https://www.youtube.com/feeds/videos.xml?channel_id=UC123"))
        assertNull(YouTubeAudioResolver.extractVideoId("https://feeds.transistor.fm/acquired"))
        assertNull(YouTubeAudioResolver.extractVideoId("https://www.youtube.com/watch?v=short"))
        assertNull(YouTubeAudioResolver.extractVideoId(""))
        assertFalse(YouTubeAudioResolver.isYouTubeWatchUrl("https://cdn.example.com/episode.mp3"))
        assertTrue(YouTubeAudioResolver.isYouTubeWatchUrl("https://youtu.be/abc123XYZ00"))
    }

    @Test
    fun buildsCanonicalWatchUrl() {
        assertEquals(
            "https://www.youtube.com/watch?v=abc123XYZ00",
            YouTubeAudioResolver.canonicalWatchUrl("abc123XYZ00")
        )
    }

    @Test
    fun pickBestAudioStreamPrefersPodcastFriendlyM4aThenFallback() {
        val mixed = listOf(
            AudioStreamCandidate("https://cdn/opus-160.webm", "audio/webm", 160, "webm", isM4a = false),
            AudioStreamCandidate("https://cdn/m4a-64.m4a", "audio/mp4", 64, "m4a", isM4a = true),
            AudioStreamCandidate("https://cdn/m4a-128.m4a", "audio/mp4", 128, "m4a", isM4a = true),
            AudioStreamCandidate("https://cdn/m4a-320.m4a", "audio/mp4", 320, "m4a", isM4a = true)
        )
        val picked = YouTubeAudioResolver.pickBestAudioStream(mixed)
        assertNotNull(picked)
        assertEquals("https://cdn/m4a-128.m4a", picked!!.url)

        val opusOnly = listOf(
            AudioStreamCandidate("https://cdn/opus-50.webm", "audio/webm", 50, "webm", isM4a = false),
            AudioStreamCandidate("https://cdn/opus-128.webm", "audio/webm", 128, "webm", isM4a = false)
        )
        assertEquals("https://cdn/opus-128.webm", YouTubeAudioResolver.pickBestAudioStream(opusOnly)!!.url)

        val highBitrateOnly = listOf(
            AudioStreamCandidate("https://cdn/m4a-256.m4a", "audio/mp4", 256, "m4a", isM4a = true),
            AudioStreamCandidate("https://cdn/m4a-320.m4a", "audio/mp4", 320, "m4a", isM4a = true)
        )
        assertEquals("https://cdn/m4a-320.m4a", YouTubeAudioResolver.pickBestAudioStream(highBitrateOnly)!!.url)

        assertNull(YouTubeAudioResolver.pickBestAudioStream(emptyList()))
        assertNull(YouTubeAudioResolver.pickBestAudioStream(listOf(AudioStreamCandidate("", "audio/mp4", 128, "m4a", true))))
    }

    @Test
    fun pickFallbackVideoStreamPicksLowestResolutionMp4() {
        val streams = listOf(
            VideoFallbackCandidate("https://cdn/720.mp4", "video/mp4", 720, "mp4"),
            VideoFallbackCandidate("https://cdn/360.mp4", "video/mp4", 360, "mp4"),
            VideoFallbackCandidate("https://cdn/144.webm", "video/webm", 144, "webm")
        )
        assertEquals("https://cdn/360.mp4", YouTubeAudioResolver.pickFallbackVideoStream(streams)!!.url)
        assertNull(YouTubeAudioResolver.pickFallbackVideoStream(emptyList()))
    }

    @Test
    fun buildOkHttpHeadersPreservesClientUserAgentAndStripsContentLength() {
        val customHeaders = YouTubeAudioResolver.buildOkHttpHeaders(
            mapOf(
                "User-Agent" to listOf("CustomInnerTubeClient/1.0"),
                "Content-Length" to listOf("999"),
                "Accept-Encoding" to listOf("gzip, deflate, br"),
                "X-YouTube-Client-Name" to listOf("101")
            )
        )
        assertEquals("CustomInnerTubeClient/1.0", customHeaders["User-Agent"])
        assertNull(customHeaders["Content-Length"])
        assertNull(customHeaders["Accept-Encoding"])
        assertEquals("101", customHeaders["X-YouTube-Client-Name"])
        assertEquals("en-US, en;q=0.9", customHeaders["Accept-Language"])

        val defaultHeaders = YouTubeAudioResolver.buildOkHttpHeaders(emptyMap())
        assertEquals(YouTubeAudioResolver.DEFAULT_USER_AGENT, defaultHeaders["User-Agent"])
    }

    @Test
    fun ipv4FirstDnsSortsIpv4BeforeIpv6() {
        val fakeDns = object : okhttp3.Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> = listOf(
                java.net.InetAddress.getByName("2404:6800:4009:81c::200e"),
                java.net.InetAddress.getByName("142.250.193.206")
            )
        }
        val sorted = YouTubeAudioResolver.ipv4FirstDns(fakeDns).lookup("www.youtube.com")
        assertTrue(sorted.first() is java.net.Inet4Address)
        assertEquals("142.250.193.206", sorted.first().hostAddress)
    }

    @Test
    fun isYouTubeMediaHostMatchesGoogleVideoAndRejectsPodcastCdns() {
        assertTrue(YouTubeAudioResolver.isYouTubeMediaHost("rr1---sn-ci5gup-cvhe.googlevideo.com"))
        assertTrue(YouTubeAudioResolver.isYouTubeMediaHost("www.youtube.com"))
        assertTrue(YouTubeAudioResolver.isYouTubeMediaHost("i.ytimg.com"))
        assertTrue(YouTubeAudioResolver.isYouTubeMediaHost("youtubei.googleapis.com"))
        assertFalse(YouTubeAudioResolver.isYouTubeMediaHost("feeds.transistor.fm"))
        assertFalse(YouTubeAudioResolver.isYouTubeMediaHost("content.production.cdn.art19.com"))
    }

    @Test
    fun retryableHttpCodesAndDiagnosticErrors() {
        assertTrue(YouTubeAudioResolver.isRetryableHttpCode(403))
        assertTrue(YouTubeAudioResolver.isRetryableHttpCode(410))
        assertFalse(YouTubeAudioResolver.isRetryableHttpCode(404))
        assertFalse(YouTubeAudioResolver.isRetryableHttpCode(200))

        val botErr = YouTubeAudioResolver.formatExtractionError(
            IllegalStateException("Sign in to confirm you're not a bot")
        )
        assertTrue(botErr.contains("bot check", ignoreCase = true))

        val genericErr = YouTubeAudioResolver.formatExtractionError(RuntimeException("boom"))
        assertEquals("YouTube error (RuntimeException): boom", genericErr)

        val nestedErr = YouTubeAudioResolver.formatExtractionError(
            ExceptionInInitializerError(NoClassDefFoundError("missing/Helper"))
        )
        assertTrue(nestedErr.contains("ExceptionInInitializerError"))
        assertTrue(nestedErr.contains("NoClassDefFoundError"))
        assertTrue(nestedErr.contains("missing/Helper"))

        val timeoutErr = YouTubeAudioResolver.formatExtractionError(
            IllegalStateException("Timed out waiting for 45000 ms")
        )
        assertTrue(timeoutErr.contains("timed out", ignoreCase = true))
    }

    @Test
    fun extractFirstUrlHandlesShareTextAndTrailingPunctuation() {
        assertEquals(
            "https://youtu.be/bwkG8GMlc8A?si=zKocoN3RML7LTSkr",
            YouTubeAudioResolver.extractFirstUrl("Watch this podcast! https://youtu.be/bwkG8GMlc8A?si=zKocoN3RML7LTSkr.")
        )
        assertEquals(
            "https://youtu.be/bwkG8GMlc8A?si=zKocoN3RML7LTSkr",
            YouTubeAudioResolver.extractFirstUrl("(https://youtu.be/bwkG8GMlc8A?si=zKocoN3RML7LTSkr)")
        )
        assertEquals(
            "bwkG8GMlc8A",
            YouTubeAudioResolver.extractVideoId("Check out https://youtu.be/bwkG8GMlc8A?si=zKocoN3RML7LTSkr!")
        )
    }

    @Test
    fun cacheFreshnessRespectsTtlAndClockSkew() {
        val t0 = 1_000_000L
        assertTrue(YouTubeAudioResolver.isCacheEntryFresh(t0, t0 + 10_000L))
        assertFalse(YouTubeAudioResolver.isCacheEntryFresh(t0, t0 + YouTubeAudioResolver.CACHE_TTL_MS))
        assertFalse(YouTubeAudioResolver.isCacheEntryFresh(t0, t0 - 1_000L))
        assertFalse(YouTubeAudioResolver.isCacheEntryFresh(0L, t0))
    }

    @Test
    fun channelAndPlaylistUrlsStillResolveToAtomRssFeeds() {
        assertEquals(
            "https://www.youtube.com/feeds/videos.xml?channel_id=UC29ju8bIPH5as8OGnQzwJyA",
            UrlAndShareResolver.extractYouTubeRssUrl("https://www.youtube.com/channel/UC29ju8bIPH5as8OGnQzwJyA")
        )
        assertEquals(
            "https://www.youtube.com/feeds/videos.xml?playlist_id=PL1234567890abcdef",
            UrlAndShareResolver.extractYouTubeRssUrl("https://www.youtube.com/playlist?list=PL1234567890abcdef")
        )
    }

    @Test
    fun parsesGoogleVideoExpireTimestampWithSafetyBuffer() {
        val sampleUrl = "https://rr1---sn-cvh7knzl.googlevideo.com/videoplayback?expire=1735560000&ei=abc&mime=audio%2Fmp4"
        val expiryMs = YouTubeAudioResolver.extractStreamExpiryMs(sampleUrl)
        assertEquals(1_735_560_000_000L, expiryMs)
        assertNull(YouTubeAudioResolver.extractStreamExpiryMs("https://cdn.example.com/audio.mp3"))

        val resolvedAt = 1_735_540_000_000L
        val buffer = YouTubeAudioResolver.EXPIRY_SAFETY_BUFFER_MS
        // Before (expire - buffer) -> still fresh even beyond legacy 30m CACHE_TTL_MS
        assertTrue(
            YouTubeAudioResolver.isCacheEntryFresh(
                resolvedAtMs = resolvedAt,
                nowMs = expiryMs!! - buffer - 1_000L,
                expiresAtMs = expiryMs
            )
        )
        // Inside safety buffer before expire -> stale
        assertFalse(
            YouTubeAudioResolver.isCacheEntryFresh(
                resolvedAtMs = resolvedAt,
                nowMs = expiryMs - buffer + 1_000L,
                expiresAtMs = expiryMs
            )
        )
    }

    @Test
    fun perCallHttpTraceRemainsIsolatedAcrossConcurrentThreads() {
        val traceA = mutableListOf<String>()
        val traceB = mutableListOf<String>()
        val latch = java.util.concurrent.CountDownLatch(2)

        val t1 = Thread {
            YouTubeAudioResolver.withHttpTrace(traceA) {
                YouTubeAudioResolver.recordHttpEvent("A-1")
                Thread.sleep(25)
                YouTubeAudioResolver.recordHttpEvent("A-2")
            }
            latch.countDown()
        }
        val t2 = Thread {
            YouTubeAudioResolver.withHttpTrace(traceB) {
                YouTubeAudioResolver.recordHttpEvent("B-1")
                Thread.sleep(25)
                YouTubeAudioResolver.recordHttpEvent("B-2")
            }
            latch.countDown()
        }
        t1.start()
        t2.start()
        latch.await()

        assertEquals(listOf("A-1", "A-2"), traceA)
        assertEquals(listOf("B-1", "B-2"), traceB)
    }

    @Test
    fun classifiesYouTubePlaylistsAndChannelsSeparatelyFromWatchVideos() {
        assertEquals("PL1234567890abcdef", YouTubeAudioResolver.extractPlaylistId("https://www.youtube.com/playlist?list=PL1234567890abcdef"))
        assertEquals("PLxyz", YouTubeAudioResolver.extractPlaylistId("youtube://playlist/PLxyz"))
        assertTrue(YouTubeAudioResolver.isYouTubePlaylistUrl("https://www.youtube.com/playlist?list=PL1234567890abcdef"))
        assertFalse(YouTubeAudioResolver.isYouTubePlaylistUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=RD123"))

        assertTrue(YouTubeAudioResolver.isYouTubeChannelUrl("https://www.youtube.com/@lexfridman"))
        assertTrue(YouTubeAudioResolver.isYouTubeChannelUrl("https://www.youtube.com/channel/UC29ju8bIPH5as8OGnQzwJyA"))
        assertTrue(YouTubeAudioResolver.isYouTubeCollectionUrl("https://www.youtube.com/@lexfridman"))
        assertFalse(YouTubeAudioResolver.isYouTubeCollectionUrl("https://youtu.be/bwkG8GMlc8A?si=zKocoN3RML7LTSkr"))
    }

    @Test
    fun extractHttpUrlOnlyIgnoresArbitraryProseWithoutLinks() {
        assertNull(YouTubeAudioResolver.extractHttpUrlOnly("2. YouTube Audio-Only Improvements\nPer-call HTTP trace..."))
        assertNull(YouTubeAudioResolver.extractHttpUrlOnly("   "))
        assertEquals(
            "https://youtu.be/bwkG8GMlc8A?si=zKocoN3RML7LTSkr",
            YouTubeAudioResolver.extractHttpUrlOnly("Listen here: https://youtu.be/bwkG8GMlc8A?si=zKocoN3RML7LTSkr!")
        )
        assertEquals(
            "feed://example.com/rss.xml",
            YouTubeAudioResolver.extractHttpUrlOnly("Subscribe via feed://example.com/rss.xml)")
        )
    }
}

