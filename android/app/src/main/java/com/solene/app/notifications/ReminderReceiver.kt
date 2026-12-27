package com.solene.app.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.datastore.dataReadable
import com.solene.app.data.partner.PartnerRole
import com.solene.app.domain.model.storedBirthControlMethod
import com.solene.app.data.partner.PartnerStore
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import com.solene.app.domain.repository.CycleRepository
import com.solene.app.widget.CycleWidgetProvider
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Receives reminder alarms, notification quick-log actions, plus boot, clock,
 * time zone and app-update broadcasts, after which alarms have to be set again.
 */
class ReminderReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ReminderEntryPoint {
        fun reminderScheduler(): ReminderScheduler
        fun cycleRepository(): CycleRepository
        fun reminderNotifications(): ReminderNotifications
        fun userPreferences(): UserPreferencesRepository
        fun partnerStore(): PartnerStore
    }

    override fun onReceive(context: Context, intent: Intent) {
        val entryPoint = EntryPointAccessors
            .fromApplication(context.applicationContext, ReminderEntryPoint::class.java)
        val pending = goAsync()
        // The day the notification was posted for, so a tap after midnight still lands on it.
        val date = intent.getStringExtra(ReminderNotifications.EXTRA_DATE)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        CoroutineScope(Dispatchers.Default).launch {
            try {
                // The data can't be opened: one plain notice instead, and nothing is touched, so the alarms,
                // the planned times and the tapped notification are all still there once the key works again.
                if (!context.dataReadable()) {
                    entryPoint.reminderNotifications().showDataLocked()
                    return@launch
                }
                // Nothing gets logged on a partner's phone, or from a notification the tester posted.
                val canLog = !intent.getBooleanExtra(ReminderNotifications.EXTRA_TEST, false) &&
                    entryPoint.partnerStore().settings.first().role != PartnerRole.PARTNER
                when (intent.action) {
                    ReminderNotifications.ACTION_QUICK_LOG_CRAMPS -> {
                        if (canLog) entryPoint.cycleRepository().mergeTodaySymptom(addPain = PainType.CRAMPS, date = date)
                        entryPoint.reminderNotifications().cancelWellbeingReminder()
                    }
                    ReminderNotifications.ACTION_QUICK_LOG_TIRED -> {
                        if (canLog) entryPoint.cycleRepository().mergeTodaySymptom(mood = Mood.TIRED, date = date)
                        entryPoint.reminderNotifications().cancelWellbeingReminder()
                    }
                    ReminderNotifications.ACTION_QUICK_LOG_UNMOTIVATED -> {
                        if (canLog) entryPoint.cycleRepository().mergeTodaySymptom(mood = Mood.UNMOTIVATED, date = date)
                        entryPoint.reminderNotifications().cancelWellbeingReminder()
                    }
                    ReminderNotifications.ACTION_PILL_TAKEN -> {
                        if (canLog) date?.let { entryPoint.userPreferences().markPillTaken(it) }
                        entryPoint.reminderNotifications().cancelPillReminder()
                    }
                    ReminderNotifications.ACTION_METHOD_DONE -> {
                        val method = storedBirthControlMethod(
                            intent.getStringExtra(ReminderNotifications.EXTRA_METHOD),
                        )
                        if (canLog && method != null) {
                            date?.let { entryPoint.userPreferences().markBirthControlDone(method, it) }
                        }
                        entryPoint.reminderNotifications().cancelMethodReminder()
                    }
                    else -> {
                        val scheduler = entryPoint.reminderScheduler()
                        if (intent.action == ReminderScheduler.ACTION_TEST_DAILY) scheduler.showTestDailyReminder()
                        scheduler.reschedule()
                        // A clock or zone change moves "today" without touching the data the widget watches,
                        // and its midnight alarm was set in the old zone.
                        CycleWidgetProvider.requestUpdate(context)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
