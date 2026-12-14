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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
data class TaizenHeroAssets(
    val logoUrl: String? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val hasEnglishLogo: Boolean = false,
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
        .rateLimit(permits = 25, period = 1.minutes)
        .build()

    private val kitsuClient = networkHelper.client

    private val graphQlClient by lazy {
        ApolloClient.Builder()
            .serverUrl("https://graphql.anilist.co")
            .okHttpClient(publicClient)
            .dispatcher(Dispatchers.IO)
            .httpExposeErrorBody(true)
            .build()
    }

    private val cacheMutex = Mutex()
    private var feedCache: HomeAnilistFeed? = null
    private val detailCache = mutableMapOf<Int, AnilistMediaDetail>()
    private val kitsuEpisodesCache = ConcurrentHashMap<Int, List<KitsuEpisodeMeta>>()
    private val kitsuAnimeIdCache = ConcurrentHashMap<Int, String>()
    private val aniZipMappingCache = ConcurrentHashMap<Int, OptionalJsonObject>()
    private val seasonChainNodeCache =
        ConcurrentHashMap<Int, Triple<HomeAnilistAnime, Int?, List<AnilistRelationEntry>>>()
    private val tvdbLogoCache = ConcurrentHashMap<Int, String>()
    private val logoMissIds = ConcurrentHashMap.newKeySet<Int>()
    private val taizenHeroAssetsCache = ConcurrentHashMap<Int, TaizenHeroAssets>()
    private val topSectionCache = ConcurrentHashMap<Pair<Boolean, HomeTopPeriod>, List<HomeAnilistAnime>>()
    private val topGenreCache = ConcurrentHashMap<Pair<HomeTopGenre, HomeGenreSource>, List<HomeAnilistAnime>>()
    private val canonicalMatchCache = ConcurrentHashMap<String, OptionalAnilistMatch>()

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

    fun peekCachedTitleLogo(anilistId: Int): String? {
        return tvdbLogoCache[anilistId]
            ?: taizenHeroAssetsCache[anilistId]?.takeIf { it.hasEnglishLogo }?.logoUrl
            ?: taizenHeroAssetsCache[anilistId]?.logoUrl
    }

    fun peekCachedHeroArtUrl(anilistId: Int): String? {
        return taizenHeroAssetsCache[anilistId]?.let { it.posterUrl ?: it.backdropUrl }
    }

    /**
     * Fetches English anime clearlogo:
     * 1) Explicit `lang == "en"` logo from Taizen artwork (HDTVLOGO/HDMOVIELOGO/CLEARLOGO/MOVIELOGO),
     * 2) TVDB (via AniZip TVDB mapping + TVDB public series artwork),
     * 3) Taizen fallback logo if no explicit English logo was found.
     */
    suspend fun getAnimeTitleLogo(
        anilistId: Int,
        idMal: Int? = null,
        forceRefresh: Boolean = false,
    ): String? = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            tvdbLogoCache[anilistId]?.let { return@withContext it }
            taizenHeroAssetsCache[anilistId]?.takeIf { it.hasEnglishLogo }?.logoUrl?.let {
                return@withContext it
            }
            if (anilistId in logoMissIds) return@withContext null
        }

        val (taizenAssets, imdbId) = fetchTaizenFallbackAssets(
            anilistId = anilistId,
            idMal = idMal,
        )
        val englishTaizenLogo = taizenAssets?.takeIf { it.hasEnglishLogo }?.logoUrl
        val metahubLogo = if (englishTaizenLogo == null && imdbId != null) {
            "https://images.metahub.space/logo/medium/$imdbId/img".takeIf { isImageUrlReachable(it) }
        } else {
            null
        }
        val resolvedLogo = englishTaizenLogo
            ?: metahubLogo
            ?: fetchTvdbEnglishLogo(
                anilistId = anilistId,
                idMal = idMal,
                forceRefresh = forceRefresh,
            )
            ?: taizenAssets?.logoUrl

        if (resolvedLogo != null) {
            tvdbLogoCache[anilistId] = resolvedLogo
            logoMissIds.remove(anilistId)
        } else {
            logoMissIds.add(anilistId)
        }
        resolvedLogo
    }

    private suspend fun fetchAniZipMappingJson(
        anilistId: Int,
        idMal: Int?,
        forceRefresh: Boolean = false,
    ): JsonObject? {
        if (!forceRefresh) {
            aniZipMappingCache[anilistId]?.let { return it.obj }
        }
        val headers = Headers.headersOf("Accept", "application/json")
        suspend fun fetchUrl(url: String): JsonObject? {
            return try {
                val body = kitsuClient.newCall(GET(url, headers)).awaitSuccess().use { it.body.string() }
                json.parseToJsonElement(body).takeIf { it !is JsonNull }?.jsonObject
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        val root = fetchUrl("https://api.ani.zip/mappings?anilist_id=$anilistId")
            ?: idMal?.let { fetchUrl("https://api.ani.zip/mappings?mal_id=$it") }
        aniZipMappingCache[anilistId] = OptionalJsonObject(root)
        return root
    }

    private suspend fun fetchTvdbEnglishLogo(
        anilistId: Int,
        idMal: Int?,
        forceRefresh: Boolean,
    ): String? {
        val root = fetchAniZipMappingJson(anilistId, idMal, forceRefresh = forceRefresh) ?: return null
        val images = root["images"]?.takeIf { it !is JsonNull }?.jsonArray.orEmpty()
        val clearLogoFromMapping = images.mapNotNull { elem ->
            val obj = elem.takeIf { it !is JsonNull }?.jsonObject ?: return@mapNotNull null
            val coverType = obj["coverType"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content.orEmpty()
            val url = obj["url"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.trim().orEmpty()
            if (url.isBlank()) return@mapNotNull null
            if (!coverType.equals("Clearlogo", ignoreCase = true)) return@mapNotNull null
            val isTransparentLogo = url.contains("/clearlogo/", ignoreCase = true) ||
                url.contains("/clearart/", ignoreCase = true) ||
                (url.endsWith(".png", ignoreCase = true) && !url.contains("/icons/", ignoreCase = true))
            url.takeIf { isTransparentLogo }
        }.firstOrNull()
        if (clearLogoFromMapping != null) return clearLogoFromMapping

        val tvdbId = root["mappings"]?.takeIf { it !is JsonNull }?.jsonObject
            ?.get("thetvdb_id")?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull
            ?: return null

        return try {
            val html = kitsuClient.newCall(GET("https://thetvdb.com/dereferrer/series/$tvdbId"))
                .awaitSuccess()
                .use { it.body.string() }
            extractTvdbClearLogoFromHtml(html)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun extractTvdbClearLogoFromHtml(html: String): String? {
        val clearLogoRegex = Regex(
            """https://artworks\.thetvdb\.com/banners/[^"'<>\s]*/clearlogo/[^"'<>\s]*\.png""",
            RegexOption.IGNORE_CASE,
        )
        clearLogoRegex.find(html)?.value?.let { return it }

        val clearArtRegex = Regex(
            """https://artworks\.thetvdb\.com/banners/[^"'<>\s]*/clearart/[^"'<>\s]*\.png""",
            RegexOption.IGNORE_CASE,
        )
        return clearArtRegex.find(html)?.value
    }

    private suspend fun fetchTaizenFallbackAssets(
        anilistId: Int,
        idMal: Int?,
    ): Pair<TaizenHeroAssets?, String?> {
        return try {
            val selection = "{ logo externalIds { imdb } artwork { url type lang likes } }"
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
            val bodyStr = kitsuClient.newCall(request).awaitSuccess().body.string()
            val dataObj = json.parseToJsonElement(bodyStr).jsonObject["data"]
                ?.takeIf { it !is JsonNull }
                ?.jsonObject
            val byIdObj = dataObj?.get("byId")?.takeIf { it !is JsonNull }?.jsonObject
            val byMalObj = dataObj?.get("byMal")?.takeIf { it !is JsonNull }?.jsonObject
            val assets = byIdObj?.let(::parseTaizenHeroAssets)?.takeIf { it.hasEnglishLogo }
                ?: byMalObj?.let(::parseTaizenHeroAssets)?.takeIf { it.hasEnglishLogo }
                ?: byIdObj?.let(::parseTaizenHeroAssets)?.takeIf { it.logoUrl != null }
                ?: byMalObj?.let(::parseTaizenHeroAssets)
            val imdb = extractImdbId(byIdObj) ?: extractImdbId(byMalObj)
            assets to imdb
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null to null
        }
    }

    suspend fun prefetchBatchTitleLogos(anilistIds: List<Int>): List<String> = withContext(Dispatchers.IO) {
        val pending = anilistIds
            .distinct()
            .filter { id ->
                peekCachedTitleLogo(id) == null && id !in logoMissIds
            }
        if (pending.isEmpty()) {
            return@withContext anilistIds.mapNotNull(::peekCachedTitleLogo).distinct()
        }

        val discovered = mutableListOf<String>()
        val missingAfterTaizen = mutableListOf<Int>()

        // Batch-query Taizen in a single GraphQL request per chunk (instant English logos without AniZip timeouts)
        pending.chunked(25).forEach { chunk ->
            val resolvedMap = fetchTaizenBatchLogos(chunk)
            val metahubFallbackIds = mutableListOf<Pair<Int, String>>()
            chunk.forEach { id ->
                val pair = resolvedMap[id]
                val assets = pair?.first
                val imdb = pair?.second
                val logo = assets?.logoUrl
                if (assets != null && assets.hasEnglishLogo && logo != null) {
                    tvdbLogoCache[id] = logo
                    taizenHeroAssetsCache.putIfAbsent(id, assets)
                    logoMissIds.remove(id)
                    discovered += logo
                } else if (imdb != null) {
                    metahubFallbackIds += id to imdb
                } else if (logo != null) {
                    taizenHeroAssetsCache.putIfAbsent(id, assets)
                    logoMissIds.remove(id)
                    discovered += logo
                } else {
                    missingAfterTaizen += id
                }
            }
            if (metahubFallbackIds.isNotEmpty()) {
                coroutineScope {
                    metahubFallbackIds.map { (id, imdb) ->
                        async {
                            val candidate = "https://images.metahub.space/logo/medium/$imdb/img"
                            if (isImageUrlReachable(candidate)) {
                                tvdbLogoCache[id] = candidate
                                logoMissIds.remove(id)
                                discovered += candidate
                            } else {
                                val fallbackLogo = resolvedMap[id]?.first?.logoUrl
                                if (fallbackLogo != null) {
                                    discovered += fallbackLogo
                                } else {
                                    missingAfterTaizen += id
                                }
                            }
                        }
                    }.awaitAll()
                }
            }
        }

        // Only hit AniZip/TVDB for titles where Taizen had no logo at all
        if (missingAfterTaizen.isNotEmpty()) {
            coroutineScope {
                missingAfterTaizen.take(12).chunked(4).flatMap { chunk ->
                    chunk.map { id ->
                        async {
                            fetchTvdbEnglishLogo(
                                anilistId = id,
                                idMal = null,
                                forceRefresh = false,
                            )?.also { tvdbUrl ->
                                tvdbLogoCache[id] = tvdbUrl
                                logoMissIds.remove(id)
                                discovered += tvdbUrl
                            } ?: run {
                                logoMissIds.add(id)
                                null
                            }
                        }
                    }.awaitAll()
                }
            }
        }

        (discovered + anilistIds.mapNotNull(::peekCachedTitleLogo)).distinct()
    }

    private suspend fun fetchTaizenBatchLogos(
        anilistIds: List<Int>,
    ): Map<Int, Pair<TaizenHeroAssets, String?>> {
        if (anilistIds.isEmpty()) return emptyMap()
        return try {
            val selection = "{ logo externalIds { imdb } artwork { url type lang likes } }"
            val query = buildString {
                append("query {")
                anilistIds.forEachIndexed { idx, id ->
                    append(" a$idx: anime(id: $id) $selection")
                }
                append(" }")
            }
            val payload = buildJsonObject { put("query", query) }.toString()
            val request = POST(
                url = "https://taizen.moe/api/graphql",
                body = payload.toRequestBody("application/json; charset=utf-8".toMediaType()),
            )
            val bodyStr = kitsuClient.newCall(request).awaitSuccess().body.string()
            val dataObj = json.parseToJsonElement(bodyStr).jsonObject["data"]
                ?.takeIf { it !is JsonNull }
                ?.jsonObject
                ?: return emptyMap()
            buildMap {
                anilistIds.forEachIndexed { idx, id ->
                    val obj = dataObj["a$idx"]?.takeIf { it !is JsonNull }?.jsonObject ?: return@forEachIndexed
                    put(id, parseTaizenHeroAssets(obj) to extractImdbId(obj))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }
    }

    suspend fun getBatchHeroMediaAssets(
        animes: List<HomeAnilistAnime>,
        forceRefresh: Boolean = false,
    ): Map<Int, TaizenHeroAssets> = withContext(Dispatchers.IO) {
        if (animes.isEmpty()) return@withContext emptyMap()

        val result = linkedMapOf<Int, TaizenHeroAssets>()
        val missing = mutableListOf<HomeAnilistAnime>()
        animes.forEach { anime ->
            val cached = if (forceRefresh) null else taizenHeroAssetsCache[anime.id]
            if (cached != null) {
                result[anime.id] = cached
            } else {
                missing.add(anime)
            }
        }
        if (missing.isEmpty()) return@withContext result

        val selection = "{ logo art artwork { url type lang likes } externalIds { imdb } }"
        val rawNodes = try {
            val query = buildString {
                append("query { ")
                missing.forEachIndexed { idx, anime ->
                    append(
                        "a",
                    ).append(idx).append(": anime(id: ").append(anime.id).append(") ").append(selection).append(' ')
                    anime.idMal?.let { malId ->
                        append(
                            "b",
                        ).append(idx).append(": anime(idMal: ").append(malId).append(") ").append(selection).append(' ')
                    }
                }
                append("}")
            }
            val payload = buildJsonObject { put("query", query) }.toString()
            val request = POST(
                url = "https://taizen.moe/api/graphql",
                body = payload.toRequestBody("application/json; charset=utf-8".toMediaType()),
            )
            val bodyStr = kitsuClient.newCall(request).awaitSuccess().body.string()
            val dataObj = json.parseToJsonElement(bodyStr).jsonObject["data"]
                ?.takeIf { it !is JsonNull }
                ?.jsonObject

            missing.mapIndexed { idx, anime ->
                val byIdObj = dataObj?.get("a$idx")?.takeIf { it !is JsonNull }?.jsonObject
                val byMalObj = dataObj?.get("b$idx")?.takeIf { it !is JsonNull }?.jsonObject
                Triple(anime.id, byIdObj, byMalObj)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            missing.map { Triple(it.id, null, null) }
        }

        val resolvedList = coroutineScope {
            rawNodes.map { (id, byIdObj, byMalObj) ->
                async {
                    val primary = byIdObj?.let(::parseTaizenHeroAssets)
                    val secondary = byMalObj?.let(::parseTaizenHeroAssets)
                    val chosenLogoAsset = when {
                        primary?.hasEnglishLogo == true -> primary
                        secondary?.hasEnglishLogo == true -> secondary
                        primary?.logoUrl != null -> primary
                        else -> secondary
                    }
                    val baseLogo = chosenLogoAsset?.logoUrl
                    val hasEnglishLogo = chosenLogoAsset?.hasEnglishLogo == true
                    var posterUrl = primary?.posterUrl ?: secondary?.posterUrl
                    if (posterUrl == null) {
                        val imdb = extractImdbId(byIdObj) ?: extractImdbId(byMalObj)
                        if (imdb != null) {
                            val candidate = "https://images.metahub.space/poster/large/$imdb/img"
                            if (isImageUrlReachable(candidate)) {
                                posterUrl = candidate
                            }
                        }
                    }
                    val backdropUrl = primary?.backdropUrl ?: secondary?.backdropUrl
                    val cachedTvdb = tvdbLogoCache[id]
                    val assets = TaizenHeroAssets(
                        logoUrl = cachedTvdb ?: baseLogo,
                        posterUrl = posterUrl,
                        backdropUrl = backdropUrl,
                        hasEnglishLogo = cachedTvdb != null || hasEnglishLogo,
                    )
                    id to assets
                }
            }.awaitAll()
        }

        resolvedList.forEach { (id, assets) ->
            taizenHeroAssetsCache[id] = assets
            result[id] = assets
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

    private suspend fun isImageUrlReachable(url: String): Boolean {
        return try {
            val req = Request.Builder().url(url).head().build()
            kitsuClient.newCall(req).awaitSuccess().use { it.isSuccessful }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private fun parseTaizenHeroAssets(obj: JsonObject): TaizenHeroAssets {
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

        val logoArtwork = artworks
            .filter {
                it.second in setOf("HDTVLOGO", "HDMOVIELOGO", "CLEARLOGO", "MOVIELOGO")
            }
            .sortedWith(
                compareBy<Triple<String, String, Pair<String?, Int>>> {
                    when {
                        it.third.first.equals("en", ignoreCase = true) -> 0
                        it.third.first == null || it.third.first == "00" -> 1
                        else -> 2
                    }
                }
                    .thenBy {
                        when (it.second) {
                            "HDTVLOGO", "HDMOVIELOGO" -> 0
                            else -> 1
                        }
                    }
                    .thenByDescending { it.third.second },
            )
            .firstOrNull()

        val hasEnglishLogo = logoArtwork?.third?.first.equals("en", ignoreCase = true)
        val resolvedLogo = logoArtwork?.first ?: logo

        // Strictly use high-res portrait posters (1000x1426 Fanart poster) instead of landscape banners
        val posterUrl = verticalPoster
        val backdropUrl = show4kBg ?: art ?: showBg

        return TaizenHeroAssets(
            logoUrl = resolvedLogo,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            hasEnglishLogo = hasEnglishLogo,
        )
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
            } ?: return@withContext Result.failure(IllegalStateException("Anime details unavailable"))

            cacheMutex.withLock {
                detailCache[mediaId] = detail
            }
            Result.success(detail)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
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

        val (aniZipEpisodes, taizenEpisodes) = coroutineScope {
            val aniZipDeferred = async { fetchAniZipEpisodesMetadata(anime, forceRefresh = forceRefresh) }
            val taizenDeferred = async { fetchTaizenEpisodesMetadata(anime) }
            aniZipDeferred.await() to taizenDeferred.await()
        }

        // Prioritize AniZip (TVDB screencaps + English titles) over Taizen so reliable previews appear first
        var merged = mergeEpisodeMetadata(aniZipEpisodes, taizenEpisodes)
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
                merged = mergeEpisodeMetadata(aniZipEpisodes, initialChunk, taizenEpisodes)
            }
        }

        if (merged.isNotEmpty()) {
            kitsuEpisodesCache[anime.id] = merged
        }
        merged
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
                val rawTitle = listOf("en", "x-jat", "ja").firstNotNullOfOrNull { lang ->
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
            val bodyStr = kitsuClient.newCall(request).awaitSuccess().body.string()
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

        if (!isSeriesRoot) {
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

    private suspend fun fetchSeasonChainNode(
        mediaId: Int,
    ): Triple<HomeAnilistAnime, Int?, List<AnilistRelationEntry>>? {
        seasonChainNodeCache[mediaId]?.let { return it }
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
