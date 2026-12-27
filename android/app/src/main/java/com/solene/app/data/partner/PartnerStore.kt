package com.solene.app.data.partner

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.solene.app.data.datastore.PARTNER_HEADS_UP_DATE
import com.solene.app.data.datastore.PARTNER_HEADS_UP_NAME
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
import java.security.UnrecoverableKeyException
import java.time.Instant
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
    /** Background Wi-Fi sync while charging. On until turned off, including right after pairing. */
    val overnight: Boolean = true,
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
    private val keyWrap = KeystoreWrap("solene_partner_wrap")

    val settings: Flow<PartnerSettings> = dataStore.data.map { prefs ->
        PartnerSettings(
            role = PartnerRole.fromSetting(prefs[ROLE]),
            shared = ShareField.entries.filter { prefs[booleanPreferencesKey(it.key)] ?: it.default }.toSet(),
            myName = prefs[MY_NAME].orEmpty(),
            partnerName = prefs[PARTNER_NAME],
            peerPublicKey = prefs[PEER_KEY],
            bluetoothAsked = prefs[BLUETOOTH_ASKED] ?: false,
            overnight = prefs[OVERNIGHT] ?: true,
        )
    }

    /** Partner side: the newest snapshot that arrived, or null. */
    val latestSnapshot: Flow<PartnerSnapshot?> = dataStore.data.map { prefs ->
        prefs[LAST_SNAPSHOT]?.let(PartnerSnapshot::fromJson)
    }

    /** True while developer preview data is active over the real partner state. */
    internal val previewActive: Flow<Boolean> = dataStore.data.map { it[DEV_PREVIEW_ACTIVE] ?: false }

    suspend fun setRole(role: PartnerRole) {
        dataStore.edit { it[ROLE] = role.name }
    }

    suspend fun setShared(field: ShareField, on: Boolean) {
        dataStore.edit { it[booleanPreferencesKey(field.key)] = on }
    }

    suspend fun markBluetoothAsked() {
        dataStore.edit { it[BLUETOOTH_ASKED] = true }
    }

    suspend fun setOvernight(on: Boolean) {
        dataStore.edit { it[OVERNIGHT] = on }
    }

    suspend fun setMyName(name: String) {
        dataStore.edit { it[MY_NAME] = PartnerCrypto.clipPartnerName(name) }
    }

    /** This phone's public key, X.509 bytes. Makes the key pair on first use. */
    suspend fun myPublicKey(): ByteArray = identityLock.withLock {
        dataStore.data.first()[MY_PUBLIC]?.let { return@withLock decode(it) }
        val pair = withContext(Dispatchers.Default) { PartnerCrypto.newKeyPair() }
        val wrapped = withContext(Dispatchers.IO) { keyWrap.wrap(pair.private.encoded) }
        dataStore.edit {
            it[MY_PUBLIC] = encode(pair.public.encoded)
            it[MY_PRIVATE_WRAPPED] = encode(wrapped)
        }
        pair.public.encoded
    }

    suspend fun myPairingCode(): String = PartnerCrypto.pairingCode(myPublicKey(), settings.first().myName)

    /** False when [code] is this phone's own pairing code. Replaces any earlier partner and ends the preview. */
    suspend fun pair(code: PairingCode): Boolean {
        if (code.publicKey.contentEquals(myPublicKey())) return false
        dataStore.edit {
            endPreview(it)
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
            withContext(Dispatchers.IO) { keyWrap.delete() }
            dataStore.edit {
                endPreview(it)
                it.remove(PEER_KEY)
                it.remove(PARTNER_NAME)
                it.remove(LAST_SNAPSHOT)
                it.remove(MY_PUBLIC)
                it.remove(MY_PRIVATE_WRAPPED)
                it.remove(PARTNER_HEADS_UP_NAME)
                it.remove(PARTNER_HEADS_UP_DATE)
            }
        }
    }

    /** Deletes every partner key, snapshot, role and setting, plus the AndroidKeyStore wrap key. */
    suspend fun wipe() {
        identityLock.withLock {
            withContext(Dispatchers.IO) { keyWrap.delete() }
            dataStore.edit { prefs ->
                prefs.remove(ROLE)
                prefs.remove(MY_NAME)
                prefs.remove(MY_PUBLIC)
                prefs.remove(MY_PRIVATE_WRAPPED)
                prefs.remove(PARTNER_NAME)
                prefs.remove(PEER_KEY)
                prefs.remove(LAST_SNAPSHOT)
                prefs.remove(BLUETOOTH_ASKED)
                prefs.remove(OVERNIGHT)
                prefs.remove(PARTNER_HEADS_UP_NAME)
                prefs.remove(PARTNER_HEADS_UP_DATE)
                ShareField.entries.forEach { prefs.remove(booleanPreferencesKey(it.key)) }
                clearPreviewBackup(prefs)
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
        val peerBytes = dataStore.data.first()[PEER_KEY]?.let(::decode) ?: return null
        return sharedKeyForPeer(peerBytes)
    }

    /** Shared key with an arbitrary peer key using this phone's Keystore-wrapped key, without saving it. */
    internal suspend fun sharedKeyForPeer(peerX509: ByteArray): SecretKey? {
        myPublicKey()
        val prefs = dataStore.data.first()
        val peer = PartnerCrypto.publicKey(peerX509) ?: return null
        val wrapped = prefs[MY_PRIVATE_WRAPPED] ?: return null
        return withContext(Dispatchers.IO) {
            PartnerCrypto.sharedKey(PartnerCrypto.privateKey(keyWrap.unwrap(decode(wrapped))), peer)
        }
    }

    /** Tracker side: [snapshot] sealed for the partner, or null when not paired. */
    suspend fun seal(snapshot: PartnerSnapshot): String? = sharedKey()?.let { PartnerCrypto.seal(snapshot, it) }

    /**
     * Partner side: opens [raw] and keeps it when it's newer than what's stored.
     * The one entry point for every transport. While the preview is on, that's the saved copy, so a real
     * update is there when the preview ends.
     */
    suspend fun receive(raw: String): Opened {
        val prefs = dataStore.data.first()
        val peerBytes = prefs[PEER_KEY]?.let(::decode) ?: return Opened.Error.WRONG_KEY
        val opened = openWithPeerKey(raw, peerBytes, prefs[realSnapshotKey(prefs)]?.let(PartnerSnapshot::fromJson))
        if (opened is Opened.Ok) dataStore.edit { it[realSnapshotKey(it)] = PartnerSnapshot.toJson(opened.snapshot) }
        return opened
    }

    private fun realSnapshotKey(prefs: Preferences) =
        if (prefs[DEV_PREVIEW_ACTIVE] == true) DEV_SAVED_SNAPSHOT else LAST_SNAPSHOT

    /** Same open path as [receive] against an arbitrary peer key, without modifying stored data. */
    internal suspend fun openWithPeerKey(
        raw: String,
        peerX509: ByteArray,
        latest: PartnerSnapshot?,
        now: Instant = Instant.now(),
    ): Opened {
        val key = sharedKeyForPeer(peerX509) ?: return Opened.Error.WRONG_KEY
        return PartnerCrypto.open(raw, key, latest, now)
    }

    /** Developer hook: saves the real partner state once, then writes a fake snapshot for previewing. */
    internal suspend fun setPreviewSnapshot(
        snapshot: PartnerSnapshot,
        partnerName: String?,
        switchToPartnerRole: Boolean,
    ) {
        dataStore.edit { prefs ->
            if (prefs[DEV_PREVIEW_ACTIVE] != true) {
                prefs[ROLE]?.let { prefs[DEV_SAVED_ROLE] = it } ?: prefs.remove(DEV_SAVED_ROLE)
                prefs[PARTNER_NAME]?.let { prefs[DEV_SAVED_PARTNER_NAME] = it } ?: prefs.remove(DEV_SAVED_PARTNER_NAME)
                prefs[LAST_SNAPSHOT]?.let { prefs[DEV_SAVED_SNAPSHOT] = it } ?: prefs.remove(DEV_SAVED_SNAPSHOT)
                prefs[DEV_PREVIEW_ACTIVE] = true
            }
            prefs[LAST_SNAPSHOT] = PartnerSnapshot.toJson(snapshot)
            if (partnerName.isNullOrBlank()) {
                prefs.remove(PARTNER_NAME)
            } else {
                prefs[PARTNER_NAME] = PartnerCrypto.clipPartnerName(partnerName)
            }
            if (switchToPartnerRole) prefs[ROLE] = PartnerRole.PARTNER.name
        }
    }

    /** Developer hook: restores the partner state saved before previewing started. */
    internal suspend fun clearPreview() {
        dataStore.edit(::endPreview)
    }

    private fun endPreview(prefs: MutablePreferences) {
        if (prefs[DEV_PREVIEW_ACTIVE] != true) return
        prefs[DEV_SAVED_ROLE]?.let { prefs[ROLE] = it } ?: prefs.remove(ROLE)
        prefs[DEV_SAVED_PARTNER_NAME]?.let { prefs[PARTNER_NAME] = it } ?: prefs.remove(PARTNER_NAME)
        prefs[DEV_SAVED_SNAPSHOT]?.let { prefs[LAST_SNAPSHOT] = it } ?: prefs.remove(LAST_SNAPSHOT)
        clearPreviewBackup(prefs)
    }

    private fun clearPreviewBackup(prefs: MutablePreferences) {
        prefs.remove(DEV_PREVIEW_ACTIVE)
        prefs.remove(DEV_SAVED_ROLE)
        prefs.remove(DEV_SAVED_PARTNER_NAME)
        prefs.remove(DEV_SAVED_SNAPSHOT)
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
        val OVERNIGHT = booleanPreferencesKey("partner_overnight_sync")
        val DEV_PREVIEW_ACTIVE = booleanPreferencesKey("partner_dev_preview_active")
        val DEV_SAVED_ROLE = stringPreferencesKey("partner_dev_saved_role")
        val DEV_SAVED_PARTNER_NAME = stringPreferencesKey("partner_dev_saved_partner_name")
        val DEV_SAVED_SNAPSHOT = stringPreferencesKey("partner_dev_saved_snapshot")
    }
}

/** AES-GCM key in AndroidKeyStore that wraps something secret, one key per [alias]. Device only, so no JVM test. */
internal class KeystoreWrap(private val alias: String) {
    private fun existingKey(): SecretKey? {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(alias, null) as? SecretKey
    }

    /** Only wrapping makes a key. Unwrapping with a new one could never work, and it would hide that the old one is gone. */
    private fun key(): SecretKey {
        existingKey()?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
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

    /** Throws when the key is gone or [wrapped] doesn't open with it. */
    fun unwrap(wrapped: ByteArray): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            val key = existingKey() ?: throw UnrecoverableKeyException("No Keystore key named $alias")
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, wrapped, 0, 12))
        }.doFinal(wrapped, 12, wrapped.size - 12)

    fun delete() {
        runCatching {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (store.containsAlias(alias)) store.deleteEntry(alias)
        }
    }
}
