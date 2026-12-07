package com.solene.app.ui.settings.dev

import com.solene.app.data.fertility.FertilityRules
import com.solene.app.data.fertility.SecondarySymptom
import com.solene.app.data.prediction.CycleHistory
import com.solene.app.data.prediction.CyclePrediction
import com.solene.app.data.prediction.PredictionSource
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.domain.model.MucusQuality
import com.solene.app.ui.settings.DemoCycles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PhaseJumpTest {
    private val today = LocalDate.of(2026, 12, 7)

    @Test
    fun demoCyclesReachEveryStageInChronologicalOrder() {
        val days = DemoCycles.days(today)
        val start = DemoCycles.currentStart(today)
        val starts = CycleHistory.periodStarts(days, start, today)
        val prediction = CyclePrediction(
            predictedCycleLength = 29,
            predictedOvulationDay = 15,
            predictedNextPeriod = start.plusDays(29),
            lengthSource = PredictionSource.USER_AVERAGE,
            ovulationSource = PredictionSource.USER_AVERAGE,
        )

        val targets = computePhaseJumps(
            cycleStart = start,
            loggedDays = days,
            periodStarts = starts,
            prediction = prediction,
            secondary = SecondarySymptom.MUCUS,
            hormonalBirthControl = false,
            activePregnancy = false,
            awaitingPostPregnancyPeriod = false,
            typicalPeriodLength = 5,
            pmsLeadDays = null,
        )

        assertEquals(CycleStage.entries, targets.map { it.stage })
        targets.forEach { target ->
            assertNotNull("Expected date for ${target.stage}", target.date)
            assertNull("Unexpected disabledReason for ${target.stage}", target.disabledReason)
        }

        val dates = targets.map { it.date!! }
        assertTrue("Dates should increase monotonically: $dates", dates.zipWithNext().all { (a, b) -> a.isBefore(b) })

        val byStage = targets.associateBy { it.stage }
        assertEquals(start, byStage.getValue(CycleStage.PERIOD_DAY_1).date)
        assertEquals(1, byStage.getValue(CycleStage.PERIOD_DAY_1).cycleDay)
        assertTrue(byStage.getValue(CycleStage.PERIOD_LATER).cycleDay!! in 2..5)
        assertEquals(start.plusDays(5), byStage.getValue(CycleStage.AFTER_PERIOD).date)
        assertEquals(start.plusDays(14), byStage.getValue(CycleStage.OVULATION_DAY).date)
        assertEquals(prediction.predictedNextPeriod, byStage.getValue(CycleStage.PERIOD_DUE_TODAY).date)
        assertEquals(prediction.predictedNextPeriod.plusDays(3), byStage.getValue(CycleStage.PERIOD_LATE_3_DAYS).date)

        val fertileDate = byStage.getValue(CycleStage.FERTILE_WINDOW).date!!
        assertEquals(
            FertilityLevel.FERTILE,
            FertilityRules.forDay(fertileDate, days, starts, SecondarySymptom.MUCUS)?.level,
        )
    }

    @Test
    fun noFertilitySignsLoggedDisablesFertileAndOvulationStages() {
        val start = LocalDate.of(2026, 12, 1)
        val bleedingOnly = (0L..3L).map { offset ->
            CycleDay(date = start.plusDays(offset), bleeding = BleedingIntensity.MEDIUM)
        }
        val prediction = CyclePrediction(
            predictedCycleLength = 28,
            predictedOvulationDay = 14,
            predictedNextPeriod = start.plusDays(28),
            lengthSource = PredictionSource.USER_AVERAGE,
            ovulationSource = PredictionSource.LUTEAL_ESTIMATE,
        )

        val targets = computePhaseJumps(
            cycleStart = start,
            loggedDays = bleedingOnly,
            periodStarts = listOf(start),
            prediction = prediction,
            secondary = SecondarySymptom.MUCUS,
            hormonalBirthControl = false,
            activePregnancy = false,
            awaitingPostPregnancyPeriod = false,
            typicalPeriodLength = 4,
            pmsLeadDays = null,
        ).associateBy { it.stage }

        assertNotNull(targets.getValue(CycleStage.PERIOD_DAY_1).date)
        assertNotNull(targets.getValue(CycleStage.PERIOD_LATER).date)
        assertNotNull(targets.getValue(CycleStage.AFTER_PERIOD).date)
        assertNotNull(targets.getValue(CycleStage.BEFORE_PERIOD).date)
        assertNotNull(targets.getValue(CycleStage.PERIOD_DUE_TODAY).date)
        assertNotNull(targets.getValue(CycleStage.PERIOD_LATE_3_DAYS).date)

        assertNull(targets.getValue(CycleStage.FERTILE_WINDOW).date)
        assertTrue(targets.getValue(CycleStage.FERTILE_WINDOW).disabledReason!!.contains("fertility signs", ignoreCase = true))
        assertNull(targets.getValue(CycleStage.OVULATION_DAY).date)
        assertTrue(targets.getValue(CycleStage.OVULATION_DAY).disabledReason!!.contains("fertility signs", ignoreCase = true))
    }

    @Test
    fun singleDayPeriodDisablesLaterPeriodDay() {
        val start = LocalDate.of(2026, 12, 1)
        val oneDay = listOf(CycleDay(date = start, bleeding = BleedingIntensity.MEDIUM))

        val targets = computePhaseJumps(
            cycleStart = start,
            loggedDays = oneDay,
            periodStarts = listOf(start),
            prediction = null,
            secondary = null,
            hormonalBirthControl = false,
            activePregnancy = false,
            awaitingPostPregnancyPeriod = false,
            typicalPeriodLength = 1,
            pmsLeadDays = null,
        ).associateBy { it.stage }

        assertNotNull(targets.getValue(CycleStage.PERIOD_DAY_1).date)
        assertNull(targets.getValue(CycleStage.PERIOD_LATER).date)
        assertNotNull(targets.getValue(CycleStage.PERIOD_LATER).disabledReason)
    }

    @Test
    fun personalPmsLeadDaysPinsBeforePeriodInsidePmsWindow() {
        val start = LocalDate.of(2026, 12, 1)
        val nextPeriod = start.plusDays(28)
        val days = (0L..4L).map { CycleDay(date = start.plusDays(it), bleeding = BleedingIntensity.MEDIUM) }
        val prediction = CyclePrediction(
            predictedCycleLength = 28,
            predictedOvulationDay = 14,
            predictedNextPeriod = nextPeriod,
            lengthSource = PredictionSource.USER_AVERAGE,
            ovulationSource = PredictionSource.LUTEAL_ESTIMATE,
        )

        val targets = computePhaseJumps(
            cycleStart = start,
            loggedDays = days,
            periodStarts = listOf(start),
            prediction = prediction,
            secondary = null,
            hormonalBirthControl = false,
            activePregnancy = false,
            awaitingPostPregnancyPeriod = false,
            typicalPeriodLength = 5,
            pmsLeadDays = 2,
        ).associateBy { it.stage }

        val beforePeriod = targets.getValue(CycleStage.BEFORE_PERIOD).date!!
        assertTrue(!beforePeriod.isBefore(nextPeriod.minusDays(2)))
        assertTrue(beforePeriod.isBefore(nextPeriod))
    }

    @Test
    fun shorterPeriodWithPreviousTempShiftFindsPhaseOneAfterPeriod() {
        val prevStart = LocalDate.of(2026, 11, 1)
        val prevCycle = (0 until 28).map { i ->
            CycleDay(
                date = prevStart.plusDays(i.toLong()),
                bleeding = if (i < 3) BleedingIntensity.MEDIUM else null,
                temperature = if (i > 14) 36.8 else 36.4,
                mucus = when {
                    i < 3 -> null
                    i in 13..14 -> MucusQuality.EGG_WHITE
                    i < 13 -> MucusQuality.CREAMY
                    else -> MucusQuality.DRY
                },
            )
        }
        val currStart = LocalDate.of(2026, 11, 29)
        val currCycle = (0 until 5).map { i ->
            CycleDay(
                date = currStart.plusDays(i.toLong()),
                bleeding = if (i < 3) BleedingIntensity.MEDIUM else null,
                temperature = 36.4,
                mucus = if (i < 3) null else MucusQuality.DRY,
            )
        }
        val allDays = prevCycle + currCycle
        val starts = listOf(prevStart, currStart)
        val prediction = CyclePrediction(
            predictedCycleLength = 28,
            predictedOvulationDay = 15,
            predictedNextPeriod = currStart.plusDays(28),
            lengthSource = PredictionSource.USER_AVERAGE,
            ovulationSource = PredictionSource.USER_AVERAGE,
        )

        val targets = computePhaseJumps(
            cycleStart = currStart,
            loggedDays = allDays,
            periodStarts = starts,
            prediction = prediction,
            secondary = SecondarySymptom.MUCUS,
            hormonalBirthControl = false,
            activePregnancy = false,
            awaitingPostPregnancyPeriod = false,
            typicalPeriodLength = 3,
            pmsLeadDays = null,
        ).associateBy { it.stage }

        val afterPeriod = targets.getValue(CycleStage.AFTER_PERIOD).date!!
        assertEquals(currStart.plusDays(3), afterPeriod)
        assertEquals(1, FertilityRules.forDay(afterPeriod, allDays, starts, SecondarySymptom.MUCUS)?.phase)
    }

    @Test
    fun activePregnancyDisablesAllStages() {
        val targets = computePhaseJumps(
            cycleStart = null,
            loggedDays = emptyList(),
            periodStarts = emptyList(),
            prediction = null,
            secondary = SecondarySymptom.MUCUS,
            hormonalBirthControl = false,
            activePregnancy = true,
            awaitingPostPregnancyPeriod = false,
            typicalPeriodLength = 5,
            pmsLeadDays = null,
        )

        assertTrue(targets.all { it.date == null && it.disabledReason != null })
    }
}
