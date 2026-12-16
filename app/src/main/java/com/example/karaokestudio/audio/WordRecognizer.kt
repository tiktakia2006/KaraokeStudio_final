package com.example.karaokestudio.audio

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.example.karaokestudio.domain.lyrics.WordMatcher

enum class WordCheckState { OFF, LISTENING, UNAVAILABLE, ERROR, CONFLICT }

class WordRecognizer(context: Context) {

    interface Listener {
        fun onWords(words: List<String>, isFinal: Boolean)

        fun onState(state: WordCheckState)
    }

    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var listener: Listener? = null
    private var active = false
    private var failures = 0
    private var usingOnDevice = false
    private var fallbackAttempted = false
    private var restartScheduled = false

    @Volatile
    private var lastHeardAt = 0L

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(appContext)

    fun heardWithin(windowMs: Long): Boolean =
        active && lastHeardAt > 0 && SystemClock.elapsedRealtime() - lastHeardAt <= windowMs

    fun start(target: Listener, language: String = LANGUAGE): Boolean {
        stop()
        if (!isAvailable()) {
            target.onState(WordCheckState.UNAVAILABLE)
            return false
        }
        return try {
            listener = target
            active = true
            failures = 0
            fallbackAttempted = false
            lastHeardAt = 0
            languageTag = language
            val created = createPreferredRecognizer()
            created.setRecognitionListener(Callbacks(created))
            recognizer = created
            target.onState(WordCheckState.LISTENING)
            listen()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Розпізнавач мовлення не запущено", e)
            recognizer = null
            listener = null
            active = false
            target.onState(WordCheckState.ERROR)
            false
        }
    }

    fun stop() {
        active = false
        handler.removeCallbacksAndMessages(null)
        restartScheduled = false
        val current = recognizer
        recognizer = null
        listener = null
        usingOnDevice = false
        fallbackAttempted = false
        if (current != null) {
            try {
                current.cancel()
                current.destroy()
            } catch (e: Exception) {
                Log.w(TAG, "Розпізнавач мовлення не зупинено", e)
            }
        }
    }

    private var languageTag = LANGUAGE

    private fun createPreferredRecognizer(): SpeechRecognizer {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
        ) {
            try {
                val local = SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
                usingOnDevice = true
                return local
            } catch (e: Exception) {
                Log.w(TAG, "Локальний розпізнавач недоступний; використовується системний", e)
            }
        }
        usingOnDevice = false
        return SpeechRecognizer.createSpeechRecognizer(appContext)
    }

    private fun fallbackToSystemRecognizer(): Boolean {
        if (!active || !usingOnDevice || fallbackAttempted) return false
        fallbackAttempted = true
        val old = recognizer
        recognizer = null
        try {
            old?.cancel()
            old?.destroy()
            usingOnDevice = false
            val replacement = SpeechRecognizer.createSpeechRecognizer(appContext)
            replacement.setRecognitionListener(Callbacks(replacement))
            recognizer = replacement
            failures = 0
            restart(RESTART_MS)
            Log.i(TAG, "Локальний мовний пакет недоступний; перехід до системного розпізнавання")
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Не вдалося перейти до системного розпізнавача", e)
            return false
        }
    }

    private fun listen() {
        val current = recognizer ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, MAX_ALTERNATIVES)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
        }
        try {
            current.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Прослуховування не розпочато", e)
            giveUp()
        }
    }

    private fun restart(delayMs: Long) {
        if (!active || restartScheduled) return
        restartScheduled = true
        handler.postDelayed({
            restartScheduled = false
            if (active) listen()
        }, delayMs)
    }

    private fun giveUp() {
        val target = listener
        stop()
        target?.onState(WordCheckState.ERROR)
    }

    private fun deliver(bundle: Bundle?, isFinal: Boolean) {
        val alternatives = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: return
        if (alternatives.isEmpty()) return
        val confidence = bundle.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
        val bestIndex = if (confidence != null && confidence.size == alternatives.size) {
            confidence.indices
                .filter { confidence[it].isFinite() && confidence[it] >= 0f }
                .maxByOrNull { confidence[it] } ?: 0
        } else {
            0
        }
        val text = alternatives.getOrNull(bestIndex) ?: alternatives.first()
        val words = WordMatcher.words(text)
        if (words.isNotEmpty()) listener?.onWords(words, isFinal)
    }

    private fun isCurrent(owner: SpeechRecognizer): Boolean = active && recognizer === owner

    private inner class Callbacks(private val owner: SpeechRecognizer) : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (!isCurrent(owner)) return
            failures = 0
        }

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
            if (isCurrent(owner) && rmsdB >= HEARD_DB) lastHeardAt = SystemClock.elapsedRealtime()
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {}

        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(partialResults: Bundle?) {
            if (isCurrent(owner)) deliver(partialResults, false)
        }

        override fun onResults(results: Bundle?) {
            if (!isCurrent(owner)) return
            deliver(results, true)
            restart(RESTART_MS)
        }

        override fun onError(error: Int) {
            if (!isCurrent(owner)) return
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> restart(RESTART_MS)
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> restart(BUSY_MS)
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> giveUp()
                ERROR_LANGUAGE_NOT_SUPPORTED,
                ERROR_LANGUAGE_UNAVAILABLE -> if (!fallbackToSystemRecognizer()) giveUp()
                else -> {
                    failures++
                    if (failures > MAX_FAILURES) giveUp() else restart(BUSY_MS)
                }
            }
        }
    }

    companion object {
        const val LANGUAGE = "uk-UA"
        private const val TAG = "WordRecognizer"
        private const val RESTART_MS = 150L
        private const val BUSY_MS = 500L
        private const val MAX_FAILURES = 5
        private const val MAX_ALTERNATIVES = 3
        private const val HEARD_DB = 3f
        private const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        private const val ERROR_LANGUAGE_UNAVAILABLE = 13
    }
}
