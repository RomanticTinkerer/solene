package com.solene.app.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.data.backup.AutoBackupProblem

private enum class AutoBackupDialog { SET_UP, PASSPHRASE }

/** The switch for automatic backup, with what belongs to it below while it's on. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AutoBackupRows(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val auto = uiState.autoBackup
    val draft = viewModel.passphrase
    var dialog by rememberSaveable { mutableStateOf<AutoBackupDialog?>(null) }
    var weekly by rememberSaveable { mutableStateOf(false) }
    // A passphrase doesn't go into saved state. This says there was one, if Android closed Solene behind the folder picker.
    var locked by rememberSaveable { mutableStateOf(false) }
    val setUpFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        val passphrase = draft.text
        draft.clear()
        if (folder == null) return@rememberLauncherForActivityResult
        if (locked && passphrase.isEmpty()) {
            Toast.makeText(context, R.string.settings_backup_cancelled, Toast.LENGTH_SHORT).show()
        } else {
            viewModel.turnOnAutoBackup(folder, weekly, passphrase)
        }
    }
    val newFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        if (folder != null) viewModel.changeAutoBackupFolder(folder)
    }
    fun open(which: AutoBackupDialog) {
        draft.clear()
        weekly = auto.weekly
        dialog = which
    }
    dialog?.let { which ->
        val setUp = which == AutoBackupDialog.SET_UP
        val close = {
            dialog = null
            draft.clear()
        }
        AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(if (setUp) R.string.settings_auto_backup else R.string.settings_passphrase)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(if (setUp) R.string.settings_auto_backup_body else R.string.settings_auto_backup_passphrase_body))
                    if (setUp) HowOften(weekly) { weekly = it }
                    PassphraseFields(draft)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        dialog = null
                        if (setUp) {
                            locked = draft.text.isNotEmpty()
                            setUpFolder.launch(null)
                        } else {
                            viewModel.setAutoBackupPassphrase(draft.text)
                            draft.clear()
                        }
                    },
                    enabled = draft.isDone,
                ) { Text(stringResource(if (setUp) R.string.settings_auto_backup_pick_folder else R.string.settings_save)) }
            },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.settings_cancel)) } },
        )
    }

    auto.problem?.let { problem ->
        SettingsRow(
            icon = Icons.Outlined.ErrorOutline,
            title = stringResource(R.string.settings_auto_backup_failed),
            subtitle = stringResource(
                when {
                    auto.folder == null -> R.string.settings_auto_backup_no_folder
                    problem == AutoBackupProblem.FOLDER -> R.string.settings_auto_backup_folder_gone
                    problem == AutoBackupProblem.PASSPHRASE -> R.string.settings_auto_backup_passphrase_gone
                    else -> R.string.settings_auto_backup_not_saved
                },
            ),
            tone = Tone.Error,
            titleColor = MaterialTheme.colorScheme.error,
            onClick = {
                when {
                    auto.folder == null -> open(AutoBackupDialog.SET_UP)
                    problem == AutoBackupProblem.FOLDER -> newFolder.launch(null)
                    problem == AutoBackupProblem.PASSPHRASE -> open(AutoBackupDialog.PASSPHRASE)
                    else -> viewModel.retryAutoBackup()
                }
            },
        )
    }
    val running = auto.on && auto.folder != null
    SettingsToggleRow(
        icon = Icons.Outlined.EventRepeat,
        title = stringResource(R.string.settings_auto_backup),
        subtitle = stringResource(if (running) R.string.settings_auto_backup_on else R.string.settings_auto_backup_off),
        badgeShape = MaterialShapes.Cookie6Sided,
        checked = auto.on,
        onCheckedChange = { on -> if (on) open(AutoBackupDialog.SET_UP) else viewModel.turnOffAutoBackup() },
        below = if (running) {
            { HowOften(auto.weekly, viewModel::setAutoBackupWeekly) }
        } else {
            null
        },
    )
    if (running) {
        SettingsRow(
            icon = Icons.Outlined.Folder,
            title = stringResource(R.string.settings_auto_backup_folder),
            subtitle = auto.folderName,
            badgeShape = MaterialShapes.Square,
            onClick = { newFolder.launch(null) },
        )
        SettingsRow(
            icon = Icons.Outlined.Key,
            title = stringResource(R.string.settings_passphrase),
            subtitle = stringResource(
                if (auto.wrappedPassphrase != null) R.string.settings_auto_backup_locked else R.string.settings_auto_backup_not_locked,
            ),
            badgeShape = MaterialShapes.Gem,
            onClick = { open(AutoBackupDialog.PASSPHRASE) },
        )
    }
}

@Composable
private fun HowOften(weekly: Boolean, onChange: (Boolean) -> Unit) {
    ChoicePills(
        options = listOf(false, true),
        selected = weekly,
        label = { stringResource(if (it) R.string.settings_auto_backup_weekly else R.string.settings_auto_backup_daily) },
        onSelect = onChange,
    )
}
