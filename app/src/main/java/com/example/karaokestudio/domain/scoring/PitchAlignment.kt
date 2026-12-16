package com.example.karaokestudio.domain.scoring

import kotlin.math.abs

object PitchAlignment {

    const val MAX_SHIFT_FRAMES = 5
    const val NO_NOTE = -1
    const val SEGMENT_FRAMES = 40
    private const val MAX_STEP_BETWEEN_SEGMENTS = 2
    private const val SHIFT_CHANGE_COST = 6.0

    class Result(val accuracy: Float, val shiftFrames: Int, val warpedFrames: Int)

    fun align(reference: IntArray, sung: DoubleArray, semitones: Int): Result? {
        val rows = reference.size
        if (rows == 0 || sung.isEmpty() || reference.none { it != NO_NOTE }) return null
        val shifts = 2 * MAX_SHIFT_FRAMES + 1
        val segments = (rows + SEGMENT_FRAMES - 1) / SEGMENT_FRAMES

        val gain = Array(segments) { DoubleArray(shifts) }
        for (segment in 0 until segments) {
            val from = segment * SEGMENT_FRAMES
            val to = minOf(rows, from + SEGMENT_FRAMES)
            for (slot in 0 until shifts) {
                val shift = slot - MAX_SHIFT_FRAMES
                var sum = 0.0
                for (row in from until to) {
                    val target = reference[row]
                    if (target == NO_NOTE) continue
                    val column = row + shift
                    if (column !in sung.indices) continue
                    val voice = sung[column]
                    if (!voice.isNaN()) sum += PitchCredit.of(voice, target, semitones).toDouble()
                }
                gain[segment][slot] = sum
            }
        }

        val best = Array(segments) { DoubleArray(shifts) { Double.NEGATIVE_INFINITY } }
        val from = Array(segments) { IntArray(shifts) }
        for (slot in 0 until shifts) best[0][slot] = gain[0][slot]
        for (segment in 1 until segments) {
            for (slot in 0 until shifts) {
                for (previous in maxOf(0, slot - MAX_STEP_BETWEEN_SEGMENTS)..minOf(shifts - 1, slot + MAX_STEP_BETWEEN_SEGMENTS)) {
                    val candidate = best[segment - 1][previous] - SHIFT_CHANGE_COST * abs(slot - previous)
                    if (candidate > best[segment][slot]) {
                        best[segment][slot] = candidate
                        from[segment][slot] = previous
                    }
                }
                best[segment][slot] += gain[segment][slot]
            }
        }

        var slot = (0 until shifts).maxByOrNull { best[segments - 1][it] } ?: return null
        val chosen = IntArray(segments)
        for (segment in segments - 1 downTo 0) {
            chosen[segment] = slot
            if (segment > 0) slot = from[segment][slot]
        }

        var total = 0.0
        var noteFrames = 0
        for (row in 0 until rows) {
            if (reference[row] != NO_NOTE) noteFrames++
        }
        for (segment in 0 until segments) total += gain[segment][chosen[segment]]
        var warped = 0
        for (segment in 1 until segments) warped += abs(chosen[segment] - chosen[segment - 1])
        val ordered = chosen.map { it - MAX_SHIFT_FRAMES }.sorted()
        return Result((total / noteFrames).toFloat(), ordered[ordered.size / 2], warped)
    }
}
