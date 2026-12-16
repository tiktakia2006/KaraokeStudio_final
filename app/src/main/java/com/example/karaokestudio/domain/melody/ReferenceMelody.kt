package com.example.karaokestudio.domain.melody

data class MelodyNote(val startMs: Long, val endMs: Long, val midi: Int) {
    val durationMs: Long get() = endMs - startMs
}

class ReferenceMelody(raw: List<MelodyNote>) {

    val notes: List<MelodyNote> = normalize(raw)

    val isEmpty: Boolean get() = notes.isEmpty()

    val lastEndMs: Long get() = notes.lastOrNull()?.endMs ?: 0L

    fun overlapping(fromMs: Long, toMs: Long): List<MelodyNote> {
        if (notes.isEmpty() || toMs <= fromMs) return emptyList()
        var low = 0
        var high = notes.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (notes[middle].endMs > fromMs) high = middle else low = middle + 1
        }
        val result = ArrayList<MelodyNote>(2)
        var index = low
        while (index < notes.size && notes[index].startMs < toMs) {
            result.add(notes[index])
            index++
        }
        return result
    }

    fun noteAt(timeMs: Long): MelodyNote? {
        if (timeMs < 0L || timeMs == Long.MAX_VALUE) return null
        return overlapping(timeMs, timeMs + 1L).firstOrNull()
    }

    fun scaled(factor: Double): ReferenceMelody {
        if (!factor.isFinite() || factor <= 0.0 || factor == 1.0) return this
        return ReferenceMelody(
            notes.map { note ->
                note.copy(
                    startMs = scaledTime(note.startMs, factor),
                    endMs = scaledTime(note.endMs, factor)
                )
            }
        )
    }

    fun shifted(offsetMs: Long): ReferenceMelody {
        if (offsetMs == 0L) return this
        return ReferenceMelody(notes.map { note ->
            note.copy(
                startMs = safeAdd(note.startMs, offsetMs).coerceAtLeast(0L),
                endMs = safeAdd(note.endMs, offsetMs)
            )
        })
    }

    private fun scaledTime(timeMs: Long, factor: Double): Long {
        val scaled = timeMs.toDouble() * factor
        return if (scaled >= Long.MAX_VALUE.toDouble()) Long.MAX_VALUE else Math.round(scaled).coerceAtLeast(0L)
    }

    private fun safeAdd(left: Long, right: Long): Long = try {
        Math.addExact(left, right)
    } catch (_: ArithmeticException) {
        if (right >= 0L) Long.MAX_VALUE else Long.MIN_VALUE
    }

    private fun normalize(source: List<MelodyNote>): List<MelodyNote> {
        val sorted = source
            .filter { it.endMs > it.startMs && it.startMs >= 0 && it.midi in MIN_MIDI..MAX_MIDI }
            .sortedWith(compareBy<MelodyNote> { it.startMs }.thenByDescending { it.midi })
        val result = ArrayList<MelodyNote>(sorted.size)
        for (note in sorted) {
            val previous = result.lastOrNull()
            if (previous != null && previous.startMs == note.startMs) continue
            if (previous != null && previous.endMs > note.startMs) {
                val trimmed = previous.copy(endMs = note.startMs)
                if (trimmed.durationMs >= MIN_NOTE_MS) result[result.size - 1] = trimmed else result.removeAt(result.size - 1)
            }
            result.add(note)
        }
        return result
    }

    companion object {
        const val MIN_MIDI = 24
        const val MAX_MIDI = 108
        const val MIN_NOTE_MS = 40L
        const val MAX_NOTES = 5_000
    }
}
