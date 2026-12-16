package com.example.karaokestudio.domain.scoring

import kotlin.math.log10

object LevelMeter {

    private const val FULL_SCALE = 32_768.0
    private const val FLOOR_DB = -60.0
    private const val CEILING_DB = -6.0

    fun fromAmplitude(amplitude: Int): Float {
        if (amplitude <= 0) return 0f
        val decibels = 20.0 * log10(amplitude / FULL_SCALE)
        return ((decibels - FLOOR_DB) / (CEILING_DB - FLOOR_DB)).coerceIn(0.0, 1.0).toFloat()
    }
}
