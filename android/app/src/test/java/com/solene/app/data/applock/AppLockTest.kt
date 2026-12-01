package com.solene.app.data.applock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockTest {

    @Test
    fun `pin hash verifies the right pin only`() {
        val stored = PinHash.create("4821")
        assertFalse(stored.contains("4821"))
        assertTrue(PinHash.verify("4821", stored))
        assertFalse(PinHash.verify("4822", stored))
        assertFalse(PinHash.verify("48210", stored))
        assertFalse(PinHash.verify("4821", "garbage"))
    }

    @Test
    fun `same pin with different salts gives different hashes`() {
        val a = PinHash.create("123456")
        val b = PinHash.create("123456")
        assertNotEquals(a, b)
        assertTrue(PinHash.verify("123456", a))
        assertTrue(PinHash.verify("123456", b))
    }

    @Test
    fun `five wrong pins block for thirty seconds then allow more tries`() {
        val attempts = PinAttempts()
        repeat(4) { attempts.recordFailure(now = 1_000) }
        assertEquals(0, attempts.remainingWaitMs(1_000))

        attempts.recordFailure(now = 2_000)
        assertEquals(30_000, attempts.remainingWaitMs(2_000))
        assertEquals(10_000, attempts.remainingWaitMs(22_000))
        assertEquals(0, attempts.remainingWaitMs(32_000))

        // The count starts over after the wait.
        attempts.recordFailure(now = 33_000)
        assertEquals(0, attempts.remainingWaitMs(33_000))
    }

    @Test
    fun `reset clears the wait`() {
        val attempts = PinAttempts()
        repeat(5) { attempts.recordFailure(now = 0) }
        attempts.reset()
        assertEquals(0, attempts.remainingWaitMs(0))
    }

    @Test
    fun `restored attempts keep counting and a far future lockout is cut to thirty seconds`() {
        val attempts = PinAttempts()
        attempts.restore(failures = 4, blockedUntil = 0)
        attempts.recordFailure(now = 1_000)
        assertEquals(30_000, attempts.remainingWaitMs(1_000))

        // The clock went back a day after the lockout was saved.
        attempts.restore(failures = 0, blockedUntil = 86_400_000)
        assertEquals(30_000, attempts.remainingWaitMs(0))
        assertEquals(0, attempts.remainingWaitMs(30_000))
    }

    @Test
    fun `session relocks only after thirty seconds in the background`() {
        AppLockSession.unlocked = true
        AppLockSession.onStop(now = 0)
        AppLockSession.onStart(now = 29_999)
        assertTrue(AppLockSession.unlocked)

        AppLockSession.onStop(now = 100_000)
        AppLockSession.onStart(now = 130_000)
        assertFalse(AppLockSession.unlocked)
    }
}
