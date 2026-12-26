package com.solene.app.notifications

import com.solene.app.data.datastore.UserProfile
import com.solene.app.domain.model.BirthControlMethod
import com.solene.app.domain.model.hidesFertilityEstimates
import com.solene.app.domain.model.resolvedBirthControlMethod
import com.solene.app.domain.model.storedBirthControlMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class BirthControlScheduleTest {

    private val zone = ZoneId.of("Asia/Kolkata")
    private val nine = LocalTime.of(9, 0)
    private val start = LocalDate.of(2026, 11, 1)

    private fun at(text: String) = ZonedDateTime.of(LocalDateTime.parse(text), zone)

    @Test
    fun patchChangeDaysFollowThe21On7OffCycle() {
        assertEquals(28, PATCH_ACTIVE_DAYS + PATCH_BREAK_DAYS)
        assertEquals(start, nextPatchChange(start, start))
        assertEquals(start.plusDays(7), nextPatchChange(start, start.plusDays(1)))
        assertEquals(start.plusDays(14), nextPatchChange(start, start.plusDays(8)))
        assertEquals(start.plusDays(14), nextPatchChange(start, start.plusDays(14)))
        // The day after the third change is the free week. The next change is when that week ends.
        assertEquals(start.plusDays(28), nextPatchChange(start, start.plusDays(15)))
        assertEquals(start.plusDays(28), nextPatchChange(start, start.plusDays(21)))
        assertEquals(start.plusDays(28), nextPatchChange(start, start.plusDays(27)))
        assertEquals(start, nextPatchChange(start, start.minusDays(10)))
    }

    @Test
    fun patchChangeCrossesTheNewYear() {
        val dec = LocalDate.of(2026, 12, 20)
        assertEquals(LocalDate.of(2026, 12, 27), nextPatchChange(dec, LocalDate.of(2026, 12, 21)))
        assertEquals(LocalDate.of(2027, 1, 17), nextPatchChange(dec, LocalDate.of(2027, 1, 4)))
    }

    @Test
    fun ringRemovalAndInsertionAlternateThroughTheFreeWeek() {
        assertEquals(28, RING_ACTIVE_DAYS + RING_BREAK_DAYS)
        assertEquals(start.plusDays(21), nextRingRemoval(start, start))
        assertEquals(start.plusDays(21), nextRingRemoval(start, start.plusDays(21)))
        assertEquals(start.plusDays(49), nextRingRemoval(start, start.plusDays(22)))
        assertEquals(start, nextRingInsertion(start, start))
        assertEquals(start.plusDays(28), nextRingInsertion(start, start.plusDays(1)))
        assertEquals(start.plusDays(28), nextRingInsertion(start, start.plusDays(21)))
        val dec = LocalDate.of(2026, 12, 20)
        assertEquals(LocalDate.of(2027, 1, 10), nextRingRemoval(dec, dec))
        assertEquals(LocalDate.of(2027, 1, 17), nextRingInsertion(dec, LocalDate.of(2026, 12, 21)))
    }

    @Test
    fun alarmsLandOnTheNextChangeRemovalOrInsertion() {
        assertEquals(at("2026-11-01T09:00"), nextPatchAlarm(at("2026-11-01T08:00"), start, nine))
        assertEquals(at("2026-11-08T09:00"), nextPatchAlarm(at("2026-11-01T10:00"), start, nine))
        assertEquals(at("2026-11-22T09:00"), nextPatchAlarm(at("2026-11-15T10:00"), start, nine))
        assertEquals(at("2026-11-22T09:00"), nextPatchAlarm(at("2026-11-22T08:00"), start, nine))
        assertEquals(at("2026-11-29T09:00"), nextPatchAlarm(at("2026-11-22T10:00"), start, nine))
        assertEquals(at("2026-11-01T09:00"), nextRingAlarm(at("2026-11-01T08:00"), start, nine))
        assertEquals(at("2026-11-22T09:00"), nextRingAlarm(at("2026-11-01T10:00"), start, nine))
        assertEquals(at("2026-11-29T09:00"), nextRingAlarm(at("2026-11-22T10:00"), start, nine))
    }

    @Test
    fun shotIsDueEveryIntervalAndCanUseACustomGap() {
        val anchor = LocalDate.of(2026, 1, 1)
        assertEquals(anchor, nextShotDue(anchor, 13, anchor))
        assertEquals(anchor.plusWeeks(13), nextShotDue(anchor, 13, anchor.plusDays(1)))
        assertEquals(anchor.plusWeeks(13), nextShotDue(anchor, 13, anchor.plusWeeks(13)))
        assertEquals(anchor.plusWeeks(26), nextShotDue(anchor, 13, anchor.plusWeeks(13).plusDays(1)))
        assertEquals(anchor.plusWeeks(2), nextShotDue(anchor, 2, anchor.plusDays(3)))
        val leap = LocalDate.of(2024, 2, 1)
        assertEquals(leap.plusWeeks(13), nextShotDue(leap, 13, leap.plusDays(1)))
        assertNull(nextShotDue(anchor, 0, anchor))
        assertNull(nextShotDue(anchor, 53, anchor))
    }

    @Test
    fun shotAndReplacementRemindBeforeTheDateAndOnIt() {
        val anchor = LocalDate.of(2026, 3, 2)
        assertEquals(LocalDate.of(2026, 6, 1), nextShotDue(anchor, 13, LocalDate.of(2026, 4, 1)))
        assertEquals(at("2026-05-29T09:00"), nextShotAlarm(at("2026-04-01T08:00"), anchor, 13, nine))
        assertEquals(at("2026-06-01T09:00"), nextShotAlarm(at("2026-05-29T09:00"), anchor, 13, nine))
        assertEquals(at("2026-08-28T09:00"), nextShotAlarm(at("2026-06-01T09:00"), anchor, 13, nine))

        val due = LocalDate.of(2026, 6, 1)
        assertEquals(due, nextReplacement(due, LocalDate.of(2026, 5, 1)))
        assertEquals(due, nextReplacement(due, due))
        assertNull(nextReplacement(due, due.plusDays(1)))
        assertEquals(at("2026-05-02T09:00"), nextDeviceAlarm(at("2026-04-01T08:00"), due, nine))
        assertEquals(at("2026-06-01T09:00"), dueReminder(at("2026-05-02T09:00"), due, DEVICE_LEAD_DAYS, nine))
        assertNull(nextDeviceAlarm(at("2026-06-01T09:00"), due, nine))
    }

    @Test
    fun replacementDateIsPlacementPlusYears() {
        assertEquals(LocalDate.of(2029, 3, 1), replacementFromPlacement(LocalDate.of(2026, 3, 1), 3))
        assertEquals(LocalDate.of(2025, 2, 28), replacementFromPlacement(LocalDate.of(2024, 2, 29), 1))
        assertNull(replacementFromPlacement(LocalDate.of(2026, 1, 1), 0))
        assertNull(replacementFromPlacement(LocalDate.of(2026, 1, 1), 16))
    }

    @Test
    fun oldSwitchKeepsFertilityHiddenUntilAMethodIsSaved() {
        assertNull(storedBirthControlMethod(null))
        assertNull(storedBirthControlMethod("nope"))
        assertEquals(BirthControlMethod.PILL, storedBirthControlMethod("pill"))
        assertNull(resolvedBirthControlMethod(null, oldSwitch = true, pillReminder = false))
        assertNull(resolvedBirthControlMethod(null, oldSwitch = false, pillReminder = true))
        assertEquals(BirthControlMethod.NONE, resolvedBirthControlMethod(null, oldSwitch = false, pillReminder = false))
        assertEquals(
            BirthControlMethod.NONE,
            resolvedBirthControlMethod(BirthControlMethod.NONE, oldSwitch = false, pillReminder = true),
        )
        assertTrue(hidesFertilityEstimates(null, oldSwitch = true))
        assertFalse(hidesFertilityEstimates(null, oldSwitch = false))
        assertTrue(hidesFertilityEstimates(BirthControlMethod.PILL, oldSwitch = false))
        assertTrue(hidesFertilityEstimates(BirthControlMethod.PATCH, oldSwitch = false))
        assertTrue(hidesFertilityEstimates(BirthControlMethod.RING, oldSwitch = false))
        assertTrue(hidesFertilityEstimates(BirthControlMethod.SHOT, oldSwitch = false))
        assertTrue(hidesFertilityEstimates(BirthControlMethod.IMPLANT, oldSwitch = false))
        assertTrue(hidesFertilityEstimates(BirthControlMethod.HORMONAL_IUD, oldSwitch = false))
        assertFalse(hidesFertilityEstimates(BirthControlMethod.COPPER_IUD, oldSwitch = true))
        assertFalse(hidesFertilityEstimates(BirthControlMethod.NONE, oldSwitch = true))
        assertEquals(
            BirthControlMethod.IMPLANT,
            resolvedBirthControlMethod(BirthControlMethod.IMPLANT, oldSwitch = true, pillReminder = false),
        )
    }

    @Test
    fun nextPillReminderSkipsTakenPillsAndBreakDays() {
        val profile = UserProfile(
            pillReminderEnabled = true,
            pillReminderTime = "09:00 PM",
            pillPackStart = LocalDate.of(2026, 12, 1),
        )
        fun next(day: Int, taken: Set<String> = emptySet()) = nextPillReminder(
            profile.copy(pillTakenDates = taken),
            LocalDate.of(2026, 12, day).atTime(12, 0).atZone(zone),
        )?.toLocalDate()
        assertEquals(LocalDate.of(2026, 12, 21), next(21))
        assertEquals(LocalDate.of(2026, 12, 29), next(22))
        assertEquals(LocalDate.of(2026, 12, 29), next(21, taken = setOf("2026-12-21")))
    }

    @Test
    fun startsFromBeforeTheLastPregnancyEndedDontCount() {
        val ended = com.solene.app.data.datastore.PregnancyRecord("p", "2025-03-01", "2025-12-06", endedDate = "2025-12-01")
        val profile = UserProfile(
            birthControlMethod = BirthControlMethod.PATCH,
            patchReminderEnabled = true,
            pillPackStart = LocalDate.of(2025, 1, 5),
            patchStart = LocalDate.of(2025, 1, 5),
            pregnancyRecords = listOf(ended),
        )
        assertNull(profile.currentPillStart)
        assertNull(profile.currentPatchStart)
        assertNull(nextMethodReminder(profile, at("2026-01-10T08:00")))
        val fresh = profile.copy(patchStart = LocalDate.of(2025, 12, 1))
        assertEquals(LocalDate.of(2025, 12, 1), fresh.currentPatchStart)
        // "I wasn't pregnant" removes the record, and the old start counts again.
        assertEquals(LocalDate.of(2025, 1, 5), profile.copy(pregnancyRecords = emptyList()).currentPatchStart)
    }
}
