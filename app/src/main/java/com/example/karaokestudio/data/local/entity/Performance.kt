package com.example.karaokestudio.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "performances",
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
        Index("performedAt"),
        Index(value = ["clientId"], unique = true)
    ]
)
data class Performance(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: Long,
    val performedAt: Long,
    val durationMs: Long,
    val score: Int? = null,
    val isDemo: Boolean = false,
    val clientId: String = UUID.randomUUID().toString(),
    val pitchAccuracy: Float? = null,
    val voiceShare: Float? = null,
    val lineMatch: Float? = null,
    val rhythmAccuracy: Float? = null,
    val toneSteadiness: Float? = null,
    val wordMatch: Float? = null,
    val pitchCoverage: Float? = null,
    val scoreMode: String? = null,
    val scoringVersion: Int = 0,
    val timingShiftMs: Long? = null,
    val pitchConfidence: Float? = null,
    val noteBreakdown: String? = null,
    val referenceId: Long? = null,
    val referenceVersion: Int? = null
)
