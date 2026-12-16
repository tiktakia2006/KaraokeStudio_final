package com.example.karaokestudio.data

import com.example.karaokestudio.audio.DemoAudioGenerator
import com.example.karaokestudio.audio.DemoMelody
import com.example.karaokestudio.domain.lyrics.LyricLine
import com.example.karaokestudio.domain.melody.ReferenceMelody
import com.example.karaokestudio.domain.pitch.PitchDetector
import com.example.karaokestudio.domain.pitch.PitchFilter
import com.example.karaokestudio.domain.pitch.PitchSmoother
import com.example.karaokestudio.domain.scoring.BleedEstimator
import com.example.karaokestudio.domain.scoring.NoiseFloorTracker
import com.example.karaokestudio.domain.scoring.ScoreCalculator
import com.example.karaokestudio.domain.scoring.ScoreMode
import com.example.karaokestudio.domain.scoring.ScoreResult
import com.example.karaokestudio.domain.scoring.VoiceSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SingingEndToEndTest {

    private val rate = VoiceSynth.RATE
    private val preset = DemoAudioGenerator.presetFor("morning-wave")!!
    private val melody = DemoMelody.forPreset(preset)
    private val seconds = 36.0
    private val lines = listOf(LyricLine(0, "")) + (0 until 4).map { LyricLine(3_000L + it * 8_000L, "рядок ${it + 1}") } + LyricLine(35_000, "")

    private fun frequencyOf(reference: ReferenceMelody, offset: Double, octave: Int, lagMs: Long): (Double) -> Double = { t ->
        val note = reference.noteAt((t * 1000).toLong() - lagMs)
        VoiceSynth.midiToHz((note?.midi ?: 60) + offset + 12.0 * octave)
    }

    private fun gate(reference: ReferenceMelody, lagMs: Long): (Double) -> Double = { t ->
        val time = (t * 1000).toLong()
        if (reference.noteAt(time - lagMs) != null) 1.0 else 0.0
    }

    private fun chain(signal: ShortArray): List<VoiceSample> {
        val filter = PitchFilter(rate)
        val smoother = PitchSmoother()
        val floorTracker = NoiseFloorTracker()
        val bleed = BleedEstimator()
        val size = PitchDetector.frameSizeFor(rate)
        val chunk = rate / 10
        val window = ShortArray(size)
        val samples = ArrayList<VoiceSample>()
        var filled = 0
        var offset = 0
        val base = ScoreCalculator.baseGate(50)
        while (offset + chunk <= signal.size) {
            var peak = 0
            for (i in offset until offset + chunk) peak = maxOf(peak, abs(signal[i].toInt()))
            val analysis = signal.copyOfRange(offset, offset + chunk)
            filter.process(analysis, chunk)
            val take = minOf(chunk, size)
            System.arraycopy(window, take, window, 0, size - take)
            System.arraycopy(analysis, chunk - take, window, size - take, take)
            filled = minOf(size, filled + take)
            val rawPitch = if (filled >= size) PitchDetector.detect(window, rate) else 0f
            val pitch = smoother.push(rawPitch)
            val time = (offset + chunk) * 1000L / rate
            if (ScoreCalculator.isInstrumental(lines, time, melody)) bleed.add(peak)
            val floor = maxOf(floorTracker.update(peak), bleed.estimate())
            samples.add(VoiceSample(time, peak, pitch, floor))
            offset += chunk
        }
        return samples
    }

    private fun score(signal: ShortArray, reference: ReferenceMelody? = melody, semitones: Int = 0): ScoreResult =
        ScoreCalculator.calculate(chain(signal), lines, ScoreCalculator.baseGate(50), reference, semitones)!!

    private fun singer(offset: Double = 0.0, octave: Int = 0, lagMs: Long = 120, peak: Double = 6_000.0, backing: Boolean = false, fundamentalGain: Double = 1.0): ShortArray =
        VoiceSynth.render(
            Voice(
                f0 = frequencyOf(melody, offset, octave, lagMs),
                peak = peak,
                fundamentalGain = fundamentalGain,
                envelope = gate(melody, lagMs)
            ),
            seconds,
            backing = backing,
            backingLevel = 500.0
        )

    @Test
    fun singingTheDemoMelodyWithNaturalDelayScoresWell() {
        val result = score(singer())
        assertEquals(ScoreMode.MELODY, result.mode)
        assertTrue("score ${result.score} pitch ${result.pitchAccuracy} rhythm ${result.rhythmAccuracy}", result.score >= 75)
        assertTrue(result.pitchAccuracy!! > 0.8f)
    }

    @Test
    fun singingAnOctaveLowerStillScoresButBelowTheExactOctave() {
        val exact = score(singer())
        val lower = score(singer(octave = -1))
        assertTrue("lower ${lower.score} exact ${exact.score}", lower.score >= 50)
        assertTrue("lower ${lower.pitchAccuracy} exact ${exact.pitchAccuracy}", lower.pitchAccuracy!! >= exact.pitchAccuracy!! - 0.25f)
    }

    @Test
    fun singingTheWrongNotesScoresLow() {
        val result = score(singer(offset = 3.0))
        assertTrue("score ${result.score} pitch ${result.pitchAccuracy}", result.score <= 35)
    }

    @Test
    fun singingWithAWeakFundamentalOverMusicStillScores() {
        val result = score(singer(fundamentalGain = 0.1, backing = true))
        assertTrue("score ${result.score} pitch ${result.pitchAccuracy}", result.score >= 60)
    }

    @Test
    fun transposedPlaybackIsFollowedWhenTheSingerTransposesToo() {
        val transposed = VoiceSynth.render(
            Voice(f0 = frequencyOf(melody, 2.0, 0, 120), envelope = gate(melody, 120)),
            seconds
        )
        val followed = score(transposed, semitones = 2)
        val ignored = score(transposed, semitones = 0)
        assertTrue("followed ${followed.score} pitch ${followed.pitchAccuracy} rhythm ${followed.rhythmAccuracy} share ${followed.activeShare}", followed.score >= 75)
        assertTrue("followed ${followed.score} ignored ${ignored.score}", ignored.score <= followed.score - 30)
    }

    @Test
    fun silenceScoresZero() {
        val result = score(ShortArray((seconds * rate).toInt()))
        assertEquals(0, result.score)
    }

    @Test
    fun musicBleedAloneDoesNotLookLikeSinging() {
        val bleed = VoiceSynth.render(
            Voice(f0 = frequencyOf(melody, 0.0, 0, 0), peak = 1_500.0, envelope = { 1.0 }, breath = 0.0),
            seconds,
            backing = true,
            backingLevel = 600.0
        )
        val result = score(bleed)
        assertTrue("score ${result.score}", result.score <= 20)
    }

    @Test
    fun speakingInsteadOfSingingScoresLow() {
        val speech = VoiceSynth.render(
            Voice(f0 = { t -> 120.0 + 25.0 * kotlin.math.sin(t * 9.0) + 20.0 * kotlin.math.sin(t * 2.3) }, vibratoCents = 0.0, envelope = { t -> if ((t * 1000).toLong() % 2_400 < 1_600) 1.0 else 0.0 }),
            seconds
        )
        val result = score(speech)
        assertTrue("score ${result.score} pitch ${result.pitchAccuracy}", result.score <= 40)
    }
}
