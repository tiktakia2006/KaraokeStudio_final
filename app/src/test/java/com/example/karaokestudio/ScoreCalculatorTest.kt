package com.example.karaokestudio

import com.example.karaokestudio.domain.lyrics.LyricLine
import com.example.karaokestudio.domain.scoring.ScoreCalculator
import com.example.karaokestudio.domain.scoring.VoiceSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoreCalculatorTest {

    private val lines = listOf(
        LyricLine(0, ""),
        LyricLine(2_000, "Рядок один"),
        LyricLine(6_000, "Рядок два"),
        LyricLine(10_000, "")
    )

    private fun samples(from: Long, to: Long, amplitude: Int) =
        (from until to step 100).map { VoiceSample(it, amplitude) }

    @Test
    fun loudSoundWithoutAnyPitchIsHalfCreditAtMost() {
        val result = ScoreCalculator.calculate(samples(2_000, 10_000, 8_000), lines, 2_000)
        assertNotNull(result)
        assertEquals(50, result!!.score)
        assertEquals(2, result.stars)
    }

    @Test
    fun steadySingingWithoutAMelodyNeverGetsFiveStars() {
        val data = (2_000L until 10_000L step 100).map { VoiceSample(it, 8_000, 220f) }
        val result = ScoreCalculator.calculate(data, lines, 2_000)!!
        assertEquals(ScoreCalculator.PARTICIPATION_CAP, result.score)
        assertEquals(4, result.stars)
    }

    @Test
    fun silenceGivesZero() {
        val result = ScoreCalculator.calculate(samples(2_000, 10_000, 0), lines, 2_000)
        assertEquals(0, result!!.score)
    }

    @Test
    fun halfActiveGivesAboutHalfTheScore() {
        val data = (2_000L until 6_000L step 100).map { VoiceSample(it, 8_000, 220f) } + samples(6_000, 10_000, 0)
        assertEquals(50, ScoreCalculator.calculate(data, lines, 2_000)!!.score)
    }

    @Test
    fun instrumentalIntroIsIgnored() {
        val data = samples(0, 2_000, 9_000) + samples(2_000, 10_000, 0)
        assertEquals(0, ScoreCalculator.calculate(data, lines, 2_000)!!.score)
    }

    @Test
    fun tooShortSingingGivesNoScore() {
        assertNull(ScoreCalculator.calculate(samples(2_000, 3_000, 8_000), lines, 2_000))
    }

    @Test
    fun higherSensitivityLowersThreshold() {
        assertTrue(ScoreCalculator.thresholdFor(100) < ScoreCalculator.thresholdFor(0))
        assertEquals(2_250, ScoreCalculator.thresholdFor(50))
    }

    @Test
    fun starsFollowScoreRanges() {
        assertEquals(0, ScoreCalculator.starsFor(10))
        assertEquals(3, ScoreCalculator.starsFor(60))
        assertEquals(5, ScoreCalculator.starsFor(95))
    }
}
