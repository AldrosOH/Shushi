package eu.kanade.tachiyomi.ui.profile

import androidx.compose.runtime.Immutable
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import eu.kanade.tachiyomi.data.track.anilist.canonicalContinueTitleKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import tachiyomi.domain.anime.model.Anime

@Immutable
@Serializable
data class LikedAnimeEntry(
    val key: String,
    val anilistId: Int? = null,
    val animeId: Long? = null,
    val title: String,
    val coverUrl: String? = null,
    val year: Int? = null,
    val format: String? = null,
    val averageScore: Int? = null,
    val genres: List<String> = emptyList(),
    val likedAtMs: Long = 0L,
) {
    fun toHomeAnilistAnime(): HomeAnilistAnime? {
        val id = anilistId ?: return null
        return HomeAnilistAnime(
            id = id,
            idMal = null,
            title = title,
            romajiTitle = title,
            englishTitle = title,
            nativeTitle = null,
            bannerImage = null,
            coverImage = coverUrl,
            description = "",
            year = year,
            genres = genres,
            durationMinutes = null,
            episodes = null,
            averageScore = averageScore,
            format = format,
            status = null,
        )
    }
}

@Inject
@SingleIn(AppScope::class)
class LikedAnimeStore(
    private val uiPreferences: UiPreferences,
    private val json: Json,
) {
    private val lock = Any()
    @Volatile
    private var lastDecodeFailed = false
    private val _liked = MutableStateFlow(decode(uiPreferences.likedAnimeJson.get()))
    val liked: StateFlow<List<LikedAnimeEntry>> = _liked.asStateFlow()

    fun isLiked(anilistId: Int?, title: String, animeId: Long? = null): Boolean {
        val norm = canonicalContinueTitleKey(title)
        return _liked.value.any { entry ->
            (anilistId != null && entry.anilistId == anilistId) ||
                (animeId != null && entry.animeId == animeId) ||
                (norm.isNotEmpty() && canonicalContinueTitleKey(entry.title) == norm)
        }
    }

    fun toggleLikeLocalAnime(anime: Anime): Boolean = synchronized(lock) {
        val norm = canonicalContinueTitleKey(anime.title)
        val key = norm.ifEmpty { "local_${anime.id}" }
        val current = _liked.value.toMutableList()
        val existingIdx = current.indexOfFirst { entry ->
            entry.animeId == anime.id ||
                (norm.isNotEmpty() && canonicalContinueTitleKey(entry.title) == norm)
        }
        val added: Boolean
        if (existingIdx >= 0) {
            current.removeAt(existingIdx)
            added = false
        } else {
            current.add(
                0,
                LikedAnimeEntry(
                    key = key,
                    animeId = anime.id,
                    title = anime.title,
                    coverUrl = anime.thumbnailUrl ?: anime.backgroundUrl,
                    genres = anime.genre.orEmpty(),
                    likedAtMs = System.currentTimeMillis(),
                ),
            )
            added = true
        }
        save(current)
        added
    }

    fun toggleLike(anime: HomeAnilistAnime): Boolean = synchronized(lock) {
        val norm = canonicalContinueTitleKey(anime.title)
        val key = norm.ifEmpty { "al_${anime.id}" }
        val current = _liked.value.toMutableList()
        val existingIdx = current.indexOfFirst { entry ->
            entry.anilistId == anime.id ||
                (norm.isNotEmpty() && canonicalContinueTitleKey(entry.title) == norm)
        }
        val added: Boolean
        if (existingIdx >= 0) {
            current.removeAt(existingIdx)
            added = false
        } else {
            current.add(
                0,
                LikedAnimeEntry(
                    key = key,
                    anilistId = anime.id,
                    title = anime.title,
                    coverUrl = anime.coverImage ?: anime.bannerImage,
                    year = anime.year,
                    format = anime.format,
                    averageScore = anime.averageScore,
                    genres = anime.genres,
                    likedAtMs = System.currentTimeMillis(),
                ),
            )
            added = true
        }
        save(current)
        added
    }

    fun removeLike(key: String) = synchronized(lock) {
        val current = _liked.value.filterNot { it.key == key }
        save(current)
    }

    private fun save(entries: List<LikedAnimeEntry>) {
        val sorted = entries.sortedByDescending { it.likedAtMs }
        _liked.value = sorted
        if (lastDecodeFailed) {
            // Preserve the unreadable raw preference rather than wiping user data silently
            return
        }
        uiPreferences.likedAnimeJson.set(json.encodeToString(sorted))
    }

    private fun decode(raw: String): List<LikedAnimeEntry> {
        if (raw.isBlank()) {
            lastDecodeFailed = false
            return emptyList()
        }
        return try {
            val decoded = json.decodeFromString<List<LikedAnimeEntry>>(raw)
                .sortedByDescending { it.likedAtMs }
            lastDecodeFailed = false
            decoded
        } catch (_: Exception) {
            lastDecodeFailed = true
            emptyList()
        }
    }
}
