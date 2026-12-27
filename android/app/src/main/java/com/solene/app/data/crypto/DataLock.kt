package com.solene.app.data.crypto

import android.content.Context
import androidx.datastore.preferences.preferencesDataStoreFile
import com.solene.app.data.cycle.SoleneCycleDatabase
import com.solene.app.data.partner.KeystoreWrap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Locks everything Solene keeps on this phone with one AES-256-GCM key, used from memory.
 *
 * The key lives only in [keyFile], wrapped by a Keystore key ([wrap], [unwrap]). Where the Keystore can't wrap,
 * the file holds the raw key and the next start tries again, so sealed data always has the one format.
 * A key file that can't be read, or is missing while sealed data exists, sets [stuck] and everything that
 * needs the data waits until [retry]. A new key is only ever made when nothing sealed is on disk.
 */
class DataLock(
    private val keyFile: File,
    /** True when sealed data is already on disk, so a missing key file means the key is gone. */
    private val sealedDataExists: () -> Boolean,
    private val wrap: (ByteArray) -> ByteArray,
    private val unwrap: (ByteArray) -> ByteArray,
    private val pauseMs: Long = 500,
) {
    class Keys internal constructor(raw: ByteArray) {
        internal val data: SecretKey = SecretKeySpec(raw, "AES")
        /** For row ids. Derived, so the data key itself never goes into a MAC. */
        internal val ids: SecretKey = SecretKeySpec(hmac(SecretKeySpec(raw, MAC), ID_KEY_LABEL), MAC)
    }

    private val gate = Mutex()
    @Volatile private var loaded: Keys? = null
    private val _stuck = MutableStateFlow(false)
    private val _wrapped = MutableStateFlow(false)

    /** True while the key or the settings file can't be opened. Nothing reads or writes until [retry]. */
    val stuck: StateFlow<Boolean> = _stuck.asStateFlow()

    /** True once the key in use is wrapped by the Keystore. */
    val wrapped: StateFlow<Boolean> = _wrapped.asStateFlow()

    /** Throws only when no key exists yet and none could be saved. Otherwise waits while the key can't be read. */
    suspend fun keys(): Keys {
        loaded?.let { return it }
        while (true) {
            gate.withLock {
                loaded?.let { return it }
                // The Keystore fails for a moment now and then, mostly right after a reboot.
                repeat(TRIES) { attempt ->
                    if (attempt > 0) delay(pauseMs)
                    val keys = try {
                        withContext(Dispatchers.IO) { load() }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: NoKeyYet) {
                        // Nothing is sealed, so nothing is lost. The write that needed the key fails like a full disk.
                        throw IOException("Couldn't save a data key", e.cause)
                    } catch (_: Exception) {
                        null
                    }
                    if (keys != null) {
                        loaded = keys
                        _stuck.value = false
                        return keys
                    }
                }
            }
            waitForRetry()
        }
    }

    suspend fun seal(plain: ByteArray): ByteArray = seal(keys().data, plain)

    /** Bytes that aren't sealed come back as they are. That's the whole migration for plain files. */
    suspend fun open(bytes: ByteArray): ByteArray = if (isSealed(bytes)) open(keys().data, bytes) else bytes

    /** The row id for a day: the same date always gives the same id, and the id doesn't give the date away. */
    suspend fun rowId(date: String): String = rowId(keys(), date)

    /** For a reader that can't open what it found with a working key. Returns after [retry]. */
    suspend fun waitForRetry() {
        _stuck.value = true
        _stuck.first { !it }
    }

    /** "Try again": everything waiting tries once more. */
    fun retry() {
        _stuck.value = false
    }

    /**
     * For receivers and jobs: true once [read] went through and there is a key, false when the data can't be opened.
     * Never waits for "Try again", so background work can stop early and leave alarms, planned times and files as they are.
     * Asks twice with a pause, because right after a reboot the Keystore can need a moment.
     */
    suspend fun isReadable(read: suspend () -> Unit): Boolean {
        repeat(2) { attempt ->
            if (attempt > 0) {
                delay(pauseMs * 4)
                retry()
            }
            // Not a child of this function. DataStore reads in a scope of its own, so a read that waits for the key
            // can't be cancelled from here, and as a child it would keep this function from ever returning.
            val done = CoroutineScope(Dispatchers.IO).async {
                runCatching {
                    read()
                    // Fails only when no key exists yet and none could be saved. Nothing sealed is lost then.
                    runCatching { keys() }
                }.isSuccess
            }
            if (merge(stuck.filter { it }.map { false }, flow { emit(done.await()) }).first()) return true
        }
        return false
    }

    private fun load(): Keys {
        if (!keyFile.exists()) {
            check(!sealedDataExists()) { "The data key is gone" }
            return Keys(create())
        }
        val stored = keyFile.readBytes()
        val body = stored.copyOfRange(1, stored.size)
        return when (stored.first()) {
            WRAPPED -> Keys(unwrap(body).also { check(it.size == KEY_BYTES) }).also { _wrapped.value = true }
            RAW -> {
                check(body.size == KEY_BYTES)
                // ponytail: a failed save here keeps the raw file, the next start tries again.
                runCatching { tryToWrap(body) }
                Keys(body)
            }
            else -> error("Damaged key file")
        }
    }

    private fun create(): ByteArray {
        val raw = ByteArray(KEY_BYTES).also(random::nextBytes)
        try {
            tryToWrap(raw)
        } catch (e: Exception) {
            throw NoKeyYet(e)
        }
        return raw
    }

    /**
     * Saves [raw] wrapped when the Keystore can, otherwise raw. Either way the file is read back and checked,
     * so the key is safely on disk before anything is sealed with it. Throws only when neither could be saved.
     */
    private fun tryToWrap(raw: ByteArray) {
        val wrappedFile = try {
            byteArrayOf(WRAPPED) + wrap(raw).also { check(unwrap(it).contentEquals(raw)) }
        } catch (_: Exception) {
            null
        }
        if (wrappedFile != null) {
            val saved = runCatching {
                writeAtomically(keyFile, wrappedFile)
                val back = keyFile.readBytes()
                back.contentEquals(wrappedFile) && unwrap(back.copyOfRange(1, back.size)).contentEquals(raw)
            }.getOrDefault(false)
            if (saved) {
                _wrapped.value = true
                return
            }
        }
        val rawFile = byteArrayOf(RAW) + raw
        // Already there when this is the retry for a raw key. The only copy isn't rewritten for nothing.
        if (keyFile.isFile && keyFile.readBytes().contentEquals(rawFile)) return
        writeAtomically(keyFile, rawFile)
        if (!keyFile.readBytes().contentEquals(rawFile)) throw IOException("The data key didn't read back")
        _wrapped.value = false
    }

    private class NoKeyYet(cause: Exception) : Exception(cause)

    companion object {
        private const val TRIES = 3
        private const val KEY_BYTES = 32
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
        private const val MAC = "HmacSHA256"
        private const val WRAPPED: Byte = 'W'.code.toByte()
        private const val RAW: Byte = 'R'.code.toByte()
        private val ID_KEY_LABEL = "solene day row ids".encodeToByteArray()

        /** "SLN" and format version 1. No plain file Solene writes starts like this. */
        private val MAGIC = byteArrayOf('S'.code.toByte(), 'L'.code.toByte(), 'N'.code.toByte(), 1)
        private val random = SecureRandom()

        fun isSealed(bytes: ByteArray): Boolean =
            bytes.size >= MAGIC.size && MAGIC.indices.all { bytes[it] == MAGIC[it] }

        /** The magic bytes, a fresh 12 byte IV, then ciphertext and tag. */
        internal fun seal(key: SecretKey, plain: ByteArray): ByteArray {
            val iv = ByteArray(IV_BYTES).also(random::nextBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(MAGIC)
            return MAGIC + iv + cipher.doFinal(plain)
        }

        /** Throws on a wrong key, a cut file or any changed byte. */
        internal fun open(key: SecretKey, sealed: ByteArray): ByteArray {
            if (!isSealed(sealed) || sealed.size < MAGIC.size + IV_BYTES + TAG_BITS / 8) {
                throw GeneralSecurityException("Not a sealed file")
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, MAGIC.size, IV_BYTES))
            cipher.updateAAD(MAGIC)
            val start = MAGIC.size + IV_BYTES
            return cipher.doFinal(sealed, start, sealed.size - start)
        }

        internal fun rowId(keys: Keys, date: String): String =
            Base64.getEncoder().encodeToString(hmac(keys.ids, date.encodeToByteArray()))

        private fun hmac(key: SecretKey, message: ByteArray): ByteArray =
            Mac.getInstance(MAC).apply { init(key) }.doFinal(message)

        @Volatile private var instance: DataLock? = null

        /** One per process, so only one key is ever made. */
        fun get(context: Context): DataLock = instance ?: synchronized(this) {
            instance ?: context.applicationContext.let { app ->
                val keystore = KeystoreWrap("solene_data_wrap")
                DataLock(
                    keyFile = File(app.filesDir, "data_key"),
                    sealedDataExists = {
                        val prefs = app.preferencesDataStoreFile("solene_prefs")
                        val head = ByteArray(MAGIC.size)
                        val read = runCatching { prefs.inputStream().use { it.read(head) } }.getOrDefault(0)
                        (read == MAGIC.size && isSealed(head)) || app.getDatabasePath(SoleneCycleDatabase.NAME).exists()
                    },
                    wrap = keystore::wrap,
                    unwrap = keystore::unwrap,
                ).also { instance = it }
            }
        }
    }
}

val Context.dataLock: DataLock get() = DataLock.get(this)

/** Writes next to [file], syncs, then renames, so a power cut leaves the old file or the new one. The rename is synced too. */
fun writeAtomically(file: File, bytes: ByteArray) {
    val tmp = File(file.path + ".tmp")
    FileOutputStream(tmp).use {
        it.write(bytes)
        it.fd.sync()
    }
    if (!tmp.renameTo(file)) {
        tmp.delete()
        throw IOException("Couldn't save ${file.name}")
    }
    // Otherwise a power cut could take back the new key file and leave the days that were sealed with it.
    runCatching { FileChannel.open(file.absoluteFile.parentFile!!.toPath(), StandardOpenOption.READ).use { it.force(true) } }
}

/** Seals [plain] into [file]. */
suspend fun DataLock.writeSealed(file: File, plain: ByteArray) {
    val sealed = seal(plain)
    withContext(Dispatchers.IO) { writeAtomically(file, sealed) }
}

/** Null when [file] isn't there. A plain file comes back as it is. */
suspend fun DataLock.readOpened(file: File): ByteArray? {
    val bytes = withContext(Dispatchers.IO) { file.takeIf { it.isFile }?.readBytes() } ?: return null
    return open(bytes)
}
