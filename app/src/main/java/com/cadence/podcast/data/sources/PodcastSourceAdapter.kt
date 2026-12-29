package com.cadence.podcast.data.sources

import com.cadence.podcast.data.model.DiscoveredPodcast
import com.cadence.podcast.data.model.SourceConfig
import com.cadence.podcast.data.model.SourceType

interface PodcastSourceAdapter {
    val type: SourceType
    suspend fun search(query: String, config: SourceConfig, regionCode: String = "in", limit: Int = 20): List<DiscoveredPodcast>
    suspend fun topCharts(config: SourceConfig, regionCode: String = "in", limit: Int = 25): List<DiscoveredPodcast> = emptyList()
}
