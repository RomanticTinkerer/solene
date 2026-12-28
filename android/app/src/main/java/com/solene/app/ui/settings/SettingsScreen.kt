package com.solene.app.ui.settings

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeveloperMode
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PeopleAlt
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.R
import com.solene.app.data.partner.PartnerRole
import com.solene.app.data.partner.PartnerSettings
import com.solene.app.domain.model.BirthControlMethod
import com.solene.app.domain.model.BodyUnit
import com.solene.app.domain.model.TrackingGoal

/** The pages behind the Settings tab. The name is what goes in the route. */
enum class SettingsPage(@StringRes val title: Int) {
    TRACKING(R.string.settings_page_tracking),
    REMINDERS(R.string.settings_page_reminders),
    PRIVACY(R.string.settings_page_privacy),
    UNITS(R.string.settings_page_units),
    DATA(R.string.settings_page_data),
    HELP(R.string.settings_page_help),
    DEVELOPER(R.string.settings_section_developer),
}

/** The Settings tab: one row per page, each with a line that says how it's set now. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    partner: PartnerSettings,
    onOpenPage: (SettingsPage) -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenPartner: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Partner mode has no cycle of its own, so its reminders and tracking options stay hidden.
    val partnerMode = partner.role == PartnerRole.PARTNER
    val context = LocalContext.current
    // Read again on resume, because she may come back from the phone's settings.
    var notificationsAllowed by remember { mutableStateOf(areNotificationsAllowed(context)) }
    LifecycleResumeEffect(Unit) {
        notificationsAllowed = areNotificationsAllowed(context)
        viewModel.refreshToday()
        onPauseOrDispose { }
    }

    SettingsPageColumn {
        if (!partnerMode) {
            SettingsSection(title = null, tone = Tone.Cycle) {
                SettingsRow(
                    icon = Icons.Outlined.WaterDrop,
                    title = stringResource(SettingsPage.TRACKING.title),
                    subtitle = trackingLine(uiState),
                    onClick = { onOpenPage(SettingsPage.TRACKING) },
                )
                SettingsRow(
                    icon = Icons.Outlined.Notifications,
                    title = stringResource(SettingsPage.REMINDERS.title),
                    subtitle = remindersLine(uiState, notificationsAllowed),
                    tone = Tone.Secondary,
                    onClick = { onOpenPage(SettingsPage.REMINDERS) },
                )
            }
        }
        SettingsSection(title = null, tone = Tone.Tertiary) {
            SettingsRow(
                icon = Icons.Outlined.Lock,
                title = stringResource(SettingsPage.PRIVACY.title),
                subtitle = stringResource(if (uiState.appLockOn) R.string.settings_line_lock_on else R.string.settings_line_lock_off),
                onClick = { onOpenPage(SettingsPage.PRIVACY) },
            )
            SettingsRow(
                icon = Icons.Outlined.Palette,
                title = stringResource(R.string.settings_section_appearance),
                subtitle = stringResource(R.string.settings_appearance_subtitle),
                tone = Tone.Primary,
                badgeShape = MaterialShapes.Cookie9Sided,
                onClick = onOpenAppearance,
            )
            SettingsRow(
                icon = Icons.Outlined.Straighten,
                title = stringResource(SettingsPage.UNITS.title),
                subtitle = unitsLine(uiState),
                tone = Tone.Secondary,
                badgeShape = MaterialShapes.Cookie6Sided,
                onClick = { onOpenPage(SettingsPage.UNITS) },
            )
        }
        SettingsSection(title = null, tone = Tone.Primary) {
            SettingsRow(
                icon = Icons.Outlined.PeopleAlt,
                title = stringResource(R.string.settings_section_partner),
                subtitle = if (partner.paired) {
                    stringResource(R.string.settings_partner_paired, partner.partnerLabel)
                } else {
                    stringResource(R.string.settings_line_not_paired)
                },
                tone = Tone.Secondary,
                badgeShape = MaterialShapes.Puffy,
                onClick = onOpenPartner,
            )
            val backupFailed = !partnerMode && uiState.autoBackup.problem != null
            SettingsRow(
                icon = Icons.Outlined.Save,
                title = stringResource(SettingsPage.DATA.title),
                subtitle = when {
                    partnerMode -> stringResource(R.string.settings_wipe)
                    backupFailed -> stringResource(R.string.settings_auto_backup_failed)
                    else -> lastBackupText(uiState.lastBackupDate)
                },
                tone = if (backupFailed) Tone.Error else Tone.Primary,
                onClick = { onOpenPage(SettingsPage.DATA) },
            )
        }
        SettingsSection(title = null, tone = Tone.Neutral) {
            SettingsRow(
                icon = Icons.Outlined.HelpOutline,
                title = stringResource(SettingsPage.HELP.title),
                subtitle = stringResource(R.string.settings_line_help),
                badgeShape = MaterialShapes.Circle,
                onClick = { onOpenPage(SettingsPage.HELP) },
            )
            if (uiState.developerOptionsEnabled) {
                SettingsRow(
                    icon = Icons.Outlined.DeveloperMode,
                    title = stringResource(SettingsPage.DEVELOPER.title),
                    subtitle = stringResource(R.string.settings_line_developer),
                    onClick = { onOpenPage(SettingsPage.DEVELOPER) },
                )
            }
        }
    }
}

/** One page of the settings, under its own title and back arrow. */
@Composable
fun SettingsPageScreen(
    page: SettingsPage,
    partnerMode: Boolean,
    onStartPregnancy: () -> Unit,
    onOpenPage: (SettingsPage) -> Unit,
    onOpenBirthControl: () -> Unit,
    onClose: () -> Unit,
    focusBirthControl: Boolean = false,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refreshToday()
        onPauseOrDispose { }
    }
    SettingsToasts(uiState, viewModel)
    when (page) {
        SettingsPage.TRACKING -> TrackingPage(uiState, viewModel, onStartPregnancy, focusBirthControl)
        SettingsPage.REMINDERS -> RemindersPage(
            uiState,
            viewModel,
            onOpenTracking = onOpenBirthControl,
            onOpenPrivacy = { onOpenPage(SettingsPage.PRIVACY) },
        )
        SettingsPage.PRIVACY -> PrivacyPage(uiState, viewModel)
        SettingsPage.UNITS -> UnitsPage(uiState, viewModel)
        SettingsPage.DATA -> DataPage(uiState, viewModel, partnerMode)
        SettingsPage.HELP -> HelpPage(uiState, viewModel)
        SettingsPage.DEVELOPER -> DeveloperPage(uiState, viewModel, partnerMode, onClose)
    }
}

@Composable
private fun trackingLine(uiState: SettingsUiState): String {
    if (uiState.activePregnancy != null) return stringResource(R.string.settings_line_pregnant)
    val goal = when (uiState.trackingGoal) {
        TrackingGoal.TRYING_TO_CONCEIVE -> stringResource(R.string.settings_line_goal_ttc)
        TrackingGoal.PERIMENOPAUSE -> stringResource(R.string.settings_line_goal_peri)
        else -> stringResource(R.string.settings_line_goal_cycle)
    }
    val method = uiState.birthControlMethod?.takeIf { it != BirthControlMethod.NONE } ?: return goal
    return stringResource(R.string.settings_line_joined, goal, stringResource(method.label()))
}

@Composable
private fun remindersLine(uiState: SettingsUiState, notificationsAllowed: Boolean): String = when {
    uiState.remindersOn == 0 -> stringResource(R.string.settings_line_reminders_off)
    !notificationsAllowed -> stringResource(R.string.settings_line_reminders_blocked)
    uiState.remindersPausedUntil != null && uiState.pausableRemindersOn > 0 ->
        stringResource(R.string.settings_reminders_paused_until, uiState.remindersPausedUntil.format(shortDay))
    else -> pluralStringResource(R.plurals.settings_line_reminders_on, uiState.remindersOn, uiState.remindersOn)
}

@Composable
private fun unitsLine(uiState: SettingsUiState): String = stringResource(
    R.string.settings_line_units,
    uiState.temperatureUnit.symbol,
    stringResource(
        if (uiState.bodyUnit == BodyUnit.METRIC) R.string.settings_line_metric else R.string.settings_line_imperial,
    ),
    uiState.weekStart.firstDay().fullName(),
)
