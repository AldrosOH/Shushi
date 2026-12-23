package eu.kanade.tachiyomi.util.lang

import io.kotest.matchers.doubles.shouldBeGreaterThan
import io.kotest.matchers.doubles.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class FuzzySearchTest {

    @Test
    fun matchesCommonTyposAndPrefixes() {
        matchesFuzzyQuery("naurto", "Naruto") shouldBe true
        matchesFuzzyQuery("toky goul", "Tokyo Ghoul") shouldBe true
        matchesFuzzyQuery("shingeki no kyojn", "Shingeki no Kyojin") shouldBe true
        matchesFuzzyQuery("demon sl", "Demon Slayer") shouldBe true
    }

    @Test
    fun ranksExactAndCloseMatchesAboveUnrelated() {
        val exact = fuzzyMatchScore("tokyo ghoul", "Tokyo Ghoul")
        val typo = fuzzyMatchScore("toky goul", "Tokyo Ghoul")
        val unrelated = fuzzyMatchScore("toky goul", "One Piece")

        exact shouldBeGreaterThan typo
        typo shouldBeGreaterThan unrelated
        unrelated shouldBeLessThan DEFAULT_FUZZY_THRESHOLD
    }
}
