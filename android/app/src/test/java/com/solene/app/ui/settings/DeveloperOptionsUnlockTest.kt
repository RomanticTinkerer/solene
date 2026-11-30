package com.solene.app.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeveloperOptionsUnlockTest {

    @Test
    fun countsSevenTapsWithCountdownFromFourthTap() {
        var count = 0
        repeat(3) {
            val outcome = evaluateDeveloperTap(count, alreadyUnlocked = false)
            assertFalse(outcome.unlocked)
            assertNull(outcome.message)
            count = outcome.nextCount
        }

        val expectedCountdowns = listOf(
            "3 taps away from developer options",
            "2 taps away from developer options",
            "1 tap away from developer options",
        )
        expectedCountdowns.forEach { expected ->
            val outcome = evaluateDeveloperTap(count, alreadyUnlocked = false)
            assertFalse(outcome.unlocked)
            assertEquals(expected, outcome.message)
            count = outcome.nextCount
        }

        val unlock = evaluateDeveloperTap(count, alreadyUnlocked = false)
        assertTrue(unlock.unlocked)
        assertEquals(0, unlock.nextCount)
        assertEquals("Developer options unlocked", unlock.message)

        val extraTap = evaluateDeveloperTap(unlock.nextCount, alreadyUnlocked = true)
        assertTrue(extraTap.unlocked)
        assertEquals("Developer options are already on", extraTap.message)
    }
}
