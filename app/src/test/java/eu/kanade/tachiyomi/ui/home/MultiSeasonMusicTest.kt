package eu.kanade.tachiyomi.ui.home

import eu.kanade.tachiyomi.data.music.computeThemeSwitchCoalesceDelayMs
import eu.kanade.tachiyomi.data.music.shouldReportThemeStreamError
import eu.kanade.tachiyomi.data.track.anilist.AnilistSeasonEntry
import eu.kanade.tachiyomi.data.track.anilist.AnimeThemeSong
import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import eu.kanade.tachiyomi.ui.player.mpv.resolveSurfaceSubtitlePolicy
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MultiSeasonMusicTest {

    private fun anime(id: Int, title: String) = HomeAnilistAnime(
        id = id,
        idMal = id,
        title = title,
        romajiTitle = title,
        englishTitle = title,
        nativeTitle = null,
        bannerImage = null,
        coverImage = null,
        description = "",
        year = 2020,
        genres = emptyList(),
        durationMinutes = 24,
        episodes = 12,
        nextAiringEpisode = null,
        averageScore = 88,
        format = "TV",
        status = "FINISHED",
    )

    private fun song(label: String, title: String) = AnimeThemeSong(
        label = label,
        title = title,
        artist = "Artist",
        episodeRange = "1-12",
        searchQuery = "$title Artist",
    )

    @Test
    fun aggregatesAndFiltersSongsAcrossAllSeasons() {
        val s1 = AnilistSeasonEntry(1, anime(101922, "Demon Slayer"), 26)
        val s2a = AnilistSeasonEntry(2, anime(129874, "Demon Slayer: Mugen Train Arc"), 7, partLabel = "Part 1")
        val s2b = AnilistSeasonEntry(2, anime(142329, "Demon Slayer: Entertainment District"), 11, partLabel = "Part 2")
        val s3 = AnilistSeasonEntry(3, anime(145139, "Demon Slayer: Swordsmith Village"), 11)

        val songsByAnime = mapOf(
            101922 to listOf(song("OP 1", "Gurenge"), song("ED 1", "from the edge")),
            129874 to listOf(song("OP 1", "Akeboshi")),
            142329 to listOf(song("OP 1", "Zankyosanka"), song("OP 1", "Zankyosanka")),
            145139 to listOf(song("OP 1", "Kizuna no Kiseki")),
        )

        val merged = mergeSeasonThemeSongs(
            seasons = listOf(s1, s2a, s2b, s3),
            songsBySeasonAnimeId = songsByAnime,
        )

        assertEquals(5, merged.size)
        assertEquals(5, filterThemeSongsBySeason(merged, null).size)

        val s1Filtered = filterThemeSongsBySeason(merged, 1)
        assertEquals(listOf("Gurenge", "from the edge"), s1Filtered.map { it.title })

        val s2Filtered = filterThemeSongsBySeason(merged, 2)
        assertEquals(listOf("Akeboshi", "Zankyosanka"), s2Filtered.map { it.title })

        val s3Filtered = filterThemeSongsBySeason(merged, 3)
        assertEquals(listOf("Kizuna no Kiseki"), s3Filtered.map { it.title })

        // Songs with same OP/ED label in different seasons have distinct playback keys
        assertNotEquals(
            animeThemeSongKey(s1Filtered.first()),
            animeThemeSongKey(s3Filtered.first()),
        )
    }

    @Test
    fun ignoresRapidTrackSwitchEndFileWhileReportingRealCurrentTrackErrors() {
        assertFalse(
            shouldReportThemeStreamError(
                hasFileError = false,
                hasPendingStart = false,
                reason = "eof",
                eventGeneration = 5L,
                currentGeneration = 5L,
                hasStartedCurrentFile = false,
                activeVideoUrl = "https://v.animethemes.moe/trackB.webm",
                desiredPlaying = true,
            ),
        )
        assertFalse(
            shouldReportThemeStreamError(
                hasFileError = true,
                hasPendingStart = true,
                reason = "error",
                eventGeneration = 5L,
                currentGeneration = 5L,
                hasStartedCurrentFile = false,
                activeVideoUrl = "https://v.animethemes.moe/trackB.webm",
                desiredPlaying = true,
            ),
        )
        assertFalse(
            shouldReportThemeStreamError(
                hasFileError = true,
                hasPendingStart = false,
                reason = "stop",
                eventGeneration = 5L,
                currentGeneration = 5L,
                hasStartedCurrentFile = false,
                activeVideoUrl = "https://v.animethemes.moe/trackB.webm",
                desiredPlaying = true,
            ),
        )
        assertFalse(
            shouldReportThemeStreamError(
                hasFileError = true,
                hasPendingStart = false,
                reason = "error",
                eventGeneration = 4L,
                currentGeneration = 5L,
                hasStartedCurrentFile = false,
                activeVideoUrl = "https://v.animethemes.moe/trackB.webm",
                desiredPlaying = true,
            ),
        )
        assertTrue(
            shouldReportThemeStreamError(
                hasFileError = true,
                hasPendingStart = false,
                reason = "error",
                eventGeneration = 5L,
                currentGeneration = 5L,
                hasStartedCurrentFile = false,
                activeVideoUrl = "https://v.animethemes.moe/trackB.webm",
                desiredPlaying = true,
            ),
        )
    }

    @Test
    fun scalesSubtitlesDownInPortraitAndRestoresInLandscape() {
        val portrait = resolveSurfaceSubtitlePolicy(
            baseFontSize = 55,
            preferBlackBars = true,
            surfaceWidth = 1080,
            surfaceHeight = 2400,
        )
        assertFalse(portrait.scaleByWindow)
        assertFalse(portrait.useMargins)
        assertTrue(portrait.effectiveFontSize in 25..35)

        val landscape = resolveSurfaceSubtitlePolicy(
            baseFontSize = 55,
            preferBlackBars = true,
            surfaceWidth = 2400,
            surfaceHeight = 1080,
        )
        assertTrue(landscape.scaleByWindow)
        assertTrue(landscape.useMargins)
        assertEquals(55, landscape.effectiveFontSize)
    }

    @Test
    fun coalescesRapidMusicTrackSwitchesWithoutDelayingNormalSelection() {
        assertEquals(
            0L,
            computeThemeSwitchCoalesceDelayMs(
                timeSinceLastSwitchMs = 1_000L,
                previousTrackStillLoading = false,
            ),
        )
        assertEquals(
            180L,
            computeThemeSwitchCoalesceDelayMs(
                timeSinceLastSwitchMs = 90L,
                previousTrackStillLoading = false,
            ),
        )
        assertEquals(
            180L,
            computeThemeSwitchCoalesceDelayMs(
                timeSinceLastSwitchMs = 600L,
                previousTrackStillLoading = true,
            ),
        )
    }
}
