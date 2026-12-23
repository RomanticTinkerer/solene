package com.solene.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import com.solene.app.R
import com.solene.app.notifications.ReminderSchedule
import com.solene.app.notifications.WellbeingPhase
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RemindersPage(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    val permission = rememberReminderPermission()
    val enableReminder = permission.enable
    val healthPermissionLauncher = rememberLauncherForActivityResult(
        contract = viewModel.getHealthPermissionContract(),
    ) { _ ->
        // Background reads fall back to a neutral prompt when permissions are not granted.
    }
    SettingsTimePicker(uiState, viewModel)

    val reminderTimeText = uiState.reminderTime.format(shortTime)
    SettingsPageColumn {
        if (!permission.allowed && (uiState.remindersOn > 0 || permission.denied)) {
            SettingsSection(title = null, tone = Tone.Error) { NotificationsOffRow() }
        }
        SettingsSection(title = null, tone = Tone.Secondary) {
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

            val wellbeingTimeText = uiState.wellbeingCheckTime.format(shortTime)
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

            TemperatureReminderRows(uiState, viewModel, enableReminder)
        }
    }
}

private val shortTime: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
