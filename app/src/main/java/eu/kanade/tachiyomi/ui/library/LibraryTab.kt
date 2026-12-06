package eu.kanade.tachiyomi.ui.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.util.fastAll
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import animiru.domain.player.service.PlayerPreferences
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import cafe.adriel.voyager.navigator.tab.TabOptions
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.anime.components.LibraryBottomActionMenu
import eu.kanade.presentation.category.components.ChangeCategoryDialog
import eu.kanade.presentation.home.HomeDiscoveryScreen
import eu.kanade.presentation.library.DeleteLibraryAnimeDialog
import eu.kanade.presentation.library.LibrarySettingsDialog
import eu.kanade.presentation.library.components.LibraryContent
import eu.kanade.presentation.library.components.LibraryToolbar
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.connection.discord.DiscordRPCService
import eu.kanade.tachiyomi.data.connection.discord.DiscordScreen
import eu.kanade.tachiyomi.data.library.LibraryUpdateWorker
import eu.kanade.tachiyomi.ui.anime.AnimeScreen
import eu.kanade.tachiyomi.ui.browse.BrowseScreen
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalSearchScreen
import eu.kanade.tachiyomi.ui.category.CategoryScreen
import eu.kanade.tachiyomi.ui.home.AnilistAnimeDetailScreen
import eu.kanade.tachiyomi.ui.home.CollectHomeEvents
import eu.kanade.tachiyomi.ui.home.HomeFeedViewModel
import eu.kanade.tachiyomi.ui.home.HomeScreen
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.util.system.workManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import mihon.feature.migration.config.MigrationConfigScreen
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.Help
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.anime.model.Anime
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.episode.model.Episode
import tachiyomi.domain.library.model.LibraryAnime
import tachiyomi.domain.library.model.LibraryGroup
import tachiyomi.i18n.MR
import tachiyomi.i18n.animiru.AMMR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.source.local.isLocal

data object LibraryTab : Tab {

    override val options: TabOptions
        @Composable
        get() {
            val isSelected = LocalTabNavigator.current.current.key == key
            return TabOptions(
                index = 0u,
                title = stringResource(AMMR.strings.label_home),
                icon = painterResource(
                    if (isSelected) R.drawable.ic_nav_home_filled else R.drawable.ic_nav_home_outline,
                ),
            )
        }

    override suspend fun onReselect(navigator: Navigator) {
        requestRefreshEvent.send(Unit)
    }

    // AM (TAB_HOLD) -->
    override suspend fun onReselectHold(navigator: Navigator) {
        navigator.push(FullLibraryScreen())
    }
    // <-- AM (TAB_HOLD)

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val viewModel = metroViewModel<HomeFeedViewModel>()
        val state by viewModel.state.collectAsStateWithLifecycle()
        val snackbarHostState = remember { SnackbarHostState() }

        HomeDiscoveryScreen(
            state = state,
            snackbarHostState = snackbarHostState,
            onOpenSearch = viewModel::openSearch,
            onCloseSearch = viewModel::closeSearch,
            onSearchQueryChange = viewModel::updateSearchQuery,
            onSearchSubmit = viewModel::submitSearch,
            onRefresh = viewModel::refresh,
            onWatchNow = viewModel::openWatchNow,
            onOpenDetail = { anime -> navigator.push(AnilistAnimeDetailScreen(anime)) },
            onContinueWatchingClick = viewModel::openContinueWatching,
            onDismissContinueWatching = viewModel::dismissContinueWatching,
            onSelectTopAnimePeriod = viewModel::selectTopAnimePeriod,
            onSelectTopMoviePeriod = viewModel::selectTopMoviePeriod,
            onSelectTopGenre = viewModel::selectTopGenre,
            onShowMorePopular = viewModel::loadMorePopular,
            onStreamMatch = viewModel::streamMatch,
            onOpenMatchEpisodes = { match ->
                viewModel.dismissStreamSheet()
                navigator.push(AnimeScreen(match.anime.id, fromSource = true))
            },
            onDismissStreamSheet = viewModel::dismissStreamSheet,
            onInstallExtensions = {
                navigator.push(BrowseScreen(initialToExtensions = true))
            },
            onSearchAllSources = { query ->
                navigator.push(GlobalSearchScreen(query))
            },
        )

        BackHandler(
            enabled = state.isSearchVisible ||
                state.streamSheetState != null,
        ) {
            when {
                state.streamSheetState != null -> viewModel.dismissStreamSheet()
                state.isSearchVisible -> viewModel.closeSearch()
            }
        }

        LaunchedEffect(state.isLoadingFeed) {
            if (!state.isLoadingFeed) {
                (context as? MainActivity)?.ready = true
            }
        }
        ReportDrawnWhen { !state.isLoadingFeed }

        CollectHomeEvents(
            events = viewModel.events,
            navigator = navigator,
            snackbarHostState = snackbarHostState,
        )

        LaunchedEffect(Unit) {
            with(DiscordRPCService) {
                discordScope.launch(Dispatchers.IO) { setScreen(context.applicationContext, DiscordScreen.LIBRARY) }
            }
            launch { queryEvent.receiveAsFlow().collect(viewModel::updateSearchQuery) }
            launch { requestRefreshEvent.receiveAsFlow().collectLatest { viewModel.refresh() } }
        }
    }

    @Composable
    fun ClassicLibraryContent() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val haptic = LocalHapticFeedback.current

        val viewModel = metroViewModel<LibraryViewModel>()
        val settingsViewModel = metroViewModel<LibrarySettingsViewModel>()
        val state by viewModel.state.collectAsStateWithLifecycle()

        val snackbarHostState = remember { SnackbarHostState() }

        // AM (GROUPING) -->
        val onClickRefresh: suspend (Category?) -> Boolean = { category ->
            val started = LibraryUpdateWorker.startNow(
                workManager = context.workManager,
                category = if (state.groupType == LibraryGroup.BY_DEFAULT) category else null,
                group = state.groupType,
                groupExtra = when (state.groupType) {
                    LibraryGroup.BY_DEFAULT -> null
                    LibraryGroup.BY_SOURCE, LibraryGroup.BY_TRACK_STATUS -> category?.id?.toString()
                    LibraryGroup.BY_STATUS -> category?.id?.minus(1)?.toString()
                    else -> null
                },
            )

            scope.launch {
                val msgRes = when {
                    !started -> MR.strings.update_already_running
                    category != null -> MR.strings.updating_category
                    else -> MR.strings.updating_library
                }
                snackbarHostState.showSnackbar(context.stringResource(msgRes))
            }
            started
        }
        // <-- AM (GROUPING)

        // AY -->
        suspend fun openEpisode(episode: Episode) {
            val playerPreferences: PlayerPreferences = context.appGraph.playerPreferences
            val extPlayer = playerPreferences.alwaysUseExternalPlayer.get()
            MainActivity.startPlayerActivity(context, episode.animeId, episode.id, extPlayer)
        }
        // <-- AY

        // AM (TAB_HOLD) -->
        fun openRandomAnime() {
            scope.launch {
                val randomItem = viewModel.getRandomLibraryItemForCurrentCategory()
                if (randomItem != null) {
                    navigator.push(AnimeScreen(randomItem.libraryAnime.anime.id))
                } else {
                    snackbarHostState.showSnackbar(
                        context.stringResource(MR.strings.information_no_entries_found),
                    )
                }
            }
        }
        // <-- AM (TAB_HOLD)

        Scaffold(
            topBar = { scrollBehavior ->
                val title = state.getToolbarTitle(
                    defaultTitle = stringResource(MR.strings.label_library),
                    defaultCategoryTitle = stringResource(MR.strings.label_default),
                    page = state.coercedActiveCategoryIndex,
                )
                LibraryToolbar(
                    hasActiveFilters = state.hasActiveFilters,
                    selectedCount = state.selection.size,
                    title = title,
                    onClickUnselectAll = viewModel::clearSelection,
                    onClickSelectAll = viewModel::selectAll,
                    onClickInvertSelection = viewModel::invertSelection,
                    onClickFilter = viewModel::showSettingsDialog,
                    onClickRefresh = { scope.launch { onClickRefresh(state.activeCategory) } },
                    onClickGlobalUpdate = { scope.launch { onClickRefresh(null) } },
                    // AM (TAB_HOLD) -->
                    onClickOpenRandomAnime = ::openRandomAnime,
                    // <-- AM (TAB_HOLD)
                    searchQuery = state.searchQuery,
                    onSearchQueryChange = viewModel::search,
                    // For scroll overlay when no tab
                    scrollBehavior = scrollBehavior.takeIf { !state.showCategoryTabs },
                )
            },
            bottomBar = {
                LibraryBottomActionMenu(
                    visible = state.selectionMode,
                    onChangeCategoryClicked = viewModel::openChangeCategoryDialog,
                    onMarkAsSeenClicked = { viewModel.markSeenSelection(true) },
                    onMarkAsUnseenClicked = { viewModel.markSeenSelection(false) },
                    onDownloadClicked = viewModel::performDownloadAction
                        .takeIf { state.selectedAnime.fastAll { !it.isLocal() } },
                    onDeleteClicked = viewModel::openDeleteAnimeDialog,
                    onMigrateClicked = {
                        val selection = state.selection
                        viewModel.clearSelection()
                        navigator.push(MigrationConfigScreen(selection))
                    },
                )
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        ) { contentPadding ->
            when {
                state.isLoading -> {
                    LoadingScreen(Modifier.padding(contentPadding))
                }
                state.searchQuery.isNullOrEmpty() && !state.hasActiveFilters && state.isLibraryEmpty -> {
                    val handler = LocalUriHandler.current
                    EmptyScreen(
                        stringRes = MR.strings.information_empty_library,
                        modifier = Modifier.padding(contentPadding),
                        actions = listOf(
                            EmptyScreenAction(
                                stringRes = MR.strings.getting_started_guide,
                                icon = MaterialSymbols.AutoMirroredRounded.Help,
                                onClick = { handler.openUri("https://aniyomi.org/docs/guides/getting-started") },
                            ),
                        ),
                    )
                }
                else -> {
                    LibraryContent(
                        categories = state.displayedCategories,
                        searchQuery = state.searchQuery,
                        selection = state.selection,
                        contentPadding = contentPadding,
                        currentPage = state.coercedActiveCategoryIndex,
                        hasActiveFilters = state.hasActiveFilters,
                        showPageTabs = state.showCategoryTabs || !state.searchQuery.isNullOrEmpty(),
                        onChangeCurrentPage = viewModel::updateActiveCategoryIndex,
                        onClickAnime = { navigator.push(AnimeScreen(it)) },
                        onContinueWatchingClicked = { it: LibraryAnime ->
                            scope.launch {
                                val episode = viewModel.getNextUnseenEpisode(it.anime)
                                // AY -->
                                if (episode != null) openEpisode(episode)
                                // <-- AY
                            }
                            Unit
                        }.takeIf { state.showAnimeContinueButton },
                        onToggleSelection = viewModel::toggleSelection,
                        onToggleRangeSelection = { category, anime ->
                            viewModel.toggleRangeSelection(category, anime)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onRefresh = { onClickRefresh(state.activeCategory) },
                        onGlobalSearchClicked = {
                            navigator.push(GlobalSearchScreen(viewModel.state.value.searchQuery ?: ""))
                        },
                        getItemCountForCategory = { state.getItemCountForCategory(it) },
                        getDisplayMode = { viewModel.getDisplayMode() },
                        getColumnsForOrientation = { viewModel.getColumnsForOrientation(it) },
                        getItemsForCategory = { state.getItemsForCategory(it) },
                    )
                }
            }
        }

        val onDismissRequest = viewModel::closeDialog
        when (val dialog = state.dialog) {
            is LibraryViewModel.Dialog.SettingsSheet -> run {
                LibrarySettingsDialog(
                    onDismissRequest = onDismissRequest,
                    viewModel = settingsViewModel,
                    category = state.activeCategory,
                    // AM (GROUPING) -->
                    hasCategories = state.hasCategories,
                    // <-- AM (GROUPING)
                )
            }
            is LibraryViewModel.Dialog.ChangeCategory -> {
                ChangeCategoryDialog(
                    initialSelection = dialog.initialSelection,
                    onDismissRequest = onDismissRequest,
                    onEditCategories = {
                        viewModel.clearSelection()
                        navigator.push(CategoryScreen())
                    },
                    onConfirm = { include, exclude ->
                        viewModel.clearSelection()
                        viewModel.setAnimeCategories(dialog.anime, include, exclude)
                    },
                )
            }
            is LibraryViewModel.Dialog.DeleteAnime -> {
                DeleteLibraryAnimeDialog(
                    containsLocalAnime = dialog.anime.any(Anime::isLocal),
                    onDismissRequest = onDismissRequest,
                    onConfirm = { deleteAnime, deleteEpisode ->
                        viewModel.removeAnimes(dialog.anime, deleteAnime, deleteEpisode)
                        viewModel.clearSelection()
                    },
                )
            }
            null -> {}
        }

        BackHandler(enabled = state.selectionMode || state.searchQuery != null) {
            when {
                state.selectionMode -> viewModel.clearSelection()
                state.searchQuery != null -> viewModel.search(null)
            }
        }

        LaunchedEffect(state.selectionMode, state.dialog) {
            HomeScreen.showBottomNav(!state.selectionMode)
        }
    }

    // For invoking search from other screen
    private val queryEvent = Channel<String>()
    suspend fun search(query: String) = queryEvent.send(query)

    private val requestRefreshEvent = Channel<Unit>()
}
