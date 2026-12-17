package com.solene.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.Schedule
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.text.resText
import com.solene.app.ui.components.SoleneDatePickerDialog
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val pillPacks = listOf(
    R.string.settings_pack_21 to (21 to 7),
    R.string.settings_pack_24 to (24 to 4),
    R.string.settings_pack_28 to (28 to 0),
)

/** The "Pill reminder" switch plus its time, pack type and pack start rows. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PillReminderRows(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    enableReminder: (() -> Unit) -> Unit,
) {
    SettingsRow(
        icon = Icons.Outlined.Medication,
        title = stringResource(R.string.settings_pill_reminder),
        subtitle = when {
            uiState.activePregnancy != null -> stringResource(R.string.settings_paused_during_pregnancy)
            uiState.pillReminderEnabled && uiState.pillStatus != null -> resText(uiState.pillStatus!!)
            else -> stringResource(R.string.settings_pill_off)
        },
        badgeShape = MaterialShapes.Pill,
        trailing = {
            val describedBy = stringResource(R.string.settings_pill_reminder)
            SettingsSwitch(
                checked = uiState.pillReminderEnabled,
                onCheckedChange = { checked ->
                    if (checked) enableReminder { viewModel.setPillReminder(true) } else viewModel.setPillReminder(false)
                },
                modifier = Modifier.semantics { contentDescription = describedBy },
            )
        },
    )
    if (!uiState.pillReminderEnabled) return

    val timeText = uiState.pillReminderTime.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
    SettingsRow(
        icon = Icons.Outlined.Schedule,
        title = stringResource(R.string.settings_pill_time),
        subtitle = timeText,
        badgeShape = MaterialShapes.Cookie6Sided,
        onClick = { viewModel.openTimePicker(TimePickerTarget.PILL) },
        trailing = {
            TextButton(onClick = { viewModel.openTimePicker(TimePickerTarget.PILL) }) { Text(stringResource(R.string.settings_change)) }
        },
    )

    val current = uiState.pillActiveDays to uiState.pillBreakDays
    var custom by rememberSaveable { mutableStateOf(pillPacks.none { it.second == current }) }
    SettingsRow(
        icon = Icons.Outlined.Medication,
        title = stringResource(R.string.settings_pack_type),
        subtitle = stringResource(R.string.settings_pack_summary, uiState.pillActiveDays, uiState.pillBreakDays),
        badgeShape = MaterialShapes.Clover4Leaf,
        below = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pillPacks.forEach { (label, pack) ->
                    PackChip(stringResource(label), selected = !custom && current == pack) {
                        custom = false
                        viewModel.setPillPack(pack.first, pack.second)
                    }
                }
                PackChip(stringResource(R.string.settings_pack_custom), selected = custom) { custom = true }
            }
            if (custom) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DaysField(stringResource(R.string.settings_active_days), uiState.pillActiveDays, Modifier.weight(1f)) {
                        viewModel.setPillPack(it, uiState.pillBreakDays)
                    }
                    DaysField(stringResource(R.string.settings_break_days), uiState.pillBreakDays, Modifier.weight(1f)) {
                        viewModel.setPillPack(uiState.pillActiveDays, it)
                    }
                }
            }
        },
    )

    var showStartPicker by rememberSaveable { mutableStateOf(false) }
    val start = uiState.pillPackStart ?: uiState.today
    SettingsRow(
        icon = Icons.Outlined.Event,
        title = stringResource(R.string.settings_pack_start),
        subtitle = start.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
        badgeShape = MaterialShapes.Cookie4Sided,
        onClick = { showStartPicker = true },
        trailing = { TextButton(onClick = { showStartPicker = true }) { Text(stringResource(R.string.settings_change)) } },
    )
    if (showStartPicker) {
        SoleneDatePickerDialog(
            initialDate = start,
            onDateSelected = {
                viewModel.setPillPackStart(it)
                showStartPicker = false
            },
            onDismiss = { showStartPicker = false },
        )
    }
}

@Composable
private fun PackChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(percent = 50),
        label = { Text(label) },
        leadingIcon = if (selected) {
            { Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
        } else {
            null
        },
    )
}

/** Keeps the typed text locally so the field can be empty while editing; saves only valid numbers. */
@Composable
private fun DaysField(label: String, value: Int, modifier: Modifier, onValue: (Int) -> Unit) {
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
        modifier = modifier,
    )
}
