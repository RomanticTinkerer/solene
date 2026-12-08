package com.solene.app.notifications

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.solene.app.MainActivity
import com.solene.app.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Posts the reminder notifications. Lock screens only see a generic public
 * version, since cycle details are private.
 */
@Singleton
class ReminderNotifications @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannels() {
        manager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(CHANNEL_DAILY, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName("Daily log reminder")
                    .setDescription("A daily nudge to log bleeding, temperature and symptoms")
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_PERIOD, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName("Period reminder")
                    .setDescription("A heads-up a few days before your predicted period")
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_WELLBEING, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName("Evening well-being check")
                    .setDescription("An optional evening nudge based on your daily step goal")
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_PILL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName("Pill reminder")
                    .setDescription("A daily reminder on the active days of your pack")
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_PARTNER, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName("Partner heads-up")
                    .setDescription("A heads-up a few days before your partner's predicted period")
                    .build(),
            ),
        )
    }

    fun showDailyReminder(discreet: Boolean = true) {
        val copy = selectNotificationCopy(ReminderNotificationSpec.Daily, discreet)
        val open = Intent(context, MainActivity::class.java)
            .setAction(ACTION_LOG_TODAY)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        post(
            id = ID_DAILY,
            notification = builder(CHANNEL_DAILY, open)
                .setContentTitle(copy.title)
                .setContentText(copy.text)
                .build(),
        )
    }

    fun showPeriodReminder(nextPeriod: LocalDate, today: LocalDate, discreet: Boolean = true) {
        val copy = selectNotificationCopy(ReminderNotificationSpec.Period(nextPeriod, today), discreet)
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        post(
            id = ID_PERIOD,
            notification = builder(CHANNEL_PERIOD, open)
                .setContentTitle(copy.title)
                .setContentText(copy.text)
                .build(),
        )
    }

    fun showWellbeingReminder(copy: WellbeingNotificationCopy, discreet: Boolean = true, date: LocalDate = LocalDate.now()) {
        val selected = selectNotificationCopy(ReminderNotificationSpec.Wellbeing(copy), discreet)
        val open = Intent(context, MainActivity::class.java)
            .setAction(ACTION_LOG_TODAY)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val notification = builder(CHANNEL_WELLBEING, open)
            .setContentTitle(selected.title)
            .setContentText(selected.text)
        if (selected.includeWellbeingActions) {
            notification
                .addAction(0, "Cramps", quickLogAction(REQUEST_QUICK_LOG_CRAMPS, ACTION_QUICK_LOG_CRAMPS, date))
                .addAction(0, "Tired", quickLogAction(REQUEST_QUICK_LOG_TIRED, ACTION_QUICK_LOG_TIRED, date))
                .addAction(0, "Low motivation", quickLogAction(REQUEST_QUICK_LOG_UNMOTIVATED, ACTION_QUICK_LOG_UNMOTIVATED, date))
        }
        post(
            id = ID_WELLBEING,
            notification = notification.build(),
        )
    }

    fun cancelWellbeingReminder() {
        manager.cancel(ID_WELLBEING)
    }

    fun showPillReminder(day: PillPackDay, date: LocalDate, discreet: Boolean = true) {
        val copy = selectNotificationCopy(ReminderNotificationSpec.Pill(day), discreet)
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val taken = PendingIntent.getBroadcast(
            context,
            REQUEST_PILL_TAKEN,
            Intent(context, ReminderReceiver::class.java)
                .setAction(ACTION_PILL_TAKEN)
                .putExtra(EXTRA_DATE, date.toString()),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        post(
            id = ID_PILL,
            notification = builder(CHANNEL_PILL, open)
                .setContentTitle(copy.title)
                .setContentText(copy.text)
                .addAction(0, copy.pillActionLabel ?: "Done", taken)
                .build(),
        )
    }

    fun cancelPillReminder() {
        manager.cancel(ID_PILL)
    }

    fun showPartnerHeadsUp(partnerName: String?, discreet: Boolean = false) {
        val copy = selectNotificationCopy(ReminderNotificationSpec.PartnerHeadsUp(partnerName), discreet)
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        post(
            id = ID_PARTNER,
            notification = builder(CHANNEL_PARTNER, open)
                .setContentTitle(copy.title)
                .setContentText(copy.text)
                .build(),
        )
    }

    fun cancelPartnerHeadsUp() {
        manager.cancel(ID_PARTNER)
    }

    fun cancelTrackerReminders() {
        manager.cancel(ID_DAILY)
        manager.cancel(ID_PERIOD)
        manager.cancel(ID_WELLBEING)
        manager.cancel(ID_PILL)
    }

    fun cancelAll() {
        manager.cancelAll()
    }

    private fun quickLogAction(requestCode: Int, action: String, date: LocalDate): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, ReminderReceiver::class.java).setAction(action).putExtra(EXTRA_DATE, date.toString()),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun builder(channel: String, open: Intent): NotificationCompat.Builder {
        val contentIntent = PendingIntent.getActivity(
            context,
            channel.hashCode(),
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val publicVersion = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_solene)
            .setContentTitle("Solene")
            .setContentText("You have a reminder")
            .build()
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_solene)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
    }

    private fun post(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        if (!manager.areNotificationsEnabled()) return
        manager.notify(id, notification)
    }

    companion object {
        const val ACTION_LOG_TODAY = "com.solene.app.action.LOG_TODAY"
        const val ACTION_QUICK_LOG_CRAMPS = "com.solene.app.action.QUICK_LOG_CRAMPS"
        const val ACTION_QUICK_LOG_TIRED = "com.solene.app.action.QUICK_LOG_TIRED"
        const val ACTION_QUICK_LOG_UNMOTIVATED = "com.solene.app.action.QUICK_LOG_UNMOTIVATED"
        const val ACTION_PILL_TAKEN = "com.solene.app.action.PILL_TAKEN"
        const val EXTRA_DATE = "com.solene.app.extra.DATE"
        private const val CHANNEL_PILL = "pill"
        private const val ID_PILL = 4
        private const val CHANNEL_PARTNER = "partner_heads_up"
        private const val ID_PARTNER = 5
        private const val REQUEST_PILL_TAKEN = 104
        private const val CHANNEL_DAILY = "daily_log"
        private const val CHANNEL_PERIOD = "period"
        private const val CHANNEL_WELLBEING = "wellbeing_check"
        private const val ID_DAILY = 1
        private const val ID_PERIOD = 2
        private const val ID_WELLBEING = 3
        private const val REQUEST_QUICK_LOG_CRAMPS = 101
        private const val REQUEST_QUICK_LOG_TIRED = 102
        private const val REQUEST_QUICK_LOG_UNMOTIVATED = 103
    }
}

internal sealed interface ReminderNotificationSpec {
    data object Daily : ReminderNotificationSpec
    data class Period(val nextPeriod: LocalDate, val today: LocalDate) : ReminderNotificationSpec
    data class Wellbeing(val copy: WellbeingNotificationCopy) : ReminderNotificationSpec
    data class Pill(val day: PillPackDay) : ReminderNotificationSpec
    data class PartnerHeadsUp(val partnerName: String?) : ReminderNotificationSpec
}

internal data class NotificationCopy(
    val title: String,
    val text: String,
    val includeWellbeingActions: Boolean = false,
    val pillActionLabel: String? = null,
)

/** Selects neutral copy when [discreet] is on, or the full reminder text when off. */
internal fun selectNotificationCopy(
    spec: ReminderNotificationSpec,
    discreet: Boolean,
): NotificationCopy = when (spec) {
    ReminderNotificationSpec.Daily -> if (discreet) {
        NotificationCopy(title = "Solene", text = "Time to check in")
    } else {
        NotificationCopy(
            title = "Time to log today",
            text = "Log bleeding, temperature or how you feel. It only takes a moment.",
        )
    }
    is ReminderNotificationSpec.Period -> if (discreet) {
        NotificationCopy(title = "Solene", text = "You have a reminder")
    } else {
        val days = ChronoUnit.DAYS.between(spec.today, spec.nextPeriod)
        val title = when {
            days > 1 -> "Your period may start in $days days"
            days == 1L -> "Your period may start tomorrow"
            else -> "Your period may start today"
        }
        NotificationCopy(
            title = title,
            text = "Predicted for ${spec.nextPeriod.format(DateTimeFormatter.ofPattern("MMM d"))}. This is an estimate.",
        )
    }
    is ReminderNotificationSpec.Wellbeing -> if (discreet) {
        NotificationCopy(title = "Solene", text = "Time to check in", includeWellbeingActions = false)
    } else {
        NotificationCopy(
            title = spec.copy.title,
            text = spec.copy.text,
            includeWellbeingActions = true,
        )
    }
    is ReminderNotificationSpec.Pill -> if (discreet) {
        NotificationCopy(title = "Solene", text = "Time to check in", pillActionLabel = "Done")
    } else {
        NotificationCopy(
            title = "Time for your pill",
            text = "Pill ${spec.day.number} of ${spec.day.activeDays}",
            pillActionLabel = "Taken",
        )
    }
    is ReminderNotificationSpec.PartnerHeadsUp -> if (discreet) {
        NotificationCopy(title = "Solene", text = "You have a reminder")
    } else {
        val name = spec.partnerName?.trim()?.takeIf { it.isNotEmpty() } ?: "Your partner"
        NotificationCopy(title = "Heads up", text = "$name's period is likely to start in about 3 days.")
    }
}
