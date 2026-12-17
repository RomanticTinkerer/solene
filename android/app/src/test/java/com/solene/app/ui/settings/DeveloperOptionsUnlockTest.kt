package com.solene.app.ui.settings

import com.solene.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeveloperOptionsUnlockTest {

    @Test
    fun countsSevenTapsWithCountdownFromFourthTap() {
        var count = 0
        repeat(3) {
            val outcome = evaluateDeveloperTap(count, alreadyUnlocked = false)
            assertFalse(outcome.unlocked)
            assertEquals(0, outcome.messageRes)
            assertEquals(0, outcome.messagePlural)
            count = outcome.nextCount
        }

        listOf(3, 2, 1).forEach { remaining ->
            val outcome = evaluateDeveloperTap(count, alreadyUnlocked = false)
            assertFalse(outcome.unlocked)
            assertEquals(R.plurals.settings_dev_taps_away, outcome.messagePlural)
            assertEquals(remaining, outcome.messageCount)
            count = outcome.nextCount
        }

        val unlock = evaluateDeveloperTap(count, alreadyUnlocked = false)
        assertTrue(unlock.unlocked)
        assertEquals(0, unlock.nextCount)
        assertEquals(R.string.settings_dev_unlocked, unlock.messageRes)

        val extraTap = evaluateDeveloperTap(unlock.nextCount, alreadyUnlocked = true)
        assertTrue(extraTap.unlocked)
        assertEquals(R.string.settings_dev_already_on, extraTap.messageRes)
    }
}
