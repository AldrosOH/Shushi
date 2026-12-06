package eu.kanade.tachiyomi.ui.home

import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import eu.kanade.tachiyomi.data.track.anilist.KitsuEpisodeMeta
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DetailEpisodeCountTest {

    private fun sampleAnime(
        format: String?,
        episodes: Int?,
    ) = HomeAnilistAnime(
        id = 178788,
        idMal = 59192,
        title = "Sample",
        romajiTitle = "Sample",
        englishTitle = "Sample",
        nativeTitle = null,
        bannerImage = null,
        coverImage = null,
        description = "",
        year = 2025,
        genres = emptyList(),
        durationMinutes = 155,
        episodes = episodes,
        averageScore = 85,
        format = format,
        status = "FINISHED",
    )

    private fun kitsuList(count: Int): List<KitsuEpisodeMeta> = (1..count).map { num ->
        KitsuEpisodeMeta(
            number = num,
            title = "Movie $num",
            thumbnail = null,
            durationMinutes = null,
            synopsis = null,
        )
    }

    @Test
    fun singleMovieIgnoresMultiPartExternalMetadata() {
        val count = resolveEffectiveEpisodeCount(
            anime = sampleAnime(format = "MOVIE", episodes = 1),
            targetCount = 1,
            kitsuMeta = kitsuList(3),
        )
        assertEquals(1, count)
    }

    @Test
    fun unreleasedMovieStaysSingleEpisode() {
        val count = resolveEffectiveEpisodeCount(
            anime = sampleAnime(format = "MOVIE", episodes = null),
            targetCount = 1,
            kitsuMeta = kitsuList(3),
        )
        assertEquals(1, count)
    }

    @Test
    fun finiteSeriesRespectsKnownEpisodeCount() {
        val count = resolveEffectiveEpisodeCount(
            anime = sampleAnime(format = "TV", episodes = 12),
            targetCount = 12,
            kitsuMeta = kitsuList(24),
        )
        assertEquals(12, count)
    }

    @Test
    fun ongoingSeriesWithUnknownTotalUsesExternalMax() {
        val count = resolveEffectiveEpisodeCount(
            anime = sampleAnime(format = "TV", episodes = null),
            targetCount = 12,
            kitsuMeta = kitsuList(150),
        )
        assertEquals(150, count)
    }
}
