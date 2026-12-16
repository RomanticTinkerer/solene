package com.solene.app.data.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class BackupCryptoTest {
    private val plain = """{"app":"Solene","cycle_days":[{"date":"2024-01-01","note":"hi"}]}"""
    private val passphrase = "correct horse"

    @Test
    fun roundTripsAndRecordsTheEnvelope() {
        val wrapped = BackupCrypto.encryptBackup(plain, passphrase)
        val root = Json.parseToJsonElement(wrapped).jsonObject
        assertEquals(1, root["soleneEncryptedBackup"]!!.jsonPrimitive.int)
        assertEquals(BackupCrypto.KDF, root["kdf"]!!.jsonPrimitive.content)
        assertEquals(BackupCrypto.ITERATIONS, root["iterations"]!!.jsonPrimitive.int)
        assertEquals(16, Base64.getDecoder().decode(root["salt"]!!.jsonPrimitive.content).size)
        assertEquals(12, Base64.getDecoder().decode(root["iv"]!!.jsonPrimitive.content).size)
        assertEquals(plain, BackupCrypto.decryptBackup(wrapped, passphrase).getOrThrow())
    }

    @Test
    fun sameInputGetsAFreshSaltAndIv() {
        val first = BackupCrypto.encryptBackup(plain, passphrase)
        val second = BackupCrypto.encryptBackup(plain, passphrase)
        assertNotEquals(first, second)
        val a = Json.parseToJsonElement(first).jsonObject
        val b = Json.parseToJsonElement(second).jsonObject
        assertNotEquals(a["salt"]!!.jsonPrimitive.content, b["salt"]!!.jsonPrimitive.content)
        assertNotEquals(a["iv"]!!.jsonPrimitive.content, b["iv"]!!.jsonPrimitive.content)
        assertEquals(plain, BackupCrypto.decryptBackup(second, passphrase).getOrThrow())
    }

    @Test
    fun wrongPassphraseFailsCleanly() {
        val wrapped = BackupCrypto.encryptBackup(plain, passphrase)
        val result = BackupCrypto.decryptBackup(wrapped, "wrong horse")
        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()!!
        assertEquals("Wrong passphrase, or this backup was changed.", error.message)
        assertNull(error.cause)
        assertFalse(error.message!!.contains('\n'))
    }

    @Test
    fun tamperedCiphertextFailsCleanly() {
        val wrapped = BackupCrypto.encryptBackup(plain, passphrase)
        val fields = Json.parseToJsonElement(wrapped).jsonObject.toMutableMap()
        val bytes = Base64.getDecoder().decode(fields.getValue("ciphertext").jsonPrimitive.content)
        bytes[bytes.lastIndex] = (bytes[bytes.lastIndex].toInt() xor 0x01).toByte()
        fields["ciphertext"] = JsonPrimitive(Base64.getEncoder().encodeToString(bytes))
        val result = BackupCrypto.decryptBackup(JsonObject(fields).toString(), passphrase)
        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()!!
        assertEquals("Wrong passphrase, or this backup was changed.", error.message)
        assertNull(error.cause)
    }

    @Test
    fun detectsEncryptedBackupsOnly() {
        val wrapped = BackupCrypto.encryptBackup(plain, passphrase)
        assertTrue(BackupCrypto.isEncryptedBackup(wrapped))
        assertTrue(BackupCrypto.isEncryptedBackup("\n  $wrapped\n"))
        assertFalse(BackupCrypto.isEncryptedBackup(plain))
        assertFalse(BackupCrypto.isEncryptedBackup("garbage"))
        assertFalse(BackupCrypto.isEncryptedBackup(""))
        assertFalse(BackupCrypto.isEncryptedBackup("""{"soleneEncryptedBackup":"1"}"""))

        val damaged = BackupCrypto.decryptBackup("""{"soleneEncryptedBackup":1}""", passphrase)
        assertEquals("This backup file is damaged.", damaged.exceptionOrNull()?.message)
        assertNull(damaged.exceptionOrNull()?.cause)
    }

    @Test
    fun passphraseEdgesRoundTripOrFailCleanly() {
        val emoji = "пароль-密碼-🔑"
        val wrappedEmoji = BackupCrypto.encryptBackup(plain, emoji)
        assertEquals(plain, BackupCrypto.decryptBackup(wrappedEmoji, emoji).getOrThrow())
        assertCleanFailure(BackupCrypto.decryptBackup(wrappedEmoji, "пароль-密碼-🔑 "))

        val spaced = " secret "
        val wrappedSpaced = BackupCrypto.encryptBackup(plain, spaced)
        assertEquals(plain, BackupCrypto.decryptBackup(wrappedSpaced, spaced).getOrThrow())
        assertCleanFailure(BackupCrypto.decryptBackup(wrappedSpaced, "secret"), "Wrong passphrase, or this backup was changed.")

        val long = "a".repeat(1024)
        assertEquals(plain, BackupCrypto.decryptBackup(BackupCrypto.encryptBackup(plain, long), long).getOrThrow())
        assertCleanFailure(BackupCrypto.decryptBackup(BackupCrypto.encryptBackup(plain, "ok"), ""), "Enter the passphrase.")
        assertCleanFailure(
            BackupCrypto.decryptBackup(wrappedEmoji, "b".repeat(1025)),
            "That passphrase is too long.",
        )
        try {
            BackupCrypto.encryptBackup(plain, "")
            error("empty passphrase should fail")
        } catch (e: IllegalArgumentException) {
            assertEquals("Enter the passphrase.", e.message)
            assertNull(e.cause)
        }
        try {
            BackupCrypto.encryptBackup(plain, "c".repeat(1025))
            error("huge passphrase should fail")
        } catch (e: IllegalArgumentException) {
            assertEquals("That passphrase is too long.", e.message)
            assertNull(e.cause)
        }
    }

    @Test
    fun hostileEnvelopeFailsCleanlyAndBomStillOpens() {
        val wrapped = BackupCrypto.encryptBackup("café 🩸 " + "n".repeat(8_000), passphrase)
        assertEquals("café 🩸 " + "n".repeat(8_000), BackupCrypto.decryptBackup("\uFEFF$wrapped", passphrase).getOrThrow())
        assertTrue(BackupCrypto.isEncryptedBackup("\uFEFF\n  $wrapped"))

        assertCleanFailure(BackupCrypto.decryptBackup("{", passphrase), "This backup file is damaged.")
        assertCleanFailure(BackupCrypto.decryptBackup("not json", passphrase), "This backup file is damaged.")
        assertCleanFailure(
            BackupCrypto.decryptBackup(mutate(wrapped) { it["kdf"] = JsonPrimitive("PBKDF2WithHmacSHA1") }, passphrase),
            "This backup uses a key setup Solene doesn't support.",
        )
        val future = mutate(wrapped) {
            it["soleneEncryptedBackup"] = JsonPrimitive(2)
            it["kdf"] = JsonPrimitive("future")
        }
        assertTrue(BackupCrypto.isEncryptedBackup(future))
        assertCleanFailure(BackupCrypto.decryptBackup(future, passphrase), "This backup needs a newer Solene.")
        assertFalse(BackupCrypto.isEncryptedBackup(mutate(wrapped) { it["soleneEncryptedBackup"] = JsonPrimitive(0) }))
        assertCleanFailure(
            BackupCrypto.decryptBackup(mutate(wrapped) { it["soleneEncryptedBackup"] = JsonPrimitive(0) }, passphrase),
            "This backup uses a key setup Solene doesn't support.",
        )

        listOf(0, -1, 9999, 1_000_001).forEach { iterations ->
            assertCleanFailure(
                BackupCrypto.decryptBackup(
                    mutate(wrapped) { it["iterations"] = JsonPrimitive(iterations) },
                    passphrase,
                ),
                "This backup uses a key setup Solene doesn't support.",
            )
        }
        // A quoted count is still that count, so the real one opens and a hostile one does not.
        val plain = BackupCrypto.decryptBackup(wrapped, passphrase).getOrThrow()
        assertEquals(plain, BackupCrypto.decryptBackup(mutate(wrapped) { it["iterations"] = JsonPrimitive("210000") }, passphrase).getOrThrow())
        listOf("0", "-1", "9999", "1000001").forEach { iterations ->
            val result = BackupCrypto.decryptBackup(
                mutate(wrapped) { it["iterations"] = JsonPrimitive(iterations) },
                passphrase,
            )
            assertTrue(result.isFailure)
            val message = result.exceptionOrNull()!!.message
            assertTrue(
                message == "This backup uses a key setup Solene doesn't support." ||
                    message == "This backup file is damaged.",
            )
            assertNull(result.exceptionOrNull()!!.cause)
        }
        // 10000 is inside the allowed window, so a bad tag fails as tampering, not as a rejected KDF.
        assertCleanFailure(
            BackupCrypto.decryptBackup(mutate(wrapped) { it["iterations"] = JsonPrimitive(10_000) }, passphrase),
            "Wrong passphrase, or this backup was changed.",
        )

        assertCleanFailure(
            BackupCrypto.decryptBackup(mutate(wrapped) { flip("salt", it) }, passphrase),
            "Wrong passphrase, or this backup was changed.",
        )
        assertCleanFailure(
            BackupCrypto.decryptBackup(mutate(wrapped) { flip("iv", it) }, passphrase),
            "Wrong passphrase, or this backup was changed.",
        )
        assertCleanFailure(
            BackupCrypto.decryptBackup(
                mutate(wrapped) { it["salt"] = JsonPrimitive(Base64.getEncoder().encodeToString(ByteArray(8))) },
                passphrase,
            ),
            "This backup file is damaged.",
        )
        assertCleanFailure(
            BackupCrypto.decryptBackup(
                mutate(wrapped) { it["iv"] = JsonPrimitive(Base64.getEncoder().encodeToString(ByteArray(4))) },
                passphrase,
            ),
            "This backup file is damaged.",
        )
        assertCleanFailure(
            BackupCrypto.decryptBackup(
                mutate(wrapped) { it["ciphertext"] = JsonPrimitive(Base64.getEncoder().encodeToString(ByteArray(15))) },
                passphrase,
            ),
            "This backup file is damaged.",
        )
    }

    private fun mutate(wrapped: String, edit: (MutableMap<String, JsonElement>) -> Unit): String {
        val fields = Json.parseToJsonElement(wrapped).jsonObject.toMutableMap()
        edit(fields)
        return JsonObject(fields).toString()
    }

    private fun flip(field: String, fields: MutableMap<String, JsonElement>) {
        val bytes = Base64.getDecoder().decode(fields.getValue(field).jsonPrimitive.content)
        bytes[0] = (bytes[0].toInt() xor 0x01).toByte()
        fields[field] = JsonPrimitive(Base64.getEncoder().encodeToString(bytes))
    }

    private fun assertCleanFailure(result: Result<String>, message: String? = null) {
        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()!!
        if (message != null) assertEquals(message, error.message)
        assertNull(error.cause)
        assertFalse(error.message!!.contains('\n'))
        assertFalse(error.message!!.contains("Exception"))
    }
}
