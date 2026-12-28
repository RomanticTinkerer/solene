package com.solene.app.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.graphics.shapes.RoundedPolygon
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.solene.app.R

/** The scrolling column every settings page is built in. */
@Composable
internal fun SettingsPageColumn(
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        content = content,
    )
}

/** A row with a switch at the end. Tapping anywhere on the row flips it. */
@Composable
internal fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    badgeShape: RoundedPolygon? = null,
    below: (@Composable ColumnScope.() -> Unit)? = null,
) {
    SettingsRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        badgeShape = badgeShape,
        onClick = { onCheckedChange(!checked) },
        trailing = {
            SettingsSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.semantics { contentDescription = title },
            )
        },
        below = below,
    )
}

/** One of a few options, each with its own row. The radio button at the end says which one it is. */
@Composable
internal fun SettingsChoiceRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    badgeShape: RoundedPolygon? = null,
) {
    SettingsRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        badgeShape = badgeShape,
        modifier = Modifier.semantics {
            role = Role.RadioButton
            this.selected = selected
        },
        onClick = onClick,
        trailing = { RadioButton(selected = selected, onClick = null) },
    )
}

/** A radio button with its text, for a few choices inside one row. */
@Composable
internal fun RadioLine(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(percent = 50))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Spaced pill choices. Two of them share the width, more wrap onto new lines. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun <T> ChoicePills(
    options: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
) {
    val shape = RoundedCornerShape(percent = 50)
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            ToggleButton(
                checked = option == selected,
                onCheckedChange = { checked -> if (checked) onSelect(option) },
                shapes = ToggleButtonDefaults.shapes(shape, shape, shape),
                colors = ToggleButtonDefaults.toggleButtonColors(
                    containerColor = containerColor,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    checkedContainerColor = MaterialTheme.colorScheme.primary,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier
                    .then(if (options.size == 2) Modifier.weight(1f) else Modifier)
                    .heightIn(min = 48.dp)
                    .semantics { role = Role.RadioButton },
            ) {
                Text(label(option), textAlign = TextAlign.Center)
            }
        }
    }
}

/** Whether Android lets Solene notify, and a way to ask for that before a reminder is turned on. */
internal class ReminderPermission(
    val allowed: Boolean,
    val denied: Boolean,
    /** Runs the block at once, or after she allows notifications. */
    val enable: (() -> Unit) -> Unit,
)

/** What to turn on once Android answers lives in [viewModel], so turning the phone while it asks doesn't lose it. */
@Composable
internal fun rememberReminderPermission(viewModel: SettingsViewModel): ReminderPermission {
    val context = LocalContext.current
    // Re-read on resume: the user may change this in system settings and come back.
    var allowed by remember { mutableStateOf(areNotificationsAllowed(context)) }
    var denied by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        allowed = areNotificationsAllowed(context)
        onPauseOrDispose { }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = areNotificationsAllowed(context)
        denied = !granted
        if (granted) viewModel.afterNotificationPermission?.invoke()
        viewModel.afterNotificationPermission = null
    }
    return ReminderPermission(allowed, denied) { enable ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission(context)) {
            viewModel.afterNotificationPermission = enable
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            enable()
        }
    }
}

@Composable
internal fun NotificationsOffRow() {
    val context = LocalContext.current
    val open = { openNotificationSettings(context) }
    SettingsRow(
        icon = Icons.Outlined.NotificationsOff,
        title = stringResource(R.string.settings_notifications_off),
        subtitle = stringResource(R.string.settings_notifications_off_subtitle),
        tone = Tone.Error,
        titleColor = MaterialTheme.colorScheme.error,
        onClick = open,
        trailing = { TextButton(onClick = open) { Text(stringResource(R.string.settings_allow)) } },
    )
}

/** Set by a restore that turned reminders on. Lives outside setup, because setup closes as soon as the restore is done. */
internal object RestoredReminders {
    var ask by mutableStateOf(false)
}

/**
 * Asks Android for notifications after a restore brought reminders back, from setup or from Settings.
 * When she says no, or Android doesn't ask any more, one sentence says the reminders stay silent.
 */
@Composable
internal fun RestoredRemindersPrompt() {
    val context = LocalContext.current
    // Saveable, so the answer still shows when the phone turned while Android asked.
    var silent by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        silent = !areNotificationsAllowed(context)
    }
    LaunchedEffect(RestoredReminders.ask) {
        if (!RestoredReminders.ask) return@LaunchedEffect
        RestoredReminders.ask = false
        when {
            areNotificationsAllowed(context) -> Unit
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission(context) ->
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> silent = true
        }
    }
    if (!silent) return
    AlertDialog(
        onDismissRequest = { silent = false },
        icon = { Icon(Icons.Outlined.NotificationsOff, contentDescription = null) },
        text = { Text(stringResource(R.string.settings_restored_reminders_silent)) },
        confirmButton = {
            TextButton(onClick = {
                silent = false
                openNotificationSettings(context)
            }) { Text(stringResource(R.string.settings_allow)) }
        },
        dismissButton = {
            TextButton(onClick = { silent = false }) { Text(stringResource(R.string.onboarding_not_now)) }
        },
    )
}

private fun openNotificationSettings(context: Context) = context.startActivity(
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
)

private fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

internal fun areNotificationsAllowed(context: Context): Boolean =
    hasNotificationPermission(context) && NotificationManagerCompat.from(context).areNotificationsEnabled()

/** The dialog behind every "Change" next to a time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsTimePicker(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    val target = uiState.timePickerTarget ?: return
    val initial = uiState.timeFor(target)
    val state = rememberTimePickerState(
        initialHour = initial.hour,
        initialMinute = initial.minute,
        is24Hour = DateFormat.is24HourFormat(LocalContext.current),
    )
    AlertDialog(
        onDismissRequest = { viewModel.dismissTimePicker() },
        confirmButton = {
            TextButton(onClick = { viewModel.setTimePickerValue(state.hour, state.minute) }) {
                Text(stringResource(R.string.settings_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = { viewModel.dismissTimePicker() }) { Text(stringResource(R.string.settings_cancel)) }
        },
        title = { Text(stringResource(timePickerTitle(target))) },
        text = {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TimePicker(state = state)
            }
        },
    )
}

/** Counts down the taps to the developer options. A new message replaces the one still on screen. */
@Composable
internal fun SettingsToasts(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    val context = LocalContext.current
    var active by remember { mutableStateOf<Toast?>(null) }
    val feedback = uiState.devTapFeedback
    val feedbackText = when {
        feedback == null -> null
        feedback.messagePlural != 0 ->
            pluralStringResource(feedback.messagePlural, feedback.messageCount, feedback.messageCount)
        else -> stringResource(feedback.messageRes)
    }
    LaunchedEffect(feedback) {
        if (feedbackText == null) return@LaunchedEffect
        active?.cancel()
        active = Toast.makeText(context, feedbackText, Toast.LENGTH_SHORT).also { it.show() }
        viewModel.clearDevTapFeedback()
    }
}
