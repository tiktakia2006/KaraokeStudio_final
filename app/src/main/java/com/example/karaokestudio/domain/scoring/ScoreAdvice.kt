package com.example.karaokestudio.domain.scoring

enum class Advice {
    WRONG_MELODY,
    LOW_COVERAGE,
    CLOSE_TO_MELODY,
    TIMING,
    TOO_QUIET,
    FEW_SYLLABLES,
    WRONG_WORDS,
    UNSTEADY_PITCH,
    CONSISTENTLY_LATE,
    CONSISTENTLY_EARLY,
    EXCELLENT
}

object ScoreAdvice {

    const val MAX_TIPS = 2

    fun tips(
        pitch: Float?,
        rhythm: Float?,
        steadiness: Float?,
        voice: Float?,
        syllables: Float?,
        words: Float?,
        coverage: Float? = null,
        timingShiftMs: Long? = null
    ): List<Advice> {
        val result = ArrayList<Advice>()
        val sang = voice == null || voice >= SANG_SHARE
        if (voice != null && voice < QUIET_SHARE) result.add(Advice.TOO_QUIET)
        if (pitch != null && sang) {
            if (coverage != null && coverage < LOW_COVERAGE_SHARE) result.add(Advice.LOW_COVERAGE)
            else if (pitch < WRONG_PITCH) result.add(Advice.WRONG_MELODY)
            else if (pitch < CLOSE_PITCH) result.add(Advice.CLOSE_TO_MELODY)
        }
        if (words != null && words < WRONG_WORDS && sang) result.add(Advice.WRONG_WORDS)
        else if (syllables != null && syllables < FEW_SYLLABLES && sang) result.add(Advice.FEW_SYLLABLES)
        if (steadiness != null && steadiness < UNSTEADY && sang) result.add(Advice.UNSTEADY_PITCH)
        if (timingShiftMs != null && sang) {
            if (timingShiftMs >= SHIFT_ADVICE_MS) result.add(Advice.CONSISTENTLY_LATE)
            else if (timingShiftMs <= -SHIFT_ADVICE_MS) result.add(Advice.CONSISTENTLY_EARLY)
        }
        if (rhythm != null && rhythm < WRONG_RHYTHM && (pitch == null || pitch >= CLOSE_PITCH)) result.add(Advice.TIMING)
        if (result.isEmpty() && pitch != null && pitch >= GREAT_PITCH && (rhythm == null || rhythm >= GREAT_RHYTHM)) {
            result.add(Advice.EXCELLENT)
        }
        return result.take(MAX_TIPS)
    }

    private const val SANG_SHARE = 0.4f
    private const val QUIET_SHARE = 0.4f
    private const val LOW_COVERAGE_SHARE = 0.5f
    private const val WRONG_PITCH = 0.25f
    private const val CLOSE_PITCH = 0.6f
    private const val WRONG_WORDS = 0.4f
    private const val FEW_SYLLABLES = 0.5f
    private const val UNSTEADY = 0.3f
    private const val WRONG_RHYTHM = 0.5f
    private const val SHIFT_ADVICE_MS = 300L
    private const val GREAT_PITCH = 0.85f
    private const val GREAT_RHYTHM = 0.8f
}
