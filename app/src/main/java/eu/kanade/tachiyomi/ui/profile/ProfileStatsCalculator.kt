package eu.kanade.tachiyomi.ui.profile

import androidx.compose.runtime.Immutable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

enum class ProfileSection {
    WATCHLIST,
    HISTORY,
    LIKED,
    WATCH_TIME,
}

enum class WatchTimePeriod(val days: Int) {
    LAST_30_DAYS(30),
    LAST_90_DAYS(90),
    LAST_YEAR(365),
}

internal data class WatchTimeEpisodeInput(
    val episodeNumber: Double,
    val seen: Boolean,
    val lastSecondSeenMs: Int,
    val totalSecondsMs: Int,
    val seenAtMs: Long?,
)

internal data class WatchTimeAnimeInput(
    val animeId: Long,
    val title: String,
    val coverUrl: String?,
    val episodes: List<WatchTimeEpisodeInput>,
)

@Immutable
data class MostWatchedItem(
    val animeId: Long,
    val title: String,
    val coverUrl: String?,
    val maxEpisodeNumber: Int,
    val watchedMinutes: Long,
    val durationLabel: String,
    val shareFraction: Float,
    val sharePercent: Int,
)

@Immutable
data class WatchTimeSummary(
    val totalMinutes: Long = 0L,
    val formattedTotalTime: String = "0m",
    val titlesCount: Int = 0,
    val finishedCount: Int = 0,
    val avgCompletionPercent: Int = 0,
    val mostWatched: List<MostWatchedItem> = emptyList(),
)

internal fun formatWatchDurationLabel(totalMinutes: Long): String {
    val safeMins = totalMinutes.coerceAtLeast(0L)
    if (safeMins < 60L) return "${safeMins}m"
    val hours = safeMins / 60L
    val mins = safeMins % 60L
    return if (mins == 0L) "${hours}h" else "${hours}h ${mins}m"
}

internal fun formatRelativeTimeLabel(seenAtMs: Long, nowMs: Long): String {
    if (seenAtMs <= 0L) return ""
    val diffMs = (nowMs - seenAtMs).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    val hours = mins / 60L
    val days = hours / 24L
    return when {
        mins < 1L -> "Just now"
        mins < 60L -> "${mins}m ago"
        hours < 24L -> if (hours == 1L) "1 hour ago" else "$hours hours ago"
        days == 1L -> "Yesterday"
        days < 30L -> "$days days ago"
        else -> {
            val date = Instant.ofEpochMilli(seenAtMs).atZone(ZoneId.systemDefault()).toLocalDate()
            date.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault()))
        }
    }
}

internal fun formatHistoryDayHeader(seenAtMs: Long, nowMs: Long): String {
    val zone = ZoneId.systemDefault()
    val date = Instant.ofEpochMilli(seenAtMs).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    return when (date) {
        today -> "Today"
        today.minusDays(1L) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault()))
    }
}

internal fun historyDayBucketKey(seenAtMs: Long): LocalDate {
    return Instant.ofEpochMilli(seenAtMs).atZone(ZoneId.systemDefault()).toLocalDate()
}

internal fun computeWatchTimeSummary(
    entries: List<WatchTimeAnimeInput>,
    windowDays: Int,
    nowMs: Long,
): WatchTimeSummary {
    val cutoffMs = nowMs - windowDays.toLong() * 86_400_000L
    var totalWatchMs = 0L
    var finishedCount = 0
    val completionRatios = mutableListOf<Float>()
    val rankedRaw = mutableListOf<Triple<WatchTimeAnimeInput, Long, Int>>()

    for (anime in entries) {
        val windowEpisodes = anime.episodes.filter { ep ->
            val watchedMs = episodeWatchedMs(ep)
            watchedMs > 0L && (ep.seenAtMs == null || ep.seenAtMs >= cutoffMs)
        }
        if (windowEpisodes.isEmpty()) continue

        val animeWatchMs = windowEpisodes.sumOf(::episodeWatchedMs)
        if (animeWatchMs <= 0L) continue

        totalWatchMs += animeWatchMs
        val maxEpNum = windowEpisodes.maxOfOrNull { it.episodeNumber }?.toInt()?.coerceAtLeast(1) ?: 1
        rankedRaw.add(Triple(anime, animeWatchMs, maxEpNum))

        val totalEps = anime.episodes.size
        if (totalEps > 0) {
            val seenEps = anime.episodes.count { it.seen }
            if (seenEps >= totalEps) {
                finishedCount++
            }
            val ratio = (seenEps.toFloat() / totalEps.toFloat()).coerceIn(0f, 1f)
            val partialBoost = if (seenEps == 0 && animeWatchMs > 0L) {
                val maxRatio = windowEpisodes.maxOfOrNull { ep ->
                    if (ep.totalSecondsMs > 0) {
                        (ep.lastSecondSeenMs.toFloat() / ep.totalSecondsMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                } ?: 0f
                maxRatio / totalEps.toFloat()
            } else {
                0f
            }
            completionRatios.add((ratio + partialBoost).coerceIn(0f, 1f))
        }
    }

    val totalMinutes = totalWatchMs / 60_000L
    val avgCompletion = if (completionRatios.isNotEmpty()) {
        (completionRatios.average() * 100.0).roundToInt().coerceIn(0, 100)
    } else {
        0
    }

    val mostWatched = rankedRaw
        .sortedByDescending { it.second }
        .take(8)
        .map { (anime, animeWatchMs, maxEp) ->
            val mins = (animeWatchMs / 60_000L).coerceAtLeast(1L)
            val fraction = if (totalWatchMs > 0L) {
                (animeWatchMs.toFloat() / totalWatchMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            MostWatchedItem(
                animeId = anime.animeId,
                title = anime.title,
                coverUrl = anime.coverUrl,
                maxEpisodeNumber = maxEp,
                watchedMinutes = mins,
                durationLabel = formatWatchDurationLabel(mins),
                shareFraction = fraction,
                sharePercent = (fraction * 100f).roundToInt().coerceIn(0, 100),
            )
        }

    return WatchTimeSummary(
        totalMinutes = totalMinutes,
        formattedTotalTime = formatWatchDurationLabel(totalMinutes),
        titlesCount = rankedRaw.size,
        finishedCount = finishedCount,
        avgCompletionPercent = avgCompletion,
        mostWatched = mostWatched,
    )
}

private fun episodeWatchedMs(ep: WatchTimeEpisodeInput): Long {
    val raw = if (ep.seen && ep.totalSecondsMs > 0) {
        ep.totalSecondsMs.toLong()
    } else {
        ep.lastSecondSeenMs.toLong()
    }
    return raw.coerceAtLeast(0L)
}
