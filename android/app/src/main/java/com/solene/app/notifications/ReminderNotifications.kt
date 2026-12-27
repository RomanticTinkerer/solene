package com.solene.app.notifications

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.solene.app.MainActivity
import com.solene.app.R
import com.solene.app.domain.model.BirthControlMethod
import com.solene.app.text.ResText
import com.solene.app.text.plural
import com.solene.app.text.resolve
import com.solene.app.text.text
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
                    .setName(context.getString(R.string.notif_channel_daily))
                    .setDescription(context.getString(R.string.notif_channel_daily_desc))
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_PERIOD, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.notif_channel_period))
                    .setDescription(context.getString(R.string.notif_channel_period_desc))
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_FERTILE, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.notif_channel_fertile))
                    .setDescription(context.getString(R.string.notif_channel_fertile_desc))
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_WELLBEING, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.notif_channel_wellbeing))
                    .setDescription(context.getString(R.string.notif_channel_wellbeing_desc))
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_PILL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.notif_channel_pill))
                    .setDescription(context.getString(R.string.notif_channel_pill_desc))
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_METHOD, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.notif_channel_method))
                    .setDescription(context.getString(R.string.notif_channel_method_desc))
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_TEMPERATURE, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.notif_channel_temperature))
                    .setDescription(context.getString(R.string.notif_channel_temperature_desc))
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_PARTNER, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.notif_channel_partner))
                    .setDescription(context.getString(R.string.notif_channel_partner_desc))
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_BACKUP, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.notif_channel_backup))
                    .setDescription(context.getString(R.string.notif_channel_backup_desc))
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_DATA_LOCKED, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.notif_channel_data_locked))
                    .setDescription(context.getString(R.string.notif_channel_data_locked_desc))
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
                .setContentTitle(context.resolve(copy.title))
                .setContentText(context.resolve(copy.text))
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
                .setContentTitle(context.resolve(copy.title))
                .setContentText(context.resolve(copy.text))
                .build(),
        )
    }

    fun showFertileReminder(until: LocalDate, discreet: Boolean = true) {
        val copy = selectNotificationCopy(ReminderNotificationSpec.FertileDays(until), discreet)
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        post(
            id = ID_FERTILE,
            notification = builder(CHANNEL_FERTILE, open)
                .setContentTitle(context.resolve(copy.title))
                .setContentText(context.resolve(copy.text))
                .build(),
        )
    }

    /** With [test] on, like in the notification tester, the buttons only close the notification. Same for the two below. */
    fun showWellbeingReminder(
        copy: WellbeingNotificationCopy,
        discreet: Boolean = true,
        date: LocalDate = LocalDate.now(),
        test: Boolean = false,
    ) {
        val selected = selectNotificationCopy(ReminderNotificationSpec.Wellbeing(copy), discreet)
        val open = Intent(context, MainActivity::class.java)
            .setAction(ACTION_LOG_TODAY)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val notification = builder(CHANNEL_WELLBEING, open)
            .setContentTitle(context.resolve(selected.title))
            .setContentText(context.resolve(selected.text))
        if (selected.includeWellbeingActions) {
            notification
                .addAction(0, context.getString(R.string.notif_action_cramps), quickLogAction(REQUEST_QUICK_LOG_CRAMPS, ACTION_QUICK_LOG_CRAMPS, date, test))
                .addAction(0, context.getString(R.string.notif_action_tired), quickLogAction(REQUEST_QUICK_LOG_TIRED, ACTION_QUICK_LOG_TIRED, date, test))
                .addAction(0, context.getString(R.string.notif_action_low_motivation), quickLogAction(REQUEST_QUICK_LOG_UNMOTIVATED, ACTION_QUICK_LOG_UNMOTIVATED, date, test))
        }
        post(
            id = ID_WELLBEING,
            notification = notification.build(),
        )
    }

    fun cancelWellbeingReminder() {
        manager.cancel(ID_WELLBEING)
    }

    fun showPillReminder(day: PillPackDay, date: LocalDate, discreet: Boolean = true, test: Boolean = false) {
        val copy = selectNotificationCopy(ReminderNotificationSpec.Pill(day), discreet)
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val taken = PendingIntent.getBroadcast(
            context,
            REQUEST_PILL_TAKEN,
            Intent(context, ReminderReceiver::class.java)
                .setAction(ACTION_PILL_TAKEN)
                .putExtra(EXTRA_DATE, date.toString())
                .putExtra(EXTRA_TEST, test),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        post(
            id = ID_PILL,
            notification = builder(CHANNEL_PILL, open)
                .setContentTitle(context.resolve(copy.title))
                .setContentText(context.resolve(copy.text))
                .addAction(0, context.resolve(copy.pillActionLabel ?: text(R.string.notif_done)), taken)
                .build(),
        )
    }

    fun cancelPillReminder() {
        manager.cancel(ID_PILL)
    }

    fun showMethodReminder(
        notice: BirthControlNotice,
        date: LocalDate,
        method: BirthControlMethod,
        discreet: Boolean = true,
        leadDays: Int = 0,
        @StringRes device: Int = 0,
        missedOn: LocalDate? = null,
        test: Boolean = false,
    ) {
        val copy = selectNotificationCopy(
            ReminderNotificationSpec.Method(notice, leadDays, device, missedOn),
            discreet,
        )
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val done = PendingIntent.getBroadcast(
            context,
            REQUEST_METHOD_DONE,
            Intent(context, ReminderReceiver::class.java)
                .setAction(ACTION_METHOD_DONE)
                .putExtra(EXTRA_DATE, date.toString())
                .putExtra(EXTRA_METHOD, method.name)
                .putExtra(EXTRA_TEST, test),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        post(
            id = ID_METHOD,
            notification = builder(CHANNEL_METHOD, open)
                .setContentTitle(context.resolve(copy.title))
                .setContentText(context.resolve(copy.text))
                .addAction(0, context.resolve(copy.pillActionLabel ?: text(R.string.notif_done)), done)
                .build(),
        )
    }

    fun cancelMethodReminder() {
        manager.cancel(ID_METHOD)
    }

    fun showTemperatureReminder(discreet: Boolean = true) {
        val copy = selectNotificationCopy(ReminderNotificationSpec.Temperature, discreet)
        val open = Intent(context, MainActivity::class.java)
            .setAction(ACTION_LOG_TODAY)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        post(
            id = ID_TEMPERATURE,
            notification = builder(CHANNEL_TEMPERATURE, open)
                .setContentTitle(context.resolve(copy.title))
                .setContentText(context.resolve(copy.text))
                .build(),
        )
    }

    fun cancelTemperatureReminder() {
        manager.cancel(ID_TEMPERATURE)
    }

    fun showPartnerHeadsUp(partnerName: String?, discreet: Boolean = false) {
        val copy = selectNotificationCopy(ReminderNotificationSpec.PartnerHeadsUp(partnerName), discreet)
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        post(
            id = ID_PARTNER,
            notification = builder(CHANNEL_PARTNER, open)
                .setContentTitle(context.resolve(copy.title))
                .setContentText(context.resolve(copy.text))
                .build(),
        )
    }

    fun cancelPartnerHeadsUp() {
        manager.cancel(ID_PARTNER)
    }

    fun showBackupFailed(discreet: Boolean = true) {
        val copy = selectNotificationCopy(ReminderNotificationSpec.BackupFailed, discreet)
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        post(
            id = ID_BACKUP,
            notification = builder(CHANNEL_BACKUP, open)
                .setContentTitle(context.resolve(copy.title))
                .setContentText(context.resolve(copy.text))
                .build(),
        )
    }

    fun cancelBackupFailed() {
        manager.cancel(ID_BACKUP)
    }

    /**
     * Instead of a reminder while the data can't be opened. Always the same one. It can't know whether discreet
     * notifications are on, so it says nothing about periods, pills or pregnancy.
     */
    fun showDataLocked() {
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val text = context.getString(R.string.notif_data_locked_text)
        post(
            id = ID_DATA_LOCKED,
            notification = builder(CHANNEL_DATA_LOCKED, open)
                .setContentTitle(context.getString(R.string.notif_data_locked_title))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .build(),
        )
    }

    fun cancelDataLocked() {
        manager.cancel(ID_DATA_LOCKED)
    }

    fun cancelTrackerReminders() {
        manager.cancel(ID_DAILY)
        manager.cancel(ID_PERIOD)
        manager.cancel(ID_FERTILE)
        manager.cancel(ID_WELLBEING)
        manager.cancel(ID_PILL)
        manager.cancel(ID_METHOD)
        manager.cancel(ID_TEMPERATURE)
    }

    fun cancelAll() {
        manager.cancelAll()
    }

    private fun quickLogAction(requestCode: Int, action: String, date: LocalDate, test: Boolean): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, ReminderReceiver::class.java)
                .setAction(action)
                .putExtra(EXTRA_DATE, date.toString())
                .putExtra(EXTRA_TEST, test),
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
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(R.string.notif_you_have_a_reminder))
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
        const val ACTION_METHOD_DONE = "com.solene.app.action.METHOD_DONE"
        const val EXTRA_DATE = "com.solene.app.extra.DATE"
        const val EXTRA_METHOD = "com.solene.app.extra.METHOD"
        const val EXTRA_TEST = "com.solene.app.extra.TEST"
        private const val CHANNEL_PILL = "pill"
        private const val ID_PILL = 4
        private const val CHANNEL_METHOD = "birth_control"
        private const val ID_METHOD = 7
        private const val CHANNEL_TEMPERATURE = "temperature"
        private const val ID_TEMPERATURE = 8
        private const val CHANNEL_FERTILE = "fertile_days"
        private const val ID_FERTILE = 9
        private const val REQUEST_METHOD_DONE = 105
        private const val CHANNEL_PARTNER = "partner_heads_up"
        private const val ID_PARTNER = 5
        private const val CHANNEL_BACKUP = "automatic_backup"
        private const val ID_BACKUP = 10
        private const val CHANNEL_DATA_LOCKED = "data_locked"
        private const val ID_DATA_LOCKED = 11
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
    data class FertileDays(val until: LocalDate) : ReminderNotificationSpec
    data class Wellbeing(val copy: WellbeingNotificationCopy) : ReminderNotificationSpec
    data class Pill(val day: PillPackDay) : ReminderNotificationSpec
    data class Method(
        val notice: BirthControlNotice,
        val leadDays: Int = 0,
        @StringRes val device: Int = 0,
        /** The day it was due, once that has passed. */
        val missedOn: LocalDate? = null,
    ) : ReminderNotificationSpec
    data object Temperature : ReminderNotificationSpec
    data class PartnerHeadsUp(val partnerName: String?) : ReminderNotificationSpec
    data object BackupFailed : ReminderNotificationSpec
}

enum class BirthControlNotice {
    PATCH_CHANGE,
    PATCH_OUT,
    RING_IN,
    RING_OUT,
    SHOT_SOON,
    SHOT_TODAY,
    REPLACEMENT_SOON,
    REPLACEMENT_TODAY,
}

internal data class NotificationCopy(
    val title: ResText,
    val text: ResText,
    val includeWellbeingActions: Boolean = false,
    val pillActionLabel: ResText? = null,
)

private val neutralTitle = text(R.string.app_name)
private val checkIn = text(R.string.notif_check_in)
private val reminder = text(R.string.notif_you_have_a_reminder)
private val done = text(R.string.notif_done)

/** Selects neutral copy when [discreet] is on, or the full reminder text when off. */
internal fun selectNotificationCopy(
    spec: ReminderNotificationSpec,
    discreet: Boolean,
): NotificationCopy = when (spec) {
    ReminderNotificationSpec.Daily -> if (discreet) {
        NotificationCopy(title = neutralTitle, text = checkIn)
    } else {
        NotificationCopy(
            title = text(R.string.notif_log_today_title),
            text = text(R.string.notif_log_today_text),
        )
    }
    is ReminderNotificationSpec.Period -> if (discreet) {
        NotificationCopy(title = neutralTitle, text = reminder)
    } else {
        val days = ChronoUnit.DAYS.between(spec.today, spec.nextPeriod).toInt()
        val title = when {
            days > 1 -> plural(R.plurals.notif_period_in_days, days, days)
            days == 1 -> text(R.string.notif_period_tomorrow)
            else -> text(R.string.notif_period_today)
        }
        val predicted = spec.nextPeriod.format(DateTimeFormatter.ofPattern("MMM d"))
        NotificationCopy(
            title = title,
            text = text(R.string.notif_period_predicted, predicted),
        )
    }
    is ReminderNotificationSpec.FertileDays -> if (discreet) {
        NotificationCopy(title = neutralTitle, text = reminder)
    } else {
        NotificationCopy(
            title = text(R.string.notif_fertile_title),
            text = text(R.string.notif_fertile_text, spec.until.format(DateTimeFormatter.ofPattern("MMM d"))),
        )
    }
    ReminderNotificationSpec.BackupFailed -> if (discreet) {
        NotificationCopy(title = neutralTitle, text = text(R.string.notif_backup_failed_discreet))
    } else {
        NotificationCopy(title = text(R.string.notif_backup_failed_title), text = text(R.string.notif_backup_failed_text))
    }
    is ReminderNotificationSpec.Wellbeing -> if (discreet) {
        NotificationCopy(title = neutralTitle, text = checkIn, includeWellbeingActions = false)
    } else {
        NotificationCopy(
            title = spec.copy.title,
            text = spec.copy.text,
            includeWellbeingActions = true,
        )
    }
    is ReminderNotificationSpec.Pill -> if (discreet) {
        NotificationCopy(title = neutralTitle, text = reminder, pillActionLabel = done)
    } else {
        NotificationCopy(
            title = text(R.string.notif_pill_title),
            text = text(R.string.notif_pill_text, spec.day.number, spec.day.activeDays),
            pillActionLabel = text(R.string.notif_taken),
        )
    }
    is ReminderNotificationSpec.Method -> if (discreet) {
        NotificationCopy(title = neutralTitle, text = reminder, pillActionLabel = done)
    } else {
        val copy = methodCopy(spec)
        if (spec.missedOn == null) copy
        else copy.copy(text = text(R.string.notif_was_due, spec.missedOn.format(DateTimeFormatter.ofPattern("MMM d"))))
    }
    ReminderNotificationSpec.Temperature -> if (discreet) {
        NotificationCopy(title = neutralTitle, text = checkIn)
    } else {
        NotificationCopy(title = text(R.string.notif_temp_title), text = text(R.string.notif_temp_text))
    }
    is ReminderNotificationSpec.PartnerHeadsUp -> if (discreet) {
        NotificationCopy(title = neutralTitle, text = reminder)
    } else {
        val name = spec.partnerName?.trim()?.takeIf { it.isNotEmpty() }
        NotificationCopy(
            title = text(R.string.notif_heads_up),
            text = if (name == null) text(R.string.notif_partner_default) else text(R.string.notif_partner_named, name),
        )
    }
}

private fun methodCopy(spec: ReminderNotificationSpec.Method): NotificationCopy {
    val action = done
    return when (spec.notice) {
        BirthControlNotice.PATCH_CHANGE -> NotificationCopy(
            title = text(R.string.notif_patch_change_title),
            text = text(R.string.notif_patch_change_text),
            pillActionLabel = action,
        )
        BirthControlNotice.PATCH_OUT -> NotificationCopy(
            title = text(R.string.notif_patch_out_title),
            text = text(R.string.notif_patch_out_text),
            pillActionLabel = action,
        )
        BirthControlNotice.RING_IN -> NotificationCopy(
            title = text(R.string.notif_ring_in_title),
            text = text(R.string.notif_ring_in_text),
            pillActionLabel = action,
        )
        BirthControlNotice.RING_OUT -> NotificationCopy(
            title = text(R.string.notif_ring_out_title),
            text = text(R.string.notif_ring_out_text),
            pillActionLabel = action,
        )
        BirthControlNotice.SHOT_SOON -> NotificationCopy(
            title = text(R.string.notif_shot_title),
            text = plural(R.plurals.notif_due_in, spec.leadDays, spec.leadDays),
            pillActionLabel = action,
        )
        BirthControlNotice.SHOT_TODAY -> NotificationCopy(
            title = text(R.string.notif_shot_today_title),
            text = text(R.string.notif_shot_today_text),
            pillActionLabel = action,
        )
        BirthControlNotice.REPLACEMENT_SOON -> NotificationCopy(
            title = text(R.string.notif_replacement_title),
            text = plural(R.plurals.notif_replacement_due, spec.leadDays, text(spec.device), spec.leadDays),
            pillActionLabel = action,
        )
        BirthControlNotice.REPLACEMENT_TODAY -> NotificationCopy(
            title = text(R.string.notif_replacement_today_title),
            text = text(R.string.notif_replacement_today, text(spec.device)),
            pillActionLabel = action,
        )
    }
}
