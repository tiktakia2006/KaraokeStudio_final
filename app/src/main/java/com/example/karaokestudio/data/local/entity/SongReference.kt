package com.example.karaokestudio.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "song_references",
    foreignKeys = [
        ForeignKey(
            entity = Song::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("songId"),
        Index(value = ["songId", "version"], unique = true),
        Index(value = ["songId", "status"])
    ]
)
data class SongReference(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: Long,
    val version: Int,
    val melodyData: String,
    val source: String = SOURCE_VOICE_CAPTURE,
    val status: String = STATUS_DRAFT,
    val confidence: Float? = null,
    val authorName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val approvedAt: Long? = null
) {
    companion object {
        const val SOURCE_VOICE_CAPTURE = "VOICE_CAPTURE"
        const val SOURCE_MIDI = "MIDI"
        const val SOURCE_MANUAL = "MANUAL"

        const val STATUS_DRAFT = "DRAFT"
        const val STATUS_APPROVED = "APPROVED"
        const val STATUS_ARCHIVED = "ARCHIVED"
    }
}
