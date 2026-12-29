package com.cadence.podcast.data.parser

import com.cadence.podcast.data.model.Chapter
import com.cadence.podcast.data.model.TranscriptCue
import org.json.JSONObject

object ChapterAndTranscriptParser {

    /**
     * Parses Podcasting 2.0 JSON Chapters format (application/json+chapters).
     */
    fun parseJsonChapters(json: String): List<Chapter> {
        return try {
            val root = JSONObject(json)
            val arr = root.optJSONArray("chapters") ?: return emptyList()
            val chapters = mutableListOf<Chapter>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val startSec = obj.optDouble("startTime", Double.NaN)
                if (startSec.isNaN()) continue
                val title = obj.optString("title").ifBlank { "Chapter ${i + 1}" }
                val img = obj.optString("img").takeIf { it.isNotBlank() }
                val url = obj.optString("url").takeIf { it.isNotBlank() }
                chapters += Chapter(
                    title = title,
                    startTimeMs = (startSec * 1000.0).toLong().coerceAtLeast(0L),
                    imageUrl = img,
                    url = url
                )
            }
            chapters.sortedBy { it.startTimeMs }.mapIndexed { idx, ch ->
                val nextStart = chapters.getOrNull(idx + 1)?.startTimeMs
                ch.copy(endTimeMs = nextStart)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Extracts clickable chapters from show notes (supports formats like "(01:56) Topic", "00:00 Intro", "1:02:30 - Closing").
     */
    fun parseChaptersFromDescription(rawDescription: String): List<Chapter> {
        val text = TimeUtils.htmlToPlainText(rawDescription)
        val regex = Regex("""(?:^|\n)\s*\(?((?:\d{1,2}:)?\d{1,2}:\d{2})\)?\s*[-–—:.)]?\s+([^\n]{3,90})""")
        val found = regex.findAll(text).mapNotNull { match ->
            val timeMs = TimeUtils.parseDurationMs(match.groupValues[1])
            val title = match.groupValues[2].trim().trimEnd('-', '–', '—')
            if (title.length < 2) null else Chapter(title = title, startTimeMs = timeMs)
        }.distinctBy { it.startTimeMs }.sortedBy { it.startTimeMs }.toList()

        if (found.size < 2) return emptyList()
        return found.mapIndexed { idx, ch ->
            ch.copy(endTimeMs = found.getOrNull(idx + 1)?.startTimeMs)
        }
    }

    /**
     * Parses SRT, WebVTT, or Podcasting 2.0 JSON transcript files into time-synced cues.
     */
    fun parseTranscript(content: String, mimeType: String?): List<TranscriptCue> {
        val trimmed = content.trimStart('\uFEFF', ' ', '\n', '\r')
        if (trimmed.isBlank()) return emptyList()
        return when {
            mimeType?.contains("json", true) == true || trimmed.startsWith("{") -> parseJsonTranscript(trimmed)
            else -> parseSrtOrVtt(trimmed)
        }
    }

    private fun parseJsonTranscript(json: String): List<TranscriptCue> {
        return try {
            val segments = JSONObject(json).optJSONArray("segments") ?: return emptyList()
            val cues = mutableListOf<TranscriptCue>()
            for (i in 0 until segments.length()) {
                val obj = segments.optJSONObject(i) ?: continue
                val startMs = (obj.optDouble("startTime", 0.0) * 1000.0).toLong()
                val endMs = (obj.optDouble("endTime", startMs / 1000.0 + 3.0) * 1000.0).toLong()
                val body = obj.optString("body").trim()
                val speaker = obj.optString("speaker").takeIf { it.isNotBlank() }
                if (body.isNotBlank()) cues += TranscriptCue(startMs, endMs, body, speaker)
            }
            cues
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseSrtOrVtt(content: String): List<TranscriptCue> {
        val cues = mutableListOf<TranscriptCue>()
        val timeLineRegex = Regex("""((?:\d{1,2}:)?\d{2}:\d{2}[,.]\d{1,3})\s*-->\s*((?:\d{1,2}:)?\d{2}:\d{2}[,.]\d{1,3})""")
        val lines = content.replace("\r\n", "\n").split("\n")
        var i = 0
        while (i < lines.size) {
            val match = timeLineRegex.find(lines[i])
            if (match != null) {
                val startMs = parseSubtitleTimeMs(match.groupValues[1])
                val endMs = parseSubtitleTimeMs(match.groupValues[2])
                i++
                val textLines = mutableListOf<String>()
                while (i < lines.size && lines[i].isNotBlank()) {
                    textLines += lines[i].trim()
                    i++
                }
                val combined = textLines.joinToString(" ").replace(Regex("<[^>]+>"), "").trim()
                if (combined.isNotBlank()) {
                    val speakerMatch = Regex("""^([A-Za-z][A-Za-z0-9 .]{1,24}):\s+(.+)$""").find(combined)
                    if (speakerMatch != null) {
                        cues += TranscriptCue(startMs, endMs, speakerMatch.groupValues[2], speakerMatch.groupValues[1])
                    } else {
                        cues += TranscriptCue(startMs, endMs, combined)
                    }
                }
            } else {
                i++
            }
        }
        return cues
    }

    private fun parseSubtitleTimeMs(raw: String): Long {
        val normalized = raw.trim().replace(',', '.')
        val secPart = normalized.substringBefore('.')
        val msPart = normalized.substringAfter('.', "0").padEnd(3, '0').take(3)
        return TimeUtils.parseDurationMs(secPart) + (msPart.toLongOrNull() ?: 0L)
    }
}
