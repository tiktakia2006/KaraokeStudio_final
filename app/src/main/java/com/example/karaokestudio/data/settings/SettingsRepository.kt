package com.example.karaokestudio.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.karaokestudio.domain.lyrics.LyricsLanguage
import com.example.karaokestudio.domain.lyrics.LyricsTapSync
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "karaoke_settings")

val GUIDE_CHOICES: List<Int> = listOf(0, 50, 100)

data class AppSettings(
    val nickname: String = "Співак",
    val countdownSeconds: Int = 3,
    val lyricsSizeSp: Int = 26,
    val micSensitivity: Int = 50,
    val musicVolume: Int = 100,
    val saveRecordings: Boolean = true,
    val keepScreenOn: Boolean = true,
    val wordCheck: Boolean = false,
    val wordLanguage: String = LyricsLanguage.AUTO,
    val voiceProcessing: Boolean = true,
    val guidePercent: Int = 100,
    val syncReactionMs: Int = 120
) {
    fun sanitized(): AppSettings = copy(
        nickname = nickname.trim().take(24).ifBlank { "Співак" },
        countdownSeconds = countdownSeconds.coerceIn(0, 10),
        lyricsSizeSp = lyricsSizeSp.coerceIn(18, 36),
        micSensitivity = micSensitivity.coerceIn(0, 100),
        musicVolume = musicVolume.coerceIn(0, 100),
        wordLanguage = LyricsLanguage.sanitize(wordLanguage),
        guidePercent = if (guidePercent in GUIDE_CHOICES) guidePercent else 100,
        syncReactionMs = if (syncReactionMs in LyricsTapSync.REACTION_CHOICES) syncReactionMs else 120
    )
}

class SettingsRepository(context: Context) {

    private val store = context.applicationContext.settingsStore

    val settings: Flow<AppSettings> = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { read(it) }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { prefs ->
            val next = transform(read(prefs)).sanitized()
            prefs[NICKNAME] = next.nickname
            prefs[COUNTDOWN] = next.countdownSeconds
            prefs[LYRICS_SIZE] = next.lyricsSizeSp
            prefs[SENSITIVITY] = next.micSensitivity
            prefs[MUSIC_VOLUME] = next.musicVolume
            prefs[SAVE_RECORDINGS] = next.saveRecordings
            prefs[KEEP_ON] = next.keepScreenOn
            prefs[WORD_CHECK] = next.wordCheck
            prefs[WORD_LANGUAGE] = next.wordLanguage
            prefs[VOICE_PROCESSING] = next.voiceProcessing
            prefs[GUIDE_PERCENT] = next.guidePercent
            prefs[SYNC_REACTION] = next.syncReactionMs
        }
    }

    private fun read(prefs: Preferences): AppSettings {
        val d = AppSettings()
        return AppSettings(
            nickname = prefs[NICKNAME] ?: d.nickname,
            countdownSeconds = prefs[COUNTDOWN] ?: d.countdownSeconds,
            lyricsSizeSp = prefs[LYRICS_SIZE] ?: d.lyricsSizeSp,
            micSensitivity = prefs[SENSITIVITY] ?: d.micSensitivity,
            musicVolume = prefs[MUSIC_VOLUME] ?: d.musicVolume,
            saveRecordings = prefs[SAVE_RECORDINGS] ?: d.saveRecordings,
            keepScreenOn = prefs[KEEP_ON] ?: d.keepScreenOn,
            wordCheck = prefs[WORD_CHECK] ?: d.wordCheck,
            wordLanguage = prefs[WORD_LANGUAGE] ?: d.wordLanguage,
            voiceProcessing = prefs[VOICE_PROCESSING] ?: d.voiceProcessing,
            guidePercent = prefs[GUIDE_PERCENT] ?: d.guidePercent,
            syncReactionMs = prefs[SYNC_REACTION] ?: d.syncReactionMs
        ).sanitized()
    }

    private companion object {
        val NICKNAME = stringPreferencesKey("nickname")
        val COUNTDOWN = intPreferencesKey("countdown_seconds")
        val LYRICS_SIZE = intPreferencesKey("lyrics_size_sp")
        val SENSITIVITY = intPreferencesKey("mic_sensitivity")
        val MUSIC_VOLUME = intPreferencesKey("music_volume")
        val SAVE_RECORDINGS = booleanPreferencesKey("save_recordings")
        val KEEP_ON = booleanPreferencesKey("keep_screen_on")
        val WORD_CHECK = booleanPreferencesKey("word_check")
        val WORD_LANGUAGE = stringPreferencesKey("word_language")
        val VOICE_PROCESSING = booleanPreferencesKey("voice_processing")
        val GUIDE_PERCENT = intPreferencesKey("guide_percent")
        val SYNC_REACTION = intPreferencesKey("sync_reaction")
    }
}
