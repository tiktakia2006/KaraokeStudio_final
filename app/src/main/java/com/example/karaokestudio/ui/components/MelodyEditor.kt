package com.example.karaokestudio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.karaokestudio.R
import com.example.karaokestudio.audio.MelodyAuditioner
import com.example.karaokestudio.domain.melody.MelodyEditing
import com.example.karaokestudio.domain.melody.MelodyHistory
import com.example.karaokestudio.domain.melody.MelodyNote
import com.example.karaokestudio.domain.melody.ReferenceMelody
import com.example.karaokestudio.domain.pitch.NoteMath
import com.example.karaokestudio.ui.theme.Mint
import com.example.karaokestudio.ui.theme.OutlineColor
import com.example.karaokestudio.ui.theme.Violet
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

private const val DP_PER_SECOND = 90
private const val ROLL_HEIGHT_DP = 220
private const val MIN_ROWS = 12
private const val ROW_PADDING = 2
private const val BLACK_KEYS = "1,3,6,8,10"

@Composable
fun PianoRoll(melody: ReferenceMelody, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val notes = melody.notes
    val lowest = ((notes.minOfOrNull { it.midi } ?: 55) - ROW_PADDING).coerceAtLeast(ReferenceMelody.MIN_MIDI)
    val highest = maxOf(((notes.maxOfOrNull { it.midi } ?: 67) + ROW_PADDING), lowest + MIN_ROWS - 1)
    val rows = highest - lowest + 1
    val seconds = maxOf(5, ceil(melody.lastEndMs / 1000.0).toInt() + 1)
    val totalMs = seconds * 1000f
    val barColor = Violet
    val selectedColor = Mint
    val gridColor = OutlineColor
    val shade = MaterialTheme.colorScheme.surfaceVariant

    Row(modifier.horizontalScroll(rememberScrollState())) {
        Canvas(
            Modifier
                .width((seconds * DP_PER_SECOND).dp)
                .height(ROLL_HEIGHT_DP.dp)
                .pointerInput(melody) {
                    detectTapGestures { tap ->
                        val ms = tap.x / size.width * totalMs
                        val row = highest - (tap.y / size.height * rows).toInt()
                        val index = notes.indexOfFirst { ms >= it.startMs && ms <= it.endMs && abs(it.midi - row) <= 0 }
                        val nearest = if (index >= 0) index else notes.indexOfFirst { ms >= it.startMs && ms <= it.endMs && abs(it.midi - row) <= 1 }
                        onSelect(nearest)
                    }
                }
        ) {
            val rowHeight = size.height / rows
            for (row in 0 until rows) {
                val midi = highest - row
                if (BLACK_KEYS.split(',').contains((midi % 12).toString())) {
                    drawRect(shade, Offset(0f, row * rowHeight), Size(size.width, rowHeight))
                }
            }
            for (second in 0..seconds) {
                val x = second * size.width / seconds
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
            }
            for (row in 0..rows) {
                drawLine(gridColor, Offset(0f, row * rowHeight), Offset(size.width, row * rowHeight), strokeWidth = 0.5f)
            }
            notes.forEachIndexed { index, note ->
                val left = note.startMs / totalMs * size.width
                val width = (note.durationMs / totalMs * size.width).coerceAtLeast(3f)
                val top = (highest - note.midi) * rowHeight
                drawRoundRect(
                    color = if (index == selected) selectedColor else barColor,
                    topLeft = Offset(left, top + 1f),
                    size = Size(width, rowHeight - 2f),
                    cornerRadius = CornerRadius(4f, 4f)
                )
            }
        }
    }
}

@Composable
fun MelodyEditorDialog(initial: ReferenceMelody, onSave: (ReferenceMelody) -> Unit, onDismiss: () -> Unit) {
    val history = remember { MelodyHistory(initial) }
    var melody by remember { mutableStateOf(initial) }
    var selected by remember { mutableStateOf(-1) }
    var playing by remember { mutableStateOf(false) }
    val auditioner = remember { MelodyAuditioner() }
    DisposableEffect(Unit) { onDispose { auditioner.stop() } }

    fun nearest(next: ReferenceMelody, old: MelodyNote?): Int {
        if (old == null || next.notes.isEmpty()) return -1
        return next.notes.indices.minByOrNull { abs(next.notes[it].startMs - old.startMs) + abs(next.notes[it].midi - old.midi) * 50L } ?: -1
    }

    fun edit(change: (ReferenceMelody) -> ReferenceMelody) {
        val old = melody.notes.getOrNull(selected)
        history.push(change(melody))
        melody = history.current
        selected = nearest(melody, old)
    }

    val note = melody.notes.getOrNull(selected)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().padding(8.dp), shape = MaterialTheme.shapes.large) {
            Column(
                Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(stringResource(R.string.editor_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.editor_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PianoRoll(melody, selected, { selected = it }, Modifier.fillMaxWidth())
                Text(
                    if (note == null) {
                        stringResource(R.string.editor_nothing_selected, melody.notes.size)
                    } else {
                        stringResource(
                            R.string.editor_selected,
                            NoteMath.noteName(note.midi.toDouble()),
                            String.format(Locale.ROOT, "%.2f", note.startMs / 1000.0),
                            String.format(Locale.ROOT, "%.2f", note.endMs / 1000.0)
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                EditorRow(
                    stringResource(R.string.editor_pitch_down) to { edit { MelodyEditing.shiftPitch(it, selected, -1) } },
                    stringResource(R.string.editor_pitch_up) to { edit { MelodyEditing.shiftPitch(it, selected, 1) } },
                    enabled = note != null
                )
                EditorRow(
                    stringResource(R.string.editor_start_earlier) to { edit { MelodyEditing.moveStart(it, selected, -MelodyEditing.STEP_MS) } },
                    stringResource(R.string.editor_start_later) to { edit { MelodyEditing.moveStart(it, selected, MelodyEditing.STEP_MS) } },
                    enabled = note != null
                )
                EditorRow(
                    stringResource(R.string.editor_end_earlier) to { edit { MelodyEditing.moveEnd(it, selected, -MelodyEditing.STEP_MS) } },
                    stringResource(R.string.editor_end_later) to { edit { MelodyEditing.moveEnd(it, selected, MelodyEditing.STEP_MS) } },
                    enabled = note != null
                )
                EditorRow(
                    stringResource(R.string.editor_move_left) to { edit { MelodyEditing.move(it, selected, -MelodyEditing.STEP_MS) } },
                    stringResource(R.string.editor_move_right) to { edit { MelodyEditing.move(it, selected, MelodyEditing.STEP_MS) } },
                    enabled = note != null
                )
                EditorRow(
                    stringResource(R.string.editor_split) to { note?.let { n -> edit { MelodyEditing.split(it, selected, (n.startMs + n.endMs) / 2) } } },
                    stringResource(R.string.editor_merge) to { edit { MelodyEditing.mergeWithNext(it, selected) } },
                    stringResource(R.string.editor_delete) to { edit { MelodyEditing.remove(it, selected) } },
                    enabled = note != null
                )
                EditorRow(
                    stringResource(R.string.editor_add) to {
                        val start = (note?.endMs ?: melody.lastEndMs) + MelodyEditing.STEP_MS
                        edit { MelodyEditing.add(it, start, note?.midi ?: DEFAULT_MIDI) }
                        selected = MelodyEditing.indexOf(melody, start, note?.midi ?: DEFAULT_MIDI)
                    },
                    stringResource(R.string.editor_transpose_down) to { edit { MelodyEditing.transpose(it, -1) } },
                    stringResource(R.string.editor_transpose_up) to { edit { MelodyEditing.transpose(it, 1) } },
                    enabled = true
                )
                EditorRow(
                    stringResource(R.string.editor_undo) to {
                        melody = history.undo()
                        selected = -1
                    },
                    stringResource(R.string.editor_redo) to {
                        melody = history.redo()
                        selected = -1
                    },
                    stringResource(if (playing) R.string.editor_stop else R.string.editor_play) to {
                        if (playing) {
                            auditioner.stop()
                            playing = false
                        } else {
                            playing = true
                            auditioner.play(melody, note?.startMs ?: 0L) { playing = false }
                        }
                    },
                    enabled = true
                )
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.editor_close)) }
                    TextButton(onClick = { onSave(melody) }) { Text(stringResource(R.string.editor_save)) }
                }
            }
        }
    }
}

@Composable
private fun EditorRow(vararg actions: Pair<String, () -> Unit>, enabled: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        actions.forEach { (label, action) ->
            OutlinedButton(onClick = action, enabled = enabled, modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

@Composable
fun MelodyAuditionButton(source: () -> ReferenceMelody?, modifier: Modifier = Modifier) {
    val auditioner = remember { MelodyAuditioner() }
    var playing by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { auditioner.stop() } }
    OutlinedButton(
        onClick = {
            if (playing) {
                auditioner.stop()
                playing = false
            } else {
                val current = source() ?: return@OutlinedButton
                playing = true
                auditioner.play(current) { playing = false }
            }
        },
        modifier = modifier
    ) {
        Text(stringResource(if (playing) R.string.editor_stop else R.string.editor_listen))
    }
}

private const val DEFAULT_MIDI = 60
