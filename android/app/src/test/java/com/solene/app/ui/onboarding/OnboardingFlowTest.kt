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
    fun trackerAndPartnerStepsIncludePermissionsPrivacyAndPartnerStep() {
        assertEquals(
            listOf(
                OnboardingStep.WELCOME,
                OnboardingStep.PERIOD_DATE,
                OnboardingStep.PERIOD_INTENSITY,
                OnboardingStep.CYCLE_INFO,
                OnboardingStep.OVULATION_TIMING,
                OnboardingStep.PERMISSIONS,
                OnboardingStep.PRIVACY,
                OnboardingStep.SHARE_WITH_PARTNER,
            ),
            stepsForRole(PartnerRole.TRACKER),
        )
        assertEquals(
            listOf(
                OnboardingStep.WELCOME,
                OnboardingStep.PERMISSIONS,
                OnboardingStep.PRIVACY,
                OnboardingStep.PAIR_WITH_PARTNER,
            ),
            stepsForRole(PartnerRole.PARTNER),
        )
    }

    @Test
    fun privacyStepAllowsScreenshotsByDefaultAndNeedsNoValidation() {
        val state = OnboardingUiState(today = today, role = PartnerRole.TRACKER)
        assertFalse(state.blockScreenshots)
        assertNull(validationForStep(OnboardingStep.PRIVACY, state, today))
    }

    @Test
    fun partnerScreenOpensOnlyWhenRequestedOrInPartnerRole() {
        val trackerDefault = OnboardingUiState(today = today, role = PartnerRole.TRACKER)
        assertFalse(trackerDefault.shareWithPartnerNow)
        assertFalse(trackerDefault.shouldOpenPartnerOnDone)

        val trackerOptIn = trackerDefault.copy(shareWithPartnerNow = true)
        assertTrue(trackerOptIn.shouldOpenPartnerOnDone)

        val partner = OnboardingUiState(today = today, role = PartnerRole.PARTNER)
        assertTrue(partner.shouldOpenPartnerOnDone)
    }

    @Test
    fun completionValidationAllowsSkippingAllOptionalSteps() {
        val partner = OnboardingUiState(today = today, role = PartnerRole.PARTNER)
        assertNull(validationForCompletion(partner, today))

        val tracker = OnboardingUiState(
            today = today,
            role = PartnerRole.TRACKER,
            lastPeriodDate = today.minusDays(5),
            periodDayScores = listOf(3, 2, 1, 0, 0, 0, 0),
            averageCycleLength = 28,
        )
        assertNull(validationForCompletion(tracker, today))
    }
}
