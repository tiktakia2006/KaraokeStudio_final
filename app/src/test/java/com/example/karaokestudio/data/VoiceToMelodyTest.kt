package com.example.karaokestudio.data

import com.example.karaokestudio.audio.ClassicSongs
import com.example.karaokestudio.domain.melody.MelodyNote
import com.example.karaokestudio.domain.melody.ReferenceMelody
import com.example.karaokestudio.domain.melody.VoiceToMelody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class VoiceToMelodyTest {

    private fun sing(melody: ReferenceMelody, seconds: Double, transpose: Double = 0.0, vibrato: Double = 35.0, peak: Double = 6_000.0, fundamental: Double = 1.0): ShortArray =
        VoiceSynth.render(
            Voice(
                f0 = { t -> VoiceSynth.midiToHz((melody.noteAt((t * 1000).toLong())?.midi ?: 60) + transpose) },
                vibratoCents = vibrato,
                peak = peak,
                fundamentalGain = fundamental,
                envelope = { t -> if (melody.noteAt((t * 1000).toLong()) != null) 1.0 else 0.0 }
            ),
            seconds
        )

    private fun compare(expected: ReferenceMelody, actual: ReferenceMelody, transpose: Int = 0): Triple<Int, Int, Int> {
        var pitchOk = 0
        var timingOk = 0
        for (note in expected.notes) {
            val found = actual.notes.minByOrNull { abs(it.startMs - note.startMs) } ?: continue
            if (abs(found.midi - (note.midi + transpose)) <= 1) pitchOk++
            if (abs(found.startMs - note.startMs) <= 150) timingOk++
        }
        return Triple(expected.notes.size, pitchOk, timingOk)
    }

    @Test
    fun aSungClassicIsTurnedBackIntoItsNotes() {
        val song = ClassicSongs.bySlug("classic-twinkle")!!
        val reference = ClassicSongs.melody(song)
        val analysis = VoiceToMelody.extract(sing(reference, ClassicSongs.seconds(song).toDouble()), VoiceSynth.RATE)
        val (total, pitchOk, timingOk) = compare(reference, analysis.melody)
        assertTrue("notes ${analysis.noteCount} of $total", abs(analysis.noteCount - total) <= 3)
        assertTrue("pitch $pitchOk/$total", pitchOk >= total * 0.9)
        assertTrue("timing $timingOk/$total", timingOk >= total * 0.9)
        assertTrue("confidence ${analysis.confidence}", analysis.confidence >= VoiceToMelody.MIN_USABLE_CONFIDENCE)
    }

    @Test
    fun everyClassicSurvivesAWideVibratoAndAWeakFundamental() {
        for (song in ClassicSongs.all) {
            val reference = ClassicSongs.melody(song)
            val signal = sing(reference, ClassicSongs.seconds(song).toDouble(), vibrato = 55.0, fundamental = 0.2)
            val analysis = VoiceToMelody.extract(signal, VoiceSynth.RATE)
            val (total, pitchOk, timingOk) = compare(reference, analysis.melody)
            assertTrue("${song.slug} pitch $pitchOk/$total", pitchOk >= total * 0.85)
            assertTrue("${song.slug} timing $timingOk/$total", timingOk >= total * 0.8)
        }
    }

    @Test
    fun aMaleVoiceAnOctaveLowerGivesTheSameMelodyOneOctaveDown() {
        val song = ClassicSongs.bySlug("classic-ode-to-joy")!!
        val reference = ClassicSongs.melody(song)
        val analysis = VoiceToMelody.extract(sing(reference, ClassicSongs.seconds(song).toDouble(), transpose = -12.0), VoiceSynth.RATE)
        val (total, pitchOk, _) = compare(reference, analysis.melody, transpose = -12)
        assertTrue("pitch $pitchOk/$total", pitchOk >= total * 0.85)
    }

    @Test
    fun otherSampleRatesGiveTheSameNotes() {
        val reference = ReferenceMelody(listOf(MelodyNote(500, 1_400, 60), MelodyNote(1_600, 2_500, 64), MelodyNote(2_700, 3_600, 67)))
        for (rate in listOf(16_000, 44_100, 48_000)) {
            val signal = VoiceSynth.render(
                Voice(
                    f0 = { t -> VoiceSynth.midiToHz((reference.noteAt((t * 1000).toLong())?.midi ?: 60).toDouble()) },
                    envelope = { t -> if (reference.noteAt((t * 1000).toLong()) != null) 1.0 else 0.0 }
                ),
                4.0,
                rate = rate
            )
            val analysis = VoiceToMelody.extract(signal, rate)
            assertEquals("$rate", listOf(60, 64, 67), analysis.melody.notes.map { it.midi })
            assertTrue("$rate", abs(analysis.melody.notes.first().startMs - 500) <= 150)
        }
    }

    @Test
    fun silenceAndNoiseGiveNoNotesAndZeroConfidence() {
        val silence = VoiceToMelody.extract(ShortArray(16_000 * 3), 16_000)
        assertTrue(silence.melody.isEmpty)
        assertEquals(0f, silence.confidence, 0f)
        val random = java.util.Random(3)
        val noise = VoiceToMelody.extract(ShortArray(16_000 * 3) { (random.nextGaussian() * 800).toInt().toShort() }, 16_000)
        assertTrue(noise.confidence < VoiceToMelody.MIN_USABLE_CONFIDENCE || noise.noteCount <= 3)
    }

    @Test
    fun anOffsetMovesEveryExtractedNote() {
        val reference = ReferenceMelody(listOf(MelodyNote(500, 1_400, 60), MelodyNote(1_600, 2_500, 64)))
        val signal = sing(reference, 3.2)
        val plain = VoiceToMelody.extract(signal, VoiceSynth.RATE)
        val shifted = VoiceToMelody.extract(signal, VoiceSynth.RATE, offsetMs = 300)
        assertEquals(plain.melody.notes.map { it.startMs + 300 }, shifted.melody.notes.map { it.startMs })
    }

    @Test
    fun aShortBurstIsNotANote() {
        val reference = ReferenceMelody(listOf(MelodyNote(500, 560, 60), MelodyNote(1_000, 2_000, 64)))
        val analysis = VoiceToMelody.extract(sing(reference, 2.5), VoiceSynth.RATE)
        assertEquals(listOf(64), analysis.melody.notes.map { it.midi })
    }

    @Test
    fun slidingBetweenTwoNotesDoesNotCreateAFlurryOfNotes() {
        val signal = VoiceSynth.render(
            Voice(f0 = { t -> VoiceSynth.midiToHz(60.0 + (if (t < 1.0) 0.0 else if (t < 1.3) (t - 1.0) / 0.3 * 4 else 4.0)) }),
            2.5
        )
        val analysis = VoiceToMelody.extract(signal, VoiceSynth.RATE)
        assertTrue("${analysis.melody.notes.map { it.midi }}", analysis.noteCount in 2..4)
        assertEquals(60, analysis.melody.notes.first().midi)
        assertEquals(64, analysis.melody.notes.last().midi)
    }
}
