package com.solene.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import com.solene.app.R
import com.solene.app.ui.lock.AppLockSettingsRows

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PrivacyPage(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    SettingsPageColumn {
        SettingsSection(title = stringResource(R.string.settings_section_lock), tone = Tone.Primary) {
            AppLockSettingsRows()
        }
        SettingsSection(title = stringResource(R.string.settings_section_hide), tone = Tone.Tertiary) {
            SettingsToggleRow(
                icon = Icons.Outlined.VisibilityOff,
                title = stringResource(R.string.settings_hide_content),
                subtitle = stringResource(R.string.settings_hide_content_subtitle),
                badgeShape = MaterialShapes.Ghostish,
                checked = uiState.hideAppContent,
                onCheckedChange = viewModel::setHideAppContent,
            )
            SettingsToggleRow(
                icon = Icons.Outlined.Screenshot,
                title = stringResource(R.string.settings_allow_screenshots),
                subtitle = stringResource(R.string.settings_allow_screenshots_subtitle),
                checked = uiState.allowScreenshots,
                onCheckedChange = viewModel::setAllowScreenshots,
            )
            SettingsToggleRow(
                icon = Icons.Outlined.NotificationsOff,
                title = stringResource(R.string.settings_discreet),
                subtitle = stringResource(R.string.settings_discreet_subtitle),
                checked = uiState.discreetNotifications,
                onCheckedChange = viewModel::setDiscreetNotifications,
            )
            SettingsToggleRow(
                icon = Icons.Outlined.Apps,
                title = stringResource(R.string.settings_plain_icon),
                subtitle = stringResource(R.string.settings_plain_icon_subtitle),
                badgeShape = MaterialShapes.Square,
                checked = uiState.plainAppIcon,
                onCheckedChange = viewModel::setPlainAppIcon,
            )
        }
    }
}
