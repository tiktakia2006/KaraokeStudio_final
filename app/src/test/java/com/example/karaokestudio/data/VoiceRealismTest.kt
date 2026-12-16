package com.example.karaokestudio.data

import com.example.karaokestudio.domain.pitch.NoteMath
import com.example.karaokestudio.domain.pitch.PitchDetector
import com.example.karaokestudio.domain.pitch.PitchFilter
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

class VoiceRealismTest {

    private val rate = 16_000

    private fun render(voice: Voice, seconds: Double, backing: Boolean = false): ShortArray =
        VoiceSynth.render(voice, seconds, backing)

    private class Report(val within50: Double, val within100: Double, val octaveErrors: Double, val missed: Double, val medianCents: Double)

    private fun analyse(signal: ShortArray, expected: (Double) -> Double, skipSeconds: Double = 0.0): Report {
        val filter = PitchFilter(rate)
        val size = PitchDetector.frameSizeFor(rate)
        val hop = rate / 10
        val errors = ArrayList<Double>()
        var frames = 0
        var near = 0
        var close = 0
        var octave = 0
        var missed = 0
        var start = size
        while (start + size <= signal.size) {
            val frame = signal.copyOfRange(start - size, start)
            val warm = signal.copyOfRange(maxOf(0, start - size * 2), start - size)
            val padded = warm + frame
            filter.process(padded, padded.size)
            val detected = PitchDetector.detect(padded.copyOfRange(warm.size, padded.size), rate)
            val centre = (start - size / 2).toDouble() / rate
            val target = expected(centre)
            if (centre < skipSeconds) {
                start += hop
                continue
            }
            frames++
            if (detected <= 0f) {
                missed++
            } else {
                val cents = 1_200.0 * kotlin.math.ln(detected / target) / kotlin.math.ln(2.0)
                errors.add(abs(cents))
                if (abs(cents) <= 100.0) close++
                if (abs(cents) <= 50.0) near++
                else if (abs(abs(cents) - 1_200.0) <= 100.0 || abs(abs(cents) - 700.0) <= 100.0 || abs(abs(cents) - 1_900.0) <= 100.0) octave++
            }
            start += hop
        }
        val sorted = errors.sorted()
        val median = if (sorted.isEmpty()) 9_999.0 else sorted[sorted.size / 2]
        return Report(near.toDouble() / frames, close.toDouble() / frames, octave.toDouble() / frames, missed.toDouble() / frames, median)
    }

    private fun check(name: String, report: Report, minWithin: Double = 0.9, maxOctave: Double = 0.05, vibrato: Double = 35.0, minWithin100: Double = 0.95) {
        val text = "$name within50=${"%.2f".format(report.within50)} within100=${"%.2f".format(report.within100)} octave=${"%.2f".format(report.octaveErrors)} missed=${"%.2f".format(report.missed)} median=${"%.1f".format(report.medianCents)}"
        assertTrue(text, report.within100 >= minWithin100)
        assertTrue(text, report.within50 >= minWithin)
        assertTrue(text, report.octaveErrors <= maxOctave)
        assertTrue(text, report.missed <= 0.1)
        assertTrue(text, report.medianCents < vibrato * 0.7 + 10.0)
    }

    private fun steady(hz: Double): (Double) -> Double = { hz }

    @Test
    fun lowMaleVoicesAreTrackedWithoutOctaveErrors() {
        for (hz in listOf(82.41, 98.0, 110.0, 130.81)) {
            check("male $hz", analyse(render(Voice(steady(hz)), 3.0), steady(hz)))
        }
    }

    @Test
    fun femaleAndHighVoicesAreTracked() {
        for (hz in listOf(196.0, 261.63, 329.63, 440.0, 523.25, 659.25, 783.99)) {
            check("female $hz", analyse(render(Voice(steady(hz)), 3.0), steady(hz)))
        }
    }

    @Test
    fun weakFundamentalLikeAPhoneMicrophoneDoesNotCauseOctaveJumps() {
        for (hz in listOf(110.0, 146.83, 220.0, 293.66)) {
            check("weak fundamental $hz", analyse(render(Voice(steady(hz), fundamentalGain = 0.08), 3.0), steady(hz)))
        }
    }

    @Test
    fun wideVibratoStaysOnTheNote() {
        for (hz in listOf(165.0, 247.0, 392.0)) {
            check("vibrato $hz", analyse(render(Voice(steady(hz), vibratoCents = 70.0), 3.0), steady(hz)), minWithin = 0.4, vibrato = 70.0)
        }
    }

    @Test
    fun quietAndBreathySingingIsStillDetected() {
        for (hz in listOf(196.0, 330.0)) {
            check("quiet $hz", analyse(render(Voice(steady(hz), peak = 900.0, breath = 0.12), 3.0), steady(hz)), minWithin = 0.8, maxOctave = 0.08)
        }
    }

    @Test
    fun voiceOverBackingMusicIsFollowed() {
        for (hz in listOf(165.0, 294.0, 440.0)) {
            check("backing $hz", analyse(render(Voice(steady(hz), peak = 9_000.0), 3.0, backing = true), steady(hz)), minWithin = 0.8, maxOctave = 0.1)
        }
    }

    @Test
    fun slidesBetweenNotesFollowThePitch() {
        val glide: (Double) -> Double = { t -> 196.0 * 2.0.pow((t / 3.0).coerceIn(0.0, 1.0) * 7.0 / 12.0) }
        val report = analyse(render(Voice(glide, vibratoCents = 0.0), 3.0), glide)
        check("glide", report, minWithin = 0.8, vibrato = 0.0)
    }

    private fun degrade(signal: ShortArray, transform: (Int, Int) -> Double): ShortArray =
        ShortArray(signal.size) { transform(it, signal[it].toInt()).toInt().coerceIn(-32_768, 32_767).toShort() }

    @Test
    fun mainsHumUnderTheVoiceDoesNotConfuseTheDetector() {
        for (hz in listOf(98.0, 123.47, 165.0, 247.0, 330.0)) {
            val clean = render(Voice(steady(hz), peak = 5_000.0), 4.0)
            val noisy = degrade(clean) { i, v -> v + 1_800.0 * kotlin.math.sin(2 * Math.PI * 50.0 * i / rate) + 900.0 * kotlin.math.sin(2 * Math.PI * 100.0 * i / rate) }
            check("hum overall $hz", analyse(noisy, steady(hz)), minWithin = 0.7, maxOctave = 0.25, minWithin100 = 0.8)
            check("hum after adaptation $hz", analyse(noisy, steady(hz), skipSeconds = 0.8), minWithin = 0.9, maxOctave = 0.05)
        }
    }

    @Test
    fun whiteRoomNoiseAtModerateLevelIsTolerated() {
        val random = java.util.Random(5)
        for (hz in listOf(196.0, 294.0, 440.0)) {
            val clean = render(Voice(steady(hz), peak = 6_000.0), 3.0)
            val noisy = degrade(clean) { _, v -> v + random.nextGaussian() * 700.0 }
            check("noise $hz", analyse(noisy, steady(hz)), minWithin = 0.8, maxOctave = 0.1)
        }
    }

    @Test
    fun aConstantOffsetFromTheMicrophoneIsIgnored() {
        for (hz in listOf(131.0, 262.0)) {
            val clean = render(Voice(steady(hz), peak = 5_000.0), 3.0)
            val shifted = degrade(clean) { _, v -> v + 4_000.0 }
            check("offset $hz", analyse(shifted, steady(hz)), minWithin = 0.85)
        }
    }

    @Test
    fun loudSingingThatClipsIsStillTracked() {
        for (hz in listOf(147.0, 220.0, 392.0)) {
            val clean = render(Voice(steady(hz), peak = 9_000.0), 3.0)
            val clipped = degrade(clean) { _, v -> (v * 3.2).coerceIn(-9_000.0, 9_000.0) }
            check("clipped $hz", analyse(clipped, steady(hz)), minWithin = 0.8, maxOctave = 0.1)
        }
    }

    @Test
    fun differentVowelsDoNotChangeTheDetectedNote() {
        val vowels = listOf(doubleArrayOf(300.0, 2_300.0), doubleArrayOf(700.0, 1_200.0), doubleArrayOf(800.0, 1_150.0), doubleArrayOf(500.0, 1_000.0))
        for (formants in vowels) {
            for (hz in listOf(110.0, 220.0, 440.0)) {
                check("vowel ${formants[0]} $hz", analyse(render(Voice(steady(hz), formants = formants), 3.0), steady(hz)))
            }
        }
    }

    private fun lowRange(): List<Double> {
        val result = ArrayList<Double>()
        var hz = 73.42
        while (hz <= 250.0) {
            result.add(hz)
            hz *= Math.pow(2.0, 1.0 / 12.0)
        }
        return result
    }

    @Test
    fun everySemitoneFromD2To250HzIsTrackedByARegularVoice() {
        val failures = ArrayList<String>()
        for (hz in lowRange()) {
            val report = analyse(render(Voice(steady(hz), peak = 5_000.0), 2.5), steady(hz), skipSeconds = 0.3)
            if (report.within50 < 0.85 || report.octaveErrors > 0.1) failures.add("%.1f within50=%.2f octave=%.2f".format(hz, report.within50, report.octaveErrors))
        }
        assertTrue(failures.toString(), failures.isEmpty())
    }

    @Test
    fun everySemitoneInTheLowRangeSurvivesAWeakFundamentalAndQuietLevel() {
        val failures = ArrayList<String>()
        for (hz in lowRange()) {
            val report = analyse(render(Voice(steady(hz), peak = 1_200.0, fundamentalGain = 0.15, breath = 0.06), 2.5), steady(hz), skipSeconds = 0.3)
            if (report.within50 < 0.8 || report.octaveErrors > 0.15) failures.add("%.1f within50=%.2f octave=%.2f".format(hz, report.within50, report.octaveErrors))
        }
        assertTrue(failures.toString(), failures.isEmpty())
    }

    @Test
    fun everySemitoneInTheLowRangeIsTrackedWithA100HzHumPresent() {
        val failures = ArrayList<String>()
        for (hz in lowRange()) {
            val clean = render(Voice(steady(hz), peak = 5_000.0), 3.0)
            val noisy = degrade(clean) { i, v -> v + 800.0 * kotlin.math.sin(2 * Math.PI * 100.0 * i / rate) }
            val report = analyse(noisy, steady(hz), skipSeconds = 0.9)
            if (report.within50 < 0.8 || report.octaveErrors > 0.15) failures.add("%.1f within50=%.2f octave=%.2f".format(hz, report.within50, report.octaveErrors))
        }
        assertTrue(failures.toString(), failures.isEmpty())
    }
}
