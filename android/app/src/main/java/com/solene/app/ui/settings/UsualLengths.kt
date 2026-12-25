package com.solene.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.data.datastore.UserProfile
import com.solene.app.domain.model.CycleStats

/** The lengths she typed in, next to what her logs say. Null where there's nothing yet. */
data class UsualLengths(
    val cycle: Int? = null,
    val period: Int? = null,
    val loggedCycle: Double? = null,
    val loggedPeriod: Double? = null,
)

private val CYCLE_RANGE = 18..99
private val PERIOD_RANGE = 1..10

/** Cycles typed in during setup don't count as logged. */
internal fun usualLengths(profile: UserProfile, stats: CycleStats?): UsualLengths = UsualLengths(
    cycle = profile.averageCycleLength.takeIf { it > 0 },
    period = profile.averagePeriodLength.takeIf { it > 0 },
    loggedCycle = stats?.cycles?.filterNot { it.enteredAtSetup }?.takeIf { it.isNotEmpty() }?.map { it.length }?.average(),
    loggedPeriod = stats?.averagePeriodLength,
)

/** "Cycle 29 days, period 5 days", and her average on a second line once there is one. */
@Composable
internal fun UsualLengths.summary(): String {
    val typed = if (cycle == null || period == null) {
        stringResource(R.string.settings_lengths_unset)
    } else {
        stringResource(R.string.settings_lengths_typed, days(cycle), days(period))
    }
    val logged = when {
        loggedCycle == null -> return typed
        loggedPeriod == null -> stringResource(R.string.settings_lengths_logged_cycle, loggedCycle)
        else -> stringResource(R.string.settings_lengths_logged, loggedCycle, loggedPeriod)
    }
    return "$typed\n$logged"
}

/** Edits both lengths. You and Settings open the same one. */
@Composable
internal fun UsualLengthsDialog(lengths: UsualLengths, onSave: (cycle: Int, period: Int) -> Unit, onDismiss: () -> Unit) {
    var cycleText by rememberSaveable { mutableStateOf(lengths.cycle?.toString().orEmpty()) }
    var periodText by rememberSaveable { mutableStateOf(lengths.period?.toString().orEmpty()) }
    val cycle = cycleText.toIntOrNull()?.takeIf { it in CYCLE_RANGE }
    val period = periodText.toIntOrNull()?.takeIf { it in PERIOD_RANGE }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_lengths)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.settings_lengths_rule))
                LengthField(stringResource(R.string.settings_length_cycle), cycleText, CYCLE_RANGE, cycle == null, lengths.loggedCycle) { cycleText = it }
                LengthField(stringResource(R.string.settings_length_period), periodText, PERIOD_RANGE, period == null, lengths.loggedPeriod) { periodText = it }
            }
        },
        confirmButton = {
            TextButton(
                enabled = cycle != null && period != null,
                onClick = { if (cycle != null && period != null) onSave(cycle, period) },
            ) { Text(stringResource(R.string.settings_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) } },
    )
}

private val OVULATION_DAY_RANGE = 8..40
private val LUTEAL_RANGE = 8..20

/** When she usually ovulates, in her own words. Both can stay empty. */
@Composable
internal fun TypicalTimingDialog(ovulationDay: Int?, lutealLength: Int?, onSave: (Int?, Int?) -> Unit, onDismiss: () -> Unit) {
    var dayText by rememberSaveable { mutableStateOf(ovulationDay?.toString().orEmpty()) }
    var lutealText by rememberSaveable { mutableStateOf(lutealLength?.toString().orEmpty()) }
    val day = dayText.toIntOrNull()?.takeIf { it in OVULATION_DAY_RANGE }
    val luteal = lutealText.toIntOrNull()?.takeIf { it in LUTEAL_RANGE }
    val dayOk = dayText.isEmpty() || day != null
    val lutealOk = lutealText.isEmpty() || luteal != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_timing)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.settings_timing_rule))
                LengthField(stringResource(R.string.settings_timing_day_field), dayText, OVULATION_DAY_RANGE, !dayOk, null) { dayText = it }
                LengthField(stringResource(R.string.settings_timing_luteal_field), lutealText, LUTEAL_RANGE, !lutealOk, null) { lutealText = it }
            }
        },
        confirmButton = {
            TextButton(enabled = dayOk && lutealOk, onClick = { onSave(day, luteal) }) { Text(stringResource(R.string.settings_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) } },
    )
}

@Composable
private fun LengthField(label: String, text: String, range: IntRange, wrong: Boolean, logged: Double?, onChange: (String) -> Unit) {
    val showError = wrong && text.isNotEmpty()
    OutlinedTextField(
        value = text,
        onValueChange = { input -> onChange(input.filter { it.isDigit() }.take(2)) },
        label = { Text(label) },
        isError = showError,
        supportingText = {
            Text(
                if (logged == null || wrong) {
                    stringResource(R.string.settings_length_range, range.first, range.last)
                } else {
                    stringResource(R.string.settings_length_logged, logged)
                },
            )
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun days(count: Int): String = pluralStringResource(R.plurals.settings_day_count, count, count)
