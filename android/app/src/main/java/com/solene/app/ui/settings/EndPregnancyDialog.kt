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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.data.datastore.UserProfile
import com.solene.app.domain.model.BirthControlMethod
import com.solene.app.notifications.ReminderReceiver
import dagger.hilt.android.EntryPointAccessors
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.data.pregnancy.Postpartum
import com.solene.app.ui.components.SoleneDatePickerDialog
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** "Prefer not to say" stores no outcome, same as no choice. */
private val outcomeChoices = listOf(
    R.string.settings_outcome_birth to Postpartum.BIRTH,
    R.string.settings_outcome_loss to Postpartum.LOSS,
    R.string.settings_outcome_unstated to null,
)

/** Picked in the dialog only, never stored: the record goes away instead of getting an outcome. */
private const val NOT_PREGNANT = "not_pregnant"

@Composable
fun PregnancyOutcomePicker(selected: String?, onSelect: (String?) -> Unit, offerNotPregnant: Boolean = false) {
    val choices = if (offerNotPregnant) outcomeChoices + (R.string.settings_outcome_not_pregnant to NOT_PREGNANT) else outcomeChoices
    Column(Modifier.selectableGroup()) {
        Text(
            text = stringResource(R.string.settings_outcome_prompt),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        choices.forEach { (label, value) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(selected = value == selected, role = Role.RadioButton, onClick = { onSelect(value) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = value == selected, onClick = null)
                Text(text = stringResource(label), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Her pill, patch, ring or shot reminder is on, but the date it counts from is missing or older than [ended]. */
private fun UserProfile.waitsForNewStart(ended: LocalDate): Boolean {
    val (on, start) = when (birthControlMethod) {
        null, BirthControlMethod.PILL -> pillReminderEnabled to pillPackStart
        BirthControlMethod.PATCH -> patchReminderEnabled to patchStart
        BirthControlMethod.RING -> ringReminderEnabled to ringStart
        BirthControlMethod.SHOT -> shotReminderEnabled to shotAnchor
        else -> return false
    }
    return on && (start == null || start.isBefore(ended))
}

/**
 * Ends the active pregnancy: end date (today by default, never in the future or before the
 * start), an optional outcome and whether to hide it afterwards. "I wasn't pregnant" needs none of
 * that and calls [onNotPregnant]. Used by Settings and Home.
 */
@Composable
fun EndPregnancyDialog(
    today: LocalDate,
    startDate: LocalDate?,
    onConfirm: (endedDate: LocalDate, hideAfterEnd: Boolean, outcome: String?) -> Unit,
    onNotPregnant: () -> Unit,
    onDismiss: () -> Unit,
) {
    var endedDateIso by rememberSaveable { mutableStateOf(today.toString()) }
    val endedDate = LocalDate.parse(endedDateIso)
    // A future end date would keep predictions paused, and one before the start makes no sense.
    val dateError = when {
        endedDate.isAfter(today) -> stringResource(R.string.settings_end_future)
        startDate != null && !startDate.isAfter(today) && endedDate.isBefore(startDate) ->
            stringResource(R.string.settings_end_before_start)
        else -> null
    }
    var hideAfterEnd by rememberSaveable { mutableStateOf(false) }
    var outcome by rememberSaveable { mutableStateOf<String?>(null) }
    val notPregnant = outcome == NOT_PREGNANT
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    val dateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")
    // Read here, so Home and Settings both show it without passing it in.
    val context = LocalContext.current
    val profile by remember {
        EntryPointAccessors.fromApplication(context.applicationContext, ReminderReceiver.ReminderEntryPoint::class.java)
            .userPreferences().userProfile
    }.collectAsStateWithLifecycle(initialValue = null)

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
        title = { Text(stringResource(R.string.settings_end_pregnancy_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(
                        if (notPregnant) R.string.settings_not_pregnant_body else R.string.settings_end_pregnancy_body,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!notPregnant && profile?.waitsForNewStart(endedDate) == true) {
                    Text(
                        text = stringResource(R.string.settings_end_pregnancy_birth_control),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!notPregnant) {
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
                                    text = stringResource(R.string.settings_end_date),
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
                }
                PregnancyOutcomePicker(selected = outcome, onSelect = { outcome = it }, offerNotPregnant = true)
                if (!notPregnant) {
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
                            text = stringResource(R.string.settings_hide_pregnancy),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        SettingsSwitch(
                            checked = hideAfterEnd,
                            onCheckedChange = null,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (notPregnant) onNotPregnant() else onConfirm(endedDate, hideAfterEnd, outcome)
                },
                enabled = notPregnant || dateError == null,
            ) { Text(stringResource(R.string.settings_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}
