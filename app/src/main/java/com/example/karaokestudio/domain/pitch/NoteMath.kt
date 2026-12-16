package com.example.karaokestudio.domain.pitch

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

object NoteMath {

    private val NAMES = arrayOf("До", "До♯", "Ре", "Ре♯", "Мі", "Фа", "Фа♯", "Соль", "Соль♯", "Ля", "Ля♯", "Сі")

    fun hzToMidi(hz: Double): Double = 69.0 + 12.0 * ln(hz / 440.0) / ln(2.0)

    fun pitchClass(midi: Double): Double {
        val value = midi % 12.0
        return if (value < 0) value + 12.0 else value
    }

    fun circularDistance(a: Double, b: Double): Double {
        val delta = abs(a - b) % 12.0
        return minOf(delta, 12.0 - delta)
    }

    fun centsOff(midi: Double): Int = ((midi - midi.roundToInt()) * 100.0).roundToInt()

    fun noteName(midi: Double): String {
        val rounded = midi.roundToInt()
        val index = ((rounded % 12) + 12) % 12
        return NAMES[index] + (Math.floorDiv(rounded, 12) - 1)
    }
}
