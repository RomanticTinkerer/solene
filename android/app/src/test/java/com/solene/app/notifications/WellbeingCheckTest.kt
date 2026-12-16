package com.solene.app.notifications

import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class WellbeingCheckTest {

    private val today = LocalDate.of(2026, 10, 10)
    private val sevenPm = LocalTime.of(19, 0)

    @Test
    fun returnsNullWhenDisabledOrGoalMissing() {
        assertNull(evaluateEveningCheck(enabled = false, stepGoal = 7000, today = null, stepsToday = 2000))
        assertNull(evaluateEveningCheck(enabled = true, stepGoal = null, today = null, stepsToday = 2000))
        assertNull(evaluateEveningCheck(enabled = true, stepGoal = 0, today = null, stepsToday = 2000))
    }

    @Test
    fun skipsWhenStepGoalIsMet() {
        assertNull(evaluateEveningCheck(enabled = true, stepGoal = 7000, today = null, stepsToday = 7000))
        assertNull(evaluateEveningCheck(enabled = true, stepGoal = 7000, today = null, stepsToday = 9500))
    }

    @Test
    fun skipsWhenPainTirednessOrLowMotivationAlreadyLoggedToday() {
        val withPain = CycleDay(date = today, pain = listOf(PainType.CRAMPS))
        val withTired = CycleDay(date = today, moods = listOf(Mood.HAPPY, Mood.TIRED))
        val withUnmotivated = CycleDay(date = today, moods = listOf(Mood.UNMOTIVATED))
        val withHappy = CycleDay(date = today, moods = listOf(Mood.HAPPY))

        assertNull(evaluateEveningCheck(enabled = true, stepGoal = 7000, today = withPain, stepsToday = 2000))
        assertNull(evaluateEveningCheck(enabled = true, stepGoal = 7000, today = withTired, stepsToday = 2000))
        assertNull(evaluateEveningCheck(enabled = true, stepGoal = 7000, today = withUnmotivated, stepsToday = 2000))
        assertNotNull(evaluateEveningCheck(enabled = true, stepGoal = 7000, today = withHappy, stepsToday = 2000))
    }

    @Test
    fun fallsBackToNeutralPromptWhenBackgroundReadsUnavailable() {
        val copy = evaluateEveningCheck(enabled = true, stepGoal = 7000, today = null, stepsToday = null)

        assertEquals("How was today?", copy?.title)
        assertNotNull(copy?.text)
    }

    @Test
    fun suggestsGentleWalkWhenBelowStepGoal() {
        val copy = evaluateEveningCheck(enabled = true, stepGoal = 7000, today = null, stepsToday = 4200)

        assertEquals("4,200 of 7,000 steps today", copy?.title)
        assertNotNull(copy?.text)
    }

    @Test
    fun stepOnlyGoalIgnoresCalories() {
        assertNull(evaluateEveningCheck(enabled = true, stepGoal = 7000, today = null, stepsToday = 8000, caloriesToday = 10))
        assertEquals(
            "4,200 of 7,000 steps today",
            evaluateEveningCheck(enabled = true, stepGoal = 7000, today = null, stepsToday = 4200, caloriesToday = 900)?.title,
        )
    }

    @Test
    fun calorieOnlyGoalIgnoresSteps() {
        assertNull(evaluateEveningCheck(enabled = true, stepGoal = null, today = null, stepsToday = 100, calorieGoal = 300, caloriesToday = 320))
        val copy = evaluateEveningCheck(enabled = true, stepGoal = null, today = null, stepsToday = 20000, calorieGoal = 300, caloriesToday = 180)
        assertEquals("180 of 300 active kcal today", copy?.title)
        assertEquals(
            "How was today?",
            evaluateEveningCheck(enabled = true, stepGoal = null, today = null, stepsToday = 5000, calorieGoal = 300, caloriesToday = null)?.title,
        )
    }

    @Test
    fun combinedGoalsSkipOnlyWhenBothMet() {
        fun check(steps: Long?, kcal: Long?) =
            evaluateEveningCheck(enabled = true, stepGoal = 7000, today = null, stepsToday = steps, calorieGoal = 300, caloriesToday = kcal)

        assertNull(check(7000, 300))
        assertEquals("180 of 300 active kcal today", check(9000, 180)?.title)
        assertEquals("4,200 of 7,000 steps today", check(4200, 400)?.title)
        assertEquals("4,200 of 7,000 steps and 180 of 300 active kcal today", check(4200, 180)?.title)
        // One reading missing: judge on the one we have.
        assertNull(check(8000, null))
        assertEquals("How was today?", check(null, null)?.title)
    }

    @Test
    fun homeCardHiddenBeforeCheckTimeAndShownAtOrAfter() {
        assertNull(
            evaluateEveningCheckInCard(
                enabled = true,
                stepGoal = 7000,
                today = today,
                nowTime = LocalTime.of(18, 59),
                checkTime = sevenPm,
                todayDay = null,
                stepsToday = 2000,
                dismissedDate = null,
            ),
        )
        assertNotNull(
            evaluateEveningCheckInCard(
                enabled = true,
                stepGoal = 7000,
                today = today,
                nowTime = sevenPm,
                checkTime = sevenPm,
                todayDay = null,
                stepsToday = 2000,
                dismissedDate = null,
            ),
        )
    }

    @Test
    fun homeCardHidesWhenDismissedTodayAndReturnsNextDay() {
        assertNull(
            evaluateEveningCheckInCard(
                enabled = true,
                stepGoal = 7000,
                today = today,
                nowTime = LocalTime.of(20, 0),
                checkTime = sevenPm,
                todayDay = null,
                stepsToday = null,
                dismissedDate = today,
            ),
        )
        assertNotNull(
            evaluateEveningCheckInCard(
                enabled = true,
                stepGoal = 7000,
                today = today.plusDays(1),
                nowTime = LocalTime.of(20, 0),
                checkTime = sevenPm,
                todayDay = null,
                stepsToday = null,
                dismissedDate = today,
            ),
        )
    }

    @Test
    fun homeCardHidesOnceSymptomLoggedOrDuringPregnancy() {
        assertNull(
            evaluateEveningCheckInCard(
                enabled = true,
                stepGoal = 7000,
                today = today,
                nowTime = LocalTime.of(20, 0),
                checkTime = sevenPm,
                todayDay = CycleDay(date = today, moods = listOf(Mood.UNMOTIVATED)),
                stepsToday = 2000,
                dismissedDate = null,
            ),
        )
        assertNull(
            evaluateEveningCheckInCard(
                enabled = true,
                stepGoal = 7000,
                today = today,
                nowTime = LocalTime.of(20, 0),
                checkTime = sevenPm,
                todayDay = null,
                stepsToday = 2000,
                dismissedDate = null,
                isPregnant = true,
            ),
        )
    }

    @Test
    fun aBrokenGoalMultiplierDoesNotThrow() {
        assertEquals(7000, effectiveGoal(7000, WellbeingPhase.LUTEAL, mapOf(WellbeingPhase.LUTEAL to Float.NaN)))
        assertEquals(7000, effectiveGoal(7000, WellbeingPhase.LUTEAL, mapOf(WellbeingPhase.LUTEAL to Float.POSITIVE_INFINITY)))
    }
}
