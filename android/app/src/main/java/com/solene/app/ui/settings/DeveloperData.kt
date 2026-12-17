package com.solene.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.annotation.StringRes
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.MucusQuality
import com.solene.app.ui.components.SoleneDatePickerDialog
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

/** Same bounds onboarding uses for a prior cycle length. */
internal val DEV_CYCLE_LENGTH_RANGE = 18..60

/** Whole numbers split by commas or spaces. Null when any of them is not a length in range. */
internal fun parseCycleLengths(text: String): List<Int>? {
    val numbers = text.split(",", " ", ";", "\n").filter { it.isNotBlank() }.map { it.trim().toIntOrNull() }
    return numbers.takeIf { all -> all.all { it != null && it in DEV_CYCLE_LENGTH_RANGE } }?.filterNotNull()
}

/** Why the onboarding history can't be saved, or null when it can. */
@StringRes
internal fun cycleHistoryError(lastPeriod: LocalDate, lengthsText: String, today: LocalDate): Int? = when {
    lastPeriod.isAfter(today) -> R.string.settings_dev_period_future
    parseCycleLengths(lengthsText) == null -> R.string.settings_dev_cycle_lengths
    else -> null
}

/**
 * Made-up cycles for trying the app: completed cycles of [LENGTHS] (oldest first),
 * then a current cycle that is on day [CURRENT_CYCLE_DAY] today. Every day carries
 * the [TAG] tag so demo days are always visible as demo, in the app and in exports.
 */
internal object DemoCycles {
    val LENGTHS = listOf(29, 27, 30, 28, 31, 28)
    const val CURRENT_CYCLE_DAY = 9
    const val TAG = "Demo"
    private val PERIOD = listOf(
        BleedingIntensity.MEDIUM,
        BleedingIntensity.HEAVY,
        BleedingIntensity.MEDIUM,
        BleedingIntensity.LIGHT,
        BleedingIntensity.SPOTTING,
    )
    private const val LUTEAL_DAYS = 14

    fun currentStart(today: LocalDate): LocalDate = today.minusDays(CURRENT_CYCLE_DAY - 1L)

    fun days(today: LocalDate): List<CycleDay> {
        val current = currentStart(today)
        var start = current.minusDays(LENGTHS.sum().toLong())
        val cycles = LENGTHS.map { length -> (start to length).also { start = start.plusDays(length.toLong()) } } +
            (current to LENGTHS.last())
        return cycles.flatMap { (cycleStart, length) ->
            (0 until length).map { cycleStart.plusDays(it.toLong()) }
                .filter { !it.isAfter(today) }
                .mapIndexed { index, date -> demoDay(date, index, length - LUTEAL_DAYS) }
        }
    }

    /** One day of a textbook cycle: a 5-day period, mucus building to ovulation, then a temperature rise. */
    private fun demoDay(date: LocalDate, index: Int, ovulationIndex: Int): CycleDay {
        val wobble = ((index * 7) % 5 - 2) * 0.03
        val base = if (index > ovulationIndex) 36.75 else 36.4
        return CycleDay(
            date = date,
            bleeding = PERIOD.getOrNull(index),
            temperature = ((base + wobble) * 100).roundToInt() / 100.0,
            mucus = when {
                index < PERIOD.size -> null
                index in ovulationIndex - 1..ovulationIndex -> MucusQuality.EGG_WHITE
                index in ovulationIndex - 4 until ovulationIndex - 1 -> MucusQuality.CREAMY
                index < ovulationIndex -> MucusQuality.STICKY
                else -> MucusQuality.DRY
            },
            tags = listOf(TAG),
        )
    }
}

internal enum class DevDataAction { DEMO, RESET_ONBOARDING, WIPE }

/** Exactly what each action deletes, so the confirm dialog never undersells it. */
@StringRes
internal fun devDataWarning(action: DevDataAction): Int = when (action) {
    DevDataAction.DEMO -> R.string.settings_dev_demo_warning
    DevDataAction.RESET_ONBOARDING -> R.string.settings_dev_reset_warning
    DevDataAction.WIPE -> R.string.settings_dev_wipe_warning
}

@Composable
private fun devDataWarningText(action: DevDataAction, loggedDays: Int): String {
    val days = pluralStringResource(R.plurals.settings_logged_days, loggedDays, loggedDays)
    return when (action) {
        DevDataAction.DEMO -> stringResource(
            R.string.settings_dev_demo_warning,
            days,
            DemoCycles.LENGTHS.size + 1,
            DemoCycles.TAG,
        )
        DevDataAction.RESET_ONBOARDING -> stringResource(R.string.settings_dev_reset_warning, days)
        DevDataAction.WIPE -> stringResource(R.string.settings_dev_wipe_warning, days)
    }
}

/** Confirm step for a developer action that deletes data, with export offered first. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DevDataConfirmDialog(
    action: DevDataAction,
    loggedDays: Int,
    onConfirm: () -> Unit,
    onExportFirst: () -> Unit,
    onDismiss: () -> Unit,
) {
    val (title, confirm) = when (action) {
        DevDataAction.DEMO -> stringResource(R.string.settings_dev_demo_title) to stringResource(R.string.settings_dev_demo_confirm)
        DevDataAction.RESET_ONBOARDING -> stringResource(R.string.settings_dev_reset_title) to stringResource(R.string.settings_dev_reset_confirm)
        DevDataAction.WIPE -> stringResource(R.string.settings_dev_wipe_title) to stringResource(R.string.settings_dev_wipe_confirm)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null) },
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(devDataWarningText(action, loggedDays))
                Text(stringResource(R.string.settings_dev_export_first_body))
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(confirm) }
        },
        dismissButton = {
            FlowRow {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
                TextButton(onClick = onExportFirst) { Text(stringResource(R.string.settings_dev_export_first)) }
            }
        },
    )
}

/** Edits the last period date and prior cycle lengths that onboarding saved. */
@Composable
internal fun EditCycleHistoryDialog(
    lastPeriod: LocalDate?,
    priorLengths: List<Int>,
    today: LocalDate,
    onSave: (LocalDate, List<Int>) -> Unit,
    onDismiss: () -> Unit,
) {
    var dateIso by rememberSaveable { mutableStateOf((lastPeriod ?: today).toString()) }
    val date = LocalDate.parse(dateIso)
    var lengthsText by rememberSaveable { mutableStateOf(priorLengths.joinToString(", ")) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    val errorRes = cycleHistoryError(date, lengthsText, today)
    val error = when (errorRes) {
        null -> null
        R.string.settings_dev_cycle_lengths -> stringResource(
            errorRes,
            DEV_CYCLE_LENGTH_RANGE.first,
            DEV_CYCLE_LENGTH_RANGE.last,
        )
        else -> stringResource(errorRes)
    }

    if (pickingDate) {
        SoleneDatePickerDialog(
            initialDate = date,
            onDateSelected = { dateIso = it.toString(); pickingDate = false },
            onDismiss = { pickingDate = false },
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.EditCalendar, contentDescription = null) },
        title = { Text(stringResource(R.string.settings_dev_history_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.settings_dev_last_period), style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = { pickingDate = true }) {
                    Text(date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)))
                }
                OutlinedTextField(
                    value = lengthsText,
                    onValueChange = { lengthsText = it },
                    label = { Text(stringResource(R.string.settings_dev_prior_lengths)) },
                    supportingText = { Text(error ?: stringResource(R.string.settings_dev_prior_hint)) },
                    isError = error != null,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { parseCycleLengths(lengthsText)?.let { onSave(date, it) } },
                enabled = error == null,
            ) { Text(stringResource(R.string.settings_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) } },
    )
}
