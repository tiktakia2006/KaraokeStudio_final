package com.example.karaokestudio.data

import com.example.karaokestudio.data.backup.BackupArchive
import com.example.karaokestudio.data.backup.BackupManifest
import com.example.karaokestudio.data.backup.BackupSong
import com.example.karaokestudio.data.backup.MiniJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LibraryBackupTest {

    private fun song(title: String, audioName: String = "track.mp3", melody: String? = "0,400,57") =
        BackupSong(title, "Автор \"квіт\"", "Поп", 120_000, "[00:01.00]Рядок\nДругий\t\u0001", melody, 250, audioName, null)

    private fun workDir(): File = File(System.getProperty("java.io.tmpdir"), "karaoke-backup-${System.nanoTime()}").also { it.mkdirs() }

    @Test
    fun jsonRoundTripsTextNumbersAndNesting() {
        val value = mapOf("a" to listOf(1L, 2.5, true, null), "b" to mapOf("c" to "x\"y\\z\n\u0007я😀"), "d" to emptyList<Any>(), "e" to emptyMap<String, Any>())
        assertEquals(value, MiniJson.parse(MiniJson.write(value)))
    }

    @Test
    fun jsonParsesEscapesNumbersAndWhitespace() {
        val parsed = MiniJson.parse(" { \"k\" : [ -12 , 3.5e2 , \"\\u0414\\n\\/\" ] } ") as Map<*, *>
        assertEquals(listOf(-12L, 350.0, "Д\n/"), parsed["k"])
    }

    @Test
    fun brokenJsonIsRejectedWithAClearError() {
        for (bad in listOf("", "{", "[1,", "{\"a\":}", "{\"a\" 1}", "tru", "\"abc", "[1] x", "{\"a\":\"\\q\"}", "1.2.3")) {
            val failed = try {
                MiniJson.parse(bad)
                false
            } catch (e: IllegalArgumentException) {
                true
            }
            assertTrue(bad, failed)
        }
    }

    @Test
    fun deeplyNestedJsonIsRejected() {
        val deep = "[".repeat(100) + "]".repeat(100)
        val failed = try {
            MiniJson.parse(deep)
            false
        } catch (e: IllegalArgumentException) {
            true
        }
        assertTrue(failed)
    }

    @Test
    fun manifestKeepsEverySongField() {
        val songs = listOf(song("Перша"), song("Друга", melody = null))
        val decoded = BackupManifest.decode(BackupManifest.encode(songs))
        assertEquals(songs, decoded)
    }

    @Test
    fun foreignOrNewerManifestsAreRefused() {
        for (text in listOf("{}", "[]", "{\"app\":\"Other\",\"version\":1,\"songs\":[]}", "{\"app\":\"KaraokeStudio\",\"version\":9,\"songs\":[]}", "{\"app\":\"KaraokeStudio\",\"version\":1}")) {
            val failed = try {
                BackupManifest.decode(text)
                false
            } catch (e: IllegalArgumentException) {
                true
            }
            assertTrue(text, failed)
        }
    }

    @Test
    fun anArchiveCarriesSongsAndTheirAudioBack() {
        val songs = listOf(song("Перша", "a.mp3"), song("Без аудіо", "b.wav"), song("Третя", "weird name"))
        val payload = mapOf("Перша" to ByteArray(5_000) { it.toByte() }, "Третя" to ByteArray(10) { 7 })
        val out = ByteArrayOutputStream()
        val count = BackupArchive.write(out, songs) { _, song -> payload[song.title]?.let { bytes -> ByteArrayInputStream(bytes) } }
        assertEquals(3, count)
        val directory = workDir()
        try {
            val opened = BackupArchive.read(ByteArrayInputStream(out.toByteArray()), directory)
            assertEquals(listOf("Перша", "Без аудіо", "Третя"), opened.songs.map { it.title })
            assertEquals("audio/0.mp3", opened.songs[0].audioEntry)
            assertNull(opened.songs[1].audioEntry)
            assertEquals("audio/2.bin", opened.songs[2].audioEntry)
            assertTrue(payload.getValue("Перша").contentEquals(opened.files.getValue("audio/0.mp3").readBytes()))
            assertTrue(payload.getValue("Третя").contentEquals(opened.files.getValue("audio/2.bin").readBytes()))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun entriesWithTraversalNamesAreNeverExtracted() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("../../evil.txt"))
            zip.write("x".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("audio/../../evil2.mp3"))
            zip.write("x".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("audio/0.mp3"))
            zip.write("ok".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(BackupArchive.MANIFEST))
            zip.write(BackupManifest.encode(listOf(song("Х").copy(audioEntry = "audio/0.mp3"))).toByteArray())
            zip.closeEntry()
        }
        val directory = workDir()
        try {
            val opened = BackupArchive.read(ByteArrayInputStream(out.toByteArray()), directory)
            assertEquals(setOf("audio/0.mp3"), opened.files.keys)
            assertTrue(opened.files.values.all { it.parentFile == directory })
            assertFalse(File(directory.parentFile, "evil.txt").exists())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun anArchiveWithoutAManifestIsRefused() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("audio/0.mp3"))
            zip.write("x".toByteArray())
            zip.closeEntry()
        }
        val directory = workDir()
        try {
            val failed = try {
                BackupArchive.read(ByteArrayInputStream(out.toByteArray()), directory)
                false
            } catch (e: IllegalArgumentException) {
                true
            }
            assertTrue(failed)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun notAZipAtAllGivesAnEmptyOrFailedRead() {
        val directory = workDir()
        try {
            val failed = try {
                BackupArchive.read(ByteArrayInputStream(ByteArray(200) { 5 }), directory)
                false
            } catch (e: IllegalArgumentException) {
                true
            }
            assertTrue(failed)
        } finally {
            directory.deleteRecursively()
        }
    }
}
