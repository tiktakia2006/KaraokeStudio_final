package com.example.karaokestudio.audio

import com.example.karaokestudio.domain.melody.MelodyNote
import com.example.karaokestudio.domain.melody.ReferenceMelody

object DemoMelody {

    private const val REST = -1
    private const val ARTICULATION = 0.9
    private const val LOW_OFFSET = 5

    private class Step(val beats: Double, val tone: Int)

    private val PATTERNS: Array<Array<Step>> = arrayOf(
        arrayOf(Step(1.0, 0), Step(1.0, 1), Step(1.0, 2), Step(1.0, 1)),
        arrayOf(Step(1.5, 1), Step(0.5, 2), Step(1.0, 1), Step(1.0, 0)),
        arrayOf(Step(1.0, 2), Step(1.0, 1), Step(2.0, 0)),
        arrayOf(Step(2.0, 0), Step(1.0, 1), Step(1.0, REST))
    )

    fun forPreset(preset: DemoPreset): ReferenceMelody {
        ClassicSongs.melodyFor(preset.slug)?.let { return it }
        val beatMs = 60_000.0 / preset.bpm
        val barMs = beatMs * 4
        val bars = (preset.seconds * 1000.0 / barMs).toInt()
        val low = preset.rootMidi + LOW_OFFSET
        val notes = ArrayList<MelodyNote>()
        for (bar in 0 until bars) {
            val chord = DemoAudioGenerator.chordAt(preset, (bar * barMs).toLong() + 1)
            var cursor = bar * barMs
            for (step in PATTERNS[bar % PATTERNS.size]) {
                val length = step.beats * beatMs
                if (step.tone != REST) {
                    val pitchClass = Math.floorMod(preset.rootMidi + chord[step.tone], 12)
                    val midi = low + Math.floorMod(pitchClass - low, 12)
                    val start = Math.round(cursor)
                    val end = Math.round(cursor + length * ARTICULATION)
                    notes.add(MelodyNote(start, end, midi))
                }
                cursor += length
            }
        }
        return ReferenceMelody(notes)
    }

    fun forSlug(slug: String): ReferenceMelody? = DemoAudioGenerator.presetFor(slug)?.let { forPreset(it) }
}
