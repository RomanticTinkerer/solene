package com.solene.app.ui.settings.dev

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.solene.app.data.datastore.PERIOD_REMINDER_DEFAULT_DAYS
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.partner.PartnerStore
import com.solene.app.domain.model.BirthControlMethod
import com.solene.app.domain.repository.CycleRepository
import com.solene.app.notifications.BirthControlNotice
import com.solene.app.notifications.DEVICE_LEAD_DAYS
import com.solene.app.notifications.PATCH_ACTIVE_DAYS
import com.solene.app.notifications.PATCH_BREAK_DAYS
import com.solene.app.notifications.PillPackDay
import com.solene.app.notifications.RING_ACTIVE_DAYS
import com.solene.app.notifications.RING_BREAK_DAYS
import com.solene.app.notifications.ReminderNotifications
import com.solene.app.notifications.ReminderScheduler
import com.solene.app.notifications.SHOT_LEAD_DAYS
import com.solene.app.notifications.evaluateEveningCheck
import com.solene.app.notifications.isPatchRemovalDay
import com.solene.app.notifications.isRingRemovalDay
import com.solene.app.notifications.nextShotDue
import com.solene.app.notifications.pillPackDay
import com.solene.app.ui.components.SoleneButtonMedium
import com.solene.app.ui.components.SoleneButtonSmall
import com.solene.app.ui.settings.SettingsRow
import com.solene.app.ui.settings.SettingsSwitch
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Everything the tester needs, without threading it through the settings screen. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface NotificationTesterEntryPoint {
    fun reminderNotifications(): ReminderNotifications
    fun reminderScheduler(): ReminderScheduler
    fun cycleRepository(): CycleRepository
    fun userPreferences(): UserPreferencesRepository
    fun partnerStore(): PartnerStore
    fun clock(): Clock
}

/**
 * Developer tool: posts every Solene notification through the same builders and
 * channels the scheduler uses. The discreet switch only changes the preview,
 * never the saved setting, and the buttons on a test notification log nothing.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NotificationTester(
    partnerMode: Boolean,
    discreetDefault: Boolean,
) {
    val context = LocalContext.current
    val entryPoint = remember {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            NotificationTesterEntryPoint::class.java,
        )
    }
    val scope = rememberCoroutineScope()
    var discreet by rememberSaveable { mutableStateOf(discreetDefault) }
    var allowed by remember { mutableStateOf(notificationsAllowed(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = notificationsAllowed(context)
        onPauseOrDispose { }
    }

    val notifications = entryPoint.reminderNotifications()
    val clock = entryPoint.clock()
    val toast: (String) -> Unit = { message ->
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    SettingsRow(
        icon = Icons.Outlined.NotificationsActive,
        title = "Notification tester",
        subtitle = if (partnerMode) {
            "Posts the partner heads-up right now"
        } else {
            "Posts any Solene reminder right now"
        },
        badgeShape = MaterialShapes.Burst,
        below = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!allowed) {
                    Text(
                        "Notifications are blocked for Solene, so nothing can show until you allow them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SoleneButtonMedium(
                        onClick = { context.startActivity(appNotificationSettingsIntent(context)) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Open notification settings")
                    }
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (partnerMode) {
                            TesterChip("Partner heads-up") {
                                scope.launch {
                                    val name = entryPoint.partnerStore().settings.first().partnerName
                                    notifications.createChannels()
                                    notifications.showPartnerHeadsUp(name, discreet = discreet)
                                    toast("Partner heads-up sent")
                                }
                            }
                        } else {
                            TesterChip("Daily log") {
                                notifications.createChannels()
                                notifications.showDailyReminder(discreet = discreet)
                                toast("Daily log reminder sent")
                            }
                            TesterChip("Period") {
                                scope.launch {
                                    val today = LocalDate.now(clock)
                                    entryPoint.cycleRepository().updates.first()
                                    val nextPeriod = entryPoint.cycleRepository()
                                        .getFertilityStatus()
                                        .predictedNextPeriod
                                        ?: today.plusDays(PERIOD_REMINDER_DEFAULT_DAYS.toLong())
                                    notifications.createChannels()
                                    notifications.showPeriodReminder(nextPeriod, today, discreet = discreet)
                                    toast("Period reminder sent")
                                }
                            }
                            TesterChip("Fertile days") {
                                notifications.createChannels()
                                notifications.showFertileReminder(LocalDate.now(clock).plusDays(5), discreet = discreet)
                                toast("Fertile days reminder sent")
                            }
                            TesterChip("Wellbeing") {
                                val copy = evaluateEveningCheck(
                                    enabled = true,
                                    stepGoal = 1,
                                    today = null,
                                    stepsToday = null,
                                ) ?: return@TesterChip
                                notifications.createChannels()
                                notifications.showWellbeingReminder(copy, discreet = discreet, date = LocalDate.now(clock), test = true)
                                toast("Wellbeing check sent")
                            }
                            TesterChip("Pill") {
                                scope.launch {
                                    val profile = entryPoint.userPreferences().userProfile.first()
                                    val today = LocalDate.now(clock)
                                    val day = profile.pillPackStart
                                        ?.let { pillPackDay(it, profile.pillActiveDays, profile.pillBreakDays, today) }
                                        ?.takeIf { it.isActive }
                                        ?: PillPackDay(number = 12, activeDays = 21, breakDays = 7)
                                    notifications.createChannels()
                                    notifications.showPillReminder(day, today, discreet = discreet, test = true)
                                    toast("Pill reminder sent")
                                }
                            }
                            TesterChip("Patch") {
                                scope.launch {
                                    val profile = entryPoint.userPreferences().userProfile.first()
                                    val today = LocalDate.now(clock)
                                    val day = profile.patchStart?.let {
                                        pillPackDay(it, PATCH_ACTIVE_DAYS, PATCH_BREAK_DAYS, today)
                                    }
                                    val notice = if (day != null && isPatchRemovalDay(day)) {
                                        BirthControlNotice.PATCH_OUT
                                    } else {
                                        BirthControlNotice.PATCH_CHANGE
                                    }
                                    notifications.createChannels()
                                    notifications.showMethodReminder(notice, today, BirthControlMethod.PATCH, discreet, test = true)
                                    toast("Patch reminder sent")
                                }
                            }
                            TesterChip("Ring") {
                                scope.launch {
                                    val profile = entryPoint.userPreferences().userProfile.first()
                                    val today = LocalDate.now(clock)
                                    val day = profile.ringStart?.let {
                                        pillPackDay(it, RING_ACTIVE_DAYS, RING_BREAK_DAYS, today)
                                    }
                                    val notice = if (day != null && isRingRemovalDay(day)) {
                                        BirthControlNotice.RING_OUT
                                    } else {
                                        BirthControlNotice.RING_IN
                                    }
                                    notifications.createChannels()
                                    notifications.showMethodReminder(notice, today, BirthControlMethod.RING, discreet, test = true)
                                    toast("Ring reminder sent")
                                }
                            }
                            TesterChip("Shot") {
                                scope.launch {
                                    val profile = entryPoint.userPreferences().userProfile.first()
                                    val today = LocalDate.now(clock)
                                    val due = profile.shotAnchor?.let {
                                        nextShotDue(it, profile.shotIntervalWeeks, today)
                                    }
                                    val days = due?.let { ChronoUnit.DAYS.between(today, it).toInt() } ?: 0
                                    val soon = days == SHOT_LEAD_DAYS.toInt()
                                    notifications.createChannels()
                                    notifications.showMethodReminder(
                                        if (soon) BirthControlNotice.SHOT_SOON else BirthControlNotice.SHOT_TODAY,
                                        today,
                                        BirthControlMethod.SHOT,
                                        discreet,
                                        leadDays = if (soon) days else 0,
                                        test = true,
                                    )
                                    toast("Shot reminder sent")
                                }
                            }
                            TesterChip("Replacement") {
                                scope.launch {
                                    val profile = entryPoint.userPreferences().userProfile.first()
                                    val today = LocalDate.now(clock)
                                    val method = when (val chosen = profile.birthControlMethod) {
                                        BirthControlMethod.HORMONAL_IUD, BirthControlMethod.COPPER_IUD -> chosen
                                        else -> BirthControlMethod.IMPLANT
                                    }
                                    val due = if (method == BirthControlMethod.IMPLANT) {
                                        profile.implantReplaceDate
                                    } else {
                                        profile.iudReplaceDate
                                    }
                                    val days = due?.let { ChronoUnit.DAYS.between(today, it).toInt() }?.takeIf { it >= 0 }
                                    val soon = days == DEVICE_LEAD_DAYS.toInt()
                                    notifications.createChannels()
                                    notifications.showMethodReminder(
                                        if (soon) BirthControlNotice.REPLACEMENT_SOON else BirthControlNotice.REPLACEMENT_TODAY,
                                        today,
                                        method,
                                        discreet,
                                        leadDays = if (soon) days ?: 0 else 0,
                                        test = true,
                                        device = if (method == BirthControlMethod.IMPLANT) {
                                            com.solene.app.R.string.notif_device_implant
                                        } else {
                                            com.solene.app.R.string.notif_device_iud
                                        },
                                    )
                                    toast("Replacement reminder sent")
                                }
                            }
                            TesterChip("Temperature") {
                                notifications.createChannels()
                                notifications.showTemperatureReminder(discreet)
                                toast("Temperature reminder sent")
                            }
                        }
                    }
                    DiscreetPreviewRow(checked = discreet, onCheckedChange = { discreet = it })
                    if (!partnerMode) {
                        SoleneButtonMedium(
                            onClick = {
                                entryPoint.reminderScheduler().scheduleTestDailyReminder()
                                toast("Daily reminder scheduled for about a minute from now")
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Schedule daily in 1 minute")
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun TesterChip(label: String, onClick: () -> Unit) {
    SoleneButtonSmall(onClick = onClick) { Text(label) }
}

@Composable
private fun DiscreetPreviewRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Discreet", style = MaterialTheme.typography.bodyLarge)
            Text(
                "Neutral copy. Doesn't change your setting.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SettingsSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = "Discreet preview" },
        )
    }
}

private fun notificationsAllowed(context: Context): Boolean =
    (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED) &&
        NotificationManagerCompat.from(context).areNotificationsEnabled()

private fun appNotificationSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
