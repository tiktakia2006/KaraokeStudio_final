package com.example.karaokestudio.domain.lyrics

import java.text.Normalizer
import kotlin.math.abs

data class WordScore(
    val hits: Int,
    val total: Int,
    val heardTotal: Int = total,
    val exactHits: Int = hits
) {
    private val weightedHits: Float get() = exactHits + approximateHits * FUZZY_MATCH_WEIGHT
    val recall: Float get() = if (total == 0) 0f else weightedHits / total
    val precision: Float get() = if (heardTotal == 0) 0f else weightedHits / heardTotal
    val ratio: Float get() {
        val p = precision
        val r = recall
        return if (p + r == 0f) 0f else 2f * p * r / (p + r)
    }
    val insertions: Int get() = (heardTotal - hits).coerceAtLeast(0)
    val approximateHits: Int get() = (hits - exactHits).coerceAtLeast(0)

    private companion object {
        const val FUZZY_MATCH_WEIGHT = 0.7f
    }
}

object WordMatcher {

    const val MIN_LENGTH = 3
    const val MIN_WORDS = 2
    private val WORD = Regex("""\p{L}+(?:['’ʼ]\p{L}+)*""")

    fun words(text: String): List<String> {
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC)
            .lowercase()
            .replace("’", "'")
            .replace("ʼ", "'")
        return WORD.findAll(normalized).map { it.value }.toList()
    }

    fun significant(text: String): List<String> = words(text).filter { it.length >= MIN_LENGTH }

    fun matched(expected: List<String>, heard: List<String>): Int = align(expected, heard, ::similar)

    private fun exactMatched(expected: List<String>, heard: List<String>): Int =
        align(expected, heard) { a, b -> a == b }

    private fun align(expected: List<String>, heard: List<String>, accepts: (String, String) -> Boolean): Int {
        if (expected.isEmpty() || heard.isEmpty()) return 0
        var previous = IntArray(heard.size + 1)
        var current = IntArray(heard.size + 1)
        for (expectedWord in expected) {
            current[0] = 0
            for (j in heard.indices) {
                current[j + 1] = if (accepts(expectedWord, heard[j])) {
                    previous[j] + 1
                } else {
                    maxOf(previous[j + 1], current[j])
                }
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[heard.size]
    }

    fun score(lineText: String, heard: List<String>): WordScore? {
        val expected = significant(lineText)
        val recognised = heard.flatMap(::significant)
        if (expected.size < MIN_WORDS) return null
        val hits = matched(expected, recognised)
        return WordScore(
            hits = hits,
            total = expected.size,
            heardTotal = recognised.size,
            exactHits = exactMatched(expected, recognised)
        )
    }

    fun similar(expected: String, heard: String): Boolean {
        if (expected == heard) return true
        if (expected.length < MIN_LENGTH || heard.length < MIN_LENGTH) return false
        val limit = when {
            expected.length >= 8 -> 2
            expected.length >= 5 -> 1
            else -> 0
        }
        if (limit == 0 || abs(expected.length - heard.length) > limit) return false
        var prefix = 0
        while (prefix < minOf(expected.length, heard.length) && expected[prefix] == heard[prefix]) prefix++
        if (prefix < maxOf(expected.length, heard.length) - limit) return false
        return distance(expected, heard, limit) <= limit
    }

    private fun distance(a: String, b: String, cutoff: Int): Int {
        if (abs(a.length - b.length) > cutoff) return cutoff + 1
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            var rowMin = current[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
                rowMin = minOf(rowMin, current[j])
            }
            if (rowMin > cutoff) return cutoff + 1
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }
}
