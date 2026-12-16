package com.example.karaokestudio

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.karaokestudio.data.local.KaraokeDatabase
import com.example.karaokestudio.data.local.MIGRATION_1_2
import com.example.karaokestudio.data.local.MIGRATION_2_3
import com.example.karaokestudio.data.local.MIGRATION_3_4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), KaraokeDatabase::class.java)

    @Test
    fun migration1To2KeepsDataAndFillsNewKeys() {
        helper.createDatabase(DB_NAME, 1).apply {
            execSQL(
                "INSERT INTO songs (id, title, artist, durationMs, lyrics, audioSource, coverSource, genre, isDemo, searchKey) " +
                    "VALUES (1, 'Ранкова хвиля', 'Hurt', 48000, '', 'demo:morning-wave', 'gradient:0', 'Поп', 1, 'ранкова хвиля hurt')"
            )
            execSQL(
                "INSERT INTO songs (id, title, artist, durationMs, lyrics, audioSource, coverSource, genre, isDemo, searchKey) " +
                    "VALUES (2, 'Моя пісня', 'Я', 60000, '', 'file:///data/a.m4a', 'gradient:2', 'Інше', 0, 'моя пісня я')"
            )
            execSQL("INSERT INTO performances (id, songId, performedAt, durationMs, score, isDemo) VALUES (1, 1, 1000, 48000, 90, 1)")
            execSQL("INSERT INTO performances (id, songId, performedAt, durationMs, score, isDemo) VALUES (2, 2, 2000, 60000, NULL, 0)")
            execSQL("INSERT INTO favorite_songs (songId, addedAt) VALUES (1, 5000)")
            close()
        }

        val db = helper.runMigrationsAndValidate(DB_NAME, 2, true, MIGRATION_1_2)

        db.query("SELECT id, slug FROM songs ORDER BY id").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("morning-wave", cursor.getString(1))
            assertTrue(cursor.moveToNext())
            assertNull(if (cursor.isNull(1)) null else cursor.getString(1))
        }
        db.query("SELECT clientId FROM performances").use { cursor ->
            val ids = mutableSetOf<String>()
            while (cursor.moveToNext()) {
                val id = cursor.getString(0)
                assertEquals(32, id.length)
                ids.add(id)
            }
            assertEquals(2, ids.size)
        }
        db.query("SELECT COUNT(*) FROM favorite_songs").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
        }
        db.query("SELECT COUNT(*) FROM sync_outbox").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
    }

    @Test
    fun migration2To3AddsEmptyBreakdownColumns() {
        helper.createDatabase(DB_NAME, 2).apply {
            execSQL(
                "INSERT INTO songs (id, title, artist, durationMs, lyrics, audioSource, coverSource, genre, isDemo, searchKey, slug, remoteUpdatedAt) " +
                    "VALUES (1, 'Ранкова хвиля', 'Hurt', 48000, '', 'demo:morning-wave', 'gradient:0', 'Поп', 1, 'ранкова хвиля hurt', 'morning-wave', 0)"
            )
            execSQL(
                "INSERT INTO performances (id, songId, performedAt, durationMs, score, isDemo, clientId) " +
                    "VALUES (1, 1, 1000, 48000, 90, 0, 'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa')"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(DB_NAME, 3, true, MIGRATION_2_3)

        db.query("SELECT score, pitchAccuracy, voiceShare, lineMatch, rhythmAccuracy, toneSteadiness FROM performances WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(90, cursor.getInt(0))
            assertTrue(cursor.isNull(1))
            assertTrue(cursor.isNull(2))
            assertTrue(cursor.isNull(3))
            assertTrue(cursor.isNull(4))
            assertTrue(cursor.isNull(5))
        }
        db.query("SELECT melody, lyricsOffsetMs FROM songs WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertTrue(cursor.isNull(0))
            assertEquals(0L, cursor.getLong(1))
        }
        db.execSQL("UPDATE songs SET melody = '0,400,57' WHERE id = 1")
        db.execSQL("UPDATE performances SET pitchAccuracy = 0.75, voiceShare = 0.9, lineMatch = 0.6 WHERE id = 1")
        db.query("SELECT pitchAccuracy, voiceShare, lineMatch FROM performances WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0.75, cursor.getDouble(0), 0.0001)
            assertEquals(0.9, cursor.getDouble(1), 0.0001)
            assertEquals(0.6, cursor.getDouble(2), 0.0001)
        }
    }

    @Test
    fun migration3To4AddsReferenceVersionsAndPreservesExistingPerformances() {
        val migrated = helper.createDatabase(DB_NAME, 3).apply {
            execSQL(
                "INSERT INTO songs (id, title, artist, durationMs, lyrics, audioSource, coverSource, genre, isDemo, searchKey, slug, remoteUpdatedAt, melody, lyricsOffsetMs) " +
                    "VALUES (1, 'Моя пісня', 'Автор', 60000, '', 'file:///data/a.m4a', NULL, 'Власні', 0, 'моя пісня автор', NULL, 0, '0,500,60', 0)"
            )
            execSQL(
                "INSERT INTO performances (id, songId, performedAt, durationMs, score, isDemo, clientId, pitchAccuracy, voiceShare, lineMatch, rhythmAccuracy, toneSteadiness, wordMatch, pitchCoverage, scoreMode, scoringVersion, timingShiftMs) " +
                    "VALUES (7, 1, 2000, 59000, 88, 0, 'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa', 0.91, 0.8, 0.7, 0.9, NULL, NULL, 0.95, 'MELODY', 4, 20)"
            )
            MIGRATION_3_4.migrate(this)
        }
        migrated.query("SELECT score, pitchAccuracy, scoringVersion, pitchConfidence, noteBreakdown, referenceId, referenceVersion FROM performances WHERE id = 7").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(88, cursor.getInt(0))
            assertEquals(0.91, cursor.getDouble(1), 0.0001)
            assertEquals(4, cursor.getInt(2))
            assertTrue(cursor.isNull(3))
            assertTrue(cursor.isNull(4))
            assertTrue(cursor.isNull(5))
            assertTrue(cursor.isNull(6))
        }
        migrated.query("SELECT songId, version, source, status, melodyData FROM song_references WHERE songId = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1, cursor.getLong(0))
            assertEquals(1, cursor.getInt(1))
            assertEquals("MIDI", cursor.getString(2))
            assertEquals("APPROVED", cursor.getString(3))
            assertEquals("0,500,60", cursor.getString(4))
        }
        migrated.execSQL("INSERT INTO song_references (songId, version, melodyData, source, status, confidence, authorName, createdAt) VALUES (1, 2, '0,400,62', 'MANUAL', 'DRAFT', 0.9, 'Автор', 4000)")
        migrated.query("SELECT COUNT(*) FROM song_references WHERE songId = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(2, cursor.getInt(0))
        }
        migrated.query("PRAGMA foreign_key_check").use { cursor -> assertFalse(cursor.moveToFirst()) }
        migrated.execSQL("DELETE FROM songs WHERE id = 1")
        migrated.query("SELECT COUNT(*) FROM song_references").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        migrated.close()
    }

    private companion object {
        const val DB_NAME = "migration-test"
    }
}
