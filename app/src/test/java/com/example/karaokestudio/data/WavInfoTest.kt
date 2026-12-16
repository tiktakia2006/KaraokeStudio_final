package com.example.karaokestudio.data

import com.example.karaokestudio.audio.WavInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavInfoTest {

    private fun wav(
        rate: Int = 16_000,
        channels: Int = 1,
        bits: Int = 16,
        seconds: Double = 1.0,
        extraChunk: Boolean = false,
        declaredData: Long? = null,
        format: Int = 1
    ): ByteArray {
        val frames = (rate * seconds).toInt()
        val data = ByteArray(frames * channels * bits / 8)
        for (i in 0 until frames) {
            val value = (i % 100 - 50).toShort()
            for (c in 0 until channels) {
                if (bits == 16) {
                    data[(i * channels + c) * 2] = (value.toInt() and 0xFF).toByte()
                    data[(i * channels + c) * 2 + 1] = (value.toInt() shr 8).toByte()
                }
            }
        }
        val out = ByteArrayOutputStream()
        fun int(v: Long) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v.toInt()).array()
        fun short(v: Int) = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v.toShort()).array()
        out.write("RIFF".toByteArray())
        out.write(int(0))
        out.write("WAVE".toByteArray())
        out.write("fmt ".toByteArray())
        out.write(int(16))
        out.write(short(format))
        out.write(short(channels))
        out.write(int(rate.toLong()))
        out.write(int(rate.toLong() * channels * bits / 8))
        out.write(short(channels * bits / 8))
        out.write(short(bits))
        if (extraChunk) {
            out.write("LIST".toByteArray())
            out.write(int(5))
            out.write(byteArrayOf(1, 2, 3, 4, 5, 0))
        }
        out.write("data".toByteArray())
        out.write(int(declaredData ?: data.size.toLong()))
        out.write(data)
        return out.toByteArray()
    }

    private fun file(bytes: ByteArray): File {
        val f = File(System.getProperty("java.io.tmpdir"), "karaoke-wav-${System.nanoTime()}.wav")
        f.writeBytes(bytes)
        return f
    }

    private fun <T> withFile(bytes: ByteArray, block: (File) -> T): T {
        val f = file(bytes)
        try {
            return block(f)
        } finally {
            f.delete()
        }
    }

    @Test
    fun aStandardRecordingReportsItsExactLength() {
        withFile(wav(seconds = 2.5)) { assertEquals(2_500L, WavInfo.durationMs(it)) }
    }

    @Test
    fun anExtraChunkBeforeTheDataIsSkippedAndPaddingIsRespected() {
        withFile(wav(extraChunk = true, seconds = 1.0)) {
            assertEquals(1_000L, WavInfo.durationMs(it))
            assertEquals(16_000, WavInfo.readSamples(it)!!.samples.size)
        }
    }

    @Test
    fun otherSampleRatesAndStereoAreMeasuredCorrectly() {
        withFile(wav(rate = 44_100, seconds = 2.0)) { assertEquals(2_000L, WavInfo.durationMs(it)) }
        withFile(wav(rate = 48_000, channels = 2, seconds = 1.5)) {
            assertEquals(1_500L, WavInfo.durationMs(it))
            assertEquals(72_000, WavInfo.readSamples(it)!!.samples.size)
        }
    }

    @Test
    fun aTruncatedFileIsMeasuredByWhatIsReallyThere() {
        val full = wav(seconds = 2.0)
        withFile(full.copyOf(full.size - 16_000)) { assertEquals(1_500L, WavInfo.durationMs(it)) }
    }

    @Test
    fun aZeroOrHugeDeclaredSizeFallsBackToTheFileSize() {
        withFile(wav(seconds = 1.0, declaredData = 0)) { assertEquals(1_000L, WavInfo.durationMs(it)) }
        withFile(wav(seconds = 1.0, declaredData = 0xFFFFFFFFL)) { assertEquals(1_000L, WavInfo.durationMs(it)) }
    }

    @Test
    fun unsupportedOrBrokenFilesReturnNothing() {
        withFile(wav(bits = 8, seconds = 1.0)) { assertEquals(0L, WavInfo.durationMs(it)) }
        withFile(wav(format = 3)) { assertEquals(0L, WavInfo.durationMs(it)) }
        withFile(ByteArray(10)) { assertEquals(0L, WavInfo.durationMs(it)) }
        withFile(ByteArray(300) { 9 }) { assertNull(WavInfo.readSamples(it)) }
        assertEquals(0L, WavInfo.durationMs(File("missing.wav")))
    }

    @Test
    fun readSamplesReturnsTheExactValues() {
        withFile(wav(rate = 8_000, seconds = 0.5)) {
            val pcm = WavInfo.readSamples(it)!!
            assertEquals(8_000, pcm.sampleRate)
            assertEquals(4_000, pcm.samples.size)
            assertEquals((-50).toShort(), pcm.samples[0])
            assertEquals(0.toShort(), pcm.samples[50])
            assertTrue(pcm.samples.all { s -> s in (-50).toShort()..49.toShort() })
        }
    }

    @Test
    fun readSamplesHonoursTheLengthLimit() {
        withFile(wav(rate = 8_000, seconds = 3.0)) {
            assertEquals(16_000, WavInfo.readSamples(it, maxSeconds = 2)!!.samples.size)
            assertNotNull(WavInfo.readSamples(it))
        }
    }
}
