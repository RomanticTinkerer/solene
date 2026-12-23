package com.solene.app.ui.partner

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.solene.app.R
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
    /** A pregnancy ended and the next period hasn't come yet. */
    val awaitingPeriod: Boolean = false,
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
                awaitingPeriod = cycleRepository.isAwaitingPostPregnancyPeriod(),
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
                SyncResult.WIFI -> context.getString(R.string.partner_sent_wifi)
                SyncResult.BLUETOOTH -> context.getString(R.string.partner_sent_bluetooth)
                SyncResult.REJECTED -> context.getString(R.string.partner_sync_rejected, name)
                SyncResult.UNREACHABLE -> context.getString(R.string.partner_sync_unreachable, name)
                SyncResult.NOTHING_TO_SEND -> nothingToShareMessage()
                SyncResult.NOT_PAIRED -> context.getString(R.string.partner_pair_first)
                SyncResult.PREVIEW -> context.getString(R.string.partner_preview_blocked)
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

    /** The heads-up alarm itself follows this setting in the reminder scheduler. */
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
        message = context.getString(R.string.partner_unpaired)
    }

    fun shareUpdate() = viewModelScope.launch {
        cycleRepository.updates.first()
        val snapshot = PartnerSnapshotBuilder.current(cycleRepository, OffsetDateTime.now(clock), uiState.value.settings.shared)
        if (snapshot == null) {
            message = nothingToShareMessage()
            return@launch
        }
        shareCode = runCatching { store.seal(snapshot) }.getOrNull()
        if (shareCode == null) message = context.getString(R.string.partner_pair_first)
    }

    private fun nothingToShareMessage(): String = context.getString(
        when {
            uiState.value.isPregnant -> R.string.partner_share_need_week_sentence
            uiState.value.awaitingPeriod -> R.string.partner_share_period_back
            else -> R.string.partner_share_need_period_sentence
        },
    )

    /** Takes any text holding a pairing code or an update, from the scanner, the clipboard or a picture. */
    fun handleCode(text: String?) = viewModelScope.launch {
        message = runCatching { read(text) }.getOrElse {
            context.getString(R.string.partner_keys_unreadable)
        }
    }

    private suspend fun read(text: String?): String {
        val code = text?.let(PartnerCrypto::findCode) ?: return context.getString(R.string.partner_not_a_code)
        if (code.startsWith(PartnerCrypto.PAIRING_PREFIX)) {
            val pairing = PartnerCrypto.parsePairingCode(code) ?: return context.getString(R.string.partner_code_cut_off)
            if (!store.pair(pairing)) return context.getString(R.string.partner_own_code)
            val name = pairing.name.ifBlank { context.getString(R.string.partner_fallback_name) }
            return context.getString(R.string.partner_paired_message, name)
        }
        val settings = store.settings.first()
        if (settings.role != PartnerRole.PARTNER) {
            return context.getString(R.string.partner_wrong_role)
        }
        return when (val opened = store.receive(code)) {
            is Opened.Ok -> {
                val date = opened.snapshot.atTime().format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
                context.getString(R.string.partner_updated, date)
            }
            Opened.Error.WRONG_KEY -> if (settings.paired) {
                Opened.Error.WRONG_KEY.message
            } else {
                context.getString(R.string.partner_pair_before_updates)
            }
            is Opened.Error -> opened.message
        }
    }
}
