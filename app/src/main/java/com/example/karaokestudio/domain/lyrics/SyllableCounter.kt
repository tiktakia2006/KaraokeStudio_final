package com.example.karaokestudio.domain.lyrics

object SyllableCounter {

    private const val CYRILLIC_VOWELS = "аеєиіїоуюяыэё"
    private const val LATIN_VOWELS = "aeiouy"
    private val WORD = Regex("""\p{L}+(?:['’ʼ]\p{L}+)*""")

    fun count(text: String): Int = WORD.findAll(text).sumOf { countWord(it.value) }

    fun countWord(word: String): Int {
        val lower = word.lowercase()
        if (lower.any { it in '\u0400'..'\u04FF' }) {
            return maxOf(1, lower.count { it in CYRILLIC_VOWELS })
        }
        var groups = 0
        var previous = false
        for (letter in lower) {
            val vowel = letter in LATIN_VOWELS
            if (vowel && !previous) groups++
            previous = vowel
        }
        if (groups > 1 && lower.endsWith("e") && !lower.endsWith("le") && !lower.endsWith("ee")) groups--
        return maxOf(1, groups)
    }
}
