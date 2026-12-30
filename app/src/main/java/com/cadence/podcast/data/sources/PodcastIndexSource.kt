package com.cadence.podcast.data.sources

import com.cadence.podcast.data.model.DiscoveredPodcast
import com.cadence.podcast.data.model.SourceConfig
import com.cadence.podcast.data.model.SourceType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Complete Podcast Index API v1.0 adapter with SHA-1 HMAC header signing.
 * Activated once the user enters their free API key & secret from https://api.podcastindex.org.
 */
class PodcastIndexSource(private val client: OkHttpClient) : PodcastSourceAdapter {

    override val type: SourceType = SourceType.PODCAST_INDEX

    override suspend fun search(
        query: String,
        config: SourceConfig,
        regionCode: String,
        limit: Int
    ): List<DiscoveredPodcast> = withContext(Dispatchers.IO) {
        if (!config.isConfigured || query.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val base = config.serverUrl.ifBlank { "https://api.podcastindex.org/api/1.0" }.trimEnd('/')
        val url = "$base/search/byterm?q=$encoded&max=$limit"
        fetchFeeds(url, config)
    }

    override suspend fun topCharts(
        config: SourceConfig,
        regionCode: String,
        limit: Int
    ): List<DiscoveredPodcast> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) return@withContext emptyList()
        val base = config.serverUrl.ifBlank { "https://api.podcastindex.org/api/1.0" }.trimEnd('/')
        fetchFeeds("$base/podcasts/trending?max=$limit", config)
    }

    private fun fetchFeeds(url: String, config: SourceConfig): List<DiscoveredPodcast> {
        return try {
            val epochSeconds = (System.currentTimeMillis() / 1000L).toString()
            val authHash = computeAuthHash(config.apiKey, config.apiSecret, epochSeconds)
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "CadencePodcast/1.0")
                .header("X-Auth-Key", config.apiKey.trim())
                .header("X-Auth-Date", epochSeconds)
                .header("Authorization", authHash)
                .build()
            val body = client.newCall(req).execute().use { res ->
                if (res.isSuccessful) res.body?.string() else null
            } ?: return emptyList()
            parseFeedsJson(body)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        fun computeAuthHash(apiKey: String, apiSecret: String, epochSeconds: String): String {
            val payload = apiKey.trim() + apiSecret.trim() + epochSeconds
            val digest = MessageDigest.getInstance("SHA-1").digest(payload.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        internal fun parseFeedsJson(body: String): List<DiscoveredPodcast> {
            return try {
                val feeds = JSONObject(body).optJSONArray("feeds") ?: return emptyList()
                buildList {
                    for (i in 0 until feeds.length()) {
                        val obj = feeds.optJSONObject(i) ?: continue
                        val feedUrl = obj.optString("url")
                        val title = obj.optString("title")
                        if (feedUrl.isBlank() || title.isBlank()) continue
                        add(
                            DiscoveredPodcast(
                                title = title,
                                author = obj.optString("author"),
                                feedUrl = feedUrl,
                                artworkUrl = obj.optString("artwork").ifBlank { obj.optString("image") },
                                description = obj.optString("description"),
                                genre = "Podcast Index",
                                sourceType = SourceType.PODCAST_INDEX,
                                externalId = obj.optString("id"),
                                websiteUrl = obj.optString("link"),
                                episodeCount = obj.optInt("episodeCount").takeIf { it > 0 }
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}
