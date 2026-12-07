package com.solene.app.data.partner

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** What came out of [PartnerCrypto.open]. */
sealed interface Opened {
    data class Ok(val snapshot: PartnerSnapshot) : Opened

    enum class Error(val message: String) : Opened {
        NOT_SOLENE("That isn't a Solene update code."),
        NEWER_VERSION("This update needs a newer Solene. Update the app and try again."),
        WRONG_KEY("This update wasn't made for this phone, or it got changed on the way. Pair again if it keeps happening."),
        NOT_NEWER("You already have this update or a newer one."),
    }
}

/** A peer's public key and the name they chose, as carried by a pairing code. */
class PairingCode(val publicKey: ByteArray, val name: String)

/**
 * Pure crypto for partner sharing, platform APIs only. Transports (QR, text, Wi-Fi,
 * Bluetooth) all move the same strings: [seal] makes one and [open] reads it.
 *
 * Snapshot code: `SLNE2.<base64url of iv || ciphertext || tag>`, AES-256-GCM with a key
 * from ECDH on P-256 hashed with SHA-256. Pairing code: `SLNP1.<base64url X.509 public key>.<base64url name>`.
 */
object PartnerCrypto {
    const val SNAPSHOT_PREFIX = "SLNE2."
    const val PAIRING_PREFIX = "SLNP1."
    private const val MAX_NAME = 40
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private val b64 = Base64.getUrlEncoder().withoutPadding()
    private val unb64 = Base64.getUrlDecoder()
    private val random = SecureRandom()

    /** Finds the first Solene code in [text], so a whole pasted message works. */
    private val CODE = Regex("SLN[A-Z][0-9]+\\.[A-Za-z0-9_\\-.]+")

    fun findCode(text: String): String? = CODE.find(text)?.value

    fun newKeyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1"), random) }.generateKeyPair()

    fun privateKey(pkcs8: ByteArray): PrivateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(pkcs8))

    /** Null unless [x509] is a P-256 public key. */
    fun publicKey(x509: ByteArray): PublicKey? = runCatching {
        (KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(x509)) as ECPublicKey)
            .takeIf { it.params.curve.field.fieldSize == 256 }
    }.getOrNull()

    /** Both phones get the same key: ECDH, then SHA-256 over a label and the shared secret. */
    fun sharedKey(mine: PrivateKey, theirs: PublicKey): SecretKey {
        val secret = KeyAgreement.getInstance("ECDH").apply {
            init(mine)
            doPhase(theirs, true)
        }.generateSecret()
        val digest = MessageDigest.getInstance("SHA-256").apply { update("solene partner v1".toByteArray()) }.digest(secret)
        secret.fill(0)
        return SecretKeySpec(digest, "AES")
    }

    fun seal(snapshot: PartnerSnapshot, key: SecretKey): String {
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv)) }
        val sealed = cipher.doFinal(PartnerSnapshot.toJson(snapshot).toByteArray())
        return SNAPSHOT_PREFIX + b64.encodeToString(iv + sealed)
    }

    /**
     * Decrypts [raw] and checks it. Anything whose `at` isn't later than [latest]'s is refused,
     * so an old code replayed can't roll the partner's view back.
     */
    fun open(raw: String, key: SecretKey, latest: PartnerSnapshot?): Opened {
        val code = raw.trim()
        val version = Regex("^SLNE(\\d{1,3})\\.").find(code)?.groupValues?.get(1)?.toInt()
        if (version != null && version > 2) return Opened.Error.NEWER_VERSION
        if (version != 2) return Opened.Error.NOT_SOLENE
        val bytes = runCatching { unb64.decode(code.removePrefix(SNAPSHOT_PREFIX)) }.getOrNull()
            ?.takeIf { it.size > IV_BYTES + TAG_BITS / 8 } ?: return Opened.Error.NOT_SOLENE
        val plain = runCatching {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
            }.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES)
        }.getOrNull() ?: return Opened.Error.WRONG_KEY
        val snapshot = PartnerSnapshot.fromJson(String(plain)) ?: return Opened.Error.NOT_SOLENE
        if (snapshot.v > PartnerSnapshot.VERSION) return Opened.Error.NEWER_VERSION
        if (snapshot.v != PartnerSnapshot.VERSION) return Opened.Error.NOT_SOLENE
        val previous = latest?.let { runCatching { it.atTime().toInstant() }.getOrNull() }
        if (previous != null && !snapshot.atTime().toInstant().isAfter(previous)) return Opened.Error.NOT_NEWER
        return Opened.Ok(snapshot)
    }

    fun pairingCode(publicKey: ByteArray, name: String): String =
        PAIRING_PREFIX + b64.encodeToString(publicKey) + "." + b64.encodeToString(name.trim().take(MAX_NAME).toByteArray())

    /** Null unless [raw] is a pairing code with a valid P-256 key. */
    fun parsePairingCode(raw: String): PairingCode? {
        val parts = raw.trim().removePrefix(PAIRING_PREFIX).takeIf { raw.trim().startsWith(PAIRING_PREFIX) }
            ?.split(".")?.takeIf { it.size == 2 } ?: return null
        val key = runCatching { unb64.decode(parts[0]) }.getOrNull()?.takeIf { publicKey(it) != null } ?: return null
        val name = runCatching { String(unb64.decode(parts[1])) }.getOrNull() ?: return null
        return PairingCode(key, name.filter { !it.isISOControl() }.trim().take(MAX_NAME))
    }

    /**
     * Six digits both phones show once paired, the same whichever side computes it,
     * so a couple can compare them in person or on a call.
     */
    fun safetyNumber(a: ByteArray, b: ByteArray): String {
        val (first, second) = listOf(a, b).sortedBy { b64.encodeToString(it) }
        val hash = MessageDigest.getInstance("SHA-256").apply { update(first) }.digest(second)
        val n = hash.take(4).fold(0L) { acc, byte -> (acc shl 8) or (byte.toLong() and 0xff) } % 1_000_000
        return n.toString().padStart(6, '0').chunked(3).joinToString(" ")
    }
}
