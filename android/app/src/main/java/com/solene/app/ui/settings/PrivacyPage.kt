package com.solene.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.R
import com.solene.app.data.crypto.dataLock
import com.solene.app.ui.lock.AppLockSettingsRows

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PrivacyPage(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    SettingsPageColumn {
        SettingsSection(title = stringResource(R.string.settings_section_lock), tone = Tone.Primary) {
            AppLockSettingsRows()
        }
        SettingsSection(title = stringResource(R.string.settings_section_hide), tone = Tone.Tertiary) {
            // Only while the key really is wrapped by the Keystore. A raw key on a phone with a broken Keystore isn't this.
            val context = LocalContext.current
            val encrypted by remember { context.dataLock.wrapped }.collectAsStateWithLifecycle()
            if (encrypted) {
                SettingsRow(
                    icon = Icons.Outlined.Lock,
                    title = stringResource(R.string.settings_encrypted),
                    subtitle = stringResource(R.string.settings_encrypted_subtitle),
                )
            }
            SettingsToggleRow(
                icon = Icons.Outlined.VisibilityOff,
                title = stringResource(R.string.settings_block_screenshots),
                subtitle = stringResource(R.string.settings_block_screenshots_subtitle),
                badgeShape = MaterialShapes.Ghostish,
                checked = uiState.blockScreenshots,
                onCheckedChange = viewModel::setBlockScreenshots,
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
