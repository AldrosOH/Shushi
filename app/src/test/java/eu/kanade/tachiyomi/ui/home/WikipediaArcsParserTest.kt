package eu.kanade.tachiyomi.ui.home

import eu.kanade.tachiyomi.data.track.anilist.normalizeAnimeTitle
import eu.kanade.tachiyomi.data.track.anilist.parseWikipediaSeriesOverviewArcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WikipediaArcsParserTest {

    @Test
    fun parsesDragonBallZLinkSubtitleArcsWithRanges() {
        val wikitext = """
            ==Series overview==
            {{Series overview
            | seasonT    = Season{{efn|Box set note}}
            | color1     = #314FA9
            | link1      = #Season 1: Saiyan Saga (1989–1990)
            | episodes1  = 39
            | color2     = #314fA9
            | link2      = #Season 2: Namek and Captain Ginyu Sagas (1990–1991)
            | episodes2  = 35
            | color3     = #314fA9
            | link3      = #Season 3: Frieza Saga (1991)
            | episodes3  = 33
            }}
        """.trimIndent()

        val arcs = parseWikipediaSeriesOverviewArcs(wikitext, maxEpisode = 291)
        assertEquals(3, arcs.size)
        assertEquals("Saiyan Saga", arcs[0].name)
        assertEquals("1–39", arcs[0].rangeLabel)
        assertEquals("Namek and Captain Ginyu Sagas", arcs[1].name)
        assertEquals("40–74", arcs[1].rangeLabel)
        assertEquals("Frieza Saga", arcs[2].name)
        assertEquals("75–107", arcs[2].rangeLabel)
    }

    @Test
    fun parsesOnePieceAuxAArcsAndClampsToMaxEpisode() {
        val wikitext = """
            {{Series overview
            | auxA       = Main arc title(s)
            | color1     = #2F5779
            | link1      = One Piece season 1
            | auxA1      = ''East Blue''
            | episodes1  = 61
            | color2     = #00416A
            | link2      = One Piece season 2
            | auxA2      = ''Entering into the Grand Line''
            | episodes2  = 16
            }}
        """.trimIndent()

        val arcs = parseWikipediaSeriesOverviewArcs(wikitext, maxEpisode = 70)
        assertEquals(2, arcs.size)
        assertEquals("East Blue", arcs[0].name)
        assertEquals(1, arcs[0].startEpisode)
        assertEquals(61, arcs[0].endEpisode)
        assertEquals("Entering into the Grand Line", arcs[1].name)
        assertEquals(62, arcs[1].startEpisode)
        assertEquals(70, arcs[1].endEpisode)
    }

    @Test
    fun returnsEmptyWhenOverviewOnlyHasGenericSeasonLabels() {
        val wikitext = """
            {{Series overview
            | color1    = #F77F00
            | link1     = List of Naruto episodes#Season 1 (2002–03)
            | episodes1 = 35
            | color2    = #7BB842
            | link2     = List of Naruto episodes#Season 2 (2003–04)
            | episodes2 = 48
            }}
        """.trimIndent()

        assertTrue(parseWikipediaSeriesOverviewArcs(wikitext).isEmpty())
    }

    @Test
    fun includesOngoingTemplateArcClampedToMaxEpisode() {
        val wikitext = """
            {{Series overview
            | auxA       = Main arc title(s)
            | color1     = #F28D01
            | link1      = One Piece season 21
            | auxA1      = ''Egghead''
            | episodes1  = 67
            | color2     = #5C4033
            | link2      = One Piece season 22
            | auxA2      = ''Elbaph''
            | episodes2  = {{Tmpv|One Piece season 22|Infobox television season|1|num_episodes|1}}
            }}
        """.trimIndent()

        val arcs = parseWikipediaSeriesOverviewArcs(wikitext, maxEpisode = 80)
        assertEquals(2, arcs.size)
        assertEquals("Egghead", arcs[0].name)
        assertEquals("1–67", arcs[0].rangeLabel)
        assertEquals("Elbaph", arcs[1].name)
        assertEquals("68–80", arcs[1].rangeLabel)
    }

    @Test
    fun extractsRomanNumeralSeasonNumbersForSequelMatching() {
        assertEquals(2, extractSeasonNumberFromTitle("The Apothecary Diaries II"))
        assertEquals(3, extractSeasonNumberFromTitle("The Apothecary Diaries III"))
        assertEquals(3, extractSeasonNumberFromTitle("The Apothecary Diaries 3rd Season"))
        assertEquals(3, extractSeasonNumberFromTitle("The Apothecary Diaries Season 3"))
    }

    @Test
    fun matchesStandaloneSeasonThreeKusuriyaEntryEvenWhenCallerSeasonIsOne() {
        val targets = listOf(
            "The Apothecary Diaries Season 3",
            "Kusuriya no Hitorigoto 3rd Season",
        )
        val rootNorms = targets.map(::normalizeAnimeTitle).toSet()

        val enMatch = scoreSeasonAwareCandidate(
            candidateTitle = "The Apothecary Diaries Season 3",
            seasonTargets = targets,
            rootNorms = rootNorms,
            seasonNumber = 1,
        )
        val romajiMatch = scoreSeasonAwareCandidate(
            candidateTitle = "Kusuriya no Hitorigoto 3rd Season",
            seasonTargets = targets,
            rootNorms = rootNorms,
            seasonNumber = 1,
        )
        val s2Rejected = scoreSeasonAwareCandidate(
            candidateTitle = "The Apothecary Diaries Season 2",
            seasonTargets = targets,
            rootNorms = rootNorms,
            seasonNumber = 1,
        )

        assertEquals(100, enMatch.score)
        assertEquals(100, romajiMatch.score)
        assertEquals(0, s2Rejected.score)
    }
}
