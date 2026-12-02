package com.solene.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.solene.app.domain.model.TrackingGoal

private val TrackingGoal.hint: String
    get() = when (this) {
        TrackingGoal.CYCLE -> "Periods, predictions and symptoms."
        TrackingGoal.TRYING_TO_CONCEIVE -> "Highlights your fertile days and when to test."
        TrackingGoal.PERIMENOPAUSE -> "Follows irregular cycles and symptoms like hot flashes."
    }

/** "Tracking goal" row that opens a single-choice dialog. */
@Composable
internal fun TrackingGoalRow(goal: TrackingGoal, onSelect: (TrackingGoal) -> Unit) {
    var showDialog by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text("Tracking goal", style = MaterialTheme.typography.bodyLarge) },
        supportingContent = {
            Text(
                goal.label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingContent = {
            Icon(Icons.Outlined.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        },
        modifier = Modifier.clickable { showDialog = true },
    )
    if (!showDialog) return
    AlertDialog(
        onDismissRequest = { showDialog = false },
        confirmButton = {
            TextButton(onClick = { showDialog = false }) { Text("Cancel") }
        },
        title = { Text("Tracking goal") },
        text = {
            Column(modifier = Modifier.selectableGroup()) {
                TrackingGoal.entries.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = option == goal,
                                role = Role.RadioButton,
                                onClick = {
                                    onSelect(option)
                                    showDialog = false
                                },
                            )
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == goal, onClick = null)
                        Column(modifier = Modifier.padding(start = 12.dp)) {
                            Text(option.label, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                option.hint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
    )
}
