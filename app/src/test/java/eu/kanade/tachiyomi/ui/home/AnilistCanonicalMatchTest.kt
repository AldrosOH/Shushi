package eu.kanade.tachiyomi.ui.home

import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import eu.kanade.tachiyomi.data.track.anilist.canonicalContinueTitleKey
import eu.kanade.tachiyomi.data.track.anilist.matchesCanonicalAnilistTitle
import eu.kanade.tachiyomi.data.track.anilist.sanitizeTitleForAnilistSearch
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AnilistCanonicalMatchTest {

    private fun anilistItem(
        id: Int,
        title: String,
        englishTitle: String? = null,
        romajiTitle: String? = null,
        nativeTitle: String? = null,
    ) = HomeAnilistAnime(
        id = id,
        idMal = null,
        title = title,
        romajiTitle = romajiTitle,
        englishTitle = englishTitle,
        nativeTitle = nativeTitle,
        bannerImage = null,
        coverImage = null,
        description = "",
        year = null,
        genres = emptyList(),
        durationMinutes = null,
        episodes = null,
        averageScore = null,
        format = "TV",
        status = "FINISHED",
    )

    @Test
    fun matchesExtensionSubDubAndSeasonVariantsAgainstAnilistTitles() {
        val chainsaw = anilistItem(id = 1, title = "Chainsaw Man", romajiTitle = "Chainsaw Man")
        val aotS2 = anilistItem(
            id = 2,
            title = "Attack on Titan Season 2",
            englishTitle = "Attack on Titan Season 2",
            romajiTitle = "Shingeki no Kyojin Season 2",
        )

        assertEquals("One Piece", sanitizeTitleForAnilistSearch("One Piece (Dub)"))
        assertEquals("Chainsaw Man", sanitizeTitleForAnilistSearch("Chainsaw Man [Sub]"))

        assertTrue(matchesCanonicalAnilistTitle(chainsaw, canonicalContinueTitleKey("Chainsaw Man (Dub)")))
        assertTrue(matchesCanonicalAnilistTitle(chainsaw, canonicalContinueTitleKey("Chainsaw Man Season 1 [Sub]")))
        assertTrue(matchesCanonicalAnilistTitle(aotS2, canonicalContinueTitleKey("Shingeki no Kyojin Season 2")))
    }

    @Test
    fun doesNotFalselyRedirectUnrelatedOrSequelTitles() {
        val naruto = anilistItem(id = 20, title = "Naruto", romajiTitle = "NARUTO")
        assertFalse(matchesCanonicalAnilistTitle(naruto, canonicalContinueTitleKey("Naruto Shippuden")))
        assertFalse(matchesCanonicalAnilistTitle(naruto, canonicalContinueTitleKey("Naruto Movie: Ninja Clash")))
        assertFalse(matchesCanonicalAnilistTitle(naruto, canonicalContinueTitleKey("Original Donghua Exclusive")))
    }

    @Test
    fun scoresSourceCandidatesStrictlyWithoutStopWordFalsePositives() {
        val blueBoxTargets = listOf("Blue Box", "Ao no Hako")
        assertTrue(scoreAnimeTitleSimilarity("Blue Box", blueBoxTargets) == 100)
        assertTrue(scoreAnimeTitleSimilarity("Blue Box (Dub)", blueBoxTargets) == 100)
        assertTrue(scoreAnimeTitleSimilarity("Ao no Exorcist", blueBoxTargets) == 0)
        assertTrue(scoreAnimeTitleSimilarity("Attack on Titan", blueBoxTargets) == 0)
        assertTrue(scoreAnimeTitleSimilarity("Attack on Titan Season 2", blueBoxTargets) == 0)
    }

    @Test
    fun seasonOneRejectsSeasonTwoVariantsForBlueBox() {
        val blueBoxTargets = listOf("Blue Box", "Ao no Hako")
        val rootNorms = setOf("blue box", "ao no hako")

        assertEquals(100, scoreSeasonAwareCandidate("Blue Box", blueBoxTargets, rootNorms, seasonNumber = 1).score)
        assertEquals(
            100,
            scoreSeasonAwareCandidate("Blue Box (Dub)", blueBoxTargets, rootNorms, seasonNumber = 1).score,
        )
        assertEquals(
            0,
            scoreSeasonAwareCandidate("Blue Box Season 2", blueBoxTargets, rootNorms, seasonNumber = 1).score,
        )
        assertEquals(
            0,
            scoreSeasonAwareCandidate("Blue Box 2nd Season", blueBoxTargets, rootNorms, seasonNumber = 1).score,
        )
        assertEquals(0, scoreSeasonAwareCandidate("Blue Box S2", blueBoxTargets, rootNorms, seasonNumber = 1).score)
        assertEquals(0, scoreSeasonAwareCandidate("Blue Box Part 2", blueBoxTargets, rootNorms, seasonNumber = 1).score)
        assertEquals(0, scoreSeasonAwareCandidate("Blue Box 2", blueBoxTargets, rootNorms, seasonNumber = 1).score)

        val season2Targets = listOf("Blue Box Season 2", "Ao no Hako Season 2")
        assertEquals(
            100,
            scoreSeasonAwareCandidate("Blue Box Season 2", season2Targets, rootNorms, seasonNumber = 2).score,
        )
        assertEquals(
            0,
            scoreSeasonAwareCandidate("Blue Box Season 1", season2Targets, rootNorms, seasonNumber = 2).score,
        )
    }

    @Test
    fun seasonThreeRejectsZeroAndMovieVariantsForJjk() {
        val jjkS3Targets = listOf(
            "Jujutsu Kaisen Season 3",
            "Jujutsu Kaisen Season 3: The Culling Game Part 1",
        )
        val rootNorms = setOf("jujutsu kaisen")

        assertEquals(
            0,
            scoreSeasonAwareCandidate("Jujutsu Kaisen 0", jjkS3Targets, rootNorms, seasonNumber = 3).score,
        )
        assertEquals(
            0,
            scoreSeasonAwareCandidate("Jujutsu Kaisen 0 Movie", jjkS3Targets, rootNorms, seasonNumber = 3).score,
        )
        assertEquals(
            0,
            scoreSeasonAwareCandidate("Jujutsu Kaisen Movie", jjkS3Targets, rootNorms, seasonNumber = 3).score,
        )
        assertEquals(
            100,
            scoreSeasonAwareCandidate("Jujutsu Kaisen Season 3", jjkS3Targets, rootNorms, seasonNumber = 3).score,
        )
    }
}
