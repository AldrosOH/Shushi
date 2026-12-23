package eu.kanade.tachiyomi.ui.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.data.coil.AnilistImagePrefetcher
import eu.kanade.tachiyomi.data.track.anilist.AnilistDiscoveryRepository
import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistFeed
import eu.kanade.tachiyomi.data.track.anilist.HomeGenreSource
import eu.kanade.tachiyomi.data.track.anilist.HomeTopGenre
import eu.kanade.tachiyomi.data.track.anilist.HomeTopPeriod
import eu.kanade.tachiyomi.data.track.anilist.canonicalContinueTitleKey
import eu.kanade.tachiyomi.data.track.anilist.normalizeAnimeTitle
import eu.kanade.tachiyomi.util.lang.DEFAULT_FUZZY_THRESHOLD
import eu.kanade.tachiyomi.util.lang.bestFuzzyScore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.anime.interactor.GetLibraryAnime
import tachiyomi.domain.anime.model.Anime
import tachiyomi.domain.episode.interactor.GetEpisode
import tachiyomi.domain.episode.interactor.GetEpisodesByAnimeId
import tachiyomi.domain.episode.interactor.UpdateEpisode
import tachiyomi.domain.episode.model.Episode
import tachiyomi.domain.episode.model.EpisodeUpdate
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.history.interactor.RemoveHistory
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.domain.library.model.LibraryAnime
import java.util.concurrent.ConcurrentHashMap

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class HomeFeedViewModel(
    private val anilistRepository: AnilistDiscoveryRepository,
    private val streamHelper: AnilistSourceStreamHelper,
    private val getLibraryAnime: GetLibraryAnime,
    private val getHistory: GetHistory,
    private val removeHistory: RemoveHistory,
    private val getEpisode: GetEpisode,
    private val getEpisodesByAnimeId: GetEpisodesByAnimeId,
    private val updateEpisode: UpdateEpisode,
    private val imagePrefetcher: AnilistImagePrefetcher,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val isSearchVisible = MutableStateFlow(false)
    private val searchState = MutableStateFlow(SearchResultsState())
    private val extensionSearchState = MutableStateFlow(ExtensionSearchState())
    private val installedSearchSourcesFlow = MutableStateFlow<List<ExtensionSearchSourceOption>>(emptyList())
    private val selectedExtensionSourceId = MutableStateFlow<Long?>(null)
    private val searchInstalledSourcesEnabled = MutableStateFlow(false)
    private val isResolvingExtensionClick = MutableStateFlow(false)
    private val feedState = MutableStateFlow(FeedUiState(isLoading = true))
    private val streamSheetState = MutableStateFlow<StreamSheetState?>(null)
    private val watchlistLoadingIds = MutableStateFlow<Set<Int>>(emptySet())
    private val topSectionsState = MutableStateFlow(TopSectionsBundle())
    private val continueThumbCache = ConcurrentHashMap<String, String>()
    private val continueThumbUrls = MutableStateFlow<Map<String, String>>(emptyMap())
    private val continueTitleCache = ConcurrentHashMap<String, String>()
    private val continueTitleOverrides = MutableStateFlow<Map<String, String>>(emptyMap())

    private val _events = Channel<HomeEvent>(Channel.UNLIMITED)
    val events: Flow<HomeEvent> = _events.receiveAsFlow()

    private var feedJob: Job? = null
    private var topAnimeJob: Job? = null
    private var topMovieJob: Job? = null
    private var topGenreJob: Job? = null
    private var popularPageJob: Job? = null
    private var searchJob: Job? = null
    private var sourceSearchJob: Job? = null
    private var extensionSearchJob: Job? = null
    private var streamEpisodeJob: Job? = null
    private var continueMetaJob: Job? = null
    private var currentPopularPage = 1

    private val watchlistFlow = getLibraryAnime.subscribe()
        .catch { error ->
            logcat(LogPriority.ERROR, error) { "Failed to load watchlist" }
            emit(emptyList())
        }

    @Suppress("OPT_IN_USAGE")
    private val rawContinueWatchingFlow = getHistory.subscribe("")
        .catch { error ->
            logcat(LogPriority.ERROR, error) { "Failed to load continue watching history" }
            emit(emptyList())
        }
        .mapLatest { historyList ->
            val groups = deduplicateHistoryByNormalizedTitle(historyList).take(MAX_CONTINUE_ITEMS)
            if (groups.isEmpty()) return@mapLatest emptyList()

            coroutineScope {
                groups.map { group ->
                    async(Dispatchers.IO) {
                        resolveContinueItemForGroup(group)
                    }
                }.awaitAll().filterNotNull()
            }
        }
        .shareIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            replay = 1,
        )

    private val continueWatchingFlow = combine(
        rawContinueWatchingFlow,
        continueThumbUrls,
        continueTitleOverrides,
    ) { items, thumbOverrides, titleOverrides ->
        items.map { item ->
            val key = continueThumbCacheKey(item.normalizedTitle, item.episodeNumber)
            val resolvedThumb = thumbOverrides[key] ?: item.thumbnailUrl ?: item.sourceCoverUrl
            val resolvedTitle = titleOverrides[item.normalizedTitle] ?: continueTitleCache[item.normalizedTitle]
                ?: item.title
            item.copy(
                title = resolvedTitle,
                thumbnailUrl = resolvedThumb,
            )
        }
    }

    private val dialogsFlow = combine(
        streamSheetState,
        watchlistLoadingIds,
    ) { stream, loadingIds ->
        DialogBundle(stream, loadingIds)
    }

    private val searchBundleFlow = combine(
        searchQuery,
        isSearchVisible,
        searchState,
        extensionSearchState,
        installedSearchSourcesFlow,
        selectedExtensionSourceId,
        searchInstalledSourcesEnabled,
        isResolvingExtensionClick,
    ) { values ->
        SearchUiBundle(
            query = values[0] as String,
            isSearchVisible = values[1] as Boolean,
            anilist = values[2] as SearchResultsState,
            extension = values[3] as ExtensionSearchState,
            installedSources = @Suppress("UNCHECKED_CAST") (values[4] as List<ExtensionSearchSourceOption>),
            selectedSourceId = values[5] as Long?,
            installedEnabled = values[6] as Boolean,
            isResolvingClick = values[7] as Boolean,
        )
    }

    val state: StateFlow<HomeUiState> = combine(
        searchBundleFlow,
        feedState,
        watchlistFlow,
        dialogsFlow,
        topSectionsState,
        continueWatchingFlow,
    ) { values ->
        val searchBundle = values[0] as SearchUiBundle
        val feed = values[1] as FeedUiState

        @Suppress("UNCHECKED_CAST")
        val watchlist = values[2] as List<LibraryAnime>
        val dialogs = values[3] as DialogBundle
        val topSections = values[4] as TopSectionsBundle

        @Suppress("UNCHECKED_CAST")
        val continueWatching = values[5] as List<ContinueWatchingItem>

        val watchlistKeys = watchlist.mapTo(HashSet()) { streamHelper.normalizeTitle(it.anime.title) }

        HomeUiState(
            searchQuery = searchBundle.query,
            isSearchVisible = searchBundle.isSearchVisible || searchBundle.query.isNotBlank(),
            isSearching = searchBundle.anilist.isSearching,
            searchResults = searchBundle.anilist.results,
            searchError = searchBundle.anilist.error,
            searchInstalledSourcesEnabled = searchBundle.installedEnabled,
            installedSearchSources = searchBundle.installedSources,
            selectedInstalledSourceId = searchBundle.selectedSourceId,
            isSearchingInstalledSources = searchBundle.extension.isSearching,
            installedSourceResults = searchBundle.extension.results,
            installedSourceError = searchBundle.extension.error,
            isResolvingExtensionClick = searchBundle.isResolvingClick,
            isLoadingFeed = feed.isLoading,
            isRefreshing = feed.isRefreshing,
            isLoadingMorePopular = feed.isLoadingMorePopular,
            feedError = feed.error,
            feed = feed.feed,
            heroLogos = feed.heroLogos,
            heroPosters = feed.heroPosters,
            heroPosterResolvedIds = feed.heroPosterResolvedIds,
            heroBackdrops = feed.heroBackdrops,
            continueWatching = continueWatching,
            topAnimePeriod = topSections.animePeriod,
            topAnimes = topSections.topAnimes,
            isLoadingTopAnimes = topSections.isLoadingTopAnimes,
            topMoviePeriod = topSections.moviePeriod,
            topMovies = topSections.topMovies,
            isLoadingTopMovies = topSections.isLoadingTopMovies,
            topGenre = topSections.genre,
            topGenreSource = topSections.genreSource,
            topGenreAnimes = topSections.topGenreAnimes,
            isLoadingTopGenre = topSections.isLoadingTopGenre,
            watchlist = watchlist,
            watchlistNormalizedTitles = watchlistKeys,
            watchlistLoadingIds = dialogs.watchlistLoadingIds,
            streamSheetState = dialogs.stream,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(),
    )

    init {
        loadFeed(forceRefresh = false)
        loadInstalledSearchSources()
        observeSearchQuery()
        observeContinueWatchingThumbnails()
    }

    private fun loadInstalledSearchSources() {
        viewModelScope.launch(Dispatchers.IO) {
            val options = streamHelper.getInstallableSources().map { src ->
                ExtensionSearchSourceOption(
                    id = src.id,
                    name = src.name,
                    lang = src.lang,
                )
            }
            installedSearchSourcesFlow.value = options
            if (selectedExtensionSourceId.value == null && options.size == 1) {
                // Keep null as "All sources" or let user pick cleanly
            }
        }
    }

    private fun observeSearchQuery() {
        viewModelScope.launch {
            @Suppress("OPT_IN_USAGE")
            searchQuery
                .map { it.trim() }
                .distinctUntilChanged()
                .debounce(350L)
                .collectLatest { query ->
                    if (query.isBlank()) {
                        searchJob?.cancel()
                        extensionSearchJob?.cancel()
                        searchState.value = SearchResultsState()
                        extensionSearchState.value = ExtensionSearchState()
                    } else {
                        performSearch(query)
                    }
                }
        }
    }

    fun refresh() {
        loadFeed(forceRefresh = true)
    }

    fun openSearch() {
        isSearchVisible.value = true
        loadInstalledSearchSources()
    }

    fun closeSearch() {
        isSearchVisible.value = false
        searchQuery.value = ""
        extensionSearchJob?.cancel()
        extensionSearchState.value = ExtensionSearchState()
    }

    fun toggleSearchInstalledSources(enabled: Boolean) {
        searchInstalledSourcesEnabled.value = enabled
        val q = searchQuery.value.trim()
        if (enabled && q.isNotBlank()) {
            performInstalledSourceSearch(q, selectedExtensionSourceId.value)
        } else if (!enabled) {
            extensionSearchJob?.cancel()
            extensionSearchState.value = ExtensionSearchState()
        }
    }

    fun selectInstalledSearchSource(sourceId: Long?) {
        selectedExtensionSourceId.value = sourceId
        val q = searchQuery.value.trim()
        if (searchInstalledSourcesEnabled.value && q.isNotBlank()) {
            performInstalledSourceSearch(q, sourceId)
        }
    }

    fun openExtensionSearchResult(item: ExtensionSearchItem) {
        if (isResolvingExtensionClick.value) return
        viewModelScope.launch {
            isResolvingExtensionClick.value = true
            try {
                val resolvedAnilist = anilistRepository.findCanonicalMatch(
                    rawTitle = item.anime.title,
                    alternateTitle = item.anime.ogTitle,
                    cachedCandidates = searchState.value.results,
                )

                if (resolvedAnilist != null) {
                    _events.send(HomeEvent.OpenAnilistDetail(resolvedAnilist))
                } else {
                    _events.send(
                        HomeEvent.OpenAnimeScreen(
                            animeId = item.anime.id,
                            fromSource = true,
                            redirectToAnilist = false,
                        ),
                    )
                }
            } finally {
                isResolvingExtensionClick.value = false
            }
        }
    }

    fun updateSearchQuery(query: String) {
        if (query.isNotBlank()) {
            isSearchVisible.value = true
        }
        searchQuery.value = query
    }

    fun submitSearch() {
        val query = searchQuery.value.trim()
        if (query.isNotBlank()) {
            performSearch(query)
        }
    }

    fun selectTopAnimePeriod(period: HomeTopPeriod) {
        loadTopSection(isMovie = false, period = period, forceRefresh = false)
    }

    fun selectTopMoviePeriod(period: HomeTopPeriod) {
        loadTopSection(isMovie = true, period = period, forceRefresh = false)
    }

    fun selectTopGenre(genre: HomeTopGenre) {
        loadTopGenreSection(genre = genre, source = topSectionsState.value.genreSource, forceRefresh = false)
    }

    fun selectTopGenreSource(source: HomeGenreSource) {
        loadTopGenreSection(genre = topSectionsState.value.genre, source = source, forceRefresh = false)
    }

    private fun loadTopGenreSection(
        genre: HomeTopGenre,
        source: HomeGenreSource,
        forceRefresh: Boolean,
    ) {
        topGenreJob?.cancel()
        topSectionsState.update { current ->
            current.copy(
                genre = genre,
                genreSource = source,
                isLoadingTopGenre = true,
            )
        }
        topGenreJob = viewModelScope.launch {
            anilistRepository.getTopGenreSection(
                genre = genre,
                source = source,
                forceRefresh = forceRefresh,
            ).onSuccess { items ->
                imagePrefetcher.prefetchAnimeCovers(items, limit = 6)
                topSectionsState.update { current ->
                    if (current.genre == genre && current.genreSource == source) {
                        current.copy(topGenreAnimes = items, isLoadingTopGenre = false)
                    } else {
                        current
                    }
                }
                anilistRepository.prefetchBatchTitleLogos(items.map { it.id })
            }.onFailure { error ->
                logcat(LogPriority.ERROR, error) { "Failed to load top genre ($genre, $source)" }
                topSectionsState.update { current ->
                    current.copy(isLoadingTopGenre = false)
                }
            }
        }
    }

    private fun loadTopSection(
        isMovie: Boolean,
        period: HomeTopPeriod,
        forceRefresh: Boolean,
    ) {
        if (isMovie) topMovieJob?.cancel() else topAnimeJob?.cancel()

        topSectionsState.update { current ->
            if (isMovie) {
                current.copy(moviePeriod = period, isLoadingTopMovies = true)
            } else {
                current.copy(animePeriod = period, isLoadingTopAnimes = true)
            }
        }

        val job = viewModelScope.launch {
            anilistRepository.getTopRankedSection(
                isMovie = isMovie,
                period = period,
                forceRefresh = forceRefresh,
            ).onSuccess { items ->
                imagePrefetcher.prefetchAnimeCovers(items, limit = 6)
                topSectionsState.update { current ->
                    if (isMovie) {
                        if (current.moviePeriod == period) {
                            current.copy(topMovies = items, isLoadingTopMovies = false)
                        } else {
                            current
                        }
                    } else {
                        if (current.animePeriod == period) {
                            current.copy(topAnimes = items, isLoadingTopAnimes = false)
                        } else {
                            current
                        }
                    }
                }
                anilistRepository.prefetchBatchTitleLogos(items.map { it.id })
            }.onFailure { error ->
                logcat(LogPriority.ERROR, error) { "Failed to load top section (isMovie=$isMovie, period=$period)" }
                topSectionsState.update { current ->
                    if (isMovie) {
                        current.copy(isLoadingTopMovies = false)
                    } else {
                        current.copy(isLoadingTopAnimes = false)
                    }
                }
            }
        }
        if (isMovie) topMovieJob = job else topAnimeJob = job
    }

    fun loadMorePopular() {
        val current = feedState.value
        if (current.isLoading || current.isLoadingMorePopular || !current.feed.popularHasNextPage) return

        val nextPage = currentPopularPage + 1
        popularPageJob?.cancel()
        popularPageJob = viewModelScope.launch {
            feedState.update { it.copy(isLoadingMorePopular = true) }
            anilistRepository.getPopularPage(page = nextPage, perPage = 18)
                .onSuccess { (items, hasNext) ->
                    currentPopularPage = nextPage
                    feedState.update { state ->
                        val merged = (state.feed.popular + items).distinctBy { it.id }
                        state.copy(
                            isLoadingMorePopular = false,
                            feed = state.feed.copy(
                                popular = merged,
                                popularHasNextPage = hasNext,
                            ),
                        )
                    }
                }
                .onFailure { error ->
                    logcat(LogPriority.ERROR, error) { "Failed to load more popular anime" }
                    feedState.update { it.copy(isLoadingMorePopular = false) }
                }
        }
    }

    private fun loadFeed(forceRefresh: Boolean) {
        feedJob?.cancel()
        popularPageJob?.cancel()
        val currentTop = topSectionsState.value
        loadTopSection(isMovie = false, period = currentTop.animePeriod, forceRefresh = forceRefresh)
        loadTopSection(isMovie = true, period = currentTop.moviePeriod, forceRefresh = forceRefresh)
        loadTopGenreSection(
            genre = currentTop.genre,
            source = currentTop.genreSource,
            forceRefresh = forceRefresh,
        )
        feedJob = viewModelScope.launch {
            feedState.update {
                if (forceRefresh) {
                    it.copy(isRefreshing = true, error = null)
                } else {
                    it.copy(isLoading = it.feed.trending.isEmpty() && it.feed.popular.isEmpty(), error = null)
                }
            }

            anilistRepository.getHomeFeed(forceRefresh = forceRefresh)
                .onSuccess { feed ->
                    currentPopularPage = 1
                    imagePrefetcher.prefetchAnimeCovers(feed.specialForYou, limit = 6)
                    imagePrefetcher.prefetchAnimeCovers(feed.trending, limit = 6)
                    imagePrefetcher.prefetchAnimeCovers(feed.popular, limit = 6)
                    feedState.value = FeedUiState(
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMorePopular = false,
                        feed = feed,
                        heroLogos = feedState.value.heroLogos,
                        heroPosters = feedState.value.heroPosters,
                        heroPosterResolvedIds = feedState.value.heroPosterResolvedIds,
                        heroBackdrops = feedState.value.heroBackdrops,
                        error = null,
                    )
                    loadHeroAssets(feed, forceRefresh = forceRefresh)
                }
                .onFailure { error ->
                    logcat(LogPriority.ERROR, error) { "Failed to load AniList home feed" }
                    feedState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            isLoadingMorePopular = false,
                            error = error.message ?: "Failed to load AniList feed",
                        )
                    }
                }
        }
    }

    private fun loadHeroAssets(feed: HomeAnilistFeed, forceRefresh: Boolean) {
        val candidates = (feed.trending + feed.popular).distinctBy { it.id }.take(8)
        if (candidates.isEmpty()) return

        viewModelScope.launch {
            val prefetchedLogos = ConcurrentHashMap.newKeySet<String>()
            val prefetchedPosters = ConcurrentHashMap.newKeySet<String>()
            val isFirstSlideIds = candidates.take(3).map { it.id }.toSet()

            anilistRepository.streamHeroMediaAssets(
                animes = candidates,
                forceRefresh = forceRefresh,
            ) { id, assets ->
                val logo = assets.logoUrl?.takeIf { it.isNotBlank() }
                val poster = assets.posterUrl?.takeIf { it.isNotBlank() }
                val backdrop = assets.backdropUrl?.takeIf { it.isNotBlank() }

                if (logo != null || poster != null || backdrop != null || assets.isPosterResolved) {
                    if (id in isFirstSlideIds) {
                        if (poster != null && prefetchedPosters.add(poster)) {
                            imagePrefetcher.prefetchHeroPosters(listOf(poster))
                        }
                        if (logo != null && prefetchedLogos.add(logo)) {
                            imagePrefetcher.prefetchUrls(listOf(logo))
                        }
                    }
                    feedState.update { current ->
                        current.copy(
                            heroLogos = if (logo != null) current.heroLogos + (id to logo) else current.heroLogos,
                            heroPosters = if (poster !=
                                null
                            ) {
                                current.heroPosters + (id to poster)
                            } else {
                                current.heroPosters
                            },
                            heroPosterResolvedIds = if (assets.isPosterResolved) {
                                current.heroPosterResolvedIds + id
                            } else {
                                current.heroPosterResolvedIds
                            },
                            heroBackdrops = if (backdrop != null) {
                                current.heroBackdrops + (id to backdrop)
                            } else {
                                current.heroBackdrops
                            },
                        )
                    }
                }
            }

            // Silently pre-warm Taizen title logo URLs so Detail opens fast without delaying hero slides
            val warmIds = (feed.specialForYou + feed.trending + feed.popular)
                .map { it.id }
                .distinct()
                .take(36)
            anilistRepository.prefetchBatchTitleLogos(warmIds)
        }
    }

    private fun performSearch(query: String) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            searchState.update { it.copy(isSearching = true, error = null) }
            anilistRepository.searchAnime(query = query)
                .onSuccess { results ->
                    val finalResults = if (results.isNotEmpty()) {
                        results.sortedByDescending {
                            bestFuzzyScore(query, it.title, it.englishTitle, it.romajiTitle)
                        }
                    } else {
                        fuzzySearchFallbackFromLoadedFeed(query)
                    }
                    searchState.value = SearchResultsState(isSearching = false, results = finalResults, error = null)
                }
                .onFailure { error ->
                    searchState.update {
                        it.copy(
                            isSearching = false,
                            error = error.message ?: "Search failed",
                        )
                    }
                }
        }
        if (searchInstalledSourcesEnabled.value) {
            performInstalledSourceSearch(query, selectedExtensionSourceId.value)
        }
    }

    private fun fuzzySearchFallbackFromLoadedFeed(query: String): List<HomeAnilistAnime> {
        val currentFeed = feedState.value.feed
        val top = topSectionsState.value
        val pool = buildList {
            addAll(currentFeed.trending)
            addAll(currentFeed.popular)
            addAll(currentFeed.specialForYou)
            addAll(top.topAnimes)
            addAll(top.topMovies)
            addAll(top.topGenreAnimes)
        }.distinctBy { it.id }

        return pool
            .mapNotNull { anime ->
                val score = bestFuzzyScore(query, anime.title, anime.englishTitle, anime.romajiTitle)
                if (score >= DEFAULT_FUZZY_THRESHOLD) anime to score else null
            }
            .sortedByDescending { it.second }
            .take(20)
            .map { it.first }
    }

    private fun performInstalledSourceSearch(query: String, sourceId: Long?) {
        extensionSearchJob?.cancel()
        extensionSearchJob = viewModelScope.launch(Dispatchers.IO) {
            extensionSearchState.update { it.copy(isSearching = true, error = null) }
            try {
                val results = streamHelper.searchCatalogInSources(query = query, sourceId = sourceId)
                extensionSearchState.value = ExtensionSearchState(
                    isSearching = false,
                    results = results,
                    error = null,
                )
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {
                extensionSearchState.update {
                    it.copy(
                        isSearching = false,
                        error = e.message ?: "Extension search failed",
                    )
                }
            }
        }
    }

    fun toggleWatchlist(anime: HomeAnilistAnime) {
        if (anime.id in watchlistLoadingIds.value) return

        viewModelScope.launch(Dispatchers.IO) {
            watchlistLoadingIds.update { it + anime.id }
            try {
                when (val result = streamHelper.resolveWatchlistToggle(anime, state.value.watchlist)) {
                    is AnilistSourceStreamHelper.WatchlistToggleResult.Updated ->
                        _events.send(HomeEvent.WatchlistUpdated(added = result.added))
                    AnilistSourceStreamHelper.WatchlistToggleResult.NoSourcesInstalled ->
                        _events.send(HomeEvent.RequireExtensionForWatchlist)
                    AnilistSourceStreamHelper.WatchlistToggleResult.NoSourceMatch ->
                        _events.send(HomeEvent.NoSourceMatchForWatchlist(anime))
                }
            } finally {
                watchlistLoadingIds.update { it - anime.id }
            }
        }
    }

    fun openWatchNow(anime: HomeAnilistAnime) {
        sourceSearchJob?.cancel()
        streamEpisodeJob?.cancel()

        sourceSearchJob = viewModelScope.launch(Dispatchers.IO) {
            val sources = streamHelper.getInstallableSources()
            val localMatches = streamHelper.findLocalWatchlistMatches(anime, state.value.watchlist)

            streamSheetState.value = StreamSheetState(
                target = anime,
                isSearchingSources = sources.isNotEmpty(),
                hasInstalledSources = sources.isNotEmpty() || localMatches.isNotEmpty(),
                matches = localMatches,
            )

            if (sources.isEmpty()) return@launch

            streamHelper.searchSourcesProgressively(
                target = anime,
                sources = sources,
                initialMatches = localMatches,
            ) { sorted ->
                streamSheetState.update { current ->
                    if (current?.target?.id == anime.id) {
                        current.copy(matches = sorted)
                    } else {
                        current
                    }
                }
            }

            streamSheetState.update { current ->
                if (current?.target?.id == anime.id) {
                    current.copy(isSearchingSources = false)
                } else {
                    current
                }
            }
        }
    }

    fun dismissStreamSheet() {
        sourceSearchJob?.cancel()
        streamEpisodeJob?.cancel()
        streamSheetState.value = null
    }

    fun streamMatch(match: SourceStreamMatch) {
        if (streamSheetState.value?.streamingAnimeId != null) return

        streamEpisodeJob = viewModelScope.launch(Dispatchers.IO) {
            streamSheetState.update { it?.copy(streamingAnimeId = match.anime.id, streamError = null) }
            when (val result = streamHelper.resolveEpisodeToStream(match)) {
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

    fun openContinueWatching(item: ContinueWatchingItem) {
        viewModelScope.launch {
            _events.send(
                HomeEvent.OpenPlayer(
                    animeId = item.animeId,
                    episodeId = item.episodeId,
                    hosters = null,
                ),
            )
        }
    }

    fun dismissContinueWatching(item: ContinueWatchingItem) {
        viewModelScope.launch(Dispatchers.IO) {
            item.relatedAnimeIds.distinct().forEach { animeId ->
                removeHistory.await(animeId)
                val episodeUpdates = getEpisodesByAnimeId.await(animeId)
                    .filter { it.seen || it.lastSecondSeen > 0 }
                    .map { ep ->
                        EpisodeUpdate(ep.id) {
                            seen = false
                            lastSecondSeen = 0
                        }
                    }
                if (episodeUpdates.isNotEmpty()) {
                    updateEpisode.awaitAll(episodeUpdates)
                }
            }
        }
    }

    private suspend fun resolveContinueItemForGroup(group: ContinueHistoryGroup): ContinueWatchingItem? {
        val latest = group.latest
        val lastEp = getEpisode.await(latest.episodeId)
        val targetEpisode: Episode? = when {
            lastEp == null -> null
            !lastEp.seen -> lastEp
            else -> {
                val allEpisodes = getEpisodesByAnimeId.await(latest.animeId)
                    .sortedBy { it.episodeNumber }
                allEpisodes.firstOrNull { !it.seen && it.episodeNumber > lastEp.episodeNumber }
                    ?: allEpisodes.firstOrNull { !it.seen }
            }
        }

        // If all episodes (or single movie) are completed, remove from Continue Watching.
        if (lastEp != null && targetEpisode == null) {
            return null
        }

        val epId = targetEpisode?.id ?: latest.episodeId
        val epNum = targetEpisode?.episodeNumber ?: latest.episodeNumber
        val lastSec = targetEpisode?.lastSecondSeen ?: 0
        val totalSec = targetEpisode?.totalSeconds ?: 0
        val cacheKey = continueThumbCacheKey(group.normalizedTitle, epNum)
        val cachedThumb = continueThumbCache[cacheKey]
        val previewThumb = targetEpisode?.previewUrl?.takeIf { it.isNotBlank() }

        return buildContinueWatchingUiItem(
            animeId = latest.animeId,
            episodeId = epId,
            relatedAnimeIds = group.relatedAnimeIds,
            normalizedTitle = group.normalizedTitle,
            title = continueTitleCache[group.normalizedTitle] ?: latest.title,
            episodeNumber = epNum,
            lastSecondSeenMs = lastSec,
            totalSecondsMs = totalSec,
            thumbnailUrl = cachedThumb ?: previewThumb ?: latest.coverData.url,
            sourceCoverUrl = latest.coverData.url,
        )
    }

    private fun observeContinueWatchingThumbnails() {
        viewModelScope.launch {
            rawContinueWatchingFlow.collectLatest { items ->
                if (items.isEmpty()) return@collectLatest
                continueMetaJob?.cancel()
                continueMetaJob = launch(Dispatchers.IO) {
                    val pool = buildList {
                        addAll(feedState.value.feed.trending)
                        addAll(feedState.value.feed.popular)
                        addAll(feedState.value.feed.specialForYou)
                        addAll(topSectionsState.value.topAnimes)
                        addAll(topSectionsState.value.topMovies)
                        addAll(topSectionsState.value.topGenreAnimes)
                    }
                    val updates = mutableMapOf<String, String>()
                    val titleUpdates = mutableMapOf<String, String>()
                    for (item in items) {
                        val key = continueThumbCacheKey(item.normalizedTitle, item.episodeNumber)
                        val needsThumb = !continueThumbCache.containsKey(key)
                        val needsTitle = !continueTitleCache.containsKey(item.normalizedTitle)
                        if (!needsThumb && !needsTitle) continue
                        val epInt = item.episodeNumber.toInt().coerceAtLeast(1)
                        val matched = pool.firstOrNull {
                            canonicalContinueTitleKey(it.title) == item.normalizedTitle ||
                                it.englishTitle?.let { eng ->
                                    canonicalContinueTitleKey(eng) == item.normalizedTitle
                                } == true ||
                                it.romajiTitle?.let { rom -> canonicalContinueTitleKey(rom) == item.normalizedTitle } ==
                                true
                        } ?: anilistRepository.searchAnime(item.title).getOrNull()?.let { results ->
                            results.firstOrNull {
                                canonicalContinueTitleKey(it.title) == item.normalizedTitle ||
                                    it.englishTitle?.let { eng ->
                                        canonicalContinueTitleKey(eng) == item.normalizedTitle
                                    } ==
                                    true ||
                                    it.romajiTitle?.let { rom ->
                                        canonicalContinueTitleKey(rom) == item.normalizedTitle
                                    } ==
                                    true
                            } ?: results.firstOrNull()
                        }

                        if (matched != null) {
                            val englishDisplayTitle = matched.englishTitle?.takeIf { it.isNotBlank() }
                                ?: matched.title.takeIf { it.isNotBlank() }
                            if (needsTitle && englishDisplayTitle != null) {
                                continueTitleCache[item.normalizedTitle] = englishDisplayTitle
                                titleUpdates[item.normalizedTitle] = englishDisplayTitle
                            }
                            if (needsThumb) {
                                val epThumb = try {
                                    anilistRepository.getSeasonEpisodesMetadata(matched)
                                        .firstOrNull { it.number == epInt }
                                        ?.thumbnail
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    null
                                }
                                val url = epThumb?.takeIf { it.isNotBlank() }
                                    ?: feedState.value.heroBackdrops[matched.id]
                                    ?: matched.bannerImage?.takeIf { it.isNotBlank() }
                                    ?: matched.coverImage?.takeIf { it.isNotBlank() }
                                if (url != null) {
                                    continueThumbCache[key] = url
                                    updates[key] = url
                                }
                            }
                        }
                    }
                    if (updates.isNotEmpty()) {
                        continueThumbUrls.update { it + updates }
                    }
                    if (titleUpdates.isNotEmpty()) {
                        continueTitleOverrides.update { it + titleUpdates }
                    }
                }
            }
        }
    }

    private companion object {
        const val MAX_CONTINUE_ITEMS = 16
    }

    private data class SearchResultsState(
        val isSearching: Boolean = false,
        val results: List<HomeAnilistAnime> = emptyList(),
        val error: String? = null,
    )

    private data class ExtensionSearchState(
        val isSearching: Boolean = false,
        val results: List<ExtensionSearchItem> = emptyList(),
        val error: String? = null,
    )

    private data class SearchUiBundle(
        val query: String = "",
        val isSearchVisible: Boolean = false,
        val anilist: SearchResultsState = SearchResultsState(),
        val extension: ExtensionSearchState = ExtensionSearchState(),
        val installedSources: List<ExtensionSearchSourceOption> = emptyList(),
        val selectedSourceId: Long? = null,
        val installedEnabled: Boolean = false,
        val isResolvingClick: Boolean = false,
    )

    private data class FeedUiState(
        val isLoading: Boolean = false,
        val isRefreshing: Boolean = false,
        val isLoadingMorePopular: Boolean = false,
        val feed: HomeAnilistFeed = HomeAnilistFeed(),
        val heroLogos: Map<Int, String> = emptyMap(),
        val heroPosters: Map<Int, String> = emptyMap(),
        val heroPosterResolvedIds: Set<Int> = emptySet(),
        val heroBackdrops: Map<Int, String> = emptyMap(),
        val error: String? = null,
    )

    private data class DialogBundle(
        val stream: StreamSheetState?,
        val watchlistLoadingIds: Set<Int>,
    )

    private data class TopSectionsBundle(
        val animePeriod: HomeTopPeriod = HomeTopPeriod.WEEKLY,
        val topAnimes: List<HomeAnilistAnime> = emptyList(),
        val isLoadingTopAnimes: Boolean = false,
        val moviePeriod: HomeTopPeriod = HomeTopPeriod.WEEKLY,
        val topMovies: List<HomeAnilistAnime> = emptyList(),
        val isLoadingTopMovies: Boolean = false,
        val genre: HomeTopGenre = HomeTopGenre.ROMANCE,
        val genreSource: HomeGenreSource = HomeGenreSource.ANILIST,
        val topGenreAnimes: List<HomeAnilistAnime> = emptyList(),
        val isLoadingTopGenre: Boolean = false,
    )
}

@Immutable
data class SourceStreamMatch(
    val anime: Anime,
    val source: AnimeSource,
    val matchScore: Int,
    val inWatchlist: Boolean,
    val isBaseSeriesFallback: Boolean = false,
)

@Immutable
data class StreamSheetState(
    val target: HomeAnilistAnime,
    val isSearchingSources: Boolean,
    val hasInstalledSources: Boolean,
    val matches: List<SourceStreamMatch> = emptyList(),
    val streamingAnimeId: Long? = null,
    val streamError: String? = null,
)

@Immutable
data class ExtensionSearchSourceOption(
    val id: Long,
    val name: String,
    val lang: String,
)

@Immutable
data class ExtensionSearchItem(
    val anime: Anime,
    val sourceId: Long,
    val sourceName: String,
)

@Immutable
data class HomeUiState(
    val searchQuery: String = "",
    val isSearchVisible: Boolean = false,
    val isSearching: Boolean = false,
    val searchResults: List<HomeAnilistAnime> = emptyList(),
    val searchError: String? = null,
    val searchInstalledSourcesEnabled: Boolean = false,
    val installedSearchSources: List<ExtensionSearchSourceOption> = emptyList(),
    val selectedInstalledSourceId: Long? = null,
    val isSearchingInstalledSources: Boolean = false,
    val installedSourceResults: List<ExtensionSearchItem> = emptyList(),
    val installedSourceError: String? = null,
    val isResolvingExtensionClick: Boolean = false,
    val isLoadingFeed: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMorePopular: Boolean = false,
    val feedError: String? = null,
    val feed: HomeAnilistFeed = HomeAnilistFeed(),
    val heroLogos: Map<Int, String> = emptyMap(),
    val heroPosters: Map<Int, String> = emptyMap(),
    val heroPosterResolvedIds: Set<Int> = emptySet(),
    val heroBackdrops: Map<Int, String> = emptyMap(),
    val continueWatching: List<ContinueWatchingItem> = emptyList(),
    val topAnimePeriod: HomeTopPeriod = HomeTopPeriod.WEEKLY,
    val topAnimes: List<HomeAnilistAnime> = emptyList(),
    val isLoadingTopAnimes: Boolean = false,
    val topMoviePeriod: HomeTopPeriod = HomeTopPeriod.WEEKLY,
    val topMovies: List<HomeAnilistAnime> = emptyList(),
    val isLoadingTopMovies: Boolean = false,
    val topGenre: HomeTopGenre = HomeTopGenre.ROMANCE,
    val topGenreSource: HomeGenreSource = HomeGenreSource.ANILIST,
    val topGenreAnimes: List<HomeAnilistAnime> = emptyList(),
    val isLoadingTopGenre: Boolean = false,
    val watchlist: List<LibraryAnime> = emptyList(),
    val watchlistNormalizedTitles: Set<String> = emptySet(),
    val watchlistLoadingIds: Set<Int> = emptySet(),
    val streamSheetState: StreamSheetState? = null,
) {
    fun isInWatchlist(anime: HomeAnilistAnime): Boolean {
        return anime.isInNormalizedWatchlist(watchlistNormalizedTitles)
    }
}

sealed interface HomeEvent {
    data class OpenPlayer(
        val animeId: Long,
        val episodeId: Long,
        val hosters: List<Hoster>? = null,
    ) : HomeEvent
    data class OpenAnimeScreen(
        val animeId: Long,
        val fromSource: Boolean,
        val redirectToAnilist: Boolean = true,
    ) : HomeEvent
    data class OpenAnilistDetail(val anime: HomeAnilistAnime) : HomeEvent
    data class WatchlistUpdated(val added: Boolean) : HomeEvent
    data object RequireExtensionForWatchlist : HomeEvent
    data class NoSourceMatchForWatchlist(val anime: HomeAnilistAnime) : HomeEvent
}

@Immutable
data class ContinueWatchingItem(
    val animeId: Long,
    val episodeId: Long,
    val relatedAnimeIds: List<Long>,
    val normalizedTitle: String,
    val title: String,
    val episodeNumber: Double,
    val episodeLabel: String,
    val remainingLabel: String?,
    val progressFraction: Float,
    val thumbnailUrl: String?,
    val sourceCoverUrl: String?,
) {
    val subtitle: String
        get() = if (remainingLabel != null) {
            "$episodeLabel · $remainingLabel"
        } else {
            episodeLabel
        }
}

internal data class ContinueHistoryGroup(
    val normalizedTitle: String,
    val latest: HistoryWithRelations,
    val relatedAnimeIds: List<Long>,
)

private val CONTINUE_SERIES_SEASON_REGEX = Regex(
    "\\b(?:season|s)\\s*\\d+\\b|\\b\\d+(?:st|nd|rd|th)\\s+season\\b|\\b(?:part|cour)\\s*\\d+\\b",
    RegexOption.IGNORE_CASE,
)
private val CONTINUE_TRAILING_SEQUEL_NUM_REGEX = Regex("\\s+(?:[2-9]|ii|iii|iv|v)$")
private val CONTINUE_WHITESPACE_REGEX = Regex("\\s+")

internal fun canonicalSeriesContinueKey(raw: String): String {
    val base = canonicalContinueTitleKey(raw)
    if (base.isEmpty()) return ""
    return base
        .replace(CONTINUE_SERIES_SEASON_REGEX, " ")
        .replace(CONTINUE_TRAILING_SEQUEL_NUM_REGEX, "")
        .replace(CONTINUE_WHITESPACE_REGEX, " ")
        .trim()
        .ifEmpty { base }
}

private fun titleColonSegments(raw: String): List<String> {
    return raw.split(':', '–', '-')
        .map { canonicalSeriesContinueKey(it) }
        .filter { it.isNotBlank() && it.contains(' ') }
}

internal fun deduplicateHistoryByNormalizedTitle(
    historyList: List<HistoryWithRelations>,
): List<ContinueHistoryGroup> {
    if (historyList.isEmpty()) return emptyList()
    val sorted = historyList.sortedByDescending { it.seenAt?.toEpochMilliseconds() ?: 0L }

    // First compute per-entry series keys (without season/part numbers), then unify multi-season
    // arc subtitles under their shared multi-word base series key (e.g. "Demon Slayer: Kimetsu no Yaiba"
    // + "Demon Slayer: Kimetsu no Yaiba Entertainment District Arc").
    val baseKeys = sorted.map { entry ->
        canonicalSeriesContinueKey(entry.title).ifBlank { entry.title.lowercase().trim() }
    }
    val multiWordBases = baseKeys
        .filter { it.contains(' ') }
        .distinct()
        .sortedBy { it.length }

    fun resolveUnifiedKey(index: Int): String {
        val rawKey = baseKeys[index]
        val segments = titleColonSegments(sorted[index].title)
        for (candidateBase in multiWordBases) {
            if (rawKey == candidateBase ||
                rawKey.startsWith("$candidateBase ") ||
                segments.any { it == candidateBase }
            ) {
                return candidateBase
            }
        }
        return rawKey
    }

    val grouped = linkedMapOf<String, MutableList<HistoryWithRelations>>()
    sorted.forEachIndexed { idx, entry ->
        val key = resolveUnifiedKey(idx)
        grouped.getOrPut(key) { mutableListOf() }.add(entry)
    }
    return grouped.map { (key, entries) ->
        ContinueHistoryGroup(
            normalizedTitle = key,
            latest = entries.first(),
            relatedAnimeIds = entries.map { it.animeId }.distinct(),
        )
    }
}

internal fun buildContinueWatchingUiItem(
    animeId: Long,
    episodeId: Long,
    relatedAnimeIds: List<Long>,
    normalizedTitle: String,
    title: String,
    episodeNumber: Double,
    lastSecondSeenMs: Int,
    totalSecondsMs: Int,
    thumbnailUrl: String?,
    sourceCoverUrl: String?,
): ContinueWatchingItem {
    val epText = if (episodeNumber % 1.0 == 0.0) {
        episodeNumber.toInt().coerceAtLeast(1).toString()
    } else {
        episodeNumber.toString()
    }
    val hasDuration = totalSecondsMs > 0
    val remainingLabel = if (hasDuration) {
        val remainingMs = (totalSecondsMs.toLong() - lastSecondSeenMs.toLong()).coerceAtLeast(0L)
        if (remainingMs > 0L) {
            val mins = ((remainingMs + 59_999L) / 60_000L).coerceAtLeast(1L)
            if (mins >= 60L) {
                val h = mins / 60L
                val m = mins % 60L
                if (m == 0L) "${h}h left" else "${h}h ${m}m left"
            } else {
                "${mins}m left"
            }
        } else {
            null
        }
    } else {
        null
    }
    val progressFraction = if (hasDuration && lastSecondSeenMs > 0) {
        (lastSecondSeenMs.toFloat() / totalSecondsMs.toFloat()).coerceIn(0.02f, 1f)
    } else {
        0f
    }
    return ContinueWatchingItem(
        animeId = animeId,
        episodeId = episodeId,
        relatedAnimeIds = relatedAnimeIds,
        normalizedTitle = normalizedTitle,
        title = title,
        episodeNumber = episodeNumber,
        episodeLabel = "Episode $epText",
        remainingLabel = remainingLabel,
        progressFraction = progressFraction,
        thumbnailUrl = thumbnailUrl,
        sourceCoverUrl = sourceCoverUrl,
    )
}

private fun continueThumbCacheKey(normalizedTitle: String, episodeNumber: Double): String {
    val epInt = episodeNumber.toInt().coerceAtLeast(1)
    return "${normalizedTitle}_$epInt"
}
