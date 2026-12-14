package eu.kanade.tachiyomi.ui.profile

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import cafe.adriel.voyager.navigator.tab.TabOptions
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.profile.ProfileScreenContent
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.anime.AnimeScreen
import eu.kanade.tachiyomi.ui.home.AnilistAnimeDetailScreen
import eu.kanade.tachiyomi.ui.home.CollectHomeEvents
import eu.kanade.tachiyomi.ui.home.HomeScreen
import tachiyomi.i18n.animiru.AMMR
import tachiyomi.presentation.core.i18n.stringResource

data object ProfileTab : Tab {

    override val options: TabOptions
        @Composable
        get() {
            val isSelected = LocalTabNavigator.current.current.key == key
            return TabOptions(
                index = 2u,
                title = stringResource(AMMR.strings.label_profile),
                icon = painterResource(
                    if (isSelected) R.drawable.ic_nav_profile_filled else R.drawable.ic_nav_profile_outline,
                ),
            )
        }

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<ProfileViewModel>()
        val state by viewModel.state.collectAsStateWithLifecycle()
        val snackbarHostState = remember { SnackbarHostState() }

        ProfileScreenContent(
            state = state,
            snackbarHostState = snackbarHostState,
            onSelectSection = viewModel::selectSection,
            onSelectWatchlistFilter = viewModel::selectWatchlistFilter,
            onClickWatchlistAnime = { animeId -> navigator.push(AnimeScreen(animeId)) },
            onClickBrowseAnime = { HomeScreen.openTab(HomeScreen.Tab.Explore) },
            onUpdateHistoryQuery = viewModel::updateHistoryQuery,
            onClickHistoryEntry = viewModel::playHistoryEntry,
            onRemoveHistoryEntry = viewModel::removeHistoryEntry,
            onRequestClearHistory = viewModel::showClearHistoryDialog,
            onDismissClearHistory = viewModel::dismissClearHistoryDialog,
            onConfirmClearHistory = viewModel::clearAllHistory,
            onClickLikedAnime = { entry ->
                val alAnime = entry.toHomeAnilistAnime()
                when {
                    alAnime != null -> navigator.push(AnilistAnimeDetailScreen(alAnime))
                    entry.animeId != null -> navigator.push(AnimeScreen(entry.animeId))
                }
            },
            onUnlikeAnime = viewModel::removeLiked,
            onSelectWatchTimePeriod = viewModel::selectWatchTimePeriod,
            onClickMostWatched = { animeId -> navigator.push(AnimeScreen(animeId)) },
        )

        CollectHomeEvents(
            events = viewModel.events,
            navigator = navigator,
            snackbarHostState = snackbarHostState,
        )
    }
}
