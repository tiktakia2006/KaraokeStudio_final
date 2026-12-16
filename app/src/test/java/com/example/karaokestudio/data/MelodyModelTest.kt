package com.example.karaokestudio.data

import com.example.karaokestudio.audio.DemoAudioGenerator
import com.example.karaokestudio.audio.DemoMelody
import com.example.karaokestudio.domain.melody.MelodyCodec
import com.example.karaokestudio.domain.melody.MelodyNote
import com.example.karaokestudio.domain.melody.MelodySources
import com.example.karaokestudio.domain.melody.MidiMelodyParser
import com.example.karaokestudio.domain.melody.ReferenceMelody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class MelodyModelTest {

    @Test
    fun overlappingNotesAreTrimmedAndSorted() {
        val melody = ReferenceMelody(
            listOf(MelodyNote(1_000, 2_000, 62), MelodyNote(0, 1_500, 60), MelodyNote(3_000, 3_500, 64))
        )
        assertEquals(listOf(0L, 1_000L, 3_000L), melody.notes.map { it.startMs })
        assertEquals(1_000L, melody.notes[0].endMs)
        assertEquals(60, melody.noteAt(500)!!.midi)
        assertEquals(62, melody.noteAt(1_500)!!.midi)
        assertNull(melody.noteAt(2_500))
    }

    @Test
    fun simultaneousNotesKeepTheHighestOne() {
        val melody = ReferenceMelody(listOf(MelodyNote(0, 500, 55), MelodyNote(0, 500, 67), MelodyNote(0, 500, 60)))
        assertEquals(1, melody.notes.size)
        assertEquals(67, melody.notes[0].midi)
    }

    @Test
    fun invalidNotesAreDropped() {
        val melody = ReferenceMelody(listOf(MelodyNote(100, 100, 60), MelodyNote(-5, 100, 60), MelodyNote(0, 100, 5), MelodyNote(0, 100, 60)))
        assertEquals(1, melody.notes.size)
    }

    @Test
    fun overlappingQueryReturnsOnlyNotesInsideTheWindow() {
        val melody = ReferenceMelody((0 until 10).map { MelodyNote(it * 1_000L, it * 1_000L + 800, 60 + it) })
        assertEquals(listOf(63, 64), melody.overlapping(3_700, 4_100).map { it.midi })
        assertTrue(melody.overlapping(900, 950).isEmpty())
        assertTrue(melody.overlapping(5, 5).isEmpty())
    }

    @Test
    fun codecRoundTripsAndRejectsGarbage() {
        val melody = ReferenceMelody(listOf(MelodyNote(0, 400, 57), MelodyNote(500, 1_200, 60)))
        val text = MelodyCodec.encode(melody)
        assertEquals("0,400,57;500,700,60", text)
        assertEquals(melody.notes, MelodyCodec.decode(text)!!.notes)
        assertNull(MelodyCodec.decode(null))
        assertNull(MelodyCodec.decode(""))
        assertNull(MelodyCodec.decode("1,2"))
        assertNull(MelodyCodec.decode("a,b,c"))
        assertNull(MelodyCodec.decode("0,0,60"))
    }

    @Test
    fun everyDemoSongHasASingableMonophonicMelody() {
        for (preset in DemoAudioGenerator.presets) {
            val melody = DemoMelody.forPreset(preset)
            assertTrue(preset.slug, melody.notes.size >= 20)
            assertTrue(preset.slug, melody.lastEndMs <= preset.seconds * 1_000L)
            var sung = 0L
            var previousEnd = 0L
            for (note in melody.notes) {
                assertTrue(preset.slug, note.midi in (preset.rootMidi + 5)..(preset.rootMidi + 16))
                assertTrue(preset.slug, note.startMs >= previousEnd)
                previousEnd = note.endMs
                sung += note.durationMs
            }
            val share = sung.toDouble() / (preset.seconds * 1_000L)
            assertTrue("${preset.slug} $share", share in 0.4..0.9)
        }
    }

    @Test
    fun demoMelodyFollowsTheChordOfEachBar() {
        val preset = DemoAudioGenerator.presetFor("morning-wave")!!
        val melody = DemoMelody.forPreset(preset)
        val barMs = 60_000.0 / preset.bpm * 4
        val first = melody.noteAt(10)!!
        val chord = DemoAudioGenerator.chordAt(preset, 10)
        val allowed = chord.map { (preset.rootMidi + it) % 12 }
        assertTrue(allowed.contains(first.midi % 12))
        val secondBar = melody.noteAt((barMs + 10).toLong())!!
        val secondChord = DemoAudioGenerator.chordAt(preset, (barMs + 10).toLong()).map { (preset.rootMidi + it) % 12 }
        assertTrue(secondChord.contains(secondBar.midi % 12))
    }

    @Test
    fun melodySourcesResolveDemoStoredAndMissing() {
        assertNotNull(MelodySources.resolve("demo:morning-wave", null))
        assertNull(MelodySources.resolve("demo:unknown", null))
        assertNull(MelodySources.resolve("file:///a.mp3", null))
        val stored = MelodyCodec.encode(ReferenceMelody(listOf(MelodyNote(0, 400, 57))))
        assertEquals(1, MelodySources.resolve("file:///a.mp3", stored)!!.notes.size)
    }

    private fun variableLength(value: Int): ByteArray {
        var v = value
        val parts = ArrayList<Int>()
        parts.add(v and 0x7F)
        v = v shr 7
        while (v > 0) {
            parts.add((v and 0x7F) or 0x80)
            v = v shr 7
        }
        return parts.reversed().map { it.toByte() }.toByteArray()
    }

    private fun track(events: List<ByteArray>): ByteArray {
        val body = ByteArrayOutputStream()
        for (event in events) body.write(event)
        body.write(byteArrayOf(0, 0xFF.toByte(), 0x2F, 0))
        val out = ByteArrayOutputStream()
        out.write("MTrk".toByteArray())
        val size = body.size()
        out.write(byteArrayOf((size shr 24).toByte(), (size shr 16).toByte(), (size shr 8).toByte(), size.toByte()))
        out.write(body.toByteArray())
        return out.toByteArray()
    }

    private fun file(division: Int, tracks: List<ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("MThd".toByteArray())
        out.write(byteArrayOf(0, 0, 0, 6, 0, 1, 0, tracks.size.toByte(), (division shr 8).toByte(), division.toByte()))
        for (track in tracks) out.write(track)
        return out.toByteArray()
    }

    private fun trackName(text: String): ByteArray =
        byteArrayOf(0, 0xFF.toByte(), 0x03, text.length.toByte()) + text.toByteArray()

    private fun tempo(delta: Int, micros: Int): ByteArray = variableLength(delta) +
        byteArrayOf(0xFF.toByte(), 0x51, 3, (micros shr 16).toByte(), (micros shr 8).toByte(), micros.toByte())

    private fun noteOn(delta: Int, channel: Int, midi: Int, velocity: Int = 90): ByteArray =
        variableLength(delta) + byteArrayOf((0x90 or channel).toByte(), midi.toByte(), velocity.toByte())

    private fun noteOff(delta: Int, channel: Int, midi: Int): ByteArray =
        variableLength(delta) + byteArrayOf((0x80 or channel).toByte(), midi.toByte(), 0)

    @Test
    fun parserReadsNotesAndTempoFromAStandardFile() {
        val melodyTrack = track(
            listOf(
                noteOn(0, 0, 60), noteOff(480, 0, 60),
                noteOn(0, 0, 62), noteOff(480, 0, 62),
                noteOn(0, 0, 64), noteOff(480, 0, 64),
                noteOn(0, 0, 65), noteOff(480, 0, 65)
            )
        )
        val result = MidiMelodyParser.parse(file(480, listOf(track(listOf(tempo(0, 500_000))), melodyTrack)))
        val melody = (result as MidiMelodyParser.Result.Success).melody
        assertEquals(listOf(60, 62, 64, 65), melody.notes.map { it.midi })
        assertEquals(listOf(0L, 500L, 1_000L, 1_500L), melody.notes.map { it.startMs })
        assertEquals(500L, melody.notes[0].durationMs)
    }

    @Test
    fun parserFollowsTempoChanges() {
        val melodyTrack = track(
            listOf(noteOn(0, 0, 60), noteOff(480, 0, 60), noteOn(0, 0, 62), noteOff(480, 0, 62))
        )
        val tempoTrack = track(listOf(tempo(0, 500_000), tempo(480, 250_000)))
        val melody = (MidiMelodyParser.parse(file(480, listOf(tempoTrack, melodyTrack))) as MidiMelodyParser.Result.Success).melody
        assertEquals(500L, melody.notes[0].durationMs)
        assertEquals(250L, melody.notes[1].durationMs)
        assertEquals(500L, melody.notes[1].startMs)
    }

    @Test
    fun parserTreatsZeroVelocityNoteOnAsNoteOff() {
        val melodyTrack = track(listOf(noteOn(0, 0, 60), noteOn(480, 0, 60, velocity = 0), noteOn(0, 0, 64), noteOn(480, 0, 64, velocity = 0)))
        val melody = (MidiMelodyParser.parse(file(480, listOf(melodyTrack))) as MidiMelodyParser.Result.Success).melody
        assertEquals(listOf(60, 64), melody.notes.map { it.midi })
        assertEquals(500L, melody.notes[0].durationMs)
    }

    @Test
    fun parserIgnoresDrumsAndPrefersTheMonophonicLine() {
        val drums = track((0 until 40).flatMap { listOf(noteOn(0, 9, 36), noteOff(60, 9, 36)) })
        val chords = track(
            (0 until 6).flatMap { listOf(noteOn(0, 1, 48), noteOn(0, 1, 52), noteOn(0, 1, 55), noteOff(480, 1, 48), noteOff(0, 1, 52), noteOff(0, 1, 55)) }
        )
        val lead = track((0 until 12).flatMap { listOf(noteOn(0, 0, 60 + it % 5), noteOff(240, 0, 60 + it % 5)) })
        val melody = (MidiMelodyParser.parse(file(480, listOf(drums, chords, lead))) as MidiMelodyParser.Result.Success).melody
        assertEquals(12, melody.notes.size)
        assertTrue(melody.notes.all { it.midi in 60..64 })
    }

    @Test
    fun parserSupportsRunningStatus() {
        val body = variableLength(0) + byteArrayOf(0x90.toByte(), 60, 90) +
            variableLength(480) + byteArrayOf(60, 0) +
            variableLength(0) + byteArrayOf(64, 90) +
            variableLength(480) + byteArrayOf(64, 0)
        val melody = (MidiMelodyParser.parse(file(480, listOf(track(listOf(body))))) as MidiMelodyParser.Result.Success).melody
        assertEquals(listOf(60, 64), melody.notes.map { it.midi })
    }

    @Test
    fun parserReportsClearFailures() {
        assertEquals(MidiMelodyParser.Failure.NOT_MIDI, (MidiMelodyParser.parse(ByteArray(100) { 7 }) as MidiMelodyParser.Result.Error).reason)
        assertEquals(MidiMelodyParser.Failure.NOT_MIDI, (MidiMelodyParser.parse(ByteArray(3)) as MidiMelodyParser.Result.Error).reason)
        val smpte = file(0xE728, listOf(track(listOf(noteOn(0, 0, 60), noteOff(10, 0, 60)))))
        assertEquals(MidiMelodyParser.Failure.UNSUPPORTED_TIMING, (MidiMelodyParser.parse(smpte) as MidiMelodyParser.Result.Error).reason)
        val empty = file(480, listOf(track(listOf(tempo(0, 500_000)))))
        assertEquals(MidiMelodyParser.Failure.NO_NOTES, (MidiMelodyParser.parse(empty) as MidiMelodyParser.Result.Error).reason)
        val truncated = file(480, listOf(track(listOf(noteOn(0, 0, 60), noteOff(480, 0, 60))))).copyOf(30)
        assertEquals(MidiMelodyParser.Failure.NOT_MIDI, (MidiMelodyParser.parse(truncated) as MidiMelodyParser.Result.Error).reason)
    }

    @Test
    fun parserRejectsFormatTwoFiles() {
        val body = track(listOf(noteOn(0, 0, 60), noteOff(480, 0, 60)))
        val bytes = file(480, listOf(body)).also { it[9] = 2 }
        assertEquals(MidiMelodyParser.Failure.UNSUPPORTED_FORMAT, (MidiMelodyParser.parse(bytes) as MidiMelodyParser.Result.Error).reason)
    }

    @Test
    fun analysisListsEveryUsableTrackWithItsNameAndBestFirst() {
        val vocal = track(listOf(trackName("Vocal")) + (0 until 16).flatMap { listOf(noteOn(0, 0, 60 + it % 5), noteOff(240, 0, 60 + it % 5)) })
        val bass = track(listOf(trackName("Bass")) + (0 until 6).flatMap { listOf(noteOn(0, 1, 36), noteOff(480, 1, 36)) })
        val tiny = track(listOf(noteOn(0, 2, 70), noteOff(480, 2, 70)))
        val ready = MidiMelodyParser.analyze(file(480, listOf(vocal, bass, tiny))) as MidiMelodyParser.Analysis.Ready
        assertEquals(listOf("Vocal", "Bass"), ready.candidates.map { it.name })
        assertEquals(listOf(1, 2), ready.candidates.map { it.trackNumber })
        assertEquals(16, ready.candidates[0].noteCount)
        assertEquals(60, ready.candidates[0].lowestMidi)
        assertEquals(64, ready.candidates[0].highestMidi)
    }

    @Test
    fun analysisDetectsNestedPolyphonyAgainstTheFurthestActiveNote() {
        val nestedEvents = ArrayList<ByteArray>()
        nestedEvents.add(noteOn(0, 0, 60))
        for (midi in 61..67) {
            nestedEvents.add(noteOn(120, 0, midi))
            nestedEvents.add(noteOff(120, 0, midi))
        }
        nestedEvents.add(noteOff(240, 0, 60))
        val nested = track(listOf(trackName("Nested voices")) + nestedEvents)
        val singleVoice = track(
            listOf(trackName("Single voice")) + (0 until 7).flatMap {
                listOf(noteOn(0, 1, 60 + it), noteOff(240, 1, 60 + it))
            }
        )

        val result = MidiMelodyParser.analyze(file(480, listOf(nested, singleVoice)))
        assertTrue(result is MidiMelodyParser.Analysis.Ready)
        val candidates = (result as MidiMelodyParser.Analysis.Ready).candidates
        assertEquals("Single voice", candidates.first().name)
        assertTrue(candidates.first().polyphony < candidates.last().polyphony)
    }

    @Test
    fun analysisKeepsValidTracksWhenTheHighestRankedTrackExceedsTheNoteLimit() {
        val oversized = track(
            listOf(trackName("Oversized")) + (0..ReferenceMelody.MAX_NOTES).flatMap {
                listOf(noteOn(0, 0, 60 + it % 5), noteOff(120, 0, 60 + it % 5))
            }
        )
        val valid = track(
            listOf(trackName("Usable")) + (0 until 16).flatMap {
                listOf(noteOn(0, 1, 60 + it % 5), noteOff(240, 1, 60 + it % 5))
            }
        )
        val analysis = MidiMelodyParser.analyze(file(480, listOf(oversized, valid)))
        assertTrue(analysis is MidiMelodyParser.Analysis.Ready)
        val candidates = (analysis as MidiMelodyParser.Analysis.Ready).candidates
        assertTrue(candidates.isNotEmpty())
        assertTrue(candidates.all { it.noteCount <= ReferenceMelody.MAX_NOTES })
        assertEquals("Usable", candidates.first().name)
    }

    @Test
    fun shiftedMelodyMovesNotesAndKeepsThemInsideTheTimeline() {
        val melody = ReferenceMelody(listOf(MelodyNote(0, 500, 60), MelodyNote(1_000, 1_500, 62)))
        assertEquals(listOf(500L, 1_500L), melody.shifted(500).notes.map { it.startMs })
        assertEquals(listOf(0L, 750L), melody.shifted(-250).notes.map { it.startMs })
        assertEquals(1, melody.shifted(-1_200).notes.size)
        assertEquals(melody.notes, melody.shifted(0).notes)
    }

    @Test
    fun scaledMelodyChangesTheTempoAroundTheStart() {
        val melody = ReferenceMelody(listOf(MelodyNote(1_000, 1_500, 60), MelodyNote(2_000, 3_000, 62)))
        val slower = melody.scaled(1.1)
        assertEquals(listOf(1_100L, 2_200L), slower.notes.map { it.startMs })
        assertEquals(3_300L, slower.lastEndMs)
        assertEquals(melody.notes, melody.scaled(1.0).notes)
        assertEquals(listOf(900L, 1_800L), melody.scaled(0.9).notes.map { it.startMs })
    }

    @Test
    fun brokenFilesNeverCrashTheParser() {
        val good = file(
            480,
            listOf(track(listOf(tempo(0, 500_000))), track((0 until 12).flatMap { listOf(noteOn(0, 0, 60 + it % 4), noteOff(240, 0, 60 + it % 4)) }))
        )
        val random = java.util.Random(11)
        repeat(3_000) {
            val copy = good.copyOf()
            repeat(1 + random.nextInt(6)) { copy[random.nextInt(copy.size)] = random.nextInt(256).toByte() }
            val cut = if (random.nextBoolean()) copy.copyOf(random.nextInt(copy.size + 1)) else copy
            assertNotNull(MidiMelodyParser.analyze(cut))
        }
        assertNotNull(MidiMelodyParser.analyze(ByteArray(2_000_000)))
    }
}
