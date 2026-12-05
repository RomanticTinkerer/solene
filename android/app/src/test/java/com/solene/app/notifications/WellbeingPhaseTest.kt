package com.solene.app.notifications

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class WellbeingPhaseTest {

    private val date = LocalDate.of(2026, 10, 10)
    private val bleeding = CycleDay(date = date, bleeding = BleedingIntensity.entries.first())

    @Test
    fun mapsBleedingAndFertilityPhase() {
        assertEquals(WellbeingPhase.UNKNOWN, wellbeingPhase(null, 0))
        assertEquals(WellbeingPhase.FOLLICULAR, wellbeingPhase(null, 1))
        assertEquals(WellbeingPhase.FERTILE, wellbeingPhase(CycleDay(date = date), 2))
        assertEquals(WellbeingPhase.LUTEAL, wellbeingPhase(null, 3))
        // Bleeding today wins over any fertility phase.
        for (phase in 0..3) assertEquals(WellbeingPhase.MENSTRUAL, wellbeingPhase(bleeding, phase))
    }

    @Test
    fun defaultMultipliersKeepTheRawGoal() {
        for (phase in WellbeingPhase.entries) assertEquals(7000, effectiveGoal(7000, phase, emptyMap()))
        assertNull(effectiveGoal(null, WellbeingPhase.MENSTRUAL, emptyMap()))
        assertNull(effectiveGoal(0, WellbeingPhase.MENSTRUAL, emptyMap()))
    }

    @Test
    fun menstrualMultiplierAppliesOnlyOnBleedingDays() {
        val multipliers = mapOf(WellbeingPhase.MENSTRUAL to 0.7f)

        assertEquals(4900, effectiveGoal(7000, wellbeingPhase(bleeding, 1), multipliers))
        assertEquals(7000, effectiveGoal(7000, wellbeingPhase(null, 1), multipliers))
        assertEquals(7000, effectiveGoal(7000, WellbeingPhase.UNKNOWN, mapOf(WellbeingPhase.UNKNOWN to 0.5f)))
    }
}
