package com.example.karaokestudio.data.repository

import com.example.karaokestudio.R
import com.example.karaokestudio.data.local.dao.PerformanceDao
import com.example.karaokestudio.data.local.dao.SongDao
import com.example.karaokestudio.data.local.entity.Song
import com.example.karaokestudio.domain.lyrics.LyricsTiming
import com.example.karaokestudio.text.AppText
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

class SongRepository(
    private val songDao: SongDao,
    private val performanceDao: PerformanceDao
) {

    fun observeAll(): Flow<List<Song>> = songDao.observeAll()

    fun observe(id: Long): Flow<Song?> = songDao.observeById(id)

    suspend fun get(id: Long): Song? = songDao.getById(id)

    suspend fun setMelody(id: Long, melody: String?) = songDao.setMelody(id, melody)

    suspend fun setLyrics(id: Long, lyrics: String) = songDao.setLyrics(id, lyrics)

    suspend fun setLyricsOffset(id: Long, offsetMs: Long) = songDao.setLyricsOffset(id, LyricsTiming.clamp(offsetMs))

    fun search(rawQuery: String): Flow<List<Song>> {
        val query = normalizeQuery(rawQuery)
        return if (query.isEmpty()) flowOf(emptyList()) else songDao.search(query)
    }

    suspend fun add(song: Song): Long {
        validate(song)?.let { throw IllegalArgumentException(it) }
        return songDao.insert(song.copy(isDemo = false))
    }

    suspend fun rollbackAdd(songId: Long) {
        songDao.deleteById(songId)
    }

    suspend fun deleteUserSong(song: Song) {
        require(!song.isDemo) { "demo songs cannot be deleted" }
        val recordingPaths = performanceDao.getRecordingPathsForSong(song.id)
        songDao.deleteById(song.id)
        withContext(Dispatchers.IO) {
            recordingPaths.forEach { File(it).delete() }
            if (songDao.countByAudioSource(song.audioSource) == 0) Song.localFileOf(song.audioSource)?.delete()
            if (song.coverSource != null && songDao.countByCoverSource(song.coverSource) == 0) {
                localCoverFile(song.coverSource)?.delete()
            }
        }
    }

    suspend fun userSongSources(): List<String> = songDao.getUserAudioSources()

    suspend fun userSongs(): List<Song> = songDao.getUserSongs()

    suspend fun exists(title: String, artist: String, durationMs: Long): Boolean = songDao.countSame(title, artist, durationMs) > 0

    suspend fun updateCover(song: Song, source: String?) {
        require(!song.isDemo) { "demo songs cannot be edited" }
        songDao.setCover(song.id, source)
        val previous = song.coverSource
        if (previous != null && previous != source) {
            withContext(Dispatchers.IO) {
                if (songDao.countByCoverSource(previous) == 0) localCoverFile(previous)?.delete()
            }
        }
    }

    suspend fun userCoverSources(): List<String> = songDao.getUserCoverSources()

    suspend fun replaceAudio(song: Song, source: String, durationMs: Long) {
        require(!song.isDemo) { "demo songs cannot change audio" }
        require(durationMs > 0) { "duration must be positive" }
        songDao.setAudio(song.id, source, durationMs)
        if (source != song.audioSource) {
            withContext(Dispatchers.IO) {
                if (songDao.countByAudioSource(song.audioSource) == 0) Song.localFileOf(song.audioSource)?.delete()
            }
        }
    }

    suspend fun updateDetails(song: Song, title: String, artist: String, genre: String) {
        require(!song.isDemo) { "demo songs cannot be edited" }
        val cleanArtist = artist.trim().ifBlank { song.artist }
        val cleanGenre = genre.trim().ifBlank { song.genre }
        val updated = song.copy(title = title.trim(), artist = cleanArtist, genre = cleanGenre)
        validate(updated)?.let { throw IllegalArgumentException(it) }
        songDao.setDetails(song.id, updated.title, updated.artist, updated.genre, Song.buildSearchKey(updated.title, updated.artist))
    }

    private fun localCoverFile(source: String?): File? =
        if (source?.startsWith("file:") == true) {
            android.net.Uri.parse(source).path?.let(::File)
        } else null

    companion object {
        const val MAX_TITLE = 60

        fun normalizeQuery(raw: String): String =
            raw.trim().lowercase(Locale.ROOT).filterNot { it == '%' || it == '_' }.trim()

        fun validate(song: Song): String? = when {
            song.title.isBlank() -> AppText.get(R.string.song_title_empty)
            song.title.length > MAX_TITLE -> AppText.get(R.string.song_title_long, MAX_TITLE)
            song.durationMs <= 0 -> AppText.get(R.string.song_duration_invalid)
            song.audioSource.isBlank() -> AppText.get(R.string.song_audio_missing)
            else -> null
        }
    }
}
