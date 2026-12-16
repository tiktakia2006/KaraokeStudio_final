package com.example.karaokestudio.domain.scoring

class NoiseFloorTracker(
    private val rise: Double = RISE_PER_FRAME,
    private val growthLimit: Double = GROWTH_LIMIT,
    private val baselineFrames: Int = BASELINE_FRAMES
) {

    private var floor = -1.0
    private var baseline = -1.0
    private var frames = 0

    fun update(amplitude: Int): Int {
        val value = amplitude.coerceAtLeast(MIN_FLOOR).toDouble()
        frames++
        floor = when {
            floor < 0.0 -> value
            value < floor -> value
            else -> minOf(floor * rise + 1.0, value)
        }
        if (frames == baselineFrames) baseline = floor
        if (baseline > 0.0) floor = minOf(floor, baseline * growthLimit)
        floor = minOf(floor, MAX_FLOOR)
        return floor.toInt()
    }

    fun current(): Int = if (floor < 0.0) 0 else floor.toInt()

    fun reset() {
        floor = -1.0
        baseline = -1.0
        frames = 0
    }

    companion object {
        const val RISE_PER_FRAME = 1.002
        const val GROWTH_LIMIT = 1.5
        const val BASELINE_FRAMES = 15
        const val MIN_FLOOR = 20
        const val MAX_FLOOR = 2_500.0
    }
}
