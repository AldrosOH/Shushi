package eu.kanade.presentation.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import eu.kanade.presentation.home.HomeBackground
import eu.kanade.presentation.home.HomeTextSecondary
import eu.kanade.presentation.home.KurosawCardBorderColor
import eu.kanade.presentation.home.KurosawCardShape
import eu.kanade.presentation.home.PosterCardAsyncImage
import eu.kanade.presentation.home.bottomPosterScrim
import eu.kanade.tachiyomi.data.coil.HomeImageRequests
import eu.kanade.tachiyomi.ui.profile.LikedAnimeEntry
import eu.kanade.tachiyomi.ui.profile.MostWatchedItem
import eu.kanade.tachiyomi.ui.profile.ProfileHistoryEntry
import eu.kanade.tachiyomi.ui.profile.ProfileSection
import eu.kanade.tachiyomi.ui.profile.ProfileUiState
import eu.kanade.tachiyomi.ui.profile.WatchTimePeriod
import kotlinx.coroutines.launch
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.FormatListBulleted
import mihon.icons.materialsymbols.rounded.AvTimer
import mihon.icons.materialsymbols.rounded.Bookmark
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.Favorite
import mihon.icons.materialsymbols.rounded.History
import mihon.icons.materialsymbols.rounded.Search
import tachiyomi.domain.library.model.LibraryAnime
import tachiyomi.i18n.MR
import tachiyomi.i18n.animiru.AMMR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.theme.SfProFontFamily
import mihon.icons.materialsymbols.roundedfilled.Favorite as FilledFavorite

private val KurosawCardBg = Color(0xFF17181E)
private val ProfileCardBg = Color(0xFF14151B)
private val ProfileWatchAccent = Color(0xFFA78BFA)
private val ProfileRedText = Color(0xFFF87171)

@Composable
fun ProfileScreenContent(
    state: ProfileUiState,
    snackbarHostState: SnackbarHostState,
    onSelectSection: (ProfileSection) -> Unit,
    onSelectWatchlistFilter: (String) -> Unit,
    onClickWatchlistAnime: (Long) -> Unit,
    onClickBrowseAnime: suspend () -> Unit,
    onUpdateHistoryQuery: (String) -> Unit,
    onClickHistoryEntry: (ProfileHistoryEntry) -> Unit,
    onRemoveHistoryEntry: (ProfileHistoryEntry) -> Unit,
    onRequestClearHistory: () -> Unit,
    onDismissClearHistory: () -> Unit,
    onConfirmClearHistory: () -> Unit,
    onClickLikedAnime: (LikedAnimeEntry) -> Unit,
    onUnlikeAnime: (String) -> Unit,
    onSelectWatchTimePeriod: (WatchTimePeriod) -> Unit,
    onClickMostWatched: (Long) -> Unit,
) {
    val scope = rememberCoroutineScope()

    Scaffold(
        containerColor = HomeBackground,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = 84.dp),
            )
        },
    ) { _ ->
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

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
            ) {
                Text(
                    text = stringResource(AMMR.strings.label_profile),
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                )

                ProfileTabsBar(
                    selected = state.selectedSection,
                    historyCount = state.totalHistoryCount,
                    onSelect = onSelectSection,
                )

                when (state.selectedSection) {
                    ProfileSection.WATCHLIST -> WatchlistSectionContent(
                        items = state.watchlist,
                        selectedFilter = state.watchlistFilter,
                        gridColumns = gridColumns,
                        onSelectFilter = onSelectWatchlistFilter,
                        onClickAnime = onClickWatchlistAnime,
                        onBrowseAnime = { scope.launch { onClickBrowseAnime() } },
                    )

                    ProfileSection.HISTORY -> HistorySectionContent(
                        state = state,
                        onUpdateQuery = onUpdateHistoryQuery,
                        onClickEntry = onClickHistoryEntry,
                        onRemoveEntry = onRemoveHistoryEntry,
                        onClearAll = onRequestClearHistory,
                    )

                    ProfileSection.LIKED -> LikedSectionContent(
                        items = state.likedAnime,
                        gridColumns = gridColumns,
                        onClickEntry = onClickLikedAnime,
                        onUnlike = onUnlikeAnime,
                        onBrowseAnime = { scope.launch { onClickBrowseAnime() } },
                    )

                    ProfileSection.WATCH_TIME -> WatchTimeSectionContent(
                        selectedPeriod = state.selectedWatchTimePeriod,
                        summary = state.watchTimeSummary,
                        onSelectPeriod = onSelectWatchTimePeriod,
                        onClickMostWatched = onClickMostWatched,
                    )
                }
            }
        }
    }

    if (state.isClearHistoryDialogVisible) {
        AlertDialog(
            onDismissRequest = onDismissClearHistory,
            containerColor = ProfileCardBg,
            titleContentColor = Color.White,
            textContentColor = Color(0xFFD0D4E0),
            title = { Text(stringResource(AMMR.strings.profile_clear_history)) },
            text = { Text("Remove all watch history saved on this device?") },
            confirmButton = {
                TextButton(onClick = onConfirmClearHistory) {
                    Text(
                        text = stringResource(MR.strings.action_ok),
                        color = ProfileRedText,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissClearHistory) {
                    Text(stringResource(MR.strings.action_cancel), color = Color.White)
                }
            },
        )
    }
}

@Composable
private fun ProfileTabsBar(
    selected: ProfileSection,
    historyCount: Int,
    onSelect: (ProfileSection) -> Unit,
) {
    val tabs = listOf(
        Triple(
            ProfileSection.WATCHLIST,
            stringResource(AMMR.strings.profile_tab_watchlist),
            MaterialSymbols.AutoMirroredRounded.FormatListBulleted,
        ),
        Triple(
            ProfileSection.HISTORY,
            stringResource(AMMR.strings.profile_tab_history),
            MaterialSymbols.Rounded.History,
        ),
        Triple(ProfileSection.LIKED, stringResource(AMMR.strings.profile_tab_liked), MaterialSymbols.Rounded.Favorite),
        Triple(
            ProfileSection.WATCH_TIME,
            stringResource(AMMR.strings.profile_tab_watch_time),
            MaterialSymbols.Rounded.AvTimer,
        ),
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { (section, label, icon) ->
                ProfileTabItem(
                    label = label,
                    icon = icon,
                    badge = if (section == ProfileSection.HISTORY && historyCount > 0) historyCount else null,
                    isSelected = selected == section,
                    onClick = { onSelect(section) },
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(Color.White.copy(alpha = 0.08f)),
        )
    }
}

@Composable
private fun ProfileTabItem(
    label: String,
    icon: ImageVector,
    badge: Int?,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val contentColor = if (isSelected) Color.White else Color(0xFF9EA2AE)
    Row(
        modifier = Modifier
            .clickable(onClick = onClick)
            .drawBehind {
                if (isSelected) {
                    val stroke = 2.dp.toPx()
                    val y = size.height - stroke / 2f
                    drawLine(
                        color = Color.White,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = stroke,
                    )
                }
            }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            color = contentColor,
            fontSize = 14.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
        )
        if (badge != null) {
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = badge.toString(),
                color = Color(0xFF9EA2AE),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun WatchlistSectionContent(
    items: List<LibraryAnime>,
    selectedFilter: String,
    gridColumns: Int,
    onSelectFilter: (String) -> Unit,
    onClickAnime: (Long) -> Unit,
    onBrowseAnime: () -> Unit,
) {
    val filters = listOf("All", "Watching", "Completed", "Unwatched")
    val filteredItems = remember(items, selectedFilter) {
        when (selectedFilter) {
            "Watching" -> items.filter { it.hasStarted && it.unseenCount > 0L }
            "Completed" -> items.filter { it.totalCount > 0L && it.unseenCount == 0L }
            "Unwatched" -> items.filter { !it.hasStarted && it.unseenCount > 0L }
            else -> items
        }
    }

    if (items.isEmpty()) {
        ProfileEmptyBox(
            icon = MaterialSymbols.Rounded.Bookmark,
            title = stringResource(AMMR.strings.profile_watchlist_empty_title),
            subtitle = stringResource(AMMR.strings.profile_watchlist_empty_subtitle),
            ctaLabel = stringResource(AMMR.strings.profile_browse_anime),
            onCta = onBrowseAnime,
        )
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(top = 14.dp, bottom = 112.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "watchlist_filters") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                filters.forEach { label ->
                    val isSelected = selectedFilter == label
                    ProfileFilterPill(
                        label = if (label == "All") "All  ${items.size}" else label,
                        isSelected = isSelected,
                        onClick = { onSelectFilter(label) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        val rows = filteredItems.chunked(gridColumns)
        items(
            items = rows,
            key = { row -> "wl_row_${row.firstOrNull()?.id ?: 0L}" },
        ) { rowItems ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (i in 0 until gridColumns) {
                    val lib = rowItems.getOrNull(i)
                    if (lib != null) {
                        WatchlistPosterCard(
                            anime = lib,
                            onClick = { onClickAnime(lib.anime.id) },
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

@Composable
private fun WatchlistPosterCard(
    anime: LibraryAnime,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val epBadge = if (anime.totalCount > 0L) {
        "${anime.seenCount}/${anime.totalCount}"
    } else {
        null
    }

    Box(
        modifier = modifier
            .clip(KurosawCardShape)
            .background(KurosawCardBg)
            .border(1.dp, KurosawCardBorderColor, KurosawCardShape)
            .clickable(onClick = onClick),
    ) {
        PosterCardAsyncImage(
            primaryUrl = anime.anime.thumbnailUrl,
            fallbackUrl = null,
            contentDescription = anime.anime.title,
            modifier = Modifier
                .fillMaxSize()
                .bottomPosterScrim(),
        )
        if (epBadge != null) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xCC0C0D11),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
            ) {
                Text(
                    text = epBadge,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Text(
            text = anime.anime.title,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 14.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun HistorySectionContent(
    state: ProfileUiState,
    onUpdateQuery: (String) -> Unit,
    onClickEntry: (ProfileHistoryEntry) -> Unit,
    onRemoveEntry: (ProfileHistoryEntry) -> Unit,
    onClearAll: () -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(top = 14.dp, bottom = 112.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "history_controls") {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                ProfileFilterPill(
                    label = "All  ${state.totalHistoryCount}",
                    isSelected = true,
                    onClick = {},
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = ProfileCardBg,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp),
                        ) {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.Search,
                                contentDescription = null,
                                tint = HomeTextSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (state.historySearchQuery.isEmpty()) {
                                    Text(
                                        text = stringResource(AMMR.strings.profile_search_history),
                                        color = HomeTextSecondary,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                BasicTextField(
                                    value = state.historySearchQuery,
                                    onValueChange = onUpdateQuery,
                                    singleLine = true,
                                    cursorBrush = SolidColor(Color.White),
                                    textStyle = TextStyle(
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontFamily = SfProFontFamily,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }

                    if (state.totalHistoryCount > 0) {
                        Surface(
                            onClick = onClearAll,
                            shape = CircleShape,
                            color = ProfileCardBg,
                            border = BorderStroke(1.dp, ProfileRedText.copy(alpha = 0.25f)),
                            modifier = Modifier.height(40.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp),
                            ) {
                                Icon(
                                    imageVector = MaterialSymbols.Rounded.Delete,
                                    contentDescription = null,
                                    tint = ProfileRedText,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(AMMR.strings.profile_clear_history),
                                    color = ProfileRedText,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        if (state.historyGroups.isEmpty()) {
            item(key = "history_empty") {
                Text(
                    text = stringResource(AMMR.strings.profile_history_empty),
                    color = HomeTextSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 48.dp),
                )
            }
        } else {
            state.historyGroups.forEach { group ->
                item(key = "header_${group.dayHeader}") {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = group.dayHeader,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        val epCount = group.items.size
                        Text(
                            text = if (epCount == 1) "1 episode" else "$epCount episodes",
                            color = HomeTextSecondary,
                            fontSize = 13.sp,
                        )
                    }
                }

                items(
                    items = group.items,
                    key = { "hist_${it.normalizedTitle}_${it.animeId}" },
                ) { entry ->
                    HistoryWideCard(
                        entry = entry,
                        onClick = { onClickEntry(entry) },
                        onRemove = { onRemoveEntry(entry) },
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun HistoryWideCard(
    entry: ProfileHistoryEntry,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val context = LocalContext.current
    val imageRequest = remember(entry.thumbnailUrl, context) {
        HomeImageRequests.continueThumb(context, entry.thumbnailUrl)
    }
    val shape = RoundedCornerShape(14.dp)
    val epInt = entry.episodeNumber.toInt().coerceAtLeast(1)
    val metaLine = remember(epInt, entry.episodeTitle, entry.timeAgoLabel) {
        listOfNotNull(
            "Episode $epInt",
            entry.episodeTitle,
            entry.timeAgoLabel.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .aspectRatio(16f / 9f)
            .clip(shape)
            .background(KurosawCardBg)
            .border(1.dp, KurosawCardBorderColor, shape)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = imageRequest,
            contentDescription = entry.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .bottomPosterScrim(
                    topStartFraction = 0.35f,
                    midColor = Color(0x8807080B),
                    bottomColor = Color(0xF007080B),
                ),
        )

        entry.sourceBadge?.let { badge ->
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xCC121318),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
            ) {
                Text(
                    text = badge,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            entry.durationLabel?.let { dur ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xCC121318),
                ) {
                    Text(
                        text = dur,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(0xB3121318))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Close,
                    contentDescription = "Remove",
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
        ) {
            Text(
                text = entry.title,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = metaLine,
                color = Color(0xFFD0D4E0),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (entry.progressFraction > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(3.5.dp)
                    .background(Color.White.copy(alpha = 0.24f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(entry.progressFraction.coerceIn(0f, 1f))
                        .background(Color.White),
                )
            }
        }
    }
}

@Composable
private fun LikedSectionContent(
    items: List<LikedAnimeEntry>,
    gridColumns: Int,
    onClickEntry: (LikedAnimeEntry) -> Unit,
    onUnlike: (String) -> Unit,
    onBrowseAnime: () -> Unit,
) {
    if (items.isEmpty()) {
        ProfileEmptyBox(
            icon = MaterialSymbols.Rounded.Favorite,
            title = stringResource(AMMR.strings.profile_liked_empty_title),
            subtitle = stringResource(AMMR.strings.profile_liked_empty_subtitle),
            ctaLabel = stringResource(AMMR.strings.profile_browse_anime),
            onCta = onBrowseAnime,
        )
        return
    }

    val rows = items.chunked(gridColumns)
    LazyColumn(
        contentPadding = PaddingValues(top = 14.dp, bottom = 112.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(
            items = rows,
            key = { row -> "liked_row_${row.firstOrNull()?.key.orEmpty()}" },
        ) { rowItems ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (i in 0 until gridColumns) {
                    val entry = rowItems.getOrNull(i)
                    if (entry != null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(2f / 3f)
                                .clip(KurosawCardShape)
                                .background(KurosawCardBg)
                                .border(1.dp, KurosawCardBorderColor, KurosawCardShape)
                                .clickable { onClickEntry(entry) },
                        ) {
                            PosterCardAsyncImage(
                                primaryUrl = entry.coverUrl,
                                fallbackUrl = null,
                                contentDescription = entry.title,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .bottomPosterScrim(),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xB3121318))
                                    .clickable { onUnlike(entry.key) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = MaterialSymbols.RoundedFilled.FilledFavorite,
                                    contentDescription = "Unlike",
                                    tint = Color(0xFFFF4D6D),
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                            Text(
                                text = entry.title,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchTimeSectionContent(
    selectedPeriod: WatchTimePeriod,
    summary: eu.kanade.tachiyomi.ui.profile.WatchTimeSummary,
    onSelectPeriod: (WatchTimePeriod) -> Unit,
    onClickMostWatched: (Long) -> Unit,
) {
    val periodSubtitle = when (selectedPeriod) {
        WatchTimePeriod.LAST_30_DAYS -> "of playback progress saved on this device, the last 30 days"
        WatchTimePeriod.LAST_90_DAYS -> "of playback progress saved on this device, the last 90 days"
        WatchTimePeriod.LAST_YEAR -> "of playback progress saved on this device, the last year"
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "wt_periods") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ProfileFilterPill(
                    label = stringResource(AMMR.strings.profile_watchtime_last_30),
                    isSelected = selectedPeriod == WatchTimePeriod.LAST_30_DAYS,
                    onClick = { onSelectPeriod(WatchTimePeriod.LAST_30_DAYS) },
                )
                ProfileFilterPill(
                    label = stringResource(AMMR.strings.profile_watchtime_last_90),
                    isSelected = selectedPeriod == WatchTimePeriod.LAST_90_DAYS,
                    onClick = { onSelectPeriod(WatchTimePeriod.LAST_90_DAYS) },
                )
                ProfileFilterPill(
                    label = stringResource(AMMR.strings.profile_watchtime_last_year),
                    isSelected = selectedPeriod == WatchTimePeriod.LAST_YEAR,
                    onClick = { onSelectPeriod(WatchTimePeriod.LAST_YEAR) },
                )
            }
        }

        item(key = "wt_total_card") {
            StatCardSurface(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = summary.formattedTotalTime,
                    color = Color.White,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = periodSubtitle,
                    color = HomeTextSecondary,
                    fontSize = 13.sp,
                )
            }
        }

        item(key = "wt_counts_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatCardSurface(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summary.titlesCount.toString(),
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "titles on device",
                        color = HomeTextSecondary,
                        fontSize = 12.5.sp,
                    )
                }
                StatCardSurface(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summary.finishedCount.toString(),
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "finished",
                        color = HomeTextSecondary,
                        fontSize = 12.5.sp,
                    )
                }
            }
        }

        item(key = "wt_completion_row") {
            Row(modifier = Modifier.fillMaxWidth()) {
                StatCardSurface(modifier = Modifier.fillMaxWidth(0.49f)) {
                    Text(
                        text = "${summary.avgCompletionPercent}%",
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "avg completion",
                        color = HomeTextSecondary,
                        fontSize = 12.5.sp,
                    )
                }
            }
        }

        if (summary.mostWatched.isNotEmpty()) {
            item(key = "wt_most_watched") {
                StatCardSurface(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(AMMR.strings.profile_watchtime_most_watched),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        summary.mostWatched.forEachIndexed { index, item ->
                            MostWatchedRow(
                                rank = index + 1,
                                item = item,
                                onClick = { onClickMostWatched(item.animeId) },
                            )
                        }
                    }
                }
            }
        }

        item(key = "wt_footer") {
            Text(
                text = stringResource(AMMR.strings.profile_watchtime_footer),
                color = HomeTextSecondary,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = 96.dp),
            )
        }
    }
}

@Composable
private fun MostWatchedRow(
    rank: Int,
    item: MostWatchedItem,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = rank.toString(),
            color = HomeTextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(20.dp),
        )
        Box(
            modifier = Modifier
                .width(40.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(6.dp))
                .background(KurosawCardBg),
        ) {
            PosterCardAsyncImage(
                primaryUrl = item.coverUrl,
                fallbackUrl = null,
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "up to episode ${item.maxEpisodeNumber} · ${item.durationLabel}",
                color = HomeTextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(item.shareFraction.coerceIn(0.04f, 1f))
                            .clip(CircleShape)
                            .background(ProfileWatchAccent),
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "${item.sharePercent}%",
                    color = HomeTextSecondary,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun StatCardSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ProfileCardBg,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.07f)),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            content()
        }
    }
}

@Composable
private fun ProfileFilterPill(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (isSelected) Color.White else ProfileCardBg,
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.14f),
        ),
    ) {
        Text(
            text = label,
            color = if (isSelected) HomeBackground else Color.White,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun ProfileEmptyBox(
    icon: ImageVector,
    title: String,
    subtitle: String,
    ctaLabel: String,
    onCta: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ProfileCardBg,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.07f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 20.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 42.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color(0xFF9EA2AE),
                modifier = Modifier.size(34.dp),
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = subtitle,
                color = HomeTextSecondary,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(22.dp))
            Button(
                onClick = onCta,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = HomeBackground,
                ),
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
            ) {
                Text(
                    text = ctaLabel,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
