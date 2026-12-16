package com.example.karaokestudio.domain.scoring

import kotlin.math.roundToInt
import kotlin.math.sqrt

data class MicRecommendation(
    val sensitivity: Int,
    val threshold: Int,
    val noiseLevel: Int,
    val voiceLevel: Int
)

object MicCalibration {

    const val MIN_VOICE_LEVEL = 300
    const val MIN_RATIO = 1.5
    private const val NOISE_FLOOR = 150
    private const val GATE_SHARE = 0.4

    fun percentile(values: List<Int>, fraction: Double): Int {
        if (values.isEmpty()) return 0
        val sorted = values.sorted()
        val index = ((sorted.size - 1) * fraction.coerceIn(0.0, 1.0)).roundToInt()
        return sorted[index]
    }

    fun recommend(noise: List<Int>, voice: List<Int>): MicRecommendation? {
        if (noise.isEmpty() || voice.isEmpty()) return null
        val noiseLevel = percentile(noise, 0.95)
        val voiceLevel = percentile(voice, 0.75)
        if (voiceLevel < MIN_VOICE_LEVEL) return null
        if (voiceLevel < noiseLevel * MIN_RATIO) return null
        val geometric = sqrt(noiseLevel.coerceAtLeast(NOISE_FLOOR).toDouble() * voiceLevel)
        val wanted = maxOf(geometric * GATE_SHARE, noiseLevel * 1.3)
            .coerceIn(ScoreCalculator.baseGate(100).toDouble(), ScoreCalculator.baseGate(0).toDouble())
        val sensitivity = ScoreCalculator.sensitivityForGate(wanted.roundToInt())
        return MicRecommendation(
            sensitivity = sensitivity,
            threshold = ScoreCalculator.baseGate(sensitivity),
            noiseLevel = noiseLevel,
            voiceLevel = voiceLevel
        )
    }
}
