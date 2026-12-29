package com.cadence.podcast

import com.cadence.podcast.data.domain.QueueOperations
import com.cadence.podcast.data.model.RepeatMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepeatQueueTest {

    @Test
    fun repeatModeCyclesThroughAllThreeStates() {
        assertEquals(RepeatMode.REPEAT_ALL, RepeatMode.OFF.next())
        assertEquals(RepeatMode.REPEAT_ONE, RepeatMode.REPEAT_ALL.next())
        assertEquals(RepeatMode.OFF, RepeatMode.REPEAT_ONE.next())
    }

    @Test
    fun mixedPodcastAndYouTubeQueuePlaysSequentiallyAndWrapsInRepeatAll() {
        val mixedQueue = listOf("pod_ep_1", "yt_bwkG8GMlc8A", "pod_ep_2", "yt_abc123XYZ00")

        // Sequential advance without looping removes finished item
        val offStep1 = QueueOperations.resolveAutoAdvance(
            queueIds = mixedQueue,
            finishedEpisodeId = "pod_ep_1",
            continuousQueuePlayback = true,
            repeatMode = RepeatMode.OFF
        )
        assertEquals("yt_bwkG8GMlc8A", offStep1.nextEpisodeId)
        assertTrue(offStep1.removeFinishedFromQueue)

        // OFF at end stops cleanly
        val offEnd = QueueOperations.resolveAutoAdvance(
            queueIds = listOf("yt_abc123XYZ00"),
            finishedEpisodeId = "yt_abc123XYZ00",
            continuousQueuePlayback = true,
            repeatMode = RepeatMode.OFF
        )
        assertNull(offEnd.nextEpisodeId)
        assertTrue(offEnd.removeFinishedFromQueue)

        // REPEAT_ALL keeps items in queue and advances sequentially
        val loopMid = QueueOperations.resolveAutoAdvance(
            queueIds = mixedQueue,
            finishedEpisodeId = "yt_bwkG8GMlc8A",
            continuousQueuePlayback = false,
            repeatMode = RepeatMode.REPEAT_ALL
        )
        assertEquals("pod_ep_2", loopMid.nextEpisodeId)
        assertFalse(loopMid.removeFinishedFromQueue)

        // REPEAT_ALL wraps from last item back to first item
        val loopWrap = QueueOperations.resolveAutoAdvance(
            queueIds = mixedQueue,
            finishedEpisodeId = "yt_abc123XYZ00",
            continuousQueuePlayback = false,
            repeatMode = RepeatMode.REPEAT_ALL
        )
        assertEquals("pod_ep_1", loopWrap.nextEpisodeId)
        assertFalse(loopWrap.removeFinishedFromQueue)

        // REPEAT_ONE replays the exact same item without removing it
        val loopOne = QueueOperations.resolveAutoAdvance(
            queueIds = mixedQueue,
            finishedEpisodeId = "yt_bwkG8GMlc8A",
            continuousQueuePlayback = false,
            repeatMode = RepeatMode.REPEAT_ONE
        )
        assertEquals("yt_bwkG8GMlc8A", loopOne.nextEpisodeId)
        assertFalse(loopOne.removeFinishedFromQueue)
    }

    @Test
    fun nextAfterAndPreviousBeforeHonorRepeatModes() {
        val queue = listOf("pod_1", "yt_1", "pod_2")

        assertNull(QueueOperations.nextAfter(queue, "pod_2", repeatMode = RepeatMode.OFF))
        assertEquals("pod_1", QueueOperations.nextAfter(queue, "pod_2", repeatMode = RepeatMode.REPEAT_ALL))
        assertEquals("yt_1", QueueOperations.nextAfter(queue, "yt_1", repeatMode = RepeatMode.REPEAT_ONE))

        assertNull(QueueOperations.previousBefore(emptyList(), "pod_1", queue, repeatMode = RepeatMode.OFF))
        assertEquals("pod_2", QueueOperations.previousBefore(emptyList(), "pod_1", queue, repeatMode = RepeatMode.REPEAT_ALL))
        assertEquals("yt_1", QueueOperations.previousBefore(emptyList(), "pod_2", queue, repeatMode = RepeatMode.REPEAT_ALL))
    }

    @Test
    fun sequentialAppendPreservesInsertionOrderAcrossSources() {
        var q = emptyList<String>()
        q = QueueOperations.add(q, "pod_1", playNext = false)
        q = QueueOperations.add(q, "yt_1", playNext = false)
        q = QueueOperations.add(q, "pod_2", playNext = false)
        q = QueueOperations.add(q, "yt_1", playNext = false) // no duplicate
        assertEquals(listOf("pod_1", "yt_1", "pod_2"), q)
    }
}
