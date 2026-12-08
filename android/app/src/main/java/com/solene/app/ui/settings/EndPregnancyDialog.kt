package com.solene.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.solene.app.data.pregnancy.Postpartum
import com.solene.app.ui.components.SoleneDatePickerDialog
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Choices in the end-pregnancy dialog. "Prefer not to say" stores no outcome, same as no choice. */
val pregnancyOutcomeChoices = listOf(
    "Baby was born" to Postpartum.BIRTH,
    "Pregnancy loss" to Postpartum.LOSS,
    "Prefer not to say" to null,
)

@Composable
fun PregnancyOutcomePicker(selected: String?, onSelect: (String) -> Unit) {
    Column(Modifier.selectableGroup()) {
        Text(
            text = "How did the pregnancy end? (optional)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        pregnancyOutcomeChoices.forEach { (label, _) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(selected = label == selected, role = Role.RadioButton, onClick = { onSelect(label) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = label == selected, onClick = null)
                Text(text = label, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/**
 * Ends the active pregnancy: end date (today by default, never in the future or before the
 * start), an optional outcome and whether to hide it afterwards. Used by Settings and Home.
 */
@Composable
fun EndPregnancyDialog(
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
        title = { Text("End pregnancy mode") },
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
