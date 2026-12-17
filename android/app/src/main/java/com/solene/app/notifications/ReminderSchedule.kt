package com.solene.app.notifications

import com.solene.app.data.datastore.UserProfile
import com.solene.app.data.partner.PartnerRole
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** When reminders fire; kept free of Android types so it can be unit-tested. */
object ReminderSchedule {
    const val PERIOD_REMINDER_DAYS_BEFORE = 3L

    /**
     * Real alarms stay off before onboarding, while a simulated date is set, and in partner
     * mode, which hides the reminder switches and has no logging of its own.
     */
    fun remindersActive(profile: UserProfile, role: PartnerRole = PartnerRole.TRACKER): Boolean =
        profile.onboardingCompleted && profile.simulatedDate == null && role != PartnerRole.PARTNER

    /** The next time-of-day [time] strictly after [now]. */
    fun nextDaily(now: ZonedDateTime, time: LocalTime): ZonedDateTime {
        val today = now.toLocalDate().atTime(time).atZone(now.zone)
        return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(time).atZone(now.zone)
    }

    /** [PERIOD_REMINDER_DAYS_BEFORE] days before [nextPeriod] at [time], or null once that has passed. */
    fun periodReminder(now: ZonedDateTime, nextPeriod: LocalDate?, time: LocalTime): ZonedDateTime? {
        if (nextPeriod == null) return null
        val at = nextPeriod.minusDays(PERIOD_REMINDER_DAYS_BEFORE).atTime(time).atZone(now.zone)
        return at.takeIf { it.isAfter(now) }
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
