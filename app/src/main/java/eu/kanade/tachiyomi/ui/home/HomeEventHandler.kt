package eu.kanade.tachiyomi.ui.home

import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import cafe.adriel.voyager.navigator.Navigator
import eu.kanade.tachiyomi.ui.anime.AnimeScreen
import eu.kanade.tachiyomi.ui.browse.BrowseScreen
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalSearchScreen
import eu.kanade.tachiyomi.ui.main.MainActivity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import mihon.app.di.appGraph
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.animiru.AMMR

@Composable
fun CollectHomeEvents(
    events: Flow<HomeEvent>,
    navigator: Navigator,
    snackbarHostState: SnackbarHostState,
) {
    val context = LocalContext.current
    LaunchedEffect(events, navigator, snackbarHostState) {
        events.collectLatest { event ->
            when (event) {
                is HomeEvent.OpenPlayer -> {
                    val extPlayer = context.appGraph.playerPreferences.alwaysUseExternalPlayer.get()
                    MainActivity.startPlayerActivity(
                        context = context,
                        animeId = event.animeId,
                        episodeId = event.episodeId,
                        extPlayer = extPlayer,
                        hosterList = event.hosters,
                    )
                }
                is HomeEvent.OpenAnimeScreen -> {
                    navigator.push(
                        AnimeScreen(
                            animeId = event.animeId,
                            fromSource = event.fromSource,
                            redirectToAnilist = event.redirectToAnilist,
                        ),
                    )
                }
                is HomeEvent.OpenAnilistDetail -> {
                    navigator.push(AnilistAnimeDetailScreen(event.anime))
                }
                is HomeEvent.WatchlistUpdated -> {
                    val msgRes = if (event.added) {
                        AMMR.strings.home_watchlist_added
                    } else {
                        AMMR.strings.home_watchlist_removed
                    }
                    snackbarHostState.showSnackbar(context.stringResource(msgRes))
                }
                HomeEvent.RequireExtensionForWatchlist -> {
                    val result = snackbarHostState.showSnackbar(
                        message = context.stringResource(AMMR.strings.home_no_sources_installed),
                        actionLabel = context.stringResource(AMMR.strings.home_install_extensions),
                        withDismissAction = true,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        navigator.push(BrowseScreen(initialToExtensions = true))
                    }
                }
                is HomeEvent.NoSourceMatchForWatchlist -> {
                    val result = snackbarHostState.showSnackbar(
                        message = context.stringResource(AMMR.strings.home_no_source_matches),
                        actionLabel = context.stringResource(AMMR.strings.home_search_all_sources),
                        withDismissAction = true,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        navigator.push(GlobalSearchScreen(event.anime.title))
                    }
                }
            }
        }
    }
}
