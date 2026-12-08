package com.solene.app.data.insights

import com.solene.app.domain.model.FertilityLevel
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class TryingToConceiveTest {

    private val ovulation = LocalDate.of(2026, 12, 8)
    private val nextPeriod = LocalDate.of(2026, 12, 20)
    private val window = "Fertile window: Dec 3 to Dec 8 (estimated)"
    private val mostFertile = "Most fertile: Dec 6 to Dec 8 (estimated ovulation Dec 8)"

    private fun lines(
        today: LocalDate = LocalDate.of(2026, 11, 28),
        ovulation: LocalDate? = this.ovulation,
        nextPeriod: LocalDate? = this.nextPeriod,
        isLate: Boolean = false,
        birthControl: Boolean = false,
        positiveTest: Boolean = false,
        signsSay: FertilityLevel = FertilityLevel.UNKNOWN,
    ) = tryingToConceiveLines(
        today = today,
        windowStart = ovulation?.minusDays(5),
        windowEnd = ovulation,
        ovulation = ovulation,
        nextPeriod = nextPeriod,
        isLate = isLate,
        onHormonalBirthControl = birthControl,
        positiveTest = positiveTest,
        signsSay = signsSay,
    )

    @Test
    fun beforeWindowShowsWindowAndTestDate() {
        assertEquals(listOf(window, mostFertile, "Earliest reliable pregnancy test: Dec 20"), lines())
    }

    @Test
    fun todayInWindowIsFertileUnlessSignsConfirmedOvulation() {
        val today = LocalDate.of(2026, 12, 3)
        assertEquals("Today is a fertile day.", lines(today = today)[2])
        assertEquals(3, lines(today = today, signsSay = FertilityLevel.INFERTILE).size)
        assertEquals(3, lines(today = LocalDate.of(2026, 12, 9)).size)
    }

    @Test
    fun signsSayFertileOutsidePredictedWindow() {
        assertEquals("Today is a fertile day.", lines(signsSay = FertilityLevel.FERTILE)[2])
    }

    @Test
    fun testDateFallsBackToOvulationPlus14() {
        assertEquals("Earliest reliable pregnancy test: Dec 22", lines(nextPeriod = null).last())
    }

    @Test
    fun latePeriodSuggestsTest() {
        assertEquals("Your period is late. You could take a pregnancy test.", lines(isLate = true).last())
    }

    @Test
    fun positiveTestPointsToPregnancyMode() {
        assertEquals(
            "You logged a positive test. You can start pregnancy mode in Settings.",
            lines(isLate = true, positiveTest = true).last(),
        )
    }

    @Test
    fun birthControlReplacesWindow() {
        assertEquals(
            listOf(
                "Turn off hormonal birth control in Settings to see fertile days.",
                "Earliest reliable pregnancy test: Dec 20",
            ),
            lines(birthControl = true, signsSay = FertilityLevel.FERTILE),
        )
    }

    @Test
    fun signsOffReplacesWindow() {
        assertEquals(
            listOf(
                "Turn on fertility signs in Settings to see fertile days.",
                "Earliest reliable pregnancy test: Dec 20",
            ),
            tryingToConceiveLines(
                today = LocalDate.of(2026, 11, 28),
                windowStart = null,
                windowEnd = null,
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
