package com.cadence.podcast.data.parser

import com.cadence.podcast.data.model.Podcast
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class OpmlEntry(
    val title: String,
    val feedUrl: String,
    val websiteUrl: String = ""
)

object OpmlProcessor {

    fun parse(opmlXml: String): List<OpmlEntry> {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val parser = factory.newPullParser()
        parser.setInput(StringReader(opmlXml.trimStart('\uFEFF')))

        val entries = mutableListOf<OpmlEntry>()
        val seenUrls = mutableSetOf<String>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name.equals("outline", ignoreCase = true)) {
                val xmlUrl = parser.getAttributeValue(null, "xmlUrl")
                    ?: parser.getAttributeValue(null, "xmlurl")
                    ?: ""
                if (xmlUrl.isNotBlank() && seenUrls.add(xmlUrl.trim().lowercase().trimEnd('/'))) {
                    val title = parser.getAttributeValue(null, "title")
                        ?: parser.getAttributeValue(null, "text")
                        ?: xmlUrl
                    val htmlUrl = parser.getAttributeValue(null, "htmlUrl") ?: ""
                    entries += OpmlEntry(
                        title = TimeUtils.decodeHtmlEntities(title.trim()),
                        feedUrl = xmlUrl.trim(),
                        websiteUrl = htmlUrl.trim()
                    )
                }
            }
            event = parser.next()
        }
        return entries
    }

    fun export(podcasts: List<Podcast>): String {
        val dateStr = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).format(Date())
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<opml version="2.0">""")
        sb.appendLine("  <head>")
        sb.appendLine("    <title>Cadence Subscriptions</title>")
        sb.appendLine("    <dateCreated>${escapeXml(dateStr)}</dateCreated>")
        sb.appendLine("  </head>")
        sb.appendLine("  <body>")
        sb.appendLine("""    <outline text="feeds">""")
        for (p in podcasts.sortedBy { it.title.lowercase() }) {
            val title = escapeXml(p.title)
            val feed = escapeXml(p.feedUrl)
            val site = escapeXml(p.websiteUrl)
            sb.appendLine("""      <outline type="rss" text="$title" title="$title" xmlUrl="$feed" htmlUrl="$site" />""")
        }
        sb.appendLine("    </outline>")
        sb.appendLine("  </body>")
        sb.appendLine("</opml>")
        return sb.toString()
    }

    private fun escapeXml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
