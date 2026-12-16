package com.example.karaokestudio.data

import com.example.karaokestudio.audio.DemoAudioGenerator
import com.example.karaokestudio.audio.WavInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class DemoAudioTest {

    private fun render(slug: String): ByteArray {
        val directory = File(System.getProperty("java.io.tmpdir"), "karaoke-demo-test-${System.nanoTime()}")
        val file = File(directory, "$slug.wav")
        try {
            DemoAudioGenerator.render(DemoAudioGenerator.presetFor(slug)!!, file)
            return file.readBytes()
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun everyPresetRendersAValidWaveFileOfTheDeclaredLength() {
        for (preset in DemoAudioGenerator.presets) {
            val bytes = render(preset.slug)
            val header = ByteBuffer.wrap(bytes, 0, 44).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(preset.slug, "RIFF", String(bytes, 0, 4))
            assertEquals(preset.slug, "WAVE", String(bytes, 8, 4))
            assertEquals(preset.slug, 22_050, header.getInt(24))
            assertEquals(preset.slug, 16, header.getShort(34).toInt())
            val dataSize = header.getInt(40)
            assertEquals(preset.slug, preset.seconds * 22_050 * 2, dataSize)
            assertEquals(preset.slug, 44 + dataSize, bytes.size)
        }
    }

    @Test
    fun wavInfoReportsTheRealDurationOfARenderedFile() {
        val preset = DemoAudioGenerator.presetFor("morning-wave")!!
        val directory = File(System.getProperty("java.io.tmpdir"), "karaoke-wav-info-${System.nanoTime()}")
        val file = File(directory, "x.wav")
        try {
            DemoAudioGenerator.render(preset, file)
            assertEquals(preset.seconds * 1000L, WavInfo.durationMs(file))
            file.writeBytes(ByteArray(10))
            assertEquals(0L, WavInfo.durationMs(file))
            assertEquals(0L, WavInfo.durationMs(File(directory, "missing.wav")))
            file.writeBytes(ByteArray(60) { 7 })
            assertEquals(0L, WavInfo.durationMs(file))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun theMixIsLoudEnoughNotClippedAndFadesOut() {
        val bytes = render("morning-wave")
        val samples = ByteBuffer.wrap(bytes, 44, bytes.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        var peak = 0
        for (i in 0 until samples.limit()) peak = maxOf(peak, abs(samples.get(i).toInt()))
        assertTrue("peak $peak", peak in 8_000..30_000)
        var tail = 0
        for (i in samples.limit() - 50 until samples.limit()) tail = maxOf(tail, abs(samples.get(i).toInt()))
        assertTrue("tail $tail", tail < 400)
    }

    @Test
    fun theGuideMelodyCanBeSwitchedOffAndOnlyChangesTheMix() {
        val preset = DemoAudioGenerator.presetFor("classic-twinkle")!!
        val directory = File(System.getProperty("java.io.tmpdir"), "karaoke-guide-${System.nanoTime()}")
        try {
            val loud = File(directory, "g100.wav")
            val quiet = File(directory, "g50.wav")
            val off = File(directory, "g0.wav")
            DemoAudioGenerator.render(preset, loud, 100)
            DemoAudioGenerator.render(preset, quiet, 50)
            DemoAudioGenerator.render(preset, off, 0)
            assertEquals(WavInfo.durationMs(loud), WavInfo.durationMs(off))
            assertTrue(!loud.readBytes().contentEquals(off.readBytes()))
            assertTrue(!loud.readBytes().contentEquals(quiet.readBytes()))
            fun energy(file: File): Double {
                val samples = ByteBuffer.wrap(file.readBytes(), 44, file.length().toInt() - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                var sum = 0.0
                for (i in 0 until samples.limit()) sum += samples.get(i).toDouble() * samples.get(i)
                return sum
            }
            assertTrue(energy(loud) > energy(quiet))
            assertTrue(energy(quiet) > energy(off) * 0.9)
        } finally {
            directory.deleteRecursively()
        }
    }
}
