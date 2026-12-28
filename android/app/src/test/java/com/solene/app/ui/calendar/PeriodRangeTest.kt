package com.solene.app.ui.calendar

import com.solene.app.data.prediction.CycleHistory
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.PeriodProduct
import com.solene.app.domain.model.SexActivity
import com.solene.app.domain.model.Symptom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PeriodRangeTest {

    @Test
    fun addsFlowAndKeepsOtherFields() {
        val date = LocalDate.of(2026, 4, 2)
        val day = CycleDay(
            date = date,
            temperature = 36.55,
            temperatureExcluded = true,
            mucus = MucusQuality.CREAMY,
            note = "cramps eased",
            tags = listOf("work"),
            sex = SexActivity.PROTECTED,
            moods = listOf(Mood.CALM),
            symptoms = listOf(Symptom.ACNE),
        )
        val plan = planPeriodRange(date, date, BleedingIntensity.LIGHT, date, listOf(day))
        val saved = plan.toSave.single()
        assertEquals(BleedingIntensity.LIGHT, saved.bleeding)
        assertFalse(saved.bleedingExcluded)
        assertEquals(day.temperature, saved.temperature)
        assertTrue(saved.temperatureExcluded)
        assertEquals(MucusQuality.CREAMY, saved.mucus)
        assertEquals("cramps eased", saved.note)
        assertEquals(listOf("work"), saved.tags)
        assertEquals(SexActivity.PROTECTED, saved.sex)
        assertEquals(listOf(Mood.CALM), saved.moods)
        assertEquals(listOf(Symptom.ACNE), saved.symptoms)
        assertEquals(day, plan.undo.single())
    }

    @Test
    fun keepsExistingBleeding() {
        val start = LocalDate.of(2026, 4, 2)
        val kept = CycleDay(
            date = start,
            bleeding = BleedingIntensity.HEAVY,
            bleedingExcluded = true,
            mucus = MucusQuality.DRY,
            periodProducts = listOf(PeriodProduct.CUP),
        )
        val plan = planPeriodRange(
            start,
            start.plusDays(1),
            BleedingIntensity.MEDIUM,
            start.plusDays(5),
            listOf(kept),
        )
        assertTrue(plan.toSave.none { it.date == start })
        assertTrue(plan.undo.none { it.date == start })
        assertEquals(start.plusDays(1), plan.toSave.single().date)
        assertEquals(BleedingIntensity.MEDIUM, plan.toSave.single().bleeding)
        assertEquals(listOf(start, start.plusDays(1)), plan.dates)
    }

    @Test
    fun dropsFutureDays() {
        val today = LocalDate.of(2026, 5, 10)
        val plan = planPeriodRange(
            today.minusDays(1),
            today.plusDays(3),
            BleedingIntensity.MEDIUM,
            today,
            emptyList(),
        )
        assertEquals(listOf(today.minusDays(1), today), plan.dates)
        assertTrue(plan.droppedFuture)
        assertTrue(plan.toSave.none { it.date.isAfter(today) })
        val allFuture = planPeriodRange(today.plusDays(1), today.plusDays(4), BleedingIntensity.MEDIUM, today, emptyList())
        assertTrue(allFuture.dates.isEmpty())
        assertTrue(allFuture.toSave.isEmpty())
        assertTrue(allFuture.droppedFuture)
    }

    @Test
    fun capsAtFifteenDays() {
        val start = LocalDate.of(2026, 1, 1)
        val today = start.plusDays(40)
        val tooLong = planPeriodRange(start, start.plusDays(15), BleedingIntensity.MEDIUM, today, emptyList())
        assertTrue(tooLong.capped)
        assertEquals(15, tooLong.dates.size)
        assertEquals(15, MAX_PERIOD_DAYS)
        assertEquals(start, tooLong.dates.first())
        assertEquals(start.plusDays(14), tooLong.dates.last())
        assertFalse(start.plusDays(15) in tooLong.dates)
        val exact = planPeriodRange(start, start.plusDays(14), BleedingIntensity.HEAVY, today, emptyList())
        assertFalse(exact.capped)
        assertEquals(15, exact.dates.size)
        assertEquals(BleedingIntensity.HEAVY, exact.toSave.first().bleeding)
    }

    @Test
    fun crossesMonthAndYear() {
        val today = LocalDate.of(2026, 6, 1)
        val month = planPeriodRange(
            LocalDate.of(2026, 1, 30),
            LocalDate.of(2026, 2, 2),
            BleedingIntensity.MEDIUM,
            today,
            emptyList(),
        )
        assertEquals(
            listOf(
                LocalDate.of(2026, 1, 30),
                LocalDate.of(2026, 1, 31),
                LocalDate.of(2026, 2, 1),
                LocalDate.of(2026, 2, 2),
            ),
            month.dates,
        )
        assertFalse(month.capped)
        val year = planPeriodRange(
            LocalDate.of(2026, 1, 2),
            LocalDate.of(2025, 12, 30),
            BleedingIntensity.LIGHT,
            today,
            emptyList(),
        )
        assertEquals(
            listOf(
                LocalDate.of(2025, 12, 30),
                LocalDate.of(2025, 12, 31),
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 2),
            ),
            year.dates,
        )
        assertEquals(BleedingIntensity.LIGHT, year.toSave.last().bleeding)
    }

    @Test
    fun undoRestoresOriginalDays() {
        val start = LocalDate.of(2026, 3, 1)
        val withNote = CycleDay(
            date = start,
            temperature = 36.5,
            mucus = MucusQuality.CREAMY,
            note = "slept badly",
        )
        val heavy = CycleDay(
            date = start.plusDays(1),
            bleeding = BleedingIntensity.HEAVY,
            moods = listOf(Mood.TIRED),
        )
        val plain = CycleDay(
            date = start.plusDays(2),
            symptoms = listOf(Symptom.ACNE),
        )
        val logged = listOf(withNote, heavy, plain)
        val plan = planPeriodRange(start, start.plusDays(3), BleedingIntensity.MEDIUM, start.plusDays(10), logged)
        val after = loggedAfter(logged, plan)
        assertEquals(BleedingIntensity.MEDIUM, after.first { it.date == start }.bleeding)
        assertEquals("slept badly", after.first { it.date == start }.note)
        assertEquals(36.5, after.first { it.date == start }.temperature!!, 0.0)
        assertEquals(BleedingIntensity.HEAVY, after.first { it.date == heavy.date }.bleeding)
        assertEquals(listOf(Mood.TIRED), after.first { it.date == heavy.date }.moods)
        assertEquals(listOf(Symptom.ACNE), after.first { it.date == plain.date }.symptoms)
        assertEquals(BleedingIntensity.MEDIUM, after.first { it.date == plain.date }.bleeding)
        assertEquals(BleedingIntensity.MEDIUM, after.first { it.date == start.plusDays(3) }.bleeding)
        assertEquals(logged, loggedAfterUndo(after, plan.undo))
    }

    @Test
    fun aFirstDayWithOnlySpottingStartsThePeriod() {
        val start = LocalDate.of(2026, 3, 1)
        val today = start.plusDays(10)
        val spotting = CycleDay(date = start, bleeding = BleedingIntensity.SPOTTING, note = "brown")
        val plan = planPeriodRange(start, start.plusDays(3), BleedingIntensity.MEDIUM, today, listOf(spotting))
        assertEquals(spotting.copy(periodStarted = true), plan.toSave.first())
        val after = loggedAfter(listOf(spotting), plan)
        assertEquals(listOf(start), CycleHistory.periodStarts(after, setupStart = null, today = today))
        assertEquals(listOf(spotting), loggedAfterUndo(after, plan.undo))
        // Real flow doesn't need the mark.
        assertTrue(planPeriodRange(start, start.plusDays(1), BleedingIntensity.MEDIUM, today, emptyList()).toSave.none { it.periodStarted })
        // A day she left out stays as it is.
        val excluded = spotting.copy(bleedingExcluded = true)
        val skipped = planPeriodRange(start, start.plusDays(1), BleedingIntensity.MEDIUM, today, listOf(excluded))
        assertTrue(skipped.toSave.none { it.date == start })
    }

    @Test
    fun undoKeepsWhatWasLoggedAfterwards() {
        val before = CycleDay(date = LocalDate.of(2026, 3, 1), note = "before")
        val added = before.copy(bleeding = BleedingIntensity.MEDIUM)
        val edited = added.copy(temperature = 36.4, note = "bad day")
        assertEquals(
            edited.copy(bleeding = null),
            edited.withoutAddedBleeding(BleedingIntensity.MEDIUM, before),
        )
        val changedBleeding = edited.copy(bleeding = BleedingIntensity.HEAVY)
        assertEquals(changedBleeding, changedBleeding.withoutAddedBleeding(BleedingIntensity.MEDIUM, before))
        val excluded = edited.copy(bleedingExcluded = true)
        assertEquals(excluded, excluded.withoutAddedBleeding(BleedingIntensity.MEDIUM, before))
    }

    @Test
    fun undoOfAStartOnSpottingSheHadLeftOutLeavesItOut() {
        val before = CycleDay(date = LocalDate.of(2026, 3, 1), bleeding = BleedingIntensity.SPOTTING, bleedingExcluded = true)
        val started = before.copy(bleedingExcluded = false, periodStarted = true)
        assertEquals(before, started.withoutAddedBleeding(BleedingIntensity.SPOTTING, before))
    }
}

/** Same replacement rules as [com.solene.app.domain.repository.CycleRepository.saveCycleDay]. */
private fun loggedAfter(logged: List<CycleDay>, plan: PeriodRangePlan): List<CycleDay> {
    val replaced = plan.toSave.associateBy { it.date }
    return (logged.filter { it.date !in replaced } + plan.toSave).sortedBy { it.date }
}

/** Days left empty drop out, matching a save of a day with nothing recorded. */
private fun loggedAfterUndo(logged: List<CycleDay>, undo: List<CycleDay>): List<CycleDay> {
    val before = undo.associateBy { it.date }
    return logged
        .map { day -> before[day.date]?.let { day.withoutAddedBleeding(BleedingIntensity.MEDIUM, it) } ?: day }
        .filter { it.hasData() }
}
