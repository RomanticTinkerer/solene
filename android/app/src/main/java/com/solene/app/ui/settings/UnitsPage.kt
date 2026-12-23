package com.solene.app.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import com.solene.app.R
import com.solene.app.domain.model.BodyUnit
import com.solene.app.domain.model.TemperatureUnit
import com.solene.app.domain.model.WeekStart
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun UnitsPage(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    SettingsPageColumn {
        SettingsSection(title = null, tone = Tone.Primary) {
            SettingsRow(
                icon = Icons.Outlined.Thermostat,
                title = stringResource(R.string.settings_temperature),
                subtitle = stringResource(R.string.settings_temperature_subtitle),
                badgeShape = MaterialShapes.Sunny,
                below = {
                    ChoicePills(
                        options = TemperatureUnit.entries,
                        selected = uiState.temperatureUnit,
                        label = { it.symbol },
                        onSelect = viewModel::setTemperatureUnit,
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.MonitorWeight,
                title = stringResource(R.string.settings_height_weight),
                subtitle = stringResource(R.string.settings_height_weight_subtitle),
                badgeShape = MaterialShapes.Cookie6Sided,
                below = {
                    ChoicePills(
                        options = BodyUnit.entries,
                        selected = uiState.bodyUnit,
                        label = { stringResource(it.settingsLabel()) },
                        onSelect = viewModel::setBodyUnit,
                    )
                },
            )
        }
        SettingsSection(title = null, tone = Tone.Secondary) {
            SettingsRow(
                icon = Icons.Outlined.CalendarMonth,
                title = stringResource(R.string.settings_week_start),
                subtitle = stringResource(R.string.settings_week_start_subtitle),
                badgeShape = MaterialShapes.Clover4Leaf,
                below = {
                    ChoicePills(
                        options = WeekStart.entries,
                        selected = uiState.weekStart,
                        label = { if (it == WeekStart.PHONE) stringResource(R.string.settings_same_as_phone) else it.firstDay().fullName() },
                        onSelect = viewModel::setWeekStart,
                    )
                },
            )
        }
    }
}

@StringRes
internal fun BodyUnit.settingsLabel(): Int = when (this) {
    BodyUnit.METRIC -> R.string.settings_unit_metric
    BodyUnit.IMPERIAL -> R.string.settings_unit_imperial
}

internal fun DayOfWeek.fullName(): String = getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())
