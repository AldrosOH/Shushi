package eu.kanade.tachiyomi.ui.home

import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import eu.kanade.tachiyomi.data.track.anilist.KitsuEpisodeMeta
import eu.kanade.tachiyomi.data.track.anilist.getAiredEpisodes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DetailEpisodeCountTest {

    private fun sampleAnime(
        format: String?,
        episodes: Int?,
        status: String? = "FINISHED",
        nextAiringEpisode: Int? = null,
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
        nextAiringEpisode = nextAiringEpisode,
        averageScore = 85,
        format = format,
        status = status,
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

    @Test
    fun ongoingSeriesWithNextAiringIgnoresExtraExternalEntries() {
        val onePieceLike = kitsuList(1180) + (1181..1184).map { num ->
            KitsuEpisodeMeta(num, "Episode $num", null, 25, null)
        }
        val count = resolveEffectiveEpisodeCount(
            anime = sampleAnime(format = "TV", episodes = null),
            targetCount = 1180,
            kitsuMeta = onePieceLike,
            nextAiringEpisode = 1181,
        )
        assertEquals(1180, count)
    }

    @Test
    fun ongoingSeriesWithoutNextAiringIgnoresEmptyPlaceholderTail() {
        val withEmptyTail = kitsuList(50) + (51..54).map { num ->
            KitsuEpisodeMeta(num, "Episode $num", null, 25, null)
        }
        val count = resolveEffectiveEpisodeCount(
            anime = sampleAnime(format = "TV", episodes = null),
            targetCount = 12,
            kitsuMeta = withEmptyTail,
            nextAiringEpisode = null,
        )
        assertEquals(50, count)
    }

    @Test
    fun ongoingAnimeUsesNextAiringEpisodeMinusOneInsteadOfPlannedTotal() {
        assertEquals(9, getAiredEpisodes(totalEpisodes = 12, nextEpisode = 10, status = "RELEASING"))
        assertEquals(0, getAiredEpisodes(totalEpisodes = 12, nextEpisode = 1, status = "RELEASING"))
        assertEquals(0, getAiredEpisodes(totalEpisodes = 12, nextEpisode = null, status = "NOT_YET_RELEASED"))
        assertEquals(25, getAiredEpisodes(totalEpisodes = 25, nextEpisode = null, status = "FINISHED"))
        // Ongoing without nextAiring schedule must not blindly claim all planned episodes aired
        assertEquals(0, getAiredEpisodes(totalEpisodes = 12, nextEpisode = null, status = "RELEASING"))

        val ongoingSeason = sampleAnime(
            format = "TV",
            episodes = 12,
            status = "RELEASING",
            nextAiringEpisode = 10,
        )
        assertEquals(
            9,
            resolveEffectiveEpisodeCount(
                anime = ongoingSeason,
                targetCount = 9,
                kitsuMeta = kitsuList(12),
                nextAiringEpisode = 10,
            ),
        )
    }
}
