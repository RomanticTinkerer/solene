package com.solene.app.data.partner

import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECFieldFp
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.time.Duration
import java.time.Instant
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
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
 * from ECDH on P-256 hashed with SHA-256. The prefix is bound in as associated data. Pairing code: `SLNP1.<base64url X.509 public key>.<base64url name>`.
 */
object PartnerCrypto {
    const val SNAPSHOT_PREFIX = "SLNE2."
    const val PAIRING_PREFIX = "SLNP1."
    private const val MAX_NAME = 40
    /** Longest code either parser looks at. Real ones are well under 1 KB. */
    private const val MAX_CODE = 8 * 1024
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val WINDOW_SECONDS = 3_600L
    private val b64 = Base64.getUrlEncoder().withoutPadding()
    private val unb64 = Base64.getUrlDecoder()
    private val random = SecureRandom()

    /** Finds the first Solene code in [text], so a whole pasted message works. */
    private val CODE = Regex("SLN[A-Z][0-9]+\\.[A-Za-z0-9_\\-.]+")

    fun findCode(text: String): String? {
        val raw = CODE.find(text)?.value ?: return null
        // A sentence period sticks to the code. Pairing codes end in ".<name>", and an empty name is that dot.
        if (!raw.startsWith(PAIRING_PREFIX)) return raw.trimEnd('.')
        val body = raw.removePrefix(PAIRING_PREFIX)
        val sep = body.indexOf('.')
        if (sep < 0) return raw.trimEnd('.')
        val name = body.substring(sep + 1).trimEnd('.')
        return PAIRING_PREFIX + body.substring(0, sep) + "." + name
    }

    /** Trims and caps a partner name without cutting an emoji in half. */
    internal fun clipPartnerName(name: String): String {
        val trimmed = name.trim()
        if (trimmed.length <= MAX_NAME) return trimmed
        val cut = if (trimmed[MAX_NAME - 1].isHighSurrogate()) MAX_NAME - 1 else MAX_NAME
        return trimmed.substring(0, cut)
    }

    fun newKeyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1"), random) }.generateKeyPair()

    fun privateKey(pkcs8: ByteArray): PrivateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(pkcs8))

    private val P256: ECParameterSpec by lazy {
        AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }
            .getParameterSpec(ECParameterSpec::class.java)
    }

    /** Null unless [x509] is a point on P-256 itself, so a key on some other curve can't sneak into ECDH. */
    fun publicKey(x509: ByteArray): PublicKey? = runCatching {
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(x509)) as ECPublicKey
        val curve = key.params.curve
        val p = (curve.field as ECFieldFp).p
        val (x, y) = key.w.affineX to key.w.affineY
        key.takeIf {
            curve == P256.curve && key.params.generator == P256.generator && key.params.order == P256.order &&
                x.signum() >= 0 && x < p && y.signum() >= 0 && y < p &&
                y.multiply(y).mod(p) == x.pow(3).add(curve.a.multiply(x)).add(curve.b).mod(p)
        }
    }.getOrNull()

    /** A public, stable ID for the phone holding [publicKey]. Used only in diagnostics, never for radio discovery. */
    fun deviceId(publicKey: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(publicKey).joinToString("") { "%02x".format(it) }.take(32)

    /** Hourly rotation window index for BLE and Wi-Fi discovery. */
    fun timeWindow(now: Instant = Instant.now()): Long = now.epochSecond / WINDOW_SECONDS

    /** Keyed HMAC-SHA256 used to derive rotating discovery IDs from the pairing secret. */
    fun hmacSha256(key: SecretKey, input: String): ByteArray {
        val raw = requireNotNull(key.encoded?.takeIf { it.isNotEmpty() }) { "Missing shared key bytes" }
        return Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(raw, "HmacSHA256"))
            doFinal(input.toByteArray(Charsets.UTF_8))
        }
    }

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
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            updateAAD(SNAPSHOT_PREFIX.toByteArray())
        }
        val sealed = cipher.doFinal(PartnerSnapshot.toJson(snapshot).toByteArray())
        return SNAPSHOT_PREFIX + b64.encodeToString(iv + sealed)
    }

    /**
     * Decrypts [raw] and checks it. Anything whose `at` isn't later than [latest]'s is refused,
     * so an old code replayed can't roll the partner's view back. A stored snapshot dated more
     * than a day past [now] came from a wrong clock, so it doesn't block newer ones forever.
     */
    fun open(raw: String, key: SecretKey, latest: PartnerSnapshot?, now: Instant = Instant.now()): Opened {
        val code = raw.trim()
        if (code.length > MAX_CODE) return Opened.Error.NOT_SOLENE
        val version = Regex("^SLNE(\\d{1,3})\\.").find(code)?.groupValues?.get(1)?.toInt()
        if (version != null && version > 2) return Opened.Error.NEWER_VERSION
        if (version != 2) return Opened.Error.NOT_SOLENE
        val bytes = runCatching { unb64.decode(code.removePrefix(SNAPSHOT_PREFIX)) }.getOrNull()
            ?.takeIf { it.size > IV_BYTES + TAG_BITS / 8 } ?: return Opened.Error.NOT_SOLENE
        val plain = runCatching {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
                updateAAD(SNAPSHOT_PREFIX.toByteArray())
            }.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES)
        }.getOrNull() ?: return Opened.Error.WRONG_KEY
        val snapshot = PartnerSnapshot.fromJson(String(plain)) ?: return Opened.Error.NOT_SOLENE
        if (snapshot.v > PartnerSnapshot.VERSION) return Opened.Error.NEWER_VERSION
        if (snapshot.v != PartnerSnapshot.VERSION) return Opened.Error.NOT_SOLENE
        val previous = latest?.let { runCatching { it.atTime().toInstant() }.getOrNull() }
            ?.takeIf { it.isBefore(now.plus(Duration.ofDays(1))) }
        if (previous != null && !snapshot.atTime().toInstant().isAfter(previous)) return Opened.Error.NOT_NEWER
        return Opened.Ok(snapshot)
    }

    fun pairingCode(publicKey: ByteArray, name: String): String =
        PAIRING_PREFIX + b64.encodeToString(publicKey) + "." + b64.encodeToString(clipPartnerName(name).toByteArray())

    /** Null unless [raw] is a pairing code with a valid P-256 key. */
    fun parsePairingCode(raw: String): PairingCode? {
        val code = raw.trim().takeIf { it.length <= MAX_CODE && it.startsWith(PAIRING_PREFIX) } ?: return null
        val parts = code.removePrefix(PAIRING_PREFIX).split(".").takeIf { it.size == 2 } ?: return null
        val key = runCatching { unb64.decode(parts[0]) }.getOrNull()?.takeIf { publicKey(it) != null } ?: return null
        val name = runCatching { String(unb64.decode(parts[1])) }.getOrNull() ?: return null
        // Control and direction-override characters could make a name look like something else.
        val clean = name.filter { !it.isISOControl() && Character.getType(it) != Character.FORMAT.toInt() }
        return PairingCode(key, clipPartnerName(clean))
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
