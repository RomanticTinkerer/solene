package com.solene.app.data.partner.transport

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.annotation.RequiresApi
import com.solene.app.data.partner.PartnerCrypto
import com.solene.app.data.partner.PartnerSyncLog
import com.solene.app.data.partner.PartnerTransport
import com.solene.app.data.partner.PushOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.SecretKey
import kotlin.coroutines.resume

/**
 * Local Wi-Fi transport for partner sync using Android NsdManager (mDNS) and plain TCP.
 *
 * The payload is already sealed by the caller, so sockets do not add TLS.
 * Outbound connections are restricted to local-network addresses resolved via NSD.
 */
class WifiPartnerTransport(context: Context) {
    private val appContext = context.applicationContext

    /** Port of the live listener, or -1. A push skips this port so the phone does not send to itself. */
    @Volatile
    internal var listenPort: Int = -1
        private set

    /**
     * Returns runtime permissions still needed by this transport.
     *
     * NsdManager uses normal install-time permissions only (NEARBY_WIFI_DEVICES is not required on
     * API 33+), so no runtime prompt is needed.
     */
    fun missingPermissions(): List<String> = emptyList()

    /**
     * Discovers the paired peer over mDNS across the previous, current and next hour windows (in case the clocks differ a little), sends [payload]
     * once over TCP, and waits for a 1-byte ack or reject. Returns [PushOutcome.FAILED] on timeout or error.
     */
    suspend fun push(
        sharedKey: SecretKey,
        payload: ByteArray,
        timeoutMs: Long = 15_000,
        window: Long = PartnerCrypto.timeWindow(),
    ): PushOutcome {
        val keyBytes = sharedKey.encoded
        if (keyBytes == null || keyBytes.isEmpty() || payload.size > MAX_PAYLOAD_BYTES || timeoutMs <= 0L) return PushOutcome.FAILED
        val nsdManager = appContext.getSystemService(NsdManager::class.java) ?: return PushOutcome.FAILED
        val targetNames = listOf(window, window - 1, window + 1).map { serviceNameFor(sharedKey, it) }.distinct()

        return withContext(Dispatchers.IO) {
            val deadlineNanos = System.nanoTime() + timeoutMs * 1_000_000L
            withTimeoutOrNull(timeoutMs) {
                try {
                    val peer = resolveWithMulticastLock(nsdManager, targetNames, listenPort)
                        ?: return@withTimeoutOrNull PushOutcome.FAILED
                    PartnerSyncLog.event(PartnerTransport.WIFI, "Discovered peer on port ${peer.port}")

                    for (address in peer.addresses) {
                        val remainingMs = (deadlineNanos - System.nanoTime()) / 1_000_000L
                        if (remainingMs <= 0L) return@withTimeoutOrNull PushOutcome.FAILED
                        val socketTimeoutMs = remainingMs.coerceAtMost(CONNECTION_TIMEOUT_MS.toLong()).toInt()
                        when (val outcome = sendPayload(address, peer.port, payload, socketTimeoutMs)) {
                            PushOutcome.SENT, PushOutcome.REJECTED -> return@withTimeoutOrNull outcome
                            PushOutcome.FAILED -> Unit
                        }
                    }
                    PushOutcome.FAILED
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    PartnerSyncLog.event(PartnerTransport.WIFI, "Push error: ${e.javaClass.simpleName}")
                    PushOutcome.FAILED
                }
            } ?: PushOutcome.FAILED.also { PartnerSyncLog.event(PartnerTransport.WIFI, "Timed out after $timeoutMs ms") }
        }
    }

    /**
     * Advertises the rotating service name for [sharedKey] and [window] over mDNS on an ephemeral TCP port
     * and delivers valid payloads to [onReceive]. Acks only when [onReceive] returns true; sends a reject otherwise.
     */
    fun listen(
        sharedKey: SecretKey,
        window: Long = PartnerCrypto.timeWindow(),
        onReceive: suspend (ByteArray) -> Boolean,
    ): Closeable {
        val keyBytes = sharedKey.encoded
        if (keyBytes == null || keyBytes.isEmpty()) return Closeable {}

        val serverSocket = try {
            ServerSocket(0)
        } catch (_: IOException) {
            return Closeable {}
        }
        val boundPort = serverSocket.localPort
        listenPort = boundPort

        val nsdManager = appContext.getSystemService(NsdManager::class.java)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val connectionPermits = Semaphore(MAX_CONCURRENT_CONNECTIONS)
        val closed = AtomicBoolean(false)
        val regLock = Any()
        var regState = RegState.PENDING

        val registrationListener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                val shouldUnregister = synchronized(regLock) {
                    if (closed.get()) {
                        regState = RegState.DONE
                        true
                    } else {
                        regState = RegState.REGISTERED
                        false
                    }
                }
                if (shouldUnregister) {
                    runCatching { nsdManager?.unregisterService(this) }
                } else PartnerSyncLog.listening(PartnerTransport.WIFI, true)
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                synchronized(regLock) { regState = RegState.DONE }
                PartnerSyncLog.event(PartnerTransport.WIFI, "Couldn't advertise on the network (NSD error $errorCode)")
            }

            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                synchronized(regLock) { regState = RegState.DONE }
            }

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                synchronized(regLock) { regState = RegState.DONE }
            }
        }

        if (nsdManager != null) {
            val info = NsdServiceInfo().apply {
                serviceName = serviceNameFor(sharedKey, window)
                serviceType = SERVICE_TYPE
                port = serverSocket.localPort
            }
            runCatching {
                nsdManager.registerService(info, NsdManager.PROTOCOL_DNS_SD, registrationListener)
            }.onFailure {
                synchronized(regLock) { regState = RegState.DONE }
            }
        } else {
            regState = RegState.DONE
        }

        scope.launch {
            while (isActive && !serverSocket.isClosed) {
                val client = try {
                    serverSocket.accept()
                } catch (_: IOException) {
                    break
                }

                val remote = client.inetAddress
                if (remote == null || !isAllowedLocalAddress(remote) || !connectionPermits.tryAcquire()) {
                    runCatching { client.close() }
                    continue
                }

                launch {
                    val start = System.nanoTime()
                    // soTimeout only bounds each read, so a byte-at-a-time sender is cut off here.
                    val deadline = launch {
                        delay(CONNECTION_TIMEOUT_MS.toLong())
                        runCatching { client.close() }
                    }
                    try {
                        client.soTimeout = CONNECTION_TIMEOUT_MS
                        val payload = readFrame(client.getInputStream())
                            ?: return@launch PartnerSyncLog.result(PartnerTransport.WIFI, false, "Rejected oversized frame", start)
                        val accepted = onReceive(payload)
                        if (accepted) {
                            writeAck(client.getOutputStream())
                            PartnerSyncLog.result(PartnerTransport.WIFI, true, "Received ${payload.size} bytes, sent ack", start)
                        } else {
                            writeReject(client.getOutputStream())
                            PartnerSyncLog.result(PartnerTransport.WIFI, false, "Rejected ${payload.size} bytes, sent reject", start)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        // Drop malformed, slow, or unaccepted payloads without stopping the listener.
                        runCatching { writeReject(client.getOutputStream()) }
                        PartnerSyncLog.result(PartnerTransport.WIFI, false, "Receive failed: ${e.javaClass.simpleName}", start)
                    } finally {
                        deadline.cancel()
                        connectionPermits.release()
                        runCatching { client.close() }
                    }
                }
            }
        }

        return Closeable {
            if (!closed.compareAndSet(false, true)) return@Closeable
            if (listenPort == boundPort) listenPort = -1
            val unregisterNow = synchronized(regLock) {
                if (regState == RegState.REGISTERED) {
                    regState = RegState.DONE
                    true
                } else {
                    false
                }
            }
            if (unregisterNow) {
                runCatching { nsdManager?.unregisterService(registrationListener) }
                PartnerSyncLog.listening(PartnerTransport.WIFI, false)
            }
            runCatching { serverSocket.close() }
            scope.cancel()
        }
    }

    private suspend fun resolveWithMulticastLock(
        nsdManager: NsdManager,
        targetServiceNames: List<String>,
        avoidPort: Int = -1,
    ): ResolvedPeer? {
        val lock = appContext.getSystemService(WifiManager::class.java)
            ?.createMulticastLock("solene-partner-nsd")
            ?.apply { setReferenceCounted(false) }

        runCatching { lock?.acquire() }
        return try {
            if (avoidPort < 0) {
                val found = discoverService(nsdManager, targetServiceNames) ?: return null
                resolveServiceInfo(nsdManager, found)
            } else {
                discoverForeign(nsdManager, targetServiceNames, avoidPort)
            }
        } finally {
            runCatching {
                if (lock?.isHeld == true) lock.release()
            }
        }
    }

    /**
     * Keeps browsing until a match is some other phone. Our own advertisement uses the same
     * service name, and the first hit is often this phone.
     */
    private suspend fun discoverForeign(
        nsdManager: NsdManager,
        targetServiceNames: List<String>,
        avoidPort: Int,
    ): ResolvedPeer? {
        val localHosts = localHosts()
        val stateLock = Any()
        var discoveryStarted = false
        var stopRequested = false
        var listenerRef: NsdManager.DiscoveryListener? = null
        val resolveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun stopDiscovery() {
            val canStopNow = synchronized(stateLock) {
                stopRequested = true
                discoveryStarted
            }
            if (canStopNow) {
                listenerRef?.let { runCatching { nsdManager.stopServiceDiscovery(it) } }
            }
        }

        return try {
            suspendCancellableCoroutine { cont ->
                cont.invokeOnCancellation { resolveScope.cancel() }
                val listener = object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(serviceType: String) {
                        val stopNow = synchronized(stateLock) {
                            discoveryStarted = true
                            stopRequested
                        }
                        if (stopNow) runCatching { nsdManager.stopServiceDiscovery(this) }
                    }

                    override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                        if (targetServiceNames.none { it.equals(serviceInfo.serviceName, ignoreCase = true) }) return
                        resolveScope.launch {
                            val peer = try {
                                resolveServiceInfo(nsdManager, serviceInfo)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            } ?: return@launch
                            if (isOwnEndpoint(peer.port, peer.addresses, avoidPort, localHosts)) return@launch
                            if (cont.isActive) runCatching { cont.resume(peer) }
                        }
                    }

                    override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                        if (cont.isActive) runCatching { cont.resume(null) }
                    }

                    override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                    override fun onDiscoveryStopped(serviceType: String) = Unit
                    override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
                }
                listenerRef = listener
                try {
                    nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
                } catch (_: Exception) {
                    if (cont.isActive) runCatching { cont.resume(null) }
                }
            }
        } finally {
            resolveScope.cancel()
            stopDiscovery()
        }
    }

    private suspend fun discoverService(
        nsdManager: NsdManager,
        targetServiceNames: List<String>
    ): NsdServiceInfo? {
        val stateLock = Any()
        var discoveryStarted = false
        var stopRequested = false
        var listenerRef: NsdManager.DiscoveryListener? = null

        fun stopDiscovery() {
            val canStopNow = synchronized(stateLock) {
                stopRequested = true
                discoveryStarted
            }
            if (canStopNow) {
                listenerRef?.let { runCatching { nsdManager.stopServiceDiscovery(it) } }
            }
        }

        return try {
            suspendCancellableCoroutine { cont ->
                val listener = object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(serviceType: String) {
                        val stopNow = synchronized(stateLock) {
                            discoveryStarted = true
                            stopRequested
                        }
                        if (stopNow) {
                            runCatching { nsdManager.stopServiceDiscovery(this) }
                        }
                    }

                    override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                        if (targetServiceNames.none { it.equals(serviceInfo.serviceName, ignoreCase = true) }) return
                        if (cont.isActive) cont.resume(serviceInfo)
                    }

                    override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                        if (cont.isActive) cont.resume(null)
                    }

                    override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                    override fun onDiscoveryStopped(serviceType: String) = Unit
                    override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
                }
                listenerRef = listener

                try {
                    nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        } finally {
            stopDiscovery()
        }
    }

    private suspend fun resolveServiceInfo(
        nsdManager: NsdManager,
        serviceInfo: NsdServiceInfo
    ): ResolvedPeer? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        resolveWithCallback(nsdManager, serviceInfo)
    } else {
        resolveLegacy(nsdManager, serviceInfo)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun resolveWithCallback(
        nsdManager: NsdManager,
        serviceInfo: NsdServiceInfo
    ): ResolvedPeer? {
        var callback: NsdManager.ServiceInfoCallback? = null
        return try {
            suspendCancellableCoroutine { cont ->
                val cb = object : NsdManager.ServiceInfoCallback {
                    override fun onServiceUpdated(updated: NsdServiceInfo) {
                        val addresses = selectAllowedAddresses(updated.hostAddresses)
                        if (updated.port in 1..65535 && addresses.isNotEmpty() && cont.isActive) {
                            cont.resume(ResolvedPeer(addresses, updated.port))
                        }
                    }

                    override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                        if (cont.isActive) cont.resume(null)
                    }

                    override fun onServiceLost() = Unit
                    override fun onServiceInfoCallbackUnregistered() = Unit
                }
                callback = cb
                try {
                    nsdManager.registerServiceInfoCallback(serviceInfo, Executor { it.run() }, cb)
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        } finally {
            callback?.let { runCatching { nsdManager.unregisterServiceInfoCallback(it) } }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun resolveLegacy(
        nsdManager: NsdManager,
        serviceInfo: NsdServiceInfo
    ): ResolvedPeer? = legacyResolveMutex.withLock {
        // NsdManager.resolveService rejects overlapping calls on API < 34 with FAILURE_ALREADY_ACTIVE.
        suspendCancellableCoroutine { cont ->
            val listener = object : NsdManager.ResolveListener {
                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    val addresses = selectAllowedAddresses(listOfNotNull(resolved.host))
                    val peer = if (resolved.port in 1..65535 && addresses.isNotEmpty()) {
                        ResolvedPeer(addresses, resolved.port)
                    } else {
                        null
                    }
                    if (cont.isActive) cont.resume(peer)
                }

                override fun onResolveFailed(failed: NsdServiceInfo, errorCode: Int) {
                    if (cont.isActive) cont.resume(null)
                }
            }
            try {
                nsdManager.resolveService(serviceInfo, listener)
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    private fun sendPayload(
        address: InetAddress,
        port: Int,
        payload: ByteArray,
        timeoutMs: Int
    ): PushOutcome {
        if (!isAllowedLocalAddress(address) || port !in 1..65535 || timeoutMs <= 0) return PushOutcome.FAILED
        return try {
            Socket().use { socket ->
                socket.soTimeout = timeoutMs
                socket.connect(InetSocketAddress(address, port), timeoutMs)
                PartnerSyncLog.event(PartnerTransport.WIFI, "Connected, sending ${payload.size} bytes")
                writeFrameAndReadAck(socket.getInputStream(), socket.getOutputStream(), payload)
            }
        } catch (_: IOException) {
            PushOutcome.FAILED
        } catch (_: SecurityException) {
            PushOutcome.FAILED
        }
    }

    private enum class RegState { PENDING, REGISTERED, DONE }

    private class ResolvedPeer(val addresses: List<InetAddress>, val port: Int)

    companion object {
        internal const val SERVICE_TYPE = "_solene._tcp"
        internal const val MAX_PAYLOAD_BYTES = 8 * 1024
        private const val CONNECTION_TIMEOUT_MS = 5_000
        private const val MAX_CONCURRENT_CONNECTIONS = 8
        internal const val ACK_BYTE = 0x06
        internal const val REJECT_BYTE = 0x15

        private val legacyResolveMutex = Mutex()
    }
}

/** Builds the mDNS service name from HMAC-SHA256 of [sharedKey] and the hourly [window]. */
internal fun serviceNameFor(sharedKey: SecretKey, window: Long): String {
    val digest = PartnerCrypto.hmacSha256(sharedKey, "solene-nsd|$window")
    val hex = digest.take(6).joinToString("") { "%02x".format(it) }
    return "solene-$hex"
}

/** True when [port] is this phone's listener and every address is local to this device. */
internal fun isOwnEndpoint(
    port: Int,
    addresses: List<InetAddress>,
    listenPort: Int,
    localHosts: Set<String>,
): Boolean {
    if (listenPort < 0 || port != listenPort || addresses.isEmpty()) return false
    return addresses.all { address ->
        address.isLoopbackAddress || address.hostAddress?.let { it in localHosts } == true
    }
}

private fun localHosts(): Set<String> = runCatching {
    Collections.list(NetworkInterface.getNetworkInterfaces()).flatMap { nif ->
        Collections.list(nif.inetAddresses).mapNotNull { it.hostAddress }
    }.toSet()
}.getOrDefault(emptySet())

/** Restricts Wi-Fi transport sockets to site-local, link-local, or loopback addresses. */
internal fun isAllowedLocalAddress(address: InetAddress): Boolean =
    address.isSiteLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress

/** Filters [addresses] to allowed local addresses and prefers IPv4 first. */
internal fun selectAllowedAddresses(addresses: List<InetAddress>): List<InetAddress> =
    addresses
        .filter(::isAllowedLocalAddress)
        .sortedBy { if (it is Inet4Address) 0 else 1 }

/** Reads a 4-byte length-prefixed frame up to [maxBytes]; returns null if truncated, oversized, or negative. */
internal fun readFrame(
    input: InputStream,
    maxBytes: Int = WifiPartnerTransport.MAX_PAYLOAD_BYTES
): ByteArray? {
    val dataIn = DataInputStream(BufferedInputStream(input))
    val length = try {
        dataIn.readInt()
    } catch (_: EOFException) {
        return null
    }
    if (length < 0 || length > maxBytes) return null
    val payload = ByteArray(length)
    try {
        dataIn.readFully(payload)
    } catch (_: EOFException) {
        return null
    }
    return payload
}

/** Writes the 1-byte delivery acknowledgement. */
internal fun writeAck(output: OutputStream) {
    output.write(WifiPartnerTransport.ACK_BYTE)
    output.flush()
}

/** Writes the 1-byte rejection response when an envelope cannot be accepted. */
internal fun writeReject(output: OutputStream) {
    output.write(WifiPartnerTransport.REJECT_BYTE)
    output.flush()
}

/** Writes a 4-byte length-prefixed [payload] and maps the receiver's 1-byte response to [PushOutcome]. */
internal fun writeFrameAndReadAck(
    input: InputStream,
    output: OutputStream,
    payload: ByteArray
): PushOutcome {
    val dataOut = DataOutputStream(BufferedOutputStream(output))
    dataOut.writeInt(payload.size)
    dataOut.write(payload)
    dataOut.flush()
    return when (input.read()) {
        WifiPartnerTransport.ACK_BYTE -> PushOutcome.SENT
        WifiPartnerTransport.REJECT_BYTE -> PushOutcome.REJECTED
        else -> PushOutcome.FAILED
    }
}
