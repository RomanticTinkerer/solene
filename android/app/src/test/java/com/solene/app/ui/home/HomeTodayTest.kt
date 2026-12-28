package com.solene.app.ui.home

import com.solene.app.R
import com.solene.app.data.insights.FertileSign
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.domain.model.FertilityStatus
import com.solene.app.domain.model.Mood
import com.solene.app.text.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class HomeTodayTest {
    private val start = LocalDate.of(2026, 6, 1)

    private fun bleeding(vararg offsets: Long) =
        offsets.map { CycleDay(start.plusDays(it), bleeding = BleedingIntensity.MEDIUM) }

    @Test
    fun periodRunsUntilADayWithoutBleeding() {
        assertEquals(1, runningPeriodDay(bleeding(0), start, start, 2))
        assertEquals(2, runningPeriodDay(bleeding(0, 1), start, start.plusDays(1), 2))
        // Nothing logged for today yet, so yesterday counts.
        assertEquals(3, runningPeriodDay(bleeding(0, 1), start, start.plusDays(2), 2))
        val noBleeding = bleeding(0, 1) + CycleDay(start.plusDays(2), moods = listOf(Mood.CALM))
        assertNull(runningPeriodDay(noBleeding, start, start.plusDays(2), 2))
        assertNull(runningPeriodDay(bleeding(0, 1), start, start.plusDays(3), 2))
        assertNull(runningPeriodDay(emptyList(), null, start, 2))
    }

    @Test
    fun morningTemperatureDoesNotEndThePeriod() {
        val temperature = bleeding(0) + CycleDay(start.plusDays(1), temperature = 36.4)
        assertEquals(2, runningPeriodDay(temperature, start, start.plusDays(1), 5))
        val lateTemperature = bleeding(0, 1, 2, 3, 4) + CycleDay(start.plusDays(5), temperature = 36.4)
        assertNull(runningPeriodDay(lateTemperature, start, start.plusDays(5), 5))
        val leftOut = bleeding(0) + CycleDay(start.plusDays(1), bleeding = BleedingIntensity.SPOTTING, bleedingExcluded = true)
        assertNull(runningPeriodDay(leftOut, start, start.plusDays(1), 5))
    }

    @Test
    fun spottingAWeekAfterTheFlowIsNoLongerThePeriod() {
        val spotting = (5L..20L).map { CycleDay(start.plusDays(it), bleeding = BleedingIntensity.SPOTTING) }
        val days = bleeding(0, 1, 2, 3, 4) + spotting
        assertEquals(12, runningPeriodDay(days, start, start.plusDays(11), 5))
        assertNull(runningPeriodDay(days, start, start.plusDays(12), 30))
        assertNull(runningPeriodDay(days, start, start.plusDays(20), 30))
    }

    @Test
    fun periodStartedNeedsEighteenDays() {
        assertNull(periodStartDays(start, null, start.plusDays(17)))
        assertEquals(start.plusDays(18)..start.plusDays(18), periodStartDays(start, null, start.plusDays(18)))
        assertEquals(start.plusDays(18)..start.plusDays(30), periodStartDays(start, null, start.plusDays(30)))
        assertNull(periodStartDays(start, 20, start.plusDays(19)))
        assertEquals(start, periodStartDays(null, null, start)?.endInclusive)
    }

    @Test
    fun lineSaysTheMostUsefulThing() {
        fun status(level: FertilityLevel, tracked: Boolean = true) =
            FertilityStatus(0, level, text(R.string.home_fertility), fertilityTracked = tracked)
        assertEquals(text(R.string.home_period_day, 2), todayLine(2, status(FertilityLevel.INFERTILE), null))
        assertEquals(text(R.string.home_fertile_days), todayLine(null, status(FertilityLevel.UNKNOWN), FertileSign.WINDOW))
        assertEquals(text(R.string.home_possibly_fertile), todayLine(null, status(FertilityLevel.FERTILE), null))
        assertEquals(text(R.string.home_not_fertile), todayLine(null, status(FertilityLevel.INFERTILE), null))
        assertNull(todayLine(null, status(FertilityLevel.UNKNOWN), null))
        assertNull(todayLine(null, status(FertilityLevel.FERTILE, tracked = false), null))
    }
}
