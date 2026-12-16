package com.example.karaokestudio.domain.melody

object MidiMelodyParser {

    enum class Failure { NOT_MIDI, UNSUPPORTED_FORMAT, UNSUPPORTED_TIMING, NO_NOTES, TOO_MANY_NOTES }

    class Candidate(
        val trackNumber: Int,
        val name: String,
        val melody: ReferenceMelody,
        val lowestMidi: Int,
        val highestMidi: Int,
        val polyphony: Double
    ) {
        val noteCount: Int get() = melody.notes.size
    }

    sealed interface Analysis {
        data class Ready(val candidates: List<Candidate>) : Analysis
        data class Error(val reason: Failure) : Analysis
    }

    sealed interface Result {
        data class Success(val melody: ReferenceMelody) : Result
        data class Error(val reason: Failure) : Result
    }

    const val MAX_BYTES = 1_000_000

    private const val DRUM_CHANNEL = 9
    private const val MIN_NOTE_MS = 60L
    private const val DEFAULT_TEMPO = 500_000L
    private const val MIN_CANDIDATE_NOTES = 2
    private const val MAX_CANDIDATES = 8
    private const val MAX_HEADER = 1_000
    private const val MAX_RAW_NOTES = 20_000
    private const val HEADER_ID = 0x4D546864L
    private const val TRACK_ID = 0x4D54726BL

    private class RawNote(val track: Int, val group: Int, val startTick: Long, val endTick: Long, val midi: Int)
    private class TooManyNotesException : RuntimeException()

    private class Reader(val data: ByteArray, var position: Int, val end: Int) {
        fun hasMore(): Boolean = position < end

        fun byte(): Int {
            if (position >= end) throw IllegalStateException("eof")
            return data[position++].toInt() and 0xFF
        }

        fun skip(count: Int) {
            if (count < 0 || position + count > end) throw IllegalStateException("eof")
            position += count
        }

        fun bytes(count: Int): ByteArray {
            if (count < 0 || position + count > end) throw IllegalStateException("eof")
            val result = data.copyOfRange(position, position + count)
            position += count
            return result
        }

        fun variableLength(): Long {
            var value = 0L
            repeat(4) {
                val next = byte()
                value = (value shl 7) or (next and 0x7F).toLong()
                if (next and 0x80 == 0) return value
            }
            throw IllegalStateException("bad length")
        }

        fun int16(): Int = (byte() shl 8) or byte()

        fun int32(): Long = (int16().toLong() shl 16) or int16().toLong()
    }

    fun parse(bytes: ByteArray): Result = when (val analysis = analyze(bytes)) {
        is Analysis.Error -> Result.Error(analysis.reason)
        is Analysis.Ready -> Result.Success(analysis.candidates.first().melody)
    }

    fun analyze(bytes: ByteArray): Analysis {
        if (bytes.size < 14 || bytes.size > MAX_BYTES) return Analysis.Error(Failure.NOT_MIDI)
        return try {
            read(bytes)
        } catch (e: TooManyNotesException) {
            Analysis.Error(Failure.TOO_MANY_NOTES)
        } catch (e: RuntimeException) {
            Analysis.Error(Failure.NOT_MIDI)
        }
    }

    private fun read(bytes: ByteArray): Analysis {
        val header = Reader(bytes, 0, bytes.size)
        if (header.int32() != HEADER_ID) return Analysis.Error(Failure.NOT_MIDI)
        val headerLength = header.int32()
        if (headerLength < 6 || headerLength > MAX_HEADER) return Analysis.Error(Failure.NOT_MIDI)
        val format = header.int16()
        if (format > 1) return Analysis.Error(Failure.UNSUPPORTED_FORMAT)
        val trackCount = header.int16()
        val division = header.int16()
        if (division and 0x8000 != 0 || division == 0) return Analysis.Error(Failure.UNSUPPORTED_TIMING)
        if (format == 0 && trackCount != 1) return Analysis.Error(Failure.NOT_MIDI)
        if (trackCount !in 1..1_024 || header.position.toLong() + headerLength > bytes.size) {
            return Analysis.Error(Failure.NOT_MIDI)
        }
        header.skip(headerLength.toInt() - 6)

        val notes = ArrayList<RawNote>()
        val tempos = ArrayList<LongArray>()
        val names = HashMap<Int, String>()
        var track = 0
        while (header.hasMore() && track < trackCount) {
            if (header.position + 8 > bytes.size) break
            val id = header.int32()
            val length = header.int32()
            if (id != TRACK_ID || length < 0 || length > bytes.size.toLong() - header.position) {
                return Analysis.Error(Failure.NOT_MIDI)
            }
            val chunkEnd = (header.position.toLong() + length).toInt()
            readTrack(Reader(bytes, header.position, chunkEnd), track, notes, tempos, names)
            header.position = chunkEnd
            track++
        }
        if (track != trackCount) return Analysis.Error(Failure.NOT_MIDI)
        if (notes.isEmpty()) return Analysis.Error(Failure.NO_NOTES)

        val converter = TickConverter(division, tempos)
        val candidates = ArrayList<Pair<Double, Candidate>>()
        for (group in notes.groupBy { it.group }.values) {
            val ordered = group.sortedBy { it.startTick }
            val timed = ordered.mapNotNull { raw ->
                val start = converter.toMs(raw.startTick)
                val end = converter.toMs(raw.endTick)
                if (end - start < MIN_NOTE_MS) null else MelodyNote(start, end, raw.midi)
            }
            val melody = ReferenceMelody(timed)
            if (melody.notes.size < MIN_CANDIDATE_NOTES) continue
            var overlapping = 0
            var furthestEnd = Long.MIN_VALUE
            for (note in ordered) {
                if (note.startTick < furthestEnd) overlapping++
                furthestEnd = maxOf(furthestEnd, note.endTick)
            }
            val polyphony = if (ordered.size > 1) overlapping.toDouble() / (ordered.size - 1) else 0.0
            val mean = ordered.sumOf { it.midi }.toDouble() / ordered.size
            val rangeBonus = if (mean in 48.0..84.0) 1.0 else 0.5
            val score = melody.notes.size * (1.0 - 0.9 * polyphony) * rangeBonus
            val candidate = Candidate(
                trackNumber = ordered.first().track + 1,
                name = names[ordered.first().track].orEmpty(),
                melody = melody,
                lowestMidi = ordered.minOf { it.midi },
                highestMidi = ordered.maxOf { it.midi },
                polyphony = polyphony
            )
            candidates.add(score to candidate)
        }
        if (candidates.isEmpty()) return Analysis.Error(Failure.NO_NOTES)
        val ranked = candidates.sortedByDescending { it.first }.map { it.second }.take(MAX_CANDIDATES)
        val supported = ranked.filter { it.noteCount <= ReferenceMelody.MAX_NOTES }
        if (supported.isEmpty()) return Analysis.Error(Failure.TOO_MANY_NOTES)
        return Analysis.Ready(supported)
    }

    private fun readTrack(
        reader: Reader,
        track: Int,
        notes: MutableList<RawNote>,
        tempos: MutableList<LongArray>,
        names: MutableMap<Int, String>
    ) {
        var tick = 0L
        var running = 0
        val open = HashMap<Int, Long>()
        while (reader.hasMore()) {
            tick += reader.variableLength()
            val first = reader.byte()
            when {
                first == 0xFF -> {
                    val type = reader.byte()
                    val length = reader.variableLength().toInt()
                    when {
                        type == 0x51 && length == 3 -> {
                            val tempo = (reader.byte().toLong() shl 16) or (reader.byte().toLong() shl 8) or reader.byte().toLong()
                            if (tempo <= 0L) throw IllegalStateException("invalid tempo")
                            tempos.add(longArrayOf(tick, tempo))
                        }
                        type == 0x03 && length in 1..64 && !names.containsKey(track) ->
                            names[track] = String(reader.bytes(length), Charsets.ISO_8859_1).filter { it.code in 32..126 }.trim()
                        else -> reader.skip(length)
                    }
                    if (type == 0x2F) break
                }
                first == 0xF0 || first == 0xF7 -> reader.skip(reader.variableLength().toInt())
                else -> {
                    val status: Int
                    if (first >= 0x80) {
                        status = first
                        if (status < 0xF0) running = status
                    } else {
                        if (running == 0) throw IllegalStateException("running status")
                        status = running
                        reader.position--
                    }
                    if (status !in 0x80..0xEF) throw IllegalStateException("unsupported status")
                    val kind = status and 0xF0
                    val channel = status and 0x0F
                    val data1 = reader.byte()
                    val data2 = if (kind == 0xC0 || kind == 0xD0) 0 else reader.byte()
                    if (data1 >= 0x80 || data2 >= 0x80) throw IllegalStateException("invalid channel data")
                    val key = (track shl 11) or (channel shl 7) or data1
                    val group = (track shl 4) or channel
                    if (kind == 0x90 && data2 > 0) {
                        if (channel != DRUM_CHANNEL && !open.containsKey(key)) open[key] = tick
                    } else if (kind == 0x80 || (kind == 0x90 && data2 == 0)) {
                        val started = open.remove(key)
                        if (started != null) {
                            if (notes.size >= MAX_RAW_NOTES) throw TooManyNotesException()
                            notes.add(RawNote(track, group, started, tick, data1))
                        }
                    }
                }
            }
        }
        for ((key, started) in open) {
            val midi = key and 0x7F
            val channel = (key shr 7) and 0x0F
            if (notes.size >= MAX_RAW_NOTES) throw TooManyNotesException()
            notes.add(RawNote(track, (track shl 4) or channel, started, tick, midi))
        }
    }

    private class TickConverter(private val division: Int, raw: List<LongArray>) {
        private val changes: List<LongArray> = run {
            val sorted = raw.sortedBy { it[0] }
            val result = ArrayList<LongArray>()
            if (sorted.isEmpty() || sorted.first()[0] > 0) result.add(longArrayOf(0L, DEFAULT_TEMPO))
            result.addAll(sorted)
            result
        }

        fun toMs(tick: Long): Long {
            var elapsedMicros = 0.0
            for (index in changes.indices) {
                val from = changes[index][0]
                val tempo = changes[index][1]
                val until = if (index + 1 < changes.size) minOf(changes[index + 1][0], tick) else tick
                if (until > from) elapsedMicros += (until - from).toDouble() * tempo / division
                if (index + 1 >= changes.size || changes[index + 1][0] >= tick) break
            }
            return Math.round(elapsedMicros / 1000.0)
        }
    }
}
