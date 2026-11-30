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
        assertNull(evaluateEveningStepCheck(enabled = false, stepGoal = 7000, today = null, stepsToday = 2000))
        assertNull(evaluateEveningStepCheck(enabled = true, stepGoal = null, today = null, stepsToday = 2000))
        assertNull(evaluateEveningStepCheck(enabled = true, stepGoal = 0, today = null, stepsToday = 2000))
    }

    @Test
    fun skipsWhenStepGoalIsMet() {
        assertNull(evaluateEveningStepCheck(enabled = true, stepGoal = 7000, today = null, stepsToday = 7000))
        assertNull(evaluateEveningStepCheck(enabled = true, stepGoal = 7000, today = null, stepsToday = 9500))
    }

    @Test
    fun skipsWhenPainTirednessOrLowMotivationAlreadyLoggedToday() {
        val withPain = CycleDay(date = today, pain = listOf(PainType.CRAMPS))
        val withTired = CycleDay(date = today, moods = listOf(Mood.HAPPY, Mood.TIRED))
        val withUnmotivated = CycleDay(date = today, moods = listOf(Mood.UNMOTIVATED))
        val withHappy = CycleDay(date = today, moods = listOf(Mood.HAPPY))

        assertNull(evaluateEveningStepCheck(enabled = true, stepGoal = 7000, today = withPain, stepsToday = 2000))
        assertNull(evaluateEveningStepCheck(enabled = true, stepGoal = 7000, today = withTired, stepsToday = 2000))
        assertNull(evaluateEveningStepCheck(enabled = true, stepGoal = 7000, today = withUnmotivated, stepsToday = 2000))
        assertNotNull(evaluateEveningStepCheck(enabled = true, stepGoal = 7000, today = withHappy, stepsToday = 2000))
    }

    @Test
    fun fallsBackToNeutralPromptWhenBackgroundReadsUnavailable() {
        val copy = evaluateEveningStepCheck(enabled = true, stepGoal = 7000, today = null, stepsToday = null)

        assertEquals("How was today?", copy?.title)
        assertNotNull(copy?.text)
    }

    @Test
    fun suggestsGentleWalkWhenBelowStepGoal() {
        val copy = evaluateEveningStepCheck(enabled = true, stepGoal = 7000, today = null, stepsToday = 4200)

        assertEquals("4,200 of 7,000 steps today", copy?.title)
        assertNotNull(copy?.text)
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
}
