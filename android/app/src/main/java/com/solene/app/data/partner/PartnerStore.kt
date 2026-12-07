package com.solene.app.data.partner

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.solene.app.data.datastore.soleneDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** Who this phone belongs to. Gender is never asked or stored, only the role. */
enum class PartnerRole {
    TRACKER, PARTNER;

    companion object {
        fun fromSetting(value: String?): PartnerRole = entries.find { it.name == value } ?: TRACKER
    }
}

data class PartnerSettings(
    val role: PartnerRole = PartnerRole.TRACKER,
    val shared: Set<ShareField> = ShareField.entries.filter { it.default }.toSet(),
    /** The name this phone puts in its own pairing code. */
    val myName: String = "",
    /** The paired partner's name, from their pairing code. */
    val partnerName: String? = null,
    /** Base64 X.509 of the paired partner's key, null until paired. One partner per phone. */
    val peerPublicKey: String? = null,
    /** True once this phone has asked for Bluetooth for partner sync, whatever the answer. */
    val bluetoothAsked: Boolean = false,
) {
    val paired: Boolean get() = peerPublicKey != null
    val partnerLabel: String get() = partnerName?.takeIf { it.isNotBlank() } ?: "your partner"
}

/**
 * Partner keys in the shared solene_prefs store. The EC private key is kept only wrapped
 * by an AES-GCM key in AndroidKeyStore (EC agreement keys there need Android 12).
 */
@Singleton
class PartnerStore(private val dataStore: DataStore<Preferences>) {
    @Inject constructor(@ApplicationContext context: Context) : this(context.applicationContext.soleneDataStore)

    private val identityLock = Mutex()

    val settings: Flow<PartnerSettings> = dataStore.data.map { prefs ->
        PartnerSettings(
            role = PartnerRole.fromSetting(prefs[ROLE]),
            shared = ShareField.entries.filter { prefs[booleanPreferencesKey(it.key)] ?: it.default }.toSet(),
            myName = prefs[MY_NAME].orEmpty(),
            partnerName = prefs[PARTNER_NAME],
            peerPublicKey = prefs[PEER_KEY],
            bluetoothAsked = prefs[BLUETOOTH_ASKED] ?: false,
        )
    }

    /** Partner side: the newest snapshot that arrived, or null. */
    val latestSnapshot: Flow<PartnerSnapshot?> = dataStore.data.map { prefs ->
        prefs[LAST_SNAPSHOT]?.let(PartnerSnapshot::fromJson)
    }

    suspend fun setRole(role: PartnerRole) {
        dataStore.edit { it[ROLE] = role.name }
    }

    suspend fun setShared(field: ShareField, on: Boolean) {
        dataStore.edit { it[booleanPreferencesKey(field.key)] = on }
    }

    suspend fun markBluetoothAsked() {
        dataStore.edit { it[BLUETOOTH_ASKED] = true }
    }

    suspend fun setMyName(name: String) {
        dataStore.edit { it[MY_NAME] = name.take(40) }
    }

    /** This phone's public key, X.509 bytes. Makes the key pair on first use. */
    suspend fun myPublicKey(): ByteArray = identityLock.withLock {
        dataStore.data.first()[MY_PUBLIC]?.let { return@withLock decode(it) }
        val pair = withContext(Dispatchers.Default) { PartnerCrypto.newKeyPair() }
        val wrapped = withContext(Dispatchers.IO) { KeystoreWrap.wrap(pair.private.encoded) }
        dataStore.edit {
            it[MY_PUBLIC] = encode(pair.public.encoded)
            it[MY_PRIVATE_WRAPPED] = encode(wrapped)
        }
        pair.public.encoded
    }

    suspend fun myPairingCode(): String = PartnerCrypto.pairingCode(myPublicKey(), settings.first().myName)

    /** False when [code] is this phone's own pairing code. Replaces any earlier partner. */
    suspend fun pair(code: PairingCode): Boolean {
        if (code.publicKey.contentEquals(myPublicKey())) return false
        dataStore.edit {
            if (it[PEER_KEY] != encode(code.publicKey)) it.remove(LAST_SNAPSHOT)
            it[PEER_KEY] = encode(code.publicKey)
            it[PARTNER_NAME] = code.name
        }
        return true
    }

    /**
     * Forgets the partner's key, so nothing more can be read or made for them. This phone's own
     * key pair goes too, so pairing again starts fresh, even if the Keystore lost its wrap key.
     */
    suspend fun unpair() {
        identityLock.withLock {
            dataStore.edit {
                it.remove(PEER_KEY)
                it.remove(PARTNER_NAME)
                it.remove(LAST_SNAPSHOT)
                it.remove(MY_PUBLIC)
                it.remove(MY_PRIVATE_WRAPPED)
            }
        }
    }

    /** Null until both keys exist. */
    suspend fun safetyNumber(): String? {
        val peer = dataStore.data.first()[PEER_KEY] ?: return null
        return PartnerCrypto.safetyNumber(myPublicKey(), decode(peer))
    }

    /** The AES key shared with the paired partner, or null when not paired. */
    suspend fun sharedKey(): SecretKey? {
        myPublicKey()
        val prefs = dataStore.data.first()
        val peer = prefs[PEER_KEY]?.let { PartnerCrypto.publicKey(decode(it)) } ?: return null
        val wrapped = prefs[MY_PRIVATE_WRAPPED] ?: return null
        return withContext(Dispatchers.IO) {
            PartnerCrypto.sharedKey(PartnerCrypto.privateKey(KeystoreWrap.unwrap(decode(wrapped))), peer)
        }
    }

    /** Tracker side: [snapshot] sealed for the partner, or null when not paired. */
    suspend fun seal(snapshot: PartnerSnapshot): String? = sharedKey()?.let { PartnerCrypto.seal(snapshot, it) }

    /**
     * Partner side: opens [raw] and keeps it when it's newer than what's stored.
     * The one entry point for every transport.
     */
    suspend fun receive(raw: String): Opened {
        val key = sharedKey() ?: return Opened.Error.WRONG_KEY
        val opened = PartnerCrypto.open(raw, key, latestSnapshot.first())
        if (opened is Opened.Ok) dataStore.edit { it[LAST_SNAPSHOT] = PartnerSnapshot.toJson(opened.snapshot) }
        return opened
    }

    private fun encode(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)
    private fun decode(text: String) = Base64.getDecoder().decode(text)

    private companion object {
        val ROLE = stringPreferencesKey("partner_role")
        val MY_NAME = stringPreferencesKey("partner_my_name")
        val MY_PUBLIC = stringPreferencesKey("partner_my_public_key")
        val MY_PRIVATE_WRAPPED = stringPreferencesKey("partner_my_private_key_wrapped")
        val PARTNER_NAME = stringPreferencesKey("partner_name")
        val PEER_KEY = stringPreferencesKey("partner_peer_public_key")
        val LAST_SNAPSHOT = stringPreferencesKey("partner_last_snapshot")
        val BLUETOOTH_ASKED = booleanPreferencesKey("partner_bluetooth_asked")
    }
}

/** AES-GCM key in AndroidKeyStore that wraps the partner private key. Device only, so no JVM test. */
private object KeystoreWrap {
    private const val ALIAS = "solene_partner_wrap"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()
    }

    /** iv (12 bytes) followed by ciphertext and tag. */
    fun wrap(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return cipher.iv + cipher.doFinal(plain)
    }

    fun unwrap(wrapped: ByteArray): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, wrapped, 0, 12))
        }.doFinal(wrapped, 12, wrapped.size - 12)
}
