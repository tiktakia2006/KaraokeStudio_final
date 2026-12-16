package com.example.karaokestudio.domain.pitch

import kotlin.math.sqrt

object PitchDetector {

    const val SAMPLE_RATE = 16_000
    const val FRAME_SIZE = 1_024
    private const val MIN_HZ = 70.0
    private const val MAX_HZ = 1_000.0
    private const val THRESHOLD = 0.15
    private const val FALLBACK_THRESHOLD = 0.30
    private const val MIN_RMS = 150.0

    fun frameSizeFor(sampleRate: Int): Int {
        var size = FRAME_SIZE
        while (size / 2 <= (sampleRate / MIN_HZ).toInt() + 8) size *= 2
        return size
    }

    class Reading(val hz: Float, val clarity: Float)

    private val NONE = Reading(0f, 0f)

    fun detect(frame: ShortArray, sampleRate: Int = SAMPLE_RATE): Float = read(frame, sampleRate).hz

    fun read(frame: ShortArray, sampleRate: Int = SAMPLE_RATE): Reading {
        val size = frame.size
        val maxLag = minOf((sampleRate / MIN_HZ).toInt(), size / 2 - 1)
        val window = size - maxLag
        val minLag = maxOf((sampleRate / MAX_HZ).toInt(), 2)
        if (maxLag <= minLag + 2) return NONE

        var energy = 0.0
        for (i in 0 until size) energy += frame[i].toDouble() * frame[i]
        if (sqrt(energy / size) < MIN_RMS) return NONE

        val difference = DoubleArray(maxLag + 1)
        for (lag in 1..maxLag) {
            var sum = 0.0
            for (j in 0 until window) {
                val delta = (frame[j] - frame[j + lag]).toDouble()
                sum += delta * delta
            }
            difference[lag] = sum
        }

        val normalized = DoubleArray(maxLag + 1)
        normalized[0] = 1.0
        var running = 0.0
        for (lag in 1..maxLag) {
            running += difference[lag]
            normalized[lag] = if (running == 0.0) 1.0 else difference[lag] * lag / running
        }

        var best = -1
        var lag = minLag
        while (lag <= maxLag) {
            if (normalized[lag] < THRESHOLD) {
                while (lag + 1 <= maxLag && normalized[lag + 1] < normalized[lag]) lag++
                best = lag
                break
            }
            lag++
        }
        if (best < 0) {
            var minValue = Double.MAX_VALUE
            var minIndex = -1
            for (candidate in minLag..maxLag) {
                if (normalized[candidate] < minValue) {
                    minValue = normalized[candidate]
                    minIndex = candidate
                }
            }
            if (minIndex < 0 || minValue > FALLBACK_THRESHOLD) return NONE
            best = minIndex
        }

        val refined = interpolate(normalized, best, maxLag)
        val hz = sampleRate / refined
        if (hz !in MIN_HZ..MAX_HZ) return NONE
        return Reading(hz.toFloat(), (1.0 - normalized[best]).coerceIn(0.0, 1.0).toFloat())
    }

    private fun interpolate(values: DoubleArray, index: Int, max: Int): Double {
        if (index <= 0 || index >= max) return index.toDouble()
        val before = values[index - 1]
        val centre = values[index]
        val after = values[index + 1]
        val denominator = before - 2 * centre + after
        return if (denominator == 0.0) index.toDouble() else index + (before - after) / (2 * denominator)
    }
}
