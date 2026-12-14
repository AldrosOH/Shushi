package eu.kanade.tachiyomi.ui.profile

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ProfileStatsCalculatorTest {

    @Test
    fun computesWatchTimeSummaryAcrossPeriodWindows() {
        val nowMs = 1_760_000_000_000L
        val tenDaysAgo = nowMs - 10L * 86_400_000L
        val sixtyDaysAgo = nowMs - 60L * 86_400_000L

        val entries = listOf(
            WatchTimeAnimeInput(
                animeId = 1L,
                title = "One Piece",
                coverUrl = null,
                episodes = listOf(
                    WatchTimeEpisodeInput(
                        episodeNumber = 1.0,
                        seen = true,
                        lastSecondSeenMs = 0,
                        totalSecondsMs = 24 * 60_000,
                        seenAtMs = tenDaysAgo,
                    ),
                    WatchTimeEpisodeInput(
                        episodeNumber = 2.0,
                        seen = false,
                        lastSecondSeenMs = 12 * 60_000,
                        totalSecondsMs = 24 * 60_000,
                        seenAtMs = nowMs,
                    ),
                ),
            ),
            WatchTimeAnimeInput(
                animeId = 2L,
                title = "Bleach",
                coverUrl = null,
                episodes = listOf(
                    WatchTimeEpisodeInput(
                        episodeNumber = 1.0,
                        seen = true,
                        lastSecondSeenMs = 0,
                        totalSecondsMs = 18 * 60_000,
                        seenAtMs = sixtyDaysAgo,
                    ),
                ),
            ),
        )

        val thirtyDays = computeWatchTimeSummary(entries, windowDays = 30, nowMs = nowMs)
        assertEquals(36L, thirtyDays.totalMinutes)
        assertEquals("36m", thirtyDays.formattedTotalTime)
        assertEquals(1, thirtyDays.titlesCount)
        assertEquals(0, thirtyDays.finishedCount)
        assertEquals(50, thirtyDays.avgCompletionPercent)
        assertEquals(1, thirtyDays.mostWatched.size)
        assertEquals("One Piece", thirtyDays.mostWatched[0].title)
        assertEquals(2, thirtyDays.mostWatched[0].maxEpisodeNumber)
        assertEquals(100, thirtyDays.mostWatched[0].sharePercent)

        val ninetyDays = computeWatchTimeSummary(entries, windowDays = 90, nowMs = nowMs)
        assertEquals(54L, ninetyDays.totalMinutes)
        assertEquals("54m", ninetyDays.formattedTotalTime)
        assertEquals(2, ninetyDays.titlesCount)
        assertEquals(1, ninetyDays.finishedCount)
        assertEquals(75, ninetyDays.avgCompletionPercent)
        assertEquals(2, ninetyDays.mostWatched.size)
        assertEquals("One Piece", ninetyDays.mostWatched[0].title)
        assertEquals(67, ninetyDays.mostWatched[0].sharePercent)
        assertEquals("Bleach", ninetyDays.mostWatched[1].title)
        assertEquals(33, ninetyDays.mostWatched[1].sharePercent)
    }

    @Test
    fun formatsDurationAndRelativeTimeLabelsCleanly() {
        assertEquals("0m", formatWatchDurationLabel(0L))
        assertEquals("9m", formatWatchDurationLabel(9L))
        assertEquals("2h", formatWatchDurationLabel(120L))
        assertEquals("2h 15m", formatWatchDurationLabel(135L))

        val nowMs = 1_760_000_000_000L
        assertEquals("Just now", formatRelativeTimeLabel(nowMs - 20_000L, nowMs))
        assertEquals("19m ago", formatRelativeTimeLabel(nowMs - 19 * 60_000L, nowMs))
        assertEquals("1 hour ago", formatRelativeTimeLabel(nowMs - 3_600_000L, nowMs))
        assertEquals("5 hours ago", formatRelativeTimeLabel(nowMs - 5 * 3_600_000L, nowMs))
        assertEquals("Yesterday", formatRelativeTimeLabel(nowMs - 26 * 3_600_000L, nowMs))
    }
}
