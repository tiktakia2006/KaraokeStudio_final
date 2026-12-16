package com.example.karaokestudio.ui.addsong

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.karaokestudio.R
import com.example.karaokestudio.audio.AudioFileManager
import com.example.karaokestudio.audio.ImportedAudio
import com.example.karaokestudio.data.local.entity.Song
import com.example.karaokestudio.data.local.entity.SongReference
import com.example.karaokestudio.data.online.LyricsOffer
import com.example.karaokestudio.data.online.MetadataResult
import com.example.karaokestudio.data.online.MetadataSuggestion
import com.example.karaokestudio.data.online.OnlineSearchRepository
import com.example.karaokestudio.data.remote.ApiErrorMessages
import com.example.karaokestudio.data.remote.ApiException
import com.example.karaokestudio.data.remote.SessionStore
import com.example.karaokestudio.data.repository.SongRepository
import com.example.karaokestudio.data.repository.SongReferenceRepository
import com.example.karaokestudio.domain.lyrics.LyricsTiming
import com.example.karaokestudio.domain.melody.MelodyCodec
import com.example.karaokestudio.domain.melody.MidiMelodyParser
import com.example.karaokestudio.domain.melody.ReferenceMelody
import com.example.karaokestudio.domain.pitch.NoteMath
import com.example.karaokestudio.text.AppText
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val DEFAULT_GENRE = "Власні"
private const val MAX_LYRICS_CHARS = 20_000
private const val UNKNOWN_ARTIST = "Невідомий виконавець"
private const val MIN_TEMPO_PERCENT = 90
private const val MAX_TEMPO_PERCENT = 110
private const val POLYPHONY_WARNING = 0.3
private const val LENGTH_SLACK_MS = 2_000L
private const val SHORT_MELODY_SHARE = 0.5

enum class OnlineBusy { NONE, LYRICS, METADATA }

data class MelodyTrackUi(val number: Int, val name: String, val noteCount: Int, val range: String, val seconds: Int)

data class AddSongUiState(
    val title: String = "",
    val artist: String = "",
    val genre: String = DEFAULT_GENRE,
    val lyrics: String = "",
    val audioName: String? = null,
    val audioDurationMs: Long = 0,
    val importing: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    val coverUrl: String? = null,
    val onlineAvailable: Boolean = false,
    val onlineHint: String? = null,
    val onlineBusy: OnlineBusy = OnlineBusy.NONE,
    val onlineError: String? = null,
    val metadata: MetadataResult? = null,
    val lyricsOffer: LyricsOffer? = null,
    val melodyNotes: Int = 0,
    val melodyTracks: List<MelodyTrackUi> = emptyList(),
    val melodyChoice: Int = 0,
    val melodyShiftMs: Long = 0,
    val melodyTempoPercent: Int = 100,
    val melodyWarnings: List<Int> = emptyList(),
    val audioSizeBytes: Long = 0,
    val duplicate: Boolean = false
) {
    val canSave: Boolean get() = title.isNotBlank() && audioName != null && !importing && !saving
}

sealed interface AddSongEvent {
    data class Saved(val songId: Long) : AddSongEvent
}

class AddSongViewModel(
    private val songRepository: SongRepository,
    private val referenceRepository: SongReferenceRepository,
    private val audioFiles: AudioFileManager,
    private val onlineRepository: OnlineSearchRepository,
    sessionStore: SessionStore
) : ViewModel() {

    private val _state = MutableStateFlow(AddSongUiState())
    val state: StateFlow<AddSongUiState> = _state.asStateFlow()

    private val _events = Channel<AddSongEvent>(Channel.BUFFERED)
    val events: Flow<AddSongEvent> = _events.receiveAsFlow()

    private var pending: ImportedAudio? = null
    private var pendingCover: File? = null
    private var melodyText: String? = null
    private var melodySource = SongReference.SOURCE_MIDI
    private var authorName = ""
    private var melodyCandidates: List<MidiMelodyParser.Candidate> = emptyList()
    private var saved = false

    init {
        viewModelScope.launch {
            sessionStore.state.collect { session ->
                authorName = session.nickname?.take(40).orEmpty()
                val available = session.signedIn && session.onlineFeatures
                val hint = when {
                    !session.onlineFeatures -> AppText.get(R.string.add_online_off)
                    !session.signedIn -> AppText.get(R.string.add_online_sign_in)
                    else -> null
                }
                _state.update { it.copy(onlineAvailable = available, onlineHint = hint) }
            }
        }
    }

    fun onTitleChange(value: String) {
        _state.update { it.copy(title = value.take(SongRepository.MAX_TITLE), error = null) }
        refreshDuplicate()
    }

    fun onArtistChange(value: String) {
        _state.update { it.copy(artist = value.take(60)) }
        refreshDuplicate()
    }

    private fun refreshDuplicate() {
        val current = _state.value
        if (current.audioDurationMs <= 0 || current.title.isBlank()) {
            _state.update { it.copy(duplicate = false) }
            return
        }
        viewModelScope.launch {
            val found = songRepository.exists(current.title.trim(), current.artist.trim().ifBlank { UNKNOWN_ARTIST }, current.audioDurationMs)
            _state.update { it.copy(duplicate = found) }
        }
    }

    fun onGenreChange(value: String) = _state.update { it.copy(genre = value.take(30)) }

    fun onLyricsChange(value: String) = _state.update { it.copy(lyrics = value.take(MAX_LYRICS_CHARS)) }

    fun onAudioPicked(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(importing = true, error = null) }
            try {
                val imported = audioFiles.importAudio(uri)
                pending?.file?.delete()
                pending = imported
                _state.update {
                    it.copy(
                        importing = false,
                        audioName = imported.displayName,
                        audioDurationMs = imported.durationMs,
                        audioSizeBytes = imported.file.length(),
                        title = it.title.ifBlank {
                            imported.displayName.substringBeforeLast('.').take(SongRepository.MAX_TITLE)
                        }
                    )
                }
                if (melodyCandidates.isNotEmpty()) applyMelody()
                refreshDuplicate()
            } catch (e: Exception) {
                _state.update { it.copy(importing = false, error = e.message ?: AppText.get(R.string.add_import_failed)) }
            }
        }
    }

    fun onCoverPicked(uri: Uri) {
        viewModelScope.launch {
            try {
                val imported = audioFiles.importCover(uri)
                val old = pendingCover
                pendingCover = imported
                old?.delete()
                _state.update { it.copy(coverUrl = Uri.fromFile(imported).toString(), error = null) }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: AppText.get(R.string.file_not_image)) }
            }
        }
    }

    fun onLyricsFilePicked(uri: Uri) {
        viewModelScope.launch {
            try {
                val text = audioFiles.readText(uri)
                _state.update { it.copy(lyrics = text.take(MAX_LYRICS_CHARS), error = null) }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: AppText.get(R.string.add_text_read_failed)) }
            }
        }
    }

    fun onMelodyPicked(uri: Uri) {
        viewModelScope.launch {
            try {
                val bytes = audioFiles.readBytes(uri, MidiMelodyParser.MAX_BYTES.toLong())
                when (val analysis = withContext(Dispatchers.Default) { MidiMelodyParser.analyze(bytes) }) {
                    is MidiMelodyParser.Analysis.Ready -> {
                        melodySource = SongReference.SOURCE_MIDI
                        melodyCandidates = analysis.candidates
                        _state.update {
                            it.copy(
                                melodyTracks = analysis.candidates.map { c -> MelodyTrackUi(c.trackNumber, c.name, c.noteCount, "${NoteMath.noteName(c.lowestMidi.toDouble())}–${NoteMath.noteName(c.highestMidi.toDouble())}", (c.melody.lastEndMs / 1000).toInt()) },
                                melodyChoice = 0,
                                melodyShiftMs = 0,
                                melodyTempoPercent = 100,
                                error = null
                            )
                        }
                        applyMelody()
                    }
                    is MidiMelodyParser.Analysis.Error -> _state.update { it.copy(error = melodyError(analysis.reason)) }
                }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: AppText.get(R.string.add_midi_read_failed)) }
            }
        }
    }

    fun chooseMelodyTrack(index: Int) {
        if (index !in melodyCandidates.indices) return
        _state.update { it.copy(melodyChoice = index) }
        applyMelody()
    }

    fun shiftMelody(deltaMs: Long) {
        if (melodyCandidates.isEmpty()) return
        _state.update { it.copy(melodyShiftMs = LyricsTiming.clamp(it.melodyShiftMs + deltaMs)) }
        applyMelody()
    }

    fun adjustMelodyTempo(deltaPercent: Int) {
        if (melodyCandidates.isEmpty()) return
        _state.update { it.copy(melodyTempoPercent = (it.melodyTempoPercent + deltaPercent).coerceIn(MIN_TEMPO_PERCENT, MAX_TEMPO_PERCENT)) }
        applyMelody()
    }

    fun melodyForEditing(): ReferenceMelody? = MelodyCodec.decode(melodyText)

    fun applyEditedMelody(melody: ReferenceMelody) {
        if (melody.isEmpty) return
        melodySource = SongReference.SOURCE_MANUAL
        melodyText = MelodyCodec.encode(melody)
        _state.update { it.copy(melodyNotes = melody.notes.size, melodyWarnings = emptyList()) }
    }

    fun clearMelody() {
        melodyText = null
        melodySource = SongReference.SOURCE_MIDI
        melodyCandidates = emptyList()
        _state.update { it.copy(melodyNotes = 0, melodyTracks = emptyList(), melodyChoice = 0, melodyShiftMs = 0, melodyTempoPercent = 100, melodyWarnings = emptyList()) }
    }

    private fun applyMelody() {
        val current = _state.value
        val candidate = melodyCandidates.getOrNull(current.melodyChoice) ?: return
        val melody = candidate.melody.scaled(current.melodyTempoPercent / 100.0).shifted(current.melodyShiftMs)
        melodyText = MelodyCodec.encode(melody)
        val warnings = ArrayList<Int>()
        if (candidate.polyphony >= POLYPHONY_WARNING) warnings.add(R.string.midi_warn_polyphony)
        val audioMs = current.audioDurationMs
        if (audioMs > 0 && melody.lastEndMs > audioMs + LENGTH_SLACK_MS) warnings.add(R.string.midi_warn_longer)
        if (audioMs > 0 && melody.lastEndMs < audioMs * SHORT_MELODY_SHARE) warnings.add(R.string.midi_warn_shorter)
        _state.update { it.copy(melodyNotes = melody.notes.size, melodyWarnings = warnings) }
    }

    private fun melodyError(reason: MidiMelodyParser.Failure): String = when (reason) {
        MidiMelodyParser.Failure.NOT_MIDI -> AppText.get(R.string.midi_not_midi)
        MidiMelodyParser.Failure.UNSUPPORTED_FORMAT -> AppText.get(R.string.midi_format)
        MidiMelodyParser.Failure.UNSUPPORTED_TIMING -> AppText.get(R.string.midi_timing)
        MidiMelodyParser.Failure.NO_NOTES -> AppText.get(R.string.midi_no_notes)
        MidiMelodyParser.Failure.TOO_MANY_NOTES -> AppText.get(R.string.midi_too_many)
    }

    fun suggestMetadata() {
        val current = _state.value
        val query = "${current.title} ${current.artist}".trim()
        if (query.isEmpty()) {
            _state.update { it.copy(onlineError = AppText.get(R.string.add_enter_title)) }
            return
        }
        if (!current.onlineAvailable || current.onlineBusy != OnlineBusy.NONE) return
        _state.update { it.copy(onlineBusy = OnlineBusy.METADATA, onlineError = null) }
        viewModelScope.launch {
            try {
                val result = onlineRepository.suggestMetadata(query)
                _state.update {
                    if (result.items.isEmpty()) {
                        it.copy(onlineBusy = OnlineBusy.NONE, onlineError = AppText.get(R.string.add_nothing_found))
                    } else {
                        it.copy(onlineBusy = OnlineBusy.NONE, metadata = result)
                    }
                }
            } catch (e: ApiException) {
                _state.update { it.copy(onlineBusy = OnlineBusy.NONE, onlineError = ApiErrorMessages.describe(e)) }
            }
        }
    }

    fun applySuggestion(suggestion: MetadataSuggestion) {
        val nextCover = suggestion.coverUrl
        if (nextCover != null && nextCover != _state.value.coverUrl) {
            pendingCover?.delete()
            pendingCover = null
        }
        _state.update {
            it.copy(
                title = suggestion.title.take(SongRepository.MAX_TITLE),
                artist = suggestion.artist.take(60),
                genre = if (it.genre == DEFAULT_GENRE) (suggestion.genre ?: it.genre).take(30) else it.genre,
                coverUrl = nextCover ?: it.coverUrl,
                metadata = null,
                onlineError = null
            )
        }
    }

    fun dismissMetadata() = _state.update { it.copy(metadata = null) }

    fun removeCover() {
        pendingCover?.delete()
        pendingCover = null
        _state.update { it.copy(coverUrl = null) }
    }

    fun findLyrics() {
        val current = _state.value
        if (current.title.isBlank()) {
            _state.update { it.copy(onlineError = AppText.get(R.string.add_enter_title)) }
            return
        }
        if (!current.onlineAvailable || current.onlineBusy != OnlineBusy.NONE) return
        _state.update { it.copy(onlineBusy = OnlineBusy.LYRICS, onlineError = null) }
        viewModelScope.launch {
            try {
                val offer = onlineRepository.findLyrics(current.title, current.artist, current.audioDurationMs)
                _state.update {
                    if (offer == null) {
                        it.copy(onlineBusy = OnlineBusy.NONE, onlineError = AppText.get(R.string.add_lyrics_not_found))
                    } else {
                        it.copy(onlineBusy = OnlineBusy.NONE, lyricsOffer = offer)
                    }
                }
            } catch (e: ApiException) {
                _state.update { it.copy(onlineBusy = OnlineBusy.NONE, onlineError = ApiErrorMessages.describe(e)) }
            }
        }
    }

    fun acceptLyrics() {
        val offer = _state.value.lyricsOffer ?: return
        _state.update { it.copy(lyrics = offer.lyrics.take(MAX_LYRICS_CHARS), lyricsOffer = null, onlineError = null) }
    }

    fun dismissLyrics() = _state.update { it.copy(lyricsOffer = null) }

    fun save() {
        val current = _state.value
        val audio = pending ?: return
        if (!current.canSave) return
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                val song = Song(
                    title = current.title.trim(),
                    artist = current.artist.trim().ifBlank { UNKNOWN_ARTIST },
                    durationMs = audio.durationMs,
                    lyrics = current.lyrics.trim(),
                    audioSource = Uri.fromFile(audio.file).toString(),
                    coverSource = current.coverUrl ?: "gradient:${Math.floorMod(current.title.hashCode(), 6)}",
                    genre = current.genre.trim().ifBlank { DEFAULT_GENRE },
                    isDemo = false,
                    melody = melodyText
                )
                val id = songRepository.add(song)
                try {
                    melodyText?.takeIf { it.isNotBlank() }?.let { referenceData ->
                        referenceRepository.createApproved(id, referenceData, authorName, melodySource)
                    }
                } catch (referenceError: Exception) {
                    songRepository.rollbackAdd(id)
                    throw referenceError
                }
                saved = true
                _events.send(AddSongEvent.Saved(id))
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, error = e.message ?: AppText.get(R.string.add_save_failed)) }
            }
        }
    }

    override fun onCleared() {
        if (!saved) {
            pending?.file?.delete()
            pendingCover?.delete()
        }
        super.onCleared()
    }
}
