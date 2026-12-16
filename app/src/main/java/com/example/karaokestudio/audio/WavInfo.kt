package com.example.karaokestudio.audio

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

object WavInfo {

    class Pcm(val samples: ShortArray, val sampleRate: Int)

    private class Layout(val sampleRate: Int, val channels: Int, val bits: Int, val dataOffset: Long, val dataBytes: Long)

    private const val BYTES_PER_SAMPLE = 2L
    private const val MAX_READ_SECONDS = 20 * 60
    private const val MAX_CHUNKS = 64
    private const val PCM_FORMAT = 1
    private const val EXTENSIBLE_FORMAT = 0xFFFE

    fun durationMs(file: File): Long {
        val layout = layoutOf(file) ?: return 0L
        if (layout.bits != 16) return 0L
        return layout.dataBytes * 1000L / (layout.sampleRate.toLong() * layout.channels * BYTES_PER_SAMPLE)
    }

    fun readSamples(file: File, maxSeconds: Int = MAX_READ_SECONDS): Pcm? {
        val layout = layoutOf(file) ?: return null
        if (layout.bits != 16) return null
        return try {
            RandomAccessFile(file, "r").use { handle ->
                val frameBytes = layout.channels * BYTES_PER_SAMPLE.toInt()
                val frames = minOf(layout.dataBytes / frameBytes, maxSeconds.toLong() * layout.sampleRate).toInt()
                val raw = ByteArray(frames * frameBytes)
                handle.seek(layout.dataOffset)
                handle.readFully(raw)
                val samples = ShortArray(frames) { frame ->
                    val at = frame * frameBytes
                    ((raw[at].toInt() and 0xFF) or (raw[at + 1].toInt() shl 8)).toShort()
                }
                Pcm(samples, layout.sampleRate)
            }
        } catch (e: IOException) {
            null
        }
    }

    private fun layoutOf(file: File): Layout? {
        if (!file.isFile || file.length() < MIN_BYTES) return null
        return try {
            RandomAccessFile(file, "r").use { handle ->
                val head = ByteArray(12)
                handle.readFully(head)
                if (String(head, 0, 4) != "RIFF" || String(head, 8, 4) != "WAVE") return null
                var rate = 0
                var channels = 0
                var bits = 0
                var format = 0
                var chunks = 0
                var position = 12L
                while (position + 8 <= file.length() && chunks < MAX_CHUNKS) {
                    handle.seek(position)
                    val header = ByteArray(8)
                    handle.readFully(header)
                    val id = String(header, 0, 4)
                    val declared = littleEndianInt(header, 4).toLong() and 0xFFFFFFFFL
                    val body = position + 8
                    if (id == "fmt " && declared >= 16 && body + 16 <= file.length()) {
                        val fmt = ByteArray(16)
                        handle.readFully(fmt)
                        format = littleEndianShort(fmt, 0)
                        channels = littleEndianShort(fmt, 2)
                        rate = littleEndianInt(fmt, 4)
                        bits = littleEndianShort(fmt, 14)
                    } else if (id == "data") {
                        if (rate <= 0 || channels <= 0 || (format != PCM_FORMAT && format != EXTENSIBLE_FORMAT)) return null
                        val available = file.length() - body
                        val bytes = if (declared == 0L || declared > available) available else declared
                        return Layout(rate, channels, bits, body, bytes)
                    }
                    position = body + declared + (declared and 1L)
                    chunks++
                }
                null
            }
        } catch (e: IOException) {
            null
        }
    }

    private const val MIN_BYTES = 44L

    private fun littleEndianInt(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)

    private fun littleEndianShort(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)
}
