package com.example.karaokestudio.data.backup

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupSong(
    val title: String,
    val artist: String,
    val genre: String,
    val durationMs: Long,
    val lyrics: String,
    val melody: String?,
    val lyricsOffsetMs: Long,
    val audioName: String,
    val audioEntry: String?
)

object BackupManifest {

    const val VERSION = 1

    fun encode(songs: List<BackupSong>): String = MiniJson.write(
        mapOf(
            "app" to "KaraokeStudio",
            "version" to VERSION,
            "songs" to songs.map {
                mapOf(
                    "title" to it.title,
                    "artist" to it.artist,
                    "genre" to it.genre,
                    "durationMs" to it.durationMs,
                    "lyrics" to it.lyrics,
                    "melody" to it.melody,
                    "lyricsOffsetMs" to it.lyricsOffsetMs,
                    "audioName" to it.audioName,
                    "audioEntry" to it.audioEntry
                )
            }
        )
    )

    fun decode(text: String): List<BackupSong> {
        val root = MiniJson.parse(text) as? Map<*, *> ?: throw IllegalArgumentException("not a backup")
        require(root["app"] == "KaraokeStudio") { "not a Karaoke Studio backup" }
        val version = (root["version"] as? Long) ?: throw IllegalArgumentException("no version")
        require(version in 1..VERSION) { "unsupported backup version $version" }
        val list = root["songs"] as? List<*> ?: throw IllegalArgumentException("no songs")
        require(list.size <= BackupArchive.MAX_SONGS) { "too many songs" }
        return list.map { raw ->
            val item = raw as? Map<*, *> ?: throw IllegalArgumentException("bad song")
            BackupSong(
                title = item["title"] as? String ?: throw IllegalArgumentException("no title"),
                artist = item["artist"] as? String ?: "",
                genre = item["genre"] as? String ?: "",
                durationMs = item["durationMs"] as? Long ?: 0L,
                lyrics = item["lyrics"] as? String ?: "",
                melody = item["melody"] as? String,
                lyricsOffsetMs = item["lyricsOffsetMs"] as? Long ?: 0L,
                audioName = item["audioName"] as? String ?: "audio",
                audioEntry = item["audioEntry"] as? String
            )
        }
    }
}

object BackupArchive {

    const val MANIFEST = "manifest.json"
    const val MAX_SONGS = 500
    const val MAX_AUDIO_BYTES = 60L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 600L * 1024 * 1024
    private val AUDIO_ENTRY = Regex("audio/\\d{1,4}\\.[A-Za-z0-9]{1,5}")
    private val EXTENSION = Regex("[A-Za-z0-9]{1,5}")

    class Opened(val songs: List<BackupSong>, val files: Map<String, File>)

    fun write(output: OutputStream, songs: List<BackupSong>, audio: (Int, BackupSong) -> InputStream?): Int {
        require(songs.size <= MAX_SONGS) { "too many songs" }
        val written = ArrayList<BackupSong>(songs.size)
        ZipOutputStream(output).use { zip ->
            songs.forEachIndexed { index, song ->
                val source = audio(index, song)
                if (source == null) {
                    written.add(song.copy(audioEntry = null))
                } else {
                    val extension = song.audioName.substringAfterLast('.', "").takeIf { EXTENSION.matches(it) } ?: "bin"
                    val name = "audio/$index.$extension"
                    zip.putNextEntry(ZipEntry(name))
                    source.use { it.copyTo(zip) }
                    zip.closeEntry()
                    written.add(song.copy(audioEntry = name))
                }
            }
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(BackupManifest.encode(written).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return written.size
    }

    fun read(input: InputStream, workDir: File): Opened {
        workDir.mkdirs()
        var manifest: String? = null
        val files = LinkedHashMap<String, File>()
        var total = 0L
        ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                if (name == MANIFEST) {
                    manifest = readLimited(zip, MiniJson.MAX_CHARS.toLong()).toString(Charsets.UTF_8)
                } else if (AUDIO_ENTRY.matches(name) && !entry.isDirectory) {
                    val target = File(workDir, "audio_${files.size}")
                    val size = target.outputStream().use { copyLimited(zip, it, MAX_AUDIO_BYTES) }
                    total += size
                    require(total <= MAX_TOTAL_BYTES) { "backup is too large" }
                    files[name] = target
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        val text = manifest ?: throw IllegalArgumentException("manifest is missing")
        return Opened(BackupManifest.decode(text), files)
    }

    private fun readLimited(input: InputStream, limit: Long): ByteArray {
        val buffer = java.io.ByteArrayOutputStream()
        copyLimited(input, buffer, limit)
        return buffer.toByteArray()
    }

    private fun copyLimited(input: InputStream, output: OutputStream, limit: Long): Long {
        val chunk = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val count = input.read(chunk)
            if (count < 0) return total
            total += count
            require(total <= limit) { "entry is too large" }
            output.write(chunk, 0, count)
        }
    }
}
