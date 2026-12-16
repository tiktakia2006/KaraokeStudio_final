package com.example.karaokestudio.audio

import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MicCalibrator(
    private val recorderFactory: () -> VoiceRecorder,
    private val cacheDir: File
) {

    suspend fun sample(durationMs: Long = SAMPLE_MS): List<Int> {
        val recorder = recorderFactory()
        val file = File.createTempFile("calibration", ".wav", cacheDir)
        val started = withContext(Dispatchers.IO) { recorder.start(file) }
        if (!started) {
            file.delete()
            throw IOException("microphone did not start")
        }
        val levels = ArrayList<Int>()
        try {
            delay(WARM_UP_MS)
            recorder.maxAmplitude()
            repeat((durationMs / TICK_MS).toInt()) {
                delay(TICK_MS)
                levels.add(recorder.maxAmplitude())
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                recorder.cancel()
                file.delete()
            }
        }
        return levels
    }

    companion object {
        const val SAMPLE_MS = 3_000L
        private const val WARM_UP_MS = 200L
        private const val TICK_MS = 100L
    }
}
