package com.example.karaokestudio.domain.melody

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

object MelodyRenderer {

    const val SAMPLE_RATE = 22_050
    const val TAIL_MS = 300L
    const val MAX_SECONDS = 600
    private const val AMPLITUDE = 9_000.0
    private const val ATTACK_MS = 12.0
    private const val RELEASE_MS = 40.0

    fun render(melody: ReferenceMelody, fromMs: Long = 0L, semitones: Int = 0, limitMs: Long = MAX_SECONDS * 1000L): ShortArray {
        if (melody.isEmpty) return ShortArray(0)
        val start = fromMs.coerceAtLeast(0L)
        val totalMs = minOf(melody.lastEndMs - start + TAIL_MS, limitMs + TAIL_MS).coerceIn(0L, MAX_SECONDS * 1000L)
        val total = (totalMs * SAMPLE_RATE / 1000).toInt()
        val mix = DoubleArray(total)
        for (note in melody.notes) {
            if (note.endMs <= start) continue
            val noteStart = maxOf(note.startMs, start)
            val first = ((noteStart - start) * SAMPLE_RATE / 1000).toInt()
            val length = ((note.endMs - noteStart) * SAMPLE_RATE / 1000).toInt()
            val hz = 440.0 * 2.0.pow((note.midi + semitones - 69) / 12.0)
            val attack = ATTACK_MS * SAMPLE_RATE / 1000
            val release = RELEASE_MS * SAMPLE_RATE / 1000
            for (i in 0 until length) {
                val index = first + i
                if (index >= total) break
                val envelope = minOf(1.0, i / attack, (length - i) / release)
                val phase = 2.0 * PI * hz * i / SAMPLE_RATE
                mix[index] += AMPLITUDE * envelope * (sin(phase) + 0.3 * sin(2 * phase) + 0.1 * sin(3 * phase))
            }
        }
        return ShortArray(total) { mix[it].toInt().coerceIn(-32_767, 32_767).toShort() }
    }
}
