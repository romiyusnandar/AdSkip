package com.ryudev.adskip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdSkipCoreUnitTest {

    @Test
    fun isNewerVersion_handlesSemanticAndEqualVersionsCorrectly() {
        assertTrue(UpdateManager.isNewerVersion("2.6", "2.7"))
        assertTrue(UpdateManager.isNewerVersion("2.6", "2.6.1"))
        assertTrue(UpdateManager.isNewerVersion("2.6", "v3.0.0"))
        assertFalse(UpdateManager.isNewerVersion("2.6", "2.6"))
        assertFalse(UpdateManager.isNewerVersion("2.6", "2.6.0"))
        assertFalse(UpdateManager.isNewerVersion("2.6.0", "2.6"))
        assertFalse(UpdateManager.isNewerVersion("2.7", "2.6.9"))
        assertFalse(UpdateManager.isNewerVersion("2.6", "2.6-beta"))
    }

    @Test
    fun buildSnapshot_countsTodayAndWeeklyEventsAccurately() {
        val now = System.currentTimeMillis()
        val todayStart = SkipStatsStore.startOfDayMillis(now)
        val yesterdayMidday = SkipStatsStore.addDays(todayStart, -1) + 12L * 60 * 60 * 1000

        val events = listOf(
            SkipEventRecord(timestampMillis = todayStart + 60_000L, matchedText = "Skip", note = "Skipped 1"),
            SkipEventRecord(timestampMillis = todayStart + 120_000L, matchedText = "Skip Ad", note = "Skipped 2"),
            SkipEventRecord(timestampMillis = yesterdayMidday, matchedText = "Lewati", note = null)
        )

        val snapshot = SkipStatsStore.buildSnapshot(
            events = events,
            now = now,
            weeksToShow = 4,
            thisWeekLabel = "This Week"
        )

        assertEquals(2, snapshot.todaySummary.skipCount)
        assertEquals(listOf("Skipped 2", "Skipped 1"), snapshot.todaySummary.notes)
        assertEquals(3, snapshot.totalAllTimeInRetention)
        assertEquals(4, snapshot.weeklySummaries.size)
        assertEquals("This Week", snapshot.weeklySummaries.first().weekLabel)
        assertEquals(3, snapshot.weeklySummaries.sumOf { it.totalSkips })
    }

    @Test
    fun parseEventsJson_handlesNullNoteWithoutReturningLiteralNullString() {
        val now = System.currentTimeMillis()
        val rawJson = """
            [
                {"timestampMillis": $now, "matchedText": "Skip", "note": null},
                {"timestampMillis": $now, "matchedText": "Lewati", "note": "Valid note"}
            ]
        """.trimIndent()

        val parsed = SkipStatsStore.parseEventsJson(rawJson, now)
        assertEquals(2, parsed.size)
        assertNull(parsed[0].note)
        assertEquals("Valid note", parsed[1].note)
    }

    @Test
    fun webFallbackParsers_extractTagAndApkAssetCorrectly() {
        assertEquals(
            "v2.7",
            UpdateManager.extractTagFromReleaseUrl("https://github.com/romiyusnandar/AdSkip/releases/tag/v2.7")
        )
        assertNull(
            UpdateManager.extractTagFromReleaseUrl("https://github.com/romiyusnandar/AdSkip/releases")
        )

        val html = """
            <li><a href="/romiyusnandar/AdSkip/releases/download/v2.7/app-release.apk">app-release.apk</a></li>
        """.trimIndent()
        val asset = UpdateManager.extractApkAssetFromExpandedHtml(html)
        assertEquals(
            "https://github.com/romiyusnandar/AdSkip/releases/download/v2.7/app-release.apk" to "app-release.apk",
            asset
        )
    }

    @Test
    fun estimateSavedSeconds_handlesZeroNegativeAndPositiveCounts() {
        assertEquals(0, SkipStatsStore.estimateSavedSeconds(0))
        assertEquals(0, SkipStatsStore.estimateSavedSeconds(-3))
        assertEquals(50, SkipStatsStore.estimateSavedSeconds(5))
    }

    @Test
    fun shortsHelpers_detectAdsAndVideoEndAccurately() {
        val keywords = listOf("Sponsored", "Bersponsor", "Ad", "Iklan")

        assertTrue(AutoSkipService.isShortsAdBadgeText("Sponsored", keywords))
        assertTrue(AutoSkipService.isShortsAdBadgeText("Bersponsor · Brand", keywords))
        assertTrue(AutoSkipService.isShortsAdBadgeText("Iklan", keywords))
        assertFalse(AutoSkipService.isShortsAdBadgeText("This is a normal video about Sponsored trips", keywords))
        assertFalse(AutoSkipService.isShortsAdBadgeText("Adventure vlog", keywords))

        assertEquals(0.5f, AutoSkipService.computeProgressRatio(50f, 0f, 100f)!!, 0.001f)
        assertNull(AutoSkipService.computeProgressRatio(0f, 0f, 0f))

        assertTrue(AutoSkipService.shouldScrollShortsOnProgress(0.92f, 0.97f, true))
        assertTrue(AutoSkipService.shouldScrollShortsOnProgress(0.85f, 0.05f, true))
        assertFalse(AutoSkipService.shouldScrollShortsOnProgress(0.40f, 0.45f, false))
        assertFalse(AutoSkipService.shouldScrollShortsOnProgress(0.80f, 0.10f, false))
    }
}
