package com.solene.app.ui.settings

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.data.healthconnect.HealthConnectRepository
import com.solene.app.data.importers.appImportPrompt
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DataPage(uiState: SettingsUiState, viewModel: SettingsViewModel, partnerMode: Boolean) {
    val context = LocalContext.current
    val backUpNow = rememberBackUpNow(uiState, viewModel)
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) viewModel.exportCsv { writeText(context, uri, it) }
    }
    val writePeriodsLauncher = rememberLauncherForActivityResult(
        contract = viewModel.getHealthPermissionContract(),
    ) { granted ->
        if (HealthConnectRepository.MENSTRUATION_WRITE_PERMISSION in granted) {
            viewModel.setHealthConnectWritePeriods(true)
        }
    }
    // Backup restore picker and feedback
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        viewModel.onBackupFileSelected {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Unreadable file")
        }
    }
    val importFile = rememberImportPicker(viewModel)
    IncomingFileDialogs(uiState, viewModel)

    var confirmWipe by rememberSaveable { mutableStateOf(false) }
    if (confirmWipe) {
        DevDataConfirmDialog(
            action = DevDataAction.WIPE,
            loggedDays = remember { viewModel.loggedDayCount() },
            onConfirm = {
                viewModel.runDevDataAction(DevDataAction.WIPE)
                confirmWipe = false
            },
            onExportFirst = {
                confirmWipe = false
                backUpNow()
            },
            onDismiss = { confirmWipe = false },
        )
    }

    SettingsPageColumn {
        SettingsSection(title = null, tone = Tone.Primary) {
            SettingsRow(
                icon = Icons.Outlined.Save,
                title = stringResource(R.string.settings_back_up_now),
                subtitle = if (partnerMode) stringResource(R.string.settings_not_partner_mode) else lastBackupText(uiState.lastBackupDate),
                enabled = !partnerMode,
                onClick = backUpNow,
            )
            if (!partnerMode) AutoBackupRows(uiState, viewModel)
            SettingsRow(
                icon = Icons.Outlined.SettingsBackupRestore,
                title = stringResource(R.string.settings_restore_backup),
                subtitle = stringResource(if (partnerMode) R.string.settings_not_partner_mode else R.string.settings_restore_subtitle),
                badgeShape = MaterialShapes.Cookie9Sided,
                enabled = !partnerMode,
                onClick = { restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "text/*")) },
            )
        }
        if (!partnerMode) {
            SettingsSection(title = null, tone = Tone.Secondary) {
                SettingsRow(
                    icon = Icons.Outlined.MoveToInbox,
                    title = stringResource(R.string.settings_import_from_app),
                    subtitle = stringResource(R.string.settings_import_subtitle),
                    badgeShape = MaterialShapes.Gem,
                    onClick = importFile,
                )
                SettingsRow(
                    icon = Icons.Outlined.TableChart,
                    title = stringResource(R.string.settings_csv),
                    subtitle = stringResource(R.string.settings_csv_subtitle),
                    badgeShape = MaterialShapes.Square,
                    onClick = { csvLauncher.launch("solene-export-${uiState.today}.csv") },
                )
                DoctorReportRow()
                SettingsToggleRow(
                    icon = Icons.Outlined.Sync,
                    title = stringResource(R.string.settings_health_connect),
                    subtitle = stringResource(R.string.settings_health_connect_subtitle),
                    badgeShape = MaterialShapes.Cookie7Sided,
                    checked = uiState.healthConnectWritePeriods,
                    onCheckedChange = { on -> viewModel.setHealthConnectWritePeriods(on) { writePeriodsLauncher.launch(it) } },
                )
            }
        }
        SettingsSection(title = null, tone = Tone.Error) {
            SettingsRow(
                icon = Icons.Outlined.DeleteForever,
                title = stringResource(R.string.settings_wipe),
                subtitle = stringResource(R.string.settings_wipe_subtitle),
                badgeShape = MaterialShapes.Burst,
                titleColor = MaterialTheme.colorScheme.error,
                onClick = { confirmWipe = true },
            )
        }
    }
}

/** Picks a file: a Solene backup goes to the restore, anything else is read as drip, Clue, Flo or Solene's CSV. */
@Composable
internal fun rememberImportPicker(viewModel: SettingsViewModel): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        viewModel.onImportFileSelected {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Unreadable file")
        }
    }
    return {
        launcher.launch(arrayOf("text/csv", "text/comma-separated-values", "application/json", "application/octet-stream", "text/*"))
    }
}

/** What a picked file holds, asked before anything is written, and how it went. Settings and setup show the same. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IncomingFileDialogs(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    uiState.pendingAppImport?.let { import ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissAppImport() },
            title = { Text(stringResource(R.string.settings_import_from_source, import.source)) },
            text = { Text(appImportPrompt(import), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmAppImport() }) { Text(stringResource(R.string.settings_import)) }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissAppImport() }) { Text(stringResource(R.string.settings_cancel)) }
            },
        )
    }
    uiState.appImportMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissAppImport() },
            title = { Text(stringResource(R.string.settings_import_from_app)) },
            text = { Text(message.resolve(), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissAppImport() }) { Text(stringResource(R.string.settings_ok)) }
            },
        )
    }
    uiState.pendingRestore?.let { backup ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissBackupRestore() },
            title = { Text(stringResource(R.string.settings_restore_backup)) },
            text = {
                Text(
                    restoreConfirmText(backup),
                    Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmBackupRestore() }) { Text(stringResource(R.string.settings_restore)) }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissBackupRestore() }) { Text(stringResource(R.string.settings_cancel)) }
            },
        )
    }
    uiState.restoreError?.let { error ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissRestoreError() },
            title = { Text(stringResource(R.string.settings_restore_failed_title)) },
            text = { Text(error.resolve(), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissRestoreError() }) { Text(stringResource(R.string.settings_ok)) }
            },
        )
    }
    uiState.pendingEncryptedBackup?.let { locked ->
        // A new ciphertext gets a fresh field, so the previous passphrase is not reused.
        key(locked) {
            UnlockBackupDialog(
                error = uiState.encryptedBackupError?.resolve(),
                busy = uiState.unlockingBackup,
                onUnlock = { viewModel.submitBackupPassphrase(it) },
                onDismiss = { viewModel.dismissEncryptedBackup() },
            )
        }
    }
}

/** When the newest backup was made, by the real date. */
@Composable
internal fun lastBackupText(date: LocalDate?): String {
    if (date == null) return stringResource(R.string.settings_backup_none)
    return when (val days = ChronoUnit.DAYS.between(date, LocalDate.now()).toInt()) {
        in Int.MIN_VALUE..0 -> stringResource(R.string.settings_backup_today)
        1 -> stringResource(R.string.settings_backup_yesterday)
        else -> pluralStringResource(R.plurals.settings_backup_days_ago, days, days)
    }
}

/** Asks for an optional passphrase, then for a file, and saves the backup there. Returns what starts it. */
@Composable
internal fun rememberBackUpNow(uiState: SettingsUiState, viewModel: SettingsViewModel): () -> Unit {
    val context = LocalContext.current
    val draft = viewModel.passphrase
    var asking by rememberSaveable { mutableStateOf(false) }
    // A passphrase doesn't go into saved state. This says there was one, if Android closed Solene behind the file picker.
    var locked by rememberSaveable { mutableStateOf(false) }
    // Saves a file the user picks, so large backups never go through an intent extra
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val passphrase = draft.text
        draft.clear()
        if (uri == null) return@rememberLauncherForActivityResult
        if (locked && passphrase.isEmpty()) {
            Toast.makeText(context, R.string.settings_backup_cancelled, Toast.LENGTH_SHORT).show()
        } else {
            viewModel.backUpNow(passphrase) { writeText(context, uri, it) }
        }
    }
    if (asking) {
        val close = {
            asking = false
            draft.clear()
        }
        AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.settings_back_up_now)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(R.string.settings_backup_body))
                    PassphraseFields(draft)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        asking = false
                        locked = draft.text.isNotEmpty()
                        launcher.launch("solene-backup-${uiState.today}.json")
                    },
                    enabled = draft.isDone,
                ) { Text(stringResource(R.string.settings_backup_choose_file)) }
            },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.settings_cancel)) } },
        )
    }
    return {
        draft.clear()
        asking = true
    }
}

internal fun writeText(context: Context, uri: Uri, text: String) {
    // "wt" truncates. Plain "w" can leave the tail of a longer old file behind, which breaks the backup.
    val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("No output stream")
    out.bufferedWriter().use { it.write(text) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnlockBackupDialog(
    error: String?,
    busy: Boolean,
    onUnlock: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var passphrase by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.settings_unlock_backup)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_backup_locked))
                PassphraseField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = stringResource(R.string.settings_passphrase),
                    visible = visible,
                    onToggleVisible = { visible = !visible },
                    error = error,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onUnlock(passphrase) },
                enabled = passphrase.isNotEmpty() && !busy,
            ) { Text(stringResource(if (busy) R.string.settings_checking else R.string.settings_unlock)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}
