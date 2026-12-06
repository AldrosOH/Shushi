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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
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
import eu.kanade.tachiyomi.data.coil.HomeImageRequests
import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import eu.kanade.tachiyomi.data.track.anilist.HomeTopGenre
import eu.kanade.tachiyomi.data.track.anilist.HomeTopPeriod
import eu.kanade.tachiyomi.ui.home.ContinueWatchingItem
import eu.kanade.tachiyomi.ui.home.HomeUiState
import eu.kanade.tachiyomi.ui.home.SourceStreamMatch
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

    if (state.feedError != null && state.feed.trending.isEmpty() && state.feed.popular.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(HomeBackground)
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = state.feedError,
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
        return
    }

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
                        heroBackdrops = state.heroBackdrops,
                        isWide = isWide,
                        isAutoScrollActive = isHeroVisible,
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
                        GenreRankingPosterRow(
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

                if (state.feed.popularHasNextPage) {
                    item(key = "popular_show_more") {
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = onShowMorePopular,
                            enabled = !state.isLoadingMorePopular,
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = HomeBackground,
                                disabledContainerColor = Color.White.copy(alpha = 0.7f),
                                disabledContentColor = HomeBackground,
                            ),
                            contentPadding = PaddingValues(vertical = 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .height(46.dp),
                        ) {
                            if (state.isLoadingMorePopular) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = HomeBackground,
                                )
                            } else {
                                Text(
                                    text = stringResource(AMMR.strings.home_show_more),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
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
    heroBackdrops: Map<Int, String>,
    isWide: Boolean,
    isAutoScrollActive: Boolean,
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
                heroBackdropUrl = heroBackdrops[anime.id],
                isWide = isWide,
                onClick = onSlideClick,
            )
        }

        if (slides.size > 1) {
            HeroPagerDots(
                pageCount = slides.size,
                currentPageProvider = { pagerState.currentPage },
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
    currentPageProvider: () -> Int,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentPage = currentPageProvider()
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (idx in 0 until pageCount) {
            val active = idx == currentPage
            Box(
                modifier = Modifier
                    .height(6.dp)
                    .width(if (active) 22.dp else 6.dp)
                    .clip(CircleShape)
                    .background(
                        if (active) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.34f),
                    )
                    .clickable { onSelectPage(idx) },
            )
        }
    }
}

private val HeroFadeMidColor = HomeBackground.copy(alpha = 0.72f)
private val HeroFadeLowerColor = HomeBackground.copy(alpha = 0.96f)

@Composable
private fun AppleTvHeroSlide(
    anime: HomeAnilistAnime,
    logoUrl: String?,
    heroPosterUrl: String?,
    heroBackdropUrl: String?,
    isWide: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val imageUrl = heroPosterUrl ?: anime.coverImage ?: heroBackdropUrl ?: anime.bannerImage
    val heroRequest = remember(imageUrl, isWide, context) {
        HomeImageRequests.heroPoster(context, imageUrl, isWide = isWide)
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
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = heroRequest,
            contentDescription = anime.title,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val startY = size.height * 0.55f
                    val gradient = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Transparent,
                            0.42f to HeroFadeMidColor,
                            0.78f to HeroFadeLowerColor,
                            1.0f to HomeBackground,
                        ),
                        startY = startY,
                        endY = size.height,
                    )
                    onDrawWithContent {
                        drawContent()
                        drawRect(
                            brush = gradient,
                            topLeft = Offset(0f, startY),
                            size = size.copy(height = size.height - startY),
                        )
                    }
                },
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = 520.dp)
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
                    color = Color.White.copy(alpha = 0.80f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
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
        fontSize = 18.sp,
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
            fontSize = 18.sp,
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
                    fontSize = 18.sp,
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
            fontSize = 18.sp,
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
            .clickable(onClick = onClick),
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
                onClick = onCardClick,
            )
        }
    }
}

@Composable
private fun GenreRankingPosterCard(
    anime: HomeAnilistAnime,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val imageUrl = anime.coverImage ?: anime.bannerImage
    val imageRequest = remember(imageUrl, context) {
        HomeImageRequests.posterCard(context, imageUrl)
    }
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
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = imageRequest,
            contentDescription = anime.title,
            contentScale = ContentScale.Crop,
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
            if (primaryGenre.isNotBlank() || anime.episodes != null || formattedScore != null) {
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
) {
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }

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

        when {
            state.searchQuery.isBlank() -> {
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
            }
            state.isSearching -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
                }
            }
            state.searchError != null -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = state.searchError, color = HomeTextSecondary, fontSize = 14.sp)
                }
            }
            state.searchResults.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "No anime found.", color = HomeTextSecondary, fontSize = 14.sp)
                }
            }
            else -> {
                Text(
                    text = stringResource(AMMR.strings.home_search_results),
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(12.dp))
                LazyVerticalGrid(
                    columns = GridCells.Fixed(gridColumns),
                    contentPadding = PaddingValues(bottom = 112.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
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
        }
    }
}
