package com.solene.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.data.fertility.FertilitySigns
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.text.resText
import com.solene.app.ui.components.SoleneButtonSmall
import com.solene.app.ui.components.SoleneDatePickerDialog
import com.solene.app.ui.components.SoleneSplitButton
import com.solene.app.ui.log.DayLogSection
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TrackingPage(uiState: SettingsUiState, viewModel: SettingsViewModel, onStartPregnancy: () -> Unit) {
    val permission = rememberReminderPermission()
    SettingsTimePicker(uiState, viewModel)

    var showDayLogSections by rememberSaveable { mutableStateOf(false) }
    if (showDayLogSections) {
        AlertDialog(
            onDismissRequest = { showDayLogSections = false },
            confirmButton = {
                TextButton(onClick = { showDayLogSections = false }) { Text(stringResource(R.string.settings_done)) }
            },
            title = { Text(stringResource(R.string.settings_day_log_sections)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        stringResource(R.string.settings_day_log_sections_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    for (section in DayLogSection.entries) {
                        val sectionTitle = stringResource(section.titleRes)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(sectionTitle, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            SettingsSwitch(
                                checked = section.name !in uiState.hiddenDayLogSections,
                                onCheckedChange = { viewModel.setDayLogSectionShown(section, it) },
                                modifier = Modifier.semantics { contentDescription = sectionTitle },
                            )
                        }
                    }
                }
            },
        )
    }

    if (uiState.showDueDatePicker) {
        uiState.activePregnancyDueDate?.let { currentDue ->
            SoleneDatePickerDialog(
                initialDate = currentDue,
                confirmLabel = stringResource(R.string.settings_save),
                onDateSelected = { viewModel.updatePregnancyDueDate(it) },
                onDismiss = { viewModel.dismissDueDatePicker() },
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

    SettingsPageColumn {
        SettingsSection(title = null, tone = Tone.Cycle) {
            TrackingGoalRow(uiState.trackingGoal, viewModel::setTrackingGoal)
            PregnancySettingsItem(
                ageText = uiState.activePregnancyAgeText,
                dueDate = uiState.activePregnancyDueDate,
                onToggle = { checked ->
                    if (checked) onStartPregnancy() else viewModel.openEndPregnancyDialog()
                },
                onUpdateDueDate = { viewModel.openDueDatePicker() },
                onEndPregnancy = { viewModel.openEndPregnancyDialog() },
            )
            SettingsRow(
                icon = Icons.Outlined.Science,
                title = stringResource(R.string.settings_fertility_signs),
                subtitle = stringResource(
                    FertilitySigns.entries.first { it.label == uiState.nfpMethod }.labelRes(),
                ),
                trailing = {
                    SoleneSplitButton(
                        leadingText = stringResource(R.string.settings_change),
                        onLeadingClick = { viewModel.toggleNfpDropdown() },
                        expanded = uiState.isNfpDropdownExpanded,
                        onTrailingClick = { viewModel.toggleNfpDropdown() },
                    )
                },
                below = if (uiState.isNfpDropdownExpanded) {
                    {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            nfpMethods.forEach { method ->
                                val isSelected = method == uiState.nfpMethod
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { viewModel.selectNfpMethod(method) },
                                    shape = RoundedCornerShape(percent = 50),
                                    label = {
                                        Text(
                                            androidx.compose.ui.res.stringResource(
                                                com.solene.app.data.fertility.FertilitySigns.entries
                                                    .first { it.label == method }
                                                    .labelRes(),
                                            ),
                                        )
                                    },
                                    leadingIcon = if (isSelected) {
                                        { Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                } else {
                    null
                },
            )
            BirthControlRows(uiState, viewModel, permission.enable)
            SettingsRow(
                icon = Icons.Outlined.Checklist,
                title = stringResource(R.string.settings_day_log_sections),
                subtitle = stringResource(R.string.settings_day_log_sections_subtitle),
                badgeShape = MaterialShapes.Cookie7Sided,
                onClick = { showDayLogSections = true },
            )
            if (!permission.allowed && (uiState.birthControlReminderOn || permission.denied)) NotificationsOffRow()
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun PregnancySettingsItem(
    ageText: com.solene.app.text.ResText?,
    dueDate: LocalDate?,
    onToggle: (Boolean) -> Unit,
    onUpdateDueDate: () -> Unit,
    onEndPregnancy: () -> Unit,
) {
    val active = dueDate != null
    val dateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")
    SettingsRow(
        icon = Icons.Outlined.ChildCare,
        title = stringResource(if (active) R.string.settings_pregnancy_mode else R.string.settings_im_pregnant),
        subtitle = if (active) {
            stringResource(
                R.string.settings_pregnancy_due,
                ageText?.let { resText(it) } ?: stringResource(R.string.settings_pregnancy_active),
                dueDate!!.format(dateFormatter),
            )
        } else {
            stringResource(R.string.settings_pregnancy_setup)
        },
        badgeShape = MaterialShapes.Heart,
        onClick = { onToggle(!active) },
        trailing = {
            val describedBy = stringResource(R.string.settings_pregnancy_mode)
                    SettingsSwitch(
                checked = active,
                onCheckedChange = onToggle,
                modifier = Modifier.semantics { contentDescription = describedBy },
            )
        },
        below = if (active) {
            {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SoleneButtonSmall(onClick = onUpdateDueDate) {
                        Text(stringResource(R.string.settings_update_due))
                    }
                    SoleneButtonSmall(onClick = onEndPregnancy) {
                        Text(stringResource(R.string.settings_pregnancy_ended_button))
                    }
                }
            }
        } else {
            null
        },
    )
}
