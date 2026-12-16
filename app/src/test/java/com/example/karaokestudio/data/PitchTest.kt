package com.example.karaokestudio.data

import com.example.karaokestudio.audio.DemoAudioGenerator
import com.example.karaokestudio.domain.lyrics.LyricLine
import com.example.karaokestudio.domain.pitch.NoteMath
import com.example.karaokestudio.domain.pitch.PitchDetector
import com.example.karaokestudio.domain.pitch.MicSignalQuality
import com.example.karaokestudio.domain.scoring.ScoreCalculator
import com.example.karaokestudio.domain.scoring.VoiceSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class PitchTest {

    private fun sine(freq: Double, amplitude: Double = 8_000.0): ShortArray =
        ShortArray(PitchDetector.FRAME_SIZE) { i ->
            (amplitude * sin(2 * PI * freq * i / PitchDetector.SAMPLE_RATE)).toInt().toShort()
        }

    private fun voice(freq: Double): ShortArray =
        ShortArray(PitchDetector.FRAME_SIZE) { i ->
            var sum = 0.0
            for (k in 1..5) sum += sin(2 * PI * freq * k * i / PitchDetector.SAMPLE_RATE) / k
            (6_000 * sum).toInt().toShort()
        }

    private fun assertClose(expected: Double, actual: Float, tolerance: Double = 0.012) {
        assertTrue("очікувалось $expected, отримано $actual", abs(actual - expected) / expected < tolerance)
    }

    @Test
    fun detectsPureTonesAcrossTheVocalRange() {
        for (freq in listOf(82.41, 110.0, 196.0, 261.63, 329.63, 440.0, 659.25, 880.0)) {
            assertClose(freq, PitchDetector.detect(sine(freq)))
        }
    }

    @Test
    fun detectsTonesWithHarmonicsLikeAVoice() {
        for (freq in listOf(130.81, 196.0, 293.66, 392.0)) {
            assertClose(freq, PitchDetector.detect(voice(freq)), 0.015)
        }
    }

    @Test
    fun ignoresSilenceQuietSoundAndConstantOffset() {
        assertEquals(0f, PitchDetector.detect(ShortArray(PitchDetector.FRAME_SIZE)), 0f)
        assertEquals(0f, PitchDetector.detect(sine(220.0, amplitude = 200.0)), 0f)
        assertEquals(0f, PitchDetector.detect(ShortArray(PitchDetector.FRAME_SIZE) { 5_000 }), 0f)
    }

    @Test
    fun pitchDetectionWorksAcrossSupportedCaptureSampleRates() {
        val frequencies = listOf(82.41, 110.0, 146.83, 196.0, 220.0, 261.63, 329.63, 440.0, 659.25, 880.0)
        for (rate in listOf(8_000, 16_000, 22_050, 44_100, 48_000)) {
            val size = PitchDetector.frameSizeFor(rate)
            for (frequency in frequencies) {
                val frame = ShortArray(size) { i ->
                    val fundamental = sin(2 * PI * frequency * i / rate)
                    val second = sin(4 * PI * frequency * i / rate)
                    val third = sin(6 * PI * frequency * i / rate)
                    (6_000 * fundamental + 1_800 * second + 900 * third).toInt().toShort()
                }
                val detected = PitchDetector.detect(frame, rate)
                assertTrue("$rate Hz: expected $frequency Hz, got $detected", detected > 0f)
                assertTrue("$rate Hz: expected $frequency Hz, got $detected", abs(detected - frequency) / frequency < 0.02)
            }
        }
    }

    @Test
    fun convertsFrequenciesToNotes() {
        assertEquals("Ля4", NoteMath.noteName(NoteMath.hzToMidi(440.0)))
        assertEquals("До4", NoteMath.noteName(NoteMath.hzToMidi(261.63)))
        assertEquals("Ля3", NoteMath.noteName(NoteMath.hzToMidi(220.0)))
        assertEquals(0.0, NoteMath.circularDistance(NoteMath.pitchClass(57.0), NoteMath.pitchClass(69.0)), 1e-9)
        assertEquals(1.0, NoteMath.circularDistance(11.5, 0.5), 1e-9)
    }

    @Test
    fun clarityIsHighForAPureToneAndLowForNoise() {
        val tone = PitchDetector.read(sine(220.0))
        assertTrue("tone ${tone.clarity}", tone.clarity > 0.9f)
        assertEquals(220.0, tone.hz.toDouble(), 2.0)
        val random = java.util.Random(4)
        val noise = ShortArray(PitchDetector.FRAME_SIZE) { (random.nextGaussian() * 3_000).toInt().toShort() }
        val reading = PitchDetector.read(noise)
        assertTrue("noise ${reading.hz} ${reading.clarity}", reading.hz == 0f || reading.clarity < 0.6f)
    }

    @Test
    fun silenceHasNoPitchAndNoClarity() {
        val reading = PitchDetector.read(ShortArray(PitchDetector.FRAME_SIZE))
        assertEquals(0f, reading.hz, 0f)
        assertEquals(0f, reading.clarity, 0f)
    }

    @Test
    fun detectAndReadAgree() {
        val frame = sine(330.0)
        assertEquals(PitchDetector.detect(frame), PitchDetector.read(frame).hz, 0f)
    }

    @Test
    fun microphoneSignalDiagnosticsDistinguishSilenceUsableAndClipping() {
        val silence = MicSignalQuality.analyze(ShortArray(1_600))
        assertEquals(MicSignalQuality.Status.TOO_QUIET, silence.status)
        assertEquals(0, silence.rms)

        val voiceLike = sine(220.0, amplitude = 5_000.0)
        val usable = MicSignalQuality.analyze(voiceLike)
        assertEquals(MicSignalQuality.Status.USABLE, usable.status)
        assertTrue(usable.rms > 1_000)
        assertTrue(usable.peak in 4_900..5_000)

        val clipped = ShortArray(1_600) { if (it % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE }
        val overload = MicSignalQuality.analyze(clipped)
        assertEquals(MicSignalQuality.Status.CLIPPING, overload.status)
        assertEquals(100, overload.clippedPercent)
    }

    @Test
    fun microphoneDiagnosticsRespectPartialBufferAndEmptyInput() {
        val samples = shortArrayOf(1_000, -1_000, 32_767, 32_767)
        val partial = MicSignalQuality.analyze(samples, 2)
        assertEquals(1_000, partial.peak)
        assertEquals(0, partial.clippedPercent)
        assertEquals(MicSignalQuality.Status.NO_DATA, MicSignalQuality.analyze(samples, 0).status)
    }

}
