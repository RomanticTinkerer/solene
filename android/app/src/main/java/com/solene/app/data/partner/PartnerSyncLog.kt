package com.solene.app.data.partner

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class PartnerTransport(val label: String) { WIFI("Wi-Fi"), BLUETOOTH("Bluetooth") }

enum class PushOutcome { SENT, REJECTED, FAILED }

/** [transport] is null for events from the sync loop itself. */
data class SyncEvent(val atMillis: Long, val transport: PartnerTransport?, val text: String)

data class TransportResult(val atMillis: Long, val ok: Boolean, val text: String, val durationMs: Long)

data class TransportState(val listening: Boolean = false, val last: TransportResult? = null)

/**
 * What partner sync did lately, for the developer diagnostics panel. Memory only, so it's
 * gone when the app process ends. Never pass payload contents or keys in here, only sizes and reasons.
 */
object PartnerSyncLog {
    private const val MAX_EVENTS = 30

    private val _events = MutableStateFlow(emptyList<SyncEvent>())
    val events: StateFlow<List<SyncEvent>> = _events.asStateFlow()

    private val _transports = MutableStateFlow(PartnerTransport.entries.associateWith { TransportState() })
    val transports: StateFlow<Map<PartnerTransport, TransportState>> = _transports.asStateFlow()

    fun event(transport: PartnerTransport?, text: String) {
        _events.update { (it + SyncEvent(System.currentTimeMillis(), transport, text)).takeLast(MAX_EVENTS) }
    }

    fun listening(transport: PartnerTransport, on: Boolean) {
        if (_transports.value.getValue(transport).listening == on) return
        _transports.update { it + (transport to it.getValue(transport).copy(listening = on)) }
        event(transport, if (on) "Started listening" else "Stopped listening")
    }

    /** Records a finished push or receive that began at [startNanos] (from [System.nanoTime]). */
    fun result(transport: PartnerTransport, ok: Boolean, text: String, startNanos: Long) {
        val result = TransportResult(System.currentTimeMillis(), ok, text, (System.nanoTime() - startNanos) / 1_000_000)
        _transports.update { it + (transport to it.getValue(transport).copy(last = result)) }
        event(transport, "$text (${result.durationMs} ms)")
    }

    /** Wraps one transport push so its outcome and duration land in the log. */
    suspend fun push(transport: PartnerTransport, bytes: Int, send: suspend () -> PushOutcome): PushOutcome {
        val start = System.nanoTime()
        event(transport, "Pushing $bytes bytes")
        return send().also { outcome ->
            when (outcome) {
                PushOutcome.SENT -> result(transport, true, "Sent $bytes bytes, got ack", start)
                PushOutcome.REJECTED -> result(transport, false, "Rejected by partner ($bytes bytes)", start)
                PushOutcome.FAILED -> result(transport, false, "Push failed", start)
            }
        }
    }

    fun opened(opened: Opened) =
        event(null, if (opened is Opened.Error) "Rejected update: ${opened.name}" else "Accepted update")

    fun clear() {
        _events.value = emptyList()
        _transports.value = PartnerTransport.entries.associateWith { TransportState() }
    }
}
