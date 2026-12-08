package com.solene.app.data.partner

import android.Manifest
import android.content.Context
import com.solene.app.data.datastore.partnerPeriodHeadsUp
import com.solene.app.data.partner.transport.BluetoothPartnerTransport
import com.solene.app.data.partner.transport.WifiPartnerTransport
import com.solene.app.domain.repository.CycleRepository
import com.solene.app.notifications.schedulePartnerPeriodHeadsUp
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate
import java.time.OffsetDateTime
import javax.inject.Inject
import javax.inject.Singleton

enum class SyncResult { WIFI, BLUETOOTH, REJECTED, UNREACHABLE, NOTHING_TO_SEND, NOT_PAIRED }

/**
 * Moves sealed snapshots between paired phones while Solene is in the foreground.
 * The partner's phone listens on Wi-Fi and Bluetooth; the tracker's phone pushes
 * when the app opens, when what the partner would see changes, and on Sync now.
 */
@Singleton
class PartnerSync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: PartnerStore,
    private val cycleRepository: CycleRepository,
    private val clock: Clock,
) {
    private val wifi = WifiPartnerTransport(context)
    private val bluetooth = BluetoothPartnerTransport(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pushLock = Mutex()
    private val permissionsChanged = MutableStateFlow(0)
    private var running: Job? = null

    private data class Mode(val role: PartnerRole, val peer: String?, val shared: Set<ShareField>, val epoch: Int)

    /** Call from the activity's onStart. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start() {
        if (running?.isActive == true) return
        running = scope.launch {
            launch { keepHeadsUpScheduled() }
            combine(store.settings, permissionsChanged) { s, epoch -> Mode(s.role, s.peerPublicKey, s.shared, epoch) }
                .distinctUntilChanged()
                .collectLatest { mode ->
                    if (mode.peer == null) return@collectLatest
                    if (mode.role == PartnerRole.PARTNER) listen() else pushOnChanges(mode.shared)
                }
        }
    }

    /** Call from the activity's onStop. Closes every socket, scan and GATT server. */
    fun stop() {
        running?.cancel()
        running = null
    }

    /** Bluetooth permissions this role still needs. The partner only listens, so it never needs location. */
    fun missingBluetoothPermissions(role: PartnerRole): List<String> =
        bluetooth.missingPermissions().filter { role == PartnerRole.TRACKER || it != Manifest.permission.ACCESS_FINE_LOCATION }

    /** After a permission answer, so listeners pick up Bluetooth without a restart. */
    fun onPermissionsChanged() {
        permissionsChanged.value++
    }

    /** Tracker side: build, seal and send the latest snapshot. Wi-Fi first, then Bluetooth, or just [only]. */
    suspend fun push(only: PartnerTransport? = null): SyncResult = pushLock.withLock {
        val settings = store.settings.first()
        val peer = settings.peerPublicKey
        if (peer == null || settings.role != PartnerRole.TRACKER) return SyncResult.NOT_PAIRED
        cycleRepository.updates.first()
        val snapshot = runCatching {
            PartnerSnapshotBuilder.current(cycleRepository, OffsetDateTime.now(clock), settings.shared)
        }.getOrNull() ?: return SyncResult.NOTHING_TO_SEND
        val sharedKey = runCatching { store.sharedKey() }.getOrNull() ?: return SyncResult.NOT_PAIRED
        val payload = runCatching { PartnerCrypto.seal(snapshot, sharedKey) }.getOrNull()?.toByteArray() ?: return SyncResult.NOT_PAIRED
        val window = PartnerCrypto.timeWindow()
        if (only != PartnerTransport.BLUETOOTH) {
            when (PartnerSyncLog.push(PartnerTransport.WIFI, payload.size) { wifi.push(sharedKey, payload, timeoutMs = 8_000, window = window) }) {
                PushOutcome.SENT -> return SyncResult.WIFI
                PushOutcome.REJECTED -> return SyncResult.REJECTED
                PushOutcome.FAILED -> Unit
            }
        }
        if (only != PartnerTransport.WIFI) {
            when (PartnerSyncLog.push(PartnerTransport.BLUETOOTH, payload.size) { bluetooth.push(sharedKey, payload, timeoutMs = 12_000, window = window) }) {
                PushOutcome.SENT -> return SyncResult.BLUETOOTH
                PushOutcome.REJECTED -> return SyncResult.REJECTED
                PushOutcome.FAILED -> Unit
            }
        }
        return SyncResult.UNREACHABLE
    }

    /** Pushes once now, then again whenever the snapshot (ignoring its time stamp) changes. */
    private suspend fun pushOnChanges(shared: Set<ShareField>) {
        cycleRepository.updates
            .map { runCatching { PartnerSnapshotBuilder.current(cycleRepository, OffsetDateTime.now(clock), shared) }.getOrNull()?.copy(at = "") }
            .distinctUntilChanged()
            .collectLatest { if (it != null) push() }
    }

    private suspend fun listen() {
        val sharedKey = runCatching { store.sharedKey() }.getOrNull() ?: return
        val onReceive: suspend (ByteArray) -> Boolean = {
            val opened = store.receive(String(it, Charsets.UTF_8))
            PartnerSyncLog.opened(opened)
            opened is Opened.Ok
        }
        while (currentCoroutineContext().isActive) {
            val window = PartnerCrypto.timeWindow()
            val open = listOfNotNull(
                runCatching { wifi.listen(sharedKey, window, onReceive) }.getOrNull(),
                runCatching { bluetooth.listen(sharedKey, window, onReceive) }.getOrNull(),
            )
            try {
                val nextBoundaryMs = (window + 1) * 3_600_000L
                val waitMs = (nextBoundaryMs - System.currentTimeMillis()).coerceAtLeast(1_000L)
                delay(waitMs)
            } finally {
                open.forEach { runCatching { it.close() } }
            }
        }
    }

    /**
     * One place keeps the partner's heads-up in step with the latest snapshot and the switch,
     * whether the update came over the air, from a QR code or from pasted text.
     */
    private suspend fun keepHeadsUpScheduled() {
        combine(
            store.latestSnapshot,
            store.settings,
            context.partnerPeriodHeadsUp,
            store.previewActive,
        ) { snapshot, settings, on, preview ->
            if (preview) return@combine null
            Triple(
                settings.partnerName,
                snapshot?.period?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                on && settings.role == PartnerRole.PARTNER && settings.paired,
            )
        }.distinctUntilChanged().collect { target ->
            val (name, period, on) = target ?: return@collect
            runCatching { schedulePartnerPeriodHeadsUp(context, name, period, on) }
        }
    }
}
