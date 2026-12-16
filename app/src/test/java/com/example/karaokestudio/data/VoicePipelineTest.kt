package com.example.karaokestudio.data

import com.example.karaokestudio.domain.lyrics.LyricLine
import com.example.karaokestudio.domain.pitch.NoteMath
import com.example.karaokestudio.domain.pitch.PitchDetector
import com.example.karaokestudio.domain.pitch.PitchSmoother
import com.example.karaokestudio.domain.scoring.BleedEstimator
import com.example.karaokestudio.domain.scoring.LevelMeter
import com.example.karaokestudio.domain.scoring.MicHealth
import com.example.karaokestudio.domain.scoring.MicHealthMonitor
import com.example.karaokestudio.domain.scoring.NoiseFloorTracker
import com.example.karaokestudio.domain.scoring.ScoreCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePipelineTest {

    private fun run(amplitudes: List<Int>, sensitivity: Int = 50): List<Pair<Int, Boolean>> {
        val tracker = NoiseFloorTracker()
        val base = ScoreCalculator.baseGate(sensitivity)
        return amplitudes.map { amplitude ->
            amplitude to (amplitude >= ScoreCalculator.gateFor(base, tracker.update(amplitude)))
        }
    }

    private fun share(items: List<Pair<Int, Boolean>>, wanted: Boolean): Double =
        items.count { it.second == wanted }.toDouble() / items.size.coerceAtLeast(1)

    @Test
    fun gateCombinesUserSettingAndNoiseFloor() {
        assertEquals(900, ScoreCalculator.baseGate(50))
        assertTrue(ScoreCalculator.baseGate(100) >= 120)
        assertEquals(2_800, ScoreCalculator.gateFor(900, 1_400))
        assertEquals(5_000, ScoreCalculator.gateFor(900, 2_500))
        assertEquals(5_000, ScoreCalculator.gateFor(900, 9_000))
        assertEquals(900, ScoreCalculator.gateFor(900, 60))
    }

    @Test
    fun quietRoomCountsSingingAndIgnoresNoise() {
        val quiet = List(20) { 60 + it * 7 % 40 }
        val singing = List(20) { 3_500 + it * 211 % 2_500 }
        val pause = listOf(70, 65, 80, 60, 90)
        val result = run(quiet + List(6) { singing + pause }.flatten())
        assertEquals(1.0, share(result.filter { it.first >= 3_000 }, true), 0.0)
        assertEquals(1.0, share(result.filter { it.first < 200 }, false), 0.0)
    }

    @Test
    fun quietSingerIsCountedWhereTheOldFixedThresholdFailed() {
        val phrase = listOf(1_100, 1_400, 900, 1_200)
        val result = run(List(20) { 60 } + List(6) { List(5) { phrase }.flatten() + List(4) { 60 } }.flatten())
        assertTrue(share(result.filter { it.first >= 900 }, true) >= 0.99)
        assertTrue(phrase.all { it < ScoreCalculator.thresholdFor(50) })
    }

    @Test
    fun speakerBleedAloneIsNotCountedAsSinging() {
        val result = run(List(1_200) { 1_400 + it * 37 % 150 })
        assertTrue(share(result, false) >= 0.99)
    }

    @Test
    fun singingOnTopOfBleedIsCountedAndPausesAreNot() {
        val frames = ArrayList<Int>()
        repeat(20) { frames += 1_400 }
        repeat(40) {
            repeat(6) { i -> frames += 1_400 + i * 37 % 150 }
            repeat(14) { i -> frames += 6_000 + i * 331 % 3_000 }
            frames += listOf(1_450, 1_420, 1_480)
        }
        val result = run(frames)
        assertTrue(share(result.filter { it.first >= 6_000 }, true) >= 0.99)
        assertTrue(share(result.filter { it.first < 1_600 }, false) >= 0.95)
    }

    @Test
    fun longContinuousSingingDoesNotRaiseTheGateAboveTheVoice() {
        val result = run(List(20) { 1_000 } + List(1_500) { 5_200 + it * 173 % 2_000 })
        assertTrue(share(result.takeLast(300), true) >= 0.95)
    }

    @Test
    fun noiseFloorIsCappedRelativeToBaselineAndCanBeReset() {
        val tracker = NoiseFloorTracker()
        repeat(30) { tracker.update(1_000) }
        val before = tracker.current()
        repeat(2_000) { tracker.update(9_000) }
        assertTrue(tracker.current() <= before * NoiseFloorTracker.GROWTH_LIMIT + 1)
        tracker.reset()
        assertEquals(500, tracker.update(500))
    }

    @Test
    fun levelMeterIsLogarithmicAndBounded() {
        assertEquals(0f, LevelMeter.fromAmplitude(0), 0f)
        assertTrue(LevelMeter.fromAmplitude(32_767) > 0.99f)
        assertTrue(LevelMeter.fromAmplitude(100) < LevelMeter.fromAmplitude(1_000))
        assertTrue(LevelMeter.fromAmplitude(1_000) < LevelMeter.fromAmplitude(10_000))
        assertTrue(LevelMeter.fromAmplitude(300) > 0.3f)
        assertTrue(listOf(0, 1, 50, 5_000, 40_000).all { LevelMeter.fromAmplitude(it) in 0f..1f })
    }

    @Test
    fun silentMicrophoneIsDiagnosedAfterTwoAndAHalfSeconds() {
        val monitor = MicHealthMonitor()
        val states = List(30) { monitor.update(0) }
        assertEquals(MicHealth.LISTENING, states[0])
        assertEquals(MicHealth.LISTENING, states[23])
        assertEquals(MicHealth.SILENT, states[24])
    }

    @Test
    fun anySignalMeansTheMicrophoneWorks() {
        val monitor = MicHealthMonitor()
        assertEquals(MicHealth.OK, monitor.update(50))
        val second = MicHealthMonitor()
        repeat(10) { second.update(0) }
        assertEquals(MicHealth.OK, second.update(40))
        val third = MicHealthMonitor()
        third.update(500)
        val after = List(30) { third.update(0) }
        assertEquals(MicHealth.SILENT, after.last())
        third.reset()
        assertEquals(MicHealth.LISTENING, third.update(0))
    }

    @Test
    fun smootherKeepsStableNotesAndRejectsOctaveSpikes() {
        val smoother = PitchSmoother()
        assertEquals(220f, smoother.push(220f), 0f)
        assertEquals(220f, smoother.push(220f), 0f)
        assertEquals(220f, smoother.push(0f), 0f)
        assertEquals(0f, smoother.push(0f), 0f)
        smoother.reset()
        smoother.push(220f)
        smoother.push(220f)
        assertEquals(220f, smoother.push(440f), 0f)
    }

    @Test
    fun frameSizeCoversTheLowestVocalPeriodAtEverySampleRate() {
        assertEquals(1_024, PitchDetector.frameSizeFor(16_000))
        assertEquals(2_048, PitchDetector.frameSizeFor(44_100))
        assertEquals(2_048, PitchDetector.frameSizeFor(48_000))
        listOf(8_000, 16_000, 22_050, 44_100, 48_000).forEach { rate ->
            assertTrue(PitchDetector.frameSizeFor(rate) / 2 > rate / 70)
        }
    }

    @Test
    fun bleedEstimateIsAHighPercentileOfInstrumentalFrames() {
        val estimator = BleedEstimator()
        repeat(7) { estimator.add(1_000) }
        assertEquals(0, estimator.estimate())
        estimator.reset()
        (1..10).forEach { estimator.add(it * 100) }
        assertEquals(900, estimator.estimate())
        repeat(100) { estimator.add(300) }
        assertEquals(300, estimator.estimate())
        estimator.reset()
        assertEquals(0, estimator.estimate())
    }

    @Test
    fun lyricsDoNotPretendToIdentifyInstrumentalIntervals() {
        val lines = listOf(LyricLine(2_000, "a"), LyricLine(6_000, ""), LyricLine(7_000, "b"))
        assertFalse(ScoreCalculator.isInstrumental(lines, 1_000))
        assertFalse(ScoreCalculator.isInstrumental(lines, 3_000))
        assertFalse(ScoreCalculator.isInstrumental(lines, 6_500))
        assertFalse(ScoreCalculator.isInstrumental(lines, 7_500))
        assertFalse(ScoreCalculator.isInstrumental(lines, 17_001))
        assertFalse(ScoreCalculator.isInstrumental(emptyList(), 0))
        assertFalse(ScoreCalculator.isInstrumental(listOf(LyricLine(0, ""), LyricLine(5_000, " ")), 2_000))
    }

    @Test
    fun centsShowTheDeviationFromTheNearestSemitone() {
        assertEquals(0, NoteMath.centsOff(69.0))
        assertEquals(25, NoteMath.centsOff(69.25))
        assertEquals(-25, NoteMath.centsOff(69.75))
        assertEquals(-40, NoteMath.centsOff(60.6))
        assertEquals(0, NoteMath.centsOff(NoteMath.hzToMidi(440.0)))
        assertTrue(NoteMath.centsOff(NoteMath.hzToMidi(446.0)) in 20..26)
    }
}
