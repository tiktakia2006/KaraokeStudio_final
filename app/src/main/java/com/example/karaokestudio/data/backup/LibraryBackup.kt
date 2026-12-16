package com.example.karaokestudio.data.backup

import android.content.Context
import android.net.Uri
import com.example.karaokestudio.audio.AudioFileManager
import com.example.karaokestudio.data.local.entity.Song
import com.example.karaokestudio.data.repository.SongRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

class LibraryBackup(
    private val context: Context,
    private val songRepository: SongRepository,
    private val audioFiles: AudioFileManager
) {

    class Report(val restored: Int, val skipped: Int)

    suspend fun export(target: Uri): Int = withContext(Dispatchers.IO) {
        val songs = songRepository.userSongs()
        val entries = songs.map { song ->
            BackupSong(song.title, song.artist, song.genre, song.durationMs, song.lyrics, song.melody, song.lyricsOffsetMs, Song.localFileOf(song.audioSource)?.name ?: "audio", null)
        }
        val output = context.contentResolver.openOutputStream(target, "wt") ?: throw java.io.IOException("cannot open the destination")
        output.use {
            BackupArchive.write(it, entries) { index, _ ->
                val file = Song.localFileOf(songs[index].audioSource)
                if (file != null && file.isFile) FileInputStream(file) else null
            }
        }
    }

    suspend fun restore(source: Uri): Report = withContext(Dispatchers.IO) {
        val workDir = File(context.cacheDir, "restore_${System.nanoTime()}")
        try {
            val input = context.contentResolver.openInputStream(source) ?: throw java.io.IOException("cannot open the backup")
            val opened = input.use { BackupArchive.read(it, workDir) }
            var restored = 0
            var skipped = 0
            for (item in opened.songs) {
                val file = item.audioEntry?.let { opened.files[it] }
                if (file == null || songRepository.exists(item.title, item.artist, item.durationMs)) {
                    skipped++
                    continue
                }
                val imported = FileInputStream(file).use { audioFiles.importStream(item.audioName, it) }
                songRepository.add(
                    Song(
                        title = item.title,
                        artist = item.artist.ifBlank { "-" },
                        durationMs = imported.durationMs,
                        lyrics = item.lyrics,
                        audioSource = Uri.fromFile(imported.file).toString(),
                        genre = item.genre.ifBlank { "-" },
                        isDemo = false,
                        melody = item.melody,
                        lyricsOffsetMs = item.lyricsOffsetMs
                    )
                )
                restored++
            }
            Report(restored, skipped)
        } finally {
            workDir.deleteRecursively()
        }
    }
}
