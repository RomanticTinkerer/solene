package com.solene.app.data.crypto

import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.solene.app.data.cycle.CycleDayEntity
import com.solene.app.data.cycle.CycleDayRow
import com.solene.app.data.cycle.RoomCycleDayStore
import com.solene.app.data.datastore.SealedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import okio.Buffer
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class DataLockTest {
    @get:Rule val folder = TemporaryFolder()

    /** Stands in for the Keystore: AES-GCM with a fixed key. */
    private class FakeKeystore(var works: Boolean = true) {
        private val key = SecretKeySpec(ByteArray(32) { 7 }, "AES")
        val wraps = AtomicInteger()

        fun wrap(plain: ByteArray): ByteArray {
            check(works) { "Keystore broken" }
            wraps.incrementAndGet()
            val iv = ByteArray(12) { it.toByte() }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv)) }
            return iv + cipher.doFinal(plain)
        }

        fun unwrap(wrapped: ByteArray): ByteArray {
            check(works) { "Keystore broken" }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                .apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, wrapped, 0, 12)) }
            return cipher.doFinal(wrapped, 12, wrapped.size - 12)
        }
    }

    private fun lock(keystore: FakeKeystore, sealedDataExists: () -> Boolean = { false }) = DataLock(
        keyFile = File(folder.root, "data_key"),
        sealedDataExists = sealedDataExists,
        wrap = keystore::wrap,
        unwrap = keystore::unwrap,
        pauseMs = 1,
    )

    @Test
    fun sealThenOpenGivesTheSameBytes() = runBlocking {
        val lock = lock(FakeKeystore())
        val plain = "2026-12-01 KANARIENVOGEL".encodeToByteArray()
        val sealed = lock.seal(plain)
        assertTrue(DataLock.isSealed(sealed))
        assertFalse(String(sealed, Charsets.ISO_8859_1).contains("KANARIENVOGEL"))
        assertArrayEquals(plain, lock.open(sealed))
        // A fresh IV each time.
        assertFalse(sealed.contentEquals(lock.seal(plain)))
    }

    @Test
    fun plainBytesPassThrough() = runBlocking {
        val lock = lock(FakeKeystore())
        val plain = "{\"appointments\":[]}".encodeToByteArray()
        assertArrayEquals(plain, lock.open(plain))
        assertArrayEquals(ByteArray(0), lock.open(ByteArray(0)))
    }

    @Test
    fun wrongKeyAndCutFileThrow() = runBlocking {
        val sealed = lock(FakeKeystore()).seal("secret".encodeToByteArray())
        val other = SecretKeySpec(ByteArray(32) { 1 }, "AES")
        expectThrows { DataLock.open(other, sealed) }
        val ownKeys = lock(FakeKeystore()).keys()
        expectThrows { DataLock.open(ownKeys.data, sealed.copyOf(sealed.size - 1)) }
        expectThrows { DataLock.open(ownKeys.data, sealed.copyOf(10)) }
        Unit
    }

    @Test
    fun sameDateGivesSameRowId() = runBlocking {
        val lock = lock(FakeKeystore())
        val id = lock.rowId("2026-03-14")
        assertEquals(id, lock.rowId("2026-03-14"))
        assertEquals(id, lock(FakeKeystore()).rowId("2026-03-14"))
        assertNotEquals(id, lock.rowId("2026-03-15"))
        assertFalse(id.contains("2026"))
    }

    @Test
    fun twoCallersAtOnceGetOneKey() = runBlocking {
        val keystore = FakeKeystore()
        val lock = lock(keystore)
        val sealed = (1..8).map { async(Dispatchers.Default) { lock.seal(byteArrayOf(it.toByte())) } }.awaitAll()
        assertEquals(1, keystore.wraps.get())
        val fresh = lock(keystore)
        sealed.forEachIndexed { i, bytes -> assertArrayEquals(byteArrayOf((i + 1).toByte()), fresh.open(bytes)) }
    }

    @Test
    fun rawKeyFileGetsWrappedLater() = runBlocking {
        val keystore = FakeKeystore(works = false)
        val first = lock(keystore)
        val sealed = first.seal("day".encodeToByteArray())
        val keyFile = File(folder.root, "data_key")
        assertEquals('R'.code.toByte(), keyFile.readBytes().first())
        assertFalse(first.wrapped.value)

        keystore.works = true
        val second = lock(keystore)
        assertArrayEquals("day".encodeToByteArray(), second.open(sealed))
        assertEquals('W'.code.toByte(), keyFile.readBytes().first())
        assertTrue(second.wrapped.value)
        assertArrayEquals("day".encodeToByteArray(), lock(keystore).open(sealed))
    }

    @Test
    fun missingKeyFileWithSealedDataIsGoneAndMakesNoKey() = runBlocking {
        val keystore = FakeKeystore()
        val lock = lock(keystore, sealedDataExists = { true })
        val waiting = launch(Dispatchers.Default) { lock.keys() }
        withTimeout(5_000) { lock.stuck.first { it } }
        assertFalse(File(folder.root, "data_key").exists())
        assertEquals(0, keystore.wraps.get())
        // Try again still finds no key, so it's stuck again.
        lock.retry()
        withTimeout(5_000) { lock.stuck.first { it } }
        assertFalse(File(folder.root, "data_key").exists())
        waiting.cancel()
    }

    @Test
    fun brokenKeystoreWaitsAndTryAgainContinues() = runBlocking {
        val keystore = FakeKeystore()
        val sealed = lock(keystore).seal("kept".encodeToByteArray())
        keystore.works = false
        val lock = lock(keystore, sealedDataExists = { true })
        val opened = async(Dispatchers.Default) { lock.open(sealed) }
        withTimeout(5_000) { lock.stuck.first { it } }
        keystore.works = true
        lock.retry()
        assertArrayEquals("kept".encodeToByteArray(), withTimeout(5_000) { opened.await() })
        assertFalse(lock.stuck.value)
    }

    @Test
    fun backgroundCheckNeverWaitsForAKeyThatIsGone() = runBlocking {
        val keystore = FakeKeystore()
        lock(keystore).keys()
        keystore.works = false
        val lock = lock(keystore)
        // Like DataStore, which reads in a scope of its own, so cancelling the caller doesn't end the read.
        val read: suspend () -> Unit = { withContext(SupervisorJob()) { lock.keys() } }
        assertFalse(withTimeout(5_000) { lock.isReadable(read) })
        keystore.works = true
        assertTrue(withTimeout(5_000) { lock.isReadable(read) })
    }

    @Test
    fun settingsFileIsSealedAndAPlainOneStillReads() = runBlocking {
        val lock = lock(FakeKeystore())
        val file = File(folder.root, "solene_prefs.preferences_pb")
        val serializer = SealedPreferences(lock, file)
        val name = stringPreferencesKey("display_name")
        val prefs = preferencesOf(name to "KANARIENVOGEL")

        val sealed = ByteArrayOutputStream().also { serializer.writeTo(prefs, it) }.toByteArray()
        assertTrue(DataLock.isSealed(sealed))
        assertFalse(String(sealed, Charsets.ISO_8859_1).contains("KANARIENVOGEL"))
        assertEquals("KANARIENVOGEL", serializer.readFrom(ByteArrayInputStream(sealed))[name])

        val plain = Buffer().also { PreferencesSerializer.writeTo(prefs, it) }.readByteArray()
        assertEquals("KANARIENVOGEL", serializer.readFrom(ByteArrayInputStream(plain))[name])
    }

    @Test
    fun dayRowsHideTheDateAndADamagedOneIsSkipped() = runBlocking {
        val keys = lock(FakeKeystore()).keys()
        val good = RoomCycleDayStore.seal(keys, CycleDayRow("2026-03-14", "{\"bleeding\":\"HEAVY\"}"))
        val later = RoomCycleDayStore.seal(keys, CycleDayRow("2026-03-15", "{}"))
        assertEquals(DataLock.rowId(keys, "2026-03-14"), good.dateId)
        assertFalse(String(good.sealedDay, Charsets.ISO_8859_1).contains("2026"))
        assertFalse(String(good.sealedDay, Charsets.ISO_8859_1).contains("HEAVY"))
        val damaged = CycleDayEntity(later.dateId, later.sealedDay.copyOf().also { it[it.size - 1] = (it.last() + 1).toByte() })
        assertEquals(
            listOf(CycleDayRow("2026-03-14", "{\"bleeding\":\"HEAVY\"}")),
            RoomCycleDayStore.opened(keys, listOf(damaged, good)),
        )
    }

    private inline fun expectThrows(block: () -> Unit) {
        try {
            block()
        } catch (_: Exception) {
            return
        }
        fail("Expected an exception")
    }
}
