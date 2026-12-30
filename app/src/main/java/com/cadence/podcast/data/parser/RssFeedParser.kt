package com.cadence.podcast.data.parser

import com.cadence.podcast.data.model.Episode
import com.cadence.podcast.data.model.Podcast
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedReader
import java.io.Reader
import java.io.StringReader

data class ParsedFeed(
    val podcast: Podcast,
    val episodes: List<Episode>
)

/**
 * Streaming pull-parser supporting:
 * - RSS 2.0 podcasts (<channel>, <item>, <enclosure>)
 * - Atom 1.0 feeds & YouTube Channel/Playlist Atom RSS (<feed>, <entry>, <media:group>)
 * - iTunes extensions (<itunes:author>, <itunes:image>, <itunes:duration>, <itunes:category>)
 * - Podcasting 2.0 tags (<podcast:chapters>, <podcast:transcript>, <podcast:funding>)
 */
object RssFeedParser {

    fun parse(
        xmlContent: String,
        feedUrl: String,
        sourceId: String,
        existingPodcastId: String? = null,
        maxEpisodes: Int = 200
    ): ParsedFeed {
        val trimmed = xmlContent.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        return parse(
            reader = StringReader(trimmed),
            feedUrl = feedUrl,
            sourceId = sourceId,
            existingPodcastId = existingPodcastId,
            maxEpisodes = maxEpisodes
        )
    }

    fun parse(
        reader: Reader,
        feedUrl: String,
        sourceId: String,
        existingPodcastId: String? = null,
        maxEpisodes: Int = 200
    ): ParsedFeed {
        val buffered = skipLeadingBomAndWhitespace(reader)
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val parser = factory.newPullParser()
        parser.setInput(buffered)

        val podcastId = existingPodcastId ?: TimeUtils.stableId(feedUrl.lowercase().trim())

        var isAtom = false
        var insideChannel = false
        var insideItem = false
        var insideImageTag = false
        var insideAuthorTag = false

        var channelTitle = ""
        var channelAuthor = ""
        var channelDesc = ""
        var channelArtwork = ""
        var channelWebsite = ""
        var channelGenre = "Podcast"
        var channelFunding = ""

        val episodes = mutableListOf<Episode>()
        val safetyCap = if (maxEpisodes > 0) maxOf(maxEpisodes * 10, 2000) else Int.MAX_VALUE

        // Per-item buffers
        var itemTitle = ""
        var itemGuid = ""
        var itemDesc = ""
        var itemContentEncoded = ""
        var itemAudioUrl = ""
        var itemMimeType = "audio/mpeg"
        var itemFileSize = 0L
        var itemPubDate = ""
        var itemDuration = ""
        var itemArtwork = ""
        var itemLink = ""
        var itemChaptersUrl: String? = null
        var itemTranscriptUrl: String? = null
        var itemTranscriptType: String? = null
        var itemEpisodeNum: Int? = null
        var itemSeasonNum: Int? = null

        fun resetItem() {
            itemTitle = ""
            itemGuid = ""
            itemDesc = ""
            itemContentEncoded = ""
            itemAudioUrl = ""
            itemMimeType = "audio/mpeg"
            itemFileSize = 0L
            itemPubDate = ""
            itemDuration = ""
            itemArtwork = ""
            itemLink = ""
            itemChaptersUrl = null
            itemTranscriptUrl = null
            itemTranscriptType = null
            itemEpisodeNum = null
            itemSeasonNum = null
        }

        fun commitItem() {
            if (episodes.size >= safetyCap) return
            val resolvedAudio = itemAudioUrl.ifBlank {
                // YouTube Atom feeds link directly to watch URLs; preserve so player/external can handle
                if (itemLink.contains("youtube.com/watch") || itemLink.contains("youtu.be/")) itemLink else ""
            }
            if (resolvedAudio.isBlank() || itemTitle.isBlank()) return

            val guid = itemGuid.ifBlank { resolvedAudio }
            val epId = TimeUtils.stableId("$podcastId::$guid")
            val bestDesc = if (itemContentEncoded.length > itemDesc.length) itemContentEncoded else itemDesc
            val pubMs = TimeUtils.parseDateMs(itemPubDate)
            val durMs = TimeUtils.parseDurationMs(itemDuration)

            episodes += Episode(
                id = epId,
                podcastId = podcastId,
                podcastTitle = channelTitle.ifBlank { "Untitled Podcast" },
                podcastArtworkUrl = channelArtwork,
                guid = guid,
                title = TimeUtils.decodeHtmlEntities(itemTitle.trim()),
                description = bestDesc.trim(),
                audioUrl = resolvedAudio.trim(),
                mimeType = itemMimeType.ifBlank { "audio/mpeg" },
                publishedAtMs = pubMs,
                durationMs = durMs,
                fileSizeBytes = itemFileSize,
                chaptersUrl = itemChaptersUrl?.takeIf { it.isNotBlank() },
                transcriptUrl = itemTranscriptUrl?.takeIf { it.isNotBlank() },
                transcriptType = itemTranscriptType?.takeIf { it.isNotBlank() },
                episodeNumber = itemEpisodeNum,
                seasonNumber = itemSeasonNum,
                episodeArtworkUrl = itemArtwork.takeIf { it.isNotBlank() },
                linkUrl = itemLink.takeIf { it.isNotBlank() }
            )
        }

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val rawName = parser.name.lowercase()
                    when (rawName) {
                        "feed" -> {
                            isAtom = true
                            insideChannel = true
                        }
                        "channel" -> {
                            insideChannel = true
                        }
                        "item", "entry" -> {
                            insideItem = true
                            resetItem()
                        }
                        "image" -> if (!insideItem) insideImageTag = true
                        "author" -> if (!insideItem && isAtom) insideAuthorTag = true
                        "title" -> {
                            val text = readSafeText(parser)
                            if (insideItem) {
                                if (itemTitle.isBlank()) itemTitle = text
                            } else if (insideImageTag.not() && channelTitle.isBlank()) {
                                channelTitle = text
                            }
                        }
                        "itunes:author", "media:credit" -> {
                            val text = readSafeText(parser)
                            if (!insideItem && text.isNotBlank()) channelAuthor = text
                        }
                        "name" -> {
                            if (insideAuthorTag && !insideItem) {
                                val text = readSafeText(parser)
                                if (channelAuthor.isBlank() && text.isNotBlank()) channelAuthor = text
                            }
                        }
                        "description", "itunes:summary", "summary", "subtitle", "media:description" -> {
                            val text = readSafeText(parser)
                            if (insideItem) {
                                if (text.length > itemDesc.length) itemDesc = text
                            } else if (text.length > channelDesc.length) {
                                channelDesc = text
                            }
                        }
                        "content:encoded", "content" -> {
                            val text = readSafeText(parser)
                            if (insideItem && text.length > itemContentEncoded.length) {
                                itemContentEncoded = text
                            }
                        }
                        "guid", "id", "yt:videoid" -> {
                            val text = readSafeText(parser)
                            if (insideItem && itemGuid.isBlank() && text.isNotBlank()) {
                                itemGuid = text
                            }
                        }
                        "pubdate", "published", "updated", "dc:date" -> {
                            val text = readSafeText(parser)
                            if (insideItem && itemPubDate.isBlank() && text.isNotBlank()) {
                                itemPubDate = text
                            }
                        }
                        "itunes:duration" -> {
                            val text = readSafeText(parser)
                            if (insideItem && text.isNotBlank()) itemDuration = text
                        }
                        "itunes:episode" -> {
                            if (insideItem) itemEpisodeNum = readSafeText(parser).trim().toIntOrNull()
                        }
                        "itunes:season" -> {
                            if (insideItem) itemSeasonNum = readSafeText(parser).trim().toIntOrNull()
                        }
                        "itunes:image", "media:thumbnail" -> {
                            val href = parser.getAttributeValue(null, "href")
                                ?: parser.getAttributeValue(null, "url")
                                ?: ""
                            if (href.isNotBlank()) {
                                if (insideItem) {
                                    if (itemArtwork.isBlank()) itemArtwork = href
                                } else {
                                    channelArtwork = href
                                }
                            }
                        }
                        "url" -> {
                            if (insideImageTag && !insideItem && channelArtwork.isBlank()) {
                                channelArtwork = readSafeText(parser)
                            }
                        }
                        "itunes:category" -> {
                            if (!insideItem && channelGenre == "Podcast") {
                                val cat = parser.getAttributeValue(null, "text")
                                if (!cat.isNullOrBlank()) channelGenre = cat
                            }
                        }
                        "category" -> {
                            if (!insideItem && channelGenre == "Podcast") {
                                val text = parser.getAttributeValue(null, "term") ?: readSafeText(parser)
                                if (text.isNotBlank()) channelGenre = text.trim()
                            }
                        }
                        "link" -> {
                            val rel = parser.getAttributeValue(null, "rel")
                            val href = parser.getAttributeValue(null, "href")
                            val type = parser.getAttributeValue(null, "type") ?: ""
                            if (!href.isNullOrBlank()) {
                                if (insideItem) {
                                    if (rel == "enclosure" || type.startsWith("audio/")) {
                                        itemAudioUrl = href
                                        if (type.isNotBlank()) itemMimeType = type
                                        itemFileSize = parser.getAttributeValue(null, "length")?.toLongOrNull() ?: 0L
                                    } else if (itemLink.isBlank() && (rel.isNullOrBlank() || rel == "alternate")) {
                                        itemLink = href
                                    }
                                } else if (channelWebsite.isBlank() && (rel.isNullOrBlank() || rel == "alternate")) {
                                    channelWebsite = href
                                }
                            } else {
                                val text = readSafeText(parser)
                                if (text.isNotBlank()) {
                                    if (insideItem && itemLink.isBlank()) itemLink = text
                                    else if (!insideItem && channelWebsite.isBlank()) channelWebsite = text
                                }
                            }
                        }
                        "enclosure", "media:content" -> {
                            if (insideItem) {
                                val url = parser.getAttributeValue(null, "url").orEmpty()
                                val type = parser.getAttributeValue(null, "type").orEmpty()
                                val length = parser.getAttributeValue(null, "length")?.toLongOrNull() ?: 0L
                                val dur = parser.getAttributeValue(null, "duration")
                                if (url.isNotBlank() && (itemAudioUrl.isBlank() || type.startsWith("audio/"))) {
                                    itemAudioUrl = url
                                    itemMimeType = type.ifBlank {
                                        when {
                                            url.contains(".m4a", true) -> "audio/mp4"
                                            url.contains(".ogg", true) -> "audio/ogg"
                                            url.contains(".mp4", true) -> "video/mp4"
                                            else -> "audio/mpeg"
                                        }
                                    }
                                    if (length > 0) itemFileSize = length
                                    if (!dur.isNullOrBlank() && itemDuration.isBlank()) itemDuration = dur
                                }
                            }
                        }
                        "podcast:chapters" -> {
                            if (insideItem) {
                                itemChaptersUrl = parser.getAttributeValue(null, "url")
                            }
                        }
                        "podcast:transcript" -> {
                            if (insideItem && itemTranscriptUrl.isNullOrBlank()) {
                                itemTranscriptUrl = parser.getAttributeValue(null, "url")
                                itemTranscriptType = parser.getAttributeValue(null, "type")
                            }
                        }
                        "podcast:funding" -> {
                            if (!insideItem && channelFunding.isBlank()) {
                                channelFunding = parser.getAttributeValue(null, "url").orEmpty()
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name.lowercase()) {
                        "item", "entry" -> {
                            commitItem()
                            insideItem = false
                        }
                        "image" -> insideImageTag = false
                        "author" -> insideAuthorTag = false
                        "channel", "feed" -> insideChannel = false
                    }
                }
            }
            event = parser.next()
        }

        val sortedEpisodes = episodes.sortedByDescending { it.publishedAtMs }
            .let { if (maxEpisodes > 0) it.take(maxEpisodes) else it }
        val latestDate = sortedEpisodes.firstOrNull()?.publishedAtMs ?: 0L

        val podcast = Podcast(
            id = podcastId,
            title = TimeUtils.decodeHtmlEntities(channelTitle.ifBlank { "Untitled Podcast" }.trim()),
            author = TimeUtils.decodeHtmlEntities(channelAuthor.ifBlank { "Unknown Creator" }.trim()),
            description = TimeUtils.htmlToPlainText(channelDesc),
            feedUrl = feedUrl.trim(),
            artworkUrl = channelArtwork.trim(),
            websiteUrl = channelWebsite.trim(),
            genre = channelGenre.trim(),
            sourceId = sourceId,
            fundingUrl = channelFunding.trim(),
            lastUpdatedMs = System.currentTimeMillis(),
            latestEpisodeDateMs = latestDate
        )

        val finalEpisodes = sortedEpisodes.map {
            it.copy(podcastTitle = podcast.title, podcastArtworkUrl = podcast.artworkUrl)
        }
        return ParsedFeed(podcast, finalEpisodes)
    }

    private fun skipLeadingBomAndWhitespace(reader: Reader): BufferedReader {
        val buffered = if (reader is BufferedReader) reader else BufferedReader(reader)
        while (true) {
            buffered.mark(1)
            val ch = buffered.read()
            if (ch == -1) break
            if (ch != '\uFEFF'.code && ch != ' '.code && ch != '\n'.code && ch != '\r'.code && ch != '\t'.code) {
                buffered.reset()
                break
            }
        }
        return buffered
    }

    private fun readSafeText(parser: XmlPullParser): String {
        return try {
            val sb = StringBuilder()
            var depth = 1
            while (depth > 0) {
                when (parser.next()) {
                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> sb.append(parser.text ?: "")
                    XmlPullParser.START_TAG -> depth++
                    XmlPullParser.END_TAG -> depth--
                    XmlPullParser.END_DOCUMENT -> break
                }
            }
            sb.toString().trim()
        } catch (_: Exception) {
            ""
        }
    }
}
