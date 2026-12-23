package com.solene.app.data.applock

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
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
        // PBKDF2 throws on an empty salt, so a hash like ":abc" counts as no match.
        val salt = runCatching { decoder.decode(parts[0]) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return false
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

/**
 * Counts wrong PINs. Every [maxTries] wrong PINs blocks input for [waitMs].
 * Times are wall clock so a saved lockout still means something after a reboot.
 */
class PinAttempts(private val maxTries: Int = 5, private val waitMs: Long = 30_000) {
    var failures = 0
        private set
    var blockedUntil = 0L
        private set

    fun restore(failures: Int, blockedUntil: Long) {
        this.failures = failures
        this.blockedUntil = blockedUntil
    }

    fun remainingWaitMs(now: Long): Long {
        // A wait longer than a full one means the clock went back; don't lock out for that long.
        if (blockedUntil - now > waitMs) blockedUntil = now + waitMs
        return (blockedUntil - now).coerceAtLeast(0)
    }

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

/** How long Solene can stay in the background before it asks for the PIN again, in seconds. */
val RELOCK_CHOICES = listOf(0, 30, 60, 300)
private const val RELOCK_DEFAULT = 30

data class AppLockSettings(val enabled: Boolean, val biometric: Boolean, val relockSeconds: Int = RELOCK_DEFAULT)

/** App lock keys live here, apart from UserProfile, so the PIN hash stays out of the rest of the app. */
class AppLockStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.soleneDataStore)

    val settings: Flow<AppLockSettings> = dataStore.data.map {
        AppLockSettings(
            enabled = it[PIN_HASH] != null,
            biometric = it[BIOMETRIC] ?: false,
            relockSeconds = it[RELOCK_SECONDS] ?: RELOCK_DEFAULT,
        )
    }

    suspend fun setPin(pin: String) {
        val stored = withContext(Dispatchers.Default) { PinHash.create(pin) }
        dataStore.edit { it[PIN_HASH] = stored }
    }

    suspend fun checkPin(pin: String): Boolean {
        val stored = dataStore.data.first()[PIN_HASH] ?: return false
        return withContext(Dispatchers.Default) { PinHash.verify(pin, stored) }
    }

    /**
     * Every place that asks for the PIN goes through here, so wrong PINs count together and the wait holds
     * everywhere. A right PIN clears the count. Also false while the wait is still on.
     */
    suspend fun tryPin(pin: String, attempts: PinAttempts = AppLockSession.attempts): Boolean {
        if (attempts.remainingWaitMs(System.currentTimeMillis()) > 0) return false
        val right = checkPin(pin)
        if (right) attempts.reset() else attempts.recordFailure(System.currentTimeMillis())
        saveAttempts(attempts)
        return right
    }

    suspend fun disable() {
        dataStore.edit {
            it.remove(PIN_HASH)
            it.remove(BIOMETRIC)
            it.remove(RELOCK_SECONDS)
            it.remove(FAILURES)
            it.remove(BLOCKED_UNTIL)
        }
    }

    /** Loads the saved wrong-PIN count and lockout, so swiping the app away doesn't reset them. */
    suspend fun restoreAttempts(attempts: PinAttempts) {
        val prefs = dataStore.data.first()
        attempts.restore(prefs[FAILURES] ?: 0, prefs[BLOCKED_UNTIL] ?: 0L)
    }

    suspend fun saveAttempts(attempts: PinAttempts) {
        dataStore.edit {
            it[FAILURES] = attempts.failures
            it[BLOCKED_UNTIL] = attempts.blockedUntil
        }
    }

    suspend fun setBiometric(enabled: Boolean) {
        dataStore.edit { it[BIOMETRIC] = enabled }
    }

    suspend fun setRelockSeconds(seconds: Int) {
        dataStore.edit { it[RELOCK_SECONDS] = seconds }
    }

    private companion object {
        val PIN_HASH = stringPreferencesKey("app_lock_pin_hash")
        val BIOMETRIC = booleanPreferencesKey("app_lock_biometric")
        val RELOCK_SECONDS = intPreferencesKey("app_lock_relock_seconds")
        val FAILURES = intPreferencesKey("app_lock_failures")
        val BLOCKED_UNTIL = longPreferencesKey("app_lock_blocked_until")
    }
}

/**
 * Lock state for this process. Lives outside the activity so rotation keeps it,
 * and a fresh process starts locked.
 */
object AppLockSession {
    /** From the settings, which can't be read in time when the app comes back. */
    @Volatile
    var relockAfterMs = RELOCK_DEFAULT * 1_000L
    var unlocked by mutableStateOf(false)
    val attempts = PinAttempts()
    private var stoppedAt: Long? = null

    fun onStop(now: Long) {
        stoppedAt = now
    }

    fun onStart(now: Long) {
        if (stoppedAt?.let { now - it >= relockAfterMs } == true) unlocked = false
        stoppedAt = null
    }
}
