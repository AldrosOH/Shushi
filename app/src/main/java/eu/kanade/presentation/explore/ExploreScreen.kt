package eu.kanade.presentation.explore

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.presentation.home.HomeBackground
import eu.kanade.presentation.home.HomeTextSecondary
import eu.kanade.presentation.home.KurosawPosterCard
import eu.kanade.presentation.home.KurosawSurfaceBg
import eu.kanade.presentation.home.NoInternetPlaceholder
import eu.kanade.tachiyomi.data.track.anilist.ExploreCatalogFilter
import eu.kanade.tachiyomi.data.track.anilist.ExploreSortOption
import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import eu.kanade.tachiyomi.ui.explore.ExploreUiState
import eu.kanade.tachiyomi.util.system.isLikelyNoInternetError
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Check
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import mihon.icons.materialsymbols.rounded.KeyboardArrowUp
import mihon.icons.materialsymbols.rounded.Refresh
import mihon.icons.materialsymbols.rounded.Search
import mihon.icons.materialsymbols.rounded.Tune
import tachiyomi.i18n.animiru.AMMR
import tachiyomi.presentation.core.components.material.PullRefresh
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.theme.SfProFontFamily

private val FilterBorderColor = Color.White.copy(alpha = 0.14f)
private val FilterBoxShape = RoundedCornerShape(6.dp)
private val CheckboxShape = RoundedCornerShape(4.dp)

private val SeasonOptions = listOf(
    "WINTER" to "Winter",
    "SPRING" to "Spring",
    "SUMMER" to "Summer",
    "FALL" to "Fall",
)

private val PrimaryGenres = listOf(
    "Fantasy",
    "Drama",
    "Comedy",
    "Adventure",
    "Sports",
)

private val ExtendedGenres = listOf(
    "Action",
    "Mystery",
    "Psychological",
    "Romance",
    "Sci-Fi",
    "Slice of Life",
    "Supernatural",
    "Thriller",
    "Horror",
    "Music",
    "Mecha",
)

private val StudioOptions = listOf(
    "MAPPA",
    "ufotable",
    "Kyoto Animation",
    "Madhouse",
    "Bones",
    "Wit Studio",
    "A-1 Pictures",
    "CloverWorks",
    "Production I.G",
    "Trigger",
    "Sunrise",
    "Shaft",
    "White Fox",
    "Toei Animation",
)

private val FormatOptions = listOf(
    "TV" to "TV",
    "TV_SHORT" to "TV Short",
    "MOVIE" to "Movie",
    "SPECIAL" to "Special",
    "OVA" to "OVA",
    "ONA" to "ONA",
    "MUSIC" to "Music",
)

private val StatusOptions = listOf(
    "RELEASING" to "Releasing",
    "FINISHED" to "Finished",
    "NOT_YET_RELEASED" to "Upcoming",
    "CANCELLED" to "Cancelled",
    "HIATUS" to "Hiatus",
)

@Composable
fun ExploreScreen(
    state: ExploreUiState,
    onRefresh: () -> Unit,
    onOpenFilters: () -> Unit,
    onCloseFilters: () -> Unit,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onYearFromChange: (String) -> Unit,
    onYearToChange: (String) -> Unit,
    onToggleSeason: (String) -> Unit,
    onToggleGenre: (String) -> Unit,
    onToggleStudio: (String) -> Unit,
    onToggleFormat: (String) -> Unit,
    onToggleStatus: (String) -> Unit,
    onSelectSort: (ExploreSortOption) -> Unit,
    onClearFilters: () -> Unit,
    onShowMore: () -> Unit,
    onClickAnime: (HomeAnilistAnime) -> Unit,
) {
    Scaffold(
        containerColor = HomeBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { _ ->
        PullRefresh(
            refreshing = state.isRefreshing,
            onRefresh = onRefresh,
            enabled = !state.isLoading,
            modifier = Modifier
                .fillMaxSize()
                .background(HomeBackground),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(HomeBackground)
                    .statusBarsPadding(),
            ) {
                val showSidebar = maxWidth >= 680.dp
                val gridColumns = when {
                    maxWidth >= 900.dp -> 5
                    maxWidth >= 680.dp -> 4
                    else -> 3
                }
                val activeFilters = state.filter.activeFilterCount()

                Column(modifier = Modifier.fillMaxSize()) {
                    ExploreTopHeader(
                        state = state,
                        showFilterButton = !showSidebar,
                        activeFilterCount = activeFilters,
                        onOpenFilters = onOpenFilters,
                        onOpenSearch = onOpenSearch,
                        onCloseSearch = onCloseSearch,
                        onSearchQueryChange = onSearchQueryChange,
                        onSearchSubmit = onSearchSubmit,
                        onSelectSort = onSelectSort,
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .weight(1f),
                    ) {
                        if (showSidebar) {
                            ExploreFilterSidebar(
                                filter = state.filter,
                                onYearFromChange = onYearFromChange,
                                onYearToChange = onYearToChange,
                                onToggleSeason = onToggleSeason,
                                onToggleGenre = onToggleGenre,
                                onToggleStudio = onToggleStudio,
                                onToggleFormat = onToggleFormat,
                                onToggleStatus = onToggleStatus,
                                onClearFilters = onClearFilters,
                                modifier = Modifier
                                    .width(204.dp)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                                    .padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 112.dp),
                            )
                        }

                        ExploreCatalogGrid(
                            state = state,
                            gridColumns = gridColumns,
                            onRetry = onRefresh,
                            onShowMore = onShowMore,
                            onClickAnime = onClickAnime,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }

    if (state.isFilterSheetOpen) {
        ExploreFilterModalSheet(
            filter = state.filter,
            onDismiss = onCloseFilters,
            onYearFromChange = onYearFromChange,
            onYearToChange = onYearToChange,
            onToggleSeason = onToggleSeason,
            onToggleGenre = onToggleGenre,
            onToggleStudio = onToggleStudio,
            onToggleFormat = onToggleFormat,
            onToggleStatus = onToggleStatus,
            onClearFilters = onClearFilters,
        )
    }
}

@Composable
private fun ExploreTopHeader(
    state: ExploreUiState,
    showFilterButton: Boolean,
    activeFilterCount: Int,
    onOpenFilters: () -> Unit,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onSelectSort: (ExploreSortOption) -> Unit,
) {
    var sortExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(AMMR.strings.label_explore),
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showFilterButton) {
                    Surface(
                        onClick = onOpenFilters,
                        shape = FilterBoxShape,
                        color = if (activeFilterCount > 0) Color.White else KurosawSurfaceBg,
                        border = BorderStroke(1.dp, FilterBorderColor),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp),
                        ) {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.Tune,
                                contentDescription = null,
                                tint = if (activeFilterCount > 0) HomeBackground else Color.White,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (activeFilterCount > 0) {
                                    "${stringResource(AMMR.strings.explore_filters)} ($activeFilterCount)"
                                } else {
                                    stringResource(AMMR.strings.explore_filters)
                                },
                                color = if (activeFilterCount > 0) HomeBackground else Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }

                Box {
                    Surface(
                        onClick = { sortExpanded = true },
                        shape = FilterBoxShape,
                        color = Color.Transparent,
                        modifier = Modifier.height(34.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        ) {
                            Text(
                                text = state.filter.sort.label,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Icon(
                                imageVector = MaterialSymbols.Rounded.KeyboardArrowDown,
                                contentDescription = stringResource(AMMR.strings.explore_sort_by),
                                tint = HomeTextSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = sortExpanded,
                        onDismissRequest = { sortExpanded = false },
                        containerColor = KurosawSurfaceBg,
                    ) {
                        ExploreSortOption.entries.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = option.label,
                                        color = if (option == state.filter.sort) {
                                            Color.White
                                        } else {
                                            HomeTextSecondary
                                        },
                                        fontWeight = if (option == state.filter.sort) {
                                            FontWeight.SemiBold
                                        } else {
                                            FontWeight.Normal
                                        },
                                        fontSize = 13.sp,
                                    )
                                },
                                trailingIcon = if (option == state.filter.sort) {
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
                                    sortExpanded = false
                                    onSelectSort(option)
                                },
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { if (state.isSearchVisible) onCloseSearch() else onOpenSearch() },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = if (state.isSearchVisible) {
                            MaterialSymbols.Rounded.Close
                        } else {
                            MaterialSymbols.Rounded.Search
                        },
                        contentDescription = stringResource(AMMR.strings.home_search_placeholder),
                        tint = Color.White,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }

        if (state.isSearchVisible) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = FilterBoxShape,
                color = KurosawSurfaceBg,
                border = BorderStroke(1.dp, FilterBorderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                ) {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.Search,
                        contentDescription = null,
                        tint = HomeTextSecondary,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (state.filter.searchQuery.isEmpty()) {
                            Text(
                                text = stringResource(AMMR.strings.home_search_placeholder),
                                color = HomeTextSecondary,
                                fontSize = 13.sp,
                            )
                        }
                        BasicTextField(
                            value = state.filter.searchQuery,
                            onValueChange = onSearchQueryChange,
                            singleLine = true,
                            cursorBrush = SolidColor(Color.White),
                            textStyle = TextStyle(
                                color = Color.White,
                                fontSize = 13.sp,
                                fontFamily = SfProFontFamily,
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (state.filter.searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.Close,
                                contentDescription = null,
                                tint = HomeTextSecondary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExploreCatalogGrid(
    state: ExploreUiState,
    gridColumns: Int,
    onRetry: () -> Unit,
    onShowMore: () -> Unit,
    onClickAnime: (HomeAnilistAnime) -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        state.isLoading -> {
            Box(
                modifier = modifier,
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
            }
        }

        state.error != null && state.items.isEmpty() -> {
            val context = LocalContext.current
            if (isLikelyNoInternetError(context, state.error)) {
                Box(modifier = modifier, contentAlignment = Alignment.Center) {
                    NoInternetPlaceholder(onRetry = onRetry)
                }
            } else {
                Column(
                    modifier = modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = state.error,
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

        state.items.isEmpty() -> {
            Box(
                modifier = modifier.padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(AMMR.strings.explore_empty),
                    color = HomeTextSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }

        else -> {
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = 112.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = modifier,
            ) {
                items(
                    items = state.items,
                    key = { "explore_${it.id}" },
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

                if (state.hasNextPage) {
                    item(
                        key = "explore_show_more",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = "show_more_btn",
                    ) {
                        Button(
                            onClick = onShowMore,
                            enabled = !state.isLoadingMore,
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
                                .padding(top = 6.dp)
                                .height(46.dp),
                        ) {
                            if (state.isLoadingMore) {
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
    }
}

@Composable
private fun ExploreFilterSidebar(
    filter: ExploreCatalogFilter,
    onYearFromChange: (String) -> Unit,
    onYearToChange: (String) -> Unit,
    onToggleSeason: (String) -> Unit,
    onToggleGenre: (String) -> Unit,
    onToggleStudio: (String) -> Unit,
    onToggleFormat: (String) -> Unit,
    onToggleStatus: (String) -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var yearOpen by remember { mutableStateOf(true) }
    var seasonOpen by remember { mutableStateOf(true) }
    var genresOpen by remember { mutableStateOf(true) }
    var allGenresExpanded by remember { mutableStateOf(false) }
    var studioOpen by remember { mutableStateOf(false) }
    var formatOpen by remember { mutableStateOf(false) }
    var statusOpen by remember { mutableStateOf(false) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (filter.activeFilterCount() > 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    text = stringResource(AMMR.strings.explore_clear_filters),
                    color = HomeTextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(FilterBoxShape)
                        .clickable(onClick = onClearFilters)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }

        FilterSectionHeader(
            title = stringResource(AMMR.strings.explore_filter_year),
            expanded = yearOpen,
            onToggle = { yearOpen = !yearOpen },
        )
        if (yearOpen) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                YearInputBox(
                    value = filter.yearFrom,
                    placeholder = "2020",
                    onValueChange = onYearFromChange,
                    modifier = Modifier.weight(1f),
                )
                YearInputBox(
                    value = filter.yearTo,
                    placeholder = "2025",
                    onValueChange = onYearToChange,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        FilterSectionHeader(
            title = stringResource(AMMR.strings.explore_filter_season),
            expanded = seasonOpen,
            onToggle = { seasonOpen = !seasonOpen },
        )
        if (seasonOpen) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SeasonOptions.forEach { (key, label) ->
                    FilterCheckboxRow(
                        label = label,
                        checked = filter.season == key,
                        onClick = { onToggleSeason(key) },
                    )
                }
            }
        }

        FilterSectionHeader(
            title = stringResource(AMMR.strings.explore_filter_genres),
            expanded = genresOpen,
            onToggle = { genresOpen = !genresOpen },
        )
        if (genresOpen) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val visibleGenres = if (allGenresExpanded) PrimaryGenres + ExtendedGenres else PrimaryGenres
                visibleGenres.forEach { genre ->
                    FilterCheckboxRow(
                        label = genre,
                        checked = genre in filter.genres,
                        onClick = { onToggleGenre(genre) },
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(FilterBoxShape)
                        .clickable { allGenresExpanded = !allGenresExpanded }
                        .padding(vertical = 2.dp),
                ) {
                    Text(
                        text = if (allGenresExpanded) {
                            stringResource(AMMR.strings.explore_show_less)
                        } else {
                            stringResource(AMMR.strings.explore_view_all)
                        },
                        color = HomeTextSecondary,
                        fontSize = 12.sp,
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Icon(
                        imageVector = if (allGenresExpanded) {
                            MaterialSymbols.Rounded.KeyboardArrowUp
                        } else {
                            MaterialSymbols.Rounded.KeyboardArrowDown
                        },
                        contentDescription = null,
                        tint = HomeTextSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        FilterSectionHeader(
            title = stringResource(AMMR.strings.explore_filter_studio),
            expanded = studioOpen,
            onToggle = { studioOpen = !studioOpen },
        )
        if (studioOpen) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioOptions.forEach { studio ->
                    FilterCheckboxRow(
                        label = studio,
                        checked = filter.studio == studio,
                        onClick = { onToggleStudio(studio) },
                    )
                }
            }
        }

        FilterSectionHeader(
            title = stringResource(AMMR.strings.explore_filter_format),
            expanded = formatOpen,
            onToggle = { formatOpen = !formatOpen },
        )
        if (formatOpen) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FormatOptions.forEach { (key, label) ->
                    FilterCheckboxRow(
                        label = label,
                        checked = key in filter.formats,
                        onClick = { onToggleFormat(key) },
                    )
                }
            }
        }

        FilterSectionHeader(
            title = stringResource(AMMR.strings.explore_filter_status),
            expanded = statusOpen,
            onToggle = { statusOpen = !statusOpen },
        )
        if (statusOpen) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusOptions.forEach { (key, label) ->
                    FilterCheckboxRow(
                        label = label,
                        checked = key in filter.statuses,
                        onClick = { onToggleStatus(key) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterSectionHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FilterBoxShape)
            .clickable(onClick = onToggle)
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        Icon(
            imageVector = if (expanded) {
                MaterialSymbols.Rounded.KeyboardArrowUp
            } else {
                MaterialSymbols.Rounded.KeyboardArrowDown
            },
            contentDescription = null,
            tint = HomeTextSecondary,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun YearInputBox(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = FilterBoxShape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, FilterBorderColor),
        modifier = modifier.height(38.dp),
    ) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = HomeTextSecondary.copy(alpha = 0.6f),
                    fontSize = 13.sp,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                cursorBrush = SolidColor(Color.White),
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = 13.sp,
                    fontFamily = SfProFontFamily,
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun FilterCheckboxRow(
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(FilterBoxShape)
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(CheckboxShape)
                .background(if (checked) Color.White else Color.Transparent)
                .border(
                    width = 1.dp,
                    color = if (checked) Color.White else FilterBorderColor,
                    shape = CheckboxShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Check,
                    contentDescription = null,
                    tint = HomeBackground,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            color = if (checked) Color.White else HomeTextSecondary,
            fontSize = 13.sp,
            fontWeight = if (checked) FontWeight.Medium else FontWeight.Normal,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExploreFilterModalSheet(
    filter: ExploreCatalogFilter,
    onDismiss: () -> Unit,
    onYearFromChange: (String) -> Unit,
    onYearToChange: (String) -> Unit,
    onToggleSeason: (String) -> Unit,
    onToggleGenre: (String) -> Unit,
    onToggleStudio: (String) -> Unit,
    onToggleFormat: (String) -> Unit,
    onToggleStatus: (String) -> Unit,
    onClearFilters: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = HomeBackground,
        contentColor = Color.White,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(560.dp)
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(AMMR.strings.explore_filters),
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = HomeBackground,
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Text(text = "Done", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            ExploreFilterSidebar(
                filter = filter,
                onYearFromChange = onYearFromChange,
                onYearToChange = onYearToChange,
                onToggleSeason = onToggleSeason,
                onToggleGenre = onToggleGenre,
                onToggleStudio = onToggleStudio,
                onToggleFormat = onToggleFormat,
                onToggleStatus = onToggleStatus,
                onClearFilters = onClearFilters,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            )
        }
    }
}
