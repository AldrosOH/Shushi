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
    fun moviesWithDedicatedLogosKeepThemWhileExactParentDuplicatesSuppress() {
        val demonSlayerTv = anime(101922, "Demon Slayer: Kimetsu no Yaiba", "TV")
        val parentRel = AnilistRelationEntry("PARENT", demonSlayerTv)
        val tvLogo = "https://taizen.moe/i/art/35357"
        val movieLogo = "https://anipm.pk/logos/t/w3H7PDwwss5SLuMQ8UBrAProasG.webp"

        assertFalse(
            shouldSuppressSeriesLogoForMedia(
                format = "MOVIE",
                title = "Demon Slayer: Kimetsu no Yaiba Infinity Castle",
                relations = listOf(parentRel),
                resolvedLogoUrl = movieLogo,
                parentLogoUrls = setOf(tvLogo),
            ),
        )
        assertTrue(
            shouldSuppressSeriesLogoForMedia(
                format = "MOVIE",
                title = "Demon Slayer: Kimetsu no Yaiba Infinity Castle",
                relations = listOf(parentRel),
                resolvedLogoUrl = tvLogo,
                parentLogoUrls = setOf(tvLogo),
            ),
        )
        assertFalse(
            shouldSuppressSeriesLogoForMedia(
                format = "MOVIE",
                title = "Your Name.",
                relations = emptyList(),
                resolvedLogoUrl = "https://anipm.pk/logos/t/zKI7UKmsB5ywy6Rjs3wWvBfhafJ.webp",
                parentLogoUrls = emptySet(),
            ),
        )
    }

    @Test
    fun sequelSeasonsWithAniPmLogosMatchBetweenFeaturedAndDetail() {
        val rampartsS1 = anime(186497, "The Ramparts of Ice", "TV")
        val rampartsRel = AnilistRelationEntry("PREQUEL", rampartsS1)
        val sharedAniPmLogo = "https://anipm.pk/logos/t/a5okATkpmXxAClSnAjGP4ums77c.webp"
        val trS1Logo = "https://taizen.moe/i/art/41728"
        val trS2Logo = "https://anipm.pk/logos/t/eEGzmdEdVEkduO8IYsltQZo5ejO.webp"

        assertFalse(
            shouldSuppressSeriesLogoForMedia(
                format = "TV",
                title = "Tokyo Revengers",
                relations = emptyList(),
                resolvedLogoUrl = trS1Logo,
                parentLogoUrls = emptySet(),
            ),
        )
        assertFalse(
            shouldSuppressSeriesLogoForMedia(
                format = "TV",
                title = "Tokyo Revengers Season 2",
                relations = listOf(rampartsRel),
                resolvedLogoUrl = trS2Logo,
                parentLogoUrls = setOf(trS1Logo),
            ),
        )
        assertFalse(
            shouldSuppressSeriesLogoForMedia(
                format = "TV",
                title = "The Ramparts of Ice Season 2",
                relations = listOf(rampartsRel),
                resolvedLogoUrl = sharedAniPmLogo,
                parentLogoUrls = setOf(sharedAniPmLogo),
            ),
        )
    }
}
