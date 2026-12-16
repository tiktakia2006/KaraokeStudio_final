package com.example.karaokestudio.data

import com.example.karaokestudio.domain.melody.MelodyEditing
import com.example.karaokestudio.domain.melody.MelodyHistory
import com.example.karaokestudio.domain.melody.MelodyNote
import com.example.karaokestudio.domain.melody.MelodyRenderer
import com.example.karaokestudio.domain.melody.ReferenceMelody
import com.example.karaokestudio.domain.pitch.NoteMath
import com.example.karaokestudio.domain.pitch.PitchDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MelodyEditingTest {

    private val melody = ReferenceMelody(listOf(MelodyNote(0, 500, 60), MelodyNote(600, 1_200, 62), MelodyNote(1_400, 2_000, 64)))

    @Test
    fun pitchCanBeSetAndShiftedWithinTheAllowedRange() {
        assertEquals(65, MelodyEditing.setPitch(melody, 1, 65).notes[1].midi)
        assertEquals(63, MelodyEditing.shiftPitch(melody, 1, 1).notes[1].midi)
        assertEquals(ReferenceMelody.MAX_MIDI, MelodyEditing.setPitch(melody, 0, 500).notes[0].midi)
        assertEquals(ReferenceMelody.MIN_MIDI, MelodyEditing.setPitch(melody, 0, -5).notes[0].midi)
        assertEquals(melody.notes, MelodyEditing.setPitch(melody, 9, 70).notes)
    }

    @Test
    fun movingKeepsTheDurationAndNeverGoesBelowZero() {
        val moved = MelodyEditing.move(melody, 2, 200)
        assertEquals(1_600L, moved.notes[2].startMs)
        assertEquals(600L, moved.notes[2].durationMs)
        val overlapping = MelodyEditing.move(melody, 0, 200)
        assertEquals(400L, overlapping.notes[0].durationMs)
        assertEquals(0L, MelodyEditing.move(melody, 0, -5_000).notes[0].startMs)
    }

    @Test
    fun resizingKeepsAMinimumLength() {
        assertEquals(1_100L, MelodyEditing.moveEnd(melody, 1, -100).notes[1].endMs)
        val shortest = MelodyEditing.moveEnd(melody, 1, -10_000).notes[1]
        assertEquals(MelodyEditing.MIN_NOTE_MS, shortest.durationMs)
        val earlier = MelodyEditing.moveStart(melody, 1, -50).notes[1]
        assertEquals(550L, earlier.startMs)
        assertTrue(MelodyEditing.moveStart(melody, 1, 10_000).notes[1].durationMs >= MelodyEditing.MIN_NOTE_MS)
    }

    @Test
    fun anAddedNoteIsSortedIntoPlace() {
        val added = MelodyEditing.add(melody, 550, 70, 40)
        assertTrue(added.notes.any { it.midi == 70 })
        assertEquals(added.notes.map { it.startMs }.sorted(), added.notes.map { it.startMs })
        assertEquals(550L, added.notes.first { it.midi == 70 }.startMs)
        assertEquals(600L, added.notes.first { it.midi == 70 }.endMs)
    }

    @Test
    fun aNoteCanBeRemovedSplitAndMergedBack() {
        assertEquals(listOf(60, 64), MelodyEditing.remove(melody, 1).notes.map { it.midi })
        val split = MelodyEditing.split(melody, 1, 900)
        assertEquals(listOf(60, 62, 62, 64), split.notes.map { it.midi })
        assertEquals(900L, split.notes[1].endMs)
        assertEquals(900L, split.notes[2].startMs)
        val merged = MelodyEditing.mergeWithNext(split, 1)
        assertEquals(listOf(60, 62, 64), merged.notes.map { it.midi })
        assertEquals(1_200L, merged.notes[1].endMs)
        assertEquals(melody.notes, MelodyEditing.split(melody, 1, 630).notes)
    }

    @Test
    fun wholeMelodyTransposition() {
        assertEquals(listOf(65, 67, 69), MelodyEditing.transpose(melody, 5).notes.map { it.midi })
    }

    @Test
    fun undoAndRedoWalkThroughTheEdits() {
        val history = MelodyHistory(melody)
        assertFalse(history.canUndo)
        history.push(MelodyEditing.shiftPitch(history.current, 0, 2))
        history.push(MelodyEditing.remove(history.current, 2))
        assertEquals(2, history.current.notes.size)
        history.undo()
        assertEquals(3, history.current.notes.size)
        assertEquals(62, history.current.notes[0].midi)
        history.undo()
        assertEquals(melody.notes, history.current.notes)
        assertFalse(history.canUndo)
        assertTrue(history.canRedo)
        history.redo()
        assertEquals(62, history.current.notes[0].midi)
        history.push(MelodyEditing.shiftPitch(history.current, 0, 1))
        assertFalse(history.canRedo)
    }

    @Test
    fun identicalEditsAreNotRecordedAndHistoryIsLimited() {
        val history = MelodyHistory(melody, limit = 3)
        history.push(ReferenceMelody(melody.notes))
        assertFalse(history.canUndo)
        repeat(6) { history.push(MelodyEditing.shiftPitch(history.current, 0, 1)) }
        var steps = 0
        while (history.canUndo) {
            history.undo()
            steps++
        }
        assertEquals(3, steps)
    }

    @Test
    fun extremeTimelineValuesNeverOverflowOrCreateInvalidNotes() {
        val nearLimit = ReferenceMelody(listOf(MelodyNote(Long.MAX_VALUE - 500L, Long.MAX_VALUE - 100L, 60)))
        val moved = MelodyEditing.move(nearLimit, 0, Long.MAX_VALUE)
        assertEquals(400L, moved.notes.single().durationMs)
        assertEquals(Long.MAX_VALUE - 400L, moved.notes.single().startMs)
        assertEquals(Long.MAX_VALUE, moved.notes.single().endMs)

        val shifted = nearLimit.shifted(Long.MAX_VALUE)
        assertTrue(shifted.notes.isEmpty() || shifted.notes.all { it.endMs > it.startMs })
        assertEquals(nearLimit.notes, nearLimit.scaled(Double.NaN).notes)
        assertEquals(nearLimit.notes, nearLimit.scaled(Double.POSITIVE_INFINITY).notes)
        assertEquals(null, nearLimit.noteAt(Long.MAX_VALUE))
    }

    @Test
    fun shortValidNotesCanBeResizedWithoutInvalidClampRanges() {
        val short = ReferenceMelody(listOf(MelodyNote(100, 150, 60)))
        val earlier = MelodyEditing.moveStart(short, 0, Long.MIN_VALUE)
        assertEquals(0L, earlier.notes.single().startMs)
        assertEquals(150L, earlier.notes.single().endMs)
        val resized = MelodyEditing.moveEnd(short, 0, Long.MIN_VALUE)
        assertEquals(50L, resized.notes.single().durationMs)
    }

    @Test
    fun renderedAuditionPlaysTheRightNotesAtTheRightTimes() {
        val pcm = MelodyRenderer.render(melody)
        val rate = MelodyRenderer.SAMPLE_RATE
        assertEquals((2_000L + MelodyRenderer.TAIL_MS) * rate / 1000, pcm.size.toLong())
        fun pitchAt(ms: Long): Float {
            val from = (ms * rate / 1000).toInt()
            return PitchDetector.detect(pcm.copyOfRange(from, from + PitchDetector.frameSizeFor(rate)), rate)
        }
        for ((ms, midi) in listOf(100L to 60, 750L to 62, 1_500L to 64)) {
            val detected = NoteMath.hzToMidi(pitchAt(ms).toDouble())
            assertTrue("$ms $detected", abs(detected - midi) < 0.3)
        }
        var rest = 0
        for (i in (520L * rate / 1000).toInt() until (580L * rate / 1000).toInt()) rest = maxOf(rest, abs(pcm[i].toInt()))
        assertTrue("rest $rest", rest < 2_000)
    }

    @Test
    fun renderingCanStartLaterAndTranspose() {
        val later = MelodyRenderer.render(melody, fromMs = 1_400)
        assertEquals((2_000L - 1_400L + MelodyRenderer.TAIL_MS) * MelodyRenderer.SAMPLE_RATE / 1000, later.size.toLong())
        val up = MelodyRenderer.render(melody, semitones = 12)
        val rate = MelodyRenderer.SAMPLE_RATE
        val hz = PitchDetector.detect(up.copyOfRange(100 * rate / 1000, 100 * rate / 1000 + PitchDetector.frameSizeFor(rate)), rate)
        assertTrue(abs(NoteMath.hzToMidi(hz.toDouble()) - 72) < 0.3)
        assertEquals(0, MelodyRenderer.render(ReferenceMelody(emptyList())).size)
    }
}
