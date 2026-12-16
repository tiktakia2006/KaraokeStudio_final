package com.example.karaokestudio.domain.scoring

class BleedEstimator(private val capacity: Int = CAPACITY, private val minFrames: Int = MIN_FRAMES) {

    private val recent = ArrayList<Int>()

    fun add(amplitude: Int) {
        recent.add(amplitude)
        while (recent.size > capacity) recent.removeAt(0)
    }

    fun estimate(): Int {
        if (recent.size < minFrames) return 0
        val sorted = recent.sorted()
        return sorted[(sorted.size - 1) * PERCENTILE / 100]
    }

    fun reset() {
        recent.clear()
    }

    companion object {
        const val CAPACITY = 40
        const val MIN_FRAMES = 8
        const val PERCENTILE = 90
    }
}
