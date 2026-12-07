package com.solene.app.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.solene.app.data.datastore.UserPreferencesRepository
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
                when (intent.action) {
                    ReminderNotifications.ACTION_QUICK_LOG_CRAMPS -> {
                        entryPoint.cycleRepository().mergeTodaySymptom(addPain = PainType.CRAMPS, date = date)
                        entryPoint.reminderNotifications().cancelWellbeingReminder()
                    }
                    ReminderNotifications.ACTION_QUICK_LOG_TIRED -> {
                        entryPoint.cycleRepository().mergeTodaySymptom(mood = Mood.TIRED, date = date)
                        entryPoint.reminderNotifications().cancelWellbeingReminder()
                    }
                    ReminderNotifications.ACTION_QUICK_LOG_UNMOTIVATED -> {
                        entryPoint.cycleRepository().mergeTodaySymptom(mood = Mood.UNMOTIVATED, date = date)
                        entryPoint.reminderNotifications().cancelWellbeingReminder()
                    }
                    ReminderNotifications.ACTION_PILL_TAKEN -> {
                        date?.let { entryPoint.userPreferences().markPillTaken(it) }
                        entryPoint.reminderNotifications().cancelPillReminder()
                    }
                    else -> {
                        val scheduler = entryPoint.reminderScheduler()
                        intent.action?.let { scheduler.onAlarm(it) }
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
