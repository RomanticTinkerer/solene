package com.solene.app.ui.partner

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.datastore.partnerHeadsUpDiscreet
import com.solene.app.data.datastore.partnerPeriodHeadsUp
import com.solene.app.data.datastore.setPartnerHeadsUpDiscreet
import com.solene.app.data.datastore.setPartnerPeriodHeadsUp
import com.solene.app.data.partner.Opened
import com.solene.app.data.partner.PartnerCrypto
import com.solene.app.data.partner.PartnerRole
import com.solene.app.data.partner.PartnerSettings
import com.solene.app.data.partner.PartnerSnapshot
import com.solene.app.data.partner.PartnerSnapshotBuilder
import com.solene.app.data.partner.PartnerStore
import com.solene.app.data.partner.PartnerSync
import com.solene.app.data.partner.SyncResult
import com.solene.app.data.partner.ShareField
import com.solene.app.domain.repository.CycleRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject

/** A code shared into Solene from another app, waiting for the Partner screen to read it. */
object PartnerInbox {
    var pending by mutableStateOf<String?>(null)
}

data class PartnerUiState(
    val settings: PartnerSettings = PartnerSettings(),
    val myCode: String? = null,
    val safetyNumber: String? = null,
    val latest: PartnerSnapshot? = null,
    /** False until there's a cycle day or shared pregnancy week to share. */
    val canShare: Boolean = false,
    val isPregnant: Boolean = false,
    /** Partner side: the "period in 3 days" notification. */
    val headsUp: Boolean = false,
    /** Partner side: keep the heads-up wording neutral after unlock. */
    val headsUpDiscreet: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    val loaded: Boolean = false,
)

@HiltViewModel
class PartnerViewModel @Inject constructor(
    private val store: PartnerStore,
    private val cycleRepository: CycleRepository,
    private val userPrefs: UserPreferencesRepository,
    private val clock: Clock,
    private val sync: PartnerSync,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val resumeTick = MutableStateFlow(0)

    val uiState: StateFlow<PartnerUiState> =
        combine(
            store.settings,
            store.latestSnapshot,
            combine(cycleRepository.updates, resumeTick) { _, _ -> },
            combine(context.partnerPeriodHeadsUp, context.partnerHeadsUpDiscreet, ::Pair),
            userPrefs.isOnboardingCompleted,
        ) { settings, latest, _, (headsUp, headsUpDiscreet), onboarded ->
            PartnerUiState(
                settings = settings,
                myCode = if (onboarded) store.myPairingCode() else null,
                safetyNumber = if (onboarded) store.safetyNumber() else null,
                latest = latest,
                canShare = PartnerSnapshotBuilder.current(cycleRepository, OffsetDateTime.now(clock), settings.shared) != null,
                isPregnant = cycleRepository.getActivePregnancy() != null,
                headsUp = headsUp,
                headsUpDiscreet = headsUpDiscreet,
                today = LocalDate.now(clock),
                loaded = true,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PartnerUiState(today = LocalDate.now(clock)))

    fun refresh() {
        resumeTick.update { it + 1 }
    }

    /** One-off feedback after scanning, pasting or sharing. */
    var message by mutableStateOf<String?>(null)

    /** The sealed update to show full screen, null when closed. */
    var shareCode by mutableStateOf<String?>(null)

    /** True while Sync now is trying to reach the partner. */
    var syncing by mutableStateOf(false)
        private set

    fun syncNow() {
        if (syncing) return
        syncing = true
        viewModelScope.launch {
            val name = uiState.value.settings.partnerLabel
            message = when (sync.push()) {
                SyncResult.WIFI -> "Sent over Wi-Fi."
                SyncResult.BLUETOOTH -> "Sent over Bluetooth."
                SyncResult.REJECTED -> "$name's phone couldn't accept this update. They may already have it, or you may need to pair again."
                SyncResult.UNREACHABLE -> "Couldn't reach $name. Make sure Solene is open on their phone, or send a code instead."
                SyncResult.NOTHING_TO_SEND -> nothingToShareMessage()
                SyncResult.NOT_PAIRED -> "Pair with your partner first."
                SyncResult.PREVIEW -> "Pregnancy preview is on, so nothing was sent."
            }
            syncing = false
        }
    }

    /** Bluetooth permissions to ask for, empty once asked or when nothing is missing. */
    fun bluetoothToAsk(): List<String> {
        val settings = uiState.value.settings
        return if (!settings.paired || settings.bluetoothAsked) emptyList() else sync.missingBluetoothPermissions(settings.role)
    }

    /** Whatever the answer, don't ask again. A no just leaves Bluetooth out. */
    fun bluetoothAnswered() = viewModelScope.launch {
        store.markBluetoothAsked()
        sync.onPermissionsChanged()
    }

    /** The heads-up alarm itself follows this setting in [PartnerSync]. */
    fun setHeadsUp(on: Boolean) = viewModelScope.launch { context.setPartnerPeriodHeadsUp(on) }

    fun setHeadsUpDiscreet(discreet: Boolean) = viewModelScope.launch { context.setPartnerHeadsUpDiscreet(discreet) }

    fun setPartnerMode(on: Boolean) = viewModelScope.launch {
        store.setRole(if (on) PartnerRole.PARTNER else PartnerRole.TRACKER)
        // Someone who started in partner mode has no cycle yet, so ask the cycle questions.
        if (!on && userPrefs.userProfile.first().lastPeriodDate == null) userPrefs.resetOnboarding()
    }

    fun setShared(field: ShareField, on: Boolean) = viewModelScope.launch { store.setShared(field, on) }

    fun setOvernight(on: Boolean) = viewModelScope.launch { store.setOvernight(on) }

    fun setMyName(name: String) = viewModelScope.launch { store.setMyName(name) }

    fun unpair() = viewModelScope.launch {
        store.unpair()
        message = "Unpaired. Anything already shared stays on their phone until they remove it."
    }

    fun shareUpdate() = viewModelScope.launch {
        cycleRepository.updates.first()
        val snapshot = PartnerSnapshotBuilder.current(cycleRepository, OffsetDateTime.now(clock), uiState.value.settings.shared)
        if (snapshot == null) {
            message = nothingToShareMessage()
            return@launch
        }
        shareCode = runCatching { store.seal(snapshot) }.getOrNull()
        if (shareCode == null) message = "Pair with your partner first."
    }

    private fun nothingToShareMessage(): String = if (uiState.value.isPregnant) {
        "Turn on Pregnancy week above to share an update during pregnancy."
    } else {
        "Log a period first, so there's a cycle day to share."
    }

    /** Takes any text holding a pairing code or an update, from the scanner, the clipboard or a picture. */
    fun handleCode(text: String?) = viewModelScope.launch {
        message = runCatching { read(text) }.getOrElse {
            "This phone couldn't read its own keys. Unpair and pair again to fix it."
        }
    }

    private suspend fun read(text: String?): String {
        val code = text?.let(PartnerCrypto::findCode) ?: return "That isn't a Solene code."
        if (code.startsWith(PartnerCrypto.PAIRING_PREFIX)) {
            val pairing = PartnerCrypto.parsePairingCode(code) ?: return "That pairing code looks cut off. Ask for it again."
            if (!store.pair(pairing)) return "That's this phone's own code. Scan your partner's instead."
            val name = pairing.name.ifBlank { "your partner" }
            return "Paired with $name. Make sure they add your code too, then check you both see the same number."
        }
        val settings = store.settings.first()
        if (settings.role != PartnerRole.PARTNER) {
            return "This phone is set to track a cycle, not receive updates. Turn on Partner mode if this is your partner's phone."
        }
        return when (val opened = store.receive(code)) {
            is Opened.Ok -> {
                val date = opened.snapshot.atTime().format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
                "Updated. This is how things were on $date."
            }
            Opened.Error.WRONG_KEY -> if (settings.paired) Opened.Error.WRONG_KEY.message else "Pair with your partner before adding their updates."
            is Opened.Error -> opened.message
        }
    }
}
