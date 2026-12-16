package com.example.karaokestudio.data

import com.example.karaokestudio.domain.pitch.PitchDetector
import com.example.karaokestudio.domain.pitch.PitchFilter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

class PitchFilterTest {

    private fun sine(frequency: Double, rate: Int, seconds: Double, amplitude: Double = 8_000.0): ShortArray =
        ShortArray((rate * seconds).toInt()) { (amplitude * sin(2 * PI * frequency * it / rate)).roundToInt().toShort() }

    private fun peakOfTail(samples: ShortArray): Int = samples.takeLast(samples.size / 2).maxOf { abs(it.toInt()) }

    @Test
    fun gainsFollowTheBandPassDesign() {
        val filter = PitchFilter(16_000)
        assertEquals(0.994, filter.gainAt(300.0, 16_000), 0.02)
        assertTrue(filter.gainAt(50.0, 16_000) < 0.35)
        assertTrue(filter.gainAt(20.0, 16_000) < 0.08)
        assertTrue(filter.gainAt(4_000.0, 16_000) < 0.1)
        assertTrue(filter.gainAt(1_000.0, 16_000) > 0.75)
        assertEquals(1.0, PitchFilter(44_100).gainAt(300.0, 44_100), 0.03)
    }

    @Test
    fun lowestMaleNotesPassTheFilterAlmostUntouched() {
        val filter = PitchFilter(16_000)
        assertTrue(filter.gainAt(70.0, 16_000) > 0.75)
        assertTrue(filter.gainAt(82.4, 16_000) > 0.9)
        assertTrue(filter.gainAt(98.0, 16_000) > 0.95)
        assertTrue(filter.gainAt(123.5, 16_000) > 0.95)
        assertTrue(filter.gainAt(146.8, 16_000) > 0.97)
        assertTrue(filter.gainAt(165.0, 16_000) > 0.97)
        assertEquals(PitchFilter.LOW_CUT_HZ, 65.0, 0.0)
        assertTrue(PitchFilter.LOW_CUT_HZ < 70.0)
    }

    @Test
    fun passesVoiceFrequenciesAndRemovesRumbleAndHiss() {
        val voice = sine(300.0, 16_000, 1.0)
        PitchFilter(16_000).process(voice, voice.size)
        assertTrue(peakOfTail(voice) in 7_600..8_400)

        val rumble = sine(50.0, 16_000, 1.0)
        PitchFilter(16_000).process(rumble, rumble.size)
        assertTrue(peakOfTail(rumble) < 3_200)

        val hiss = sine(4_000.0, 16_000, 1.0)
        PitchFilter(16_000).process(hiss, hiss.size)
        assertTrue(peakOfTail(hiss) < 800)
    }

    @Test
    fun removesConstantOffset() {
        val samples = ShortArray(48_000) { 4_000 }
        PitchFilter(16_000).process(samples, samples.size)
        assertTrue(abs(samples.last().toInt()) < 5)
    }

    @Test
    fun processingInChunksEqualsProcessingAtOnce() {
        val source = sine(220.0, 16_000, 1.0)
        val whole = source.copyOf()
        PitchFilter(16_000).process(whole, whole.size)
        val chunked = source.copyOf()
        val filter = PitchFilter(16_000)
        val piece = ShortArray(1_600)
        var offset = 0
        while (offset < chunked.size) {
            val count = minOf(piece.size, chunked.size - offset)
            System.arraycopy(chunked, offset, piece, 0, count)
            filter.process(piece, count)
            System.arraycopy(piece, 0, chunked, offset, count)
            offset += count
        }
        assertArrayEquals(whole, chunked)
    }

    @Test
    fun filteredToneIsStillRecognised() {
        listOf(130.0, 220.0, 440.0, 880.0).forEach { frequency ->
            val tone = sine(frequency, 16_000, 1.0)
            PitchFilter(16_000).process(tone, tone.size)
            val frame = tone.copyOfRange(tone.size - PitchDetector.FRAME_SIZE, tone.size)
            assertEquals(frequency, PitchDetector.detect(frame).toDouble(), frequency * 0.015)
        }
    }

    @Test
    fun mainsHumAndItsHarmonicsAreRemovedWhenTheNotchesAreForcedOn() {
        val filter = PitchFilter(16_000, adaptiveHum = false)
        for (hz in listOf(50.0, 60.0, 100.0, 120.0, 150.0)) {
            assertTrue("$hz ${filter.gainAt(hz, 16_000)}", filter.gainAt(hz, 16_000) < 0.15)
        }
        assertTrue(filter.gainAt(200.0, 16_000) > 0.97)
        assertTrue(filter.gainAt(440.0, 16_000) > 0.97)
    }

    @Test
    fun noNotchIsDesignedAboveTheNyquistFrequency() {
        val filter = PitchFilter(200)
        assertTrue(filter.gainAt(40.0, 200) >= 0.0)
    }

    private fun runChunks(filter: PitchFilter, signal: ShortArray, chunk: Int = 1_600) {
        var offset = 0
        while (offset + chunk <= signal.size) {
            val part = signal.copyOfRange(offset, offset + chunk)
            filter.process(part, chunk)
            offset += chunk
        }
    }

    private fun tone(frequencies: List<Pair<Double, Double>>, seconds: Double, rate: Int = 16_000): ShortArray =
        ShortArray((seconds * rate).toInt()) { i ->
            frequencies.sumOf { (hz, amplitude) -> amplitude * sin(2 * PI * hz * i / rate) }.toInt().toShort()
        }

    @Test
    fun noNotchIsActiveForAPlainLowMaleVoice() {
        for (hz in listOf(82.4, 98.0, 110.0, 123.5, 146.8)) {
            val filter = PitchFilter(16_000)
            val voice = ShortArray(16_000 * 3) { i ->
                var sum = 0.0
                for (harmonic in 1..8) sum += 3_000.0 / harmonic * sin(2 * PI * hz * harmonic * i / 16_000.0 + 0.1 * (i % 7))
                sum.toInt().toShort()
            }
            runChunks(filter, voice)
            assertTrue("$hz ${filter.activeHumFrequencies()}", filter.activeHumFrequencies().isEmpty())
        }
    }

    @Test
    fun aSteadyHundredHertzHumSwitchesItsNotchOn() {
        val filter = PitchFilter(16_000)
        runChunks(filter, tone(listOf(100.0 to 900.0, 220.0 to 3_000.0), 3.0))
        assertTrue(filter.activeHumFrequencies().contains(100.0))
        assertTrue(!filter.activeHumFrequencies().contains(120.0))
    }

    @Test
    fun theNotchSwitchesOffAgainWhenTheHumStops() {
        val filter = PitchFilter(16_000)
        runChunks(filter, tone(listOf(50.0 to 1_500.0, 300.0 to 3_000.0), 2.0))
        assertTrue(filter.activeHumFrequencies().contains(50.0))
        runChunks(filter, tone(listOf(300.0 to 3_000.0), 3.0))
        assertTrue(filter.activeHumFrequencies().isEmpty())
    }

    @Test
    fun weakHumFarBelowTheVoiceIsLeftAlone() {
        val filter = PitchFilter(16_000)
        runChunks(filter, tone(listOf(100.0 to 30.0, 250.0 to 4_000.0), 3.0))
        assertTrue(filter.activeHumFrequencies().isEmpty())
    }

    @Test
    fun humDetectionWorksAtOtherSampleRates() {
        for (rate in listOf(22_050, 44_100, 48_000)) {
            val filter = PitchFilter(rate)
            runChunks(filter, tone(listOf(100.0 to 1_000.0, 330.0 to 3_000.0), 3.0, rate), chunk = rate / 10)
            assertTrue("$rate", filter.activeHumFrequencies().contains(100.0))
        }
    }

    @Test
    fun filterGainIsStableAtAllSupportedRates() {
        for (rate in listOf(16_000, 22_050, 44_100, 48_000)) {
            val filter = PitchFilter(rate)
            for (hz in listOf(120.0, 200.0, 440.0, 800.0)) {
                val gain = filter.gainAt(hz, rate)
                assertTrue("$rate $hz $gain", gain in 0.85..1.05)
            }
            assertTrue(filter.gainAt(20.0, rate) < 0.05)
        }
    }
    @Test
    fun resetClearsAdaptiveHumStateAndFilterHistory() {
        val filter = PitchFilter(16_000)
        runChunks(filter, tone(listOf(100.0 to 1_000.0, 330.0 to 3_000.0), 3.0))
        assertTrue(filter.activeHumFrequencies().contains(100.0))
        filter.reset()
        assertTrue(filter.activeHumFrequencies().isEmpty())
        assertEquals(1.0, filter.gainAt(100.0, 16_000), 0.0001)
    }

}
