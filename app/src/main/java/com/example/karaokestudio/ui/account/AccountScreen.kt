package com.example.karaokestudio.ui.account

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.karaokestudio.R
import com.example.karaokestudio.data.remote.SessionState
import com.example.karaokestudio.data.sync.SyncStatus
import com.example.karaokestudio.ui.AppViewModelProvider
import com.example.karaokestudio.ui.components.ConfirmDialog
import com.example.karaokestudio.ui.components.ScreenTopBar
import com.example.karaokestudio.ui.components.formatDateTime
import com.example.karaokestudio.ui.theme.Danger

@Composable
fun AccountScreen(
    onBack: () -> Unit,
    viewModel: AccountViewModel = viewModel(factory = AppViewModelProvider.Factory)
) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    var passwordDialog by remember { mutableStateOf(false) }
    var deleteDialog by remember { mutableStateOf(false) }
    var signOutDialog by remember { mutableStateOf(false) }
    val session = ui.session

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenTopBar(stringResource(R.string.account_oblikovyy_zapys), onBack = onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ui.form.message?.let { MessageCard(it, viewModel::clearMessage) }
            if (session != null) {
                if (session.signedIn) {
                    ProfileCard(
                        session = session,
                        onChangePassword = { passwordDialog = true },
                        onSignOut = { signOutDialog = true },
                        onDelete = { deleteDialog = true }
                    )
                } else {
                    AuthCard(ui.form, viewModel)
                }
                SyncCard(ui, session, viewModel)
                ServerCard(ui.form, session, viewModel)
                LegalCard(session.serverUrl)
            }
        }
    }

    if (passwordDialog) {
        PasswordDialog(
            onSubmit = { current, new, done -> viewModel.changePassword(current, new, done) },
            onDismiss = { passwordDialog = false }
        )
    }
    if (deleteDialog) {
        DeleteDialog(
            onSubmit = { password, done -> viewModel.deleteAccount(password, done) },
            onDismiss = { deleteDialog = false }
        )
    }
    if (signOutDialog) {
        ConfirmDialog(
            title = stringResource(R.string.account_vyyty_z_oblikovoho_zapysu),
            text = stringResource(R.string.account_dani_na_prystroyi_zalyshatsya),
            confirmText = stringResource(R.string.account_vyyty),
            onConfirm = {
                signOutDialog = false
                viewModel.signOut()
            },
            onDismiss = { signOutDialog = false }
        )
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun MessageCard(text: String, onClose: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onPrimaryContainer)
            TextButton(onClick = onClose) { Text(stringResource(R.string.account_zakryty)) }
        }
    }
}

@Composable
private fun AuthCard(form: AccountForm, viewModel: AccountViewModel) {
    val register = form.mode == AuthMode.REGISTER
    SectionCard(stringResource(if (register) R.string.account_reyestratsiya else R.string.account_vkhid)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !register,
                onClick = { viewModel.setMode(AuthMode.SIGN_IN) },
                label = { Text(stringResource(R.string.account_vkhid)) }
            )
            FilterChip(
                selected = register,
                onClick = { viewModel.setMode(AuthMode.REGISTER) },
                label = { Text(stringResource(R.string.account_reyestratsiya)) }
            )
        }
        OutlinedTextField(
            value = form.username,
            onValueChange = viewModel::onUsername,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.account_im_ya_korystuvacha)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii)
        )
        if (register) {
            OutlinedTextField(
                value = form.nickname,
                onValueChange = viewModel::onNickname,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.account_nikneym_u_reytynhu)) },
                singleLine = true,
                supportingText = { Text(stringResource(R.string.account_yakshcho_zalyshyty_porozhnim_vizmemo)) }
            )
        }
        OutlinedTextField(
            value = form.password,
            onValueChange = viewModel::onPassword,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.account_parol)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            supportingText = { if (register) Text(stringResource(R.string.account_shchonaymenshe_8_symvoliv)) }
        )
        form.error?.let { Text(it, color = Danger, style = MaterialTheme.typography.bodyMedium) }
        Button(onClick = viewModel::submit, enabled = !form.busy, modifier = Modifier.fillMaxWidth()) {
            if (form.busy) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(stringResource(if (register) R.string.account_create else R.string.account_sign_in))
        }
        Text(
            stringResource(R.string.account_oblikovyy_zapys_potriben_shchob),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ProfileCard(
    session: SessionState,
    onChangePassword: () -> Unit,
    onSignOut: () -> Unit,
    onDelete: () -> Unit
) {
    SectionCard(stringResource(R.string.account_vy_uviyshly)) {
        Column {
            Text(session.nickname ?: session.username.orEmpty(), style = MaterialTheme.typography.titleLarge)
            Text(
                "@${session.username.orEmpty()}" + if (session.role == "admin") " · " + stringResource(R.string.account_role_admin) else "",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        OutlinedButton(onClick = onChangePassword, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.account_zminyty_parol)) }
        OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.account_vyyty)) }
        TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.account_vydalyty_oblikovyy_zapys_2), color = Danger)
        }
    }
}

@Composable
private fun SyncCard(ui: AccountUiState, session: SessionState, viewModel: AccountViewModel) {
    val running = ui.syncStatus is SyncStatus.Running
    SectionCard(stringResource(R.string.account_synkhronizatsiya)) {
        Text(syncSummary(ui, session), style = MaterialTheme.typography.bodyMedium)
        if (ui.pending > 0) {
            Text(
                stringResource(R.string.account_ochikuyut_vidpravlennya, ui.pending),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!ui.online) {
            Text(
                stringResource(R.string.account_nemaye_merezhi_zminy_zberezhutsya),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Button(onClick = viewModel::syncNow, enabled = !running, modifier = Modifier.fillMaxWidth()) {
            if (running) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(stringResource(if (session.signedIn) R.string.account_sync_now else R.string.account_update_catalog))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.account_avtomatychna_synkhronizatsiya))
                Text(
                    stringResource(if (session.signedIn) R.string.account_autosync_hint_signed_in else R.string.account_autosync_hint_signed_out),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = session.autoSync && session.signedIn,
                onCheckedChange = viewModel::setAutoSync,
                enabled = session.signedIn
            )
        }
    }
}

@Composable
private fun syncSummary(ui: AccountUiState, session: SessionState): String {
    val status = ui.syncStatus
    return when {
        status is SyncStatus.Running -> stringResource(R.string.account_sync_running)
        status is SyncStatus.Failed -> stringResource(R.string.account_sync_failed, status.message)
        status is SyncStatus.Success -> {
            val report = status.report
            val sent = report.pushed + report.stale
            val done = stringResource(R.string.account_sync_done, formatDateTime(status.at))
            val updated = stringResource(R.string.account_sync_catalog_updated, report.catalogUpdated)
            val exchange = if (session.signedIn) stringResource(R.string.account_sync_sent_received, sent, report.pulled) else ""
            val deferred = if (report.pullDeferred) " " + stringResource(R.string.account_sync_pull_deferred) else ""
            val rejected = if (report.rejected > 0) " " + stringResource(R.string.account_sync_rejected, report.rejected) else ""
            "$done $updated$exchange.$deferred$rejected"
        }
        session.lastSyncError != null -> stringResource(R.string.account_sync_failed, session.lastSyncError)
        session.lastSyncAt > 0 -> stringResource(R.string.account_sync_last, formatDateTime(session.lastSyncAt))
        else -> stringResource(R.string.account_sync_never)
    }
}

@Composable
private fun ServerCard(form: AccountForm, session: SessionState, viewModel: AccountViewModel) {
    SectionCard(stringResource(R.string.account_server)) {
        OutlinedTextField(
            value = form.serverUrlDraft ?: session.serverUrl,
            onValueChange = viewModel::onServerUrl,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.account_adresa_servera)) },
            singleLine = true,
            isError = form.serverUrlError != null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            supportingText = { Text(form.serverUrlError ?: stringResource(R.string.account_server_url_hint)) }
        )
        if (form.serverUrlDraft != null && form.serverUrlDraft != session.serverUrl) {
            Text(
                stringResource(R.string.account_zmina_adresy_zavershyt_potochnyy),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = viewModel::saveServerUrl, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.account_zberehty_adresu)) }
        }
    }
}

@Composable
private fun LegalCard(serverUrl: String) {
    val context = LocalContext.current
    fun open(path: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(serverUrl + path))
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            return
        }
    }
    SectionCard(stringResource(R.string.account_dokumenty)) {
        OutlinedButton(onClick = { open("/privacy") }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.account_polityka_konfidentsiynosti)) }
        OutlinedButton(onClick = { open("/terms") }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.account_umovy_vykorystannya)) }
        Text(
            stringResource(R.string.account_server_zberihaye_im_ya),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun PasswordDialog(onSubmit: (String, String, (String?) -> Unit) -> Unit, onDismiss: () -> Unit) {
    var current by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.account_zmina_parolya)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = current,
                    onValueChange = { current = it.take(128) },
                    label = { Text(stringResource(R.string.account_potochnyy_parol)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation()
                )
                OutlinedTextField(
                    value = new,
                    onValueChange = { new = it.take(128) },
                    label = { Text(stringResource(R.string.account_novyy_parol)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation()
                )
                error?.let { Text(it, color = Danger, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && current.isNotEmpty() && new.isNotEmpty(),
                onClick = {
                    busy = true
                    onSubmit(current, new) { problem ->
                        busy = false
                        if (problem == null) onDismiss() else error = problem
                    }
                }
            ) { Text(stringResource(R.string.account_zminyty)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.account_skasuvaty)) } }
    )
}

@Composable
private fun DeleteDialog(onSubmit: (String, (String?) -> Unit) -> Unit, onDismiss: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.account_vydalyty_oblikovyy_zapys)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.account_obrane_vykonannya_ta_zapysy))
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it.take(128) },
                    label = { Text(stringResource(R.string.account_parol_dlya_pidtverdzhennya)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation()
                )
                error?.let { Text(it, color = Danger, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && password.isNotEmpty(),
                onClick = {
                    busy = true
                    onSubmit(password) { problem ->
                        busy = false
                        if (problem == null) onDismiss() else error = problem
                    }
                }
            ) { Text(stringResource(R.string.account_vydalyty), color = Danger) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.account_skasuvaty)) } }
    )
}
