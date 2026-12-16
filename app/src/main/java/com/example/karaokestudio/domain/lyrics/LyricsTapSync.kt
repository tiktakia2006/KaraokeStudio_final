package com.example.karaokestudio.domain.lyrics

import java.util.Locale

object LrcFormatter {

    fun stamp(ms: Long): String {
        val centis = ms.coerceAtLeast(0L) / 10
        return String.format(Locale.ROOT, "[%02d:%02d.%02d]", centis / 6000, centis / 100 % 60, centis % 100)
    }
}

data class ReviewLine(val timeMs: Long, val text: String, val estimated: Boolean)

object LyricsTapSync {

    const val REACTION_MS = 120L
    const val MIN_GAP_MS = 200L
    const val TAIL_MS = 4_000L
    const val LAST_LINE_PADDING_MS = 2_000L
    const val NUDGE_MS = 100L
    val REACTION_CHOICES: List<Int> = listOf(0, 60, 120, 180, 240)

    private val TAGS = Regex("^\\s*(\\[[^\\]]*\\]\\s*)+")

    fun plainLines(lyrics: String): List<String> =
        lyrics.lines().map { TAGS.replace(it, "").trim() }.filter { it.isNotEmpty() }

    fun review(texts: List<String>, taps: List<Long>, durationMs: Long, reactionMs: Long = REACTION_MS): List<ReviewLine> {
        if (texts.isEmpty()) return emptyList()
        val times = LongArray(texts.size) { -1L }
        var previous = -MIN_GAP_MS
        val tappedCount = minOf(taps.size, texts.size)
        for (index in 0 until tappedCount) {
            times[index] = maxOf(safeSubtract(taps[index], reactionMs), safeAdd(previous, MIN_GAP_MS), 0L)
            previous = times[index]
        }
        val remaining = texts.size - tappedCount
        if (remaining > 0) {
            val end = maxOf(remaining * MIN_GAP_MS, durationMs - LAST_LINE_PADDING_MS)
            if (tappedCount == 0) {
                val step = end / remaining
                for (offset in 0 until remaining) times[offset] = offset * step
            } else {
                val last = times[tappedCount - 1]
                val step = maxOf(MIN_GAP_MS, (end - last) / (remaining + 1))
                for (offset in 0 until remaining) {
                    val increment = step * (offset + 1L)
                    times[tappedCount + offset] = safeAdd(last, increment)
                }
            }
        }
        return texts.indices.map { ReviewLine(times[it], texts[it], it >= tappedCount) }
    }

    fun nudge(lines: List<ReviewLine>, index: Int, deltaMs: Long, durationMs: Long): List<ReviewLine> {
        if (index !in lines.indices) return lines
        return setLineTime(lines, index, safeAdd(lines[index].timeMs, deltaMs), durationMs)
    }

    fun setLineTime(lines: List<ReviewLine>, index: Int, timeMs: Long, durationMs: Long): List<ReviewLine> {
        if (index !in lines.indices) return lines
        val lower = if (index == 0) 0L else safeAdd(lines[index - 1].timeMs, MIN_GAP_MS).coerceAtLeast(0L)
        val upper = if (index == lines.lastIndex) maxOf(0L, safeSubtract(durationMs, MIN_GAP_MS))
            else safeSubtract(lines[index + 1].timeMs, MIN_GAP_MS)
        if (upper < lower) return lines
        val value = timeMs.coerceIn(lower, upper)
        return lines.mapIndexed { i, line -> if (i == index) line.copy(timeMs = value, estimated = false) else line }
    }

    fun markForRetiming(lines: List<ReviewLine>, index: Int): List<ReviewLine> {
        if (index !in lines.indices) return lines
        return lines.mapIndexed { i, line -> if (i == index) line.copy(estimated = true) else line }
    }

    fun toLrc(lines: List<ReviewLine>, durationMs: Long): String {
        if (lines.isEmpty()) return ""
        val ordered = lines.sortedBy { it.timeMs }
        val rows = ArrayList<String>(ordered.size + 2)
        if (ordered.first().timeMs > 0) rows.add(LrcFormatter.stamp(0))
        for (line in ordered) rows.add(LrcFormatter.stamp(line.timeMs) + line.text)
        val last = ordered.last().timeMs
        rows.add(LrcFormatter.stamp(minOf(maxOf(durationMs, safeAdd(last, MIN_GAP_MS)), safeAdd(last, TAIL_MS))))
        return rows.joinToString("\n")
    }

    fun build(texts: List<String>, taps: List<Long>, durationMs: Long, reactionMs: Long = REACTION_MS): String =
        toLrc(review(texts, taps, durationMs, reactionMs), durationMs)

    private fun safeAdd(left: Long, right: Long): Long = try {
        Math.addExact(left, right)
    } catch (_: ArithmeticException) {
        if (right >= 0L) Long.MAX_VALUE else Long.MIN_VALUE
    }

    private fun safeSubtract(left: Long, right: Long): Long = try {
        Math.subtractExact(left, right)
    } catch (_: ArithmeticException) {
        if (right >= 0L) Long.MIN_VALUE else Long.MAX_VALUE
    }
}
