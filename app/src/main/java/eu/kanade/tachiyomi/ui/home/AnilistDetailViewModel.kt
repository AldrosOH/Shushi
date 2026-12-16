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
import eu.kanade.tachiyomi.data.track.anilist.AnimeThemeSong
import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import eu.kanade.tachiyomi.data.track.anilist.KitsuEpisodeMeta
import eu.kanade.tachiyomi.data.track.anilist.getAiredEpisodes
import eu.kanade.tachiyomi.data.track.anilist.isPlaceholderEpisodeTitle
import eu.kanade.tachiyomi.data.track.anilist.isSequelSeasonTitle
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
    val selectedTab: DetailTab = DetailTab.EPISODES,
    val episodes: List<DetailEpisodeUi> = emptyList(),
    val selectedEpisodeNumber: Int = 1,
    val continueSeasonNumber: Int = 1,
    val continueEpisodeNumber: Int = 1,
    val hasWatchProgress: Boolean = false,
    val isLoading: Boolean = true,
    val isLoadingSeasonEpisodes: Boolean = false,
    val themeSongs: List<AnimeThemeSong> = emptyList(),
    val isLoadingMusic: Boolean = false,
    val error: String? = null,
    val watchlist: List<LibraryAnime> = emptyList(),
    val watchlistNormalizedTitles: Set<String> = emptySet(),
    val isWatchlistLoading: Boolean = false,
    val isLiked: Boolean = false,
    val autoStreamingEpisode: Int? = null,
    val streamSheetState: StreamSheetState? = null,
) {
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
    private var streamJob: Job? = null
    private var episodeResolveJob: Job? = null
    private val requestedEpisodeChunks = ConcurrentHashMap.newKeySet<String>()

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
            selectedTab = controls.selectedTab,
            episodes = loadBundle.episodes,
            selectedEpisodeNumber = controls.selectedEpisodeNumber,
            continueSeasonNumber = continueSeasonNum,
            continueEpisodeNumber = continueEpNum,
            hasWatchProgress = historyMatch != null,
            isLoading = loadBundle.isLoading,
            isLoadingSeasonEpisodes = loadBundle.isLoadingSeasonEpisodes,
            themeSongs = loadBundle.themeSongs,
            isLoadingMusic = loadBundle.isLoadingMusic,
            error = loadBundle.error,
            watchlist = watchlist,
            watchlistNormalizedTitles = watchlistKeys,
            isWatchlistLoading = controls.isWatchlistLoading,
            isLiked = liked,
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
                    val suppressInitial = isSequelSeasonTitle(
                        initialAnime.englishTitle ?: initialAnime.title,
                    )
                    val logoUrl = if (!suppressInitial) {
                        anilistRepository.getAnimeTitleLogo(
                            anilistId = anilistId,
                            idMal = initialAnime.idMal,
                            anime = initialAnime,
                            forceRefresh = forceRefresh,
                        )
                    } else {
                        null
                    }
                    val bannerArtUrl = bannerDeferred.await()
                    if (!logoUrl.isNullOrBlank()) imagePrefetcher.prefetchUrls(listOf(logoUrl))
                    if (!bannerArtUrl.isNullOrBlank()) imagePrefetcher.prefetchUrls(listOf(bannerArtUrl))
                    detailLoadState.update { current ->
                        val suppressed = current.detail?.let(::shouldSuppressSeriesLogo) == true ||
                            suppressInitial
                        val nextLogo = if (!suppressed && !logoUrl.isNullOrBlank()) {
                            logoUrl
                        } else if (suppressed) {
                            null
                        } else {
                            current.titleLogoUrl
                        }
                        val resolvedHero = bannerArtUrl
                            ?: current.heroArtUrl
                            ?: initialAnime.bannerImage
                            ?: initialAnime.coverImage
                        current.copy(
                            titleLogoUrl = nextLogo,
                            heroArtUrl = resolvedHero,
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
                            val suppressed = current.detail?.let(::shouldSuppressSeriesLogo) == true
                            val nextLogo = if (!suppressed) url else null
                            current.copy(titleLogoUrl = nextLogo)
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
                    val songs = anilistRepository.getAnimeThemeSongs(
                        anilistId = anilistId,
                        malId = initialMalId,
                        animeTitle = initialTitle,
                    )
                    detailLoadState.update {
                        it.copy(themeSongs = songs, isLoadingMusic = false)
                    }
                    if (songs.isNotEmpty()) {
                        val initialBatch = songs.take(6)
                        val enrichedHead = anilistRepository.enrichThemeSongsWithAlbumArt(initialBatch)
                        val combined = enrichedHead + songs.drop(initialBatch.size)
                        detailLoadState.update { it.copy(themeSongs = combined) }
                        if (selectedTab.value == DetailTab.MUSIC && songs.size > initialBatch.size) {
                            val fullEnriched = anilistRepository.enrichThemeSongsWithAlbumArt(combined)
                            detailLoadState.update { it.copy(themeSongs = fullEnriched) }
                        }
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
                    val suppressLogo = shouldSuppressSeriesLogo(detail)
                    val seasonsDeferred = async {
                        anilistRepository.getSeasonChain(detail)
                    }

                    detailLoadState.update {
                        it.copy(
                            isLoadingMusic = if (musicStartedEarly) it.isLoadingMusic else true,
                            titleLogoUrl = if (suppressLogo) null else it.titleLogoUrl,
                        )
                    }
                    if (!musicStartedEarly || (initialMalId == null && detail.anime.idMal != null)) {
                        launch {
                            val songs = anilistRepository.getAnimeThemeSongs(
                                anilistId = detail.anime.id,
                                malId = detail.anime.idMal,
                                animeTitle = detail.anime.title,
                            )
                            detailLoadState.update {
                                it.copy(themeSongs = songs, isLoadingMusic = false)
                            }
                            if (songs.isNotEmpty()) {
                                val initialBatch = songs.take(6)
                                val enrichedHead = anilistRepository.enrichThemeSongsWithAlbumArt(initialBatch)
                                val combined = enrichedHead + songs.drop(initialBatch.size)
                                detailLoadState.update { it.copy(themeSongs = combined) }
                                if (selectedTab.value == DetailTab.MUSIC && songs.size > initialBatch.size) {
                                    val fullEnriched = anilistRepository.enrichThemeSongsWithAlbumArt(combined)
                                    detailLoadState.update { it.copy(themeSongs = fullEnriched) }
                                }
                            }
                        }
                    }

                    launch {
                        fastLogoJob.join()
                        // Check if TV/ONA sequel shares parent IMDB/logo (e.g. Tokyo Revengers: Christmas Showdown)
                        // while preserving standalone distinct series (e.g. Naruto -> Naruto: Shippuden).
                        val prequels = detail.relations.filter { rel ->
                            rel.relationType == "PREQUEL" &&
                                rel.anime.format in setOf("TV", "TV_SHORT", "ONA")
                        }
                        var sequelSharesParentShow = false
                        if (!suppressLogo && prequels.isNotEmpty() &&
                            detail.anime.format in setOf("TV", "TV_SHORT", "ONA")
                        ) {
                            val currentImdb = anilistRepository.peekCachedImdbId(detail.anime.id) ?: run {
                                anilistRepository.getAnimeTitleLogo(
                                    anilistId = detail.anime.id,
                                    idMal = detail.anime.idMal,
                                    anime = detail.anime,
                                    forceRefresh = forceRefresh,
                                )
                                anilistRepository.peekCachedImdbId(detail.anime.id)
                            }
                            val prequelImdbs = coroutineScope {
                                prequels.map { pre ->
                                    async {
                                        anilistRepository.peekCachedImdbId(pre.anime.id) ?: run {
                                            anilistRepository.getAnimeTitleLogo(
                                                anilistId = pre.anime.id,
                                                idMal = pre.anime.idMal,
                                                anime = pre.anime,
                                            )
                                            anilistRepository.peekCachedImdbId(pre.anime.id)
                                        }
                                    }
                                }.awaitAll().filterNotNull()
                            }
                            sequelSharesParentShow = currentImdb != null && currentImdb in prequelImdbs
                            if (sequelSharesParentShow) {
                                detailLoadState.update { it.copy(titleLogoUrl = null) }
                            }
                        }

                        val needsLogo = !suppressLogo &&
                            !sequelSharesParentShow &&
                            detailLoadState.value.titleLogoUrl == null
                        val needsBanner = detailLoadState.value.heroArtUrl == null
                        if (needsLogo || needsBanner) {
                            val resolvedBanner = if (needsBanner) {
                                anilistRepository.getDetailBannerUrl(
                                    anime = detail.anime,
                                    forceRefresh = forceRefresh,
                                )
                            } else {
                                null
                            }
                            val resolvedLogo = if (needsLogo) {
                                anilistRepository.getAnimeTitleLogo(
                                    anilistId = detail.anime.id,
                                    idMal = detail.anime.idMal,
                                    anime = detail.anime,
                                    forceRefresh = forceRefresh,
                                )
                            } else {
                                null
                            }
                            if (resolvedLogo != null) imagePrefetcher.prefetchUrls(listOf(resolvedLogo))
                            if (resolvedBanner != null) imagePrefetcher.prefetchUrls(listOf(resolvedBanner))
                            detailLoadState.update { current ->
                                val stillSuppressed = shouldSuppressSeriesLogo(detail)
                                val updatedLogo = if (!stillSuppressed) {
                                    current.titleLogoUrl ?: resolvedLogo
                                } else {
                                    null
                                }
                                current.copy(
                                    titleLogoUrl = updatedLogo,
                                    heroArtUrl = current.heroArtUrl
                                        ?: resolvedBanner
                                        ?: detail.anime.bannerImage
                                        ?: detail.anime.coverImage,
                                    isResolvingHeroArt = false,
                                )
                            }
                        } else if (detailLoadState.value.isResolvingHeroArt) {
                            detailLoadState.update { it.copy(isResolvingHeroArt = false) }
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

                    // Publish accurate season list first without blocking on Taizen/Kitsu episode metadata
                    val fullSeasons = seasonsDeferred.await()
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
        val anime = current.detail?.anime ?: current.rootAnime
        return anilistRepository.resolveThemeVideoUrl(
            anilistId = anilistId,
            malId = anime?.idMal,
            animeTitle = anime?.title.orEmpty(),
            song = song,
        )
    }

    private fun shouldSuppressSeriesLogo(detail: AnilistMediaDetail): Boolean {
        return shouldSuppressSeriesLogoForMedia(
            format = detail.anime.format,
            title = detail.anime.title,
            relations = detail.relations,
        )
    }

    fun selectTab(tab: DetailTab) {
        selectedTab.value = tab
        if (tab == DetailTab.MUSIC) {
            val songs = detailLoadState.value.themeSongs
            if (songs.any { it.artworkUrl.isNullOrBlank() || it.durationMs == null }) {
                viewModelScope.launch {
                    val enriched = anilistRepository.enrichThemeSongsWithAlbumArt(songs)
                    detailLoadState.update { it.copy(themeSongs = enriched) }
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
                episodes = instantSeasonPlaceholders,
                isLoadingSeasonEpisodes = true,
            )
        }

        seasonLoadJob?.cancel()
        seasonLoadJob = viewModelScope.launch {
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
        val ep = if (state.value.hasWatchProgress) {
            state.value.continueEpisodeNumber
        } else {
            state.value.selectedEpisodeNumber
        }
        streamEpisodeAutomatically(ep)
    }

    fun streamEpisodeAutomatically(episodeNumber: Int) {
        if (autoStreamingEpisode.value != null) return

        val seasons = state.value.seasons
        val selectedIdx = state.value.selectedSeasonIndex
        val seasonEntry = seasons.getOrNull(selectedIdx)
        val seasonAnime = seasonEntry?.anime ?: state.value.rootAnime ?: return
        val seasonNum = seasonEntry?.seasonNumber ?: 1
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
        val seasonNum = seasonEntry?.seasonNumber ?: 1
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

    private fun buildEpisodeList(
        detail: AnilistMediaDetail,
        kitsuMeta: List<KitsuEpisodeMeta>,
        seasonNumber: Int,
        targetCount: Int,
        nextAiringEpisode: Int? = null,
    ): List<DetailEpisodeUi> {
        val anime = detail.anime

        // AniList often attaches Season 1's Crunchyroll streamingEpisodes (e.g. 26 eps) onto later seasons (7/8/11 eps).
        // Only use AniList streamingEpisodes if this is Season 1 or the count matches this season's episode count.
        val trustAniListStreaming = seasonNumber == 1 ||
            (detail.streamingEpisodes.isNotEmpty() && detail.streamingEpisodes.size <= targetCount)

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
        val fallbackThumb = anime.bannerImage ?: anime.coverImage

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
        val fallbackThumb = anime.bannerImage ?: anime.coverImage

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
        val episodes: List<DetailEpisodeUi> = emptyList(),
        val isLoading: Boolean = false,
        val isLoadingSeasonEpisodes: Boolean = false,
        val themeSongs: List<AnimeThemeSong> = emptyList(),
        val isLoadingMusic: Boolean = false,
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
): Boolean {
    if (isSequelSeasonTitle(title)) return true
    if (format !in setOf("MOVIE", "SPECIAL", "OVA")) return false
    val seriesFormats = setOf("TV", "TV_SHORT", "ONA")
    val hasSeriesRelation = relations.any { rel ->
        rel.relationType in setOf("PREQUEL", "SEQUEL", "PARENT") &&
            rel.anime.format in seriesFormats
    }
    return hasSeriesRelation || title.contains(":")
}
