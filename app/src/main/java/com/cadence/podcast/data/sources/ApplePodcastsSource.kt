package com.cadence.podcast.data.sources

import com.cadence.podcast.data.model.DiscoveredPodcast
import com.cadence.podcast.data.model.SourceConfig
import com.cadence.podcast.data.model.SourceType
import com.cadence.podcast.data.parser.TimeUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Zero-key live adapter for:
 * - iTunes Search API: https://itunes.apple.com/search?media=podcast&term=...
 * - Apple Marketing Tools Top Charts: https://rss.marketingtools.apple.com/api/v2/{country}/podcasts/top/{limit}/podcasts.json
 * - iTunes Lookup API (single & batched): https://itunes.apple.com/lookup?id={ids}&entity=podcast
 */
class ApplePodcastsSource(private val client: OkHttpClient) : PodcastSourceAdapter {

    override val type: SourceType = SourceType.APPLE_PODCASTS

    override suspend fun search(
        query: String,
        config: SourceConfig,
        regionCode: String,
        limit: Int
    ): List<DiscoveredPodcast> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "https://itunes.apple.com/search?media=podcast&entity=podcast&country=${regionCode.lowercase()}&limit=$limit&term=$encoded"
        val body = executeGet(url) ?: return@withContext emptyList()
        parseSearchResults(body)
    }

    override suspend fun topCharts(
        config: SourceConfig,
        regionCode: String,
        limit: Int
    ): List<DiscoveredPodcast> = withContext(Dispatchers.IO) {
        val safeLimit = limit.coerceIn(5, 50)
        val url = "https://rss.marketingtools.apple.com/api/v2/${regionCode.lowercase()}/podcasts/top/$safeLimit/podcasts.json"
        val body = executeGet(url) ?: return@withContext emptyList()
        val charts = parseChartResults(body)
        if (charts.isEmpty()) return@withContext emptyList()
        // Batch-enrich all chart entries with real feedUrl, episodeCount, and latestReleaseMs in one request
        val ids = charts.mapNotNull { it.externalId.filter { ch -> ch.isDigit() }.takeIf { s -> s.isNotBlank() } }
        val enriched = lookupShowsByIds(ids)
        mergeChartWithLookup(charts, enriched)
    }

    suspend fun lookupFeedUrlById(appleId: String): DiscoveredPodcast? = withContext(Dispatchers.IO) {
        val cleanedId = appleId.filter { it.isDigit() }
        if (cleanedId.isBlank()) return@withContext null
        val url = "https://itunes.apple.com/lookup?id=$cleanedId&entity=podcast"
        val body = executeGet(url) ?: return@withContext null
        parseSearchResults(body).firstOrNull()
    }

    suspend fun lookupShowsByIds(appleIds: List<String>): List<DiscoveredPodcast> = withContext(Dispatchers.IO) {
        val cleanIds = appleIds.map { it.filter { ch -> ch.isDigit() } }.filter { it.isNotBlank() }.distinct()
        if (cleanIds.isEmpty()) return@withContext emptyList()
        cleanIds.chunked(50).flatMap { batch ->
            val url = "https://itunes.apple.com/lookup?id=${batch.joinToString(",")}&entity=podcast"
            val body = executeGet(url) ?: return@flatMap emptyList()
            parseSearchResults(body)
        }
    }

    private fun executeGet(url: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { res ->
                if (res.isSuccessful) res.body?.string() else null
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        internal fun parseSearchResults(json: String): List<DiscoveredPodcast> {
            return try {
                val results = JSONObject(json).optJSONArray("results") ?: return emptyList()
                buildList {
                    for (i in 0 until results.length()) {
                        val obj = results.optJSONObject(i) ?: continue
                        val feedUrl = obj.optString("feedUrl")
                        val title = obj.optString("collectionName").ifBlank { obj.optString("trackName") }
                        if (feedUrl.isBlank() || title.isBlank()) continue
                        val releaseMs = TimeUtils.parseDateMs(obj.optString("releaseDate"))
                        add(
                            DiscoveredPodcast(
                                title = title,
                                author = obj.optString("artistName"),
                                feedUrl = feedUrl,
                                artworkUrl = obj.optString("artworkUrl600")
                                    .ifBlank { obj.optString("artworkUrl100") },
                                genre = obj.optString("primaryGenreName").ifBlank { "Podcast" },
                                sourceType = SourceType.APPLE_PODCASTS,
                                externalId = obj.optString("collectionId"),
                                websiteUrl = obj.optString("collectionViewUrl"),
                                episodeCount = obj.optInt("trackCount").takeIf { it > 0 },
                                latestReleaseMs = releaseMs
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        internal fun parseChartResults(json: String): List<DiscoveredPodcast> {
            return try {
                val results = JSONObject(json).optJSONObject("feed")?.optJSONArray("results") ?: return emptyList()
                buildList {
                    for (i in 0 until results.length()) {
                        val obj = results.optJSONObject(i) ?: continue
                        val id = obj.optString("id")
                        val name = obj.optString("name")
                        if (id.isBlank() || name.isBlank()) continue
                        val genres = obj.optJSONArray("genres")
                        val primaryGenre = genres?.optJSONObject(0)?.optString("name").orEmpty().ifBlank { "Chart" }
                        add(
                            DiscoveredPodcast(
                                title = name,
                                author = obj.optString("artistName"),
                                // Resolved lazily if batch lookup was unavailable
                                feedUrl = "apple://id/$id",
                                artworkUrl = obj.optString("artworkUrl100").replace("100x100bb", "600x600bb"),
                                genre = primaryGenre,
                                sourceType = SourceType.APPLE_PODCASTS,
                                externalId = id,
                                websiteUrl = obj.optString("url"),
                                rank = i + 1
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        internal fun mergeChartWithLookup(
            charts: List<DiscoveredPodcast>,
            lookupResults: List<DiscoveredPodcast>
        ): List<DiscoveredPodcast> {
            if (lookupResults.isEmpty()) return charts
            val byId = lookupResults.filter { it.externalId.isNotBlank() }.associateBy { it.externalId }
            return charts.map { chart ->
                val detail = byId[chart.externalId] ?: return@map chart
                chart.copy(
                    feedUrl = detail.feedUrl.ifBlank { chart.feedUrl },
                    artworkUrl = detail.artworkUrl.ifBlank { chart.artworkUrl },
                    genre = detail.genre.takeIf { it.isNotBlank() && it != "Podcast" } ?: chart.genre,
                    websiteUrl = detail.websiteUrl.ifBlank { chart.websiteUrl },
                    episodeCount = detail.episodeCount ?: chart.episodeCount,
                    latestReleaseMs = if (detail.latestReleaseMs > 0L) detail.latestReleaseMs else chart.latestReleaseMs
                )
            }
        }
    }
}
