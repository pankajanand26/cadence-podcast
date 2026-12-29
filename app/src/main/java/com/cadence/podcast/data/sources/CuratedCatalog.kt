package com.cadence.podcast.data.sources

import com.cadence.podcast.data.model.CuratedPack
import com.cadence.podcast.data.model.DiscoveredPodcast
import com.cadence.podcast.data.model.SourceConfig
import com.cadence.podcast.data.model.SourceType

/**
 * Curated starter catalog containing verified public RSS feed URLs across major genres.
 * Enables immediate zero-setup discovery, category browsing, and one-tap starter packs.
 */
object CuratedCatalog : PodcastSourceAdapter {

    override val type: SourceType = SourceType.CURATED_RSS

    val allPodcasts: List<DiscoveredPodcast> = listOf(
        DiscoveredPodcast(
            title = "Lex Fridman Podcast",
            author = "Lex Fridman",
            feedUrl = "https://lexfridman.com/feed/podcast/",
            artworkUrl = "",
            description = "Deep conversations about AI, science, technology, history, philosophy, and the human condition.",
            genre = "Technology",
            sourceType = SourceType.CURATED_RSS,
            websiteUrl = "https://lexfridman.com/podcast/"
        ),
        DiscoveredPodcast(
            title = "Hard Fork",
            author = "The New York Times",
            feedUrl = "https://feeds.simplecast.com/l2i9YnTd",
            artworkUrl = "",
            description = "Kevin Roose and Casey Newton explore the rapidly changing world of AI and technology.",
            genre = "Technology",
            sourceType = SourceType.CURATED_RSS,
            websiteUrl = "https://www.nytimes.com/column/hard-fork"
        ),
        DiscoveredPodcast(
            title = "Syntax",
            author = "Wes Bos & Scott Tolinski",
            feedUrl = "https://feed.syntax.fm/",
            artworkUrl = "",
            description = "Tasty treats for web developers — JavaScript, TypeScript, CSS, AI tooling, and software craft.",
            genre = "Technology",
            sourceType = SourceType.CURATED_RSS,
            websiteUrl = "https://syntax.fm"
        ),
        DiscoveredPodcast(
            title = "Darknet Diaries",
            author = "Jack Rhysider",
            feedUrl = "https://podcast.darknetdiaries.com/",
            artworkUrl = "",
            description = "True stories from the dark side of the Internet: hackers, breaches, cybercrime, and security.",
            genre = "Security",
            sourceType = SourceType.CURATED_RSS,
            websiteUrl = "https://darknetdiaries.com"
        ),
        DiscoveredPodcast(
            title = "Acquired",
            author = "Ben Gilbert & David Rosenthal",
            feedUrl = "https://feeds.transistor.fm/acquired",
            artworkUrl = "",
            description = "Every company has a story. Long-form deep dives into the playbooks behind iconic companies.",
            genre = "Business",
            sourceType = SourceType.CURATED_RSS,
            websiteUrl = "https://www.acquired.fm"
        ),
        DiscoveredPodcast(
            title = "Planet Money",
            author = "NPR",
            feedUrl = "https://feeds.npr.org/510289/podcast.xml",
            artworkUrl = "",
            description = "The economy explained through memorable storytelling, curiosity, and investigative reporting.",
            genre = "Business",
            sourceType = SourceType.CURATED_RSS,
            websiteUrl = "https://www.npr.org/sections/money/"
        ),
        DiscoveredPodcast(
            title = "Up First from NPR",
            author = "NPR",
            feedUrl = "https://feeds.npr.org/510318/podcast.xml",
            artworkUrl = "",
            description = "The three biggest stories of the day with reporting and analysis in 15 minutes every morning.",
            genre = "News",
            sourceType = SourceType.CURATED_RSS,
            websiteUrl = "https://www.npr.org/podcasts/510318/up-first"
        ),
        DiscoveredPodcast(
            title = "Global News Podcast",
            author = "BBC World Service",
            feedUrl = "https://podcasts.files.bbci.co.uk/p02nq0gn.rss",
            artworkUrl = "",
            description = "The day's top global stories delivered twice daily from BBC correspondents around the world.",
            genre = "News",
            sourceType = SourceType.CURATED_RSS,
            websiteUrl = "https://www.bbc.co.uk/programmes/p02nq0gn"
        ),
        DiscoveredPodcast(
            title = "99% Invisible",
            author = "Roman Mars",
            feedUrl = "https://feeds.simplecast.com/BqbsxVfO",
            artworkUrl = "",
            description = "A weekly exploration of the process and power of design and architecture in everyday life.",
            genre = "Design",
            sourceType = SourceType.CURATED_RSS,
            websiteUrl = "https://99percentinvisible.org"
        ),
        DiscoveredPodcast(
            title = "In Our Time",
            author = "BBC Radio 4",
            feedUrl = "https://podcasts.files.bbci.co.uk/b006qykl.rss",
            artworkUrl = "",
            description = "A world-class seminar exploring the ideas, history, philosophy, literature, and science that shaped our world.",
            genre = "History",
            sourceType = SourceType.CURATED_RSS,
            websiteUrl = "https://www.bbc.co.uk/programmes/b006qykl"
        ),
        DiscoveredPodcast(
            title = "The Rest Is History",
            author = "Goalhanger Podcasts",
            feedUrl = "https://feeds.megaphone.fm/GLT4787413333",
            artworkUrl = "",
            description = "Tom Holland and Dominic Sandbrook interrogate the past with wit, scholarship, and vivid storytelling.",
            genre = "History",
            sourceType = SourceType.CURATED_RSS,
            websiteUrl = "https://therestishistory.com"
        ),
        DiscoveredPodcast(
            title = "This American Life",
            author = "WBEZ Chicago",
            feedUrl = "https://www.thisamericanlife.org/podcast/rss.xml",
            artworkUrl = "",
            description = "Journalistic non-fiction storytelling around a compelling weekly theme.",
            genre = "Culture",
            sourceType = SourceType.CURATED_RSS,
            websiteUrl = "https://www.thisamericanlife.org"
        ),
        DiscoveredPodcast(
            title = "Search Engine",
            author = "PJ Vogt",
            feedUrl = "https://feeds.megaphone.fm/search-engine",
            artworkUrl = "",
            description = "Trying to answer the questions you might ask the internet when you cannot sleep.",
            genre = "Culture",
            sourceType = SourceType.CURATED_RSS,
            websiteUrl = "https://www.searchengine.show"
        ),
        DiscoveredPodcast(
            title = "Freakonomics, M.D.",
            author = "Bapu Jena & Freakonomics Radio",
            feedUrl = "https://feeds.simplecast.com/Bx9_hnJH",
            artworkUrl = "",
            description = "At the intersection of economics and healthcare, uncovering surprising truths in medicine.",
            genre = "Science",
            sourceType = SourceType.CURATED_RSS,
            websiteUrl = "https://freakonomics.com/series/freakonomics-md/"
        ),
        DiscoveredPodcast(
            title = "The Freakonomics Radio Book Club",
            author = "Freakonomics Radio",
            feedUrl = "https://feeds.simplecast.com/KB3PwEoc",
            artworkUrl = "",
            description = "Smart conversations with authors unpacking ideas that shape economics, science, and society.",
            genre = "Science",
            sourceType = SourceType.CURATED_RSS,
            websiteUrl = "https://freakonomics.com"
        )
    )

    val starterPacks: List<CuratedPack> = listOf(
        CuratedPack(
            id = "builders",
            title = "Builders & AI",
            subtitle = "Deep tech, web engineering & cybersecurity",
            podcasts = allPodcasts.filter { it.genre in setOf("Technology", "Security") }
        ),
        CuratedPack(
            id = "daily_brief",
            title = "Morning Briefing",
            subtitle = "Concise global news & economics",
            podcasts = allPodcasts.filter { it.genre in setOf("News", "Business") }
        ),
        CuratedPack(
            id = "ideas_design",
            title = "Ideas & Storytelling",
            subtitle = "Design, history, science & narrative craft",
            podcasts = allPodcasts.filter { it.genre in setOf("Design", "History", "Culture", "Science") }
        )
    )

    val categories: List<String> = listOf(
        "All", "Technology", "News", "Business", "Design", "History", "Science", "Security", "Culture"
    )

    override suspend fun search(
        query: String,
        config: SourceConfig,
        regionCode: String,
        limit: Int
    ): List<DiscoveredPodcast> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return allPodcasts.take(limit)
        return allPodcasts.filter {
            it.title.lowercase().contains(q) ||
                it.author.lowercase().contains(q) ||
                it.genre.lowercase().contains(q) ||
                it.description.lowercase().contains(q)
        }.take(limit)
    }

    override suspend fun topCharts(
        config: SourceConfig,
        regionCode: String,
        limit: Int
    ): List<DiscoveredPodcast> = allPodcasts.take(limit)
}
