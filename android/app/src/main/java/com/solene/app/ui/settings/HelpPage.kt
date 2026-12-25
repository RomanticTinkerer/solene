package com.solene.app.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.ui.components.ReadMoreLink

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

    var showHow by rememberSaveable { mutableStateOf(false) }
    if (showHow) HowItWorksDialog(onClose = { showHow = false })

    val context = LocalContext.current
    val browser = LocalUriHandler.current
    SettingsPageColumn {
        SettingsSection(title = null, tone = Tone.Primary) {
            SettingsRow(
                icon = Icons.Outlined.Info,
                title = stringResource(R.string.settings_how),
                subtitle = stringResource(R.string.settings_how_subtitle),
                badgeShape = MaterialShapes.Circle,
                onClick = { showHow = true },
            )
            SettingsRow(
                icon = Icons.Outlined.BugReport,
                title = stringResource(R.string.settings_report_problem),
                subtitle = stringResource(R.string.settings_report_problem_subtitle),
                badgeShape = MaterialShapes.Cookie9Sided,
                onClick = {
                    runCatching { browser.openUri(PROBLEMS_URL) }.onFailure {
                        Toast.makeText(context, R.string.settings_no_browser, Toast.LENGTH_SHORT).show()
                    }
                },
            )
        }
        SettingsSection(title = null, tone = Tone.Neutral) {
            SettingsRow(
                icon = Icons.Outlined.PrivacyTip,
                title = stringResource(R.string.settings_privacy),
                subtitle = stringResource(R.string.settings_privacy_subtitle),
                onClick = { viewModel.togglePrivacyDialog() },
            )
            SettingsRow(
                icon = Icons.Outlined.Gavel,
                title = stringResource(R.string.settings_license),
                subtitle = stringResource(R.string.settings_license_short),
                badgeShape = MaterialShapes.Pentagon,
                onClick = { viewModel.toggleLicenseDialog() },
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

@Composable
private fun HowItWorksDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.settings_close)) } },
        title = { Text(stringResource(R.string.settings_how)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                listOf(
                    R.string.settings_how_period_title to R.string.settings_how_period,
                    R.string.settings_how_fertile_title to R.string.settings_how_fertile,
                    R.string.settings_how_estimates_title to R.string.settings_how_estimates,
                    R.string.settings_how_data_title to R.string.settings_how_data,
                ).forEach { (title, body) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(stringResource(body), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                // The long version, from the Health Library.
                ReadMoreLink("how-solene-works", stringResource(R.string.home_how_dates))
            }
        },
    )
}

private const val PROBLEMS_URL = "https://github.com/RomanticTinkerer/solene/issues"
