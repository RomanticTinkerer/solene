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
import com.solene.app.data.insights.FERTILE_DAYS_BEFORE_OVULATION
import com.solene.app.data.insights.predictedOvulation
import com.solene.app.data.partner.PartnerStore
import com.solene.app.data.datastore.partnerPeriodHeadsUp
import com.solene.app.data.partner.PartnerRole
import com.solene.app.domain.model.BirthControlMethod
import com.solene.app.domain.model.birthControlDoneToken
import com.solene.app.domain.repository.CycleRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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
 *
 * The planned times are also written down. [reschedule] shows the ones that have passed before it
 * plans new ones, so a late alarm or a phone that was off doesn't lose a reminder.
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
    private val oneAtATime = Mutex()

    /** Action to planned time. Not in DataStore, where every change would run [reschedule] again. */
    private val planned = context.getSharedPreferences("planned_reminders", Context.MODE_PRIVATE)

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
            ) { _, _, _, _, _ -> }.conflate().collect { reschedule() }
        }
    }

    /** Shows the reminders whose time has come, then plans the next ones. */
    suspend fun reschedule() {
        cycleRepository.updates.first()
        // Always runs to the end. Stopped halfway, a reminder could show twice or never be planned again.
        withContext(NonCancellable) {
            oneAtATime.withLock {
                // The real time: reminders are off while a date is simulated. One reading for both steps,
                // so no planned time can fall in between.
                val now = ZonedDateTime.now()
                showPassed(now)
                planNext(now)
            }
        }
    }

    private suspend fun showPassed(now: ZonedDateTime) {
        planned.all.forEach { (action, text) ->
            val at = runCatching { ZonedDateTime.parse(text as String) }.getOrNull()
            if (at?.isAfter(now) == true) return@forEach
            try {
                at?.let { ReminderSchedule.late(action, it, now) }
                    ?.let { show(action, day = it.toLocalDate(), today = now.toLocalDate()) }
            } finally {
                planned.edit().remove(action).apply()
            }
        }
    }

    private suspend fun planNext(now: ZonedDateTime) {
        val profile = userPrefs.userProfile.first()
        val partner = partnerStore.settings.first()
        val isPartner = partner.role == PartnerRole.PARTNER
        val preview = partnerStore.previewActive.first()
        val active = ReminderSchedule.remindersActive(profile, partner.role)
        if (isPartner) notifications.cancelTrackerReminders()
        // Birth control reminders are planned from now, pause or not.
        val from = ReminderSchedule.planFrom(now, profile.remindersPausedUntil(now.toLocalDate()))

        setAlarm(
            ACTION_DAILY,
            REQUEST_DAILY,
            if (active && profile.reminderEnabled) ReminderSchedule.nextDaily(from, ReminderTime.parse(profile.reminderTime)) else null,
        )
        val sentThisCycle = currentCycleStart()?.let { it == profile.periodReminderSentFor } == true
        val periodPaused = profile.activePregnancy != null
        setAlarm(
            ACTION_PERIOD,
            REQUEST_PERIOD,
            if (active && profile.periodReminderEnabled && !periodPaused && !sentThisCycle) {
                ReminderSchedule.periodReminder(
                    from,
                    cycleRepository.getFertilityStatus().predictedNextPeriod,
                    ReminderTime.parse(profile.periodReminderTime),
                    profile.periodReminderDays,
                )
            } else {
                null
            },
        )
        val fertileStart = if (
            active && profile.fertileReminderEnabled && !periodPaused && currentCycleStart() != profile.fertileReminderSentFor
        ) {
            fertileStart()
        } else {
            null
        }
        setAlarm(
            ACTION_FERTILE,
            REQUEST_FERTILE,
            ReminderSchedule.periodReminder(from, fertileStart, ReminderTime.DEFAULT, daysBefore = 0),
        )
        val wellbeingTime = ReminderTime.parse(profile.wellbeingCheckTime, ReminderTime.WELLBEING_DEFAULT)
        setAlarm(
            ACTION_WELLBEING,
            REQUEST_WELLBEING,
            if (active && !periodPaused && profile.wellbeingCheckEnabled && profile.hasWellbeingGoal) {
                ReminderSchedule.nextDaily(from, wellbeingTime)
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
                ReminderSchedule.nextDaily(from, temperatureTime)
            } else {
                null
            },
        )
        val partnerHeadsUpActive = isPartner && partner.paired && !preview && context.partnerPeriodHeadsUp.first()
        if (!partnerHeadsUpActive) notifications.cancelPartnerHeadsUp()
        // Doesn't need tracker onboarding.
        setAlarm(
            ACTION_PARTNER_HEADS_UP,
            REQUEST_PARTNER_HEADS_UP,
            partnerHeadsUpAt(now, partnerNextPeriod(), partnerHeadsUpActive),
        )
    }

    /** The first estimated fertile day of this cycle, or null while Solene shows none. */
    private fun fertileStart(): LocalDate? =
        predictedOvulation(cycleRepository, LocalDate.now(clock))?.minusDays(FERTILE_DAYS_BEFORE_OVULATION)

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

    /** The alarm from [scheduleTestDailyReminder] has arrived. */
    suspend fun showTestDailyReminder() {
        notifications.showDailyReminder(discreet = userPrefs.userProfile.first().discreetNotifications)
    }

    /** Posts the reminder planned for [day] unless it was turned off or is no longer needed. */
    private suspend fun show(action: String, day: LocalDate, today: LocalDate) {
        val profile = userPrefs.userProfile.first()
        val partner = partnerStore.settings.first()
        val isPartner = partner.role == PartnerRole.PARTNER
        val preview = partnerStore.previewActive.first()
        if (action == ACTION_PARTNER_HEADS_UP) {
            // The newest update can have moved the period since this was planned.
            val stillDue = partnerNextPeriod()?.minusDays(ReminderSchedule.PARTNER_HEADS_UP_DAYS_BEFORE.toLong()) == day
            if (stillDue && isPartner && partner.paired && !preview && context.partnerPeriodHeadsUp.first()) {
                notifications.showPartnerHeadsUp(
                    partner.partnerName,
                    discreet = context.partnerHeadsUpDiscreet.first(),
                )
            }
            return
        }
        if (!ReminderSchedule.remindersActive(profile, partner.role)) return
        val birthControl = action == ACTION_PILL || action == ACTION_METHOD
        if (!birthControl && profile.remindersPausedUntil(today) != null) return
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
            ACTION_FERTILE -> {
                val cycleStart = currentCycleStart() ?: return
                // Once the estimate has moved, the new day gets its own reminder.
                if (profile.fertileReminderEnabled && profile.activePregnancy == null && cycleStart != profile.fertileReminderSentFor && fertileStart() == day) {
                    notifications.showFertileReminder(
                        until = day.plusDays(FERTILE_DAYS_BEFORE_OVULATION),
                        discreet = profile.discreetNotifications,
                    )
                    userPrefs.markFertileReminderSent(cycleStart)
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
                val start = profile.pillPackStart ?: return
                val pill = pillPackDay(start, profile.pillActiveDays, profile.pillBreakDays, day) ?: return
                val pillApplies = profile.birthControlMethod == null || profile.birthControlMethod == BirthControlMethod.PILL
                if (pillApplies && profile.pillReminderEnabled && profile.activePregnancy == null && pill.isActive && day.toString() !in profile.pillTakenDates) {
                    notifications.showPillReminder(pill, day, discreet = profile.discreetNotifications)
                }
            }
            ACTION_METHOD -> showMethodReminder(profile, day, today)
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

    /** Everything is about the [date] it was planned for. Only "in 3 days" counts from [today]. */
    private fun showMethodReminder(profile: UserProfile, date: LocalDate, today: LocalDate) {
        if (profile.activePregnancy != null) return
        val method = profile.birthControlMethod ?: return
        if (birthControlDoneToken(method, date) in profile.birthControlDone) return
        val discreet = profile.discreetNotifications
        when (method) {
            BirthControlMethod.NONE, BirthControlMethod.PILL -> Unit
            BirthControlMethod.PATCH -> {
                if (!profile.patchReminderEnabled) return
                val start = profile.patchStart ?: return
                val day = pillPackDay(start, PATCH_ACTIVE_DAYS, PATCH_BREAK_DAYS, date) ?: return
                val notice = when {
                    isPatchRemovalDay(day) -> BirthControlNotice.PATCH_OUT
                    isPatchChangeDay(day) -> BirthControlNotice.PATCH_CHANGE
                    else -> return
                }
                notifications.showMethodReminder(notice, date, method, discreet)
            }
            BirthControlMethod.RING -> {
                if (!profile.ringReminderEnabled) return
                val start = profile.ringStart ?: return
                val day = pillPackDay(start, RING_ACTIVE_DAYS, RING_BREAK_DAYS, date) ?: return
                val notice = when {
                    isRingRemovalDay(day) -> BirthControlNotice.RING_OUT
                    isRingInsertionDay(day) -> BirthControlNotice.RING_IN
                    else -> return
                }
                notifications.showMethodReminder(notice, date, method, discreet)
            }
            BirthControlMethod.SHOT -> {
                if (!profile.shotReminderEnabled) return
                val anchor = profile.shotAnchor ?: return
                val due = nextShotDue(anchor, profile.shotIntervalWeeks, date) ?: return
                val notice = when (ChronoUnit.DAYS.between(date, due)) {
                    0L -> BirthControlNotice.SHOT_TODAY
                    SHOT_LEAD_DAYS -> BirthControlNotice.SHOT_SOON
                    else -> return
                }
                val left = ChronoUnit.DAYS.between(today, due).toInt()
                notifications.showMethodReminder(notice, date, method, discreet, leadDays = left)
            }
            BirthControlMethod.IMPLANT -> showReplacement(
                profile,
                date,
                today,
                method,
                profile.implantReminderEnabled,
                profile.implantReplaceDate,
                R.string.notif_device_implant,
            )
            BirthControlMethod.HORMONAL_IUD, BirthControlMethod.COPPER_IUD -> showReplacement(
                profile,
                date,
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
        date: LocalDate,
        today: LocalDate,
        method: BirthControlMethod,
        enabled: Boolean,
        due: LocalDate?,
        @StringRes device: Int,
    ) {
        if (!enabled || due == null) return
        val notice = when (ChronoUnit.DAYS.between(date, due)) {
            0L -> BirthControlNotice.REPLACEMENT_TODAY
            DEVICE_LEAD_DAYS -> BirthControlNotice.REPLACEMENT_SOON
            else -> return
        }
        val left = ChronoUnit.DAYS.between(today, due).toInt()
        notifications.showMethodReminder(notice, date, method, profile.discreetNotifications, leadDays = left, device = device)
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
            planned.edit().remove(action).apply()
            alarmManager.cancel(pending)
        } else {
            planned.edit().putString(action, at.toString()).apply()
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(), pending)
        }
    }

    companion object {
        const val ACTION_DAILY = "com.solene.app.action.DAILY_REMINDER"
        const val ACTION_PERIOD = "com.solene.app.action.PERIOD_REMINDER"
        const val ACTION_FERTILE = "com.solene.app.action.FERTILE_REMINDER"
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
        private const val REQUEST_FERTILE = 9
        private const val REQUEST_PARTNER_HEADS_UP = 5
        private const val REQUEST_DAILY = 1
        private const val REQUEST_PERIOD = 2
        private const val REQUEST_WELLBEING = 3
    }
}
