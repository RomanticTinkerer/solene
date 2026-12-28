package com.solene.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.data.fertility.FertilitySigns
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.ui.components.SoleneDatePickerDialog
import com.solene.app.ui.log.DayLogSection
import com.solene.app.ui.pregnancy.dueDateError
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TrackingPage(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onStartPregnancy: () -> Unit,
    focusBirthControl: Boolean = false,
) {
    val permission = rememberReminderPermission(viewModel)
    SettingsTimePicker(uiState, viewModel)

    // From the birth control reminder row: open at the birth control part, once, after the settings are in.
    val scroll = rememberScrollState()
    var didFocus by rememberSaveable { mutableStateOf(!focusBirthControl) }
    var page by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var birthControl by remember { mutableStateOf<LayoutCoordinates?>(null) }
    LaunchedEffect(uiState.loaded, page, birthControl) {
        val from = page ?: return@LaunchedEffect
        val to = birthControl ?: return@LaunchedEffect
        if (didFocus || !uiState.loaded) return@LaunchedEffect
        withFrameNanos { }
        didFocus = true
        scroll.scrollTo(scroll.value + from.localPositionOf(to, Offset.Zero).y.roundToInt())
    }

    var editingLengths by rememberSaveable { mutableStateOf(false) }
    if (editingLengths) {
        UsualLengthsDialog(
            lengths = uiState.usualLengths,
            onSave = { cycle, period ->
                viewModel.setUsualLengths(cycle, period)
                editingLengths = false
            },
            onDismiss = { editingLengths = false },
        )
    }

    var editingTiming by rememberSaveable { mutableStateOf(false) }
    if (editingTiming) {
        TypicalTimingDialog(
            ovulationDay = uiState.typicalOvulationDay,
            lutealLength = uiState.typicalLutealLength,
            onSave = { day, luteal ->
                viewModel.setTypicalTiming(day, luteal)
                editingTiming = false
            },
            onDismiss = { editingTiming = false },
        )
    }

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

    SettingsPageColumn(Modifier.onGloballyPositioned { page = it }, scroll) {
        SettingsSection(title = stringResource(R.string.settings_section_goal), tone = Tone.Cycle) {
            GoalRows(uiState, viewModel, onStartPregnancy)
        }
        SettingsSection(title = stringResource(R.string.settings_section_cycle), tone = Tone.Secondary) {
            SettingsRow(
                icon = Icons.Outlined.Loop,
                title = stringResource(R.string.settings_lengths),
                subtitle = uiState.usualLengths.summary(),
                badgeShape = MaterialShapes.Clover8Leaf,
                onClick = { editingLengths = true },
            )
            SettingsRow(
                icon = Icons.Outlined.Science,
                title = stringResource(R.string.settings_fertile_days),
                subtitle = stringResource(
                    if (uiState.hormonalBirthControl) R.string.settings_fertile_days_paused else R.string.settings_fertile_days_hint,
                ),
                below = {
                    Column(Modifier.selectableGroup()) {
                        FertilitySigns.entries.forEach { signs ->
                            RadioLine(
                                text = stringResource(signs.labelRes()),
                                selected = signs == uiState.fertilitySigns,
                                onClick = { viewModel.setFertilitySigns(signs) },
                            )
                        }
                    }
                },
            )
            BirthControlRows(uiState, viewModel, permission.enable, Modifier.onGloballyPositioned { birthControl = it })
            SettingsRow(
                icon = Icons.Outlined.Checklist,
                title = stringResource(R.string.settings_day_log_sections),
                subtitle = stringResource(R.string.settings_day_log_sections_subtitle),
                badgeShape = MaterialShapes.Cookie7Sided,
                onClick = { showDayLogSections = true },
            )
            SettingsRow(
                icon = Icons.Outlined.Egg,
                title = stringResource(R.string.settings_timing),
                subtitle = listOfNotNull(
                    uiState.typicalOvulationDay?.let { stringResource(R.string.settings_timing_day, it) },
                    uiState.typicalLutealLength?.let { stringResource(R.string.settings_timing_luteal, it) },
                ).joinToString("\n").ifEmpty { stringResource(R.string.settings_timing_unset) },
                badgeShape = MaterialShapes.Clover4Leaf,
                onClick = { editingTiming = true },
            )
            if (!permission.allowed && (uiState.birthControlReminderOn || permission.denied)) NotificationsOffRow()
        }
    }
}
