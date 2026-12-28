@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.solene.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeviceThermostat
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Vaccines
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.solene.app.R
import androidx.graphics.shapes.RoundedPolygon
import com.solene.app.domain.model.BirthControlMethod
import com.solene.app.domain.model.REPLACEMENT_YEAR_RANGE
import com.solene.app.domain.model.SHOT_WEEK_RANGE
import com.solene.app.notifications.PATCH_ACTIVE_DAYS
import com.solene.app.notifications.PATCH_BREAK_DAYS
import com.solene.app.notifications.RING_ACTIVE_DAYS
import com.solene.app.notifications.RING_BREAK_DAYS
import com.solene.app.notifications.isPatchChangeDay
import com.solene.app.notifications.isPatchRemovalDay
import com.solene.app.notifications.isRingInsertionDay
import com.solene.app.notifications.isRingRemovalDay
import com.solene.app.notifications.nextShotDue
import com.solene.app.notifications.pillPackDay
import com.solene.app.notifications.replacementFromPlacement
import com.solene.app.text.resText
import com.solene.app.ui.components.SoleneDatePickerDialog
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Method picker, then only the reminder for the method that is selected. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BirthControlRows(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    enableReminder: (() -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val method = uiState.birthControlMethod
    RhythmCheckDialog(uiState, viewModel)
    SettingsRow(
        icon = Icons.Outlined.Medication,
        title = stringResource(R.string.settings_birth_control),
        modifier = modifier,
        subtitle = when {
            uiState.activePregnancy != null -> null
            method == null && uiState.hormonalBirthControl -> stringResource(R.string.settings_birth_control_pick)
            method == null -> stringResource(R.string.settings_birth_control_pick_only)
            method.hidesFertility() -> stringResource(R.string.settings_birth_control_hidden)
            else -> stringResource(R.string.settings_birth_control_on)
        },
        badgeShape = MaterialShapes.Pill,
        below = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BirthControlMethod.entries.forEach { choice ->
                    val selected = method == choice
                    FilterChip(
                        selected = selected,
                        onClick = { viewModel.setBirthControlMethod(choice) },
                        shape = RoundedCornerShape(percent = 50),
                        label = { Text(androidx.compose.ui.res.stringResource(choice.label()), maxLines = 1) },
                        leadingIcon = if (selected) {
                            { Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else {
                            null
                        },
                    )
                }
            }
        },
    )
    when (method) {
        null -> if (uiState.pillReminderEnabled) PillReminderRows(uiState, viewModel, enableReminder)
        BirthControlMethod.NONE -> Unit
        BirthControlMethod.PILL -> PillReminderRows(uiState, viewModel, enableReminder)
        BirthControlMethod.PATCH -> CycleReminder(
            title = stringResource(R.string.settings_patch_reminder),
            offText = stringResource(R.string.settings_patch_off),
            icon = Icons.Outlined.Healing,
            enabled = uiState.patchReminderEnabled,
            pregnant = uiState.activePregnancy != null,
            status = patchStatus(uiState.patchStart, uiState.today),
            time = uiState.patchReminderTime,
            timeTarget = TimePickerTarget.PATCH,
            start = uiState.patchStart,
            today = uiState.today,
            dateTitle = stringResource(R.string.settings_cycle_start),
            onEnabled = viewModel::setPatchReminder,
            onStart = viewModel::setPatchStart,
            enableReminder = enableReminder,
            viewModel = viewModel,
        )
        BirthControlMethod.RING -> CycleReminder(
            title = stringResource(R.string.settings_ring_reminder),
            offText = stringResource(R.string.settings_ring_off),
            icon = Icons.Outlined.RadioButtonUnchecked,
            enabled = uiState.ringReminderEnabled,
            pregnant = uiState.activePregnancy != null,
            status = ringStatus(uiState.ringStart, uiState.today),
            time = uiState.ringReminderTime,
            timeTarget = TimePickerTarget.RING,
            start = uiState.ringStart,
            today = uiState.today,
            dateTitle = stringResource(R.string.settings_cycle_start),
            onEnabled = viewModel::setRingReminder,
            onStart = viewModel::setRingStart,
            enableReminder = enableReminder,
            viewModel = viewModel,
        )
        BirthControlMethod.SHOT -> ShotReminder(uiState, viewModel, enableReminder)
        BirthControlMethod.IMPLANT -> DeviceReminder(
            years = BirthControlMethod.IMPLANT.defaultReplacementYears() ?: 3,
            enabled = uiState.implantReminderEnabled,
            time = uiState.implantReminderTime,
            timeTarget = TimePickerTarget.IMPLANT,
            replaceDate = uiState.implantReplaceDate,
            today = uiState.today,
            pregnant = uiState.activePregnancy != null,
            onEnabled = viewModel::setImplantReminder,
            onDate = viewModel::setImplantReplaceDate,
            enableReminder = enableReminder,
            viewModel = viewModel,
        )
        BirthControlMethod.HORMONAL_IUD, BirthControlMethod.COPPER_IUD -> DeviceReminder(
            years = method.defaultReplacementYears() ?: 5,
            enabled = uiState.iudReminderEnabled,
            time = uiState.iudReminderTime,
            timeTarget = TimePickerTarget.IUD,
            replaceDate = uiState.iudReplaceDate,
            today = uiState.today,
            pregnant = uiState.activePregnancy != null,
            onEnabled = viewModel::setIudReminder,
            onDate = viewModel::setIudReplaceDate,
            enableReminder = enableReminder,
            viewModel = viewModel,
        )
    }
}

@Composable
internal fun TemperatureReminderRows(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    enableReminder: (() -> Unit) -> Unit,
) {
    ReminderToggle(
        icon = Icons.Outlined.DeviceThermostat,
        title = stringResource(R.string.settings_temperature_reminder),
        subtitle = reminderSubtitle(
            pregnant = uiState.activePregnancy != null,
            enabled = uiState.temperatureReminderEnabled,
            status = null,
            offText = stringResource(R.string.settings_temperature_off),
        ),
        checked = uiState.temperatureReminderEnabled,
        shape = MaterialShapes.Pill,
        onChecked = viewModel::setTemperatureReminder,
        enableReminder = enableReminder,
    )
    if (!uiState.temperatureReminderEnabled) return
    TimeChangeRow(stringResource(R.string.settings_temperature_time), uiState.temperatureReminderTime, TimePickerTarget.TEMPERATURE, viewModel)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CycleReminder(
    title: String,
    offText: String,
    icon: ImageVector,
    enabled: Boolean,
    pregnant: Boolean,
    status: String,
    time: LocalTime,
    timeTarget: TimePickerTarget,
    start: LocalDate?,
    today: LocalDate,
    dateTitle: String,
    onEnabled: (Boolean) -> Unit,
    onStart: (LocalDate) -> Unit,
    enableReminder: (() -> Unit) -> Unit,
    viewModel: SettingsViewModel,
) {
    ReminderToggle(
        icon = icon,
        title = title,
        subtitle = reminderSubtitle(pregnant, enabled, status, offText),
        checked = enabled,
        shape = MaterialShapes.Pill,
        onChecked = onEnabled,
        enableReminder = enableReminder,
    )
    if (!enabled) return
    TimeChangeRow(stringResource(R.string.settings_reminder_time), time, timeTarget, viewModel)
    DateChangeRow(dateTitle, start, onStart, initial = today)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShotReminder(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    enableReminder: (() -> Unit) -> Unit,
) {
    val next = uiState.nextShot
    val status = shotStatus(uiState)
    ReminderToggle(
        icon = Icons.Outlined.Vaccines,
        title = stringResource(R.string.settings_shot_reminder),
        subtitle = reminderSubtitle(
            pregnant = uiState.activePregnancy != null,
            enabled = uiState.shotReminderEnabled,
            status = status,
            offText = stringResource(R.string.settings_shot_off),
        ),
        checked = uiState.shotReminderEnabled,
        shape = MaterialShapes.Pill,
        onChecked = viewModel::setShotReminder,
        enableReminder = enableReminder,
    )
    if (!uiState.shotReminderEnabled) return
    TimeChangeRow(stringResource(R.string.settings_reminder_time), uiState.shotReminderTime, TimePickerTarget.SHOT, viewModel)
    // The same next date as the line above, not the first one she typed.
    DateChangeRow(stringResource(R.string.settings_shot_next_date), next, viewModel::setShotAnchor, initial = uiState.today)
    SettingsRow(
        icon = Icons.Outlined.Vaccines,
        title = stringResource(R.string.settings_shot_weeks),
        subtitle = stringResource(R.string.settings_shot_weeks_hint),
        badgeShape = MaterialShapes.Clover4Leaf,
        below = { NumberField(stringResource(R.string.settings_weeks), uiState.shotIntervalWeeks, SHOT_WEEK_RANGE, onValue = viewModel::setShotWeeks) },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DeviceReminder(
    years: Int,
    enabled: Boolean,
    time: LocalTime,
    timeTarget: TimePickerTarget,
    replaceDate: LocalDate?,
    today: LocalDate,
    pregnant: Boolean,
    onEnabled: (Boolean) -> Unit,
    onDate: (LocalDate) -> Unit,
    enableReminder: (() -> Unit) -> Unit,
    viewModel: SettingsViewModel,
) {
    val status = when {
        replaceDate == null -> stringResource(R.string.settings_replace_unset)
        replaceDate.isBefore(today) -> stringResource(R.string.settings_replace_passed)
        replaceDate == today -> stringResource(R.string.settings_replace_today)
        else -> stringResource(R.string.settings_replace_on, replaceDate.format(mediumDate))
    }
    ReminderToggle(
        icon = Icons.Outlined.CalendarMonth,
        title = stringResource(R.string.settings_replace_reminder),
        subtitle = reminderSubtitle(pregnant, enabled, status, stringResource(R.string.settings_replace_off)),
        checked = enabled,
        shape = MaterialShapes.Pill,
        onChecked = onEnabled,
        enableReminder = enableReminder,
    )
    if (!enabled) return
    TimeChangeRow(stringResource(R.string.settings_reminder_time), time, timeTarget, viewModel)
    DateChangeRow(stringResource(R.string.settings_replace_date), replaceDate, onDate, initial = today)
    // Hormonal and copper IUD share this branch, so a new method needs a fresh years box.
    key(years) { PlacementRow(years, today, onDate) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlacementRow(defaultYears: Int, today: LocalDate, onDate: (LocalDate) -> Unit) {
    var placed by rememberSaveable(defaultYears) { mutableStateOf<String?>(null) }
    var years by rememberSaveable(defaultYears) { mutableStateOf(defaultYears) }
    var open by rememberSaveable { mutableStateOf(false) }
    fun apply(nextYears: Int, placedDate: LocalDate?) {
        if (placedDate != null) replacementFromPlacement(placedDate, nextYears)?.let(onDate)
    }
    SettingsRow(
        icon = Icons.Outlined.Event,
        title = stringResource(R.string.settings_set_from_placement),
        subtitle = stringResource(R.string.settings_set_from_placement_subtitle),
        badgeShape = MaterialShapes.Cookie4Sided,
        onClick = { open = true },
        trailing = { TextButton(onClick = { open = true }) { Text(stringResource(R.string.settings_placed)) } },
        below = {
            NumberField(stringResource(R.string.settings_years), years, REPLACEMENT_YEAR_RANGE) { next ->
                years = next
                apply(next, placed?.let { LocalDate.parse(it) })
            }
        },
    )
    if (open) {
        SoleneDatePickerDialog(
            initialDate = placed?.let { LocalDate.parse(it) } ?: today,
            onDateSelected = { date ->
                placed = date.toString()
                apply(years, date)
                open = false
            },
            onDismiss = { open = false },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReminderToggle(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    shape: RoundedPolygon,
    onChecked: (Boolean) -> Unit,
    enableReminder: (() -> Unit) -> Unit,
) {
    SettingsToggleRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        badgeShape = shape,
        checked = checked,
        onCheckedChange = { on -> if (on) enableReminder { onChecked(true) } else onChecked(false) },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TimeChangeRow(title: String, time: LocalTime, target: TimePickerTarget, viewModel: SettingsViewModel) {
    val text = time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
    SettingsRow(
        icon = Icons.Outlined.Schedule,
        title = title,
        subtitle = text,
        badgeShape = MaterialShapes.Cookie6Sided,
        onClick = { viewModel.openTimePicker(target) },
        trailing = { TextButton(onClick = { viewModel.openTimePicker(target) }) { Text(stringResource(R.string.settings_change)) } },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DateChangeRow(title: String, date: LocalDate?, onDate: (LocalDate) -> Unit, initial: LocalDate? = date) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsRow(
        icon = Icons.Outlined.Event,
        title = title,
        subtitle = date?.format(mediumDate) ?: stringResource(R.string.settings_date_not_set),
        badgeShape = MaterialShapes.Cookie4Sided,
        onClick = { open = true },
        trailing = { TextButton(onClick = { open = true }) { Text(stringResource(R.string.settings_change)) } },
    )
    if (open) {
        SoleneDatePickerDialog(
            initialDate = date ?: initial ?: LocalDate.now(),
            onDateSelected = {
                onDate(it)
                open = false
            },
            onDismiss = { open = false },
        )
    }
}

/**
 * A whole number in [range]. Saved when she's done with the box (Done, the box loses focus, or she leaves
 * the page), so deleting "13" down to "1" on the way to "10" never saves 1. Outside the range it says so.
 */
@Composable
internal fun NumberField(
    label: String,
    value: Int,
    range: IntRange,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onValue: (Int) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(value.toString()) }
    val number = text.toIntOrNull()?.takeIf { it in range }
    val save by rememberUpdatedState { if (number != null && number != value) onValue(number) }
    DisposableEffect(Unit) { onDispose { save() } }
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = text,
        onValueChange = { input -> text = input.filter { it.isDigit() }.take(2) },
        label = { Text(label) },
        isError = number == null,
        supportingText = if (number == null) {
            { Text(stringResource(R.string.settings_number_range, range.first, range.last)) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        singleLine = true,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.onFocusChanged { if (!it.isFocused) save() },
    )
}

@Composable
private fun reminderSubtitle(pregnant: Boolean, enabled: Boolean, status: String?, offText: String): String = when {
    pregnant -> stringResource(R.string.settings_paused_during_pregnancy)
    enabled && status != null -> status
    else -> offText
}

private val SettingsUiState.nextShot: LocalDate?
    get() = shotAnchor?.let { nextShotDue(it, shotIntervalWeeks, today) }

@Composable
private fun shotStatus(uiState: SettingsUiState): String? {
    val next = uiState.nextShot
    return when {
        uiState.shotAnchor == null -> stringResource(R.string.settings_start_missing)
        next == null -> null
        next == uiState.today -> stringResource(R.string.settings_shot_due_today, uiState.shotIntervalWeeks)
        else -> stringResource(R.string.settings_shot_next, next.format(mediumDate), uiState.shotIntervalWeeks)
    }
}

/**
 * "Is this still right?" when a pill, patch, ring or shot reminder comes back with a start a whole round
 * or more ago. "Change the date" sets the same date as the row below it.
 */
@Composable
private fun RhythmCheckDialog(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    val method = uiState.rhythmCheck ?: return
    var picking by rememberSaveable { mutableStateOf(false) }
    val start: LocalDate?
    val status: String?
    val onDate: (LocalDate) -> Unit
    when (method) {
        BirthControlMethod.PATCH -> {
            start = uiState.patchStart; onDate = viewModel::setPatchStart
            status = patchStatus(start, uiState.today)
        }
        BirthControlMethod.RING -> {
            start = uiState.ringStart; onDate = viewModel::setRingStart
            status = ringStatus(start, uiState.today)
        }
        BirthControlMethod.SHOT -> {
            start = uiState.shotAnchor; onDate = viewModel::setShotAnchor
            status = shotStatus(uiState)
        }
        else -> {
            start = uiState.pillPackStart; onDate = viewModel::setPillPackStart
            status = uiState.pillStatus?.let { resText(it) }
        }
    }
    if (start == null || status == null) return
    if (picking) {
        SoleneDatePickerDialog(
            // The old date can be years back, and the new one is most likely this week.
            initialDate = uiState.today,
            onDateSelected = {
                onDate(it)
                picking = false
                viewModel.dismissRhythmCheck()
            },
            onDismiss = { picking = false },
        )
        return
    }
    AlertDialog(
        onDismissRequest = viewModel::dismissRhythmCheck,
        icon = { Icon(Icons.Outlined.Event, contentDescription = null) },
        title = { Text(stringResource(R.string.settings_rhythm_check_title)) },
        text = { Text(stringResource(R.string.settings_rhythm_check_body, start.format(mediumDate), status)) },
        confirmButton = { TextButton(onClick = viewModel::keepRhythm) { Text(stringResource(R.string.settings_rhythm_yes)) } },
        dismissButton = { TextButton(onClick = { picking = true }) { Text(stringResource(R.string.settings_rhythm_change)) } },
    )
}

@Composable
private fun patchStatus(start: LocalDate?, today: LocalDate): String {
    val day = start?.let { pillPackDay(it, PATCH_ACTIVE_DAYS, PATCH_BREAK_DAYS, today) }
    return when {
        start == null -> stringResource(R.string.settings_start_missing)
        day == null -> stringResource(R.string.settings_patch_starts_later)
        isPatchChangeDay(day) -> stringResource(R.string.settings_patch_change, (day.number - 1) / 7 + 1)
        isPatchRemovalDay(day) -> stringResource(R.string.settings_patch_off_today)
        day.isActive -> stringResource(R.string.settings_patch_week, (day.number - 1) / 7 + 1)
        else -> stringResource(R.string.settings_patch_free, day.breakNumber, day.breakDays)
    }
}

@Composable
private fun ringStatus(start: LocalDate?, today: LocalDate): String {
    val day = start?.let { pillPackDay(it, RING_ACTIVE_DAYS, RING_BREAK_DAYS, today) }
    return when {
        start == null -> stringResource(R.string.settings_start_missing)
        day == null -> stringResource(R.string.settings_ring_starts_later)
        isRingInsertionDay(day) -> stringResource(R.string.settings_ring_in_today)
        isRingRemovalDay(day) -> stringResource(R.string.settings_ring_out_today)
        day.isActive -> stringResource(R.string.settings_ring_in, day.number, day.activeDays)
        else -> stringResource(R.string.settings_ring_free, day.breakNumber, day.breakDays)
    }
}

private val mediumDate: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
