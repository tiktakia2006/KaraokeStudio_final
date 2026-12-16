package com.example.karaokestudio.domain.lyrics

object LyricsTiming {

    const val MAX_OFFSET_MS = 5_000L
    const val STEP_MS = 250L

    fun clamp(offsetMs: Long): Long = offsetMs.coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS)

    fun shift(lines: List<LyricLine>, offsetMs: Long): List<LyricLine> {
        val offset = clamp(offsetMs)
        if (offset == 0L) return lines
        return lines.map { it.copy(timeMs = (it.timeMs + offset).coerceAtLeast(0L)) }
    }
}
