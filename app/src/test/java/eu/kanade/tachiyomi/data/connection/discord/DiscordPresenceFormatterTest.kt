package eu.kanade.tachiyomi.data.connection.discord

import kotlinx.serialization.json.Json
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
        assertEquals("Chainsaw Man", withTitle.name)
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
        assertEquals("Chainsaw Man", withoutTitle.name)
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
        assertEquals(
            "mp:external/abc123/https/s4.anilist.co/poster.jpg",
            extractDiscordExternalAssetUri("mp:external/abc123/https/s4.anilist.co/poster.jpg"),
        )
        assertEquals(
            "mp:attachments/12345/67890/cover.png",
            extractDiscordExternalAssetUri("mp:attachments/12345/67890/cover.png"),
        )
        assertEquals(
            "mp:attachments/12345/67890/cover.png",
            extractDiscordExternalAssetUri("""{"id":"mp:attachments/12345/67890/cover.png"}"""),
        )
        assertNull(extractDiscordExternalAssetUri("mp:external/Not Found"))
        assertNull(extractDiscordExternalAssetUri(null))

        val wsJson = Json { ignoreUnknownKeys = true }
        val heartbeatAck = wsJson.decodeFromString<Res>("""{"op":11}""")
        assertEquals(11, heartbeatAck.op)
        assertNull(heartbeatAck.t)
        assertNull(heartbeatAck.s)
        assertNull(heartbeatAck.d)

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

    @Test
    fun normalizesAndBuildsPosterFallbackCandidates() {
        assertEquals(
            "https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx1.jpg",
            normalizePosterCandidateUrl("//s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx1.jpg"),
        )
        assertEquals(
            "https://cdn.example.com/my%20poster.jpg",
            normalizePosterCandidateUrl("https://cdn.example.com/my poster.jpg"),
        )
        assertNull(normalizePosterCandidateUrl(""))
        assertNull(normalizePosterCandidateUrl("/relative/poster.jpg"))

        assertEquals(
            listOf(
                "https://ext.cdn/poster.jpg",
                "https://s4.anilist.co/cover.jpg",
                "https://cdn.myanimelist.net/cover.jpg",
            ),
            buildPosterAssetCandidates(
                primaryUrl = "https://ext.cdn/poster.jpg",
                fallbackUrls = listOf(
                    "https://ext.cdn/poster.jpg",
                    "https://s4.anilist.co/cover.jpg",
                    "invalid-path",
                    "https://cdn.myanimelist.net/cover.jpg",
                ),
            ),
        )
        assertEquals("#", DISCORD_BUTTON_URL)
        assertEquals("abc.def.ghi", sanitizeDiscordToken(" \"abc.def.ghi\" "))
        assertEquals("", sanitizeDiscordToken("\"null\""))
        assertEquals("", sanitizeDiscordToken("undefined"))
    }
}
