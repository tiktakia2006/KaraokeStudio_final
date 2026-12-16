package com.example.karaokestudio.data

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

class Voice(
    val f0: (Double) -> Double,
    val fundamentalGain: Double = 1.0,
    val vibratoCents: Double = 35.0,
    val breath: Double = 0.03,
    val peak: Double = 6_000.0,
    val formants: DoubleArray = doubleArrayOf(700.0, 1_200.0),
    val envelope: (Double) -> Double = { 1.0 }
)

object VoiceSynth {

    const val RATE = 16_000

    fun render(voice: Voice, seconds: Double, backing: Boolean = false, backingLevel: Double = 900.0, seed: Long = 7, rate: Int = RATE): ShortArray {
        val random = Random(seed)
        val total = (seconds * rate).toInt()
        val raw = DoubleArray(total)
        var phase = 0.0
        for (i in 0 until total) {
            val t = i.toDouble() / rate
            val vibrato = voice.vibratoCents * sin(2 * PI * 5.6 * t) / 1_200.0
            val frequency = voice.f0(t) * 2.0.pow(vibrato)
            phase += 2 * PI * frequency / rate
            var sample = 0.0
            var harmonic = 1
            while (harmonic * frequency < rate * 0.45 && harmonic <= 30) {
                val hz = harmonic * frequency
                val tilt = 1.0 / harmonic.toDouble().pow(1.1)
                var emphasis = 1.0
                for ((index, centre) in voice.formants.withIndex()) {
                    emphasis += (2.4 - index * 0.8) * exp(-((hz - centre) / (180.0 + 80.0 * index)).pow(2))
                }
                val gain = (if (harmonic == 1) voice.fundamentalGain else 1.0) * tilt * emphasis
                sample += gain * sin(harmonic * phase)
                harmonic++
            }
            raw[i] = (sample + voice.breath * (random.nextDouble() * 2 - 1)) * voice.envelope(t)
        }
        val maxValue = raw.maxOf { abs(it) }.coerceAtLeast(1e-9)
        val out = ShortArray(total) { (raw[it] / maxValue * voice.peak).toInt().toShort() }
        if (backing) {
            val chord = doubleArrayOf(220.0, 277.18, 329.63, 110.0)
            for (i in 0 until total) {
                var mixed = out[i].toDouble()
                for ((index, hz) in chord.withIndex()) mixed += backingLevel * sin(2 * PI * hz * i / rate + index)
                out[i] = mixed.toInt().coerceIn(-32_000, 32_000).toShort()
            }
        }
        return out
    }

    fun midiToHz(midi: Double): Double = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
}
