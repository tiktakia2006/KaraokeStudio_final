package com.example.karaokestudio.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.karaokestudio.data.local.entity.SongReference
import kotlinx.coroutines.flow.Flow

@Dao
abstract class SongReferenceDao {

    @Insert
    abstract suspend fun insert(reference: SongReference): Long

    @Update
    abstract suspend fun update(reference: SongReference)

    @Query("SELECT * FROM song_references WHERE id = :id LIMIT 1")
    abstract suspend fun getById(id: Long): SongReference?

    @Query("SELECT COALESCE(MAX(version), 0) + 1 FROM song_references WHERE songId = :songId")
    abstract suspend fun nextVersion(songId: Long): Int

    @Query("SELECT * FROM song_references WHERE songId = :songId ORDER BY version DESC")
    abstract fun observeForSong(songId: Long): Flow<List<SongReference>>

    @Query("SELECT * FROM song_references WHERE songId = :songId AND status = 'APPROVED' ORDER BY version DESC LIMIT 1")
    abstract suspend fun approvedForSong(songId: Long): SongReference?

    @Query("UPDATE song_references SET status = 'ARCHIVED' WHERE songId = :songId AND status = 'APPROVED'")
    abstract suspend fun archiveApproved(songId: Long)

    @Query("UPDATE song_references SET melodyData = :melodyData, confidence = :confidence WHERE id = :id AND status = 'DRAFT'")
    abstract suspend fun updateDraft(id: Long, melodyData: String, confidence: Float?)

    @Query("UPDATE song_references SET status = 'APPROVED', approvedAt = :approvedAt WHERE id = :id AND status = 'DRAFT'")
    abstract suspend fun markApproved(id: Long, approvedAt: Long): Int

    @Query("DELETE FROM song_references WHERE id = :id AND status != 'APPROVED'")
    abstract suspend fun deleteUnapproved(id: Long)

    @Transaction
    open suspend fun createDraft(
        songId: Long,
        melodyData: String,
        confidence: Float?,
        authorName: String,
        source: String
    ): Long {
        val version = nextVersion(songId)
        return insert(
            SongReference(
                songId = songId,
                version = version,
                melodyData = melodyData,
                confidence = confidence?.coerceIn(0f, 1f),
                authorName = authorName.trim().take(40),
                source = source
            )
        )
    }

    @Transaction
    open suspend fun approveDraft(id: Long, approvedAt: Long = System.currentTimeMillis()): SongReference? {
        val draft = getById(id) ?: return null
        if (draft.status != SongReference.STATUS_DRAFT) return null
        archiveApproved(draft.songId)
        if (markApproved(id, approvedAt) != 1) {
            throw IllegalStateException("reference draft changed during approval")
        }
        return getById(id)
    }
}
