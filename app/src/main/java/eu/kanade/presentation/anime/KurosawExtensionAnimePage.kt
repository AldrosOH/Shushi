package eu.kanade.presentation.anime

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import aniyomi.domain.anime.model.AnimeRelationGroup
import aniyomi.domain.anime.model.SeasonAnime
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import eu.kanade.domain.ui.model.RelationDisplayMode
import eu.kanade.presentation.anime.components.EpisodeDownloadAction
import eu.kanade.presentation.anime.components.EpisodeDownloadIndicator
import eu.kanade.presentation.components.relativeDateText
import eu.kanade.presentation.home.DescriptionBlock
import eu.kanade.presentation.home.DetailButtonBorder
import eu.kanade.presentation.home.DetailButtonShape
import eu.kanade.presentation.home.DetailCircleAction
import eu.kanade.presentation.home.DetailDividerColor
import eu.kanade.presentation.home.DetailMetaPill
import eu.kanade.presentation.home.DetailTabHeaderItem
import eu.kanade.presentation.home.DetailsColumnBlock
import eu.kanade.presentation.home.HomeBackground
import eu.kanade.presentation.home.HomeTextSecondary
import eu.kanade.presentation.home.KurosawCardBorderColor
import eu.kanade.presentation.home.KurosawCardShape
import eu.kanade.presentation.home.KurosawSurfaceBg
import eu.kanade.presentation.home.NoInternetPlaceholder
import eu.kanade.presentation.home.PosterCardAsyncImage
import eu.kanade.presentation.home.SeamlessHeroArtwork
import eu.kanade.presentation.home.bottomPosterScrim
import eu.kanade.presentation.util.formatEpisodeNumber
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.model.FetchType
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.anime.AnimeSeasonItem
import eu.kanade.tachiyomi.ui.anime.AnimeViewModel
import eu.kanade.tachiyomi.ui.anime.EpisodeList
import eu.kanade.tachiyomi.util.episode.getNextUnseen
import eu.kanade.tachiyomi.util.system.copyToClipboard
import eu.kanade.tachiyomi.util.system.isInternetAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.ArrowBack
import mihon.icons.materialsymbols.automirroredrounded.FormatListBulleted
import mihon.icons.materialsymbols.automirroredrounded.Label
import mihon.icons.materialsymbols.automirroredrounded.OpenInNew
import mihon.icons.materialsymbols.rounded.Check
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.Download
import mihon.icons.materialsymbols.rounded.Favorite
import mihon.icons.materialsymbols.rounded.FilterList
import mihon.icons.materialsymbols.rounded.FlipToBack
import mihon.icons.materialsymbols.rounded.Info
import mihon.icons.materialsymbols.rounded.MoreVert
import mihon.icons.materialsymbols.rounded.Refresh
import mihon.icons.materialsymbols.rounded.SelectAll
import mihon.icons.materialsymbols.rounded.Share
import mihon.icons.materialsymbols.roundedfilled.Bookmark
import mihon.icons.materialsymbols.roundedfilled.Layers
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.domain.anime.model.Anime
import tachiyomi.domain.episode.model.Episode
import tachiyomi.domain.library.model.LibraryDisplayMode
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.i18n.animiru.AMMR
import tachiyomi.i18n.aniyomi.AYMR
import tachiyomi.presentation.core.components.material.PullRefresh
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.source.local.isLocal
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import mihon.icons.materialsymbols.rounded.Bookmark as OutlinedBookmark
import mihon.icons.materialsymbols.roundedfilled.Favorite as FilledFavorite

private enum class ExtensionDetailTab {
    EPISODES,
    DETAILS,
    RELATED,
}

@Composable
internal fun KurosawExtensionAnimeScreen(
    state: AnimeViewModel.State.Success,
    snackbarHostState: SnackbarHostState,
    @Suppress("UNUSED_PARAMETER") nextUpdate: Instant?,
    isTabletUi: Boolean,
    isLiked: Boolean,
    onToggleLike: () -> Unit,
    showNextEpisodeAirTime: Boolean,
    alwaysUseExternalPlayer: Boolean,
    navigateUp: () -> Unit,
    @Suppress("UNUSED_PARAMETER") longNavigateUp: () -> Unit,
    showFileSize: Boolean,
    onEpisodeClicked: (episode: Episode, alt: Boolean) -> Unit,
    onDownloadEpisode: ((List<EpisodeList.Item>, EpisodeDownloadAction) -> Unit)?,
    downloadProgressProvider: (episodeId: Long) -> Int,
    onAddToLibraryClicked: () -> Unit,
    onWebViewClicked: (() -> Unit)?,
    onWebViewLongClicked: (() -> Unit)?,
    onTrackingClicked: (() -> Unit)?,
    onTagSearch: (String) -> Unit,
    onFilterButtonClicked: () -> Unit,
    onRefresh: () -> Unit,
    onContinueWatching: () -> Unit,
    onSearch: (query: String, global: Boolean) -> Unit,
    onCoverClicked: () -> Unit,
    onShareClicked: (() -> Unit)?,
    onDownloadActionClicked: ((DownloadAction) -> Unit)?,
    onEditCategoryClicked: (() -> Unit)?,
    onEditFetchIntervalClicked: (() -> Unit)?,
    onMigrateClicked: (() -> Unit)?,
    onSettingsClicked: (() -> Unit)?,
    onSkipIntroClicked: (() -> Unit)?,
    onMoreRelatedClicked: (() -> Unit)?,
    onEditInfoClicked: () -> Unit,
    onEditNotesClicked: () -> Unit,
    onMultiBookmarkClicked: (List<Episode>, bookmarked: Boolean) -> Unit,
    onMultiFillermarkClicked: (List<Episode>, fillermarked: Boolean) -> Unit,
    onMultiMarkAsSeenClicked: (List<Episode>, markAsSeen: Boolean) -> Unit,
    onMarkPreviousAsSeenClicked: (Episode) -> Unit,
    onMultiDeleteClicked: (List<Episode>) -> Unit,
    onEpisodeSelected: (EpisodeList.Item, Boolean, Boolean) -> Unit,
    onAllEpisodeSelected: (Boolean) -> Unit,
    onInvertSelection: () -> Unit,
    onSeasonClicked: (SeasonAnime) -> Unit,
    onContinueWatchingClicked: ((SeasonAnime) -> Unit)?,
    onRelatedAnimeClicked: (Anime) -> Unit,
    onRelatedAnimeLongClicked: (Anime) -> Unit,
    @Suppress("UNUSED_PARAMETER") relatedAnimeDisplayMode: LibraryDisplayMode,
    @Suppress("UNUSED_PARAMETER") relationDisplayMode: RelationDisplayMode,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val episodes = remember(state.processedEpisodes) { state.processedEpisodes }
    val seasons = remember(state.processedSeasons) { state.processedSeasons }
    val listItems = remember(state.episodeListItems) { state.episodeListItems }
    val isAnySelected = state.isAnySelected

    var selectedTab by remember(state.anime.id) { mutableStateOf(ExtensionDetailTab.EPISODES) }
    val downloadProvider = remember { context.appGraph.downloadProvider }
    val downloadManager = remember { context.appGraph.downloadManager }

    BackHandler(enabled = isAnySelected) {
        onAllEpisodeSelected(false)
    }

    Scaffold(
        containerColor = HomeBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            SharedAnimeBottomActionMenu(
                selected = state.selectedEpisodes,
                onEpisodeClicked = onEpisodeClicked,
                alwaysUseExternalPlayer = alwaysUseExternalPlayer,
                onMultiBookmarkClicked = onMultiBookmarkClicked,
                onMultiFillermarkClicked = onMultiFillermarkClicked,
                onMultiMarkAsSeenClicked = onMultiMarkAsSeenClicked,
                onMarkPreviousAsSeenClicked = onMarkPreviousAsSeenClicked,
                onDownloadEpisode = onDownloadEpisode,
                onMultiDeleteClicked = onMultiDeleteClicked,
                fillFraction = if (isTabletUi) 0.55f else 1f,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
    ) { _ ->
        PullRefresh(
            refreshing = state.isRefreshingData,
            enabled = !isAnySelected,
            onRefresh = onRefresh,
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(HomeBackground)
                    .navigationBarsPadding(),
            ) {
                val isWide = maxWidth >= 620.dp

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = if (isAnySelected) 96.dp else 36.dp),
                ) {
                    item(key = "ext_detail_hero") {
                        KurosawExtensionDetailHeader(
                            state = state,
                            downloadManager = downloadManager,
                            isWide = isWide,
                            isLiked = isLiked,
                            onBack = navigateUp,
                            onToggleLike = onToggleLike,
                            onAddToLibraryClicked = onAddToLibraryClicked,
                            onContinueWatching = onContinueWatching,
                            onDownloadActionClicked = onDownloadActionClicked,
                            onFilterButtonClicked = onFilterButtonClicked,
                            onShareClicked = onShareClicked,
                            onRefresh = onRefresh,
                            onWebViewClicked = onWebViewClicked,
                            onWebViewLongClicked = onWebViewLongClicked,
                            onTrackingClicked = onTrackingClicked,
                            onTagSearch = onTagSearch,
                            onEditCategoryClicked = onEditCategoryClicked,
                            onEditFetchIntervalClicked = onEditFetchIntervalClicked,
                            onMigrateClicked = onMigrateClicked,
                            onSettingsClicked = onSettingsClicked,
                            onSkipIntroClicked = onSkipIntroClicked,
                            onEditInfoClicked = onEditInfoClicked,
                            onEditNotesClicked = onEditNotesClicked,
                            onCoverClicked = onCoverClicked,
                            onSearchGlobal = { onSearch(state.anime.title, true) },
                        )
                    }

                    stickyHeader(key = "ext_detail_tabs") {
                        Surface(color = HomeBackground) {
                            KurosawExtensionTabBar(
                                selectedTab = selectedTab,
                                isSeasons = state.anime.fetchType == FetchType.Seasons,
                                itemCount = if (state.anime.fetchType == FetchType.Seasons) {
                                    seasons.size
                                } else {
                                    episodes.size
                                },
                                relationCount = state.relatedAnime.sumOf { it.anime.size },
                                onSelectTab = { selectedTab = it },
                            )
                        }
                    }

                    when (selectedTab) {
                        ExtensionDetailTab.EPISODES -> {
                            item(key = "ext_ep_controls") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        onClick = onFilterButtonClicked,
                                        enabled = !isAnySelected,
                                        shape = CircleShape,
                                        color = if (state.filterActive) Color.White else Color(0xFF171820),
                                        border = BorderStroke(
                                            1.dp,
                                            if (state.filterActive) Color.White else Color.White.copy(alpha = 0.08f),
                                        ),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            Icon(
                                                imageVector = MaterialSymbols.Rounded.FilterList,
                                                contentDescription = null,
                                                tint = if (state.filterActive) HomeBackground else Color.White,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Text(
                                                text = if (state.filterActive) "Filtered" else "Filter & Sort",
                                                color = if (state.filterActive) HomeBackground else Color.White,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = CircleShape,
                                        color = Color(0xFF171820),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                                    ) {
                                        val count = if (state.anime.fetchType == FetchType.Seasons) {
                                            seasons.size
                                        } else {
                                            episodes.size
                                        }
                                        val unit = if (state.anime.fetchType == FetchType.Seasons) {
                                            if (count == 1) "Season" else "Seasons"
                                        } else {
                                            if (count == 1) "Episode" else "Episodes"
                                        }
                                        Text(
                                            text = "$count $unit",
                                            color = Color(0xFFB3B7C3),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        )
                                    }

                                    Spacer(modifier = Modifier.weight(1f))

                                    Surface(
                                        onClick = onRefresh,
                                        enabled = !state.isRefreshingData && !isAnySelected,
                                        shape = CircleShape,
                                        color = Color(0xFF171820),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(
                                                imageVector = MaterialSymbols.Rounded.Refresh,
                                                contentDescription = "Refresh",
                                                tint = Color.White,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Text(
                                                text = "Refresh",
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                        }
                                    }
                                }
                            }

                            if (state.anime.fetchType == FetchType.Seasons) {
                                if (seasons.isEmpty() && !state.isRefreshingData) {
                                    item(key = "ext_empty_seasons") {
                                        EmptySourceMediaBlock(
                                            isOffline = !isInternetAvailable(context),
                                            emptyLabel = "No seasons found.",
                                            onRetry = onRefresh,
                                        )
                                    }
                                } else {
                                    items(
                                        items = seasons,
                                        key = { "season_${it.seasonAnime.anime.id}" },
                                    ) { seasonItem ->
                                        KurosawSeasonRowCard(
                                            item = seasonItem,
                                            onClick = { onSeasonClicked(seasonItem.seasonAnime) },
                                            onContinueClick = onContinueWatchingClicked?.let { cb ->
                                                { cb(seasonItem.seasonAnime) }
                                            },
                                        )
                                    }
                                }
                            } else {
                                if (state.airingTime > 0L) {
                                    item(key = "ext_airing_banner") {
                                        var timer by remember { mutableLongStateOf(state.airingTime) }
                                        LaunchedEffect(timer) {
                                            if (timer > 0L) {
                                                delay(1.seconds)
                                                timer -= 1000L
                                            }
                                        }
                                        if (timer > 0L &&
                                            showNextEpisodeAirTime &&
                                            state.anime.status.toInt() != SAnime.COMPLETED
                                        ) {
                                            Surface(
                                                shape = DetailButtonShape,
                                                color = KurosawSurfaceBg,
                                                border = BorderStroke(1.dp, KurosawCardBorderColor),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                            ) {
                                                Text(
                                                    text = "${
                                                        stringResource(
                                                            AYMR.strings.display_mode_episode,
                                                            formatEpisodeNumber(state.airingEpisodeNumber),
                                                        )
                                                    } · ${formatTime(timer, useDayFormat = true)}",
                                                    color = Color(0xFFB3B7C3),
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                )
                                            }
                                        }
                                    }
                                }

                                if (listItems.isEmpty() && !state.isRefreshingData) {
                                    item(key = "ext_empty_episodes") {
                                        EmptySourceMediaBlock(
                                            isOffline = !isInternetAvailable(context),
                                            emptyLabel = "No episodes found.",
                                            onRetry = onRefresh,
                                        )
                                    }
                                } else {
                                    items(
                                        items = listItems,
                                        key = { item ->
                                            when (item) {
                                                is EpisodeList.MissingCount -> "missing_${item.id}"
                                                is EpisodeList.Item -> "ep_${item.id}"
                                            }
                                        },
                                    ) { listItem ->
                                        when (listItem) {
                                            is EpisodeList.MissingCount -> {
                                                val plural = if (listItem.count == 1) "" else "s"
                                                Text(
                                                    text = "··· ${listItem.count} missing episode$plural",
                                                    color = HomeTextSecondary,
                                                    fontSize = 12.sp,
                                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                                )
                                            }
                                            is EpisodeList.Item -> {
                                                KurosawExtensionEpisodeRow(
                                                    anime = state.anime,
                                                    source = state.source,
                                                    item = listItem,
                                                    downloadProvider = downloadProvider,
                                                    showFileSize = showFileSize,
                                                    isAnyEpisodeSelected = isAnySelected,
                                                    showSummaries = state.showSummaries,
                                                    showPreviews = state.showPreviews,
                                                    downloadProgressProvider = downloadProgressProvider,
                                                    onClick = {
                                                        when {
                                                            listItem.selected -> {
                                                                onEpisodeSelected(listItem, false, false)
                                                            }
                                                            isAnySelected -> {
                                                                onEpisodeSelected(listItem, true, false)
                                                            }
                                                            else -> onEpisodeClicked(listItem.episode, false)
                                                        }
                                                    },
                                                    onLongClick = {
                                                        onEpisodeSelected(listItem, !listItem.selected, true)
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    },
                                                    onDownloadClick = onDownloadEpisode?.let { cb ->
                                                        { action -> cb(listOf(listItem), action) }
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        ExtensionDetailTab.DETAILS -> {
                            item(key = "ext_details_tab") {
                                KurosawExtensionOverviewSection(
                                    anime = state.anime,
                                    sourceName = state.source.name,
                                    episodeCount = episodes.size,
                                    isWide = isWide,
                                    onTagSearch = onTagSearch,
                                    onCopyTag = { tag -> context.copyToClipboard(tag, tag) },
                                    onEditNotesClicked = onEditNotesClicked,
                                )
                            }
                        }

                        ExtensionDetailTab.RELATED -> {
                            item(key = "ext_related_header") {
                                if (onMoreRelatedClicked != null) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.End,
                                    ) {
                                        Surface(
                                            onClick = onMoreRelatedClicked,
                                            shape = CircleShape,
                                            color = KurosawSurfaceBg,
                                            border = BorderStroke(1.dp, KurosawCardBorderColor),
                                        ) {
                                            Text(
                                                text = "View all",
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            items(
                                items = state.relatedAnime,
                                key = { "rel_group_${it.name}" },
                            ) { group ->
                                KurosawRelatedGroupSection(
                                    group = group,
                                    onClickAnime = onRelatedAnimeClicked,
                                    onLongClickAnime = onRelatedAnimeLongClicked,
                                )
                            }
                        }
                    }
                }

                if (isAnySelected) {
                    Surface(
                        color = Color(0xEE14161D),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            .fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            IconButton(onClick = { onAllEpisodeSelected(false) }) {
                                Icon(
                                    imageVector = MaterialSymbols.Rounded.Close,
                                    contentDescription = "Clear selection",
                                    tint = Color.White,
                                )
                            }
                            Text(
                                text = "${state.selectedEpisodes.size} selected",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { onAllEpisodeSelected(true) }) {
                                Icon(
                                    imageVector = MaterialSymbols.Rounded.SelectAll,
                                    contentDescription = "Select all",
                                    tint = Color.White,
                                )
                            }
                            IconButton(onClick = onInvertSelection) {
                                Icon(
                                    imageVector = MaterialSymbols.Rounded.FlipToBack,
                                    contentDescription = "Invert selection",
                                    tint = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KurosawExtensionDetailHeader(
    state: AnimeViewModel.State.Success,
    downloadManager: DownloadManager,
    isWide: Boolean,
    isLiked: Boolean,
    onBack: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToLibraryClicked: () -> Unit,
    onContinueWatching: () -> Unit,
    onDownloadActionClicked: ((DownloadAction) -> Unit)?,
    onFilterButtonClicked: () -> Unit,
    onShareClicked: (() -> Unit)?,
    onRefresh: () -> Unit,
    onWebViewClicked: (() -> Unit)?,
    onWebViewLongClicked: (() -> Unit)?,
    onTrackingClicked: (() -> Unit)?,
    onTagSearch: (String) -> Unit,
    onEditCategoryClicked: (() -> Unit)?,
    onEditFetchIntervalClicked: (() -> Unit)?,
    onMigrateClicked: (() -> Unit)?,
    onSettingsClicked: (() -> Unit)?,
    onSkipIntroClicked: (() -> Unit)?,
    onEditInfoClicked: () -> Unit,
    onEditNotesClicked: () -> Unit,
    onCoverClicked: () -> Unit,
    onSearchGlobal: () -> Unit,
) {
    val context = LocalContext.current
    val anime = state.anime
    val backdropUrl = anime.backgroundUrl?.takeIf { it.isNotBlank() } ?: anime.thumbnailUrl
    val heroHeight = if (isWide) 460.dp else 410.dp
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showDownloadMenu by remember { mutableStateOf(false) }

    val backdropRequest = remember(backdropUrl, anime.coverLastModified, context) {
        ImageRequest.Builder(context)
            .data(backdropUrl)
            .memoryCacheKey("ext_hero_${anime.id}_$backdropUrl")
            .diskCacheKey("ext_hero_${anime.id}_$backdropUrl")
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .crossfade(true)
            .build()
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight)
                .background(HomeBackground),
        ) {
            SeamlessHeroArtwork(
                model = backdropRequest,
                contentDescription = anime.title,
                alignment = BiasAlignment(0f, -0.50f),
                blurRadius = 26.dp,
                topVignetteAlpha = 0.28f,
                fadeStartFraction = 0.36f,
                blurStartFraction = 0.40f,
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(onClick = onCoverClicked),
            )

            // Bottom-left title matching AniList detail page
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Text(
                    text = anime.title,
                    color = Color.White,
                    fontSize = if (isWide) 28.sp else 24.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = if (isWide) 33.sp else 29.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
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

            // Circular frosted overflow menu button
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(end = 16.dp, top = 10.dp),
            ) {
                Surface(
                    onClick = { showOverflowMenu = true },
                    shape = CircleShape,
                    color = Color(0x9914161D),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = MaterialSymbols.Rounded.MoreVert,
                            contentDescription = "More options",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                DropdownMenu(
                    expanded = showOverflowMenu,
                    onDismissRequest = { showOverflowMenu = false },
                    offset = DpOffset(0.dp, 6.dp),
                    containerColor = KurosawSurfaceBg,
                ) {
                    OverflowOptionItem("Refresh from source") {
                        showOverflowMenu = false
                        onRefresh()
                    }
                    if (onTrackingClicked != null) {
                        val label = if (state.trackingCount > 0) {
                            "Tracking (${state.trackingCount})"
                        } else {
                            "Tracking"
                        }
                        OverflowOptionItem(label) {
                            showOverflowMenu = false
                            onTrackingClicked()
                        }
                    }
                    if (onWebViewClicked != null) {
                        OverflowOptionItem("Open in WebView") {
                            showOverflowMenu = false
                            onWebViewClicked()
                        }
                    }
                    if (onEditCategoryClicked != null) {
                        OverflowOptionItem("Categories") {
                            showOverflowMenu = false
                            onEditCategoryClicked()
                        }
                    }
                    if (onMigrateClicked != null) {
                        OverflowOptionItem("Migrate") {
                            showOverflowMenu = false
                            onMigrateClicked()
                        }
                    }
                    if (onSkipIntroClicked != null) {
                        OverflowOptionItem("Skip intro length") {
                            showOverflowMenu = false
                            onSkipIntroClicked()
                        }
                    }
                    OverflowOptionItem("Edit info") {
                        showOverflowMenu = false
                        onEditInfoClicked()
                    }
                    OverflowOptionItem("Edit notes") {
                        showOverflowMenu = false
                        onEditNotesClicked()
                    }
                    OverflowOptionItem("Cover & artwork") {
                        showOverflowMenu = false
                        onCoverClicked()
                    }
                    if (onSettingsClicked != null) {
                        OverflowOptionItem("Source settings") {
                            showOverflowMenu = false
                            onSettingsClicked()
                        }
                    }
                    if (onEditFetchIntervalClicked != null) {
                        OverflowOptionItem("Update interval") {
                            showOverflowMenu = false
                            onEditFetchIntervalClicked()
                        }
                    }
                    OverflowOptionItem("Search across sources") {
                        showOverflowMenu = false
                        onSearchGlobal()
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Metadata capsule pills row (Source, Status, Count, Genres)
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DetailMetaPill {
                Text(
                    text = state.source.name,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            formatLocalStatus(anime.status)?.let { statusLabel ->
                DetailMetaPill {
                    Text(
                        text = statusLabel,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            val count = if (anime.fetchType == FetchType.Seasons) {
                state.seasons.size
            } else {
                state.episodes.size
            }
            if (count > 0) {
                val unit = if (anime.fetchType == FetchType.Seasons) {
                    if (count == 1) "Season" else "Seasons"
                } else {
                    if (count == 1) "Episode" else "Episodes"
                }
                DetailMetaPill {
                    Text(
                        text = "$count $unit",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            anime.genre.orEmpty().take(4).forEach { genre ->
                Surface(
                    onClick = { onTagSearch(genre) },
                    shape = CircleShape,
                    color = Color(0xFF1A1C23),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                ) {
                    Text(
                        text = genre,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // Expandable synopsis + More/Less toggle
        val cleanSynopsis = remember(anime.description) {
            anime.description.orEmpty()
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
                    .padding(horizontal = 16.dp),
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

        // Full-width white circular pill "Watch now" / "Continue Ep X" button
        val rawEpisodes = remember(state.episodes) { state.episodes.map { it.episode } }
        val nextUnseen = remember(rawEpisodes, downloadManager) {
            rawEpisodes.getNextUnseen(state.anime, downloadManager)
        }
        val hasProgress = remember(rawEpisodes) {
            rawEpisodes.any { it.seen || it.lastSecondSeen > 0 }
        }
        val ctaLabel = when {
            nextUnseen != null && hasProgress -> "Continue Ep ${formatEpisodeNumber(nextUnseen.episodeNumber)}"
            nextUnseen != null -> "Watch now"
            anime.fetchType == FetchType.Seasons -> "Browse seasons"
            else -> "Watch now"
        }

        Button(
            onClick = onContinueWatching,
            enabled = anime.fetchType == FetchType.Seasons || state.episodes.isNotEmpty(),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.White,
                contentColor = HomeBackground,
                disabledContainerColor = Color.White.copy(alpha = 0.45f),
                disabledContentColor = HomeBackground,
            ),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 0.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(50.dp),
        ) {
            Icon(
                imageVector = MaterialSymbols.RoundedFilled.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = ctaLabel,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Centered circular action icons row: Like, Watchlist Bookmark, Download, Filter, Share/WebView
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DetailCircleAction(
                highlighted = isLiked,
                onClick = onToggleLike,
            ) {
                Icon(
                    imageVector = if (isLiked) {
                        MaterialSymbols.RoundedFilled.FilledFavorite
                    } else {
                        MaterialSymbols.Rounded.Favorite
                    },
                    contentDescription = "Like",
                    tint = if (isLiked) Color(0xFFFF4D6D) else Color.White,
                    modifier = Modifier.size(19.dp),
                )
            }

            DetailCircleAction(
                highlighted = anime.favorite,
                onClick = onAddToLibraryClicked,
            ) {
                Icon(
                    imageVector = if (anime.favorite) {
                        MaterialSymbols.RoundedFilled.Bookmark
                    } else {
                        MaterialSymbols.Rounded.OutlinedBookmark
                    },
                    contentDescription = if (anime.favorite) {
                        stringResource(AMMR.strings.home_in_watchlist)
                    } else {
                        stringResource(AMMR.strings.home_to_watch)
                    },
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }

            if (onDownloadActionClicked != null) {
                Box {
                    DetailCircleAction(onClick = { showDownloadMenu = true }) {
                        Icon(
                            imageVector = MaterialSymbols.Rounded.Download,
                            contentDescription = "Download",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = showDownloadMenu,
                        onDismissRequest = { showDownloadMenu = false },
                        containerColor = KurosawSurfaceBg,
                    ) {
                        DownloadActionOption("Next 1 episode") {
                            showDownloadMenu = false
                            onDownloadActionClicked(DownloadAction.NEXT_1_EPISODE)
                        }
                        DownloadActionOption("Next 5 episodes") {
                            showDownloadMenu = false
                            onDownloadActionClicked(DownloadAction.NEXT_5_EPISODES)
                        }
                        DownloadActionOption("Next 10 episodes") {
                            showDownloadMenu = false
                            onDownloadActionClicked(DownloadAction.NEXT_10_EPISODES)
                        }
                        DownloadActionOption("Next 25 episodes") {
                            showDownloadMenu = false
                            onDownloadActionClicked(DownloadAction.NEXT_25_EPISODES)
                        }
                        DownloadActionOption("Unseen episodes") {
                            showDownloadMenu = false
                            onDownloadActionClicked(DownloadAction.UNSEEN_EPISODES)
                        }
                    }
                }
            }

            DetailCircleAction(
                highlighted = state.filterActive,
                onClick = onFilterButtonClicked,
            ) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.FilterList,
                    contentDescription = "Filter & Sort",
                    tint = if (state.filterActive) Color(0xFFFFCA28) else Color.White,
                    modifier = Modifier.size(19.dp),
                )
            }

            if (onShareClicked != null) {
                DetailCircleAction(onClick = onShareClicked) {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.Share,
                        contentDescription = "Share",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp),
                    )
                }
            } else if (onWebViewClicked != null) {
                DetailCircleAction(onClick = onWebViewClicked) {
                    Icon(
                        imageVector = MaterialSymbols.AutoMirroredRounded.OpenInNew,
                        contentDescription = "Open WebView",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
    }
}

@Composable
private fun OverflowOptionItem(
    text: String,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            Text(
                text = text,
                color = Color.White,
                fontSize = 13.sp,
            )
        },
        onClick = onClick,
    )
}

@Composable
private fun DownloadActionOption(
    text: String,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            Text(
                text = text,
                color = Color.White,
                fontSize = 13.sp,
            )
        },
        onClick = onClick,
    )
}

@Composable
private fun KurosawExtensionTabBar(
    selectedTab: ExtensionDetailTab,
    isSeasons: Boolean,
    itemCount: Int,
    relationCount: Int,
    onSelectTab: (ExtensionDetailTab) -> Unit,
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
                selected = selectedTab == ExtensionDetailTab.EPISODES,
                icon = { tint ->
                    Icon(
                        imageVector = MaterialSymbols.AutoMirroredRounded.FormatListBulleted,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(17.dp),
                    )
                },
                label = if (isSeasons) "Seasons" else stringResource(AMMR.strings.detail_tab_episodes),
                count = itemCount.takeIf { it > 0 },
                onClick = { onSelectTab(ExtensionDetailTab.EPISODES) },
            )
            DetailTabHeaderItem(
                selected = selectedTab == ExtensionDetailTab.DETAILS,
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
                onClick = { onSelectTab(ExtensionDetailTab.DETAILS) },
            )
            if (relationCount > 0) {
                DetailTabHeaderItem(
                    selected = selectedTab == ExtensionDetailTab.RELATED,
                    icon = { tint ->
                        Icon(
                            imageVector = MaterialSymbols.RoundedFilled.Layers,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(17.dp),
                        )
                    },
                    label = "Related",
                    count = relationCount,
                    onClick = { onSelectTab(ExtensionDetailTab.RELATED) },
                )
            }
        }
        HorizontalDivider(color = DetailDividerColor)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KurosawExtensionEpisodeRow(
    anime: Anime,
    source: AnimeSource,
    item: EpisodeList.Item,
    downloadProvider: DownloadProvider,
    showFileSize: Boolean,
    isAnyEpisodeSelected: Boolean,
    showSummaries: Boolean,
    showPreviews: Boolean,
    downloadProgressProvider: (episodeId: Long) -> Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDownloadClick: ((EpisodeDownloadAction) -> Unit)?,
) {
    val context = LocalContext.current
    val ep = item.episode
    val sourceName = source.name
    var resolvedFileSize by remember(item.id, item.downloadState) { mutableStateOf(item.fileSize) }

    LaunchedEffect(item.id, item.downloadState, showFileSize) {
        if (showFileSize && item.downloadState == Download.State.DOWNLOADED && resolvedFileSize == null) {
            withContext(Dispatchers.IO) {
                val size = downloadProvider.getEpisodeFileSize(
                    ep.name,
                    ep.url,
                    ep.scanlator,
                    anime.ogTitle,
                    source,
                )
                resolvedFileSize = size
                item.fileSize = size
            }
        }
    }

    val thumbUrl = remember(ep.previewUrl, anime.backgroundUrl, anime.thumbnailUrl, showPreviews) {
        ep.previewUrl.takeIf { showPreviews && !it.isNullOrBlank() }
            ?: anime.backgroundUrl?.takeIf { it.isNotBlank() }
            ?: anime.thumbnailUrl
    }
    val thumbRequest = remember(thumbUrl, context) {
        ImageRequest.Builder(context)
            .data(thumbUrl)
            .memoryCacheKey(thumbUrl)
            .diskCacheKey(thumbUrl)
            .crossfade(false)
            .build()
    }

    val epLabel = formatEpisodeNumber(ep.episodeNumber)
    val displayTitle = remember(ep.name, epLabel, anime.displayMode) {
        if (anime.displayMode == Anime.EPISODE_DISPLAY_NUMBER) {
            "Episode $epLabel"
        } else {
            ep.name.ifBlank { "Episode $epLabel" }
        }
    }

    val progressFraction = remember(ep.seen, ep.lastSecondSeen, ep.totalSeconds) {
        when {
            ep.seen -> 1f
            ep.lastSecondSeen > 0 && ep.totalSeconds > 0 -> {
                (ep.lastSecondSeen.toFloat() / ep.totalSeconds.toFloat()).coerceIn(0f, 1f)
            }
            else -> 0f
        }
    }

    val datePart = relativeDateText(ep.dateUpload).takeIf { it.isNotBlank() }
    val progressPart = if (!ep.seen && ep.lastSecondSeen > 0 && ep.totalSeconds > 0) {
        stringResource(
            AYMR.strings.episode_progress,
            formatTime(ep.lastSecondSeen.toLong()),
            formatTime(ep.totalSeconds.toLong()),
        )
    } else {
        null
    }
    val metaLine = remember(datePart, progressPart, ep.scanlator, sourceName, resolvedFileSize) {
        val sizeLabel = resolvedFileSize?.takeIf { it > 0L }?.let {
            android.text.format.Formatter.formatShortFileSize(context, it)
        }
        listOfNotNull(
            progressPart,
            datePart,
            ep.scanlator?.takeIf { it.isNotBlank() },
            sizeLabel,
            if (datePart == null && progressPart == null) sourceName else null,
        ).joinToString(" · ")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (item.selected) Color(0xFF1F2436) else Color.Transparent)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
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
                contentDescription = displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (ep.seen) 0.44f else 0.20f)),
            )

            Surface(
                shape = CircleShape,
                color = Color(0xBA0C0D11),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
            ) {
                Text(
                    text = if (epLabel != "-1") "Ep $epLabel" else sourceName,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }

            if (ep.bookmark || ep.fillermark) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                ) {
                    if (ep.bookmark) {
                        Icon(
                            imageVector = MaterialSymbols.RoundedFilled.Bookmark,
                            contentDescription = "Bookmarked",
                            tint = Color(0xFF60A5FA),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    if (ep.fillermark) {
                        Icon(
                            imageVector = MaterialSymbols.AutoMirroredRounded.Label,
                            contentDescription = "Filler",
                            tint = Color(0xFFFFCA28),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }

            if (progressFraction > 0f && !ep.seen) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.22f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction)
                            .fillMaxHeight()
                            .background(Color.White),
                    )
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!ep.seen && !item.selected) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(Color.White),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = displayTitle,
                    color = if (ep.seen) Color(0xFF7D818E) else Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            val summaryText = ep.summary.takeIf { showSummaries && !it.isNullOrBlank() }
            if (!summaryText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = summaryText,
                    color = Color(0xFF9EA2AE),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (metaLine.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = metaLine,
                    color = Color(0xFF7B7F8C),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (onDownloadClick != null && !isAnyEpisodeSelected && !anime.isLocal()) {
            EpisodeDownloadIndicator(
                enabled = true,
                downloadStateProvider = { item.downloadState },
                downloadProgressProvider = { downloadProgressProvider(item.id) },
                onClick = onDownloadClick,
                fileSize = resolvedFileSize,
            )
        } else if (item.selected) {
            Icon(
                imageVector = MaterialSymbols.Rounded.Check,
                contentDescription = "Selected",
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun KurosawSeasonRowCard(
    item: AnimeSeasonItem,
    onClick: () -> Unit,
    onContinueClick: (() -> Unit)?,
) {
    val context = LocalContext.current
    val seasonAnime = item.seasonAnime
    val thumbUrl = seasonAnime.anime.thumbnailUrl ?: seasonAnime.anime.backgroundUrl
    val thumbRequest = remember(thumbUrl, context) {
        ImageRequest.Builder(context)
            .data(thumbUrl)
            .memoryCacheKey(thumbUrl)
            .diskCacheKey(thumbUrl)
            .crossfade(false)
            .build()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(KurosawSurfaceBg)
            .border(1.dp, KurosawCardBorderColor, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(68.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF12141B)),
        ) {
            AsyncImage(
                model = thumbRequest,
                contentDescription = seasonAnime.anime.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = seasonAnime.anime.title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            val meta = listOfNotNull(
                if (seasonAnime.totalCount > 0L) "${seasonAnime.seenCount}/${seasonAnime.totalCount} watched" else null,
                item.downloadCount.takeIf { it > 0L }?.let { "$it downloaded" },
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    color = HomeTextSecondary,
                    fontSize = 12.sp,
                )
            }
        }

        if (onContinueClick != null && item.showContinueOverlay && !seasonAnime.seen) {
            Surface(
                onClick = onContinueClick,
                shape = CircleShape,
                color = Color.White,
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = MaterialSymbols.RoundedFilled.PlayArrow,
                        contentDescription = "Continue",
                        tint = HomeBackground,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun KurosawExtensionOverviewSection(
    anime: Anime,
    sourceName: String,
    episodeCount: Int,
    isWide: Boolean,
    onTagSearch: (String) -> Unit,
    onCopyTag: (String) -> Unit,
    onEditNotesClicked: () -> Unit,
) {
    val rows = remember(anime, sourceName, episodeCount) {
        listOfNotNull(
            "Source" to sourceName,
            formatLocalStatus(anime.status)?.let { "Status" to it },
            episodeCount.takeIf { it > 0 }?.let { "Episodes" to it.toString() },
            anime.author?.takeIf { it.isNotBlank() }?.let { "Author" to it },
            anime.artist?.takeIf { it.isNotBlank() && it != anime.author }?.let { "Artist" to it },
            anime.genre?.takeIf { it.isNotEmpty() }?.let { "Genres" to it.joinToString(", ") },
            anime.ogTitle.takeIf { it != anime.title && it.isNotBlank() }?.let { "Original Title" to it },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (isWide) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                DetailsColumnBlock(rows = rows, modifier = Modifier.weight(0.38f))
                DescriptionBlock(
                    description = anime.description.orEmpty(),
                    modifier = Modifier.weight(0.62f),
                )
            }
        } else {
            DetailsColumnBlock(rows = rows, modifier = Modifier.fillMaxWidth())
            DescriptionBlock(
                description = anime.description.orEmpty(),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        val genres = anime.genre.orEmpty()
        if (genres.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Genres",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    genres.forEach { tag ->
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF1A1C23),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                            modifier = Modifier.combinedClickable(
                                onClick = { onTagSearch(tag) },
                                onLongClick = { onCopyTag(tag) },
                            ),
                        ) {
                            Text(
                                text = tag,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Personal Notes",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Surface(
                onClick = onEditNotesClicked,
                shape = DetailButtonShape,
                color = KurosawSurfaceBg,
                border = BorderStroke(1.dp, DetailButtonBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = anime.notes.takeIf { it.isNotBlank() } ?: "Tap to add notes",
                    color = if (anime.notes.isNotBlank()) Color(0xFFD2D6E0) else HomeTextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KurosawRelatedGroupSection(
    group: AnimeRelationGroup,
    onClickAnime: (Anime) -> Unit,
    onLongClickAnime: (Anime) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = group.name,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(
                items = group.anime,
                key = { "rel_anime_${it.id}" },
            ) { relAnime ->
                Box(
                    modifier = Modifier
                        .width(114.dp)
                        .aspectRatio(2f / 3f)
                        .clip(KurosawCardShape)
                        .background(KurosawSurfaceBg)
                        .border(1.dp, KurosawCardBorderColor, KurosawCardShape)
                        .combinedClickable(
                            onClick = { onClickAnime(relAnime) },
                            onLongClick = { onLongClickAnime(relAnime) },
                        ),
                ) {
                    PosterCardAsyncImage(
                        primaryUrl = relAnime.thumbnailUrl,
                        fallbackUrl = relAnime.backgroundUrl,
                        contentDescription = relAnime.title,
                        modifier = Modifier
                            .fillMaxSize()
                            .bottomPosterScrim(),
                    )
                    Text(
                        text = relAnime.title,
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
        }
    }
}

@Composable
private fun EmptySourceMediaBlock(
    isOffline: Boolean,
    emptyLabel: String,
    onRetry: () -> Unit,
) {
    if (isOffline) {
        NoInternetPlaceholder(onRetry = onRetry)
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = emptyLabel,
                color = HomeTextSecondary,
                fontSize = 14.sp,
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
                Text(text = "Refresh", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun formatLocalStatus(status: Long): String? = when (status.toInt()) {
    SAnime.ONGOING -> "Ongoing"
    SAnime.COMPLETED -> "Completed"
    SAnime.LICENSED -> "Licensed"
    SAnime.PUBLISHING_FINISHED -> "Finished Publishing"
    SAnime.CANCELLED -> "Cancelled"
    SAnime.ON_HIATUS -> "On Hiatus"
    else -> null
}
