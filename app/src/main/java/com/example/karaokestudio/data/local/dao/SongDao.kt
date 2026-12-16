package com.example.karaokestudio.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.karaokestudio.data.local.entity.Song
import kotlinx.coroutines.flow.Flow

@Dao
abstract class SongDao {

    @Query("SELECT * FROM songs ORDER BY id")
    abstract fun observeAll(): Flow<List<Song>>

    @Query("SELECT * FROM songs WHERE id = :id")
    abstract fun observeById(id: Long): Flow<Song?>

    @Query("SELECT * FROM songs WHERE id = :id")
    abstract suspend fun getById(id: Long): Song?

    @Query("SELECT * FROM songs WHERE slug = :slug")
    abstract suspend fun getBySlug(slug: String): Song?

    @Query("SELECT id FROM songs WHERE slug = :slug")
    abstract suspend fun idBySlug(slug: String): Long?

    @Query("SELECT slug FROM songs WHERE id = :id")
    abstract suspend fun slugById(id: Long): String?

    @Query("SELECT * FROM songs WHERE searchKey LIKE '%' || :query || '%' ORDER BY id")
    abstract fun search(query: String): Flow<List<Song>>

    @Query("SELECT COUNT(*) FROM songs")
    abstract suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM songs WHERE audioSource = :source")
    abstract suspend fun countByAudioSource(source: String): Int

    @Query("UPDATE songs SET audioSource = :source, durationMs = :durationMs WHERE id = :id")
    abstract suspend fun setAudio(id: Long, source: String, durationMs: Long)

    @Query("UPDATE songs SET coverSource = :source WHERE id = :id")
    abstract suspend fun setCover(id: Long, source: String?)

    @Query("SELECT COUNT(*) FROM songs WHERE coverSource = :source")
    abstract suspend fun countByCoverSource(source: String): Int

    @Query("UPDATE songs SET title = :title, artist = :artist, genre = :genre, searchKey = :searchKey WHERE id = :id")
    abstract suspend fun setDetails(id: Long, title: String, artist: String, genre: String, searchKey: String)

    @Query("UPDATE songs SET melody = :melody WHERE id = :id")
    abstract suspend fun setMelody(id: Long, melody: String?)

    @Query("UPDATE songs SET lyrics = :lyrics, lyricsOffsetMs = 0 WHERE id = :id")
    abstract suspend fun setLyrics(id: Long, lyrics: String)

    @Query("UPDATE songs SET lyricsOffsetMs = :offsetMs WHERE id = :id")
    abstract suspend fun setLyricsOffset(id: Long, offsetMs: Long)

    @Query("SELECT id FROM songs WHERE isDemo = 1 ORDER BY id")
    abstract suspend fun getDemoSongIds(): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAll(songs: List<Song>): List<Long>

    @Insert
    abstract suspend fun insert(song: Song): Long

    @Update
    abstract suspend fun update(song: Song)

    @Query("DELETE FROM songs WHERE id = :id")
    abstract suspend fun deleteById(id: Long)

    @Query("DELETE FROM songs WHERE slug = :slug")
    abstract suspend fun deleteBySlug(slug: String)

    @Query("SELECT * FROM songs WHERE isDemo = 0 ORDER BY id")
    abstract suspend fun getUserSongs(): List<Song>

    @Query("SELECT COUNT(*) FROM songs WHERE title = :title AND artist = :artist AND durationMs = :durationMs")
    abstract suspend fun countSame(title: String, artist: String, durationMs: Long): Int

    @Query("SELECT audioSource FROM songs WHERE isDemo = 0")
    abstract suspend fun getUserAudioSources(): List<String>

    @Query("SELECT coverSource FROM songs WHERE isDemo = 0 AND coverSource IS NOT NULL")
    abstract suspend fun getUserCoverSources(): List<String>

    @Query("SELECT COUNT(*) FROM songs WHERE slug IS NOT NULL")
    abstract suspend fun countCatalog(): Int

    @Transaction
    open suspend fun applyCatalog(upserts: List<Song>, deletedSlugs: List<String>) {
        for (incoming in upserts) {
            val slug = incoming.slug ?: continue
            val existing = getBySlug(slug)
            if (existing == null) {
                insert(incoming.copy(id = 0))
            } else {
                update(
                    incoming.copy(
                        id = existing.id,
                        coverSource = incoming.coverSource ?: existing.coverSource,
                        melody = existing.melody,
                        lyricsOffsetMs = existing.lyricsOffsetMs
                    )
                )
            }
        }
        for (slug in deletedSlugs) deleteBySlug(slug)
    }
}
