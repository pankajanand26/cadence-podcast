package com.cadence.podcast

import com.cadence.podcast.data.domain.AutoDownloadPolicyEvaluator
import com.cadence.podcast.data.domain.SkipRulesEvaluator
import com.cadence.podcast.data.domain.StreamingPolicyEvaluator
import com.cadence.podcast.data.model.AutoDownloadPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyAndSkipRulesTest {

    @Test
    fun cellularStreamingBlockedOnlyForRemoteStreamsOnMeteredActiveNetwork() {
        // Blocked when disabled on cellular metered active network without local file
        assertTrue(
            StreamingPolicyEvaluator.shouldBlockForCellular(
                hasLocalFile = false,
                audioUrl = "https://cdn.example.com/ep1.mp3",
                streamOnCellular = false,
                hasActiveNetwork = true,
                isUnmeteredNetwork = false
            )
        )

        // Allowed when cellular streaming is enabled
        assertFalse(
            StreamingPolicyEvaluator.shouldBlockForCellular(
                hasLocalFile = false,
                audioUrl = "https://cdn.example.com/ep1.mp3",
                streamOnCellular = true,
                hasActiveNetwork = true,
                isUnmeteredNetwork = false
            )
        )

        // Allowed on unmetered Wi-Fi even if cellular streaming disabled
        assertFalse(
            StreamingPolicyEvaluator.shouldBlockForCellular(
                hasLocalFile = false,
                audioUrl = "https://cdn.example.com/ep1.mp3",
                streamOnCellular = false,
                hasActiveNetwork = true,
                isUnmeteredNetwork = true
            )
        )

        // Allowed for downloaded local files, local://, or content:// URIs on cellular
        assertFalse(
            StreamingPolicyEvaluator.shouldBlockForCellular(
                hasLocalFile = true,
                audioUrl = "https://cdn.example.com/ep1.mp3",
                streamOnCellular = false,
                hasActiveNetwork = true,
                isUnmeteredNetwork = false
            )
        )
        assertFalse(
            StreamingPolicyEvaluator.shouldBlockForCellular(
                hasLocalFile = false,
                audioUrl = "content://media/external/audio/12",
                streamOnCellular = false,
                hasActiveNetwork = true,
                isUnmeteredNetwork = false
            )
        )

        // Does not misreport cellular block when offline
        assertFalse(
            StreamingPolicyEvaluator.shouldBlockForCellular(
                hasLocalFile = false,
                audioUrl = "https://cdn.example.com/ep1.mp3",
                streamOnCellular = false,
                hasActiveNetwork = false,
                isUnmeteredNetwork = false
            )
        )
    }

    @Test
    fun resolveStartPositionRespectsResumeAndSkipIntroGuards() {
        // Resumes saved progress for unplayed episodes over skipIntro
        assertEquals(
            125_000L,
            SkipRulesEvaluator.resolveStartPositionMs(
                episodePositionMs = 125_000L,
                isPlayed = false,
                durationMs = 600_000L,
                skipIntroSeconds = 30
            )
        )

        // Applies skipIntro on fresh start (or replay of played episode)
        assertEquals(
            30_000L,
            SkipRulesEvaluator.resolveStartPositionMs(
                episodePositionMs = 0L,
                isPlayed = false,
                durationMs = 600_000L,
                skipIntroSeconds = 30
            )
        )
        assertEquals(
            45_000L,
            SkipRulesEvaluator.resolveStartPositionMs(
                episodePositionMs = 590_000L,
                isPlayed = true,
                durationMs = 600_000L,
                skipIntroSeconds = 45
            )
        )

        // Guards when skipIntroSeconds >= durationMs
        assertEquals(
            0L,
            SkipRulesEvaluator.resolveStartPositionMs(
                episodePositionMs = 0L,
                isPlayed = false,
                durationMs = 20_000L,
                skipIntroSeconds = 30
            )
        )
    }

    @Test
    fun shouldSkipOutroTriggersInsideOutroWindowWithSafetyGuards() {
        // Disabled or unknown duration
        assertFalse(SkipRulesEvaluator.shouldSkipOutro(580_000L, 600_000L, 0))
        assertFalse(SkipRulesEvaluator.shouldSkipOutro(580_000L, 0L, 30))

        // Before and after 30s outro cutoff on 10m episode (cutoff = 570s)
        assertFalse(SkipRulesEvaluator.shouldSkipOutro(569_000L, 600_000L, 30))
        assertTrue(SkipRulesEvaluator.shouldSkipOutro(570_000L, 600_000L, 30))
        assertTrue(SkipRulesEvaluator.shouldSkipOutro(590_000L, 600_000L, 30))

        // Guards against outro >= duration immediately ending at 0:00
        assertFalse(SkipRulesEvaluator.shouldSkipOutro(5_000L, 20_000L, 30))
    }

    @Test
    fun autoDownloadPolicyRespectsToggleAndMetering() {
        assertFalse(AutoDownloadPolicyEvaluator.shouldAutoDownload(true, false, AutoDownloadPolicy.ALWAYS, true))
        assertFalse(AutoDownloadPolicyEvaluator.shouldAutoDownload(true, true, AutoDownloadPolicy.OFF, true))
        assertFalse(AutoDownloadPolicyEvaluator.shouldAutoDownload(true, true, AutoDownloadPolicy.WIFI_ONLY, false))
        assertTrue(AutoDownloadPolicyEvaluator.shouldAutoDownload(true, true, AutoDownloadPolicy.WIFI_ONLY, true))
        assertTrue(AutoDownloadPolicyEvaluator.shouldAutoDownload(true, true, AutoDownloadPolicy.ALWAYS, false))
    }
}
