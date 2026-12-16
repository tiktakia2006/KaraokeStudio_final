package com.example.karaokestudio.data

import com.example.karaokestudio.domain.scoring.NoteBreakdownCodec
import com.example.karaokestudio.domain.scoring.NoteScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteBreakdownCodecTest {

    @Test
    fun encodingRoundTripsOptionalMeasurements() {
        val notes = listOf(
            NoteScore(60, 0, 500, 0.98f, -3, 12, 5),
            NoteScore(64, 500, 1_000, null, null, null, 0)
        )
        assertEquals(notes, NoteBreakdownCodec.decode(NoteBreakdownCodec.encode(notes)))
    }

    @Test
    fun invalidRowsAreSkippedWithoutCrashing() {
        val decoded = NoteBreakdownCodec.decode("N1|60,0,500,0.9,-4,20,3;bad;129,0,10,1,0,0,2")
        assertEquals(1, decoded.size)
        assertEquals(60, decoded.single().referenceMidi)
    }

    @Test
    fun invalidOptionalAccuracyIsIgnoredWithoutDiscardingTheNote() {
        val decoded = NoteBreakdownCodec.decode("N1|60,0,500,NaN,-4,20,3")
        assertEquals(1, decoded.size)
        assertEquals(null, decoded.single().accuracy)
        assertEquals(-4, decoded.single().averageCents)
    }

    @Test
    fun unknownVersionsReturnNoMeasurements() {
        assertTrue(NoteBreakdownCodec.decode("N2|60,0,500,1,0,0,2").isEmpty())
        assertTrue(NoteBreakdownCodec.decode(null).isEmpty())
    }
}
