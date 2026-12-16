package com.example.karaokestudio.data

import com.example.karaokestudio.domain.lyrics.LyricsLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsLanguageTest {
    @Test
    fun autoDetectsCyrillicAndLatinLyrics() {
        assertEquals(LyricsLanguage.UKRAINIAN, LyricsLanguage.detect("Ти моє сонце"))
        assertEquals(LyricsLanguage.ENGLISH, LyricsLanguage.detect("You are my sunshine"))
    }

    @Test
    fun explicitLanguageOverridesAutomaticDetection() {
        assertEquals(LyricsLanguage.ENGLISH, LyricsLanguage.resolve(LyricsLanguage.ENGLISH, "Ти моє сонце"))
        assertEquals(LyricsLanguage.UKRAINIAN, LyricsLanguage.resolve(LyricsLanguage.UKRAINIAN, "You are my sunshine"))
    }

    @Test
    fun invalidLanguageSettingFallsBackToAutomaticDetection() {
        assertEquals(LyricsLanguage.ENGLISH, LyricsLanguage.resolve("de-DE", "Hello my friend"))
        assertEquals(LyricsLanguage.AUTO, LyricsLanguage.sanitize("de-DE"))
    }
}
