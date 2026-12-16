package com.example.karaokestudio.ui.addsong

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.karaokestudio.R
import com.example.karaokestudio.data.online.LyricsOffer
import com.example.karaokestudio.data.online.MetadataResult
import com.example.karaokestudio.data.online.MetadataSuggestion
import com.example.karaokestudio.domain.lyrics.LrcParser
import com.example.karaokestudio.domain.lyrics.LyricsTiming
import com.example.karaokestudio.ui.AppViewModelProvider
import com.example.karaokestudio.ui.components.CoverArt
import com.example.karaokestudio.ui.components.GradientButton
import com.example.karaokestudio.ui.components.MelodyAuditionButton
import com.example.karaokestudio.ui.components.MelodyEditorDialog
import com.example.karaokestudio.ui.components.ScreenTopBar
import com.example.karaokestudio.ui.components.formatDuration
import com.example.karaokestudio.ui.components.formatFileSize
import com.example.karaokestudio.ui.theme.Amber
import com.example.karaokestudio.ui.theme.Danger

private val TIMESTAMP = Regex("""\[\d{1,3}:\d{2}""")

@Composable
fun AddSongScreen(
    onBack: () -> Unit,
    onSaved: (Long) -> Unit,
    viewModel: AddSongViewModel = viewModel(factory = AppViewModelProvider.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.onAudioPicked(uri)
    }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.onCoverPicked(uri)
    }
    val lyricsPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.onLyricsFilePicked(uri)
    }
    var editorOpen by remember { mutableStateOf(false) }
    val melodyPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.onMelodyPicked(uri)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is AddSongEvent.Saved -> onSaved(event.songId)
            }
        }
    }

    val lyricLines = remember(state.lyrics, state.audioDurationMs) {
        LrcParser.parse(state.lyrics, maxOf(state.audioDurationMs, 1L)).count { it.text.isNotBlank() }
    }
    val hasTimestamps = remember(state.lyrics) { TIMESTAMP.containsMatchIn(state.lyrics) }
    val lyricsHint = when {
        state.lyrics.isBlank() -> stringResource(R.string.addsong_hint_no_lyrics)
        hasTimestamps -> stringResource(R.string.addsong_hint_timed, lyricLines)
        else -> stringResource(R.string.addsong_hint_untimed, lyricLines)
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenTopBar(stringResource(R.string.addsong_nova_pisnya), onBack = onBack)

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedTextField(
                value = state.title,
                onValueChange = viewModel::onTitleChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.addsong_nazva)) },
                singleLine = true,
                supportingText = { Text(stringResource(R.string.addsong_obov_yazkovo)) }
            )
            OutlinedTextField(
                value = state.artist,
                onValueChange = viewModel::onArtistChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.addsong_vykonavets)) },
                singleLine = true
            )
            OutlinedTextField(
                value = state.genre,
                onValueChange = viewModel::onGenreChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.addsong_zhanr)) },
                singleLine = true
            )

            OnlineCard(
                state = state,
                onSuggest = viewModel::suggestMetadata,
                onFindLyrics = viewModel::findLyrics,
                onPickCover = { coverPicker.launch(arrayOf("image/*")) },
                onRemoveCover = viewModel::removeCover
            )

            Card(
                Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.addsong_audiofayl), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    when {
                        state.importing -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(R.string.addsong_kopiyuyemo_fayl))
                        }
                        state.audioName != null -> Text(
                            "${state.audioName}, ${formatDuration(state.audioDurationMs)}, ${formatFileSize(state.audioSizeBytes)}",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        else -> Text(
                            stringResource(R.string.addsong_fayl_ne_obrano_pidtrymuyutsya),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = { audioPicker.launch(arrayOf("audio/*")) }, enabled = !state.importing) {
                        Icon(Icons.Rounded.MusicNote, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(if (state.audioName == null) R.string.addsong_pick_file else R.string.addsong_replace_file))
                    }
                }
            }

            Column {
                OutlinedTextField(
                    value = state.lyrics,
                    onValueChange = viewModel::onLyricsChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.addsong_tekst_pisni)) },
                    placeholder = { Text(stringResource(R.string.addsong_00_05_00_pershyy)) },
                    minLines = 6,
                    maxLines = 12,
                    supportingText = { Text(lyricsHint) }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { lyricsPicker.launch(arrayOf("*/*")) }) {
                    Text(stringResource(R.string.addsong_zavantazhyty_tekst_iz_faylu))
                }
            }

            if (state.duplicate) {
                Text(stringResource(R.string.addsong_duplicate), style = MaterialTheme.typography.bodySmall, color = Amber)
            }

            Column {
                Text(stringResource(R.string.addsong_melody_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(if (state.melodyNotes > 0) R.string.addsong_melody_loaded else R.string.addsong_melody_hint, state.melodyNotes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { melodyPicker.launch(arrayOf("audio/midi", "audio/x-midi", "application/octet-stream")) }) {
                        Text(stringResource(R.string.addsong_melody_pick))
                    }
                    if (state.melodyNotes > 0) {
                        OutlinedButton(onClick = viewModel::clearMelody) { Text(stringResource(R.string.addsong_melody_remove)) }
                    }
                }
                if (state.melodyTracks.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.addsong_melody_choose), style = MaterialTheme.typography.labelLarge)
                    state.melodyTracks.forEachIndexed { index, track ->
                        Row(
                            Modifier.fillMaxWidth().clickable { viewModel.chooseMelodyTrack(index) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = index == state.melodyChoice, onClick = { viewModel.chooseMelodyTrack(index) })
                            Text(
                                stringResource(
                                    R.string.addsong_melody_track,
                                    track.number,
                                    track.name.ifBlank { "-" },
                                    track.noteCount,
                                    track.range,
                                    track.seconds
                                ),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
                if (state.melodyNotes > 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MelodyAuditionButton(source = viewModel::melodyForEditing)
                        OutlinedButton(onClick = { editorOpen = true }) { Text(stringResource(R.string.editor_open)) }
                    }
                }
                if (editorOpen) {
                    viewModel.melodyForEditing()?.let { current ->
                        MelodyEditorDialog(
                            initial = current,
                            onSave = {
                                viewModel.applyEditedMelody(it)
                                editorOpen = false
                            },
                            onDismiss = { editorOpen = false }
                        )
                    }
                }
                state.melodyWarnings.forEach { warning ->
                    Text(stringResource(warning), style = MaterialTheme.typography.bodySmall, color = Amber)
                }
                if (state.melodyNotes > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.addsong_melody_tempo), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        IconButton(onClick = { viewModel.adjustMelodyTempo(-1) }) {
                            Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.addsong_melody_slower))
                        }
                        Text(
                            stringResource(R.string.settings_guide_value, state.melodyTempoPercent),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.width(72.dp),
                            textAlign = TextAlign.Center
                        )
                        IconButton(onClick = { viewModel.adjustMelodyTempo(1) }) {
                            Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.addsong_melody_faster))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.addsong_melody_shift), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        IconButton(onClick = { viewModel.shiftMelody(-LyricsTiming.STEP_MS) }) {
                            Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.addsong_melody_earlier))
                        }
                        Text(
                            stringResource(R.string.karaoke_offset_ms, if (state.melodyShiftMs > 0) "+${state.melodyShiftMs}" else state.melodyShiftMs.toString()),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.width(72.dp),
                            textAlign = TextAlign.Center
                        )
                        IconButton(onClick = { viewModel.shiftMelody(LyricsTiming.STEP_MS) }) {
                            Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.addsong_melody_later))
                        }
                    }
                }
            }

            Text(
                stringResource(R.string.addsong_dodavayte_lyshe_ti_pisni),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            state.error?.let { Text(it, color = Danger, style = MaterialTheme.typography.bodyMedium) }
        }

        state.metadata?.let { result ->
            MetadataDialog(result, onPick = viewModel::applySuggestion, onDismiss = viewModel::dismissMetadata)
        }
        state.lyricsOffer?.let { offer ->
            LyricsDialog(offer, onAccept = viewModel::acceptLyrics, onDismiss = viewModel::dismissLyrics)
        }

        GradientButton(
            text = stringResource(if (state.saving) R.string.addsong_saving else R.string.addsong_save),
            onClick = viewModel::save,
            enabled = state.canSave,
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        )
    }
}

@Composable
private fun OnlineCard(
    state: AddSongUiState,
    onSuggest: () -> Unit,
    onFindLyrics: () -> Unit,
    onPickCover: () -> Unit,
    onRemoveCover: () -> Unit
) {
    val idle = state.onlineBusy == OnlineBusy.NONE
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.addsong_dani_z_internetu), style = MaterialTheme.typography.titleMedium)
            if (state.onlineHint != null) {
                Text(
                    state.onlineHint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.coverUrl != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CoverArt(state.coverUrl, Modifier.size(72.dp))
                    Text(stringResource(R.string.addsong_obkladynka_bude_zberezhena_razom), modifier = Modifier.weight(1f))
                    TextButton(onClick = onRemoveCover) { Text(stringResource(R.string.addsong_prybraty)) }
                }
            }
            OutlinedButton(onClick = onPickCover, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.addsong_choose_cover))
            }
            OutlinedButton(onClick = onSuggest, enabled = state.onlineAvailable && idle, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.addsong_pidkazaty_metadani))
            }
            OutlinedButton(onClick = onFindLyrics, enabled = state.onlineAvailable && idle, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.addsong_znayty_tekst_onlayn))
            }
            if (!idle) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(if (state.onlineBusy == OnlineBusy.LYRICS) R.string.addsong_searching_lyrics else R.string.addsong_searching_metadata))
                }
            }
            state.onlineError?.let { Text(it, color = Danger, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun MetadataDialog(
    result: MetadataResult,
    onPick: (MetadataSuggestion) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.addsong_oberit_pisnyu)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(result.items) { item ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(item) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CoverArt(item.coverUrl, Modifier.size(48.dp), corner = 8.dp)
                            Column(Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    listOfNotNull(item.artist, item.album, item.genre).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Text(
                    stringResource(R.string.addsong_dzherelo, result.sourceName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.account_zakryty)) } }
    )
}

@Composable
private fun LyricsDialog(offer: LyricsOffer, onAccept: () -> Unit, onDismiss: () -> Unit) {
    val preview = remember(offer) {
        offer.lyrics.lines()
            .map { line -> line.replace(TIMESTAMP_PREFIX, "").trim() }
            .filter { it.isNotEmpty() }
            .take(6)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.addsong_znaydeno_tekst)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${offer.trackName} — ${offer.artistName}", style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(if (offer.synced) R.string.addsong_offer_timed else R.string.addsong_offer_untimed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                preview.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    stringResource(R.string.addsong_dzherelo_potochnyy_tekst_u, offer.sourceName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = { TextButton(onClick = onAccept) { Text(stringResource(R.string.addsong_vykorystaty)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.account_skasuvaty)) } }
    )
}

private val TIMESTAMP_PREFIX = Regex("""^(\[\d{1,3}:\d{2}(?:[.:]\d{1,3})?])+""")
