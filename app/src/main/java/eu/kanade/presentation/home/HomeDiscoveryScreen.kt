package eu.kanade.presentation.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import eu.kanade.presentation.util.clickableWithDetailOrigin
import eu.kanade.tachiyomi.data.coil.HomeImageRequests
import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import eu.kanade.tachiyomi.data.track.anilist.HomeTopGenre
import eu.kanade.tachiyomi.data.track.anilist.HomeTopPeriod
import eu.kanade.tachiyomi.ui.home.ContinueWatchingItem
import eu.kanade.tachiyomi.ui.home.ExtensionSearchItem
import eu.kanade.tachiyomi.ui.home.ExtensionSearchSourceOption
import eu.kanade.tachiyomi.ui.home.HomeUiState
import eu.kanade.tachiyomi.ui.home.SourceStreamMatch
import eu.kanade.tachiyomi.util.system.isLikelyNoInternetError
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Check
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import mihon.icons.materialsymbols.rounded.KeyboardArrowUp
import mihon.icons.materialsymbols.rounded.Refresh
import mihon.icons.materialsymbols.rounded.Search
import mihon.icons.materialsymbols.roundedfilled.Star
import tachiyomi.i18n.animiru.AMMR
import tachiyomi.presentation.core.components.material.PullRefresh
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.theme.SfProFontFamily
import java.util.Locale

private val KurosawCardBg = Color(0xFF17181E)

@Composable
fun HomeDiscoveryScreen(
    state: HomeUiState,
    snackbarHostState: SnackbarHostState,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onToggleInstalledSourcesSearch: (Boolean) -> Unit,
    onSelectInstalledSearchSource: (Long?) -> Unit,
    onClickExtensionSearchResult: (ExtensionSearchItem) -> Unit,
    onRefresh: () -> Unit,
    onWatchNow: (HomeAnilistAnime) -> Unit,
    onOpenDetail: (HomeAnilistAnime) -> Unit,
    onContinueWatchingClick: (ContinueWatchingItem) -> Unit,
    onDismissContinueWatching: (ContinueWatchingItem) -> Unit,
    onSelectTopAnimePeriod: (HomeTopPeriod) -> Unit,
    onSelectTopMoviePeriod: (HomeTopPeriod) -> Unit,
    onSelectTopGenre: (HomeTopGenre) -> Unit,
    onShowMorePopular: () -> Unit,
    onStreamMatch: (SourceStreamMatch) -> Unit,
    onOpenMatchEpisodes: (SourceStreamMatch) -> Unit,
    onDismissStreamSheet: () -> Unit,
    onInstallExtensions: () -> Unit,
    onSearchAllSources: (String) -> Unit,
) {
    Scaffold(
        containerColor = HomeBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = 92.dp),
            )
        },
    ) { _ ->
        PullRefresh(
            refreshing = state.isRefreshing,
            onRefresh = onRefresh,
            enabled = !state.isLoadingFeed && !state.isSearchVisible,
            modifier = Modifier
                .fillMaxSize()
                .background(HomeBackground),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(HomeBackground),
            ) {
                val gridColumns = when {
                    maxWidth >= 720.dp -> 6
                    maxWidth >= 520.dp -> 4
                    else -> 3
                }
                val isWide = maxWidth >= 600.dp

                if (state.isSearchVisible) {
                    HomeSearchOverlayContent(
                        state = state,
                        gridColumns = gridColumns,
                        onQueryChange = onSearchQueryChange,
                        onSubmit = onSearchSubmit,
                        onClose = onCloseSearch,
                        onClickAnime = onOpenDetail,
                        onToggleInstalledSources = onToggleInstalledSourcesSearch,
                        onSelectInstalledSource = onSelectInstalledSearchSource,
                        onClickExtensionResult = onClickExtensionSearchResult,
                    )
                } else {
                    KurosawHomeFeedContent(
                        state = state,
                        gridColumns = gridColumns,
                        isWide = isWide,
                        onOpenSearch = onOpenSearch,
                        onRetry = onRefresh,
                        onWatchNow = onWatchNow,
                        onOpenDetail = onOpenDetail,
                        onContinueWatchingClick = onContinueWatchingClick,
                        onDismissContinueWatching = onDismissContinueWatching,
                        onSelectTopAnimePeriod = onSelectTopAnimePeriod,
                        onSelectTopMoviePeriod = onSelectTopMoviePeriod,
                        onSelectTopGenre = onSelectTopGenre,
                        onShowMorePopular = onShowMorePopular,
                    )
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KurosawHomeFeedContent(
    state: HomeUiState,
    gridColumns: Int,
    isWide: Boolean,
    onOpenSearch: () -> Unit,
    onRetry: () -> Unit,
    onWatchNow: (HomeAnilistAnime) -> Unit,
    onOpenDetail: (HomeAnilistAnime) -> Unit,
    onContinueWatchingClick: (ContinueWatchingItem) -> Unit,
    onDismissContinueWatching: (ContinueWatchingItem) -> Unit,
    onSelectTopAnimePeriod: (HomeTopPeriod) -> Unit,
    onSelectTopMoviePeriod: (HomeTopPeriod) -> Unit,
    onSelectTopGenre: (HomeTopGenre) -> Unit,
    onShowMorePopular: () -> Unit,
) {
    val heroSlides = remember(state.feed.trending, state.feed.popular) {
        (state.feed.trending + state.feed.popular).distinctBy { it.id }.take(8)
    }

    val specialForYouItems = remember(state.feed.specialForYou) {
        state.feed.specialForYou
    }

    val trendingItems = state.feed.trending

    val popularRows = remember(state.feed.popular, gridColumns) {
        state.feed.popular.chunked(gridColumns)
    }

    val listState = rememberLazyListState(
        prefetchStrategy = remember { LazyListPrefetchStrategy(nestedPrefetchItemCount = 4) },
    )
    val continueWatchingRowState = rememberLazyListState()
    val specialRowState = rememberLazyListState()
    val topAnimeRowState = rememberLazyListState()
    val topMovieRowState = rememberLazyListState()
    val topGenreRowState = rememberLazyListState()
    val trendingRowState = rememberLazyListState()
    val isHeroVisible by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }

    // Seamlessly load more Most Popular anime as the user scrolls near the bottom
    LaunchedEffect(listState, state.feed.popularHasNextPage, state.isLoadingMorePopular) {
        if (!state.feed.popularHasNextPage || state.isLoadingMorePopular) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisible >= totalItems - 4
        }.collect { nearBottom ->
            if (nearBottom && state.feed.popularHasNextPage && !state.isLoadingMorePopular) {
                onShowMorePopular()
            }
        }
    }

    if (state.isLoadingFeed && state.feed.trending.isEmpty() && state.feed.popular.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(HomeBackground),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
        }
        return
    }

    val isOnlineCatalogEmptyWithError =
        state.feedError != null && state.feed.trending.isEmpty() && state.feed.popular.isEmpty()

    if (isOnlineCatalogEmptyWithError && state.continueWatching.isEmpty()) {
        val context = LocalContext.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(HomeBackground)
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (isLikelyNoInternetError(context, state.feedError)) {
                NoInternetPlaceholder(onRetry = onRetry)
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = state.feedError.orEmpty(),
                        color = HomeTextSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = onRetry,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = HomeBackground,
                        ),
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "Retry", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        return
    }

    val context = LocalContext.current
    val isOfflineFeed = isOnlineCatalogEmptyWithError && isLikelyNoInternetError(context, state.feedError)

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(HomeBackground),
            contentPadding = PaddingValues(bottom = 112.dp),
        ) {
            if (heroSlides.isNotEmpty()) {
                item(key = "apple_tv_hero", contentType = "hero_carousel") {
                    AppleTvHeroCarousel(
                        slides = heroSlides,
                        heroLogos = state.heroLogos,
                        heroPosters = state.heroPosters,
                        heroPosterResolvedIds = state.heroPosterResolvedIds,
                        heroBackdrops = state.heroBackdrops,
                        isWide = isWide,
                        isAutoScrollActive = isHeroVisible,
                        scrollOffsetProvider = {
                            if (listState.firstVisibleItemIndex == 0) {
                                listState.firstVisibleItemScrollOffset.toFloat()
                            } else {
                                10_000f
                            }
                        },
                        onOpenDetail = onOpenDetail,
                    )
                }
            } else {
                item(key = "kurosaw_top_spacer", contentType = "spacer") {
                    Spacer(
                        modifier = Modifier
                            .statusBarsPadding()
                            .height(52.dp),
                    )
                }
            }

            if (state.continueWatching.isNotEmpty()) {
                item(key = "section_continue_watching", contentType = "continue_watching_section") {
                    Spacer(modifier = Modifier.height(if (heroSlides.isNotEmpty()) 18.dp else 12.dp))
                    KurosawSectionTitle(stringResource(AMMR.strings.home_continue_watching))
                    Spacer(modifier = Modifier.height(12.dp))
                    ContinueWatchingRow(
                        items = state.continueWatching,
                        rowState = continueWatchingRowState,
                        onClickItem = onContinueWatchingClick,
                        onDismissItem = onDismissContinueWatching,
                    )
                }
            }

            if (isOnlineCatalogEmptyWithError) {
                item(key = "home_offline_catalog_placeholder", contentType = "offline_placeholder") {
                    Spacer(modifier = Modifier.height(20.dp))
                    if (isOfflineFeed) {
                        NoInternetPlaceholder(onRetry = onRetry)
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = state.feedError.orEmpty(),
                                color = HomeTextSecondary,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(
                                onClick = onRetry,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = HomeBackground,
                                ),
                            ) {
                                Icon(
                                    imageVector = MaterialSymbols.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = "Retry", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            if (specialForYouItems.isNotEmpty()) {
                item(key = "section_special_for_you", contentType = "poster_section") {
                    val topGap = when {
                        state.continueWatching.isNotEmpty() -> 24.dp
                        heroSlides.isNotEmpty() -> 14.dp
                        else -> 12.dp
                    }
                    Spacer(modifier = Modifier.height(topGap))
                    KurosawSectionTitle(stringResource(AMMR.strings.home_special_for_you))
                    Spacer(modifier = Modifier.height(12.dp))
                    KurosawPosterRow(
                        items = specialForYouItems,
                        rowState = specialRowState,
                        onClickItem = onOpenDetail,
                    )
                }
            }

            if (state.topAnimes.isNotEmpty() || state.isLoadingTopAnimes) {
                item(key = "section_top_animes", contentType = "poster_section") {
                    Spacer(modifier = Modifier.height(26.dp))
                    HomeDropdownSectionHeader(
                        selected = state.topAnimePeriod,
                        options = HomeTopPeriod.entries,
                        labelOf = { it.label },
                        suffix = "Animes",
                        isLoading = state.isLoadingTopAnimes,
                        onSelect = onSelectTopAnimePeriod,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    if (state.topAnimes.isNotEmpty()) {
                        KurosawPosterRow(
                            items = state.topAnimes,
                            rowState = topAnimeRowState,
                            onClickItem = onOpenDetail,
                        )
                    }
                }
            }

            if (state.topMovies.isNotEmpty() || state.isLoadingTopMovies) {
                item(key = "section_top_movies", contentType = "poster_section") {
                    Spacer(modifier = Modifier.height(26.dp))
                    HomeDropdownSectionHeader(
                        selected = state.topMoviePeriod,
                        options = HomeTopPeriod.entries,
                        labelOf = { it.label },
                        suffix = "Movies",
                        isLoading = state.isLoadingTopMovies,
                        onSelect = onSelectTopMoviePeriod,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    if (state.topMovies.isNotEmpty()) {
                        KurosawPosterRow(
                            items = state.topMovies,
                            rowState = topMovieRowState,
                            onClickItem = onOpenDetail,
                        )
                    }
                }
            }

            if (state.topGenreAnimes.isNotEmpty() || state.isLoadingTopGenre) {
                item(key = "section_top_genre_animes", contentType = "genre_section") {
                    Spacer(modifier = Modifier.height(26.dp))
                    HomeDropdownSectionHeader(
                        selected = state.topGenre,
                        options = HomeTopGenre.entries,
                        labelOf = { it.label },
                        suffix = "Animes",
                        isLoading = state.isLoadingTopGenre,
                        onSelect = onSelectTopGenre,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    if (state.topGenreAnimes.isNotEmpty()) {
                        KurosawPosterRow(
                            items = state.topGenreAnimes,
                            rowState = topGenreRowState,
                            onClickItem = onOpenDetail,
                        )
                    }
                }
            }

            if (trendingItems.isNotEmpty()) {
                item(key = "section_trending_now", contentType = "poster_section") {
                    Spacer(modifier = Modifier.height(26.dp))
                    KurosawSectionTitle(stringResource(AMMR.strings.home_trending_now))
                    Spacer(modifier = Modifier.height(12.dp))
                    KurosawPosterRow(
                        items = trendingItems,
                        rowState = trendingRowState,
                        onClickItem = onOpenDetail,
                    )
                }
            }

            if (state.feed.popular.isNotEmpty()) {
                item(key = "section_most_popular_header", contentType = "section_header") {
                    Spacer(modifier = Modifier.height(26.dp))
                    KurosawSectionTitle(stringResource(AMMR.strings.home_most_popular))
                    Spacer(modifier = Modifier.height(12.dp))
                }

                items(
                    items = popularRows,
                    key = { row -> "popular_row_${row.firstOrNull()?.id ?: 0}" },
                    contentType = { "popular_row" },
                ) { rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (index in 0 until gridColumns) {
                            val anime = rowItems.getOrNull(index)
                            if (anime != null) {
                                val onCardClick = remember(anime.id, onOpenDetail) {
                                    { onOpenDetail(anime) }
                                }
                                KurosawPosterCard(
                                    anime = anime,
                                    onClick = onCardClick,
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

                if (state.isLoadingMorePopular) {
                    item(key = "popular_loading_more") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                        }
                    }
                }
            }
        }

        // Subtle floating search icon trigger (no top navigation bar)
        Surface(
            onClick = onOpenSearch,
            shape = CircleShape,
            color = Color(0xFF14161D).copy(alpha = 0.68f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 10.dp, end = 16.dp)
                .size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Search,
                    contentDescription = stringResource(AMMR.strings.home_search_placeholder),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun AppleTvHeroCarousel(
    slides: List<HomeAnilistAnime>,
    heroLogos: Map<Int, String>,
    heroPosters: Map<Int, String>,
    heroPosterResolvedIds: Set<Int>,
    heroBackdrops: Map<Int, String>,
    isWide: Boolean,
    isAutoScrollActive: Boolean,
    scrollOffsetProvider: () -> Float,
    onOpenDetail: (HomeAnilistAnime) -> Unit,
) {
    val heroHeight = if (isWide) 560.dp else 570.dp
    val pagerState = rememberPagerState(pageCount = { slides.size })
    val scope = rememberCoroutineScope()

    LaunchedEffect(slides.size, pagerState.isScrollInProgress, isAutoScrollActive) {
        if (slides.size <= 1 || pagerState.isScrollInProgress || !isAutoScrollActive) return@LaunchedEffect
        while (true) {
            delay(5_500L)
            val next = (pagerState.currentPage + 1) % slides.size
            pagerState.animateScrollToPage(next)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight)
            .clip(RectangleShape)
            .background(HomeBackground),
    ) {
        HorizontalPager(
            state = pagerState,
            key = { slides[it].id },
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val anime = slides[page]
            val onSlideClick = remember(anime.id, onOpenDetail) { { onOpenDetail(anime) } }
            AppleTvHeroSlide(
                anime = anime,
                logoUrl = heroLogos[anime.id],
                heroPosterUrl = heroPosters[anime.id],
                isPosterResolved = anime.id in heroPosterResolvedIds,
                heroBackdropUrl = heroBackdrops[anime.id],
                isWide = isWide,
                scrollOffsetProvider = scrollOffsetProvider,
                pageOffsetProvider = {
                    (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                },
                onClick = onSlideClick,
            )
        }

        if (slides.size > 1) {
            HeroPagerDots(
                pageCount = slides.size,
                currentPageFractionProvider = {
                    (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                        .coerceIn(0f, (slides.size - 1).coerceAtLeast(0).toFloat())
                },
                onSelectPage = { idx ->
                    scope.launch { pagerState.animateScrollToPage(idx) }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp),
            )
        }
    }
}

@Composable
private fun HeroPagerDots(
    pageCount: Int,
    currentPageFractionProvider: () -> Float,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (idx in 0 until pageCount) {
            Box(
                modifier = Modifier
                    .height(6.dp)
                    .layout { measurable, constraints ->
                        val fraction = currentPageFractionProvider()
                        val distance = kotlin.math.abs(fraction - idx).coerceIn(0f, 1f)
                        val progress = 1f - distance
                        val widthPx = androidx.compose.ui.util.lerp(
                            6.dp.toPx(),
                            22.dp.toPx(),
                            progress,
                        ).toInt().coerceAtLeast(1)
                        val placeable = measurable.measure(
                            constraints.copy(minWidth = widthPx, maxWidth = widthPx),
                        )
                        layout(placeable.width, placeable.height) {
                            placeable.placeRelative(0, 0)
                        }
                    }
                    .drawBehind {
                        val fraction = currentPageFractionProvider()
                        val distance = kotlin.math.abs(fraction - idx).coerceIn(0f, 1f)
                        val progress = 1f - distance
                        val dotAlpha = androidx.compose.ui.util.lerp(0.34f, 0.90f, progress)
                        drawRoundRect(
                            color = Color.White.copy(alpha = dotAlpha),
                            cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                        )
                    }
                    .clickable { onSelectPage(idx) },
            )
        }
    }
}

@Composable
private fun AppleTvHeroSlide(
    anime: HomeAnilistAnime,
    logoUrl: String?,
    heroPosterUrl: String?,
    isPosterResolved: Boolean,
    heroBackdropUrl: String?,
    isWide: Boolean,
    scrollOffsetProvider: () -> Float,
    pageOffsetProvider: () -> Float,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val fallbackCoverUrl = anime.coverImage ?: anime.bannerImage
    var committedUnderlayUrl by remember(anime.id) { mutableStateOf<String?>(null) }
    var primaryHeroFailed by remember(heroPosterUrl, anime.id) { mutableStateOf(false) }
    // Show only the final resolved main poster; keep dark background while resolving,
    // and only fall back to the AniList cover if no main poster exists or loading fails.
    val imageUrl = when {
        primaryHeroFailed -> committedUnderlayUrl ?: fallbackCoverUrl
        !heroPosterUrl.isNullOrBlank() -> heroPosterUrl
        isPosterResolved -> fallbackCoverUrl
        else -> null
    }
    val heroRequest = remember(imageUrl, isWide, context) {
        imageUrl?.let { HomeImageRequests.heroPoster(context, it, isWide = isWide) }
    }
    var logoReady by remember(logoUrl) { mutableStateOf(false) }
    var logoFailed by remember(logoUrl) { mutableStateOf(false) }

    val metaLine = remember(anime.genres, anime.year) {
        listOfNotNull(
            anime.genres.take(2).joinToString(" · ").takeIf { it.isNotBlank() },
            anime.year?.toString(),
        ).joinToString("  •  ")
    }
    val cleanDescription = remember(anime.description) {
        anime.description.replace('\n', ' ').trim()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RectangleShape)
            .clickableWithDetailOrigin(onClick = onClick),
    ) {
        val underlayUrl = committedUnderlayUrl
        val hasFallbackUnderlay = underlayUrl != null && imageUrl != underlayUrl
        if (hasFallbackUnderlay) {
            val fallbackRequest = remember(underlayUrl, isWide, context) {
                HomeImageRequests.heroPoster(context, underlayUrl, isWide = isWide)
            }
            SeamlessHeroArtwork(
                model = fallbackRequest,
                contentDescription = null,
                alignment = Alignment.TopCenter,
                blurRadius = 0.dp,
                topVignetteAlpha = 0.20f,
                fadeStartFraction = 0.34f,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val offset = scrollOffsetProvider().coerceAtLeast(0f)
                        val pageOffset = pageOffsetProvider()
                        translationY = offset * 0.45f
                        translationX = pageOffset * size.width * 0.25f
                    },
            )
        }
        if (heroRequest != null) {
            SeamlessHeroArtwork(
                model = heroRequest,
                contentDescription = anime.title,
                alignment = Alignment.TopCenter,
                blurRadius = 0.dp,
                topVignetteAlpha = 0.20f,
                fadeStartFraction = 0.34f,
                containerBackground = if (hasFallbackUnderlay) Color.Transparent else HomeBackground,
                onSuccess = {
                    if (imageUrl != null && imageUrl != committedUnderlayUrl) {
                        committedUnderlayUrl = imageUrl
                    }
                },
                onError = {
                    if (!primaryHeroFailed && imageUrl != fallbackCoverUrl) {
                        primaryHeroFailed = true
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val offset = scrollOffsetProvider().coerceAtLeast(0f)
                        val pageOffset = pageOffsetProvider()
                        translationY = offset * 0.45f
                        translationX = pageOffset * size.width * 0.25f
                    },
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .graphicsLayer {
                    val pageOffset = pageOffsetProvider()
                    translationX = -pageOffset * size.width * 0.30f
                }
                .padding(start = 24.dp, end = 24.dp, bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.BottomCenter,
            ) {
                if (logoUrl == null || !logoReady || logoFailed) {
                    Text(
                        text = anime.title.uppercase(),
                        color = Color.White,
                        fontSize = if (isWide) 28.sp else 23.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp,
                        lineHeight = if (isWide) 32.sp else 27.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (logoUrl != null && !logoFailed) {
                    val logoRequest = remember(logoUrl, context) {
                        HomeImageRequests.titleLogo(context, logoUrl)
                    }
                    AsyncImage(
                        model = logoRequest,
                        contentDescription = anime.title,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.BottomCenter,
                        onSuccess = { logoReady = true },
                        onError = { logoFailed = true },
                        modifier = Modifier
                            .widthIn(max = if (isWide) 300.dp else 250.dp)
                            .heightIn(min = 34.dp, max = if (isWide) 72.dp else 60.dp)
                            .alpha(if (logoReady) 1f else 0f),
                    )
                }
            }

            if (metaLine.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = metaLine,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (cleanDescription.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = cleanDescription,
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun KurosawSectionTitle(title: String) {
    Text(
        text = title,
        color = Color.White,
        fontSize = 21.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
private fun <T> HomeDropdownSectionHeader(
    selected: T,
    options: List<T>,
    labelOf: (T) -> String,
    suffix: String,
    isLoading: Boolean,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Top ",
            color = Color(0xFFE0E2E8),
            fontSize = 21.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.2).sp,
        )

        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        expanded = !expanded
                    }
                    .padding(horizontal = 1.dp, vertical = 2.dp),
            ) {
                Text(
                    text = labelOf(selected),
                    color = Color.White,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                    modifier = Modifier
                        .padding(bottom = 2.dp)
                        .drawBehind {
                            val stroke = 1.6.dp.toPx()
                            val y = size.height - stroke / 2f
                            drawLine(
                                color = Color.White,
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = stroke,
                            )
                        },
                )
                Spacer(modifier = Modifier.width(3.dp))
                Icon(
                    imageVector = if (expanded) {
                        MaterialSymbols.Rounded.KeyboardArrowUp
                    } else {
                        MaterialSymbols.Rounded.KeyboardArrowDown
                    },
                    contentDescription = null,
                    tint = Color(0xFF9EA2AE),
                    modifier = Modifier.size(18.dp),
                )
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                offset = DpOffset((-6).dp, 6.dp),
                containerColor = Color(0xFF14151A),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                tonalElevation = 0.dp,
                shadowElevation = 12.dp,
                modifier = Modifier.width(176.dp),
            ) {
                options.forEach { option ->
                    val isSelected = option == selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) Color(0xFF282A33) else Color.Transparent)
                            .clickable {
                                expanded = false
                                if (option != selected) onSelect(option)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = labelOf(option),
                            color = if (isSelected) Color.White else Color(0xFFA0A4B0),
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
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

        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = suffix,
            color = Color(0xFFE0E2E8),
            fontSize = 21.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.2).sp,
        )

        if (isLoading) {
            Spacer(modifier = Modifier.width(8.dp))
            CircularProgressIndicator(
                modifier = Modifier.size(13.dp),
                strokeWidth = 1.8.dp,
                color = Color.White.copy(alpha = 0.7f),
            )
        }
    }
}

@Composable
private fun ContinueWatchingRow(
    items: List<ContinueWatchingItem>,
    rowState: LazyListState,
    onClickItem: (ContinueWatchingItem) -> Unit,
    onDismissItem: (ContinueWatchingItem) -> Unit,
) {
    LazyRow(
        state = rowState,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(
            items = items,
            key = { "continue_${it.normalizedTitle}_${it.animeId}" },
            contentType = { "continue_watching_card" },
        ) { item ->
            val onCardClick = remember(item.animeId, item.episodeId, onClickItem) {
                { onClickItem(item) }
            }
            val onDismissClick = remember(item.normalizedTitle, item.animeId, onDismissItem) {
                { onDismissItem(item) }
            }
            ContinueWatchingCard(
                item = item,
                onClick = onCardClick,
                onDismiss = onDismissClick,
            )
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    item: ContinueWatchingItem,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val imageRequest = remember(item.thumbnailUrl, context) {
        HomeImageRequests.continueThumb(context, item.thumbnailUrl)
    }
    val cardShape = RoundedCornerShape(14.dp)

    Box(
        modifier = Modifier
            .width(232.dp)
            .aspectRatio(16f / 9f)
            .clip(cardShape)
            .background(KurosawCardBg)
            .border(1.dp, Color.White.copy(alpha = 0.08f), cardShape)
            .clickableWithDetailOrigin(onClick = onClick),
    ) {
        AsyncImage(
            model = imageRequest,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .bottomPosterScrim(
                    topStartFraction = 0.32f,
                    midColor = Color(0x8A07080B),
                    bottomColor = Color(0xEE07080B),
                ),
        )

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(Color(0x99121318))
                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MaterialSymbols.Rounded.Close,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
        ) {
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = item.subtitle,
                color = Color(0xFFD0D4E0),
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(3.5.dp)
                .background(Color.White.copy(alpha = 0.28f)),
        ) {
            if (item.progressFraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(item.progressFraction.coerceIn(0f, 1f))
                        .background(Color.White),
                )
            }
        }
    }
}

@Composable
private fun GenreRankingPosterRow(
    items: List<HomeAnilistAnime>,
    rowState: LazyListState,
    showRatingAndEpisodes: Boolean = true,
    onClickItem: (HomeAnilistAnime) -> Unit,
) {
    LazyRow(
        state = rowState,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(
            items = items,
            key = { "genre_card_${it.id}" },
            contentType = { "genre_poster_card" },
        ) { anime ->
            val onCardClick = remember(anime.id, onClickItem) { { onClickItem(anime) } }
            GenreRankingPosterCard(
                anime = anime,
                showRatingAndEpisodes = showRatingAndEpisodes,
                onClick = onCardClick,
            )
        }
    }
}

@Composable
private fun GenreRankingPosterCard(
    anime: HomeAnilistAnime,
    showRatingAndEpisodes: Boolean = true,
    onClick: () -> Unit,
) {
    val primaryUrl = anime.coverImage ?: anime.bannerImage
    val fallbackUrl = anime.bannerImage?.takeIf { it != primaryUrl }
    val cardShape = KurosawCardShape
    val primaryGenre = anime.genres.firstOrNull().orEmpty()
    val formattedScore = remember(anime.averageScore) {
        anime.averageScore?.let { String.format(Locale.US, "%.1f", it / 10.0) }
    }

    Box(
        modifier = Modifier
            .width(114.dp)
            .aspectRatio(2f / 3f)
            .clip(cardShape)
            .background(KurosawCardBg)
            .border(1.dp, Color.White.copy(alpha = 0.08f), cardShape)
            .clickableWithDetailOrigin(onClick = onClick),
    ) {
        PosterCardAsyncImage(
            primaryUrl = primaryUrl,
            fallbackUrl = fallbackUrl,
            contentDescription = anime.title,
            modifier = Modifier
                .fillMaxSize()
                .bottomPosterScrim(
                    topStartFraction = 0.46f,
                    midColor = Color(0xAA07080B),
                    bottomColor = Color(0xF507080B),
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = anime.title,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 13.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val showSubRow = primaryGenre.isNotBlank() ||
                (showRatingAndEpisodes && (anime.episodes != null || formattedScore != null))
            if (showSubRow) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (primaryGenre.isNotBlank()) {
                        Text(
                            text = primaryGenre,
                            color = Color(0xFFB3B7C3),
                            fontSize = 9.5.sp,
                            maxLines = 1,
                        )
                    }
                    if (showRatingAndEpisodes) {
                        anime.episodes?.let { eps ->
                            Text(
                                text = "${eps}ep",
                                color = Color(0xFFDDE0EA),
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        formattedScore?.let { score ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = score,
                                    color = Color(0xFFF6C453),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Icon(
                                    imageVector = MaterialSymbols.RoundedFilled.Star,
                                    contentDescription = null,
                                    tint = Color(0xFFF6C453),
                                    modifier = Modifier.size(9.5.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KurosawPosterRow(
    items: List<HomeAnilistAnime>,
    rowState: LazyListState,
    onClickItem: (HomeAnilistAnime) -> Unit,
) {
    LazyRow(
        state = rowState,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(
            items = items,
            key = { "row_card_${it.id}" },
            contentType = { "poster_card" },
        ) { anime ->
            val onCardClick = remember(anime.id, onClickItem) { { onClickItem(anime) } }
            KurosawPosterCard(
                anime = anime,
                onClick = onCardClick,
                modifier = Modifier
                    .width(114.dp)
                    .aspectRatio(2f / 3f),
            )
        }
    }
}

@Composable
private fun HomeSearchOverlayContent(
    state: HomeUiState,
    gridColumns: Int,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClose: () -> Unit,
    onClickAnime: (HomeAnilistAnime) -> Unit,
    onToggleInstalledSources: (Boolean) -> Unit,
    onSelectInstalledSource: (Long?) -> Unit,
    onClickExtensionResult: (ExtensionSearchItem) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(HomeBackground)
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Spacer(modifier = Modifier.height(10.dp))
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = KurosawCardBg,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
            ) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Search,
                    contentDescription = null,
                    tint = HomeTextSecondary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (state.searchQuery.isEmpty()) {
                        Text(
                            text = stringResource(AMMR.strings.home_search_placeholder),
                            color = HomeTextSecondary,
                            fontSize = 14.sp,
                        )
                    }
                    BasicTextField(
                        value = state.searchQuery,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        cursorBrush = SolidColor(Color.White),
                        textStyle = TextStyle(
                            color = Color.White,
                            fontSize = 14.sp,
                            fontFamily = SfProFontFamily,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                focusManager.clearFocus()
                                onSubmit()
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                    )
                }
                IconButton(
                    onClick = {
                        focusManager.clearFocus()
                        onClose()
                    },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.Close,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (state.searchQuery.isBlank()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(AMMR.strings.home_search_placeholder),
                    color = HomeTextSecondary,
                    fontSize = 14.sp,
                )
            }
        } else {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(gridColumns),
                    contentPadding = PaddingValues(bottom = 112.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when {
                        state.isSearching -> {
                            item(
                                key = "anilist_search_loading",
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 36.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
                                }
                            }
                        }

                        state.searchError != null -> {
                            item(
                                key = "anilist_search_error",
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                if (isLikelyNoInternetError(context, state.searchError)) {
                                    NoInternetPlaceholder(onRetry = onSubmit)
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 24.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = state.searchError,
                                            color = HomeTextSecondary,
                                            fontSize = 14.sp,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        }

                        state.searchResults.isEmpty() -> {
                            item(
                                key = "anilist_search_empty",
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = stringResource(AMMR.strings.home_search_results),
                                        color = Color.White,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "No anime found.",
                                        color = HomeTextSecondary,
                                        fontSize = 13.sp,
                                    )
                                }
                            }
                        }

                        else -> {
                            item(
                                key = "anilist_search_header",
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                Text(
                                    text = stringResource(AMMR.strings.home_search_results),
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(bottom = 2.dp),
                                )
                            }
                            items(
                                items = state.searchResults,
                                key = { "search_${it.id}" },
                                contentType = { "poster_card" },
                            ) { anime ->
                                val onCardClick = remember(anime.id, onClickAnime) { { onClickAnime(anime) } }
                                KurosawPosterCard(
                                    anime = anime,
                                    onClick = onCardClick,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(2f / 3f),
                                )
                            }
                        }
                    }

                    item(
                        key = "installed_sources_search_toggle",
                        span = { GridItemSpan(maxLineSpan) },
                    ) {
                        InstalledSourcesSearchControls(
                            enabled = state.searchInstalledSourcesEnabled,
                            sources = state.installedSearchSources,
                            selectedSourceId = state.selectedInstalledSourceId,
                            onToggle = onToggleInstalledSources,
                            onSelectSource = onSelectInstalledSource,
                        )
                    }

                    if (state.searchInstalledSourcesEnabled) {
                        when {
                            state.installedSearchSources.isEmpty() -> {
                                item(
                                    key = "ext_search_no_sources",
                                    span = { GridItemSpan(maxLineSpan) },
                                ) {
                                    Text(
                                        text = "No anime extensions installed yet.",
                                        color = HomeTextSecondary,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(vertical = 12.dp),
                                    )
                                }
                            }

                            state.isSearchingInstalledSources -> {
                                item(
                                    key = "ext_search_loading",
                                    span = { GridItemSpan(maxLineSpan) },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 20.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = stringResource(AMMR.strings.home_searching_installed_sources),
                                            color = HomeTextSecondary,
                                            fontSize = 13.sp,
                                        )
                                    }
                                }
                            }

                            state.installedSourceError != null -> {
                                item(
                                    key = "ext_search_error",
                                    span = { GridItemSpan(maxLineSpan) },
                                ) {
                                    if (isLikelyNoInternetError(context, state.installedSourceError)) {
                                        NoInternetPlaceholder(onRetry = onSubmit)
                                    } else {
                                        Text(
                                            text = state.installedSourceError,
                                            color = HomeTextSecondary,
                                            fontSize = 13.sp,
                                            modifier = Modifier.padding(vertical = 12.dp),
                                        )
                                    }
                                }
                            }

                            state.installedSourceResults.isEmpty() -> {
                                item(
                                    key = "ext_search_empty",
                                    span = { GridItemSpan(maxLineSpan) },
                                ) {
                                    Text(
                                        text = "No results from selected extension sources.",
                                        color = HomeTextSecondary,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(vertical = 12.dp),
                                    )
                                }
                            }

                            else -> {
                                items(
                                    items = state.installedSourceResults,
                                    key = { "ext_${it.sourceId}_${it.anime.url}" },
                                    contentType = { "extension_poster_card" },
                                ) { extItem ->
                                    val onExtClick =
                                        remember(extItem.sourceId, extItem.anime.url, onClickExtensionResult) {
                                            { onClickExtensionResult(extItem) }
                                        }
                                    ExtensionSearchResultCard(
                                        item = extItem,
                                        onClick = onExtClick,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(2f / 3f),
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.isResolvingExtensionClick) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun InstalledSourcesSearchControls(
    enabled: Boolean,
    sources: List<ExtensionSearchSourceOption>,
    selectedSourceId: Long?,
    onToggle: (Boolean) -> Unit,
    onSelectSource: (Long?) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val selectedOption = remember(sources, selectedSourceId) {
        sources.firstOrNull { it.id == selectedSourceId }
    }
    val selectedLabel = selectedOption?.name ?: stringResource(AMMR.strings.home_all_installed_sources)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = KurosawCardBg,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(AMMR.strings.home_search_installed_sources),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (sources.isEmpty()) {
                            "No anime extensions installed"
                        } else {
                            "${sources.size} installed source${if (sources.size == 1) "" else "s"}"
                        },
                        color = HomeTextSecondary,
                        fontSize = 12.sp,
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = HomeBackground,
                        checkedTrackColor = Color.White,
                        uncheckedThumbColor = Color.White.copy(alpha = 0.7f),
                        uncheckedTrackColor = Color.White.copy(alpha = 0.14f),
                        uncheckedBorderColor = Color.White.copy(alpha = 0.25f),
                    ),
                )
            }

            if (enabled && sources.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Box {
                    Surface(
                        onClick = { menuExpanded = true },
                        shape = RoundedCornerShape(8.dp),
                        color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = selectedLabel,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = if (menuExpanded) {
                                    MaterialSymbols.Rounded.KeyboardArrowUp
                                } else {
                                    MaterialSymbols.Rounded.KeyboardArrowDown
                                },
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        offset = DpOffset(0.dp, 4.dp),
                        containerColor = KurosawCardBg,
                    ) {
                        val isAllSelected = selectedSourceId == null
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(AMMR.strings.home_all_installed_sources),
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = if (isAllSelected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            trailingIcon = if (isAllSelected) {
                                {
                                    Icon(
                                        imageVector = MaterialSymbols.Rounded.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            onClick = {
                                menuExpanded = false
                                onSelectSource(null)
                            },
                        )

                        sources.forEach { source ->
                            val isSelected = source.id == selectedSourceId
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${source.name} (${source.lang.uppercase(Locale.ROOT)})",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                trailingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = MaterialSymbols.Rounded.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                } else {
                                    null
                                },
                                onClick = {
                                    menuExpanded = false
                                    onSelectSource(source.id)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtensionSearchResultCard(
    item: ExtensionSearchItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(KurosawCardShape)
            .background(KurosawCardBg)
            .clickable(onClick = onClick),
    ) {
        PosterCardAsyncImage(
            primaryUrl = item.anime.thumbnailUrl,
            fallbackUrl = null,
            contentDescription = item.anime.title,
            modifier = Modifier
                .fillMaxSize()
                .bottomPosterScrim(),
        )

        Surface(
            color = Color.Black.copy(alpha = 0.68f),
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(6.dp),
        ) {
            Text(
                text = item.sourceName,
                color = Color.White,
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }

        Text(
            text = item.anime.title,
            color = Color.White,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 14.sp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 7.dp),
        )
    }
}
