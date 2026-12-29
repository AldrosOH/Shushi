package eu.kanade.tachiyomi.ui.home

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.anime.interactor.UpdateAnime
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.model.FetchType
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.data.track.anilist.AnilistDiscoveryRepository
import eu.kanade.tachiyomi.data.track.anilist.HomeAnilistAnime
import eu.kanade.tachiyomi.data.track.anilist.normalizeAnimeTitle
import eu.kanade.tachiyomi.ui.player.loader.EpisodeLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import mihon.domain.anime.model.toDomainAnime
import mihon.domain.source.interactor.UpdateAnimeFromRemote
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.anime.interactor.GetAnime
import tachiyomi.domain.anime.interactor.NetworkToLocalAnime
import tachiyomi.domain.anime.model.Anime
import tachiyomi.domain.anime.repository.AnimeRepository
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.interactor.SetAnimeCategories
import tachiyomi.domain.episode.interactor.GetEpisodesByAnimeId
import tachiyomi.domain.episode.model.Episode
import tachiyomi.domain.episode.service.getEpisodeSort
import tachiyomi.domain.library.model.LibraryAnime
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.source.model.StubSource
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.source.local.isLocal
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

@Inject
@SingleIn(AppScope::class)
class AnilistSourceStreamHelper(
    private val sourceManager: SourceManager,
    private val sourcePreferences: SourcePreferences,
    private val networkToLocalAnime: NetworkToLocalAnime,
    private val updateAnimeFromRemote: UpdateAnimeFromRemote,
    private val episodeLoader: EpisodeLoader,
    private val updateAnime: UpdateAnime,
    private val getAnime: GetAnime,
    private val animeRepository: AnimeRepository,
    private val getEpisodesByAnimeId: GetEpisodesByAnimeId,
    private val getCategories: GetCategories,
    private val setAnimeCategories: SetAnimeCategories,
    private val libraryPreferences: LibraryPreferences,
    private val anilistRepository: AnilistDiscoveryRepository,
) {
    private val searchDispatcher = Dispatchers.IO.limitedParallelism(6)
    private val autoMatchCache: MutableMap<String, List<SourceStreamMatch>> =
        java.util.Collections.synchronizedMap(
            object : LinkedHashMap<String, List<SourceStreamMatch>>(64, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<SourceStreamMatch>>?): Boolean {
                    return size > MAX_AUTO_MATCH_CACHE_ENTRIES
                }
            },
        )

    suspend fun getInstallableSources(): List<AnimeSource> {
        val enabledLanguages = sourcePreferences.enabledLanguages.get()
        val disabledSources = sourcePreferences.disabledSources.get()
        val pinnedSources = sourcePreferences.pinnedSources.get()
        val allNonStub = sourceManager.getAll()
            .filter { it !is StubSource && !it.isLocal() && "${it.id}" !in disabledSources }

        val languageFiltered = allNonStub.filter { it.lang in enabledLanguages }
        val candidates = if (languageFiltered.isNotEmpty()) languageFiltered else allNonStub

        return candidates.sortedWith(
            compareBy(
                { "${it.id}" !in pinnedSources },
                { "${it.name.lowercase()} (${it.lang})" },
            ),
        )
    }

    suspend fun findLocalWatchlistMatches(
        target: HomeAnilistAnime,
        watchlist: List<LibraryAnime>,
        seasonNumber: Int = 1,
        rootSeriesTitles: List<String> = emptyList(),
    ): List<SourceStreamMatch> {
        val seasonTargets = buildSeasonTargetTitles(target, seasonNumber, rootSeriesTitles)
        val rootNorms = rootSeriesTitles.map(::normalizeTitle).filter { it.isNotBlank() }.toSet()

        return watchlist
            .map { it.anime }
            .mapNotNull { local ->
                val scored = scoreSeasonCandidate(
                    candidateTitle = local.title,
                    seasonTargets = seasonTargets,
                    rootNorms = rootNorms,
                    seasonNumber = seasonNumber,
                    targetAnimeId = target.id,
                    rootAnimeId = null,
                )
                if (scored.score >= 40) {
                    val src = sourceManager.getOrStub(local.source)
                    SourceStreamMatch(
                        anime = local,
                        source = src,
                        matchScore = scored.score + if (!scored.isBaseOnlyMatch) 20 else 0,
                        inWatchlist = true,
                        isBaseSeriesFallback = scored.isBaseOnlyMatch,
                    )
                } else {
                    null
                }
            }
            .sortedByDescending { it.matchScore }
    }

    suspend fun searchSourcesProgressively(
        target: HomeAnilistAnime,
        sources: List<AnimeSource>,
        initialMatches: List<SourceStreamMatch>,
        seasonNumber: Int = 1,
        rootSeriesTitles: List<String> = emptyList(),
        onMatchesUpdated: (List<SourceStreamMatch>) -> Unit,
    ): List<SourceStreamMatch> {
        val matchesMutex = Mutex()
        val accumulated = initialMatches.toMutableList()
        val seenIds = initialMatches.mapTo(HashSet()) { it.anime.id }
        val pinnedSources = sourcePreferences.pinnedSources.get()
        val seasonTargets = buildSeasonTargetTitles(target, seasonNumber, rootSeriesTitles)
        val rootNorms = rootSeriesTitles.map(::normalizeTitle).filter { it.isNotBlank() }.toSet()
        val queryList = buildSeasonSearchQueries(target, seasonNumber, rootSeriesTitles)

        coroutineScope {
            sources.map { source ->
                async(searchDispatcher) {
                    val results = searchSingleSourceWithQueries(source, queryList)
                    if (results.isEmpty() || !isActive) return@async

                    val scored = results.mapNotNull { candidate ->
                        val scoredResult = scoreSeasonCandidate(
                            candidateTitle = candidate.title,
                            seasonTargets = seasonTargets,
                            rootNorms = rootNorms,
                            seasonNumber = seasonNumber,
                            targetAnimeId = target.id,
                            rootAnimeId = null,
                        )
                        if (!scoredResult.isBaseOnlyMatch && scoredResult.score < 45) return@mapNotNull null
                        if (scoredResult.isBaseOnlyMatch && scoredResult.score <= 0) return@mapNotNull null
                        val pinnedBonus = if ("${source.id}" in pinnedSources) 10 else 0
                        SourceStreamMatch(
                            anime = candidate,
                            source = source,
                            matchScore = scoredResult.score + pinnedBonus,
                            inWatchlist = candidate.favorite,
                            isBaseSeriesFallback = scoredResult.isBaseOnlyMatch,
                        )
                    }
                    if (scored.isEmpty()) return@async

                    matchesMutex.withLock {
                        scored.forEach { match ->
                            if (seenIds.add(match.anime.id)) {
                                accumulated.add(match)
                            }
                        }
                        val sorted = accumulated.sortedWith(
                            compareBy<SourceStreamMatch> { it.isBaseSeriesFallback }
                                .thenByDescending { it.matchScore }
                                .thenBy { it.anime.title },
                        )
                        onMatchesUpdated(sorted)
                    }
                }
            }.awaitAll()
        }

        return matchesMutex.withLock {
            accumulated.sortedWith(
                compareBy<SourceStreamMatch> { it.isBaseSeriesFallback }
                    .thenByDescending { it.matchScore }
                    .thenBy { it.anime.title },
            )
        }
    }

    private suspend fun findSeenDbMatches(
        target: HomeAnilistAnime,
        watchlist: List<LibraryAnime>,
        seasonNumber: Int,
        rootSeriesTitles: List<String>,
    ): List<SourceStreamMatch> {
        val seenAnime = try {
            animeRepository.getSeenAnimeNotInLibrary()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        if (seenAnime.isEmpty()) return emptyList()
        val watchlistIds = watchlist.mapTo(HashSet()) { it.anime.id }
        val seasonTargets = buildSeasonTargetTitles(target, seasonNumber, rootSeriesTitles)
        val rootNorms = rootSeriesTitles.map(::normalizeTitle).filter { it.isNotBlank() }.toSet()

        return seenAnime
            .filter { it.id !in watchlistIds }
            .mapNotNull { local ->
                val scored = scoreSeasonCandidate(
                    candidateTitle = local.title,
                    seasonTargets = seasonTargets,
                    rootNorms = rootNorms,
                    seasonNumber = seasonNumber,
                    targetAnimeId = target.id,
                    rootAnimeId = null,
                )
                if (scored.score >= 45) {
                    val src = sourceManager.getOrStub(local.source)
                    SourceStreamMatch(
                        anime = local,
                        source = src,
                        matchScore = scored.score + if (!scored.isBaseOnlyMatch) 15 else 0,
                        inWatchlist = false,
                        isBaseSeriesFallback = scored.isBaseOnlyMatch,
                    )
                } else {
                    null
                }
            }
            .sortedByDescending { it.matchScore }
    }

    suspend fun autoStreamEpisode(
        target: HomeAnilistAnime,
        episodeNumber: Int,
        watchlist: List<LibraryAnime>,
        seasonNumber: Int = 1,
        cumulativeEpisodeOffset: Int = 0,
        rootSeriesTitles: List<String> = emptyList(),
    ): AutoStreamResult {
        val cacheKey = "${target.id}_$seasonNumber"
        val cachedMatches = autoMatchCache[cacheKey].orEmpty()
        val localWatchlistMatches = findLocalWatchlistMatches(
            target = target,
            watchlist = watchlist,
            seasonNumber = seasonNumber,
            rootSeriesTitles = rootSeriesTitles,
        )
        val seenDbMatches = findSeenDbMatches(
            target = target,
            watchlist = watchlist,
            seasonNumber = seasonNumber,
            rootSeriesTitles = rootSeriesTitles,
        )
        val localAndCached = (cachedMatches + localWatchlistMatches + seenDbMatches)
            .distinctBy { it.anime.id }
            .sortedWith(
                compareBy<SourceStreamMatch> { it.isBaseSeriesFallback }
                    .thenByDescending { it.matchScore }
                    .thenBy { it.anime.title },
            )

        // 1. Try instant local/cached source entries before touching network search
        val attemptedIds = ConcurrentHashMap.newKeySet<Long>()
        for (candidate in localAndCached.filter { !it.isBaseSeriesFallback }.take(2)) {
            attemptedIds.add(candidate.anime.id)
            val resolved = resolveSeasonAwareStream(
                match = candidate,
                seasonTarget = target,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                cumulativeEpisodeOffset = cumulativeEpisodeOffset,
                strictSeasonCheck = false,
            )
            if (resolved is StreamResolutionResult.PlayEpisode) {
                return AutoStreamResult.ReadyToPlay(
                    animeId = resolved.animeId,
                    episodeId = resolved.episodeId,
                    hosters = resolved.hosters,
                )
            }
        }

        val sources = getInstallableSources()
        if (sources.isEmpty() && localAndCached.isEmpty()) {
            return AutoStreamResult.FallbackToPicker(
                matches = emptyList(),
                hasInstalledSources = false,
                reason = "NO_SOURCES",
            )
        }

        val pinnedSources = sourcePreferences.pinnedSources.get()
        val hasPinnedSources = sources.any { "${it.id}" in pinnedSources }
        val seasonTargets = buildSeasonTargetTitles(target, seasonNumber, rootSeriesTitles)
        val rootNorms = rootSeriesTitles.map(::normalizeTitle).filter { it.isNotBlank() }.toSet()
        val queryList = buildSeasonSearchQueries(target, seasonNumber, rootSeriesTitles)

        val matchesMutex = Mutex()
        val accumulated = localAndCached.toMutableList()
        val seenIds = localAndCached.mapTo(HashSet()) { it.anime.id }
        val fastWinner = CompletableDeferred<AutoStreamResult.ReadyToPlay?>()

        if (sources.isNotEmpty()) {
            coroutineScope {
                val searchJobs = sources.map { source ->
                    async(searchDispatcher) {
                        val isPinned = "${source.id}" in pinnedSources
                        val results = searchSingleSourceWithQueries(
                            source = source,
                            queries = queryList,
                            earlyStopTargets = seasonTargets,
                        )
                        if (results.isEmpty() || !isActive || fastWinner.isCompleted) return@async

                        val scored = results.mapNotNull { candidate ->
                            val scoredResult = scoreSeasonCandidate(
                                candidateTitle = candidate.title,
                                seasonTargets = seasonTargets,
                                rootNorms = rootNorms,
                                seasonNumber = seasonNumber,
                                targetAnimeId = target.id,
                                rootAnimeId = null,
                            )
                            if (!scoredResult.isBaseOnlyMatch && scoredResult.score < 45) return@mapNotNull null
                            if (scoredResult.isBaseOnlyMatch && scoredResult.score <= 0) return@mapNotNull null
                            val pinnedBonus = if (isPinned) 10 else 0
                            SourceStreamMatch(
                                anime = candidate,
                                source = source,
                                matchScore = scoredResult.score + pinnedBonus,
                                inWatchlist = candidate.favorite,
                                isBaseSeriesFallback = scoredResult.isBaseOnlyMatch,
                            )
                        }
                        if (scored.isEmpty()) return@async

                        val sortedSnapshot = matchesMutex.withLock {
                            scored.forEach { match ->
                                if (seenIds.add(match.anime.id)) {
                                    accumulated.add(match)
                                }
                            }
                            accumulated.sortedWith(
                                compareBy<SourceStreamMatch> { it.isBaseSeriesFallback }
                                    .thenByDescending { it.matchScore }
                                    .thenBy { it.anime.title },
                            )
                        }

                        // Give pinned sources a short 180ms head start before an unpinned source claims early win
                        if (hasPinnedSources && !isPinned) {
                            delay(180L)
                        }
                        if (fastWinner.isCompleted || !isActive) return@async

                        val bestSourceCandidate = scored
                            .filter { !it.isBaseSeriesFallback && it.matchScore >= 65 }
                            .maxByOrNull { it.matchScore }
                            ?: return@async

                        if (!attemptedIds.add(bestSourceCandidate.anime.id)) return@async
                        val resolved = resolveSeasonAwareStream(
                            match = bestSourceCandidate,
                            seasonTarget = target,
                            seasonNumber = seasonNumber,
                            episodeNumber = episodeNumber,
                            cumulativeEpisodeOffset = cumulativeEpisodeOffset,
                            strictSeasonCheck = false,
                        )
                        if (resolved is StreamResolutionResult.PlayEpisode) {
                            autoMatchCache[cacheKey] = sortedSnapshot
                            if (fastWinner.complete(
                                    AutoStreamResult.ReadyToPlay(
                                        animeId = resolved.animeId,
                                        episodeId = resolved.episodeId,
                                        hosters = resolved.hosters,
                                    ),
                                )
                            ) {
                                this@coroutineScope.coroutineContext.cancelChildren()
                            }
                        }
                    }
                }

                launch {
                    searchJobs.awaitAll()
                    if (!fastWinner.isCompleted) {
                        fastWinner.complete(null)
                    }
                }

                val won = fastWinner.await()
                if (won != null) {
                    return@coroutineScope
                }
            }
        }

        if (fastWinner.isCompleted) {
            val won = fastWinner.getCompleted()
            if (won != null) return won
        }

        val allMatches = matchesMutex.withLock {
            accumulated.sortedWith(
                compareBy<SourceStreamMatch> { it.isBaseSeriesFallback }
                    .thenByDescending { it.matchScore }
                    .thenBy { it.anime.title },
            )
        }
        if (allMatches.isNotEmpty()) {
            autoMatchCache[cacheKey] = allMatches
        }

        if (allMatches.isEmpty()) {
            // Fallback: try AniPM alternate titles (e.g. "There Is Also a Hole in the Student Organization!")
            val existingNorms = (seasonTargets + queryList).map(::normalizeTitle).toSet()
            val altTitles = anilistRepository.fetchAnipmAlternateTitles(
                anilistId = target.id,
                idMal = target.idMal,
                queryTitle = target.englishTitle ?: target.title,
            ).filter { normalizeTitle(it) !in existingNorms }

            if (altTitles.isNotEmpty()) {
                val expandedTargets = (seasonTargets + altTitles).distinct()
                val altMatches = coroutineScope {
                    sources.map { source ->
                        async(searchDispatcher) {
                            val isPinned = "${source.id}" in pinnedSources
                            val results = searchSingleSourceWithQueries(
                                source = source,
                                queries = altTitles.take(3),
                                earlyStopTargets = expandedTargets,
                            )
                            results.mapNotNull { candidate ->
                                val scoredResult = scoreSeasonCandidate(
                                    candidateTitle = candidate.title,
                                    seasonTargets = expandedTargets,
                                    rootNorms = rootNorms,
                                    seasonNumber = seasonNumber,
                                    targetAnimeId = target.id,
                                    rootAnimeId = null,
                                )
                                if (!scoredResult.isBaseOnlyMatch && scoredResult.score < 45) return@mapNotNull null
                                if (scoredResult.isBaseOnlyMatch && scoredResult.score <= 0) return@mapNotNull null
                                val pinnedBonus = if (isPinned) 10 else 0
                                SourceStreamMatch(
                                    anime = candidate,
                                    source = source,
                                    matchScore = scoredResult.score + pinnedBonus,
                                    inWatchlist = candidate.favorite,
                                    isBaseSeriesFallback = scoredResult.isBaseOnlyMatch,
                                )
                            }
                        }
                    }.awaitAll().flatten()
                        .distinctBy { it.anime.id }
                        .sortedWith(
                            compareBy<SourceStreamMatch> { it.isBaseSeriesFallback }
                                .thenByDescending { it.matchScore }
                                .thenBy { it.anime.title },
                        )
                }

                if (altMatches.isNotEmpty()) {
                    autoMatchCache[cacheKey] = altMatches
                    for (candidate in altMatches.filter { !it.isBaseSeriesFallback }.take(3)) {
                        val resolved = resolveSeasonAwareStream(
                            match = candidate,
                            seasonTarget = target,
                            seasonNumber = seasonNumber,
                            episodeNumber = episodeNumber,
                            cumulativeEpisodeOffset = cumulativeEpisodeOffset,
                            strictSeasonCheck = false,
                        )
                        if (resolved is StreamResolutionResult.PlayEpisode) {
                            return AutoStreamResult.ReadyToPlay(
                                animeId = resolved.animeId,
                                episodeId = resolved.episodeId,
                                hosters = resolved.hosters,
                            )
                        }
                    }
                    return AutoStreamResult.FallbackToPicker(
                        matches = altMatches,
                        hasInstalledSources = true,
                        reason = "NO_PLAYABLE_EPISODE",
                    )
                }
            }

            return AutoStreamResult.FallbackToPicker(
                matches = emptyList(),
                hasInstalledSources = true,
                reason = "NO_MATCHES",
            )
        }

        // Fallback pass across remaining specific candidates not yet attempted during fast race
        val specificCandidates = allMatches
            .filter { !it.isBaseSeriesFallback && it.anime.id !in attemptedIds }
            .take(3)
        for (candidate in specificCandidates) {
            val resolved = resolveSeasonAwareStream(
                match = candidate,
                seasonTarget = target,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                cumulativeEpisodeOffset = cumulativeEpisodeOffset,
                strictSeasonCheck = false,
            )
            if (resolved is StreamResolutionResult.PlayEpisode) {
                return AutoStreamResult.ReadyToPlay(
                    animeId = resolved.animeId,
                    episodeId = resolved.episodeId,
                    hosters = resolved.hosters,
                )
            }
        }

        // Next, check base-series candidates ONLY if they have FetchType.Seasons or cumulative episode numbers
        val baseCandidates = allMatches.filter { it.isBaseSeriesFallback }.take(2)
        for (candidate in baseCandidates) {
            val resolved = resolveSeasonAwareStream(
                match = candidate,
                seasonTarget = target,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                cumulativeEpisodeOffset = cumulativeEpisodeOffset,
                strictSeasonCheck = true,
            )
            if (resolved is StreamResolutionResult.PlayEpisode) {
                return AutoStreamResult.ReadyToPlay(
                    animeId = resolved.animeId,
                    episodeId = resolved.episodeId,
                    hosters = resolved.hosters,
                )
            }
        }

        // Filter fallback popup so explicit Season 2+ shows prioritize real season matches over Season 1 entries
        val displayMatches = if (seasonNumber > 1) {
            val nonBase = allMatches.filter { !it.isBaseSeriesFallback }
            if (nonBase.isNotEmpty()) nonBase else allMatches
        } else {
            allMatches
        }

        return AutoStreamResult.FallbackToPicker(
            matches = displayMatches,
            hasInstalledSources = true,
            reason = "AUTO_STREAM_FAILED",
        )
    }

    suspend fun resolveWatchlistToggle(
        anime: HomeAnilistAnime,
        watchlist: List<LibraryAnime>,
    ): WatchlistToggleResult {
        val existingLibraryMatch = findLibraryMatch(anime, watchlist)
        if (existingLibraryMatch != null) {
            updateAnime.awaitUpdateFavorite(existingLibraryMatch.anime.id, false)
            return WatchlistToggleResult.Updated(added = false)
        }

        val sources = getInstallableSources()
        if (sources.isEmpty()) {
            return WatchlistToggleResult.NoSourcesInstalled
        }

        val bestMatch = findBestSourceMatch(anime, sources)
            ?: return WatchlistToggleResult.NoSourceMatch

        addAnimeToWatchlist(bestMatch.anime)
        return WatchlistToggleResult.Updated(added = true)
    }

    suspend fun resolveEpisodeToStream(
        match: SourceStreamMatch,
        preferredEpisodeNumber: Int? = null,
        seasonTarget: HomeAnilistAnime? = null,
        seasonNumber: Int = 1,
        cumulativeEpisodeOffset: Int = 0,
    ): StreamResolutionResult {
        if (match.anime.fetchType == FetchType.Seasons && seasonTarget != null && preferredEpisodeNumber != null) {
            return resolveSeasonContainerStream(
                match = match,
                seasonTarget = seasonTarget,
                seasonNumber = seasonNumber,
                episodeNumber = preferredEpisodeNumber,
                strictHosterCheck = false,
            )
        }
        return resolveEpisodeWithHosters(
            match = match,
            preferredEpisodeNumber = preferredEpisodeNumber,
            cumulativeEpisodeOffset = cumulativeEpisodeOffset,
            strictEpisodeMatch = false,
        )
    }

    private suspend fun resolveSeasonAwareStream(
        match: SourceStreamMatch,
        seasonTarget: HomeAnilistAnime,
        seasonNumber: Int,
        episodeNumber: Int,
        cumulativeEpisodeOffset: Int,
        strictSeasonCheck: Boolean,
    ): StreamResolutionResult {
        if (match.anime.fetchType == FetchType.Seasons) {
            return resolveSeasonContainerStream(
                match = match,
                seasonTarget = seasonTarget,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                strictHosterCheck = true,
            )
        }

        if (strictSeasonCheck && seasonNumber > 1) {
            val episodes = ensureSyncedEpisodes(match)
            if (episodes.isEmpty()) return StreamResolutionResult.NoEpisodes

            // Only accept a Season 1/base entry for Season 2+ if it actually has cumulative episodes (e.g. Ep 57)
            // or episodes labeled with the season number (e.g. "S4 E2")
            val cumulativeEpNum = cumulativeEpisodeOffset + episodeNumber
            val matchingEp = episodes.firstOrNull { ep ->
                ep.episodeNumber.toInt() == cumulativeEpNum && cumulativeEpisodeOffset > 0
            } ?: episodes.firstOrNull { ep ->
                episodeNameMatchesSeason(ep.name, seasonNumber, episodeNumber)
            } ?: return StreamResolutionResult.NoEpisodes

            val latestAnime = getAnime.await(match.anime.id) ?: match.anime
            val hosters = fetchHostersWithTimeout(matchingEp, latestAnime, match.source)
            if (hosters.isNullOrEmpty()) {
                return StreamResolutionResult.Error("No streams found")
            }
            return StreamResolutionResult.PlayEpisode(
                animeId = latestAnime.id,
                episodeId = matchingEp.id,
                hosters = hosters,
            )
        }

        return resolveEpisodeWithHosters(
            match = match,
            preferredEpisodeNumber = episodeNumber,
            cumulativeEpisodeOffset = 0,
            strictEpisodeMatch = true,
        )
    }

    private suspend fun resolveSeasonContainerStream(
        match: SourceStreamMatch,
        seasonTarget: HomeAnilistAnime,
        seasonNumber: Int,
        episodeNumber: Int,
        strictHosterCheck: Boolean,
    ): StreamResolutionResult {
        return try {
            var seasons = animeRepository.getAnimeSeasonsById(match.anime.id)
                .sortedBy { it.anime.seasonSourceOrder }
            if (seasons.isEmpty()) {
                withTimeoutOrNull(15.seconds) {
                    updateAnimeFromRemote.awaitSeasonsUpdate(
                        source = match.source,
                        anime = match.anime,
                        fetchDetails = true,
                        fetchSeasons = true,
                        manualFetch = true,
                    )
                }
                seasons = animeRepository.getAnimeSeasonsById(match.anime.id)
                    .sortedBy { it.anime.seasonSourceOrder }
            }
            if (seasons.isEmpty()) return StreamResolutionResult.OpenAnime(match.anime.id)

            val seasonTitles = seasonTarget.searchTitles()
            val arcTargets = seasonTitles.filter { t ->
                !Regex("^.*\\bseason\\s*\\d+$", RegexOption.IGNORE_CASE).matches(normalizeTitle(t))
            }
            val matchedChild = seasons.firstOrNull { child ->
                val childSeason = extractExplicitSeasonNumber(child.anime.title)
                val arcScore = if (seasonNumber > 1) scoreRawTitles(child.anime.title, arcTargets) else 0
                val seasonMismatch =
                    childSeason != null && childSeason != seasonNumber && (seasonNumber == 1 || arcScore < 60)
                !seasonMismatch && scoreRawTitles(child.anime.title, seasonTitles) >= 60
            } ?: seasons.firstOrNull { child ->
                child.anime.seasonNumber.toInt() == seasonNumber
            } ?: seasons.getOrNull(seasonNumber - 1)
                ?: return StreamResolutionResult.OpenAnime(match.anime.id)

            val childMatch = SourceStreamMatch(
                anime = matchedChild.anime,
                source = match.source,
                matchScore = 100,
                inWatchlist = matchedChild.anime.favorite,
            )
            resolveEpisodeWithHosters(
                match = childMatch,
                preferredEpisodeNumber = episodeNumber,
                cumulativeEpisodeOffset = 0,
                strictEpisodeMatch = strictHosterCheck,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to resolve season container ${match.anime.title}" }
            StreamResolutionResult.OpenAnime(match.anime.id)
        }
    }

    private suspend fun ensureSyncedEpisodes(match: SourceStreamMatch): List<Episode> {
        var episodes = getEpisodesByAnimeId.await(match.anime.id, applyScanlatorFilter = true)
        if (episodes.isEmpty()) {
            withTimeoutOrNull(12.seconds) {
                updateAnimeFromRemote.awaitEpisodesUpdate(
                    source = match.source,
                    anime = match.anime,
                    fetchDetails = true,
                    fetchEpisodes = true,
                    manualFetch = true,
                )
            }
            episodes = getEpisodesByAnimeId.await(match.anime.id, applyScanlatorFilter = true)
        }
        return episodes
    }

    private suspend fun resolveEpisodeWithHosters(
        match: SourceStreamMatch,
        preferredEpisodeNumber: Int?,
        cumulativeEpisodeOffset: Int,
        strictEpisodeMatch: Boolean,
    ): StreamResolutionResult {
        if (match.anime.fetchType == FetchType.Seasons) {
            return StreamResolutionResult.OpenAnime(match.anime.id)
        }

        return try {
            var episodes = ensureSyncedEpisodes(match)
            if (episodes.isEmpty()) {
                val updatedAnime = getAnime.await(match.anime.id)
                if (updatedAnime?.fetchType == FetchType.Seasons) {
                    return StreamResolutionResult.OpenAnime(updatedAnime.id)
                }
                return StreamResolutionResult.NoEpisodes
            }

            val latestAnime = getAnime.await(match.anime.id) ?: match.anime
            val sortedEpisodes = episodes.sortedWith(getEpisodeSort(latestAnime, sortDescending = false))
            val targetEpisode = if (preferredEpisodeNumber != null) {
                sortedEpisodes.firstOrNull {
                    kotlin.math.abs(it.episodeNumber - preferredEpisodeNumber.toDouble()) < 0.01
                } ?: sortedEpisodes.firstOrNull { it.episodeNumber.toInt() == preferredEpisodeNumber }
                    ?: sortedEpisodes.firstOrNull {
                        cumulativeEpisodeOffset > 0 &&
                            it.episodeNumber.toInt() == cumulativeEpisodeOffset + preferredEpisodeNumber
                    }
                    ?: if (strictEpisodeMatch || sortedEpisodes.size > 1) {
                        return StreamResolutionResult.NoEpisodes
                    } else {
                        sortedEpisodes.firstOrNull { !it.seen } ?: sortedEpisodes.first()
                    }
            } else {
                sortedEpisodes.firstOrNull { !it.seen } ?: sortedEpisodes.first()
            }

            val hosters = fetchHostersWithTimeout(targetEpisode, latestAnime, match.source)
            if (strictEpisodeMatch && hosters.isNullOrEmpty()) {
                return StreamResolutionResult.Error("No playable streams returned by ${match.source.name}")
            }

            StreamResolutionResult.PlayEpisode(
                animeId = latestAnime.id,
                episodeId = targetEpisode.id,
                hosters = hosters?.takeIf { it.isNotEmpty() },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to stream match ${match.anime.title}" }
            StreamResolutionResult.Error(e.message ?: "ERROR")
        }
    }

    private suspend fun fetchHostersWithTimeout(
        episode: Episode,
        anime: Anime,
        source: AnimeSource,
    ): List<Hoster>? {
        return withTimeoutOrNull(12.seconds) {
            try {
                episodeLoader.getHosters(episode, anime, source)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    fun isInWatchlist(anime: HomeAnilistAnime, watchlistNormalizedTitles: Set<String>): Boolean {
        return anime.isInNormalizedWatchlist(watchlistNormalizedTitles)
    }

    fun normalizeTitle(raw: String): String = normalizeAnimeTitle(raw)

    suspend fun searchCatalogInSources(
        query: String,
        sourceId: Long? = null,
    ): List<ExtensionSearchItem> = coroutineScope {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@coroutineScope emptyList()

        val sources = getInstallableSources().let { all ->
            if (sourceId != null) all.filter { it.id == sourceId } else all
        }
        if (sources.isEmpty()) return@coroutineScope emptyList()

        sources.map { source ->
            async(searchDispatcher) {
                val pageItems = withTimeoutOrNull(12.seconds) {
                    try {
                        val page = source.getSearchAnime(1, trimmed, source.getFilterList())
                        page.animes
                            .take(12)
                            .map { it.toDomainAnime(source.id) }
                            .distinctBy { it.url }
                            .let { networkToLocalAnime(it) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                }.orEmpty()
                pageItems.map { anime ->
                    ExtensionSearchItem(
                        anime = anime,
                        sourceId = source.id,
                        sourceName = source.name,
                    )
                }
            }
        }.awaitAll().flatten()
    }

    private fun buildSeasonSearchQueries(
        target: HomeAnilistAnime,
        seasonNumber: Int,
        rootSeriesTitles: List<String>,
    ): List<String> {
        val seasonTitles = buildSeasonTargetTitles(target, seasonNumber, rootSeriesTitles)
        val strippedRoots = (target.searchTitles() + rootSeriesTitles)
            .map { stripSeasonSuffixForSearch(it) }
            .filter { it.length >= 3 }
        return (seasonTitles + rootSeriesTitles + strippedRoots)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(6)
    }

    private fun buildSeasonTargetTitles(
        target: HomeAnilistAnime,
        seasonNumber: Int,
        rootSeriesTitles: List<String>,
    ): List<String> {
        val base = target.searchTitles().toMutableList()
        if (seasonNumber > 1 && rootSeriesTitles.isNotEmpty()) {
            val primaryRoot = rootSeriesTitles.first()
            val shortRoot = primaryRoot.substringBefore(":").trim()
            // Extract arc suffix if title starts with root prefix (e.g. "Demon Slayer: Kimetsu no Yaiba Hashira Training Arc")
            target.title.removePrefix(primaryRoot).trim(' ', ':', '-', '–').takeIf { it.length >= 4 }?.let { arc ->
                base.add(arc)
                if (shortRoot.isNotBlank() && shortRoot != primaryRoot) {
                    base.add("$shortRoot $arc")
                }
            }
            base.add("$primaryRoot Season $seasonNumber")
            base.add("$primaryRoot $seasonNumber")
            if (shortRoot.isNotBlank() && shortRoot != primaryRoot) {
                base.add("$shortRoot Season $seasonNumber")
                base.add("$shortRoot $seasonNumber")
            }
        }
        return base.distinct()
    }

    private fun scoreSeasonCandidate(
        candidateTitle: String,
        seasonTargets: List<String>,
        rootNorms: Set<String>,
        seasonNumber: Int,
        targetAnimeId: Int,
        rootAnimeId: Int?,
    ): SeasonMatchScore {
        return scoreSeasonAwareCandidate(
            candidateTitle = candidateTitle,
            seasonTargets = seasonTargets,
            rootNorms = rootNorms,
            seasonNumber = seasonNumber,
            targetAnimeId = targetAnimeId,
            rootAnimeId = rootAnimeId,
        )
    }

    private fun extractExplicitSeasonNumber(title: String): Int? = extractSeasonNumberFromTitle(title)

    private fun episodeNameMatchesSeason(epName: String, seasonNumber: Int, episodeNumber: Int): Boolean {
        val regex = Regex("(?:s|season\\s*)0*$seasonNumber\\D+0*$episodeNumber\\b", RegexOption.IGNORE_CASE)
        return regex.containsMatchIn(epName)
    }

    private fun findLibraryMatch(anilistAnime: HomeAnilistAnime, watchlist: List<LibraryAnime>): LibraryAnime? {
        val candidateTitles = anilistAnime.searchTitles().map(::normalizeTitle).toSet()
        return watchlist.firstOrNull { lib ->
            normalizeTitle(lib.anime.title) in candidateTitles
        }
    }

    private suspend fun addAnimeToWatchlist(anime: Anime) {
        if (anime.favorite) return
        val updated = updateAnime.awaitUpdateFavorite(anime.id, true)
        if (!updated) return

        val categories = getCategories.await().filterNot { it.isSystemCategory }
        val defaultCategoryId = libraryPreferences.defaultCategory.get().toLong()
        val defaultCategory = categories.find { it.id == defaultCategoryId }
        when {
            defaultCategory != null -> setAnimeCategories.await(anime.id, listOf(defaultCategory.id))
            defaultCategoryId == 0L || categories.isEmpty() -> setAnimeCategories.await(anime.id, emptyList())
        }
    }

    private suspend fun searchSingleSourceWithQueries(
        source: AnimeSource,
        queries: List<String>,
        earlyStopTargets: List<String>? = null,
    ): List<Anime> {
        val collected = mutableListOf<Anime>()
        val seenUrls = HashSet<String>()
        for (query in queries) {
            val result = withTimeoutOrNull(8.seconds) {
                try {
                    val page = source.getSearchAnime(1, query, source.getFilterList())
                    page.animes
                        .take(10)
                        .map { it.toDomainAnime(source.id) }
                        .distinctBy { it.url }
                        .let { networkToLocalAnime(it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
            }.orEmpty()
            result.forEach { anime ->
                if (seenUrls.add(anime.url)) {
                    collected.add(anime)
                }
            }
            if (!earlyStopTargets.isNullOrEmpty() &&
                result.any { scoreRawTitles(it.title, earlyStopTargets) >= 82 }
            ) {
                break
            }
        }
        return collected
    }

    private suspend fun findBestSourceMatch(
        target: HomeAnilistAnime,
        sources: List<AnimeSource>,
    ): SourceStreamMatch? = coroutineScope {
        val pinnedSources = sourcePreferences.pinnedSources.get()
        sources.take(6).map { source ->
            async(searchDispatcher) {
                searchSingleSourceWithQueries(source, target.searchTitles().take(2)).mapNotNull { candidate ->
                    val score = scoreRawTitles(candidate.title, target.searchTitles())
                    if (score >= 45) {
                        val pinnedBonus = if ("${source.id}" in pinnedSources) 10 else 0
                        SourceStreamMatch(candidate, source, score + pinnedBonus, candidate.favorite)
                    } else {
                        null
                    }
                }.maxByOrNull { it.matchScore }
            }
        }.awaitAll().filterNotNull().maxByOrNull { it.matchScore }
    }

    private fun scoreRawTitles(candidateTitle: String, targets: List<String>): Int {
        return scoreAnimeTitleSimilarity(candidateTitle, targets)
    }

    internal data class SeasonMatchScore(
        val score: Int,
        val isBaseOnlyMatch: Boolean,
    )

    sealed interface WatchlistToggleResult {
        data class Updated(val added: Boolean) : WatchlistToggleResult
        data object NoSourcesInstalled : WatchlistToggleResult
        data object NoSourceMatch : WatchlistToggleResult
    }

    sealed interface StreamResolutionResult {
        data class PlayEpisode(
            val animeId: Long,
            val episodeId: Long,
            val hosters: List<Hoster>? = null,
        ) : StreamResolutionResult
        data class OpenAnime(val animeId: Long) : StreamResolutionResult
        data object NoEpisodes : StreamResolutionResult
        data class Error(val message: String) : StreamResolutionResult
    }

    sealed interface AutoStreamResult {
        data class ReadyToPlay(
            val animeId: Long,
            val episodeId: Long,
            val hosters: List<Hoster>?,
        ) : AutoStreamResult
        data class FallbackToPicker(
            val matches: List<SourceStreamMatch>,
            val hasInstalledSources: Boolean,
            val reason: String,
        ) : AutoStreamResult
    }
}

private val TITLE_MATCH_STOP_WORDS = setOf(
    "the", "an", "of", "in", "on", "at", "to", "for", "and", "or",
    "no", "wa", "ga", "wo", "ni", "de",
    "season", "part", "cour", "tv", "ova", "ona", "sub", "dub",
)

internal fun scoreAnimeTitleSimilarity(candidateTitle: String, targets: List<String>): Int {
    val normCandidate = normalizeAnimeTitle(candidateTitle)
    if (normCandidate.isBlank()) return 0

    var best = 0
    for (target in targets) {
        val normTarget = normalizeAnimeTitle(target)
        if (normTarget.isBlank()) continue

        val minLen = minOf(normCandidate.length, normTarget.length)
        val maxLen = maxOf(normCandidate.length, normTarget.length).coerceAtLeast(1)
        val lengthRatio = minLen.toFloat() / maxLen.toFloat()

        val cTokens = normCandidate.split(" ").filter { it.length > 1 && it !in TITLE_MATCH_STOP_WORDS }.toSet()
        val tTokens = normTarget.split(" ").filter { it.length > 1 && it !in TITLE_MATCH_STOP_WORDS }.toSet()
        val sharesMeaningfulToken = cTokens.intersect(tTokens).isNotEmpty()

        val score = when {
            normCandidate == normTarget -> 100
            (normCandidate.startsWith("$normTarget ") || normTarget.startsWith("$normCandidate ")) &&
                sharesMeaningfulToken -> 82
            (normCandidate.startsWith(normTarget) || normTarget.startsWith(normCandidate)) &&
                lengthRatio >= 0.55f && sharesMeaningfulToken -> 78
            (normCandidate.contains(normTarget) || normTarget.contains(normCandidate)) &&
                minLen >= 6 && lengthRatio >= 0.55f && sharesMeaningfulToken -> 65
            cTokens.isNotEmpty() && tTokens.isNotEmpty() -> {
                val overlap = cTokens.intersect(tTokens).size
                val union = cTokens.union(tTokens).size
                val ratio = overlap.toFloat() / union.toFloat()
                if (overlap >= 1 && ratio >= 0.6f) (ratio * 60).toInt() else 0
            }
            else -> 0
        }
        if (score > best) best = score
    }
    return best
}

private val EXPLICIT_SEASON_REGEX = Regex(
    "\\b(?:season|s)\\s*(\\d+)\\b|\\b(\\d+)(?:st|nd|rd|th)\\s+season\\b",
    RegexOption.IGNORE_CASE,
)
private val TRAILING_SEQUEL_DIGIT_REGEX = Regex("\\s+([02-9])(?:\\s*(?:sub|dub|subbed|dubbed|tv))?$")
private val TRAILING_ROMAN_SEASON_REGEX = Regex(
    "\\s+(ii|iii|iv|v|vi)(?:\\s*(?:sub|dub|subbed|dubbed|tv))?$",
    RegexOption.IGNORE_CASE,
)
private val EXPLICIT_PART_COUR_REGEX = Regex("\\b(?:part|cour)\\s*([2-9]\\d*)\\b", RegexOption.IGNORE_CASE)
private val NON_TV_ENTRY_REGEX = Regex("\\b(?:movie|film|ova|ona|special|recap)\\b", RegexOption.IGNORE_CASE)

private fun stripSeasonSuffixForSearch(title: String): String {
    return title
        .replace(EXPLICIT_SEASON_REGEX, "")
        .replace(TRAILING_ROMAN_SEASON_REGEX, "")
        .replace(Regex("\\s+(?:part|cour)\\s*\\d+\\b", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s+"), " ")
        .trim(' ', ':', '-', '–', '—')
}

internal fun extractSeasonNumberFromTitle(title: String): Int? {
    EXPLICIT_SEASON_REGEX.find(title)?.let { match ->
        return (match.groupValues[1].ifBlank { match.groupValues[2] }).toIntOrNull()
    }
    TRAILING_ROMAN_SEASON_REGEX.find(title.trim())?.groupValues?.getOrNull(1)?.lowercase()?.let { roman ->
        return when (roman) {
            "ii" -> 2
            "iii" -> 3
            "iv" -> 4
            "v" -> 5
            "vi" -> 6
            else -> null
        }
    }
    return null
}

internal fun scoreSeasonAwareCandidate(
    candidateTitle: String,
    seasonTargets: List<String>,
    rootNorms: Set<String>,
    seasonNumber: Int,
    targetAnimeId: Int = 0,
    rootAnimeId: Int? = null,
): AnilistSourceStreamHelper.SeasonMatchScore {
    val normCandidate = normalizeAnimeTitle(candidateTitle)
    if (normCandidate.isBlank()) return AnilistSourceStreamHelper.SeasonMatchScore(0, false)

    val effectiveSeasonNumber = if (seasonNumber == 1) {
        seasonTargets.firstNotNullOfOrNull(::extractSeasonNumberFromTitle)?.takeIf { it > 1 } ?: seasonNumber
    } else {
        seasonNumber
    }

    val arcTargets = if (effectiveSeasonNumber > 1) {
        seasonTargets.filter { target ->
            val normTarget = normalizeAnimeTitle(target)
            normTarget !in rootNorms &&
                !Regex("^.*\\bseason\\s*\\d+$", RegexOption.IGNORE_CASE).matches(normTarget)
        }
    } else {
        emptyList()
    }
    val arcSpecificScore = if (arcTargets.isNotEmpty()) {
        scoreAnimeTitleSimilarity(candidateTitle, arcTargets)
    } else {
        0
    }

    val candSeason = extractSeasonNumberFromTitle(candidateTitle)
    if (candSeason != null && candSeason != effectiveSeasonNumber &&
        (effectiveSeasonNumber == 1 || arcSpecificScore < 60)
    ) {
        return AnilistSourceStreamHelper.SeasonMatchScore(0, false)
    }

    // Reject movie/OVA/special entries when matching a TV series season (unless target itself says so)
    val candNonTv = NON_TV_ENTRY_REGEX.find(normCandidate)?.value?.lowercase()
    if (candNonTv != null) {
        val targetHasSameTag = seasonTargets.any { target ->
            NON_TV_ENTRY_REGEX.containsMatchIn(normalizeAnimeTitle(target))
        }
        if (!targetHasSameTag) {
            return AnilistSourceStreamHelper.SeasonMatchScore(0, false)
        }
    }

    // Reject mismatched trailing sequel/prequel digit (including "0" like "Jujutsu Kaisen 0" vs Season 3)
    val trailingDigit = TRAILING_SEQUEL_DIGIT_REGEX.find(normCandidate)?.groupValues?.getOrNull(1)?.toIntOrNull()
    if (trailingDigit != null && trailingDigit != effectiveSeasonNumber) {
        val targetHasSameTrailingDigit = seasonTargets.any { target ->
            TRAILING_SEQUEL_DIGIT_REGEX.find(
                normalizeAnimeTitle(target),
            )?.groupValues?.getOrNull(1)?.toIntOrNull() == trailingDigit
        }
        if (!targetHasSameTrailingDigit) {
            return AnilistSourceStreamHelper.SeasonMatchScore(0, false)
        }
    }

    if (effectiveSeasonNumber == 1) {
        val candPart = EXPLICIT_PART_COUR_REGEX.find(normCandidate)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (candPart != null && candPart > 1) {
            val targetHasSamePart = seasonTargets.any { target ->
                EXPLICIT_PART_COUR_REGEX.find(normalizeAnimeTitle(target))?.groupValues?.getOrNull(1)?.toIntOrNull() ==
                    candPart
            }
            if (!targetHasSamePart) {
                return AnilistSourceStreamHelper.SeasonMatchScore(0, false)
            }
        }
    }

    if (effectiveSeasonNumber > 1 && candSeason != effectiveSeasonNumber &&
        normCandidate in rootNorms && targetAnimeId != rootAnimeId
    ) {
        return AnilistSourceStreamHelper.SeasonMatchScore(score = 25, isBaseOnlyMatch = true)
    }

    val score = scoreAnimeTitleSimilarity(candidateTitle, seasonTargets)
    return AnilistSourceStreamHelper.SeasonMatchScore(score = score, isBaseOnlyMatch = false)
}

private const val MAX_AUTO_MATCH_CACHE_ENTRIES = 64
