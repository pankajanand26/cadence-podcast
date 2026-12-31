package com.cadence.podcast

import com.cadence.podcast.data.domain.PlayerGuidanceHelpers
import com.cadence.podcast.data.model.Chapter
import com.cadence.podcast.data.model.TranscriptCue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerGuidanceHelpersTest {

    @Test
    fun findActiveChapterMatchesCurrentWindow() {
        val chapters = listOf(
            Chapter("Intro", 0L, 60_000L),
            Chapter("Deep Dive", 60_000L, 300_000L),
            Chapter("Outro", 300_000L, null)
        )
        assertNull(PlayerGuidanceHelpers.findActiveChapter(emptyList(), 50_000L))
        assertEquals("Intro", PlayerGuidanceHelpers.findActiveChapter(chapters, 0L)?.title)
        assertEquals("Deep Dive", PlayerGuidanceHelpers.findActiveChapter(chapters, 60_000L)?.title)
        assertEquals("Deep Dive", PlayerGuidanceHelpers.findActiveChapter(chapters, 299_999L)?.title)
        assertEquals("Outro", PlayerGuidanceHelpers.findActiveChapter(chapters, 450_000L)?.title)
    }

    @Test
    fun chapterMarkerFractionsFilterEdgesAndInvalidDurations() {
        val chapters = listOf(
            Chapter("Start", 0L),
            Chapter("Topic A", 250_000L),
            Chapter("Topic B", 750_000L),
            Chapter("End", 1_000_000L)
        )
        assertEquals(emptyList<Float>(), PlayerGuidanceHelpers.chapterMarkerFractions(chapters, 0L))
        val fractions = PlayerGuidanceHelpers.chapterMarkerFractions(chapters, 1_000_000L)
        assertEquals(listOf(0.25f, 0.75f), fractions)
    }

    @Test
    fun findActiveCueIndexAndFilterHandleLargeTranscriptsWithoutTruncation() {
        val cues = (0 until 300).map { idx ->
            TranscriptCue(
                startTimeMs = idx * 5_000L,
                endTimeMs = (idx + 1) * 5_000L - 500L,
                text = if (idx == 250) "Special quantum architecture note" else "Cue line $idx",
                speaker = if (idx % 2 == 0) "Host" else "Guest"
            )
        }
        assertEquals(-1, PlayerGuidanceHelpers.findActiveCueIndex(emptyList(), 1_000L))
        assertEquals(0, PlayerGuidanceHelpers.findActiveCueIndex(cues, 1_200L))
        // Gap fallback uses previous started cue
        assertEquals(1, PlayerGuidanceHelpers.findActiveCueIndex(cues, 9_800L))
        // Beyond old 150-cue cap still resolves and filters cleanly
        assertEquals(250, PlayerGuidanceHelpers.findActiveCueIndex(cues, 250 * 5_000L + 100L))

        val unfiltered = PlayerGuidanceHelpers.filterTranscriptCues(cues, "")
        assertEquals(300, unfiltered.size)

        val matched = PlayerGuidanceHelpers.filterTranscriptCues(cues, "quantum")
        assertEquals(listOf(250 * 5_000L), matched.map { it.startTimeMs })

        val speakerMatched = PlayerGuidanceHelpers.filterTranscriptCues(cues, "guest")
        assertEquals(150, speakerMatched.size)
    }

    @Test
    fun paginateHandlesAndroidAutoUnboundedAndPagedRequests() {
        val items = (1..25).toList()
        assertEquals(items, PlayerGuidanceHelpers.paginate(items, 0, Int.MAX_VALUE))
        assertEquals((1..10).toList(), PlayerGuidanceHelpers.paginate(items, 0, 10))
        assertEquals((11..20).toList(), PlayerGuidanceHelpers.paginate(items, 1, 10))
        assertEquals((21..25).toList(), PlayerGuidanceHelpers.paginate(items, 2, 10))
        assertEquals(emptyList<Int>(), PlayerGuidanceHelpers.paginate(items, 3, 10))
    }
}
