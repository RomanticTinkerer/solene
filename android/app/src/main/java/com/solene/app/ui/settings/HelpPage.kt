package com.solene.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.solene.app.R

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HelpPage(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    // License dialog
    if (uiState.showLicenseDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.toggleLicenseDialog() },
            confirmButton = {
                TextButton(onClick = { viewModel.toggleLicenseDialog() }) { Text(stringResource(R.string.settings_close)) }
            },
            icon = { Icon(Icons.Outlined.Gavel, contentDescription = null) },
            title = { Text(stringResource(R.string.settings_license)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        stringResource(R.string.settings_license_name),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.settings_license_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.settings_license_credits),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }

    // Privacy dialog
    if (uiState.showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.togglePrivacyDialog() },
            confirmButton = {
                TextButton(onClick = { viewModel.togglePrivacyDialog() }) { Text(stringResource(R.string.settings_close)) }
            },
            icon = { Icon(Icons.Outlined.PrivacyTip, contentDescription = null) },
            title = { Text(stringResource(R.string.settings_privacy)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        stringResource(R.string.settings_privacy_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.settings_privacy_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }

    SettingsPageColumn {
        SettingsSection(title = null, tone = Tone.Neutral) {
            SettingsRow(
                icon = Icons.Outlined.Info,
                title = stringResource(R.string.settings_about),
                subtitle = stringResource(R.string.settings_about_subtitle),
                badgeShape = MaterialShapes.Circle,
            )
            SettingsRow(
                icon = Icons.Outlined.Gavel,
                title = stringResource(R.string.settings_license),
                subtitle = stringResource(R.string.settings_license_short),
                badgeShape = MaterialShapes.Pentagon,
                onClick = { viewModel.toggleLicenseDialog() },
            )
            SettingsRow(
                icon = Icons.Outlined.PrivacyTip,
                title = stringResource(R.string.settings_privacy),
                subtitle = stringResource(R.string.settings_privacy_subtitle),
                onClick = { viewModel.togglePrivacyDialog() },
            )
            SettingsRow(
                icon = Icons.Outlined.Code,
                title = stringResource(R.string.settings_version),
                subtitle = uiState.appVersion,
                badgeShape = MaterialShapes.Cookie6Sided,
                onClick = { viewModel.onVersionTap() },
            )
        }
    }
}
