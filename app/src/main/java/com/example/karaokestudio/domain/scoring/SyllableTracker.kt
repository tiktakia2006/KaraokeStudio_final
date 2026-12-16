package com.example.karaokestudio.domain.scoring

import kotlin.math.abs

class SyllableTracker(
    private val dip: Double = DIP,
    private val rise: Double = RISE,
    private val pitchStep: Double = PITCH_STEP,
    private val pitchHold: Int = PITCH_HOLD,
    private val mergeMs: Int = MERGE_MS,
    private val frameMs: Int = FRAME_MS,
    private val support: Double = SUPPORT
) {

    private var count = 0
    private var inNucleus = false
    private var peak = 0.0
    private var valley = 0.0
    private var falling = false
    private var older = 0.0
    private var newer = 0.0
    private val history = ArrayList<Double>()
    private var lastMidi: Double? = null
    private var candidate: Double? = null
    private var run = 0
    private var lastEvent = NEVER
    private var time = 0
    private var frames = 0

    fun takeCount(): Int {
        val value = count
        count = 0
        return value
    }

    fun reset() {
        count = 0
        inNucleus = false
        peak = 0.0
        valley = 0.0
        falling = false
        older = 0.0
        newer = 0.0
        history.clear()
        lastMidi = null
        candidate = null
        run = 0
        lastEvent = NEVER
        time = 0
        frames = 0
    }

    fun feed(amplitude: Int, gate: Int, midi: Double) {
        time += frameMs
        frames++
        val raw = amplitude.toDouble()
        val smoothed = if (frames > 2) (older + 2 * newer + raw) / 4 else raw
        older = newer
        newer = raw
        history.add(smoothed)
        if (history.size > HISTORY) history.removeAt(0)
        if (smoothed < gate) {
            inNucleus = false
            falling = false
            lastMidi = null
            candidate = null
            run = 0
            return
        }
        if (!inNucleus) {
            inNucleus = true
            peak = smoothed
            valley = smoothed
            falling = false
            event()
        } else {
            if (smoothed > peak && !falling) peak = smoothed
            if (!falling && smoothed < peak * dip) {
                falling = true
                valley = smoothed
            } else if (falling) {
                valley = minOf(valley, smoothed)
                if (smoothed >= valley * rise && smoothed > gate) {
                    event()
                    peak = smoothed
                    falling = false
                }
            }
        }
        if (midi > 0.0) trackPitch(midi)
    }

    private fun trackPitch(midi: Double) {
        val last = lastMidi
        if (last == null) {
            lastMidi = midi
            return
        }
        if (abs(midi - last) >= pitchStep) {
            val pending = candidate
            if (pending != null && abs(midi - pending) < PITCH_TOLERANCE) {
                run++
            } else {
                candidate = midi
                run = 1
            }
            if (run >= pitchHold) {
                val recentMin = history.takeLast(RECENT).minOf { it }
                if (time - lastEvent > mergeMs && recentMin <= support * history.maxOf { it }) event()
                lastMidi = midi
                candidate = null
                run = 0
            }
        } else {
            candidate = null
            run = 0
            lastMidi = SMOOTHING_KEEP * last + (1 - SMOOTHING_KEEP) * midi
        }
    }

    private fun event() {
        count++
        lastEvent = time
    }

    companion object {
        const val DIP = 0.8
        const val RISE = 1.2
        const val PITCH_STEP = 1.5
        const val PITCH_HOLD = 3
        const val MERGE_MS = 140
        const val FRAME_MS = 20
        const val SUPPORT = 0.85
        private const val HISTORY = 10
        private const val RECENT = 6
        private const val PITCH_TOLERANCE = 0.7
        private const val SMOOTHING_KEEP = 0.8
        private const val NEVER = -10_000
    }
}
