package com.solene.app.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.healthconnect.HealthConnectRepository
import com.solene.app.data.healthconnect.TodayActivity
import com.solene.app.data.datastore.partnerHeadsUpDiscreet
import com.solene.app.data.partner.PartnerStore
import com.solene.app.data.datastore.partnerHeadsUpTarget
import com.solene.app.data.datastore.partnerPeriodHeadsUp
import com.solene.app.data.partner.PartnerRole
import com.solene.app.domain.repository.CycleRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps one alarm per reminder in step with the settings and the latest
 * prediction. Alarms are inexact but allowed in Doze, so no exact-alarm
 * permission is needed; a reminder can arrive a few minutes late.
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userPrefs: UserPreferencesRepository,
    private val cycleRepository: CycleRepository,
    private val notifications: ReminderNotifications,
    private val clock: Clock,
    private val healthConnect: HealthConnectRepository,
    private val partnerStore: PartnerStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val alarmManager: AlarmManager = context.getSystemService(AlarmManager::class.java)

    /** Reschedules whenever settings, partner state or logged data change, for as long as the process lives. */
    fun start() {
        notifications.createChannels()
        scope.launch {
            combine(
                cycleRepository.updates,
                partnerStore.settings.map { it.role to it.paired }.distinctUntilChanged(),
                partnerStore.previewActive.distinctUntilChanged(),
            ) { _, _, _ -> }.collectLatest { reschedule() }
        }
    }

    suspend fun reschedule(now: ZonedDateTime = ZonedDateTime.now(clock)) {
        cycleRepository.updates.first()
        val profile = userPrefs.userProfile.first()
        val partner = partnerStore.settings.first()
        val isPartner = partner.role == PartnerRole.PARTNER
        val preview = partnerStore.previewActive.first()
        val time = ReminderTime.parse(profile.reminderTime)
        val active = ReminderSchedule.remindersActive(profile, partner.role)
        if (isPartner) notifications.cancelTrackerReminders()

        setAlarm(
            ACTION_DAILY,
            REQUEST_DAILY,
            if (active && profile.reminderEnabled) ReminderSchedule.nextDaily(now, time) else null,
        )
        val sentThisCycle = currentCycleStart()?.let { it == profile.periodReminderSentFor } == true
        val periodPaused = profile.activePregnancy != null
        setAlarm(
            ACTION_PERIOD,
            REQUEST_PERIOD,
            if (active && profile.periodReminderEnabled && !periodPaused && !sentThisCycle) {
                ReminderSchedule.periodReminder(now, cycleRepository.getFertilityStatus().predictedNextPeriod, time)
            } else {
                null
            },
        )
        val wellbeingTime = ReminderTime.parse(profile.wellbeingCheckTime, ReminderTime.WELLBEING_DEFAULT)
        setAlarm(
            ACTION_WELLBEING,
            REQUEST_WELLBEING,
            if (active && !periodPaused && profile.wellbeingCheckEnabled && profile.hasWellbeingGoal) {
                ReminderSchedule.nextDaily(now, wellbeingTime)
            } else {
                null
            },
        )
        val pillTime = ReminderTime.parse(profile.pillReminderTime, ReminderTime.PILL_DEFAULT)
        // ponytail: fires every day and stays quiet on break days, instead of working out the next active day.
        setAlarm(
            ACTION_PILL,
            REQUEST_PILL,
            if (active && !periodPaused && profile.pillReminderEnabled && profile.pillPackStart != null) {
                ReminderSchedule.nextDaily(now, pillTime)
            } else {
                null
            },
        )
        val partnerHeadsUpActive = isPartner && partner.paired && !preview && context.partnerPeriodHeadsUp.first()
        if (!partnerHeadsUpActive) notifications.cancelPartnerHeadsUp()
        schedulePartnerHeadsUp(context.partnerHeadsUpTarget.first().nextPeriod, partnerHeadsUpActive)
    }

    /** The partner's heads-up. Uses the real time, not the simulated date, and doesn't need tracker onboarding. */
    fun schedulePartnerHeadsUp(nextPeriod: LocalDate?, enabled: Boolean) {
        setAlarm(ACTION_PARTNER_HEADS_UP, REQUEST_PARTNER_HEADS_UP, partnerHeadsUpAt(ZonedDateTime.now(), nextPeriod, enabled))
    }

    /** Developer test: the normal daily reminder through the receiver, about a minute from now. */
    fun scheduleTestDailyReminder() {
        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST_TEST_DAILY,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_TEST_DAILY),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + 60_000L,
            pending,
        )
    }

    fun cancelTestDailyReminder() {
        setAlarm(ACTION_TEST_DAILY, REQUEST_TEST_DAILY, null)
    }

    /** Posts the reminder for a fired alarm unless it was turned off or is no longer needed. */
    suspend fun onAlarm(action: String) {
        cycleRepository.updates.first()
        val profile = userPrefs.userProfile.first()
        val partner = partnerStore.settings.first()
        val isPartner = partner.role == PartnerRole.PARTNER
        val preview = partnerStore.previewActive.first()
        if (action == ACTION_TEST_DAILY) {
            notifications.showDailyReminder(discreet = profile.discreetNotifications)
            return
        }
        if (action == ACTION_PARTNER_HEADS_UP) {
            if (isPartner && partner.paired && !preview && context.partnerPeriodHeadsUp.first()) {
                notifications.showPartnerHeadsUp(
                    context.partnerHeadsUpTarget.first().name,
                    discreet = context.partnerHeadsUpDiscreet.first(),
                )
            }
            return
        }
        if (!ReminderSchedule.remindersActive(profile, partner.role)) return
        when (action) {
            ACTION_DAILY -> {
                val alreadyLogged = cycleRepository.getTodayCycleDay()?.hasData() == true
                if (profile.reminderEnabled && !alreadyLogged) {
                    notifications.showDailyReminder(discreet = profile.discreetNotifications)
                }
            }
            ACTION_PERIOD -> {
                val nextPeriod = cycleRepository.getFertilityStatus().predictedNextPeriod
                val cycleStart = currentCycleStart()
                // A later prediction can move the alarm forward again within the same cycle.
                if (profile.periodReminderEnabled && profile.activePregnancy == null && nextPeriod != null && cycleStart != profile.periodReminderSentFor) {
                    notifications.showPeriodReminder(
                        nextPeriod = nextPeriod,
                        today = LocalDate.now(clock),
                        discreet = profile.discreetNotifications,
                    )
                    cycleStart?.let { userPrefs.markPeriodReminderSent(it) }
                }
            }
            ACTION_WELLBEING -> {
                // Dismissing the Home card covers the notification too, even when the alarm lands after it.
                if (profile.activePregnancy != null || profile.wellbeingDismissedDate == LocalDate.now(clock)) return
                val todayDay = cycleRepository.getTodayCycleDay()
                val activity = if (
                    profile.wellbeingCheckEnabled &&
                    profile.hasWellbeingGoal &&
                    !shouldSkipWellbeingCheck(todayDay)
                ) {
                    healthConnect.readTodayActivity(background = true)
                } else {
                    TodayActivity()
                }
                val phase = wellbeingPhase(todayDay, cycleRepository.getFertilityStatus().phase)
                evaluateEveningCheck(
                    enabled = profile.wellbeingCheckEnabled,
                    stepGoal = effectiveGoal(profile.stepGoal, phase, profile.wellbeingMultipliers),
                    today = todayDay,
                    stepsToday = activity.steps,
                    calorieGoal = effectiveGoal(profile.activeCalorieGoal, phase, profile.wellbeingMultipliers),
                    caloriesToday = activity.activeKcal,
                )?.let { notifications.showWellbeingReminder(it, profile.discreetNotifications, LocalDate.now(clock)) }
            }
            ACTION_PILL -> {
                val today = LocalDate.now(clock)
                val start = profile.pillPackStart ?: return
                val day = pillPackDay(start, profile.pillActiveDays, profile.pillBreakDays, today) ?: return
                if (profile.pillReminderEnabled && profile.activePregnancy == null && day.isActive && today.toString() !in profile.pillTakenDates) {
                    notifications.showPillReminder(day, today, discreet = profile.discreetNotifications)
                }
            }
        }
    }

    private fun currentCycleStart(): LocalDate? =
        cycleRepository.getCurrentCycleDayNumber()?.let { LocalDate.now(clock).minusDays(it - 1L) }

    private fun setAlarm(action: String, requestCode: Int, at: ZonedDateTime?) {
        val pending = PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, ReminderReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (at == null) {
            alarmManager.cancel(pending)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(), pending)
        }
    }

    companion object {
        const val ACTION_DAILY = "com.solene.app.action.DAILY_REMINDER"
        const val ACTION_PERIOD = "com.solene.app.action.PERIOD_REMINDER"
        const val ACTION_WELLBEING = "com.solene.app.action.WELLBEING_CHECK"
        const val ACTION_PILL = "com.solene.app.action.PILL_REMINDER"
        const val ACTION_PARTNER_HEADS_UP = "com.solene.app.action.PARTNER_HEADS_UP"
        const val ACTION_TEST_DAILY = "com.solene.app.action.TEST_DAILY_REMINDER"
        private const val REQUEST_TEST_DAILY = 6
        private const val REQUEST_PILL = 4
        private const val REQUEST_PARTNER_HEADS_UP = 5
        private const val REQUEST_DAILY = 1
        private const val REQUEST_PERIOD = 2
        private const val REQUEST_WELLBEING = 3
    }
}
