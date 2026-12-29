package eu.kanade.tachiyomi.data.connection.discord

import kotlin.math.ceil
import kotlin.math.floor

internal data class SeasonEpisodeInfo(
    val seasonNumber: Int,
    val episodeNumberText: String?,
    val episodeTitle: String?,
)

internal data class WatchPresenceTexts(
    val name: String,
    val details: String?,
    val state: String?,
    val largeText: String?,
)

private val EPISODE_SEASON_PATTERNS = listOf(
    Regex("""\bSeason\s+(\d+)\b""", RegexOption.IGNORE_CASE),
    Regex("""\bS(\d{1,2})\s*(?:E|Ep\.?\s*)?\d""", RegexOption.IGNORE_CASE),
)

private val ANIME_SEASON_PATTERNS = listOf(
    Regex("""\bSeason\s+(\d+)\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(\d+)(?:st|nd|rd|th)\s+Season\b""", RegexOption.IGNORE_CASE),
    Regex("""(?:^|[\s:\-])S(\d{1,2})(?:$|[\s:\-])""", RegexOption.IGNORE_CASE),
)

private val EPISODE_NUMBER_FROM_NAME_REGEX = Regex(
    """(?:S\d+\s*[-:·.\s]*)?(?:Episode|Ep\.?|E)\s*(\d+(?:\.\d+)?)""",
    RegexOption.IGNORE_CASE,
)

private val EPISODE_PREFIX_REGEX = Regex(
    """^(?:Season\s*\d+\s*[,:\-|·]?\s*)?(?:S\d+\s*[-:·.\s]*)?(?:Episode|Ep\.?|E)\s*\d+(?:\.\d+)?(?:\s*[-:·|]\s*|\s+)?""",
    RegexOption.IGNORE_CASE,
)

private val BARE_NUMBER_PREFIX_REGEX = Regex("""^\d+(?:\.\d+)?\s*[-:·|]\s*""")
private val ONLY_NUMBER_REGEX = Regex("""^\d+(?:\.\d+)?$""")

internal fun formatEpisodeNumberValue(episodeNumber: Double?): String? {
    if (episodeNumber == null || episodeNumber < 0.0 || episodeNumber.isNaN()) return null
    return if (ceil(episodeNumber) == floor(episodeNumber)) {
        episodeNumber.toInt().toString()
    } else {
        episodeNumber.toString().removeSuffix(".0")
    }
}

internal fun parseSeasonAndEpisodeInfo(
    animeTitle: String?,
    rawEpisodeName: String?,
    episodeNumber: Double?,
): SeasonEpisodeInfo {
    val cleanedRawName = rawEpisodeName?.trim()?.takeIf { it.isNotEmpty() }

    val seasonFromEpisode = cleanedRawName?.let { name ->
        EPISODE_SEASON_PATTERNS.firstNotNullOfOrNull { regex ->
            regex.find(name)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }
    }
    val seasonFromAnime = animeTitle?.let { title ->
        ANIME_SEASON_PATTERNS.firstNotNullOfOrNull { regex ->
            regex.find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }
    }
    val seasonNumber = (seasonFromEpisode ?: seasonFromAnime ?: 1).coerceAtLeast(1)

    val episodeNumberFromArg = formatEpisodeNumberValue(episodeNumber)
    val episodeNumberFromName = cleanedRawName?.let { name ->
        EPISODE_NUMBER_FROM_NAME_REGEX.find(name)?.groupValues?.getOrNull(1)
            ?.toDoubleOrNull()
            ?.let(::formatEpisodeNumberValue)
    }
    val episodeNumberText = episodeNumberFromArg ?: episodeNumberFromName

    val strippedTitle = cleanedRawName?.let { raw ->
        raw
            .replace(EPISODE_PREFIX_REGEX, "")
            .replace(BARE_NUMBER_PREFIX_REGEX, "")
            .trimStart('-', ':', '·', '|', ' ')
            .trim()
            .takeUnless {
                it.isEmpty() ||
                    ONLY_NUMBER_REGEX.matches(it) ||
                    it.equals("Episode", ignoreCase = true) ||
                    it.equals("Ep", ignoreCase = true)
            }
    }

    return SeasonEpisodeInfo(
        seasonNumber = seasonNumber,
        episodeNumberText = episodeNumberText,
        episodeTitle = strippedTitle,
    )
}

internal fun buildWatchPresenceTexts(
    animeTitle: String?,
    rawEpisodeName: String?,
    episodeNumber: Double?,
    episodeNumberFallback: String?,
    showEpisodeTitle: Boolean,
    showProgress: Boolean,
    isPaused: Boolean,
    pausedLabel: String,
    customMessage: String,
    fallbackAppName: String,
    fallbackDetails: String,
): WatchPresenceTexts {
    val cleanCustomMessage = customMessage.trim()
    val isIncognito = animeTitle == null

    if (isIncognito) {
        return WatchPresenceTexts(
            name = fallbackAppName,
            details = cleanCustomMessage.ifEmpty { fallbackDetails },
            state = if (isPaused) pausedLabel else null,
            largeText = null,
        )
    }

    val info = parseSeasonAndEpisodeInfo(
        animeTitle = animeTitle,
        rawEpisodeName = rawEpisodeName ?: episodeNumberFallback,
        episodeNumber = episodeNumber ?: episodeNumberFallback?.toDoubleOrNull(),
    )
    val seasonAndEpisode = info.episodeNumberText?.let { "Season ${info.seasonNumber}, Episode $it" }

    val baseState: String?
    val baseLargeText: String?
    if (!showProgress) {
        baseState = null
        baseLargeText = null
    } else if (showEpisodeTitle && !info.episodeTitle.isNullOrBlank()) {
        baseState = info.episodeTitle
        baseLargeText = seasonAndEpisode
    } else {
        baseState = seasonAndEpisode ?: info.episodeTitle
        baseLargeText = null
    }

    val finalState = if (isPaused) {
        if (!baseState.isNullOrBlank()) "$pausedLabel · $baseState" else pausedLabel
    } else {
        baseState
    }

    return WatchPresenceTexts(
        name = animeTitle.trim().ifEmpty { fallbackAppName },
        details = cleanCustomMessage.ifEmpty { animeTitle },
        state = finalState,
        largeText = baseLargeText,
    )
}

internal fun extractDiscordExternalAssetUri(rawResponse: String?): String? {
    val trimmed = rawResponse?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (trimmed.contains("external/Not Found", ignoreCase = true)) return null
    if (trimmed.startsWith("mp:external/") || trimmed.startsWith("mp:attachments/")) return trimmed
    if (trimmed.contains("attachments/")) {
        val path = trimmed.substringAfter("attachments/").substringBefore("\"")
        if (path.isNotBlank()) return "mp:attachments/$path"
    }
    if (trimmed.contains("external/")) {
        val path = trimmed.substringAfter("external/").substringBefore("\"")
        if (path.isNotBlank()) return "mp:external/$path"
    }
    return null
}

internal fun normalizeDiscordAssetUri(rawUri: String?): String? {
    val trimmed = rawUri?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        return null
    }
    return if (trimmed.startsWith("mp:")) trimmed else "mp:$trimmed"
}

internal fun sanitizeDiscordToken(rawToken: String?): String {
    if (rawToken.isNullOrBlank()) return ""
    val cleaned = rawToken.trim().removeSurrounding("\"").trim()
    if (cleaned.equals("null", ignoreCase = true) || cleaned.equals("undefined", ignoreCase = true)) {
        return ""
    }
    return cleaned
}

internal fun normalizePosterCandidateUrl(rawUrl: String?): String? {
    val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val normalized = when {
        trimmed.startsWith("mp:") -> trimmed
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
        else -> return null
    }
    if (normalized.contains(" ", ignoreCase = false)) {
        return normalized.replace(" ", "%20")
    }
    return normalized
}

internal fun buildPosterAssetCandidates(
    primaryUrl: String?,
    fallbackUrls: List<String>,
): List<String> {
    return (listOf(primaryUrl) + fallbackUrls)
        .mapNotNull(::normalizePosterCandidateUrl)
        .distinct()
}
