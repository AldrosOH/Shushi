package eu.kanade.tachiyomi.ui.player

/**
 * Lightweight bridge sharing the active anime's filler episode numbers and skip toggle
 * between the AniList detail page and the video player.
 */
object FillerSkipState {
    @Volatile
    var skipFillersEnabled: Boolean = false

    @Volatile
    var fillerEpisodeNumbers: Set<Int> = emptySet()

    fun isFillerEpisode(episodeNumber: Double): Boolean {
        if (episodeNumber <= 0.0) return false
        return episodeNumber.toInt() in fillerEpisodeNumbers
    }
}
