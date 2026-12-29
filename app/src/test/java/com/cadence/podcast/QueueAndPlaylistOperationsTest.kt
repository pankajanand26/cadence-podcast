package com.cadence.podcast

import com.cadence.podcast.data.domain.PlaylistOperations
import com.cadence.podcast.data.domain.QueueOperations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueAndPlaylistOperationsTest {

    @Test
    fun addAppendsAndDeduplicatesUnlessPlayNext() {
        assertEquals(listOf("e1"), QueueOperations.add(emptyList(), "e1"))
        assertEquals(listOf("e1", "e2"), QueueOperations.add(listOf("e1"), "e2"))
        // Adding existing at end is a no-op
        assertEquals(listOf("e1", "e2"), QueueOperations.add(listOf("e1", "e2"), "e1", playNext = false))
        // playNext moves existing to front
        assertEquals(listOf("e2", "e1"), QueueOperations.add(listOf("e1", "e2"), "e2", playNext = true))
        // Blank ID ignored
        assertEquals(listOf("e1"), QueueOperations.add(listOf("e1"), "  "))
    }

    @Test
    fun moveUpDownRemoveAndClearRespectBounds() {
        val q = listOf("a", "b", "c")
        assertEquals(listOf("a", "b", "c"), QueueOperations.moveUp(q, 0))
        assertEquals(listOf("b", "a", "c"), QueueOperations.moveUp(q, 1))
        assertEquals(listOf("a", "c", "b"), QueueOperations.moveDown(q, 1))
        assertEquals(listOf("a", "b", "c"), QueueOperations.moveDown(q, 2))
        assertEquals(q, QueueOperations.move(q, -1, 1))
        assertEquals(q, QueueOperations.move(q, 1, 99))
        assertEquals(q, QueueOperations.move(q, 1, 1))
        assertEquals(listOf("a", "c"), QueueOperations.remove(q, "b"))
        assertEquals(emptyList<String>(), QueueOperations.clear())
    }

    @Test
    fun enqueuePlaylistSupportsAppendDedupeAndReplace() {
        val existing = listOf("e1", "e2")
        val playlist = listOf("e2", "e3", "e4", "e3", "")

        assertEquals(
            listOf("e1", "e2", "e3", "e4"),
            QueueOperations.enqueuePlaylist(existing, playlist, replace = false)
        )
        assertEquals(
            listOf("e2", "e3", "e4"),
            QueueOperations.enqueuePlaylist(existing, playlist, replace = true)
        )
    }

    @Test
    fun nextAfterNavigatesQueueAndFallbackCleanly() {
        assertEquals("e2", QueueOperations.nextAfter(listOf("e1", "e2", "e3"), "e1"))
        assertEquals("f1", QueueOperations.nextAfter(listOf("e1"), "e1", listOf("f1", "f2")))
        assertEquals("e1", QueueOperations.nextAfter(listOf("e1", "e2"), null))
        assertEquals("e1", QueueOperations.nextAfter(listOf("e1", "e2"), "unknown"))
        assertNull(QueueOperations.nextAfter(listOf("e1", "e2"), "e2"))
        assertNull(QueueOperations.nextAfter(emptyList(), "e1"))
    }

    @Test
    fun previousBeforeUsesHistoryFirstThenOrderedFallback() {
        assertEquals(
            "h1",
            QueueOperations.previousBefore(listOf("h0", "h1", "curr"), "curr", listOf("x", "y", "curr"))
        )
        assertEquals(
            "e1",
            QueueOperations.previousBefore(emptyList(), "e2", listOf("e1", "e2", "e3"))
        )
        assertNull(QueueOperations.previousBefore(emptyList(), "e1", listOf("e1", "e2")))
        assertNull(QueueOperations.previousBefore(emptyList(), null, emptyList()))
    }

    @Test
    fun playlistSanitizationAndEpisodeEditingWorkCorrectly() {
        assertNull(PlaylistOperations.sanitizeName("   \t  "))
        assertEquals("Morning Commute", PlaylistOperations.sanitizeName("  Morning   Commute  "))
        assertEquals(
            PlaylistOperations.MAX_NAME_LENGTH,
            PlaylistOperations.sanitizeName("A".repeat(120))!!.length
        )
        assertEquals(
            PlaylistOperations.MAX_DESCRIPTION_LENGTH,
            PlaylistOperations.sanitizeDescription("D".repeat(400)).length
        )

        val base = PlaylistOperations.addEpisode(emptyList(), "ep1")
        val withTwo = PlaylistOperations.addEpisode(base, "ep2")
        val deduped = PlaylistOperations.addEpisode(withTwo, "ep1")
        assertEquals(listOf("ep1", "ep2"), deduped)

        val withThree = PlaylistOperations.addEpisode(deduped, "ep3")
        assertEquals(listOf("ep1", "ep3", "ep2"), PlaylistOperations.moveUp(withThree, 2))
        assertEquals(listOf("ep2", "ep1", "ep3"), PlaylistOperations.moveDown(withThree, 0))
        assertEquals(listOf("ep1", "ep3"), PlaylistOperations.removeEpisode(withThree, "ep2"))
    }
}
