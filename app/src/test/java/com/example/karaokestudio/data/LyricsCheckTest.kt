package com.example.karaokestudio.data

import com.example.karaokestudio.domain.lyrics.LyricLine
import com.example.karaokestudio.domain.lyrics.SyllableCounter
import com.example.karaokestudio.domain.scoring.LineAdherence
import com.example.karaokestudio.domain.scoring.ScoreCalculator
import com.example.karaokestudio.domain.scoring.SyllableTracker
import com.example.karaokestudio.domain.scoring.VoiceSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class LyricsCheckTest {

    private fun run(frames: List<Pair<Int, Double>>, gate: Int = 900): Int {
        val tracker = SyllableTracker()
        frames.forEach { (amplitude, midi) -> tracker.feed(amplitude, gate, midi) }
        return tracker.takeCount()
    }

    private fun steady(amplitude: Int, midi: Double, times: Int): List<Pair<Int, Double>> = List(times) { amplitude to midi }

    @Test
    fun ukrainianSyllablesAreCountedByVowels() {
        assertEquals(2, SyllableCounter.countWord("Привіт"))
        assertEquals(3, SyllableCounter.countWord("світанок"))
        assertEquals(3, SyllableCounter.countWord("яблуко"))
        assertEquals(2, SyllableCounter.countWord("їжак"))
        assertEquals(1, SyllableCounter.countWord("м'яч"))
        assertEquals(2, SyllableCounter.countWord("ранок"))
    }

    @Test
    fun englishSyllablesAreCountedByVowelGroups() {
        assertEquals(1, SyllableCounter.countWord("dance"))
        assertEquals(1, SyllableCounter.countWord("heart"))
        assertEquals(2, SyllableCounter.countWord("tonight"))
        assertEquals(2, SyllableCounter.countWord("table"))
        assertEquals(1, SyllableCounter.countWord("love"))
    }

    @Test
    fun wholeLinesAreCountedAndPunctuationIsIgnored() {
        assertEquals(12, SyllableCounter.count("Світанок розливає золото на дах"))
        assertEquals(11, SyllableCounter.count("Ой, ранок, ранок, відкривай мені день"))
        assertEquals(0, SyllableCounter.count("♪ ♪ ♪"))
        assertEquals(0, SyllableCounter.count(""))
    }

    @Test
    fun lineMatchToleratesNormalVariationButNotHummingOrSkipping() {
        assertEquals(1f, LineAdherence.match(8, 8)!!, 0f)
        assertEquals(1f, LineAdherence.match(10, 7)!!, 0f)
        assertEquals(1f, LineAdherence.match(10, 14)!!, 0f)
        assertEquals(1f, LineAdherence.match(8, 6)!!, 0f)
        assertEquals(0.78f, LineAdherence.match(10, 5)!!, 0.01f)
        assertEquals(0f, LineAdherence.match(10, 1)!!, 0f)
        assertEquals(0f, LineAdherence.match(8, 18)!!, 0f)
        assertNull(LineAdherence.match(1, 1))
        assertTrue((0..30).all { LineAdherence.match(9, it)!! in 0f..1f })
    }

    @Test
    fun averageOfMatchesIgnoresEmptyInput() {
        assertEquals(0.75f, LineAdherence.average(listOf(1f, 0.5f))!!, 0.0001f)
        assertNull(LineAdherence.average(emptyList()))
    }

    @Test
    fun separatedSyllablesAreCountedOneByOne() {
        val frames = steady(5_000, 0.0, 10) + steady(100, 0.0, 3) + steady(5_000, 0.0, 10) + steady(100, 0.0, 3) + steady(5_000, 0.0, 10)
        assertEquals(3, run(frames))
    }

    @Test
    fun oneLongNoteWithVibratoIsOneSyllableAndSilenceIsNone() {
        val note = List(100) { i -> (6_000 * (1 + 0.07 * sin(2 * PI * 5.5 * i * 0.02))).toInt() to 60.0 }
        assertEquals(1, run(note))
        assertEquals(0, run(steady(50, 0.0, 100)))
    }

    @Test
    fun pitchChangeSplitsSyllablesOnlyWhenSupportedByADipInLoudness() {
        val withDip = steady(5_000, 60.0, 12) + steady(3_500, 62.0, 2) + steady(5_000, 64.0, 12)
        assertEquals(2, run(withDip))
        val withoutDip = steady(5_000, 60.0, 12) + steady(5_000, 64.0, 12)
        assertEquals(1, run(withoutDip))
        val smallDip = steady(5_000, 60.0, 12) + steady(4_700, 64.0, 2) + steady(5_000, 64.0, 10)
        assertEquals(1, run(smallDip))
    }

    @Test
    fun takeCountReturnsAndClearsTheCounter() {
        val tracker = SyllableTracker()
        repeat(10) { tracker.feed(5_000, 900, 0.0) }
        assertEquals(1, tracker.takeCount())
        assertEquals(0, tracker.takeCount())
        tracker.reset()
        repeat(10) { tracker.feed(5_000, 900, 0.0) }
        assertEquals(1, tracker.takeCount())
    }

    @Test
    fun adherenceScalesTheScoreBetweenTheFloorAndFull() {
        val lines = listOf(LyricLine(0, "рядок тексту"))
        val samples = List(40) { VoiceSample(it * 100L, 3_000, 220f, 0) }
        assertEquals(ScoreCalculator.PARTICIPATION_CAP, ScoreCalculator.calculate(samples, lines, 1_000, null, 0, 1f)!!.score)
        assertEquals(55, ScoreCalculator.calculate(samples, lines, 1_000, null, 0, 0f)!!.score)
        assertEquals(66, ScoreCalculator.calculate(samples, lines, 1_000, null, 0, 0.25f)!!.score)
        assertEquals(ScoreCalculator.PARTICIPATION_CAP, ScoreCalculator.calculate(samples, lines, 1_000, null, 0, null)!!.score)
        assertNotNull(ScoreCalculator.calculate(samples, lines, 1_000))
    }
}
