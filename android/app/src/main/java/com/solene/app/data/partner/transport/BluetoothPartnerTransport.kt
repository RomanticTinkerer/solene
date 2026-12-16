package com.solene.app.data.partner.transport

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import com.solene.app.data.partner.PartnerCrypto
import com.solene.app.data.partner.PartnerSyncLog
import com.solene.app.data.partner.PartnerTransport
import com.solene.app.data.partner.PushOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.SecretKey
import kotlin.coroutines.resume

internal const val MAX_PAYLOAD_BYTES = 8 * 1024
private const val ACK_OK: Byte = 0x01
private const val ACK_ERR: Byte = 0x00
private const val DEFAULT_MTU = 23
private const val MAX_MTU = 517
private const val MTU_TIMEOUT_MS = 2_000L
private const val PER_CONNECTION_TIMEOUT_MS = 10_000L
private const val MAX_CONCURRENT_SESSIONS = 4

private val WRITE_CHAR_UUID = UUID.fromString("736f6c65-6e65-4000-8000-000000000001")
private val ACK_CHAR_UUID = UUID.fromString("736f6c65-6e65-4000-8000-000000000002")
private val CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

internal fun serviceUuid(sharedKey: SecretKey, window: Long): UUID {
    val digest = PartnerCrypto.hmacSha256(sharedKey, "solene-ble|$window")
    val buf = ByteBuffer.wrap(digest, 0, 16)
    return UUID(buf.long, buf.long)
}

internal fun framePayload(payload: ByteArray): ByteArray =
    ByteBuffer.allocate(4 + payload.size).putInt(payload.size).put(payload).array()

/** Reassembles 4-byte length-prefixed chunks and rejects frames over 8 KB or malformed input. */
internal class FrameBuffer {
    sealed interface Step {
        data object NeedMore : Step
        data class Complete(val payload: ByteArray) : Step
        data object Invalid : Step
    }

    private val stream = ByteArrayOutputStream()
    private var expectedTotal: Int? = null

    fun append(chunk: ByteArray): Step {
        if (chunk.isEmpty()) return Step.Invalid
        // Adding the sizes can wrap a huge chunk into a small negative and then try to buffer it.
        val limit = 4 + MAX_PAYLOAD_BYTES
        if (chunk.size > limit || stream.size() > limit - chunk.size) return Step.Invalid
        stream.write(chunk)

        if (expectedTotal == null && stream.size() >= 4) {
            val len = ByteBuffer.wrap(stream.toByteArray(), 0, 4).int
            if (len < 0 || len > MAX_PAYLOAD_BYTES) return Step.Invalid
            expectedTotal = 4 + len
        }

        val total = expectedTotal ?: return Step.NeedMore
        if (stream.size() > total) return Step.Invalid
        if (stream.size() < total) return Step.NeedMore
        return Step.Complete(stream.toByteArray().copyOfRange(4, total))
    }
}

/**
 * One-way partner sync transport over Bluetooth Low Energy.
 *
 * The listener advertises an hourly rotating 128-bit service UUID derived from the pairing's
 * shared key and serves framed writes up to 8 KB. The sender scans for the previous, current and next
 * hour's UUIDs, writes chunks, and waits for a 1-byte ack notification.
 */
@SuppressLint("MissingPermission")
class BluetoothPartnerTransport(context: Context) {

    private val appContext = context.applicationContext
    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(BluetoothManager::class.java)

    /** True when BLE is supported, Bluetooth is on, and scanning plus advertising are available. */
    fun isAvailable(): Boolean = runCatching {
        if (!appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) {
            return false
        }
        val adapter = bluetoothManager?.adapter ?: return false
        adapter.isEnabled && adapter.bluetoothLeScanner != null && adapter.bluetoothLeAdvertiser != null
    }.getOrDefault(false)

    /** Runtime permissions still needed on this API level before scanning or advertising. */
    fun missingPermissions(): List<String> {
        val required = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_CONNECT,
            )
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        return required.filter { !hasPermission(it) }
    }

    /**
     * Scans for the paired peer using [sharedKey] across the previous, current and next hour windows (in case the clocks differ a little),
     * writes [payload] with a 4-byte length prefix, and returns [PushOutcome.SENT] only after the
     * peer acknowledges decrypting and storing it. Never throws for radio or timeout errors.
     */
    suspend fun push(
        sharedKey: SecretKey,
        payload: ByteArray,
        timeoutMs: Long = 15_000,
        window: Long = PartnerCrypto.timeWindow(),
    ): PushOutcome {
        val keyBytes = sharedKey.encoded
        if (keyBytes == null || keyBytes.isEmpty() || payload.size > MAX_PAYLOAD_BYTES || timeoutMs <= 0L) return PushOutcome.FAILED
        if (!isAvailable() || !hasPushPermissions()) {
            PartnerSyncLog.event(PartnerTransport.BLUETOOTH, "Can't push: Bluetooth off or permission missing")
            return PushOutcome.FAILED
        }
        val scanner = bluetoothManager?.adapter?.bluetoothLeScanner ?: return PushOutcome.FAILED
        val targetUuids = listOf(window, window - 1, window + 1).map { serviceUuid(sharedKey, it) }.distinct()

        return withTimeoutOrNull(timeoutMs) {
            var activeScan: ScanCallback? = null
            var gatt: BluetoothGatt? = null
            try {
                val device = scanForPeer(scanner, targetUuids) { activeScan = it }
                activeScan?.let { cb -> runCatching { scanner.stopScan(cb) } }
                activeScan = null
                if (device == null) return@withTimeoutOrNull PushOutcome.FAILED
                PartnerSyncLog.event(PartnerTransport.BLUETOOTH, "Discovered peer")

                val events = Channel<GattEvent>(Channel.UNLIMITED)
                val ack = CompletableDeferred<PushOutcome>()
                val callback = clientGattCallback(events, ack)
                gatt = device.connectGatt(appContext, false, callback, BluetoothDevice.TRANSPORT_LE)
                    ?: return@withTimeoutOrNull PushOutcome.FAILED

                if (!awaitConnected(events)) return@withTimeoutOrNull PushOutcome.FAILED
                PartnerSyncLog.event(PartnerTransport.BLUETOOTH, "Connected")

                val mtu = if (gatt.requestMtu(MAX_MTU)) {
                    val exchanged = withTimeoutOrNull(MTU_TIMEOUT_MS) { awaitMtu(events) }
                    if (exchanged == -1) return@withTimeoutOrNull PushOutcome.FAILED
                    exchanged ?: DEFAULT_MTU
                } else {
                    DEFAULT_MTU
                }

                if (!gatt.discoverServices()) return@withTimeoutOrNull PushOutcome.FAILED
                if (!awaitFlag(events) { it as? GattEvent.Services }) return@withTimeoutOrNull PushOutcome.FAILED

                val service = targetUuids.firstNotNullOfOrNull { gatt.getService(it) } ?: return@withTimeoutOrNull PushOutcome.FAILED
                val writeChar = service.getCharacteristic(WRITE_CHAR_UUID) ?: return@withTimeoutOrNull PushOutcome.FAILED
                val ackChar = service.getCharacteristic(ACK_CHAR_UUID) ?: return@withTimeoutOrNull PushOutcome.FAILED
                val cccd = ackChar.getDescriptor(CCCD_UUID) ?: return@withTimeoutOrNull PushOutcome.FAILED

                if (!gatt.setCharacteristicNotification(ackChar, true)) return@withTimeoutOrNull PushOutcome.FAILED
                if (!writeDescriptorCompat(gatt, cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)) {
                    return@withTimeoutOrNull PushOutcome.FAILED
                }
                if (!awaitFlag(events) { it as? GattEvent.Descriptor }) return@withTimeoutOrNull PushOutcome.FAILED

                val frame = framePayload(payload)
                val chunkSize = (mtu - 3).coerceIn(20, 512)
                var offset = 0
                while (offset < frame.size) {
                    val end = minOf(offset + chunkSize, frame.size)
                    val chunk = frame.copyOfRange(offset, end)
                    if (!writeCharacteristicCompat(gatt, writeChar, chunk)) return@withTimeoutOrNull PushOutcome.FAILED
                    if (!awaitFlag(events) { it as? GattEvent.Write }) return@withTimeoutOrNull PushOutcome.FAILED
                    if (ack.isCompleted) {
                        val outcome = ack.await()
                        if (outcome != PushOutcome.SENT) return@withTimeoutOrNull outcome
                    }
                    offset = end
                }
                PartnerSyncLog.event(PartnerTransport.BLUETOOTH, "Sent ${payload.size} bytes in $chunkSize byte chunks, waiting for ack")

                ack.await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PartnerSyncLog.event(PartnerTransport.BLUETOOTH, "Push error: ${e.javaClass.simpleName}")
                PushOutcome.FAILED
            } finally {
                activeScan?.let { cb -> runCatching { scanner.stopScan(cb) } }
                gatt?.let { g ->
                    runCatching { g.disconnect() }
                    runCatching { g.close() }
                }
            }
        } ?: PushOutcome.FAILED.also { PartnerSyncLog.event(PartnerTransport.BLUETOOTH, "Timed out after $timeoutMs ms") }
    }

    /**
     * Starts a BLE GATT server and advertises the rotating service UUID for [sharedKey] and [window]
     * until the returned [Closeable] is closed. Acks only when [onReceive] returns true; sends an
     * error notification otherwise.
     */
    fun listen(
        sharedKey: SecretKey,
        window: Long = PartnerCrypto.timeWindow(),
        onReceive: suspend (ByteArray) -> Boolean,
    ): Closeable {
        val keyBytes = sharedKey.encoded
        if (keyBytes == null || keyBytes.isEmpty()) return Closeable { }
        if (!isAvailable() || !hasListenPermissions()) return Closeable { }.also { PartnerSyncLog.event(PartnerTransport.BLUETOOTH, "Can't listen: Bluetooth off or permission missing") }
        val manager = bluetoothManager ?: return Closeable { }
        val advertiser = manager.adapter?.bluetoothLeAdvertiser ?: return Closeable { }

        val targetUuid = serviceUuid(sharedKey, window)
        val closed = AtomicBoolean(false)
        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val sessions = ConcurrentHashMap<String, ClientSession>()
        var gattServer: BluetoothGattServer? = null

        val writeChar = BluetoothGattCharacteristic(
            WRITE_CHAR_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE,
            BluetoothGattCharacteristic.PERMISSION_WRITE,
        )
        val ackChar = BluetoothGattCharacteristic(
            ACK_CHAR_UUID,
            BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ,
        ).apply {
            addDescriptor(
                BluetoothGattDescriptor(
                    CCCD_UUID,
                    BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE,
                )
            )
        }
        val service = BluetoothGattService(targetUuid, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply {
            addCharacteristic(writeChar)
            addCharacteristic(ackChar)
        }

        val advertiseCallback = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) = PartnerSyncLog.listening(PartnerTransport.BLUETOOTH, true)
            override fun onStartFailure(errorCode: Int) = PartnerSyncLog.event(PartnerTransport.BLUETOOTH, "Couldn't start advertising (error $errorCode)")
        }

        val serverCallback = object : BluetoothGattServerCallback() {
            override fun onServiceAdded(status: Int, service: BluetoothGattService?) {
                if (closed.get() || status != BluetoothGatt.GATT_SUCCESS) return
                val settings = AdvertiseSettings.Builder()
                    .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                    .setConnectable(true)
                    .setTimeout(0)
                    .build()
                val data = AdvertiseData.Builder()
                    .setIncludeDeviceName(false)
                    .setIncludeTxPowerLevel(false)
                    .addServiceUuid(ParcelUuid(targetUuid))
                    .build()
                runCatching { advertiser.startAdvertising(settings, data, advertiseCallback) }
            }

            override fun onConnectionStateChange(device: BluetoothDevice?, status: Int, newState: Int) {
                val addr = device?.address ?: return
                if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    sessions.remove(addr)?.cancelTimeout()
                } else if (newState == BluetoothProfile.STATE_CONNECTED) {
                    resetSession(sessions, addr, serverScope)
                }
            }

            override fun onDescriptorWriteRequest(
                device: BluetoothDevice?,
                requestId: Int,
                descriptor: BluetoothGattDescriptor?,
                preparedWrite: Boolean,
                responseNeeded: Boolean,
                offset: Int,
                value: ByteArray?,
            ) {
                if (device == null) return
                val validCccd = descriptor?.uuid == CCCD_UUID &&
                    descriptor.characteristic?.uuid == ACK_CHAR_UUID &&
                    offset == 0
                if (!validCccd) {
                    if (responseNeeded) {
                        runCatching { gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, 0, null) }
                    }
                    return
                }
                val enabled = value != null && value.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                val session = sessions[device.address] ?: resetSession(sessions, device.address, serverScope)
                if (session != null) {
                    synchronized(session) { session.notificationsEnabled = enabled }
                }
                if (responseNeeded) {
                    runCatching { gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null) }
                }
            }

            override fun onCharacteristicWriteRequest(
                device: BluetoothDevice?,
                requestId: Int,
                characteristic: BluetoothGattCharacteristic?,
                preparedWrite: Boolean,
                responseNeeded: Boolean,
                offset: Int,
                value: ByteArray?,
            ) {
                if (device == null) return
                val addr = device.address
                if (characteristic?.uuid != WRITE_CHAR_UUID || preparedWrite || offset != 0 || value == null) {
                    sessions.remove(addr)?.cancelTimeout()
                    if (responseNeeded) {
                        runCatching { gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, 0, null) }
                    }
                    return
                }

                val session = sessions[addr] ?: resetSession(sessions, addr, serverScope)
                if (session == null) {
                    if (responseNeeded) {
                        runCatching { gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, 0, null) }
                    }
                    return
                }

                val step: FrameBuffer.Step
                val notify: Boolean
                synchronized(session) {
                    step = session.buffer.append(value)
                    notify = session.notificationsEnabled
                    if (step is FrameBuffer.Step.Complete) {
                        session.buffer = FrameBuffer()
                    }
                }

                when (step) {
                    FrameBuffer.Step.Invalid -> {
                        PartnerSyncLog.result(PartnerTransport.BLUETOOTH, false, "Rejected malformed frame", session.startNanos)
                        sessions.remove(addr)?.cancelTimeout()
                        runCatching { gattServer?.cancelConnection(device) }
                        if (responseNeeded) {
                            runCatching {
                                gattServer?.sendResponse(
                                    device,
                                    requestId,
                                    BluetoothGatt.GATT_INVALID_ATTRIBUTE_LENGTH,
                                    0,
                                    null,
                                )
                            }
                        }
                    }

                    FrameBuffer.Step.NeedMore -> {
                        if (responseNeeded) {
                            runCatching { gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null) }
                        }
                    }

                    is FrameBuffer.Step.Complete -> {
                        refreshSessionTimeout(sessions, addr, session, serverScope)
                        if (responseNeeded) {
                            runCatching { gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null) }
                        }
                        serverScope.launch {
                            val accepted = try {
                                onReceive(step.payload)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Throwable) {
                                false
                            }
                            val ackByte = if (accepted) ACK_OK else ACK_ERR
                            PartnerSyncLog.result(
                                PartnerTransport.BLUETOOTH,
                                accepted,
                                if (accepted) "Received ${step.payload.size} bytes, sent ack" else "Rejected ${step.payload.size} bytes, sent reject",
                                session.startNanos,
                            )
                            if (notify && !closed.get()) {
                                notifyAckCompat(gattServer, device, ackChar, ackByte)
                            }
                        }
                    }
                }
            }
        }

        val server = runCatching { manager.openGattServer(appContext, serverCallback) }.getOrNull()
        if (server == null) {
            serverScope.cancel()
            return Closeable { }
        }
        gattServer = server

        val added = runCatching { server.addService(service) }.getOrDefault(false)
        if (!added) {
            serverScope.cancel()
            runCatching { server.close() }
            return Closeable { }
        }

        return Closeable {
            if (!closed.compareAndSet(false, true)) return@Closeable
            PartnerSyncLog.listening(PartnerTransport.BLUETOOTH, false)
            serverScope.cancel()
            sessions.values.forEach { it.cancelTimeout() }
            sessions.clear()
            runCatching { advertiser.stopAdvertising(advertiseCallback) }
            runCatching {
                server.clearServices()
                server.close()
            }
        }
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED

    private fun hasPushPermissions(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        hasPermission(Manifest.permission.BLUETOOTH_SCAN) &&
            hasPermission(Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    private fun hasListenPermissions(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        hasPermission(Manifest.permission.BLUETOOTH_ADVERTISE) &&
            hasPermission(Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        true
    }

    private suspend fun scanForPeer(
        scanner: BluetoothLeScanner,
        targetUuids: List<UUID>,
        onCallbackCreated: (ScanCallback) -> Unit,
    ): BluetoothDevice? = suspendCancellableCoroutine { cont ->
        val settled = AtomicBoolean(false)
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                if (settled.compareAndSet(false, true)) cont.resume(result.device)
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                val device = results.firstOrNull()?.device ?: return
                if (settled.compareAndSet(false, true)) cont.resume(device)
            }

            override fun onScanFailed(errorCode: Int) {
                if (settled.compareAndSet(false, true)) cont.resume(null)
            }
        }
        onCallbackCreated(callback)
        cont.invokeOnCancellation { runCatching { scanner.stopScan(callback) } }

        val filters = targetUuids.map { ScanFilter.Builder().setServiceUuid(ParcelUuid(it)).build() }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try {
            scanner.startScan(filters, settings, callback)
        } catch (_: Exception) {
            if (settled.compareAndSet(false, true)) cont.resume(null)
        }
    }

    private fun clientGattCallback(
        events: Channel<GattEvent>,
        ack: CompletableDeferred<PushOutcome>,
    ) = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                events.trySend(GattEvent.Connected)
            } else {
                ack.complete(PushOutcome.FAILED)
                events.trySend(GattEvent.Disconnected)
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            events.trySend(GattEvent.Mtu(if (status == BluetoothGatt.GATT_SUCCESS) mtu else DEFAULT_MTU))
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            events.trySend(GattEvent.Services(status == BluetoothGatt.GATT_SUCCESS))
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            events.trySend(GattEvent.Descriptor(status == BluetoothGatt.GATT_SUCCESS))
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            events.trySend(GattEvent.Write(status == BluetoothGatt.GATT_SUCCESS))
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            completeAck(ack, characteristic.uuid, value)
        }

        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            completeAck(ack, characteristic.uuid, characteristic.value)
        }
    }

    private fun completeAck(ack: CompletableDeferred<PushOutcome>, uuid: UUID, value: ByteArray?) {
        if (uuid != ACK_CHAR_UUID) return
        val outcome = when (value?.firstOrNull()) {
            ACK_OK -> PushOutcome.SENT
            ACK_ERR -> PushOutcome.REJECTED
            else -> PushOutcome.FAILED
        }
        ack.complete(outcome)
    }

    private suspend fun awaitConnected(events: Channel<GattEvent>): Boolean {
        while (true) {
            when (events.receive()) {
                GattEvent.Connected -> return true
                GattEvent.Disconnected -> return false
                else -> Unit
            }
        }
    }

    private suspend fun awaitMtu(events: Channel<GattEvent>): Int {
        while (true) {
            when (val ev = events.receive()) {
                is GattEvent.Mtu -> return ev.mtu
                GattEvent.Disconnected -> return -1
                else -> Unit
            }
        }
    }

    private suspend fun <T : GattEvent.FlagEvent> awaitFlag(
        events: Channel<GattEvent>,
        match: (GattEvent) -> T?,
    ): Boolean {
        while (true) {
            val ev = events.receive()
            if (ev === GattEvent.Disconnected) return false
            val matched = match(ev)
            if (matched != null) return matched.ok
        }
    }

    @Suppress("DEPRECATION")
    private fun writeDescriptorCompat(
        gatt: BluetoothGatt,
        descriptor: BluetoothGattDescriptor,
        value: ByteArray,
    ): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        gatt.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
    } else {
        descriptor.value = value
        gatt.writeDescriptor(descriptor)
    }

    @Suppress("DEPRECATION")
    private fun writeCharacteristicCompat(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        chunk: ByteArray,
    ): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        gatt.writeCharacteristic(
            characteristic,
            chunk,
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT,
        ) == BluetoothStatusCodes.SUCCESS
    } else {
        characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        characteristic.value = chunk
        gatt.writeCharacteristic(characteristic)
    }

    @Suppress("DEPRECATION")
    private fun notifyAckCompat(
        server: BluetoothGattServer?,
        device: BluetoothDevice,
        ackChar: BluetoothGattCharacteristic,
        ackByte: Byte,
    ) {
        val serverRef = server ?: return
        val payload = byteArrayOf(ackByte)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                serverRef.notifyCharacteristicChanged(device, ackChar, false, payload)
            } else {
                synchronized(ackChar) {
                    ackChar.value = payload
                    serverRef.notifyCharacteristicChanged(device, ackChar, false)
                }
            }
        }
    }

    private fun resetSession(
        sessions: ConcurrentHashMap<String, ClientSession>,
        address: String,
        scope: CoroutineScope,
    ): ClientSession? {
        if (!sessions.containsKey(address) && sessions.size >= MAX_CONCURRENT_SESSIONS) return null
        val session = ClientSession()
        sessions.put(address, session)?.cancelTimeout()
        refreshSessionTimeout(sessions, address, session, scope)
        return session
    }

    private fun refreshSessionTimeout(
        sessions: ConcurrentHashMap<String, ClientSession>,
        address: String,
        session: ClientSession,
        scope: CoroutineScope,
    ) {
        val next = scope.launch {
            delay(PER_CONNECTION_TIMEOUT_MS)
            sessions.remove(address, session)
        }
        session.replaceTimeout(next)
    }

    private class ClientSession {
        val startNanos = System.nanoTime()
        var buffer = FrameBuffer()
        var notificationsEnabled = false
        private var timeoutJob: Job? = null

        @Synchronized
        fun replaceTimeout(job: Job) {
            timeoutJob?.cancel()
            timeoutJob = job
        }

        @Synchronized
        fun cancelTimeout() {
            timeoutJob?.cancel()
            timeoutJob = null
        }
    }

    private sealed interface GattEvent {
        interface FlagEvent : GattEvent {
            val ok: Boolean
        }

        data object Connected : GattEvent
        data object Disconnected : GattEvent
        data class Mtu(val mtu: Int) : GattEvent
        data class Services(override val ok: Boolean) : FlagEvent
        data class Descriptor(override val ok: Boolean) : FlagEvent
        data class Write(override val ok: Boolean) : FlagEvent
    }
}
