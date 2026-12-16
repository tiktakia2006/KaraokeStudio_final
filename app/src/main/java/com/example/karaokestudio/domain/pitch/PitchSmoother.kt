package com.example.karaokestudio.domain.pitch

class PitchSmoother(private val size: Int = 3) {

    private val recent = ArrayList<Float>()

    fun push(pitchHz: Float): Float {
        recent.add(pitchHz)
        while (recent.size > size) recent.removeAt(0)
        val voiced = recent.filter { it > 0f }.sorted()
        if (voiced.size * 2 <= recent.size) return 0f
        return voiced[voiced.size / 2]
    }

    fun reset() {
        recent.clear()
    }
}
