package com.example.karaokestudio.ui.karaoke

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.karaokestudio.R
import com.example.karaokestudio.audio.WordCheckState
import com.example.karaokestudio.domain.lyrics.LrcFormatter
import com.example.karaokestudio.domain.lyrics.LrcParser
import com.example.karaokestudio.domain.lyrics.LyricsTapSync
import com.example.karaokestudio.domain.lyrics.LyricsTiming
import com.example.karaokestudio.domain.lyrics.ReviewLine
import com.example.karaokestudio.domain.melody.MelodyCodec
import com.example.karaokestudio.domain.melody.ReferenceMelody
import com.example.karaokestudio.domain.pitch.MicSignalQuality
import com.example.karaokestudio.domain.scoring.LineAdherence
import com.example.karaokestudio.ui.AppViewModelProvider
import com.example.karaokestudio.ui.components.ConfirmDialog
import com.example.karaokestudio.ui.components.DemoBadge
import com.example.karaokestudio.ui.components.ErrorView
import com.example.karaokestudio.ui.components.GradientButton
import com.example.karaokestudio.ui.components.KeepScreenOn
import com.example.karaokestudio.ui.components.LoadingView
import com.example.karaokestudio.ui.components.MelodyAuditionButton
import com.example.karaokestudio.ui.components.MelodyEditorDialog
import com.example.karaokestudio.ui.components.ScreenTopBar
import com.example.karaokestudio.ui.components.formatDuration
import com.example.karaokestudio.ui.theme.Amber
import com.example.karaokestudio.ui.theme.Background
import com.example.karaokestudio.ui.theme.Danger
import com.example.karaokestudio.ui.theme.Mint
import com.example.karaokestudio.ui.theme.OutlineColor
import com.example.karaokestudio.ui.theme.TextHigh
import com.example.karaokestudio.ui.theme.TextMid
import com.example.karaokestudio.ui.theme.Violet
import com.example.karaokestudio.ui.theme.VioletContainer
import kotlin.math.abs
import kotlin.math.roundToInt

private fun hasMicPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

@Composable
fun KaraokeScreen(
    onBack: () -> Unit,
    onFinished: (Long) -> Unit,
    viewModel: KaraokeViewModel = viewModel(factory = AppViewModelProvider.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var micGranted by remember { mutableStateOf(hasMicPermission(context)) }
    var useMic by rememberSaveable { mutableStateOf(true) }
    var showExitDialog by remember { mutableStateOf(false) }
    var micBlocked by remember { mutableStateOf(false) }
    val headphones by rememberHeadphonesConnected()

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micGranted = granted
        micBlocked = !granted
        if (granted) {
            viewModel.start(true)
        } else {
            useMic = false
            Toast.makeText(
                context,
                context.getString(R.string.karaoke_mic_denied),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is KaraokeEvent.Finished -> onFinished(event.performanceId)
                is KaraokeEvent.Notice -> Toast.makeText(context, event.text, Toast.LENGTH_LONG).show()
                is KaraokeEvent.Discarded -> {
                    if (event.reason.isNotBlank()) Toast.makeText(context, event.reason, Toast.LENGTH_LONG).show()
                    onBack()
                }
            }
        }
    }

    val active = state.phase == KaraokePhase.COUNTDOWN ||
        state.phase == KaraokePhase.SINGING ||
        state.phase == KaraokePhase.PAUSED
    BackHandler(enabled = active) { showExitDialog = true }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.pauseIfSinging() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        micGranted = hasMicPermission(context)
        if (micGranted) micBlocked = false
    }
    KeepScreenOn(state.keepScreenOn)

    state.syncReview?.let { review ->
        SyncReviewDialog(
            lines = review,
            onNudge = viewModel::nudgeSyncLine,
            onPlay = viewModel::previewSyncLine,
            retimingIndex = state.syncRetimingIndex,
            currentPositionMs = state.positionMs,
            onRetiming = viewModel::startRetimingSyncLine,
            onSetCurrentTime = viewModel::setRetimedSyncLine,
            onCancelRetiming = viewModel::cancelRetimingSyncLine,
            onConfirm = viewModel::confirmSync,
            onCancel = viewModel::cancelSync
        )
    }

    var editorOpen by remember { mutableStateOf(false) }
    var reviewEditorOpen by remember { mutableStateOf(false) }
    if (editorOpen) {
        MelodyEditorDialog(
            initial = viewModel.melodyForEditing(),
            onSave = {
                viewModel.saveEditedMelody(it)
                editorOpen = false
            },
            onDismiss = { editorOpen = false }
        )
    }
    state.referenceReview?.let { review ->
        ReferenceReviewDialog(
            review,
            viewModel::confirmReference,
            viewModel::saveReferenceDraft,
            viewModel::discardReference
        ) { reviewEditorOpen = true }
        if (reviewEditorOpen) {
            MelodyCodec.decode(review.encoded)?.let { decoded ->
                MelodyEditorDialog(
                    initial = decoded,
                    onSave = {
                        viewModel.updateReferenceMelody(it)
                        reviewEditorOpen = false
                    },
                    onDismiss = { reviewEditorOpen = false }
                )
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(
            title = state.song?.title ?: stringResource(R.string.karaoke_title_fallback),
            subtitle = state.song?.artist,
            onBack = { if (active) showExitDialog = true else onBack() },
            actions = {
                if (state.song?.isDemo == true) {
                    DemoBadge()
                    Spacer(Modifier.width(12.dp))
                }
            }
        )
        when (state.phase) {
            KaraokePhase.LOADING -> LoadingView(text = stringResource(R.string.karaoke_hotuyemo_pisnyu))
            KaraokePhase.ERROR -> ErrorView(
                message = state.message ?: stringResource(R.string.common_error_generic),
                onRetry = viewModel::reload,
                title = stringResource(R.string.karaoke_karaoke_nedostupne),
                retryText = stringResource(R.string.karaoke_sprobuvaty_shche_raz)
            )
            else -> {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    LyricsPane(state)
                    if (state.phase == KaraokePhase.COUNTDOWN) CountdownOverlay(state.countdown)
                }
                ProgressBlock(state, headphones)
                ControlsPane(
                    state = state,
                    useMic = useMic,
                    micGranted = micGranted,
                    micBlocked = micBlocked,
                    headphones = headphones,
                    onUseMicChange = { useMic = it },
                    onToggleMonitor = { viewModel.setMonitoring(!state.monitoring) },
                    onOpenSettings = { openAppSettings(context) },
                    onStart = {
                        when {
                            !useMic -> viewModel.start(false)
                            micGranted -> viewModel.start(true)
                            else -> permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onSemitones = viewModel::changeSemitones,
                    onLyricsOffset = viewModel::changeLyricsOffset,
                    onStartSync = viewModel::startSync,
                    onStartReference = viewModel::startReference,
                    onEditMelody = { editorOpen = true },
                    melodySource = viewModel::melodyForEditing,
                    onSyncTap = viewModel::tapSyncLine,
                    onSpeed = viewModel::changeSpeed,
                    onVolume = viewModel::setVolume,
                    onVolumeCommit = viewModel::saveVolume,
                    onTogglePause = viewModel::togglePause,
                    onRestart = viewModel::restart,
                    onFinish = viewModel::finish,
                    onCancelCountdown = viewModel::discard
                )
            }
        }
    }

    if (showExitDialog) {
        ConfirmDialog(
            title = stringResource(R.string.karaoke_vyyty_z_vykonannya),
            text = stringResource(R.string.karaoke_prohres_ne_bude_zberezheno),
            confirmText = stringResource(R.string.karaoke_vyyty_bez_zberezhennya),
            dismissText = stringResource(R.string.karaoke_prodovzhyty),
            onConfirm = {
                showExitDialog = false
                viewModel.discard()
            },
            onDismiss = { showExitDialog = false }
        )
    }
}

@Composable
private fun LyricsPane(state: KaraokeUiState) {
    val listState = rememberLazyListState()
    LaunchedEffect(state.currentLine) {
        if (state.currentLine >= 0) listState.animateScrollToItem((state.currentLine - 1).coerceAtLeast(0))
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 48.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        itemsIndexed(state.lines) { index, line ->
            val current = index == state.currentLine
            val past = index < state.currentLine
            val textColor by animateColorAsState(
                targetValue = when {
                    current -> Color.White
                    past -> TextMid.copy(alpha = 0.55f)
                    else -> TextMid
                },
                label = "lyricColor"
            )
            val backColor by animateColorAsState(
                targetValue = if (current) VioletContainer.copy(alpha = 0.7f) else Color.Transparent,
                label = "lyricBackground"
            )
            val displayText = line.text.ifBlank { "♪ ♪ ♪" }
            val fontSize = (state.lyricsSizeSp + if (current) 4 else 0).sp
            val fontWeight = if (current) FontWeight.Bold else FontWeight.Normal
            val boxModifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(backColor)
                .padding(horizontal = 14.dp, vertical = 8.dp)
            if (current && line.text.isNotBlank()) {
                BasicText(
                    text = displayText,
                    modifier = boxModifier,
                    style = TextStyle(
                        brush = wipeBrush(LrcParser.progressAt(state.lines, index, state.positionMs), Color.White, TextMid),
                        fontSize = fontSize,
                        fontWeight = fontWeight,
                        textAlign = TextAlign.Center
                    )
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Text(
                        text = displayText,
                        color = textColor,
                        fontSize = fontSize,
                        fontWeight = fontWeight,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f, fill = false).then(boxModifier)
                    )
                    val verdict = if (past) state.lineVerdicts[index] else null
                    if (verdict != null) LineVerdictMark(verdict)
                    val words = if (past) state.lineWords[index] else null
                    if (words != null) {
                        Text(
                            buildString {
                                append("${(words.ratio * 100).roundToInt()}%")
                                append(" · ${words.hits}/${words.total}")
                                if (words.insertions > 0) append(" (+${words.insertions})")
                                if (words.approximateHits > 0) append(" ~${words.approximateHits}")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMid,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LineVerdictMark(match: Float) {
    val icon = when {
        match >= LineAdherence.OK_LEVEL -> Icons.Rounded.Check
        match >= LineAdherence.PARTIAL_LEVEL -> Icons.Rounded.Remove
        else -> Icons.Rounded.Close
    }
    val tint = when {
        match >= LineAdherence.OK_LEVEL -> Mint
        match >= LineAdherence.PARTIAL_LEVEL -> Amber
        else -> Danger
    }
    val description = when {
        match >= LineAdherence.OK_LEVEL -> R.string.karaoke_line_ok
        match >= LineAdherence.PARTIAL_LEVEL -> R.string.karaoke_line_partial
        else -> R.string.karaoke_line_missed
    }
    Icon(icon, contentDescription = stringResource(description), tint = tint, modifier = Modifier.padding(start = 4.dp).size(20.dp))
}

private fun wipeBrush(progress: Float, sung: Color, upcoming: Color): Brush = object : ShaderBrush() {
    override fun createShader(size: Size): Shader = LinearGradientShader(
        from = Offset(0f, 0f),
        to = Offset(size.width, 0f),
        colors = listOf(sung, sung, upcoming, upcoming),
        colorStops = listOf(0f, progress, progress, 1f)
    )
}

@Composable
private fun CountdownOverlay(seconds: Int) {
    Box(
        Modifier.fillMaxSize().background(Background.copy(alpha = 0.8f)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(seconds.toString(), fontSize = 120.sp, fontWeight = FontWeight.ExtraBold, color = TextHigh)
            Text(stringResource(R.string.karaoke_pryhotuytes_spivaty), style = MaterialTheme.typography.titleMedium, color = TextMid)
        }
    }
}

@Composable
private fun ProgressBlock(state: KaraokeUiState, headphones: Boolean) {
    val progress = if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    Column(Modifier.padding(horizontal = 24.dp)) {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = Violet,
            trackColor = OutlineColor
        )
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDuration(state.positionMs), style = MaterialTheme.typography.labelMedium, color = TextMid)
            Text(formatDuration(state.durationMs), style = MaterialTheme.typography.labelMedium, color = TextMid)
        }
        if (state.phase == KaraokePhase.SINGING || state.phase == KaraokePhase.PAUSED) {
            Spacer(Modifier.height(8.dp))
            if (state.micEnabled) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Mic, contentDescription = null, tint = Mint, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    LevelBar(state.level, Modifier.weight(1f))
                    state.targetNote?.let { target ->
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.karaoke_target_note, target),
                            style = MaterialTheme.typography.labelLarge,
                            color = Violet
                        )
                    }
                    state.note?.let { name ->
                        Spacer(Modifier.width(8.dp))
                        Text(
                            name,
                            style = MaterialTheme.typography.labelLarge,
                            color = when (state.noteInKey) {
                                true -> Mint
                                false -> MaterialTheme.colorScheme.error
                                null -> TextMid
                            }
                        )
                    }
                }
                Text(
                    stringResource(
                        if (state.pitchScoring) R.string.karaoke_otsinka_za_notamy else R.string.karaoke_otsinka_za_holosnistyu
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMid
                )
                RouteHint(headphones)
            } else {
                Text(
                    stringResource(R.string.karaoke_bez_mikrofona_otsinka_ne),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMid
                )
            }
            MicIssueText(state.micIssue)
            WordCheckStatus(state.wordCheck)
            if (state.recognizedWords.isNotBlank()) {
                Text(
                    stringResource(R.string.karaoke_words_heard, state.recognizedWords),
                    style = MaterialTheme.typography.labelSmall,
                    color = Amber
                )
            }
        }
        state.message?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, style = MaterialTheme.typography.labelMedium, color = Amber)
        }
    }
}

@Composable
private fun ControlsPane(
    state: KaraokeUiState,
    useMic: Boolean,
    micGranted: Boolean,
    micBlocked: Boolean,
    headphones: Boolean,
    onUseMicChange: (Boolean) -> Unit,
    onToggleMonitor: () -> Unit,
    onOpenSettings: () -> Unit,
    onStart: () -> Unit,
    onSemitones: (Int) -> Unit,
    onLyricsOffset: (Long) -> Unit,
    onStartSync: () -> Unit,
    onStartReference: (Boolean) -> Unit,
    onEditMelody: () -> Unit,
    melodySource: () -> ReferenceMelody?,
    onSyncTap: () -> Unit,
    onSpeed: (Float) -> Unit,
    onVolume: (Int) -> Unit,
    onVolumeCommit: (Int) -> Unit,
    onTogglePause: () -> Unit,
    onRestart: () -> Unit,
    onFinish: () -> Unit,
    onCancelCountdown: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (state.phase) {
            KaraokePhase.READY -> {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TuningCard(state, onSemitones, onLyricsOffset, onSpeed, onVolume, onVolumeCommit)
                    OutlinedButton(onClick = onStartSync, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.sync_start))
                    }
                    Text(
                        stringResource(R.string.sync_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = { onStartReference(useMic && micGranted) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.reference_start))
                    }
                    Text(
                        stringResource(R.string.reference_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (state.canEditMelody) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onEditMelody, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.editor_open))
                            }
                            MelodyAuditionButton(source = melodySource, modifier = Modifier.weight(1f))
                        }
                    }
                    MicRow(useMic, micGranted, onUseMicChange)
                    if (micBlocked && !micGranted) MicBlockedCard(onOpenSettings)
                    if (useMic && micGranted) {
                        MicCheck(state, headphones, onToggleMonitor)
                    }
                }
                GradientButton(
                    text = stringResource(R.string.karaoke_pochaty),
                    icon = Icons.Rounded.PlayArrow,
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            KaraokePhase.COUNTDOWN -> OutlinedButton(onClick = onCancelCountdown, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.account_skasuvaty))
            }
            KaraokePhase.SINGING, KaraokePhase.PAUSED -> if (state.syncing) {
                SyncControls(state, onSyncTap, onFinish, onTogglePause)
            } else Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onRestart) {
                    Icon(Icons.Rounded.Replay, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.karaoke_spochatku))
                }
                FilledIconButton(onClick = onTogglePause, modifier = Modifier.size(64.dp)) {
                    val paused = state.phase == KaraokePhase.PAUSED
                    Icon(
                        if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = stringResource(if (paused) R.string.karaoke_prodovzhyty else R.string.karaoke_pause),
                        modifier = Modifier.size(32.dp)
                    )
                }
                Button(onClick = onFinish) {
                    Icon(Icons.Rounded.Stop, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.karaoke_zavershyty))
                }
            }
            KaraokePhase.SAVING -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.karaoke_zberihayemo_vykonannya), color = TextMid)
            }
            else -> Unit
        }
    }
}

@Composable
private fun ReferenceReviewDialog(
    review: ReferenceReview,
    onConfirm: () -> Unit,
    onSaveDraft: () -> Unit,
    onDiscard: () -> Unit,
    onEdit: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDiscard,
        title = { Text(stringResource(R.string.reference_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(
                        R.string.reference_summary,
                        review.noteCount,
                        review.range,
                        review.seconds,
                        review.confidencePercent?.let { "$it%" } ?: stringResource(R.string.reference_confidence_manual)
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (!review.usable) {
                    Text(stringResource(R.string.reference_low_confidence), style = MaterialTheme.typography.bodySmall, color = Amber)
                }
                Text(
                    stringResource(R.string.reference_note),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = onEdit, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.editor_open))
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.reference_save)) } },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onSaveDraft) { Text(stringResource(R.string.reference_save_as_draft)) }
                TextButton(onClick = onDiscard) { Text(stringResource(R.string.reference_discard)) }
            }
        }
    )
}

@Composable
private fun SyncReviewDialog(
    lines: List<ReviewLine>,
    onNudge: (Int, Long) -> Unit,
    onPlay: (Int) -> Unit,
    retimingIndex: Int?,
    currentPositionMs: Long,
    onRetiming: (Int) -> Unit,
    onSetCurrentTime: (Int) -> Unit,
    onCancelRetiming: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.sync_review_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.sync_review_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (retimingIndex != null) {
                    Text(
                        stringResource(R.string.sync_retime_hint, LrcFormatter.stamp(currentPositionMs).trim('[', ']')),
                        style = MaterialTheme.typography.labelMedium,
                        color = Amber
                    )
                }
                LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(lines) { index, line ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    (if (line.estimated) "≈ " else "") + LrcFormatter.stamp(line.timeMs).trim('[', ']'),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (line.estimated) Amber else TextMid
                                )
                                Text(line.text, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                            }
                            IconButton(onClick = { onPlay(index) }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.sync_review_play))
                            }
                            IconButton(onClick = { onNudge(index, -LyricsTapSync.NUDGE_MS) }) {
                                Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.karaoke_lyrics_earlier))
                            }
                            IconButton(onClick = { onNudge(index, LyricsTapSync.NUDGE_MS) }) {
                                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.karaoke_lyrics_later))
                            }
                            IconButton(onClick = { onRetiming(index) }) {
                                Icon(Icons.Rounded.Replay, contentDescription = stringResource(R.string.sync_retime))
                            }
                            if (retimingIndex == index) {
                                TextButton(onClick = { onSetCurrentTime(index) }) {
                                    Text(stringResource(R.string.sync_retime_set))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (retimingIndex != null) TextButton(onClick = onCancelRetiming) { Text(stringResource(R.string.sync_retime_cancel)) }
                TextButton(onClick = onConfirm) { Text(stringResource(R.string.sync_review_save)) }
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.sync_review_cancel)) } }
    )
}

@Composable
private fun SyncControls(state: KaraokeUiState, onSyncTap: () -> Unit, onFinish: () -> Unit, onResume: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.sync_progress, state.syncIndex + 1, state.syncTotal),
            style = MaterialTheme.typography.labelLarge,
            color = TextMid
        )
        Text(
            stringResource(R.string.sync_next, state.syncNext.orEmpty()),
            style = MaterialTheme.typography.titleMedium
        )
        if (state.phase == KaraokePhase.PAUSED) {
            Button(onClick = onResume, modifier = Modifier.fillMaxWidth().height(72.dp)) {
                Text(stringResource(R.string.sync_resume), style = MaterialTheme.typography.titleMedium)
            }
        } else {
            Button(onClick = onSyncTap, modifier = Modifier.fillMaxWidth().height(72.dp)) {
                Text(stringResource(R.string.sync_tap), style = MaterialTheme.typography.titleMedium)
            }
        }
        OutlinedButton(onClick = onFinish, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.sync_finish))
        }
    }
}

@Composable
private fun TuningCard(
    state: KaraokeUiState,
    onSemitones: (Int) -> Unit,
    onLyricsOffset: (Long) -> Unit,
    onSpeed: (Float) -> Unit,
    onVolume: (Int) -> Unit,
    onVolumeCommit: (Int) -> Unit
) {
    var localVolume by remember { mutableFloatStateOf(state.volume.toFloat()) }
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.karaoke_tonalnist_muzyky), modifier = Modifier.weight(1f))
                IconButton(onClick = { onSemitones(-1) }) { Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.karaoke_nyzhche)) }
                Text(
                    if (state.semitones > 0) "+${state.semitones}" else state.semitones.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.width(36.dp),
                    textAlign = TextAlign.Center
                )
                IconButton(onClick = { onSemitones(1) }) { Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.karaoke_vyshche)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.karaoke_lyrics_offset), modifier = Modifier.weight(1f))
                IconButton(onClick = { onLyricsOffset(-LyricsTiming.STEP_MS) }) { Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.karaoke_lyrics_earlier)) }
                Text(
                    stringResource(R.string.karaoke_offset_ms, if (state.lyricsOffsetMs > 0) "+${state.lyricsOffsetMs}" else state.lyricsOffsetMs.toString()),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.width(72.dp),
                    textAlign = TextAlign.Center
                )
                IconButton(onClick = { onLyricsOffset(LyricsTiming.STEP_MS) }) { Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.karaoke_lyrics_later)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.karaoke_temp), modifier = Modifier.weight(1f))
                listOf(0.8f, 1f, 1.2f).forEach { speed ->
                    FilterChip(
                        selected = state.speed == speed,
                        onClick = { onSpeed(speed) },
                        label = { Text("${speed}×") }
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.karaoke_huchnist_muzyky), modifier = Modifier.weight(1f))
                Text("${localVolume.roundToInt()} %", style = MaterialTheme.typography.labelMedium, color = TextMid)
            }
            Slider(
                value = localVolume,
                onValueChange = {
                    localVolume = it
                    onVolume(it.roundToInt())
                },
                onValueChangeFinished = { onVolumeCommit(localVolume.roundToInt()) },
                valueRange = 0f..100f
            )
        }
    }
}

@Composable
private fun MicRow(useMic: Boolean, micGranted: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Mic, contentDescription = null, tint = if (useMic) Violet else TextMid)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.karaoke_zapys_i_otsinka_cherez))
            Text(
                stringResource(if (micGranted) R.string.karaoke_headphones_hint else R.string.karaoke_permission_hint),
                style = MaterialTheme.typography.labelMedium,
                color = TextMid
            )
        }
        Switch(checked = useMic, onCheckedChange = onChange)
    }
}

@Composable
private fun LevelBar(level: Float, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { level },
        modifier = modifier.height(4.dp).clip(RoundedCornerShape(2.dp)),
        color = Mint,
        trackColor = OutlineColor
    )
}

@Composable
private fun RouteHint(headphones: Boolean) {
    val context = LocalContext.current
    val bluetooth = remember(headphones) { bluetoothConnected(context) }
    Text(
        stringResource(if (headphones) R.string.karaoke_route_headphones else R.string.karaoke_route_speaker),
        style = MaterialTheme.typography.labelSmall,
        color = if (headphones) TextMid else Amber
    )
    if (bluetooth) {
        Text(stringResource(R.string.karaoke_route_bluetooth), style = MaterialTheme.typography.labelSmall, color = Amber)
    }
}

@Composable
private fun MicIssueText(issue: MicIssue) {
    val message = when (issue) {
        MicIssue.NONE -> return
        MicIssue.SILENT -> R.string.karaoke_issue_silent
        MicIssue.UNAVAILABLE -> R.string.karaoke_issue_unavailable
        MicIssue.LOST -> R.string.karaoke_issue_lost
    }
    Text(stringResource(message), style = MaterialTheme.typography.labelMedium, color = Amber)
}

@Composable
private fun MicCheck(state: KaraokeUiState, headphones: Boolean, onToggle: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onToggle) {
                Icon(if (state.monitoring) Icons.Rounded.Stop else Icons.Rounded.Mic, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(if (state.monitoring) R.string.karaoke_mic_check_stop else R.string.karaoke_mic_check))
            }
            if (state.monitoring) {
                LevelBar(state.level, Modifier.weight(1f))
            }
        }
        if (state.monitoring) {
            TunerReadout(state.note, state.cents)
            MicSignalReadout(state)
            Text(
                "Чіткість визначення висоти: ${(state.pitchClarity * 100).toInt()}% (не оцінка правильності співу)",
                style = MaterialTheme.typography.labelSmall,
                color = TextMid
            )
            Text(stringResource(R.string.karaoke_mic_check_hint), style = MaterialTheme.typography.labelSmall, color = TextMid)
        }
        RouteHint(headphones)
        MicIssueText(state.micIssue)
    }
}


@Composable
private fun MicSignalReadout(state: KaraokeUiState) {
    val signal = state.signalQuality
    val label = when (signal.status) {
        MicSignalQuality.Status.NO_DATA -> "Очікування сигналу мікрофона…"
        MicSignalQuality.Status.TOO_QUIET -> "Сигнал дуже тихий — перевірте дозвіл, відстань і вибір мікрофона"
        MicSignalQuality.Status.USABLE -> "Сигнал надходить; це ще не підтверджує правильне розпізнавання співу"
        MicSignalQuality.Status.CLIPPING -> "Перевантаження мікрофона — зменште гучність або відсуньтесь"
    }
    Text(
        "$label\nРівень: ${signal.rms} RMS · пік: ${signal.peak} · перевантаження: ${signal.clippedPercent}%",
        style = MaterialTheme.typography.labelSmall,
        color = if (signal.status == MicSignalQuality.Status.CLIPPING) Amber else TextMid
    )
}

@Composable
private fun MicBlockedCard(onOpenSettings: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.karaoke_mic_blocked), style = MaterialTheme.typography.labelMedium, color = Amber)
            OutlinedButton(onClick = onOpenSettings) { Text(stringResource(R.string.karaoke_mic_settings)) }
        }
    }
}

private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (e: Exception) {
        return
    }
}

@Composable
private fun TunerReadout(note: String?, cents: Int?) {
    val deviation = cents ?: 0
    val tone = when {
        note == null -> TextMid
        abs(deviation) <= 15 -> Mint
        abs(deviation) <= 30 -> Amber
        else -> Danger
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(note ?: "—", style = MaterialTheme.typography.headlineMedium, color = tone)
            if (note != null) {
                Text(stringResource(R.string.karaoke_tuner_cents, deviation), style = MaterialTheme.typography.titleSmall, color = TextMid)
            }
        }
        Box(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(9.dp)).background(OutlineColor)) {
            Box(Modifier.align(Alignment.Center).width(2.dp).height(18.dp).background(TextMid))
            if (note != null) {
                Box(
                    Modifier
                        .align(BiasAlignment(deviation.coerceIn(-50, 50) / 50f, 0f))
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(tone)
                )
            }
        }
        if (note != null) {
            val hint = when {
                deviation < -15 -> R.string.karaoke_tuner_flat
                deviation > 15 -> R.string.karaoke_tuner_sharp
                else -> R.string.karaoke_tuner_ok
            }
            Text(stringResource(hint), style = MaterialTheme.typography.labelMedium, color = tone)
        }
    }
}

@Composable
private fun WordCheckStatus(state: WordCheckState) {
    val message = when (state) {
        WordCheckState.OFF -> return
        WordCheckState.LISTENING -> R.string.karaoke_words_listening
        WordCheckState.UNAVAILABLE -> R.string.karaoke_words_unavailable
        WordCheckState.ERROR -> R.string.karaoke_words_error
        WordCheckState.CONFLICT -> R.string.karaoke_words_conflict
    }
    Text(
        stringResource(message),
        style = MaterialTheme.typography.labelSmall,
        color = if (state == WordCheckState.LISTENING) TextMid else Amber
    )
}
