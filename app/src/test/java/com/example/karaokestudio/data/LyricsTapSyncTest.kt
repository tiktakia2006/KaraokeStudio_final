package com.example.karaokestudio.data

import com.example.karaokestudio.domain.lyrics.LrcFormatter
import com.example.karaokestudio.domain.lyrics.LrcParser
import com.example.karaokestudio.domain.lyrics.LyricsTapSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTapSyncTest {

    private val texts = listOf("перший рядок", "другий рядок", "третій рядок")

    @Test
    fun stampsUseMinutesSecondsAndCentiseconds() {
        assertEquals("[00:00.00]", LrcFormatter.stamp(0))
        assertEquals("[00:04.50]", LrcFormatter.stamp(4_500))
        assertEquals("[01:05.07]", LrcFormatter.stamp(65_070))
        assertEquals("[00:00.00]", LrcFormatter.stamp(-100))
    }

    @Test
    fun plainLinesDropTimestampsTagsAndBlankLines() {
        val source = "[ar:Автор]\n[00:00.00]\n[00:04.00]Перший\n[00:08.00][00:20.00]Другий\n\nТретій"
        assertEquals(listOf("Перший", "Другий", "Третій"), LyricsTapSync.plainLines(source))
        assertTrue(LyricsTapSync.plainLines("   \n[00:01.00]").isEmpty())
    }

    @Test
    fun everyTapBecomesTheStartOfItsLineMinusTheReactionDelay() {
        val taps = listOf(5_000L, 10_000L, 15_000L)
        val parsed = LrcParser.parse(LyricsTapSync.build(texts, taps, 30_000), 30_000)
        val lines = parsed.filter { it.text.isNotEmpty() }
        assertEquals(texts, lines.map { it.text })
        assertEquals(taps.map { it - LyricsTapSync.REACTION_MS }, lines.map { it.timeMs })
        assertEquals("", parsed.first().text)
        assertEquals("", parsed.last().text)
    }

    @Test
    fun linesWithoutATapShareTheRemainingTimeEvenly() {
        val parsed = LrcParser.parse(LyricsTapSync.build(texts, listOf(5_000L), 30_000), 30_000).filter { it.text.isNotEmpty() }
        assertEquals(3, parsed.size)
        assertTrue(parsed[1].timeMs > parsed[0].timeMs + 1_000)
        assertTrue(parsed[2].timeMs > parsed[1].timeMs + 1_000)
        assertTrue(parsed[2].timeMs < 30_000)
    }

    @Test
    fun noTapsAtAllSpreadsTheLinesAcrossTheSong() {
        val parsed = LrcParser.parse(LyricsTapSync.build(texts, emptyList(), 30_000), 30_000).filter { it.text.isNotEmpty() }
        assertEquals(0L, parsed.first().timeMs)
        assertTrue(parsed.last().timeMs in 15_000..28_000)
    }

    @Test
    fun hastyTapsStillKeepTheLinesInOrder() {
        val parsed = LrcParser.parse(LyricsTapSync.build(texts, listOf(3_000L, 3_010L, 3_020L), 30_000), 30_000).filter { it.text.isNotEmpty() }
        val times = parsed.map { it.timeMs }
        assertEquals(times.sorted(), times)
        assertEquals(3, times.toSet().size)
    }

    @Test
    fun aTapBeforeTheReactionDelayStartsTheLineAtZero() {
        val parsed = LrcParser.parse(LyricsTapSync.build(texts, listOf(50L, 4_000L, 8_000L), 30_000), 30_000).filter { it.text.isNotEmpty() }
        assertEquals(0L, parsed.first().timeMs)
    }

    @Test
    fun emptyTextGivesEmptyLyrics() {
        assertEquals("", LyricsTapSync.build(emptyList(), listOf(1_000L), 30_000))
    }

    @Test
    fun reviewMarksOnlyUntappedLinesAsEstimated() {
        val review = LyricsTapSync.review(texts, listOf(5_000L), 30_000)
        assertEquals(listOf(false, true, true), review.map { it.estimated })
        assertEquals(texts, review.map { it.text })
    }

    @Test
    fun nudgingALineMovesItAndMakesItExact() {
        val review = LyricsTapSync.review(texts, listOf(5_000L), 30_000)
        val moved = LyricsTapSync.nudge(review, 1, LyricsTapSync.NUDGE_MS, 30_000)
        assertEquals(review[1].timeMs + LyricsTapSync.NUDGE_MS, moved[1].timeMs)
        assertEquals(false, moved[1].estimated)
        assertEquals(review[0], moved[0])
        assertEquals(review, LyricsTapSync.nudge(review, 9, 100, 30_000))
    }

    @Test
    fun nudgingNeverLeavesTheSongTimeline() {
        val review = LyricsTapSync.review(texts, listOf(500L, 1_000L, 1_500L), 10_000)
        assertEquals(0L, LyricsTapSync.nudge(review, 0, -50_000, 10_000)[0].timeMs)
        assertTrue(LyricsTapSync.nudge(review, 2, 90_000, 10_000)[2].timeMs < 10_000)
    }

    @Test
    fun aSingleLineCanBeRetimedWithoutChangingItsNeighbours() {
        val review = LyricsTapSync.review(texts, listOf(5_000L, 10_000L, 15_000L), 30_000)
        val updated = LyricsTapSync.setLineTime(review, 1, 11_000L, 30_000)
        assertEquals(4_880L, updated[0].timeMs)
        assertEquals(11_000L, updated[1].timeMs)
        assertEquals(14_880L, updated[2].timeMs)
        assertTrue(!updated[1].estimated)
        assertEquals(review, LyricsTapSync.setLineTime(review, 10, 4_000L, 30_000))
    }

    @Test
    fun retimingClampsBetweenAdjacentLines() {
        val review = LyricsTapSync.review(texts, listOf(5_000L, 10_000L, 15_000L), 30_000)
        val tooEarly = LyricsTapSync.setLineTime(review, 1, 0L, 30_000)
        val tooLate = LyricsTapSync.setLineTime(review, 1, 30_000L, 30_000)
        assertEquals(review[0].timeMs + LyricsTapSync.MIN_GAP_MS, tooEarly[1].timeMs)
        assertEquals(review[2].timeMs - LyricsTapSync.MIN_GAP_MS, tooLate[1].timeMs)
    }

    @Test
    fun aLineCanBeMarkedForRetiming() {
        val review = LyricsTapSync.review(texts, listOf(5_000L, 10_000L, 15_000L), 30_000)
        val marked = LyricsTapSync.markForRetiming(review, 1)
        assertTrue(marked[1].estimated)
        assertEquals(review[0], marked[0])
    }

    @Test
    fun nudgingCannotMoveALinePastItsNeighbour() {
        val review = LyricsTapSync.review(texts, listOf(5_000L, 10_000L, 15_000L), 30_000)
        val moved = LyricsTapSync.nudge(review, 0, 20_000, 30_000)
        assertEquals(review[1].timeMs - LyricsTapSync.MIN_GAP_MS, moved[0].timeMs)
        assertEquals(texts, moved.map { it.text })
        assertEquals(moved.map { it.timeMs }.sorted(), moved.map { it.timeMs })
    }

    @Test
    fun extremeTapAndNudgeValuesSaturateInsteadOfWrapping() {
        val review = LyricsTapSync.review(texts, listOf(Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE), Long.MAX_VALUE, Long.MIN_VALUE)
        assertTrue(review.zipWithNext().all { (a, b) -> b.timeMs >= a.timeMs })
        val nudged = LyricsTapSync.nudge(review, 0, Long.MAX_VALUE, Long.MAX_VALUE)
        assertTrue(nudged.first().timeMs >= 0L)
        val lrc = LyricsTapSync.toLrc(review, Long.MAX_VALUE)
        assertTrue(lrc.isNotBlank())
    }

    @Test
    fun theReactionCompensationIsAdjustable() {
        val slow = LyricsTapSync.review(texts, listOf(5_000L, 10_000L, 15_000L), 30_000, 240)
        val none = LyricsTapSync.review(texts, listOf(5_000L, 10_000L, 15_000L), 30_000, 0)
        assertEquals(listOf(4_760L, 9_760L, 14_760L), slow.map { it.timeMs })
        assertEquals(listOf(5_000L, 10_000L, 15_000L), none.map { it.timeMs })
        assertTrue(LyricsTapSync.REACTION_CHOICES.contains(LyricsTapSync.REACTION_MS.toInt()))
    }
}
