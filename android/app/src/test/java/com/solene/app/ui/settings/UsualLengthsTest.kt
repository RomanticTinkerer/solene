package com.solene.app.ui.settings

import com.solene.app.data.datastore.UserProfile
import com.solene.app.domain.model.CompletedCycle
import com.solene.app.domain.model.CycleStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class UsualLengthsTest {
    private val day = LocalDate.of(2026, 3, 1)

    private fun stats(vararg cycles: CompletedCycle) = CycleStats(
        averageCycleLength = cycles.map { it.length }.average(),
        minimumCycleLength = cycles.minOf { it.length },
        maximumCycleLength = cycles.maxOf { it.length },
        standardDeviation = 0.0,
        numberOfCycles = cycles.size,
        cycleLengths = cycles.map { it.length },
        cycles = cycles.toList(),
    )

    @Test
    fun setupCyclesAreNotCalledLogged() {
        val setup = CompletedCycle(day, 40, enteredAtSetup = true)
        assertNull(usualLengths(UserProfile(), stats(setup)).loggedCycle)
        assertEquals(29.0, usualLengths(UserProfile(), stats(setup, CompletedCycle(day, 28), CompletedCycle(day, 30))).loggedCycle!!, 0.0)
    }
}
