package com.example.karaokestudio.data

import com.example.karaokestudio.audio.ClassicSongs
import com.example.karaokestudio.audio.DemoAudioGenerator
import com.example.karaokestudio.audio.WavInfo
import com.example.karaokestudio.domain.lyrics.LrcParser
import com.example.karaokestudio.domain.lyrics.SyllableCounter
import com.example.karaokestudio.domain.pitch.PitchDetector
import com.example.karaokestudio.domain.pitch.PitchFilter
import com.example.karaokestudio.domain.pitch.PitchSmoother
import com.example.karaokestudio.domain.scoring.ScoreCalculator
import com.example.karaokestudio.domain.scoring.ScoreMode
import com.example.karaokestudio.domain.scoring.VoiceSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class ClassicSongsTest {

    @Test
    fun noteNamesBecomeMidiNumbers() {
        assertEquals(60, ClassicSongs.midiOf("C4"))
        assertEquals(69, ClassicSongs.midiOf("A4"))
        assertEquals(66, ClassicSongs.midiOf("F#4"))
        assertEquals(58, ClassicSongs.midiOf("Bb3"))
        assertEquals(55, ClassicSongs.midiOf("G3"))
        for (bad in listOf("H4", "C", "C44", "4C", "")) {
            val failed = try {
                ClassicSongs.midiOf(bad)
                false
            } catch (e: IllegalArgumentException) {
                true
            }
            assertTrue(bad, failed)
        }
    }

    @Test
    fun noteTextSupportsRestsAndRejectsBrokenTokens() {
        val parsed = ClassicSongs.parseNotes("C4:1 R:0.5 D4:2")
        assertEquals(listOf(60, null, 62), parsed.map { it.first })
        assertEquals(3.5, parsed.sumOf { it.second }, 0.0001)
        val failed = try {
            ClassicSongs.parseNotes("C4")
            false
        } catch (e: IllegalArgumentException) {
            true
        }
        assertTrue(failed)
    }

    @Test
    fun everyClassicHasAPlayableMonophonicMelodyInAVocalRange() {
        assertTrue(ClassicSongs.all.size >= 4)
        for (song in ClassicSongs.all) {
            val melody = ClassicSongs.melody(song)
            assertTrue(song.slug, melody.notes.size >= 14)
            var previousEnd = 0L
            for (note in melody.notes) {
                assertTrue("${song.slug} ${note.midi}", note.midi in 55..80)
                assertTrue(song.slug, note.startMs >= previousEnd)
                previousEnd = note.endMs
            }
            assertTrue(song.slug, melody.lastEndMs <= ClassicSongs.durationMs(song))
        }
    }

    @Test
    fun theWordsFitTheNotesOfEachPhrase() {
        for (song in ClassicSongs.all) {
            for (phrase in song.phrases) {
                val notes = ClassicSongs.parseNotes(phrase.notes).count { it.first != null }
                val syllables = SyllableCounter.count(phrase.lyric)
                assertTrue("${song.slug}: ${phrase.lyric} $syllables vs $notes", abs(notes - syllables) <= 1)
            }
        }
    }

    @Test
    fun theTimedLyricsFollowThePhrasesAndStayInsideTheSong() {
        for (song in ClassicSongs.all) {
            val parsed = LrcParser.parse(ClassicSongs.lrc(song), ClassicSongs.durationMs(song))
            assertEquals(song.slug, song.phrases.size + 2, parsed.size)
            assertEquals("", parsed.first().text)
            assertEquals("", parsed.last().text)
            assertEquals(song.phrases.map { it.lyric }, parsed.drop(1).dropLast(1).map { it.text })
            val times = parsed.map { it.timeMs }
            assertEquals(times.sorted(), times)
            assertTrue(song.slug, times.last() <= ClassicSongs.durationMs(song))
            assertTrue(song.slug, parsed[1].timeMs >= (ClassicSongs.INTRO_BEATS * 60_000 / song.bpm).toLong() - 10)
        }
    }

    @Test
    fun classicSongsAreKnownToTheGenerator() {
        for (song in ClassicSongs.all) {
            val preset = DemoAudioGenerator.presetFor(song.slug)
            assertNotNull(song.slug, preset)
            assertEquals(ClassicSongs.seconds(song), preset!!.seconds)
            assertEquals(song.chords.size, preset.chords!!.size)
        }
        assertNull(DemoAudioGenerator.presetFor("classic-unknown"))
    }

    @Test
    fun theBackingFollowsTheChordsOfTheClassic() {
        val preset = DemoAudioGenerator.presetFor("classic-twinkle")!!
        val barMs = 60_000.0 / preset.bpm * 4
        assertEquals(listOf(0, 4, 7), DemoAudioGenerator.chordAt(preset, 10).toList())
        assertEquals(listOf(5, 9, 12), DemoAudioGenerator.chordAt(preset, (barMs * 3 + 10).toLong()).toList())
    }

    @Test
    fun everyClassicRendersToAWaveFileOfTheDeclaredLength() {
        for (song in ClassicSongs.all) {
            val directory = File(System.getProperty("java.io.tmpdir"), "karaoke-classic-${System.nanoTime()}")
            val file = File(directory, "${song.slug}.wav")
            try {
                DemoAudioGenerator.render(DemoAudioGenerator.presetFor(song.slug)!!, file)
                assertEquals(song.slug, ClassicSongs.durationMs(song), WavInfo.durationMs(file))
            } finally {
                directory.deleteRecursively()
            }
        }
    }

    @Test
    fun singingTheClassicMelodyScoresHighAndSingingAnotherTuneDoesNot() {
        val song = ClassicSongs.bySlug("classic-twinkle")!!
        val melody = ClassicSongs.melody(song)
        val lines = LrcParser.parse(ClassicSongs.lrc(song), ClassicSongs.durationMs(song))
        val seconds = ClassicSongs.durationMs(song) / 1000.0

        fun sampleFor(offset: Double): List<VoiceSample> {
            val signal = VoiceSynth.render(
                Voice(
                    f0 = { t -> VoiceSynth.midiToHz((melody.noteAt((t * 1000).toLong() - 120)?.midi ?: 60) + offset) },
                    envelope = { t -> if (melody.noteAt((t * 1000).toLong() - 120) != null) 1.0 else 0.0 }
                ),
                seconds
            )
            val filter = PitchFilter(VoiceSynth.RATE)
            val smoother = PitchSmoother()
            val size = PitchDetector.frameSizeFor(VoiceSynth.RATE)
            val chunk = VoiceSynth.RATE / 10
            val window = ShortArray(size)
            val samples = ArrayList<VoiceSample>()
            var offsetIndex = 0
            var filled = 0
            while (offsetIndex + chunk <= signal.size) {
                var peak = 0
                for (i in offsetIndex until offsetIndex + chunk) peak = maxOf(peak, abs(signal[i].toInt()))
                val analysis = signal.copyOfRange(offsetIndex, offsetIndex + chunk)
                filter.process(analysis, chunk)
                val take = minOf(chunk, size)
                System.arraycopy(window, take, window, 0, size - take)
                System.arraycopy(analysis, chunk - take, window, size - take, take)
                filled = minOf(size, filled + take)
                val pitch = smoother.push(if (filled >= size) PitchDetector.detect(window, VoiceSynth.RATE) else 0f)
                samples.add(VoiceSample((offsetIndex + chunk) * 1000L / VoiceSynth.RATE, peak, pitch, 0))
                offsetIndex += chunk
            }
            return samples
        }

        val right = ScoreCalculator.calculate(sampleFor(0.0), lines, ScoreCalculator.baseGate(50), melody)!!
        val wrong = ScoreCalculator.calculate(sampleFor(3.0), lines, ScoreCalculator.baseGate(50), melody)!!
        assertEquals(ScoreMode.MELODY, right.mode)
        assertTrue("right ${right.score}", right.score >= 75)
        assertTrue("wrong ${wrong.score}", wrong.score <= 40)
    }
}
