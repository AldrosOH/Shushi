package eu.kanade.tachiyomi.ui.home

import eu.kanade.tachiyomi.data.track.anilist.AnilistRelationEntry
import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LogoSuppressionTest {

    private fun anime(
        id: Int,
        title: String,
        format: String,
    ) = HomeAnilistAnime(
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
        averageScore = 85,
        format = format,
        status = "FINISHED",
    )

    @Test
    fun normalTvSeriesAndSequelsWithColonsNeverSuppressLogo() {
        val naruto = anime(20, "Naruto", "TV")
        val shippudenRel = AnilistRelationEntry("PREQUEL", naruto)
        assertFalse(shouldSuppressSeriesLogoForMedia("TV", "Naruto", emptyList()))
        assertFalse(shouldSuppressSeriesLogoForMedia("TV", "Naruto: Shippuden", listOf(shippudenRel)))

        val mha = anime(21459, "My Hero Academia", "TV")
        assertFalse(shouldSuppressSeriesLogoForMedia("TV", "My Hero Academia", emptyList()))

        val hxh = anime(11061, "Hunter x Hunter (2011)", "TV")
        assertFalse(shouldSuppressSeriesLogoForMedia("TV", "Hunter x Hunter (2011)", emptyList()))
    }

    @Test
    fun franchiseMoviesSuppressInheritedSeriesLogoWhileStandaloneMoviesKeepIt() {
        val demonSlayerTv = anime(101922, "Demon Slayer: Kimetsu no Yaiba", "TV")
        val parentRel = AnilistRelationEntry("PARENT", demonSlayerTv)

        assertTrue(
            shouldSuppressSeriesLogoForMedia(
                format = "MOVIE",
                title = "Demon Slayer: Kimetsu no Yaiba Infinity Castle",
                relations = listOf(parentRel),
            ),
        )
        assertFalse(
            shouldSuppressSeriesLogoForMedia(
                format = "MOVIE",
                title = "Your Name.",
                relations = emptyList(),
            ),
        )
    }

    @Test
    fun tvSeasonSequelsSuppressBaseSeriesLogoWhileFirstSeasonKeepsIt() {
        val trS1 = anime(120120, "Tokyo Revengers", "TV")
        val trRel = AnilistRelationEntry("PREQUEL", trS1)

        assertFalse(shouldSuppressSeriesLogoForMedia("TV", "Tokyo Revengers", emptyList()))
        assertTrue(shouldSuppressSeriesLogoForMedia("TV", "Tokyo Revengers Season 2", listOf(trRel)))
        assertTrue(shouldSuppressSeriesLogoForMedia("TV", "Jujutsu Kaisen 2nd Season", emptyList()))
        assertTrue(shouldSuppressSeriesLogoForMedia("TV", "Attack on Titan Final Season", emptyList()))
    }
}
