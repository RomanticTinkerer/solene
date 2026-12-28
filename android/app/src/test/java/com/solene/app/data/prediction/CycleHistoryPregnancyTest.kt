package com.solene.app.data.prediction

import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.datastore.UserProfile
import com.solene.app.data.pregnancy.Postpartum
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CompletedCycle
import com.solene.app.domain.model.CycleDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class CycleHistoryPregnancyTest {

    @Test
    fun skipsIntervalOverlappingPregnancyAndResumesOnNextPeriod() {
        val p1 = LocalDate.of(2025, 1, 1)
        val p2 = p1.plusDays(28)       // Jan 29 -> 28d cycle [p1, p2)
        val p3 = p2.plusDays(29)       // Feb 27 -> 29d cycle [p2, p3); LMP of pregnancy
        val ended = LocalDate.of(2025, 12, 1)
        val p4 = LocalDate.of(2026, 1, 15) // 322 days after p3; first period after pregnancy
        val p5 = p4.plusDays(28)       // Feb 12 -> 28d resumed cycle [p4, p5)

        val pregnancy = PregnancyRecord(
            id = "preg-1",
            lastPeriodDate = p3.toString(),
            dueDate = p3.plusDays(280).toString(),
            endedDate = ended.toString(),
        )

        val cycles = CycleHistory.completedCycles(
            starts = listOf(p1, p2, p3, p4, p5),
            setupLengths = emptyList(),
            setupStart = null,
            pregnancies = listOf(pregnancy),
        )

        assertEquals(
            listOf(
                CompletedCycle(p1, 28),
                CompletedCycle(p2, 29),
                CompletedCycle(p4, 28),
            ),
            cycles,
        )
    }

    @Test
    fun skipsMidPregnancyBleedingIntervalsToo() {
        val p1 = LocalDate.of(2025, 1, 1)
        val p2 = p1.plusDays(28) // LMP
        val midBleed = p2.plusDays(45)
        val ended = p2.plusDays(90) // Early loss
        val p3 = ended.plusDays(35)
        val p4 = p3.plusDays(29)

        val pregnancy = PregnancyRecord(
            id = "preg-loss",
            lastPeriodDate = p2.toString(),
            dueDate = p2.plusDays(280).toString(),
            endedDate = ended.toString(),
            hideAfterEnd = true,
        )

        val bleeding = listOf(p1, p2, midBleed, p3, p4).map { CycleDay(it, bleeding = BleedingIntensity.MEDIUM) }
        val cycles = CycleHistory.completedCycles(
            starts = CycleHistory.periodStarts(bleeding, null, p4.plusDays(5), listOf(pregnancy)),
            setupLengths = listOf(27),
            setupStart = p1,
            pregnancies = listOf(pregnancy),
        )

        assertEquals(
            listOf(
                CompletedCycle(p1.minusDays(27), 27, enteredAtSetup = true),
                CompletedCycle(p1, 28),
                CompletedCycle(p3, 29),
            ),
            cycles,
        )
    }

    @Test
    fun aNineMonthGapBetweenRealCyclesIsNeverACycleLength() {
        val earlier = LocalDate.of(2023, 12, 4)
        val before = LocalDate.of(2024, 1, 1)
        val lmp = LocalDate.of(2024, 3, 1)
        val after = lmp.plusDays(280)
        val later = after.plusDays(28)
        val pregnancy = PregnancyRecord(
            id = "gap-280",
            lastPeriodDate = lmp.toString(),
            dueDate = lmp.plusDays(280).toString(),
            endedDate = lmp.plusDays(230).toString(),
        )
        // The span from `before` to `after` is the pregnancy gap. `lmp` itself is one of the starts.
        val withLmp = CycleHistory.completedCycles(
            starts = listOf(earlier, before, lmp, after, later),
            setupLengths = emptyList(),
            setupStart = null,
            pregnancies = listOf(pregnancy),
        )
        assertTrue(withLmp.none { it.length >= 90 || it.length == 280 })
        assertEquals(listOf(28, 60, 28), withLmp.map { it.length })

        fun bleed(start: LocalDate, intensity: BleedingIntensity = BleedingIntensity.MEDIUM, excluded: Boolean = false) =
            (0L until 3L).map {
                CycleDay(date = start.plusDays(it), bleeding = intensity, bleedingExcluded = excluded)
            }
        val spottingDays = bleed(earlier) + bleed(before) +
            bleed(lmp, BleedingIntensity.SPOTTING) +
            bleed(after) + bleed(later)
        val spottingStarts = CycleHistory.periodStarts(spottingDays, null, later.plusDays(10), listOf(pregnancy))
        val spottingCycles = CycleHistory.completedCycles(spottingStarts, emptyList(), null, listOf(pregnancy))
        assertTrue(spottingCycles.none { it.length >= 90 || it.length == 280 })

        val excludedDays = bleed(earlier) + bleed(before) + bleed(lmp, excluded = true) + bleed(after)
        val excludedStarts = CycleHistory.periodStarts(excludedDays, null, after.plusDays(10), listOf(pregnancy))
        val excludedCycles = CycleHistory.completedCycles(excludedStarts, emptyList(), null, listOf(pregnancy))
        assertTrue(excludedCycles.none { it.length >= 90 || it.length == 280 })

        val scored = PredictionBacktest.run(
            withLmp,
            UserProfile(onboardingCompleted = true, averageCycleLength = 28),
            emptyList(),
            CyclePredictionEngine { null },
        )
        assertTrue(scored.checks.none { ChronoUnit.DAYS.between(it.start, it.actualNextStart) >= 90 })
        assertFalse(scored.meanAbsoluteError.isNaN())
    }

    private val period = LocalDate.of(2025, 3, 1)

    private fun bleed(start: LocalDate, days: Long = 4) =
        (0 until days).map { CycleDay(start.plusDays(it), bleeding = BleedingIntensity.MEDIUM) }

    private fun pregnancy(lastPeriod: LocalDate, ended: LocalDate? = null, outcome: String? = null) = PregnancyRecord(
        id = "p",
        lastPeriodDate = lastPeriod.toString(),
        dueDate = lastPeriod.plusDays(280).toString(),
        endedDate = ended?.toString(),
        outcome = outcome,
    )

    private fun starts(days: List<CycleDay>, record: PregnancyRecord) =
        CycleHistory.periodStarts(days, null, period.plusDays(600), listOf(record))

    @Test
    fun aLastPeriodDaysOffTheLoggedOneStillFindsTheRightCycle() {
        val before = period.minusDays(28)
        val days = bleed(before) + bleed(period) + bleed(period.plusDays(40))
        for (off in listOf(-10L, -3L, 0L, 3L, 10L)) {
            val record = pregnancy(period.plusDays(off))
            val starts = starts(days, record)
            assertEquals("$off", listOf(before, period), starts)
            assertEquals("$off", setOf(period), CycleHistory.pregnancyCycleStarts(starts, listOf(record)))
        }
        // The cycle right before the pregnancy stays, the one it began in goes.
        val ended = pregnancy(period.minusDays(3), ended = period.plusDays(270), outcome = Postpartum.BIRTH)
        val next = period.plusDays(400)
        assertEquals(
            listOf(CompletedCycle(before, 28)),
            CycleHistory.completedCycles(starts(days + bleed(next), ended), emptyList(), null, listOf(ended)),
        )
    }

    @Test
    fun bleedingSoonAfterAPregnancyStartsNoCycle() {
        fun startAfter(days: Long, outcome: String?, endedAt: Long, length: Long = 4): Boolean {
            val ended = period.plusDays(endedAt)
            val bleedStart = ended.plusDays(days)
            return bleedStart in starts(bleed(period) + bleed(bleedStart, length), pregnancy(period, ended, outcome))
        }
        // The day itself, a long bleed that runs past the limit, and both sides of the limit.
        assertFalse(startAfter(0, Postpartum.BIRTH, 275, length = 60))
        assertFalse(startAfter(41, Postpartum.BIRTH, 275))
        assertTrue(startAfter(42, Postpartum.BIRTH, 275))
        assertFalse(startAfter(27, Postpartum.LOSS, 60))
        assertTrue(startAfter(28, Postpartum.LOSS, 60))
        // No outcome: week 24 decides.
        assertFalse(startAfter(41, null, 24 * 7))
        assertTrue(startAfter(28, null, 24 * 7 - 1))
    }

    @Test
    fun theDayHerPeriodCameBackStartsTheCycle() {
        val ended = period.plusDays(270)
        val back = ended.plusDays(20)
        val next = back.plusDays(30)
        val record = pregnancy(period, ended, Postpartum.BIRTH).copy(periodBackDate = back.toString())
        // One long bleed from the birth on: only the day she picked counts, and the cycle after it is a normal one.
        val days = bleed(period) + bleed(ended, 25) + bleed(next)
        assertEquals(listOf(period, back, next), starts(days, record))
        assertEquals(
            listOf(CompletedCycle(back, 30)),
            CycleHistory.completedCycles(starts(days, record), emptyList(), null, listOf(record)),
        )
        // A bleed between the end and that day doesn't count, even past the first six weeks.
        val late = ended.plusDays(80)
        val lateRecord = record.copy(periodBackDate = late.toString())
        assertEquals(listOf(period, late), starts(bleed(period) + bleed(ended.plusDays(50)) + bleed(late), lateRecord))
        // Without bleeding on that day it's as if she never said it.
        assertEquals(listOf(period), starts(days.filter { it.date != back && it.date < next }, record))
    }

    @Test
    fun latestBleedStartSkipsBleedingFromTheBirth() {
        val ended = period.plusDays(270)
        val today = ended.plusDays(40)
        fun latest(days: List<CycleDay>) = CycleHistory.latestBleedStart(days, ended = ended, today = today)
        assertEquals(null, latest(bleed(ended.minusDays(1), 10)))
        assertEquals(null, latest(bleed(ended.plusDays(1), 10)))
        assertEquals(ended.plusDays(30), latest(bleed(ended, 10) + bleed(ended.plusDays(30))))
        assertEquals(null, latest(bleed(period) + bleed(today.plusDays(1))))
    }

    @Test
    fun spottingEveryDayAfterABirthDoesNotHideHerPeriod() {
        val ended = period.plusDays(270)
        val back = ended.plusDays(45)
        val spotting = (14L until 45L).map { CycleDay(ended.plusDays(it), bleeding = BleedingIntensity.SPOTTING) }
        val days = bleed(period) + bleed(ended, 14) + spotting + bleed(back)
        assertEquals(listOf(period, back), starts(days, pregnancy(period, ended, Postpartum.BIRTH)))
        assertEquals(back, CycleHistory.latestBleedStart(days, ended = ended, today = back.plusDays(5)))
    }

    @Test
    fun afterABirthThePeriodStartsWithTheFlowUnlessSheNamedTheSpotting() {
        val ended = period.plusDays(270)
        val spotting = ended.plusDays(50)
        val flow = spotting.plusDays(2)
        val spottingDays = (0L until 2L).map { CycleDay(spotting.plusDays(it), bleeding = BleedingIntensity.SPOTTING) }
        val days = bleed(period) + spottingDays + bleed(flow)
        assertEquals(flow, CycleHistory.latestBleedStart(days, ended = ended, today = flow.plusDays(5)))
        assertEquals(spotting, CycleHistory.latestBleedStart(bleed(period) + spottingDays, ended = ended, today = flow))
        val marked = days.map { if (it.date == spotting) it.copy(periodStarted = true) else it }
        assertEquals(spotting, CycleHistory.latestBleedStart(marked, ended = ended, today = flow.plusDays(5)))
        val record = pregnancy(period, ended, Postpartum.BIRTH)
        assertEquals(listOf(period, flow), starts(days, record))
        assertEquals(listOf(period, spotting), starts(days, record.copy(periodBackDate = spotting.toString())))
    }
}
