package com.solene.app.ui.settings

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.data.healthconnect.HealthConnectRepository
import com.solene.app.data.importers.appImportPrompt
import com.solene.app.ui.components.SoleneButtonSmall
import com.solene.app.ui.components.SoleneSplitButton

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DataPage(uiState: SettingsUiState, viewModel: SettingsViewModel, partnerMode: Boolean) {
    val context = LocalContext.current
    val backUpNow = rememberBackUpNow(uiState, viewModel)
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) viewModel.exportTo(ExportFormat.CSV, null) { writeText(context, uri, it) }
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
    val appImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        viewModel.onImportFileSelected {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Unreadable file")
        }
    }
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
                icon = Icons.Outlined.FileDownload,
                title = stringResource(R.string.settings_export_data),
                subtitle = if (partnerMode) stringResource(R.string.settings_not_partner_mode) else stringResource(R.string.settings_export_format, uiState.exportFormat.displayName()),
                enabled = !partnerMode,
                trailing = if (partnerMode) {
                    null
                } else {
                    {
                        SoleneSplitButton(
                            leadingText = stringResource(R.string.settings_export),
                            onLeadingClick = {
                                if (uiState.exportFormat == ExportFormat.JSON) {
                                    backUpNow()
                                } else {
                                    csvLauncher.launch("solene-export-${uiState.today}.csv")
                                }
                            },
                            expanded = uiState.isExportDropdownExpanded,
                            onTrailingClick = { viewModel.toggleExportDropdown() },
                        )
                    }
                },
                below = if (!partnerMode && uiState.isExportDropdownExpanded) {
                    {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExportFormat.entries.forEach { format ->
                                SoleneButtonSmall(onClick = { viewModel.selectExportFormat(format) }) {
                                    Text(format.displayName(), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                } else {
                    null
                },
            )
            if (!partnerMode) DoctorReportRow()
            SettingsRow(
                icon = Icons.Outlined.FileUpload,
                title = stringResource(R.string.settings_restore_backup),
                subtitle = if (partnerMode) stringResource(R.string.settings_not_partner_mode) else stringResource(R.string.settings_restore_subtitle),
                badgeShape = MaterialShapes.Cookie9Sided,
                enabled = !partnerMode,
                onClick = { restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "text/*")) },
            )
            if (!partnerMode) SettingsRow(
                icon = Icons.Outlined.MoveToInbox,
                title = stringResource(R.string.settings_import_from_app),
                subtitle = stringResource(R.string.settings_import_subtitle),
                badgeShape = MaterialShapes.Gem,
                onClick = {
                    appImportLauncher.launch(
                        arrayOf("text/csv", "text/comma-separated-values", "application/json", "application/octet-stream", "text/*"),
                    )
                },
            )
            if (!partnerMode) SettingsRow(
                icon = Icons.Outlined.Sync,
                title = stringResource(R.string.settings_health_connect),
                subtitle = stringResource(R.string.settings_health_connect_subtitle),
                badgeShape = MaterialShapes.Cookie7Sided,
                trailing = {
                    val describedBy = stringResource(R.string.settings_health_connect)
                    SettingsSwitch(
                        checked = uiState.healthConnectWritePeriods,
                        onCheckedChange = { checked ->
                            viewModel.setHealthConnectWritePeriods(checked) { writePeriodsLauncher.launch(it) }
                        },
                        modifier = Modifier.semantics { contentDescription = describedBy },
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.DeleteForever,
                title = stringResource(R.string.settings_wipe),
                subtitle = stringResource(R.string.settings_wipe_subtitle),
                tone = Tone.Error,
                badgeShape = MaterialShapes.Burst,
                titleColor = MaterialTheme.colorScheme.error,
                onClick = { confirmWipe = true },
            )
        }
    }
}

/** Asks for an optional passphrase, then for a file, and saves the JSON backup there. Returns what starts it. */
@Composable
internal fun rememberBackUpNow(uiState: SettingsUiState, viewModel: SettingsViewModel): () -> Unit {
    val context = LocalContext.current
    // Export saves a file the user picks, so large backups never go through an intent extra
    var showJsonExportDialog by rememberSaveable { mutableStateOf(false) }
    var jsonPassphrase by remember { mutableStateOf("") }
    var jsonPassphraseConfirm by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }
    var pendingExportPassphrase by remember { mutableStateOf("") }
    var exportLocked by rememberSaveable { mutableStateOf(false) }
    val jsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val passphrase = pendingExportPassphrase.takeIf { it.isNotEmpty() }
        val locked = exportLocked
        pendingExportPassphrase = ""
        exportLocked = false
        if (uri == null) return@rememberLauncherForActivityResult
        if (locked && passphrase == null) {
            Toast.makeText(context, R.string.settings_export_cancelled, Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        viewModel.exportTo(ExportFormat.JSON, passphrase) { writeText(context, uri, it) }
    }
    val launchJsonFile = {
        jsonLauncher.launch("solene-backup-${uiState.today}.json")
    }
    if (showJsonExportDialog) {
        JsonExportDialog(
            passphrase = jsonPassphrase,
            confirm = jsonPassphraseConfirm,
            visible = showPassphrase,
            onPassphraseChange = { jsonPassphrase = it },
            onConfirmChange = { jsonPassphraseConfirm = it },
            onToggleVisible = { showPassphrase = !showPassphrase },
            onPlain = {
                showJsonExportDialog = false
                jsonPassphrase = ""
                jsonPassphraseConfirm = ""
                pendingExportPassphrase = ""
                exportLocked = false
                launchJsonFile()
            },
            onEncrypted = {
                showJsonExportDialog = false
                pendingExportPassphrase = jsonPassphrase
                exportLocked = true
                jsonPassphrase = ""
                jsonPassphraseConfirm = ""
                launchJsonFile()
            },
            onDismiss = {
                showJsonExportDialog = false
                jsonPassphrase = ""
                jsonPassphraseConfirm = ""
            },
        )
    }
    return {
        jsonPassphrase = ""
        jsonPassphraseConfirm = ""
        showPassphrase = false
        showJsonExportDialog = true
    }
}

private fun writeText(context: Context, uri: Uri, text: String) {
    // "wt" truncates. Plain "w" can leave the tail of a longer old file behind, which breaks the backup.
    val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("No output stream")
    out.bufferedWriter().use { it.write(text) }
}

private const val MIN_BACKUP_PASSPHRASE = 6

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JsonExportDialog(
    passphrase: String,
    confirm: String,
    visible: Boolean,
    onPassphraseChange: (String) -> Unit,
    onConfirmChange: (String) -> Unit,
    onToggleVisible: () -> Unit,
    onPlain: () -> Unit,
    onEncrypted: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tooShort = passphrase.isNotEmpty() && passphrase.length < MIN_BACKUP_PASSPHRASE
    val mismatch = confirm.isNotEmpty() && confirm != passphrase
    val canEncrypt = passphrase.length >= MIN_BACKUP_PASSPHRASE && passphrase == confirm
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_export_json)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.settings_export_json_body))
                PassphraseField(
                    value = passphrase,
                    onValueChange = onPassphraseChange,
                    label = stringResource(R.string.settings_passphrase),
                    visible = visible,
                    onToggleVisible = onToggleVisible,
                    error = stringResource(R.string.settings_passphrase_short).takeIf { tooShort },
                )
                PassphraseField(
                    value = confirm,
                    onValueChange = onConfirmChange,
                    label = stringResource(R.string.settings_confirm_passphrase),
                    visible = visible,
                    onToggleVisible = onToggleVisible,
                    error = stringResource(R.string.settings_passphrase_mismatch).takeIf { mismatch },
                    hint = stringResource(R.string.settings_passphrase_blank_hint).takeIf { passphrase.isEmpty() && confirm.isEmpty() },
                )
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = onPlain) { Text(stringResource(R.string.settings_export_plain)) }
                TextButton(onClick = onEncrypted, enabled = canEncrypt) { Text(stringResource(R.string.settings_export_encrypted)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
            }
        },
    )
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PassphraseField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    error: String? = null,
    hint: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = (error ?: hint)?.let { message -> { Text(message) } },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = onToggleVisible) {
                Icon(
                    imageVector = if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = stringResource(if (visible) R.string.settings_hide_passphrase else R.string.settings_show_passphrase),
                )
            }
        },
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ExportFormat.displayName(): String = when (this) {
    ExportFormat.CSV -> stringResource(R.string.settings_format_csv)
    ExportFormat.JSON -> stringResource(R.string.settings_format_json)
}
