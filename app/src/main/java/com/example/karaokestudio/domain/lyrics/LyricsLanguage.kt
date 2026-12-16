package com.example.karaokestudio.domain.lyrics

object LyricsLanguage {

    const val AUTO = "auto"
    const val UKRAINIAN = "uk-UA"
    const val ENGLISH = "en-US"

    val choices: List<String> = listOf(AUTO, UKRAINIAN, ENGLISH)

    fun sanitize(value: String): String = if (value in choices) value else AUTO

    fun resolve(setting: String, lyrics: String): String =
        if (setting == UKRAINIAN || setting == ENGLISH) setting else detect(lyrics)

    fun detect(text: String): String {
        var cyrillic = 0
        var latin = 0
        for (char in text) {
            when {
                char in '\u0400'..'\u04FF' -> cyrillic++
                char in 'a'..'z' || char in 'A'..'Z' -> latin++
            }
        }
        return if (latin > cyrillic) ENGLISH else UKRAINIAN
    }
}
