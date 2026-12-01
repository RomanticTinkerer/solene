package com.solene.app.data.applock

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.solene.app.data.datastore.soleneDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Salted PBKDF2 hash of the PIN, stored as "salt:hash" in Base64. The PIN itself is never kept. */
object PinHash {
    private const val ITERATIONS = 100_000
    private const val KEY_BITS = 256

    fun create(pin: String, salt: ByteArray = ByteArray(16).also(SecureRandom()::nextBytes)): String {
        val encoder = Base64.getEncoder()
        return encoder.encodeToString(salt) + ":" + encoder.encodeToString(derive(pin, salt))
    }

    fun verify(pin: String, stored: String): Boolean {
        val parts = stored.split(":")
        if (parts.size != 2) return false
        val decoder = Base64.getDecoder()
        val salt = runCatching { decoder.decode(parts[0]) }.getOrNull() ?: return false
        val hash = runCatching { decoder.decode(parts[1]) }.getOrNull() ?: return false
        return MessageDigest.isEqual(derive(pin, salt), hash)
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}

/** Counts wrong PINs in memory. Every [maxTries] wrong PINs blocks input for [waitMs]. */
class PinAttempts(private val maxTries: Int = 5, private val waitMs: Long = 30_000) {
    private var failures = 0
    private var blockedUntil = 0L

    fun remainingWaitMs(now: Long): Long = (blockedUntil - now).coerceAtLeast(0)

    fun recordFailure(now: Long) {
        failures++
        if (failures >= maxTries) {
            failures = 0
            blockedUntil = now + waitMs
        }
    }

    fun reset() {
        failures = 0
        blockedUntil = 0
    }
}

data class AppLockSettings(val enabled: Boolean, val biometric: Boolean)

/** App lock keys live here, apart from UserProfile, so the PIN hash stays out of the rest of the app. */
class AppLockStore(context: Context) {
    private val dataStore = context.applicationContext.soleneDataStore

    val settings: Flow<AppLockSettings> = dataStore.data.map {
        AppLockSettings(enabled = it[PIN_HASH] != null, biometric = it[BIOMETRIC] ?: false)
    }

    suspend fun setPin(pin: String) {
        val stored = withContext(Dispatchers.Default) { PinHash.create(pin) }
        dataStore.edit { it[PIN_HASH] = stored }
    }

    suspend fun checkPin(pin: String): Boolean {
        val stored = dataStore.data.first()[PIN_HASH] ?: return false
        return withContext(Dispatchers.Default) { PinHash.verify(pin, stored) }
    }

    suspend fun disable() {
        dataStore.edit {
            it.remove(PIN_HASH)
            it.remove(BIOMETRIC)
        }
    }

    suspend fun setBiometric(enabled: Boolean) {
        dataStore.edit { it[BIOMETRIC] = enabled }
    }

    private companion object {
        val PIN_HASH = stringPreferencesKey("app_lock_pin_hash")
        val BIOMETRIC = booleanPreferencesKey("app_lock_biometric")
    }
}

/**
 * Lock state for this process. Lives outside the activity so rotation keeps it,
 * and a fresh process starts locked.
 */
object AppLockSession {
    const val RELOCK_AFTER_MS = 30_000L

    var unlocked by mutableStateOf(false)
    val attempts = PinAttempts()
    private var stoppedAt: Long? = null

    fun onStop(now: Long) {
        stoppedAt = now
    }

    fun onStart(now: Long) {
        if (stoppedAt?.let { now - it >= RELOCK_AFTER_MS } == true) unlocked = false
        stoppedAt = null
    }
}
