package com.ivor.openstream.domain.matching

import java.text.Normalizer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Finds what someone meant when a search came back empty. TMDB matches whole words and the starts
 * of words, never a misspelt one, so the search is made again with the parts most likely to be
 * right, and what comes back is compared with what was typed.
 */
object SpellingGuess {
    /** Below this a title is only a little alike: "Did you mean" would be wrong as often as right. */
    const val SURE = 0.78

    /** Below this it is not worth showing at all. */
    const val ALIKE = 0.65

    /** Shorter searches to try: the other words first, then the longest one with its end cut off. */
    fun searches(query: String): List<String> {
        val words = words(query)
        val longest = words.maxByOrNull { it.length }?.takeIf { it.length >= 3 } ?: return emptyList()
        val others = words.filter { it != longest && it.length >= 3 && it !in COMMON }.sortedByDescending { it.length }.take(2)
        val starts = listOf(longest.take(max(3, (longest.length * 0.7).roundToInt())), longest.take(max(3, longest.length / 2)))
        return (others + (if (words.size > 1) listOf(longest) else emptyList()) + starts).distinct().take(MOST_SEARCHES)
    }

    /** 0 to 1: how alike [query] is to [title], or to the words in it that come closest. */
    fun likeness(query: String, title: String): Double {
        val typed = words(query).joinToString("")
        val words = words(title).take(MOST_WORDS)
        if (typed.isEmpty()) return 0.0
        var best = 0.0
        for (from in words.indices) {
            for (to in from + 1..words.size) {
                val part = words.subList(from, to).joinToString("")
                val alike = 1 - distance(typed, part).toDouble() / max(typed.length, part.length)
                // The whole title is a better answer than a piece out of a longer one.
                best = max(best, alike - (if (from > 0) 0.04 else 0.0) - (if (to < words.size) 0.02 else 0.0))
            }
        }
        return best
    }

    private fun words(text: String): List<String> =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(MARKS, "")
            .replace(JOINERS, "")
            .split(NOT_A_WORD)
            .filter { it.isNotEmpty() }

    /** Letters to change, add, drop or swap with their neighbour to get from [a] to [b]. */
    private fun distance(a: String, b: String): Int {
        var beforeLast = IntArray(b.length + 1)
        var last = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val row = IntArray(b.length + 1)
            row[0] = i
            for (j in 1..b.length) {
                row[j] = min(min(last[j], row[j - 1]) + 1, last[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) row[j] = min(row[j], beforeLast[j - 2] + 1)
            }
            beforeLast = last
            last = row
        }
        return last[b.length]
    }

    private val MARKS = Regex("\\p{Mn}+")
    private val JOINERS = Regex("['’.]")
    private val NOT_A_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val COMMON = setOf("the", "and", "for", "from", "with")
    private const val MOST_SEARCHES = 4
    private const val MOST_WORDS = 8
}
