package com.example.karaokestudio.domain.melody

import com.example.karaokestudio.domain.pitch.NoteMath
import com.example.karaokestudio.domain.pitch.PitchDetector
import com.example.karaokestudio.domain.pitch.PitchFilter
import kotlin.math.abs
import kotlin.math.roundToInt

object VoiceToMelody {

    class Analysis(
        val melody: ReferenceMelody,
        val confidence: Float,
        val voicedShare: Float,
        val noteCount: Int,
        val lowestMidi: Int,
        val highestMidi: Int
    )

    const val HOP_MS = 25
    const val MIN_NOTE_MS = 100
    const val MAX_ANALYSIS_RATE = 24_000
    const val MIN_USABLE_CONFIDENCE = 0.6f

    private const val TARGET_RATE = 16_000
    private const val MIN_CLARITY = 0.45f
    private const val GATE_FRACTION = 0.12
    private const val MIN_GATE = 120
    private const val SMOOTH_RADIUS = 2
    private const val NOTE_TOLERANCE = 0.8
    private const val PENDING_FRAMES = 3
    private const val MAX_GAP_FRAMES = 3
    private const val DIP_RATIO = 0.5
    private const val MERGE_GAP_MS = 25
    private const val SHORT_NOTE_MS = 150

    private class Frame(val timeMs: Long, val midi: Double?, val amplitude: Int)

    private class Draft(val startIndex: Int) {
        val pitches = ArrayList<Double>()
        var endIndex = startIndex
    }

    fun extract(samples: ShortArray, sampleRate: Int, offsetMs: Long = 0L): Analysis {
        val prepared = decimate(samples, sampleRate)
        val rate = if (sampleRate > MAX_ANALYSIS_RATE) sampleRate / (sampleRate / TARGET_RATE).coerceAtLeast(1) else sampleRate
        val frames = measure(prepared, rate)
        val smoothed = smooth(frames)
        val drafts = segment(frames, smoothed)
        return build(frames, smoothed, drafts, offsetMs)
    }

    private fun decimate(samples: ShortArray, sampleRate: Int): ShortArray {
        if (sampleRate <= MAX_ANALYSIS_RATE) return samples
        val factor = (sampleRate / TARGET_RATE).coerceAtLeast(1)
        return ShortArray(samples.size / factor) { index ->
            var sum = 0
            for (offset in 0 until factor) sum += samples[index * factor + offset]
            (sum / factor).toShort()
        }
    }

    private fun measure(samples: ShortArray, rate: Int): List<Frame> {
        val filter = PitchFilter(rate)
        val size = PitchDetector.frameSizeFor(rate)
        val hop = (rate * HOP_MS / 1000).coerceAtLeast(1)
        val window = ShortArray(size)
        val raw = ArrayList<Triple<Long, Float, Int>>()
        var offset = 0
        var filled = 0
        while (offset + hop <= samples.size) {
            val chunk = samples.copyOfRange(offset, offset + hop)
            var peak = 0
            for (sample in chunk) peak = maxOf(peak, abs(sample.toInt()))
            filter.process(chunk, hop)
            val take = minOf(hop, size)
            System.arraycopy(window, take, window, 0, size - take)
            System.arraycopy(chunk, hop - take, window, size - take, take)
            filled = minOf(size, filled + take)
            val reading = if (filled >= size) PitchDetector.read(window, rate) else null
            val pitch = if (reading != null && reading.clarity >= MIN_CLARITY) reading.hz else 0f
            raw.add(Triple((offset + hop).toLong() * 1000 / rate, pitch, peak))
            offset += hop
        }
        val sorted = raw.map { it.third }.sorted()
        val loud = if (sorted.isEmpty()) 0 else sorted[(sorted.size * 0.95).toInt().coerceAtMost(sorted.size - 1)]
        val gate = maxOf(MIN_GATE, (loud * GATE_FRACTION).toInt())
        return raw.map { (time, pitch, peak) ->
            Frame(time, if (peak >= gate && pitch > 0f) NoteMath.hzToMidi(pitch.toDouble()) else null, peak)
        }
    }

    private fun smooth(frames: List<Frame>): List<Double?> =
        frames.indices.map { index ->
            if (frames[index].midi == null) {
                null
            } else {
                val neighbours = ArrayList<Double>()
                for (near in (index - SMOOTH_RADIUS)..(index + SMOOTH_RADIUS)) frames.getOrNull(near)?.midi?.let { neighbours.add(it) }
                neighbours.sorted()[neighbours.size / 2]
            }
        }

    private fun median(values: List<Double>): Double = values.sorted()[values.size / 2]

    private fun segment(frames: List<Frame>, smoothed: List<Double?>): List<Draft> {
        val drafts = ArrayList<Draft>()
        var current: Draft? = null
        var gap = 0
        var gapQuietest = Int.MAX_VALUE
        var lastVoicedAmplitude = 0
        val pending = ArrayList<Pair<Int, Double>>()
        for (index in smoothed.indices) {
            val midi = smoothed[index]
            if (midi == null) {
                gap++
                gapQuietest = minOf(gapQuietest, frames[index].amplitude)
                if (gap > MAX_GAP_FRAMES && current != null) {
                    drafts.add(current)
                    current = null
                    pending.clear()
                }
                continue
            }
            val active = current
            val reArticulated = active != null && gap >= 1 &&
                gapQuietest < DIP_RATIO * minOf(lastVoicedAmplitude, frames[index].amplitude)
            gap = 0
            gapQuietest = Int.MAX_VALUE
            lastVoicedAmplitude = frames[index].amplitude
            if (active == null || reArticulated) {
                if (active != null) drafts.add(active)
                current = Draft(index).also { it.pitches.add(midi) }
                pending.clear()
                continue
            }
            if (abs(midi - median(active.pitches)) <= NOTE_TOLERANCE) {
                active.pitches.add(midi)
                active.endIndex = index
                pending.clear()
            } else {
                pending.add(index to midi)
                if (pending.size >= PENDING_FRAMES && abs(pending.last().second - median(pending.map { it.second })) <= NOTE_TOLERANCE) {
                    drafts.add(active)
                    val next = Draft(pending.first().first)
                    pending.forEach { next.pitches.add(it.second) }
                    next.endIndex = index
                    current = next
                    pending.clear()
                } else if (pending.size >= PENDING_FRAMES * 2) {
                    pending.removeAt(0)
                }
            }
        }
        current?.let { drafts.add(it) }
        return drafts
    }

    private fun build(frames: List<Frame>, smoothed: List<Double?>, drafts: List<Draft>, offsetMs: Long): Analysis {
        val kept = drafts.filter { (it.endIndex - it.startIndex + 1) * HOP_MS >= MIN_NOTE_MS }
        val notes = ArrayList<MelodyNote>()
        for (draft in kept) {
            val midi = median(draft.pitches).roundToInt()
            val start = frames[draft.startIndex].timeMs - HOP_MS + offsetMs
            val end = frames[draft.endIndex].timeMs + offsetMs
            val previous = notes.lastOrNull()
            if (previous != null && previous.midi == midi && start - previous.endMs <= MERGE_GAP_MS) {
                notes[notes.size - 1] = previous.copy(endMs = end)
            } else {
                notes.add(MelodyNote(maxOf(0L, start), end, midi))
            }
        }
        val melody = ReferenceMelody(notes)
        val voicedTotal = smoothed.count { it != null }
        val voicedInNotes = kept.sumOf { it.endIndex - it.startIndex + 1 }.coerceAtMost(voicedTotal)
        val coverage = if (voicedTotal == 0) 0f else voicedInNotes.toFloat() / voicedTotal
        val shortShare = if (melody.notes.isEmpty()) 1f else melody.notes.count { it.durationMs < SHORT_NOTE_MS }.toFloat() / melody.notes.size
        val confidence = (coverage * (1f - 0.5f * shortShare)).coerceIn(0f, 1f)
        return Analysis(
            melody = melody,
            confidence = if (melody.isEmpty) 0f else confidence,
            voicedShare = if (frames.isEmpty()) 0f else voicedTotal.toFloat() / frames.size,
            noteCount = melody.notes.size,
            lowestMidi = melody.notes.minOfOrNull { it.midi } ?: 0,
            highestMidi = melody.notes.maxOfOrNull { it.midi } ?: 0
        )
    }
}
