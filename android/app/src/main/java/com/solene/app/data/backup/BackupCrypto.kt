package com.solene.app.data.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Passphrase-locked Solene JSON backups. The file stays JSON so restore can spot it
 * without a separate button:
 *
 * {"soleneEncryptedBackup":1,"kdf":"PBKDF2WithHmacSHA256","iterations":210000,
 *  "salt":"<b64>","iv":"<b64>","ciphertext":"<b64>"}
 *
 * 16-byte salt, PBKDF2-HMAC-SHA256, 12-byte IV, AES-256-GCM with a 128-bit tag.
 */
object BackupCrypto {
    const val VERSION = 1
    const val KDF = "PBKDF2WithHmacSHA256"
    const val ITERATIONS = 210_000

    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val MAX_PASSPHRASE = 1024
    /** A hostile file can't ask for a billion rounds. Real backups use [ITERATIONS]. */
    private const val MIN_ITERATIONS = 10_000
    private const val MAX_ITERATIONS = 1_000_000

    private val json = Json { ignoreUnknownKeys = true }
    private val random = SecureRandom()
    private val b64 = Base64.getEncoder()
    private val unb64 = Base64.getDecoder()

    fun isEncryptedBackup(raw: String): Boolean {
        val root = runCatching { json.parseToJsonElement(raw.removePrefix("\uFEFF").trim()) }.getOrNull() as? JsonObject ?: return false
        val version = (root["soleneEncryptedBackup"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
            ?: return false
        return version >= 1
    }

    fun encryptBackup(plainJson: String, passphrase: String): String {
        checkPassphrase(passphrase)
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(passphrase, salt, ITERATIONS), GCMParameterSpec(TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))
        return json.encodeToString(
            Envelope.serializer(),
            Envelope(
                soleneEncryptedBackup = VERSION,
                kdf = KDF,
                iterations = ITERATIONS,
                salt = b64.encodeToString(salt),
                iv = b64.encodeToString(iv),
                ciphertext = b64.encodeToString(ciphertext),
            ),
        )
    }

    /** Failure messages are safe to show. They never include a stack trace or a cipher exception. */
    fun decryptBackup(wrappedJson: String, passphrase: String): Result<String> = try {
        Result.success(open(wrappedJson, passphrase))
    } catch (e: Exception) {
        Result.failure(IllegalArgumentException(friendly(e)))
    }

    private fun open(wrappedJson: String, passphrase: String): String {
        checkPassphrase(passphrase)
        val envelope = try {
            json.decodeFromString(Envelope.serializer(), wrappedJson.removePrefix("\uFEFF").trim())
        } catch (_: Exception) {
            fail("This backup file is damaged.")
        }
        if (envelope.soleneEncryptedBackup > VERSION) fail("This backup needs a newer Solene.")
        if (envelope.soleneEncryptedBackup != VERSION || envelope.kdf != KDF) {
            fail("This backup uses a key setup Solene doesn't support.")
        }
        if (envelope.iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
            fail("This backup uses a key setup Solene doesn't support.")
        }
        val salt = decode(envelope.salt, SALT_BYTES) ?: fail("This backup file is damaged.")
        val iv = decode(envelope.iv, IV_BYTES) ?: fail("This backup file is damaged.")
        val ciphertext = decode(envelope.ciphertext, minSize = TAG_BITS / 8) ?: fail("This backup file is damaged.")
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveKey(passphrase, salt, envelope.iterations), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: GeneralSecurityException) {
            fail("Wrong passphrase, or this backup was changed.")
        }
    }

    private fun checkPassphrase(passphrase: String) {
        if (passphrase.isEmpty()) fail("Enter the passphrase.")
        if (passphrase.length > MAX_PASSPHRASE) fail("That passphrase is too long.")
    }

    private fun friendly(e: Exception): String = when (e) {
        is IllegalArgumentException -> e.message?.takeIf { it.isNotBlank() && '\n' !in it }
            ?: "This backup file is damaged."
        else -> "This backup file is damaged."
    }

    private fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val chars = passphrase.toCharArray()
        val spec = PBEKeySpec(chars, salt, iterations, KEY_BITS)
        try {
            val secret = SecretKeyFactory.getInstance(KDF).generateSecret(spec)
            return SecretKeySpec(secret.encoded, "AES")
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    private fun decode(value: String, exact: Int? = null, minSize: Int = 1): ByteArray? {
        val bytes = runCatching { unb64.decode(value) }.getOrNull() ?: return null
        if (exact != null && bytes.size != exact) return null
        if (bytes.size < minSize) return null
        return bytes
    }

    private fun fail(message: String): Nothing = throw IllegalArgumentException(message)

    @Serializable
    private data class Envelope(
        val soleneEncryptedBackup: Int,
        val kdf: String,
        val iterations: Int,
        val salt: String,
        val iv: String,
        val ciphertext: String,
    )
}
