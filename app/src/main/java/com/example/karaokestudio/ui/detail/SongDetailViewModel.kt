package com.example.karaokestudio.ui.detail

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.karaokestudio.R
import com.example.karaokestudio.audio.AudioFileManager
import com.example.karaokestudio.domain.melody.MelodyCodec
import com.example.karaokestudio.data.local.entity.Performance
import com.example.karaokestudio.data.local.entity.Song
import com.example.karaokestudio.data.local.entity.SongReference
import com.example.karaokestudio.data.online.OnlineSearchRepository
import com.example.karaokestudio.data.remote.ApiErrorMessages
import com.example.karaokestudio.data.remote.ApiException
import com.example.karaokestudio.data.remote.LeaderboardEntryDto
import com.example.karaokestudio.data.remote.SessionStore
import com.example.karaokestudio.data.repository.FavoriteRepository
import com.example.karaokestudio.data.repository.PerformanceRepository
import com.example.karaokestudio.data.repository.SongRepository
import com.example.karaokestudio.data.repository.SongReferenceRepository
import com.example.karaokestudio.text.AppText
import com.example.karaokestudio.ui.common.UiState
import com.example.karaokestudio.ui.common.uiStateOf
import com.example.karaokestudio.ui.navigation.ARG_SONG_ID
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SongDetailData(
    val song: Song?,
    val isFavorite: Boolean,
    val performances: List<Performance>,
    val references: List<SongReference>
)

sealed interface LeaderboardUi {
    data object Hidden : LeaderboardUi
    data object Loading : LeaderboardUi
    data class Loaded(
        val entries: List<LeaderboardEntryDto>,
        val me: LeaderboardEntryDto?,
        val total: Int,
        val signedIn: Boolean
    ) : LeaderboardUi

    data class Failed(val message: String) : LeaderboardUi
}

@OptIn(ExperimentalCoroutinesApi::class)
class SongDetailViewModel(
    savedStateHandle: SavedStateHandle,
    private val songRepository: SongRepository,
    private val favoriteRepository: FavoriteRepository,
    performanceRepository: PerformanceRepository,
    onlineRepository: OnlineSearchRepository,
    sessionStore: SessionStore,
    private val audioFiles: AudioFileManager,
    private val referenceRepository: SongReferenceRepository
) : ViewModel() {

    private val songId: Long = checkNotNull(savedStateHandle.get<Long>(ARG_SONG_ID))
    private val retryTick = MutableStateFlow(0)

    val state: StateFlow<UiState<SongDetailData>> = uiStateOf(retryTick) {
        combine(
            songRepository.observe(songId),
            favoriteRepository.observeIsFavorite(songId),
            performanceRepository.observeBySong(songId),
            referenceRepository.observeForSong(songId)
        ) { song, favorite, performances, references -> SongDetailData(song, favorite, performances, references) }
    }

    private val leaderboardTick = MutableStateFlow(0)

    val leaderboard: StateFlow<LeaderboardUi> = combine(
        songRepository.observe(songId),
        sessionStore.state,
        leaderboardTick
    ) { song, session, _ -> Triple(song?.slug, session.onlineFeatures, session.signedIn) }
        .flatMapLatest { (slug, online, signedIn) ->
            if (slug == null || !online) {
                flow { emit(LeaderboardUi.Hidden) }
            } else {
                flow {
                    emit(LeaderboardUi.Loading)
                    try {
                        val board = onlineRepository.leaderboard(slug)
                        emit(LeaderboardUi.Loaded(board.items, board.me, board.total, signedIn))
                    } catch (e: ApiException) {
                        emit(LeaderboardUi.Failed(ApiErrorMessages.describe(e)))
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LeaderboardUi.Hidden)

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    fun retry() {
        retryTick.value++
    }

    fun reloadLeaderboard() {
        leaderboardTick.value++
    }

    fun toggleFavorite() {
        viewModelScope.launch { favoriteRepository.toggle(songId) }
    }

    fun replaceAudio(uri: Uri) {
        viewModelScope.launch {
            val song = songRepository.get(songId) ?: return@launch
            var importedFile: File? = null
            try {
                val imported = audioFiles.importAudio(uri)
                importedFile = imported.file
                songRepository.replaceAudio(song, Uri.fromFile(imported.file).toString(), imported.durationMs)
                importedFile = null
                _messages.send(AppText.get(R.string.detail_audio_replaced))
            } catch (e: Exception) {
                importedFile?.delete()
                _messages.send(e.message ?: AppText.get(R.string.add_import_failed))
            }
        }
    }

    fun approveReferenceDraft(referenceId: Long) {
        viewModelScope.launch {
            try {
                val approved = referenceRepository.approveDraft(referenceId)
                    ?: throw IllegalStateException("Reference draft could not be approved")
                songRepository.setMelody(songId, approved.melodyData)
                _messages.send(AppText.get(R.string.reference_saved, MelodyCodec.decode(approved.melodyData)?.notes?.size ?: 0))
            } catch (e: Exception) {
                _messages.send(e.message ?: AppText.get(R.string.add_save_failed))
            }
        }
    }

    fun deleteReferenceDraft(referenceId: Long) {
        viewModelScope.launch {
            try {
                referenceRepository.deleteDraft(referenceId)
                _messages.send(AppText.get(R.string.reference_draft_deleted))
            } catch (e: Exception) {
                _messages.send(e.message ?: AppText.get(R.string.add_save_failed))
            }
        }
    }

    fun replaceCover(uri: Uri) {
        viewModelScope.launch {
            val song = songRepository.get(songId) ?: return@launch
            var importedFile: File? = null
            try {
                importedFile = audioFiles.importCover(uri)
                songRepository.updateCover(song, Uri.fromFile(importedFile).toString())
                importedFile = null
                _messages.send(AppText.get(R.string.detail_cover_replaced))
            } catch (e: Exception) {
                importedFile?.delete()
                _messages.send(e.message ?: AppText.get(R.string.file_not_image))
            }
        }
    }

    fun removeCover() {
        viewModelScope.launch {
            val song = songRepository.get(songId) ?: return@launch
            try {
                songRepository.updateCover(song, null)
                _messages.send(AppText.get(R.string.detail_cover_removed))
            } catch (e: Exception) {
                _messages.send(e.message ?: AppText.get(R.string.add_save_failed))
            }
        }
    }

    fun saveDetails(title: String, artist: String, genre: String) {
        viewModelScope.launch {
            val song = songRepository.get(songId) ?: return@launch
            try {
                songRepository.updateDetails(song, title, artist, genre)
                _messages.send(AppText.get(R.string.detail_details_saved))
            } catch (e: Exception) {
                _messages.send(e.message ?: AppText.get(R.string.add_save_failed))
            }
        }
    }

    fun deleteSong(onDone: () -> Unit) {
        viewModelScope.launch {
            val song = songRepository.get(songId) ?: return@launch
            try {
                songRepository.deleteUserSong(song)
                onDone()
            } catch (e: Exception) {
                _messages.send(AppText.get(R.string.detail_delete_failed, e.message ?: AppText.get(R.string.err_unknown_reason)))
            }
        }
    }
}
