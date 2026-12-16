package com.example.karaokestudio.domain.melody

object MelodyEditing {

    const val MIN_NOTE_MS = 80L
    const val DEFAULT_NOTE_MS = 500L
    const val STEP_MS = 50L

    fun indexOf(melody: ReferenceMelody, startMs: Long, midi: Int): Int =
        melody.notes.indexOfFirst { it.startMs == startMs && it.midi == midi }

    fun setPitch(melody: ReferenceMelody, index: Int, midi: Int): ReferenceMelody =
        replace(melody, index) { it.copy(midi = midi.coerceIn(ReferenceMelody.MIN_MIDI, ReferenceMelody.MAX_MIDI)) }

    fun shiftPitch(melody: ReferenceMelody, index: Int, semitones: Int): ReferenceMelody {
        val note = melody.notes.getOrNull(index) ?: return melody
        return setPitch(melody, index, note.midi + semitones)
    }

    fun move(melody: ReferenceMelody, index: Int, deltaMs: Long): ReferenceMelody =
        replace(melody, index) { note ->
            val latestStart = (Long.MAX_VALUE - note.durationMs).coerceAtLeast(0L)
            val start = safeAdd(note.startMs, deltaMs).coerceIn(0L, latestStart)
            note.copy(startMs = start, endMs = start + note.durationMs)
        }

    fun moveStart(melody: ReferenceMelody, index: Int, deltaMs: Long): ReferenceMelody =
        replace(melody, index) { note ->
            val minimumDuration = minOf(MIN_NOTE_MS, note.durationMs)
            val latestStart = (note.endMs - minimumDuration).coerceAtLeast(0L)
            val start = safeAdd(note.startMs, deltaMs).coerceIn(0L, latestStart)
            note.copy(startMs = start)
        }

    fun moveEnd(melody: ReferenceMelody, index: Int, deltaMs: Long): ReferenceMelody =
        replace(melody, index) { note ->
            val minimumEnd = safeAdd(note.startMs, minOf(MIN_NOTE_MS, note.durationMs))
            note.copy(endMs = safeAdd(note.endMs, deltaMs).coerceAtLeast(minimumEnd))
        }

    fun remove(melody: ReferenceMelody, index: Int): ReferenceMelody {
        if (index !in melody.notes.indices) return melody
        return ReferenceMelody(melody.notes.filterIndexed { i, _ -> i != index })
    }

    fun add(melody: ReferenceMelody, startMs: Long, midi: Int, durationMs: Long = DEFAULT_NOTE_MS): ReferenceMelody {
        if (melody.notes.size >= ReferenceMelody.MAX_NOTES) return melody
        val duration = durationMs.coerceAtLeast(MIN_NOTE_MS)
        if (duration <= 0L) return melody
        val start = startMs.coerceAtLeast(0L).coerceAtMost(Long.MAX_VALUE - duration)
        val end = start + duration
        val note = MelodyNote(start, end, midi)
        return ReferenceMelody(melody.notes + note)
    }

    fun split(melody: ReferenceMelody, index: Int, atMs: Long): ReferenceMelody {
        val note = melody.notes.getOrNull(index) ?: return melody
        val earliestSplit = safeAdd(note.startMs, MIN_NOTE_MS)
        val latestSplit = note.endMs - MIN_NOTE_MS
        if (atMs < earliestSplit || atMs > latestSplit) return melody
        val first = note.copy(endMs = atMs)
        val second = note.copy(startMs = atMs)
        return ReferenceMelody(melody.notes.filterIndexed { i, _ -> i != index } + first + second)
    }

    fun mergeWithNext(melody: ReferenceMelody, index: Int): ReferenceMelody {
        val note = melody.notes.getOrNull(index) ?: return melody
        val next = melody.notes.getOrNull(index + 1) ?: return melody
        val merged = note.copy(endMs = next.endMs)
        return ReferenceMelody(melody.notes.filterIndexed { i, _ -> i != index && i != index + 1 } + merged)
    }

    fun transpose(melody: ReferenceMelody, semitones: Int): ReferenceMelody =
        ReferenceMelody(melody.notes.map { it.copy(midi = (it.midi + semitones).coerceIn(ReferenceMelody.MIN_MIDI, ReferenceMelody.MAX_MIDI)) })

    private fun safeAdd(left: Long, right: Long): Long = try {
        Math.addExact(left, right)
    } catch (_: ArithmeticException) {
        if (right >= 0L) Long.MAX_VALUE else Long.MIN_VALUE
    }

    private fun replace(melody: ReferenceMelody, index: Int, change: (MelodyNote) -> MelodyNote): ReferenceMelody {
        val note = melody.notes.getOrNull(index) ?: return melody
        return ReferenceMelody(melody.notes.mapIndexed { i, existing -> if (i == index) change(note) else existing })
    }
}

class MelodyHistory(initial: ReferenceMelody, private val limit: Int = LIMIT) {

    private val past = ArrayList<ReferenceMelody>()
    private val future = ArrayList<ReferenceMelody>()

    var current: ReferenceMelody = initial
        private set

    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()

    fun push(next: ReferenceMelody) {
        if (next.notes == current.notes) return
        past.add(current)
        if (past.size > limit) past.removeAt(0)
        future.clear()
        current = next
    }

    fun undo(): ReferenceMelody {
        if (past.isEmpty()) return current
        future.add(current)
        current = past.removeAt(past.size - 1)
        return current
    }

    fun redo(): ReferenceMelody {
        if (future.isEmpty()) return current
        past.add(current)
        current = future.removeAt(future.size - 1)
        return current
    }

    companion object {
        const val LIMIT = 100
    }
}
