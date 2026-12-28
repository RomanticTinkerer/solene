package com.solene.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.text.monthDay
import com.solene.app.ui.components.SoleneDatePickerDialog
import com.solene.app.ui.log.labelRes
import java.time.LocalDate

/**
 * Asks for the first day of a period and how heavy it was, for "My period started" and "My period is back".
 * [loggedFlow] is what the days in [allowed] already have, so saving doesn't change it by accident.
 */
@Composable
internal fun PeriodStartDialog(
    today: LocalDate,
    allowed: ClosedRange<LocalDate>,
    suggestion: LocalDate,
    loggedFlow: Map<LocalDate, BleedingIntensity>,
    onSave: (LocalDate, BleedingIntensity) -> Unit,
    onDismiss: () -> Unit,
) {
    var dateIso by rememberSaveable { mutableStateOf(suggestion.toString()) }
    var pickedFlow by rememberSaveable { mutableStateOf<BleedingIntensity?>(null) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    val date = LocalDate.parse(dateIso)
    val yesterday = today.minusDays(1)
    val flow = pickedFlow ?: loggedFlow[date] ?: BleedingIntensity.MEDIUM

    if (showDatePicker) {
        SoleneDatePickerDialog(
            initialDate = date,
            title = stringResource(R.string.home_period_first_day),
            allowed = allowed,
            onDateSelected = {
                dateIso = it.toString()
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.home_period_when)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val otherDay = date != today && date != yesterday
                PillRow {
                    Pill(stringResource(R.string.home_period_today), date == today) { dateIso = today.toString() }
                    if (yesterday in allowed) {
                        Pill(stringResource(R.string.home_period_yesterday), date == yesterday) { dateIso = yesterday.toString() }
                    }
                    if (allowed.start.isBefore(yesterday)) {
                        Pill(if (otherDay) date.monthDay() else stringResource(R.string.home_period_other_day), otherDay) {
                            showDatePicker = true
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.home_period_how_heavy),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                PillRow {
                    listOf(BleedingIntensity.SPOTTING, BleedingIntensity.LIGHT, BleedingIntensity.MEDIUM, BleedingIntensity.HEAVY).forEach { option ->
                        Pill(stringResource(option.labelRes()), option == flow) { pickedFlow = option }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(date, flow) }) { Text(stringResource(R.string.home_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.components_cancel)) }
        },
    )
}

/** Pills wrap onto a second line at big font sizes instead of cutting a label. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PillRow(content: @Composable () -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Pill(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(percent = 50)
    ToggleButton(
        checked = selected,
        onCheckedChange = { onClick() },
        shapes = ToggleButtonDefaults.shapes(shape, shape, shape),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = Modifier.heightIn(min = 48.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
    }
}
