package com.solene.app.data.prediction

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CompletedCycle
import com.solene.app.domain.model.CycleDay
import com.solene.app.data.datastore.PregnancyRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CycleHistoryTest {

    private val start = LocalDate.of(2026, 6, 1)
    private val today = LocalDate.of(2026, 9, 15)

    private fun bleeding(offset: Int, intensity: BleedingIntensity = BleedingIntensity.MEDIUM) =
        CycleDay(date = start.plusDays(offset.toLong()), bleeding = intensity)

    private fun period(offset: Int, length: Int = 4) = (offset until offset + length).map { bleeding(it) }

    @Test
    fun findsTheFirstDayOfEachLoggedPeriod() {
        val days = period(0) + period(29) + period(57)
        assertEquals(
            listOf(start, start.plusDays(29), start.plusDays(57)),
            CycleHistory.periodStarts(days, setupStart = start, today = today),
        )
    }

    @Test
    fun spottingOnlyAndFutureBleedingDoNotStartACycle() {
        val days = period(0) +
            bleeding(14, BleedingIntensity.SPOTTING) +
            listOf(CycleDay(date = today.plusDays(2), bleeding = BleedingIntensity.HEAVY))
        assertEquals(listOf(start), CycleHistory.periodStarts(days, setupStart = null, today = today))
    }

    @Test
    fun aPeriodStartsWithItsFirstRealFlow() {
        val days = bleed(on(5, 1), 2, BleedingIntensity.SPOTTING) + bleed(on(5, 3), 4)
        assertEquals(listOf(on(5, 3)), starts(days, on(5, 20)))
        assertEquals(mapOf(on(5, 3) to 4), CycleHistory.periodLengths(days, listOf(on(5, 3)), on(5, 20)))
        // A dry day between the spotting and the flow.
        val dryDay = listOf(flow(on(5, 1), BleedingIntensity.SPOTTING), flow(on(5, 3), BleedingIntensity.LIGHT))
        assertEquals(listOf(on(5, 3)), starts(dryDay, on(5, 20)))
    }

    @Test
    fun theDaySheNamedStartsHerPeriodEvenWithSpotting() {
        val started = listOf(flow(on(5, 1), BleedingIntensity.SPOTTING, started = true), flow(on(5, 2)))
        assertEquals(listOf(on(5, 1)), starts(started, on(5, 20)))
        val marked = listOf(flow(on(5, 1), BleedingIntensity.SPOTTING), flow(on(5, 2), BleedingIntensity.SPOTTING, started = true)) +
            bleed(on(5, 3), 3)
        assertEquals(listOf(on(5, 2)), starts(marked, on(5, 20)))
    }

    @Test
    fun spottingOnTheSetupDateStillMakesOnePeriodFromThere() {
        for (spotting in 1..3) {
            val days = bleed(start, spotting, BleedingIntensity.SPOTTING) + bleed(start.plusDays(spotting.toLong()), 3)
            assertEquals("$spotting", listOf(start), CycleHistory.periodStarts(days, setupStart = start, today = today))
            val dayBefore = days + flow(start.minusDays(1), BleedingIntensity.SPOTTING)
            assertEquals("$spotting", listOf(start), CycleHistory.periodStarts(dayBefore, setupStart = start, today = today))
        }
    }

    @Test
    fun setupStartCountsOnlyBeforeEveryLoggedPeriod() {
        val logged = period(29)
        assertEquals(
            listOf(start, start.plusDays(29)),
            CycleHistory.periodStarts(logged, setupStart = start, today = today),
        )
        assertEquals(
            listOf(start.plusDays(29)),
            CycleHistory.periodStarts(logged, setupStart = start.plusDays(30), today = today),
        )
        assertEquals(listOf(start), CycleHistory.periodStarts(emptyList(), setupStart = start, today = today))
    }

    @Test
    fun completedCyclesPutSetupLengthsBeforeLoggedOnes() {
        val starts = listOf(start, start.plusDays(29), start.plusDays(57))
        val cycles = CycleHistory.completedCycles(starts, setupLengths = listOf(30, 27), setupStart = start)
        assertEquals(
            listOf(
                CompletedCycle(start.minusDays(57), 30, enteredAtSetup = true),
                CompletedCycle(start.minusDays(27), 27, enteredAtSetup = true),
                CompletedCycle(start, 29),
                CompletedCycle(start.plusDays(29), 28),
            ),
            cycles,
        )
    }

    @Test
    fun setupLengthsOverlappingLoggedPeriodsAreDropped() {
        val backfilled = listOf(start.minusDays(28), start)
        val cycles = CycleHistory.completedCycles(backfilled, setupLengths = listOf(30, 28), setupStart = start)
        assertEquals(
            listOf(
                CompletedCycle(start.minusDays(58), 30, enteredAtSetup = true),
                CompletedCycle(start.minusDays(28), 28),
            ),
            cycles,
        )
    }

    @Test
    fun movingTheFirstPeriodByADayKeepsTheSetupLengths() {
        val starts = listOf(start.minusDays(1))
        val cycles = CycleHistory.completedCycles(starts, setupLengths = listOf(30, 28), setupStart = start)
        assertEquals(listOf(30, 28), cycles.map { it.length })
    }

    @Test
    fun periodLengthsLeaveOutAPeriodThatMayStillBeGoing() {
        val days = period(0, length = 5) + period(29, length = 3)
        val starts = listOf(start, start.plusDays(29))
        val lengths = CycleHistory.periodLengths(days, starts, today = start.plusDays(30))
        assertEquals(mapOf(start to 5), lengths)
    }

    @Test
    fun mensesRunAllowsOneDryDay() {
        val days = listOf(0, 1, 3, 4).map { bleeding(it) }
        assertEquals(4, CycleHistory.mensesRun(days, start).size)
    }

    @Test
    fun mensesRunStopsAfterTwoDryDays() {
        val days = listOf(0, 1, 4).map { bleeding(it) }
        assertEquals(2, CycleHistory.mensesRun(days, start).size)
    }

    @Test
    fun mensesRunIsEmptyWithoutBleedingOnTheStartDay() {
        assertTrue(CycleHistory.mensesRun(listOf(bleeding(1)), start).isEmpty())
    }

    @Test
    fun bleedingWithinEighteenDaysDoesNotStartANewPeriod() {
        val midCycleLight = period(0) + bleeding(13, BleedingIntensity.LIGHT) + period(28)
        assertEquals(
            listOf(start, start.plusDays(28)),
            CycleHistory.periodStarts(midCycleLight, setupStart = null, today = today),
        )
        assertEquals(4, CycleHistory.mensesRun(midCycleLight, start).size)
        assertEquals(
            mapOf(start to 4, start.plusDays(28) to 4),
            CycleHistory.periodLengths(midCycleLight, listOf(start, start.plusDays(28)), today = today),
        )

        val splitPeriod = listOf(0, 1, 4, 5).map { bleeding(it) }
        assertEquals(listOf(start), CycleHistory.periodStarts(splitPeriod, setupStart = null, today = today))
    }

    @Test
    fun excludedBleedingStartsNoPeriod() {
        val oneOffBleed = bleeding(20).copy(bleedingExcluded = true)
        val days = period(0) + oneOffBleed + period(50)
        // without the flag, day 20 would start a period (20 days after the first)
        assertEquals(
            listOf(start, start.plusDays(20), start.plusDays(50)),
            CycleHistory.periodStarts(days.map { it.copy(bleedingExcluded = false) }, setupStart = null, today = today),
        )
        assertEquals(
            listOf(start, start.plusDays(50)),
            CycleHistory.periodStarts(days, setupStart = null, today = today),
        )
    }

    @Test
    fun aCycleOverNinetyNineDaysIsAGapNotACycle() {
        val starts = listOf(start, start.plusDays(99), start.plusDays(199), start.plusDays(227))
        assertEquals(listOf(99, 28), CycleHistory.completedCycles(starts, emptyList(), null).map { it.length })
        fun gaps(daysIntoTheLast: Long) =
            CycleHistory.gapStarts(starts, emptyList(), starts.last().plusDays(daysIntoTheLast))
        assertEquals(setOf(starts[1]), gaps(99))
        assertEquals(setOf(starts[1], starts.last()), gaps(100))
    }

    @Test
    fun excludedBleedingDoesNotLengthenAPeriod() {
        val days = period(0) + bleeding(5).copy(bleedingExcluded = true) + period(29)
        val starts = listOf(start, start.plusDays(29))
        assertEquals(4, CycleHistory.mensesRun(days, start).size)
        assertEquals(mapOf(start to 4, start.plusDays(29) to 4), CycleHistory.periodLengths(days, starts, today))
    }

    // Her word counts, and Solene asks when the rules can't know (round 7, H18).

    private val apr19 = LocalDate.of(2030, 4, 19)
    private fun on(month: Int, dayOfMonth: Int) = LocalDate.of(2030, month, dayOfMonth)
    private fun flow(date: LocalDate, intensity: BleedingIntensity = BleedingIntensity.MEDIUM, started: Boolean = false) =
        CycleDay(date = date, bleeding = intensity, periodStarted = started)
    private fun bleed(from: LocalDate, length: Int, intensity: BleedingIntensity = BleedingIntensity.MEDIUM) =
        (0 until length).map { flow(from.plusDays(it.toLong()), intensity) }

    private fun starts(days: List<CycleDay>, on: LocalDate, pregnancies: List<PregnancyRecord> = emptyList()) =
        CycleHistory.periodStarts(days, setupStart = null, today = on, pregnancies = pregnancies)

    private fun question(days: List<CycleDay>, on: LocalDate, pregnancies: List<PregnancyRecord> = emptyList()) =
        CycleHistory.unclearBleed(days, starts(days, on, pregnancies), on, pregnancies)

    /** Case a: light bleeding on day 20 counts, the real period nine days later doesn't. */
    private val caseA = bleed(apr19, 5) + flow(on(5, 8), BleedingIntensity.LIGHT) + bleed(on(5, 17), 3)

    private fun List<CycleDay>.answered(excluded: Set<LocalDate>, marked: Set<LocalDate>) = map {
        it.copy(bleedingExcluded = it.bleedingExcluded || it.date in excluded, periodStarted = it.periodStarted || it.date in marked)
    }

    @Test
    fun asksAboutTwoBleedsNineDaysApart() {
        assertEquals(listOf(apr19, on(5, 8)), starts(caseA, on(5, 19)))
        assertEquals(CycleHistory.UnclearBleed(on(5, 8), on(5, 17)), question(caseA, on(5, 19)))

        val later = caseA.answered(excluded = setOf(on(5, 8)), marked = setOf(on(5, 17)))
        assertEquals(listOf(apr19, on(5, 17)), starts(later, on(5, 19)))
        assertNull(question(later, on(5, 19)))
    }

    @Test
    fun asksTheSameWhenTheEarlierBleedIsLoggedLast() {
        val logged = bleed(apr19, 5) + bleed(on(5, 17), 3) + flow(on(5, 8), BleedingIntensity.LIGHT)
        assertEquals(CycleHistory.UnclearBleed(on(5, 8), on(5, 17)), question(logged, on(5, 19)))
    }

    @Test
    fun myPeriodStartedCountsABleedTheRulesSkip() {
        val days = bleed(apr19, 5) + flow(on(5, 6), BleedingIntensity.LIGHT)
        assertEquals(listOf(apr19), starts(days, on(5, 6)))
        val started = days + flow(on(5, 7), started = true)
        assertEquals(listOf(apr19, on(5, 7)), starts(started, on(5, 7)))
        assertNull(question(started, on(5, 7)))
    }

    @Test
    fun theMarkChangesNothingOnABleedThatCountsAnyway() {
        val days = bleed(apr19, 5) + bleed(on(5, 17), 2) + flow(on(5, 19), started = true)
        assertEquals(listOf(apr19, on(5, 17)), starts(days, on(5, 20)))
    }

    @Test
    fun spottingBeforeTheDaySheNamedIsNotPartOfHerPeriod() {
        val spotting = bleed(on(5, 15), 2, BleedingIntensity.SPOTTING)
        assertEquals(listOf(apr19, on(5, 17)), starts(bleed(apr19, 5) + spotting + flow(on(5, 17), started = true), on(5, 17)))
        // Without her word it starts with the flow too.
        assertEquals(listOf(apr19, on(5, 17)), starts(bleed(apr19, 5) + spotting + flow(on(5, 17)), on(5, 17)))
    }

    @Test
    fun spottingBeforeDayEighteenDoesNotMakeTheFlowTooSoon() {
        val days = bleed(apr19, 5) + bleed(apr19.plusDays(16), 2, BleedingIntensity.SPOTTING) + bleed(apr19.plusDays(18), 4)
        assertEquals(listOf(apr19, apr19.plusDays(18)), starts(days, apr19.plusDays(25)))
        assertNull(question(days, apr19.plusDays(25)))
    }

    @Test
    fun theQuestionNamesTheFirstFlowNotTheSpottingBeforeIt() {
        val days = bleed(apr19, 5) + flow(apr19.plusDays(10), BleedingIntensity.SPOTTING) + bleed(apr19.plusDays(11), 2)
        val today = apr19.plusDays(12)
        assertEquals(CycleHistory.UnclearBleed(apr19, apr19.plusDays(11)), question(days, today))
        // "The later one", as answerUnclearBleed writes it.
        val later = days.answered(excluded = bleed(apr19, 5).map { it.date }.toSet(), marked = setOf(apr19.plusDays(11)))
        assertEquals(listOf(apr19.plusDays(11)), starts(later, today))
        assertNull(question(later, today))
    }

    @Test
    fun excludedBleedingNeverCountsEvenWithTheMark() {
        val days = bleed(apr19, 5) + flow(on(5, 7), started = true).copy(bleedingExcluded = true)
        assertEquals(listOf(apr19), starts(days, on(5, 8)))
        assertNull(question(days, on(5, 8)))
    }

    @Test
    fun aLighterBleedAfterAFewDryDaysIsJustTheTail() {
        val period = bleed(on(5, 1), 3)
        assertNull(question(period + flow(on(5, 7), BleedingIntensity.LIGHT), on(5, 8)))
        assertEquals(
            CycleHistory.UnclearBleed(on(5, 1), on(5, 7)),
            question(period + flow(on(5, 7), BleedingIntensity.HEAVY), on(5, 8)),
        )
        // Spotting alone is never asked about.
        assertNull(question(period + flow(on(5, 12), BleedingIntensity.SPOTTING), on(5, 13)))
    }

    @Test
    fun afterSayingTheEarlierOneWasHerPeriodOnlyHeavierBleedingAsksAgain() {
        val earlier = caseA.answered(excluded = bleed(on(5, 17), 3).map { it.date }.toSet(), marked = setOf(on(5, 8)))
        assertEquals(listOf(apr19, on(5, 8)), starts(earlier, on(5, 19)))
        assertNull(question(earlier, on(5, 19)))
        assertNull(question(earlier + flow(on(5, 20)), on(5, 20)))
        assertEquals(
            CycleHistory.UnclearBleed(on(5, 8), on(5, 20)),
            question(earlier + flow(on(5, 20), BleedingIntensity.HEAVY), on(5, 20)),
        )
    }

    @Test
    fun bothWerePeriodsMakesANineDayCycle() {
        val both = caseA.answered(excluded = emptySet(), marked = setOf(on(5, 8), on(5, 17)))
        val starts = starts(both, on(5, 19))
        assertEquals(listOf(apr19, on(5, 8), on(5, 17)), starts)
        assertNull(question(both, on(5, 19)))
        assertEquals(listOf(19, 9), CycleHistory.completedCycles(starts, emptyList(), null).map { it.length })
    }

    @Test
    fun noQuestionDuringAPregnancyOrWhileWaitingForThePeriodAfterIt() {
        val pregnant = PregnancyRecord("p", "2030-04-19", "2031-01-24")
        assertNull(question(caseA, on(5, 19), listOf(pregnant)))

        val born = pregnant.copy(endedDate = "2031-01-20", outcome = "birth")
        val afterBirth = bleed(apr19, 5) + bleed(LocalDate.of(2031, 1, 20), 10) + bleed(LocalDate.of(2031, 2, 5), 2)
        assertNull(question(afterBirth, LocalDate.of(2031, 2, 8), listOf(born)))
    }

    // Spotting that goes on and on: it's part of the period for a week after the last flow.

    private fun spotting(from: LocalDate, to: LocalDate) =
        generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.map { flow(it, BleedingIntensity.SPOTTING) }.toList()

    @Test
    fun spottingAllCycleLongDoesNotGlueTwoPeriodsTogether() {
        val days = bleed(on(11, 25), 5) + spotting(on(11, 30), on(12, 22)) + bleed(on(12, 23), 5)
        val starts = starts(days, on(12, 28))
        assertEquals(listOf(on(11, 25), on(12, 23)), starts)
        assertEquals(12, CycleHistory.periodLengths(days, starts, on(12, 28))[on(11, 25)])
        val periodDays = CycleHistory.periodDays(days, starts)
        assertTrue(on(12, 6) in periodDays)
        assertTrue(spotting(on(12, 7), on(12, 22)).none { it.date in periodDays })
        assertNull(question(days, on(12, 28)))
    }

    @Test
    fun ordinarySpottingAfterTheFlowStaysPartOfThePeriod() {
        val tail = bleed(on(5, 1), 5) + spotting(on(5, 6), on(5, 10))
        assertEquals(mapOf(on(5, 1) to 10), CycleHistory.periodLengths(tail, listOf(on(5, 1)), on(5, 20)))
        val lightAgain = bleed(on(5, 1), 3) + spotting(on(5, 4), on(5, 6)) + flow(on(5, 7), BleedingIntensity.LIGHT)
        assertEquals(listOf(on(5, 1)), starts(lightAgain, on(5, 10)))
        assertEquals(7, CycleHistory.mensesRun(lightAgain, on(5, 1)).size)
        assertNull(question(lightAgain, on(5, 10)))
    }

    @Test
    fun flowAfterMoreThanAWeekOfSpottingIsANewBleed() {
        val days = bleed(on(5, 1), 3) + spotting(on(5, 4), on(5, 11)) + flow(on(5, 12), BleedingIntensity.HEAVY)
        assertEquals(listOf(on(5, 1)), starts(days, on(5, 12)))
        assertEquals(CycleHistory.UnclearBleed(on(5, 1), on(5, 12)), question(days, on(5, 12)))
    }

    @Test
    fun spottingAroundTheSetupDateIsOneBleed() {
        // Flow five days after the setup date, but more than a week after the spotting started.
        val days = spotting(on(5, 1), on(5, 12)) + bleed(on(5, 13), 4)
        val starts = CycleHistory.periodStarts(days, setupStart = on(5, 8), today = on(5, 20))
        assertEquals(listOf(on(5, 8)), starts)
        assertNull(CycleHistory.unclearBleed(days, starts, on(5, 20)))
        // A marked day later in the same spotting is no second period.
        val marked = spotting(on(5, 8), on(5, 14)).map { it.copy(periodStarted = it.date == on(5, 12)) }
        assertEquals(listOf(on(5, 8)), CycleHistory.periodStarts(marked, setupStart = on(5, 8), today = on(5, 20)))
    }

    @Test
    fun onlyBleedsOfTheLastNinetyNineDaysAreAskedAbout() {
        assertNull(question(caseA, on(5, 17).plusDays(100)))
    }
}
