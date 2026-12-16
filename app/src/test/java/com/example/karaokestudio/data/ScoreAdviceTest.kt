package com.example.karaokestudio.data

import com.example.karaokestudio.domain.scoring.Advice
import com.example.karaokestudio.domain.scoring.ScoreAdvice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoreAdviceTest {

    private fun tips(
        pitch: Float? = null,
        rhythm: Float? = null,
        steadiness: Float? = null,
        voice: Float? = null,
        syllables: Float? = null,
        words: Float? = null,
        coverage: Float? = null
    ) = ScoreAdvice.tips(pitch, rhythm, steadiness, voice, syllables, words, coverage)

    @Test
    fun confidentSingingOfTheWrongMelodyIsNamedDirectly() {
        assertEquals(listOf(Advice.WRONG_MELODY), tips(pitch = 0.1f, rhythm = 0.9f, voice = 0.9f, coverage = 0.9f))
    }

    @Test
    fun missingVoiceDetectionIsNotBlamedOnTheNotes() {
        assertEquals(listOf(Advice.LOW_COVERAGE), tips(pitch = 0.9f, rhythm = 0.9f, voice = 0.9f, coverage = 0.3f))
    }

    @Test
    fun recognisedWrongWordsAreReportedOnlyWhenTheRecogniserSaidSo() {
        assertEquals(listOf(Advice.WRONG_WORDS), tips(pitch = 0.9f, rhythm = 0.9f, voice = 0.9f, words = 0.2f, syllables = 0.9f))
        assertTrue(Advice.WRONG_WORDS !in tips(pitch = 0.9f, rhythm = 0.9f, voice = 0.9f, syllables = 0.2f))
    }

    @Test
    fun syllableMismatchHasItsOwnCarefulTip() {
        assertEquals(listOf(Advice.FEW_SYLLABLES), tips(pitch = 0.9f, rhythm = 0.9f, voice = 0.9f, syllables = 0.3f))
    }

    @Test
    fun quietSingingIsNotBlamedForWrongNotes() {
        assertEquals(listOf(Advice.TOO_QUIET), tips(pitch = 0.0f, rhythm = 0.1f, voice = 0.1f))
    }

    @Test
    fun unsteadyPitchIsDescribedWithoutClaimingItIsSpeech() {
        assertEquals(listOf(Advice.UNSTEADY_PITCH), tips(steadiness = 0.1f, voice = 0.9f))
    }

    @Test
    fun goodNotesWithBadTimingPointToTiming() {
        assertEquals(listOf(Advice.TIMING), tips(pitch = 0.8f, rhythm = 0.3f, voice = 0.9f, coverage = 0.9f))
    }

    @Test
    fun excellentSingingGetsPraiseOnly() {
        assertEquals(listOf(Advice.EXCELLENT), tips(pitch = 0.95f, rhythm = 0.9f, voice = 0.95f, syllables = 0.9f, coverage = 1f))
    }

    @Test
    fun noMoreThanTwoTipsAreGiven() {
        val result = tips(pitch = 0.1f, rhythm = 0.1f, steadiness = 0.1f, voice = 0.9f, syllables = 0.1f, words = 0.1f, coverage = 0.9f)
        assertTrue(result.size <= ScoreAdvice.MAX_TIPS)
        assertEquals(Advice.WRONG_MELODY, result.first())
    }

    @Test
    fun missingDataGivesNoTips() {
        assertTrue(tips().isEmpty())
    }

    @Test
    fun aSteadyLagOrLeadGetsItsOwnTip() {
        assertEquals(listOf(Advice.CONSISTENTLY_LATE), ScoreAdvice.tips(0.9f, 0.9f, null, 0.9f, null, null, 0.9f, 500L))
        assertEquals(listOf(Advice.CONSISTENTLY_EARLY), ScoreAdvice.tips(0.9f, 0.9f, null, 0.9f, null, null, 0.9f, -500L))
        assertEquals(listOf(Advice.EXCELLENT), ScoreAdvice.tips(0.95f, 0.9f, null, 0.95f, 0.9f, null, 1f, 100L))
    }
    @Test
    fun wordsWithoutARecognizedComparisonDoNotReplaceSyllableEvidence() {
        assertTrue(Advice.FEW_SYLLABLES !in tips(pitch = 0.9f, voice = 0.9f, syllables = 0.8f, words = null))
        assertTrue(Advice.WRONG_WORDS !in tips(pitch = 0.9f, voice = 0.9f, syllables = 0.8f, words = null))
    }

}
