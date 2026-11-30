package com.solene.app.notifications

import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class WellbeingCheckTest {

    private val today = LocalDate.of(2026, 10, 10)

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
    fun skipsWhenPainOrTirednessAlreadyLoggedToday() {
        val withPain = CycleDay(date = today, pain = listOf(PainType.CRAMPS))
        val withTired = CycleDay(date = today, mood = Mood.TIRED)
        val withHappy = CycleDay(date = today, mood = Mood.HAPPY)

        assertNull(evaluateEveningStepCheck(enabled = true, stepGoal = 7000, today = withPain, stepsToday = 2000))
        assertNull(evaluateEveningStepCheck(enabled = true, stepGoal = 7000, today = withTired, stepsToday = 2000))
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
}
