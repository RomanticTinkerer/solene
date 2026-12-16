package com.solene.app.data.backup

import kotlinx.serialization.json.Json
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
}
