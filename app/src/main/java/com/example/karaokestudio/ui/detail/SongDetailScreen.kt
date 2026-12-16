package com.example.karaokestudio.ui.detail

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.karaokestudio.R
import com.example.karaokestudio.data.local.entity.Song
import com.example.karaokestudio.data.local.entity.SongReference
import com.example.karaokestudio.data.repository.SongRepository
import com.example.karaokestudio.domain.lyrics.LrcParser
import com.example.karaokestudio.ui.AppViewModelProvider
import com.example.karaokestudio.ui.common.UiState
import com.example.karaokestudio.ui.components.ConfirmDialog
import com.example.karaokestudio.ui.components.CoverArt
import com.example.karaokestudio.ui.components.DemoBadge
import com.example.karaokestudio.ui.components.EmptyView
import com.example.karaokestudio.ui.components.GradientButton
import com.example.karaokestudio.ui.components.ScoreChip
import com.example.karaokestudio.ui.components.ScreenTopBar
import com.example.karaokestudio.ui.components.SectionHeader
import com.example.karaokestudio.ui.components.UiStateContent
import com.example.karaokestudio.ui.components.formatDateTime
import com.example.karaokestudio.ui.components.formatDuration
import com.example.karaokestudio.ui.theme.Pink

@Composable
fun SongDetailScreen(
    onBack: () -> Unit,
    onSing: (Long) -> Unit,
    onOpenResult: (Long) -> Unit,
    viewModel: SongDetailViewModel = viewModel(factory = AppViewModelProvider.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val leaderboard by viewModel.leaderboard.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.replaceAudio(uri)
    }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.replaceCover(uri)
    }
    val title = ((state as? UiState.Success)?.data?.song?.title) ?: stringResource(R.string.detail_song_fallback)

    LaunchedEffect(Unit) {
        viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(
            title = title,
            onBack = onBack,
            actions = {
                val data = (state as? UiState.Success)?.data
                val song = data?.song
                if (data != null && song != null) {
                    IconButton(onClick = viewModel::toggleFavorite) {
                        Icon(
                            if (data.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = stringResource(if (data.isFavorite) R.string.common_remove_favorite else R.string.common_add_favorite),
                            tint = if (data.isFavorite) Pink else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!song.isDemo && song.slug == null) {
                        IconButton(onClick = { editing = true }) {
                            Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.detail_edit))
                        }
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.detail_vydalyty_pisnyu_2))
                        }
                    }
                }
            }
        )
        UiStateContent(state, onRetry = viewModel::retry) { data ->
            val song = data.song
            if (song == null) {
                EmptyView(
                    icon = Icons.Rounded.MusicNote,
                    title = stringResource(R.string.detail_pisnyu_ne_znaydeno),
                    subtitle = stringResource(R.string.detail_mozhlyvo_yiyi_bilshe_nemaye),
                    actionText = stringResource(R.string.common_nazad),
                    onAction = onBack
                )
            } else {
                DetailContent(
                    song,
                    data,
                    leaderboard,
                    viewModel::reloadLeaderboard,
                    viewModel::approveReferenceDraft,
                    viewModel::deleteReferenceDraft,
                    onSing,
                    onOpenResult
                )
            }
        }
    }

    val editable = (state as? UiState.Success)?.data?.song
    if (editing && editable != null) {
        EditSongDialog(
            song = editable,
            onSave = { title, artist, genre ->
                viewModel.saveDetails(title, artist, genre)
                editing = false
            },
            onReplaceAudio = { audioPicker.launch(arrayOf("audio/*")) },
            onReplaceCover = { coverPicker.launch(arrayOf("image/*")) },
            onRemoveCover = viewModel::removeCover,
            onDismiss = { editing = false }
        )
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.detail_vydalyty_pisnyu),
            text = stringResource(R.string.detail_pisnyu_yiyi_audiofayl_vykonannya),
            confirmText = stringResource(R.string.account_vydalyty),
            onConfirm = {
                confirmDelete = false
                viewModel.deleteSong(onBack)
            },
            onDismiss = { confirmDelete = false }
        )
    }
}

@Composable
private fun EditSongDialog(
    song: Song,
    onSave: (String, String, String) -> Unit,
    onReplaceAudio: () -> Unit,
    onReplaceCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(song.id) { mutableStateOf(song.title) }
    var artist by remember(song.id) { mutableStateOf(song.artist) }
    var genre by remember(song.id) { mutableStateOf(song.genre) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.detail_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it.take(SongRepository.MAX_TITLE) }, label = { Text(stringResource(R.string.detail_field_title)) }, singleLine = true)
                OutlinedTextField(artist, { artist = it.take(SongRepository.MAX_TITLE) }, label = { Text(stringResource(R.string.detail_field_artist)) }, singleLine = true)
                OutlinedTextField(genre, { genre = it.take(30) }, label = { Text(stringResource(R.string.detail_field_genre)) }, singleLine = true)
                OutlinedButton(onClick = onReplaceAudio, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.detail_replace_audio))
                }
                OutlinedButton(onClick = onReplaceCover, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.detail_replace_cover))
                }
                if (song.coverSource != null) {
                    TextButton(onClick = onRemoveCover) { Text(stringResource(R.string.detail_remove_cover)) }
                }
                Text(
                    stringResource(R.string.detail_replace_audio_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(title, artist, genre) }) { Text(stringResource(R.string.detail_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.editor_close)) } }
    )
}

@Composable
private fun DetailContent(
    song: Song,
    data: SongDetailData,
    leaderboard: LeaderboardUi,
    onReloadLeaderboard: () -> Unit,
    onApproveReference: (Long) -> Unit,
    onDeleteReference: (Long) -> Unit,
    onSing: (Long) -> Unit,
    onOpenResult: (Long) -> Unit
) {
    val previewLines = remember(song.id) {
        LrcParser.parse(song.lyrics, song.durationMs).map { it.text }.filter { it.isNotBlank() }.take(4)
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        CoverArt(song.coverSource, Modifier.fillMaxWidth().aspectRatio(1.6f), corner = 24.dp)
        Column {
            Text(song.title, style = MaterialTheme.typography.headlineMedium)
            Text(song.artist, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                InfoPill(song.genre)
                InfoPill(formatDuration(song.durationMs))
                if (song.isDemo) DemoBadge()
            }
        }
        GradientButton(
            text = stringResource(R.string.common_spivaty),
            icon = Icons.Rounded.Mic,
            onClick = { onSing(song.id) },
            modifier = Modifier.fillMaxWidth()
        )

        Column {
            SectionHeader(stringResource(R.string.addsong_tekst_pisni))
            Spacer(Modifier.height(8.dp))
            if (previewLines.isEmpty()) {
                Text(stringResource(R.string.detail_dlya_tsiyeyi_pisni_tekst), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                previewLines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
                Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (song.isDemo) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.detail_testova_pisnya_tekst_i),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (data.references.isNotEmpty()) {
            Column {
                SectionHeader(stringResource(R.string.detail_reference_versions))
                Spacer(Modifier.height(8.dp))
                val defaultAuthor = stringResource(R.string.profile_im_ya_spivaka)
                data.references.forEach { reference ->
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(stringResource(R.string.detail_reference_version, reference.version), style = MaterialTheme.typography.titleSmall)
                                Text(
                                    stringResource(
                                        when (reference.status) {
                                            SongReference.STATUS_APPROVED -> R.string.detail_reference_approved
                                            SongReference.STATUS_ARCHIVED -> R.string.detail_reference_archived
                                            else -> R.string.detail_reference_draft
                                        }
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                stringResource(R.string.detail_reference_info, reference.authorName.ifBlank { defaultAuthor }, reference.confidence?.let { "${(it * 100).toInt()} %" } ?: "—"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (reference.status == SongReference.STATUS_DRAFT) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { onApproveReference(reference.id) }) {
                                        Text(stringResource(R.string.detail_reference_approve))
                                    }
                                    TextButton(onClick = { onDeleteReference(reference.id) }) {
                                        Text(stringResource(R.string.account_vydalyty))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        LeaderboardSection(leaderboard, onReloadLeaderboard)

        Column {
            SectionHeader(stringResource(R.string.detail_moyi_vykonannya))
            Spacer(Modifier.height(8.dp))
            if (data.performances.isEmpty()) {
                Text(stringResource(R.string.detail_vy_shche_ne_spivaly), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val best = data.performances.mapNotNull { it.score }.maxOrNull()
                Text(
                    stringResource(R.string.detail_sprob_naykrashchyy_rezultat, data.performances.size, best ?: "—"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                data.performances.take(3).forEach { p ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .clickable { onOpenResult(p.id) }
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(formatDateTime(p.performedAt))
                        ScoreChip(p.score)
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoPill(text: String) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceVariant) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun LeaderboardSection(state: LeaderboardUi, onReload: () -> Unit) {
    if (state is LeaderboardUi.Hidden) return
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SectionHeader(stringResource(R.string.detail_reytynh_hravtsiv)) }
            IconButton(onClick = onReload) {
                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.detail_onovyty_reytynh))
            }
        }
        Spacer(Modifier.height(8.dp))
        when (state) {
            is LeaderboardUi.Loading -> Text(stringResource(R.string.detail_zavantazhuyemo_reytynh), color = MaterialTheme.colorScheme.onSurfaceVariant)
            is LeaderboardUi.Failed -> {
                Text(state.message, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onReload) { Text(stringResource(R.string.common_povtoryty)) }
            }
            is LeaderboardUi.Loaded -> LeaderboardRows(state)
            is LeaderboardUi.Hidden -> Unit
        }
    }
}

@Composable
private fun LeaderboardRows(state: LeaderboardUi.Loaded) {
    if (state.entries.isEmpty()) {
        Text(
            stringResource(R.string.detail_shche_nikhto_ne_otrymav),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        state.entries.forEach { entry ->
            LeaderboardRow(entry.rank, entry.nickname, entry.bestScore, entry.attempts, highlighted = state.me?.rank == entry.rank)
        }
        val me = state.me
        if (me != null && state.entries.none { it.rank == me.rank }) {
            Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            LeaderboardRow(me.rank, me.nickname, me.bestScore, me.attempts, highlighted = true)
        }
        Text(
            stringResource(if (state.signedIn) R.string.leaderboard_total else R.string.leaderboard_total_sign_in, state.total),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LeaderboardRow(rank: Int, nickname: String, score: Int, attempts: Int, highlighted: Boolean) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("$rank", style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(28.dp))
            Column(Modifier.weight(1f)) {
                Text(nickname, style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.detail_sprob, attempts), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ScoreChip(score)
        }
    }
}
