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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import com.solene.app.domain.model.BirthControlMethod
import com.solene.app.domain.model.REPLACEMENT_YEAR_RANGE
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
) {
    val method = uiState.birthControlMethod
    SettingsRow(
        icon = Icons.Outlined.Medication,
        title = "Birth control",
        subtitle = when {
            method == null -> "Fertility estimates stay hidden. Pick the method you use."
            method.hidesFertility() -> "Fertility estimates are hidden. Period predictions stay."
            else -> "Fertility estimates stay on."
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
                        label = { Text(choice.label(), maxLines = 1) },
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
            title = "Patch reminder",
            offText = "On change days, the day it comes off, and when the free week ends",
            contentDescription = "Patch reminder",
            icon = Icons.Outlined.Healing,
            enabled = uiState.patchReminderEnabled,
            pregnant = uiState.activePregnancy != null,
            status = patchStatus(uiState.patchStart, uiState.today),
            time = uiState.patchReminderTime,
            timeTarget = TimePickerTarget.PATCH,
            start = uiState.patchStart,
            today = uiState.today,
            dateTitle = "Cycle start",
            onEnabled = viewModel::setPatchReminder,
            onStart = viewModel::setPatchStart,
            enableReminder = enableReminder,
            viewModel = viewModel,
        )
        BirthControlMethod.RING -> CycleReminder(
            title = "Ring reminder",
            offText = "On the day it comes out, and the day it goes back in",
            contentDescription = "Ring reminder",
            icon = Icons.Outlined.RadioButtonUnchecked,
            enabled = uiState.ringReminderEnabled,
            pregnant = uiState.activePregnancy != null,
            status = ringStatus(uiState.ringStart, uiState.today),
            time = uiState.ringReminderTime,
            timeTarget = TimePickerTarget.RING,
            start = uiState.ringStart,
            today = uiState.today,
            dateTitle = "Cycle start",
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
        title = "Temperature reminder",
        subtitle = reminderSubtitle(
            pregnant = uiState.activePregnancy != null,
            enabled = uiState.temperatureReminderEnabled,
            status = null,
            offText = "Each morning, before you get up. Skipped once you've logged it.",
        ),
        checked = uiState.temperatureReminderEnabled,
        contentDescription = "Temperature reminder",
        shape = MaterialShapes.Pill,
        onChecked = viewModel::setTemperatureReminder,
        enableReminder = enableReminder,
    )
    if (!uiState.temperatureReminderEnabled) return
    TimeChangeRow("Temperature time", uiState.temperatureReminderTime, TimePickerTarget.TEMPERATURE, viewModel)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CycleReminder(
    title: String,
    offText: String,
    contentDescription: String,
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
        contentDescription = contentDescription,
        shape = MaterialShapes.Pill,
        onChecked = onEnabled,
        enableReminder = enableReminder,
    )
    if (!enabled) return
    TimeChangeRow("Reminder time", time, timeTarget, viewModel)
    DateChangeRow(dateTitle, start ?: today, onStart)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShotReminder(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    enableReminder: (() -> Unit) -> Unit,
) {
    val next = uiState.shotAnchor?.let { nextShotDue(it, uiState.shotIntervalWeeks, uiState.today) }
    val status = when {
        next == null -> null
        next == uiState.today -> "Due today, then every ${uiState.shotIntervalWeeks} weeks"
        else -> "Next one ${next.format(mediumDate)}, every ${uiState.shotIntervalWeeks} weeks"
    }
    ReminderToggle(
        icon = Icons.Outlined.Vaccines,
        title = "Shot reminder",
        subtitle = reminderSubtitle(
            pregnant = uiState.activePregnancy != null,
            enabled = uiState.shotReminderEnabled,
            status = status,
            offText = "3 days before it's due, and on the day",
        ),
        checked = uiState.shotReminderEnabled,
        contentDescription = "Shot reminder",
        shape = MaterialShapes.Pill,
        onChecked = viewModel::setShotReminder,
        enableReminder = enableReminder,
    )
    if (!uiState.shotReminderEnabled) return
    TimeChangeRow("Reminder time", uiState.shotReminderTime, TimePickerTarget.SHOT, viewModel)
    DateChangeRow("Next due date", uiState.shotAnchor ?: uiState.today, viewModel::setShotAnchor)
    SettingsRow(
        icon = Icons.Outlined.Vaccines,
        title = "Weeks between shots",
        subtitle = "13 is the usual gap. You can change it.",
        badgeShape = MaterialShapes.Clover4Leaf,
        below = { CountField("Weeks", uiState.shotIntervalWeeks, viewModel::setShotWeeks) },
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
        replaceDate == null -> "Set a replacement date"
        replaceDate.isBefore(today) -> "That date has passed. Set the next one."
        replaceDate == today -> "Replacement is today"
        else -> "Replacement on ${replaceDate.format(mediumDate)}"
    }
    ReminderToggle(
        icon = Icons.Outlined.CalendarMonth,
        title = "Replacement reminder",
        subtitle = reminderSubtitle(pregnant, enabled, status, "30 days before the date, and on the day"),
        checked = enabled,
        contentDescription = "Replacement reminder",
        shape = MaterialShapes.Pill,
        onChecked = onEnabled,
        enableReminder = enableReminder,
    )
    if (!enabled) return
    TimeChangeRow("Reminder time", time, timeTarget, viewModel)
    DateChangeRow("Replacement date", replaceDate ?: today, onDate)
    PlacementRow(years, today, onDate)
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
        title = "Set from placement",
        subtitle = "The replacement date becomes the day it was placed, plus the years",
        badgeShape = MaterialShapes.Cookie4Sided,
        onClick = { open = true },
        trailing = { TextButton(onClick = { open = true }) { Text("Placed") } },
        below = {
            CountField("Years", years) { next ->
                if (next in REPLACEMENT_YEAR_RANGE) {
                    years = next
                    apply(next, placed?.let { LocalDate.parse(it) })
                }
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
    contentDescription: String,
    shape: RoundedPolygon,
    onChecked: (Boolean) -> Unit,
    enableReminder: (() -> Unit) -> Unit,
) {
    SettingsRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        badgeShape = shape,
        trailing = {
            SettingsSwitch(
                checked = checked,
                onCheckedChange = { on ->
                    if (on) enableReminder { onChecked(true) } else onChecked(false)
                },
                modifier = Modifier.semantics { this.contentDescription = contentDescription },
            )
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TimeChangeRow(title: String, time: LocalTime, target: TimePickerTarget, viewModel: SettingsViewModel) {
    val text = time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
    SettingsRow(
        icon = Icons.Outlined.Schedule,
        title = title,
        subtitle = text,
        badgeShape = MaterialShapes.Cookie6Sided,
        onClick = { viewModel.openTimePicker(target) },
        trailing = { TextButton(onClick = { viewModel.openTimePicker(target) }) { Text("Change") } },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DateChangeRow(title: String, date: LocalDate, onDate: (LocalDate) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsRow(
        icon = Icons.Outlined.Event,
        title = title,
        subtitle = date.format(mediumDate),
        badgeShape = MaterialShapes.Cookie4Sided,
        onClick = { open = true },
        trailing = { TextButton(onClick = { open = true }) { Text("Change") } },
    )
    if (open) {
        SoleneDatePickerDialog(
            initialDate = date,
            onDateSelected = {
                onDate(it)
                open = false
            },
            onDismiss = { open = false },
        )
    }
}

@Composable
private fun CountField(label: String, value: Int, onValue: (Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            text = input.filter { it.isDigit() }.take(2)
            text.toIntOrNull()?.let(onValue)
        },
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun reminderSubtitle(pregnant: Boolean, enabled: Boolean, status: String?, offText: String): String = when {
    pregnant -> "Paused during pregnancy"
    enabled && status != null -> status
    else -> offText
}

private fun patchStatus(start: LocalDate?, today: LocalDate): String {
    val day = start?.let { pillPackDay(it, PATCH_ACTIVE_DAYS, PATCH_BREAK_DAYS, today) }
    return when {
        day == null -> "Your patch cycle starts later"
        isPatchChangeDay(day) -> "New patch today, week ${(day.number - 1) / 7 + 1} of 3"
        isPatchRemovalDay(day) -> "Take your patch off today"
        day.isActive -> "Week ${(day.number - 1) / 7 + 1} of 3"
        else -> "Patch-free day ${day.breakNumber} of ${day.breakDays}"
    }
}

private fun ringStatus(start: LocalDate?, today: LocalDate): String {
    val day = start?.let { pillPackDay(it, RING_ACTIVE_DAYS, RING_BREAK_DAYS, today) }
    return when {
        day == null -> "Your ring cycle starts later"
        isRingInsertionDay(day) -> "Put your ring in today"
        isRingRemovalDay(day) -> "Take your ring out today"
        day.isActive -> "Ring in, day ${day.number} of ${day.activeDays}"
        else -> "Ring-free day ${day.breakNumber} of ${day.breakDays}"
    }
}

private val mediumDate: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
