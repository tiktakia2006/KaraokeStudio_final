package com.example.karaokestudio

import com.example.karaokestudio.domain.lyrics.LrcParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {

    @Test
    fun parsesTimestampsAndText() {
        val lines = LrcParser.parse("[00:05.50]Привіт\n[00:10.00]Світе", 20_000)
        assertEquals(2, lines.size)
        assertEquals(5_500L, lines[0].timeMs)
        assertEquals("Привіт", lines[0].text)
        assertEquals(10_000L, lines[1].timeMs)
    }

    @Test
    fun sortsLinesByTime() {
        val lines = LrcParser.parse("[00:20.00]Другий\n[00:05.00]Перший", 30_000)
        assertEquals(listOf("Перший", "Другий"), lines.map { it.text })
    }

    @Test
    fun keepsEmptyTextAsInstrumentalGap() {
        val lines = LrcParser.parse("[00:00.00]\n[00:04.00]Рядок", 10_000)
        assertEquals(2, lines.size)
        assertEquals("", lines[0].text)
    }

    @Test
    fun spreadsPlainLinesEvenly() {
        val lines = LrcParser.parse("Один\nДва\nТри\nЧотири", 40_000)
        assertEquals(listOf(0L, 10_000L, 20_000L, 30_000L), lines.map { it.timeMs })
    }

    @Test
    fun emptyInputGivesEmptyList() {
        assertTrue(LrcParser.parse("", 10_000).isEmpty())
    }

    @Test
    fun progressGrowsInsideLineAndIsClamped() {
        val lines = LrcParser.parse("[00:10.00]А\n[00:20.00]Б", 30_000)
        assertEquals(0f, LrcParser.progressAt(lines, 0, 9_000), 0.001f)
        assertEquals(0.5f, LrcParser.progressAt(lines, 0, 14_250), 0.001f)
        assertEquals(1f, LrcParser.progressAt(lines, 0, 25_000), 0.001f)
        assertEquals(0f, LrcParser.progressAt(lines, 1, 20_000), 0.001f)
    }

    @Test
    fun indexAtFindsCurrentLine() {
        val lines = LrcParser.parse("[00:05.00]А\n[00:10.00]Б\n[00:15.00]В", 20_000)
        assertEquals(-1, LrcParser.indexAt(lines, 1_000))
        assertEquals(0, LrcParser.indexAt(lines, 5_000))
        assertEquals(1, LrcParser.indexAt(lines, 12_000))
        assertEquals(2, LrcParser.indexAt(lines, 99_000))
    }

    @Test
    fun oneLineWithSeveralTimestampsBecomesSeveralLines() {
        val parsed = LrcParser.parse("[00:08.00][00:20.50]Приспів\n[00:12.00]Куплет", 60_000)
        assertEquals(listOf(8_000L, 12_000L, 20_500L), parsed.map { it.timeMs })
        assertEquals(listOf("Приспів", "Куплет", "Приспів"), parsed.map { it.text })
    }

    @Test
    fun byteOrderMarkAndWindowsLineEndingsAreIgnored() {
        val parsed = LrcParser.parse("\uFEFF[00:01.00]Перший\r\n[00:02.00]Другий\r\n", 10_000)
        assertEquals(listOf("Перший", "Другий"), parsed.map { it.text })
        assertEquals(listOf(1_000L, 2_000L), parsed.map { it.timeMs })
    }

    @Test
    fun offsetTagMovesEveryLine() {
        val parsed = LrcParser.parse("[offset:500]\n[00:02.00]А\n[00:00.20]Б", 10_000)
        assertEquals(listOf(0L, 1_500L), parsed.map { it.timeMs })
        val later = LrcParser.parse("[offset:-500]\n[00:02.00]А", 10_000)
        assertEquals(2_500L, later.single().timeMs)
    }

    @Test
    fun metadataTagsAndSectionMarkersAreNotLyrics() {
        val parsed = LrcParser.parse("[ar:Автор]\n[ti:Назва]\n[Chorus]\n[00:01.00]Рядок", 10_000)
        assertEquals(listOf("Рядок"), parsed.map { it.text })
    }

    @Test
    fun untimedLinesInsideATimedFileAreSpreadBetweenTheirNeighbours() {
        val parsed = LrcParser.parse("[00:10.00]Один\nНезабутній рядок\nЩе один\n[00:40.00]Два", 60_000)
        assertEquals(listOf("Один", "Незабутній рядок", "Ще один", "Два"), parsed.map { it.text })
        assertEquals(listOf(10_000L, 20_000L, 30_000L, 40_000L), parsed.map { it.timeMs })
    }

    @Test
    fun untimedLinesAtTheEndGetTimeAfterTheLastTimedLine() {
        val parsed = LrcParser.parse("[00:10.00]Один\nДва\nТри", 60_000)
        assertEquals(3, parsed.size)
        assertTrue(parsed[1].timeMs > 10_000 && parsed[2].timeMs > parsed[1].timeMs)
    }

    @Test
    fun blankTimedLinesStayAsInstrumentalMarkers() {
        val parsed = LrcParser.parse("[00:00.00]\n[00:05.00]Рядок\n[00:20.00]", 30_000)
        assertEquals(listOf("", "Рядок", ""), parsed.map { it.text })
    }

    @Test
    fun longSongsWithHoursOfMinutesStillParse() {
        val parsed = LrcParser.parse("[120:30.25]Дуже пізно", 8_000_000)
        assertEquals(120L * 60_000 + 30_250, parsed.single().timeMs)
    }
    @Test
    fun invalidSecondFieldsAreIgnoredInsteadOfBecomingMinutes() {
        val parsed = LrcParser.parse("[00:75.00]Погана мітка\n[01:05.00]Коректна", 120_000)
        assertEquals(listOf("Коректна"), parsed.map { it.text })
        assertEquals(65_000L, parsed.single().timeMs)
    }

    @Test
    fun invalidTimestampDoesNotDiscardPendingPlainLines() {
        val parsed = LrcParser.parse("[00:10.00]Початок\nБез часу\n[00:99.00]Некоректна", 30_000)
        assertEquals(listOf("Початок", "Без часу"), parsed.map { it.text })
        assertTrue(parsed[1].timeMs >= parsed[0].timeMs)
    }

    @Test
    fun negativeDurationDoesNotCreateNegativePlainLineTimes() {
        val parsed = LrcParser.parse("Перший\nДругий", -10_000)
        assertEquals(listOf(0L, 0L), parsed.map { it.timeMs })
    }

    @Test
    fun progressForMissingLineIndexIsSafe() {
        val parsed = LrcParser.parse("[00:01.00]Рядок", 10_000)
        assertEquals(0f, LrcParser.progressAt(parsed, -1, 2_000), 0.001f)
        assertEquals(0f, LrcParser.progressAt(parsed, 1, 2_000), 0.001f)
        assertEquals(0f, LrcParser.progressAt(emptyList(), 0, 2_000), 0.001f)
        assertEquals(0f, LrcParser.progressAt(parsed, 0, Long.MIN_VALUE), 0.001f)
    }

    @Test
    fun offsetOverflowIsClampedWithoutWrappingToNegativeTime() {
        val parsed = LrcParser.parse("[offset:-9223372036854775808]\n[00:01.00]Рядок", 10_000)
        assertEquals(Long.MAX_VALUE, parsed.single().timeMs)
    }


    @Test
    fun untimedTailAfterSaturatedOffsetDoesNotWrapNegative() {
        val parsed = LrcParser.parse(
            "[offset:-9223372036854775808]\n[00:01.00]кінець\nще рядок",
            Long.MAX_VALUE
        )
        assertEquals(2, parsed.size)
        assertTrue(parsed.all { it.timeMs >= 0L })
        assertEquals(parsed.map { it.timeMs }.sorted(), parsed.map { it.timeMs })
    }

}
