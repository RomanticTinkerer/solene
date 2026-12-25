package com.solene.app.ui.onboarding

import com.solene.app.data.partner.PartnerRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class OnboardingFlowTest {

    private val today = LocalDate.of(2026, 12, 7)

    @Test
    fun trackerAndPartnerSteps() {
        assertEquals(
            listOf(
                OnboardingStep.WELCOME,
                OnboardingStep.GOAL,
                OnboardingStep.PERIOD_DATE,
                OnboardingStep.PERIOD_LENGTH,
                OnboardingStep.CYCLE_LENGTH,
                OnboardingStep.REMINDERS,
                OnboardingStep.PRIVACY,
                OnboardingStep.SHARE_WITH_PARTNER,
            ),
            stepsFor(PartnerRole.TRACKER),
        )
        assertEquals(
            listOf(
                OnboardingStep.WELCOME,
                OnboardingStep.PERMISSIONS,
                OnboardingStep.PRIVACY,
                OnboardingStep.PAIR_WITH_PARTNER,
            ),
            stepsFor(PartnerRole.PARTNER),
        )
    }

    @Test
    fun pregnantNoDateAndImportedPeriodsSkipWhatIsKnown() {
        val noPeriodQuestions = listOf(
            OnboardingStep.WELCOME,
            OnboardingStep.GOAL,
            OnboardingStep.REMINDERS,
            OnboardingStep.PRIVACY,
            OnboardingStep.SHARE_WITH_PARTNER,
        )
        assertEquals(noPeriodQuestions, stepsFor(PartnerRole.TRACKER, pregnant = true))
        assertEquals(noPeriodQuestions, stepsFor(PartnerRole.TRACKER, hasPeriod = true, knowsCycle = true))
        assertFalse(OnboardingStep.PERIOD_LENGTH in stepsFor(PartnerRole.TRACKER, noPeriodDate = true))
        assertTrue(OnboardingStep.CYCLE_LENGTH in stepsFor(PartnerRole.TRACKER, hasPeriod = true))
    }

    @Test
    fun periodDaysNeverGoPastToday() {
        val yesterday = OnboardingUiState(
            answers = SetupAnswers(role = PartnerRole.TRACKER, lastPeriod = today.minusDays(1).toString()),
            today = today,
        )
        // Started yesterday: at most two days, whatever the stepper said before.
        assertEquals(2, yesterday.periodDays)
        assertTrue(yesterday.canBeStillGoing)
        assertEquals(2, yesterday.copy(answers = yesterday.answers.copy(stillGoing = true)).periodDays)
        // Its last day is today, so it may still be going: no usual length is stored for it.
        assertTrue(yesterday.periodMayBeRunning)

        val longAgo = yesterday.copy(answers = yesterday.answers.copy(lastPeriod = today.minusDays(40).toString(), stillGoing = true))
        assertFalse(longAgo.canBeStillGoing)
        assertEquals(5, longAgo.periodDays)
        assertFalse(longAgo.periodMayBeRunning)
    }

    @Test
    fun notSureAndDontRememberNeedNoNumberOrDate() {
        val state = OnboardingUiState(
            answers = SetupAnswers(role = PartnerRole.TRACKER, noPeriodDate = true, cycleNotSure = true),
            today = today,
        )
        assertNull(validationForCompletion(state))
        val nothing = state.copy(answers = SetupAnswers(role = PartnerRole.TRACKER))
        assertEquals(com.solene.app.R.string.onboarding_err_period_date, validationForCompletion(nothing))
    }

    @Test
    fun partnerScreenOpensOnlyWhenRequestedOrInPartnerRole() {
        val trackerDefault = OnboardingUiState(answers = SetupAnswers(role = PartnerRole.TRACKER), today = today)
        assertFalse(trackerDefault.shouldOpenPartnerOnDone)
        assertTrue(trackerDefault.copy(answers = trackerDefault.answers.copy(shareWithPartnerNow = true)).shouldOpenPartnerOnDone)
        assertTrue(OnboardingUiState(answers = SetupAnswers(role = PartnerRole.PARTNER), today = today).shouldOpenPartnerOnDone)
    }
}
