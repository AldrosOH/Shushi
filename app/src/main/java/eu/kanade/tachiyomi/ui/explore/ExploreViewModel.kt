package eu.kanade.tachiyomi.ui.explore

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.tachiyomi.data.coil.AnilistImagePrefetcher
import eu.kanade.tachiyomi.data.track.anilist.AnilistDiscoveryRepository
import eu.kanade.tachiyomi.data.track.anilist.ExploreCatalogFilter
import eu.kanade.tachiyomi.data.track.anilist.ExploreSortOption
import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class ExploreViewModel(
    private val anilistRepository: AnilistDiscoveryRepository,
    private val imagePrefetcher: AnilistImagePrefetcher,
) : ViewModel() {

    private val filterState = MutableStateFlow(ExploreCatalogFilter())
    private val catalogState = MutableStateFlow(CatalogLoadState(isLoading = true))
    private val isFilterSheetOpen = MutableStateFlow(false)
    private val isSearchVisible = MutableStateFlow(false)

    private var fetchJob: Job? = null
    private var debounceJob: Job? = null
    private var currentPage = 1

    val state: StateFlow<ExploreUiState> = combine(
        filterState,
        catalogState,
        isFilterSheetOpen,
        isSearchVisible,
    ) { filter, catalog, sheetOpen, searchOpen ->
        ExploreUiState(
            filter = filter,
            items = catalog.items,
            hasNextPage = catalog.hasNextPage,
            isLoading = catalog.isLoading,
            isRefreshing = catalog.isRefreshing,
            isLoadingMore = catalog.isLoadingMore,
            error = catalog.error,
            isFilterSheetOpen = sheetOpen,
            isSearchVisible = searchOpen || filter.searchQuery.isNotBlank(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ExploreUiState(),
    )

    init {
        reloadCatalog(isRefresh = false)
    }

    fun refresh() {
        reloadCatalog(isRefresh = true)
    }

    fun openFilterSheet() {
        isFilterSheetOpen.value = true
    }

    fun closeFilterSheet() {
        isFilterSheetOpen.value = false
    }

    fun openSearch() {
        isSearchVisible.value = true
    }

    fun closeSearch() {
        isSearchVisible.value = false
        if (filterState.value.searchQuery.isNotBlank()) {
            filterState.update { it.copy(searchQuery = "") }
            reloadCatalog(isRefresh = false)
        }
    }

    fun updateSearchQuery(query: String) {
        filterState.update { it.copy(searchQuery = query) }
        scheduleDebouncedReload()
    }

    fun submitSearch() {
        debounceJob?.cancel()
        reloadCatalog(isRefresh = false)
    }

    fun updateYearFrom(raw: String) {
        val clean = raw.filter { it.isDigit() }.take(4)
        filterState.update { it.copy(yearFrom = clean) }
        if (clean.isEmpty() || clean.length == 4) {
            scheduleDebouncedReload()
        }
    }

    fun updateYearTo(raw: String) {
        val clean = raw.filter { it.isDigit() }.take(4)
        filterState.update { it.copy(yearTo = clean) }
        if (clean.isEmpty() || clean.length == 4) {
            scheduleDebouncedReload()
        }
    }

    fun toggleSeason(seasonKey: String) {
        filterState.update { current ->
            val next = if (current.season == seasonKey) null else seasonKey
            current.copy(season = next)
        }
        reloadCatalog(isRefresh = false)
    }

    fun toggleGenre(genre: String) {
        filterState.update { current ->
            val next = current.genres.toMutableSet()
            if (!next.add(genre)) next.remove(genre)
            current.copy(genres = next)
        }
        reloadCatalog(isRefresh = false)
    }

    fun toggleStudio(studio: String) {
        filterState.update { current ->
            val next = if (current.studio == studio) null else studio
            current.copy(studio = next)
        }
        reloadCatalog(isRefresh = false)
    }

    fun toggleFormat(formatKey: String) {
        filterState.update { current ->
            val next = current.formats.toMutableSet()
            if (!next.add(formatKey)) next.remove(formatKey)
            current.copy(formats = next)
        }
        reloadCatalog(isRefresh = false)
    }

    fun toggleStatus(statusKey: String) {
        filterState.update { current ->
            val next = current.statuses.toMutableSet()
            if (!next.add(statusKey)) next.remove(statusKey)
            current.copy(statuses = next)
        }
        reloadCatalog(isRefresh = false)
    }

    fun selectSort(sort: ExploreSortOption) {
        if (filterState.value.sort == sort) return
        filterState.update { it.copy(sort = sort) }
        reloadCatalog(isRefresh = false)
    }

    fun clearFilters() {
        debounceJob?.cancel()
        val preservedSearch = filterState.value.searchQuery
        val preservedSort = filterState.value.sort
        filterState.value = ExploreCatalogFilter(
            searchQuery = preservedSearch,
            sort = preservedSort,
        )
        reloadCatalog(isRefresh = false)
    }

    fun loadMore() {
        val current = catalogState.value
        if (current.isLoading || current.isLoadingMore || !current.hasNextPage) return

        val nextPage = currentPage + 1
        fetchJob?.cancel()
        val snapshotFilter = filterState.value
        fetchJob = viewModelScope.launch {
            catalogState.update { it.copy(isLoadingMore = true) }
            anilistRepository.getExploreCatalog(filter = snapshotFilter, page = nextPage, perPage = 20)
                .onSuccess { pageData ->
                    imagePrefetcher.prefetchAnimeCovers(pageData.items, limit = 10)
                    currentPage = nextPage
                    catalogState.update { prev ->
                        val merged = (prev.items + pageData.items).distinctBy { it.id }
                        prev.copy(
                            items = merged,
                            hasNextPage = pageData.hasNextPage,
                            isLoadingMore = false,
                        )
                    }
                    launch {
                        // Warm logo URLs only; skip decoding bitmaps until user opens a detail page.
                        anilistRepository.prefetchBatchTitleLogos(pageData.items.map { it.id })
                    }
                }
                .onFailure { error ->
                    logcat(LogPriority.ERROR, error) { "Failed to load more explore items" }
                    catalogState.update { it.copy(isLoadingMore = false) }
                }
        }
    }

    private fun scheduleDebouncedReload() {
        debounceJob?.cancel()
        debounceJob = viewModelScope.launch {
            delay(420L)
            reloadCatalog(isRefresh = false)
        }
    }

    private fun reloadCatalog(isRefresh: Boolean) {
        fetchJob?.cancel()
        currentPage = 1
        val snapshotFilter = filterState.value
        fetchJob = viewModelScope.launch {
            catalogState.update {
                if (isRefresh) {
                    it.copy(isRefreshing = true, isLoadingMore = false, error = null)
                } else {
                    it.copy(isLoading = true, isRefreshing = false, isLoadingMore = false, error = null)
                }
            }
            anilistRepository.getExploreCatalog(filter = snapshotFilter, page = 1, perPage = 20)
                .onSuccess { pageData ->
                    imagePrefetcher.prefetchAnimeCovers(pageData.items, limit = 10)
                    catalogState.value = CatalogLoadState(
                        items = pageData.items,
                        hasNextPage = pageData.hasNextPage,
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        error = null,
                    )
                    launch {
                        anilistRepository.prefetchBatchTitleLogos(pageData.items.map { it.id })
                    }
                }
                .onFailure { error ->
                    logcat(LogPriority.ERROR, error) { "Failed to load explore catalog" }
                    catalogState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            isLoadingMore = false,
                            error = error.message ?: "Failed to load explore catalog",
                        )
                    }
                }
        }
    }

    private data class CatalogLoadState(
        val items: List<HomeAnilistAnime> = emptyList(),
        val hasNextPage: Boolean = false,
        val isLoading: Boolean = false,
        val isRefreshing: Boolean = false,
        val isLoadingMore: Boolean = false,
        val error: String? = null,
    )
}

@Immutable
data class ExploreUiState(
    val filter: ExploreCatalogFilter = ExploreCatalogFilter(),
    val items: List<HomeAnilistAnime> = emptyList(),
    val hasNextPage: Boolean = false,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
    val isFilterSheetOpen: Boolean = false,
    val isSearchVisible: Boolean = false,
)
