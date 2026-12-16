package com.example.karaokestudio.data

import com.example.karaokestudio.domain.lyrics.LyricLine
import com.example.karaokestudio.domain.melody.MelodyNote
import com.example.karaokestudio.domain.melody.ReferenceMelody
import com.example.karaokestudio.domain.scoring.PitchAlignment
import com.example.karaokestudio.domain.scoring.PitchCredit
import com.example.karaokestudio.domain.scoring.ScoreCalculator
import com.example.karaokestudio.domain.scoring.ScoreMode
import com.example.karaokestudio.domain.scoring.VoiceSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

class MelodyScoringTest {

    private val lines = listOf(LyricLine(0, ""), LyricLine(1_000, "рядок один"), LyricLine(9_000, ""))
    private val pitches = intArrayOf(57, 60, 64, 60, 57, 62, 65, 62)
    private val melody = ReferenceMelody(pitches.mapIndexed { i, midi -> MelodyNote(1_000L + i * 1_000L, 1_900L + i * 1_000L, midi) })
    private val gate = ScoreCalculator.baseGate(50)

    private fun hz(midi: Double): Float = (440.0 * 2.0.pow((midi - 69.0) / 12.0)).toFloat()

    private fun sing(
        offset: Double = 0.0,
        amplitude: Int = 3_000,
        pitched: Boolean = true,
        lagMs: Long = 0,
        silentOnRests: Boolean = true
    ): List<VoiceSample> = (1_000L until 9_000L step 100).map { t ->
        val note = melody.noteAt(t - lagMs)
        when {
            note == null && silentOnRests -> VoiceSample(t, 0, 0f)
            note == null -> VoiceSample(t, amplitude, 0f)
            pitched -> VoiceSample(t, amplitude, hz(note.midi + offset))
            else -> VoiceSample(t, amplitude, 0f)
        }
    }

    private fun score(samples: List<VoiceSample>, semitones: Int = 0, customMelody: ReferenceMelody? = melody) =
        ScoreCalculator.calculate(samples, lines, gate, customMelody, semitones)!!

    @Test
    fun singingTheRightNotesScoresHighInMelodyMode() {
        val result = score(sing())
        assertEquals(ScoreMode.MELODY, result.mode)
        assertTrue(result.score >= 85)
        assertTrue(result.pitchAccuracy!! > 0.9f)
        assertTrue(result.rhythmAccuracy!! > 0.85f)
    }

    @Test
    fun singingWrongNotesScoresLow() {
        val result = score(sing(offset = 3.0))
        assertTrue(result.pitchAccuracy!! < 0.1f)
        assertTrue(result.score <= 35)
    }

    @Test
    fun halfSemitoneDriftStillCountsAsInTune() {
        val result = score(sing(offset = 0.4))
        assertTrue(result.pitchAccuracy!! > 0.9f)
    }

    @Test
    fun octaveLowerIsAcceptedButScoresBelowTheExactOctave() {
        val exact = score(sing())
        val lower = score(sing(offset = -12.0))
        assertTrue(lower.pitchAccuracy!! in 0.7f..0.88f)
        assertTrue(lower.pitchAccuracy!! < exact.pitchAccuracy!!)
        assertTrue(lower.score < exact.score)
        assertTrue(lower.score > 60)
    }

    @Test
    fun twoOctavesAwayEarnsNothing() {
        assertEquals(0f, PitchCredit.of(57.0 - 24.0, 57, 0), 0f)
        assertEquals(0f, PitchCredit.of(57.0 + 24.0, 57, 0), 0f)
    }

    @Test
    fun loudNoiseWithoutAPitchScoresLow() {
        val result = score(sing(pitched = false, silentOnRests = false, amplitude = 6_000))
        assertEquals(0f, result.pitchAccuracy!!, 0f)
        assertTrue(result.score <= 20)
    }

    @Test
    fun silenceScoresZero() {
        val result = score(sing(amplitude = 0))
        assertEquals(0, result.score)
    }

    @Test
    fun transpositionMovesTheExpectedNotes() {
        val shifted = score(sing(offset = 2.0), semitones = 2)
        val unshifted = score(sing(offset = 2.0), semitones = 0)
        assertTrue(shifted.pitchAccuracy!! > 0.9f)
        assertTrue(unshifted.pitchAccuracy!! < 0.2f)
    }

    @Test
    fun playingTheRightNotesAtTheWrongTimeHurtsRhythm() {
        val sparse = ReferenceMelody(pitches.mapIndexed { i, midi -> MelodyNote(1_000L + i * 1_000L, 1_500L + i * 1_000L, midi) })
        val onTime = ScoreCalculator.calculate(
            (1_000L until 9_000L step 100).map { t -> sparse.noteAt(t)?.let { VoiceSample(t, 3_000, hz(it.midi.toDouble())) } ?: VoiceSample(t, 0, 0f) },
            lines, gate, sparse
        )!!
        val late = ScoreCalculator.calculate(
            (1_000L until 9_000L step 100).map { t -> sparse.noteAt(t - 600)?.let { VoiceSample(t, 3_000, hz(it.midi.toDouble())) } ?: VoiceSample(t, 0, 0f) },
            lines, gate, sparse
        )!!
        assertTrue(onTime.rhythmAccuracy!! > late.rhythmAccuracy!! + 0.3f)
        assertTrue(onTime.score > late.score)
    }

    @Test
    fun theNoteThatAlreadyChangedCountsLessThanTheOneThatShouldBeSungNow() {
        val two = ReferenceMelody(listOf(MelodyNote(0, 1_000, 57), MelodyNote(1_000, 2_000, 64)))
        assertEquals(1f, ScoreCalculator.creditAt(two, 1_100, 57.0, 0)!!, 0.001f)
        assertEquals(0.7f, ScoreCalculator.creditAt(two, 1_100, 64.0, 0)!!, 0.001f)
        assertEquals(1f, ScoreCalculator.creditAt(two, 1_300, 64.0, 0)!!, 0.001f)
        assertNull(ScoreCalculator.creditAt(two, 5_000, 64.0, 0))
    }

    @Test
    fun singingEarlyOrLateByAFewTenthsOfASecondIsStillOnBeat() {
        val sparse = ReferenceMelody(pitches.mapIndexed { i, midi -> MelodyNote(1_000L + i * 1_000L, 1_700L + i * 1_000L, midi) })
        fun take(lag: Long) = ScoreCalculator.calculate(
            (1_000L until 9_000L step 100).map { t -> sparse.noteAt(t - lag)?.let { VoiceSample(t, 3_000, hz(it.midi.toDouble())) } ?: VoiceSample(t, 0, 0f) },
            lines, gate, sparse
        )!!
        val values = listOf(0L, 200L, 500L).map { take(it).rhythmAccuracy!! }
        assertTrue(values.toString(), values[0] > 0.85f)
        assertTrue(values.toString(), values[1] > 0.8f)
        assertTrue(values.toString(), values[2] < values[0] - 0.2f)
    }

    @Test
    fun holdingOneNoteThroughAChangingMelodyLosesRhythmAndPitch() {
        val held = (1_000L until 9_000L step 100).map { VoiceSample(it, 3_000, hz(60.0)) }
        val result = ScoreCalculator.calculate(held, lines, gate, melody)!!
        val right = score(sing())
        assertTrue(result.rhythmAccuracy!! < right.rhythmAccuracy!! - 0.3f)
        assertTrue(result.score < right.score - 40)
    }

    @Test
    fun customSongWithoutMelodyIsScoredAsParticipationAndCapped() {
        val steady = ScoreCalculator.calculate(sing(), lines, gate, null)!!
        assertEquals(ScoreMode.PARTICIPATION, steady.mode)
        assertNull(steady.pitchAccuracy)
        assertTrue(steady.toneSteadiness!! > 0.9f)
        assertEquals(ScoreCalculator.PARTICIPATION_CAP, steady.score)
        assertTrue(steady.stars < 5)
    }

    @Test
    fun glidingSpeechScoresBelowSteadySinging() {
        val steady = ScoreCalculator.calculate(sing(), lines, gate, null)!!
        val speech = ScoreCalculator.calculate(
            (1_000L until 9_000L step 100).map { t -> VoiceSample(t, 3_000, hz(52.0 + (t / 100) % 7 * 1.6)) },
            lines, gate, null
        )!!
        assertTrue(speech.toneSteadiness!! < 0.3f)
        assertTrue(speech.score < steady.score - 20)
    }

    @Test
    fun loudUnpitchedSoundWithoutMelodyDoesNotReachTheTop() {
        val result = ScoreCalculator.calculate(sing(pitched = false, silentOnRests = false, amplitude = 6_000), lines, gate, null)!!
        assertNull(result.toneSteadiness)
        assertTrue(result.score <= 50)
    }

    @Test
    fun melodyThatDoesNotCoverTheLyricsFallsBackToParticipation() {
        val tiny = ReferenceMelody(listOf(MelodyNote(1_000, 1_500, 57)))
        val result = ScoreCalculator.calculate(sing(), lines, gate, tiny)!!
        assertEquals(ScoreMode.PARTICIPATION, result.mode)
    }

    @Test
    fun tooLittleMaterialGivesNoScore() {
        assertNull(ScoreCalculator.calculate(sing().take(5), lines, gate, melody))
        assertNotNull(ScoreCalculator.calculate(sing(), lines, gate, melody))
    }

    @Test
    fun recommendedGateMatchesTheGateUsedForScoring() {
        for (sensitivity in listOf(0, 25, 50, 75, 100)) {
            val back = ScoreCalculator.sensitivityForGate(ScoreCalculator.baseGate(sensitivity))
            assertTrue("$sensitivity -> $back", kotlin.math.abs(back - sensitivity) <= 1)
        }
    }

    @Test
    fun aMelodyIsEnoughToScoreWithoutAnyLyrics() {
        val withLyrics = score(sing())
        for (noText in listOf(emptyList(), listOf(LyricLine(0, "")), listOf(LyricLine(0, ""), LyricLine(9_000, " ")))) {
            val result = ScoreCalculator.calculate(sing(), noText, gate, melody)!!
            assertEquals(ScoreMode.MELODY, result.mode)
            assertTrue("${result.score} vs ${withLyrics.score}", abs(result.score - withLyrics.score) <= 10)
            assertTrue(result.pitchAccuracy!! > 0.9f)
        }
    }

    @Test
    fun withoutLyricsAndWithoutMelodyThereIsNothingToScore() {
        assertNull(ScoreCalculator.calculate(sing(), emptyList(), gate, null))
    }

    @Test
    fun onlyReferenceGapsCanBeUsedAsInstrumentalWindows() {
        assertFalse(ScoreCalculator.isInstrumental(emptyList(), 5_000))
        assertFalse(ScoreCalculator.isInstrumental(lines, 500))
        assertTrue(ScoreCalculator.isInstrumental(lines, 500, melody))
        assertFalse(ScoreCalculator.isInstrumental(lines, 3_000, melody))
    }

    @Test
    fun resultsKeepPerNoteScoresAndMicrophoneConfidence() {
        val data = sing().map { it.copy(pitchClarity = 0.82f) }
        val result = score(data)
        assertEquals(melody.notes.size, result.noteScores.size)
        assertTrue(result.noteScores.all { it.accuracy != null && it.accuracy!! > 0.9f })
        assertEquals(0.82f, result.pitchConfidence!!, 0.0001f)
    }

    @Test
    fun partialLyricsDoNotRemoveMidiScoringFrames() {
        val partial = listOf(LyricLine(1_000, "Only first line"))
        val withPartialLyrics = ScoreCalculator.calculate(sing(), partial, gate, melody)!!
        val withoutLyrics = ScoreCalculator.calculate(sing(), emptyList(), gate, melody)!!
        assertEquals(ScoreMode.MELODY, withPartialLyrics.mode)
        assertEquals(withoutLyrics.analyzedMs, withPartialLyrics.analyzedMs)
        assertTrue(kotlin.math.abs(withPartialLyrics.score - withoutLyrics.score) <= 1)
    }

    @Test
    fun melodyOnlyScoringIgnoresLongSilencesOutsideTheMelody() {
        val far = (20_000L until 30_000L step 100).map { VoiceSample(it, 0, 0f) }
        val result = ScoreCalculator.calculate(sing() + far, emptyList(), gate, melody)!!
        assertTrue(result.activeShare > 0.7f)
    }

    @Test
    fun pitchAccuracyAndCoverageAreReportedSeparately() {
        val unpitchedHalf = sing().mapIndexed { index, sample -> if (index % 2 == 0) sample.copy(pitchHz = 0f) else sample }
        val result = score(unpitchedHalf)
        assertTrue(result.pitchAccuracy!! > 0.85f)
        assertTrue(result.pitchCoverage!! < 0.75f)
    }

    @Test
    fun oneVoiceOnsetCannotBeCountedForSeveralQuickNotes() {
        val quick = ReferenceMelody((0 until 10).map { i -> MelodyNote(1_000L + i * 400L, 1_300L + i * 400L, if (i % 2 == 0) 60 else 64) })
        fun rhythm(follow: Boolean): Float {
            val samples = (1_000L until 5_000L step 100).map { t ->
                val note = quick.notes.lastOrNull { it.startMs <= t - 100 } ?: quick.notes.first()
                VoiceSample(t, 3_000, if (follow) hz(note.midi.toDouble()) else hz(62.0))
            }
            return ScoreCalculator.calculate(samples, lines, gate, quick)!!.rhythmAccuracy!!
        }
        assertTrue(rhythm(true) > rhythm(false) + 0.15f)
    }

    @Test
    fun aDipInLoudnessBetweenRepeatedSyllablesCountsAsAFreshStart() {
        val notes = ReferenceMelody((0 until 6).map { i -> MelodyNote(1_000L + i * 800L, 1_500L + i * 800L, if (i % 2 == 0) 60 else 62) })
        val samples = (1_000L until 6_000L step 100).map { t ->
            val note = notes.noteAt(t - 100)
            when {
                note == null -> VoiceSample(t, 0, 0f)
                else -> VoiceSample(t, 3_000, hz(note.midi.toDouble()))
            }
        }
        val result = ScoreCalculator.calculate(samples, lines, gate, notes)!!
        assertTrue(result.rhythmAccuracy!! > 0.8f)
    }

    @Test
    fun aSteadyHalfSecondLagIsForgivenByTheLimitedAlignment() {
        val plain = score(sing(lagMs = 120))
        val late = score(sing(lagMs = 600))
        assertTrue("late ${late.score} plain ${plain.score}", late.score >= plain.score - 25)
        assertTrue(late.timingShiftMs!! >= 300)
        assertTrue(late.alignedPitchAccuracy!! > 0.8f)
        assertTrue(abs(plain.timingShiftMs!!) <= 200)
    }

    @Test
    fun theAlignmentCannotRescueWrongNotes() {
        val wrong = score(sing(offset = 3.0))
        val wrongAndLate = score(sing(offset = 3.0, lagMs = 600))
        assertTrue(wrong.score <= 35)
        assertTrue(wrongAndLate.score <= 40)
    }

    @Test
    fun aSlowerTempoThanTheMelodyStillScoresWell() {
        val slow = (1_000L until 9_000L step 100).map { t ->
            val note = melody.noteAt(1_000L + (t - 1_000L) * 100 / 108)
            if (note == null) VoiceSample(t, 0, 0f) else VoiceSample(t, 3_000, hz(note.midi.toDouble()))
        }
        val result = ScoreCalculator.calculate(slow, lines, gate, melody)!!
        assertTrue("score ${result.score}", result.score >= 70)
    }

    @Test
    fun alignmentOfIdenticalContoursNeedsNoShift() {
        val reference = IntArray(60) { if (it % 20 < 15) 60 + (it / 20) * 2 else PitchAlignment.NO_NOTE }
        val sung = DoubleArray(60) { if (reference[it] == PitchAlignment.NO_NOTE) Double.NaN else reference[it].toDouble() }
        val result = PitchAlignment.align(reference, sung, 0)!!
        assertEquals(1f, result.accuracy, 0.001f)
        assertEquals(0, result.shiftFrames)
        assertEquals(0, result.warpedFrames)
    }

    @Test
    fun alignmentFindsASingleConstantShift() {
        val reference = IntArray(80) { if (it % 20 < 14) 55 + (it / 20) * 3 else PitchAlignment.NO_NOTE }
        val sung = DoubleArray(80) { index ->
            val source = index - 4
            if (source < 0 || reference[source] == PitchAlignment.NO_NOTE) Double.NaN else reference[source].toDouble()
        }
        val result = PitchAlignment.align(reference, sung, 0)!!
        assertEquals(4, result.shiftFrames)
        assertTrue(result.accuracy > 0.9f)
    }

    @Test
    fun alignmentReturnsNothingWithoutReferenceNotes() {
        assertNull(PitchAlignment.align(IntArray(10) { PitchAlignment.NO_NOTE }, DoubleArray(10) { 60.0 }, 0))
        assertNull(PitchAlignment.align(IntArray(0), DoubleArray(0), 0))
    }
}
