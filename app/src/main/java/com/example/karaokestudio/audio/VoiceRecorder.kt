package com.example.karaokestudio.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioManager
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Process
import android.util.Log
import com.example.karaokestudio.domain.pitch.PitchDetector
import com.example.karaokestudio.domain.pitch.PitchFilter
import com.example.karaokestudio.domain.pitch.MicSignalQuality
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

enum class RecorderFailure { NONE, UNAVAILABLE, BLOCKED, LOST }

class VoiceRecorder(context: Context) {

    private val appContext = context.applicationContext
    private var record: AudioRecord? = null
    private var worker: Thread? = null
    private var output: File? = null
    private var sink: RandomAccessFile? = null
    private var effects: List<AudioEffect> = emptyList()
    private val sinkLock = Any()
    private val peak = AtomicInteger(0)
    private val envelope = ConcurrentLinkedQueue<Int>()

    @Volatile
    private var pitch = 0f

    @Volatile
    private var pitchClarity = 0f

    @Volatile
    private var signalQuality = MicSignalQuality()

    @Volatile
    private var resetAnalysis = false

    @Volatile
    private var running = false

    @Volatile
    private var paused = false

    @Volatile
    private var dataBytes = 0L

    @Volatile
    private var rate = PitchDetector.SAMPLE_RATE

    @Volatile
    private var selectedAudioSource = MediaRecorder.AudioSource.MIC

    @Volatile
    var failure: RecorderFailure = RecorderFailure.NONE
        private set

    @Volatile
    var voiceProcessing: Boolean = true

    val sampleRate: Int get() = rate

    val echoCancelled: Boolean get() = effects.any { it is AcousticEchoCanceler }

    val noiseSuppressed: Boolean get() = effects.any { it is NoiseSuppressor }

    val captureMode: String
        get() = when (selectedAudioSource) {
            MediaRecorder.AudioSource.UNPROCESSED -> "UNPROCESSED"
            MediaRecorder.AudioSource.VOICE_RECOGNITION -> "VOICE_RECOGNITION"
            MediaRecorder.AudioSource.MIC -> "MIC"
            else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && selectedAudioSource == MediaRecorder.AudioSource.VOICE_PERFORMANCE) "VOICE_PERFORMANCE" else "OTHER"
        }

    val isRunning: Boolean get() = running

    @Synchronized
    fun start(file: File): Boolean {
        cancel()
        failure = RecorderFailure.NONE
        var opened: AudioRecord? = null
        var openedRate = 0
        var openedSource = MediaRecorder.AudioSource.MIC
        search@ for (candidateRate in RATES) {
            for (candidateSource in sources()) {
                val candidate = open(candidateSource, candidateRate)
                if (candidate != null) {
                    opened = candidate
                    openedRate = candidateRate
                    openedSource = candidateSource
                    break@search
                }
            }
        }
        val source = opened
        if (source == null) {
            failure = RecorderFailure.UNAVAILABLE
            return false
        }
        var handle: RandomAccessFile? = null
        return try {
            file.parentFile?.mkdirs()
            val stream = RandomAccessFile(file, "rw")
            handle = stream
            stream.setLength(0)
            stream.write(wavHeader(0, openedRate))
            record = source
            sink = stream
            output = file
            dataBytes = 0
            paused = false
            rate = openedRate
            selectedAudioSource = openedSource
            pitch = 0f
            pitchClarity = 0f
            signalQuality = MicSignalQuality()
            resetAnalysis = false
            peak.set(0)
            envelope.clear()
            attachEffects(source, openedSource)
            source.startRecording()
            if (source.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw IllegalStateException("recording did not start")
            }
            running = true
            worker = Thread({ pump(source, stream, openedRate) }, "voice-recorder").also { it.start() }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Не вдалося почати запис", e)
            failure = RecorderFailure.BLOCKED
            running = false
            record = null
            sink = null
            output = null
            releaseEffects()
            source.release()
            try {
                handle?.close()
            } catch (ignored: IOException) {
                Log.w(TAG, "Файл запису не закрито", ignored)
            }
            file.delete()
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun open(audioSource: Int, sampleRate: Int): AudioRecord? {
        val minBuffer = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuffer <= 0) return null
        return try {
            val candidate = AudioRecord(
                audioSource,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, sampleRate)
            )
            if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                candidate
            } else {
                candidate.release()
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Джерело $audioSource на $sampleRate Гц недоступне", e)
            null
        }
    }

    private fun sources(): IntArray {
        val candidates = ArrayList<Int>(4)
        val manager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val supportsUnprocessed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
            manager?.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        if (supportsUnprocessed) candidates.add(MediaRecorder.AudioSource.UNPROCESSED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) candidates.add(MediaRecorder.AudioSource.VOICE_PERFORMANCE)
        candidates.add(MediaRecorder.AudioSource.VOICE_RECOGNITION)
        candidates.add(MediaRecorder.AudioSource.MIC)
        return candidates.distinct().toIntArray()
    }

    private fun attachEffects(source: AudioRecord, audioSource: Int) {
        releaseEffects()
        if (!voiceProcessing || audioSource == MediaRecorder.AudioSource.UNPROCESSED) return
        val attached = ArrayList<AudioEffect>(2)
        try {
            val session = source.audioSessionId
            if (AcousticEchoCanceler.isAvailable()) {
                AcousticEchoCanceler.create(session)?.let {
                    it.setEnabled(true)
                    attached.add(it)
                }
            }
            if (NoiseSuppressor.isAvailable()) {
                NoiseSuppressor.create(session)?.let {
                    it.setEnabled(true)
                    attached.add(it)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Ефекти мікрофона недоступні", e)
        }
        effects = attached
    }

    private fun releaseEffects() {
        for (effect in effects) {
            try {
                effect.release()
            } catch (e: Exception) {
                Log.w(TAG, "Ефект не звільнено", e)
            }
        }
        effects = emptyList()
    }

    fun maxAmplitude(): Int = peak.getAndSet(0)

    fun drainEnvelope(): IntArray {
        val drained = ArrayList<Int>()
        while (true) {
            val value = envelope.poll() ?: break
            drained.add(value)
        }
        return drained.toIntArray()
    }

    fun currentPitchHz(): Float = pitch

    fun currentPitchClarity(): Float = pitchClarity

    fun currentSignalQuality(): MicSignalQuality = signalQuality

    fun pause() {
        paused = true
        resetAnalysis = true
        pitch = 0f
        pitchClarity = 0f
        peak.set(0)
        envelope.clear()
    }

    fun resume() {
        resetAnalysis = true
        envelope.clear()
        pitch = 0f
        pitchClarity = 0f
        paused = false
    }

    @Synchronized
    fun stop(): File? {
        val active = record ?: return null
        val file = output
        val handle = sink
        val thread = worker
        val usedRate = rate
        record = null
        output = null
        sink = null
        worker = null
        running = false
        try {
            active.stop()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Запис уже зупинено", e)
        }
        thread?.let { finished ->
            finished.join(JOIN_MS)
            if (finished.isAlive) {
                finished.interrupt()
                finished.join(JOIN_MS)
            }
        }
        releaseEffects()
        active.release()
        pitch = 0f
        pitchClarity = 0f
        peak.set(0)
        envelope.clear()
        synchronized(sinkLock) {
            val bytes = dataBytes
            try {
                handle?.let {
                    it.seek(0)
                    it.write(wavHeader(bytes, usedRate))
                    it.close()
                }
            } catch (e: IOException) {
                Log.w(TAG, "Заголовок запису не оновлено", e)
            }
        }
        val bytes = dataBytes
        if (file != null && bytes >= usedRate.toLong()) return file
        file?.delete()
        return null
    }

    @Synchronized
    fun cancel() {
        stop()?.delete()
    }

    private fun pump(source: AudioRecord, target: RandomAccessFile, sampleRate: Int) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        val chunk = sampleRate / 10
        val buffer = ShortArray(chunk)
        val window = ShortArray(PitchDetector.frameSizeFor(sampleRate))
        val analysis = ShortArray(chunk)
        val filter = PitchFilter(sampleRate)
        val bytes = ByteBuffer.allocate(chunk * 2).order(ByteOrder.LITTLE_ENDIAN)
        var filled = 0
        try {
            while (running) {
                val count = source.read(buffer, 0, buffer.size)
                if (count < 0) {
                    if (running) {
                        failure = RecorderFailure.LOST
                        running = false
                    }
                    break
                }
                if (count == 0) continue
                if (paused) {
                    peak.set(0)
                    pitch = 0f
                    pitchClarity = 0f
                    envelope.clear()
                    if (resetAnalysis) {
                        window.fill(0)
                        filled = 0
                        filter.reset()
                        resetAnalysis = false
                    }
                    continue
                }
                if (resetAnalysis) {
                    window.fill(0)
                    filled = 0
                    filter.reset()
                    envelope.clear()
                    resetAnalysis = false
                    pitch = 0f
                    pitchClarity = 0f
                }
                signalQuality = MicSignalQuality.analyze(buffer, count)
                var max = 0
                for (i in 0 until count) {
                    val value = abs(buffer[i].toInt())
                    if (value > max) max = value
                }
                peak.set(maxOf(peak.get(), max))
                pushEnvelope(buffer, count, sampleRate)
                bytes.clear()
                bytes.asShortBuffer().put(buffer, 0, count)
                synchronized(sinkLock) {
                    if (!running) return
                    target.write(bytes.array(), 0, count * 2)
                    dataBytes += count * 2L
                }
                System.arraycopy(buffer, 0, analysis, 0, count)
                filter.process(analysis, count)
                val take = minOf(count, window.size)
                System.arraycopy(window, take, window, 0, window.size - take)
                System.arraycopy(analysis, count - take, window, window.size - take, take)
                filled = minOf(window.size, filled + take)
                if (filled >= window.size) {
                    val reading = PitchDetector.read(window, sampleRate)
                    pitch = reading.hz
                    pitchClarity = reading.clarity
                } else {
                    pitch = 0f
                    pitchClarity = 0f
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Збій під час запису", e)
            failure = RecorderFailure.LOST
            running = false
            pitch = 0f
            pitchClarity = 0f
        }
    }

    private fun pushEnvelope(samples: ShortArray, count: Int, sampleRate: Int) {
        val frame = sampleRate / FRAMES_PER_SECOND
        var offset = 0
        while (offset + frame <= count) {
            var framePeak = 0
            for (i in offset until offset + frame) {
                val value = abs(samples[i].toInt())
                if (value > framePeak) framePeak = value
            }
            envelope.add(framePeak)
            offset += frame
        }
        while (envelope.size > ENVELOPE_LIMIT) envelope.poll()
    }

    private fun wavHeader(dataSize: Long, sampleRate: Int): ByteArray =
        ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt((36 + dataSize).toInt())
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(dataSize.toInt())
        }.array()

    companion object {
        private val RATES = intArrayOf(16_000, 44_100, 48_000)
        private const val HEADER_SIZE = 44
        private const val FRAMES_PER_SECOND = 50
        private const val ENVELOPE_LIMIT = 500
        private const val JOIN_MS = 2_000L
        private const val TAG = "VoiceRecorder"
    }
}
