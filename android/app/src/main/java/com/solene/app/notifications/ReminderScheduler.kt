package com.solene.app.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import com.solene.app.R
import com.solene.app.data.datastore.UserProfile
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.healthconnect.HealthConnectRepository
import com.solene.app.data.healthconnect.TodayActivity
import com.solene.app.data.datastore.partnerHeadsUpDiscreet
import com.solene.app.data.partner.PartnerStore
import com.solene.app.data.datastore.partnerPeriodHeadsUp
import com.solene.app.data.partner.PartnerRole
import com.solene.app.domain.model.BirthControlMethod
import com.solene.app.domain.model.birthControlDoneToken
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
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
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
                // The partner's heads-up. Updates from the air, a QR code or pasted text all end up here.
                partnerStore.latestSnapshot.map { it?.period }.distinctUntilChanged(),
                context.partnerPeriodHeadsUp.distinctUntilChanged(),
            ) { _, _, _, _, _ -> }.collectLatest { reschedule() }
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
        val pillApplies = profile.birthControlMethod == null || profile.birthControlMethod == BirthControlMethod.PILL
        // ponytail: fires every day and stays quiet on break days, instead of working out the next active day.
        setAlarm(
            ACTION_PILL,
            REQUEST_PILL,
            if (active && !periodPaused && pillApplies && profile.pillReminderEnabled && profile.pillPackStart != null) {
                ReminderSchedule.nextDaily(now, pillTime)
            } else {
                null
            },
        )
        setAlarm(ACTION_METHOD, REQUEST_METHOD, if (active) methodAlarm(profile, now, periodPaused) else null)
        val temperatureTime = ReminderTime.parse(profile.temperatureReminderTime, ReminderTime.TEMPERATURE_DEFAULT)
        setAlarm(
            ACTION_TEMPERATURE,
            REQUEST_TEMPERATURE,
            if (active && !periodPaused && profile.temperatureReminderEnabled) {
                ReminderSchedule.nextDaily(now, temperatureTime)
            } else {
                null
            },
        )
        val partnerHeadsUpActive = isPartner && partner.paired && !preview && context.partnerPeriodHeadsUp.first()
        if (!partnerHeadsUpActive) notifications.cancelPartnerHeadsUp()
        // Uses the real time, not the simulated date, and doesn't need tracker onboarding.
        setAlarm(
            ACTION_PARTNER_HEADS_UP,
            REQUEST_PARTNER_HEADS_UP,
            partnerHeadsUpAt(ZonedDateTime.now(), partnerNextPeriod(), partnerHeadsUpActive),
        )
    }

    /** The predicted period in the partner's newest update. */
    private suspend fun partnerNextPeriod(): LocalDate? =
        partnerStore.latestSnapshot.first()?.period?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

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
                    partner.partnerName,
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
                val pillApplies = profile.birthControlMethod == null || profile.birthControlMethod == BirthControlMethod.PILL
                if (pillApplies && profile.pillReminderEnabled && profile.activePregnancy == null && day.isActive && today.toString() !in profile.pillTakenDates) {
                    notifications.showPillReminder(day, today, discreet = profile.discreetNotifications)
                }
            }
            ACTION_METHOD -> showMethodReminder(profile)
            ACTION_TEMPERATURE -> {
                if (profile.activePregnancy != null || !profile.temperatureReminderEnabled) return
                val logged = cycleRepository.getTodayCycleDay()?.temperature != null
                if (!logged) notifications.showTemperatureReminder(profile.discreetNotifications)
            }
        }
    }

    private fun methodAlarm(profile: UserProfile, now: ZonedDateTime, paused: Boolean): ZonedDateTime? {
        if (paused) return null
        fun at(text: String): LocalTime = ReminderTime.parse(text, ReminderTime.METHOD_DEFAULT)
        return when (profile.birthControlMethod) {
            null, BirthControlMethod.NONE, BirthControlMethod.PILL -> null
            BirthControlMethod.PATCH -> {
                val start = profile.patchStart
                if (!profile.patchReminderEnabled || start == null) null
                else nextPatchAlarm(now, start, at(profile.patchReminderTime))
            }
            BirthControlMethod.RING -> {
                val start = profile.ringStart
                if (!profile.ringReminderEnabled || start == null) null
                else nextRingAlarm(now, start, at(profile.ringReminderTime))
            }
            BirthControlMethod.SHOT -> {
                val anchor = profile.shotAnchor
                if (!profile.shotReminderEnabled || anchor == null) null
                else nextShotAlarm(now, anchor, profile.shotIntervalWeeks, at(profile.shotReminderTime))
            }
            BirthControlMethod.IMPLANT -> {
                val due = profile.implantReplaceDate
                if (!profile.implantReminderEnabled || due == null) null
                else nextDeviceAlarm(now, due, at(profile.implantReminderTime))
            }
            BirthControlMethod.HORMONAL_IUD, BirthControlMethod.COPPER_IUD -> {
                val due = profile.iudReplaceDate
                if (!profile.iudReminderEnabled || due == null) null
                else nextDeviceAlarm(now, due, at(profile.iudReminderTime))
            }
        }
    }

    private fun showMethodReminder(profile: UserProfile) {
        if (profile.activePregnancy != null) return
        val today = LocalDate.now(clock)
        val method = profile.birthControlMethod ?: return
        if (birthControlDoneToken(method, today) in profile.birthControlDone) return
        val discreet = profile.discreetNotifications
        when (method) {
            BirthControlMethod.NONE, BirthControlMethod.PILL -> Unit
            BirthControlMethod.PATCH -> {
                if (!profile.patchReminderEnabled) return
                val start = profile.patchStart ?: return
                val day = pillPackDay(start, PATCH_ACTIVE_DAYS, PATCH_BREAK_DAYS, today) ?: return
                val notice = when {
                    isPatchRemovalDay(day) -> BirthControlNotice.PATCH_OUT
                    isPatchChangeDay(day) -> BirthControlNotice.PATCH_CHANGE
                    else -> return
                }
                notifications.showMethodReminder(notice, today, method, discreet)
            }
            BirthControlMethod.RING -> {
                if (!profile.ringReminderEnabled) return
                val start = profile.ringStart ?: return
                val day = pillPackDay(start, RING_ACTIVE_DAYS, RING_BREAK_DAYS, today) ?: return
                val notice = when {
                    isRingRemovalDay(day) -> BirthControlNotice.RING_OUT
                    isRingInsertionDay(day) -> BirthControlNotice.RING_IN
                    else -> return
                }
                notifications.showMethodReminder(notice, today, method, discreet)
            }
            BirthControlMethod.SHOT -> {
                if (!profile.shotReminderEnabled) return
                val anchor = profile.shotAnchor ?: return
                val due = nextShotDue(anchor, profile.shotIntervalWeeks, today) ?: return
                val days = ChronoUnit.DAYS.between(today, due).toInt()
                val notice = when (days) {
                    0 -> BirthControlNotice.SHOT_TODAY
                    SHOT_LEAD_DAYS.toInt() -> BirthControlNotice.SHOT_SOON
                    else -> return
                }
                notifications.showMethodReminder(notice, today, method, discreet, leadDays = days)
            }
            BirthControlMethod.IMPLANT -> showReplacement(
                profile,
                today,
                method,
                profile.implantReminderEnabled,
                profile.implantReplaceDate,
                R.string.notif_device_implant,
            )
            BirthControlMethod.HORMONAL_IUD, BirthControlMethod.COPPER_IUD -> showReplacement(
                profile,
                today,
                method,
                profile.iudReminderEnabled,
                profile.iudReplaceDate,
                R.string.notif_device_iud,
            )
        }
    }

    private fun showReplacement(
        profile: UserProfile,
        today: LocalDate,
        method: BirthControlMethod,
        enabled: Boolean,
        due: LocalDate?,
        @StringRes device: Int,
    ) {
        if (!enabled || due == null || today.isAfter(due)) return
        val days = ChronoUnit.DAYS.between(today, due).toInt()
        val notice = when (days) {
            0 -> BirthControlNotice.REPLACEMENT_TODAY
            DEVICE_LEAD_DAYS.toInt() -> BirthControlNotice.REPLACEMENT_SOON
            else -> return
        }
        notifications.showMethodReminder(notice, today, method, profile.discreetNotifications, leadDays = days, device = device)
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
        const val ACTION_METHOD = "com.solene.app.action.METHOD_REMINDER"
        const val ACTION_TEMPERATURE = "com.solene.app.action.TEMPERATURE_REMINDER"
        const val ACTION_PARTNER_HEADS_UP = "com.solene.app.action.PARTNER_HEADS_UP"
        const val ACTION_TEST_DAILY = "com.solene.app.action.TEST_DAILY_REMINDER"
        private const val REQUEST_TEST_DAILY = 6
        private const val REQUEST_PILL = 4
        private const val REQUEST_METHOD = 7
        private const val REQUEST_TEMPERATURE = 8
        private const val REQUEST_PARTNER_HEADS_UP = 5
        private const val REQUEST_DAILY = 1
        private const val REQUEST_PERIOD = 2
        private const val REQUEST_WELLBEING = 3
    }
}
