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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.data.datastore.PERIOD_REMINDER_DAY_CHOICES
import com.solene.app.domain.model.BirthControlMethod
import com.solene.app.notifications.WellbeingPhase
import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RemindersPage(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onOpenTracking: () -> Unit,
    onOpenPrivacy: () -> Unit,
) {
    val permission = rememberReminderPermission(viewModel)
    val enableReminder = permission.enable
    val healthPermissionLauncher = rememberLauncherForActivityResult(
        contract = viewModel.getHealthPermissionContract(),
    ) { _ ->
        // Background reads fall back to a neutral prompt when permissions are not granted.
    }
    SettingsTimePicker(uiState, viewModel)

    val pregnant = uiState.activePregnancy != null
    SettingsPageColumn {
        if (!permission.allowed && (uiState.remindersOn > 0 || permission.denied)) {
            SettingsSection(title = null, tone = Tone.Error) { NotificationsOffRow() }
        }
        // On from the start, so say what it does to every reminder.
        if (uiState.discreetNotifications && uiState.remindersOn > 0) {
            SettingsSection(title = null, tone = Tone.Neutral) {
                SettingsRow(
                    icon = Icons.Outlined.VisibilityOff,
                    title = stringResource(R.string.settings_reminders_discreet),
                    subtitle = stringResource(R.string.settings_reminders_discreet_sub),
                    onClick = onOpenPrivacy,
                    trailing = { TextButton(onClick = onOpenPrivacy) { Text(stringResource(R.string.settings_change)) } },
                )
            }
        }
        if (uiState.pausableRemindersOn > 0) {
            SettingsSection(title = null, tone = Tone.Neutral) { PauseRow(uiState.remindersPausedUntil, viewModel::pauseReminders) }
        }
        SettingsSection(title = null, tone = Tone.Secondary) {
            SettingsToggleRow(
                icon = Icons.Outlined.Notifications,
                title = stringResource(R.string.settings_daily_reminder),
                subtitle = stringResource(R.string.settings_daily_reminder_subtitle),
                checked = uiState.dailyReminderEnabled,
                onCheckedChange = { on ->
                    if (on) enableReminder { viewModel.setDailyReminder(true) } else viewModel.setDailyReminder(false)
                },
            )
            if (uiState.dailyReminderEnabled) {
                TimeChangeRow(stringResource(R.string.settings_daily_reminder_time), uiState.reminderTime, TimePickerTarget.REMINDER, viewModel)
            }
            SettingsToggleRow(
                icon = Icons.Outlined.WaterDrop,
                title = stringResource(R.string.settings_period_reminder),
                subtitle = if (pregnant) {
                    stringResource(R.string.settings_paused_during_pregnancy)
                } else {
                    pluralStringResource(R.plurals.settings_period_reminder_days, uiState.periodReminderDays, uiState.periodReminderDays)
                },
                checked = uiState.periodReminderEnabled,
                onCheckedChange = { on ->
                    if (on) enableReminder { viewModel.setPeriodReminder(true) } else viewModel.setPeriodReminder(false)
                },
                badgeShape = MaterialShapes.Cookie9Sided,
                below = if (uiState.periodReminderEnabled) {
                    {
                        Text(stringResource(R.string.settings_period_reminder_when), style = MaterialTheme.typography.bodyMedium)
                        ChoicePills(
                            options = PERIOD_REMINDER_DAY_CHOICES,
                            selected = uiState.periodReminderDays,
                            label = { it.toString() },
                            onSelect = viewModel::setPeriodReminderDays,
                        )
                    }
                } else {
                    null
                },
            )
            if (uiState.periodReminderEnabled) {
                TimeChangeRow(stringResource(R.string.settings_period_reminder_time), uiState.periodReminderTime, TimePickerTarget.PERIOD, viewModel)
            }
            if (uiState.showsFertileDays) {
                SettingsToggleRow(
                    icon = Icons.Outlined.Spa,
                    title = stringResource(R.string.settings_fertile_reminder),
                    subtitle = stringResource(if (pregnant) R.string.settings_paused_during_pregnancy else R.string.settings_fertile_reminder_subtitle),
                    checked = uiState.fertileReminderEnabled,
                    onCheckedChange = { on ->
                        if (on) enableReminder { viewModel.setFertileReminder(true) } else viewModel.setFertileReminder(false)
                    },
                    badgeShape = MaterialShapes.Flower,
                )
            }
        }
        SettingsSection(title = null, tone = Tone.Tertiary) {
            TemperatureReminderRows(uiState, viewModel, enableReminder)
            SettingsToggleRow(
                icon = Icons.AutoMirrored.Outlined.DirectionsWalk,
                title = stringResource(R.string.settings_wellbeing),
                subtitle = stringResource(if (pregnant) R.string.settings_paused_during_pregnancy else R.string.settings_wellbeing_subtitle),
                checked = uiState.wellbeingCheckEnabled,
                onCheckedChange = { on ->
                    if (on) {
                        enableReminder {
                            viewModel.setWellbeingCheckEnabled(true) { missing -> healthPermissionLauncher.launch(missing) }
                        }
                    } else {
                        viewModel.setWellbeingCheckEnabled(false)
                    }
                },
                badgeShape = MaterialShapes.Clover4Leaf,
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
                TimeChangeRow(stringResource(R.string.settings_check_time), uiState.wellbeingCheckTime, TimePickerTarget.WELLBEING, viewModel)

            }
            // The goals are what this row lowers, so it means nothing without one.
            if (uiState.wellbeingCheckEnabled && listOf(uiState.stepGoalInput, uiState.calorieGoalInput).any { (it.toIntOrNull() ?: 0) > 0 }) {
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
                                    stringResource(R.string.settings_phase_percent, label, (multiplier * 100).roundToInt()),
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
        }
        SettingsSection(title = null, tone = Tone.Primary) {
            SettingsRow(
                icon = Icons.Outlined.Medication,
                title = stringResource(R.string.settings_birth_control_reminder),
                subtitle = when {
                    uiState.birthControlMethod == BirthControlMethod.NONE -> stringResource(R.string.settings_birth_control_reminder_none)
                    !uiState.birthControlReminderOn -> stringResource(R.string.settings_birth_control_reminder_off)
                    pregnant -> stringResource(R.string.settings_paused_during_pregnancy)
                    uiState.nextBirthControlReminder == null -> stringResource(R.string.settings_birth_control_reminder_no_date)
                    else -> stringResource(R.string.settings_birth_control_reminder_next, uiState.nextBirthControlReminder.format(dayAndTime))
                },
                badgeShape = MaterialShapes.Pill,
                onClick = onOpenTracking,
            )
        }
    }
}

private val dayAndTime: DateTimeFormatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)

private val pauses = listOf(
    R.string.settings_pause_3_days to Period.ofDays(3),
    R.string.settings_pause_week to Period.ofWeeks(1),
    R.string.settings_pause_2_weeks to Period.ofWeeks(2),
    R.string.settings_pause_month to Period.ofMonths(1),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PauseRow(until: LocalDate?, onPause: (Period?) -> Unit) {
    SettingsRow(
        icon = Icons.Outlined.NotificationsPaused,
        title = if (until == null) {
            stringResource(R.string.settings_pause_reminders)
        } else {
            stringResource(R.string.settings_reminders_paused_until, until.format(shortDay))
        },
        subtitle = stringResource(if (until == null) R.string.settings_pause_hint else R.string.settings_paused_hint),
        badgeShape = MaterialShapes.Cookie12Sided,
        below = {
            if (until == null) {
                ChoicePills(
                    options = pauses,
                    selected = null,
                    label = { stringResource(it.first) },
                    onSelect = { onPause(it.second) },
                )
            } else {
                Button(onClick = { onPause(null) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.settings_pause_end))
                }
            }
        },
    )
}

internal val shortDay: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d")
