package com.solene.app.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.solene.app.R
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.data.fertility.FertilitySigns
import com.solene.app.data.healthconnect.HealthConnectRepository
import com.solene.app.domain.model.BodyUnit
import com.solene.app.domain.model.TemperatureUnit
import com.solene.app.data.importers.appImportPrompt
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.text.resText
import com.solene.app.notifications.ReminderSchedule
import com.solene.app.notifications.WellbeingPhase
import com.solene.app.ui.settings.dev.NotificationTester
import com.solene.app.data.partner.PartnerRole
import com.solene.app.ui.partner.PartnerModeRow
import com.solene.app.ui.partner.PartnerViewModel
import com.solene.app.ui.components.SoleneButtonSmall
import com.solene.app.ui.components.SoleneDatePickerDialog
import com.solene.app.ui.components.SoleneSplitButton
import com.solene.app.ui.lock.AppLockSettingsRows
import com.solene.app.ui.log.DayLogSection
import com.solene.app.ui.settings.dev.PartnerDiagnosticsRow
import com.solene.app.ui.settings.dev.PartnerPreviewRow
import com.solene.app.ui.settings.dev.PhaseJumpRow
import com.solene.app.ui.settings.dev.PregnancyPreviewRow
import com.solene.app.ui.settings.dev.ResetAppStateRow
import java.time.Instant
import java.time.ZoneOffset
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Settings screen, grouped into rounded sections with tonal shape badges.
 *
 * Features:
 * - SplitButton for Export Data → saves a JSON or CSV file the user picks
 * - Daily and period reminders; enabling one asks for notification permission
 * - Reminder time → TimePicker dialog starting at the saved time
 * - SplitButton for NFP Method → dropdown selection
 * - Static About Solene row (drip attribution, offline-only)
 * - Clickable License → AlertDialog with GPL-3.0 summary
 * - Clickable Privacy → AlertDialog
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    onOpenAppearance: () -> Unit = {},
    onOpenPartner: () -> Unit = {},
    onStartPregnancy: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    partnerViewModel: PartnerViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val partner by partnerViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Re-read on resume: the user may change this in system settings and come back.
    var notificationsAllowed by remember { mutableStateOf(areNotificationsAllowed(context)) }
    var permissionDenied by remember { mutableStateOf(false) }
    var enableAfterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    LifecycleResumeEffect(Unit) {
        notificationsAllowed = areNotificationsAllowed(context)
        viewModel.refreshPillStatus()
        onPauseOrDispose { }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationsAllowed = areNotificationsAllowed(context)
        permissionDenied = !granted
        if (granted) enableAfterPermission?.invoke()
        enableAfterPermission = null
    }
    val enableReminder: (() -> Unit) -> Unit = { enable ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission(context)) {
            enableAfterPermission = enable
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            enable()
        }
    }
    val healthPermissionLauncher = rememberLauncherForActivityResult(
        contract = viewModel.getHealthPermissionContract(),
    ) { _ ->
        // Background reads fall back to a neutral prompt when permissions are not granted.
    }
    val writePeriodsLauncher = rememberLauncherForActivityResult(
        contract = viewModel.getHealthPermissionContract(),
    ) { granted ->
        if (HealthConnectRepository.MENSTRUATION_WRITE_PERMISSION in granted) {
            viewModel.setHealthConnectWritePeriods(true)
        }
    }

    var activeToast by remember { mutableStateOf<Toast?>(null) }
    val showShortToast: (String) -> Unit = { message ->
        activeToast?.cancel()
        activeToast = Toast.makeText(context, message, Toast.LENGTH_SHORT).also { it.show() }
    }
    val devTapFeedback = uiState.devTapFeedback
    val devTapMessage = if (devTapFeedback == null) {
        null
    } else if (devTapFeedback.messagePlural != 0) {
        pluralStringResource(devTapFeedback.messagePlural, devTapFeedback.messageCount, devTapFeedback.messageCount)
    } else {
        stringResource(devTapFeedback.messageRes)
    }
    LaunchedEffect(devTapFeedback) {
        val message = devTapMessage ?: return@LaunchedEffect
        showShortToast(message)
        viewModel.clearDevTapFeedback()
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
    LaunchedEffect(uiState.toastMessage) {
        val message = uiState.toastMessage ?: return@LaunchedEffect
        showShortToast(message)
        viewModel.clearToastMessage()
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
    // Export saves a file the user picks, so large backups never go through an intent extra
    var showJsonExportDialog by rememberSaveable { mutableStateOf(false) }
    var jsonPassphrase by remember { mutableStateOf("") }
    var jsonPassphraseConfirm by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }
    var pendingExportPassphrase by remember { mutableStateOf("") }
    var exportLocked by rememberSaveable { mutableStateOf(false) }
    val exportTo = { uri: Uri, format: ExportFormat, passphrase: String? ->
        viewModel.exportTo(format, passphrase) { data ->
            // "wt" truncates. Plain "w" can leave the tail of a longer old file behind, which breaks the backup.
            val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("No output stream")
            out.bufferedWriter().use { it.write(data) }
        }
    }
    // One launcher per format, so the file always holds what was asked for, also after the screen was rebuilt.
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) exportTo(uri, ExportFormat.CSV, null)
    }
    val jsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val passphrase = pendingExportPassphrase.takeIf { it.isNotEmpty() }
        val locked = exportLocked
        pendingExportPassphrase = ""
        exportLocked = false
        if (uri == null) return@rememberLauncherForActivityResult
        if (locked && passphrase == null) {
            showShortToast(context.getString(R.string.settings_export_cancelled))
            return@rememberLauncherForActivityResult
        }
        exportTo(uri, ExportFormat.JSON, passphrase)
    }
    val launchJsonFile = {
        jsonLauncher.launch("solene-backup-${uiState.today}.json")
    }
    val launchBackup = {
        jsonPassphrase = ""
        jsonPassphraseConfirm = ""
        showPassphrase = false
        showJsonExportDialog = true
    }
    val launchExport = {
        if (uiState.exportFormat == ExportFormat.JSON) {
            launchBackup()
        } else {
            csvLauncher.launch("solene-export-${uiState.today}.csv")
        }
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

    // Time Picker dialog
    uiState.timePickerTarget?.let { target ->
        val initial = uiState.timeFor(target)
        val timePickerState = rememberTimePickerState(
            initialHour = initial.hour,
            initialMinute = initial.minute,
            is24Hour = DateFormat.is24HourFormat(context),
        )
        AlertDialog(
            onDismissRequest = { viewModel.dismissTimePicker() },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setTimePickerValue(timePickerState.hour, timePickerState.minute)
                }) { Text(stringResource(R.string.settings_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissTimePicker() }) { Text(stringResource(R.string.settings_cancel)) }
            },
            title = {
                Text(stringResource(timePickerTitle(target)))
            },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    TimePicker(state = timePickerState)
                }
            },
        )
    }

    var showSimulatedDatePicker by rememberSaveable { mutableStateOf(false) }
    if (showSimulatedDatePicker) {
        // The Material date picker works in UTC midnight millis.
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = uiState.simulatedDate
                ?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showSimulatedDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            viewModel.setSimulatedDate(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
                        }
                        showSimulatedDatePicker = false
                    },
                    enabled = datePickerState.selectedDateMillis != null,
                ) { Text(stringResource(R.string.settings_ok)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.setSimulatedDate(null)
                    showSimulatedDatePicker = false
                }) { Text(stringResource(R.string.settings_reset_real_date)) }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    var showPredictionInternals by rememberSaveable { mutableStateOf(false) }
    if (showPredictionInternals) {
        val internals by viewModel.predictionInternals.collectAsStateWithLifecycle()
        PredictionInternalsDialog(
            internals,
            showOvulation = !uiState.hormonalBirthControl,
            onDismiss = { showPredictionInternals = false },
        )
    }

    var showEditCycleHistory by rememberSaveable { mutableStateOf(false) }
    if (showEditCycleHistory) {
        EditCycleHistoryDialog(
            lastPeriod = uiState.lastPeriodDateForStart,
            priorLengths = uiState.priorCycleLengths,
            today = uiState.today,
            onSave = { date, lengths ->
                viewModel.saveOnboardingCycleHistory(date, lengths)
                showEditCycleHistory = false
            },
            onDismiss = { showEditCycleHistory = false },
        )
    }

    var devDataAction by rememberSaveable { mutableStateOf<DevDataAction?>(null) }
    devDataAction?.let { action ->
        DevDataConfirmDialog(
            action = action,
            loggedDays = remember(action) { viewModel.loggedDayCount() },
            onConfirm = {
                viewModel.runDevDataAction(action)
                devDataAction = null
            },
            onExportFirst = {
                devDataAction = null
                // Only the JSON backup can be restored.
                launchBackup()
            },
            onDismiss = { devDataAction = null },
        )
    }

    var showDayLogSections by rememberSaveable { mutableStateOf(false) }
    if (showDayLogSections) {
        AlertDialog(
            onDismissRequest = { showDayLogSections = false },
            confirmButton = {
                TextButton(onClick = { showDayLogSections = false }) { Text(stringResource(R.string.settings_done)) }
            },
            title = { Text(stringResource(R.string.settings_day_log_sections)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        stringResource(R.string.settings_day_log_sections_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    for (section in DayLogSection.entries) {
                        val sectionTitle = stringResource(section.titleRes)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(sectionTitle, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            SettingsSwitch(
                                checked = section.name !in uiState.hiddenDayLogSections,
                                onCheckedChange = { viewModel.setDayLogSectionShown(section, it) },
                                modifier = Modifier.semantics { contentDescription = sectionTitle },
                            )
                        }
                    }
                }
            },
        )
    }

    // License dialog
    if (uiState.showLicenseDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.toggleLicenseDialog() },
            confirmButton = {
                TextButton(onClick = { viewModel.toggleLicenseDialog() }) { Text(stringResource(R.string.settings_close)) }
            },
            icon = { Icon(Icons.Outlined.Gavel, contentDescription = null) },
            title = { Text(stringResource(R.string.settings_license)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        stringResource(R.string.settings_license_name),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.settings_license_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.settings_license_credits),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }

    // Privacy dialog
    if (uiState.showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.togglePrivacyDialog() },
            confirmButton = {
                TextButton(onClick = { viewModel.togglePrivacyDialog() }) { Text(stringResource(R.string.settings_close)) }
            },
            icon = { Icon(Icons.Outlined.PrivacyTip, contentDescription = null) },
            title = { Text(stringResource(R.string.settings_privacy)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        stringResource(R.string.settings_privacy_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.settings_privacy_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }

    if (uiState.showDueDatePicker) {
        uiState.activePregnancyDueDate?.let { currentDue ->
            SoleneDatePickerDialog(
                initialDate = currentDue,
                confirmLabel = stringResource(R.string.settings_save),
                onDateSelected = { viewModel.updatePregnancyDueDate(it) },
                onDismiss = { viewModel.dismissDueDatePicker() },
            )
        }
    }

    if (uiState.showEndPregnancyDialog) {
        EndPregnancyDialog(
            today = uiState.today,
            startDate = PregnancyDates.parseDate(uiState.activePregnancy?.lastPeriodDate),
            onConfirm = { endedDate, hideAfterEnd, outcome -> viewModel.endPregnancy(endedDate, hideAfterEnd, outcome) },
            onNotPregnant = { viewModel.removePregnancy() },
            onDismiss = { viewModel.dismissEndPregnancyDialog() },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        SettingsSection(title = stringResource(R.string.settings_section_appearance), tone = Tone.Primary) {
            SettingsRow(
                icon = Icons.Outlined.Palette,
                title = stringResource(R.string.settings_section_appearance),
                subtitle = stringResource(R.string.settings_appearance_subtitle),
                badgeShape = MaterialShapes.Cookie9Sided,
                onClick = onOpenAppearance,
            )
        }

        SettingsSection(title = stringResource(R.string.settings_section_units), tone = Tone.Primary) {
            SettingsRow(
                icon = Icons.Outlined.Thermostat,
                title = stringResource(R.string.settings_temperature),
                subtitle = stringResource(R.string.settings_temperature_subtitle),
                badgeShape = MaterialShapes.Sunny,
                below = {
                    UnitPills(
                        options = TemperatureUnit.entries,
                        selected = uiState.temperatureUnit,
                        label = { it.symbol },
                        onSelect = viewModel::setTemperatureUnit,
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.MonitorWeight,
                title = stringResource(R.string.settings_height_weight),
                subtitle = stringResource(R.string.settings_height_weight_subtitle),
                badgeShape = MaterialShapes.Cookie6Sided,
                below = {
                    val metric = stringResource(R.string.settings_unit_metric)
                    val imperial = stringResource(R.string.settings_unit_imperial)
                    UnitPills(
                        options = BodyUnit.entries,
                        selected = uiState.bodyUnit,
                        label = { if (it == BodyUnit.METRIC) metric else imperial },
                        onSelect = viewModel::setBodyUnit,
                    )
                },
            )
        }

        // Partner mode has no cycle of its own, so its reminders and tracking options stay hidden.
        val partnerMode = partner.settings.role == PartnerRole.PARTNER
        val reminderTimeText = uiState.reminderTime
            .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        if (!partnerMode) SettingsSection(title = stringResource(R.string.settings_section_notifications), tone = Tone.Secondary) {
            SettingsRow(
                icon = Icons.Outlined.Notifications,
                title = stringResource(R.string.settings_daily_reminder),
                subtitle = stringResource(R.string.settings_daily_reminder_subtitle, reminderTimeText),
                trailing = {
                    val describedBy = stringResource(R.string.settings_daily_reminder)
                    SettingsSwitch(
                        checked = uiState.dailyReminderEnabled,
                        onCheckedChange = { checked ->
                            if (checked) {
                                enableReminder { viewModel.setDailyReminder(true) }
                            } else {
                                viewModel.setDailyReminder(false)
                            }
                        },
                        modifier = Modifier.semantics { contentDescription = describedBy },
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.WaterDrop,
                title = stringResource(R.string.settings_period_reminder),
                subtitle = if (uiState.activePregnancy != null) {
                    stringResource(R.string.settings_paused_during_pregnancy)
                } else {
                    stringResource(R.string.settings_period_reminder_subtitle, ReminderSchedule.PERIOD_REMINDER_DAYS_BEFORE.toInt())
                },
                badgeShape = MaterialShapes.Cookie9Sided,
                trailing = {
                    val describedBy = stringResource(R.string.settings_period_reminder)
                    SettingsSwitch(
                        checked = uiState.periodReminderEnabled,
                        onCheckedChange = { checked ->
                            if (checked) {
                                enableReminder { viewModel.setPeriodReminder(true) }
                            } else {
                                viewModel.setPeriodReminder(false)
                            }
                        },
                        modifier = Modifier.semantics { contentDescription = describedBy },
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.Alarm,
                title = stringResource(R.string.settings_reminder_time),
                subtitle = reminderTimeText,
                badgeShape = MaterialShapes.Cookie6Sided,
                onClick = { viewModel.openTimePicker(TimePickerTarget.REMINDER) },
                trailing = {
                    TextButton(onClick = { viewModel.openTimePicker(TimePickerTarget.REMINDER) }) { Text(stringResource(R.string.settings_change)) }
                },
            )

            val wellbeingTimeText = uiState.wellbeingCheckTime
                .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
            SettingsRow(
                icon = Icons.AutoMirrored.Outlined.DirectionsWalk,
                title = stringResource(R.string.settings_wellbeing),
                subtitle = stringResource(R.string.settings_wellbeing_subtitle, wellbeingTimeText),
                badgeShape = MaterialShapes.Clover4Leaf,
                trailing = {
                    val describedBy = stringResource(R.string.settings_wellbeing)
                    SettingsSwitch(
                        checked = uiState.wellbeingCheckEnabled,
                        onCheckedChange = { checked ->
                            if (checked) {
                                enableReminder {
                                    viewModel.setWellbeingCheckEnabled(true) { missing ->
                                        healthPermissionLauncher.launch(missing)
                                    }
                                }
                            } else {
                                viewModel.setWellbeingCheckEnabled(false)
                            }
                        },
                        modifier = Modifier.semantics { contentDescription = describedBy },
                    )
                },
                below = if (uiState.wellbeingCheckEnabled) {
                    {
                        OutlinedTextField(
                            value = uiState.stepGoalInput,
                            onValueChange = { viewModel.setStepGoalInput(it) },
                            label = { Text(stringResource(R.string.settings_step_goal)) },
                            placeholder = { Text(stringResource(R.string.settings_step_goal_placeholder)) },
                            supportingText = { Text(stringResource(R.string.settings_step_goal_hint)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = uiState.calorieGoalInput,
                            onValueChange = { viewModel.setCalorieGoalInput(it) },
                            label = { Text(stringResource(R.string.settings_calorie_goal)) },
                            placeholder = { Text(stringResource(R.string.settings_calorie_goal_placeholder)) },
                            supportingText = { Text(stringResource(R.string.settings_calorie_goal_hint)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    null
                },
            )

            if (uiState.wellbeingCheckEnabled) {
                SettingsRow(
                    icon = Icons.Outlined.Schedule,
                    title = stringResource(R.string.settings_check_time),
                    subtitle = wellbeingTimeText,
                    badgeShape = MaterialShapes.Cookie6Sided,
                    onClick = { viewModel.openTimePicker(TimePickerTarget.WELLBEING) },
                    trailing = {
                        TextButton(onClick = { viewModel.openTimePicker(TimePickerTarget.WELLBEING) }) { Text(stringResource(R.string.settings_change)) }
                    },
                )

                var phaseGoalsOpen by rememberSaveable { mutableStateOf(false) }
                SettingsRow(
                    icon = Icons.Outlined.Tune,
                    title = stringResource(R.string.settings_phase_goals),
                    subtitle = stringResource(R.string.settings_phase_goals_subtitle),
                    badgeShape = MaterialShapes.Cookie4Sided,
                    onClick = { phaseGoalsOpen = !phaseGoalsOpen },
                    trailing = {
                        Icon(
                            if (phaseGoalsOpen) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = stringResource(if (phaseGoalsOpen) R.string.settings_hide_phase_goals else R.string.settings_show_phase_goals),
                        )
                    },
                    below = if (phaseGoalsOpen) {
                        {
                            listOf(
                                WellbeingPhase.MENSTRUAL to stringResource(R.string.settings_phase_period),
                                WellbeingPhase.FOLLICULAR to stringResource(R.string.settings_phase_after),
                                WellbeingPhase.FERTILE to stringResource(R.string.settings_phase_fertile),
                                WellbeingPhase.LUTEAL to stringResource(R.string.settings_phase_before),
                            ).forEach { (phase, label) ->
                                val multiplier = uiState.phaseMultipliers[phase] ?: 1f
                                Text(
                                    stringResource(R.string.settings_phase_multiplier, label, multiplier),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Slider(
                                    value = multiplier,
                                    onValueChange = { viewModel.setPhaseMultiplier(phase, it) },
                                    valueRange = 0.5f..1.2f,
                                    steps = 6,
                                )
                            }
                        }
                    } else {
                        null
                    },
                )
            }

            SettingsRow(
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

            TemperatureReminderRows(uiState, viewModel, enableReminder)

            val wantsReminders = uiState.pillReminderEnabled ||
                uiState.patchReminderEnabled ||
                uiState.ringReminderEnabled ||
                uiState.shotReminderEnabled ||
                uiState.implantReminderEnabled ||
                uiState.iudReminderEnabled ||
                uiState.temperatureReminderEnabled ||
                uiState.dailyReminderEnabled ||
                uiState.periodReminderEnabled ||
                uiState.wellbeingCheckEnabled ||
                permissionDenied
            if (!notificationsAllowed && wantsReminders) {
                SettingsRow(
                    icon = Icons.Outlined.NotificationsOff,
                    title = stringResource(R.string.settings_notifications_off),
                    subtitle = stringResource(R.string.settings_notifications_off_subtitle),
                    tone = Tone.Error,
                    titleColor = MaterialTheme.colorScheme.error,
                    onClick = { context.startActivity(appNotificationSettingsIntent(context)) },
                    trailing = {
                        TextButton(onClick = { context.startActivity(appNotificationSettingsIntent(context)) }) {
                            Text(stringResource(R.string.settings_allow))
                        }
                    },
                )
            }
        }

        SettingsSection(title = stringResource(R.string.settings_section_privacy), tone = Tone.Tertiary) {
            SettingsRow(
                icon = Icons.Outlined.NotificationsOff,
                title = stringResource(R.string.settings_discreet),
                subtitle = stringResource(R.string.settings_discreet_subtitle),
                trailing = {
                    val describedBy = stringResource(R.string.settings_discreet)
                    SettingsSwitch(
                        checked = uiState.discreetNotifications,
                        onCheckedChange = { viewModel.setDiscreetNotifications(it) },
                        modifier = Modifier.semantics { contentDescription = describedBy },
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.VisibilityOff,
                title = stringResource(R.string.settings_hide_content),
                subtitle = stringResource(R.string.settings_hide_content_subtitle),
                badgeShape = MaterialShapes.Ghostish,
                trailing = {
                    val describedBy = stringResource(R.string.settings_hide_content)
                    SettingsSwitch(
                        checked = uiState.hideAppContent,
                        onCheckedChange = { viewModel.setHideAppContent(it) },
                        modifier = Modifier.semantics { contentDescription = describedBy },
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.Screenshot,
                title = stringResource(R.string.settings_allow_screenshots),
                subtitle = stringResource(R.string.settings_allow_screenshots_subtitle),
                trailing = {
                    val describedBy = stringResource(R.string.settings_allow_screenshots)
                    SettingsSwitch(
                        checked = uiState.allowScreenshots,
                        onCheckedChange = { viewModel.setAllowScreenshots(it) },
                        modifier = Modifier.semantics { contentDescription = describedBy },
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.Apps,
                title = stringResource(R.string.settings_plain_icon),
                subtitle = stringResource(R.string.settings_plain_icon_subtitle),
                badgeShape = MaterialShapes.Square,
                trailing = {
                    val describedBy = stringResource(R.string.settings_plain_icon)
                    SettingsSwitch(
                        checked = uiState.plainAppIcon,
                        onCheckedChange = { viewModel.setPlainAppIcon(it) },
                        modifier = Modifier.semantics { contentDescription = describedBy },
                    )
                },
            )
            AppLockSettingsRows()
        }

        if (!partnerMode) SettingsSection(title = stringResource(R.string.settings_section_cycle), tone = Tone.Cycle) {
            SettingsRow(
                icon = Icons.Outlined.Science,
                title = stringResource(R.string.settings_fertility_signs),
                subtitle = stringResource(
                    FertilitySigns.entries.first { it.label == uiState.nfpMethod }.labelRes(),
                ),
                trailing = {
                    SoleneSplitButton(
                        leadingText = stringResource(R.string.settings_change),
                        onLeadingClick = { viewModel.toggleNfpDropdown() },
                        expanded = uiState.isNfpDropdownExpanded,
                        onTrailingClick = { viewModel.toggleNfpDropdown() },
                    )
                },
                below = if (uiState.isNfpDropdownExpanded) {
                    {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            nfpMethods.forEach { method ->
                                val isSelected = method == uiState.nfpMethod
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { viewModel.selectNfpMethod(method) },
                                    shape = RoundedCornerShape(percent = 50),
                                    label = {
                                        Text(
                                            androidx.compose.ui.res.stringResource(
                                                com.solene.app.data.fertility.FertilitySigns.entries
                                                    .first { it.label == method }
                                                    .labelRes(),
                                            ),
                                        )
                                    },
                                    leadingIcon = if (isSelected) {
                                        { Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                } else {
                    null
                },
            )
            TrackingGoalRow(uiState.trackingGoal, viewModel::setTrackingGoal)
            BirthControlRows(uiState, viewModel, enableReminder)
            SettingsRow(
                icon = Icons.Outlined.Checklist,
                title = stringResource(R.string.settings_day_log_sections),
                subtitle = stringResource(R.string.settings_day_log_sections_subtitle),
                badgeShape = MaterialShapes.Cookie7Sided,
                onClick = { showDayLogSections = true },
            )
        }

        SettingsSection(title = stringResource(R.string.settings_section_partner), tone = Tone.Secondary) {
            PartnerModeRow(partner.settings.role) { partnerViewModel.setPartnerMode(it) }
            SettingsRow(
                icon = Icons.Outlined.PeopleAlt,
                title = stringResource(R.string.settings_partner_sharing),
                subtitle = if (partner.settings.paired) {
                    stringResource(R.string.settings_partner_paired, partner.settings.partnerLabel)
                } else {
                    stringResource(R.string.settings_partner_pair)
                },
                badgeShape = MaterialShapes.Puffy,
                onClick = onOpenPartner,
            )
        }

        SettingsSection(title = stringResource(R.string.settings_section_data), tone = Tone.Primary) {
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
                            onLeadingClick = launchExport,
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
            SettingsRow(
                icon = Icons.Outlined.DeleteForever,
                title = stringResource(R.string.settings_wipe),
                subtitle = stringResource(R.string.settings_wipe_subtitle),
                tone = Tone.Error,
                badgeShape = MaterialShapes.Burst,
                titleColor = MaterialTheme.colorScheme.error,
                onClick = { devDataAction = DevDataAction.WIPE },
            )
        }

        SettingsSection(title = stringResource(R.string.settings_section_about), tone = Tone.Neutral) {
            SettingsRow(
                icon = Icons.Outlined.Info,
                title = stringResource(R.string.settings_about),
                subtitle = stringResource(R.string.settings_about_subtitle),
                badgeShape = MaterialShapes.Circle,
            )
            SettingsRow(
                icon = Icons.Outlined.Gavel,
                title = stringResource(R.string.settings_license),
                subtitle = stringResource(R.string.settings_license_short),
                badgeShape = MaterialShapes.Pentagon,
                onClick = { viewModel.toggleLicenseDialog() },
            )
            SettingsRow(
                icon = Icons.Outlined.PrivacyTip,
                title = stringResource(R.string.settings_privacy),
                subtitle = stringResource(R.string.settings_privacy_subtitle),
                onClick = { viewModel.togglePrivacyDialog() },
            )
            SettingsRow(
                icon = Icons.Outlined.Code,
                title = stringResource(R.string.settings_version),
                subtitle = uiState.appVersion,
                badgeShape = MaterialShapes.Cookie6Sided,
                onClick = { viewModel.onVersionTap() },
            )
        }

        if (!partnerMode) {
            SettingsSection(title = stringResource(R.string.settings_section_pregnancy), tone = Tone.Cycle) {
                PregnancySettingsItem(
                    ageText = uiState.activePregnancyAgeText,
                    dueDate = uiState.activePregnancyDueDate,
                    onToggle = { checked ->
                        if (checked) onStartPregnancy() else viewModel.openEndPregnancyDialog()
                    },
                    onUpdateDueDate = { viewModel.openDueDatePicker() },
                    onEndPregnancy = { viewModel.openEndPregnancyDialog() },
                )
            }
        }

        if (uiState.developerOptionsEnabled) {
            SettingsSection(title = stringResource(R.string.settings_section_developer), tone = Tone.Neutral) {
                SettingsRow(
                    icon = Icons.Outlined.DeveloperMode,
                    title = stringResource(R.string.settings_section_developer),
                    subtitle = stringResource(R.string.settings_developer_off),
                    trailing = {
                        val describedBy = stringResource(R.string.settings_section_developer)
                    SettingsSwitch(
                            checked = uiState.developerOptionsEnabled,
                            onCheckedChange = { checked ->
                                if (!checked) viewModel.disableDeveloperOptions()
                            },
                            modifier = Modifier.semantics { contentDescription = describedBy },
                        )
                    },
                )
                SettingsRow(
                    icon = Icons.Outlined.Event,
                    title = stringResource(R.string.settings_simulated_today),
                    subtitle = uiState.simulatedDate
                        ?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                        ?: stringResource(R.string.settings_simulated_off),
                    badgeShape = MaterialShapes.Cookie4Sided,
                    onClick = { showSimulatedDatePicker = true },
                    trailing = {
                        TextButton(onClick = { showSimulatedDatePicker = true }) { Text(stringResource(R.string.settings_change)) }
                    },
                )
                SettingsRow(
                    icon = Icons.Outlined.Insights,
                    title = stringResource(R.string.settings_prediction_internals),
                    subtitle = if (partnerMode) stringResource(R.string.settings_not_partner_mode) else stringResource(R.string.settings_prediction_internals_subtitle),
                    badgeShape = MaterialShapes.Gem,
                    enabled = !partnerMode,
                    onClick = { showPredictionInternals = true },
                )
                SettingsRow(
                    icon = Icons.Outlined.EditCalendar,
                    title = stringResource(R.string.settings_edit_cycle_history),
                    subtitle = if (partnerMode) {
                        stringResource(R.string.settings_not_partner_mode)
                    } else {
                        stringResource(
                            R.string.settings_cycle_history_subtitle,
                            uiState.lastPeriodDateForStart
                                ?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                                ?: stringResource(R.string.settings_not_set),
                            uiState.priorCycleLengths.joinToString(", ").ifEmpty { stringResource(R.string.settings_none) },
                        )
                    },
                    badgeShape = MaterialShapes.Cookie7Sided,
                    enabled = !partnerMode,
                    onClick = { showEditCycleHistory = true },
                )
                PartnerPreviewRow()
                PhaseJumpRow(enabled = !partnerMode)
                PartnerDiagnosticsRow()
                PregnancyPreviewRow(enabled = !partnerMode)
                ResetAppStateRow()
                NotificationTester(
                    partnerMode = partnerMode,
                    discreetDefault = uiState.discreetNotifications,
                )
            }
            SettingsSection(title = stringResource(R.string.settings_section_data_reset), tone = Tone.Error) {
                SettingsRow(
                    icon = Icons.Outlined.Science,
                    title = stringResource(R.string.settings_load_demo),
                    subtitle = if (partnerMode) {
                        stringResource(R.string.settings_not_partner_mode)
                    } else {
                        stringResource(R.string.settings_load_demo_subtitle, DemoCycles.TAG)
                    },
                    enabled = !partnerMode,
                    onClick = { devDataAction = DevDataAction.DEMO },
                )
                SettingsRow(
                    icon = Icons.Outlined.RestartAlt,
                    title = stringResource(R.string.settings_reset_onboarding),
                    subtitle = stringResource(R.string.settings_reset_onboarding_subtitle),
                    badgeShape = MaterialShapes.Cookie9Sided,
                    onClick = { devDataAction = DevDataAction.RESET_ONBOARDING },
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

private fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun <T> UnitPills(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        options.forEach { option ->
            ToggleButton(
                checked = option == selected,
                onCheckedChange = { checked -> if (checked) onSelect(option) },
                shapes = ToggleButtonDefaults.shapes(shape, shape, shape),
                colors = ToggleButtonDefaults.toggleButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    checkedContainerColor = MaterialTheme.colorScheme.primary,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    text = label(option),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                )
            }
        }
    }
}

private fun areNotificationsAllowed(context: Context): Boolean =
    hasNotificationPermission(context) && NotificationManagerCompat.from(context).areNotificationsEnabled()

private fun appNotificationSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun PregnancySettingsItem(
    ageText: com.solene.app.text.ResText?,
    dueDate: LocalDate?,
    onToggle: (Boolean) -> Unit,
    onUpdateDueDate: () -> Unit,
    onEndPregnancy: () -> Unit,
) {
    val active = dueDate != null
    val dateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")
    SettingsRow(
        icon = Icons.Outlined.ChildCare,
        title = stringResource(if (active) R.string.settings_pregnancy_mode else R.string.settings_im_pregnant),
        subtitle = if (active) {
            stringResource(
                R.string.settings_pregnancy_due,
                ageText?.let { resText(it) } ?: stringResource(R.string.settings_pregnancy_active),
                dueDate!!.format(dateFormatter),
            )
        } else {
            stringResource(R.string.settings_pregnancy_setup)
        },
        badgeShape = MaterialShapes.Heart,
        onClick = { onToggle(!active) },
        trailing = {
            val describedBy = stringResource(R.string.settings_pregnancy_mode)
                    SettingsSwitch(
                checked = active,
                onCheckedChange = onToggle,
                modifier = Modifier.semantics { contentDescription = describedBy },
            )
        },
        below = if (active) {
            {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SoleneButtonSmall(onClick = onUpdateDueDate) {
                        Text(stringResource(R.string.settings_update_due))
                    }
                    SoleneButtonSmall(onClick = onEndPregnancy) {
                        Text(stringResource(R.string.settings_pregnancy_ended_button))
                    }
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun ExportFormat.displayName(): String = when (this) {
    ExportFormat.CSV -> stringResource(R.string.settings_format_csv)
    ExportFormat.JSON -> stringResource(R.string.settings_format_json)
}
