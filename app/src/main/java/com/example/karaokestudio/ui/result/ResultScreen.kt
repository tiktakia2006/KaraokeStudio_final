package com.example.karaokestudio.ui.result

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.karaokestudio.R
import com.example.karaokestudio.data.local.entity.Performance
import com.example.karaokestudio.data.local.model.PerformanceDetails
import com.example.karaokestudio.domain.scoring.Advice
import com.example.karaokestudio.domain.scoring.ScoreAdvice
import com.example.karaokestudio.domain.scoring.NoteBreakdownCodec
import com.example.karaokestudio.domain.pitch.NoteMath
import com.example.karaokestudio.domain.scoring.ScoreCalculator
import com.example.karaokestudio.domain.scoring.ScoreMode
import com.example.karaokestudio.text.AppText
import com.example.karaokestudio.ui.AppViewModelProvider
import com.example.karaokestudio.ui.common.UiState
import com.example.karaokestudio.ui.components.ConfettiBurst
import com.example.karaokestudio.ui.components.ConfirmDialog
import com.example.karaokestudio.ui.components.CoverArt
import com.example.karaokestudio.ui.components.DemoBadge
import com.example.karaokestudio.ui.components.EmptyView
import com.example.karaokestudio.ui.components.GradientButton
import com.example.karaokestudio.ui.components.ScoreRing
import com.example.karaokestudio.ui.components.ScreenTopBar
import com.example.karaokestudio.ui.components.StarsRow
import com.example.karaokestudio.ui.components.UiStateContent
import com.example.karaokestudio.ui.components.formatDateTime
import com.example.karaokestudio.ui.components.formatDuration
import com.example.karaokestudio.ui.theme.Danger
import com.example.karaokestudio.ui.theme.OutlineColor
import com.example.karaokestudio.ui.theme.Violet
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ResultScreen(
    onBack: () -> Unit,
    onSingAgain: (Long) -> Unit,
    onOpenCatalog: () -> Unit,
    viewModel: ResultViewModel = viewModel(factory = AppViewModelProvider.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val upload by viewModel.upload.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val details = (state as? UiState.Success)?.data

    LaunchedEffect(details?.recording?.id) { viewModel.prepareRecording(details?.recording) }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(
            title = stringResource(R.string.result_rezultat),
            onBack = onBack,
            actions = {
                if (details != null) {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.history_vydalyty_vykonannya_2))
                    }
                }
            }
        )
        UiStateContent(state, onRetry = viewModel::retry) { loaded ->
            if (loaded == null) {
                EmptyView(
                    icon = Icons.Rounded.MusicNote,
                    title = stringResource(R.string.result_vykonannya_ne_znaydeno),
                    subtitle = stringResource(R.string.result_mozhlyvo_yoho_vydalyly_z),
                    actionText = stringResource(R.string.favorites_do_katalohu),
                    onAction = onOpenCatalog
                )
            } else {
                ResultContent(
                    details = loaded,
                    playback = playback,
                    onTogglePlayback = viewModel::togglePlayback,
                    onShare = { loaded.recording?.let { shareRecording(context, it.filePath) } },
                    upload = upload,
                    onUpload = {
                        loaded.recording?.let { viewModel.uploadRecording(loaded.performance.clientId, it.filePath) }
                    },
                    onSingAgain = onSingAgain,
                    onOpenCatalog = onOpenCatalog
                )
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.history_vydalyty_vykonannya),
            text = stringResource(R.string.result_rezultat_i_zapys_holosu),
            confirmText = stringResource(R.string.account_vydalyty),
            onConfirm = {
                confirmDelete = false
                viewModel.delete(onBack)
            },
            onDismiss = { confirmDelete = false }
        )
    }
}

@Composable
private fun ResultContent(
    details: PerformanceDetails,
    playback: PlaybackUi,
    onTogglePlayback: () -> Unit,
    onShare: () -> Unit,
    upload: UploadUi,
    onUpload: () -> Unit,
    onSingAgain: (Long) -> Unit,
    onOpenCatalog: () -> Unit
) {
    val performance = details.performance
    val score = performance.score
    val hasReference = performance.pitchAccuracy != null
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverArt(details.song.coverSource, Modifier.size(48.dp), corner = 10.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(details.song.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    details.song.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (score != null) {
            Box(Modifier.fillMaxWidth().height(210.dp), contentAlignment = Alignment.Center) {
                ScoreRing(score)
                if (score >= CONFETTI_SCORE) ConfettiBurst(Modifier.matchParentSize())
            }
            StarsRow(ScoreCalculator.starsFor(score))
            Text(stringResource(scoreTitle(score)), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(
                stringResource(if (hasReference) R.string.result_score_with_notes else R.string.result_score_activity_only),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        } else {
            InfoCard(
                stringResource(R.string.result_vykonannya_bez_otsinky),
                stringResource(R.string.result_otsinka_rakhuyetsya_za_rivnem)
            )
        }

        BreakdownCard(performance)
        NoteBreakdownCard(performance)
        AdviceCard(performance)

        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailRow(stringResource(R.string.result_data), formatDateTime(performance.performedAt))
                DetailRow(stringResource(R.string.result_tryvalist), formatDuration(performance.durationMs))
                performance.referenceVersion?.let { DetailRow(stringResource(R.string.result_reference_version), "v$it") }
                DetailRow(
                    stringResource(R.string.common_zapys_holosu),
                    details.recording?.let { sizeLabel(it.sizeBytes) } ?: stringResource(R.string.result_recording_not_saved)
                )
                if (performance.isDemo) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DemoBadge()
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.result_demonstratsiyne_vykonannya_bez_zapysu),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (details.recording != null) RecordingPlayer(playback, onTogglePlayback, onShare)
        if (details.recording != null && details.song.slug != null && upload.available) UploadCard(upload, onUpload)

        GradientButton(
            text = stringResource(R.string.result_spivaty_shche_raz),
            icon = Icons.Rounded.Mic,
            onClick = { onSingAgain(details.song.id) },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedButton(onClick = onOpenCatalog, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.favorites_do_katalohu)) }
    }
}

@Composable
private fun RecordingPlayer(playback: PlaybackUi, onToggle: () -> Unit, onShare: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.result_vash_zapys), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onShare) {
                    Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.result_podilytysya_zapysom))
                }
            }
            Spacer(Modifier.height(8.dp))
            when {
                playback.error != null -> Text(playback.error, color = Danger)
                !playback.available -> Text(stringResource(R.string.result_hotuyemo_zapys), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledIconButton(onClick = onToggle) {
                        Icon(
                            if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(if (playback.isPlaying) R.string.karaoke_pause else R.string.result_play_recording)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        val progress = if (playback.durationMs > 0) {
                            (playback.positionMs.toFloat() / playback.durationMs).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                            color = Violet,
                            trackColor = OutlineColor
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${formatDuration(playback.positionMs)} / ${formatDuration(playback.durationMs)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UploadCard(upload: UploadUi, onUpload: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.result_zapys_na_serveri), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.result_fayl_bude_zberezheno_u),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(onClick = onUpload, enabled = !upload.busy, modifier = Modifier.fillMaxWidth()) {
                Text(
                    when {
                        upload.busy -> stringResource(R.string.result_uploading)
                        upload.done -> stringResource(R.string.result_upload_again)
                        else -> stringResource(R.string.result_upload)
                    }
                )
            }
            upload.message?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (upload.done) MaterialTheme.colorScheme.onSurface else Danger
                )
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, text: String) {
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun scoreTitle(score: Int): Int = when {
    score >= 90 -> R.string.score_title_5
    score >= 75 -> R.string.score_title_4
    score >= 55 -> R.string.score_title_3
    score >= 35 -> R.string.score_title_2
    score >= 15 -> R.string.score_title_1
    else -> R.string.score_title_0
}

@Composable
private fun AdviceCard(performance: Performance) {
    val tips = ScoreAdvice.tips(
        pitch = performance.pitchAccuracy,
        rhythm = performance.rhythmAccuracy,
        steadiness = performance.toneSteadiness,
        voice = performance.voiceShare,
        syllables = performance.lineMatch,
        words = performance.wordMatch,
        coverage = performance.pitchCoverage,
        timingShiftMs = performance.timingShiftMs
    )
    if (tips.isEmpty()) return
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.result_advice_title), style = MaterialTheme.typography.titleMedium)
            tips.forEach { tip ->
                Text(stringResource(adviceText(tip)), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun adviceText(tip: Advice): Int = when (tip) {
    Advice.WRONG_MELODY -> R.string.advice_wrong_melody
    Advice.CLOSE_TO_MELODY -> R.string.advice_close_to_melody
    Advice.TIMING -> R.string.advice_timing
    Advice.TOO_QUIET -> R.string.advice_too_quiet
    Advice.WRONG_WORDS -> R.string.advice_wrong_words
    Advice.UNSTEADY_PITCH -> R.string.advice_unsteady_pitch
    Advice.CONSISTENTLY_LATE -> R.string.advice_consistently_late
    Advice.CONSISTENTLY_EARLY -> R.string.advice_consistently_early
    Advice.LOW_COVERAGE -> R.string.advice_low_coverage
    Advice.FEW_SYLLABLES -> R.string.advice_few_syllables
    Advice.EXCELLENT -> R.string.advice_excellent
}

private class BreakdownRow(val label: Int, val hint: Int, val value: Float)

@Composable
private fun BreakdownCard(performance: Performance) {
    val rows = listOfNotNull(
        performance.pitchAccuracy?.let { BreakdownRow(R.string.result_breakdown_notes, R.string.result_breakdown_notes_hint, it) },
        performance.pitchCoverage?.let { BreakdownRow(R.string.result_breakdown_coverage, R.string.result_breakdown_coverage_hint, it) },
        performance.pitchConfidence?.let { BreakdownRow(R.string.result_breakdown_pitch_confidence, R.string.result_breakdown_pitch_confidence_hint, it) },
        performance.rhythmAccuracy?.let { BreakdownRow(R.string.result_breakdown_rhythm, R.string.result_breakdown_rhythm_hint, it) },
        performance.toneSteadiness?.let { BreakdownRow(R.string.result_breakdown_steadiness, R.string.result_breakdown_steadiness_hint, it) },
        performance.voiceShare?.let { BreakdownRow(R.string.result_breakdown_voice, R.string.result_breakdown_voice_hint, it) },
        performance.lineMatch?.let { BreakdownRow(R.string.result_breakdown_syllables, R.string.result_breakdown_syllables_hint, it) },
        performance.wordMatch?.let { BreakdownRow(R.string.result_breakdown_words, R.string.result_breakdown_words_hint, it) }
    )
    if (rows.isEmpty()) return
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.result_breakdown_title), style = MaterialTheme.typography.titleMedium)
            performance.scoreMode?.let { mode ->
                Text(
                    stringResource(if (mode == ScoreMode.MELODY.name) R.string.result_mode_melody else R.string.result_mode_participation),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            rows.forEach { BreakdownBar(it) }
        }
    }
}

@Composable
private fun NoteBreakdownCard(performance: Performance) {
    val notes = remember(performance.noteBreakdown) { NoteBreakdownCodec.decode(performance.noteBreakdown) }
    if (notes.isEmpty()) return
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.result_note_breakdown), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.result_note_breakdown_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            notes.take(MAX_VISIBLE_NOTE_SCORES).forEach { note ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(NoteMath.noteName(note.referenceMidi.toDouble()), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.result_note_at, formatDuration(note.startMs)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            note.accuracy?.let { stringResource(R.string.result_note_percent, (it * 100).roundToInt()) }
                                ?: stringResource(R.string.result_note_not_detected),
                            style = MaterialTheme.typography.labelLarge
                        )
                        val cents = note.averageCents
                        val timing = note.timingErrorMs
                        val measurement = listOfNotNull(
                            cents?.let { stringResource(R.string.result_note_cents, if (it > 0) "+$it" else it.toString()) },
                            timing?.let { stringResource(R.string.result_note_timing, if (it > 0) "+$it" else it.toString()) }
                        ).joinToString(" · ")
                        Text(
                            if (measurement.isBlank()) stringResource(R.string.result_note_no_measurement) else measurement,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (notes.size > MAX_VISIBLE_NOTE_SCORES) {
                Text(
                    stringResource(R.string.result_note_more, notes.size - MAX_VISIBLE_NOTE_SCORES),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun BreakdownBar(row: BreakdownRow) {
    val percent = (row.value * 100).roundToInt().coerceIn(0, 100)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(row.label))
            Text(stringResource(R.string.result_breakdown_percent, percent), style = MaterialTheme.typography.titleSmall)
        }
        LinearProgressIndicator(
            progress = { percent / 100f },
            modifier = Modifier.fillMaxWidth(),
            color = Violet,
            trackColor = OutlineColor
        )
        Text(
            stringResource(row.hint),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value)
    }
}

private fun sizeLabel(bytes: Long): String =
    if (bytes >= 1_048_576) AppText.get(R.string.size_megabytes, String.format(Locale.ROOT, "%.1f", bytes / 1_048_576.0)) else AppText.get(R.string.size_kilobytes, bytes / 1024)

private fun shareRecording(context: Context, path: String) {
    val file = File(path)
    if (!file.exists()) {
        Toast.makeText(context, context.getString(R.string.result_file_missing), Toast.LENGTH_LONG).show()
        return
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = if (path.endsWith(".wav", ignoreCase = true)) "audio/wav" else "audio/mp4"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.result_podilytysya_zapysom)))
    } catch (e: Exception) {
        Toast.makeText(context, context.getString(R.string.result_share_unavailable), Toast.LENGTH_LONG).show()
    }
}

private const val CONFETTI_SCORE = 90
private const val MAX_VISIBLE_NOTE_SCORES = 80
