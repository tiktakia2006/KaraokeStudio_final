package com.example.karaokestudio.domain.scoring

import com.example.karaokestudio.domain.lyrics.LrcParser
import com.example.karaokestudio.domain.lyrics.LyricLine
import com.example.karaokestudio.domain.melody.MelodyNote
import com.example.karaokestudio.domain.melody.ReferenceMelody
import com.example.karaokestudio.domain.pitch.NoteMath
import kotlin.math.abs
import kotlin.math.roundToInt

data class VoiceSample(
    val timeMs: Long,
    val amplitude: Int,
    val pitchHz: Float = 0f,
    val floor: Int = 0,
    val pitchClarity: Float = 0f
)

enum class ScoreMode { MELODY, PARTICIPATION }

data class NoteScore(
    val referenceMidi: Int,
    val startMs: Long,
    val endMs: Long,
    val accuracy: Float?,
    val averageCents: Int?,
    val timingErrorMs: Long?,
    val detectedFrames: Int
)

data class ScoreResult(
    val score: Int,
    val stars: Int,
    val activeShare: Float,
    val analyzedMs: Long,
    val pitchAccuracy: Float? = null,
    val voicedFrames: Int = 0,
    val rhythmAccuracy: Float? = null,
    val toneSteadiness: Float? = null,
    val mode: ScoreMode = ScoreMode.PARTICIPATION,
    val pitchCoverage: Float? = null,
    val timingShiftMs: Long? = null,
    val alignedPitchAccuracy: Float? = null,
    val pitchConfidence: Float? = null,
    val noteScores: List<NoteScore> = emptyList()
)

object ScoreCalculator {

    const val VERSION = 4
    const val FRAME_MS = 100L
    const val ADHERENCE_FLOOR = 0.55f
    const val GATE_RATIO = 2.0
    const val PARTICIPATION_CAP = 85
    const val MAX_GATE = 5_000
    const val MIN_GATE = 120

    private const val MIN_FRAMES = 20
    private const val MAX_LINE_MS = 10_000L
    private const val MIN_VOICED_FRAMES = 10
    private const val MAX_THRESHOLD = 4_000
    private const val MIN_THRESHOLD = 300
    private const val SENSITIVITY_STEP = 35
    private const val WINDOW_BEFORE_MS = 300L
    private const val WINDOW_AFTER_MS = 50L
    private const val ALIGNED_WEIGHT = 0.92f
    private const val MIN_ALIGNMENT_GAIN = 0.25f
    private const val REGION_BEFORE_MS = 800L
    private const val REGION_AFTER_MS = 200L
    private const val TYPICAL_LAG_MS = 120L
    private const val NEIGHBOUR_WEIGHT = 0.7f
    private const val ONSET_JUMP = 1.0
    private const val RISE_RATIO = 1.6
    private const val ONSET_FULL_ERROR_MS = 150L
    private const val ONSET_ZERO_ERROR_MS = 550L
    private const val ONSET_SEARCH_BEFORE_MS = 250L
    private const val ONSET_SEARCH_AFTER_MS = 650L
    private const val ADJACENT_GAP_MS = 120L
    private const val TIMING_SHARE = 0.5f
    private const val VOICED_TARGET = 0.75f
    private const val PITCH_FLOOR = 0.05f
    private const val PITCH_WEIGHT = 0.8f
    private const val RHYTHM_WEIGHT = 0.2f
    private const val MIN_NOTE_FOR_RHYTHM_MS = 200L
    private const val RHYTHM_REACTION_MS = 100L
    private const val RHYTHM_FULL_COVERAGE = 0.6f
    private const val MIN_RHYTHM_NOTES = 3
    private const val STEADY_RUN_FRAMES = 3
    private const val STEADY_RANGE = 0.8
    private const val STEADY_GAP_MS = 250L
    private const val PARTICIPATION_BASE = 0.5f
    private const val NOTE_SCORE_MARGIN_MS = 100L

    fun thresholdFor(sensitivity: Int): Int =
        (MAX_THRESHOLD - sensitivity.coerceIn(0, 100) * SENSITIVITY_STEP).coerceAtLeast(MIN_THRESHOLD)

    fun baseGate(sensitivity: Int): Int = (thresholdFor(sensitivity) * 2 / 5).coerceAtLeast(MIN_GATE)

    fun sensitivityForGate(gate: Int): Int {
        val threshold = gate * 5 / 2.0
        return ((MAX_THRESHOLD - threshold) / SENSITIVITY_STEP).roundToInt().coerceIn(0, 100)
    }

    fun gateFor(baseGate: Int, floor: Int): Int = maxOf(baseGate, minOf((floor * GATE_RATIO).toInt(), MAX_GATE))

    fun hasTimedText(lines: List<LyricLine>): Boolean = lines.any { it.text.isNotBlank() }

    fun isInstrumental(lines: List<LyricLine>, positionMs: Long, melody: ReferenceMelody? = null): Boolean {
        if (melody == null || melody.isEmpty) return false
        return !insideMelodySpan(melody, positionMs)
    }

    private fun insideLyricLine(lines: List<LyricLine>, positionMs: Long): Boolean {
        val index = LrcParser.indexAt(lines, positionMs)
        if (index < 0) return false
        val line = lines[index]
        return line.text.isNotBlank() && positionMs - line.timeMs <= MAX_LINE_MS
    }

    private fun insideMelodySpan(melody: ReferenceMelody, positionMs: Long): Boolean =
        melody.overlapping(positionMs - REGION_BEFORE_MS, positionMs + REGION_AFTER_MS).isNotEmpty()

    fun creditAt(melody: ReferenceMelody, timeMs: Long, sungMidi: Double, semitones: Int): Float? {
        val notes = melody.overlapping(timeMs - WINDOW_BEFORE_MS, timeMs + WINDOW_AFTER_MS)
        if (notes.isEmpty()) return null
        val expectedNow = melody.noteAt(timeMs - TYPICAL_LAG_MS)
        var best = 0f
        for (note in notes) {
            val weight = if (note == expectedNow) 1f else NEIGHBOUR_WEIGHT
            best = maxOf(best, PitchCredit.of(sungMidi, note.midi, semitones) * weight)
        }
        return best
    }

    private class Frame(val timeMs: Long, val active: Boolean, val midi: Double?, val credit: Float?, val expected: Boolean, val amplitude: Int, val pitchClarity: Float)

    fun calculate(
        samples: List<VoiceSample>,
        lines: List<LyricLine>,
        threshold: Int,
        melody: ReferenceMelody? = null,
        semitones: Int = 0,
        adherence: Float? = null
    ): ScoreResult? {
        val frames = ArrayList<Frame>()
        val byLyrics = hasTimedText(lines)
        for (sample in samples) {
            val inside = if (melody != null) {
                insideMelodySpan(melody, sample.timeMs)
            } else {
                byLyrics && insideLyricLine(lines, sample.timeMs)
            }
            if (!inside) continue
            val active = sample.amplitude >= gateFor(threshold, sample.floor)
            val midi = if (active && sample.pitchHz > 0f) NoteMath.hzToMidi(sample.pitchHz.toDouble()) else null
            val expected = melody != null &&
                melody.overlapping(sample.timeMs - WINDOW_BEFORE_MS, sample.timeMs + WINDOW_AFTER_MS).isNotEmpty()
            val credit = if (melody != null && midi != null) creditAt(melody, sample.timeMs, midi, semitones) else null
            frames.add(Frame(sample.timeMs, active, midi, credit, expected, sample.amplitude, sample.pitchClarity))
        }
        if (frames.size < MIN_FRAMES) return null

        val share = frames.count { it.active }.toFloat() / frames.size
        val adherenceFactor = if (adherence == null) 1f else ADHERENCE_FLOOR + (1f - ADHERENCE_FLOOR) * adherence
        val analyzedMs = frames.size * FRAME_MS
        val expectedFrames = frames.count { it.expected }

        if (melody != null && expectedFrames >= MIN_FRAMES) {
            return melodyResult(melody, frames, share, adherenceFactor, analyzedMs, semitones)
        }
        return participationResult(frames, share, adherenceFactor, analyzedMs)
    }

    private fun melodyResult(
        melody: ReferenceMelody,
        frames: List<Frame>,
        share: Float,
        adherenceFactor: Float,
        analyzedMs: Long,
        semitones: Int
    ): ScoreResult {
        val activeInNotes = frames.count { it.expected && it.active }
        val voicedInNotes = frames.count { it.expected && it.credit != null }
        val creditSum = frames.filter { it.expected }.sumOf { (it.credit ?: 0f).toDouble() }.toFloat()
        val plainAccuracy = if (voicedInNotes >= MIN_VOICED_FRAMES) creditSum / voicedInNotes else 0f
        val alignment = align(melody, frames, semitones)
        val aligned = alignment?.accuracy
        val useAligned = aligned != null && voicedInNotes >= MIN_VOICED_FRAMES && aligned - plainAccuracy >= MIN_ALIGNMENT_GAIN
        val accuracy = if (useAligned) maxOf(plainAccuracy, aligned!! * ALIGNED_WEIGHT) else plainAccuracy
        val coverage = if (activeInNotes > 0) minOf(1f, voicedInNotes.toFloat() / activeInNotes / VOICED_TARGET) else 0f
        val pitchTerm = accuracy * coverage
        val rhythm = rhythmAccuracy(melody, frames)
        val rhythmTerm = rhythm ?: pitchTerm
        val quality = PITCH_FLOOR + (1f - PITCH_FLOOR) * (PITCH_WEIGHT * pitchTerm + RHYTHM_WEIGHT * rhythmTerm)
        val score = (share * quality * adherenceFactor * 100).roundToInt().coerceIn(0, 100)
        val noteScores = noteScores(melody, frames, semitones)
        val clarityFrames = frames.filter { it.expected && it.midi != null }
        val confidence = clarityFrames.takeIf { it.isNotEmpty() }?.map { it.pitchClarity.coerceIn(0f, 1f) }?.average()?.toFloat()
        return ScoreResult(
            score = score,
            stars = starsFor(score),
            activeShare = share,
            analyzedMs = analyzedMs,
            pitchAccuracy = accuracy,
            voicedFrames = voicedInNotes,
            rhythmAccuracy = rhythm,
            toneSteadiness = null,
            mode = ScoreMode.MELODY,
            pitchCoverage = coverage,
            timingShiftMs = alignment?.let { it.shiftFrames * FRAME_MS },
            alignedPitchAccuracy = aligned,
            pitchConfidence = confidence,
            noteScores = noteScores
        )
    }

    private fun noteScores(melody: ReferenceMelody, frames: List<Frame>, semitones: Int): List<NoteScore> {
        if (melody.isEmpty) return emptyList()
        val onsets = singerOnsets(frames)
        val used = BooleanArray(onsets.size)
        return melody.notes.map { note ->
            val noteFrames = frames.filter {
                it.timeMs >= note.startMs - NOTE_SCORE_MARGIN_MS &&
                    it.timeMs <= note.endMs + NOTE_SCORE_MARGIN_MS && it.midi != null
            }
            val target = note.midi + semitones
            val accuracy = noteFrames.takeIf { it.isNotEmpty() }?.map {
                PitchCredit.of(it.midi!!, note.midi, semitones)
            }?.average()?.toFloat()
            val cents = noteFrames.takeIf { it.isNotEmpty() }?.map {
                ((it.midi!! - target) * 100.0).roundToInt()
            }?.average()?.roundToInt()
            val expectedOnset = note.startMs + RHYTHM_REACTION_MS
            var nearestIndex = -1
            var nearestError = Long.MAX_VALUE
            for (index in onsets.indices) {
                if (used[index]) continue
                val candidate = onsets[index]
                if (candidate < note.startMs - ONSET_SEARCH_BEFORE_MS) continue
                if (candidate > note.startMs + ONSET_SEARCH_AFTER_MS) break
                val error = abs(candidate - expectedOnset)
                if (error < nearestError) {
                    nearestError = error
                    nearestIndex = index
                }
            }
            val timingError = if (nearestIndex >= 0) {
                used[nearestIndex] = true
                onsets[nearestIndex] - expectedOnset
            } else null
            NoteScore(
                referenceMidi = note.midi,
                startMs = note.startMs,
                endMs = note.endMs,
                accuracy = accuracy,
                averageCents = cents,
                timingErrorMs = timingError,
                detectedFrames = noteFrames.size
            )
        }
    }

    private fun align(melody: ReferenceMelody, frames: List<Frame>, semitones: Int): PitchAlignment.Result? {
        val reference = IntArray(frames.size) { index ->
            val note = melody.noteAt(frames[index].timeMs - TYPICAL_LAG_MS)
            if (note == null) PitchAlignment.NO_NOTE else note.midi
        }
        val sung = DoubleArray(frames.size) { index -> frames[index].midi ?: Double.NaN }
        return PitchAlignment.align(reference, sung, semitones)
    }

    private fun rhythmAccuracy(melody: ReferenceMelody, frames: List<Frame>): Float? {
        val coverage = coverageAccuracy(melody, frames) ?: return null
        val timing = onsetAccuracy(melody, frames) ?: return coverage
        return TIMING_SHARE * timing + (1f - TIMING_SHARE) * coverage
    }

    private fun coverageAccuracy(melody: ReferenceMelody, frames: List<Frame>): Float? {
        if (frames.isEmpty()) return null
        var total = 0f
        var counted = 0
        var from = 0
        for (note in melody.notes) {
            if (note.durationMs < MIN_NOTE_FOR_RHYTHM_MS) continue
            val windowStart = note.startMs + RHYTHM_REACTION_MS
            val windowEnd = note.endMs + RHYTHM_REACTION_MS
            while (from < frames.size && frames[from].timeMs < windowStart) from++
            var inside = 0
            var voiced = 0
            var index = from
            while (index < frames.size && frames[index].timeMs <= windowEnd) {
                inside++
                if (frames[index].midi != null) voiced++
                index++
            }
            if (inside == 0) continue
            total += minOf(1f, voiced.toFloat() / inside / RHYTHM_FULL_COVERAGE)
            counted++
        }
        return if (counted >= MIN_RHYTHM_NOTES) total / counted else null
    }

    private fun singerOnsets(frames: List<Frame>): List<Long> {
        val onsets = ArrayList<Long>()
        var previous: Frame? = null
        for (frame in frames) {
            val midi = frame.midi
            if (midi != null) {
                val before = previous
                val beforeMidi = before?.midi
                val rising = before != null && before.amplitude > 0 && frame.amplitude >= RISE_RATIO * before.amplitude
                val starts = before == null ||
                    rising ||
                    beforeMidi == null ||
                    frame.timeMs - before.timeMs > STEADY_GAP_MS ||
                    abs(midi - beforeMidi) >= ONSET_JUMP
                if (starts) onsets.add(frame.timeMs)
            }
            previous = frame
        }
        return onsets
    }

    private fun onsetAccuracy(melody: ReferenceMelody, frames: List<Frame>): Float? {
        if (frames.isEmpty()) return null
        val onsets = singerOnsets(frames)
        val used = BooleanArray(onsets.size)
        var total = 0f
        var counted = 0
        var previousNote: MelodyNote? = null
        for (note in melody.notes) {
            val before = previousNote
            previousNote = note
            if (note.durationMs < MIN_NOTE_FOR_RHYTHM_MS) continue
            if (before != null && note.startMs - before.endMs <= ADJACENT_GAP_MS && before.midi == note.midi) continue
            val hasFrames = frames.any { it.timeMs >= note.startMs && it.timeMs <= note.startMs + RHYTHM_REACTION_MS * 3 }
            if (!hasFrames) continue
            val target = note.startMs + RHYTHM_REACTION_MS
            var bestError = Long.MAX_VALUE
            var bestIndex = -1
            for (index in onsets.indices) {
                val onset = onsets[index]
                if (onset < note.startMs - ONSET_SEARCH_BEFORE_MS) continue
                if (onset > note.startMs + ONSET_SEARCH_AFTER_MS) break
                if (used[index]) continue
                val error = abs(onset - target)
                if (error < bestError) {
                    bestError = error
                    bestIndex = index
                }
            }
            if (bestIndex >= 0) used[bestIndex] = true
            total += when {
                bestIndex < 0 -> 0f
                bestError <= ONSET_FULL_ERROR_MS -> 1f
                bestError >= ONSET_ZERO_ERROR_MS -> 0f
                else -> 1f - (bestError - ONSET_FULL_ERROR_MS).toFloat() / (ONSET_ZERO_ERROR_MS - ONSET_FULL_ERROR_MS)
            }
            counted++
        }
        return if (counted >= MIN_RHYTHM_NOTES) total / counted else null
    }

    private fun participationResult(
        frames: List<Frame>,
        share: Float,
        adherenceFactor: Float,
        analyzedMs: Long
    ): ScoreResult {
        val voiced = frames.count { it.midi != null }
        val steadiness = if (voiced >= MIN_VOICED_FRAMES) steadyFrames(frames).toFloat() / voiced else null
        val quality = if (steadiness == null) PARTICIPATION_BASE else PARTICIPATION_BASE + (1f - PARTICIPATION_BASE) * steadiness
        val raw = (share * quality * adherenceFactor * 100).roundToInt()
        val score = raw.coerceIn(0, PARTICIPATION_CAP)
        return ScoreResult(
            score = score,
            stars = starsFor(score),
            activeShare = share,
            analyzedMs = analyzedMs,
            pitchAccuracy = null,
            voicedFrames = voiced,
            rhythmAccuracy = null,
            toneSteadiness = steadiness,
            mode = ScoreMode.PARTICIPATION,
            pitchConfidence = frames.filter { it.midi != null }.takeIf { it.isNotEmpty() }
                ?.map { it.pitchClarity.coerceIn(0f, 1f) }?.average()?.toFloat()
        )
    }

    private fun steadyFrames(frames: List<Frame>): Int {
        var steady = 0
        var runLength = 0
        var runSum = 0.0
        var lastTime = Long.MIN_VALUE
        for (frame in frames) {
            val midi = frame.midi
            if (midi == null) {
                steady += closeRun(runLength)
                runLength = 0
                runSum = 0.0
                continue
            }
            val continues = runLength > 0 &&
                frame.timeMs - lastTime <= STEADY_GAP_MS &&
                abs(midi - runSum / runLength) <= STEADY_RANGE
            if (!continues) {
                steady += closeRun(runLength)
                runLength = 0
                runSum = 0.0
            }
            runLength++
            runSum += midi
            lastTime = frame.timeMs
        }
        return steady + closeRun(runLength)
    }

    private fun closeRun(length: Int): Int = if (length >= STEADY_RUN_FRAMES) length else 0

    fun starsFor(score: Int): Int = when {
        score >= 90 -> 5
        score >= 75 -> 4
        score >= 55 -> 3
        score >= 35 -> 2
        score >= 15 -> 1
        else -> 0
    }
}
