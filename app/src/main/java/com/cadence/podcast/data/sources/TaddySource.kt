package com.cadence.podcast.data.sources

import com.cadence.podcast.data.model.DiscoveredPodcast
import com.cadence.podcast.data.model.SourceConfig
import com.cadence.podcast.data.model.SourceType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Taddy GraphQL Podcast API adapter (https://api.taddy.org).
 * Requires X-USER-ID and X-API-KEY configured by the user in Sources settings.
 */
class TaddySource(private val client: OkHttpClient) : PodcastSourceAdapter {

    override val type: SourceType = SourceType.TADDY

    override suspend fun search(
        query: String,
        config: SourceConfig,
        regionCode: String,
        limit: Int
    ): List<DiscoveredPodcast> = withContext(Dispatchers.IO) {
        if (!config.isConfigured || query.isBlank()) return@withContext emptyList()
        val endpoint = config.serverUrl.ifBlank { "https://api.taddy.org" }
        val escaped = query.trim().replace("\\", "\\\\").replace("\"", "\\\"")
        val graphql = """
            {
              searchForTerm(term: "$escaped", filterForTypes: PODCASTSERIES, limitPerPage: $limit) {
                podcastSeries {
                  uuid
                  name
                  authorName
                  rssUrl
                  imageUrl
                  description
                  websiteUrl
                  totalEpisodesCount
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject().put("query", graphql).toString()
        try {
            val req = Request.Builder()
                .url(endpoint)
                .header("X-USER-ID", config.userId.trim())
                .header("X-API-KEY", config.apiKey.trim())
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            val body = client.newCall(req).execute().use { res ->
                if (res.isSuccessful) res.body?.string() else null
            } ?: return@withContext emptyList()
            parseSearchJson(body)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        internal fun parseSearchJson(body: String): List<DiscoveredPodcast> {
            return try {
                val series = JSONObject(body)
                    .optJSONObject("data")
                    ?.optJSONObject("searchForTerm")
                    ?.optJSONArray("podcastSeries") ?: return emptyList()
                buildList {
                    for (i in 0 until series.length()) {
                        val obj = series.optJSONObject(i) ?: continue
                        val rss = obj.optString("rssUrl")
                        val name = obj.optString("name")
                        if (rss.isBlank() || name.isBlank()) continue
                        add(
                            DiscoveredPodcast(
                                title = name,
                                author = obj.optString("authorName"),
                                feedUrl = rss,
                                artworkUrl = obj.optString("imageUrl"),
                                description = obj.optString("description"),
                                genre = "Taddy",
                                sourceType = SourceType.TADDY,
                                externalId = obj.optString("uuid"),
                                websiteUrl = obj.optString("websiteUrl"),
                                episodeCount = obj.optInt("totalEpisodesCount").takeIf { it > 0 }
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
