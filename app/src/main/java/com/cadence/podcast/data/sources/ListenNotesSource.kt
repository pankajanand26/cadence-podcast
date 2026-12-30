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

/**
 * Listen Notes API v2 adapter. Uses user-provided X-ListenAPI-Key header.
 */
class ListenNotesSource(private val client: OkHttpClient) : PodcastSourceAdapter {

    override val type: SourceType = SourceType.LISTEN_NOTES

    override suspend fun search(
        query: String,
        config: SourceConfig,
        regionCode: String,
        limit: Int
    ): List<DiscoveredPodcast> = withContext(Dispatchers.IO) {
        if (!config.isConfigured || query.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val base = config.serverUrl.ifBlank { "https://listen-api.listennotes.com/api/v2" }.trimEnd('/')
        val url = "$base/search?q=$encoded&type=podcast&len_min=1"
        try {
            val req = Request.Builder()
                .url(url)
                .header("X-ListenAPI-Key", config.apiKey.trim())
                .build()
            val body = client.newCall(req).execute().use { res ->
                if (res.isSuccessful) res.body?.string() else null
            } ?: return@withContext emptyList()
            parseSearchJson(body).take(limit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        internal fun parseSearchJson(body: String): List<DiscoveredPodcast> {
            return try {
                val results = JSONObject(body).optJSONArray("results") ?: return emptyList()
                buildList {
                    for (i in 0 until results.length()) {
                        val obj = results.optJSONObject(i) ?: continue
                        val rss = obj.optString("rss")
                        val title = obj.optString("title_original")
                        if (rss.isBlank() || title.isBlank()) continue
                        add(
                            DiscoveredPodcast(
                                title = title,
                                author = obj.optString("publisher_original"),
                                feedUrl = rss,
                                artworkUrl = obj.optString("image").ifBlank { obj.optString("thumbnail") },
                                description = obj.optString("description_original"),
                                genre = "Listen Notes",
                                sourceType = SourceType.LISTEN_NOTES,
                                externalId = obj.optString("id"),
                                websiteUrl = obj.optString("website"),
                                episodeCount = obj.optInt("total_episodes").takeIf { it > 0 }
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
