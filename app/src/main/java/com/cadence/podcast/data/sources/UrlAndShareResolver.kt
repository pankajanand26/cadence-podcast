package com.cadence.podcast.data.sources

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

sealed class ResolvedFeed {
    data class DirectRss(val feedUrl: String, val sourceId: String) : ResolvedFeed()
    data class NeedsSearch(val query: String, val originalUrl: String) : ResolvedFeed()
    data class Error(val message: String) : ResolvedFeed()
}

/**
 * Universal podcast link resolver supporting:
 * - Direct RSS / Atom URLs and custom schemes (podcast://, pcast://, itpc://, feed://)
 * - Apple Podcasts links (extracts collection id -> iTunes lookup)
 * - YouTube channel ID, playlist URL, and handle pages -> official Atom RSS feed
 * - HTML webpage <link rel="alternate" type="application/rss+xml"> auto-discovery
 * - Spotify / Pocket Casts / Overcast shared show links -> title extraction & directory resolution
 */
class UrlAndShareResolver(
    private val client: OkHttpClient,
    private val appleSource: ApplePodcastsSource
) {

    suspend fun resolve(rawInput: String): ResolvedFeed = withContext(Dispatchers.IO) {
        val cleaned = normalizeScheme(rawInput.trim())
        if (cleaned.isBlank()) return@withContext ResolvedFeed.Error("Enter a podcast URL or RSS feed")

        // Handle internal lazy apple://id/{id} markers from Apple Top Charts
        if (cleaned.startsWith("apple://id/")) {
            val id = cleaned.removePrefix("apple://id/")
            val resolved = appleSource.lookupFeedUrlById(id)
            return@withContext if (resolved != null && resolved.feedUrl.startsWith("http")) {
                ResolvedFeed.DirectRss(resolved.feedUrl, "apple")
            } else {
                ResolvedFeed.Error("Could not resolve Apple Podcasts feed ID $id")
            }
        }

        // Apple Podcasts share URL: https://podcasts.apple.com/.../id123456789
        extractAppleId(cleaned)?.let { id ->
            val found = appleSource.lookupFeedUrlById(id)
            if (found != null && found.feedUrl.startsWith("http")) {
                return@withContext ResolvedFeed.DirectRss(found.feedUrl, "apple")
            }
        }

        // YouTube direct channel_id or playlist_id -> official Atom RSS feed
        extractYouTubeRssUrl(cleaned)?.let { ytFeed ->
            return@withContext ResolvedFeed.DirectRss(ytFeed, "youtube")
        }

        if (!cleaned.startsWith("http://") && !cleaned.startsWith("https://")) {
            return@withContext ResolvedFeed.NeedsSearch(cleaned, cleaned)
        }

        // Inspect content-type / body snippet for direct RSS vs HTML page auto-discovery
        return@withContext try {
            val req = Request.Builder().url(cleaned).build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    return@use ResolvedFeed.Error("Server returned HTTP ${res.code}")
                }
                val contentType = res.header("Content-Type").orEmpty().lowercase()
                val body = res.body?.string().orEmpty()
                val sample = body.take(2048).lowercase()
                val looksLikeFeed = contentType.contains("xml") ||
                    contentType.contains("rss") ||
                    contentType.contains("atom") ||
                    sample.contains("<rss") ||
                    sample.contains("<feed")

                if (looksLikeFeed) {
                    val src = if (cleaned.contains("youtube.com/feeds/")) "youtube" else "rss"
                    ResolvedFeed.DirectRss(res.request.url.toString(), src)
                } else {
                    // HTML auto-discovery for RSS/Atom or YouTube canonical channelId
                    discoverFeedFromHtml(body, res.request.url.toString())
                        ?: if (isThirdPartyPlatformUrl(cleaned)) {
                            val title = extractHtmlTitle(body)
                            if (!title.isNullOrBlank()) ResolvedFeed.NeedsSearch(title, cleaned)
                            else ResolvedFeed.Error("No public RSS feed found on that page.")
                        } else {
                            ResolvedFeed.Error("No RSS/Atom feed link found on this page.")
                        }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            ResolvedFeed.Error(e.message ?: "Unable to fetch feed URL")
        }
    }

    companion object {
        fun normalizeScheme(input: String): String {
            return when {
                input.startsWith("feed://", true) -> "https://" + input.substring(7)
                input.startsWith("itpc://", true) -> "https://" + input.substring(7)
                input.startsWith("pcast://", true) -> "https://" + input.substring(8)
                input.startsWith("podcast://", true) -> "https://" + input.substring(10)
                else -> input
            }
        }

        fun extractAppleId(url: String): String? {
            if (!url.contains("podcasts.apple.com", true) && !url.contains("itunes.apple.com", true)) return null
            return Regex("""/id(\d+)""").find(url)?.groupValues?.get(1)
        }

        fun extractYouTubeRssUrl(url: String): String? {
            val channelMatch = Regex("""youtube\.com/channel/(UC[\w-]+)""", RegexOption.IGNORE_CASE).find(url)
            if (channelMatch != null) {
                return "https://www.youtube.com/feeds/videos.xml?channel_id=${channelMatch.groupValues[1]}"
            }
            val playlistMatch = Regex("""[?&]list=([A-Za-z0-9_-]+)""").find(url)
            if (url.contains("youtube.com", true) && playlistMatch != null) {
                return "https://www.youtube.com/feeds/videos.xml?playlist_id=${playlistMatch.groupValues[1]}"
            }
            if (url.contains("youtube.com/feeds/videos.xml", true)) return url
            return null
        }

        fun isThirdPartyPlatformUrl(url: String): Boolean {
            return listOf("open.spotify.com", "pca.st", "pocketcasts.com", "overcast.fm", "castbox.fm", "music.amazon")
                .any { url.contains(it, ignoreCase = true) }
        }

        fun discoverFeedFromHtml(html: String, baseUrl: String): ResolvedFeed.DirectRss? {
            // Standard RSS/Atom <link rel="alternate" type="application/rss+xml" href="...">
            val linkRegex = Regex(
                """<link[^>]+rel=["']alternate["'][^>]+type=["']application/(?:rss|atom)\+xml["'][^>]+href=["']([^"']+)["']""",
                RegexOption.IGNORE_CASE
            )
            val linkAltOrderRegex = Regex(
                """<link[^>]+type=["']application/(?:rss|atom)\+xml["'][^>]+href=["']([^"']+)["']""",
                RegexOption.IGNORE_CASE
            )
            val href = linkRegex.find(html)?.groupValues?.get(1)
                ?: linkAltOrderRegex.find(html)?.groupValues?.get(1)
            if (!href.isNullOrBlank()) {
                val resolved = if (href.startsWith("http", true)) href else {
                    val origin = Regex("""^(https?://[^/]+)""").find(baseUrl)?.groupValues?.get(1).orEmpty()
                    if (href.startsWith("/")) origin + href else "$origin/$href"
                }
                val src = if (resolved.contains("youtube.com/feeds/")) "youtube" else "rss"
                return ResolvedFeed.DirectRss(resolved, src)
            }

            // YouTube handle/custom URL fallback: extract channelId from embedded JSON metadata
            if (baseUrl.contains("youtube.com", true)) {
                val idMatch = Regex("\"(?:externalId|channelId)\":\"(UC[\\w-]+)\"").find(html)
                if (idMatch != null) {
                    return ResolvedFeed.DirectRss(
                        "https://www.youtube.com/feeds/videos.xml?channel_id=${idMatch.groupValues[1]}",
                        "youtube"
                    )
                }
            }
            return null
        }

        fun extractHtmlTitle(html: String): String? {
            val ogTitle = Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1)
            val raw = ogTitle ?: Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1)
            return raw
                ?.replace(Regex("""\s*\|\s*Podcast on Spotify.*""", RegexOption.IGNORE_CASE), "")
                ?.replace(Regex("""\s*[-—|]\s*(Pocket Casts|Overcast|Spotify).*""", RegexOption.IGNORE_CASE), "")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
        }
    }
}
