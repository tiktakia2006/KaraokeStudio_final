package com.example.karaokestudio.domain.melody

object MelodyCodec {

    fun encode(melody: ReferenceMelody): String =
        melody.notes.joinToString(";") { "${it.startMs},${it.durationMs},${it.midi}" }

    fun decode(text: String?): ReferenceMelody? {
        if (text.isNullOrBlank()) return null
        val parts = text.split(';')
        if (parts.size > ReferenceMelody.MAX_NOTES) return null
        val notes = ArrayList<MelodyNote>(parts.size)
        for (part in parts) {
            val fields = part.split(',')
            if (fields.size != 3) return null
            val start = fields[0].toLongOrNull() ?: return null
            val duration = fields[1].toLongOrNull() ?: return null
            val midi = fields[2].toIntOrNull() ?: return null
            notes.add(MelodyNote(start, start + duration, midi))
        }
        val melody = ReferenceMelody(notes)
        return if (melody.isEmpty) null else melody
    }
}
