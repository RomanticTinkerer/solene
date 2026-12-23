package com.solene.app.data.applock

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AppLockTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(tempFolder.root, "lock.preferences_pb") })
    }
    private val store by lazy { AppLockStore(dataStore) }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `four and eight digit pins keep their leading zeros`() {
        val four = PinHash.create("0007")
        assertTrue(PinHash.verify("0007", four))
        assertFalse(PinHash.verify("7", four))
        assertFalse(PinHash.verify("007", four))
        assertFalse(PinHash.verify("00007", four))

        val eight = PinHash.create("00123456")
        assertTrue(PinHash.verify("00123456", eight))
        assertFalse(PinHash.verify("123456", eight))
        assertFalse(PinHash.verify("0012345", eight))
    }

    @Test
    fun `malformed stored hashes are rejected without throwing`() {
        val good = PinHash.create("1234")
        val (salt, hash) = good.split(":")
        listOf(
            "",
            ":",
            "nocolon",
            "a:b:c",
            "$salt:",
            ":$hash",
            "!!!:$hash",
            "$salt:@@@",
            "$good:extra",
        ).forEach { stored ->
            assertFalse("'$stored' should not verify", PinHash.verify("1234", stored))
        }
    }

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

        AppLockSession.unlocked = true
        AppLockSession.onStop(now = 200_000)
        AppLockSession.onStart(now = 231_000)
        assertFalse(AppLockSession.unlocked)
    }

    @Test
    fun `session relocks right away when she chose that`() = runBlocking {
        store.setPin("2468")
        store.setRelockSeconds(0)
        AppLockSession.relockAfterMs = store.settings.first().relockSeconds * 1_000L
        try {
            AppLockSession.unlocked = true
            AppLockSession.onStop(now = 5_000)
            AppLockSession.onStart(now = 5_000)
            assertFalse(AppLockSession.unlocked)
        } finally {
            AppLockSession.relockAfterMs = 30_000L
        }
    }

    @Test
    fun `rotation and a start without a stop keep the session as it was`() {
        AppLockSession.unlocked = true
        // Rotation: the old activity stops and the new one starts right away.
        AppLockSession.onStop(now = 1_000_000)
        AppLockSession.onStart(now = 1_000_050)
        assertTrue(AppLockSession.unlocked)
        // A second start with no stop in between (stoppedAt was cleared) never relocks.
        AppLockSession.onStart(now = 9_000_000)
        assertTrue(AppLockSession.unlocked)

        // Cold start: nothing ever unlocked the process, so it stays locked.
        AppLockSession.unlocked = false
        AppLockSession.onStart(now = 0)
        assertFalse(AppLockSession.unlocked)
    }

    @Test
    fun `four wrong pins then the right one starts the count over`() {
        val attempts = PinAttempts()
        repeat(4) { attempts.recordFailure(now = 0) }
        assertEquals(4, attempts.failures)
        attempts.reset() // what unlock() does
        repeat(4) { attempts.recordFailure(now = 0) }
        assertEquals(0, attempts.remainingWaitMs(0))
    }

    @Test
    fun `a lockout that ended in the past does not block`() {
        val attempts = PinAttempts()
        attempts.restore(failures = 0, blockedUntil = 5_000)
        // The clock jumped forward a day.
        assertEquals(0, attempts.remainingWaitMs(86_400_000))
    }

    @Test
    fun `lockout survives a restart through the store`() = runBlocking {
        store.setPin("2468")
        val before = PinAttempts()
        repeat(5) {
            assertFalse(store.checkPin("1111"))
            before.recordFailure(now = 10_000)
            store.saveAttempts(before)
        }

        // A new process: fresh counter, loaded from disk.
        val after = PinAttempts()
        store.restoreAttempts(after)
        assertEquals(20_000, after.remainingWaitMs(20_000))

        // Three more wrong ones after the wait, then a restart, keep the count.
        repeat(3) { after.recordFailure(now = 50_000) }
        store.saveAttempts(after)
        val again = PinAttempts()
        store.restoreAttempts(again)
        assertEquals(3, again.failures)
    }

    @Test
    fun `a correct pin and turning the lock off both clear the saved count`() = runBlocking {
        store.setPin("13579")
        assertTrue(store.checkPin("13579"))
        assertTrue(store.settings.first().enabled)

        val attempts = PinAttempts()
        repeat(3) { attempts.recordFailure(now = 0) }
        store.saveAttempts(attempts)
        attempts.reset()
        store.saveAttempts(attempts)
        PinAttempts().also { store.restoreAttempts(it) }.let { assertEquals(0, it.failures) }

        repeat(5) { attempts.recordFailure(now = 1_000) }
        store.saveAttempts(attempts)
        store.setBiometric(true)
        store.disable()
        val restored = PinAttempts().also { store.restoreAttempts(it) }
        assertEquals(0, restored.failures)
        assertEquals(0, restored.remainingWaitMs(1_000))
        assertEquals(AppLockSettings(enabled = false, biometric = false), store.settings.first())
        assertFalse(store.checkPin("13579"))
    }

    @Test
    fun `wrong pins count together wherever they are typed`() = runBlocking {
        store.setPin("2468")
        val attempts = PinAttempts()
        repeat(5) { assertFalse(store.tryPin("1111", attempts)) }
        assertFalse("the right PIN has to wait too", store.tryPin("2468", attempts))
        assertTrue(PinAttempts().also { store.restoreAttempts(it) }.remainingWaitMs(System.currentTimeMillis()) > 0)

        attempts.restore(failures = 4, blockedUntil = 0)
        assertTrue(store.tryPin("2468", attempts))
        assertEquals(0, PinAttempts().also { store.restoreAttempts(it) }.failures)
    }

    @Test
    fun `a corrupt saved hash reads as a wrong pin`() = runBlocking {
        dataStore.edit { it[stringPreferencesKey("app_lock_pin_hash")] = ":" }
        assertTrue(store.settings.first().enabled)
        assertFalse(store.checkPin("1234"))
    }
}
