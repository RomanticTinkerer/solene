package com.solene.app.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.data.healthconnect.HealthConnectRepository
import com.solene.app.data.importers.appImportPrompt
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.notifications.ReminderSchedule
import com.solene.app.notifications.WellbeingPhase
import java.util.Locale
import com.solene.app.ui.settings.dev.NotificationTester
import com.solene.app.data.partner.PartnerRole
import com.solene.app.ui.partner.PartnerModeRow
import com.solene.app.ui.partner.PartnerViewModel
import com.solene.app.ui.components.SegmentedLabel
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
    LaunchedEffect(uiState.devTapFeedback) {
        val feedback = uiState.devTapFeedback ?: return@LaunchedEffect
        showShortToast(feedback.message)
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
            title = { Text("Import from ${import.source}") },
            text = { Text(appImportPrompt(import), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmAppImport() }) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissAppImport() }) { Text("Cancel") }
            },
        )
    }
    uiState.appImportMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissAppImport() },
            title = { Text("Import from another app") },
            text = { Text(message, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissAppImport() }) { Text("OK") }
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
            title = { Text("Restore backup") },
            text = {
                Text(
                    restoreConfirmText(backup),
                    Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmBackupRestore() }) { Text("Restore") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissBackupRestore() }) { Text("Cancel") }
            },
        )
    }
    uiState.restoreError?.let { error ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissRestoreError() },
            title = { Text("Could not restore backup") },
            text = { Text(error, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissRestoreError() }) { Text("OK") }
            },
        )
    }
    // Export saves a file the user picks, so large backups never go through an intent extra
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(if (uiState.exportFormat == ExportFormat.CSV) "text/csv" else "application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        viewModel.exportTo { data ->
            // "wt" truncates. Plain "w" can leave the tail of a longer old file behind, which breaks the backup.
            val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("No output stream")
            out.bufferedWriter().use { it.write(data) }
        }
    }
    val launchExport = {
        exportLauncher.launch(
            if (uiState.exportFormat == ExportFormat.CSV) "solene-export-${uiState.today}.csv"
            else "solene-backup-${uiState.today}.json",
        )
    }

    // Time Picker dialog
    uiState.timePickerTarget?.let { target ->
        val initial = when (target) {
            TimePickerTarget.WELLBEING -> uiState.wellbeingCheckTime
            TimePickerTarget.PILL -> uiState.pillReminderTime
            TimePickerTarget.REMINDER -> uiState.reminderTime
        }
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
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissTimePicker() }) { Text("Cancel") }
            },
            title = {
                Text(
                    when (target) {
                        TimePickerTarget.WELLBEING -> "Set check time"
                        TimePickerTarget.PILL -> "Set pill time"
                        TimePickerTarget.REMINDER -> "Set reminder time"
                    },
                )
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
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.setSimulatedDate(null)
                    showSimulatedDatePicker = false
                }) { Text("Reset to real date") }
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
                launchExport()
            },
            onDismiss = { devDataAction = null },
        )
    }

    var showDayLogSections by rememberSaveable { mutableStateOf(false) }
    if (showDayLogSections) {
        AlertDialog(
            onDismissRequest = { showDayLogSections = false },
            confirmButton = {
                TextButton(onClick = { showDayLogSections = false }) { Text("Done") }
            },
            title = { Text("Day log sections") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Hiding a section keeps its data. Days that already have data in it still show it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    DayLogSection.entries.forEach { section ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(section.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            SettingsSwitch(
                                checked = section.name !in uiState.hiddenDayLogSections,
                                onCheckedChange = { viewModel.setDayLogSectionShown(section, it) },
                                modifier = Modifier.semantics { contentDescription = section.title },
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
                TextButton(onClick = { viewModel.toggleLicenseDialog() }) { Text("Close") }
            },
            icon = { Icon(Icons.Outlined.Gavel, contentDescription = null) },
            title = { Text("License") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        "GNU General Public License v3.0 or later",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "This program is free software: you can redistribute it and/or modify " +
                            "it under the terms of the GNU General Public License as published by " +
                            "the Free Software Foundation, either version 3 of the License, or " +
                            "(at your option) any later version.\n\n" +
                            "This program is distributed in the hope that it will be useful, " +
                            "but WITHOUT ANY WARRANTY; without even the implied warranty of " +
                            "MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the " +
                            "GNU General Public License for more details.\n\n" +
                            "You should have received a copy of the GNU General Public License " +
                            "along with this program. If not, see https://www.gnu.org/licenses/.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        "Original project: drip. by Bloody Health GbR\n" +
                            "Fertility rules: Kotlin port of sympto by Julia Friesel, Marie Kochsiek " +
                            "and Tina Baumann, licensed AGPL-3.0-or-later\n" +
                            "Health library: symptom texts adapted from drip. (GPL-3.0-or-later) " +
                            "and bundled open-licensed articles (see each article for sources and licence)",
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
                TextButton(onClick = { viewModel.togglePrivacyDialog() }) { Text("Close") }
            },
            icon = { Icon(Icons.Outlined.PrivacyTip, contentDescription = null) },
            title = { Text("Privacy policy") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Your data stays on your device",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Solene keeps all your cycle data on your device. It never sends anything " +
                            "to a server, cloud service or third party.\n\n" +
                            "• Everything you log is saved in the app's own storage\n" +
                            "• There are no analytics or tracking SDKs\n" +
                            "• The internet permission is only for partner sync over your local Wi-Fi. " +
                            "It never connects to anything outside that network\n" +
                            "• Your data only leaves the app when you export it, share it with a partner you paired, " +
                            "or turn on writing periods to Health Connect\n" +
                            "• Partner updates are encrypted",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }

    if (uiState.showStartPregnancyDialog) {
        StartPregnancyDialog(
            // The setup date goes stale once periods are logged, so the day log comes first.
            initialLastPeriod = viewModel.currentCycleStart() ?: uiState.lastPeriodDateForStart ?: uiState.today,
            today = uiState.today,
            onConfirm = { lastPeriod, due -> viewModel.startPregnancy(lastPeriod, due) },
            onDismiss = { viewModel.dismissStartPregnancyDialog() },
        )
    }

    if (uiState.showDueDatePicker) {
        uiState.activePregnancyDueDate?.let { currentDue ->
            SoleneDatePickerDialog(
                initialDate = currentDue,
                confirmLabel = "Save",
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
        SettingsSection(title = "Appearance", tone = Tone.Primary) {
            SettingsRow(
                icon = Icons.Outlined.Palette,
                title = "Appearance",
                subtitle = "Colours, style and dark mode",
                badgeShape = MaterialShapes.Cookie9Sided,
                onClick = onOpenAppearance,
            )
        }

        // Partner mode has no cycle of its own, so its reminders and tracking options stay hidden.
        val partnerMode = partner.settings.role == PartnerRole.PARTNER
        val reminderTimeText = uiState.reminderTime
            .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        if (!partnerMode) SettingsSection(title = "Notifications", tone = Tone.Secondary) {
            SettingsRow(
                icon = Icons.Outlined.Notifications,
                title = "Daily reminder",
                subtitle = "A nudge at $reminderTimeText if you haven't logged that day",
                trailing = {
                    SettingsSwitch(
                        checked = uiState.dailyReminderEnabled,
                        onCheckedChange = { checked ->
                            if (checked) {
                                enableReminder { viewModel.setDailyReminder(true) }
                            } else {
                                viewModel.setDailyReminder(false)
                            }
                        },
                        modifier = Modifier.semantics { contentDescription = "Daily reminder" },
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.WaterDrop,
                title = "Period reminder",
                subtitle = if (uiState.activePregnancy != null) {
                    "Paused during pregnancy"
                } else {
                    "${ReminderSchedule.PERIOD_REMINDER_DAYS_BEFORE} days before your predicted period"
                },
                badgeShape = MaterialShapes.Cookie9Sided,
                trailing = {
                    SettingsSwitch(
                        checked = uiState.periodReminderEnabled,
                        onCheckedChange = { checked ->
                            if (checked) {
                                enableReminder { viewModel.setPeriodReminder(true) }
                            } else {
                                viewModel.setPeriodReminder(false)
                            }
                        },
                        modifier = Modifier.semantics { contentDescription = "Period reminder" },
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.Alarm,
                title = "Reminder time",
                subtitle = reminderTimeText,
                badgeShape = MaterialShapes.Cookie6Sided,
                onClick = { viewModel.openTimePicker(TimePickerTarget.REMINDER) },
                trailing = {
                    TextButton(onClick = { viewModel.openTimePicker(TimePickerTarget.REMINDER) }) { Text("Change") }
                },
            )

            val wellbeingTimeText = uiState.wellbeingCheckTime
                .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
            SettingsRow(
                icon = Icons.AutoMirrored.Outlined.DirectionsWalk,
                title = "Evening well-being check",
                subtitle = "Optional step and activity check at $wellbeingTimeText",
                badgeShape = MaterialShapes.Clover4Leaf,
                trailing = {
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
                        modifier = Modifier.semantics { contentDescription = "Evening well-being check" },
                    )
                },
                below = if (uiState.wellbeingCheckEnabled) {
                    {
                        OutlinedTextField(
                            value = uiState.stepGoalInput,
                            onValueChange = { viewModel.setStepGoalInput(it) },
                            label = { Text("Daily step goal") },
                            placeholder = { Text("7000") },
                            supportingText = { Text("Leave blank to turn step check off") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = uiState.calorieGoalInput,
                            onValueChange = { viewModel.setCalorieGoalInput(it) },
                            label = { Text("Daily active calorie goal (kcal)") },
                            placeholder = { Text("300") },
                            supportingText = { Text("Leave blank to turn calorie check off") },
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
                    title = "Check time",
                    subtitle = wellbeingTimeText,
                    badgeShape = MaterialShapes.Cookie6Sided,
                    onClick = { viewModel.openTimePicker(TimePickerTarget.WELLBEING) },
                    trailing = {
                        TextButton(onClick = { viewModel.openTimePicker(TimePickerTarget.WELLBEING) }) { Text("Change") }
                    },
                )

                var phaseGoalsOpen by rememberSaveable { mutableStateOf(false) }
                SettingsRow(
                    icon = Icons.Outlined.Tune,
                    title = "Adjust goals by cycle phase",
                    subtitle = "Goals are only suggestions. Ease them on days you want to take it slow.",
                    badgeShape = MaterialShapes.Cookie4Sided,
                    onClick = { phaseGoalsOpen = !phaseGoalsOpen },
                    trailing = {
                        Icon(
                            if (phaseGoalsOpen) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = if (phaseGoalsOpen) "Hide phase goals" else "Show phase goals",
                        )
                    },
                    below = if (phaseGoalsOpen) {
                        {
                            listOf(
                                WellbeingPhase.MENSTRUAL to "Period days",
                                WellbeingPhase.FOLLICULAR to "After your period",
                                WellbeingPhase.FERTILE to "Fertile window (estimate)",
                                WellbeingPhase.LUTEAL to "Before your period",
                            ).forEach { (phase, label) ->
                                val multiplier = uiState.phaseMultipliers[phase] ?: 1f
                                Text(
                                    "$label: %.1fx".format(Locale.US, multiplier),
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
                title = "Write periods to Health Connect",
                subtitle = "Copies the bleeding days you log. Needs Health Connect.",
                badgeShape = MaterialShapes.Cookie7Sided,
                trailing = {
                    SettingsSwitch(
                        checked = uiState.healthConnectWritePeriods,
                        onCheckedChange = { checked ->
                            viewModel.setHealthConnectWritePeriods(checked) { writePeriodsLauncher.launch(it) }
                        },
                        modifier = Modifier.semantics { contentDescription = "Write periods to Health Connect" },
                    )
                },
            )

            PillReminderRows(uiState, viewModel, enableReminder)

            val wantsReminders = uiState.pillReminderEnabled ||
                uiState.dailyReminderEnabled ||
                uiState.periodReminderEnabled ||
                uiState.wellbeingCheckEnabled ||
                permissionDenied
            if (!notificationsAllowed && wantsReminders) {
                SettingsRow(
                    icon = Icons.Outlined.NotificationsOff,
                    title = "Notifications are off for Solene",
                    subtitle = "Reminders can't appear until you allow them in system settings.",
                    tone = Tone.Error,
                    titleColor = MaterialTheme.colorScheme.error,
                    onClick = { context.startActivity(appNotificationSettingsIntent(context)) },
                    trailing = {
                        TextButton(onClick = { context.startActivity(appNotificationSettingsIntent(context)) }) {
                            Text("Allow")
                        }
                    },
                )
            }
        }

        SettingsSection(title = "Privacy", tone = Tone.Tertiary) {
            SettingsRow(
                icon = Icons.Outlined.NotificationsOff,
                title = "Discreet notifications",
                subtitle = "Hide cycle details and symptom buttons in notifications.",
                trailing = {
                    SettingsSwitch(
                        checked = uiState.discreetNotifications,
                        onCheckedChange = { viewModel.setDiscreetNotifications(it) },
                        modifier = Modifier.semantics { contentDescription = "Discreet notifications" },
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.VisibilityOff,
                title = "Hide app content",
                subtitle = "Hides Solene in the recent-apps screen and blocks screenshots.",
                badgeShape = MaterialShapes.Ghostish,
                trailing = {
                    SettingsSwitch(
                        checked = uiState.hideAppContent,
                        onCheckedChange = { viewModel.setHideAppContent(it) },
                        modifier = Modifier.semantics { contentDescription = "Hide app content" },
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.Screenshot,
                title = "Allow screenshots",
                subtitle = "Lets you take screenshots and screen recordings. Your data will also show in Recents.",
                trailing = {
                    SettingsSwitch(
                        checked = uiState.allowScreenshots,
                        onCheckedChange = { viewModel.setAllowScreenshots(it) },
                        modifier = Modifier.semantics { contentDescription = "Allow screenshots" },
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.Apps,
                title = "Plain app icon",
                subtitle = "Swaps Solene's icon for a plain one. Your launcher can take a few seconds to update, " +
                    "and you may need to add home screen shortcuts again.",
                badgeShape = MaterialShapes.Square,
                trailing = {
                    SettingsSwitch(
                        checked = uiState.plainAppIcon,
                        onCheckedChange = { viewModel.setPlainAppIcon(it) },
                        modifier = Modifier.semantics { contentDescription = "Plain app icon" },
                    )
                },
            )
            AppLockSettingsRows()
        }

        if (!partnerMode) SettingsSection(title = "Cycle and tracking", tone = Tone.Cycle) {
            SettingsRow(
                icon = Icons.Outlined.Science,
                title = "Fertility signs",
                subtitle = uiState.nfpMethod,
                trailing = {
                    SoleneSplitButton(
                        leadingText = "Change",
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
                                    label = { Text(method) },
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
            SettingsRow(
                icon = Icons.Outlined.Medication,
                title = "Using hormonal birth control",
                subtitle = "Solene stops showing fertile days and ovulation estimates. Bleeding and symptom logging keep working.",
                badgeShape = MaterialShapes.Pill,
                trailing = {
                    SettingsSwitch(
                        checked = uiState.hormonalBirthControl,
                        onCheckedChange = { viewModel.setHormonalBirthControl(it) },
                        modifier = Modifier.semantics { contentDescription = "Using hormonal birth control" },
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.Checklist,
                title = "Day log sections",
                subtitle = "Choose what you track",
                badgeShape = MaterialShapes.Cookie7Sided,
                onClick = { showDayLogSections = true },
            )
        }

        SettingsSection(title = "Partner", tone = Tone.Secondary) {
            PartnerModeRow(partner.settings.role) { partnerViewModel.setPartnerMode(it) }
            SettingsRow(
                icon = Icons.Outlined.PeopleAlt,
                title = "Partner sharing",
                subtitle = if (partner.settings.paired) {
                    "Paired with ${partner.settings.partnerLabel}"
                } else {
                    "Pair with your partner's phone"
                },
                badgeShape = MaterialShapes.Puffy,
                onClick = onOpenPartner,
            )
        }

        SettingsSection(title = "Data", tone = Tone.Primary) {
            SettingsRow(
                icon = Icons.Outlined.FileDownload,
                title = "Export data",
                subtitle = if (partnerMode) PARTNER_MODE_DISABLED else "Format: ${uiState.exportFormat.label}",
                enabled = !partnerMode,
                trailing = if (partnerMode) {
                    null
                } else {
                    {
                        SoleneSplitButton(
                            leadingText = "Export",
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
                                    Text(format.label, style = MaterialTheme.typography.labelMedium)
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
                title = "Restore from backup",
                subtitle = if (partnerMode) PARTNER_MODE_DISABLED else "Bring back days and settings from a Solene JSON file",
                badgeShape = MaterialShapes.Cookie9Sided,
                enabled = !partnerMode,
                onClick = { restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "text/*")) },
            )
            if (!partnerMode) SettingsRow(
                icon = Icons.Outlined.MoveToInbox,
                title = "Import from another app",
                subtitle = "Add days from a drip or Clue export",
                badgeShape = MaterialShapes.Gem,
                onClick = {
                    appImportLauncher.launch(
                        arrayOf("text/csv", "text/comma-separated-values", "application/json", "application/octet-stream", "text/*"),
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.DeleteForever,
                title = "Wipe all data",
                subtitle = "Delete everything Solene keeps on this phone",
                tone = Tone.Error,
                badgeShape = MaterialShapes.Burst,
                titleColor = MaterialTheme.colorScheme.error,
                onClick = { devDataAction = DevDataAction.WIPE },
            )
        }

        SettingsSection(title = "About", tone = Tone.Neutral) {
            SettingsRow(
                icon = Icons.Outlined.Info,
                title = "About Solene",
                subtitle = "Free and open-source cycle tracker, forked from drip. Your data stays on your phone unless you share it with a partner.",
                badgeShape = MaterialShapes.Circle,
            )
            SettingsRow(
                icon = Icons.Outlined.Gavel,
                title = "License",
                subtitle = "GPL-3.0-or-later",
                badgeShape = MaterialShapes.Pentagon,
                onClick = { viewModel.toggleLicenseDialog() },
            )
            SettingsRow(
                icon = Icons.Outlined.PrivacyTip,
                title = "Privacy policy",
                subtitle = "Stays on your phone unless you share it with a partner",
                onClick = { viewModel.togglePrivacyDialog() },
            )
            SettingsRow(
                icon = Icons.Outlined.Code,
                title = "Version",
                subtitle = uiState.appVersion,
                badgeShape = MaterialShapes.Cookie6Sided,
                onClick = { viewModel.onVersionTap() },
            )
        }

        if (uiState.activePregnancy != null && !uiState.developerOptionsEnabled && !partnerMode) {
            SettingsSection(title = "Pregnancy", tone = Tone.Cycle) {
                PregnancySettingsItem(
                    ageText = uiState.activePregnancyAgeText,
                    dueDate = uiState.activePregnancyDueDate,
                    onToggle = { viewModel.openEndPregnancyDialog() },
                    onUpdateDueDate = { viewModel.openDueDatePicker() },
                    onEndPregnancy = { viewModel.openEndPregnancyDialog() },
                )
            }
        }

        if (uiState.developerOptionsEnabled) {
            SettingsSection(title = "Developer options", tone = Tone.Neutral) {
                SettingsRow(
                    icon = Icons.Outlined.DeveloperMode,
                    title = "Developer options",
                    subtitle = "Turn off to hide this section",
                    trailing = {
                        SettingsSwitch(
                            checked = uiState.developerOptionsEnabled,
                            onCheckedChange = { checked ->
                                if (!checked) viewModel.disableDeveloperOptions()
                            },
                            modifier = Modifier.semantics { contentDescription = "Developer options" },
                        )
                    },
                )
                SettingsRow(
                    icon = Icons.Outlined.Event,
                    title = "Simulated today",
                    subtitle = uiState.simulatedDate
                        ?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                        ?: "Off (real date)",
                    badgeShape = MaterialShapes.Cookie4Sided,
                    onClick = { showSimulatedDatePicker = true },
                    trailing = {
                        TextButton(onClick = { showSimulatedDatePicker = true }) { Text("Change") }
                    },
                )
                SettingsRow(
                    icon = Icons.Outlined.Insights,
                    title = "Prediction internals",
                    subtitle = if (partnerMode) PARTNER_MODE_DISABLED else "Sources, model output, features and scores",
                    badgeShape = MaterialShapes.Gem,
                    enabled = !partnerMode,
                    onClick = { showPredictionInternals = true },
                )
                SettingsRow(
                    icon = Icons.Outlined.EditCalendar,
                    title = "Edit onboarding cycle history",
                    subtitle = if (partnerMode) {
                        PARTNER_MODE_DISABLED
                    } else {
                        "Last period ${uiState.lastPeriodDateForStart
                            ?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) ?: "not set"}, " +
                            "prior cycles: ${uiState.priorCycleLengths.joinToString(", ").ifEmpty { "none" }}"
                    },
                    badgeShape = MaterialShapes.Cookie7Sided,
                    enabled = !partnerMode,
                    onClick = { showEditCycleHistory = true },
                )
                PregnancySettingsItem(
                    ageText = uiState.activePregnancyAgeText,
                    dueDate = uiState.activePregnancyDueDate,
                    onToggle = { checked ->
                        if (checked) viewModel.openStartPregnancyDialog()
                        else viewModel.openEndPregnancyDialog()
                    },
                    onUpdateDueDate = { viewModel.openDueDatePicker() },
                    onEndPregnancy = { viewModel.openEndPregnancyDialog() },
                    enabled = !partnerMode,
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
            SettingsSection(title = "Data and reset", tone = Tone.Error) {
                SettingsRow(
                    icon = Icons.Outlined.Science,
                    title = "Load demo cycles",
                    subtitle = if (partnerMode) {
                        PARTNER_MODE_DISABLED
                    } else {
                        "Replace your cycle data with made-up cycles tagged ${DemoCycles.TAG}"
                    },
                    enabled = !partnerMode,
                    onClick = { devDataAction = DevDataAction.DEMO },
                )
                SettingsRow(
                    icon = Icons.Outlined.RestartAlt,
                    title = "Reset onboarding",
                    subtitle = "Run the first-start questions again",
                    badgeShape = MaterialShapes.Cookie9Sided,
                    onClick = { devDataAction = DevDataAction.RESET_ONBOARDING },
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

private const val PARTNER_MODE_DISABLED = "Not used in partner mode"

private fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

private fun areNotificationsAllowed(context: Context): Boolean =
    hasNotificationPermission(context) && NotificationManagerCompat.from(context).areNotificationsEnabled()

private fun appNotificationSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun PregnancySettingsItem(
    ageText: String?,
    dueDate: LocalDate?,
    onToggle: (Boolean) -> Unit,
    onUpdateDueDate: () -> Unit,
    onEndPregnancy: () -> Unit,
    enabled: Boolean = true,
) {
    val active = dueDate != null
    val dateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")
    SettingsRow(
        icon = Icons.Outlined.ChildCare,
        title = if (active) "Pregnancy mode" else "I'm pregnant",
        subtitle = when {
            !enabled -> PARTNER_MODE_DISABLED
            active -> "${ageText ?: "Active"} · Est. due ${dueDate!!.format(dateFormatter)}"
            else -> "Pause cycle predictions and period reminders"
        },
        badgeShape = MaterialShapes.Heart,
        enabled = enabled,
        onClick = { onToggle(!active) },
        trailing = {
            SettingsSwitch(
                checked = active,
                onCheckedChange = onToggle,
                enabled = enabled,
                modifier = Modifier.semantics { contentDescription = "Pregnancy mode" },
            )
        },
        below = if (enabled && active) {
            {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SoleneButtonSmall(onClick = onUpdateDueDate) {
                        Text("Update due date")
                    }
                    SoleneButtonSmall(onClick = onEndPregnancy) {
                        Text("Pregnancy ended")
                    }
                }
            }
        } else {
            null
        },
    )
}

private enum class PregnancyStartMode(val label: String) {
    LAST_PERIOD("Last period"),
    DUE_DATE("Due date"),
}

@Composable
private fun StartPregnancyDialog(
    initialLastPeriod: LocalDate,
    today: LocalDate,
    onConfirm: (lastPeriodDate: LocalDate, dueDate: LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by rememberSaveable { mutableStateOf(PregnancyStartMode.LAST_PERIOD) }
    var lastPeriodDateIso by rememberSaveable { mutableStateOf(initialLastPeriod.toString()) }
    var dueDateIso by rememberSaveable { mutableStateOf(PregnancyDates.dueDateFromLastPeriod(initialLastPeriod).toString()) }
    val lastPeriodDate = LocalDate.parse(lastPeriodDateIso)
    val dueDate = LocalDate.parse(dueDateIso)
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    val dateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")

    if (showDatePicker) {
        val current = if (mode == PregnancyStartMode.LAST_PERIOD) lastPeriodDate else dueDate
        SoleneDatePickerDialog(
            initialDate = current,
            onDateSelected = { picked ->
                if (mode == PregnancyStartMode.LAST_PERIOD) {
                    lastPeriodDateIso = picked.toString()
                    dueDateIso = PregnancyDates.dueDateFromLastPeriod(picked).toString()
                } else {
                    dueDateIso = picked.toString()
                    lastPeriodDateIso = PregnancyDates.lastPeriodFromDueDate(picked).toString()
                }
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("I'm pregnant") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    PregnancyStartMode.entries.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = mode == option,
                            onClick = { mode = option },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = PregnancyStartMode.entries.size,
                            ),
                        ) {
                            SegmentedLabel(option.label, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                OutlinedCard(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (mode == PregnancyStartMode.LAST_PERIOD) {
                                    "First day of last period"
                                } else {
                                    "Estimated due date"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = (if (mode == PregnancyStartMode.LAST_PERIOD) lastPeriodDate else dueDate)
                                    .format(dateFormatter),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Icon(Icons.Outlined.EditCalendar, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Text(
                    text = if (mode == PregnancyStartMode.LAST_PERIOD) {
                        "Estimated due date: ${dueDate.format(dateFormatter)}"
                    } else {
                        "Calculated last period: ${lastPeriodDate.format(dateFormatter)}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (lastPeriodDate.isAfter(today)) {
                    Text(
                        text = "The last period can't be in the future.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text(
                    text = "Due date is an estimate based on a 280-day (40-week) calculation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(lastPeriodDate, dueDate) },
                enabled = !lastPeriodDate.isAfter(today),
            ) { Text("Start") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun EndPregnancyDialog(
    today: LocalDate,
    startDate: LocalDate?,
    onConfirm: (endedDate: LocalDate, hideAfterEnd: Boolean, outcome: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var endedDateIso by rememberSaveable { mutableStateOf(today.toString()) }
    val endedDate = LocalDate.parse(endedDateIso)
    // A future end date would keep predictions paused, and one before the start makes no sense.
    val dateError = when {
        endedDate.isAfter(today) -> "The end date can't be in the future."
        startDate != null && !startDate.isAfter(today) && endedDate.isBefore(startDate) ->
            "The end date can't be before the pregnancy started."
        else -> null
    }
    var hideAfterEnd by rememberSaveable { mutableStateOf(false) }
    var outcomeLabel by rememberSaveable { mutableStateOf<String?>(null) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    val dateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")

    if (showDatePicker) {
        SoleneDatePickerDialog(
            initialDate = endedDate,
            onDateSelected = {
                endedDateIso = it.toString()
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pregnancy ended") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Choose the date the pregnancy ended. Cycle predictions will resume from your next logged period.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedCard(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "End date",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = endedDate.format(dateFormatter),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Icon(Icons.Outlined.EditCalendar, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
                dateError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                PregnancyOutcomePicker(selected = outcomeLabel, onSelect = { outcomeLabel = it })
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = hideAfterEnd,
                            role = Role.Switch,
                            onValueChange = { hideAfterEnd = it },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Hide pregnancy cards and history",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    SettingsSwitch(
                        checked = hideAfterEnd,
                        onCheckedChange = null,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(endedDate, hideAfterEnd, pregnancyOutcomeChoices.firstOrNull { it.first == outcomeLabel }?.second)
                },
                enabled = dateError == null,
            ) { Text("Confirm") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
