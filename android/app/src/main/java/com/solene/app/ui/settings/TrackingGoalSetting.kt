package com.solene.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.domain.model.TrackingGoal

@Composable
private fun TrackingGoal.hint(): String = when (this) {
    TrackingGoal.CYCLE -> stringResource(R.string.settings_goal_cycle_hint)
    TrackingGoal.TRYING_TO_CONCEIVE -> stringResource(R.string.settings_goal_ttc_hint)
    TrackingGoal.PERIMENOPAUSE -> stringResource(R.string.settings_goal_peri_hint)
}

/** "Tracking goal" row that opens a single-choice dialog. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TrackingGoalRow(goal: TrackingGoal, onSelect: (TrackingGoal) -> Unit) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    SettingsRow(
        icon = Icons.Outlined.Flag,
        title = stringResource(R.string.settings_tracking_goal),
        subtitle = stringResource(goal.label),
        badgeShape = MaterialShapes.Clover4Leaf,
        onClick = { showDialog = true },
    )
    if (!showDialog) return
    AlertDialog(
        onDismissRequest = { showDialog = false },
        confirmButton = {
            TextButton(onClick = { showDialog = false }) { Text(stringResource(R.string.settings_cancel)) }
        },
        title = { Text(stringResource(R.string.settings_tracking_goal)) },
        text = {
            Column(modifier = Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                TrackingGoal.entries.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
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
                            Text(androidx.compose.ui.res.stringResource(option.label), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                option.hint(),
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
