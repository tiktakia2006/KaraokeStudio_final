package com.example.karaokestudio.audio

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.example.karaokestudio.R
import com.example.karaokestudio.data.local.entity.Song
import com.example.karaokestudio.text.AppText
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ImportedAudio(val file: File, val displayName: String, val durationMs: Long)

class AudioFileManager(private val context: Context) {

    private val recordingsDir: File get() = File(context.filesDir, "recordings").apply { mkdirs() }
    private val demoDir: File get() = File(context.filesDir, "demo").apply { mkdirs() }
    private val songsDir: File get() = File(context.filesDir, "songs").apply { mkdirs() }
    private val coversDir: File get() = File(context.filesDir, "covers").apply { mkdirs() }

    fun newRecordingFile(): File = File(recordingsDir, "rec_${UUID.randomUUID()}.wav")

    suspend fun resolveAudio(song: Song, guidePercent: Int = DemoAudioGenerator.FULL_GUIDE): Uri? = withContext(Dispatchers.IO) {
        val source = song.audioSource
        when {
            source.startsWith("demo:") -> {
                val preset = DemoAudioGenerator.presetFor(source.removePrefix("demo:"))
                    ?: return@withContext null
                File(demoDir, "${preset.slug}.wav").delete()
                val file = File(demoDir, "${preset.slug}-v${DemoAudioGenerator.VERSION}-g$guidePercent.wav")
                if (!file.exists() || file.length() < 1_000) DemoAudioGenerator.render(preset, file, guidePercent)
                Uri.fromFile(file)
            }
            source.isBlank() -> null
            else -> {
                val local = Song.localFileOf(source)
                if (local != null && !local.exists()) null else Uri.parse(source)
            }
        }
    }

    suspend fun importStream(name: String, input: java.io.InputStream): ImportedAudio = withContext(Dispatchers.IO) {
        val fromName = name.substringAfterLast('.', "").lowercase()
        val extension = if (fromName in AUDIO_EXTENSIONS) fromName else "mp3"
        val target = File(songsDir, "import_${UUID.randomUUID()}.$extension")
        try {
            target.outputStream().use { output -> copyLimited(input, output, MAX_AUDIO_BYTES, AppText.get(R.string.file_audio_too_big)) }
            val duration = readDuration(target)
            require(duration > 0) { AppText.get(R.string.file_not_audio) }
            ImportedAudio(target, name, duration)
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    suspend fun importAudio(uri: Uri): ImportedAudio = withContext(Dispatchers.IO) {
        val name = queryDisplayName(uri) ?: "audio"
        val fromName = name.substringAfterLast('.', "").lowercase()
        val extension = if (fromName in AUDIO_EXTENSIONS) fromName else guessExtension(context.contentResolver.getType(uri))
        val target = File(songsDir, "import_${UUID.randomUUID()}.$extension")
        try {
            context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { AppText.get(R.string.file_open_failed) }
                target.outputStream().use { output -> copyLimited(input, output, MAX_AUDIO_BYTES, AppText.get(R.string.file_audio_too_big)) }
            }
            val duration = readDuration(target)
            require(duration > 0) { AppText.get(R.string.file_not_audio) }
            ImportedAudio(target, name, duration)
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    suspend fun importCover(uri: Uri): File = withContext(Dispatchers.IO) {
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
        require(mime.startsWith("image/")) { AppText.get(R.string.file_not_image) }
        val extension = when (mime) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/jpeg", "image/jpg" -> "jpg"
            else -> "img"
        }
        val target = File(coversDir, "cover_${UUID.randomUUID()}.$extension")
        try {
            context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { AppText.get(R.string.file_open_failed) }
                target.outputStream().use { output ->
                    copyLimited(input, output, MAX_COVER_BYTES, AppText.get(R.string.file_image_too_big))
                }
            }
            require(target.length() > 0) { AppText.get(R.string.file_not_image) }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(target.absolutePath, bounds)
            require(bounds.outWidth in 1..MAX_COVER_DIMENSION && bounds.outHeight in 1..MAX_COVER_DIMENSION) {
                AppText.get(R.string.file_image_invalid)
            }
            val verify = BitmapFactory.Options().apply { inJustDecodeBounds = false; inSampleSize = 8 }
            val bitmap = BitmapFactory.decodeFile(target.absolutePath, verify)
                ?: throw IllegalArgumentException(AppText.get(R.string.file_image_invalid))
            bitmap.recycle()
            target
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    suspend fun readText(uri: Uri): String = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { AppText.get(R.string.file_open_failed) }
            val buffer = ByteArrayOutputStream()
            copyLimited(input, buffer, MAX_TEXT_BYTES, AppText.get(R.string.file_text_too_big))
            buffer.toString("UTF-8").removePrefix("\uFEFF")
        }
    }

    suspend fun readBytes(uri: Uri, limit: Long): ByteArray = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { AppText.get(R.string.file_open_failed) }
            val buffer = ByteArrayOutputStream()
            copyLimited(input, buffer, limit, AppText.get(R.string.file_too_big))
            buffer.toByteArray()
        }
    }

    fun cleanupOrphans(
        recordingPaths: Collection<String>,
        userSongSources: Collection<String>,
        userCoverSources: Collection<String> = emptyList()
    ) {
        val cutoff = System.currentTimeMillis() - ORPHAN_AGE_MS
        val keepRecordings = recordingPaths.map { File(it).absolutePath }.toSet()
        recordingsDir.listFiles()?.forEach {
            if (it.absolutePath !in keepRecordings && it.lastModified() < cutoff) it.delete()
        }
        val keepSongs = userSongSources.mapNotNull { Song.localFileOf(it)?.absolutePath }.toSet()
        songsDir.listFiles()?.forEach {
            if (it.absolutePath !in keepSongs && it.lastModified() < cutoff) it.delete()
        }
        val keepCovers = userCoverSources.mapNotNull { localCoverFile(it)?.absolutePath }.toSet()
        coversDir.listFiles()?.forEach {
            if (it.absolutePath !in keepCovers && it.lastModified() < cutoff) it.delete()
        }
    }

    fun localCoverFile(source: String?): File? =
        if (source?.startsWith("file:") == true) Uri.parse(source).path?.let(::File) else null

    private fun queryDisplayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    private fun guessExtension(mime: String?): String =
        (mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) } ?: "mp3").lowercase()

    private fun readDuration(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            0L
        } finally {
            retriever.release()
        }
    }

    private fun copyLimited(input: InputStream, output: OutputStream, limit: Long, tooLargeMessage: String) {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            require(read.toLong() <= limit - total) { tooLargeMessage }
            total += read
            output.write(buffer, 0, read)
        }
    }

    private companion object {
        val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "wav", "ogg", "flac", "aac")
        const val MAX_AUDIO_BYTES = 60L * 1_048_576
        const val MAX_COVER_BYTES = 8L * 1_048_576
        const val MAX_COVER_DIMENSION = 8_192
        const val MAX_TEXT_BYTES = 200L * 1024
        const val ORPHAN_AGE_MS = 60L * 60 * 1000
    }
}
