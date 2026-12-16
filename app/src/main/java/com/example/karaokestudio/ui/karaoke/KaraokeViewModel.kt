package com.example.karaokestudio.ui.karaoke

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.karaokestudio.R
import com.example.karaokestudio.audio.AudioFileManager
import com.example.karaokestudio.audio.KaraokePlayer
import com.example.karaokestudio.audio.RecorderFailure
import com.example.karaokestudio.audio.VoiceRecorder
import com.example.karaokestudio.audio.WavInfo
import com.example.karaokestudio.audio.WordCheckState
import com.example.karaokestudio.audio.WordRecognizer
import com.example.karaokestudio.data.local.entity.Performance
import com.example.karaokestudio.data.local.entity.Recording
import com.example.karaokestudio.data.local.entity.Song
import com.example.karaokestudio.data.local.entity.SongReference
import com.example.karaokestudio.data.repository.PerformanceRepository
import com.example.karaokestudio.data.repository.SongRepository
import com.example.karaokestudio.data.repository.SongReferenceRepository
import com.example.karaokestudio.data.settings.AppSettings
import com.example.karaokestudio.data.settings.SettingsRepository
import com.example.karaokestudio.domain.lyrics.LrcParser
import com.example.karaokestudio.domain.lyrics.LyricLine
import com.example.karaokestudio.domain.lyrics.LyricsLanguage
import com.example.karaokestudio.domain.lyrics.LyricsTapSync
import com.example.karaokestudio.domain.lyrics.LyricsTiming
import com.example.karaokestudio.domain.lyrics.ReviewLine
import com.example.karaokestudio.domain.lyrics.SyllableCounter
import com.example.karaokestudio.domain.lyrics.WordMatcher
import com.example.karaokestudio.domain.lyrics.WordScore
import com.example.karaokestudio.domain.melody.MelodyCodec
import com.example.karaokestudio.domain.melody.MelodySources
import com.example.karaokestudio.domain.melody.ReferenceMelody
import com.example.karaokestudio.domain.melody.VoiceToMelody
import com.example.karaokestudio.domain.pitch.NoteMath
import com.example.karaokestudio.domain.pitch.MicSignalQuality
import com.example.karaokestudio.domain.pitch.PitchSmoother
import com.example.karaokestudio.domain.scoring.BleedEstimator
import com.example.karaokestudio.domain.scoring.LevelMeter
import com.example.karaokestudio.domain.scoring.LineAdherence
import com.example.karaokestudio.domain.scoring.MicHealth
import com.example.karaokestudio.domain.scoring.MicHealthMonitor
import com.example.karaokestudio.domain.scoring.NoiseFloorTracker
import com.example.karaokestudio.domain.scoring.ScoreCalculator
import com.example.karaokestudio.domain.scoring.NoteBreakdownCodec
import com.example.karaokestudio.domain.scoring.SyllableTracker
import com.example.karaokestudio.domain.scoring.VoiceSample
import com.example.karaokestudio.text.AppText
import com.example.karaokestudio.ui.navigation.ARG_SONG_ID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class KaraokePhase { LOADING, READY, COUNTDOWN, SINGING, PAUSED, SAVING, ERROR }

enum class MicIssue { NONE, SILENT, UNAVAILABLE, LOST }

data class ReferenceReview(
    val noteCount: Int,
    val range: String,
    val seconds: Int,
    val confidencePercent: Int?,
    val usable: Boolean,
    val encoded: String,
    val draftId: Long
)

data class KaraokeUiState(
    val phase: KaraokePhase = KaraokePhase.LOADING,
    val song: Song? = null,
    val lines: List<LyricLine> = emptyList(),
    val currentLine: Int = -1,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val countdown: Int = 0,
    val semitones: Int = 0,
    val speed: Float = 1f,
    val volume: Int = 100,
    val lyricsOffsetMs: Long = 0,
    val syncing: Boolean = false,
    val syncIndex: Int = 0,
    val syncTotal: Int = 0,
    val syncNext: String? = null,
    val syncReview: List<ReviewLine>? = null,
    val syncRetimingIndex: Int? = null,
    val referenceMode: Boolean = false,
    val canEditMelody: Boolean = false,
    val referenceReview: ReferenceReview? = null,
    val micEnabled: Boolean = false,
    val level: Float = 0f,
    val note: String? = null,
    val noteInKey: Boolean? = null,
    val targetNote: String? = null,
    val cents: Int? = null,
    val lineVerdicts: Map<Int, Float> = emptyMap(),
    val lineWords: Map<Int, WordScore> = emptyMap(),
    val wordCheck: WordCheckState = WordCheckState.OFF,
    val recognizedWords: String = "",
    val micIssue: MicIssue = MicIssue.NONE,
    val signalQuality: MicSignalQuality = MicSignalQuality(),
    val pitchClarity: Float = 0f,
    val monitoring: Boolean = false,
    val pitchScoring: Boolean = false,
    val lyricsSizeSp: Int = 26,
    val keepScreenOn: Boolean = true,
    val message: String? = null
)

sealed interface KaraokeEvent {
    data class Finished(val performanceId: Long) : KaraokeEvent
    data class Discarded(val reason: String) : KaraokeEvent
    data class Notice(val text: String) : KaraokeEvent
}

class KaraokeViewModel(
    savedStateHandle: SavedStateHandle,
    private val songRepository: SongRepository,
    private val performanceRepository: PerformanceRepository,
    private val referenceRepository: SongReferenceRepository,
    private val settingsRepository: SettingsRepository,
    private val audioFiles: AudioFileManager,
    private val player: KaraokePlayer,
    private val recorder: VoiceRecorder,
    private val wordRecognizer: WordRecognizer
) : ViewModel() {

    private val songId: Long = checkNotNull(savedStateHandle.get<Long>(ARG_SONG_ID))

    private val _state = MutableStateFlow(KaraokeUiState())
    val state: StateFlow<KaraokeUiState> = _state.asStateFlow()

    private val _events = Channel<KaraokeEvent>(Channel.BUFFERED)
    val events: Flow<KaraokeEvent> = _events.receiveAsFlow()

    private var settings = AppSettings()
    private var melody: ReferenceMelody? = null
    private var activeReference: SongReference? = null
    private var baseLines: List<LyricLine> = emptyList()
    private var syncTexts: List<String> = emptyList()
    private val syncTaps = ArrayList<Long>()
    private var syncPreviewJob: Job? = null
    private val samples = ArrayList<VoiceSample>()
    private val smoother = PitchSmoother()
    private val floorTracker = NoiseFloorTracker()
    private val bleedEstimator = BleedEstimator()
    private val syllableTracker = SyllableTracker()
    private val detectedSyllables = HashMap<Int, Int>()
    private val lineMatches = LinkedHashMap<Int, Float>()
    private var syllableLine = NO_LINE
    private val spoken = ArrayList<String>()
    private var utteranceStart = 0
    private val linePointer = HashMap<Int, Int>()
    private val wordScores = LinkedHashMap<Int, WordScore>()
    private var wordsFinalized = -1
    private val wordListener = object : WordRecognizer.Listener {
        override fun onWords(words: List<String>, isFinal: Boolean) {
            while (spoken.size > utteranceStart) spoken.removeAt(spoken.size - 1)
            spoken.addAll(words)
            _state.update { it.copy(recognizedWords = words.joinToString(" ").takeLast(MAX_RECOGNIZED_PREVIEW_CHARS)) }
            if (isFinal) utteranceStart = spoken.size
        }

        override fun onState(state: WordCheckState) {
            _state.update { it.copy(wordCheck = state) }
        }
    }
    private val healthMonitor = MicHealthMonitor()
    private var tickerJob: Job? = null
    private var countdownJob: Job? = null
    private var monitorJob: Job? = null
    private var startedAt = 0L

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            settings = settingsRepository.settings.first()
            val song = songRepository.get(songId)
            if (song == null) {
                fail(AppText.get(R.string.karaoke_song_missing))
                return@launch
            }
            activeReference = referenceRepository.approvedForSong(song.id)
            melody = MelodySources.resolve(song.audioSource, activeReference?.melodyData ?: song.melody)
            val uri = try {
                audioFiles.resolveAudio(song, settings.guidePercent)
            } catch (e: Exception) {
                null
            }
            if (uri == null) {
                fail(AppText.get(R.string.karaoke_audio_missing))
                return@launch
            }
            baseLines = LrcParser.parse(song.lyrics, song.durationMs)
            val lines = LyricsTiming.shift(baseLines, song.lyricsOffsetMs)
            _state.update {
                it.copy(
                    song = song,
                    pitchScoring = melody != null,
                    canEditMelody = !song.isDemo,
                    lines = lines,
                    lyricsOffsetMs = LyricsTiming.clamp(song.lyricsOffsetMs),
                    durationMs = song.durationMs,
                    lyricsSizeSp = settings.lyricsSizeSp,
                    keepScreenOn = settings.keepScreenOn,
                    volume = settings.musicVolume
                )
            }
            player.setVolume(settings.musicVolume / 100f)
            player.load(uri)
            val ready = withTimeoutOrNull(15_000) { player.state.first { it.isReady || it.error != null } }
            when {
                ready == null -> fail(AppText.get(R.string.karaoke_audio_timeout))
                ready.error != null -> fail(ready.error)
                else -> _state.update {
                    it.copy(
                        phase = KaraokePhase.READY,
                        durationMs = ready.durationMs.takeIf { d -> d > 0 } ?: song.durationMs
                    )
                }
            }
        }
    }

    fun reload() {
        wordRecognizer.stop()
        tickerJob?.cancel()
        countdownJob?.cancel()
        monitorJob?.cancel()
        monitorJob = null
        player.pause()
        cancelRecorder()
        _state.value = KaraokeUiState()
        load()
    }

    fun changeSemitones(delta: Int) {
        val value = (_state.value.semitones + delta).coerceIn(-6, 6)
        player.setTranspose(value)
        _state.update { it.copy(semitones = value) }
    }

    fun startSync() {
        val current = _state.value
        val song = current.song ?: return
        if (current.phase != KaraokePhase.READY) return
        val texts = LyricsTapSync.plainLines(song.lyrics)
        if (texts.isEmpty()) {
            _events.trySend(KaraokeEvent.Notice(AppText.get(R.string.sync_no_text)))
            return
        }
        syncTexts = texts
        syncTaps.clear()
        _state.update { it.copy(syncing = true, syncIndex = 0, syncTotal = texts.size, syncNext = texts.first()) }
        start(false)
    }

    fun startReference(micAvailable: Boolean) {
        val current = _state.value
        if (current.phase != KaraokePhase.READY) return
        if (!micAvailable) {
            _events.trySend(KaraokeEvent.Notice(AppText.get(R.string.reference_needs_mic)))
            return
        }
        _state.update { it.copy(referenceMode = true) }
        start(true)
    }

    private fun finishReference() {
        tickerJob?.cancel()
        player.pause()
        wordRecognizer.stop()
        _state.update { it.copy(phase = KaraokePhase.SAVING, level = 0f, referenceMode = false) }
        viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) { recorder.stop() }
                val analysis = try {
                    withContext(Dispatchers.Default) {
                        file?.let { WavInfo.readSamples(it) }?.let { VoiceToMelody.extract(it.samples, it.sampleRate) }
                    }
                } finally {
                    file?.let { withContext(Dispatchers.IO) { it.delete() } }
                }
                if (analysis == null || analysis.melody.isEmpty) {
                    _events.send(KaraokeEvent.Notice(AppText.get(R.string.reference_failed)))
                    reload()
                    return@launch
                }
                val encoded = MelodyCodec.encode(analysis.melody)
                val draftId = referenceRepository.saveDraft(
                    songId = songId,
                    melodyData = encoded,
                    confidence = analysis.confidence,
                    authorName = settings.nickname,
                    source = SongReference.SOURCE_VOICE_CAPTURE
                )
                val review = ReferenceReview(
                    noteCount = analysis.noteCount,
                    range = "${NoteMath.noteName(analysis.lowestMidi.toDouble())}–${NoteMath.noteName(analysis.highestMidi.toDouble())}",
                    seconds = (analysis.melody.lastEndMs / 1000).toInt(),
                    confidencePercent = (analysis.confidence * 100).roundToInt(),
                    usable = analysis.confidence >= VoiceToMelody.MIN_USABLE_CONFIDENCE,
                    encoded = encoded,
                    draftId = draftId
                )
                _state.update { it.copy(phase = KaraokePhase.READY, referenceReview = review) }
            } catch (e: Exception) {
                _events.send(KaraokeEvent.Notice(AppText.get(R.string.reference_failed)))
                reload()
            }
        }
    }

    fun confirmReference() {
        val review = _state.value.referenceReview ?: return
        val song = _state.value.song ?: return
        _state.update { it.copy(referenceReview = null, phase = KaraokePhase.SAVING) }
        viewModelScope.launch {
            try {
                val approved = referenceRepository.approveDraft(review.draftId)
                    ?: throw IllegalStateException("Reference draft could not be approved")
                songRepository.setMelody(song.id, approved.melodyData)
                activeReference = approved
                _events.send(KaraokeEvent.Notice(AppText.get(R.string.reference_saved, review.noteCount)))
            } catch (e: Exception) {
                _events.send(KaraokeEvent.Notice(AppText.get(R.string.add_save_failed)))
            }
            reload()
        }
    }

    fun melodyForEditing(): ReferenceMelody = melody ?: ReferenceMelody(emptyList())

    fun saveEditedMelody(edited: ReferenceMelody) {
        val song = _state.value.song ?: return
        if (edited.isEmpty) return
        _state.update { it.copy(phase = KaraokePhase.SAVING) }
        viewModelScope.launch {
            try {
                val encoded = MelodyCodec.encode(edited)
                val draftId = referenceRepository.saveDraft(
                    songId = song.id,
                    melodyData = encoded,
                    confidence = null,
                    authorName = settings.nickname,
                    source = SongReference.SOURCE_MANUAL
                )
                val approved = referenceRepository.approveDraft(draftId)
                    ?: throw IllegalStateException("Edited reference could not be approved")
                songRepository.setMelody(song.id, encoded)
                activeReference = approved
                _events.send(KaraokeEvent.Notice(AppText.get(R.string.editor_saved, edited.notes.size)))
            } catch (e: Exception) {
                _events.send(KaraokeEvent.Notice(AppText.get(R.string.add_save_failed)))
            }
            reload()
        }
    }

    fun updateReferenceMelody(edited: ReferenceMelody) {
        val review = _state.value.referenceReview ?: return
        if (edited.isEmpty) return
        val encoded = MelodyCodec.encode(edited)
        viewModelScope.launch {
            try {
                referenceRepository.updateDraft(review.draftId, encoded)
                _state.update {
                    it.copy(
                        referenceReview = review.copy(
                            noteCount = edited.notes.size,
                            range = "${NoteMath.noteName(edited.notes.minOf { n -> n.midi }.toDouble())}–${NoteMath.noteName(edited.notes.maxOf { n -> n.midi }.toDouble())}",
                            seconds = (edited.lastEndMs / 1000).toInt(),
                            confidencePercent = null,
                            usable = true,
                            encoded = encoded
                        )
                    )
                }
            } catch (e: Exception) {
                _events.send(KaraokeEvent.Notice(AppText.get(R.string.add_save_failed)))
            }
        }
    }

    fun saveReferenceDraft() {
        val review = _state.value.referenceReview ?: return
        _state.update { it.copy(referenceReview = null) }
        _events.trySend(KaraokeEvent.Notice(AppText.get(R.string.reference_draft_saved)))
        reload()
    }

    fun discardReference() {
        val review = _state.value.referenceReview ?: return
        _state.update { it.copy(referenceReview = null) }
        viewModelScope.launch {
            referenceRepository.deleteDraft(review.draftId)
            reload()
        }
    }

    fun tapSyncLine() {
        val current = _state.value
        if (!current.syncing || current.phase != KaraokePhase.SINGING) return
        if (syncTaps.size >= syncTexts.size) return
        syncTaps.add(player.currentPositionMs())
        val next = syncTaps.size
        _state.update { it.copy(syncIndex = next, syncNext = syncTexts.getOrNull(next)) }
        if (next >= syncTexts.size) finishSync()
    }

    private fun finishSync() {
        val song = _state.value.song ?: return
        tickerJob?.cancel()
        player.pause()
        val review = LyricsTapSync.review(syncTexts, syncTaps.toList(), song.durationMs, settings.syncReactionMs.toLong())
        _state.update { it.copy(phase = KaraokePhase.READY, level = 0f, syncing = false, syncReview = review) }
    }

    fun nudgeSyncLine(index: Int, deltaMs: Long) {
        val current = _state.value
        val review = current.syncReview ?: return
        val duration = current.song?.durationMs ?: return
        _state.update { it.copy(syncReview = LyricsTapSync.nudge(review, index, deltaMs, duration)) }
    }

    fun startRetimingSyncLine(index: Int) {
        val current = _state.value
        val line = current.syncReview?.getOrNull(index) ?: return
        syncPreviewJob?.cancel()
        _state.update { it.copy(syncRetimingIndex = index) }
        syncPreviewJob = viewModelScope.launch {
            player.seekTo(maxOf(0L, line.timeMs - SYNC_PREVIEW_LEAD_MS))
            player.play()
            while (isActive) {
                _state.update { it.copy(positionMs = player.currentPositionMs()) }
                delay(80L)
            }
        }
    }

    fun setRetimedSyncLine(index: Int) {
        val current = _state.value
        if (current.syncRetimingIndex != index) return
        val duration = current.song?.durationMs ?: return
        val review = current.syncReview ?: return
        val exactTime = (player.currentPositionMs() - settings.syncReactionMs).coerceAtLeast(0L)
        syncPreviewJob?.cancel()
        player.pause()
        _state.update {
            it.copy(
                syncReview = LyricsTapSync.setLineTime(review, index, exactTime, duration),
                syncRetimingIndex = null
            )
        }
    }

    fun cancelRetimingSyncLine() {
        syncPreviewJob?.cancel()
        player.pause()
        _state.update { it.copy(syncRetimingIndex = null) }
    }

    fun previewSyncLine(index: Int) {
        val line = _state.value.syncReview?.getOrNull(index) ?: return
        syncPreviewJob?.cancel()
        syncPreviewJob = viewModelScope.launch {
            player.seekTo(maxOf(0L, line.timeMs - SYNC_PREVIEW_LEAD_MS))
            player.play()
            delay(SYNC_PREVIEW_MS)
            player.pause()
        }
    }

    fun confirmSync() {
        val current = _state.value
        val review = current.syncReview ?: return
        val song = current.song ?: return
        syncPreviewJob?.cancel()
        player.pause()
        val lyrics = LyricsTapSync.toLrc(review, song.durationMs)
        val total = review.size
        _state.update { it.copy(syncReview = null, phase = KaraokePhase.SAVING) }
        viewModelScope.launch {
            try {
                songRepository.setLyrics(song.id, lyrics)
                _events.send(KaraokeEvent.Notice(AppText.get(R.string.sync_saved, total)))
            } catch (e: Exception) {
                _events.send(KaraokeEvent.Notice(AppText.get(R.string.add_save_failed)))
            }
            reload()
        }
    }

    fun cancelSync() {
        syncPreviewJob?.cancel()
        player.pause()
        _state.update { it.copy(syncReview = null, syncRetimingIndex = null) }
        restart()
    }

    fun changeLyricsOffset(deltaMs: Long) {
        if (_state.value.phase != KaraokePhase.READY) return
        val value = LyricsTiming.clamp(_state.value.lyricsOffsetMs + deltaMs)
        _state.update { it.copy(lyricsOffsetMs = value, lines = LyricsTiming.shift(baseLines, value)) }
        viewModelScope.launch { songRepository.setLyricsOffset(songId, value) }
    }

    fun setVolume(percent: Int) {
        val value = percent.coerceIn(0, 100)
        player.setVolume(value / 100f)
        _state.update { it.copy(volume = value) }
    }

    fun saveVolume(percent: Int) {
        viewModelScope.launch { settingsRepository.update { it.copy(musicVolume = percent.coerceIn(0, 100)) } }
    }

    fun changeSpeed(speed: Float) {
        player.setSpeed(speed)
        _state.update { it.copy(speed = speed) }
    }

    fun start(useMic: Boolean) {
        if (_state.value.phase != KaraokePhase.READY) return
        stopMonitoring()
        countdownJob = viewModelScope.launch {
            for (n in settings.countdownSeconds downTo 1) {
                _state.update { it.copy(phase = KaraokePhase.COUNTDOWN, countdown = n) }
                delay(1_000)
            }
            val started = useMic && startRecorder()
            if (!isActive) {
                if (started) cancelRecorder()
                return@launch
            }
            beginSinging(useMic, started)
        }
    }

    private suspend fun startRecorder(): Boolean {
        val file = audioFiles.newRecordingFile()
        recorder.voiceProcessing = settings.voiceProcessing
        return withContext(Dispatchers.IO + NonCancellable) { recorder.start(file) }
    }

    private fun cancelRecorder() {
        viewModelScope.launch(Dispatchers.IO + NonCancellable) { recorder.cancel() }
    }

    private fun beginSinging(useMic: Boolean, micStarted: Boolean) {
        var micOk = useMic
        var note: String? = null
        var issue = MicIssue.NONE
        if (useMic && !micStarted) {
            micOk = false
            issue = MicIssue.UNAVAILABLE
            note = AppText.get(R.string.karaoke_mic_unavailable)
        }
        resetMicTracking()
        if (micOk && settings.wordCheck) {
            val language = LyricsLanguage.resolve(settings.wordLanguage, _state.value.lines.joinToString(" ") { it.text })
            wordRecognizer.start(wordListener, language)
        }
        samples.clear()
        startedAt = System.currentTimeMillis()
        player.seekTo(0)
        player.play()
        _state.update {
            it.copy(
                phase = KaraokePhase.SINGING,
                countdown = 0,
                micEnabled = micOk,
                micIssue = issue,
                monitoring = false,
                lineVerdicts = emptyMap(),
                lineWords = emptyMap(),
                wordCheck = if (micOk && settings.wordCheck) it.wordCheck else WordCheckState.OFF,
                message = note,
                positionMs = 0,
                currentLine = -1
            )
        }
        startTicker()
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (isActive) {
                delay(ScoreCalculator.FRAME_MS)
                val playerState = player.state.value
                if (playerState.error != null) {
                    fail(playerState.error)
                    break
                }
                val current = _state.value
                val position = player.currentPositionMs()
                val frame = if (current.phase == KaraokePhase.SINGING && current.micEnabled) {
                    readMic(position, current.semitones, store = true)
                } else {
                    MicFrame()
                }
                val target = if (current.phase == KaraokePhase.SINGING && current.micEnabled) targetNoteAt(position, current.semitones) else null
                _state.update {
                    it.copy(
                        positionMs = position,
                        currentLine = LrcParser.indexAt(it.lines, position),
                        level = frame.level,
                        note = frame.note,
                        noteInKey = frame.noteInKey,
                        targetNote = target,
                        cents = frame.cents,
                        micIssue = if (it.micEnabled) frame.issue else it.micIssue,
                        signalQuality = frame.signal,
                        pitchClarity = frame.pitchClarity
                    )
                }
                if (playerState.ended) {
                    finish()
                    break
                }
            }
        }
    }

    private fun targetNoteAt(position: Long, semitones: Int): String? {
        val reference = melody ?: return null
        val note = reference.overlapping(position - TARGET_LAG_MS, position + 1).lastOrNull() ?: return null
        return NoteMath.noteName((note.midi + semitones).toDouble())
    }

    private class MicFrame(
        val level: Float = 0f,
        val note: String? = null,
        val noteInKey: Boolean? = null,
        val cents: Int? = null,
        val issue: MicIssue = MicIssue.NONE,
        val signal: MicSignalQuality = MicSignalQuality(),
        val pitchClarity: Float = 0f
    )

    private fun resetMicTracking() {
        smoother.reset()
        floorTracker.reset()
        bleedEstimator.reset()
        healthMonitor.reset()
        syllableTracker.reset()
        detectedSyllables.clear()
        lineMatches.clear()
        syllableLine = NO_LINE
        spoken.clear()
        utteranceStart = 0
        linePointer.clear()
        wordScores.clear()
        wordsFinalized = -1
        _state.update { it.copy(recognizedWords = "") }
    }

    private fun readMic(position: Long, semitones: Int, store: Boolean): MicFrame {
        val amplitude = recorder.maxAmplitude()
        val frames = recorder.drainEnvelope()
        val pitchHz = smoother.push(recorder.currentPitchHz())
        if (store && ScoreCalculator.isInstrumental(_state.value.lines, position, melody)) bleedEstimator.add(amplitude)
        val floor = maxOf(floorTracker.update(amplitude), bleedEstimator.estimate())
        val gate = ScoreCalculator.gateFor(ScoreCalculator.baseGate(settings.micSensitivity), floor)
        if (store) samples += VoiceSample(position, amplitude, pitchHz, floor, recorder.currentPitchClarity())
        val health = healthMonitor.update(amplitude)
        var note: String? = null
        var inKey: Boolean? = null
        var cents: Int? = null
        var trackedMidi = 0.0
        if (pitchHz > 0f && amplitude >= gate) {
            val midi = NoteMath.hzToMidi(pitchHz.toDouble())
            trackedMidi = midi
            note = NoteMath.noteName(midi)
            cents = NoteMath.centsOff(midi)
            if (store) inKey = melody?.let { reference -> ScoreCalculator.creditAt(reference, position, midi, semitones)?.let { it >= IN_TUNE_CREDIT } }
        }
        if (store) trackSyllables(frames, position, gate, trackedMidi)
        val issue = when {
            !recorder.isRunning -> if (recorder.failure == RecorderFailure.LOST) MicIssue.LOST else MicIssue.UNAVAILABLE
            health == MicHealth.SILENT -> MicIssue.SILENT
            else -> MicIssue.NONE
        }
        if (store && health == MicHealth.SILENT && _state.value.wordCheck == WordCheckState.LISTENING && wordRecognizer.heardWithin(CONFLICT_HEARD_MS)) {
            wordRecognizer.stop()
            _state.update { it.copy(wordCheck = WordCheckState.CONFLICT) }
        }
        return MicFrame(LevelMeter.fromAmplitude(amplitude), note, inKey, cents, issue, recorder.currentSignalQuality(), recorder.currentPitchClarity())
    }

    private fun trackSyllables(frames: IntArray, position: Long, gate: Int, midi: Double) {
        val index = LrcParser.indexAt(_state.value.lines, position - LINE_LAG_MS)
        if (index != syllableLine) {
            closeSyllableLine()
            syllableLine = index
            if (index >= 0) linePointer[index] = spoken.size
            finalizeWords(index - 2)
        }
        for (peak in frames) syllableTracker.feed(peak, gate, midi)
    }

    private fun closeSyllableLine() {
        val finished = syllableLine
        val count = syllableTracker.takeCount()
        val lines = _state.value.lines
        if (finished < 0 || finished >= lines.size) return
        val text = lines[finished].text
        if (text.isBlank()) return
        val total = (detectedSyllables[finished] ?: 0) + count
        detectedSyllables[finished] = total
        val match = LineAdherence.match(SyllableCounter.count(text), total) ?: return
        lineMatches[finished] = match
        _state.update { it.copy(lineVerdicts = lineMatches.toMap()) }
    }

    private fun finalizeWords(lastLine: Int) {
        val lines = _state.value.lines
        var changed = false
        while (wordsFinalized < lastLine) {
            wordsFinalized++
            val start = linePointer[wordsFinalized] ?: continue
            val end = linePointer[wordsFinalized + 2] ?: spoken.size
            val text = lines.getOrNull(wordsFinalized)?.text ?: continue
            val from = minOf(start, spoken.size)
            val to = maxOf(from, minOf(end, spoken.size))
            val score = WordMatcher.score(text, spoken.subList(from, to)) ?: continue
            wordScores[wordsFinalized] = score
            changed = true
        }
        if (changed) _state.update { it.copy(lineWords = wordScores.toMap()) }
    }

    private data class Adherence(val syllables: Float?, val words: Float?)

    private fun finalAdherence(): Adherence = Adherence(
        LineAdherence.average(lineMatches.values),
        LineAdherence.average(wordScores.values.map { it.ratio })
    )

    fun setMonitoring(enabled: Boolean) {
        if (enabled) startMonitoring() else stopMonitoring()
    }

    private fun startMonitoring() {
        if (_state.value.phase != KaraokePhase.READY || monitorJob != null) return
        monitorJob = viewModelScope.launch {
            val started = startRecorder()
            if (!isActive) {
                if (started) cancelRecorder()
                return@launch
            }
            if (!started) {
                monitorJob = null
                _state.update { it.copy(micIssue = MicIssue.UNAVAILABLE) }
                return@launch
            }
            resetMicTracking()
            _state.update { it.copy(monitoring = true, micIssue = MicIssue.NONE) }
            while (isActive) {
                delay(ScoreCalculator.FRAME_MS)
                val frame = readMic(0L, 0, store = false)
                _state.update {
                    it.copy(level = frame.level, note = frame.note, noteInKey = null, cents = frame.cents, micIssue = frame.issue, signalQuality = frame.signal, pitchClarity = frame.pitchClarity)
                }
            }
        }
    }

    private fun stopMonitoring() {
        val job = monitorJob
        monitorJob = null
        job?.cancel()
        if (_state.value.monitoring) cancelRecorder()
        _state.update {
            it.copy(monitoring = false, level = 0f, note = null, noteInKey = null, targetNote = null, cents = null, micIssue = MicIssue.NONE)
        }
    }

    fun togglePause() {
        val current = _state.value
        when (current.phase) {
            KaraokePhase.SINGING -> {
                player.pause()
                if (current.micEnabled) recorder.pause()
                smoother.reset()
                _state.update { it.copy(phase = KaraokePhase.PAUSED, level = 0f, note = null, noteInKey = null, targetNote = null, cents = null) }
            }
            KaraokePhase.PAUSED -> {
                player.play()
                if (current.micEnabled) recorder.resume()
                smoother.reset()
                _state.update { it.copy(phase = KaraokePhase.SINGING, note = null, noteInKey = null, targetNote = null, cents = null) }
            }
            else -> Unit
        }
    }

    fun pauseIfSinging() {
        if (_state.value.monitoring) stopMonitoring()
        when (_state.value.phase) {
            KaraokePhase.SINGING -> togglePause()
            KaraokePhase.COUNTDOWN -> abortCountdown()
            else -> Unit
        }
    }

    private fun abortCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        _state.update { it.copy(phase = KaraokePhase.READY, countdown = 0) }
    }

    fun restart() {
        wordRecognizer.stop()
        tickerJob?.cancel()
        countdownJob?.cancel()
        player.pause()
        player.seekTo(0)
        cancelRecorder()
        samples.clear()
        _state.update {
            it.copy(phase = KaraokePhase.READY, positionMs = 0, currentLine = -1, level = 0f, countdown = 0, message = null, syncing = false, syncIndex = 0, syncTotal = 0, syncNext = null, referenceMode = false, lineVerdicts = emptyMap(), lineWords = emptyMap(), wordCheck = WordCheckState.OFF, recognizedWords = "")
        }
    }

    fun finish() {
        val current = _state.value
        val song = current.song ?: return
        if (current.phase != KaraokePhase.SINGING && current.phase != KaraokePhase.PAUSED) return
        if (current.referenceMode) {
            finishReference()
            return
        }
        if (current.syncing) {
            finishSync()
            return
        }
        tickerJob?.cancel()
        player.pause()
        if (current.micEnabled) closeSyllableLine()
        finalizeWords(current.lines.size)
        wordRecognizer.stop()
        val adherence = finalAdherence()
        val playedMs = maxOf(player.currentPositionMs(), current.positionMs)
        _state.update { it.copy(phase = KaraokePhase.SAVING, level = 0f) }
        viewModelScope.launch { savePerformance(song, playedMs, current.lines, current.micEnabled, adherence) }
    }

    fun discard() {
        wordRecognizer.stop()
        tickerJob?.cancel()
        countdownJob?.cancel()
        player.pause()
        cancelRecorder()
        _events.trySend(KaraokeEvent.Discarded(""))
    }

    private suspend fun savePerformance(song: Song, playedMs: Long, lines: List<LyricLine>, micUsed: Boolean, adherence: Adherence) {
        val recordedFile = if (micUsed) withContext(Dispatchers.IO) { recorder.stop() } else null
        if (playedMs < MIN_SAVE_MS) {
            recordedFile?.delete()
            _events.send(KaraokeEvent.Discarded(AppText.get(R.string.karaoke_too_short, MIN_SAVE_MS / 1000)))
            return
        }
        val result = if (micUsed && samples.isNotEmpty()) {
            val threshold = ScoreCalculator.baseGate(settings.micSensitivity)
            val snapshot = samples.toList()
            withContext(Dispatchers.Default) { ScoreCalculator.calculate(snapshot, lines, threshold, melody, _state.value.semitones, adherence.syllables) }
        } else {
            null
        }
        val keepFile = recordedFile != null && settings.saveRecordings
        if (!keepFile) recordedFile?.delete()

        val performance = Performance(
            songId = song.id,
            performedAt = startedAt,
            durationMs = playedMs,
            score = result?.score,
            pitchAccuracy = result?.pitchAccuracy,
            voiceShare = result?.activeShare,
            lineMatch = if (result != null) adherence.syllables else null,
            wordMatch = if (result != null) adherence.words else null,
            pitchCoverage = result?.pitchCoverage,
            scoreMode = result?.mode?.name,
            scoringVersion = if (result != null) ScoreCalculator.VERSION else 0,
            timingShiftMs = result?.timingShiftMs,
            rhythmAccuracy = result?.rhythmAccuracy,
            toneSteadiness = result?.toneSteadiness,
            pitchConfidence = result?.pitchConfidence,
            noteBreakdown = result?.let { NoteBreakdownCodec.encode(it.noteScores) },
            referenceId = if (result?.mode?.name == "MELODY") activeReference?.id else null,
            referenceVersion = if (result?.mode?.name == "MELODY") activeReference?.version else null
        )
        val recording = if (keepFile && recordedFile != null) {
            Recording(
                performanceId = 0,
                filePath = recordedFile.absolutePath,
                sizeBytes = recordedFile.length(),
                durationMs = WavInfo.durationMs(recordedFile).takeIf { it > 0 } ?: playedMs,
                createdAt = System.currentTimeMillis()
            )
        } else {
            null
        }
        try {
            _events.send(KaraokeEvent.Finished(performanceRepository.save(performance, recording)))
        } catch (e: Exception) {
            recordedFile?.delete()
            fail(AppText.get(R.string.karaoke_save_failed, e.message ?: AppText.get(R.string.err_unknown_reason)))
        }
    }

    private fun fail(message: String) {
        wordRecognizer.stop()
        tickerJob?.cancel()
        countdownJob?.cancel()
        player.pause()
        cancelRecorder()
        _state.update { it.copy(phase = KaraokePhase.ERROR, message = message, level = 0f) }
    }

    override fun onCleared() {
        wordRecognizer.stop()
        tickerJob?.cancel()
        countdownJob?.cancel()
        monitorJob?.cancel()
        val releasing = recorder
        Thread { releasing.cancel() }.start()
        player.release()
        super.onCleared()
    }

    private companion object {
        const val MIN_SAVE_MS = 5_000L
        const val LINE_LAG_MS = 300L
        const val NO_LINE = -2
        const val TARGET_LAG_MS = 150L
        const val SYNC_PREVIEW_LEAD_MS = 1_500L
        const val SYNC_PREVIEW_MS = 6_000L
        const val CONFLICT_HEARD_MS = 1_500L
        const val MAX_RECOGNIZED_PREVIEW_CHARS = 100
        const val IN_TUNE_CREDIT = 0.7f
    }
}
