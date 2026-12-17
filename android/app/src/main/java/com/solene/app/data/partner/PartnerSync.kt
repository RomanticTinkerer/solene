package com.solene.app.data.partner

import android.Manifest
import android.content.Context
import com.solene.app.data.datastore.partnerPeriodHeadsUp
import com.solene.app.data.datastore.pregnancyPreviewSnapshotFile
import com.solene.app.data.partner.transport.BluetoothPartnerTransport
import com.solene.app.data.partner.transport.WifiPartnerTransport
import com.solene.app.domain.repository.CycleRepository
import com.solene.app.notifications.schedulePartnerPeriodHeadsUp
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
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

enum class SyncResult { WIFI, BLUETOOTH, REJECTED, UNREACHABLE, NOTHING_TO_SEND, NOT_PAIRED, PREVIEW }

/**
 * Moves sealed snapshots between paired phones.
 * While the app is open the partner listens and the tracker pushes, on Wi-Fi then Bluetooth.
 * [catchUp] does the Wi-Fi half for a few minutes while the phone is charging.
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
        // Preview swaps in a fake pregnancy. Never seal that.
        if (pregnancyPreviewSnapshotFile(context).isFile) {
            PartnerSyncLog.event(null, "Not sending: pregnancy preview is on")
            return SyncResult.PREVIEW
        }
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

    /**
     * Wi-Fi only, for a few minutes. The partner advertises. The tracker also sends.
     * The app PIN does not lock the keystore or DataStore, so this still runs while locked.
     * If a read fails, this run is skipped.
     */
    suspend fun catchUp(budgetMs: Long = PartnerOvernight.BUDGET_MS) {
        if (budgetMs <= 0L) return
        val settings = readable { store.settings.first() }
        if (settings == null) {
            PartnerSyncLog.event(null, "Overnight sync skipped: partner data isn't readable")
            return
        }
        if (!settings.paired) {
            PartnerSyncLog.event(null, "Overnight sync skipped: not paired")
            return
        }
        if (!settings.overnight) {
            PartnerSyncLog.event(null, "Overnight sync skipped: the charging switch is off")
            return
        }
        when (readable { store.previewActive.first() }) {
            null -> {
                PartnerSyncLog.event(null, "Overnight sync skipped: partner data isn't readable")
                return
            }
            true -> {
                PartnerSyncLog.event(null, "Overnight sync skipped: partner preview is on")
                return
            }
            false -> Unit
        }
        if (readable { store.sharedKey() } == null) {
            PartnerSyncLog.event(null, "Overnight sync skipped: partner key isn't readable")
            return
        }
        if (settings.role == PartnerRole.TRACKER && readable { cycleRepository.updates.first() } == null) {
            PartnerSyncLog.event(null, "Overnight sync skipped: cycle data isn't readable")
            return
        }
        val deadline = System.nanoTime() + budgetMs * 1_000_000L
        if (running?.isActive == true) {
            PartnerSyncLog.event(null, "Overnight sync: app is open, using the live sync")
            if (settings.role == PartnerRole.TRACKER) pushWifiUntil(deadline)
            return
        }
        PartnerSyncLog.event(null, "Overnight sync started")
        try {
            coroutineScope {
                val listenJob = launch { listen(wifiOnly = true) }
                try {
                    val portDeadline = System.nanoTime() + 2_000_000_000L
                    while (wifi.listenPort < 0 && System.nanoTime() < portDeadline && isActive) delay(50)
                    if (settings.role == PartnerRole.TRACKER) pushWifiUntil(deadline)
                    val left = (deadline - System.nanoTime()) / 1_000_000L
                    if (left > 0L) delay(left)
                } finally {
                    listenJob.cancel()
                }
            }
        } finally {
            PartnerSyncLog.event(null, "Overnight sync stopped")
        }
    }

    /** Retries a Wi-Fi push until it settles or [deadlineNanos]. Bluetooth is left out. */
    private suspend fun pushWifiUntil(deadlineNanos: Long) {
        while (currentCoroutineContext().isActive && System.nanoTime() < deadlineNanos) {
            val retry = when (push(PartnerTransport.WIFI)) {
                SyncResult.WIFI,
                SyncResult.REJECTED,
                SyncResult.NOTHING_TO_SEND,
                SyncResult.NOT_PAIRED,
                SyncResult.PREVIEW,
                -> false
                SyncResult.BLUETOOTH, SyncResult.UNREACHABLE -> true
            }
            if (!retry) return
            val left = (deadlineNanos - System.nanoTime()) / 1_000_000L
            if (left <= 0L) return
            delay(left.coerceAtMost(5_000L))
        }
    }

    /** Pushes once now, then again whenever the snapshot (ignoring its time stamp) changes. */
    private suspend fun pushOnChanges(shared: Set<ShareField>) {
        cycleRepository.updates
            .map { runCatching { PartnerSnapshotBuilder.current(cycleRepository, OffsetDateTime.now(clock), shared) }.getOrNull()?.copy(at = "") }
            .distinctUntilChanged()
            .collectLatest { if (it != null) push() }
    }

    private suspend fun listen(wifiOnly: Boolean = false) {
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
                if (wifiOnly) null else runCatching { bluetooth.listen(sharedKey, window, onReceive) }.getOrNull(),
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

    private suspend fun <T> readable(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
