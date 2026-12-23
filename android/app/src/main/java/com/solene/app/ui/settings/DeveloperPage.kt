package com.solene.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.R
import com.solene.app.ui.settings.dev.NotificationTester
import com.solene.app.ui.settings.dev.PartnerDiagnosticsRow
import com.solene.app.ui.settings.dev.PartnerPreviewRow
import com.solene.app.ui.settings.dev.PhaseJumpRow
import com.solene.app.ui.settings.dev.PregnancyPreviewRow
import com.solene.app.ui.settings.dev.ResetAppStateRow
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DeveloperPage(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    partnerMode: Boolean,
    onClose: () -> Unit,
) {
    val backUpNow = rememberBackUpNow(uiState, viewModel)
    var showSimulatedDatePicker by rememberSaveable { mutableStateOf(false) }
    if (showSimulatedDatePicker) {
        // The Material date picker works in UTC midnight millis.
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = uiState.simulatedDate
                ?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showSimulatedDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            viewModel.setSimulatedDate(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
                        }
                        showSimulatedDatePicker = false
                    },
                    enabled = datePickerState.selectedDateMillis != null,
                ) { Text(stringResource(R.string.settings_ok)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.setSimulatedDate(null)
                    showSimulatedDatePicker = false
                }) { Text(stringResource(R.string.settings_reset_real_date)) }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    var showPredictionInternals by rememberSaveable { mutableStateOf(false) }
    if (showPredictionInternals) {
        val internals by viewModel.predictionInternals.collectAsStateWithLifecycle()
        PredictionInternalsDialog(
            internals,
            showOvulation = !uiState.hormonalBirthControl,
            onDismiss = { showPredictionInternals = false },
        )
    }

    var showEditCycleHistory by rememberSaveable { mutableStateOf(false) }
    if (showEditCycleHistory) {
        EditCycleHistoryDialog(
            lastPeriod = uiState.lastPeriodDateForStart,
            priorLengths = uiState.priorCycleLengths,
            today = uiState.today,
            onSave = { date, lengths ->
                viewModel.saveOnboardingCycleHistory(date, lengths)
                showEditCycleHistory = false
            },
            onDismiss = { showEditCycleHistory = false },
        )
    }

    var devDataAction by rememberSaveable { mutableStateOf<DevDataAction?>(null) }
    devDataAction?.let { action ->
        DevDataConfirmDialog(
            action = action,
            loggedDays = remember(action) { viewModel.loggedDayCount() },
            onConfirm = {
                viewModel.runDevDataAction(action)
                devDataAction = null
            },
            onExportFirst = {
                devDataAction = null
                // Only the JSON backup can be restored.
                backUpNow()
            },
            onDismiss = { devDataAction = null },
        )
    }

    SettingsPageColumn {
        SettingsSection(title = null, tone = Tone.Neutral) {
            SettingsRow(
                icon = Icons.Outlined.DeveloperMode,
                title = stringResource(R.string.settings_section_developer),
                subtitle = stringResource(R.string.settings_developer_off),
                trailing = {
                    val describedBy = stringResource(R.string.settings_section_developer)
                        SettingsSwitch(
                        checked = uiState.developerOptionsEnabled,
                        onCheckedChange = { checked ->
                            if (!checked) viewModel.disableDeveloperOptions(onDone = onClose)
                        },
                        modifier = Modifier.semantics { contentDescription = describedBy },
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.Event,
                title = stringResource(R.string.settings_simulated_today),
                subtitle = uiState.simulatedDate
                    ?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                    ?: stringResource(R.string.settings_simulated_off),
                badgeShape = MaterialShapes.Cookie4Sided,
                onClick = { showSimulatedDatePicker = true },
                trailing = {
                    TextButton(onClick = { showSimulatedDatePicker = true }) { Text(stringResource(R.string.settings_change)) }
                },
            )
            SettingsRow(
                icon = Icons.Outlined.Insights,
                title = stringResource(R.string.settings_prediction_internals),
                subtitle = if (partnerMode) stringResource(R.string.settings_not_partner_mode) else stringResource(R.string.settings_prediction_internals_subtitle),
                badgeShape = MaterialShapes.Gem,
                enabled = !partnerMode,
                onClick = { showPredictionInternals = true },
            )
            SettingsRow(
                icon = Icons.Outlined.EditCalendar,
                title = stringResource(R.string.settings_edit_cycle_history),
                subtitle = if (partnerMode) {
                    stringResource(R.string.settings_not_partner_mode)
                } else {
                    stringResource(
                        R.string.settings_cycle_history_subtitle,
                        uiState.lastPeriodDateForStart
                            ?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                            ?: stringResource(R.string.settings_not_set),
                        uiState.priorCycleLengths.joinToString(", ").ifEmpty { stringResource(R.string.settings_none) },
                    )
                },
                badgeShape = MaterialShapes.Cookie7Sided,
                enabled = !partnerMode,
                onClick = { showEditCycleHistory = true },
            )
            PartnerPreviewRow()
            PhaseJumpRow(enabled = !partnerMode)
            PartnerDiagnosticsRow()
            PregnancyPreviewRow(enabled = !partnerMode)
            ResetAppStateRow()
            NotificationTester(
                partnerMode = partnerMode,
                discreetDefault = uiState.discreetNotifications,
            )
        }
        SettingsSection(title = stringResource(R.string.settings_section_data_reset), tone = Tone.Error) {
            SettingsRow(
                icon = Icons.Outlined.Science,
                title = stringResource(R.string.settings_load_demo),
                subtitle = if (partnerMode) {
                    stringResource(R.string.settings_not_partner_mode)
                } else {
                    stringResource(R.string.settings_load_demo_subtitle, DemoCycles.TAG)
                },
                enabled = !partnerMode,
                onClick = { devDataAction = DevDataAction.DEMO },
            )
            SettingsRow(
                icon = Icons.Outlined.RestartAlt,
                title = stringResource(R.string.settings_reset_onboarding),
                subtitle = stringResource(R.string.settings_reset_onboarding_subtitle),
                badgeShape = MaterialShapes.Cookie9Sided,
                onClick = { devDataAction = DevDataAction.RESET_ONBOARDING },
            )
        }
    }
}
