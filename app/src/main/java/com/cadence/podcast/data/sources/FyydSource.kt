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
 * Zero-key open directory adapter for Fyyd (https://api.fyyd.de/0.2/).
 */
class FyydSource(private val client: OkHttpClient) : PodcastSourceAdapter {

    override val type: SourceType = SourceType.FYYD

    override suspend fun search(
        query: String,
        config: SourceConfig,
        regionCode: String,
        limit: Int
    ): List<DiscoveredPodcast> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "https://api.fyyd.de/0.2/search/podcast?title=$encoded&count=$limit"
        fetchList(url)
    }

    override suspend fun topCharts(
        config: SourceConfig,
        regionCode: String,
        limit: Int
    ): List<DiscoveredPodcast> = withContext(Dispatchers.IO) {
        fetchList("https://api.fyyd.de/0.2/feature/podcast/hot?count=$limit")
    }

    private fun fetchList(url: String): List<DiscoveredPodcast> {
        return try {
            val req = Request.Builder().url(url).header("Accept", "application/json").build()
            val body = client.newCall(req).execute().use { res ->
                if (res.isSuccessful) res.body?.string() else null
            } ?: return emptyList()
            parseResponseJson(body)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        internal fun parseResponseJson(body: String): List<DiscoveredPodcast> {
            return try {
                val arr = JSONObject(body).optJSONArray("data") ?: return emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val feed = obj.optString("xmlURL").ifBlank { obj.optString("xmlurl") }
                        val title = obj.optString("title")
                        if (feed.isBlank() || title.isBlank()) continue
                        add(
                            DiscoveredPodcast(
                                title = title,
                                author = obj.optString("author"),
                                feedUrl = feed,
                                artworkUrl = obj.optString("imgURL").ifBlank { obj.optString("thumbImageURL") },
                                description = obj.optString("description"),
                                genre = "Open Directory",
                                sourceType = SourceType.FYYD,
                                externalId = obj.optString("id"),
                                websiteUrl = obj.optString("htmlURL")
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
