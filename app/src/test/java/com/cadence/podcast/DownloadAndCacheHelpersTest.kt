package com.cadence.podcast

import com.cadence.podcast.data.domain.DownloadResumeHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DownloadAndCacheHelpersTest {

    @Test
    fun rangeHeaderAndContentRangeParsingWorkForPartialAndFullResponses() {
        assertNull(DownloadResumeHelper.buildRangeHeaderValue(0L))
        assertEquals("bytes=4096-", DownloadResumeHelper.buildRangeHeaderValue(4096L))

        assertEquals(10_000L, DownloadResumeHelper.parseContentRangeTotalBytes("bytes 4096-9999/10000"))
        assertEquals(4096L, DownloadResumeHelper.parseContentRangeStartByte("bytes 4096-9999/10000"))
        assertNull(DownloadResumeHelper.parseContentRangeTotalBytes("bytes 0-100/*"))
        assertNull(DownloadResumeHelper.parseContentRangeTotalBytes(null))
    }

    @Test
    fun resolveHttpResponseAppendsOnMatching206AndResetsOn200OrMismatch() {
        val partial = DownloadResumeHelper.resolveHttpResponse(
            responseCode = 206,
            requestedOffset = 2048L,
            contentLength = 4096L,
            contentRangeHeader = "bytes 2048-6143/6144"
        )
        assertTrue(partial.appendToPartFile)
        assertEquals(2048L, partial.startByteOffset)
        assertEquals(6144L, partial.totalBytes)

        val partialFallbackLen = DownloadResumeHelper.resolveHttpResponse(
            responseCode = 206,
            requestedOffset = 1000L,
            contentLength = 500L,
            contentRangeHeader = null
        )
        assertTrue(partialFallbackLen.appendToPartFile)
        assertEquals(1000L, partialFallbackLen.startByteOffset)
        assertEquals(1500L, partialFallbackLen.totalBytes)

        val serverIgnoredRange = DownloadResumeHelper.resolveHttpResponse(
            responseCode = 200,
            requestedOffset = 2048L,
            contentLength = 8192L,
            contentRangeHeader = null
        )
        assertFalse(serverIgnoredRange.appendToPartFile)
        assertEquals(0L, serverIgnoredRange.startByteOffset)
        assertEquals(8192L, serverIgnoredRange.totalBytes)

        val mismatchedOffset = DownloadResumeHelper.resolveHttpResponse(
            responseCode = 206,
            requestedOffset = 2048L,
            contentLength = 4096L,
            contentRangeHeader = "bytes 0-4095/8192"
        )
        assertFalse(mismatchedOffset.appendToPartFile)
        assertEquals(0L, mismatchedOffset.startByteOffset)
        assertEquals(8192L, mismatchedOffset.totalBytes)
    }

    @Test
    fun computeProgressAndExtensionGuessHandleEdgeCases() {
        assertEquals(0f, DownloadResumeHelper.computeProgress(0L, 0L), 0.001f)
        assertEquals(0.5f, DownloadResumeHelper.computeProgress(1024L, 0L), 0.001f)
        assertEquals(0.99f, DownloadResumeHelper.computeProgress(10_000L, 10_000L), 0.001f)

        assertEquals("m4a", DownloadResumeHelper.guessAudioExtension("https://example.com/audio.mp4", "audio/mp4"))
        assertEquals("opus", DownloadResumeHelper.guessAudioExtension("https://example.com/track", "audio/opus"))
        assertEquals("ogg", DownloadResumeHelper.guessAudioExtension("https://example.com/feed.ogg", "application/ogg"))
        assertEquals("mp3", DownloadResumeHelper.guessAudioExtension("https://example.com/ep1.mp3", "audio/mpeg"))
    }

    @Test
    fun collectOrphanPartFilesLeavesActivePartsAndFinishedAudioUntouched() {
        val root = Files.createTempDirectory("cadence_dl_test").toFile()
        try {
            val showDir = File(root, "show1").apply { mkdirs() }
            val completedFile = File(showDir, "ep1.mp3").apply { writeText("done") }
            val activePart = File(showDir, "ep2.m4a.part").apply { writeText("active") }
            val orphanPart = File(showDir, "ep3.mp3.part").apply { writeText("stale") }

            val orphans = DownloadResumeHelper.collectOrphanPartFiles(root, setOf("ep2"))
            assertEquals(listOf(orphanPart.absolutePath), orphans.map { it.absolutePath })
            assertTrue(completedFile.exists())
            assertTrue(activePart.exists())
        } finally {
            root.deleteRecursively()
        }
    }
}
