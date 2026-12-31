package eu.kanade.presentation.home

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Size
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.music.AnimeThemePlaybackManager
import eu.kanade.tachiyomi.data.track.anilist.AnilistMediaDetail
import eu.kanade.tachiyomi.data.track.anilist.AnilistRelationEntry
import eu.kanade.tachiyomi.data.track.anilist.AnilistSeasonEntry
import eu.kanade.tachiyomi.data.track.anilist.AnilistTrailer
import eu.kanade.tachiyomi.data.track.anilist.AnimeArc
import eu.kanade.tachiyomi.data.track.anilist.AnimeThemeSong
import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import eu.kanade.tachiyomi.ui.home.AnilistDetailUiState
import eu.kanade.tachiyomi.ui.home.DetailEpisodeUi
import eu.kanade.tachiyomi.ui.home.DetailTab
import eu.kanade.tachiyomi.ui.home.SourceStreamMatch
import eu.kanade.tachiyomi.util.system.isLikelyNoInternetError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.ArrowBack
import mihon.icons.materialsymbols.automirroredrounded.FormatListBulleted
import mihon.icons.materialsymbols.rounded.Add
import mihon.icons.materialsymbols.rounded.Bookmark
import mihon.icons.materialsymbols.rounded.CalendarMonth
import mihon.icons.materialsymbols.rounded.Check
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.Favorite
import mihon.icons.materialsymbols.rounded.Info
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import mihon.icons.materialsymbols.rounded.KeyboardArrowUp
import mihon.icons.materialsymbols.rounded.MusicNote
import mihon.icons.materialsymbols.rounded.Search
import mihon.icons.materialsymbols.rounded.Share
import mihon.icons.materialsymbols.roundedfilled.Layers
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.i18n.animiru.AMMR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.theme.SfProFontFamily
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar
import java.util.Locale
import androidx.compose.ui.geometry.Size as ComposeSize
import mihon.icons.materialsymbols.roundedfilled.Bookmark as FilledBookmark
import mihon.icons.materialsymbols.roundedfilled.Favorite as FilledFavorite
import mihon.icons.materialsymbols.roundedfilled.Star as FilledStar

internal val DetailDividerColor = Color.White.copy(alpha = 0.08f)
internal val DetailButtonBorder = Color.White.copy(alpha = 0.16f)
internal val DetailButtonShape = RoundedCornerShape(8.dp)

@Composable
fun AnilistAnimeDetailPage(
    state: AnilistDetailUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onSelectTab: (DetailTab) -> Unit,
    onSelectSeason: (Int) -> Unit,
    onSelectArc: (Int?) -> Unit = {},
    onToggleSkipFillers: () -> Unit = {},
    onConsumeFillerSkipNotice: () -> Unit = {},
    onSelectMusicSeason: (Int?) -> Unit = {},
    onEpisodeVisible: (Int) -> Unit = {},
    onResolveMusicVideoUrl: suspend (AnimeThemeSong) -> String? = { null },
    onClickContinueOrWatch: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleLike: () -> Unit,
    onClickEpisode: (Int) -> Unit,
    onClickRelatedAnime: (HomeAnilistAnime) -> Unit,
    onStreamMatch: (SourceStreamMatch) -> Unit,
    onOpenMatchEpisodes: (SourceStreamMatch) -> Unit,
    onDismissStreamSheet: () -> Unit,
    onInstallExtensions: () -> Unit,
    onSearchAllSources: (String) -> Unit,
) {
    val anime = state.detail?.anime ?: state.rootAnime
    val trailer = state.detail?.trailer
    val pageContext = LocalContext.current
    var isPlayingTrailer by remember(anime?.id) { mutableStateOf(false) }
    val currentThemeSongs = state.filteredThemeSongs
    val playbackManager = AnimeThemePlaybackManager
    val activeManagerSong = playbackManager.currentSong?.takeIf {
        anime != null && playbackManager.currentAnimeId == anime.id
    }
    val launchThemeSong: (AnimeThemeSong) -> Unit = { targetSong ->
        val currentAnime = anime
        if (currentAnime != null) {
            playbackManager.playAnimeTrack(
                context = pageContext,
                animeId = currentAnime.id,
                animeTitle = currentAnime.title,
                fallbackArtworkUrl = currentAnime.coverImage ?: state.heroArtUrl,
                songs = currentThemeSongs,
                targetSong = targetSong,
                resolveVideoUrl = onResolveMusicVideoUrl,
            )
        }
    }

    LaunchedEffect(playbackManager.playbackErrorMessage) {
        val errorMsg = playbackManager.playbackErrorMessage
        if (!errorMsg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(errorMsg)
            playbackManager.clearError()
        }
    }

    LaunchedEffect(state.fillerSkipNotice) {
        val notice = state.fillerSkipNotice
        if (!notice.isNullOrBlank()) {
            snackbarHostState.showSnackbar(notice)
            onConsumeFillerSkipNotice()
        }
    }

    Scaffold(
        containerColor = HomeBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { _ ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(HomeBackground)
                .navigationBarsPadding(),
        ) {
            val isWide = maxWidth >= 620.dp
            val relationColumns = when {
                maxWidth >= 900.dp -> 5
                maxWidth >= 620.dp -> 4
                else -> 3
            }

            when {
                anime == null && state.isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
                    }
                }

                anime == null -> {
                    val context = LocalContext.current
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                    ) {
                        Surface(
                            onClick = onBack,
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .statusBarsPadding()
                                .size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = MaterialSymbols.AutoMirroredRounded.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        Box(
                            modifier = Modifier.align(Alignment.Center),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isLikelyNoInternetError(context, state.error)) {
                                NoInternetPlaceholder(onRetry = onRetry)
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = state.error ?: "Unable to load anime details",
                                        color = HomeTextSecondary,
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(
                                        onClick = onRetry,
                                        shape = DetailButtonShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color.White,
                                            contentColor = HomeBackground,
                                        ),
                                    ) {
                                        Text("Retry", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    val relationRows = remember(state.detail?.relations, relationColumns) {
                        state.detail?.relations.orEmpty().chunked(relationColumns)
                    }
                    var sortNewestFirst by remember(anime.id) { mutableStateOf(false) }
                    var isEpisodeGridMode by remember(anime.id) { mutableStateOf(false) }
                    var episodeSearchQuery by remember(anime.id, state.selectedSeasonIndex) { mutableStateOf("") }
                    val selectedArc = state.selectedArcIndex?.let { state.arcs.getOrNull(it) }
                    val displayedEpisodes = remember(
                        state.episodes,
                        selectedArc,
                        sortNewestFirst,
                        episodeSearchQuery,
                        state.skipFillers,
                    ) {
                        val fillerFiltered = if (state.skipFillers) {
                            state.episodes.filterNot { it.isFiller }
                        } else {
                            state.episodes
                        }
                        val arcFiltered = if (selectedArc == null) {
                            fillerFiltered
                        } else {
                            fillerFiltered.filter { ep ->
                                ep.number in selectedArc.startEpisode..selectedArc.endEpisode
                            }
                        }
                        val q = episodeSearchQuery.trim()
                        val filtered = if (q.isEmpty()) {
                            arcFiltered
                        } else {
                            arcFiltered.filter { ep ->
                                ep.number.toString().contains(q, ignoreCase = true) ||
                                    ep.title.contains(q, ignoreCase = true)
                            }
                        }
                        if (sortNewestFirst) filtered.reversed() else filtered
                    }

                    val detailListState = rememberLazyListState()
                    LazyColumn(
                        state = detailListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 36.dp),
                    ) {
                        item(key = "detail_hero_header") {
                            KurosawDetailHeader(
                                anime = anime,
                                trailer = trailer,
                                isPlayingTrailer = isPlayingTrailer,
                                onToggleTrailerPlay = { isPlayingTrailer = !isPlayingTrailer },
                                isWide = isWide,
                                state = state,
                                scrollOffsetProvider = {
                                    if (detailListState.firstVisibleItemIndex == 0) {
                                        detailListState.firstVisibleItemScrollOffset.toFloat()
                                    } else {
                                        10_000f
                                    }
                                },
                                onBack = onBack,
                                onWatch = onClickContinueOrWatch,
                                onToggleWatchlist = onToggleWatchlist,
                                onToggleLike = onToggleLike,
                            )
                        }

                        item(key = "detail_tabs_bar") {
                            KurosawDetailTabBar(
                                selectedTab = state.selectedTab,
                                episodeCount = state.airedEpisodeCount,
                                musicCount = state.themeSongs.size,
                                relationCount = state.detail?.relations?.size ?: 0,
                                onSelectTab = onSelectTab,
                            )
                        }

                        when (state.selectedTab) {
                            DetailTab.OVERVIEW -> {
                                item(key = "detail_overview_content") {
                                    KurosawOverviewSection(
                                        anime = state.activeAnime ?: anime,
                                        airedEpisodes = state.airedEpisodeCount,
                                        totalEpisodes = state.plannedTotalEpisodeCount,
                                        detail = state.detail,
                                        isWide = isWide,
                                    )
                                }
                            }

                            DetailTab.EPISODES -> {
                                if (state.seasons.size > 1) {
                                    item(key = "detail_seasons_row") {
                                        KurosawSeasonsSelectorRow(
                                            seasons = state.seasons,
                                            selectedSeasonIndex = state.selectedSeasonIndex,
                                            onSelectSeason = onSelectSeason,
                                        )
                                    }
                                }

                                if (state.episodes.isNotEmpty()) {
                                    item(key = "detail_episode_search_bar") {
                                        KurosawEpisodeSearchBar(
                                            query = episodeSearchQuery,
                                            onQueryChange = { episodeSearchQuery = it },
                                        )
                                    }
                                }

                                if (state.isLoadingSeasonEpisodes) {
                                    item(key = "episodes_loading_bar") {
                                        LinearProgressIndicator(
                                            color = Color.White,
                                            trackColor = KurosawSurfaceBg,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                                .height(2.dp),
                                        )
                                    }
                                }

                                if (state.episodes.isEmpty()) {
                                    item(key = "episodes_empty") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(32.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (state.isLoading || state.isLoadingSeasonEpisodes) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(26.dp),
                                                    color = Color.White,
                                                    strokeWidth = 2.dp,
                                                )
                                            } else {
                                                Text(
                                                    text = "No episodes aired yet.",
                                                    color = HomeTextSecondary,
                                                    fontSize = 14.sp,
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    item(key = "episodes_controls_row") {
                                        EpisodesFilterControlsRow(
                                            sortNewestFirst = sortNewestFirst,
                                            isGridMode = isEpisodeGridMode,
                                            episodeCount = displayedEpisodes.size,
                                            isMovie = anime.format == "MOVIE",
                                            arcs = state.arcs,
                                            selectedArcIndex = state.selectedArcIndex,
                                            onSelectArc = onSelectArc,
                                            onToggleSort = { sortNewestFirst = !sortNewestFirst },
                                            onToggleGridMode = { isEpisodeGridMode = !isEpisodeGridMode },
                                        )
                                    }
                                    if (state.hasFillerEpisodes) {
                                        item(key = "episodes_filler_toggle_row") {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable(onClick = onToggleSkipFillers)
                                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Column {
                                                    Text(
                                                        text = "Fillers",
                                                        color = Color.White,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                    Text(
                                                        text = if (state.skipFillers) "Skipping filler episodes" else "Showing filler episodes",
                                                        color = HomeTextSecondary,
                                                        fontSize = 12.sp,
                                                    )
                                                }
                                                Switch(
                                                    checked = state.skipFillers,
                                                    onCheckedChange = { onToggleSkipFillers() },
                                                    colors = SwitchDefaults.colors(
                                                        checkedThumbColor = Color(0xFF12141B),
                                                        checkedTrackColor = Color.White,
                                                        uncheckedThumbColor = Color(0xFFE0E2E8),
                                                        uncheckedTrackColor = Color(0xFF282A30),
                                                        uncheckedBorderColor = Color.White.copy(alpha = 0.16f),
                                                    ),
                                                )
                                            }
                                        }
                                    }
                                    if (isEpisodeGridMode) {
                                        val gridCols = if (isWide) 9 else 6
                                        val episodeGridRows = displayedEpisodes.chunked(gridCols)
                                        items(
                                            items = episodeGridRows,
                                            key = { row ->
                                                "detail_ep_grid_${state.selectedSeasonIndex}_${row.firstOrNull()?.number ?: 0}"
                                            },
                                            contentType = { "episode_grid_row" },
                                        ) { rowEpisodes ->
                                            Box(
                                                modifier = Modifier.animateItem(
                                                    fadeInSpec = tween(durationMillis = 220),
                                                    placementSpec = tween(
                                                        durationMillis = 280,
                                                        easing = FastOutSlowInEasing,
                                                    ),
                                                    fadeOutSpec = tween(durationMillis = 160),
                                                ),
                                            ) {
                                                KurosawEpisodeGridRow(
                                                    episodes = rowEpisodes,
                                                    columnCount = gridCols,
                                                    selectedEpisodeNumber = state.selectedEpisodeNumber,
                                                    streamingEpisodeNumber = state.autoStreamingEpisode,
                                                    onEpisodeVisible = onEpisodeVisible,
                                                    onClickEpisode = onClickEpisode,
                                                )
                                            }
                                        }
                                    } else {
                                        items(
                                            items = displayedEpisodes,
                                            key = { "detail_ep_${state.selectedSeasonIndex}_${it.number}" },
                                            contentType = { "episode_row" },
                                        ) { ep ->
                                            androidx.compose.runtime.LaunchedEffect(
                                                state.selectedSeasonIndex,
                                                ep.number,
                                            ) {
                                                onEpisodeVisible(ep.number)
                                            }
                                            Box(
                                                modifier = Modifier.animateItem(
                                                    fadeInSpec = tween(durationMillis = 220),
                                                    placementSpec = tween(
                                                        durationMillis = 280,
                                                        easing = FastOutSlowInEasing,
                                                    ),
                                                    fadeOutSpec = tween(durationMillis = 160),
                                                ),
                                            ) {
                                                KurosawEpisodeRowCard(
                                                    episode = ep,
                                                    anime = anime,
                                                    seasonNumber = state.selectedSeason?.seasonNumber ?: 1,
                                                    isSelected = ep.number == state.selectedEpisodeNumber,
                                                    isStreaming = state.autoStreamingEpisode == ep.number,
                                                    anyStreaming = state.autoStreamingEpisode != null,
                                                    onClick = { onClickEpisode(ep.number) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            DetailTab.MUSIC -> {
                                if (activeManagerSong != null) {
                                    item(key = "music_animethemes_player") {
                                        AnimeThemeInlinePlayerCard(
                                            song = activeManagerSong,
                                            fallbackArtworkUrl = anime?.coverImage ?: state.heroArtUrl,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                        )
                                    }
                                }

                                if (state.musicSeasonNumbers.size > 1) {
                                    item(key = "music_season_filters") {
                                        MusicSeasonFilterRow(
                                            seasonNumbers = state.musicSeasonNumbers,
                                            selectedSeasonNumber = state.selectedMusicSeasonNumber,
                                            onSelectSeason = onSelectMusicSeason,
                                        )
                                    }
                                }

                                val showSeasonTag = state.selectedMusicSeasonNumber == null &&
                                    state.musicSeasonNumbers.size > 1

                                if (currentThemeSongs.isEmpty()) {
                                    item(key = "music_empty") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(32.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (state.isLoading || state.isLoadingMusic) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(26.dp),
                                                    color = Color.White,
                                                    strokeWidth = 2.dp,
                                                )
                                            } else {
                                                val emptyMessage = state.selectedMusicSeasonNumber?.let { seasonNum ->
                                                    "No theme songs found for Season $seasonNum."
                                                } ?: "No theme songs found."
                                                Text(
                                                    text = emptyMessage,
                                                    color = HomeTextSecondary,
                                                    fontSize = 14.sp,
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    item(key = "music_top_spacer") {
                                        Spacer(modifier = Modifier.height(6.dp))
                                    }
                                    itemsIndexed(
                                        items = currentThemeSongs,
                                        key = { _, it -> "music_${AnimeThemePlaybackManager.songKey(it)}" },
                                    ) { index, song ->
                                        val rowKey = AnimeThemePlaybackManager.songKey(song)
                                        val isCurrentTrack = anime != null &&
                                            playbackManager.currentAnimeId == anime.id &&
                                            playbackManager.currentSongKey == rowKey
                                        val isBufferingTrack = isCurrentTrack && playbackManager.isBuffering
                                        KurosawMusicRowCard(
                                            trackNumber = index + 1,
                                            song = song,
                                            fallbackArtworkUrl = anime.coverImage,
                                            showSeasonTag = showSeasonTag,
                                            isPlaying = isCurrentTrack && playbackManager.isPlaying,
                                            isLoading = isBufferingTrack,
                                            onClick = { launchThemeSong(song) },
                                        )
                                    }
                                    item(key = "music_bottom_spacer") {
                                        Spacer(modifier = Modifier.height(16.dp))
                                    }
                                }
                            }

                            DetailTab.RELATIONS -> {
                                val relations = state.detail?.relations.orEmpty()
                                if (relations.isEmpty()) {
                                    item(key = "relations_empty") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(32.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = if (state.isLoading) {
                                                    "Loading…"
                                                } else {
                                                    stringResource(AMMR.strings.detail_no_relations)
                                                },
                                                color = HomeTextSecondary,
                                                fontSize = 14.sp,
                                            )
                                        }
                                    }
                                } else {
                                    item(key = "relations_top_spacer") {
                                        Spacer(modifier = Modifier.height(14.dp))
                                    }
                                    items(
                                        items = relationRows,
                                        key = { row -> "rel_row_${row.firstOrNull()?.anime?.id ?: 0}" },
                                        contentType = { "relation_row" },
                                    ) { rowItems ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 5.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            for (colIdx in 0 until relationColumns) {
                                                val entry = rowItems.getOrNull(colIdx)
                                                if (entry != null) {
                                                    KurosawRelationTile(
                                                        entry = entry,
                                                        onClick = { onClickRelatedAnime(entry.anime) },
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .aspectRatio(2f / 3f),
                                                    )
                                                } else {
                                                    Spacer(modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    state.streamSheetState?.let { streamState ->
        HomeStreamSourcesSheet(
            state = streamState,
            onDismiss = onDismissStreamSheet,
            onStreamMatch = onStreamMatch,
            onOpenEpisodes = onOpenMatchEpisodes,
            onInstallExtensions = {
                onDismissStreamSheet()
                onInstallExtensions()
            },
            onSearchAllSources = {
                val title = streamState.target.title
                onDismissStreamSheet()
                onSearchAllSources(title)
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KurosawDetailHeader(
    anime: HomeAnilistAnime,
    trailer: AnilistTrailer?,
    isPlayingTrailer: Boolean,
    onToggleTrailerPlay: () -> Unit,
    isWide: Boolean,
    state: AnilistDetailUiState,
    scrollOffsetProvider: () -> Float,
    onBack: () -> Unit,
    onWatch: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleLike: () -> Unit,
) {
    val context = LocalContext.current
    val heroHeight = if (isWide) 340.dp else 250.dp
    val hasYoutubeTrailer = trailer != null && trailer.site.equals("youtube", ignoreCase = true)
    // Prefer full 16:9 HD backdrops (Taizen 4K/HD background, anipm backdrop, TVMaze background).
    // While resolving the HD backdrop for the first time, hold black background instead of flashing fallback.
    val backdropUrl = when {
        !state.heroArtUrl.isNullOrBlank() -> state.heroArtUrl
        state.isResolvingHeroArt -> null
        else -> anime.bannerImage ?: anime.coverImage
    }
    val backdropRequest = remember(backdropUrl, context) {
        backdropUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .memoryCacheKey(url)
                .diskCacheKey(url)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .size(Size.ORIGINAL)
                .allowHardware(true)
                .crossfade(180)
                .build()
        }
    }

    val logoUrl = state.titleLogoUrl
    var logoReady by remember(logoUrl) { mutableStateOf(false) }
    var logoFailed by remember(logoUrl) { mutableStateOf(false) }
    var showTextTitle by remember(anime.id) { mutableStateOf(false) }

    val canShowLogo = logoUrl != null && logoReady && !logoFailed
    val showingLogo = canShowLogo && !showTextTitle
    val logoAlphaState = animateFloatAsState(
        targetValue = if (showingLogo) 1f else 0f,
        animationSpec = tween(durationMillis = 240),
        label = "detailLogoFade",
    )
    val textAlphaState = animateFloatAsState(
        targetValue = if (!showingLogo) 1f else 0f,
        animationSpec = tween(durationMillis = 240),
        label = "detailTitleFade",
    )
    val titleInteractionSource = remember { MutableInteractionSource() }

    Column(modifier = Modifier.fillMaxWidth()) {
        // Edge-to-edge hero backdrop + bottom-left title logo
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight)
                .clip(RectangleShape)
                .background(HomeBackground),
        ) {
            if (isPlayingTrailer && hasYoutubeTrailer) {
                YouTubeNativeTrailerWebView(
                    videoId = trailer!!.id,
                    onClose = onToggleTrailerPlay,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                SeamlessHeroArtwork(
                    model = backdropRequest,
                    contentDescription = anime.title,
                    alignment = BiasAlignment(0f, -0.22f),
                    blurRadius = 14.dp,
                    topVignetteAlpha = 0.24f,
                    fadeStartFraction = 0.50f,
                    blurStartFraction = 0.58f,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val offset = scrollOffsetProvider().coerceAtLeast(0f)
                            translationY = offset * 0.45f
                        },
                )

                if (hasYoutubeTrailer) {
                    Surface(
                        onClick = onToggleTrailerPlay,
                        shape = CircleShape,
                        color = Color(0x9914161D),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(top = 10.dp, end = 16.dp)
                            .height(34.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        ) {
                            Icon(
                                imageVector = MaterialSymbols.RoundedFilled.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(AMMR.strings.detail_play_trailer),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }

                // Bottom-center anime logo with tap-to-toggle text fade
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clickable(
                            enabled = canShowLogo,
                            interactionSource = titleInteractionSource,
                            indication = null,
                        ) {
                            showTextTitle = !showTextTitle
                        },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Text(
                        text = anime.title,
                        color = Color.White,
                        fontSize = if (isWide) 28.sp else 24.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = if (isWide) 33.sp else 29.sp,
                        textAlign = TextAlign.Center,
                        maxLines = if (showTextTitle) 3 else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.graphicsLayer { alpha = textAlphaState.value },
                    )

                    if (logoUrl != null && !logoFailed) {
                        val logoRequest = remember(logoUrl, context) {
                            ImageRequest.Builder(context)
                                .data(logoUrl)
                                .memoryCacheKey(logoUrl)
                                .diskCacheKey(logoUrl)
                                .memoryCachePolicy(CachePolicy.ENABLED)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .allowHardware(true)
                                .crossfade(false)
                                .build()
                        }
                        AsyncImage(
                            model = logoRequest,
                            contentDescription = anime.title,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.BottomCenter,
                            onSuccess = { logoReady = true },
                            onError = { logoFailed = true },
                            modifier = Modifier
                                .widthIn(max = if (isWide) 300.dp else 235.dp)
                                .heightIn(min = 42.dp, max = if (isWide) 120.dp else 102.dp)
                                .graphicsLayer { alpha = logoAlphaState.value },
                        )
                    }
                }
            }

            // Circular frosted back button
            Surface(
                onClick = onBack,
                shape = CircleShape,
                color = Color(0x9914161D),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 16.dp, top = 10.dp)
                    .size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = MaterialSymbols.AutoMirroredRounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Metadata capsule pills row (Score, Year, Episodes Released / Total, Format, Genres)
        val activeMedia = state.activeAnime ?: anime
        val airedEps = state.airedEpisodeCount
        val plannedTotal = state.plannedTotalEpisodeCount
        val isOngoingOrPartial = activeMedia.status == "RELEASING" ||
            activeMedia.status == "NOT_YET_RELEASED" ||
            (plannedTotal != null && plannedTotal != airedEps)
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            anime.averageScore?.let { score ->
                val formatted = remember(score) {
                    String.format(Locale.US, "%.1f", score / 10.0)
                }
                DetailMetaPill {
                    Icon(
                        imageVector = MaterialSymbols.RoundedFilled.FilledStar,
                        contentDescription = null,
                        tint = Color(0xFFFFCA28),
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = formatted,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            anime.year?.let { yr ->
                DetailMetaPill {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.CalendarMonth,
                        contentDescription = null,
                        tint = Color(0xFF9EA2AE),
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = yr.toString(),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            if (airedEps > 0 || isOngoingOrPartial) {
                val releasedLabel = if (isOngoingOrPartial) {
                    if (airedEps == 1) "1 Episode Released" else "$airedEps Episodes Released"
                } else {
                    if (airedEps == 1) "1 Episode" else "$airedEps Episodes"
                }
                DetailMetaPill {
                    Text(
                        text = releasedLabel,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            if (plannedTotal != null && plannedTotal > 0 && plannedTotal != airedEps) {
                DetailMetaPill {
                    Text(
                        text = if (plannedTotal == 1) "1 Episode" else "$plannedTotal Episodes",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            anime.format?.let { fmt ->
                DetailMetaPill {
                    Text(
                        text = formatShortMediaType(fmt),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            anime.genres.take(4).forEach { genre ->
                DetailMetaPill {
                    Text(
                        text = genre,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        // Expandable synopsis + More/Less toggle
        val cleanSynopsis = remember(anime.description) {
            anime.description
                .replace(Regex("<[^>]*>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
        if (cleanSynopsis.isNotBlank()) {
            var isExpanded by remember(anime.id) { mutableStateOf(false) }
            var hasOverflow by remember(anime.id, cleanSynopsis) { mutableStateOf(false) }
            Spacer(modifier = Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .animateContentSize(
                        animationSpec = tween(
                            durationMillis = 260,
                            easing = FastOutSlowInEasing,
                        ),
                    ),
            ) {
                Text(
                    text = cleanSynopsis,
                    color = Color(0xFFE0E2EC),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = if (isExpanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { result ->
                        if (!isExpanded) hasOverflow = result.hasVisualOverflow
                    },
                )
                if (hasOverflow || isExpanded) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (isExpanded) "Less" else "More",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { isExpanded = !isExpanded },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Full-width white pill "Watch now" CTA button
        val isAutoStreaming = state.autoStreamingEpisode != null
        val ctaLabel = if (state.hasWatchProgress) {
            "Continue S${state.continueSeasonNumber} · E${state.continueEpisodeNumber}"
        } else {
            "Watch now"
        }
        Button(
            onClick = onWatch,
            enabled = !isAutoStreaming,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.White,
                contentColor = HomeBackground,
                disabledContainerColor = Color.White.copy(alpha = 0.72f),
                disabledContentColor = HomeBackground,
            ),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 0.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(50.dp),
        ) {
            if (isAutoStreaming) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = HomeBackground,
                )
            } else {
                Icon(
                    imageVector = MaterialSymbols.RoundedFilled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = ctaLabel,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Centered action icons row: Share, AL, MAL, Like, Bookmark
        val inWatchlist = state.isInWatchlist()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DetailCircleAction(
                onClick = {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, anime.title)
                        putExtra(Intent.EXTRA_TEXT, "${anime.title}\nhttps://anilist.co/anime/${anime.id}")
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(shareIntent, anime.title))
                    }
                },
            ) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Share,
                    contentDescription = "Share",
                    tint = Color.White,
                    modifier = Modifier.size(19.dp),
                )
            }

            DetailCircleAction(
                onClick = {
                    val uri = Uri.parse("https://anilist.co/anime/${anime.id}")
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                },
            ) {
                Text(
                    text = "AL",
                    color = Color(0xFF02A9FF),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            DetailCircleAction(
                onClick = {
                    val url = if (anime.idMal != null) {
                        "https://myanimelist.net/anime/${anime.idMal}"
                    } else {
                        "https://myanimelist.net/anime.php?q=${Uri.encode(anime.title)}"
                    }
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                },
            ) {
                Text(
                    text = "MAL",
                    color = Color(0xFF6B8FD4),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                )
            }

            DetailCircleAction(
                highlighted = state.isLiked,
                onClick = onToggleLike,
            ) {
                Icon(
                    imageVector = if (state.isLiked) {
                        MaterialSymbols.RoundedFilled.FilledFavorite
                    } else {
                        MaterialSymbols.Rounded.Favorite
                    },
                    contentDescription = "Like",
                    tint = if (state.isLiked) Color(0xFFFF4D6D) else Color.White,
                    modifier = Modifier.size(19.dp),
                )
            }

            DetailCircleAction(
                highlighted = inWatchlist,
                enabled = !state.isWatchlistLoading,
                onClick = onToggleWatchlist,
            ) {
                if (state.isWatchlistLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                } else {
                    Icon(
                        imageVector = if (inWatchlist) {
                            MaterialSymbols.RoundedFilled.FilledBookmark
                        } else {
                            MaterialSymbols.Rounded.Bookmark
                        },
                        contentDescription = if (inWatchlist) {
                            stringResource(AMMR.strings.home_in_watchlist)
                        } else {
                            stringResource(AMMR.strings.home_to_watch)
                        },
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
    }
}

@Composable
internal fun DetailMetaPill(
    content: @Composable () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = Color(0xFF1A1C23),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
    }
}

@Composable
internal fun DetailCircleAction(
    highlighted: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = Color(0xFF171820),
        border = BorderStroke(
            width = 1.dp,
            color = if (highlighted) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.12f),
        ),
        modifier = Modifier.size(46.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubeNativeTrailerWebView(
    videoId: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val webView = remember(videoId) {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(android.graphics.Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.userAgentString = settings.userAgentString
                .replace("; wv)", ")")
                .replace("Version/4.0 ", "")
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val uri = request?.url ?: return true
                    val host = uri.host?.lowercase().orEmpty()
                    val isAllowed = uri.scheme.equals("https", ignoreCase = true) && (
                        host == "www.youtube.com" ||
                            host == "youtube.com" ||
                            host == "www.youtube-nocookie.com" ||
                            host == "youtu.be"
                        )
                    return !isAllowed
                }
            }
        }
    }

    DisposableEffect(videoId) {
        val isValidVideoId = videoId.matches(Regex("^[A-Za-z0-9_-]{6,20}$"))
        if (isValidVideoId) {
            val embedUrl = "https://www.youtube.com/embed/$videoId?autoplay=1&playsinline=1&rel=0"
            webView.loadUrl(embedUrl, mapOf("Referer" to "https://anilist.co/"))
        }
        onDispose {
            webView.stopLoading()
            webView.destroy()
        }
    }

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            factory = { webView },
            modifier = Modifier.fillMaxSize(),
        )

        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 8.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                onClick = onClose,
                shape = CircleShape,
                color = Color(0xCC12141B),
                border = BorderStroke(1.dp, DetailButtonBorder),
                modifier = Modifier.size(32.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.Close,
                        contentDescription = "Close trailer",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

private fun formatTrackDuration(durationMs: Long?): String? = formatThemeDuration(durationMs)

private fun formatCountdownLabel(airingAtEpochSec: Long?): String {
    if (airingAtEpochSec == null) return "Soon"
    val nowSec = System.currentTimeMillis() / 1000L
    val diff = (airingAtEpochSec - nowSec).coerceAtLeast(0L)
    val days = diff / 86_400L
    val hours = (diff % 86_400L) / 3_600L
    val mins = (diff % 3_600L) / 60L
    return when {
        days > 0 -> "in ${days}d ${hours}h"
        hours > 0 -> "in ${hours}h ${mins}m"
        mins > 0 -> "in ${mins}m"
        else -> "Airing soon"
    }
}

@Composable
private fun ChristmasPresentBoxBackground(modifier: Modifier = Modifier) {
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Festive crimson gift-wrap gradient
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFFB91C1C), Color(0xFF7F1D1D), Color(0xFF450A0A)),
                ),
            )

            // Subtle diagonal gift-wrap stripes
            val stripeWidth = w * 0.04f
            var x = -h
            while (x < w + h) {
                drawLine(
                    color = Color.White.copy(alpha = 0.06f),
                    start = Offset(x, 0f),
                    end = Offset(x + h, h),
                    strokeWidth = stripeWidth,
                )
                x += w * 0.14f
            }

            // Gold ribbon cross
            val ribbonW = w * 0.12f
            val ribbonH = h * 0.17f
            val goldBrush = Brush.horizontalGradient(
                colors = listOf(Color(0xFFD97706), Color(0xFFFCD34D), Color(0xFFD97706)),
            )
            drawRect(
                brush = goldBrush,
                topLeft = Offset((w - ribbonW) / 2f, 0f),
                size = ComposeSize(ribbonW, h),
            )
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFD97706), Color(0xFFFCD34D), Color(0xFFD97706)),
                ),
                topLeft = Offset(0f, (h - ribbonH) / 2f),
                size = ComposeSize(w, ribbonH),
            )

            // Gold bow loops at the top-center
            val cx = w / 2f
            val cy = h * 0.24f
            val loopW = w * 0.14f
            val loopH = h * 0.18f
            drawOval(
                color = Color(0xFFFCD34D),
                topLeft = Offset(cx - loopW * 1.1f, cy - loopH / 2f),
                size = ComposeSize(loopW, loopH),
                style = Stroke(width = w * 0.028f),
            )
            drawOval(
                color = Color(0xFFFCD34D),
                topLeft = Offset(cx + loopW * 0.1f, cy - loopH / 2f),
                size = ComposeSize(loopW, loopH),
                style = Stroke(width = w * 0.028f),
            )
            drawCircle(
                color = Color(0xFFF59E0B),
                radius = w * 0.036f,
                center = Offset(cx, cy),
            )
        }
        // Soft scrim so white countdown text and pills stay crisp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.34f)),
        )
    }
}

@Composable
private fun KurosawDetailTabBar(
    selectedTab: DetailTab,
    episodeCount: Int,
    musicCount: Int,
    relationCount: Int,
    onSelectTab: (DetailTab) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            DetailTabHeaderItem(
                selected = selectedTab == DetailTab.EPISODES,
                icon = { tint ->
                    Icon(
                        imageVector = MaterialSymbols.AutoMirroredRounded.FormatListBulleted,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(17.dp),
                    )
                },
                label = stringResource(AMMR.strings.detail_tab_episodes),
                count = episodeCount.takeIf { it > 0 },
                onClick = { onSelectTab(DetailTab.EPISODES) },
            )
            DetailTabHeaderItem(
                selected = selectedTab == DetailTab.OVERVIEW,
                icon = { tint ->
                    Icon(
                        imageVector = MaterialSymbols.Rounded.Info,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(17.dp),
                    )
                },
                label = stringResource(AMMR.strings.detail_tab_details),
                count = null,
                onClick = { onSelectTab(DetailTab.OVERVIEW) },
            )
            DetailTabHeaderItem(
                selected = selectedTab == DetailTab.MUSIC,
                icon = { tint ->
                    Icon(
                        imageVector = MaterialSymbols.RoundedFilled.PlayArrow,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(17.dp),
                    )
                },
                label = "Music",
                count = musicCount.takeIf { it > 0 },
                onClick = { onSelectTab(DetailTab.MUSIC) },
            )
            DetailTabHeaderItem(
                selected = selectedTab == DetailTab.RELATIONS,
                icon = { tint ->
                    Icon(
                        imageVector = MaterialSymbols.RoundedFilled.Layers,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(17.dp),
                    )
                },
                label = "Related",
                count = relationCount.takeIf { it > 0 },
                onClick = { onSelectTab(DetailTab.RELATIONS) },
            )
        }
        HorizontalDivider(color = DetailDividerColor)
    }
}

@Composable
internal fun DetailTabHeaderItem(
    selected: Boolean,
    icon: @Composable (Color) -> Unit,
    label: String,
    count: Int?,
    onClick: () -> Unit,
) {
    val contentTint = if (selected) Color.White else HomeTextSecondary
    Column(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(bottom = 10.dp),
        ) {
            icon(contentTint)
            Text(
                text = label,
                color = contentTint,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            )
            if (count != null) {
                Text(
                    text = count.toString(),
                    color = Color(0xFF7D818E),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Box(
            modifier = Modifier
                .height(2.dp)
                .width(if (count != null) 94.dp else 72.dp)
                .background(if (selected) Color.White else Color.Transparent),
        )
    }
}

@Composable
internal fun EpisodesFilterControlsRow(
    sortNewestFirst: Boolean,
    isGridMode: Boolean,
    episodeCount: Int,
    isMovie: Boolean,
    arcs: List<AnimeArc> = emptyList(),
    selectedArcIndex: Int? = null,
    onSelectArc: (Int?) -> Unit = {},
    onToggleSort: () -> Unit,
    onToggleGridMode: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = Color(0xFF282A30),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clickable(onClick = onToggleSort)
                        .padding(start = 12.dp, top = 7.dp, end = 10.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_detail_sort),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                    AnimatedContent(
                        targetState = sortNewestFirst,
                        transitionSpec = {
                            (
                                fadeIn(animationSpec = tween(220)) togetherWith
                                    fadeOut(animationSpec = tween(180))
                                ).using(
                                SizeTransform(clip = false) { _, _ ->
                                    tween(durationMillis = 220, easing = FastOutSlowInEasing)
                                },
                            )
                        },
                        label = "episodeSortLabel",
                    ) { newest ->
                        Text(
                            text = if (newest) "Newest" else "Oldest",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(Color.White.copy(alpha = 0.14f)),
                )

                Box(
                    modifier = Modifier
                        .clickable(onClick = onToggleGridMode)
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = isGridMode,
                        transitionSpec = {
                            (
                                fadeIn(
                                    tween(180),
                                ) + scaleIn(initialScale = 0.82f, animationSpec = tween(180))
                                ) togetherWith
                                (fadeOut(tween(150)) + scaleOut(targetScale = 0.82f, animationSpec = tween(150)))
                        },
                        label = "episodeViewModeIcon",
                    ) { grid ->
                        if (grid) {
                            EpisodeGridToggleIcon(
                                tint = Color.White,
                                modifier = Modifier.size(14.dp),
                            )
                        } else {
                            EpisodeListBarsIcon(
                                tint = Color.White,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }

        Surface(
            shape = CircleShape,
            color = Color(0xFF171820),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        ) {
            val countLabel = if (isMovie && episodeCount == 1) {
                "1 Movie"
            } else if (episodeCount == 1) {
                "1 Episode"
            } else {
                "$episodeCount Episodes"
            }
            Text(
                text = countLabel,
                color = Color(0xFFB3B7C3),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }

        if (arcs.isNotEmpty()) {
            ArcFilterDropdownPill(
                arcs = arcs,
                selectedArcIndex = selectedArcIndex,
                onSelectArc = onSelectArc,
            )
        }
    }
}

@Composable
private fun ArcFilterDropdownPill(
    arcs: List<AnimeArc>,
    selectedArcIndex: Int?,
    onSelectArc: (Int?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedArc = selectedArcIndex?.let { arcs.getOrNull(it) }
    val buttonLabel = selectedArc?.name ?: "All arcs"

    Box {
        Surface(
            shape = CircleShape,
            color = Color(0xFF3E3F42),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
            modifier = Modifier
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    expanded = !expanded
                },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(start = 12.dp, top = 7.dp, end = 10.dp, bottom = 7.dp),
            ) {
                ArcBookIcon(
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = buttonLabel,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 150.dp),
                )
                Icon(
                    imageVector = if (expanded) {
                        MaterialSymbols.Rounded.KeyboardArrowUp
                    } else {
                        MaterialSymbols.Rounded.KeyboardArrowDown
                    },
                    contentDescription = null,
                    tint = Color(0xFFE0E2E8),
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            offset = DpOffset(0.dp, 6.dp),
            containerColor = Color(0xFF14151A),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            modifier = Modifier
                .widthIn(min = 220.dp, max = 300.dp)
                .heightIn(max = 360.dp),
        ) {
            val allSelected = selectedArcIndex == null
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 1.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (allSelected) Color(0xFF282A33) else Color.Transparent)
                    .clickable {
                        expanded = false
                        if (!allSelected) onSelectArc(null)
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "All arcs",
                    color = if (allSelected) Color.White else Color(0xFFA0A4B0),
                    fontSize = 14.sp,
                    fontWeight = if (allSelected) FontWeight.SemiBold else FontWeight.Medium,
                )
                if (allSelected) {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            arcs.forEachIndexed { idx, arc ->
                val isSelected = selectedArcIndex == idx
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) Color(0xFF282A33) else Color.Transparent)
                        .clickable {
                            expanded = false
                            if (!isSelected) onSelectArc(idx)
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${arc.name} · ${arc.rangeLabel}",
                        color = if (isSelected) Color.White else Color(0xFFA0A4B0),
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = MaterialSymbols.Rounded.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArcBookIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = size.minDimension * 0.12f)
        val w = size.width
        val h = size.height
        val padX = w * 0.08f
        val top = h * 0.18f
        val bottom = h * 0.82f
        val midX = w / 2f
        drawRoundRect(
            color = tint,
            topLeft = Offset(padX, top),
            size = androidx.compose.ui.geometry.Size(w - padX * 2f, bottom - top),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.10f, w * 0.10f),
            style = stroke,
        )
        drawLine(
            color = tint,
            start = Offset(midX, top),
            end = Offset(midX, bottom + h * 0.04f),
            strokeWidth = stroke.width,
        )
    }
}

@Composable
private fun EpisodeGridToggleIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val gap = size.minDimension * 0.12f
        val cell = (size.minDimension - gap * 2f) / 3f
        val radius = androidx.compose.ui.geometry.CornerRadius(cell * 0.25f, cell * 0.25f)
        for (row in 0 until 3) {
            for (col in 0 until 3) {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(col * (cell + gap), row * (cell + gap)),
                    size = androidx.compose.ui.geometry.Size(cell, cell),
                    cornerRadius = radius,
                )
            }
        }
    }
}

@Composable
private fun EpisodeListBarsIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val barHeight = size.minDimension * 0.16f
        val gap = (size.minDimension - barHeight * 3f) / 2f
        val radius = androidx.compose.ui.geometry.CornerRadius(barHeight * 0.5f, barHeight * 0.5f)
        for (row in 0 until 3) {
            drawRoundRect(
                color = tint,
                topLeft = Offset(0f, row * (barHeight + gap)),
                size = androidx.compose.ui.geometry.Size(size.width, barHeight),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
private fun KurosawEpisodeGridRow(
    episodes: List<DetailEpisodeUi>,
    columnCount: Int,
    selectedEpisodeNumber: Int,
    streamingEpisodeNumber: Int?,
    onEpisodeVisible: (Int) -> Unit,
    onClickEpisode: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (col in 0 until columnCount) {
            val ep = episodes.getOrNull(col)
            if (ep != null) {
                LaunchedEffect(ep.number) {
                    onEpisodeVisible(ep.number)
                }
                val isSelected = ep.number == selectedEpisodeNumber
                val isStreaming = streamingEpisodeNumber == ep.number
                val anyStreaming = streamingEpisodeNumber != null
                Surface(
                    onClick = { if (!ep.isUnreleased && !anyStreaming) onClickEpisode(ep.number) },
                    enabled = !ep.isUnreleased && !anyStreaming,
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        isSelected -> Color(0xFF42454E)
                        ep.isUnreleased -> Color(0xFF1D1F25)
                        else -> Color(0xFF33353B)
                    },
                    border = when {
                        isSelected -> BorderStroke(1.2.dp, Color.White.copy(alpha = 0.7f))
                        ep.isFiller -> BorderStroke(1.2.dp, Color(0xFFFFD635))
                        else -> null
                    },
                    modifier = Modifier
                        .weight(1f)
                        .aspectRatio(1.08f),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isStreaming) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                        } else {
                            Text(
                                text = ep.number.toString(),
                                color = if (ep.isUnreleased) Color(0xFF7B8090) else Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MusicSeasonFilterRow(
    seasonNumbers: List<Int>,
    selectedSeasonNumber: Int?,
    onSelectSeason: (Int?) -> Unit,
) {
    val options: List<Int?> = remember(seasonNumbers) { listOf(null) + seasonNumbers }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(
            items = options,
            key = { seasonNum -> "music_filter_${seasonNum ?: "all"}" },
        ) { seasonNum ->
            val selected = seasonNum == selectedSeasonNumber
            val label = if (seasonNum == null) "All Seasons" else "Season $seasonNum"
            Surface(
                onClick = { onSelectSeason(seasonNum) },
                shape = CircleShape,
                color = if (selected) Color.White else KurosawSurfaceBg,
                border = BorderStroke(1.dp, if (selected) Color.White else DetailButtonBorder),
            ) {
                Text(
                    text = label,
                    color = if (selected) HomeBackground else Color.White,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }
    }
}

@Composable
private fun KurosawMusicRowCard(
    trackNumber: Int,
    song: AnimeThemeSong,
    fallbackArtworkUrl: String?,
    showSeasonTag: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit,
) {
    val coverUrl = song.artworkUrl ?: fallbackArtworkUrl
    val durationLabel = remember(song.durationMs) { formatTrackDuration(song.durationMs) }
    val rowBg = if (isPlaying) Color(0xFF1A1E29) else Color.Transparent

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = rowBg,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier.width(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    isLoading -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = Color.White,
                            strokeWidth = 2.dp,
                        )
                    }
                    isPlaying -> {
                        Icon(
                            imageVector = MaterialSymbols.RoundedFilled.PlayArrow,
                            contentDescription = "Playing",
                            tint = Color(0xFF1ED760),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    else -> {
                        Text(
                            text = trackNumber.toString(),
                            color = HomeTextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF191C24))
                    .border(
                        width = 0.5.dp,
                        color = Color.White.copy(alpha = 0.10f),
                        shape = RoundedCornerShape(6.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (!coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = coverUrl,
                        contentDescription = song.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.MusicNote,
                        contentDescription = null,
                        tint = HomeTextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    color = if (isPlaying) Color(0xFF1ED760) else Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subArtist = song.artist ?: song.albumName ?: song.label
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subArtist,
                    color = HomeTextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.Center,
            ) {
                if (durationLabel != null) {
                    Text(
                        text = durationLabel,
                        color = HomeTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                val rightTag = listOfNotNull(
                    song.seasonNumber?.takeIf { showSeasonTag }?.let { "S$it" },
                    song.label,
                    song.episodeRange,
                ).joinToString(" · ")
                Text(
                    text = rightTag,
                    color = Color(0xFF888D9C),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 110.dp),
                )
            }
        }
    }
}

@Composable
private fun KurosawOverviewSection(
    anime: HomeAnilistAnime,
    airedEpisodes: Int,
    totalEpisodes: Int?,
    detail: AnilistMediaDetail?,
    isWide: Boolean,
) {
    val airedText = remember(anime, detail) { buildAiredDateString(anime, detail) }
    val seasonText = remember(anime) { buildSeasonString(anime) }
    val rows = remember(anime, airedEpisodes, totalEpisodes, detail, airedText, seasonText) {
        val isOngoing = anime.status == "RELEASING" || anime.status == "NOT_YET_RELEASED"
        listOfNotNull(
            "Type" to formatMediaType(anime.format),
            if (isOngoing || (totalEpisodes != null && totalEpisodes != airedEpisodes)) {
                "Released" to "$airedEpisodes Episodes"
            } else {
                null
            },
            totalEpisodes?.let { "Total Episodes" to it.toString() },
            anime.genres.takeIf { it.isNotEmpty() }?.let { "Genres" to it.joinToString(", ") },
            airedText?.let { "Aired" to it },
            anime.status?.let { "Status" to formatMediaStatus(it) },
            seasonText?.let { "Season" to it },
            anime.studio?.let { "Studios" to it },
        )
    }

    if (isWide) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            DetailsColumnBlock(rows = rows, modifier = Modifier.weight(0.38f))
            DescriptionBlock(description = anime.description, modifier = Modifier.weight(0.62f))
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            DetailsColumnBlock(rows = rows, modifier = Modifier.fillMaxWidth())
            DescriptionBlock(description = anime.description, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun DetailsColumnBlock(
    rows: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(AMMR.strings.detail_tab_details),
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEach { (label, value) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = label,
                        color = HomeTextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.width(88.dp),
                    )
                    Text(
                        text = value,
                        color = Color.White,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
internal fun DescriptionBlock(
    description: String,
    modifier: Modifier = Modifier,
) {
    val cleanText = remember(description) {
        description
            .replace(Regex("<[^>]*>"), " ")
            .replace(Regex("[ \\t]+"), " ")
            .trim()
            .ifBlank { "No description available." }
    }
    Column(modifier = modifier) {
        Text(
            text = stringResource(AMMR.strings.detail_description),
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = cleanText,
            color = Color(0xFFD2D6E0),
            fontSize = 13.sp,
            lineHeight = 20.sp,
        )
    }
}

@Composable
private fun KurosawSeasonsSelectorRow(
    seasons: List<AnilistSeasonEntry>,
    selectedSeasonIndex: Int,
    onSelectSeason: (Int) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(
            items = seasons.indices.toList(),
            key = { idx -> "season_chip_$idx" },
        ) { index ->
            val season = seasons[index]
            val selected = index == selectedSeasonIndex
            Surface(
                onClick = { onSelectSeason(index) },
                shape = DetailButtonShape,
                color = if (selected) Color.White else KurosawSurfaceBg,
                border = BorderStroke(1.dp, if (selected) Color.White else DetailButtonBorder),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    val seasonChipLabel = if (season.partLabel != null) {
                        "Season ${season.seasonNumber} · ${season.partLabel}"
                    } else {
                        "Season ${season.seasonNumber}"
                    }
                    Text(
                        text = seasonChipLabel,
                        color = if (selected) HomeBackground else Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val seasonSubLabel = when {
                        season.anime.status == "RELEASING" || season.anime.status == "NOT_YET_RELEASED" -> {
                            val total = season.totalEpisodes
                            if (total != null && total != season.episodeCount) {
                                "${season.episodeCount} / $total Released"
                            } else {
                                "${season.episodeCount} Released"
                            }
                        }
                        season.episodeCount == 1 -> "1 Episode"
                        else -> "${season.episodeCount} Episodes"
                    }
                    Text(
                        text = seasonSubLabel,
                        color = if (selected) HomeBackground.copy(alpha = 0.72f) else HomeTextSecondary,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun KurosawEpisodeSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    Surface(
        shape = DetailButtonShape,
        color = KurosawSurfaceBg,
        border = BorderStroke(1.dp, DetailButtonBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = MaterialSymbols.Rounded.Search,
                contentDescription = null,
                tint = HomeTextSecondary,
                modifier = Modifier.size(18.dp),
            )
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search episodes...",
                        color = HomeTextSecondary,
                        fontSize = 13.sp,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = Color.White,
                        fontSize = 13.sp,
                    ),
                    cursorBrush = SolidColor(Color.White),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Close,
                    contentDescription = "Clear search",
                    tint = HomeTextSecondary,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { onQueryChange("") },
                )
            }
        }
    }
}

@Composable
private fun KurosawEpisodeRowCard(
    episode: DetailEpisodeUi,
    anime: HomeAnilistAnime,
    seasonNumber: Int,
    isSelected: Boolean,
    isStreaming: Boolean,
    anyStreaming: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val thumbRequest = remember(episode.thumbnail, context) {
        ImageRequest.Builder(context)
            .data(episode.thumbnail)
            .memoryCacheKey(episode.thumbnail)
            .diskCacheKey(episode.thumbnail)
            .allowHardware(true)
            .crossfade(false)
            .build()
    }
    val displayTitle = remember(episode, anime.format) {
        if (anime.format == "MOVIE" && episode.title.equals("Episode 1", ignoreCase = true)) {
            "Movie 1"
        } else if (episode.title.equals("Episode ${episode.number}", ignoreCase = true)) {
            episode.title
        } else {
            "${episode.number}. ${episode.title}"
        }
    }
    val subMeta = remember(episode.airDateText, anime.year, anime.studio, seasonNumber, episode.number, anime.format) {
        val dateLabel = episode.airDateText ?: anime.year?.toString()
        if (anime.format == "MOVIE") {
            listOfNotNull(anime.studio, dateLabel).joinToString(" · ")
        } else {
            listOfNotNull("S$seasonNumber · Ep ${episode.number}", dateLabel).joinToString(" · ")
        }
    }

    if (episode.isUnreleased) {
        val isChristmasSeason = remember {
            Calendar.getInstance().get(Calendar.MONTH) == Calendar.DECEMBER
        }
        val countdownLabel = remember(episode.airingAtEpochSec) {
            formatCountdownLabel(episode.airingAtEpochSec)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 7.dp)
                .clip(RoundedCornerShape(10.dp))
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(148.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF191C24)),
                contentAlignment = Alignment.Center,
            ) {
                if (isChristmasSeason) {
                    ChristmasPresentBoxBackground(modifier = Modifier.fillMaxSize())
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color(0xFF282B36), Color(0xFF15171E)),
                                ),
                            ),
                    )
                }

                // Center countdown text
                Text(
                    text = countdownLabel,
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )

                // Bottom-left Unreleased badge
                Surface(
                    shape = CircleShape,
                    color = Color(0xBA0C0D11),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp),
                ) {
                    Text(
                        text = "Unreleased",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(83.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Episode ${episode.number}",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                episode.airDateText?.let { airText ->
                    Text(
                        text = airText,
                        color = Color(0xFF9EA2AE),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 7.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = !anyStreaming, onClick = onClick)
            .background(if (isSelected) Color(0xFF171922) else Color.Transparent)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(148.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF12141B)),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = thumbRequest,
                contentDescription = episode.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            // Top-left flush FILLER corner badge matching rgb(255, 214, 53)
            if (episode.isFiller) {
                Surface(
                    shape = RoundedCornerShape(bottomEnd = 6.dp),
                    color = Color(0xFFFFD635),
                    modifier = Modifier.align(Alignment.TopStart),
                ) {
                    Text(
                        text = "FILLER",
                        color = Color(0xFF141100),
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }

            // Bottom-right duration badge
            episode.durationText?.let { dur ->
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = Color(0xCC0C0D11),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp),
                ) {
                    Text(
                        text = dur,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
            }

            if (isStreaming) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.68f),
                    modifier = Modifier.size(32.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                    }
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayTitle,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val epDesc = episode.description?.takeIf { it.isNotBlank() }
                ?: anime.description.replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim()
            if (epDesc.isNotBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = epDesc,
                    color = Color(0xFF9EA2AE),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (subMeta.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subMeta,
                    color = Color(0xFF7B7F8C),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun formatShortMediaType(format: String): String = when (format) {
    "TV" -> "TV"
    "TV_SHORT" -> "TV Short"
    "MOVIE" -> "Movie"
    "SPECIAL" -> "Special"
    "OVA" -> "OVA"
    "ONA" -> "ONA"
    "MUSIC" -> "Music"
    else -> format
}

@Composable
private fun KurosawRelationTile(
    entry: AnilistRelationEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = remember(entry.relationType) {
        entry.relationType
            .lowercase()
            .replace('_', ' ')
            .replaceFirstChar { it.uppercase() }
    }

    KurosawPosterCard(
        anime = entry.anime,
        onClick = onClick,
        modifier = modifier,
        topEndOverlay = {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = Color(0xCC0C0D11),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
            ) {
                Text(
                    text = label,
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        },
    )
}

private fun formatMediaType(format: String?): String = when (format) {
    "TV" -> "TV Show"
    "TV_SHORT" -> "TV Short"
    "MOVIE" -> "Movie"
    "SPECIAL" -> "Special"
    "OVA" -> "OVA"
    "ONA" -> "ONA"
    "MUSIC" -> "Music"
    else -> format ?: "Anime"
}

private fun formatMediaStatus(status: String): String = when (status) {
    "FINISHED" -> "Finished Airing"
    "RELEASING" -> "Currently Airing"
    "NOT_YET_RELEASED" -> "Not Yet Aired"
    "CANCELLED" -> "Cancelled"
    "HIATUS" -> "On Hiatus"
    else -> status
}

private fun buildSeasonString(anime: HomeAnilistAnime): String? {
    val season = anime.season?.lowercase()?.replaceFirstChar { it.uppercase() }
    val year = anime.year?.toString()
    return listOfNotNull(season, year).joinToString(" ").takeIf { it.isNotBlank() }
}

private fun buildAiredDateString(
    anime: HomeAnilistAnime,
    detail: AnilistMediaDetail?,
): String? {
    val start = formatFuzzyDate(anime.year, anime.startMonth, anime.startDay) ?: return null
    val end = formatFuzzyDate(detail?.endYear, detail?.endMonth, detail?.endDay)
    return if (end != null && end != start) "$start to $end" else start
}

private fun formatFuzzyDate(year: Int?, month: Int?, day: Int?): String? {
    if (year == null) return null
    val monthNames = arrayOf(
        "Jan",
        "Feb",
        "Mar",
        "Apr",
        "May",
        "Jun",
        "Jul",
        "Aug",
        "Sep",
        "Oct",
        "Nov",
        "Dec",
    )
    val monthLabel = month?.takeIf { it in 1..12 }?.let { monthNames[it - 1] }
    return when {
        monthLabel != null && day != null -> "$monthLabel $day, $year"
        monthLabel != null -> "$monthLabel $year"
        else -> year.toString()
    }
}
