package eu.kanade.tachiyomi.ui.explore

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import cafe.adriel.voyager.navigator.tab.TabOptions
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.explore.ExploreScreen
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.home.AnilistAnimeDetailScreen
import eu.kanade.tachiyomi.ui.main.MainActivity
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import tachiyomi.i18n.animiru.AMMR
import tachiyomi.presentation.core.i18n.stringResource

data object ExploreTab : Tab {

    private val refreshEvent = Channel<Unit>()

    override val options: TabOptions
        @Composable
        get() {
            val isSelected = LocalTabNavigator.current.current.key == key
            return TabOptions(
                index = 1u,
                title = stringResource(AMMR.strings.label_explore),
                icon = painterResource(
                    if (isSelected) R.drawable.ic_nav_explore_filled else R.drawable.ic_nav_explore_outline,
                ),
            )
        }

    override suspend fun onReselect(navigator: Navigator) {
        refreshEvent.send(Unit)
    }

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val viewModel = metroViewModel<ExploreViewModel>()
        val state by viewModel.state.collectAsStateWithLifecycle()

        ExploreScreen(
            state = state,
            onRefresh = viewModel::refresh,
            onOpenFilters = viewModel::openFilterSheet,
            onCloseFilters = viewModel::closeFilterSheet,
            onOpenSearch = viewModel::openSearch,
            onCloseSearch = viewModel::closeSearch,
            onSearchQueryChange = viewModel::updateSearchQuery,
            onSearchSubmit = viewModel::submitSearch,
            onYearFromChange = viewModel::updateYearFrom,
            onYearToChange = viewModel::updateYearTo,
            onToggleSeason = viewModel::toggleSeason,
            onToggleGenre = viewModel::toggleGenre,
            onToggleStudio = viewModel::toggleStudio,
            onToggleFormat = viewModel::toggleFormat,
            onToggleStatus = viewModel::toggleStatus,
            onSelectSort = viewModel::selectSort,
            onClearFilters = viewModel::clearFilters,
            onShowMore = viewModel::loadMore,
            onClickAnime = { anime -> navigator.push(AnilistAnimeDetailScreen(anime)) },
        )

        BackHandler(
            enabled = state.isFilterSheetOpen || state.isSearchVisible,
        ) {
            when {
                state.isFilterSheetOpen -> viewModel.closeFilterSheet()
                state.isSearchVisible -> viewModel.closeSearch()
            }
        }

        LaunchedEffect(state.isLoading) {
            if (!state.isLoading) {
                (context as? MainActivity)?.ready = true
            }
        }

        LaunchedEffect(Unit) {
            refreshEvent.receiveAsFlow().collectLatest {
                viewModel.refresh()
            }
        }
    }
}
