package eu.kanade.tachiyomi.data.track.anilist

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EpisodeMetadataMergerTest {

    @Test
    fun mergesTaizenFiftyCapWithAniZipEpisodesPastFifty() {
        val taizen = (1..50).map { n ->
            KitsuEpisodeMeta(
                number = n,
                title = "Taizen Ep $n",
                thumbnail = "https://taizen.moe/i/e/20/$n",
                durationMinutes = 23,
                synopsis = "Overview $n",
            )
        }
        val aniZip = (1..220).map { n ->
            KitsuEpisodeMeta(
                number = n,
                title = if (n == 51) "A Shadow in Darkness" else "AniZip Ep $n",
                thumbnail = "https://artworks.thetvdb.com/banners/episodes/78857/$n.jpg",
                durationMinutes = 25,
                synopsis = "AniZip overview $n",
            )
        }

        val merged = mergeEpisodeMetadata(taizen, aniZip)
        assertEquals(220, merged.size)
        assertEquals("Taizen Ep 1", merged[0].title)
        assertEquals("A Shadow in Darkness", merged[50].title)
        assertEquals("https://artworks.thetvdb.com/banners/episodes/78857/51.jpg", merged[50].thumbnail)
        assertEquals("AniZip Ep 220", merged[219].title)
    }

    @Test
    fun replacesPlaceholderTitlesAndMissingThumbnailsFromSecondarySource() {
        val taizenWithGaps = listOf(
            KitsuEpisodeMeta(1, "Episode 1", null, null, null),
            KitsuEpisodeMeta(2, "Real Title", null, 24, null),
        )
        val aniZip = listOf(
            KitsuEpisodeMeta(1, "Enter: Naruto Uzumaki!", "https://img/1.jpg", 25, "First episode"),
            KitsuEpisodeMeta(2, "Backup Title", "https://img/2.jpg", null, "Second episode"),
        )

        val merged = mergeEpisodeMetadata(taizenWithGaps, aniZip)
        assertEquals(2, merged.size)
        assertEquals("Enter: Naruto Uzumaki!", merged[0].title)
        assertEquals("https://img/1.jpg", merged[0].thumbnail)
        assertEquals(25, merged[0].durationMinutes)
        assertEquals("Real Title", merged[1].title)
        assertEquals("https://img/2.jpg", merged[1].thumbnail)
    }

    @Test
    fun detectsFiftyEpisodeTruncationAndPlaceholderOnlyResponses() {
        val fiftyItems = (1..50).map { n ->
            KitsuEpisodeMeta(n, "Ep Title $n", "https://img/$n.jpg", 24, null)
        }
        assertTrue(needsMoreEpisodeMetadata(fiftyItems, expectedCount = 220, isReleasing = false))
        assertTrue(needsMoreEpisodeMetadata(fiftyItems, expectedCount = null, isReleasing = true))

        val fullTwelve = (1..12).map { n ->
            KitsuEpisodeMeta(n, "Ep Title $n", "https://img/$n.jpg", 24, null)
        }
        assertFalse(needsMoreEpisodeMetadata(fullTwelve, expectedCount = 12, isReleasing = false))

        val emptyShells = (1..12).map { n ->
            KitsuEpisodeMeta(n, "Episode $n", null, null, null)
        }
        assertTrue(needsMoreEpisodeMetadata(emptyShells, expectedCount = 12, isReleasing = true))
        assertEquals(50, contiguousCoveredPrefix(fiftyItems))
        assertEquals(0, contiguousCoveredPrefix(emptyShells))
    }
}
