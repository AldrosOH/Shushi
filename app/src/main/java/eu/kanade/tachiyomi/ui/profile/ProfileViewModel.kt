package eu.kanade.tachiyomi.ui.profile

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.domain.anime.interactor.UpdateAnime
import eu.kanade.tachiyomi.data.track.anilist.AnilistDiscoveryRepository
import eu.kanade.tachiyomi.data.track.anilist.canonicalContinueTitleKey
import eu.kanade.tachiyomi.data.track.anilist.normalizeAnimeTitle
import eu.kanade.tachiyomi.ui.home.HomeEvent
import eu.kanade.tachiyomi.ui.home.deduplicateHistoryByNormalizedTitle
import eu.kanade.tachiyomi.util.lang.bestFuzzyScore
import eu.kanade.tachiyomi.util.lang.DEFAULT_FUZZY_THRESHOLD
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.anime.interactor.GetLibraryAnime
import tachiyomi.domain.episode.interactor.GetEpisode
import tachiyomi.domain.episode.interactor.GetEpisodesByAnimeId
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.history.interactor.RemoveHistory
import tachiyomi.domain.library.model.LibraryAnime
import tachiyomi.domain.source.service.SourceManager
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class ProfileHistoryEntry(
    val animeId: Long,
    val episodeId: Long,
    val relatedAnimeIds: List<Long>,
    val normalizedTitle: String,
    val title: String,
    val episodeNumber: Double,
    val episodeTitle: String?,
    val sourceBadge: String?,
    val durationLabel: String?,
    val timeAgoLabel: String,
    val dayHeader: String,
    val dayBucket: LocalDate,
    val progressFraction: Float,
    val thumbnailUrl: String?,
    val coverUrl: String?,
)

@Immutable
data class ProfileHistoryGroup(
    val dayHeader: String,
    val items: List<ProfileHistoryEntry>,
)

@Immutable
data class ProfileUiState(
    val selectedSection: ProfileSection = ProfileSection.WATCHLIST,
    val watchlist: List<LibraryAnime> = emptyList(),
    val watchlistFilter: String = "All",
    val totalHistoryCount: Int = 0,
    val historyGroups: List<ProfileHistoryGroup> = emptyList(),
    val historySearchQuery: String = "",
    val likedAnime: List<LikedAnimeEntry> = emptyList(),
    val selectedWatchTimePeriod: WatchTimePeriod = WatchTimePeriod.LAST_90_DAYS,
    val watchTimeSummary: WatchTimeSummary = WatchTimeSummary(),
    val isClearHistoryDialogVisible: Boolean = false,
)

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class ProfileViewModel(
    private val getLibraryAnime: GetLibraryAnime,
    private val getHistory: GetHistory,
    private val removeHistory: RemoveHistory,
    private val getEpisode: GetEpisode,
    private val getEpisodesByAnimeId: GetEpisodesByAnimeId,
    private val sourceManager: SourceManager,
    private val updateAnime: UpdateAnime,
    private val likedAnimeStore: LikedAnimeStore,
    private val anilistRepository: AnilistDiscoveryRepository,
) : ViewModel() {

    private val selectedSection = MutableStateFlow(ProfileSection.WATCHLIST)
    private val watchlistFilter = MutableStateFlow("All")
    private val historySearchQuery = MutableStateFlow("")
    private val selectedPeriod = MutableStateFlow(WatchTimePeriod.LAST_90_DAYS)
    private val clearHistoryDialogVisible = MutableStateFlow(false)
    private val historyThumbCache = ConcurrentHashMap<String, Pair<String?, String?>>()
    private val historyMetaOverrides = MutableStateFlow<Map<String, Pair<String?, String?>>>(emptyMap())
    private val watchTimeInputs = MutableStateFlow<List<WatchTimeAnimeInput>>(emptyList())
    private var historyMetaJob: Job? = null

    private val _events = Channel<HomeEvent>(Channel.UNLIMITED)
    val events: Flow<HomeEvent> = _events.receiveAsFlow()

    private val watchlistFlow = getLibraryAnime.subscribe()
        .catch { error ->
            logcat(LogPriority.ERROR, error) { "Failed to load profile watchlist" }
            emit(emptyList())
        }

    @Suppress("OPT_IN_USAGE")
    private val rawHistoryFlow = getHistory.subscribe("")
        .catch { error ->
            logcat(LogPriority.ERROR, error) { "Failed to load profile history" }
            emit(emptyList())
        }
        .mapLatest { list ->
            val nowMs = System.currentTimeMillis()
            val groups = deduplicateHistoryByNormalizedTitle(list)
            groups.mapNotNull { group ->
                val latest = group.latest
                val seenAtMs = latest.seenAt?.toEpochMilliseconds() ?: return@mapNotNull null
                val episode = getEpisode.await(latest.episodeId)
                val sourceName = sourceManager.get(latest.coverData.sourceId)?.name
                val epNum = episode?.episodeNumber ?: latest.episodeNumber
                val epNumInt = epNum.toInt().coerceAtLeast(1)
                val rawEpName = episode?.name?.trim()?.takeIf {
                    it.isNotEmpty() && !it.equals("Episode $epNumInt", ignoreCase = true)
                }
                val totalMs = episode?.totalSeconds ?: 0
                val lastMs = episode?.lastSecondSeen ?: 0
                val progress = if (totalMs > 0 && lastMs > 0) {
                    (lastMs.toFloat() / totalMs.toFloat()).coerceIn(0.02f, 1f)
                } else if (episode?.seen == true) {
                    1f
                } else {
                    0f
                }
                val durLabel = if (totalMs > 0) {
                    val mins = ((totalMs.toLong() + 30_000L) / 60_000L).coerceAtLeast(1L)
                    formatWatchDurationLabel(mins)
                } else {
                    null
                }
                val thumb = episode?.previewUrl?.takeIf { it.isNotBlank() } ?: latest.coverData.url
                ProfileHistoryEntry(
                    animeId = latest.animeId,
                    episodeId = latest.episodeId,
                    relatedAnimeIds = group.relatedAnimeIds,
                    normalizedTitle = group.normalizedTitle,
                    title = latest.title,
                    episodeNumber = epNum,
                    episodeTitle = rawEpName,
                    sourceBadge = sourceName,
                    durationLabel = durLabel,
                    timeAgoLabel = formatRelativeTimeLabel(seenAtMs, nowMs),
                    dayHeader = formatHistoryDayHeader(seenAtMs, nowMs),
                    dayBucket = historyDayBucketKey(seenAtMs),
                    progressFraction = progress,
                    thumbnailUrl = thumb,
                    coverUrl = latest.coverData.url,
                )
            }
        }

    init {
        observeHistoryMetadataAndWatchTime()
    }

    val state: StateFlow<ProfileUiState> = combine(
        selectedSection,
        watchlistFlow,
        watchlistFilter,
        rawHistoryFlow,
        historyMetaOverrides,
        historySearchQuery,
        likedAnimeStore.liked,
        selectedPeriod,
        watchTimeInputs,
        clearHistoryDialogVisible,
    ) { values ->
        val section = values[0] as ProfileSection

        @Suppress("UNCHECKED_CAST")
        val watchlist = values[1] as List<LibraryAnime>
        val wlFilter = values[2] as String

        @Suppress("UNCHECKED_CAST")
        val historyEntries = values[3] as List<ProfileHistoryEntry>

        @Suppress("UNCHECKED_CAST")
        val metaMap = values[4] as Map<String, Pair<String?, String?>>
        val hQuery = values[5] as String

        @Suppress("UNCHECKED_CAST")
        val liked = values[6] as List<LikedAnimeEntry>
        val period = values[7] as WatchTimePeriod

        @Suppress("UNCHECKED_CAST")
        val wtInputs = values[8] as List<WatchTimeAnimeInput>
        val showClearDialog = values[9] as Boolean

        val enrichedHistory = historyEntries.map { entry ->
            val key = historyMetaKey(entry.normalizedTitle, entry.episodeNumber)
            val override = metaMap[key]
            if (override != null) {
                entry.copy(
                    episodeTitle = entry.episodeTitle ?: override.first,
                    thumbnailUrl = override.second ?: entry.thumbnailUrl,
                )
            } else {
                entry
            }
        }

        val trimmedQuery = hQuery.trim()
        val filteredHistory = if (trimmedQuery.isBlank()) {
            enrichedHistory
        } else {
            enrichedHistory
                .mapNotNull { entry ->
                    val score = bestFuzzyScore(trimmedQuery, entry.title, entry.episodeTitle)
                    if (score >= DEFAULT_FUZZY_THRESHOLD) entry to score else null
                }
                .sortedByDescending { it.second }
                .map { it.first }
        }

        val groupedHistory = filteredHistory
            .groupBy { it.dayBucket to it.dayHeader }
            .entries
            .sortedByDescending { it.key.first }
            .map { (key, items) -> ProfileHistoryGroup(dayHeader = key.second, items = items) }

        val wtSummary = rememberWatchTimeSummary(wtInputs, period)

        ProfileUiState(
            selectedSection = section,
            watchlist = watchlist.distinctBy { canonicalContinueTitleKey(it.anime.title).ifEmpty { "${it.id}" } },
            watchlistFilter = wlFilter,
            totalHistoryCount = historyEntries.size,
            historyGroups = groupedHistory,
            historySearchQuery = hQuery,
            likedAnime = liked,
            selectedWatchTimePeriod = period,
            watchTimeSummary = wtSummary,
            isClearHistoryDialogVisible = showClearDialog,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ProfileUiState(),
    )

    fun selectSection(section: ProfileSection) {
        selectedSection.value = section
    }

    fun selectWatchlistFilter(filter: String) {
        watchlistFilter.value = filter
    }

    fun updateHistoryQuery(query: String) {
        historySearchQuery.value = query
    }

    fun selectWatchTimePeriod(period: WatchTimePeriod) {
        selectedPeriod.value = period
    }

    fun showClearHistoryDialog() {
        clearHistoryDialogVisible.value = true
    }

    fun dismissClearHistoryDialog() {
        clearHistoryDialogVisible.value = false
    }

    fun clearAllHistory() {
        clearHistoryDialogVisible.value = false
        viewModelScope.launch(Dispatchers.IO) {
            removeHistory.awaitAll()
        }
    }

    fun removeHistoryEntry(entry: ProfileHistoryEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            entry.relatedAnimeIds.distinct().forEach { animeId ->
                removeHistory.await(animeId)
            }
        }
    }

    fun removeFromWatchlist(animeId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            updateAnime.awaitUpdateFavorite(animeId, false)
        }
    }

    fun removeLiked(key: String) {
        likedAnimeStore.removeLike(key)
    }

    fun playHistoryEntry(entry: ProfileHistoryEntry) {
        viewModelScope.launch {
            _events.send(HomeEvent.OpenPlayer(animeId = entry.animeId, episodeId = entry.episodeId))
        }
    }

    private var lastWtInputs: List<WatchTimeAnimeInput>? = null
    private var lastWtPeriod: WatchTimePeriod? = null
    private var lastWtSummary: WatchTimeSummary = WatchTimeSummary()

    private fun rememberWatchTimeSummary(
        wtInputs: List<WatchTimeAnimeInput>,
        period: WatchTimePeriod,
    ): WatchTimeSummary {
        if (wtInputs === lastWtInputs && period == lastWtPeriod) {
            return lastWtSummary
        }
        return computeWatchTimeSummary(
            entries = wtInputs,
            windowDays = period.days,
            nowMs = System.currentTimeMillis(),
        ).also {
            lastWtInputs = wtInputs
            lastWtPeriod = period
            lastWtSummary = it
        }
    }

    private fun observeHistoryMetadataAndWatchTime() {
        viewModelScope.launch {
            combine(rawHistoryFlow, watchlistFlow) { historyEntries, watchlist ->
                historyEntries to watchlist
            }.collectLatest { (historyEntries, watchlist) ->
                val inputs = withContext(Dispatchers.IO) {
                    val animeInfoMap = linkedMapOf<Long, Pair<String, String?>>()
                    historyEntries.forEach { entry ->
                        entry.relatedAnimeIds.forEach { id ->
                            animeInfoMap.putIfAbsent(id, entry.title to entry.coverUrl)
                        }
                    }
                    watchlist.forEach { lib ->
                        animeInfoMap.putIfAbsent(lib.anime.id, lib.anime.title to lib.anime.thumbnailUrl)
                    }

                    animeInfoMap.mapNotNull { (animeId, meta) ->
                        val episodes = getEpisodesByAnimeId.await(animeId)
                        val historyRows = getHistory.await(animeId).associateBy { it.episodeId }
                        val mapped = episodes.map { ep ->
                            WatchTimeEpisodeInput(
                                episodeNumber = ep.episodeNumber,
                                seen = ep.seen,
                                lastSecondSeenMs = ep.lastSecondSeen,
                                totalSecondsMs = ep.totalSeconds,
                                seenAtMs = historyRows[ep.id]?.seenAt?.toEpochMilliseconds(),
                            )
                        }
                        if (mapped.none { it.seen || it.lastSecondSeenMs > 0 }) return@mapNotNull null
                        WatchTimeAnimeInput(
                            animeId = animeId,
                            title = meta.first,
                            coverUrl = meta.second,
                            episodes = mapped,
                        )
                    }
                }
                watchTimeInputs.value = inputs

                if (historyEntries.isEmpty()) return@collectLatest
                historyMetaJob?.cancel()
                historyMetaJob = launch(Dispatchers.IO) {
                    val updates = mutableMapOf<String, Pair<String?, String?>>()
                    for (entry in historyEntries) {
                        val key = historyMetaKey(entry.normalizedTitle, entry.episodeNumber)
                        if (historyThumbCache.containsKey(key)) continue
                        val epInt = entry.episodeNumber.toInt().coerceAtLeast(1)
                        val matched = anilistRepository.searchAnime(entry.title).getOrNull()?.let { results ->
                            results.firstOrNull {
                                normalizeAnimeTitle(it.title) == entry.normalizedTitle ||
                                    it.englishTitle?.let { eng -> normalizeAnimeTitle(eng) == entry.normalizedTitle } ==
                                    true ||
                                    it.romajiTitle?.let { rom -> normalizeAnimeTitle(rom) == entry.normalizedTitle } ==
                                    true
                            } ?: results.firstOrNull()
                        }
                        if (matched == null) {
                            historyThumbCache[key] = null to null
                            continue
                        }

                        val meta = try {
                            anilistRepository.getSeasonEpisodesMetadata(matched)
                                .firstOrNull { it.number == epInt }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                        val resolvedTitle = meta?.title?.takeUnless { it.equals("Episode $epInt", ignoreCase = true) }
                        val resolvedThumb = meta?.thumbnail?.takeIf { it.isNotBlank() }
                            ?: matched.bannerImage?.takeIf { it.isNotBlank() }
                        val pair = resolvedTitle to resolvedThumb
                        historyThumbCache[key] = pair
                        if (resolvedTitle != null || resolvedThumb != null) {
                            updates[key] = pair
                        }
                    }
                    if (updates.isNotEmpty()) {
                        historyMetaOverrides.update { it + updates }
                    }
                }
            }
        }
    }

    private fun historyMetaKey(normalizedTitle: String, episodeNumber: Double): String {
        return "${normalizedTitle}_${episodeNumber.toInt().coerceAtLeast(1)}"
    }
}
