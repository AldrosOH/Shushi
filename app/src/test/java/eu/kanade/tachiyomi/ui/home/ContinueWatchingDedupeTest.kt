package eu.kanade.tachiyomi.ui.home

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import tachiyomi.domain.anime.model.AnimeCover
import tachiyomi.domain.history.model.HistoryWithRelations
import kotlin.time.Instant

class ContinueWatchingDedupeTest {

    private fun historyEntry(
        id: Long,
        animeId: Long,
        episodeId: Long,
        title: String,
        epNum: Double,
        seenAtEpochMs: Long,
    ) = HistoryWithRelations(
        id = id,
        episodeId = episodeId,
        animeId = animeId,
        customTitle = null,
        ogTitle = title,
        episodeNumber = epNum,
        seenAt = Instant.fromEpochMilliseconds(seenAtEpochMs),
        coverData = AnimeCover(
            animeId = animeId,
            sourceId = id,
            isAnimeFavorite = false,
            url = null,
            lastModified = Instant.fromEpochMilliseconds(0L),
        ),
    )

    @Test
    fun deduplicatesSameAnimeWatchedAcrossDifferentExtensionsKeepingLatest() {
        val entries = listOf(
            historyEntry(
                id = 1,
                animeId = 100L,
                episodeId = 1001L,
                title = "One Piece",
                epNum = 1.0,
                seenAtEpochMs = 1_000L,
            ),
            historyEntry(
                id = 2,
                animeId = 200L,
                episodeId = 2005L,
                title = "One Piece (Dub)",
                epNum = 5.0,
                seenAtEpochMs = 5_000L,
            ),
            historyEntry(
                id = 3,
                animeId = 300L,
                episodeId = 3002L,
                title = "Bleach",
                epNum = 2.0,
                seenAtEpochMs = 3_000L,
            ),
        )

        val groups = deduplicateHistoryByNormalizedTitle(entries)
        assertEquals(2, groups.size)
        assertEquals("one piece", groups[0].normalizedTitle)
        assertEquals(200L, groups[0].latest.animeId)
        assertEquals(listOf(200L, 100L), groups[0].relatedAnimeIds)
        assertEquals("bleach", groups[1].normalizedTitle)
    }

    @Test
    fun formatsEpisodeSubtitleAndProgressFractionAccurately() {
        val item = buildContinueWatchingUiItem(
            animeId = 1L,
            episodeId = 10L,
            relatedAnimeIds = listOf(1L),
            normalizedTitle = "one piece",
            title = "One Piece",
            episodeNumber = 1.0,
            lastSecondSeenMs = 8 * 60_000,
            totalSecondsMs = 24 * 60_000,
            thumbnailUrl = null,
            sourceCoverUrl = null,
        )

        assertEquals("Episode 1 · 16m left", item.subtitle)
        assertEquals(8f / 24f, item.progressFraction, 0.001f)
    }

    @Test
    fun omitsRemainingLabelWhenDurationUnknown() {
        val item = buildContinueWatchingUiItem(
            animeId = 1L,
            episodeId = 10L,
            relatedAnimeIds = listOf(1L),
            normalizedTitle = "one piece",
            title = "One Piece",
            episodeNumber = 3.0,
            lastSecondSeenMs = 0,
            totalSecondsMs = 0,
            thumbnailUrl = null,
            sourceCoverUrl = null,
        )

        assertNull(item.remainingLabel)
        assertEquals("Episode 3", item.subtitle)
        assertEquals(0f, item.progressFraction)
    }
}
