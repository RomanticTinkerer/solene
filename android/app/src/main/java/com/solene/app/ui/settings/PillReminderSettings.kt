package com.solene.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.solene.app.ui.components.SoleneDatePickerDialog
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val pillPacks = listOf("21 + 7" to (21 to 7), "24 + 4" to (24 to 4), "28, no break" to (28 to 0))

/** The "Pill reminder" switch plus its time, pack type and pack start rows. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PillReminderRows(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    enableReminder: (() -> Unit) -> Unit,
) {
    ListItem(
        headlineContent = { Text("Pill reminder", style = MaterialTheme.typography.bodyLarge) },
        supportingContent = {
            Text(
                uiState.pillStatus?.takeIf { uiState.pillReminderEnabled } ?: "A daily reminder on the active days of your pack",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingContent = {
            Icon(Icons.Outlined.Medication, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        },
        trailingContent = {
            Switch(
                checked = uiState.pillReminderEnabled,
                onCheckedChange = { checked ->
                    if (checked) enableReminder { viewModel.setPillReminder(true) } else viewModel.setPillReminder(false)
                },
                modifier = Modifier.semantics { contentDescription = "Pill reminder" },
            )
        },
    )
    if (!uiState.pillReminderEnabled) return

    val divider = @Composable {
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
    divider()
    val timeText = uiState.pillReminderTime.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
    ListItem(
        headlineContent = { Text("Pill time", style = MaterialTheme.typography.bodyLarge) },
        supportingContent = {
            Text(timeText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        leadingContent = {
            Icon(Icons.Outlined.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        },
        trailingContent = {
            TextButton(onClick = { viewModel.openTimePicker(TimePickerTarget.PILL) }) { Text("Change") }
        },
        modifier = Modifier.clickable { viewModel.openTimePicker(TimePickerTarget.PILL) },
    )

    divider()
    val current = uiState.pillActiveDays to uiState.pillBreakDays
    var custom by remember { mutableStateOf(pillPacks.none { it.second == current }) }
    ListItem(
        headlineContent = { Text("Pack type", style = MaterialTheme.typography.bodyLarge) },
        supportingContent = {
            Text(
                "${uiState.pillActiveDays} active days, ${uiState.pillBreakDays} break days",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingContent = { Icon(Icons.Outlined.Medication, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
    )
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(start = 56.dp, end = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        pillPacks.forEach { (label, pack) ->
            PackChip(label, selected = !custom && current == pack) {
                custom = false
                viewModel.setPillPack(pack.first, pack.second)
            }
        }
        PackChip("Custom", selected = custom) { custom = true }
    }
    if (custom) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 56.dp, end = 16.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DaysField("Active days", uiState.pillActiveDays, Modifier.weight(1f)) {
                viewModel.setPillPack(it, uiState.pillBreakDays)
            }
            DaysField("Break days", uiState.pillBreakDays, Modifier.weight(1f)) {
                viewModel.setPillPack(uiState.pillActiveDays, it)
            }
        }
    }

    divider()
    var showStartPicker by remember { mutableStateOf(false) }
    val start = uiState.pillPackStart ?: uiState.today
    ListItem(
        headlineContent = { Text("Pack start", style = MaterialTheme.typography.bodyLarge) },
        supportingContent = {
            Text(
                start.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingContent = { Icon(Icons.Outlined.Event, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        trailingContent = { TextButton(onClick = { showStartPicker = true }) { Text("Change") } },
        modifier = Modifier.clickable { showStartPicker = true },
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
    var text by remember { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            text = input.filter { it.isDigit() }.take(2)
            text.toIntOrNull()?.let(onValue)
        },
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        modifier = modifier,
    )
}
