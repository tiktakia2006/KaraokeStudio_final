package com.example.karaokestudio.domain.pitch

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class PitchFilter(
    private val sampleRate: Int,
    lowCutHz: Double = LOW_CUT_HZ,
    highCutHz: Double = HIGH_CUT_HZ,
    private val adaptiveHum: Boolean = true
) {

    private class Biquad(
        val b0: Double,
        val b1: Double,
        val b2: Double,
        val a1: Double,
        val a2: Double
    ) {
        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0

        fun step(x: Double): Double {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            return y
        }

        fun reset() {
            x1 = 0.0
            x2 = 0.0
            y1 = 0.0
            y2 = 0.0
        }
    }

    private class HumNotch(val frequencyHz: Double, val biquad: Biquad) {
        var active = false
        var hits = 0
        var misses = 0
    }

    private val stages = listOf(
        design(sampleRate, lowCutHz, highPass = true, q = BUTTERWORTH_FIRST_Q),
        design(sampleRate, lowCutHz, highPass = true, q = BUTTERWORTH_SECOND_Q),
        design(sampleRate, highCutHz, highPass = false, q = Q)
    )

    private val humNotches = HUM_HZ.filter { it < sampleRate / 2.0 }
        .map { HumNotch(it, notch(sampleRate, it)).also { notch -> notch.active = !adaptiveHum } }

    private val window = ShortArray(sampleRate * WINDOW_TENTHS / 10)
    private var windowFill = 0
    private var sinceCheck = 0

    fun reset() {
        stages.forEach { it.reset() }
        humNotches.forEach {
            it.biquad.reset()
            it.active = !adaptiveHum
            it.hits = 0
            it.misses = 0
        }
        window.fill(0)
        windowFill = 0
        sinceCheck = 0
    }

    fun activeHumFrequencies(): List<Double> = humNotches.filter { it.active }.map { it.frequencyHz }

    fun process(samples: ShortArray, count: Int) {
        if (adaptiveHum) observe(samples, count)
        for (i in 0 until count) {
            var value = samples[i].toDouble()
            for (stage in stages) value = stage.step(value)
            for (notch in humNotches) {
                val filtered = notch.biquad.step(value)
                if (notch.active) value = filtered
            }
            samples[i] = value.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun observe(samples: ShortArray, count: Int) {
        val take = minOf(count, window.size)
        System.arraycopy(window, take, window, 0, window.size - take)
        System.arraycopy(samples, count - take, window, window.size - take, take)
        windowFill = minOf(window.size, windowFill + take)
        sinceCheck += count
        if (windowFill < window.size || sinceCheck < sampleRate / CHECKS_PER_SECOND) return
        sinceCheck = 0
        var energy = 0.0
        for (sample in window) energy += sample.toDouble() * sample
        val rms = sqrt(energy / window.size)
        for (notch in humNotches) {
            val steady = rms >= MIN_RMS && isSteadyTone(notch.frequencyHz, rms)
            if (steady) {
                notch.hits++
                notch.misses = 0
                if (notch.hits >= HITS_TO_ENABLE) notch.active = true
            } else {
                notch.misses++
                notch.hits = 0
                if (notch.misses >= MISSES_TO_DISABLE) notch.active = false
            }
        }
    }

    private fun isSteadyTone(frequencyHz: Double, rms: Double): Boolean {
        val centre = tonePower(frequencyHz)
        val amplitude = 2.0 * sqrt(centre) / window.size
        if (amplitude < HUM_TO_SIGNAL * rms) return false
        for (offset in CLOSE_OFFSETS) {
            if (centre < CLOSE_RATIO * tonePower(frequencyHz + offset)) return false
        }
        var neighbours = 0.0
        for (offset in NEIGHBOUR_OFFSETS) neighbours += tonePower(frequencyHz + offset)
        neighbours /= NEIGHBOUR_OFFSETS.size
        return centre >= PEAK_RATIO * neighbours
    }

    private fun tonePower(frequencyHz: Double): Double {
        val coefficient = 2.0 * cos(2.0 * PI * frequencyHz / sampleRate)
        var previous = 0.0
        var beforePrevious = 0.0
        for (sample in window) {
            val next = sample + coefficient * previous - beforePrevious
            beforePrevious = previous
            previous = next
        }
        return previous * previous + beforePrevious * beforePrevious - coefficient * previous * beforePrevious
    }

    fun gainAt(frequencyHz: Double, sampleRate: Int): Double {
        val omega = 2.0 * PI * frequencyHz / sampleRate
        var magnitude = 1.0
        for (stage in stages + humNotches.filter { it.active }.map { it.biquad }) {
            val cos1 = cos(omega)
            val sin1 = sin(omega)
            val cos2 = cos(2 * omega)
            val sin2 = sin(2 * omega)
            val numRe = stage.b0 + stage.b1 * cos1 + stage.b2 * cos2
            val numIm = -(stage.b1 * sin1 + stage.b2 * sin2)
            val denRe = 1.0 + stage.a1 * cos1 + stage.a2 * cos2
            val denIm = -(stage.a1 * sin1 + stage.a2 * sin2)
            magnitude *= sqrt((numRe * numRe + numIm * numIm) / (denRe * denRe + denIm * denIm))
        }
        return magnitude
    }

    private fun design(sampleRate: Int, cutHz: Double, highPass: Boolean, q: Double): Biquad {
        val omega = 2.0 * PI * cutHz / sampleRate
        val alpha = sin(omega) / (2.0 * q)
        val cosine = cos(omega)
        val a0 = 1.0 + alpha
        val a1 = -2.0 * cosine / a0
        val a2 = (1.0 - alpha) / a0
        return if (highPass) {
            Biquad((1.0 + cosine) / 2.0 / a0, -(1.0 + cosine) / a0, (1.0 + cosine) / 2.0 / a0, a1, a2)
        } else {
            Biquad((1.0 - cosine) / 2.0 / a0, (1.0 - cosine) / a0, (1.0 - cosine) / 2.0 / a0, a1, a2)
        }
    }

    private fun notch(sampleRate: Int, centreHz: Double): Biquad {
        val omega = 2.0 * PI * centreHz / sampleRate
        val alpha = sin(omega) / (2.0 * NOTCH_Q)
        val cosine = cos(omega)
        val a0 = 1.0 + alpha
        return Biquad(1.0 / a0, -2.0 * cosine / a0, 1.0 / a0, -2.0 * cosine / a0, (1.0 - alpha) / a0)
    }

    companion object {
        val HUM_HZ = doubleArrayOf(50.0, 60.0, 100.0, 120.0, 150.0)
        const val NOTCH_Q = 25.0
        private const val CHECKS_PER_SECOND = 10
        private const val MIN_RMS = 40.0
        private const val HUM_TO_SIGNAL = 0.08
        private const val PEAK_RATIO = 8.0
        private const val HITS_TO_ENABLE = 1
        private const val WINDOW_TENTHS = 4
        private const val CLOSE_RATIO = 4.0
        private val CLOSE_OFFSETS = doubleArrayOf(-4.0, 4.0)
        private const val MISSES_TO_DISABLE = 5
        private val NEIGHBOUR_OFFSETS = doubleArrayOf(-12.0, -7.0, 7.0, 12.0)
        const val LOW_CUT_HZ = 65.0
        const val HIGH_CUT_HZ = 1_200.0
        private const val Q = 0.7071067811865476
        private const val BUTTERWORTH_FIRST_Q = 0.5411961001461969
        private const val BUTTERWORTH_SECOND_Q = 1.3065629648763766
    }
}
