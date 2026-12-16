package com.example.karaokestudio.data

import com.example.karaokestudio.domain.lyrics.LyricLine
import com.example.karaokestudio.domain.lyrics.LyricsLanguage
import com.example.karaokestudio.domain.lyrics.LyricsTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class LyricsTimingTest {

    private val lines = listOf(LyricLine(0, ""), LyricLine(2_000, "а"), LyricLine(6_000, "б"))

    @Test
    fun zeroOffsetKeepsTheSameList() {
        assertSame(lines, LyricsTiming.shift(lines, 0))
    }

    @Test
    fun positiveOffsetMovesEveryLineLater() {
        assertEquals(listOf(500L, 2_500L, 6_500L), LyricsTiming.shift(lines, 500).map { it.timeMs })
    }

    @Test
    fun negativeOffsetNeverGoesBelowZero() {
        assertEquals(listOf(0L, 1_000L, 5_000L), LyricsTiming.shift(lines, -1_000).map { it.timeMs })
        assertEquals(listOf(0L, 0L, 0L), LyricsTiming.shift(listOf(LyricLine(100, "а"), LyricLine(200, "б"), LyricLine(300, "в")), -5_000).map { it.timeMs })
    }

    @Test
    fun offsetIsLimited() {
        assertEquals(LyricsTiming.MAX_OFFSET_MS, LyricsTiming.clamp(99_000))
        assertEquals(-LyricsTiming.MAX_OFFSET_MS, LyricsTiming.clamp(-99_000))
        assertEquals(7_000L, LyricsTiming.shift(lines, 99_000)[1].timeMs)
    }

    @Test
    fun textIsUntouched() {
        assertEquals(listOf("", "а", "б"), LyricsTiming.shift(lines, 750).map { it.text })
    }

    @Test
    fun languageIsDetectedFromTheLyrics() {
        assertEquals(LyricsLanguage.UKRAINIAN, LyricsLanguage.detect("Ранкова хвиля несе мене"))
        assertEquals(LyricsLanguage.ENGLISH, LyricsLanguage.detect("Dancing in the neon light"))
        assertEquals(LyricsLanguage.UKRAINIAN, LyricsLanguage.detect(""))
        assertEquals(LyricsLanguage.UKRAINIAN, LyricsLanguage.detect("Ой у лузі calling"))
    }

    @Test
    fun manualLanguageWinsOverDetection() {
        assertEquals(LyricsLanguage.ENGLISH, LyricsLanguage.resolve(LyricsLanguage.ENGLISH, "Ранкова хвиля"))
        assertEquals(LyricsLanguage.UKRAINIAN, LyricsLanguage.resolve(LyricsLanguage.UKRAINIAN, "Dancing"))
        assertEquals(LyricsLanguage.ENGLISH, LyricsLanguage.resolve(LyricsLanguage.AUTO, "Dancing in the light"))
        assertEquals(LyricsLanguage.AUTO, LyricsLanguage.sanitize("xx-XX"))
        assertEquals(LyricsLanguage.ENGLISH, LyricsLanguage.sanitize("en-US"))
    }
}
