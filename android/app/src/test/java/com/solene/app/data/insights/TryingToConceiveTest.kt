package com.solene.app.data.insights

import com.solene.app.R
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.TestResult
import com.solene.app.text.text
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class TryingToConceiveTest {

    private val ovulation = LocalDate.of(2026, 12, 8)
    private val nextPeriod = LocalDate.of(2026, 12, 20)
    private val window = text(R.string.insight_ttc_window, "Dec 3", "Dec 8")
    private val mostFertile = text(R.string.insight_ttc_most, "Dec 6", "Dec 8", "Dec 8")

    private fun lines(
        today: LocalDate = LocalDate.of(2026, 11, 28),
        ovulation: LocalDate? = this.ovulation,
        nextPeriod: LocalDate? = this.nextPeriod,
        isLate: Boolean = false,
        birthControl: Boolean = false,
        positiveTest: Boolean = false,
        signsSay: FertilityLevel = FertilityLevel.UNKNOWN,
        log: CycleDay? = null,
    ) = tryingToConceiveLines(
        ovulation = ovulation,
        nextPeriod = nextPeriod,
        isLate = isLate,
        onHormonalBirthControl = birthControl,
        positiveTest = positiveTest,
        fertile = fertileToday(today, ovulation, signsSay, log),
    )

    @Test
    fun beforeWindowShowsWindowAndTestDate() {
        assertEquals(listOf(window, mostFertile, text(R.string.insight_ttc_test, "Dec 20")), lines())
    }

    @Test
    fun todayInWindowIsFertileUnlessSignsConfirmedOvulation() {
        val today = LocalDate.of(2026, 12, 3)
        assertEquals(text(R.string.insight_ttc_today), lines(today = today)[2])
        assertEquals(3, lines(today = today, signsSay = FertilityLevel.INFERTILE).size)
        assertEquals(3, lines(today = LocalDate.of(2026, 12, 9)).size)
    }

    @Test
    fun rulesAloneDontMakeADayFertile() {
        // Day 2 of the period: the rules can't rule it out, but nothing says it is.
        assertEquals(3, lines(signsSay = FertilityLevel.FERTILE).size)
    }

    @Test
    fun loggedSignsMakeADayFertileAndSayWhy() {
        val day = LocalDate.of(2026, 11, 28)
        fun today(log: CycleDay, signsSay: FertilityLevel = FertilityLevel.FERTILE) =
            lines(today = day, signsSay = signsSay, log = log).getOrNull(2)
        val test = CycleDay(day, ovulationTest = TestResult.POSITIVE)
        assertEquals(text(R.string.insight_ttc_today_test), today(test))
        assertEquals(text(R.string.insight_ttc_today_mucus), today(CycleDay(day, mucus = MucusQuality.EGG_WHITE)))
        assertEquals(text(R.string.insight_ttc_today_mucus), today(CycleDay(day, mucus = MucusQuality.CREAMY)))
        val testDate = text(R.string.insight_ttc_test, "Dec 20")
        assertEquals(testDate, today(CycleDay(day, mucus = MucusQuality.MOIST, ovulationTest = TestResult.NEGATIVE)))
        // Once the rules say infertile, Home does too, so the card can't say the opposite.
        assertEquals(testDate, today(test, FertilityLevel.INFERTILE))
    }

    @Test
    fun testDateFallsBackToOvulationPlus14() {
        assertEquals(text(R.string.insight_ttc_test, "Dec 22"), lines(nextPeriod = null).last())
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
                text(R.string.insight_ttc_test, "Dec 20"),
            ),
            lines(birthControl = true, signsSay = FertilityLevel.FERTILE),
        )
    }

    @Test
    fun signsOffReplacesWindow() {
        assertEquals(
            listOf(
                text(R.string.insight_ttc_signs),
                text(R.string.insight_ttc_test, "Dec 20"),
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
        assertEquals(listOf("Log your last period to see your fertile days."), lines(ovulation = null, nextPeriod = null))
    }
}
