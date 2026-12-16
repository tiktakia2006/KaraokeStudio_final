package com.example.karaokestudio.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.karaokestudio.R
import com.example.karaokestudio.data.settings.GUIDE_CHOICES
import com.example.karaokestudio.domain.lyrics.LyricsLanguage
import com.example.karaokestudio.domain.lyrics.LyricsTapSync
import com.example.karaokestudio.ui.AppViewModelProvider
import com.example.karaokestudio.ui.components.ConfirmDialog
import com.example.karaokestudio.ui.components.ScreenTopBar
import com.example.karaokestudio.ui.theme.Danger
import kotlin.math.roundToInt

private enum class DangerAction { HISTORY, FAVORITES }

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenAccount: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory)
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) viewModel.exportLibrary(uri)
    }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.restoreLibrary(uri)
    }
    val session by viewModel.session.collectAsStateWithLifecycle()
    val calibration by viewModel.calibration.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.beginCalibration() else viewModel.calibrationPermissionDenied()
    }
    val onCalibrateClick = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) viewModel.beginCalibration() else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
    val snackbar = remember { SnackbarHostState() }
    var pending by remember { mutableStateOf<DangerAction?>(null) }

    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(it) } }

    Scaffold(
        topBar = { ScreenTopBar(stringResource(R.string.profile_nalashtuvannya), onBack = onBack) },
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbar) }
    ) { inner ->
        Column(
            Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            SettingsGroup(stringResource(R.string.settings_spivannya)) {
                ChoiceSetting(
                    title = stringResource(R.string.settings_vidlik_pered_startom),
                    options = listOf(0, 3, 5),
                    selected = settings.countdownSeconds,
                    label = { if (it == 0) context.getString(R.string.settings_no_countdown) else context.getString(R.string.settings_seconds_short, it) },
                    onSelect = { value -> viewModel.update { it.copy(countdownSeconds = value) } }
                )
                SliderSetting(
                    title = stringResource(R.string.settings_rozmir_tekstu_pisni),
                    value = settings.lyricsSizeSp,
                    range = 18..36,
                    format = { "$it sp" },
                    onCommit = { value -> viewModel.update { it.copy(lyricsSizeSp = value) } }
                )
                SwitchSetting(
                    title = stringResource(R.string.settings_ne_vymykaty_ekran_pid),
                    checked = settings.keepScreenOn,
                    onChange = { value -> viewModel.update { it.copy(keepScreenOn = value) } }
                )
            }
            SettingsGroup(stringResource(R.string.settings_mikrofon_i_zapys)) {
                SliderSetting(
                    title = stringResource(R.string.settings_chutlyvist_mikrofona),
                    value = settings.micSensitivity,
                    range = 0..100,
                    format = { "$it %" },
                    onCommit = { value -> viewModel.update { it.copy(micSensitivity = value) } }
                )
                OutlinedButton(onClick = onCalibrateClick, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_nalashtuvaty_chutlyvist_avtomatychno))
                }
                SwitchSetting(
                    title = stringResource(R.string.settings_word_check),
                    checked = settings.wordCheck,
                    onChange = { value -> viewModel.update { it.copy(wordCheck = value) } }
                )
                Text(
                    stringResource(R.string.settings_word_check_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ChoiceSetting(
                    title = stringResource(R.string.settings_word_language),
                    options = LyricsLanguage.choices,
                    selected = settings.wordLanguage,
                    label = {
                        context.getString(
                            when (it) {
                                LyricsLanguage.UKRAINIAN -> R.string.word_language_uk
                                LyricsLanguage.ENGLISH -> R.string.word_language_en
                                else -> R.string.word_language_auto
                            }
                        )
                    },
                    onSelect = { value -> viewModel.update { it.copy(wordLanguage = value) } }
                )
                ChoiceSetting(
                    title = stringResource(R.string.settings_guide),
                    options = GUIDE_CHOICES,
                    selected = settings.guidePercent,
                    label = { context.getString(R.string.settings_guide_value, it) },
                    onSelect = { value -> viewModel.update { it.copy(guidePercent = value) } }
                )
                Text(
                    stringResource(R.string.settings_guide_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ChoiceSetting(
                    title = stringResource(R.string.settings_sync_reaction),
                    options = LyricsTapSync.REACTION_CHOICES,
                    selected = settings.syncReactionMs,
                    label = { context.getString(R.string.karaoke_offset_ms, it.toString()) },
                    onSelect = { value -> viewModel.update { it.copy(syncReactionMs = value) } }
                )
                SwitchSetting(
                    title = stringResource(R.string.settings_voice_processing),
                    checked = settings.voiceProcessing,
                    onChange = { value -> viewModel.update { it.copy(voiceProcessing = value) } }
                )
                Text(
                    stringResource(R.string.settings_voice_processing_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = { exportPicker.launch("karaoke-library.zip") }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.backup_export))
                }
                OutlinedButton(onClick = { importPicker.launch(arrayOf("application/zip", "application/octet-stream")) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.backup_import))
                }
                Text(
                    stringResource(R.string.backup_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SwitchSetting(
                    title = stringResource(R.string.settings_zberihaty_zapysy_holosu),
                    checked = settings.saveRecordings,
                    onChange = { value -> viewModel.update { it.copy(saveRecordings = value) } }
                )
            }
            SettingsGroup(stringResource(R.string.settings_merezha)) {
                SwitchSetting(
                    title = stringResource(R.string.settings_onlayn_funktsiyi_poshuk_tekstu),
                    checked = session?.onlineFeatures ?: true,
                    onChange = viewModel::setOnlineFeatures
                )
                OutlinedButton(onClick = onOpenAccount, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.profile_oblikovyy_zapys_i_synkhronizatsiya))
                }
            }
            SettingsGroup(stringResource(R.string.settings_dani)) {
                OutlinedButton(onClick = viewModel::reloadDemo, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_dodaty_demonstratsiynu_istoriyu))
                }
                OutlinedButton(onClick = { pending = DangerAction.HISTORY }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_ochystyty_istoriyu_vykonan))
                }
                OutlinedButton(onClick = { pending = DangerAction.FAVORITES }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_ochystyty_obrane))
                }
            }
        }
    }

    CalibrationDialog(
        state = calibration,
        onStartNoise = viewModel::measureNoise,
        onStartVoice = viewModel::measureVoice,
        onApply = viewModel::applyCalibration,
        onDismiss = viewModel::cancelCalibration
    )

    pending?.let { action ->
        ConfirmDialog(
            title = stringResource(if (action == DangerAction.HISTORY) R.string.settings_clear_history_title else R.string.settings_clear_favorites_title),
            text = stringResource(
                if (action == DangerAction.HISTORY) R.string.settings_clear_history_text
                else R.string.settings_clear_favorites_text
            ),
            confirmText = stringResource(R.string.settings_ochystyty),
            onConfirm = {
                if (action == DangerAction.HISTORY) viewModel.clearHistory() else viewModel.clearFavorites()
                pending = null
            },
            onDismiss = { pending = null }
        )
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
        }
    }
}

@Composable
private fun SwitchSetting(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun <T> ChoiceSetting(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    Column {
        Text(title)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { Text(label(option)) }
                )
            }
        }
    }
}

@Composable
private fun SliderSetting(
    title: String,
    value: Int,
    range: IntRange,
    format: (Int) -> String,
    onCommit: (Int) -> Unit
) {
    var local by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title)
            Text(format(local.roundToInt()), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = local,
            onValueChange = { local = it },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            onValueChangeFinished = { onCommit(local.roundToInt()) }
        )
    }
}

@Composable
private fun CalibrationDialog(
    state: CalibrationUi,
    onStartNoise: () -> Unit,
    onStartVoice: () -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    if (state is CalibrationUi.Hidden) return
    val measuring = state is CalibrationUi.Measuring
    AlertDialog(
        onDismissRequest = { if (!measuring) onDismiss() },
        title = { Text(stringResource(R.string.settings_nalashtuvannya_mikrofona)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (state) {
                    is CalibrationUi.Intro -> Text(
                        stringResource(R.string.settings_spershu_vymiryayemo_shum_navkolo)
                    )
                    is CalibrationUi.Measuring -> {
                        CircularProgressIndicator()
                        Text(stringResource(if (state.step == 1) R.string.settings_listening_noise else R.string.settings_listening_voice))
                    }
                    is CalibrationUi.AskVoice -> Text(
                        stringResource(R.string.settings_teper_zaspivayte_bud_shcho)
                    )
                    is CalibrationUi.Done -> {
                        Text(stringResource(R.string.settings_rekomendovana_chutlyvist, state.recommendation.sensitivity))
                        Text(
                            stringResource(R.string.settings_riven_shumu_riven_holosu, state.recommendation.noiseLevel, state.recommendation.voiceLevel, state.recommendation.threshold),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    is CalibrationUi.Failed -> Text(state.message, color = Danger)
                    is CalibrationUi.Hidden -> Unit
                }
            }
        },
        confirmButton = {
            when (state) {
                is CalibrationUi.Intro -> TextButton(onClick = onStartNoise) { Text(stringResource(R.string.karaoke_pochaty)) }
                is CalibrationUi.AskVoice -> TextButton(onClick = onStartVoice) { Text(stringResource(R.string.settings_hotovo_spivayu)) }
                is CalibrationUi.Done -> TextButton(onClick = onApply) { Text(stringResource(R.string.settings_zastosuvaty)) }
                is CalibrationUi.Failed -> TextButton(onClick = onDismiss) { Text(stringResource(R.string.account_zakryty)) }
                is CalibrationUi.Measuring, is CalibrationUi.Hidden -> Unit
            }
        },
        dismissButton = {
            if (!measuring && state !is CalibrationUi.Failed) TextButton(onClick = onDismiss) { Text(stringResource(R.string.account_skasuvaty)) }
        }
    )
}
