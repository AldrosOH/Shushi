package eu.kanade.tachiyomi.data.track.anilist

private val PLACEHOLDER_EPISODE_TITLE_REGEX = Regex(
    "^(?:Episode|Ep\\.?)?\\s*\\d+$",
    RegexOption.IGNORE_CASE,
)

internal fun isPlaceholderEpisodeTitle(title: String?, episodeNumber: Int): Boolean {
    val trimmed = title?.trim().orEmpty()
    if (trimmed.isEmpty()) return true
    if (trimmed.equals("Episode $episodeNumber", ignoreCase = true)) return true
    return PLACEHOLDER_EPISODE_TITLE_REGEX.matches(trimmed)
}

internal fun mergeEpisodeMetadata(vararg sources: List<KitsuEpisodeMeta>): List<KitsuEpisodeMeta> {
    if (sources.all { it.isEmpty() }) return emptyList()
    val byNumber = linkedMapOf<Int, KitsuEpisodeMeta>()

    for (sourceList in sources) {
        for (incoming in sourceList) {
            if (incoming.number <= 0) continue
            val existing = byNumber[incoming.number]
            if (existing == null) {
                byNumber[incoming.number] = incoming
            } else {
                val existingRealTitle = !isPlaceholderEpisodeTitle(existing.title, existing.number)
                val incomingRealTitle = !isPlaceholderEpisodeTitle(incoming.title, incoming.number)
                val chosenTitle = when {
                    existingRealTitle -> existing.title
                    incomingRealTitle -> incoming.title
                    else -> existing.title
                }
                byNumber[incoming.number] = KitsuEpisodeMeta(
                    number = existing.number,
                    title = chosenTitle,
                    thumbnail = existing.thumbnail?.takeIf { it.isNotBlank() }
                        ?: incoming.thumbnail?.takeIf { it.isNotBlank() },
                    durationMinutes = existing.durationMinutes?.takeIf { it > 0 }
                        ?: incoming.durationMinutes?.takeIf { it > 0 },
                    synopsis = existing.synopsis?.takeIf { it.isNotBlank() }
                        ?: incoming.synopsis?.takeIf { it.isNotBlank() },
                    airDate = existing.airDate?.takeIf { it.isNotBlank() }
                        ?: incoming.airDate?.takeIf { it.isNotBlank() },
                )
            }
        }
    }

    return byNumber.values.sortedBy { it.number }
}

internal fun needsMoreEpisodeMetadata(
    merged: List<KitsuEpisodeMeta>,
    expectedCount: Int?,
    isReleasing: Boolean,
): Boolean {
    if (merged.isEmpty()) return true
    val hasAnyRealData = merged.any {
        !isPlaceholderEpisodeTitle(it.title, it.number) || !it.thumbnail.isNullOrBlank()
    }
    if (!hasAnyRealData) return true

    // Fetch secondary sources if most previews are missing or only from Taizen's slow/dynamic proxy endpoint
    val validThumbCount = merged.count {
        val t = it.thumbnail.orEmpty()
        t.isNotBlank() && !t.contains("taizen.moe/i/e/", ignoreCase = true)
    }
    if (validThumbCount == 0) return true

    // Taizen caps responses at 50 items; always fetch more when a series has > 50 episodes or is long-running
    val looksTruncatedAtFifty = merged.size == 50 && (expectedCount == null || expectedCount > 50)
    if (looksTruncatedAtFifty) return true

    if (expectedCount != null && !isReleasing && merged.size < expectedCount) {
        return true
    }

    return false
}

internal fun contiguousCoveredPrefix(merged: List<KitsuEpisodeMeta>): Int {
    if (merged.isEmpty()) return 0
    val byNumber = merged.associateBy { it.number }
    var expected = 1
    while (true) {
        val item = byNumber[expected] ?: break
        val hasTitle = !isPlaceholderEpisodeTitle(item.title, expected)
        val hasThumb = !item.thumbnail.isNullOrBlank()
        if (!hasTitle || !hasThumb) break
        expected++
    }
    return expected - 1
}
