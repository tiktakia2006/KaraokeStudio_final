package com.example.karaokestudio.domain.lyrics

data class LyricLine(val timeMs: Long, val text: String)

object LrcParser {

    private const val SUNG_SHARE = 0.85f
    private const val LAST_LINE_MS = 4_000L

    private val TIMED = Regex("""^((?:\[\d{1,3}:\d{2}(?:[.:]\d{1,3})?\])+)\s*(.*)$""")
    private val STAMP = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?\]""")
    private val OFFSET = Regex("""^\[offset:\s*([+-]?\d+)\s*\]$""", RegexOption.IGNORE_CASE)
    private const val BOM = '\uFEFF'

    fun parse(raw: String, durationMs: Long): List<LyricLine> {
        val lines = raw.replace(BOM.toString(), "").lines().map { it.trim() }.filter { it.isNotEmpty() }
        val offset = lines.firstNotNullOfOrNull { OFFSET.matchEntire(it)?.groupValues?.get(1)?.toLongOrNull() } ?: 0L

        val anyTimed = lines.any { TIMED.matches(it) }
        if (!anyTimed) {
            val plain = lines.filterNot { it.startsWith("[") }
            if (plain.isEmpty()) return emptyList()
            val safeDuration = durationMs.coerceAtLeast(0L)
            val step = safeDuration / plain.size
            return plain.mapIndexed { i, text -> LyricLine(i * step, text) }
        }

        val result = ArrayList<LyricLine>()
        val pending = ArrayList<String>()
        var lastTime = 0L
        fun placePending(until: Long) {
            if (pending.isEmpty()) return
            val safeStart = lastTime.coerceAtLeast(0L)
            val safeEnd = until.coerceAtLeast(safeStart)
            val step = (safeEnd - safeStart) / (pending.size + 1)
            pending.forEachIndexed { index, text -> result.add(LyricLine(safeStart + step * (index + 1), text)) }
            pending.clear()
        }
        for (line in lines) {
            val match = TIMED.matchEntire(line)
            if (match == null) {
                if (!line.startsWith("[")) pending.add(line)
                continue
            }
            val text = match.groupValues[2].trim()
            val stamps = STAMP.findAll(match.groupValues[1])
                .filter { it.groupValues[2].toIntOrNull() in 0..59 }
                .map { saturatingSubtract(toMs(it), offset).coerceAtLeast(0L) }
                .toList()
            if (stamps.isEmpty()) continue
            placePending(stamps.min())
            for (time in stamps) result.add(LyricLine(time, text))
            lastTime = maxOf(lastTime, stamps.max())
        }
        placePending(saturatingAdd(lastTime, LAST_LINE_MS * (pending.size + 1L)))
        return result.sortedBy { it.timeMs }
    }

    private fun saturatingAdd(left: Long, right: Long): Long = try {
        Math.addExact(left, right)
    } catch (_: ArithmeticException) {
        if (right >= 0L) Long.MAX_VALUE else Long.MIN_VALUE
    }

    private fun saturatingSubtract(value: Long, offset: Long): Long = when {
        offset > 0L && value < Long.MIN_VALUE + offset -> Long.MIN_VALUE
        offset < 0L && value > Long.MAX_VALUE + offset -> Long.MAX_VALUE
        else -> value - offset
    }

    private fun toMs(match: MatchResult): Long {
        val (min, sec, frac) = match.destructured
        val fractionMs = if (frac.isEmpty()) 0 else frac.padEnd(3, '0').take(3).toInt()
        return min.toLong() * 60_000 + sec.toLong() * 1_000 + fractionMs
    }

    fun progressAt(lines: List<LyricLine>, index: Int, positionMs: Long): Float {
        val line = lines.getOrNull(index) ?: return 0f
        val start = line.timeMs.coerceAtLeast(0L)
        val next = lines.getOrNull(index + 1)?.timeMs ?: (start + LAST_LINE_MS)
        if (positionMs <= start) return 0f
        val spanMs = (next - start).coerceAtLeast(0L)
        val span = (spanMs.toFloat() * SUNG_SHARE).coerceAtLeast(1_000f)
        return ((positionMs - start).toFloat() / span).coerceIn(0f, 1f)
    }

    fun indexAt(lines: List<LyricLine>, positionMs: Long): Int {
        var lo = 0
        var hi = lines.lastIndex
        var answer = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                answer = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return answer
    }
}
