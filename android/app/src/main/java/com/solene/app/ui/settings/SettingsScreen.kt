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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import com.solene.app.data.importers.appImportPrompt
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.notifications.ReminderSchedule
import com.solene.app.ui.components.SoleneButtonMedium
import com.solene.app.ui.components.SoleneButtonSmall
import com.solene.app.ui.components.SoleneDatePickerDialog
import com.solene.app.ui.components.SoleneSplitButton
import com.solene.app.ui.lock.AppLockSettingsRows
import com.solene.app.ui.log.DayLogSection
import java.time.Instant
import java.time.ZoneOffset
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Settings screen — fully functional M3 Expressive settings.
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenAppearance: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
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
            text = { Text(appImportPrompt(import)) },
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
            text = { Text(message) },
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
                val summary = restoreSummary(backup.days.size, backup.pregnancies.size)
                Text("Restore $summary from this backup? Days already logged on the same dates will be replaced.")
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
            text = { Text(error) },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissRestoreError() }) { Text("OK") }
            },
        )
    }
    val sendTestNotification: (() -> Unit) -> Unit = { send ->
        enableReminder {
            if (areNotificationsAllowed(context)) {
                send()
            } else {
                permissionDenied = true
                showShortToast("Notifications are off in system settings")
            }
        }
    }

    // Export saves a file the user picks, so large backups never go through an intent extra
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(if (uiState.exportFormat == ExportFormat.CSV) "text/csv" else "application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        viewModel.exportTo { data ->
            val out = context.contentResolver.openOutputStream(uri) ?: error("No output stream")
            out.bufferedWriter().use { it.write(data) }
        }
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
                        TimePickerTarget.WELLBEING -> "Set Check Time"
                        TimePickerTarget.PILL -> "Set Pill Time"
                        TimePickerTarget.REMINDER -> "Set Reminder Time"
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

    var showSimulatedDatePicker by remember { mutableStateOf(false) }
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

    var showPredictionInternals by remember { mutableStateOf(false) }
    if (showPredictionInternals) {
        val internals by viewModel.predictionInternals.collectAsStateWithLifecycle()
        PredictionInternalsDialog(
            internals,
            showOvulation = !uiState.hormonalBirthControl,
            onDismiss = { showPredictionInternals = false },
        )
    }

    var showDayLogSections by remember { mutableStateOf(false) }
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
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(section.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Switch(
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
            title = { Text("Privacy Policy") },
            text = {
                Column {
                    Text(
                        "Your data stays on your device",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Solene stores all your cycle data locally on your device. " +
                            "No data is sent to any server, cloud service, or third party.\n\n" +
                            "• All tracking data is stored in local app storage\n" +
                            "• No analytics or tracking SDKs are included\n" +
                            "• No internet permission is required\n" +
                            "• Export is manual and under your full control\n\n" +
                            "You own your data. Always.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }

    if (uiState.showStartPregnancyDialog) {
        StartPregnancyDialog(
            initialLastPeriod = uiState.lastPeriodDateForStart ?: uiState.today,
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
            initialEndDate = uiState.today,
            onConfirm = { endedDate, hideAfterEnd, outcome -> viewModel.endPregnancy(endedDate, hideAfterEnd, outcome) },
            onDismiss = { viewModel.dismissEndPregnancyDialog() },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        SettingsSection(title = "Appearance") {
            ListItem(
                headlineContent = { Text("Appearance", style = MaterialTheme.typography.bodyLarge) },
                supportingContent = {
                    Text(
                        "Colours, style and dark mode",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingContent = { Icon(Icons.Outlined.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                modifier = Modifier.clickable(onClick = onOpenAppearance),
            )
        }
        Spacer(modifier = Modifier.height(16.dp))

        // ── Notifications Section ──
        val reminderTimeText = uiState.reminderTime
            .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        SettingsSection(title = "Notifications") {
            ListItem(
                headlineContent = {
                    Text("Daily reminder", style = MaterialTheme.typography.bodyLarge)
                },
                supportingContent = {
                    Text(
                        "A nudge at $reminderTimeText if you haven't logged that day",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingContent = {
                    Icon(Icons.Outlined.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                },
                trailingContent = {
                    Switch(
                        checked = uiState.dailyReminderEnabled,
                        onCheckedChange = { checked ->
                            if (checked) {
                                enableReminder { viewModel.setDailyReminder(true) }
                            } else {
                                viewModel.setDailyReminder(false)
                            }
                        },
                    )
                },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

            ListItem(
                headlineContent = {
                    Text("Period reminder", style = MaterialTheme.typography.bodyLarge)
                },
                supportingContent = {
                    Text(
                        if (uiState.activePregnancy != null) {
                            "Paused during pregnancy"
                        } else {
                            "${ReminderSchedule.PERIOD_REMINDER_DAYS_BEFORE} days before your predicted period"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingContent = {
                    Icon(Icons.Outlined.WaterDrop, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                },
                trailingContent = {
                    Switch(
                        checked = uiState.periodReminderEnabled,
                        onCheckedChange = { checked ->
                            if (checked) {
                                enableReminder { viewModel.setPeriodReminder(true) }
                            } else {
                                viewModel.setPeriodReminder(false)
                            }
                        },
                    )
                },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

            ListItem(
                headlineContent = { Text("Reminder time", style = MaterialTheme.typography.bodyLarge) },
                supportingContent = {
                    Text(
                        reminderTimeText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingContent = {
                    Icon(Icons.Outlined.Alarm, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                },
                trailingContent = {
                    TextButton(onClick = { viewModel.openTimePicker(TimePickerTarget.REMINDER) }) { Text("Change") }
                },
                modifier = Modifier.clickable { viewModel.openTimePicker(TimePickerTarget.REMINDER) },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

            val wellbeingTimeText = uiState.wellbeingCheckTime
                .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
            ListItem(
                headlineContent = {
                    Text("Evening well-being check", style = MaterialTheme.typography.bodyLarge)
                },
                supportingContent = {
                    Text(
                        "Optional step check at $wellbeingTimeText",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingContent = {
                    Icon(Icons.AutoMirrored.Outlined.DirectionsWalk, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                },
                trailingContent = {
                    Switch(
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
                    )
                },
            )

            if (uiState.wellbeingCheckEnabled) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

                ListItem(
                    headlineContent = { Text("Check time", style = MaterialTheme.typography.bodyLarge) },
                    supportingContent = {
                        Text(
                            wellbeingTimeText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    leadingContent = {
                        Icon(Icons.Outlined.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    trailingContent = {
                        TextButton(onClick = { viewModel.openTimePicker(TimePickerTarget.WELLBEING) }) { Text("Change") }
                    },
                    modifier = Modifier.clickable { viewModel.openTimePicker(TimePickerTarget.WELLBEING) },
                )

                OutlinedTextField(
                    value = uiState.stepGoalInput,
                    onValueChange = { viewModel.setStepGoalInput(it) },
                    label = { Text("Daily step goal") },
                    placeholder = { Text("7000") },
                    supportingText = { Text("Leave blank to turn step check off") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 56.dp, end = 16.dp, bottom = 12.dp),
                )
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            PillReminderRows(uiState, viewModel, enableReminder)

            val wantsReminders = uiState.pillReminderEnabled ||
                uiState.dailyReminderEnabled ||
                uiState.periodReminderEnabled ||
                uiState.wellbeingCheckEnabled ||
                permissionDenied
            if (!notificationsAllowed && wantsReminders) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                ListItem(
                    headlineContent = {
                        Text(
                            "Notifications are off for Solene",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    supportingContent = {
                        Text(
                            "Reminders can't appear until you allow them in system settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    leadingContent = {
                        Icon(Icons.Outlined.NotificationsOff, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    },
                    trailingContent = {
                        TextButton(onClick = { context.startActivity(appNotificationSettingsIntent(context)) }) {
                            Text("Allow")
                        }
                    },
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Privacy Section
        SettingsSection(title = "Privacy") {
            ListItem(
                headlineContent = {
                    Text("Discreet notifications", style = MaterialTheme.typography.bodyLarge)
                },
                supportingContent = {
                    Text(
                        "Hide cycle details and symptom buttons in notifications.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingContent = {
                    Icon(
                        Icons.Outlined.NotificationsOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                trailingContent = {
                    Switch(
                        checked = uiState.discreetNotifications,
                        onCheckedChange = { viewModel.setDiscreetNotifications(it) },
                        modifier = Modifier.semantics {
                            contentDescription = "Discreet notifications"
                        },
                    )
                },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            ListItem(
                headlineContent = {
                    Text("Hide app content", style = MaterialTheme.typography.bodyLarge)
                },
                supportingContent = {
                    Text(
                        "Hides Solene in the recent-apps screen and blocks screenshots.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingContent = {
                    Icon(Icons.Outlined.VisibilityOff, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                },
                trailingContent = {
                    Switch(
                        checked = uiState.hideAppContent,
                        onCheckedChange = { viewModel.setHideAppContent(it) },
                        modifier = Modifier.semantics {
                            contentDescription = "Hide app content"
                        },
                    )
                },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            ListItem(
                headlineContent = {
                    Text("Plain app icon", style = MaterialTheme.typography.bodyLarge)
                },
                supportingContent = {
                    Text(
                        "Swaps Solene's icon for a plain one. Your launcher can take a few seconds to update, " +
                            "and you may need to add home screen shortcuts again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingContent = {
                    Icon(Icons.Outlined.Apps, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                },
                trailingContent = {
                    Switch(
                        checked = uiState.plainAppIcon,
                        onCheckedChange = { viewModel.setPlainAppIcon(it) },
                        modifier = Modifier.semantics {
                            contentDescription = "Plain app icon"
                        },
                    )
                },
            )
            AppLockSettingsRows()
        }

        Spacer(modifier = Modifier.height(16.dp))

        // ── Data Management Section ──
        SettingsSection(title = "Data Management") {
            // Export Data
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("Export Data", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Format: ${uiState.exportFormat.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    SoleneSplitButton(
                        leadingText = "Export",
                        onLeadingClick = {
                            exportLauncher.launch(
                                if (uiState.exportFormat == ExportFormat.CSV) "solene-export-${uiState.today}.csv"
                                else "solene-backup-${uiState.today}.json",
                            )
                        },
                        expanded = uiState.isExportDropdownExpanded,
                        onTrailingClick = { viewModel.toggleExportDropdown() },
                    )
                }
                if (uiState.isExportDropdownExpanded) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 56.dp, end = 16.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ExportFormat.entries.forEach { format ->
                            SoleneButtonSmall(
                                onClick = { viewModel.selectExportFormat(format) },
                            ) {
                                Text(format.label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            DoctorReportRow()
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

            // Restore from backup
            ListItem(
                headlineContent = { Text("Restore from backup", style = MaterialTheme.typography.bodyLarge) },
                supportingContent = {
                    Text(
                        "Import day logs from a Solene JSON file",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingContent = {
                    Icon(Icons.Outlined.FileUpload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                },
                modifier = Modifier.clickable { restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "text/*")) },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

            // Import from another app
            ListItem(
                headlineContent = { Text("Import from another app", style = MaterialTheme.typography.bodyLarge) },
                supportingContent = {
                    Text(
                        "Add days from a drip or Clue export",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingContent = {
                    Icon(Icons.Outlined.MoveToInbox, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                },
                modifier = Modifier.clickable {
                    appImportLauncher.launch(
                        arrayOf("text/csv", "text/comma-separated-values", "application/json", "application/octet-stream", "text/*"),
                    )
                },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

            // NFP Method
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.Science, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("Fertility signs", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                uiState.nfpMethod,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    SoleneSplitButton(
                        leadingText = "Change",
                        onLeadingClick = { viewModel.toggleNfpDropdown() },
                        expanded = uiState.isNfpDropdownExpanded,
                        onTrailingClick = { viewModel.toggleNfpDropdown() },
                    )
                }
                if (uiState.isNfpDropdownExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 56.dp, end = 16.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        nfpMethods.forEach { method ->
                            val isSelected = method == uiState.nfpMethod
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.selectNfpMethod(method) },
                                label = { Text(method) },
                                leadingIcon = if (isSelected) {
                                    { Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                            )
                        }
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

            TrackingGoalRow(uiState.trackingGoal, viewModel::setTrackingGoal)

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

            // Hormonal birth control
            ListItem(
                headlineContent = { Text("Using hormonal birth control", style = MaterialTheme.typography.bodyLarge) },
                supportingContent = {
                    Text(
                        "Solene stops showing fertile days and ovulation estimates. Bleeding and symptom logging keep working.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingContent = {
                    Icon(Icons.Outlined.Medication, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                },
                trailingContent = {
                    Switch(
                        checked = uiState.hormonalBirthControl,
                        onCheckedChange = { viewModel.setHormonalBirthControl(it) },
                        modifier = Modifier.semantics { contentDescription = "Using hormonal birth control" },
                    )
                },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

            ListItem(
                headlineContent = { Text("Day log sections", style = MaterialTheme.typography.bodyLarge) },
                supportingContent = {
                    Text(
                        "Choose what you track",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingContent = {
                    Icon(Icons.Outlined.Checklist, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                },
                modifier = Modifier.clickable { showDayLogSections = true },
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // ── About Section ──
        SettingsSection(title = "About") {
            ListItem(
                headlineContent = { Text("About Solene", style = MaterialTheme.typography.bodyLarge) },
                leadingContent = {
                    Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                supportingContent = {
                    Text(
                        "Free and open-source cycle tracker, forked from drip. Your data never leaves your device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

            ListItem(
                headlineContent = { Text("License", style = MaterialTheme.typography.bodyLarge) },
                supportingContent = {
                    Text("GPL-3.0-or-later", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                leadingContent = {
                    Icon(Icons.Outlined.Gavel, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                modifier = Modifier.clickable { viewModel.toggleLicenseDialog() },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

            ListItem(
                headlineContent = { Text("Privacy Policy", style = MaterialTheme.typography.bodyLarge) },
                supportingContent = {
                    Text("Your data stays on your device", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                leadingContent = {
                    Icon(Icons.Outlined.PrivacyTip, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                modifier = Modifier.clickable { viewModel.togglePrivacyDialog() },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

            ListItem(
                headlineContent = { Text("Version", style = MaterialTheme.typography.bodyLarge) },
                supportingContent = {
                    Text(uiState.appVersion, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                leadingContent = {
                    Icon(Icons.Outlined.Code, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                modifier = Modifier.clickable { viewModel.onVersionTap() },
            )
        }

        if (uiState.activePregnancy != null && !uiState.developerOptionsEnabled) {
            Spacer(modifier = Modifier.height(16.dp))

            SettingsSection(title = "Pregnancy") {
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
            Spacer(modifier = Modifier.height(16.dp))

            // ── Developer options Section ──
            SettingsSection(title = "Developer options") {
                ListItem(
                    headlineContent = { Text("Developer options", style = MaterialTheme.typography.bodyLarge) },
                    supportingContent = {
                        Text(
                            "Turn off to hide this section",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    leadingContent = {
                        Icon(Icons.Outlined.DeveloperMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    trailingContent = {
                        Switch(
                            checked = uiState.developerOptionsEnabled,
                            onCheckedChange = { checked ->
                                if (!checked) viewModel.disableDeveloperOptions()
                            },
                            modifier = Modifier.semantics {
                                contentDescription = "Developer options"
                            },
                        )
                    },
                )

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

                ListItem(
                    headlineContent = { Text("Simulated today", style = MaterialTheme.typography.bodyLarge) },
                    supportingContent = {
                        Text(
                            uiState.simulatedDate
                                ?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                                ?: "Off (real date)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    leadingContent = {
                        Icon(Icons.Outlined.Event, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    trailingContent = {
                        TextButton(onClick = { showSimulatedDatePicker = true }) { Text("Change") }
                    },
                    modifier = Modifier.clickable { showSimulatedDatePicker = true },
                )

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

                ListItem(
                    headlineContent = { Text("Prediction internals", style = MaterialTheme.typography.bodyLarge) },
                    supportingContent = {
                        Text(
                            "Sources, model output, features and scores",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    leadingContent = {
                        Icon(Icons.Outlined.Insights, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    modifier = Modifier.clickable { showPredictionInternals = true },
                )

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

                PregnancySettingsItem(
                    ageText = uiState.activePregnancyAgeText,
                    dueDate = uiState.activePregnancyDueDate,
                    onToggle = { checked ->
                        if (checked) viewModel.openStartPregnancyDialog()
                        else viewModel.openEndPregnancyDialog()
                    },
                    onUpdateDueDate = { viewModel.openDueDatePicker() },
                    onEndPregnancy = { viewModel.openEndPregnancyDialog() },
                )

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SoleneButtonMedium(
                        onClick = { sendTestNotification { viewModel.sendTestDailyReminder() } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Send daily reminder now")
                    }
                    SoleneButtonMedium(
                        onClick = { sendTestNotification { viewModel.sendTestPeriodReminder() } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Send period reminder now")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

private fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

private fun areNotificationsAllowed(context: Context): Boolean =
    hasNotificationPermission(context) && NotificationManagerCompat.from(context).areNotificationsEnabled()

private fun appNotificationSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun PregnancySettingsItem(
    ageText: String?,
    dueDate: LocalDate?,
    onToggle: (Boolean) -> Unit,
    onUpdateDueDate: () -> Unit,
    onEndPregnancy: () -> Unit,
) {
    val active = dueDate != null
    val dateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")
    Column {
        ListItem(
            headlineContent = {
                Text(
                    if (active) "Pregnancy mode" else "I'm pregnant",
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            supportingContent = {
                Text(
                    if (active) {
                        "${ageText ?: "Active"} · Est. due ${dueDate!!.format(dateFormatter)}"
                    } else {
                        "Pause cycle predictions and period reminders"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            leadingContent = {
                Icon(Icons.Outlined.ChildCare, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            },
            trailingContent = {
                Switch(
                    checked = active,
                    onCheckedChange = onToggle,
                    modifier = Modifier.semantics {
                        contentDescription = "Pregnancy mode"
                    },
                )
            },
            modifier = Modifier.clickable { onToggle(!active) },
        )
        if (active) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SoleneButtonSmall(onClick = onUpdateDueDate) {
                    Text("Update due date")
                }
                SoleneButtonSmall(onClick = onEndPregnancy) {
                    Text("Pregnancy ended")
                }
            }
        }
    }
}

private enum class PregnancyStartMode(val label: String) {
    LAST_PERIOD("Last period"),
    DUE_DATE("Due date"),
}

@Composable
private fun StartPregnancyDialog(
    initialLastPeriod: LocalDate,
    onConfirm: (lastPeriodDate: LocalDate, dueDate: LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by remember { mutableStateOf(PregnancyStartMode.LAST_PERIOD) }
    var lastPeriodDate by remember { mutableStateOf(initialLastPeriod) }
    var dueDate by remember { mutableStateOf(PregnancyDates.dueDateFromLastPeriod(initialLastPeriod)) }
    var showDatePicker by remember { mutableStateOf(false) }
    val dateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")

    if (showDatePicker) {
        val current = if (mode == PregnancyStartMode.LAST_PERIOD) lastPeriodDate else dueDate
        SoleneDatePickerDialog(
            initialDate = current,
            onDateSelected = { picked ->
                if (mode == PregnancyStartMode.LAST_PERIOD) {
                    lastPeriodDate = picked
                    dueDate = PregnancyDates.dueDateFromLastPeriod(picked)
                } else {
                    dueDate = picked
                    lastPeriodDate = PregnancyDates.lastPeriodFromDueDate(picked)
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
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                            Text(option.label, style = MaterialTheme.typography.labelMedium)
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
                        Column {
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
                Text(
                    text = "Due date is an estimate based on a 280-day (40-week) calculation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(lastPeriodDate, dueDate) }) { Text("Start") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun EndPregnancyDialog(
    initialEndDate: LocalDate,
    onConfirm: (endedDate: LocalDate, hideAfterEnd: Boolean, outcome: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var endedDate by remember { mutableStateOf(initialEndDate) }
    var hideAfterEnd by remember { mutableStateOf(false) }
    var outcomeLabel by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    val dateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")

    if (showDatePicker) {
        SoleneDatePickerDialog(
            initialDate = endedDate,
            onDateSelected = {
                endedDate = it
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
                        Column {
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
                PregnancyOutcomePicker(selected = outcomeLabel, onSelect = { outcomeLabel = it })
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { hideAfterEnd = !hideAfterEnd },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Hide pregnancy cards and history",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    Switch(
                        checked = hideAfterEnd,
                        onCheckedChange = { hideAfterEnd = it },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm(endedDate, hideAfterEnd, pregnancyOutcomeChoices.firstOrNull { it.first == outcomeLabel }?.second)
            }) { Text("Confirm") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
