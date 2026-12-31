package eu.kanade.tachiyomi.ui.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import eu.kanade.tachiyomi.data.coil.AnilistImagePrefetcher
import eu.kanade.tachiyomi.data.track.anilist.AnilistDiscoveryRepository
import eu.kanade.tachiyomi.data.track.anilist.AnilistMediaDetail
import eu.kanade.tachiyomi.data.track.anilist.AnilistRelationEntry
import eu.kanade.tachiyomi.data.track.anilist.AnilistSeasonEntry
import eu.kanade.tachiyomi.data.track.anilist.AnimeArc
import eu.kanade.tachiyomi.data.track.anilist.AnimeThemeSong
import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import eu.kanade.tachiyomi.data.track.anilist.KitsuEpisodeMeta
import eu.kanade.tachiyomi.data.track.anilist.getAiredEpisodes
import eu.kanade.tachiyomi.data.track.anilist.isPlaceholderEpisodeTitle
import eu.kanade.tachiyomi.data.track.anilist.isSequelSeasonTitle
import eu.kanade.tachiyomi.ui.player.FillerSkipState
import eu.kanade.tachiyomi.ui.profile.LikedAnimeStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.anime.interactor.GetLibraryAnime
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.library.model.LibraryAnime
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

enum class DetailTab {
    OVERVIEW,
    EPISODES,
    MUSIC,
    RELATIONS,
}

@Immutable
data class DetailEpisodeUi(
    val number: Int,
    val title: String,
    val thumbnail: String?,
    val durationText: String?,
    val description: String?,
    val airDateText: String? = null,
    val isUnreleased: Boolean = false,
    val airingAtEpochSec: Long? = null,
    val isFiller: Boolean = false,
    val isRecap: Boolean = false,
)

@Immutable
data class AnilistDetailUiState(
    val rootAnime: HomeAnilistAnime? = null,
    val detail: AnilistMediaDetail? = null,
    val titleLogoUrl: String? = null,
    val heroArtUrl: String? = null,
    val isResolvingHeroArt: Boolean = false,
    val seasons: List<AnilistSeasonEntry> = emptyList(),
    val selectedSeasonIndex: Int = 0,
    val arcs: List<AnimeArc> = emptyList(),
    val selectedArcIndex: Int? = null,
    val selectedTab: DetailTab = DetailTab.EPISODES,
    val episodes: List<DetailEpisodeUi> = emptyList(),
    val selectedEpisodeNumber: Int = 1,
    val continueSeasonNumber: Int = 1,
    val continueEpisodeNumber: Int = 1,
    val hasWatchProgress: Boolean = false,
    val isLoading: Boolean = true,
    val isLoadingSeasonEpisodes: Boolean = false,
    val themeSongs: List<AnimeThemeSong> = emptyList(),
    val selectedMusicSeasonNumber: Int? = null,
    val isLoadingMusic: Boolean = false,
    val error: String? = null,
    val watchlist: List<LibraryAnime> = emptyList(),
    val watchlistNormalizedTitles: Set<String> = emptySet(),
    val isWatchlistLoading: Boolean = false,
    val isLiked: Boolean = false,
    val skipFillers: Boolean = false,
    val fillerSkipNotice: String? = null,
    val autoStreamingEpisode: Int? = null,
    val streamSheetState: StreamSheetState? = null,
) {
    val hasFillerEpisodes: Boolean
        get() = episodes.any { it.isFiller }

    val selectedSeason: AnilistSeasonEntry?
        get() = seasons.getOrNull(selectedSeasonIndex)

    val activeAnime: HomeAnilistAnime?
        get() = selectedSeason?.anime ?: detail?.anime ?: rootAnime

    val airedEpisodeCount: Int
        get() = selectedSeason?.episodeCount
            ?: seasons.sumOf { it.episodeCount }.takeIf { seasons.isNotEmpty() }
            ?: episodes.size

    val plannedTotalEpisodeCount: Int?
        get() = selectedSeason?.totalEpisodes ?: activeAnime?.episodes

    val totalEpisodeCount: Int
        get() = airedEpisodeCount

    val musicSeasonNumbers: List<Int>
        get() = seasons.map { it.seasonNumber }.distinct().sorted()

    val filteredThemeSongs: List<AnimeThemeSong>
        get() = filterThemeSongsBySeason(themeSongs, selectedMusicSeasonNumber)

    fun isInWatchlist(): Boolean {
        val target = rootAnime ?: detail?.anime ?: return false
        return target.isInNormalizedWatchlist(watchlistNormalizedTitles)
    }
}

@AssistedInject
class AnilistDetailViewModel(
    @Assisted private val anilistId: Int,
    @Assisted private val initialAnime: HomeAnilistAnime?,
    private val anilistRepository: AnilistDiscoveryRepository,
    private val streamHelper: AnilistSourceStreamHelper,
    private val imagePrefetcher: AnilistImagePrefetcher,
    private val getLibraryAnime: GetLibraryAnime,
    private val getHistory: GetHistory,
    private val likedAnimeStore: LikedAnimeStore,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(anilistId: Int, initialAnime: HomeAnilistAnime?): AnilistDetailViewModel
    }

    private val detailLoadState = MutableStateFlow(
        DetailLoadBundle(
            rootAnime = initialAnime,
            titleLogoUrl = anilistRepository.peekCachedTitleLogo(anilistId),
            heroArtUrl = anilistRepository.peekCachedHeroArtUrl(anilistId),
            isResolvingHeroArt = anilistRepository.peekCachedHeroArtUrl(anilistId) == null,
            isLoading = true,
        ),
    )
    private val selectedTab = MutableStateFlow(DetailTab.EPISODES)
    private val selectedEpisodeNumber = MutableStateFlow(1)
    private val isWatchlistLoading = MutableStateFlow(false)
    private val autoStreamingEpisode = MutableStateFlow<Int?>(null)
    private val streamSheetState = MutableStateFlow<StreamSheetState?>(null)

    private var preferredEpisodeForStream: Int? = null
    private var seasonLoadJob: Job? = null
    private var allSeasonsMusicJob: Job? = null
    private var musicEnrichJob: Job? = null
    private var streamJob: Job? = null
    private var episodeResolveJob: Job? = null
    private var fillerJob: Job? = null
    private val requestedEpisodeChunks = ConcurrentHashMap.newKeySet<String>()
    private val seenStreamingSignatures = mutableMapOf<Pair<String, String>, Int>()

    private val _events = Channel<HomeEvent>(Channel.UNLIMITED)
    val events: Flow<HomeEvent> = _events.receiveAsFlow()

    private val watchlistFlow = getLibraryAnime.subscribe()
        .catch { error ->
            logcat(LogPriority.ERROR, error) { "Failed to load watchlist in detail screen" }
            emit(emptyList())
        }

    private val historyFlow = getHistory.subscribe("")
        .catch { emit(emptyList()) }

    private val uiControlsFlow = combine(
        selectedTab,
        selectedEpisodeNumber,
        isWatchlistLoading,
        autoStreamingEpisode,
        streamSheetState,
    ) { tab, epNum, wlLoading, autoEp, streamSheet ->
        UiControlsBundle(tab, epNum, wlLoading, autoEp, streamSheet)
    }

    val state: StateFlow<AnilistDetailUiState> = combine(
        detailLoadState,
        watchlistFlow,
        historyFlow,
        uiControlsFlow,
        likedAnimeStore.liked,
    ) { values ->
        val loadBundle = values[0] as DetailLoadBundle

        @Suppress("UNCHECKED_CAST")
        val watchlist = values[1] as List<LibraryAnime>

        @Suppress("UNCHECKED_CAST")
        val historyList = values[2] as List<tachiyomi.domain.history.model.HistoryWithRelations>
        val controls = values[3] as UiControlsBundle
        val watchlistKeys = watchlist.mapTo(HashSet()) { streamHelper.normalizeTitle(it.anime.title) }
        val activeSeason = loadBundle.seasons.getOrNull(loadBundle.selectedSeasonIndex)
        val candidateTitles = buildList {
            activeSeason?.anime?.searchTitles()?.let(::addAll)
            loadBundle.rootAnime?.searchTitles()?.let(::addAll)
        }.map { streamHelper.normalizeTitle(it) }.toSet()

        val historyMatch = historyList.firstOrNull { hist ->
            streamHelper.normalizeTitle(hist.title) in candidateTitles
        }

        val continueSeasonNum = activeSeason?.seasonNumber ?: 1
        val continueEpNum = historyMatch?.episodeNumber?.toInt()?.coerceAtLeast(1) ?: 1
        val targetForLike = loadBundle.rootAnime ?: loadBundle.detail?.anime
        val liked = targetForLike != null && likedAnimeStore.isLiked(targetForLike.id, targetForLike.title)

        AnilistDetailUiState(
            rootAnime = loadBundle.rootAnime,
            detail = loadBundle.detail,
            titleLogoUrl = loadBundle.titleLogoUrl,
            heroArtUrl = loadBundle.heroArtUrl,
            isResolvingHeroArt = loadBundle.isResolvingHeroArt,
            seasons = loadBundle.seasons,
            selectedSeasonIndex = loadBundle.selectedSeasonIndex,
            arcs = loadBundle.arcs,
            selectedArcIndex = loadBundle.selectedArcIndex,
            selectedTab = controls.selectedTab,
            episodes = loadBundle.episodes,
            selectedEpisodeNumber = controls.selectedEpisodeNumber,
            continueSeasonNumber = continueSeasonNum,
            continueEpisodeNumber = continueEpNum,
            hasWatchProgress = historyMatch != null,
            isLoading = loadBundle.isLoading,
            isLoadingSeasonEpisodes = loadBundle.isLoadingSeasonEpisodes,
            themeSongs = loadBundle.themeSongs,
            selectedMusicSeasonNumber = loadBundle.selectedMusicSeasonNumber,
            isLoadingMusic = loadBundle.isLoadingMusic,
            error = loadBundle.error,
            watchlist = watchlist,
            watchlistNormalizedTitles = watchlistKeys,
            isWatchlistLoading = controls.isWatchlistLoading,
            isLiked = liked,
            skipFillers = loadBundle.skipFillers,
            fillerSkipNotice = loadBundle.fillerSkipNotice,
            autoStreamingEpisode = controls.autoStreamingEpisode,
            streamSheetState = controls.streamSheetState,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AnilistDetailUiState(
            rootAnime = initialAnime,
            titleLogoUrl = anilistRepository.peekCachedTitleLogo(anilistId),
            heroArtUrl = anilistRepository.peekCachedHeroArtUrl(anilistId),
            isResolvingHeroArt = anilistRepository.peekCachedHeroArtUrl(anilistId) == null,
        ),
    )

    init {
        loadDetail()
    }

    fun refresh() {
        loadDetail(forceRefresh = true)
    }

    private fun loadDetail(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            detailLoadState.update { it.copy(isLoading = it.detail == null, error = null) }

            // Fetch exact-ID logo & 16:9 horizontal detail banner immediately in parallel
            val fastLogoJob = launch {
                if (initialAnime != null) {
                    val bannerDeferred = async {
                        withTimeoutOrNull(2_200L) {
                            anilistRepository.getDetailBannerUrl(
                                anime = initialAnime,
                                forceRefresh = forceRefresh,
                            )
                        }
                    }
                    val logoDeferred = async {
                        anilistRepository.getAnimeTitleLogo(
                            anilistId = anilistId,
                            idMal = initialAnime.idMal,
                            anime = initialAnime,
                            forceRefresh = forceRefresh,
                        )
                    }
                    val logoUrl = logoDeferred.await()
                    val bannerArtUrl = bannerDeferred.await()
                    if (!logoUrl.isNullOrBlank()) imagePrefetcher.prefetchUrls(listOf(logoUrl))
                    if (!bannerArtUrl.isNullOrBlank()) imagePrefetcher.prefetchUrls(listOf(bannerArtUrl))
                    detailLoadState.update { current ->
                        val nextLogo = if (!logoUrl.isNullOrBlank()) {
                            logoUrl
                        } else {
                            current.titleLogoUrl
                        }
                        val resolvedHero = bannerArtUrl
                            ?: current.heroArtUrl
                            ?: initialAnime.bannerImage
                            ?: initialAnime.coverImage
                        val updatedEpisodes = if (!bannerArtUrl.isNullOrBlank()) {
                            current.episodes.map { ep ->
                                val isGenericFallback = ep.thumbnail.isNullOrBlank() ||
                                    ep.thumbnail == initialAnime.bannerImage ||
                                    ep.thumbnail == initialAnime.coverImage
                                if (isGenericFallback && !ep.isUnreleased) {
                                    ep.copy(thumbnail = bannerArtUrl)
                                } else {
                                    ep
                                }
                            }
                        } else {
                            current.episodes
                        }
                        current.copy(
                            titleLogoUrl = nextLogo,
                            heroArtUrl = resolvedHero,
                            episodes = updatedEpisodes,
                            isResolvingHeroArt = false,
                        )
                    }
                } else {
                    val url = anilistRepository.getAnimeTitleLogo(
                        anilistId = anilistId,
                        idMal = null,
                        forceRefresh = forceRefresh,
                    )
                    if (!url.isNullOrBlank()) {
                        imagePrefetcher.prefetchUrls(listOf(url))
                        detailLoadState.update { current ->
                            current.copy(titleLogoUrl = url)
                        }
                    }
                }
            }

            // Start episode metadata in parallel with AniList detail so opening/closing multiple anime never blocks thumbnails
            val earlyEpisodesDeferred = initialAnime?.takeIf {
                !(it.format == "MOVIE" && it.status != "NOT_YET_RELEASED")
            }?.let { earlyAnime ->
                async {
                    anilistRepository.getSeasonEpisodesMetadata(
                        anime = earlyAnime,
                        forceRefresh = forceRefresh,
                        knownEpisodeCount = earlyAnime.episodes,
                    )
                }
            }

            // Start theme songs immediately when initialAnime already carries idMal so Music tab opens populated
            val initialMalId = initialAnime?.idMal
            val initialTitle = initialAnime?.title?.takeIf { it.isNotBlank() }
            val musicStartedEarly = initialMalId != null && initialTitle != null
            if (musicStartedEarly && initialTitle != null) {
                detailLoadState.update { it.copy(isLoadingMusic = true) }
                launch {
                    val rawSongs = anilistRepository.getAnimeThemeSongs(
                        anilistId = anilistId,
                        malId = initialMalId,
                        animeTitle = initialTitle,
                    )
                    val songs = rawSongs.map { song ->
                        song.copy(
                            seasonAnilistId = song.seasonAnilistId ?: anilistId,
                            seasonMalId = song.seasonMalId ?: initialMalId,
                            seasonAnimeTitle = song.seasonAnimeTitle ?: initialTitle,
                        )
                    }
                    detailLoadState.update { current ->
                        // Keep multi-season aggregate if all-seasons job already populated it
                        if (current.themeSongs.any { it.seasonAnilistId != null && it.seasonAnilistId != anilistId }) {
                            current
                        } else {
                            current.copy(themeSongs = songs, isLoadingMusic = false)
                        }
                    }
                    if (songs.isNotEmpty()) {
                        val targetLimit = if (selectedTab.value == DetailTab.MUSIC) songs.size else 6
                        enrichSongsProgressivelyInChunks(songs.take(targetLimit))
                    }
                }
            }

            anilistRepository.getMediaDetail(anilistId, forceRefresh = forceRefresh)
                .onSuccess { detail ->
                    val effectiveNextAiring = detail.nextAiringEpisode ?: detail.anime.nextAiringEpisode
                    val initialCount = if (detail.anime.format == "MOVIE" &&
                        detail.anime.status != "NOT_YET_RELEASED"
                    ) {
                        1
                    } else {
                        getAiredEpisodes(
                            totalEpisodes = detail.anime.episodes,
                            nextEpisode = effectiveNextAiring,
                            status = detail.anime.status,
                            airedFallback = detail.streamingEpisodes.size,
                        )
                    }
                    val kitsuDeferred = async {
                        earlyEpisodesDeferred?.await()
                            ?.takeIf { it.isNotEmpty() }
                            ?: anilistRepository.getSeasonEpisodesMetadata(
                                anime = detail.anime,
                                forceRefresh = forceRefresh,
                                knownEpisodeCount = initialCount.takeIf { it > 0 } ?: detail.anime.episodes,
                            )
                    }
                    val seasonsDeferred = async {
                        anilistRepository.getSeasonChain(detail)
                    }

                    detailLoadState.update {
                        it.copy(
                            isLoadingMusic = if (musicStartedEarly) it.isLoadingMusic else true,
                        )
                    }
                    if (!musicStartedEarly || (initialMalId == null && detail.anime.idMal != null)) {
                        launch {
                            val rawSongs = anilistRepository.getAnimeThemeSongs(
                                anilistId = detail.anime.id,
                                malId = detail.anime.idMal,
                                animeTitle = detail.anime.title,
                            )
                            val songs = rawSongs.map { song ->
                                song.copy(
                                    seasonAnilistId = song.seasonAnilistId ?: detail.anime.id,
                                    seasonMalId = song.seasonMalId ?: detail.anime.idMal,
                                    seasonAnimeTitle = song.seasonAnimeTitle ?: detail.anime.title,
                                )
                            }
                            detailLoadState.update { current ->
                                if (current.themeSongs.any {
                                        it.seasonAnilistId != null &&
                                            it.seasonAnilistId != detail.anime.id
                                    }
                                ) {
                                    current
                                } else {
                                    current.copy(themeSongs = songs, isLoadingMusic = false)
                                }
                            }
                            if (songs.isNotEmpty()) {
                                val targetLimit = if (selectedTab.value == DetailTab.MUSIC) songs.size else 6
                                enrichSongsProgressivelyInChunks(songs.take(targetLimit))
                            }
                        }
                    }

                    launch {
                        fastLogoJob.join()
                        val currentResolvedLogo =
                            detailLoadState.value.titleLogoUrl ?: anilistRepository.getAnimeTitleLogo(
                                anilistId = detail.anime.id,
                                idMal = detail.anime.idMal,
                                anime = detail.anime,
                                forceRefresh = forceRefresh,
                            )

                        // Keep Featured Anime and Anime Detail logos 100% consistent:
                        // only suppress if a non-TV special/movie/OVA recycles its parent TV series' exact logo URL.
                        val needsParentLogos = currentResolvedLogo != null && (
                            detail.anime.format in setOf("MOVIE", "SPECIAL", "OVA") ||
                                (
                                    detail.anime.format in setOf("TV", "TV_SHORT", "ONA") &&
                                        currentResolvedLogo.contains("taizen.moe", ignoreCase = true) &&
                                        detail.relations.any { it.relationType == "PREQUEL" }
                                    )
                            )
                        val parentLogoUrls = if (needsParentLogos) {
                            val parentRelations = detail.relations.filter { rel ->
                                rel.relationType in setOf("PREQUEL", "PARENT") &&
                                    rel.anime.format in setOf("TV", "TV_SHORT", "ONA")
                            }
                            if (parentRelations.isNotEmpty()) {
                                coroutineScope {
                                    parentRelations.map { rel ->
                                        async {
                                            anilistRepository.peekCachedTitleLogo(rel.anime.id)
                                                ?: anilistRepository.getAnimeTitleLogo(
                                                    anilistId = rel.anime.id,
                                                    idMal = rel.anime.idMal,
                                                    anime = rel.anime,
                                                )
                                        }
                                    }.awaitAll().filterNotNull().toSet()
                                }
                            } else {
                                emptySet()
                            }
                        } else {
                            emptySet()
                        }
                        val suppressDuplicateLogo = shouldSuppressSeriesLogoForMedia(
                            format = detail.anime.format,
                            title = detail.anime.englishTitle ?: detail.anime.title,
                            relations = detail.relations,
                            resolvedLogoUrl = currentResolvedLogo,
                            parentLogoUrls = parentLogoUrls,
                        )

                        val needsBanner = detailLoadState.value.heroArtUrl == null
                        val ownBanner = if (needsBanner) {
                            anilistRepository.getDetailBannerUrl(
                                anime = detail.anime,
                                forceRefresh = forceRefresh,
                            )
                        } else {
                            null
                        }
                        val resolvedBanner = if (needsBanner && ownBanner.isNullOrBlank()) {
                            // If this sequel/movie has no own banner, fall back to the main series (prequel/parent) banner
                            val parentAnime = detail.relations
                                .firstOrNull { it.relationType == "PREQUEL" || it.relationType == "PARENT" }
                                ?.anime
                            parentAnime?.let { parent ->
                                anilistRepository.getDetailBannerUrl(
                                    anime = parent,
                                    forceRefresh = false,
                                ) ?: parent.bannerImage?.takeIf { it.isNotBlank() }
                            }
                        } else {
                            ownBanner
                        }
                        val finalLogo = if (suppressDuplicateLogo) null else currentResolvedLogo
                        val resolvedSequelLogo = if (
                            detail.anime.format != "MOVIE" &&
                            finalLogo != null &&
                            parentLogoUrls.isNotEmpty() &&
                            finalLogo in parentLogoUrls &&
                            finalLogo.contains("taizen.moe", ignoreCase = true)
                        ) {
                            // Subtitle sequels like Bleach: TYBW share the parent's Taizen show ID/logo;
                            // check AniPM under the prequel title for the updated sequel logo (e.g. TYBW).
                            val prequelAnime = detail.relations.firstOrNull { it.relationType == "PREQUEL" }?.anime
                            val prequelAnipmLogo = prequelAnime?.let {
                                anilistRepository.fetchAnipmArt(
                                    anilistId = it.id,
                                    idMal = it.idMal,
                                    anime = it,
                                    forceRefresh = forceRefresh,
                                )?.logoUrl
                            }
                            prequelAnipmLogo?.takeIf { it != finalLogo } ?: finalLogo
                        } else {
                            finalLogo
                        }
                        if (!resolvedSequelLogo.isNullOrBlank()) {
                            imagePrefetcher.prefetchUrls(listOf(resolvedSequelLogo))
                        }
                        if (!resolvedBanner.isNullOrBlank()) imagePrefetcher.prefetchUrls(listOf(resolvedBanner))
                        detailLoadState.update { current ->
                            current.copy(
                                titleLogoUrl = resolvedSequelLogo,
                                heroArtUrl = current.heroArtUrl
                                    ?: resolvedBanner
                                    ?: detail.anime.bannerImage
                                    ?: detail.anime.coverImage,
                                isResolvingHeroArt = false,
                            )
                        }
                    }

                    val initialEpisodes = buildEpisodeList(
                        detail = detail,
                        kitsuMeta = emptyList(),
                        seasonNumber = 1,
                        targetCount = initialCount,
                        nextAiringEpisode = effectiveNextAiring,
                    )

                    // Show overview, relations, trailer, and initial episode count right away
                    detailLoadState.update { current ->
                        current.copy(
                            rootAnime = detail.anime,
                            detail = detail,
                            seasons = current.seasons.ifEmpty {
                                listOf(
                                    AnilistSeasonEntry(
                                        seasonNumber = 1,
                                        anime = detail.anime,
                                        episodeCount = initialCount,
                                        totalEpisodes = detail.anime.episodes,
                                        nextAiringEpisode = effectiveNextAiring,
                                    ),
                                )
                            },
                            episodes = if (current.episodes.isEmpty() ||
                                current.episodes.size != initialEpisodes.size
                            ) {
                                initialEpisodes
                            } else {
                                current.episodes
                            },
                            isLoading = false,
                            isLoadingSeasonEpisodes = true,
                            error = null,
                        )
                    }

                    // Start fetching arcs immediately in parallel for long-running shows so the button appears fast
                    if (initialCount >= 36) {
                        launch {
                            val resolvedArcs = anilistRepository.getAnimeArcs(
                                anime = detail.anime,
                                maxEpisode = initialCount,
                            )
                            if (resolvedArcs.size >= 2) {
                                detailLoadState.update { current ->
                                    val activeEpCount = current.seasons.getOrNull(current.selectedSeasonIndex)
                                        ?.episodeCount ?: initialCount
                                    if (activeEpCount >= 36) {
                                        current.copy(arcs = resolvedArcs)
                                    } else {
                                        current
                                    }
                                }
                            }
                        }
                    }

                    // Publish accurate season list first without blocking on Taizen/Kitsu episode metadata
                    val fullSeasons = seasonsDeferred.await()
                    if (fullSeasons.size > 1) {
                        loadAllSeasonsThemeSongs(fullSeasons)
                    } else if (fullSeasons.size == 1) {
                        val soleSeason = fullSeasons.first()
                        detailLoadState.update { current ->
                            current.copy(
                                themeSongs = current.themeSongs.map { song ->
                                    song.copy(
                                        seasonNumber = song.seasonNumber ?: soleSeason.seasonNumber,
                                        seasonLabel = song.seasonLabel ?: "Season ${soleSeason.seasonNumber}",
                                    )
                                },
                            )
                        }
                    }
                    val selectedIdx = fullSeasons.indexOfFirst { it.anime.id == anilistId }
                        .takeIf { it >= 0 } ?: 0
                    val chosenSeason = fullSeasons.getOrNull(selectedIdx)
                    val resolvedSeasonNum = chosenSeason?.seasonNumber ?: 1
                    val resolvedCount = chosenSeason?.episodeCount ?: initialCount
                    val resolvedNextAiring = chosenSeason?.nextAiringEpisode ?: detail.nextAiringEpisode

                    val seasonBaselineEpisodes = buildEpisodeList(
                        detail = detail,
                        kitsuMeta = emptyList(),
                        seasonNumber = resolvedSeasonNum,
                        targetCount = resolvedCount,
                        nextAiringEpisode = resolvedNextAiring,
                    )

                    detailLoadState.update { current ->
                        current.copy(
                            rootAnime = detail.anime,
                            detail = detail,
                            seasons = fullSeasons,
                            selectedSeasonIndex = selectedIdx,
                            episodes = seasonBaselineEpisodes,
                            isLoading = false,
                            error = null,
                        )
                    }

                    // Enrich episode titles, thumbnails, durations, and descriptions once ready
                    val metaEpisodes = kitsuDeferred.await()
                    val enrichedEpisodes = buildEpisodeList(
                        detail = detail,
                        kitsuMeta = metaEpisodes,
                        seasonNumber = resolvedSeasonNum,
                        targetCount = resolvedCount,
                        nextAiringEpisode = resolvedNextAiring,
                    )

                    detailLoadState.update { current ->
                        if (current.selectedSeasonIndex == selectedIdx) {
                            current.copy(
                                episodes = enrichedEpisodes,
                                isLoadingSeasonEpisodes = false,
                            )
                        } else {
                            current.copy(isLoadingSeasonEpisodes = false)
                        }
                    }
                    fetchFillerFlagsForSeason(
                        seasonIndex = selectedIdx,
                        idMal = chosenSeason?.anime?.idMal ?: detail.anime.idMal,
                    )
                }
                .onFailure { error ->
                    logcat(LogPriority.ERROR, error) { "Failed to load AniList detail for $anilistId" }
                    detailLoadState.update {
                        it.copy(
                            isLoading = false,
                            isResolvingHeroArt = false,
                            isLoadingSeasonEpisodes = false,
                            error = error.message ?: "Failed to load anime details",
                        )
                    }
                }
        }
    }

    fun onEpisodeVisible(episodeNumber: Int) {
        val currentState = detailLoadState.value
        val seasonIndex = currentState.selectedSeasonIndex
        val seasonAnime = currentState.seasons.getOrNull(seasonIndex)?.anime
            ?: currentState.rootAnime
            ?: return
        val chunkStart = ((episodeNumber - 1).coerceAtLeast(0) / 20) * 20 + 1
        val chunkEnd = chunkStart + 19
        val chunkKey = "${seasonAnime.id}_$chunkStart"

        val fallbackThumb = seasonAnime.bannerImage ?: seasonAnime.coverImage
        val chunkEpisodes = currentState.episodes.filter { it.number in chunkStart..chunkEnd }
        val needsThumbnails = chunkEpisodes.any {
            it.thumbnail.isNullOrBlank() ||
                (fallbackThumb != null && it.thumbnail == fallbackThumb) ||
                it.title.equals("Episode ${it.number}", ignoreCase = true)
        }
        if (!needsThumbnails) return
        if (!requestedEpisodeChunks.add(chunkKey)) return

        viewModelScope.launch(Dispatchers.IO) {
            val chunkMeta = anilistRepository.getSeasonEpisodesMetadataChunk(
                anime = seasonAnime,
                startEpisode = chunkStart,
                count = 20,
            )
            if (chunkMeta.isEmpty()) return@launch
            val metaByNum = chunkMeta.associateBy { it.number }
            val thumbUrls = chunkMeta.mapNotNull { it.thumbnail?.takeIf { url -> url.isNotBlank() } }
            if (thumbUrls.isNotEmpty()) {
                imagePrefetcher.prefetchUrls(thumbUrls)
            }
            detailLoadState.update { state ->
                if (state.selectedSeasonIndex != seasonIndex) return@update state
                val updated = state.episodes.map { ep ->
                    val m = metaByNum[ep.number] ?: return@map ep
                    val mergedTitle = if (ep.title.equals("Episode ${ep.number}", ignoreCase = true) &&
                        !m.title.isNullOrBlank()
                    ) {
                        m.title
                    } else {
                        ep.title
                    }
                    val mergedThumb = if (ep.thumbnail.isNullOrBlank() ||
                        (fallbackThumb != null && ep.thumbnail == fallbackThumb)
                    ) {
                        m.thumbnail ?: ep.thumbnail
                    } else {
                        ep.thumbnail
                    }
                    ep.copy(
                        title = mergedTitle,
                        thumbnail = mergedThumb,
                        durationText = ep.durationText ?: m.durationMinutes?.let { "${it}m" },
                        description = ep.description ?: m.synopsis?.takeIf { it.isNotBlank() },
                        airDateText = ep.airDateText ?: formatEpisodeAirDate(m.airDate),
                    )
                }
                state.copy(episodes = updated)
            }
        }
    }

    suspend fun resolveSongVideoUrl(song: AnimeThemeSong): String? {
        val current = detailLoadState.value
        val fallbackAnime = current.detail?.anime ?: current.rootAnime
        return anilistRepository.resolveThemeVideoUrl(
            anilistId = song.seasonAnilistId ?: anilistId,
            malId = song.seasonMalId ?: fallbackAnime?.idMal,
            animeTitle = song.seasonAnimeTitle ?: fallbackAnime?.title.orEmpty(),
            song = song,
        )
    }

    fun selectMusicSeason(seasonNumber: Int?) {
        detailLoadState.update { it.copy(selectedMusicSeasonNumber = seasonNumber) }
        val targetSongs = filterThemeSongsBySeason(detailLoadState.value.themeSongs, seasonNumber)
        startChunkedMusicEnrichment(targetSongs)
    }

    private fun loadAllSeasonsThemeSongs(seasons: List<AnilistSeasonEntry>) {
        allSeasonsMusicJob?.cancel()
        allSeasonsMusicJob = viewModelScope.launch {
            detailLoadState.update {
                if (it.themeSongs.isEmpty()) it.copy(isLoadingMusic = true) else it
            }
            val songsBySeasonAnimeId = ConcurrentHashMap<Int, List<AnimeThemeSong>>()
            val chunks = seasons.chunked(2)
            chunks.forEachIndexed { idx, chunk ->
                coroutineScope {
                    chunk.map { season ->
                        async {
                            val fetched = anilistRepository.getAnimeThemeSongs(
                                anilistId = season.anime.id,
                                malId = season.anime.idMal,
                                animeTitle = season.anime.title,
                            )
                            songsBySeasonAnimeId[season.anime.id] = fetched
                        }
                    }.awaitAll()
                }

                val partialMerged = mergeSeasonThemeSongs(
                    seasons = seasons,
                    songsBySeasonAnimeId = songsBySeasonAnimeId,
                    existingSongs = detailLoadState.value.themeSongs,
                )
                val isLastChunk = idx == chunks.lastIndex
                detailLoadState.update { current ->
                    current.copy(
                        themeSongs = if (partialMerged.isNotEmpty()) partialMerged else current.themeSongs,
                        isLoadingMusic = !isLastChunk && current.themeSongs.isEmpty() && partialMerged.isEmpty(),
                    )
                }
            }

            val allMerged = detailLoadState.value.themeSongs
            if (allMerged.isNotEmpty()) {
                val headTarget = if (selectedTab.value == DetailTab.MUSIC) {
                    state.value.filteredThemeSongs
                } else {
                    allMerged.take(6)
                }
                enrichSongsProgressivelyInChunks(headTarget)
            }
        }
    }

    private fun startChunkedMusicEnrichment(songs: List<AnimeThemeSong>) {
        if (songs.none { it.artworkUrl.isNullOrBlank() || it.durationMs == null }) return
        musicEnrichJob?.cancel()
        musicEnrichJob = viewModelScope.launch {
            enrichSongsProgressivelyInChunks(songs)
        }
    }

    private suspend fun enrichSongsProgressivelyInChunks(
        songs: List<AnimeThemeSong>,
        chunkSize: Int = 3,
    ) {
        val pending = songs.filter { it.artworkUrl.isNullOrBlank() || it.durationMs == null }
        if (pending.isEmpty()) return
        pending.chunked(chunkSize).forEach { chunk ->
            val enrichedChunk = anilistRepository.enrichThemeSongsWithAlbumArt(chunk)
            mergeEnrichedSongsIntoState(enrichedChunk)
        }
    }

    private fun mergeEnrichedSongsIntoState(enrichedSongs: List<AnimeThemeSong>) {
        if (enrichedSongs.isEmpty()) return
        val byKey = enrichedSongs.associateBy { songKey ->
            "${songKey.seasonAnilistId ?: 0}:${songKey.seasonNumber ?: 0}:${songKey.label}:${songKey.title}"
        }
        val fallbackByLabelTitle = enrichedSongs.associateBy { songKey ->
            "${songKey.label}:${songKey.title}"
        }
        detailLoadState.update { current ->
            current.copy(
                themeSongs = current.themeSongs.map { song ->
                    byKey["${song.seasonAnilistId ?: 0}:${song.seasonNumber ?: 0}:${song.label}:${song.title}"]
                        ?: fallbackByLabelTitle["${song.label}:${song.title}"]
                        ?: song
                },
            )
        }
    }

    fun selectTab(tab: DetailTab) {
        selectedTab.value = tab
        if (tab == DetailTab.MUSIC) {
            startChunkedMusicEnrichment(state.value.filteredThemeSongs)
        }
    }

    fun selectArc(index: Int?) {
        detailLoadState.update { current ->
            val validIndex = index?.takeIf { it in current.arcs.indices }
            current.copy(selectedArcIndex = validIndex)
        }
    }

    fun toggleSkipFillers() {
        detailLoadState.update { current ->
            val next = !current.skipFillers
            FillerSkipState.skipFillersEnabled = next
            current.copy(skipFillers = next)
        }
    }

    fun consumeFillerSkipNotice() {
        detailLoadState.update { it.copy(fillerSkipNotice = null) }
    }

    private fun fetchFillerFlagsForSeason(seasonIndex: Int, idMal: Int?) {
        fillerJob?.cancel()
        FillerSkipState.fillerEpisodeNumbers = emptySet()
        if (idMal == null || idMal <= 0) return
        fillerJob = viewModelScope.launch(Dispatchers.IO) {
            anilistRepository.getEpisodeFillerFlags(idMal) { chunk ->
                val fillerNums = chunk.filterValues { it.first }.keys
                detailLoadState.update { current ->
                    if (current.selectedSeasonIndex != seasonIndex) return@update current
                    val updatedEpisodes = current.episodes.map { ep ->
                        val pair = chunk[ep.number] ?: return@map ep
                        ep.copy(
                            isFiller = pair.first,
                            isRecap = pair.second,
                        )
                    }
                    FillerSkipState.fillerEpisodeNumbers = updatedEpisodes
                        .asSequence()
                        .filter { it.isFiller }
                        .map { it.number }
                        .toSet() + fillerNums
                    current.copy(episodes = updatedEpisodes)
                }
            }
        }
    }

    fun selectSeason(index: Int) {
        val currentSeasons = detailLoadState.value.seasons
        val season = currentSeasons.getOrNull(index) ?: return
        if (detailLoadState.value.selectedSeasonIndex == index) return

        selectedEpisodeNumber.value = 1
        val instantSeasonPlaceholders = buildEpisodesFromKitsuOrPlaceholder(
            anime = season.anime,
            kitsuMeta = emptyList(),
            targetCount = season.episodeCount,
            nextAiringEpisode = season.nextAiringEpisode,
        )
        detailLoadState.update {
            it.copy(
                selectedSeasonIndex = index,
                arcs = emptyList(),
                selectedArcIndex = null,
                episodes = instantSeasonPlaceholders,
                isLoadingSeasonEpisodes = true,
            )
        }

        seasonLoadJob?.cancel()
        seasonLoadJob = viewModelScope.launch {
            if (season.episodeCount >= 36) {
                launch {
                    val seasonArcs = anilistRepository.getAnimeArcs(
                        anime = season.anime,
                        maxEpisode = season.episodeCount,
                    )
                    if (seasonArcs.size >= 2) {
                        detailLoadState.update { current ->
                            if (current.selectedSeasonIndex == index) {
                                current.copy(arcs = seasonArcs)
                            } else {
                                current
                            }
                        }
                    }
                }
            }
            val detailDeferred = async { anilistRepository.getMediaDetail(season.anime.id) }
            val kitsuDeferred = async {
                anilistRepository.getSeasonEpisodesMetadata(
                    anime = season.anime,
                    knownEpisodeCount = season.episodeCount,
                )
            }

            val detailResult = detailDeferred.await()
            val kitsuMeta = kitsuDeferred.await()

            val seasonDetail = detailResult.getOrNull()
            val resolvedNextAiring = seasonDetail?.nextAiringEpisode ?: season.nextAiringEpisode
            val eps = if (seasonDetail != null) {
                buildEpisodeList(
                    detail = seasonDetail,
                    kitsuMeta = kitsuMeta,
                    seasonNumber = season.seasonNumber,
                    targetCount = season.episodeCount,
                    nextAiringEpisode = resolvedNextAiring,
                )
            } else {
                buildEpisodesFromKitsuOrPlaceholder(
                    anime = season.anime,
                    kitsuMeta = kitsuMeta,
                    targetCount = season.episodeCount,
                    nextAiringEpisode = resolvedNextAiring,
                )
            }

            detailLoadState.update { current ->
                if (current.selectedSeasonIndex == index) {
                    current.copy(
                        episodes = eps,
                        isLoadingSeasonEpisodes = false,
                    )
                } else {
                    current
                }
            }
            fetchFillerFlagsForSeason(
                seasonIndex = index,
                idMal = season.anime.idMal,
            )
        }
    }

    fun toggleWatchlist() {
        val target = state.value.rootAnime ?: state.value.detail?.anime ?: return
        if (isWatchlistLoading.value) return

        viewModelScope.launch(Dispatchers.IO) {
            isWatchlistLoading.value = true
            try {
                when (val result = streamHelper.resolveWatchlistToggle(target, state.value.watchlist)) {
                    is AnilistSourceStreamHelper.WatchlistToggleResult.Updated ->
                        _events.send(HomeEvent.WatchlistUpdated(added = result.added))
                    AnilistSourceStreamHelper.WatchlistToggleResult.NoSourcesInstalled ->
                        _events.send(HomeEvent.RequireExtensionForWatchlist)
                    AnilistSourceStreamHelper.WatchlistToggleResult.NoSourceMatch ->
                        _events.send(HomeEvent.NoSourceMatchForWatchlist(target))
                }
            } finally {
                isWatchlistLoading.value = false
            }
        }
    }

    fun onContinueOrWatchClicked() {
        val rawEp = if (state.value.hasWatchProgress) {
            state.value.continueEpisodeNumber
        } else {
            state.value.selectedEpisodeNumber
        }
        streamEpisodeAutomatically(rawEp)
    }

    private fun resolveNonFillerEpisode(requestedEpisode: Int): Int {
        val current = state.value
        FillerSkipState.skipFillersEnabled = current.skipFillers
        FillerSkipState.fillerEpisodeNumbers = current.episodes
            .asSequence()
            .filter { it.isFiller }
            .map { it.number }
            .toSet()
        if (!current.skipFillers) return requestedEpisode
        val episodes = current.episodes
        val requested = episodes.firstOrNull { it.number == requestedEpisode }
        if (requested == null || !requested.isFiller) return requestedEpisode
        val target = episodes.firstOrNull { !it.isUnreleased && !it.isFiller && it.number > requestedEpisode }?.number
            ?: episodes.firstOrNull { !it.isUnreleased && !it.isFiller }?.number
            ?: requestedEpisode
        if (target != requestedEpisode) {
            detailLoadState.update {
                it.copy(fillerSkipNotice = "Skipping filler (Ep $requestedEpisode) → Ep $target")
            }
        }
        return target
    }

    fun streamEpisodeAutomatically(episodeNumber: Int) {
        if (autoStreamingEpisode.value != null) return
        val episodeNumber = resolveNonFillerEpisode(episodeNumber)

        val seasons = state.value.seasons
        val selectedIdx = state.value.selectedSeasonIndex
        val seasonEntry = seasons.getOrNull(selectedIdx)
        val seasonAnime = seasonEntry?.anime ?: state.value.rootAnime ?: return
        val seasonNum = seasonEntry?.seasonNumber
            ?: extractSeasonNumberFromTitle(seasonAnime.englishTitle ?: seasonAnime.title)
            ?: extractSeasonNumberFromTitle(seasonAnime.romajiTitle.orEmpty())
            ?: 1
        val cumulativeOffset = if (selectedIdx > 0) {
            seasons.take(selectedIdx).sumOf { it.episodeCount }
        } else {
            0
        }
        val rootSeriesTitles = seasons.firstOrNull()?.anime?.searchTitles()
            ?: state.value.rootAnime?.searchTitles().orEmpty()

        selectedEpisodeNumber.value = episodeNumber
        preferredEpisodeForStream = episodeNumber

        streamJob?.cancel()
        streamJob = viewModelScope.launch(Dispatchers.IO) {
            autoStreamingEpisode.value = episodeNumber
            try {
                when (
                    val result = streamHelper.autoStreamEpisode(
                        target = seasonAnime,
                        episodeNumber = episodeNumber,
                        watchlist = state.value.watchlist,
                        seasonNumber = seasonNum,
                        cumulativeEpisodeOffset = cumulativeOffset,
                        rootSeriesTitles = rootSeriesTitles,
                    )
                ) {
                    is AnilistSourceStreamHelper.AutoStreamResult.ReadyToPlay -> {
                        _events.send(
                            HomeEvent.OpenPlayer(
                                animeId = result.animeId,
                                episodeId = result.episodeId,
                                hosters = result.hosters,
                            ),
                        )
                    }

                    is AnilistSourceStreamHelper.AutoStreamResult.FallbackToPicker -> {
                        streamSheetState.value = StreamSheetState(
                            target = seasonAnime,
                            isSearchingSources = false,
                            hasInstalledSources = result.hasInstalledSources,
                            matches = result.matches,
                            streamError = if (result.hasInstalledSources && result.matches.isNotEmpty()) {
                                "AUTO_FAILED"
                            } else {
                                null
                            },
                        )
                    }
                }
            } finally {
                autoStreamingEpisode.value = null
            }
        }
    }

    fun streamChosenMatch(match: SourceStreamMatch) {
        if (streamSheetState.value?.streamingAnimeId != null) return

        val seasons = state.value.seasons
        val selectedIdx = state.value.selectedSeasonIndex
        val seasonEntry = seasons.getOrNull(selectedIdx)
        val seasonTarget = seasonEntry?.anime ?: state.value.rootAnime
        val seasonNum = seasonEntry?.seasonNumber
            ?: seasonTarget?.let { extractSeasonNumberFromTitle(it.englishTitle ?: it.title) }
            ?: seasonTarget?.let { extractSeasonNumberFromTitle(it.romajiTitle.orEmpty()) }
            ?: 1
        val cumulativeOffset = if (selectedIdx > 0) {
            seasons.take(selectedIdx).sumOf { it.episodeCount }
        } else {
            0
        }

        episodeResolveJob?.cancel()
        episodeResolveJob = viewModelScope.launch(Dispatchers.IO) {
            streamSheetState.update { it?.copy(streamingAnimeId = match.anime.id, streamError = null) }
            when (
                val result = streamHelper.resolveEpisodeToStream(
                    match = match,
                    preferredEpisodeNumber = preferredEpisodeForStream,
                    seasonTarget = seasonTarget,
                    seasonNumber = seasonNum,
                    cumulativeEpisodeOffset = cumulativeOffset,
                )
            ) {
                is AnilistSourceStreamHelper.StreamResolutionResult.PlayEpisode -> {
                    dismissStreamSheet()
                    _events.send(
                        HomeEvent.OpenPlayer(
                            animeId = result.animeId,
                            episodeId = result.episodeId,
                            hosters = result.hosters,
                        ),
                    )
                }
                is AnilistSourceStreamHelper.StreamResolutionResult.OpenAnime -> {
                    dismissStreamSheet()
                    _events.send(
                        HomeEvent.OpenAnimeScreen(
                            animeId = result.animeId,
                            fromSource = true,
                            redirectToAnilist = false,
                        ),
                    )
                }
                AnilistSourceStreamHelper.StreamResolutionResult.NoEpisodes -> {
                    streamSheetState.update {
                        it?.copy(streamingAnimeId = null, streamError = "NO_EPISODES")
                    }
                }
                is AnilistSourceStreamHelper.StreamResolutionResult.Error -> {
                    streamSheetState.update {
                        it?.copy(streamingAnimeId = null, streamError = result.message)
                    }
                }
            }
        }
    }

    fun dismissStreamSheet() {
        episodeResolveJob?.cancel()
        streamSheetState.value = null
        preferredEpisodeForStream = null
    }

    fun toggleLike() {
        val anime = detailLoadState.value.rootAnime ?: detailLoadState.value.detail?.anime ?: return
        likedAnimeStore.toggleLike(anime)
    }

    private fun normalizeEpisodeTitleForCompare(raw: String?): String {
        return raw
            ?.trim()
            ?.replace(Regex("^Episode\\s*\\d+\\s*[-:.]\\s*", RegexOption.IGNORE_CASE), "")
            ?.lowercase()
            ?.replace(Regex("[^a-z0-9]+"), " ")
            ?.trim()
            .orEmpty()
    }

    private fun buildEpisodeList(
        detail: AnilistMediaDetail,
        kitsuMeta: List<KitsuEpisodeMeta>,
        seasonNumber: Int,
        targetCount: Int,
        nextAiringEpisode: Int? = null,
    ): List<DetailEpisodeUi> {
        val anime = detail.anime

        val hasSeriesPrequel = detail.relations.any { rel ->
            rel.relationType == "PREQUEL" &&
                rel.anime.format in setOf("TV", "TV_SHORT", "ONA")
        }
        val isSequelEntry = seasonNumber > 1 || hasSeriesPrequel

        val streamEp1 = detail.streamingEpisodes.firstOrNull { it.number == 1 }
            ?: detail.streamingEpisodes.firstOrNull()
        val streamSig = streamEp1?.let {
            normalizeEpisodeTitleForCompare(it.title) to it.thumbnail.orEmpty().trim()
        }
        val isKnownDuplicateStream = if (streamSig != null && (streamSig.first.isNotEmpty() || streamSig.second.isNotEmpty())) {
            val ownerSeason = seenStreamingSignatures[streamSig]
            if (!isSequelEntry) {
                seenStreamingSignatures[streamSig] = 1
                false
            } else {
                ownerSeason != null && ownerSeason != seasonNumber
            }
        } else {
            false
        }

        val metaEp1 = kitsuMeta.firstOrNull { it.number == 1 }
        val metaEp1Norm = metaEp1?.title
            ?.takeUnless { isPlaceholderEpisodeTitle(it, 1) }
            ?.let(::normalizeEpisodeTitleForCompare)
            .orEmpty()
        val streamEp1Norm = streamSig?.first.orEmpty()
        val conflictsWithSeasonMeta = isSequelEntry &&
            metaEp1Norm.isNotEmpty() &&
            streamEp1Norm.isNotEmpty() &&
            metaEp1Norm != streamEp1Norm

        // Filter out anime where AniList's Crunchyroll streamingEpisodes are actually promo clips
        // (e.g., Kiznaiver has "PV 1", "Voice Actor 01: ...", "CM", "Characters Vol 1").
        val isPromoStreamingList = detail.streamingEpisodes.isNotEmpty() &&
            detail.streamingEpisodes.count { ep ->
                PROMO_STREAMING_EPISODE_REGEX.containsMatchIn(ep.title.trim())
            } >= 2

        // AniList often attaches Season 1's Crunchyroll streamingEpisodes onto later seasons
        // (including same-length sequels like Tokyo Ghoul S1/√A/:re all having 12 episodes,
        // and individual Attack on Titan sequel pages where seasonNumber is 1).
        val trustAniListStreaming = !isPromoStreamingList && (
            !isSequelEntry || (
                detail.streamingEpisodes.isNotEmpty() &&
                    detail.streamingEpisodes.size <= targetCount &&
                    !isKnownDuplicateStream &&
                    !conflictsWithSeasonMeta
                )
            )

        val streamByNumber = if (trustAniListStreaming) {
            detail.streamingEpisodes.associateBy { it.number }
        } else {
            emptyMap()
        }
        val kitsuByNumber = kitsuMeta.associateBy { it.number }
        val count = resolveEffectiveEpisodeCount(
            anime = anime,
            targetCount = targetCount,
            kitsuMeta = kitsuMeta,
            nextAiringEpisode = nextAiringEpisode,
        )
        val nextAiringAt = detail.nextAiringAt
        val effectiveNextEp = nextAiringEpisode ?: detail.nextAiringEpisode
        if (count <= 0 && (effectiveNextEp == null || nextAiringAt == null)) return emptyList()

        val fallbackDuration = anime.durationMinutes?.let { "${it}m" }
        val fallbackThumb = anilistRepository.peekCachedHeroArtUrl(anime.id)?.takeIf { it.isNotBlank() }
            ?: detailLoadState.value.heroArtUrl?.takeIf { it.isNotBlank() }
            ?: anime.bannerImage?.takeIf { it.isNotBlank() }
            ?: anime.coverImage

        val released = if (count > 0) {
            (1..count).map { num ->
                val meta = kitsuByNumber[num]
                val streamEp = streamByNumber[num]
                val metaTitle = meta?.title?.takeUnless { isPlaceholderEpisodeTitle(it, num) }
                val streamTitle = streamEp?.title?.takeUnless { isPlaceholderEpisodeTitle(it, num) }
                val resolvedTitle = streamTitle ?: metaTitle ?: "Episode $num"
                val resolvedThumb = streamEp?.thumbnail?.takeIf { it.isNotBlank() }
                    ?: meta?.thumbnail?.takeIf { it.isNotBlank() }
                    ?: fallbackThumb
                val resolvedDescription = meta?.synopsis?.takeIf { it.isNotBlank() }
                    ?: if (streamEp == null && num == 1 && anime.description.isNotBlank()) anime.description else null
                val resolvedAirDate = formatEpisodeAirDate(meta?.airDate)
                    ?: computeWeeklyEpisodeDate(num, effectiveNextEp, nextAiringAt)

                DetailEpisodeUi(
                    number = num,
                    title = resolvedTitle,
                    thumbnail = resolvedThumb,
                    durationText = meta?.durationMinutes?.let { "${it}m" } ?: fallbackDuration,
                    description = resolvedDescription,
                    airDateText = resolvedAirDate,
                )
            }
        } else {
            emptyList()
        }

        val shouldShowUnreleased = effectiveNextEp != null &&
            nextAiringAt != null &&
            (anime.status == "RELEASING" || anime.status == "NOT_YET_RELEASED") &&
            effectiveNextEp > count

        return if (shouldShowUnreleased) {
            released + DetailEpisodeUi(
                number = effectiveNextEp!!,
                title = "Episode $effectiveNextEp",
                thumbnail = null,
                durationText = fallbackDuration,
                description = null,
                airDateText = formatAiringDateTime(nextAiringAt!!),
                isUnreleased = true,
                airingAtEpochSec = nextAiringAt,
            )
        } else {
            released
        }
    }

    private fun formatEpisodeAirDate(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val datePart = raw.trim().substringBefore("T").take(10)
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val parsed = parser.parse(datePart) ?: return null
            SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(parsed)
        } catch (_: Exception) {
            null
        }
    }

    private fun computeWeeklyEpisodeDate(
        episodeNumber: Int,
        nextAiringEpisode: Int?,
        nextAiringAt: Long?,
    ): String? {
        if (nextAiringEpisode == null || nextAiringAt == null || episodeNumber >= nextAiringEpisode) return null
        val weeksAgo = (nextAiringEpisode - episodeNumber).toLong()
        val epochSec = nextAiringAt - weeksAgo * 7L * 86_400L
        return try {
            SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(epochSec * 1000L))
        } catch (_: Exception) {
            null
        }
    }

    private fun formatAiringDateTime(epochSec: Long): String {
        return try {
            SimpleDateFormat("EEE, MMM d, h:mm a", Locale.getDefault()).format(Date(epochSec * 1000L))
        } catch (_: Exception) {
            ""
        }
    }

    private fun buildEpisodesFromKitsuOrPlaceholder(
        anime: HomeAnilistAnime,
        kitsuMeta: List<KitsuEpisodeMeta>,
        targetCount: Int,
        nextAiringEpisode: Int? = null,
    ): List<DetailEpisodeUi> {
        val kitsuByNumber = kitsuMeta.associateBy { it.number }
        val count = resolveEffectiveEpisodeCount(
            anime = anime,
            targetCount = targetCount,
            kitsuMeta = kitsuMeta,
            nextAiringEpisode = nextAiringEpisode,
        )
        if (count <= 0) return emptyList()

        val fallbackDuration = anime.durationMinutes?.let { "${it}m" }
        val fallbackThumb = anilistRepository.peekCachedHeroArtUrl(anime.id)?.takeIf { it.isNotBlank() }
            ?: detailLoadState.value.heroArtUrl?.takeIf { it.isNotBlank() }
            ?: anime.bannerImage?.takeIf { it.isNotBlank() }
            ?: anime.coverImage

        return (1..count).map { num ->
            val kitsu = kitsuByNumber[num]
            DetailEpisodeUi(
                number = num,
                title = kitsu?.title ?: "Episode $num",
                thumbnail = kitsu?.thumbnail ?: fallbackThumb,
                durationText = kitsu?.durationMinutes?.let { "${it}m" } ?: fallbackDuration,
                description = kitsu?.synopsis,
            )
        }
    }

    private data class DetailLoadBundle(
        val rootAnime: HomeAnilistAnime? = null,
        val detail: AnilistMediaDetail? = null,
        val titleLogoUrl: String? = null,
        val heroArtUrl: String? = null,
        val isResolvingHeroArt: Boolean = false,
        val seasons: List<AnilistSeasonEntry> = emptyList(),
        val selectedSeasonIndex: Int = 0,
        val arcs: List<AnimeArc> = emptyList(),
        val selectedArcIndex: Int? = null,
        val episodes: List<DetailEpisodeUi> = emptyList(),
        val isLoading: Boolean = false,
        val isLoadingSeasonEpisodes: Boolean = false,
        val themeSongs: List<AnimeThemeSong> = emptyList(),
        val selectedMusicSeasonNumber: Int? = null,
        val isLoadingMusic: Boolean = false,
        val skipFillers: Boolean = false,
        val fillerSkipNotice: String? = null,
        val error: String? = null,
    )

    private data class UiControlsBundle(
        val selectedTab: DetailTab,
        val selectedEpisodeNumber: Int,
        val isWatchlistLoading: Boolean,
        val autoStreamingEpisode: Int?,
        val streamSheetState: StreamSheetState?,
    )
}

internal fun resolveEffectiveEpisodeCount(
    anime: HomeAnilistAnime,
    targetCount: Int,
    kitsuMeta: List<KitsuEpisodeMeta>,
    nextAiringEpisode: Int? = null,
): Int {
    if (anime.status == "NOT_YET_RELEASED") {
        return 0
    }
    if (anime.format == "MOVIE") {
        return targetCount.coerceAtLeast(1)
    }
    val effectiveNext = nextAiringEpisode ?: anime.nextAiringEpisode
    if (effectiveNext != null) {
        return (effectiveNext - 1).coerceAtLeast(0)
    }
    if (anime.status == "FINISHED" && anime.episodes != null && anime.episodes > 0) {
        return targetCount.coerceAtLeast(0)
    }
    val maxKitsuNum = kitsuMeta
        .filter {
            !isPlaceholderEpisodeTitle(it.title, it.number) ||
                !it.thumbnail.isNullOrBlank() ||
                !it.synopsis.isNullOrBlank()
        }
        .maxOfOrNull { it.number } ?: 0
    val resolved = maxOf(targetCount, maxKitsuNum)
    return if (anime.episodes != null && anime.episodes > 0) {
        resolved.coerceAtMost(anime.episodes)
    } else {
        resolved
    }.coerceAtLeast(0)
}

internal fun shouldSuppressSeriesLogoForMedia(
    format: String?,
    title: String,
    relations: List<AnilistRelationEntry>,
    resolvedLogoUrl: String? = null,
    parentLogoUrls: Set<String> = emptySet(),
): Boolean {
    if (resolvedLogoUrl.isNullOrBlank()) return false
    if (resolvedLogoUrl !in parentLogoUrls) return false
    return format in setOf("MOVIE", "SPECIAL", "OVA")
}

internal fun animeThemeSongKey(song: AnimeThemeSong): String {
    val seasonPrefix = song.seasonAnilistId?.let { "${it}_" }
        ?: song.seasonNumber?.let { "S${it}_" }
        ?: ""
    return "$seasonPrefix${song.label}_${song.title}"
}

internal fun filterThemeSongsBySeason(
    songs: List<AnimeThemeSong>,
    seasonNumber: Int?,
): List<AnimeThemeSong> {
    if (seasonNumber == null) return songs
    return songs.filter { it.seasonNumber == seasonNumber }
}

internal fun mergeSeasonThemeSongs(
    seasons: List<AnilistSeasonEntry>,
    songsBySeasonAnimeId: Map<Int, List<AnimeThemeSong>>,
    existingSongs: List<AnimeThemeSong> = emptyList(),
): List<AnimeThemeSong> {
    val existingMetaByKey = existingSongs.associateBy { "${it.label}:${it.title.lowercase().trim()}" }
    val seenPerSeason = HashSet<String>()
    val result = mutableListOf<AnimeThemeSong>()

    seasons.forEach { season ->
        val seasonSongs = songsBySeasonAnimeId[season.anime.id].orEmpty()
        seasonSongs.forEach { song ->
            val dedupKey = "${season.seasonNumber}:${song.label}:${song.title.lowercase().trim()}"
            if (seenPerSeason.add(dedupKey)) {
                val cached = existingMetaByKey["${song.label}:${song.title.lowercase().trim()}"]
                result += song.copy(
                    artworkUrl = song.artworkUrl ?: cached?.artworkUrl,
                    albumName = song.albumName ?: cached?.albumName,
                    durationMs = song.durationMs ?: cached?.durationMs,
                    seasonNumber = season.seasonNumber,
                    seasonLabel = "Season ${season.seasonNumber}",
                    seasonAnilistId = season.anime.id,
                    seasonMalId = season.anime.idMal,
                    seasonAnimeTitle = season.anime.title,
                )
            }
        }
    }
    return result
}

private val PROMO_STREAMING_EPISODE_REGEX = Regex(
    """^(?:PV|CM|TEASER|TRAILER)\b|\bVOICE\s+ACTOR\s*\d*\b|\bCHARACTERS?\s+VOL\.?\s*\d+\b|\bPREVIEW\b""",
    RegexOption.IGNORE_CASE,
)
