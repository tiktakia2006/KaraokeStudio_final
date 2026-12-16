package com.example.karaokestudio.data

import com.example.karaokestudio.domain.lyrics.WordMatcher
import com.example.karaokestudio.domain.lyrics.WordScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordMatcherTest {

    private val line = "Світанок розливає золото на дах"

    @Test
    fun wordsAreLowercasedAndApostrophesAreNormalised() {
        assertEquals(listOf("м'яч", "день"), WordMatcher.words("М’яч, ДЕНЬ!"))
        assertEquals(listOf("світанок", "розливає", "золото", "дах"), WordMatcher.significant(line))
    }

    @Test
    fun heardWordsAreMatchedWithToleranceForEndings() {
        assertEquals(WordScore(4, 4, 4, 3), WordMatcher.score(line, listOf("світанок", "розливає", "золота", "на", "дах")))
        assertEquals(WordScore(1, 4, 2, 1), WordMatcher.score(line, listOf("світанок", "день")))
        assertEquals(WordScore(0, 4, 0, 0), WordMatcher.score(line, emptyList()))
    }

    @Test
    fun similarityDependsOnWordLength() {
        assertFalse(WordMatcher.similar("місто", "місце"))
        assertTrue(WordMatcher.similar("розливає", "розливали"))
        assertTrue(WordMatcher.similar("світанок", "світанку"))
        assertFalse(WordMatcher.similar("розливає", "розбивали"))
        assertFalse(WordMatcher.similar("дах", "дав"))
        assertTrue(WordMatcher.similar("дах", "дах"))
    }

    @Test
    fun everyHeardWordIsUsedOnlyOnceAndOrderMatters() {
        assertEquals(2, WordMatcher.matched(listOf("ранок", "ранок", "день"), listOf("ранок", "день")))
        assertEquals(3, WordMatcher.matched(listOf("ранок", "ранок", "день"), listOf("ранок", "ранок", "день")))
        assertEquals(1, WordMatcher.matched(listOf("світанок", "розливає", "золото", "дах"), listOf("дах", "золото", "розливає", "світанок")))
        assertEquals(2, WordMatcher.matched(listOf("я", "бачу", "тебе"), listOf("я", "тебе")))
    }

    @Test
    fun longWordMatchingIsConservativeToReduceFalsePositives() {
        assertTrue(WordMatcher.similar("світанок", "світанку"))
        assertFalse(WordMatcher.similar("світанок", "світанець"))
        assertFalse(WordMatcher.similar("розливає", "розбивали"))
    }

    @Test
    fun unrelatedWordsCannotPassThroughSimilarLengthAlone() {
        assertFalse(WordMatcher.similar("кохаю", "чекаю"))
        assertFalse(WordMatcher.similar("любити", "робити"))
        assertFalse(WordMatcher.similar("нічого", "сонечко"))
    }

    @Test
    fun repeatedAndInsertedWordsDoNotInflateExpectedCoverage() {
        assertEquals(2, WordMatcher.matched(
            listOf("я", "бачу", "тебе"),
            listOf("я", "я", "бачу", "сонце", "тебе", "тебе")
        ))
        assertEquals(1, WordMatcher.matched(
            listOf("світанок", "розливає", "золото", "дах"),
            listOf("світанок", "інше", "слово", "дах")
        ))
    }

    @Test
    fun punctuationAndMixedCaseDoNotChangeTheComparison() {
        assertEquals(
            WordScore(4, 4, 4, 4),
            WordMatcher.score("СВІТАНОК — розливає, золото! На дах.",
                listOf("світанок", "розливає", "золото", "на", "дах"))
        )
    }

    @Test
    fun extraUnrelatedWordsReducePrecisionAndCannotEarnFullCredit() {
        val clean = WordMatcher.score(line, listOf("світанок", "розливає", "золото", "дах"))!!
        val noisy = WordMatcher.score(line, listOf("світанок", "розливає", "сонце", "золото", "дах"))!!
        assertEquals(1f, clean.ratio, 0f)
        assertTrue(noisy.ratio < clean.ratio)
        assertEquals(1, noisy.insertions)
    }

    @Test
    fun exactAndApproximateMatchesAreReportedSeparately() {
        val score = WordMatcher.score(line, listOf("світанок", "розливає", "золота", "дах"))!!
        assertEquals(4, score.hits)
        assertEquals(3, score.exactHits)
        assertEquals(1, score.approximateHits)
        assertTrue(score.ratio < 1f)
    }

    @Test
    fun unicodeCompatibilityAndUkrainianApostrophesAreNormalised() {
        assertEquals(listOf("п'ять", "день"), WordMatcher.words("Пʼять — ДЕНЬ"))
    }

    @Test
    fun shortLinesWithoutSignificantWordsAreNotScored() {
        assertNull(WordMatcher.score("Ой ти", listOf("ой")))
        assertEquals(0f, WordScore(0, 0).ratio, 0f)
        assertEquals(0.75f, WordScore(3, 4).ratio, 0f)
    }
}
