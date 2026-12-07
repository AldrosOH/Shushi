package eu.kanade.tachiyomi.data.connection.discord

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DiscordPresenceFormatterTest {

    @Test
    fun parsesEpisodeTitleAndSeasonFromEpisodeAndAnimeTitles() {
        val crunchyrollStyle = parseSeasonAndEpisodeInfo(
            animeTitle = "Chainsaw Man",
            rawEpisodeName = "Episode 4 - RESCUE",
            episodeNumber = 4.0,
        )
        assertEquals(1, crunchyrollStyle.seasonNumber)
        assertEquals("4", crunchyrollStyle.episodeNumberText)
        assertEquals("RESCUE", crunchyrollStyle.episodeTitle)

        val seasonInAnime = parseSeasonAndEpisodeInfo(
            animeTitle = "Jujutsu Kaisen Season 2",
            rawEpisodeName = "Ep. 12: Red Scale",
            episodeNumber = 12.0,
        )
        assertEquals(2, seasonInAnime.seasonNumber)
        assertEquals("12", seasonInAnime.episodeNumberText)
        assertEquals("Red Scale", seasonInAnime.episodeTitle)

        val seasonInEpisode = parseSeasonAndEpisodeInfo(
            animeTitle = "Bleach",
            rawEpisodeName = "S2 E5 - Departure",
            episodeNumber = 5.0,
        )
        assertEquals(2, seasonInEpisode.seasonNumber)
        assertEquals("5", seasonInEpisode.episodeNumberText)
        assertEquals("Departure", seasonInEpisode.episodeTitle)
    }

    @Test
    fun omitsDuplicateTitleWhenEpisodeNameOnlyContainsEpisodeNumber() {
        val noTitle = parseSeasonAndEpisodeInfo(
            animeTitle = "One Piece",
            rawEpisodeName = "Episode 4",
            episodeNumber = 4.0,
        )
        assertEquals(1, noTitle.seasonNumber)
        assertEquals("4", noTitle.episodeNumberText)
        assertNull(noTitle.episodeTitle)

        val plainNumber = parseSeasonAndEpisodeInfo(
            animeTitle = "One Piece",
            rawEpisodeName = "4",
            episodeNumber = 4.5,
        )
        assertEquals("4.5", plainNumber.episodeNumberText)
        assertNull(plainNumber.episodeTitle)
    }

    @Test
    fun buildsWatchingOnShushiPresenceWithEpisodeNameAndSeasonDetail() {
        val withTitle = buildWatchPresenceTexts(
            animeTitle = "Chainsaw Man",
            rawEpisodeName = "Episode 4 - RESCUE",
            episodeNumber = 4.0,
            episodeNumberFallback = "4.0",
            showEpisodeTitle = true,
            showProgress = true,
            isPaused = false,
            pausedLabel = "Paused",
            customMessage = "",
            fallbackAppName = "Shushi",
            fallbackDetails = "Watching",
        )
        assertEquals("Shushi", withTitle.name)
        assertEquals("Chainsaw Man", withTitle.details)
        assertEquals("RESCUE", withTitle.state)
        assertEquals("Season 1, Episode 4", withTitle.largeText)

        val withoutTitle = buildWatchPresenceTexts(
            animeTitle = "Chainsaw Man",
            rawEpisodeName = "Episode 4",
            episodeNumber = 4.0,
            episodeNumberFallback = "4.0",
            showEpisodeTitle = true,
            showProgress = true,
            isPaused = false,
            pausedLabel = "Paused",
            customMessage = "",
            fallbackAppName = "Shushi",
            fallbackDetails = "Watching",
        )
        assertEquals("Shushi", withoutTitle.name)
        assertEquals("Chainsaw Man", withoutTitle.details)
        assertEquals("Season 1, Episode 4", withoutTitle.state)
        assertNull(withoutTitle.largeText)

        val paused = buildWatchPresenceTexts(
            animeTitle = "Chainsaw Man",
            rawEpisodeName = "Episode 4 - RESCUE",
            episodeNumber = 4.0,
            episodeNumberFallback = "4.0",
            showEpisodeTitle = true,
            showProgress = true,
            isPaused = true,
            pausedLabel = "Paused",
            customMessage = "",
            fallbackAppName = "Shushi",
            fallbackDetails = "Watching",
        )
        assertEquals("Paused · RESCUE", paused.state)
        assertEquals("Season 1, Episode 4", paused.largeText)

        val incognito = buildWatchPresenceTexts(
            animeTitle = null,
            rawEpisodeName = null,
            episodeNumber = null,
            episodeNumberFallback = null,
            showEpisodeTitle = true,
            showProgress = true,
            isPaused = false,
            pausedLabel = "Paused",
            customMessage = "",
            fallbackAppName = "Shushi",
            fallbackDetails = "Watching",
        )
        assertEquals("Shushi", incognito.name)
        assertEquals("Watching", incognito.details)
        assertNull(incognito.state)
        assertNull(incognito.largeText)
    }

    @Test
    fun extractsAndNormalizesDiscordAssetUrisWithoutDoublePrefix() {
        assertEquals(
            "mp:external/abc123/https/cdn.example.com/poster.jpg",
            extractDiscordExternalAssetUri("mp:external/abc123/https/cdn.example.com/poster.jpg"),
        )
        assertEquals(
            "mp:external/abc123/poster.jpg",
            extractDiscordExternalAssetUri("""{"external_asset_path":"external/abc123/poster.jpg"}"""),
        )
        assertNull(extractDiscordExternalAssetUri("mp:external/Not Found"))
        assertNull(extractDiscordExternalAssetUri(null))

        assertEquals(
            "mp:external/abc123/poster.jpg",
            normalizeDiscordAssetUri("mp:external/abc123/poster.jpg"),
        )
        assertEquals(
            "mp:emojis/1247521765857693698.webp?quality=lossless",
            normalizeDiscordAssetUri("emojis/1247521765857693698.webp?quality=lossless"),
        )
        assertNull(
            normalizeDiscordAssetUri("https://raw.githubusercontent.com/AldrosOH/Shushi/main/.github/assets/logo.png"),
        )
    }
}
