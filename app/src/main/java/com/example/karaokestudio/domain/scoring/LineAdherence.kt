package com.example.karaokestudio.domain.scoring

object LineAdherence {

    const val MIN_SYLLABLES = 2
    const val OK_LEVEL = 0.75f
    const val PARTIAL_LEVEL = 0.4f
    private const val RATIO_ZERO = 0.15
    private const val RATIO_LOW = 0.6
    private const val RATIO_HIGH = 1.4
    private const val RATIO_LIMIT = 2.2

    fun match(expected: Int, detected: Int): Float? {
        if (expected < MIN_SYLLABLES) return null
        val ratio = detected.toDouble() / expected
        val value = when {
            ratio < RATIO_LOW -> (ratio - RATIO_ZERO) / (RATIO_LOW - RATIO_ZERO)
            ratio > RATIO_HIGH -> 1.0 - (ratio - RATIO_HIGH) / (RATIO_LIMIT - RATIO_HIGH)
            else -> 1.0
        }
        return value.coerceIn(0.0, 1.0).toFloat()
    }

    fun average(matches: Collection<Float>): Float? = if (matches.isEmpty()) null else matches.average().toFloat()
}
