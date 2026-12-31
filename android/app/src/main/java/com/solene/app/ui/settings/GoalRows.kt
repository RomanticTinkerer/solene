package com.solene.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.domain.model.TrackingGoal
import com.solene.app.text.resText
import com.solene.app.ui.components.SoleneButtonSmall
import com.solene.app.ui.components.SoleneDatePickerDialog
import com.solene.app.ui.pregnancy.dueDateError
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * What Solene is used for. Pregnancy isn't one of the stored goals: its row starts pregnancy mode, and
 * while that's on it's the only one, because the stored goal does nothing until the pregnancy ends.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun GoalRows(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onStartPregnancy: () -> Unit,
    // Setup picks pregnancy as an answer and starts it at the end.
    pregnancyPicked: Boolean = false,
    onGoal: (TrackingGoal) -> Unit = viewModel::setTrackingGoal,
) {
    if (uiState.activePregnancy != null) {
        PregnancyRow(uiState, viewModel)
        return
    }
    TrackingGoal.entries.forEach { goal ->
        val (icon, hint) = when (goal) {
            TrackingGoal.CYCLE -> Icons.Outlined.WaterDrop to R.string.settings_goal_cycle_hint
            TrackingGoal.TRYING_TO_CONCEIVE -> Icons.Outlined.FavoriteBorder to R.string.settings_goal_ttc_hint
            TrackingGoal.PERIMENOPAUSE -> Icons.Outlined.Spa to R.string.settings_goal_peri_hint
        }
        SettingsChoiceRow(
            icon = icon,
            title = stringResource(goal.label),
            subtitle = stringResource(hint),
            selected = goal == uiState.trackingGoal && !pregnancyPicked,
            onClick = { onGoal(goal) },
        )
    }
    SettingsChoiceRow(
        icon = Icons.Outlined.ChildCare,
        title = stringResource(R.string.settings_im_pregnant),
        subtitle = stringResource(R.string.settings_pregnancy_setup),
        badgeShape = MaterialShapes.Heart,
        selected = pregnancyPicked,
        onClick = onStartPregnancy,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun PregnancyRow(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    // The row brings its own dialogs, so its buttons work in setup too.
    if (uiState.showDueDatePicker) {
        uiState.activePregnancyDueDate?.let { currentDue ->
            SoleneDatePickerDialog(
                initialDate = currentDue,
                confirmLabel = stringResource(R.string.settings_save),
                onDateSelected = { viewModel.updatePregnancyDueDate(it) },
                onDismiss = { viewModel.dismissDueDatePicker() },
                error = { dueDateError(it, uiState.today) },
            )
        }
    }

    if (uiState.showEndPregnancyDialog) {
        EndPregnancyDialog(
            today = uiState.today,
            startDate = PregnancyDates.parseDate(uiState.activePregnancy?.lastPeriodDate),
            onConfirm = { endedDate, hideAfterEnd, outcome -> viewModel.endPregnancy(endedDate, hideAfterEnd, outcome) },
            onNotPregnant = { viewModel.removePregnancy() },
            onDismiss = { viewModel.dismissEndPregnancyDialog() },
        )
    }

    val age = uiState.activePregnancyAgeText?.let { resText(it) }
    val due = uiState.activePregnancyDueDate?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    SettingsRow(
        icon = Icons.Outlined.ChildCare,
        title = stringResource(R.string.settings_im_pregnant),
        subtitle = when {
            due == null -> null
            age == null -> stringResource(R.string.settings_pregnancy_due_only, due)
            else -> stringResource(R.string.settings_pregnancy_due, age, due)
        },
        badgeShape = MaterialShapes.Heart,
        below = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SoleneButtonSmall(onClick = viewModel::openDueDatePicker) {
                    Text(stringResource(R.string.settings_update_due))
                }
                SoleneButtonSmall(onClick = viewModel::openEndPregnancyDialog) {
                    Text(stringResource(R.string.settings_pregnancy_ended_button))
                }
            }
        },
    )
}
