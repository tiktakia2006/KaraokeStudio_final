package com.example.karaokestudio.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE songs ADD COLUMN slug TEXT")
        db.execSQL("ALTER TABLE songs ADD COLUMN remoteUpdatedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE songs SET slug = substr(audioSource, 6) WHERE isDemo = 1 AND audioSource LIKE 'demo:%'")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_songs_slug ON songs (slug)")

        db.execSQL("ALTER TABLE performances ADD COLUMN clientId TEXT NOT NULL DEFAULT ''")
        db.execSQL("UPDATE performances SET clientId = lower(hex(randomblob(16)))")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_performances_clientId ON performances (clientId)")

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS sync_outbox (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "type TEXT NOT NULL, " +
                "entityKey TEXT NOT NULL, " +
                "op TEXT NOT NULL, " +
                "changedAt INTEGER NOT NULL, " +
                "attempts INTEGER NOT NULL)"
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_sync_outbox_type_entityKey ON sync_outbox (type, entityKey)")
    }
}

val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE performances ADD COLUMN pitchAccuracy REAL")
        db.execSQL("ALTER TABLE performances ADD COLUMN voiceShare REAL")
        db.execSQL("ALTER TABLE performances ADD COLUMN lineMatch REAL")
        db.execSQL("ALTER TABLE performances ADD COLUMN rhythmAccuracy REAL")
        db.execSQL("ALTER TABLE performances ADD COLUMN toneSteadiness REAL")
        db.execSQL("ALTER TABLE performances ADD COLUMN wordMatch REAL")
        db.execSQL("ALTER TABLE performances ADD COLUMN pitchCoverage REAL")
        db.execSQL("ALTER TABLE performances ADD COLUMN scoreMode TEXT")
        db.execSQL("ALTER TABLE performances ADD COLUMN scoringVersion INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE performances ADD COLUMN timingShiftMs INTEGER")
        db.execSQL("ALTER TABLE songs ADD COLUMN melody TEXT")
        db.execSQL("ALTER TABLE songs ADD COLUMN lyricsOffsetMs INTEGER NOT NULL DEFAULT 0")
    }
}


val MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS song_references (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "songId INTEGER NOT NULL, " +
                "version INTEGER NOT NULL, " +
                "melodyData TEXT NOT NULL, " +
                "source TEXT NOT NULL, " +
                "status TEXT NOT NULL, " +
                "confidence REAL, " +
                "authorName TEXT NOT NULL, " +
                "createdAt INTEGER NOT NULL, " +
                "approvedAt INTEGER, " +
                "FOREIGN KEY(songId) REFERENCES songs(id) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_song_references_songId ON song_references (songId)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_song_references_songId_version ON song_references (songId, version)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_song_references_songId_status ON song_references (songId, status)")
        db.execSQL(
            "INSERT INTO song_references (songId, version, melodyData, source, status, confidence, authorName, createdAt, approvedAt) " +
                "SELECT id, 1, melody, 'MIDI', 'APPROVED', NULL, '', " +
                "CAST(strftime('%s','now') AS INTEGER) * 1000, " +
                "CAST(strftime('%s','now') AS INTEGER) * 1000 " +
                "FROM songs WHERE melody IS NOT NULL AND trim(melody) <> ''"
        )
        db.execSQL("ALTER TABLE performances ADD COLUMN pitchConfidence REAL")
        db.execSQL("ALTER TABLE performances ADD COLUMN noteBreakdown TEXT")
        db.execSQL("ALTER TABLE performances ADD COLUMN referenceId INTEGER")
        db.execSQL("ALTER TABLE performances ADD COLUMN referenceVersion INTEGER")
    }
}
