package com.solene.app.notifications

import com.solene.app.data.datastore.UserProfile
import com.solene.app.domain.model.BirthControlMethod
import com.solene.app.domain.model.REPLACEMENT_YEAR_RANGE
import com.solene.app.domain.model.SHOT_WEEK_RANGE
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

const val PATCH_ACTIVE_DAYS = 21
const val PATCH_BREAK_DAYS = 7
const val RING_ACTIVE_DAYS = 21
const val RING_BREAK_DAYS = 7
const val SHOT_LEAD_DAYS = 3L
const val DEVICE_LEAD_DAYS = 30L

/** Day 1, 8 and 15. The patch-free week ends on the next day 1, which is the next change. */
fun isPatchChangeDay(day: PillPackDay): Boolean = day.isActive && (day.number - 1) % 7 == 0

/** First day of the patch-free week, when the patch comes off. */
fun isPatchRemovalDay(day: PillPackDay): Boolean = !day.isActive && day.breakNumber == 1

fun isRingInsertionDay(day: PillPackDay): Boolean = day.number == 1

/** First day of the ring-free week. */
fun isRingRemovalDay(day: PillPackDay): Boolean = !day.isActive && day.breakNumber == 1

fun nextPatchChange(start: LocalDate, from: LocalDate): LocalDate? =
    nextPackDate(start, PATCH_ACTIVE_DAYS, PATCH_BREAK_DAYS, from, ::isPatchChangeDay)

fun nextRingRemoval(start: LocalDate, from: LocalDate): LocalDate? =
    nextPackDate(start, RING_ACTIVE_DAYS, RING_BREAK_DAYS, from, ::isRingRemovalDay)

fun nextRingInsertion(start: LocalDate, from: LocalDate): LocalDate? =
    nextPackDate(start, RING_ACTIVE_DAYS, RING_BREAK_DAYS, from, ::isRingInsertionDay)

/**
 * Next shot on or after [from]. [anchor] is itself a due date, and later ones
 * fall every [intervalWeeks]. A past anchor moves forward by whole intervals.
 */
fun nextShotDue(anchor: LocalDate, intervalWeeks: Int, from: LocalDate): LocalDate? {
    if (intervalWeeks !in SHOT_WEEK_RANGE) return null
    val step = intervalWeeks * 7L
    if (!from.isAfter(anchor)) return anchor
    val between = ChronoUnit.DAYS.between(anchor, from)
    val steps = (between + step - 1) / step
    return anchor.plusDays(steps * step)
}

/** The date itself, until the day after it. */
fun nextReplacement(due: LocalDate, from: LocalDate): LocalDate? =
    due.takeUnless { from.isAfter(it) }

/** [placed] plus [years]. Null when [years] is outside the range the picker allows. */
fun replacementFromPlacement(placed: LocalDate, years: Int): LocalDate? =
    if (years in REPLACEMENT_YEAR_RANGE) placed.plusYears(years.toLong()) else null

/**
 * The early notice if that time is still ahead, otherwise the due day itself.
 * Null once the due time has passed.
 */
fun dueReminder(now: ZonedDateTime, due: LocalDate, leadDays: Long, time: LocalTime): ZonedDateTime? {
    val early = due.minusDays(leadDays).atTime(time).atZone(now.zone)
    if (early.isAfter(now)) return early
    val onDay = due.atTime(time).atZone(now.zone)
    return onDay.takeIf { it.isAfter(now) }
}

fun nextPatchAlarm(now: ZonedDateTime, start: LocalDate, time: LocalTime): ZonedDateTime? =
    nextMatchedAlarm(now, start, PATCH_ACTIVE_DAYS, PATCH_BREAK_DAYS, time) { day ->
        isPatchChangeDay(day) || isPatchRemovalDay(day)
    }

fun nextRingAlarm(now: ZonedDateTime, start: LocalDate, time: LocalTime): ZonedDateTime? =
    nextMatchedAlarm(now, start, RING_ACTIVE_DAYS, RING_BREAK_DAYS, time) { day ->
        isRingInsertionDay(day) || isRingRemovalDay(day)
    }

fun nextShotAlarm(now: ZonedDateTime, anchor: LocalDate, intervalWeeks: Int, time: LocalTime): ZonedDateTime? {
    val first = nextShotDue(anchor, intervalWeeks, now.toLocalDate()) ?: return null
    dueReminder(now, first, SHOT_LEAD_DAYS, time)?.let { return it }
    val following = nextShotDue(anchor, intervalWeeks, first.plusDays(1)) ?: return null
    return dueReminder(now, following, SHOT_LEAD_DAYS, time)
}

fun nextDeviceAlarm(now: ZonedDateTime, due: LocalDate, time: LocalTime): ZonedDateTime? =
    dueReminder(now, due, DEVICE_LEAD_DAYS, time)

private fun nextPackDate(
    start: LocalDate,
    activeDays: Int,
    breakDays: Int,
    from: LocalDate,
    match: (PillPackDay) -> Boolean,
): LocalDate? {
    if (activeDays < 1 || breakDays < 0) return null
    val length = activeDays + breakDays
    val begin = if (from.isBefore(start)) start else from
    for (i in 0 until length) {
        val date = begin.plusDays(i.toLong())
        val day = pillPackDay(start, activeDays, breakDays, date) ?: return null
        if (match(day)) return date
    }
    return null
}

private fun nextMatchedAlarm(
    now: ZonedDateTime,
    start: LocalDate,
    activeDays: Int,
    breakDays: Int,
    time: LocalTime,
    match: (PillPackDay) -> Boolean,
): ZonedDateTime? {
    val first = nextPackDate(start, activeDays, breakDays, now.toLocalDate(), match) ?: return null
    val at = first.atTime(time).atZone(now.zone)
    if (at.isAfter(now)) return at
    val next = nextPackDate(start, activeDays, breakDays, first.plusDays(1), match) ?: return null
    return next.atTime(time).atZone(now.zone)
}

/** When the reminder for a patch, ring, shot, implant or IUD comes next. Null when it's off or has no date. */
fun nextMethodReminder(profile: UserProfile, now: ZonedDateTime): ZonedDateTime? {
    fun at(text: String): LocalTime = ReminderTime.parse(text, ReminderTime.METHOD_DEFAULT)
    return when (profile.birthControlMethod) {
        null, BirthControlMethod.NONE, BirthControlMethod.PILL -> null
        BirthControlMethod.PATCH -> {
            val start = profile.currentPatchStart
            if (!profile.patchReminderEnabled || start == null) null
            else nextPatchAlarm(now, start, at(profile.patchReminderTime))
        }
        BirthControlMethod.RING -> {
            val start = profile.currentRingStart
            if (!profile.ringReminderEnabled || start == null) null
            else nextRingAlarm(now, start, at(profile.ringReminderTime))
        }
        BirthControlMethod.SHOT -> {
            val anchor = profile.currentShotAnchor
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

/** When the pill reminder comes next: the next pill day of the pack that isn't marked taken. */
fun nextPillReminder(profile: UserProfile, now: ZonedDateTime): ZonedDateTime? {
    val start = profile.currentPillStart?.takeIf { profile.pillReminderEnabled } ?: return null
    val first = ReminderSchedule.nextDaily(now, ReminderTime.parse(profile.pillReminderTime, ReminderTime.PILL_DEFAULT))
    return (0L..366L).asSequence().map(first::plusDays).firstOrNull {
        val date = it.toLocalDate()
        pillPackDay(start, profile.pillActiveDays, profile.pillBreakDays, date)?.isActive == true &&
            date.toString() !in profile.pillTakenDates
    }
}
