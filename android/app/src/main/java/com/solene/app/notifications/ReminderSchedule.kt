package com.solene.app.notifications

import com.solene.app.data.datastore.UserProfile
import com.solene.app.data.partner.PartnerRole
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/** When reminders fire; kept free of Android types so it can be unit-tested. */
object ReminderSchedule {
    /** How long before the period a partner gets the heads-up. */
    const val PARTNER_HEADS_UP_DAYS_BEFORE = 3

    /**
     * Real alarms stay off before onboarding, while a simulated date is set, and in partner
     * mode, which hides the reminder switches and has no logging of its own.
     */
    fun remindersActive(profile: UserProfile, role: PartnerRole = PartnerRole.TRACKER): Boolean =
        profile.onboardingCompleted && profile.simulatedDate == null && role != PartnerRole.PARTNER

    /**
     * The moment to plan from. During a pause that's just before the day it ends, so the reminders
     * come back that day by themselves.
     */
    fun planFrom(now: ZonedDateTime, pausedUntil: LocalDate?): ZonedDateTime =
        pausedUntil?.atStartOfDay(now.zone)?.minusNanos(1) ?: now

    /**
     * The period reminder comes once per cycle. When the expected date moved by
     * [PERIOD_REMINDER_MOVE_DAYS] or more since then, a measured late ovulation for example, one more may come.
     */
    fun periodReminderSent(profile: UserProfile, cycleStart: LocalDate?, nextPeriod: LocalDate?): Boolean {
        if (cycleStart == null || cycleStart != profile.periodReminderSentFor) return false
        val announced = profile.periodReminderSentDate ?: return true
        return nextPeriod == null || abs(ChronoUnit.DAYS.between(announced, nextPeriod)) < PERIOD_REMINDER_MOVE_DAYS
    }

    const val PERIOD_REMINDER_MOVE_DAYS = 5

    /** The next time-of-day [time] strictly after [now]. */
    fun nextDaily(now: ZonedDateTime, time: LocalTime): ZonedDateTime {
        val today = now.toLocalDate().atTime(time).atZone(now.zone)
        return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(time).atZone(now.zone)
    }

    /** [daysBefore] days before [nextPeriod] at [time], or null once that has passed. */
    fun periodReminder(now: ZonedDateTime, nextPeriod: LocalDate?, time: LocalTime, daysBefore: Int): ZonedDateTime? {
        if (nextPeriod == null) return null
        val at = nextPeriod.minusDays(daysBefore.toLong()).atTime(time).atZone(now.zone)
        return at.takeIf { it.isAfter(now) }
    }

    /**
     * [new], or the [old] plan when it was made in another time zone, is still ahead and comes first.
     * After flying east tonight's time has already passed here, so [new] would skip tonight.
     */
    fun afterFlight(old: ZonedDateTime?, new: ZonedDateTime?, now: ZonedDateTime): ZonedDateTime? =
        old?.takeIf { it.zone != now.zone && it.isAfter(now) && (new == null || it.isBefore(new)) } ?: new

    /**
     * The time a passed reminder is about, or null once it comes too late to be of use.
     * After days without any alarm (phone off) the daily ones are about the newest day that was missed.
     */
    fun late(action: String, planned: ZonedDateTime, now: ZonedDateTime): ZonedDateTime? {
        val at = when (action) {
            ReminderScheduler.ACTION_DAILY,
            ReminderScheduler.ACTION_WELLBEING,
            ReminderScheduler.ACTION_PILL,
            ReminderScheduler.ACTION_TEMPERATURE,
            -> planned.plusDays(ChronoUnit.DAYS.between(planned, now))
            else -> planned
        }
        val useful = when (action) {
            ReminderScheduler.ACTION_TEMPERATURE -> !now.isAfter(at.plusHours(1))
            ReminderScheduler.ACTION_PILL -> !now.isAfter(at.plusHours(24))
            ReminderScheduler.ACTION_METHOD -> !now.isAfter(at.plusDays(7))
            else -> at.withZoneSameInstant(now.zone).toLocalDate() == now.toLocalDate()
        }
        return at.takeIf { useful }
    }
}

/** The reminder time as stored in preferences, e.g. "08:00 AM". */
object ReminderTime {
    val DEFAULT: LocalTime = LocalTime.of(8, 0)
    val WELLBEING_DEFAULT: LocalTime = LocalTime.of(19, 0)
    val PILL_DEFAULT: LocalTime = LocalTime.of(21, 0)
    val METHOD_DEFAULT: LocalTime = LocalTime.of(9, 0)
    val TEMPERATURE_DEFAULT: LocalTime = LocalTime.of(7, 0)
    private val stored = DateTimeFormatter.ofPattern("hh:mm a", Locale.US)

    fun parse(text: String, default: LocalTime = DEFAULT): LocalTime {
        val trimmed = text.trim()
        return runCatching { LocalTime.parse(trimmed.uppercase(Locale.US), stored) }
            .recoverCatching { LocalTime.parse(trimmed) }
            .getOrDefault(default)
    }

    fun format(time: LocalTime): String = time.format(stored)
}
