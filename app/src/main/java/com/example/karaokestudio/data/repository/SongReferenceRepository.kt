package com.example.karaokestudio.data.repository

import com.example.karaokestudio.data.local.dao.SongReferenceDao
import com.example.karaokestudio.data.local.entity.SongReference
import kotlinx.coroutines.flow.Flow

class SongReferenceRepository(private val dao: SongReferenceDao) {

    private companion object {
        val ALLOWED_SOURCES = setOf(
            SongReference.SOURCE_VOICE_CAPTURE,
            SongReference.SOURCE_MIDI,
            SongReference.SOURCE_MANUAL
        )
    }

    fun observeForSong(songId: Long): Flow<List<SongReference>> = dao.observeForSong(songId)

    suspend fun approvedForSong(songId: Long): SongReference? = dao.approvedForSong(songId)

    suspend fun saveDraft(
        songId: Long,
        melodyData: String,
        confidence: Float?,
        authorName: String,
        source: String = SongReference.SOURCE_VOICE_CAPTURE
    ): Long {
        require(melodyData.isNotBlank()) { "reference melody is empty" }
        require(confidence == null || confidence.isFinite()) { "confidence is invalid" }
        require(source in ALLOWED_SOURCES) { "reference source is invalid" }
        return dao.createDraft(songId, melodyData, confidence?.coerceIn(0f, 1f), authorName, source)
    }

    suspend fun updateDraft(id: Long, melodyData: String, confidence: Float? = null) {
        require(melodyData.isNotBlank()) { "reference melody is empty" }
        require(confidence == null || confidence.isFinite()) { "confidence is invalid" }
        dao.updateDraft(id, melodyData, confidence?.coerceIn(0f, 1f))
    }

    suspend fun approveDraft(id: Long): SongReference? = dao.approveDraft(id)

    suspend fun createApproved(
        songId: Long,
        melodyData: String,
        authorName: String,
        source: String
    ): SongReference {
        val draftId = saveDraft(songId, melodyData, null, authorName, source)
        return approveDraft(draftId) ?: throw IllegalStateException("reference approval failed")
    }

    suspend fun deleteDraft(id: Long) = dao.deleteUnapproved(id)
}
