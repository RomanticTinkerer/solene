package com.solene.app.notifications

import android.content.Context
import com.solene.app.data.datastore.savePartnerHeadsUpTarget
import dagger.hilt.android.EntryPointAccessors
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** The partner's heads-up goes out at 9:00, three days before the predicted period. */
private val PARTNER_HEADS_UP_TIME: LocalTime = LocalTime.of(9, 0)

/** When to fire the partner's heads-up, or null to leave it off. */
fun partnerHeadsUpAt(now: ZonedDateTime, nextPeriod: LocalDate?, enabled: Boolean): ZonedDateTime? =
    if (enabled) ReminderSchedule.periodReminder(now, nextPeriod, PARTNER_HEADS_UP_TIME) else null

/**
 * Call whenever a new snapshot arrives or the setting changes. Replaces any
 * earlier heads-up and keeps the name and date so it comes back after a reboot.
 */
suspend fun schedulePartnerPeriodHeadsUp(
    context: Context,
    partnerName: String?,
    nextPeriod: LocalDate?,
    enabled: Boolean,
) {
    val app = context.applicationContext
    app.savePartnerHeadsUpTarget(partnerName, nextPeriod)
    EntryPointAccessors.fromApplication(app, ReminderReceiver.ReminderEntryPoint::class.java)
        .reminderScheduler()
        .schedulePartnerHeadsUp(nextPeriod, enabled)
}
