package eu.kanade.tachiyomi.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.home.AnilistAnimeDetailPage
import eu.kanade.presentation.util.AnimeDetailOriginTracker
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import eu.kanade.tachiyomi.ui.anime.AnimeScreen
import eu.kanade.tachiyomi.ui.browse.BrowseScreen
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalSearchScreen

class AnilistAnimeDetailScreen(
    private val anilistId: Int,
    @Transient private val initialAnime: HomeAnilistAnime? = null,
    @Transient val originBounds: Rect? = AnimeDetailOriginTracker.consumeOrigin(),
) : Screen() {

    constructor(anime: HomeAnilistAnime) : this(anilistId = anime.id, initialAnime = anime)

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val snackbarHostState = remember { SnackbarHostState() }

        val viewModel =
            assistedMetroViewModel<AnilistDetailViewModel, AnilistDetailViewModel.Factory> {
                create(anilistId = anilistId, initialAnime = initialAnime)
            }
        val state by viewModel.state.collectAsStateWithLifecycle()

        AnilistAnimeDetailPage(
            state = state,
            snackbarHostState = snackbarHostState,
            onBack = navigator::pop,
            onRetry = viewModel::refresh,
            onSelectTab = viewModel::selectTab,
            onSelectSeason = viewModel::selectSeason,
            onSelectArc = viewModel::selectArc,
            onToggleSkipFillers = viewModel::toggleSkipFillers,
            onConsumeFillerSkipNotice = viewModel::consumeFillerSkipNotice,
            onSelectMusicSeason = viewModel::selectMusicSeason,
            onEpisodeVisible = viewModel::onEpisodeVisible,
            onResolveMusicVideoUrl = viewModel::resolveSongVideoUrl,
            onClickContinueOrWatch = viewModel::onContinueOrWatchClicked,
            onToggleWatchlist = viewModel::toggleWatchlist,
            onToggleLike = viewModel::toggleLike,
            onClickEpisode = viewModel::streamEpisodeAutomatically,
            onClickRelatedAnime = { related ->
                navigator.push(AnilistAnimeDetailScreen(related))
            },
            onStreamMatch = viewModel::streamChosenMatch,
            onOpenMatchEpisodes = { match ->
                viewModel.dismissStreamSheet()
                navigator.push(AnimeScreen(match.anime.id, fromSource = true, redirectToAnilist = false))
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
            enabled = state.streamSheetState != null,
        ) {
            if (state.streamSheetState != null) {
                viewModel.dismissStreamSheet()
            }
        }

        CollectHomeEvents(
            events = viewModel.events,
            navigator = navigator,
            snackbarHostState = snackbarHostState,
        )
    }
}
