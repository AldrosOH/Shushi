package eu.kanade.tachiyomi.data.track.anilist

import androidx.compose.runtime.Immutable
import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.Optional
import com.apollographql.apollo.network.okHttpClient
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.dataOrElse
import eu.kanade.tachiyomi.network.interceptor.rateLimit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import mihon.graphql.anilist.AniListDailyAiringQuery
import mihon.graphql.anilist.AniListExploreCatalogQuery
import mihon.graphql.anilist.AniListHomeFeedQuery
import mihon.graphql.anilist.AniListHomeSearchQuery
import mihon.graphql.anilist.AniListMediaDetailQuery
import mihon.graphql.anilist.AniListPopularPageQuery
import mihon.graphql.anilist.AniListSeasonChainQuery
import mihon.graphql.anilist.AniListStudioCatalogQuery
import mihon.graphql.anilist.AniListTopMediaSectionQuery
import mihon.graphql.anilist.fragment.HomeMediaFragment
import mihon.graphql.anilist.type.MediaFormat
import mihon.graphql.anilist.type.MediaRelation
import mihon.graphql.anilist.type.MediaSeason
import mihon.graphql.anilist.type.MediaSort
import mihon.graphql.anilist.type.MediaStatus
import mihon.graphql.anilist.type.MediaType
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.minutes

enum class HomeTopPeriod(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    ALL_TIME("All Time"),
}

enum class HomeTopGenre(val label: String, val anilistGenre: String) {
    ROMANCE("Romance", "Romance"),
    ACTION("Action", "Action"),
    COMEDY("Comedy", "Comedy"),
    FANTASY("Fantasy", "Fantasy"),
    DRAMA("Drama", "Drama"),
    SCI_FI("Sci-Fi", "Sci-Fi"),
    SUPERNATURAL("Supernatural", "Supernatural"),
}

enum class HomeGenreSource(val label: String) {
    MAL("MAL"),
    ANILIST("AniList"),
}

enum class ExploreSortOption(
    val label: String,
    val sorts: List<MediaSort>,
) {
    POPULARITY("Popularity", listOf(MediaSort.POPULARITY_DESC)),
    SCORE("Score", listOf(MediaSort.SCORE_DESC)),
    TRENDING("Trending", listOf(MediaSort.TRENDING_DESC, MediaSort.POPULARITY_DESC)),
    NEWEST("Newest", listOf(MediaSort.START_DATE_DESC)),
    FAVOURITES("Favorites", listOf(MediaSort.FAVOURITES_DESC)),
}

@Immutable
data class ExploreCatalogFilter(
    val searchQuery: String = "",
    val yearFrom: String = "",
    val yearTo: String = "",
    val season: String? = null,
    val genres: Set<String> = emptySet(),
    val studio: String? = null,
    val formats: Set<String> = emptySet(),
    val statuses: Set<String> = emptySet(),
    val sort: ExploreSortOption = ExploreSortOption.POPULARITY,
) {
    fun activeFilterCount(): Int {
        var count = 0
        if (yearFrom.length == 4 || yearTo.length == 4) count++
        if (season != null) count++
        count += genres.size
        if (!studio.isNullOrBlank()) count++
        count += formats.size
        count += statuses.size
        return count
    }
}

@Immutable
data class ExploreCatalogPage(
    val items: List<HomeAnilistAnime> = emptyList(),
    val hasNextPage: Boolean = false,
)

@Immutable
data class HomeAnilistAnime(
    val id: Int,
    val idMal: Int?,
    val title: String,
    val romajiTitle: String?,
    val englishTitle: String?,
    val nativeTitle: String?,
    val bannerImage: String?,
    val coverImage: String?,
    val description: String,
    val year: Int?,
    val season: String? = null,
    val startMonth: Int? = null,
    val startDay: Int? = null,
    val studio: String? = null,
    val genres: List<String>,
    val durationMinutes: Int?,
    val episodes: Int?,
    val nextAiringEpisode: Int? = null,
    val averageScore: Int?,
    val format: String?,
    val status: String?,
) {
    val totalEpisodes: Int?
        get() = episodes

    fun airedEpisodes(streamingEpisodesCount: Int = 0): Int = getAiredEpisodes(
        totalEpisodes = episodes,
        nextEpisode = nextAiringEpisode,
        status = status,
        airedFallback = streamingEpisodesCount,
    )

    fun searchTitles(): List<String> {
        return listOfNotNull(englishTitle, romajiTitle, title)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    fun isInNormalizedWatchlist(watchlistNormalizedTitles: Set<String>): Boolean {
        if (watchlistNormalizedTitles.isEmpty()) return false
        return searchTitles().any { normalizeAnimeTitle(it) in watchlistNormalizedTitles }
    }
}

private val NORM_BRACKETS_REGEX = Regex("\\([^)]*\\)|\\[[^]]*]")
private val NORM_NON_ALNUM_REGEX = Regex("[^a-z0-9\\s]")
private val NORM_WHITESPACE_REGEX = Regex("\\s+")

private val CANONICAL_SEASON_ONE_REGEX = Regex("\\bseason\\s*1\\b")
private val CANONICAL_TRAILING_TAG_REGEX = Regex("\\b(?:sub|dub|subbed|dubbed|uncensored|raw|hd|tv)\\b$")

fun normalizeAnimeTitle(raw: String): String {
    return raw
        .lowercase()
        .replace(NORM_BRACKETS_REGEX, " ")
        .replace(NORM_NON_ALNUM_REGEX, " ")
        .replace(NORM_WHITESPACE_REGEX, " ")
        .trim()
}

fun getAiredEpisodes(
    totalEpisodes: Int?,
    nextEpisode: Int?,
    status: String? = null,
    airedFallback: Int = 0,
): Int {
    return when {
        status == "NOT_YET_RELEASED" -> 0
        nextEpisode != null -> (nextEpisode - 1).coerceAtLeast(0)
        status == "RELEASING" -> airedFallback.coerceAtLeast(0)
        else -> totalEpisodes ?: airedFallback.coerceAtLeast(0)
    }
}

fun canonicalContinueTitleKey(raw: String): String {
    val base = normalizeAnimeTitle(raw)
    if (base.isEmpty()) return ""
    return base
        .replace(CANONICAL_SEASON_ONE_REGEX, " ")
        .replace(CANONICAL_TRAILING_TAG_REGEX, "")
        .replace(NORM_WHITESPACE_REGEX, " ")
        .trim()
        .ifEmpty { base }
}

fun matchesCanonicalAnilistTitle(candidate: HomeAnilistAnime, targetKey: String): Boolean {
    if (targetKey.isBlank()) return false
    return canonicalContinueTitleKey(candidate.title) == targetKey ||
        candidate.englishTitle?.let { canonicalContinueTitleKey(it) == targetKey } == true ||
        candidate.romajiTitle?.let { canonicalContinueTitleKey(it) == targetKey } == true ||
        candidate.nativeTitle?.let { normalizeAnimeTitle(it) == targetKey } == true
}

internal fun sanitizeTitleForAnilistSearch(raw: String): String {
    return raw
        .replace(NORM_BRACKETS_REGEX, " ")
        .replace(NORM_WHITESPACE_REGEX, " ")
        .trim()
        .replace(CANONICAL_TRAILING_TAG_REGEX, "")
        .replace(NORM_WHITESPACE_REGEX, " ")
        .trim()
        .ifBlank { raw.trim() }
}

@Immutable
data class HomeAnilistFeed(
    val trending: List<HomeAnilistAnime> = emptyList(),
    val specialForYou: List<HomeAnilistAnime> = emptyList(),
    val popular: List<HomeAnilistAnime> = emptyList(),
    val popularHasNextPage: Boolean = true,
)

@Immutable
data class AnilistStreamingEpisode(
    val number: Int,
    val title: String,
    val thumbnail: String?,
    val site: String?,
)

@Immutable
data class KitsuEpisodeMeta(
    val number: Int,
    val title: String,
    val thumbnail: String?,
    val durationMinutes: Int?,
    val synopsis: String?,
    val airDate: String? = null,
)

@Immutable
data class AnilistRelationEntry(
    val relationType: String,
    val anime: HomeAnilistAnime,
)

@Immutable
data class AnilistSeasonEntry(
    val seasonNumber: Int,
    val anime: HomeAnilistAnime,
    val episodeCount: Int,
    val totalEpisodes: Int? = anime.episodes,
    val nextAiringEpisode: Int? = null,
    val partLabel: String? = null,
)

@Immutable
data class AnilistTrailer(
    val id: String,
    val site: String,
    val thumbnail: String?,
)

@Immutable
data class AnimeThemeSong(
    val label: String,
    val title: String,
    val artist: String?,
    val episodeRange: String?,
    val searchQuery: String,
    val videoUrl: String? = null,
    val artworkUrl: String? = null,
    val albumName: String? = null,
    val durationMs: Long? = null,
    val seasonNumber: Int? = null,
    val seasonLabel: String? = null,
    val seasonAnilistId: Int? = null,
    val seasonMalId: Int? = null,
    val seasonAnimeTitle: String? = null,
)

@Immutable
data class AnipmArtResult(
    val logoUrl: String? = null,
    val backdropUrl: String? = null,
)

@Immutable
data class AnimeArc(
    val name: String,
    val startEpisode: Int,
    val endEpisode: Int,
) {
    val rangeLabel: String
        get() = if (startEpisode == endEpisode) "$startEpisode" else "$startEpisode–$endEpisode"
}

@Immutable
data class TaizenHeroAssets(
    val logoUrl: String? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val hasEnglishLogo: Boolean = false,
    val englishLogoLikes: Int = 0,
    val nonEnglishLogoUrl: String? = null,
    val isPosterResolved: Boolean = false,
)

@Immutable
data class AnilistMediaDetail(
    val anime: HomeAnilistAnime,
    val endYear: Int?,
    val endMonth: Int?,
    val endDay: Int?,
    val popularity: Int?,
    val favourites: Int?,
    val sourceMaterial: String?,
    val countryOfOrigin: String?,
    val synonyms: List<String>,
    val trailer: AnilistTrailer? = null,
    val nextAiringEpisode: Int?,
    val nextAiringAt: Long? = null,
    val streamingEpisodes: List<AnilistStreamingEpisode>,
    val relations: List<AnilistRelationEntry>,
    val recommendations: List<HomeAnilistAnime>,
)

@Inject
@SingleIn(AppScope::class)
class AnilistDiscoveryRepository(
    networkHelper: NetworkHelper,
    private val json: Json,
) {
    private val publicClient = networkHelper.client.newBuilder()
        .rateLimit(permits = 75, period = 1.minutes)
        .build()

    private val metadataClient = networkHelper.client.newBuilder()
        .connectTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
        .dispatcher(
            okhttp3.Dispatcher().apply {
                maxRequests = 64
                maxRequestsPerHost = 16
            },
        )
        .build()

    private val kitsuClient = metadataClient

    private val graphQlClient by lazy {
        ApolloClient.Builder()
            .serverUrl("https://graphql.anilist.co")
            .okHttpClient(publicClient)
            .dispatcher(Dispatchers.IO)
            .httpExposeErrorBody(true)
            .build()
    }

    private fun <K, V> boundedMap(maxSize: Int): MutableMap<K, V> {
        return java.util.Collections.synchronizedMap(
            object : LinkedHashMap<K, V>(minOf(maxSize, 64), 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
                    return size > maxSize
                }
            },
        )
    }

    private val cacheMutex = Mutex()
    private var feedCache: HomeAnilistFeed? = null
    private val detailCache = boundedMap<Int, AnilistMediaDetail>(120)
    private val mediaDetailInFlight = ConcurrentHashMap<Int, CompletableDeferred<Result<AnilistMediaDetail>>>()
    private val kitsuEpisodesCache = boundedMap<Int, List<KitsuEpisodeMeta>>(120)
    private val kitsuAnimeIdCache = boundedMap<Int, String>(250)
    private val aniZipMappingCache = boundedMap<Int, OptionalJsonObject>(150)
    private val aniZipInFlight = ConcurrentHashMap<Int, CompletableDeferred<JsonObject?>>()
    private val seasonChainNodeCache =
        boundedMap<Int, Triple<HomeAnilistAnime, Int?, List<AnilistRelationEntry>>>(250)
    private val tvdbLogoCache = boundedMap<Int, String>(250)
    private val anipmArtCache = boundedMap<Int, AnipmArtResult>(250)
    private val anipmAltTitlesCache = boundedMap<Int, List<String>>(200)
    private val anipmInFlight = ConcurrentHashMap<Int, CompletableDeferred<AnipmArtResult?>>()
    private val animeArcsCache = boundedMap<Int, List<AnimeArc>>(150)
    private val imdbIdCache = boundedMap<Int, String>(250)
    private val detailBannerCache = boundedMap<Int, String>(250)
    private val seasonBannerCache = boundedMap<Int, String>(250)
    private val knownAnimeMetaCache = boundedMap<Int, HomeAnilistAnime>(400)
    private val jikanPosterCache = boundedMap<Int, String>(250)
    private val jikanFillerCache = boundedMap<Int, Map<Int, Pair<Boolean, Boolean>>>(150)
    private val tvMazePosterCache = boundedMap<Int, String>(250)
    private val tvMazeBackdropCache = boundedMap<Int, String>(250)
    private val itunesTrackCache = boundedMap<String, Triple<String?, String?, Long?>>(300)
    private val animeThemesCache = boundedMap<Int, List<AnimeThemeSong>>(150)
    private val animeThemesInFlight = ConcurrentHashMap<Int, CompletableDeferred<List<AnimeThemeSong>>>()
    private val logoMissUntil = ConcurrentHashMap<Int, Long>()
    private val logoBatchInFlight = ConcurrentHashMap.newKeySet<Int>()
    private val taizenHeroAssetsCache = boundedMap<Int, TaizenHeroAssets>(250)
    private val taizenInFlight = ConcurrentHashMap<Int, CompletableDeferred<Pair<TaizenHeroAssets?, String?>>>()
    private val topSectionCache = ConcurrentHashMap<Pair<Boolean, HomeTopPeriod>, List<HomeAnilistAnime>>()
    private val topGenreCache = ConcurrentHashMap<Pair<HomeTopGenre, HomeGenreSource>, List<HomeAnilistAnime>>()
    private val canonicalMatchCache = boundedMap<String, OptionalAnilistMatch>(300)

    private data class OptionalAnilistMatch(val anime: HomeAnilistAnime?)
    private data class OptionalJsonObject(val obj: JsonObject?)

    suspend fun getTopRankedSection(
        isMovie: Boolean,
        period: HomeTopPeriod,
        forceRefresh: Boolean = false,
    ): Result<List<HomeAnilistAnime>> = withContext(Dispatchers.IO) {
        val cacheKey = isMovie to period
        if (!forceRefresh) {
            topSectionCache[cacheKey]?.let { return@withContext Result.success(it) }
        }

        try {
            val items = if (!isMovie && period == HomeTopPeriod.DAILY) {
                val nowSec = (System.currentTimeMillis() / 1000L).toInt()
                val response = graphQlClient.query(
                    AniListDailyAiringQuery(
                        airingAtGreater = nowSec - 36 * 3600,
                        airingAtLesser = nowSec + 6 * 3600,
                    ),
                ).execute()
                response.dataOrElse(
                    errorLog = "AniList: Failed to load top daily animes",
                    default = { emptyList() },
                ) { data ->
                    val allowedFormats = setOf("TV", "TV_SHORT", "ONA")
                    val fromSchedules = data.schedules?.airingSchedules.orEmpty()
                        .mapNotNull { sched ->
                            val media = sched?.media ?: return@mapNotNull null
                            if (media.type != MediaType.ANIME) return@mapNotNull null
                            val frag = media.homeMediaFragment
                            if (frag.isAdult == true) return@mapNotNull null
                            val domain = frag.toDomain() ?: return@mapNotNull null
                            if (domain.format !in allowedFormats) return@mapNotNull null
                            (media.popularity ?: 0) to domain
                        }
                        .sortedByDescending { it.first }
                        .map { it.second }
                    val fallbackItems = data.fallback?.media.orEmpty().mapNotNull {
                        it?.homeMediaFragment?.toDomain()
                    }
                    (fromSchedules + fallbackItems).distinctBy { it.id }.take(18)
                }
            } else {
                val formats = if (isMovie) {
                    listOf(MediaFormat.MOVIE)
                } else {
                    listOf(MediaFormat.TV, MediaFormat.TV_SHORT, MediaFormat.ONA)
                }
                val statuses = if (!isMovie && period == HomeTopPeriod.WEEKLY) {
                    listOf(MediaStatus.RELEASING)
                } else {
                    null
                }
                val startGreater = when {
                    !isMovie && period == HomeTopPeriod.MONTHLY -> fuzzyDateDaysFromNow(-150)
                    isMovie && period == HomeTopPeriod.WEEKLY -> fuzzyDateDaysFromNow(-600)
                    isMovie && period == HomeTopPeriod.MONTHLY -> fuzzyDateDaysFromNow(-1100)
                    else -> null
                }
                val startLesser = when {
                    !isMovie && period == HomeTopPeriod.MONTHLY -> fuzzyDateDaysFromNow(14)
                    isMovie && (period == HomeTopPeriod.WEEKLY || period == HomeTopPeriod.MONTHLY) ->
                        fuzzyDateDaysFromNow(7)
                    else -> null
                }
                val sort = when {
                    period == HomeTopPeriod.ALL_TIME -> listOf(MediaSort.SCORE_DESC, MediaSort.POPULARITY_DESC)
                    period == HomeTopPeriod.MONTHLY -> listOf(MediaSort.POPULARITY_DESC, MediaSort.SCORE_DESC)
                    else -> listOf(MediaSort.TRENDING_DESC, MediaSort.POPULARITY_DESC)
                }

                val response = graphQlClient.query(
                    AniListTopMediaSectionQuery(
                        formats = Optional.present(formats),
                        statuses = Optional.presentIfNotNull(statuses),
                        startDateGreater = Optional.presentIfNotNull(startGreater),
                        startDateLesser = Optional.presentIfNotNull(startLesser),
                        sort = sort,
                        perPage = 18,
                    ),
                ).execute()
                response.dataOrElse(
                    errorLog = "AniList: Failed to load top section (isMovie=$isMovie, period=$period)",
                    default = { emptyList() },
                ) { data ->
                    data.Page?.media.orEmpty().mapNotNull { it?.homeMediaFragment?.toDomain() }
                }
            }

            if (items.isNotEmpty()) {
                rememberAnimeMetaList(items)
                topSectionCache[cacheKey] = items
            }
            Result.success(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getTopGenreSection(
        genre: HomeTopGenre,
        source: HomeGenreSource,
        forceRefresh: Boolean = false,
    ): Result<List<HomeAnilistAnime>> = withContext(Dispatchers.IO) {
        val cacheKey = genre to source
        if (!forceRefresh) {
            topGenreCache[cacheKey]?.let { return@withContext Result.success(it) }
        }

        try {
            val sort = when (source) {
                HomeGenreSource.MAL -> listOf(MediaSort.SCORE_DESC, MediaSort.FAVOURITES_DESC)
                HomeGenreSource.ANILIST -> listOf(MediaSort.TRENDING_DESC, MediaSort.POPULARITY_DESC)
            }
            val response = graphQlClient.query(
                AniListTopMediaSectionQuery(
                    formats = Optional.present(listOf(MediaFormat.TV, MediaFormat.TV_SHORT, MediaFormat.ONA)),
                    genres = Optional.present(listOf(genre.anilistGenre)),
                    sort = sort,
                    perPage = 20,
                ),
            ).execute()
            val items = response.dataOrElse(
                errorLog = "AniList: Failed to load top genre section ($genre, $source)",
                default = { emptyList() },
            ) { data ->
                val raw = data.Page?.media.orEmpty().mapNotNull { it?.homeMediaFragment?.toDomain() }
                if (source == HomeGenreSource.MAL) {
                    raw.filter { it.idMal != null }.take(18)
                } else {
                    raw.take(18)
                }
            }
            if (items.isNotEmpty()) {
                rememberAnimeMetaList(items)
                topGenreCache[cacheKey] = items
            }
            Result.success(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun fuzzyDateDaysFromNow(daysOffset: Int): Int {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.add(Calendar.DAY_OF_YEAR, daysOffset)
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return y * 10000 + m * 100 + d
    }

    suspend fun getHomeFeed(
        forceRefresh: Boolean = false,
    ): Result<HomeAnilistFeed> = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            cacheMutex.withLock { feedCache }?.let { cached ->
                return@withContext Result.success(cached)
            }
        }

        try {
            val response = graphQlClient
                .query(AniListHomeFeedQuery())
                .execute()

            val feed = response.dataOrElse(
                errorLog = "AniList: Failed to load home feed",
                default = { null },
            ) { data ->
                HomeAnilistFeed(
                    trending = data.trending?.media.orEmpty().mapNotNull { it?.homeMediaFragment?.toDomain() },
                    specialForYou = data.specialForYou?.media.orEmpty().mapNotNull {
                        it?.homeMediaFragment?.toDomain()
                    },
                    popular = data.popular?.media.orEmpty().mapNotNull { it?.homeMediaFragment?.toDomain() },
                    popularHasNextPage = data.popular?.pageInfo?.hasNextPage ?: false,
                )
            } ?: return@withContext Result.failure(IllegalStateException("Empty AniList response"))

            rememberAnimeMetaList(feed.trending + feed.specialForYou + feed.popular)
            cacheMutex.withLock {
                feedCache = feed
            }
            Result.success(feed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun rememberAnimeMeta(anime: HomeAnilistAnime?) {
        if (anime != null) {
            knownAnimeMetaCache[anime.id] = anime
        }
    }

    private fun rememberAnimeMetaList(items: List<HomeAnilistAnime>) {
        items.forEach { knownAnimeMetaCache[it.id] = it }
    }

    fun peekCachedTitleLogo(anilistId: Int): String? {
        return tvdbLogoCache[anilistId] ?: anipmArtCache[anilistId]?.logoUrl
    }

    suspend fun resolveCachedTitleLogoUrl(animeTitle: String): String? = withContext(Dispatchers.IO) {
        val raw = animeTitle.trim()
        if (raw.isBlank()) return@withContext null
        val key = canonicalContinueTitleKey(raw)
        knownAnimeMetaCache.values
            .firstOrNull { matchesCanonicalAnilistTitle(it, key) }
            ?.id
            ?.let(::peekCachedTitleLogo)
            ?.takeIf { it.isNotBlank() }
            ?.let { return@withContext it }

        val matched = findCanonicalMatch(raw) ?: return@withContext null
        peekCachedTitleLogo(matched.id)?.takeIf { it.isNotBlank() }
    }

    fun peekCachedHeroArtUrl(anilistId: Int): String? {
        return detailBannerCache[anilistId]
            ?: anipmArtCache[anilistId]?.backdropUrl?.takeUnless { it.contains("/api/anime/cover") }
            ?: taizenHeroAssetsCache[anilistId]?.backdropUrl
            ?: tvMazeBackdropCache[anilistId]
    }

    fun peekCachedImdbId(anilistId: Int): String? = imdbIdCache[anilistId]

    private fun isLogoInMissCooldown(anilistId: Int): Boolean {
        val until = logoMissUntil[anilistId] ?: return false
        if (System.currentTimeMillis() < until) return true
        logoMissUntil.remove(anilistId)
        return false
    }

    private suspend fun fetchTaizenSingleAssets(
        anilistId: Int,
        idMal: Int?,
        isMovie: Boolean = false,
    ): Pair<TaizenHeroAssets?, String?> {
        taizenHeroAssetsCache[anilistId]?.let { cached ->
            return cached to imdbIdCache[anilistId]
        }
        var isLeader = false
        val deferred = synchronized(taizenInFlight) {
            taizenInFlight.getOrPut(anilistId) {
                isLeader = true
                CompletableDeferred()
            }
        }
        if (!isLeader) {
            return deferred.await()
        }
        return try {
            val selection = "{ logo art externalIds { imdb } artwork { url type lang likes } }"
            val query = if (idMal != null) {
                "query { byId: anime(id: $anilistId) $selection byMal: anime(idMal: $idMal) $selection }"
            } else {
                "query { byId: anime(id: $anilistId) $selection }"
            }
            val payload = buildJsonObject { put("query", query) }.toString()
            val request = POST(
                url = "https://taizen.moe/api/graphql",
                body = payload.toRequestBody("application/json; charset=utf-8".toMediaType()),
            )
            val bodyStr = metadataClient.newCall(request).awaitSuccess().use { it.body.string() }
            val dataObj = json.parseToJsonElement(bodyStr).jsonObject["data"]
                ?.takeIf { it !is JsonNull }
                ?.jsonObject
            val byIdObj = dataObj?.get("byId")?.takeIf { it !is JsonNull }?.jsonObject
            val byMalObj = dataObj?.get("byMal")?.takeIf { it !is JsonNull }?.jsonObject
            val parsedById = byIdObj?.let { parseTaizenHeroAssets(it, isMovie = isMovie) }
            val parsedByMal = byMalObj?.let { parseTaizenHeroAssets(it, isMovie = isMovie) }
            val assets = parsedById?.takeIf { it.hasEnglishLogo }
                ?: parsedByMal?.takeIf { it.hasEnglishLogo }
                ?: parsedById
                ?: parsedByMal
            val imdb = extractImdbId(byIdObj) ?: extractImdbId(byMalObj)
            if (imdb != null) imdbIdCache[anilistId] = imdb
            if (assets != null) {
                taizenHeroAssetsCache.putIfAbsent(anilistId, assets)
            }
            val result = assets to imdb
            deferred.complete(result)
            result
        } catch (e: CancellationException) {
            taizenInFlight.remove(anilistId, deferred)
            deferred.complete(null to null)
            throw e
        } catch (_: Exception) {
            deferred.complete(null to null)
            null to null
        } finally {
            taizenInFlight.remove(anilistId, deferred)
        }
    }

    /**
     * Fetches anime logo & horizontal backdrop from `anipm` (`/api/anime/art`), keeping TV vs
     * movie type filtering strict and rejecting cover thumbnails as backdrops.
     */
    suspend fun fetchAnipmArt(
        anilistId: Int,
        idMal: Int? = null,
        anime: HomeAnilistAnime? = null,
        forceRefresh: Boolean = false,
    ): AnipmArtResult? = withContext(Dispatchers.IO) {
        if (anime != null) rememberAnimeMeta(anime)
        if (!forceRefresh) {
            anipmArtCache[anilistId]?.let { return@withContext it }
        }

        var isLeader = false
        val deferred = synchronized(anipmInFlight) {
            anipmInFlight.getOrPut(anilistId) {
                isLeader = true
                CompletableDeferred()
            }
        }
        if (!isLeader) {
            return@withContext deferred.await()
        }

        try {
            val resolvedAnime = anime
                ?: knownAnimeMetaCache[anilistId]
                ?: cacheMutex.withLock { detailCache[anilistId]?.anime }
                ?: seasonChainNodeCache[anilistId]?.first
                ?: getMediaDetail(anilistId).getOrNull()?.anime
            resolvedAnime?.let(::rememberAnimeMeta)
            if (resolvedAnime == null) {
                deferred.complete(null)
                return@withContext null
            }

            val primaryEnglish = resolvedAnime.englishTitle?.trim()?.takeIf { it.isNotBlank() }
            val fallbackTitle = resolvedAnime.title.trim().takeIf { it.isNotBlank() }
            val checkTitle = primaryEnglish ?: fallbackTitle
            // Never strip sequel/movie subtitles into base Season 1 titles (keeps Season 2 & Movie logos distinct)
            val allowSanitizedFallback = resolvedAnime.format != "MOVIE" && !isSequelSeasonTitle(checkTitle)
            val sanitizedPrimary = if (allowSanitizedFallback) {
                checkTitle?.let(
                    ::sanitizeTitleForAnilistSearch,
                )
            } else {
                null
            }
            val rawCandidates = listOfNotNull(
                primaryEnglish,
                sanitizedPrimary,
                fallbackTitle,
                if (allowSanitizedFallback) fallbackTitle?.let(::sanitizeTitleForAnilistSearch) else null,
            ).filter { it.isNotBlank() }.distinct()

            val yearStr = resolvedAnime.year?.toString()
            val typeStr = when (resolvedAnime.format) {
                "TV", "TV_SHORT", "ONA" -> "TV"
                "MOVIE" -> "MOVIE"
                "OVA" -> "OVA"
                "SPECIAL" -> "SPECIAL"
                else -> null
            }

            suspend fun queryArt(titleQuery: String, year: String? = null, type: String? = null): AnipmArtResult? {
                return try {
                    val encodedTitle = URLEncoder.encode(titleQuery, "UTF-8")
                    val url = buildString {
                        append("https://anipm.pk/api/anime/art?title=").append(encodedTitle)
                        if (!year.isNullOrBlank()) append("&year=").append(URLEncoder.encode(year, "UTF-8"))
                        if (!type.isNullOrBlank()) append("&type=").append(URLEncoder.encode(type, "UTF-8"))
                        append("&v=5")
                    }
                    val body = metadataClient.newCall(GET(url)).awaitSuccess().use { it.body.string() }
                    parseAnipmArtJson(body)?.let { art ->
                        art.copy(
                            backdropUrl = art.backdropUrl?.takeUnless { it.contains("/api/anime/cover") },
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }

            var bestArt: AnipmArtResult? = null
            val firstTitle = rawCandidates.firstOrNull()
            if (firstTitle != null && (yearStr != null || typeStr != null)) {
                val firstWithMeta = queryArt(firstTitle, yearStr, typeStr)
                if (firstWithMeta != null && !firstWithMeta.logoUrl.isNullOrBlank()) {
                    anipmArtCache[anilistId] = firstWithMeta
                    deferred.complete(firstWithMeta)
                    return@withContext firstWithMeta
                }
                if (firstWithMeta != null && !firstWithMeta.backdropUrl.isNullOrBlank()) {
                    bestArt = firstWithMeta
                }
            }

            // Keep `type` pinned on TMDB text search so TV series don't match Movie variants
            for (candidate in rawCandidates) {
                val res = queryArt(candidate, type = typeStr) ?: continue
                bestArt = if (bestArt == null) {
                    res
                } else {
                    AnipmArtResult(
                        logoUrl = bestArt.logoUrl ?: res.logoUrl,
                        backdropUrl = bestArt.backdropUrl ?: res.backdropUrl,
                    )
                }
                if (!bestArt.logoUrl.isNullOrBlank()) break
            }

            if (bestArt != null) {
                anipmArtCache[anilistId] = bestArt
            }
            deferred.complete(bestArt)
            bestArt
        } catch (e: CancellationException) {
            anipmInFlight.remove(anilistId, deferred)
            deferred.complete(null)
            throw e
        } catch (_: Exception) {
            deferred.complete(null)
            null
        } finally {
            anipmInFlight.remove(anilistId, deferred)
        }
    }

    /**
     * Resolves an English logo accurately across all anime:
     * 1) For explicit sequel titles (`Season 2`, `2nd Season`, `Final Season`, etc.), query `anipm`
     *    first with the exact season title & year so season-specific logos (e.g. Tokyo Revengers
     *    Season 2) appear while Fanart/Taizen show-level Season 1 logos don't leak onto sequels
     *    without dedicated artwork.
     * 2) Otherwise prefers exact AniList-ID Fanart/Taizen format-matched English clearlogos
     *    (`HDTVLOGO`/`CLEARLOGO` for series vs `HDMOVIELOGO`/`MOVIELOGO`/`CLEARLOGO` for movies),
     *    falling back to `anipm` (`/api/anime/art` with `type=MOVIE` or `TV`) so movies and shows
     *    without Fanart English clearlogos still get their dedicated logos.
     */
    suspend fun getAnimeTitleLogo(
        anilistId: Int,
        idMal: Int? = null,
        anime: HomeAnilistAnime? = null,
        forceRefresh: Boolean = false,
    ): String? = withContext(Dispatchers.IO) {
        if (anime != null) rememberAnimeMeta(anime)
        val resolvedAnime = anime
            ?: knownAnimeMetaCache[anilistId]
            ?: cacheMutex.withLock { detailCache[anilistId]?.anime }
            ?: seasonChainNodeCache[anilistId]?.first

        if (!forceRefresh) {
            tvdbLogoCache[anilistId]?.let { return@withContext it }
            if (isLogoInMissCooldown(anilistId)) return@withContext null
        }

        val checkTitle = resolvedAnime?.englishTitle ?: resolvedAnime?.title
        val isSequelTitle = checkTitle != null && isSequelSeasonTitle(checkTitle)
        val isMovie = resolvedAnime?.format == "MOVIE"
        val effectiveMal = idMal ?: resolvedAnime?.idMal

        if (isSequelTitle) {
            val sequelArt = fetchAnipmArt(
                anilistId = anilistId,
                idMal = effectiveMal,
                anime = resolvedAnime,
                forceRefresh = forceRefresh,
            )
            val sequelLogo = sequelArt?.logoUrl
            if (!sequelLogo.isNullOrBlank()) {
                tvdbLogoCache[anilistId] = sequelLogo
                logoMissUntil.remove(anilistId)
                return@withContext sequelLogo
            }
            logoMissUntil[anilistId] = System.currentTimeMillis() + LOGO_MISS_TTL_MS
            return@withContext null
        }

        // Prefer community-verified Taizen lang="en" logos (likes >= 1, e.g. classic Bleach `likes=11`),
        // otherwise prefer AniPM (avoids unrated/likes=0 Taizen uploads mis-tagged as "en" like Firefly Wedding).
        val (taizenAssets, _) = fetchTaizenSingleAssets(
            anilistId = anilistId,
            idMal = effectiveMal,
            isMovie = isMovie,
        )
        val hasVerifiedTaizenLogo = taizenAssets?.hasEnglishLogo == true &&
            !taizenAssets.logoUrl.isNullOrBlank() &&
            taizenAssets.englishLogoLikes >= 1
        if (hasVerifiedTaizenLogo) {
            val taizenLogo = taizenAssets.logoUrl!!
            tvdbLogoCache[anilistId] = taizenLogo
            logoMissUntil.remove(anilistId)
            return@withContext taizenLogo
        }

        val art = fetchAnipmArt(
            anilistId = anilistId,
            idMal = effectiveMal,
            anime = resolvedAnime,
            forceRefresh = forceRefresh,
        )
        val anipmLogo = art?.logoUrl
        if (!anipmLogo.isNullOrBlank()) {
            tvdbLogoCache[anilistId] = anipmLogo
            logoMissUntil.remove(anilistId)
            return@withContext anipmLogo
        }

        val fallbackTaizenLogo = taizenAssets?.takeIf { it.hasEnglishLogo }?.logoUrl
        if (!fallbackTaizenLogo.isNullOrBlank()) {
            tvdbLogoCache[anilistId] = fallbackTaizenLogo
            logoMissUntil.remove(anilistId)
            return@withContext fallbackTaizenLogo
        }

        logoMissUntil[anilistId] = System.currentTimeMillis() + LOGO_MISS_TTL_MS
        null
    }

    /**
     * Resolves a full-height 16:9 widescreen banner (`Taizen SHOW4KBACKGROUND/SHOWBACKGROUND`,
     * `anipm /banners/`, or `TVMaze background`) before falling back to AniList's narrow 400px strip.
     */
    suspend fun getDetailBannerUrl(
        anime: HomeAnilistAnime,
        forceRefresh: Boolean = false,
    ): String? = withContext(Dispatchers.IO) {
        rememberAnimeMeta(anime)
        if (!forceRefresh) {
            detailBannerCache[anime.id]?.let { return@withContext it }
        }

        val isMovie = anime.format == "MOVIE"
        val (taizenAssets, anipmArt) = coroutineScope {
            val tz = async {
                if (!forceRefresh) {
                    taizenHeroAssetsCache[anime.id]
                } else {
                    null
                } ?: fetchTaizenSingleAssets(anime.id, anime.idMal, isMovie = isMovie).first
            }
            val ap = async {
                fetchAnipmArt(
                    anilistId = anime.id,
                    idMal = anime.idMal,
                    anime = anime,
                    forceRefresh = forceRefresh,
                )
            }
            tz.await() to ap.await()
        }

        val isSequelOrMovie = isMovie ||
            listOfNotNull(anime.title, anime.englishTitle, anime.romajiTitle).any { t ->
                SEQUEL_BANNER_HINT_REGEX.containsMatchIn(t)
            }

        val hdBanner = if (isSequelOrMovie) {
            // For sequels & movies, prefer per-entry banners over shared franchise TVDB show backdrops
            anipmArt?.backdropUrl
                ?: anime.bannerImage?.takeIf { it.isNotBlank() }
                ?: taizenAssets?.backdropUrl
                ?: tvMazeBackdropCache[anime.id]
                ?: fetchTvMazeBackdrop(
                    anilistId = anime.id,
                    imdbId = imdbIdCache[anime.id],
                    searchTitles = anime.searchTitles(),
                )
        } else {
            taizenAssets?.backdropUrl
                ?: anipmArt?.backdropUrl
                ?: tvMazeBackdropCache[anime.id]
                ?: fetchTvMazeBackdrop(
                    anilistId = anime.id,
                    imdbId = imdbIdCache[anime.id],
                    searchTitles = anime.searchTitles(),
                )
        }
        val finalBanner = hdBanner ?: anime.bannerImage
        if (!finalBanner.isNullOrBlank()) {
            detailBannerCache[anime.id] = finalBanner
        }
        finalBanner
    }

    /**
     * Resolves a season-specific banner for Season 2+ selections without overwriting them
     * with show-level TVDB/TVMaze backdrops shared across all seasons.
     */
    suspend fun getSeasonBannerUrl(
        anime: HomeAnilistAnime,
        isRootSeason: Boolean,
    ): String? = withContext(Dispatchers.IO) {
        if (isRootSeason) {
            return@withContext getDetailBannerUrl(anime = anime, forceRefresh = false)
        }
        seasonBannerCache[anime.id]?.let { return@withContext it }
        rememberAnimeMeta(anime)

        val anipmArt = fetchAnipmArt(
            anilistId = anime.id,
            idMal = anime.idMal,
            anime = anime,
            forceRefresh = false,
        )
        val seasonBanner = anipmArt?.backdropUrl
            ?: anime.bannerImage?.takeIf { it.isNotBlank() }
            ?: anime.coverImage?.takeIf { it.isNotBlank() }
            ?: getDetailBannerUrl(anime = anime, forceRefresh = false)

        if (!seasonBanner.isNullOrBlank()) {
            seasonBannerCache[anime.id] = seasonBanner
        }
        seasonBanner
    }

    private suspend fun fetchTvMazeBackdrop(
        anilistId: Int,
        imdbId: String?,
        searchTitles: List<String>,
    ): String? {
        tvMazeBackdropCache[anilistId]?.let { return it }
        fetchTvMazeAltAndMainPoster(anilistId, imdbId, searchTitles)
        return tvMazeBackdropCache[anilistId]
    }

    private suspend fun fetchTvMazeAltAndMainPoster(
        anilistId: Int,
        imdbId: String?,
        searchTitles: List<String>,
    ): Pair<String?, String?> {
        tvMazePosterCache[anilistId]?.let { return it to it }
        suspend fun queryShowJson(url: String): JsonObject? {
            return try {
                val body = metadataClient.newCall(GET(url)).awaitSuccess().use { it.body.string() }
                json.parseToJsonElement(body).takeIf { it !is JsonNull }?.jsonObject
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }

        val byImdb = imdbId?.let { id ->
            queryShowJson("https://api.tvmaze.com/lookup/shows?imdb=$id")
        }
        val showObj = byImdb ?: run {
            val cleanQuery = searchTitles.firstOrNull { it.isNotBlank() }?.let { query ->
                URLEncoder.encode(query, "UTF-8")
            }
            val searched = cleanQuery?.let { q ->
                queryShowJson("https://api.tvmaze.com/singlesearch/shows?q=$q")
            }
            val type = searched?.get("type")?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
            val name = searched?.get("name")?.takeIf { it !is JsonNull }?.jsonPrimitive?.content.orEmpty()
            val extImdb = searched?.get("externals")?.takeIf { it !is JsonNull }?.jsonObject
                ?.get("imdb")?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
            val matchesImdb = imdbId != null && extImdb == imdbId
            val matchesAnimeType = type.equals("Animation", ignoreCase = true) &&
                searchTitles.any { t ->
                    val n1 = normalizeAnimeTitle(t)
                    val n2 = normalizeAnimeTitle(name)
                    n1.isNotBlank() && n2.isNotBlank() && (n1 == n2 || n1.contains(n2) || n2.contains(n1))
                }
            searched?.takeIf { matchesImdb || matchesAnimeType }
        }

        val showId = showObj?.get("id")?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull
        val mainOriginal = showObj?.get("image")?.takeIf { it !is JsonNull }?.jsonObject
            ?.get("original")?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
            ?.trim()
            ?.takeIf { it.isNotBlank() }

        val (bestAltOrHdPoster, bestBackdrop) = showId?.let { id ->
            try {
                val imgsBody = metadataClient.newCall(GET("https://api.tvmaze.com/shows/$id/images"))
                    .awaitSuccess().use { it.body.string() }
                parseTvMazeBestPosterUrl(imgsBody) to parseTvMazeBestBackdropUrl(imgsBody)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null to null
            }
        } ?: (null to null)

        if (bestBackdrop != null) {
            tvMazeBackdropCache[anilistId] = bestBackdrop
        }
        val chosen = bestAltOrHdPoster ?: mainOriginal
        if (chosen != null) {
            tvMazePosterCache[anilistId] = chosen
        }
        return bestAltOrHdPoster to mainOriginal
    }

    private suspend fun resolveFeaturedHdPoster(
        anilistId: Int,
        malId: Int?,
        imdbId: String?,
        taizenPosterUrl: String?,
        searchTitles: List<String>,
    ): String? {
        val metahubLarge = imdbId?.let { "https://images.metahub.space/poster/large/$it/img" }
        val (tvMazeAlt, tvMazeMain) = fetchTvMazeAltAndMainPoster(
            anilistId = anilistId,
            imdbId = imdbId,
            searchTitles = searchTitles,
        )
        // Prefer 2K/4K TVMaze alt poster (main=false, >=900x1200) -> Taizen 1000x1426 alt TVPOSTER
        // -> Anipm flagship 960x1440 alt portrait -> TVMaze main original (>=220KB) -> Metahub -> MAL
        if (tvMazeAlt != null) {
            return tvMazeAlt
        }
        if (!taizenPosterUrl.isNullOrBlank()) {
            return taizenPosterUrl
        }
        ANIPM_FLAGSHIP_ALT_PORTRAITS[anilistId]?.let { portraitUrl ->
            if (headContentLength(portraitUrl) != null) return portraitUrl
        }
        if (tvMazeMain != null) {
            val sizeBytes = headContentLength(tvMazeMain) ?: 0L
            if (sizeBytes >= 220_000L) {
                return tvMazeMain
            }
        }
        if (metahubLarge != null && headContentLength(metahubLarge) != null) return metahubLarge
        if (malId != null) {
            jikanPosterCache[malId]?.let { return it }
            val fallback = fetchMalHtmlPosterUrl(malId) ?: fetchJikanPosterUrlFast(malId)
            if (!fallback.isNullOrBlank()) {
                jikanPosterCache[malId] = fallback
                return fallback
            }
        }
        return tvMazeMain
    }

    /**
     * Fetches episode filler/recap flags from MyAnimeList episode pages keyed by episode number.
     * Value is `isFiller to isRecap`. Only episodes with at least one flag true are stored.
     * Calls [onChunk] immediately as each 100-episode page loads so badges appear progressively.
     */
    suspend fun getEpisodeFillerFlags(
        idMal: Int?,
        onChunk: (Map<Int, Pair<Boolean, Boolean>>) -> Unit = {},
    ): Map<Int, Pair<Boolean, Boolean>> = withContext(Dispatchers.IO) {
        if (idMal == null || idMal <= 0) return@withContext emptyMap()
        jikanFillerCache[idMal]?.let { cached ->
            if (cached.isNotEmpty()) onChunk(cached)
            return@withContext cached
        }

        val result = mutableMapOf<Int, Pair<Boolean, Boolean>>()
        val client = metadataClient.newBuilder()
            .connectTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .build()

        var succeeded = false
        val desktopHeaders = Headers.headersOf(
            "User-Agent",
            DESKTOP_CHROME_UA,
            "Accept",
            "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language",
            "en-US,en;q=0.9",
        )
        try {
            var offset = 0
            val maxOffset = 1400
            while (offset <= maxOffset) {
                if (offset > 0) kotlinx.coroutines.delay(250L)
                val url = "https://myanimelist.net/anime/$idMal/_/episode?offset=$offset"
                val html = client.newCall(GET(url, desktopHeaders))
                    .awaitSuccess()
                    .use { it.body.string() }
                val rows = org.jsoup.Jsoup.parse(html).select("tr.episode-list-data")
                if (rows.isEmpty()) break
                succeeded = true
                val pageChunk = mutableMapOf<Int, Pair<Boolean, Boolean>>()
                for (row in rows) {
                    val numText = row.selectFirst("td.episode-number")?.attr("data-raw")
                        ?: row.selectFirst("td.episode-number")?.text()?.trim()
                    val epNum = numText?.toIntOrNull() ?: continue
                    val badges = row.select("span.icon-episode-type-bg").map { it.text().trim().lowercase() }
                    if (badges.isEmpty()) continue
                    val isFiller = badges.any { it.contains("filler") }
                    val isRecap = badges.any { it.contains("recap") }
                    if (isFiller || isRecap) {
                        val pair = isFiller to isRecap
                        result[epNum] = pair
                        pageChunk[epNum] = pair
                    }
                }
                if (pageChunk.isNotEmpty()) {
                    onChunk(pageChunk)
                }
                if (rows.size < 100) break
                offset += 100
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Leave uncached on transient failure so it can retry later
        }

        if (succeeded) {
            jikanFillerCache[idMal] = result
        }
        result
    }

    private suspend fun fetchJikanPosterUrlFast(malId: Int): String? {
        jikanPosterCache[malId]?.let { return it }
        return try {
            val client = metadataClient.newBuilder()
                .connectTimeout(2, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(2, java.util.concurrent.TimeUnit.SECONDS)
                .callTimeout(2500, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()
            val body = client.newCall(GET("https://api.jikan.moe/v4/anime/$malId"))
                .awaitSuccess()
                .use { it.body.string() }
            val images = json.parseToJsonElement(body).jsonObject["data"]
                ?.takeIf { it !is JsonNull }?.jsonObject
                ?.get("images")?.takeIf { it !is JsonNull }?.jsonObject
            val poster = images?.get("webp")?.takeIf { it !is JsonNull }?.jsonObject
                ?.get("large_image_url")?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                ?: images?.get("jpg")?.takeIf { it !is JsonNull }?.jsonObject
                    ?.get("large_image_url")?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
            poster?.takeIf { it.isNotBlank() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun fetchMalHtmlPosterUrl(malId: Int): String? {
        return try {
            val html = fetchMalDesktopHtml(malId) ?: return null
            parseMalOgPosterUrl(html)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun fetchMalDesktopHtml(malId: Int): String? {
        return try {
            val headers = Headers.headersOf(
                "User-Agent",
                DESKTOP_CHROME_UA,
                "Accept",
                "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                "Accept-Language",
                "en-US,en;q=0.9",
            )
            metadataClient.newCall(GET("https://myanimelist.net/anime/$malId", headers))
                .awaitSuccess()
                .use { it.body.string() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun queryAnimeThemesGraphQl(
        anilistId: Int,
        malId: Int?,
        animeTitle: String,
    ): List<AnimeThemeSong> {
        suspend fun runGraphQl(queryBody: String): List<AnimeThemeSong> {
            return try {
                val payload = buildJsonObject { put("query", queryBody) }.toString()
                val req = POST(
                    url = "https://graphql.animethemes.moe",
                    headers = Headers.headersOf("User-Agent", DESKTOP_CHROME_UA, "Accept", "application/json"),
                    body = payload.toRequestBody("application/json; charset=utf-8".toMediaType()),
                )
                val body = metadataClient.newCall(req).awaitSuccess().use { it.body.string() }
                parseAnimeThemesGraphQlJson(body, animeTitle)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

        val themeSelection = "{ slug animethemes { type sequence " +
            "song { title { romaji native } performances { artist { name { main native } } } } " +
            "animethemeentries { episodes version videos { nodes { link resolution mimetype nc size } } } } }"

        val byAnilist = runGraphQl(
            "{ findAnimeByExternalSite(site: ANILIST, id: [$anilistId]) $themeSelection }",
        )
        if (byAnilist.isNotEmpty()) return byAnilist

        if (malId != null) {
            val byMal = runGraphQl(
                "{ findAnimeByExternalSite(site: MYANIMELIST, id: [$malId]) $themeSelection }",
            )
            if (byMal.isNotEmpty()) return byMal
        }

        val cleanTitle = sanitizeTitleForAnilistSearch(animeTitle)
        if (cleanTitle.isNotBlank()) {
            val escaped = cleanTitle.replace("\\", "\\\\").replace("\"", "\\\"")
            val bySearch = runGraphQl(
                "{ animePagination(first: 2, search: \"$escaped\") { data $themeSelection } }",
            )
            if (bySearch.isNotEmpty()) return bySearch
        }

        return emptyList()
    }

    suspend fun getAnimeThemeSongs(
        anilistId: Int,
        malId: Int?,
        animeTitle: String,
    ): List<AnimeThemeSong> = withContext(Dispatchers.IO) {
        animeThemesCache[anilistId]?.let { return@withContext it }

        var isLeader = false
        val deferred = synchronized(animeThemesInFlight) {
            animeThemesInFlight.getOrPut(anilistId) {
                isLeader = true
                CompletableDeferred()
            }
        }
        if (!isLeader) {
            return@withContext try {
                deferred.await()
            } catch (e: CancellationException) {
                coroutineContext[kotlinx.coroutines.Job]?.let { job ->
                    if (!job.isActive) throw e
                }
                getAnimeThemeSongs(anilistId, malId, animeTitle)
            }
        }

        return@withContext try {
            // 1. Primary source: AnimeThemes GraphQL (provides OP/ED metadata + direct video links)
            val songs = queryAnimeThemesGraphQl(
                anilistId = anilistId,
                malId = malId,
                animeTitle = animeTitle,
            ).toMutableList()

            // 2. Track-list fallback when anime isn't indexed on AnimeThemes: MAL HTML -> Jikan
            if (songs.isEmpty() && malId != null) {
                fetchMalDesktopHtml(malId)?.let { html ->
                    songs += parseMalThemeSongsFromHtml(html = html, animeTitle = animeTitle)
                }
            }
            if (songs.isEmpty() && malId != null) {
                try {
                    val client = metadataClient.newBuilder()
                        .connectTimeout(2, java.util.concurrent.TimeUnit.SECONDS)
                        .readTimeout(2, java.util.concurrent.TimeUnit.SECONDS)
                        .callTimeout(2500, java.util.concurrent.TimeUnit.MILLISECONDS)
                        .build()
                    val body = client.newCall(GET("https://api.jikan.moe/v4/anime/$malId/themes"))
                        .awaitSuccess()
                        .use { it.body.string() }
                    val data = json.parseToJsonElement(body).jsonObject["data"]
                        ?.takeIf { it !is JsonNull }?.jsonObject
                    val openings = data?.get("openings")?.takeIf { it !is JsonNull }?.jsonArray.orEmpty()
                    val endings = data?.get("endings")?.takeIf { it !is JsonNull }?.jsonArray.orEmpty()
                    openings.forEachIndexed { idx, elem ->
                        val raw = elem.jsonPrimitive.content.trim()
                        if (raw.isNotEmpty()) songs += parseJikanThemeLine("OP ${idx + 1}", raw, animeTitle)
                    }
                    endings.forEachIndexed { idx, elem ->
                        val raw = elem.jsonPrimitive.content.trim()
                        if (raw.isNotEmpty()) songs += parseJikanThemeLine("ED ${idx + 1}", raw, animeTitle)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }

            val deduped = songs.distinctBy { "${it.label}:${it.title}" }
            if (deduped.isNotEmpty()) {
                animeThemesCache[anilistId] = deduped
            }
            deferred.complete(deduped)
            deduped
        } catch (e: CancellationException) {
            deferred.cancel(e)
            throw e
        } catch (e: Exception) {
            deferred.complete(emptyList())
            emptyList()
        } finally {
            animeThemesInFlight.remove(anilistId, deferred)
        }
    }

    suspend fun resolveThemeVideoUrl(
        anilistId: Int,
        malId: Int?,
        animeTitle: String,
        song: AnimeThemeSong,
    ): String? = withContext(Dispatchers.IO) {
        song.videoUrl?.takeIf { it.isNotBlank() }?.let { return@withContext it }
        val resolvedSongs = getAnimeThemeSongs(anilistId, malId, animeTitle)
        val normTitle = normalizeAnimeTitle(song.title)
        val match = resolvedSongs.firstOrNull {
            !it.videoUrl.isNullOrBlank() &&
                (normalizeAnimeTitle(it.title) == normTitle || it.label.equals(song.label, ignoreCase = true))
        }
        if (match != null) return@withContext match.videoUrl

        // Final search by base title if initial lookup lacked videos
        val baseTitle = sanitizeTitleForAnilistSearch(animeTitle)
        if (baseTitle.isNotBlank()) {
            val gSongs = queryAnimeThemesGraphQl(anilistId, malId, baseTitle)
            val fallbackMatch = gSongs.firstOrNull {
                !it.videoUrl.isNullOrBlank() &&
                    (normalizeAnimeTitle(it.title) == normTitle || it.label.equals(song.label, ignoreCase = true))
            }
            if (fallbackMatch != null) return@withContext fallbackMatch.videoUrl
        }
        null
    }

    /**
     * Enriches theme tracks with single/album cover art, album name, and track duration via iTunes Search API.
     */
    suspend fun enrichThemeSongsWithAlbumArt(
        songs: List<AnimeThemeSong>,
    ): List<AnimeThemeSong> = withContext(Dispatchers.IO) {
        if (songs.isEmpty()) return@withContext songs
        songs.chunked(4).flatMap { chunk ->
            coroutineScope {
                chunk.map { song ->
                    async {
                        if (!song.artworkUrl.isNullOrBlank() && song.durationMs != null) {
                            return@async song
                        }
                        val artistPart = song.artist?.substringBefore(",")?.trim().orEmpty()
                        val query = listOf(song.title, artistPart)
                            .filter { it.isNotBlank() }
                            .joinToString(" ")
                            .trim()
                        if (query.isBlank()) return@async song

                        val cached = itunesTrackCache[query] ?: try {
                            val encoded = URLEncoder.encode(query, "UTF-8")
                            val url = "https://itunes.apple.com/search?term=$encoded&media=music&entity=song&limit=3"
                            val body = metadataClient.newCall(GET(url)).awaitSuccess().use { it.body.string() }
                            parseItunesTrackMetaJson(
                                body = body,
                                expectedTitle = song.title,
                                expectedArtist = artistPart.takeIf { it.isNotBlank() },
                            ).also { meta ->
                                if (meta.first != null) itunesTrackCache[query] = meta
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            Triple(null, null, null)
                        }

                        song.copy(
                            artworkUrl = song.artworkUrl ?: cached.first,
                            albumName = song.albumName ?: cached.second,
                            durationMs = song.durationMs ?: cached.third,
                        )
                    }
                }.awaitAll()
            }
        }
    }

    private suspend fun fetchAniZipMappingJson(
        anilistId: Int,
        idMal: Int?,
        forceRefresh: Boolean = false,
    ): JsonObject? {
        if (!forceRefresh) {
            aniZipMappingCache[anilistId]?.let { return it.obj }
        }
        var isLeader = false
        val deferred = synchronized(aniZipInFlight) {
            aniZipInFlight.getOrPut(anilistId) {
                isLeader = true
                CompletableDeferred()
            }
        }
        if (!isLeader) {
            return deferred.await()
        }

        val headers = Headers.headersOf("Accept", "application/json")
        suspend fun fetchUrl(url: String): JsonObject? {
            return try {
                val body = metadataClient.newCall(GET(url, headers)).awaitSuccess().use { it.body.string() }
                json.parseToJsonElement(body).takeIf { it !is JsonNull }?.jsonObject
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        return try {
            val root = fetchUrl("https://api.ani.zip/mappings?anilist_id=$anilistId")
                ?: idMal?.let { fetchUrl("https://api.ani.zip/mappings?mal_id=$it") }
            if (root != null) {
                aniZipMappingCache[anilistId] = OptionalJsonObject(root)
            }
            deferred.complete(root)
            root
        } catch (e: CancellationException) {
            deferred.cancel(e)
            throw e
        } catch (e: Exception) {
            deferred.complete(null)
            null
        } finally {
            aniZipInFlight.remove(anilistId, deferred)
        }
    }

    suspend fun prefetchBatchTitleLogos(anilistIds: List<Int>): List<String> = withContext(Dispatchers.IO) {
        val pending = anilistIds
            .distinct()
            .filter { id ->
                peekCachedTitleLogo(id) == null &&
                    !isLogoInMissCooldown(id) &&
                    logoBatchInFlight.add(id)
            }
        if (pending.isEmpty()) {
            return@withContext anilistIds.mapNotNull(::peekCachedTitleLogo).distinct()
        }

        val discovered = mutableListOf<String>()
        try {
            pending.chunked(8).forEach { chunk ->
                val chunkResults = coroutineScope {
                    chunk.mapNotNull { id ->
                        val meta = knownAnimeMetaCache[id]
                            ?: cacheMutex.withLock { detailCache[id]?.anime }
                            ?: seasonChainNodeCache[id]?.first
                            ?: return@mapNotNull null
                        async {
                            id to fetchAnipmArt(anilistId = id, idMal = meta.idMal, anime = meta)
                        }
                    }.awaitAll()
                }
                chunkResults.forEach { (id, art) ->
                    val logo = art?.logoUrl
                    if (!logo.isNullOrBlank()) {
                        tvdbLogoCache[id] = logo
                        logoMissUntil.remove(id)
                        discovered += logo
                    }
                }
            }
        } finally {
            logoBatchInFlight.removeAll(pending.toSet())
        }

        (discovered + anilistIds.mapNotNull(::peekCachedTitleLogo)).distinct()
    }

    suspend fun getBatchHeroMediaAssets(
        animes: List<HomeAnilistAnime>,
        forceRefresh: Boolean = false,
    ): Map<Int, TaizenHeroAssets> {
        return streamHeroMediaAssets(
            animes = animes,
            forceRefresh = forceRefresh,
            onResolved = { _, _ -> },
        )
    }

    /**
     * Resolves hero logos (format-matched Taizen `lang="en"` first, then `anipm`) and alt posters
     * incrementally for featured slides while suppressing Season 2+ sequels that only have Season 1 logos.
     */
    suspend fun streamHeroMediaAssets(
        animes: List<HomeAnilistAnime>,
        forceRefresh: Boolean = false,
        onResolved: suspend (Int, TaizenHeroAssets) -> Unit,
    ): Map<Int, TaizenHeroAssets> = withContext(Dispatchers.IO) {
        if (animes.isEmpty()) return@withContext emptyMap()
        rememberAnimeMetaList(animes)

        val result = ConcurrentHashMap<Int, TaizenHeroAssets>()
        val missing = mutableListOf<HomeAnilistAnime>()
        animes.forEach { anime ->
            val cached = if (forceRefresh) null else taizenHeroAssetsCache[anime.id]?.takeIf { it.isPosterResolved }
            if (cached != null) {
                result[anime.id] = cached
                onResolved(anime.id, cached)
            } else {
                missing.add(anime)
            }
        }
        if (missing.isEmpty()) return@withContext result

        coroutineScope {
            val taizenBatchDeferred = async {
                val selection = "{ logo art artwork { url type lang likes } externalIds { imdb } }"
                try {
                    val query = buildString {
                        append("query { ")
                        missing.forEachIndexed { idx, anime ->
                            append(
                                "a",
                            ).append(
                                idx,
                            ).append(": anime(id: ").append(anime.id).append(") ").append(selection).append(' ')
                            anime.idMal?.let { malId ->
                                append(
                                    "b",
                                ).append(idx).append(": anime(idMal: ").append(malId).append(") ").append(selection)
                                    .append(' ')
                            }
                        }
                        append("}")
                    }
                    val payload = buildJsonObject { put("query", query) }.toString()
                    val request = POST(
                        url = "https://taizen.moe/api/graphql",
                        body = payload.toRequestBody("application/json; charset=utf-8".toMediaType()),
                    )
                    val bodyStr = metadataClient.newCall(request).awaitSuccess().use { it.body.string() }
                    val dataObj = json.parseToJsonElement(bodyStr).jsonObject["data"]
                        ?.takeIf { it !is JsonNull }
                        ?.jsonObject
                    missing.withIndex().associate { (idx, anime) ->
                        val byIdObj = dataObj?.get("a$idx")?.takeIf { it !is JsonNull }?.jsonObject
                        val byMalObj = dataObj?.get("b$idx")?.takeIf { it !is JsonNull }?.jsonObject
                        anime.id to (byIdObj to byMalObj)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyMap()
                }
            }

            val anipmArtDeferreds = missing.associate { anime ->
                anime.id to async {
                    fetchAnipmArt(
                        anilistId = anime.id,
                        idMal = anime.idMal,
                        anime = anime,
                        forceRefresh = forceRefresh,
                    )
                }
            }

            // 1. Emit fast partial slide update as soon as Taizen returns exact-ID TV/Movie logos & posters
            launch {
                val taizenMap = taizenBatchDeferred.await()
                missing.forEach { anime ->
                    val pair = taizenMap[anime.id] ?: return@forEach
                    val isMovie = anime.format == "MOVIE"
                    val primary = pair.first?.let { parseTaizenHeroAssets(it, isMovie = isMovie) }
                    val secondary = pair.second?.let { parseTaizenHeroAssets(it, isMovie = isMovie) }
                    extractImdbId(pair.first)?.let { imdbIdCache[anime.id] = it }
                        ?: extractImdbId(pair.second)?.let { imdbIdCache[anime.id] = it }
                    val isSequelTitle = isSequelSeasonTitle(anime.englishTitle ?: anime.title)
                    val tzLogo = if (isSequelTitle) {
                        null
                    } else {
                        when {
                            primary?.hasEnglishLogo == true -> primary.logoUrl
                            secondary?.hasEnglishLogo == true -> secondary.logoUrl
                            else -> null
                        }
                    }
                    val tzBackdrop = primary?.backdropUrl ?: secondary?.backdropUrl
                    // Emit only backdrop early; wait for finalized AniPM-first logo + resolveFeaturedHdPoster
                    // so neither mis-tagged Taizen logos nor intermediate posters flash.
                    if (tzBackdrop != null) {
                        val partial = TaizenHeroAssets(
                            logoUrl = null,
                            posterUrl = null,
                            backdropUrl = tzBackdrop,
                            hasEnglishLogo = false,
                            isPosterResolved = false,
                        )
                        onResolved(anime.id, partial)
                    }
                }
            }

            // 2. Finalize each slide with alt posters + exact-ID Taizen or anipm English logo
            missing.map { anime ->
                async {
                    val isMovie = anime.format == "MOVIE"
                    val (pair, art) = coroutineScope {
                        val tz = async { taizenBatchDeferred.await()[anime.id] }
                        val ap = async { anipmArtDeferreds[anime.id]?.await() }
                        tz.await() to ap.await()
                    }
                    val primary = pair?.first?.let { parseTaizenHeroAssets(it, isMovie = isMovie) }
                    val secondary = pair?.second?.let { parseTaizenHeroAssets(it, isMovie = isMovie) }
                    val imdb = extractImdbId(pair?.first) ?: extractImdbId(pair?.second)
                    if (imdb != null) imdbIdCache[anime.id] = imdb

                    val isSequelTitle = isSequelSeasonTitle(anime.englishTitle ?: anime.title)
                    val verifiedTaizenAssets = when {
                        primary?.hasEnglishLogo == true && primary.englishLogoLikes >= 1 -> primary
                        secondary?.hasEnglishLogo == true && secondary.englishLogoLikes >= 1 -> secondary
                        else -> null
                    }
                    val anyTaizenEnglishLogo = when {
                        primary?.hasEnglishLogo == true -> primary.logoUrl
                        secondary?.hasEnglishLogo == true -> secondary.logoUrl
                        else -> null
                    }
                    val resolvedLogo = if (isSequelTitle) {
                        art?.logoUrl
                    } else {
                        verifiedTaizenAssets?.logoUrl ?: art?.logoUrl ?: anyTaizenEnglishLogo
                    }
                    val taizenPoster = primary?.posterUrl ?: secondary?.posterUrl
                    val taizenBackdrop = primary?.backdropUrl ?: secondary?.backdropUrl

                    val hdPoster = resolveFeaturedHdPoster(
                        anilistId = anime.id,
                        malId = anime.idMal,
                        imdbId = imdb,
                        taizenPosterUrl = taizenPoster,
                        searchTitles = anime.searchTitles(),
                    )
                    if (!resolvedLogo.isNullOrBlank()) {
                        tvdbLogoCache[anime.id] = resolvedLogo
                    }

                    val finalAssets = TaizenHeroAssets(
                        logoUrl = resolvedLogo,
                        posterUrl = hdPoster,
                        backdropUrl = taizenBackdrop ?: art?.backdropUrl,
                        hasEnglishLogo = !resolvedLogo.isNullOrBlank(),
                        isPosterResolved = true,
                    )
                    taizenHeroAssetsCache[anime.id] = finalAssets
                    result[anime.id] = finalAssets
                    onResolved(anime.id, finalAssets)
                }
            }.awaitAll()
        }
        result
    }

    private fun extractImdbId(obj: JsonObject?): String? {
        return obj?.get("externalIds")
            ?.takeIf { it !is JsonNull }
            ?.jsonObject?.get("imdb")
            ?.takeIf { it !is JsonNull }
            ?.jsonPrimitive?.content
            ?.takeIf { it.isNotBlank() }
    }

    private suspend fun headContentLength(url: String): Long? {
        return try {
            val req = Request.Builder().url(url).head().build()
            metadataClient.newCall(req).awaitSuccess().use { response ->
                if (!response.isSuccessful) return@use null
                response.header("Content-Length")?.toLongOrNull() ?: 0L
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun parseTaizenHeroAssets(
        obj: JsonObject,
        isMovie: Boolean = false,
    ): TaizenHeroAssets {
        val logo = obj["logo"]
            ?.takeIf { it !is JsonNull }
            ?.jsonPrimitive?.content
            ?.takeIf { it.isNotBlank() }
        val art = obj["art"]
            ?.takeIf { it !is JsonNull }
            ?.jsonPrimitive?.content
            ?.takeIf { it.isNotBlank() }

        val artworks = obj["artwork"]
            ?.takeIf { it !is JsonNull }
            ?.jsonArray
            ?.mapNotNull { elem ->
                val item = elem.jsonObject
                val url = item["url"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val type = item["type"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content.orEmpty()
                val lang = item["lang"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                val likes = item["likes"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull ?: 0
                Triple(url, type, Pair(lang, likes))
            }
            .orEmpty()

        val verticalPoster = artworks
            .filter { it.second == "TVPOSTER" || it.second == "SEASONPOSTER" }
            .sortedWith(
                compareBy<Triple<String, String, Pair<String?, Int>>> { it.second != "TVPOSTER" }
                    .thenBy {
                        when (it.third.first) {
                            null, "00" -> 0
                            "en" -> 1
                            else -> 2
                        }
                    }
                    .thenByDescending { it.third.second },
            )
            .firstOrNull()
            ?.first

        val show4kBg = artworks
            .filter { it.second == "SHOW4KBACKGROUND" }
            .maxByOrNull { it.third.second }
            ?.first
        val showBg = artworks
            .filter { it.second == "SHOWBACKGROUND" }
            .maxByOrNull { it.third.second }
            ?.first

        val preferredLogoTypes = if (isMovie) {
            setOf("HDMOVIELOGO", "MOVIELOGO", "CLEARLOGO")
        } else {
            setOf("HDTVLOGO", "CLEARLOGO")
        }
        val logoCandidates = artworks
            .filter { it.second in preferredLogoTypes }
            .sortedWith(
                compareBy<Triple<String, String, Pair<String?, Int>>> {
                    when (it.second) {
                        "HDTVLOGO", "HDMOVIELOGO" -> 0
                        else -> 1
                    }
                }.thenByDescending { it.third.second },
            )

        // Strictly accept only verified English clearlogos for display; keep non-English in
        // nonEnglishLogoUrl solely to detect when Metahub falls back to a Japanese PNG.
        val englishLogoArtwork = logoCandidates.firstOrNull {
            it.third.first.equals("en", ignoreCase = true)
        }
        val nonEnglishLogoArtwork = logoCandidates.firstOrNull {
            !it.third.first.equals("en", ignoreCase = true)
        }

        val posterUrl = verticalPoster
        val backdropUrl = show4kBg ?: showBg ?: art

        return TaizenHeroAssets(
            logoUrl = englishLogoArtwork?.first,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            hasEnglishLogo = englishLogoArtwork != null,
            englishLogoLikes = englishLogoArtwork?.third?.second ?: 0,
            nonEnglishLogoUrl = nonEnglishLogoArtwork?.first ?: logo,
        )
    }

    suspend fun getAnimeArcs(
        anime: HomeAnilistAnime,
        maxEpisode: Int?,
    ): List<AnimeArc> = withContext(Dispatchers.IO) {
        animeArcsCache[anime.id]?.let { return@withContext it }

        val titleCandidates = listOfNotNull(
            anime.englishTitle?.takeIf { it.isNotBlank() },
            anime.title.takeIf { it.isNotBlank() },
            anime.romajiTitle?.takeIf { it.isNotBlank() },
        ).map { raw ->
            raw.replace(Regex("\\s*\\([^)]*\\)\\s*$"), "").trim()
        }.filter { it.isNotBlank() }.distinct()

        for (rawTitle in titleCandidates) {
            val arcs = fetchWikipediaArcsFast(rawTitle, maxEpisode)
            if (arcs.size >= 2) {
                animeArcsCache[anime.id] = arcs
                return@withContext arcs
            }
        }

        animeArcsCache[anime.id] = emptyList()
        emptyList()
    }

    private suspend fun fetchWikipediaArcsFast(
        rawTitle: String,
        maxEpisode: Int?,
    ): List<AnimeArc> {
        val headers = Headers.headersOf("User-Agent", "ShushiApp/1.9 (Android)")
        // 1. Single case-insensitive Wikipedia call using title-cased page title + redirects=1
        val titleCased = rawTitle.lowercase().split(Regex("\\s+")).joinToString("_") { word ->
            word.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
        val directPage = "List_of_${titleCased}_episodes"
        val directArcs = fetchWikipediaOverviewSection(directPage, headers, maxEpisode)
        if (directArcs.size >= 2) return directArcs

        // 2. Fallback: single search+content request to handle non-standard Wikipedia capitalization/titles
        return try {
            val encodedQuery = URLEncoder.encode("intitle:\"List of $rawTitle episodes\"", "UTF-8")
            val searchUrl = "https://en.wikipedia.org/w/api.php?action=query&generator=search" +
                "&gsrsearch=$encodedQuery&gsrlimit=2&prop=revisions&rvprop=content&rvslots=main" +
                "&rvsection=1&format=json"
            val body = metadataClient.newCall(GET(searchUrl, headers))
                .awaitSuccess()
                .use { it.body.string() }
            val pagesObj = json.parseToJsonElement(body)
                .jsonObject["query"]?.takeIf { it !is JsonNull }?.jsonObject
                ?.get("pages")?.takeIf { it !is JsonNull }?.jsonObject
                ?: return emptyList()
            for (pageElem in pagesObj.values) {
                val wikitext = pageElem.takeIf { it !is JsonNull }?.jsonObject
                    ?.get("revisions")?.takeIf { it !is JsonNull }?.jsonArray
                    ?.firstOrNull()?.jsonObject
                    ?.get("slots")?.jsonObject
                    ?.get("main")?.jsonObject
                    ?.get("*")?.jsonPrimitive?.content
                    ?: continue
                val parsed = parseWikipediaSeriesOverviewArcs(wikitext = wikitext, maxEpisode = maxEpisode)
                if (parsed.size >= 2) return parsed
            }
            emptyList()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun fetchWikipediaOverviewSection(
        pageTitle: String,
        headers: Headers,
        maxEpisode: Int?,
    ): List<AnimeArc> {
        return try {
            val encodedPage = URLEncoder.encode(pageTitle, "UTF-8")
            val wikitextUrl = "https://en.wikipedia.org/w/api.php?action=query&redirects=1" +
                "&prop=revisions&rvprop=content&rvslots=main&rvsection=1&titles=$encodedPage&format=json"
            val wikitextBody = metadataClient.newCall(GET(wikitextUrl, headers))
                .awaitSuccess()
                .use { it.body.string() }
            val pagesObj = json.parseToJsonElement(wikitextBody)
                .jsonObject["query"]?.takeIf { it !is JsonNull }?.jsonObject
                ?.get("pages")?.takeIf { it !is JsonNull }?.jsonObject
                ?: return emptyList()
            val firstPage = pagesObj.values.firstOrNull()?.takeIf { it !is JsonNull }?.jsonObject
                ?: return emptyList()
            if (firstPage["missing"] != null) return emptyList()
            val wikitext = firstPage["revisions"]?.takeIf { it !is JsonNull }?.jsonArray
                ?.firstOrNull()?.jsonObject
                ?.get("slots")?.jsonObject
                ?.get("main")?.jsonObject
                ?.get("*")?.jsonPrimitive?.content
                ?: return emptyList()
            parseWikipediaSeriesOverviewArcs(wikitext = wikitext, maxEpisode = maxEpisode)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun getPopularPage(
        page: Int,
        perPage: Int = 18,
    ): Result<Pair<List<HomeAnilistAnime>, Boolean>> = withContext(Dispatchers.IO) {
        try {
            val response = graphQlClient
                .query(AniListPopularPageQuery(page = page, perPage = perPage))
                .execute()

            val result = response.dataOrElse(
                errorLog = "AniList: Failed to load popular page $page",
                default = { null },
            ) { data ->
                val items = data.Page?.media.orEmpty().mapNotNull { it?.homeMediaFragment?.toDomain() }
                val hasNext = data.Page?.pageInfo?.hasNextPage ?: false
                items to hasNext
            } ?: return@withContext Result.failure(IllegalStateException("Empty AniList response"))

            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun searchAnime(
        query: String,
    ): Result<List<HomeAnilistAnime>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext Result.success(emptyList())

        try {
            val response = graphQlClient
                .query(AniListHomeSearchQuery(search = trimmed))
                .execute()

            val items = response.dataOrElse(
                errorLog = "AniList: Search failed",
                default = { emptyList() },
            ) { data ->
                data.Page?.media.orEmpty().mapNotNull { it?.homeMediaFragment?.toDomain() }
            }
            Result.success(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun findCanonicalMatch(
        rawTitle: String,
        alternateTitle: String? = null,
        cachedCandidates: List<HomeAnilistAnime> = emptyList(),
    ): HomeAnilistAnime? = withContext(Dispatchers.IO) {
        val candidateTitles = listOfNotNull(
            rawTitle.takeIf { it.isNotBlank() },
            alternateTitle?.takeIf { it.isNotBlank() && it != rawTitle },
        )
        if (candidateTitles.isEmpty()) return@withContext null

        val targetKeys = candidateTitles
            .map(::canonicalContinueTitleKey)
            .filter { it.isNotBlank() }
            .distinct()
        if (targetKeys.isEmpty()) return@withContext null

        for (key in targetKeys) {
            val fromCandidates = cachedCandidates.firstOrNull { matchesCanonicalAnilistTitle(it, key) }
            if (fromCandidates != null) return@withContext fromCandidates
            canonicalMatchCache[key]?.let { cached ->
                if (cached.anime != null) return@withContext cached.anime
                // If primary and alternate both missed previously, return null immediately
                if (key == targetKeys.last()) return@withContext null
            }
        }

        for (title in candidateTitles) {
            val key = canonicalContinueTitleKey(title)
            if (key.isBlank()) continue
            val cleanQuery = sanitizeTitleForAnilistSearch(title)
            val result = searchAnime(cleanQuery)
            if (result.isFailure) return@withContext null
            val match = result.getOrNull()?.firstOrNull { matchesCanonicalAnilistTitle(it, key) }
            if (match != null) {
                canonicalMatchCache[key] = OptionalAnilistMatch(match)
                return@withContext match
            }
            canonicalMatchCache[key] = OptionalAnilistMatch(null)
        }
        null
    }

    /**
     * Resolves publicly reachable anime poster URLs (AniList CDN / Jikan MAL CDN) for features
     * such as Discord Rich Presence when extension-provided thumbnails are missing or blocked.
     */
    suspend fun resolvePublicPosterUrls(animeTitle: String): List<String> = withContext(Dispatchers.IO) {
        val raw = animeTitle.trim()
        if (raw.isBlank()) return@withContext emptyList()
        val key = canonicalContinueTitleKey(raw)
        val urls = linkedSetOf<String>()

        knownAnimeMetaCache.values
            .firstOrNull { matchesCanonicalAnilistTitle(it, key) }
            ?.coverImage
            ?.takeIf { it.isNotBlank() }
            ?.let(urls::add)

        val matched = findCanonicalMatch(raw)
        matched?.coverImage?.takeIf { it.isNotBlank() }?.let(urls::add)

        if (urls.isEmpty()) {
            val cleanQuery = sanitizeTitleForAnilistSearch(raw)
            searchAnime(cleanQuery).getOrNull().orEmpty()
                .firstOrNull { !it.coverImage.isNullOrBlank() }
                ?.coverImage
                ?.let(urls::add)
        }

        if (urls.isEmpty()) {
            try {
                val encoded = URLEncoder.encode(sanitizeTitleForAnilistSearch(raw), "UTF-8")
                val body = metadataClient.newCall(GET("https://api.jikan.moe/v4/anime?q=$encoded&limit=1"))
                    .awaitSuccess()
                    .use { it.body.string() }
                val first = json.parseToJsonElement(body).jsonObject["data"]
                    ?.takeIf { it !is JsonNull }
                    ?.jsonArray
                    ?.firstOrNull()
                    ?.takeIf { it !is JsonNull }
                    ?.jsonObject
                val jpg = first?.get("images")
                    ?.takeIf { it !is JsonNull }
                    ?.jsonObject?.get("jpg")
                    ?.takeIf { it !is JsonNull }
                    ?.jsonObject
                jpg?.get("large_image_url")?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                    ?.takeIf { it.isNotBlank() }?.let(urls::add)
                jpg?.get("image_url")?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                    ?.takeIf { it.isNotBlank() }?.let(urls::add)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }

        urls.toList()
    }

    suspend fun getExploreCatalog(
        filter: ExploreCatalogFilter,
        page: Int,
        perPage: Int = 18,
    ): Result<ExploreCatalogPage> = withContext(Dispatchers.IO) {
        try {
            val fromYearInt = filter.yearFrom.trim().toIntOrNull()?.takeIf { it in 1940..2100 }
            val toYearInt = filter.yearTo.trim().toIntOrNull()?.takeIf { it in 1940..2100 }
            val startGreater = fromYearInt?.let { (it - 1) * 10000 + 1231 }
            val startLesser = toYearInt?.let { (it + 1) * 10000 }
            val mediaSeason = filter.season?.let { runCatching { MediaSeason.valueOf(it) }.getOrNull() }
            val mediaFormats = filter.formats.mapNotNull {
                runCatching { MediaFormat.valueOf(it) }.getOrNull()
            }.takeIf { it.isNotEmpty() }
            val mediaStatuses = filter.statuses.mapNotNull {
                runCatching { MediaStatus.valueOf(it) }.getOrNull()
            }.takeIf { it.isNotEmpty() }
            val genreList = filter.genres.toList().takeIf { it.isNotEmpty() }
            val searchStr = filter.searchQuery.trim().takeIf { it.isNotBlank() }
            val studioQuery = filter.studio?.trim()?.takeIf { it.isNotBlank() }

            if (studioQuery != null) {
                val response = graphQlClient.query(
                    AniListStudioCatalogQuery(
                        studio = studioQuery,
                        page = page,
                        perPage = perPage.coerceAtMost(25),
                        sort = filter.sort.sorts,
                    ),
                ).execute()

                val pageData = response.dataOrElse(
                    errorLog = "AniList: Failed studio explore query ($studioQuery)",
                    default = { null },
                ) { data ->
                    val mediaConn = data.Studio?.media
                    val hasNext = mediaConn?.pageInfo?.hasNextPage ?: false
                    val mapped = mediaConn?.nodes.orEmpty()
                        .mapNotNull { node ->
                            if (node?.type != MediaType.ANIME) return@mapNotNull null
                            if (node.homeMediaFragment.isAdult == true) return@mapNotNull null
                            node.homeMediaFragment.toDomain()
                        }
                        .filter { anime ->
                            matchesExploreFilterLocally(anime, filter, fromYearInt, toYearInt)
                        }
                    ExploreCatalogPage(items = mapped, hasNextPage = hasNext)
                } ?: return@withContext Result.failure(IllegalStateException("Empty AniList response"))

                rememberAnimeMetaList(pageData.items)
                return@withContext Result.success(pageData)
            }

            val response = graphQlClient.query(
                AniListExploreCatalogQuery(
                    page = page,
                    perPage = perPage,
                    search = Optional.presentIfNotNull(searchStr),
                    season = Optional.presentIfNotNull(mediaSeason),
                    startDateGreater = Optional.presentIfNotNull(startGreater),
                    startDateLesser = Optional.presentIfNotNull(startLesser),
                    genres = Optional.presentIfNotNull(genreList),
                    formats = Optional.presentIfNotNull(mediaFormats),
                    statuses = Optional.presentIfNotNull(mediaStatuses),
                    sort = filter.sort.sorts,
                ),
            ).execute()

            val pageData = response.dataOrElse(
                errorLog = "AniList: Failed explore catalog query (page=$page)",
                default = { null },
            ) { data ->
                val items = data.Page?.media.orEmpty().mapNotNull { it?.homeMediaFragment?.toDomain() }
                val hasNext = data.Page?.pageInfo?.hasNextPage ?: false
                ExploreCatalogPage(items = items, hasNextPage = hasNext)
            } ?: return@withContext Result.failure(IllegalStateException("Empty AniList response"))

            rememberAnimeMetaList(pageData.items)
            Result.success(pageData)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun matchesExploreFilterLocally(
        anime: HomeAnilistAnime,
        filter: ExploreCatalogFilter,
        fromYear: Int?,
        toYear: Int?,
    ): Boolean {
        if (filter.searchQuery.isNotBlank() &&
            !anime.title.contains(filter.searchQuery.trim(), ignoreCase = true)
        ) {
            return false
        }
        if (fromYear != null && (anime.year == null || anime.year < fromYear)) return false
        if (toYear != null && (anime.year == null || anime.year > toYear)) return false
        if (filter.season != null && !filter.season.equals(anime.season, ignoreCase = true)) return false
        if (filter.genres.isNotEmpty() && anime.genres.none { it in filter.genres }) return false
        if (filter.formats.isNotEmpty() && anime.format !in filter.formats) return false
        if (filter.statuses.isNotEmpty() && anime.status !in filter.statuses) return false
        return true
    }

    suspend fun getMediaDetail(
        mediaId: Int,
        forceRefresh: Boolean = false,
    ): Result<AnilistMediaDetail> = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            cacheMutex.withLock { detailCache[mediaId] }?.let { cached ->
                return@withContext Result.success(cached)
            }
        }

        var isLeader = false
        val deferred = synchronized(mediaDetailInFlight) {
            mediaDetailInFlight.getOrPut(mediaId) {
                isLeader = true
                CompletableDeferred()
            }
        }
        if (!isLeader) {
            val awaited = deferred.await()
            if (awaited.isSuccess || awaited.exceptionOrNull() !is CancellationException) {
                return@withContext awaited
            }
            return@withContext getMediaDetail(mediaId, forceRefresh = forceRefresh)
        }

        try {
            val response = graphQlClient
                .query(AniListMediaDetailQuery(id = mediaId))
                .execute()

            val detail = response.dataOrElse(
                errorLog = "AniList: Failed to load media detail ($mediaId)",
                default = { null },
            ) { data ->
                val media = data.Media ?: return@dataOrElse null
                val baseAnime = media.homeMediaFragment.toDomain() ?: return@dataOrElse null

                val parsedStreaming = media.streamingEpisodes.orEmpty().mapIndexedNotNull { idx, ep ->
                    val rawTitle = ep?.title?.trim().orEmpty()
                    val parsed = parseStreamingEpisodeTitle(rawTitle, idx + 1)
                    AnilistStreamingEpisode(
                        number = parsed.first,
                        title = parsed.second,
                        thumbnail = ep?.thumbnail?.takeIf { it.isNotBlank() },
                        site = ep?.site?.takeIf { it.isNotBlank() },
                    )
                }

                val parsedRelations = media.relations?.edges.orEmpty().mapNotNull { edge ->
                    val node = edge?.node ?: return@mapNotNull null
                    if (node.type != MediaType.ANIME) return@mapNotNull null
                    if (node.homeMediaFragment.isAdult == true) return@mapNotNull null
                    val relAnime = node.homeMediaFragment.toDomain() ?: return@mapNotNull null
                    val relType = edge.relationType?.rawValue ?: return@mapNotNull null
                    AnilistRelationEntry(relationType = relType, anime = relAnime)
                }

                val parsedRecs = media.recommendations?.nodes.orEmpty().mapNotNull { rec ->
                    val frag = rec?.mediaRecommendation?.homeMediaFragment ?: return@mapNotNull null
                    if (frag.isAdult == true) return@mapNotNull null
                    frag.toDomain()
                }

                val parsedTrailer = media.trailer?.let { tr ->
                    val tid = tr.id?.takeIf { it.isNotBlank() } ?: return@let null
                    val site = tr.site?.takeIf { it.isNotBlank() } ?: return@let null
                    AnilistTrailer(
                        id = tid,
                        site = site,
                        thumbnail = tr.thumbnail?.takeIf { it.isNotBlank() },
                    )
                }

                AnilistMediaDetail(
                    anime = baseAnime,
                    endYear = media.endDate?.year,
                    endMonth = media.endDate?.month,
                    endDay = media.endDate?.day,
                    popularity = media.popularity,
                    favourites = media.favourites,
                    sourceMaterial = media.source?.rawValue,
                    countryOfOrigin = media.countryOfOrigin?.toString(),
                    synonyms = media.synonyms.orEmpty().filterNotNull().filter { it.isNotBlank() },
                    trailer = parsedTrailer,
                    nextAiringEpisode = media.nextAiringEpisode?.episode ?: baseAnime.nextAiringEpisode,
                    nextAiringAt = media.nextAiringEpisode?.airingAt?.toLong(),
                    streamingEpisodes = parsedStreaming,
                    relations = parsedRelations,
                    recommendations = parsedRecs,
                )
            } ?: run {
                val fail = Result.failure<AnilistMediaDetail>(IllegalStateException("Anime details unavailable"))
                deferred.complete(fail)
                return@withContext fail
            }

            rememberAnimeMeta(detail.anime)
            rememberAnimeMetaList(detail.relations.map { it.anime } + detail.recommendations)
            seasonChainNodeCache[mediaId] = Triple(detail.anime, detail.nextAiringEpisode, detail.relations)
            cacheMutex.withLock {
                detailCache[mediaId] = detail
            }
            val success = Result.success(detail)
            deferred.complete(success)
            success
        } catch (e: CancellationException) {
            mediaDetailInFlight.remove(mediaId, deferred)
            deferred.complete(Result.failure(e))
            throw e
        } catch (e: Exception) {
            val fail = Result.failure<AnilistMediaDetail>(e)
            deferred.complete(fail)
            fail
        } finally {
            mediaDetailInFlight.remove(mediaId, deferred)
        }
    }

    /**
     * Fetches accurate per-season episode titles, thumbnails, durations, and synopses.
     * Queries Taizen and AniZip in parallel and merges results so long series (>50 eps)
     * and newer seasonal shows aren't truncated, falling back to paginated Kitsu pages if needed.
     */
    suspend fun getSeasonEpisodesMetadata(
        anime: HomeAnilistAnime,
        forceRefresh: Boolean = false,
        knownEpisodeCount: Int? = anime.episodes,
    ): List<KitsuEpisodeMeta> = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            kitsuEpisodesCache[anime.id]?.let { return@withContext it }
        }

        val (aniZipEpisodes, anipmEpisodes, taizenEpisodes) = coroutineScope {
            val aniZipDeferred = async { fetchAniZipEpisodesMetadata(anime, forceRefresh = forceRefresh) }
            val anipmDeferred = async { fetchAnipmEpisodesMetadata(anime.id) }
            val taizenDeferred = async { fetchTaizenEpisodesMetadata(anime) }
            Triple(aniZipDeferred.await(), anipmDeferred.await(), taizenDeferred.await())
        }

        // Prioritize AniZip (TVDB screencaps + English titles), then AniPM per-episode stills, then Taizen
        var merged = mergeEpisodeMetadata(aniZipEpisodes, anipmEpisodes, taizenEpisodes)
        val effectiveKnownCount = knownEpisodeCount ?: anime.episodes
        val isReleasing = anime.status == "RELEASING"

        if (needsMoreEpisodeMetadata(merged, effectiveKnownCount, isReleasing)) {
            val startOffset = contiguousCoveredPrefix(merged).coerceAtLeast(0)
            val initialChunk = getSeasonEpisodesMetadataChunk(
                anime = anime,
                startEpisode = startOffset + 1,
                count = KITSU_PAGE_LIMIT * 2,
            )
            if (initialChunk.isNotEmpty()) {
                merged = mergeEpisodeMetadata(aniZipEpisodes, anipmEpisodes, initialChunk, taizenEpisodes)
            }
        }

        if (merged.isNotEmpty()) {
            kitsuEpisodesCache[anime.id] = merged
        }
        merged
    }

    /**
     * Fetches per-episode metadata (including real per-episode thumbnails `/api/anime/art/still/{id}/{ep}`)
     * from AniPM as a fallback when AniList/AniZip lack episode previews.
     */
    private suspend fun fetchAnipmEpisodesMetadata(anilistId: Int): List<KitsuEpisodeMeta> {
        return try {
            val headers = Headers.headersOf("Referer", "https://anipm.pk/")
            val url = "https://anipm.pk/api/anime/ani/$anilistId?routes=e4"
            val body = metadataClient.newCall(GET(url, headers))
                .awaitSuccess()
                .use { it.body.string() }
            val episodesArr = json.parseToJsonElement(body).jsonObject["episodes"]
                ?.takeIf { it !is JsonNull }
                ?.jsonArray
                ?: return emptyList()

            episodesArr.mapNotNull { elem ->
                val obj = elem.takeIf { it !is JsonNull }?.jsonObject ?: return@mapNotNull null
                val num = obj["number"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull
                    ?: return@mapNotNull null
                val rawTitle = obj["title"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                    ?.trim()?.takeIf { it.isNotEmpty() }
                val rawThumb = obj["thumbnail"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                    ?.trim()?.takeIf { it.isNotEmpty() }
                val fullThumb = when {
                    rawThumb == null -> null
                    rawThumb.startsWith("http://", ignoreCase = true) ||
                        rawThumb.startsWith("https://", ignoreCase = true) -> rawThumb
                    rawThumb.startsWith("/") -> "https://anipm.pk$rawThumb"
                    else -> "https://anipm.pk/$rawThumb"
                }
                val runtime = obj["runtime"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull
                val desc = obj["description"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                    ?.trim()?.takeIf { it.isNotEmpty() }
                val aired = obj["aired"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                    ?.trim()?.takeIf { it.isNotEmpty() }

                KitsuEpisodeMeta(
                    number = num,
                    title = rawTitle ?: "Episode $num",
                    thumbnail = fullThumb,
                    durationMinutes = runtime,
                    synopsis = desc,
                    airDate = aired,
                )
            }.distinctBy { it.number }.sortedBy { it.number }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Loads a focused chunk of Kitsu episode metadata (e.g. 20 episodes) around [startEpisode]
     * so long series load thumbnails/titles lazily as the user scrolls.
     */
    suspend fun getSeasonEpisodesMetadataChunk(
        anime: HomeAnilistAnime,
        startEpisode: Int,
        count: Int = KITSU_PAGE_LIMIT,
    ): List<KitsuEpisodeMeta> = withContext(Dispatchers.IO) {
        val kitsuAnimeId = kitsuAnimeIdCache[anime.id]
            ?: resolveKitsuAnimeId(anime)?.also { kitsuAnimeIdCache[anime.id] = it }
            ?: return@withContext emptyList()

        val safeStart = (startEpisode - 1).coerceAtLeast(0)
        val firstPageOffset = (safeStart / KITSU_PAGE_LIMIT) * KITSU_PAGE_LIMIT
        val endOffset = safeStart + count.coerceAtLeast(KITSU_PAGE_LIMIT)
        val offsets = (firstPageOffset until endOffset step KITSU_PAGE_LIMIT).toList()

        val collected = try {
            coroutineScope {
                offsets.map { offset ->
                    async { fetchKitsuEpisodePageWithCount(kitsuAnimeId, offset).first }
                }.awaitAll().flatten()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

        if (collected.isNotEmpty()) {
            val existing = kitsuEpisodesCache[anime.id].orEmpty()
            val merged = mergeEpisodeMetadata(existing, collected)
            kitsuEpisodesCache[anime.id] = merged
        }
        collected
    }

    private suspend fun fetchAniZipEpisodesMetadata(
        anime: HomeAnilistAnime,
        forceRefresh: Boolean = false,
    ): List<KitsuEpisodeMeta> {
        val root = fetchAniZipMappingJson(anime.id, anime.idMal, forceRefresh = forceRefresh)
            ?: return emptyList()
        return parseAniZipEpisodesFromJson(root)
    }

    /**
     * Fetches alternate English/romaji titles from AniPM (`providerTitles`) for an exact
     * AniList/MAL ID match so extensions that use a different title (e.g.
     * "There Is Also a Hole in the Student Organization!" vs
     * "Even the Student Council Has Its Holes!") still match cleanly.
     */
    suspend fun fetchAnipmAlternateTitles(
        anilistId: Int,
        idMal: Int?,
        queryTitle: String,
    ): List<String> = withContext(Dispatchers.IO) {
        anipmAltTitlesCache[anilistId]?.let { return@withContext it }
        val cleanQuery = sanitizeTitleForAnilistSearch(queryTitle).trim()
        if (cleanQuery.isBlank()) return@withContext emptyList()

        val result = try {
            val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
            val url = "https://anipm.pk/api/anime/search?q=$encoded"
            val body = metadataClient.newCall(GET(url))
                .awaitSuccess()
                .use { it.body.string() }
            val items = json.parseToJsonElement(body).jsonObject["items"]
                ?.takeIf { it !is JsonNull }
                ?.jsonArray
                ?: return@withContext emptyList()

            val matched = items.firstOrNull { elem ->
                val obj = elem.takeIf { it !is JsonNull }?.jsonObject ?: return@firstOrNull false
                val alId = obj["anilistId"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.toIntOrNull()
                val malId = obj["malId"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull
                alId == anilistId || (idMal != null && malId == idMal)
            }?.jsonObject ?: return@withContext emptyList()

            val rawTitles = buildList {
                matched["title"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.let(::add)
                matched["providerTitles"]?.takeIf { it !is JsonNull }?.jsonArray?.forEach { t ->
                    t.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.let(::add)
                }
            }
            rawTitles
                .map { it.trim() }
                .filter { title ->
                    title.length >= 3 && title.any { it in 'A'..'Z' || it in 'a'..'z' } &&
                        title.count { it.code < 0x0250 } >= (title.length * 0.7)
                }
                .distinctBy { normalizeAnimeTitle(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return@withContext emptyList()
        }

        anipmAltTitlesCache[anilistId] = result
        result
    }

    private fun parseAniZipEpisodesFromJson(root: JsonObject): List<KitsuEpisodeMeta> {
        return try {
            val episodesObj = root["episodes"]
                ?.takeIf { it !is JsonNull }
                ?.jsonObject
                ?: return emptyList()

            episodesObj.entries.mapNotNull { (key, elem) ->
                val epNum = key.toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
                val obj = elem.takeIf { it !is JsonNull }?.jsonObject ?: return@mapNotNull null
                val seasonNumber = obj["seasonNumber"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull
                val isSpecial = obj["isSpecial"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content == "true"
                if (isSpecial || seasonNumber == 0) return@mapNotNull null

                val titleObj = obj["title"]?.takeIf { it !is JsonNull }?.jsonObject
                val rawTitle = listOf("en", "x-jat").firstNotNullOfOrNull { lang ->
                    titleObj?.get(lang)?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                }
                val image = obj["image"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                val runtime = (obj["runtime"] ?: obj["length"])
                    ?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull
                val overview = (obj["overview"] ?: obj["summary"])
                    ?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                val airDate = (obj["airDate"] ?: obj["airdate"])
                    ?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }

                // Skip empty un-aired future/placeholder entries (e.g. upcoming AniDB slots without metadata/airdate)
                if (rawTitle == null && image == null && overview == null && airDate == null) {
                    return@mapNotNull null
                }

                KitsuEpisodeMeta(
                    number = epNum,
                    title = rawTitle ?: "Episode $epNum",
                    thumbnail = image,
                    durationMinutes = runtime,
                    synopsis = overview,
                    airDate = airDate,
                )
            }.sortedBy { it.number }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun fetchTaizenEpisodesMetadata(anime: HomeAnilistAnime): List<KitsuEpisodeMeta> {
        return try {
            val fields = "{ episodeList { number isSpecial title { english romaji } runtime overview image } }"
            val query = if (anime.idMal != null) {
                "query { byId: anime(id: ${anime.id}) $fields byMal: anime(idMal: ${anime.idMal}) $fields }"
            } else {
                "query { byId: anime(id: ${anime.id}) $fields }"
            }
            val payload = buildJsonObject { put("query", query) }.toString()
            val request = POST(
                url = "https://taizen.moe/api/graphql",
                body = payload.toRequestBody("application/json; charset=utf-8".toMediaType()),
            )
            val bodyStr = kitsuClient.newCall(request).awaitSuccess().use { it.body.string() }
            val dataObj = json.parseToJsonElement(bodyStr).jsonObject["data"]
                ?.takeIf { it !is JsonNull }
                ?.jsonObject
            val byIdList = dataObj?.get("byId")?.takeIf { it !is JsonNull }?.jsonObject
                ?.get("episodeList")?.takeIf { it !is JsonNull }?.jsonArray
            val byMalList = dataObj?.get("byMal")?.takeIf { it !is JsonNull }?.jsonObject
                ?.get("episodeList")?.takeIf { it !is JsonNull }?.jsonArray
            val chosenList = byIdList?.takeIf { it.isNotEmpty() } ?: byMalList ?: return emptyList()

            chosenList.mapNotNull { elem ->
                val obj = elem.jsonObject
                val isSpecial = obj["isSpecial"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content == "true"
                if (isSpecial) return@mapNotNull null
                val num = obj["number"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull
                    ?: return@mapNotNull null
                val titleObj = obj["title"]?.takeIf { it !is JsonNull }?.jsonObject
                val eng = titleObj?.get("english")?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                    ?.takeIf { it.isNotBlank() }
                val rom = titleObj?.get("romaji")?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                    ?.takeIf { it.isNotBlank() }
                val runtime = obj["runtime"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull
                val overview = obj["overview"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                    ?.trim()?.takeIf { it.isNotBlank() }
                val image = obj["image"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                    ?.takeIf { it.isNotBlank() }

                KitsuEpisodeMeta(
                    number = num,
                    title = eng ?: rom ?: "Episode $num",
                    thumbnail = image,
                    durationMinutes = runtime,
                    synopsis = overview,
                )
            }.distinctBy { it.number }.sortedBy { it.number }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun fetchKitsuEpisodePageWithCount(
        kitsuAnimeId: String,
        offset: Int,
    ): Pair<List<KitsuEpisodeMeta>, Int?> {
        return try {
            val url = "https://kitsu.io/api/edge/episodes" +
                "?filter[mediaType]=Anime&filter[mediaId]=$kitsuAnimeId" +
                "&page[limit]=$KITSU_PAGE_LIMIT&page[offset]=$offset&sort=number"
            val body = kitsuClient.newCall(GET(url)).awaitSuccess().use { it.body.string() }
            val root = json.parseToJsonElement(body).jsonObject
            val totalCount = root["meta"]?.jsonObject?.get("count")?.jsonPrimitive?.intOrNull
            val dataArr = root["data"]?.jsonArray ?: return emptyList<KitsuEpisodeMeta>() to totalCount
            val items = dataArr.mapNotNull { elem ->
                val attrs = elem.jsonObject["attributes"]?.jsonObject ?: return@mapNotNull null
                val num = attrs["number"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                val title = attrs["canonicalTitle"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                    ?: "Episode $num"
                val length = attrs["length"]?.jsonPrimitive?.intOrNull
                val synopsis = attrs["synopsis"]?.jsonPrimitive?.content
                    ?.replace(Regex("\\s*\\(Source:[^)]*\\)?\\s*$"), "")
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                val thumb = attrs["thumbnail"]?.jsonObject?.let { t ->
                    t["original"]?.jsonPrimitive?.content
                        ?: t["large"]?.jsonPrimitive?.content
                        ?: t["medium"]?.jsonPrimitive?.content
                }?.takeIf { it.isNotBlank() }
                val airDate = attrs["airdate"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }

                KitsuEpisodeMeta(
                    number = num,
                    title = title,
                    thumbnail = thumb,
                    durationMinutes = length,
                    synopsis = synopsis,
                    airDate = airDate,
                )
            }
            items to totalCount
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList<KitsuEpisodeMeta>() to null
        }
    }

    private companion object {
        const val KITSU_PAGE_LIMIT = 20
        const val MAX_KITSU_EPISODES = 2000
        const val LOGO_MISS_TTL_MS = 90_000L
        const val DESKTOP_CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        val ANIPM_FLAGSHIP_ALT_PORTRAITS = mapOf(
            21 to "https://anipm.pk/banners/onepiece-p.webp",
            269 to "https://anipm.pk/banners/bleach-p.webp",
            16498 to "https://anipm.pk/banners/aot-p.webp",
            113415 to "https://anipm.pk/banners/jjk-p.webp",
            135865 to "https://anipm.pk/banners/135865-p.webp",
            187538 to "https://anipm.pk/banners/187538-p.webp",
            196187 to "https://anipm.pk/banners/196187-p.webp",
        )
    }

    private suspend fun resolveKitsuAnimeId(anime: HomeAnilistAnime): String? {
        // 1. Exact AniList ID mapping on Kitsu
        fetchKitsuIdByMapping("anilist/anime", anime.id.toString())?.let { return it }

        // 2. Fallback to MyAnimeList ID mapping on Kitsu
        anime.idMal?.let { malId ->
            fetchKitsuIdByMapping("myanimelist/anime", malId.toString())?.let { return it }
        }

        // 3. Fallback to title search on Kitsu
        val queryTitle = anime.romajiTitle ?: anime.englishTitle ?: anime.title
        return try {
            val encoded = URLEncoder.encode(queryTitle, "UTF-8")
            val url = "https://kitsu.io/api/edge/anime?filter[text]=$encoded&page[limit]=5"
            val body = kitsuClient.newCall(GET(url)).awaitSuccess().use { it.body.string() }
            val dataArr = json.parseToJsonElement(body).jsonObject["data"]?.jsonArray ?: return null
            val expectedEps = anime.episodes
            val candidates = dataArr.mapNotNull { elem ->
                val obj = elem.jsonObject
                val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val attrs = obj["attributes"]?.jsonObject ?: return@mapNotNull null
                val canonical = attrs["canonicalTitle"]?.jsonPrimitive?.content.orEmpty()
                val epCount = attrs["episodeCount"]?.jsonPrimitive?.intOrNull
                Triple(id, canonical, epCount)
            }
            val targetKeys = anime.searchTitles().map(::canonicalContinueTitleKey).filter { it.isNotBlank() }.toSet()
            val titleMatched = candidates.filter { (_, canonical, _) ->
                val normCand = canonicalContinueTitleKey(canonical)
                normCand in targetKeys || targetKeys.any { t -> normCand == t }
            }
            titleMatched.firstOrNull { (_, _, epCount) ->
                expectedEps != null && epCount == expectedEps
            }?.first ?: titleMatched.firstOrNull()?.first
                ?: candidates.firstOrNull { (_, canonical, epCount) ->
                    val normCand = canonicalContinueTitleKey(canonical)
                    expectedEps != null && epCount == expectedEps &&
                        targetKeys.any { t -> normCand.contains(t) || t.contains(normCand) }
                }?.first
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun fetchKitsuIdByMapping(site: String, externalId: String): String? {
        return try {
            val encodedSite = URLEncoder.encode(site, "UTF-8")
            val url = "https://kitsu.io/api/edge/mappings" +
                "?filter[externalSite]=$encodedSite&filter[externalId]=$externalId&include=item"
            val body = kitsuClient.newCall(GET(url)).awaitSuccess().use { it.body.string() }
            val root = json.parseToJsonElement(body).jsonObject
            val included = root["included"]?.jsonArray ?: return null
            included.firstOrNull()
                ?.jsonObject
                ?.get("id")
                ?.jsonPrimitive
                ?.content
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getSeasonChain(detail: AnilistMediaDetail): List<AnilistSeasonEntry> = withContext(Dispatchers.IO) {
        val rootAnime = detail.anime
        val seriesFormats = setOf("TV", "TV_SHORT", "ONA")
        val isSeriesRoot = rootAnime.format in seriesFormats
        val hasSeriesPrequel = detail.relations.any { rel ->
            rel.relationType == MediaRelation.PREQUEL.rawValue &&
                rel.anime.format in seriesFormats
        }

        // If user clicked a movie/OVA or a specific arc/sequel (has a TV prequel), show only its own episodes
        if (!isSeriesRoot || hasSeriesPrequel) {
            val eps = resolveEpisodeCount(rootAnime, detail.nextAiringEpisode, detail.streamingEpisodes.size)
            return@withContext listOf(
                AnilistSeasonEntry(
                    seasonNumber = 1,
                    anime = rootAnime,
                    episodeCount = eps,
                    totalEpisodes = rootAnime.episodes,
                    nextAiringEpisode = detail.nextAiringEpisode,
                ),
            )
        }

        val discovered = linkedMapOf<Int, Pair<HomeAnilistAnime, Int?>>()
        discovered[rootAnime.id] = rootAnime to detail.nextAiringEpisode

        val visited = hashSetOf(rootAnime.id)
        var currentFrontier: List<AnilistRelationEntry> = detail.relations
        var hops = 0

        while (currentFrontier.isNotEmpty() && hops < 12 && discovered.size < 12) {
            val candidatesToFetch = mutableListOf<Pair<HomeAnilistAnime, Boolean>>()
            for (rel in currentFrontier) {
                val isChainType = rel.relationType == MediaRelation.PREQUEL.rawValue ||
                    rel.relationType == MediaRelation.SEQUEL.rawValue
                if (!isChainType) continue

                val relAnime = rel.anime
                val validSeason = isValidSeriesSeason(candidate = relAnime, root = rootAnime)
                val isBridgeMovie = relAnime.format == "MOVIE" && rel.relationType == MediaRelation.SEQUEL.rawValue
                if (!validSeason && !isBridgeMovie) continue
                if (!visited.add(relAnime.id)) continue

                candidatesToFetch.add(relAnime to validSeason)
                hops++
                if (hops >= 12) break
            }

            if (candidatesToFetch.isEmpty()) break

            val fetched = coroutineScope {
                candidatesToFetch.map { (relAnime, validSeason) ->
                    async { Triple(relAnime, validSeason, fetchSeasonChainNode(relAnime.id)) }
                }.awaitAll()
            }

            val nextFrontier = mutableListOf<AnilistRelationEntry>()
            for ((relAnime, validSeason, chainInfo) in fetched) {
                if (validSeason) {
                    if (chainInfo != null) {
                        discovered[relAnime.id] = chainInfo.first to chainInfo.second
                        nextFrontier.addAll(chainInfo.third)
                    } else {
                        discovered[relAnime.id] = relAnime to null
                    }
                    if (discovered.size >= 12) break
                } else if (chainInfo != null) {
                    // Traverse through bridged canon sequel movies (e.g. Mugen Train Movie -> Entertainment District)
                    nextFrontier.addAll(chainInfo.third)
                }
            }
            currentFrontier = nextFrontier
        }

        val sorted = discovered.values.sortedWith(
            compareBy<Pair<HomeAnilistAnime, Int?>>(
                { it.first.year ?: Int.MAX_VALUE },
                { it.first.startMonth ?: Int.MAX_VALUE },
                { it.first.startDay ?: Int.MAX_VALUE },
                { it.first.id },
            ),
        )

        assignGroupedSeasonNumbers(
            sorted = sorted,
            rootAnimeId = rootAnime.id,
            fallbackStreamCount = detail.streamingEpisodes.size,
        )
    }

    private fun assignGroupedSeasonNumbers(
        sorted: List<Pair<HomeAnilistAnime, Int?>>,
        rootAnimeId: Int,
        fallbackStreamCount: Int,
    ): List<AnilistSeasonEntry> {
        val result = mutableListOf<AnilistSeasonEntry>()
        var currentSeasonNum = 0

        sorted.forEachIndexed { idx, (anime, nextEp) ->
            val prevAnime = sorted.getOrNull(idx - 1)?.first
            val subPartLabel = if (idx == 0) {
                null
            } else {
                detectSeasonSubPartLabel(anime, prevAnime, currentSeasonNum)
            }

            if (subPartLabel != null && result.isNotEmpty()) {
                val prevEntry = result.last()
                if (prevEntry.partLabel == null) {
                    result[result.lastIndex] = prevEntry.copy(partLabel = "Part 1")
                }
            } else {
                currentSeasonNum += 1
            }

            val fallbackCount = if (idx == 0 && anime.id == rootAnimeId) fallbackStreamCount else 0
            result += AnilistSeasonEntry(
                seasonNumber = currentSeasonNum.coerceAtLeast(1),
                anime = anime,
                episodeCount = resolveEpisodeCount(anime, nextEp, fallbackCount),
                totalEpisodes = anime.episodes,
                nextAiringEpisode = nextEp,
                partLabel = subPartLabel,
            )
        }
        return result
    }

    private fun detectSeasonSubPartLabel(
        anime: HomeAnilistAnime,
        previousAnime: HomeAnilistAnime?,
        currentSeasonNum: Int,
    ): String? {
        val titles = listOfNotNull(anime.englishTitle, anime.romajiTitle, anime.title)
        val partRegex = Regex("""\bPart\s+([2-9]|II|III|IV)\b""", RegexOption.IGNORE_CASE)
        for (t in titles) {
            partRegex.find(t)?.let { match ->
                val raw = match.groupValues[1].uppercase()
                val normalized = when (raw) {
                    "II" -> "2"
                    "III" -> "3"
                    "IV" -> "4"
                    else -> raw
                }
                return "Part $normalized"
            }
        }

        val courRegex = Regex("""\b(?:Cour\s*([2-9])|([2-9])(?:nd|rd|th)\s+Cour)\b""", RegexOption.IGNORE_CASE)
        for (t in titles) {
            courRegex.find(t)?.let { match ->
                val num = match.groupValues[1].ifBlank { match.groupValues[2] }
                return "Cour $num"
            }
        }

        val prevTitles = listOfNotNull(
            previousAnime?.englishTitle,
            previousAnime?.romajiTitle,
            previousAnime?.title,
        )
        val hasFinalChapters = titles.any {
            it.contains("Final Chapters", ignoreCase = true) ||
                it.contains("Kanketsu-hen", ignoreCase = true)
        }
        val prevIsFinal = prevTitles.any { it.contains("Final", ignoreCase = true) }
        if (hasFinalChapters && prevIsFinal) {
            val specialNum = titles.firstNotNullOfOrNull { t ->
                Regex("""\bSpecial\s+(\d+)\b""", RegexOption.IGNORE_CASE).find(t)?.groupValues?.getOrNull(1)
            }
            return if (specialNum != null) "Final Sp. $specialNum" else "Final"
        }

        val explicitSeasonRegex =
            Regex("""\b(?:Season\s+(\d+)|(\d+)(?:nd|rd|th)\s+Season)\b""", RegexOption.IGNORE_CASE)
        val explicitSeason = titles.firstNotNullOfOrNull { t ->
            explicitSeasonRegex.find(t)?.let { m ->
                (m.groupValues[1].ifBlank { m.groupValues[2] }).toIntOrNull()
            }
        }
        if (explicitSeason != null && explicitSeason == currentSeasonNum && currentSeasonNum > 0) {
            val sameSeasonCount = titles.size
            if (sameSeasonCount > 0) {
                return "Part 2"
            }
        }

        return null
    }

    private fun isValidSeriesSeason(candidate: HomeAnilistAnime, root: HomeAnilistAnime): Boolean {
        if (candidate.status == "NOT_YET_RELEASED") return false
        if (isSeparateSequelSeries(candidate, root)) return false
        return when (root.format) {
            "ONA" -> {
                candidate.format in setOf("ONA", "TV", "TV_SHORT") &&
                    (candidate.episodes == null || candidate.episodes >= 6 || (root.episodes ?: 0) < 6)
            }
            "TV", "TV_SHORT" -> {
                when (candidate.format) {
                    "TV" -> true
                    "TV_SHORT" -> candidate.episodes == null || candidate.episodes >= 6 || (root.episodes ?: 0) < 6
                    // Only include multi-episode ONA sequel seasons, never 1-episode ONA spin-off prequels (e.g. MONSTERS)
                    "ONA" -> (candidate.episodes ?: 0) >= 6
                    else -> false
                }
            }
            else -> false
        }
    }

    /**
     * Keeps separate named sequel series (e.g. Naruto -> Naruto: Shippuden -> Boruto,
     * Dragon Ball -> Dragon Ball Z -> Dragon Ball Super) distinct instead of merging them into Season 1/2/3.
     */
    private fun isSeparateSequelSeries(candidate: HomeAnilistAnime, root: HomeAnilistAnime): Boolean {
        val rootTitles = listOfNotNull(root.englishTitle, root.romajiTitle, root.title)
            .map { it.lowercase().trim() }
        val candTitles = listOfNotNull(candidate.englishTitle, candidate.romajiTitle, candidate.title)
            .map { it.lowercase().trim() }

        val rootPrefixes = rootTitles.map { t ->
            t.substringBefore(":").substringBefore(" - ").trim()
        }.filter { it.length >= 3 }

        val sharesPrefix = candTitles.any { ct ->
            rootPrefixes.any { rp -> ct.startsWith(rp) || ct.contains(rp) }
        }
        if (!sharesPrefix) return true

        val isLongStandaloneRun = (candidate.episodes ?: 0) >= 60
        val hasSeasonOrArcKeyword = candTitles.any { ct ->
            ct.contains("season") ||
                ct.contains("part ") ||
                ct.contains("arc") ||
                ct.contains("cour") ||
                ct.contains("hen") ||
                ct.contains("kanketsu")
        }
        if (isLongStandaloneRun && !hasSeasonOrArcKeyword) return true

        val distinctSequelMarkers = listOf(
            "shippuden",
            "shippuuden",
            "next generations",
            "brotherhood",
            "after story",
        )
        if (candTitles.any { ct -> distinctSequelMarkers.any { m -> ct.contains(m) } }) {
            return true
        }
        return false
    }

    private suspend fun fetchSeasonChainNode(
        mediaId: Int,
    ): Triple<HomeAnilistAnime, Int?, List<AnilistRelationEntry>>? {
        seasonChainNodeCache[mediaId]?.let { return it }
        cacheMutex.withLock { detailCache[mediaId] }?.let { cached ->
            val node = Triple(cached.anime, cached.nextAiringEpisode, cached.relations)
            seasonChainNodeCache[mediaId] = node
            return node
        }
        return try {
            val response = graphQlClient.query(AniListSeasonChainQuery(id = mediaId)).execute()
            val nodeData = response.dataOrElse(
                errorLog = "AniList: Failed to load season chain ($mediaId)",
                default = { null },
            ) { data ->
                val media = data.Media ?: return@dataOrElse null
                val anime = media.homeMediaFragment.toDomain() ?: return@dataOrElse null
                val rels = media.relations?.edges.orEmpty().mapNotNull { edge ->
                    val node = edge?.node ?: return@mapNotNull null
                    if (node.type != MediaType.ANIME) return@mapNotNull null
                    if (node.homeMediaFragment.isAdult == true) return@mapNotNull null
                    val relAnime = node.homeMediaFragment.toDomain() ?: return@mapNotNull null
                    val relType = edge.relationType?.rawValue ?: return@mapNotNull null
                    AnilistRelationEntry(relationType = relType, anime = relAnime)
                }
                Triple(anime, anime.nextAiringEpisode, rels)
            }
            if (nodeData != null) {
                seasonChainNodeCache[mediaId] = nodeData
            }
            nodeData
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveEpisodeCount(
        anime: HomeAnilistAnime,
        nextAiringEpisode: Int?,
        streamingCount: Int,
    ): Int {
        if (anime.format == "MOVIE" && anime.status != "NOT_YET_RELEASED") {
            return 1
        }
        return getAiredEpisodes(
            totalEpisodes = anime.episodes,
            nextEpisode = nextAiringEpisode ?: anime.nextAiringEpisode,
            status = anime.status,
            airedFallback = streamingCount,
        )
    }

    private fun parseStreamingEpisodeTitle(raw: String, fallbackNum: Int): Pair<Int, String> {
        val regex = Regex("^Episode\\s+(\\d+)\\s*[-:–]\\s*(.+)$", RegexOption.IGNORE_CASE)
        val match = regex.find(raw)
        return if (match != null) {
            val num = match.groupValues[1].toIntOrNull() ?: fallbackNum
            val title = match.groupValues[2].trim().ifBlank { "Episode $num" }
            num to title
        } else {
            val numRegex = Regex("^Episode\\s+(\\d+)\\b", RegexOption.IGNORE_CASE)
            val num = numRegex.find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: fallbackNum
            val cleaned = raw.ifBlank { "Episode $num" }
            num to cleaned
        }
    }
}

private fun HomeMediaFragment.toDomain(): HomeAnilistAnime? {
    val english = title?.english?.takeIf { it.isNotBlank() }
    val romaji = title?.romaji?.takeIf { it.isNotBlank() }
    val native = title?.native?.takeIf { it.isNotBlank() }
    val preferred = title?.userPreferred?.takeIf { it.isNotBlank() }
    val resolvedTitle = english ?: romaji ?: preferred ?: native ?: return null
    val mainStudio = studios?.nodes?.firstOrNull { !it?.name.isNullOrBlank() }?.name

    return HomeAnilistAnime(
        id = id,
        idMal = idMal,
        title = resolvedTitle,
        romajiTitle = romaji,
        englishTitle = english,
        nativeTitle = native,
        bannerImage = bannerImage?.takeIf { it.isNotBlank() },
        coverImage = coverImage?.extraLarge ?: coverImage?.large,
        description = cleanDescription(description),
        year = seasonYear ?: startDate?.year,
        season = season?.rawValue,
        startMonth = startDate?.month,
        startDay = startDate?.day,
        studio = mainStudio,
        genres = genres.orEmpty().filterNotNull(),
        durationMinutes = duration,
        episodes = episodes,
        nextAiringEpisode = nextAiringEpisode?.episode,
        averageScore = averageScore,
        format = format?.rawValue,
        status = status?.rawValue,
    )
}

private val DESC_BR_REGEX = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
private val DESC_TAG_REGEX = Regex("<[^>]+>")
private val DESC_MULTI_NEWLINE_REGEX = Regex("\n{3,}")

private fun cleanDescription(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    return raw
        .replace(DESC_BR_REGEX, "\n")
        .replace(DESC_TAG_REGEX, "")
        .replace("&quot;", "\"")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&#39;", "'")
        .replace(DESC_MULTI_NEWLINE_REGEX, "\n\n")
        .trim()
}

private val MAL_OP_DIV_REGEX = Regex("""class="theme-songs[^"]*opnening[^"]*">""")
private val MAL_ED_DIV_REGEX = Regex("""class="theme-songs[^"]*ending[^"]*">""")
private val MAL_TD_CELL_REGEX =
    Regex("""<td\s+width="84%"[^>]*>(.*?)</td>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
private val MAL_TITLE_SPAN_REGEX =
    Regex("""class="theme-song-title"[^>]*>(.*?)</span>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
private val MAL_ARTIST_SPAN_REGEX =
    Regex(
        """class="theme-song-artist"[^>]*>(.*?)</span>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
private val MAL_EP_SPAN_REGEX =
    Regex(
        """class="theme-song-episode"[^>]*>(.*?)</span>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
private val MAL_OG_IMAGE_REGEX = Regex("""property="og:image"\s+content="([^"]+)"""", RegexOption.IGNORE_CASE)
private val HTML_DECIMAL_ENTITY_REGEX = Regex("""&#(\d+);""")
private val HTML_HEX_ENTITY_REGEX = Regex("""&#x([0-9a-fA-F]+);""")

internal fun decodeHtmlEntities(raw: String): String {
    var s = raw
        .replace("&nbsp;", " ")
        .replace("&quot;", "\"")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&#039;", "'")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
    s = HTML_DECIMAL_ENTITY_REGEX.replace(s) { m ->
        m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
    }
    s = HTML_HEX_ENTITY_REGEX.replace(s) { m ->
        m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value
    }
    return s
}

internal fun parseMalOgPosterUrl(html: String): String? {
    val raw = MAL_OG_IMAGE_REGEX.find(html)?.groupValues?.getOrNull(1)?.trim() ?: return null
    if (!raw.contains("cdn.myanimelist.net/images/anime/", ignoreCase = true)) return null
    return raw.replace(Regex("""(?<!l)\.(jpg|jpeg|webp)$""", RegexOption.IGNORE_CASE), "l.$1")
}

internal fun parseJikanThemeLine(prefix: String, raw: String, animeTitle: String): AnimeThemeSong {
    val cleaned = raw.replace(Regex("^\\d+:\\s*"), "").trim()
    val titleMatch = Regex("\"([^\"]+)\"").find(cleaned)
    val rawTitle = titleMatch?.groupValues?.getOrNull(1)?.trim() ?: cleaned.substringBefore(" by ").trim()
    val cleanTitle = rawTitle.replace(Regex("\\s*\\([^)]*\\)"), "").trim().ifEmpty { rawTitle }
    val afterTitle = if (titleMatch != null) {
        cleaned.substring(titleMatch.range.last + 1).trim()
    } else {
        cleaned.substringAfter(" by ", "").let { if (it.isNotEmpty()) "by $it" else "" }
    }
    val epMatch = Regex("\\((eps?[^)]+)\\)", RegexOption.IGNORE_CASE).find(afterTitle)
    val epRange = epMatch?.groupValues?.getOrNull(1)?.trim()
    val artist = afterTitle
        .replace(Regex("\\((eps?[^)]+)\\)", RegexOption.IGNORE_CASE), "")
        .removePrefix("by ")
        .trim()
        .takeIf { it.isNotBlank() }
    val query = listOfNotNull(cleanTitle, artist, animeTitle).joinToString(" ")
    return AnimeThemeSong(
        label = prefix,
        title = cleanTitle,
        artist = artist,
        episodeRange = epRange,
        searchQuery = query,
    )
}

internal fun parseMalThemeSongsFromHtml(html: String, animeTitle: String): List<AnimeThemeSong> {
    if (html.isBlank()) return emptyList()
    val opMatch = MAL_OP_DIV_REGEX.find(html)
    val edMatch = MAL_ED_DIV_REGEX.find(html)

    fun sectionRange(startMatch: MatchResult?, nextEnd: Int): String {
        if (startMatch == null) return ""
        val start = startMatch.range.first
        val endBound = minOf(
            nextEnd,
            html.indexOf("detail-characters-list", start).takeIf { it > start } ?: html.length,
            html.indexOf("<h2>", start + 1).takeIf { it > start } ?: html.length,
        )
        return if (endBound > start) html.substring(start, endBound) else ""
    }

    val opSection = sectionRange(opMatch, edMatch?.range?.first ?: html.length)
    val edSection = sectionRange(edMatch, html.length)

    fun extractFromSection(sectionHtml: String, kindPrefix: String): List<AnimeThemeSong> {
        if (sectionHtml.isBlank()) return emptyList()
        val cells = MAL_TD_CELL_REGEX.findAll(sectionHtml).toList()
        val songs = mutableListOf<AnimeThemeSong>()
        cells.forEach { cellMatch ->
            val cellHtml = cellMatch.groupValues[1]
            val label = "$kindPrefix ${songs.size + 1}"
            val titleRaw = MAL_TITLE_SPAN_REGEX.find(cellHtml)?.groupValues?.getOrNull(1)
            if (titleRaw != null) {
                val decodedTitle = decodeHtmlEntities(titleRaw.replace(DESC_TAG_REGEX, ""))
                    .trim()
                    .trim('"')
                val cleanTitle = decodedTitle.replace(Regex("""\s*\([^)]*\)"""), "").trim().ifEmpty { decodedTitle }
                if (cleanTitle.isBlank()) return@forEach
                val artistRaw = MAL_ARTIST_SPAN_REGEX.find(cellHtml)?.groupValues?.getOrNull(1).orEmpty()
                val decodedArtist = decodeHtmlEntities(artistRaw.replace(DESC_TAG_REGEX, ""))
                    .trim()
                    .removePrefix("by ")
                    .trim()
                    .takeIf { it.isNotBlank() }
                val epRaw = MAL_EP_SPAN_REGEX.find(cellHtml)?.groupValues?.getOrNull(1).orEmpty()
                val epRange = decodeHtmlEntities(epRaw.replace(DESC_TAG_REGEX, ""))
                    .trim()
                    .removePrefix("(")
                    .removeSuffix(")")
                    .trim()
                    .takeIf { it.isNotBlank() }
                val query = listOfNotNull(cleanTitle, decodedArtist, animeTitle).joinToString(" ")
                songs += AnimeThemeSong(
                    label = label,
                    title = cleanTitle,
                    artist = decodedArtist,
                    episodeRange = epRange,
                    searchQuery = query,
                )
            } else {
                val plain = decodeHtmlEntities(
                    cellHtml.replace(Regex("""<input[^>]*>""", RegexOption.IGNORE_CASE), "")
                        .replace(DESC_TAG_REGEX, " "),
                ).replace(NORM_WHITESPACE_REGEX, " ").trim()
                if (plain.isNotBlank() &&
                    !plain.contains("No opening themes", ignoreCase = true) &&
                    !plain.contains("No ending themes", ignoreCase = true)
                ) {
                    val parsed = parseJikanThemeLine(label, plain, animeTitle)
                    if (parsed.title.isNotBlank()) {
                        songs += parsed
                    }
                }
            }
        }
        return songs
    }

    return extractFromSection(opSection, "OP") + extractFromSection(edSection, "ED")
}

private val REPO_LENIENT_JSON = Json { ignoreUnknownKeys = true }

internal fun normalizeAnipmAssetUrl(raw: String?, baseUrl: String = "https://anipm.pk"): String? {
    val trimmed = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
    return when {
        trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
        trimmed.startsWith("/") -> "${baseUrl.trimEnd('/')}$trimmed"
        else -> "${baseUrl.trimEnd('/')}/$trimmed"
    }
}

internal fun parseAnipmArtJson(body: String, baseUrl: String = "https://anipm.pk"): AnipmArtResult? {
    if (body.isBlank()) return null
    return try {
        val obj = REPO_LENIENT_JSON.parseToJsonElement(body).takeIf { it !is JsonNull }?.jsonObject
            ?: return null
        val logo = normalizeAnipmAssetUrl(
            obj["logo"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content,
            baseUrl = baseUrl,
        )
        val backdrop = normalizeAnipmAssetUrl(
            obj["backdrop"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content,
            baseUrl = baseUrl,
        )
        if (logo == null && backdrop == null) null else AnipmArtResult(logoUrl = logo, backdropUrl = backdrop)
    } catch (_: Exception) {
        null
    }
}

/**
 * Selects the sharpest vertical alt poster (`main == false`, portrait `height > width`, >= 900x1200)
 * from TVMaze `/shows/{id}/images`, falling back to the sharpest portrait poster if no HD alt exists.
 */
internal fun parseTvMazeBestPosterUrl(body: String): String? {
    if (body.isBlank()) return null
    return try {
        val arr = REPO_LENIENT_JSON.parseToJsonElement(body).jsonArray
        data class PosterCandidate(
            val id: Int,
            val isMain: Boolean,
            val width: Int,
            val height: Int,
            val url: String,
        )
        val candidates = arr.mapNotNull { elem ->
            val obj = elem.takeIf { it !is JsonNull }?.jsonObject ?: return@mapNotNull null
            val type = obj["type"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
            if (!type.equals("poster", ignoreCase = true)) return@mapNotNull null
            val id = obj["id"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull ?: 0
            val isMain = obj["main"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.booleanOrNull ?: false
            val orig = obj["resolutions"]?.takeIf { it !is JsonNull }?.jsonObject
                ?.get("original")?.takeIf { it !is JsonNull }?.jsonObject
                ?: return@mapNotNull null
            val url = orig["url"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.trim()
                ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val w = orig["width"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull ?: 0
            val h = orig["height"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull ?: 0
            if (w > 0 && h > 0 && w >= h) return@mapNotNull null
            PosterCandidate(id = id, isMain = isMain, width = w, height = h, url = url)
        }
        if (candidates.isEmpty()) return null

        candidates
            .filter { !it.isMain && it.width >= 900 && it.height >= 1200 }
            .maxWithOrNull(compareBy<PosterCandidate> { it.width.toLong() * it.height.toLong() }.thenBy { it.id })
            ?.url
            ?: candidates
                .filter { it.width >= 900 && it.height >= 1200 }
                .maxWithOrNull(compareBy<PosterCandidate> { it.width.toLong() * it.height.toLong() }.thenBy { it.id })
                ?.url
            ?: candidates
                .filter { !it.isMain && it.width >= 600 }
                .maxWithOrNull(compareBy<PosterCandidate> { it.width.toLong() * it.height.toLong() }.thenBy { it.id })
                ?.url
    } catch (_: Exception) {
        null
    }
}

/**
 * Parses OP/ED metadata and direct `.webm` video URLs from `https://graphql.animethemes.moe`.
 */
internal fun parseAnimeThemesGraphQlJson(body: String, animeTitle: String): List<AnimeThemeSong> {
    if (body.isBlank()) return emptyList()
    return try {
        val dataObj = REPO_LENIENT_JSON.parseToJsonElement(body).jsonObject["data"]
            ?.takeIf { it !is JsonNull }
            ?.jsonObject
            ?: return emptyList()

        val animeList = dataObj["findAnimeByExternalSite"]?.takeIf { it !is JsonNull }?.jsonArray
            ?: dataObj["animePagination"]?.takeIf { it !is JsonNull }?.jsonObject
                ?.get("data")?.takeIf { it !is JsonNull }?.jsonArray
            ?: return emptyList()

        val firstAnime = animeList.firstOrNull()?.takeIf { it !is JsonNull }?.jsonObject ?: return emptyList()
        val themes = firstAnime["animethemes"]?.takeIf { it !is JsonNull }?.jsonArray.orEmpty()

        data class VideoCandidate(
            val isVideoMime: Boolean,
            val isNoCredit: Boolean,
            val resolution: Int,
            val size: Long,
            val link: String,
        )

        themes.mapNotNull { themeElem ->
            val tObj = themeElem.takeIf { it !is JsonNull }?.jsonObject ?: return@mapNotNull null
            val type = tObj["type"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.uppercase() ?: "OP"
            val seq = tObj["sequence"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull ?: 1
            val songObj = tObj["song"]?.takeIf { it !is JsonNull }?.jsonObject
            val titleObj = songObj?.get("title")?.takeIf { it !is JsonNull }?.jsonObject
            val title = titleObj?.get("romaji")?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: titleObj?.get("native")?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.trim()
                    ?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null

            val artistNames = songObj?.get("performances")?.takeIf { it !is JsonNull }?.jsonArray.orEmpty()
                .mapNotNull { perfElem ->
                    val nameObj = perfElem.takeIf { it !is JsonNull }?.jsonObject
                        ?.get("artist")?.takeIf { it !is JsonNull }?.jsonObject
                        ?.get("name")?.takeIf { it !is JsonNull }?.jsonObject
                        ?: return@mapNotNull null
                    nameObj["main"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?: nameObj["native"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.trim()
                            ?.takeIf { it.isNotBlank() }
                }
                .distinct()
            val artist = artistNames.joinToString(", ").takeIf { it.isNotBlank() }

            val entries = tObj["animethemeentries"]?.takeIf { it !is JsonNull }?.jsonArray.orEmpty()
            val rawEpisodes = entries.mapNotNull { entryElem ->
                entryElem.takeIf { it !is JsonNull }?.jsonObject
                    ?.get("episodes")?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.trim()
                    ?.takeIf { it.isNotBlank() }
            }.firstOrNull()
            val epRange = rawEpisodes?.let { eps ->
                if (eps.startsWith("ep", ignoreCase = true)) {
                    eps
                } else if (eps.contains("-") || eps.contains(",")) {
                    "eps $eps"
                } else {
                    "ep $eps"
                }
            }

            val bestVideo = entries.flatMap { entryElem ->
                entryElem.takeIf { it !is JsonNull }?.jsonObject
                    ?.get("videos")?.takeIf { it !is JsonNull }?.jsonObject
                    ?.get("nodes")?.takeIf { it !is JsonNull }?.jsonArray.orEmpty()
                    .mapNotNull { vidElem ->
                        val vObj = vidElem.takeIf { it !is JsonNull }?.jsonObject ?: return@mapNotNull null
                        val link = vObj["link"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.trim()
                            ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        val mime = vObj["mimetype"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content.orEmpty()
                        val nc = vObj["nc"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.booleanOrNull ?: false
                        val res = vObj["resolution"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull ?: 0
                        val size = vObj["size"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.longOrNull ?: Long.MAX_VALUE
                        VideoCandidate(
                            isVideoMime = mime.startsWith("video/", ignoreCase = true) ||
                                link.endsWith(".webm", ignoreCase = true) ||
                                link.endsWith(".mp4", ignoreCase = true),
                            isNoCredit = nc,
                            resolution = res,
                            size = size,
                            link = link,
                        )
                    }
            }.maxWithOrNull(
                compareBy<VideoCandidate> { it.isVideoMime }
                    .thenBy { it.isNoCredit }
                    .thenBy { it.resolution }
                    .thenByDescending { it.size },
            )

            AnimeThemeSong(
                label = "$type $seq",
                title = title,
                artist = artist,
                episodeRange = epRange,
                searchQuery = listOfNotNull(title, artist, animeTitle).joinToString(" "),
                videoUrl = bestVideo?.link,
            )
        }
    } catch (_: Exception) {
        emptyList()
    }
}

private val SEQUEL_SEASON_TITLE_REGEX = Regex(
    """\b(?:Season\s+[2-9]\d*|[2-9]\d*(?:nd|rd|th)\s+Season|(?:Part|Cour)\s+[2-9]\d*|Final\s+Season|Final\s+Chapters?)\b""",
    RegexOption.IGNORE_CASE,
)

internal fun isSequelSeasonTitle(title: String?): Boolean {
    if (title.isNullOrBlank()) return false
    return SEQUEL_SEASON_TITLE_REGEX.containsMatchIn(title)
}

internal fun parseTvMazeBestBackdropUrl(body: String): String? {
    if (body.isBlank()) return null
    return try {
        val arr = REPO_LENIENT_JSON.parseToJsonElement(body).jsonArray
        data class BgCandidate(val width: Int, val height: Int, val url: String)
        val candidates = arr.mapNotNull { elem ->
            val obj = elem.takeIf { it !is JsonNull }?.jsonObject ?: return@mapNotNull null
            val type = obj["type"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
            if (!type.equals("background", ignoreCase = true)) return@mapNotNull null
            val orig = obj["resolutions"]?.takeIf { it !is JsonNull }?.jsonObject
                ?.get("original")?.takeIf { it !is JsonNull }?.jsonObject
                ?: return@mapNotNull null
            val url = orig["url"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.trim()
                ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val w = orig["width"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull ?: 0
            val h = orig["height"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull ?: 0
            if (w < 1280 || (h > 0 && w <= h)) return@mapNotNull null
            BgCandidate(width = w, height = h, url = url)
        }
        candidates.maxByOrNull { it.width.toLong() * it.height.toLong() }?.url
    } catch (_: Exception) {
        null
    }
}

internal fun parseItunesTrackMetaJson(
    body: String,
    expectedTitle: String,
    expectedArtist: String?,
): Triple<String?, String?, Long?> {
    if (body.isBlank()) return Triple(null, null, null)
    return try {
        val results = REPO_LENIENT_JSON.parseToJsonElement(body).jsonObject["results"]
            ?.takeIf { it !is JsonNull }?.jsonArray.orEmpty()
        if (results.isEmpty()) return Triple(null, null, null)
        val normExpected = normalizeAnimeTitle(expectedTitle)
        val normArtist = expectedArtist?.let(::normalizeAnimeTitle).orEmpty()

        val ranked = results.mapNotNull { elem ->
            val obj = elem.takeIf { it !is JsonNull }?.jsonObject ?: return@mapNotNull null
            val art100 = obj["artworkUrl100"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.trim()
                ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val art300 = art100.replace(Regex("""/\d+x\d+bb(\.\w+)$"""), "/300x300bb$1")
            val trackName = obj["trackName"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content.orEmpty()
            val artistName = obj["artistName"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content.orEmpty()
            val album = obj["collectionName"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.trim()
                ?.takeIf { it.isNotBlank() }
            val duration = obj["trackTimeMillis"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.longOrNull
                ?.takeIf { it > 0L }
            val nt = normalizeAnimeTitle(trackName)
            val na = normalizeAnimeTitle(artistName)
            var score = 0
            if (normExpected.isNotBlank() && nt.contains(normExpected)) score += 3
            if (normArtist.isNotBlank() && na.contains(normArtist)) score += 2
            score to Triple(art300, album, duration)
        }
        ranked.maxByOrNull { it.first }?.second ?: Triple(null, null, null)
    } catch (_: Exception) {
        Triple(null, null, null)
    }
}

internal fun parseWikipediaSeriesOverviewArcs(
    wikitext: String,
    maxEpisode: Int? = null,
): List<AnimeArc> {
    val startMatch = Regex("\\{\\{\\s*Series overview", RegexOption.IGNORE_CASE).find(wikitext)
        ?: return emptyList()
    var depth = 0
    var endIdx = -1
    var i = startMatch.range.first
    while (i < wikitext.length - 1) {
        val c = wikitext[i]
        val next = wikitext[i + 1]
        if (c == '{' && next == '{') {
            depth++
            i += 2
            continue
        }
        if (c == '}' && next == '}') {
            depth--
            i += 2
            if (depth == 0) {
                endIdx = i - 2
                break
            }
            continue
        }
        i++
    }
    if (endIdx <= startMatch.range.last) return emptyList()

    val body = wikitext.substring(startMatch.range.last + 1, endIdx)
    val fields = mutableMapOf<String, String>()
    var paramDepth = 0
    val token = StringBuilder()
    fun flushToken() {
        val raw = token.toString()
        token.setLength(0)
        val eq = raw.indexOf('=')
        if (eq > 0) {
            val key = raw.substring(0, eq).trim().lowercase()
            val value = raw.substring(eq + 1).trim()
            if (key.isNotEmpty() && value.isNotEmpty()) {
                fields[key] = value
            }
        }
    }
    var j = 0
    while (j < body.length) {
        if (j < body.length - 1 && body[j] == '{' && body[j + 1] == '{') {
            paramDepth++
            token.append("{{")
            j += 2
            continue
        }
        if (j < body.length - 1 && body[j] == '}' && body[j + 1] == '}') {
            paramDepth = (paramDepth - 1).coerceAtLeast(0)
            token.append("}}")
            j += 2
            continue
        }
        if (j < body.length - 1 && body[j] == '[' && body[j + 1] == '[') {
            paramDepth++
            token.append("[[")
            j += 2
            continue
        }
        if (j < body.length - 1 && body[j] == ']' && body[j + 1] == ']') {
            paramDepth = (paramDepth - 1).coerceAtLeast(0)
            token.append("]]")
            j += 2
            continue
        }
        if (body[j] == '|' && paramDepth == 0) {
            flushToken()
        } else {
            token.append(body[j])
        }
        j++
    }
    flushToken()

    val genericNameRegex = Regex("^(?:season|part|series)\\s*\\d+$", RegexOption.IGNORE_CASE)
    val seasonColonRegex = Regex("^#?\\s*(?:season|part|series)\\s*\\d+\\s*[:\\-–—]\\s*", RegexOption.IGNORE_CASE)
    val leadingEpisodeNumRegex = Regex("^(\\d+)")
    val arcs = mutableListOf<AnimeArc>()
    var runningStart = 1
    var index = 1
    while (index <= 60) {
        val rawEpCount = fields["episodes$index"] ?: break
        val numericCount = leadingEpisodeNumRegex.find(cleanWikiMarkup(rawEpCount))
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?.takeIf { it > 0 }

        val startEp = runningStart
        if (maxEpisode != null && maxEpisode > 0 && startEp > maxEpisode) break

        val auxName = fields["auxa$index"]?.let(::cleanWikiMarkup)?.takeIf { it.isNotBlank() }
        val linkName = fields["link$index"]?.let { raw ->
            val cleaned = cleanWikiMarkup(raw)
                .substringAfter('#', cleanedOrSelf(raw))
                .replace(Regex("\\s*\\([^)]*\\d{4}[^)]*\\)\\s*$"), "")
                .trim()
            if (seasonColonRegex.containsMatchIn(cleaned)) {
                cleaned.replace(seasonColonRegex, "").trim()
            } else {
                ""
            }
        }?.takeIf { it.isNotBlank() }
        val seasonName = fields["season$index"]?.let(::cleanWikiMarkup)
            ?.replace(Regex("\\s*\\([^)]*\\d{4}[^)]*\\)\\s*$"), "")
            ?.replace(seasonColonRegex, "")
            ?.trim()
            ?.takeIf { it.isNotBlank() }

        val arcName = auxName ?: linkName ?: seasonName
        if (numericCount == null) {
            // Ongoing final arc using a dynamic wiki template (e.g. One Piece Elbaph `{{Tmpv|...}}`)
            if (arcName != null && !genericNameRegex.matches(arcName) && maxEpisode != null && maxEpisode >= startEp) {
                arcs += AnimeArc(
                    name = arcName,
                    startEpisode = startEp,
                    endEpisode = maxEpisode,
                )
            }
            break
        }

        val endEp = runningStart + numericCount - 1
        runningStart = endEp + 1

        if (arcName != null && !genericNameRegex.matches(arcName)) {
            val clampedEnd = if (maxEpisode != null && maxEpisode > 0) minOf(endEp, maxEpisode) else endEp
            if (clampedEnd >= startEp) {
                arcs += AnimeArc(
                    name = arcName,
                    startEpisode = startEp,
                    endEpisode = clampedEnd,
                )
            }
        }
        index++
    }
    return if (arcs.size >= 2) arcs else emptyList()
}

private fun cleanedOrSelf(raw: String): String = cleanWikiMarkup(raw)

private fun cleanWikiMarkup(raw: String): String {
    return raw
        .replace(Regex("<ref[^>]*>.*?</ref>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
        .replace(Regex("<ref[^/>]*/\\s*>", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\{\\{[^}]*\\}\\}"), "")
        .replace(Regex("\\[\\[[^\\]|]*\\|([^\\]]+)\\]\\]"), "$1")
        .replace(Regex("\\[\\[([^\\]]+)\\]\\]"), "$1")
        .replace("'''", "")
        .replace("''", "")
        .replace("&ndash;", "–")
        .replace("&mdash;", "—")
        .replace("&amp;", "&")
        .replace(Regex("\\s+"), " ")
        .trim()
}

private val SEQUEL_BANNER_HINT_REGEX = Regex(
    """\b(?:season\s*[2-9]|part\s*[2-9]|cour\s*[2-9]|2nd|3rd|[4-9]th|movie|film|arc|hen|chapter|final|ii|iii|iv|v)\b""",
    RegexOption.IGNORE_CASE,
)
