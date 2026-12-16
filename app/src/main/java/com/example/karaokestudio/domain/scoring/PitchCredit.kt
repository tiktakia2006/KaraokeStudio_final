package com.example.karaokestudio.domain.scoring

import kotlin.math.abs
import kotlin.math.roundToLong

object PitchCredit {

    const val OCTAVE_FACTOR = 0.85f

    fun of(sungMidi: Double, targetMidi: Int, semitones: Int): Float {
        val difference = sungMidi - (targetMidi + semitones)
        val octaves = (difference / 12.0).roundToLong()
        if (abs(octaves) > 1) return 0f
        val cents = abs(difference - octaves * 12.0) * 100.0
        val base = when {
            cents <= 50.0 -> 1f
            cents <= 100.0 -> 0.7f
            cents <= 150.0 -> 0.4f
            cents <= 250.0 -> 0.15f
            else -> 0f
        }
        return if (octaves == 0L) base else base * OCTAVE_FACTOR
    }
}
