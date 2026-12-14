package eu.kanade.presentation.anime

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.util.fastAll
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastMap
import aniyomi.domain.anime.model.SeasonAnime
import eu.kanade.domain.ui.model.RelationDisplayMode
import eu.kanade.presentation.anime.components.AnimeBottomActionMenu
import eu.kanade.presentation.anime.components.EpisodeDownloadAction
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.anime.AnimeViewModel
import eu.kanade.tachiyomi.ui.anime.EpisodeList
import tachiyomi.domain.anime.model.Anime
import tachiyomi.domain.episode.model.Episode
import tachiyomi.domain.library.model.LibraryDisplayMode
import tachiyomi.domain.library.service.LibraryPreferences
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

@Composable
fun AnimeScreen(
    state: AnimeViewModel.State.Success,
    snackbarHostState: SnackbarHostState,
    nextUpdate: Instant?,
    isTabletUi: Boolean,
    isLiked: Boolean = false,
    onToggleLike: () -> Unit = {},
    @Suppress("UNUSED_PARAMETER") episodeSwipeStartAction: LibraryPreferences.EpisodeSwipeAction,
    @Suppress("UNUSED_PARAMETER") episodeSwipeEndAction: LibraryPreferences.EpisodeSwipeAction,
    showNextEpisodeAirTime: Boolean,
    alwaysUseExternalPlayer: Boolean,
    navigateUp: () -> Unit,
    longNavigateUp: () -> Unit,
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
    @Suppress("UNUSED_PARAMETER") onEpisodeSwipe: (EpisodeList.Item, LibraryPreferences.EpisodeSwipeAction) -> Unit,
    onEpisodeSelected: (EpisodeList.Item, Boolean, Boolean) -> Unit,
    onAllEpisodeSelected: (Boolean) -> Unit,
    onInvertSelection: () -> Unit,
    onSeasonClicked: (SeasonAnime) -> Unit,
    onContinueWatchingClicked: ((SeasonAnime) -> Unit)?,
    onRelatedAnimeClicked: (Anime) -> Unit,
    onRelatedAnimeLongClicked: (Anime) -> Unit,
    relatedAnimeDisplayMode: LibraryDisplayMode,
    relationDisplayMode: RelationDisplayMode,
) {
    KurosawExtensionAnimeScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        nextUpdate = nextUpdate,
        isTabletUi = isTabletUi,
        isLiked = isLiked,
        onToggleLike = onToggleLike,
        showNextEpisodeAirTime = showNextEpisodeAirTime,
        alwaysUseExternalPlayer = alwaysUseExternalPlayer,
        navigateUp = navigateUp,
        longNavigateUp = longNavigateUp,
        showFileSize = showFileSize,
        onEpisodeClicked = onEpisodeClicked,
        onDownloadEpisode = onDownloadEpisode,
        downloadProgressProvider = downloadProgressProvider,
        onAddToLibraryClicked = onAddToLibraryClicked,
        onWebViewClicked = onWebViewClicked,
        onWebViewLongClicked = onWebViewLongClicked,
        onTrackingClicked = onTrackingClicked,
        onTagSearch = onTagSearch,
        onFilterButtonClicked = onFilterButtonClicked,
        onRefresh = onRefresh,
        onContinueWatching = onContinueWatching,
        onSearch = onSearch,
        onCoverClicked = onCoverClicked,
        onShareClicked = onShareClicked,
        onDownloadActionClicked = onDownloadActionClicked,
        onEditCategoryClicked = onEditCategoryClicked,
        onEditFetchIntervalClicked = onEditFetchIntervalClicked,
        onMigrateClicked = onMigrateClicked,
        onSettingsClicked = onSettingsClicked,
        onSkipIntroClicked = onSkipIntroClicked,
        onMoreRelatedClicked = onMoreRelatedClicked,
        onEditInfoClicked = onEditInfoClicked,
        onEditNotesClicked = onEditNotesClicked,
        onMultiBookmarkClicked = onMultiBookmarkClicked,
        onMultiFillermarkClicked = onMultiFillermarkClicked,
        onMultiMarkAsSeenClicked = onMultiMarkAsSeenClicked,
        onMarkPreviousAsSeenClicked = onMarkPreviousAsSeenClicked,
        onMultiDeleteClicked = onMultiDeleteClicked,
        onEpisodeSelected = onEpisodeSelected,
        onAllEpisodeSelected = onAllEpisodeSelected,
        onInvertSelection = onInvertSelection,
        onSeasonClicked = onSeasonClicked,
        onContinueWatchingClicked = onContinueWatchingClicked,
        onRelatedAnimeClicked = onRelatedAnimeClicked,
        onRelatedAnimeLongClicked = onRelatedAnimeLongClicked,
        relatedAnimeDisplayMode = relatedAnimeDisplayMode,
        relationDisplayMode = relationDisplayMode,
    )
}

@Composable
internal fun SharedAnimeBottomActionMenu(
    selected: List<EpisodeList.Item>,
    onEpisodeClicked: (Episode, Boolean) -> Unit,
    alwaysUseExternalPlayer: Boolean,
    onMultiBookmarkClicked: (List<Episode>, bookmarked: Boolean) -> Unit,
    onMultiFillermarkClicked: (List<Episode>, fillermarked: Boolean) -> Unit,
    onMultiMarkAsSeenClicked: (List<Episode>, markAsSeen: Boolean) -> Unit,
    onMarkPreviousAsSeenClicked: (Episode) -> Unit,
    onDownloadEpisode: ((List<EpisodeList.Item>, EpisodeDownloadAction) -> Unit)?,
    onMultiDeleteClicked: (List<Episode>) -> Unit,
    fillFraction: Float,
    modifier: Modifier = Modifier,
) {
    AnimeBottomActionMenu(
        visible = selected.isNotEmpty(),
        modifier = modifier.fillMaxWidth(fillFraction),
        onBookmarkClicked = {
            onMultiBookmarkClicked.invoke(selected.fastMap { it.episode }, true)
        }.takeIf { selected.fastAny { !it.episode.bookmark } },
        onRemoveBookmarkClicked = {
            onMultiBookmarkClicked.invoke(selected.fastMap { it.episode }, false)
        }.takeIf { selected.fastAll { it.episode.bookmark } },
        onFillermarkClicked = {
            onMultiFillermarkClicked.invoke(selected.fastMap { it.episode }, true)
        }.takeIf { selected.fastAny { !it.episode.fillermark } },
        onRemoveFillermarkClicked = {
            onMultiFillermarkClicked.invoke(selected.fastMap { it.episode }, false)
        }.takeIf { selected.fastAll { it.episode.fillermark } },
        onMarkAsSeenClicked = {
            onMultiMarkAsSeenClicked(selected.fastMap { it.episode }, true)
        }.takeIf { selected.fastAny { !it.episode.seen } },
        onMarkAsUnseenClicked = {
            onMultiMarkAsSeenClicked(selected.fastMap { it.episode }, false)
        }.takeIf { selected.fastAny { it.episode.seen || it.episode.lastSecondSeen > 0 } },
        onMarkPreviousAsSeenClicked = {
            onMarkPreviousAsSeenClicked(selected[0].episode)
        }.takeIf { selected.size == 1 },
        onDownloadClicked = {
            onDownloadEpisode!!(selected.toList(), EpisodeDownloadAction.START)
        }.takeIf {
            onDownloadEpisode != null && selected.fastAny { it.downloadState != Download.State.DOWNLOADED }
        },
        onDeleteClicked = {
            onMultiDeleteClicked(selected.fastMap { it.episode })
        }.takeIf {
            selected.fastAny { it.downloadState == Download.State.DOWNLOADED }
        },
        onExternalClicked = {
            onEpisodeClicked(selected.fastMap { it.episode }.first(), true)
        }.takeIf { !alwaysUseExternalPlayer && selected.size == 1 },
        onInternalClicked = {
            onEpisodeClicked(selected.fastMap { it.episode }.first(), true)
        }.takeIf { alwaysUseExternalPlayer && selected.size == 1 },
    )
}

internal fun formatTime(milliseconds: Long, useDayFormat: Boolean = false): String {
    val dur = milliseconds.milliseconds

    return if (useDayFormat) {
        dur.toComponents { days, hours, minutes, seconds, _ ->
            "Airing in %02dd %02dh %02dm %02ds".format(days, hours, minutes, seconds)
        }
    } else if (milliseconds > 3600000L) {
        dur.toComponents { _, hours, minutes, seconds, _ ->
            "%d:%02d:%02d".format(hours, minutes, seconds)
        }
    } else {
        dur.toComponents { _, _, minutes, seconds, _ ->
            "%d:%02d".format(minutes, seconds)
        }
    }
}
