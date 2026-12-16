package com.example.karaokestudio.domain.scoring

import java.util.Locale

object NoteBreakdownCodec {

    private const val PREFIX = "N1|"
    private const val MAX_ITEMS = 5_000

    fun encode(items: List<NoteScore>): String? {
        if (items.isEmpty()) return null
        val rows = items.take(MAX_ITEMS).joinToString(";") { item ->
            listOf(
                item.referenceMidi.toString(),
                item.startMs.toString(),
                item.endMs.toString(),
                item.accuracy?.coerceIn(0f, 1f)?.let { String.format(Locale.ROOT, "%.4f", it) } ?: "-",
                item.averageCents?.toString() ?: "-",
                item.timingErrorMs?.toString() ?: "-",
                item.detectedFrames.coerceAtLeast(0).toString()
            ).joinToString(",")
        }
        return PREFIX + rows
    }

    fun decode(encoded: String?): List<NoteScore> {
        if (encoded.isNullOrBlank() || !encoded.startsWith(PREFIX)) return emptyList()
        return encoded.removePrefix(PREFIX).split(';').asSequence().take(MAX_ITEMS).mapNotNull { row ->
            val fields = row.split(',')
            if (fields.size != 7) return@mapNotNull null
            val midi = fields[0].toIntOrNull() ?: return@mapNotNull null
            val start = fields[1].toLongOrNull() ?: return@mapNotNull null
            val end = fields[2].toLongOrNull() ?: return@mapNotNull null
            val accuracy = fields[3].takeUnless { it == "-" }?.toFloatOrNull()?.takeIf { it in 0f..1f }
            val cents = fields[4].takeUnless { it == "-" }?.toIntOrNull()
            val timing = fields[5].takeUnless { it == "-" }?.toLongOrNull()
            val detected = fields[6].toIntOrNull()?.coerceAtLeast(0) ?: return@mapNotNull null
            if (midi !in 0..127 || start < 0 || end <= start) return@mapNotNull null
            NoteScore(midi, start, end, accuracy, cents, timing, detected)
        }.toList()
    }
}
