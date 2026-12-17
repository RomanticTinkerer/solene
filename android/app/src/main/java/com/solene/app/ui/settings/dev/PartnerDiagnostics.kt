package com.solene.app.ui.settings.dev

import android.bluetooth.BluetoothManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SettingsEthernet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.data.partner.PartnerCrypto
import com.solene.app.data.partner.PartnerRole
import com.solene.app.data.partner.PartnerSettings
import com.solene.app.data.partner.PartnerStore
import com.solene.app.data.partner.PartnerSync
import com.solene.app.data.partner.PartnerSyncLog
import com.solene.app.data.partner.PartnerTransport
import com.solene.app.data.partner.SyncResult
import com.solene.app.data.partner.TransportState
import com.solene.app.ui.components.SoleneButtonMedium
import com.solene.app.ui.settings.SettingsRow
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Base64

@EntryPoint
@InstallIn(SingletonComponent::class)
interface PartnerDiagnosticsEntryPoint {
    fun partnerStore(): PartnerStore
    fun partnerSync(): PartnerSync
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())

/** Developer tool: shows why partner sync works or doesn't, and tests each transport on its own. Read-only. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PartnerDiagnosticsRow() {
    var showSheet by rememberSaveable { mutableStateOf(false) }
    SettingsRow(
        icon = Icons.Outlined.SettingsEthernet,
        title = "Partner sync diagnostics",
        subtitle = "See what Wi-Fi and Bluetooth sync did lately",
        badgeShape = MaterialShapes.Clover4Leaf,
        onClick = { showSheet = true },
    )
    if (showSheet) PartnerDiagnosticsSheet(onDismiss = { showSheet = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PartnerDiagnosticsSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val entryPoint = remember {
        EntryPointAccessors.fromApplication(context.applicationContext, PartnerDiagnosticsEntryPoint::class.java)
    }
    val store = entryPoint.partnerStore()
    val sync = entryPoint.partnerSync()
    val scope = rememberCoroutineScope()
    val settings by store.settings.collectAsStateWithLifecycle(initialValue = PartnerSettings())
    val transports by PartnerSyncLog.transports.collectAsStateWithLifecycle()
    val events by PartnerSyncLog.events.collectAsStateWithLifecycle()
    // Only read once paired, so opening this panel never makes a key pair.
    val myId by produceState<String?>(null, settings.paired) {
        value = if (settings.paired) runCatching { PartnerCrypto.deviceId(store.myPublicKey()) }.getOrNull() else null
    }
    val safetyNumber by produceState<String?>(null, settings.peerPublicKey) {
        value = runCatching { store.safetyNumber() }.getOrNull()
    }
    val peerId = settings.peerPublicKey?.let { runCatching { PartnerCrypto.deviceId(Base64.getDecoder().decode(it)) }.getOrNull() }
    var radios by remember { mutableStateOf(Radios()) }
    LaunchedEffect(Unit) {
        while (true) {
            radios = readRadios(context)
            delay(2_000)
        }
    }
    var pushing by remember { mutableStateOf(false) }
    val toast: (String) -> Unit = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    val tracker = settings.role == PartnerRole.TRACKER

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Partner sync diagnostics", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Kept in memory only and cleared when Solene closes. It never shows what was sent.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Heading("This phone")
            Card {
                Line("Role", if (tracker) "Tracker (pushes updates)" else "Partner (listens for updates)")
                Line("Paired", if (settings.paired) "Yes, with ${settings.partnerLabel}" else "Not yet")
                CopyLine("My device ID", myId ?: "Made when you pair", myId, toast)
                CopyLine("Partner's device ID", peerId ?: "None", peerId, toast)
                Line("Safety number", safetyNumber ?: "None")
            }

            PartnerTransport.entries.forEach { transport ->
                Heading(transport.label)
                TransportCard(
                    transport = transport,
                    state = transports.getValue(transport),
                    available = when (transport) {
                        PartnerTransport.WIFI -> if (radios.wifiConnected) "Yes, on Wi-Fi" else "No, not on Wi-Fi"
                        PartnerTransport.BLUETOOTH -> when {
                            !radios.bluetoothOn -> "No, Bluetooth is off"
                            !radios.bleAdvertising -> "Bluetooth is on, but this phone can't advertise over BLE"
                            else -> "Yes, Bluetooth on and BLE advertising supported"
                        }
                    },
                    missing = when (transport) {
                        PartnerTransport.WIFI -> emptyList()
                        PartnerTransport.BLUETOOTH -> sync.missingBluetoothPermissions(settings.role)
                    },
                )
            }

            Heading("Test")
            if (!settings.paired) {
                Hint("Pair first. Sync only runs between paired phones.")
            } else if (tracker) {
                PartnerTransport.entries.forEach { transport ->
                    SoleneButtonMedium(
                        onClick = {
                            pushing = true
                            scope.launch {
                                toast(pushResultText(sync.push(only = transport)))
                                pushing = false
                            }
                        },
                        enabled = !pushing,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Push now on ${transport.label} only") }
                }
            } else {
                SoleneButtonMedium(
                    onClick = {
                        sync.onPermissionsChanged()
                        toast("Listeners restarted")
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Listen now") }
                Hint("Listening only runs while Solene is open on screen.")
            }

            Heading("Last ${events.size} events")
            if (events.isEmpty()) Hint("Nothing yet. Events show up here as sync runs.")
            Card {
                events.asReversed().forEach { event ->
                    Text(
                        "${TIME.format(Instant.ofEpochMilli(event.atMillis))}  ${event.transport?.label ?: "Sync"}  ${event.text}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

@Composable
private fun TransportCard(transport: PartnerTransport, state: TransportState, available: String, missing: List<String>) {
    Card {
        Line("Available", available)
        Line("Missing permissions", missing.joinToString { it.substringAfterLast('.') }.ifEmpty { "None" })
        Line("Listening now", if (state.listening) "Yes" else "No")
        Line(
            "Last result",
            state.last?.let { "${if (it.ok) "OK" else "Failed"}: ${it.text}, ${TIME.format(Instant.ofEpochMilli(it.atMillis))}, ${it.durationMs} ms" }
                ?: "Nothing on ${transport.label} yet",
        )
    }
}

private data class Radios(val wifiConnected: Boolean = false, val bluetoothOn: Boolean = false, val bleAdvertising: Boolean = false)

private fun readRadios(context: Context): Radios {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val wifi = runCatching {
        cm?.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }.getOrDefault(false)
    val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    val on = runCatching { adapter?.isEnabled == true }.getOrDefault(false)
    val advertise = runCatching { adapter?.bluetoothLeAdvertiser != null }.getOrDefault(false)
    return Radios(wifi, on, advertise)
}

private fun pushResultText(result: SyncResult): String = when (result) {
    SyncResult.WIFI -> "Sent over Wi-Fi"
    SyncResult.BLUETOOTH -> "Sent over Bluetooth"
    SyncResult.REJECTED -> "Partner rejected the update. Check the log below."
    SyncResult.UNREACHABLE -> "Couldn't reach your partner. Check the log below."
    SyncResult.NOTHING_TO_SEND -> "Nothing to send yet"
    SyncResult.NOT_PAIRED -> "Not paired"
    SyncResult.PREVIEW -> "Not sent: pregnancy preview is on"
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun Line(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.4f))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.6f))
    }
}

/** Shows [full] shortened and copies all of it on tap. */
@Composable
private fun CopyLine(label: String, fallback: String, full: String?, toast: (String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    if (full == null) return Line(label, fallback)
    Line(
        label,
        full.take(12).chunked(4).joinToString(" ") + "…  (tap to copy)",
        Modifier.clickable {
            clipboard.setText(AnnotatedString(full))
            toast("$label copied")
        },
    )
}
