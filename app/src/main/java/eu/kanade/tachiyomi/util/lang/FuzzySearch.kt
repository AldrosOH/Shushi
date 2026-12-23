package eu.kanade.tachiyomi.util.lang

import kotlin.math.min

private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")

private fun normalizeForFuzzy(raw: String): String {
    return raw.lowercase()
        .replace(NON_ALNUM_REGEX, " ")
        .trim()
}

private fun levenshteinDistance(a: String, b: String): Int {
    if (a == b) return 0
    if (a.isEmpty()) return b.length
    if (b.isEmpty()) return a.length

    var prev = IntArray(b.length + 1) { it }
    var curr = IntArray(b.length + 1)
    for (i in a.indices) {
        curr[0] = i + 1
        val ca = a[i]
        for (j in b.indices) {
            val cost = if (ca == b[j]) 0 else 1
            curr[j + 1] = min(
                min(curr[j] + 1, prev[j + 1] + 1),
                prev[j] + cost,
            )
        }
        val tmp = prev
        prev = curr
        curr = tmp
    }
    return prev[b.length]
}

private fun tokenSimilarity(queryToken: String, candidateToken: String): Double {
    if (queryToken == candidateToken) return 1.0
    if (candidateToken.startsWith(queryToken) && queryToken.length >= 2) return 0.92
    if (candidateToken.contains(queryToken) && queryToken.length >= 3) return 0.85
    val maxLen = maxOf(queryToken.length, candidateToken.length)
    if (maxLen == 0) return 0.0
    val dist = levenshteinDistance(queryToken, candidateToken)
    return (1.0 - dist.toDouble() / maxLen.toDouble()).coerceIn(0.0, 1.0)
}

/**
 * Computes a typo-tolerant similarity score in [0.0, 1.0] between [query] and [candidate].
 * Handles exact matches, prefixes, substrings, reordered words, and typos (e.g. "naurto" -> "Naruto").
 */
internal fun fuzzyMatchScore(query: String, candidate: String?): Double {
    if (candidate.isNullOrBlank()) return 0.0
    val normQ = normalizeForFuzzy(query)
    val normC = normalizeForFuzzy(candidate)
    if (normQ.isEmpty() || normC.isEmpty()) return 0.0

    if (normQ == normC) return 1.0
    if (normC.startsWith(normQ)) return 0.95
    if (normC.contains(normQ)) return 0.9

    val fullMax = maxOf(normQ.length, normC.length)
    val fullSim = 1.0 - levenshteinDistance(normQ, normC).toDouble() / fullMax.toDouble()

    val qTokens = normQ.split(' ').filter { it.isNotEmpty() }
    val cTokens = normC.split(' ').filter { it.isNotEmpty() }
    if (qTokens.isEmpty() || cTokens.isEmpty()) return fullSim

    val tokenScore = qTokens.map { qt ->
        cTokens.maxOfOrNull { ct -> tokenSimilarity(qt, ct) } ?: 0.0
    }.average()

    return maxOf(fullSim, tokenScore).coerceIn(0.0, 1.0)
}

internal fun matchesFuzzyQuery(
    query: String,
    candidate: String?,
    threshold: Double = DEFAULT_FUZZY_THRESHOLD,
): Boolean {
    return fuzzyMatchScore(query, candidate) >= threshold
}

internal fun bestFuzzyScore(query: String, vararg candidates: String?): Double {
    var best = 0.0
    for (c in candidates) {
        val score = fuzzyMatchScore(query, c)
        if (score > best) best = score
    }
    return best
}

internal const val DEFAULT_FUZZY_THRESHOLD = 0.62
