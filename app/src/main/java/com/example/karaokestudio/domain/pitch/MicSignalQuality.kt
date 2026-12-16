package com.example.karaokestudio.domain.pitch

import kotlin.math.sqrt

data class MicSignalQuality(
    val rms: Int = 0,
    val peak: Int = 0,
    val clippedPercent: Int = 0,
    val dcOffset: Int = 0,
    val status: Status = Status.NO_DATA
) {
    enum class Status { NO_DATA, TOO_QUIET, USABLE, CLIPPING }

    companion object {
        fun analyze(samples: ShortArray, count: Int = samples.size): MicSignalQuality {
            val size = count.coerceIn(0, samples.size)
            if (size == 0) return MicSignalQuality()
            var sum = 0.0
            var total = 0.0
            var peak = 0
            var clipped = 0
            for (i in 0 until size) {
                val value = samples[i].toInt()
                val magnitude = kotlin.math.abs(value)
                sum += value
                total += value.toDouble() * value
                peak = maxOf(peak, magnitude)
                if (magnitude >= 32_500) clipped++
            }
            val rms = sqrt(total / size).toInt()
            val clipping = (clipped * 100.0 / size).toInt()
            val status = when {
                clipping >= 1 -> Status.CLIPPING
                rms < 80 -> Status.TOO_QUIET
                else -> Status.USABLE
            }
            return MicSignalQuality(rms, peak, clipping, (sum / size).toInt(), status)
        }
    }
}
