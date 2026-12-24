package com.solene.app.data.insights

import com.solene.app.R
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.TestResult
import com.solene.app.text.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class TryingToConceiveTest {

    private val ovulation = LocalDate.of(2026, 12, 8)
    private val nextPeriod = LocalDate.of(2026, 12, 20)
    private val window = text(R.string.insight_ttc_window, LocalDate.of(2026, 12, 3), ovulation)
    private val mostFertile = text(R.string.insight_ttc_most, LocalDate.of(2026, 12, 6), ovulation, ovulation)

    private fun lines(
        ovulation: LocalDate? = this.ovulation,
        nextPeriod: LocalDate? = this.nextPeriod,
        isLate: Boolean = false,
        birthControl: Boolean = false,
        positiveTest: Boolean = false,
    ) = tryingToConceiveLines(
        ovulation = ovulation,
        nextPeriod = nextPeriod,
        isLate = isLate,
        onHormonalBirthControl = birthControl,
        positiveTest = positiveTest,
    )

    @Test
    fun beforeWindowShowsWindowAndTestDate() {
        assertEquals(listOf(window, mostFertile, text(R.string.insight_ttc_test, nextPeriod)), lines())
    }

    private fun reason(
        today: LocalDate = LocalDate.of(2026, 11, 28),
        signsSay: FertilityLevel = FertilityLevel.FERTILE,
        log: CycleDay? = null,
    ) = fertileToday(today, ovulation, signsSay, log)?.reason(ovulation)

    @Test
    fun todayInWindowIsFertileUnlessSignsConfirmedOvulation() {
        val today = LocalDate.of(2026, 12, 3)
        assertEquals(text(R.string.insight_ttc_today, ovulation), reason(today, FertilityLevel.UNKNOWN))
        assertNull(reason(today, FertilityLevel.INFERTILE))
        assertNull(reason(LocalDate.of(2026, 12, 9), FertilityLevel.UNKNOWN))
    }

    @Test
    fun rulesAloneDontMakeADayFertile() {
        // Day 2 of the period: the rules can't rule it out, but nothing says it is.
        assertNull(reason())
    }

    @Test
    fun loggedSignsMakeADayFertileAndSayWhy() {
        val day = LocalDate.of(2026, 11, 28)
        val test = CycleDay(day, ovulationTest = TestResult.POSITIVE)
        assertEquals(text(R.string.insight_ttc_today_test), reason(log = test))
        assertEquals(text(R.string.insight_ttc_today_mucus), reason(log = CycleDay(day, mucus = MucusQuality.EGG_WHITE)))
        assertEquals(text(R.string.insight_ttc_today_mucus), reason(log = CycleDay(day, mucus = MucusQuality.CREAMY)))
        assertNull(reason(log = CycleDay(day, mucus = MucusQuality.MOIST, ovulationTest = TestResult.NEGATIVE)))
        // Once the rules rule the day out, Home does too, so the card can't say the opposite.
        assertNull(reason(signsSay = FertilityLevel.INFERTILE, log = test))
    }

    @Test
    fun testDateFallsBackToOvulationPlus14() {
        assertEquals(text(R.string.insight_ttc_test, LocalDate.of(2026, 12, 22)), lines(nextPeriod = null).last())
    }

    @Test
    fun latePeriodSuggestsTest() {
        assertEquals(text(R.string.insight_ttc_late), lines(isLate = true).last())
    }

    @Test
    fun positiveTestPointsToPregnancyMode() {
        assertEquals(
            text(R.string.insight_ttc_positive),
            lines(isLate = true, positiveTest = true).last(),
        )
    }

    @Test
    fun birthControlReplacesWindow() {
        assertEquals(
            listOf(
                text(R.string.insight_ttc_hormonal),
                text(R.string.insight_ttc_test, nextPeriod),
            ),
            lines(birthControl = true),
        )
    }

    @Test
    fun signsOffReplacesWindow() {
        assertEquals(
            listOf(
                text(R.string.insight_ttc_signs),
                text(R.string.insight_ttc_test, nextPeriod),
            ),
            tryingToConceiveLines(
                ovulation = null,
                nextPeriod = nextPeriod,
                isLate = false,
                onHormonalBirthControl = false,
                positiveTest = false,
                signsOff = true,
            ),
        )
    }

    @Test
    fun noPredictionAsksForPeriod() {
        assertEquals(listOf(text(R.string.insight_ttc_log_period)), lines(ovulation = null, nextPeriod = null))
    }
}
