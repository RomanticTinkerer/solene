package com.solene.app.ui.partner

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.VolunteerActivism
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.solene.app.data.partner.PartnerRole
import com.solene.app.data.partner.ShareField
import com.solene.app.ui.components.SoleneButtonMedium
import com.solene.app.ui.components.SoleneButtonSmall
import com.solene.app.ui.settings.SettingsRow
import com.solene.app.ui.settings.SettingsSection
import com.solene.app.ui.settings.SettingsSwitch
import com.solene.app.ui.settings.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** The "Partner mode" switch, shared by Settings and the Partner screen. */
@Composable
fun PartnerModeRow(role: PartnerRole, onChange: (Boolean) -> Unit) {
    SettingsRow(
        icon = Icons.Outlined.VolunteerActivism,
        title = "Partner mode",
        subtitle = "For when you're supporting a partner who tracks with Solene. Hides logging, the calendar and stats.",
        onClick = { onChange(role != PartnerRole.PARTNER) },
        trailing = {
            SettingsSwitch(
                checked = role == PartnerRole.PARTNER,
                onCheckedChange = onChange,
                modifier = Modifier.semantics { contentDescription = "Partner mode" },
            )
        },
    )
}

/** Pairing, what's shared, and adding codes. Both roles use it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun PartnerScreen(
    focusPairing: Boolean = false,
    viewModel: PartnerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    var pairingSectionTop by remember { mutableIntStateOf(-1) }
    var didFocusPairing by rememberSaveable { mutableStateOf(false) }
    var showMyCode by rememberSaveable { mutableStateOf(false) }
    var confirmUnpair by rememberSaveable { mutableStateOf(false) }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let(viewModel::handleCode)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) { decodeQrImage(context, uri) }
            if (text == null) viewModel.message = "Couldn't find a QR code in that picture." else viewModel.handleCode(text)
        }
    }

    // Bluetooth is only ever asked for here, once, after pairing or at Sync now.
    var afterBluetooth by remember { mutableStateOf<(() -> Unit)?>(null) }
    val bluetoothLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.bluetoothAnswered()
        afterBluetooth?.invoke()
        afterBluetooth = null
    }
    var askBluetooth by remember { mutableStateOf<List<String>>(emptyList()) }
    val withBluetooth: (() -> Unit) -> Unit = { then ->
        val missing = viewModel.bluetoothToAsk()
        if (missing.isEmpty()) {
            then()
        } else {
            afterBluetooth = then
            askBluetooth = missing
        }
    }
    LaunchedEffect(settings.paired, settings.bluetoothAsked) {
        if (settings.paired) withBluetooth {}
    }
    if (askBluetooth.isNotEmpty()) {
        val missing = askBluetooth
        val dismiss = {
            askBluetooth = emptyList()
            viewModel.bluetoothAnswered()
            afterBluetooth?.invoke()
            afterBluetooth = null
        }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text("Use Bluetooth too?") },
            text = {
                Text(
                    "Bluetooth lets Solene reach ${settings.partnerLabel}'s phone when you're close by " +
                        "but not on the same Wi-Fi. It's only used for this, while Solene is open.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askBluetooth = emptyList()
                    bluetoothLauncher.launch(missing.toTypedArray())
                }) { Text("Allow") }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text("Not now") } },
        )
    }

    var notificationsAllowed by remember { mutableStateOf(arePartnerNotificationsAllowed(context)) }
    var notificationDenied by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        notificationsAllowed = arePartnerNotificationsAllowed(context)
        onPauseOrDispose { }
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsAllowed = arePartnerNotificationsAllowed(context)
        notificationDenied = !granted
        if (granted) viewModel.setHeadsUp(true)
    }
    val turnOnHeadsUp = {
        val needsAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsAsk) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else viewModel.setHeadsUp(true)
    }

    LaunchedEffect(PartnerInbox.pending) {
        PartnerInbox.pending?.let {
            viewModel.handleCode(it)
            PartnerInbox.pending = null
        }
    }

    viewModel.message?.let { text ->
        AlertDialog(
            onDismissRequest = { viewModel.message = null },
            confirmButton = { TextButton(onClick = { viewModel.message = null }) { Text("OK") } },
            text = { Text(text) },
        )
    }
    if (confirmUnpair) {
        AlertDialog(
            onDismissRequest = { confirmUnpair = false },
            title = { Text("Unpair from ${settings.partnerLabel}?") },
            text = {
                Text(
                    "This deletes their key from this phone, so no more updates can be made or read. " +
                        "Anything already shared stays on their phone until it's replaced or removed.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmUnpair = false
                    viewModel.unpair()
                }) { Text("Unpair") }
            },
            dismissButton = { TextButton(onClick = { confirmUnpair = false }) { Text("Cancel") } },
        )
    }
    if (showMyCode) state.myCode?.let { code ->
        CodeDialog(
            code = code,
            title = "Your pairing code",
            note = "Your partner scans this in Solene, or you send it as text. It holds your name and a public key, nothing about your cycle.",
            onDismiss = { showMyCode = false },
        )
    }
    viewModel.shareCode?.let { code ->
        CodeDialog(
            code = code,
            title = "Update for ${settings.partnerLabel}",
            note = "It's encrypted, so only ${settings.partnerLabel}'s phone can read it, even if someone else sees or copies it.",
            onDismiss = { viewModel.shareCode = null },
        )
    }

    if (!state.loaded) return

    LaunchedEffect(focusPairing, state.loaded, pairingSectionTop) {
        if (focusPairing && !didFocusPairing && pairingSectionTop >= 0) {
            didFocusPairing = true
            scrollState.scrollTo(pairingSectionTop)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        SettingsSection(title = "Mode", tone = Tone.Cycle) {
            PartnerModeRow(settings.role) { viewModel.setPartnerMode(it) }
        }

        SettingsSection(
            title = "Pairing",
            tone = Tone.Primary,
            modifier = Modifier.onGloballyPositioned { pairingSectionTop = it.positionInParent().y.roundToInt() },
        ) {
            var name by rememberSaveable { mutableStateOf(settings.myName) }
            SettingsRow(
                icon = Icons.Outlined.Badge,
                title = "Your name",
                subtitle = "Your partner sees this when they add your code",
                badgeShape = MaterialShapes.Cookie9Sided,
                below = {
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it.take(40)
                            viewModel.setMyName(name)
                        },
                        singleLine = true,
                        placeholder = { Text("Name or nickname") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.QrCode2,
                title = "Your pairing code",
                subtitle = "Pairing works both ways: each phone adds the other's code once",
                below = {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoleneButtonMedium(onClick = { showMyCode = true }) { Text("Show code") }
                        SoleneButtonSmall(onClick = { state.myCode?.let { shareText(context, it) } }) { Text("Send as text") }
                    }
                },
            )
            if (settings.paired) {
                SettingsRow(
                    icon = Icons.Outlined.VerifiedUser,
                    title = "Paired with ${settings.partnerLabel}",
                    subtitle = "Safety number ${state.safetyNumber}. Both phones should show the same number. " +
                        "If they don't, unpair and add each other's codes again.",
                    badgeShape = MaterialShapes.Clover4Leaf,
                )
                SettingsRow(
                    icon = Icons.Outlined.LinkOff,
                    title = if (settings.role == PartnerRole.TRACKER) "Stop sharing" else "Unpair",
                    subtitle = "Deletes ${settings.partnerLabel}'s key from this phone",
                    tone = Tone.Error,
                    titleColor = MaterialTheme.colorScheme.error,
                    onClick = { confirmUnpair = true },
                )
            }
        }

        if (settings.paired) {
            SettingsSection(title = "Sync", tone = Tone.Secondary) {
                SettingsRow(
                    icon = Icons.Outlined.BatteryChargingFull,
                    title = "Catch up overnight while charging",
                    subtitle = "Uses home Wi-Fi only while charging",
                    badgeShape = MaterialShapes.Cookie6Sided,
                    onClick = { viewModel.setOvernight(!settings.overnight) },
                    trailing = {
                        SettingsSwitch(
                            checked = settings.overnight,
                            onCheckedChange = viewModel::setOvernight,
                            modifier = Modifier.semantics { contentDescription = "Catch up overnight while charging" },
                        )
                    },
                )
            }
        }

        if (settings.role == PartnerRole.PARTNER) {
            SettingsSection(title = "Reminders", tone = Tone.Tertiary) {
                val onHeadsUp: (Boolean) -> Unit = { if (it) turnOnHeadsUp() else viewModel.setHeadsUp(false) }
                SettingsRow(
                    icon = Icons.Outlined.NotificationsActive,
                    title = "Heads-up 3 days before their period",
                    subtitle = "Uses the latest update from ${settings.partnerLabel}, so it's only as good as that estimate",
                    badgeShape = MaterialShapes.Cookie6Sided,
                    onClick = { onHeadsUp(!state.headsUp) },
                    trailing = {
                        SettingsSwitch(
                            checked = state.headsUp,
                            onCheckedChange = onHeadsUp,
                            modifier = Modifier.semantics { contentDescription = "Heads-up 3 days before their period" },
                        )
                    },
                )
                SettingsRow(
                    icon = Icons.Outlined.NotificationsOff,
                    title = "Keep this alert discreet",
                    subtitle = "Shows generic text even after you unlock your phone",
                    enabled = state.headsUp,
                    onClick = { viewModel.setHeadsUpDiscreet(!state.headsUpDiscreet) },
                    trailing = {
                        SettingsSwitch(
                            checked = state.headsUpDiscreet,
                            onCheckedChange = viewModel::setHeadsUpDiscreet,
                            enabled = state.headsUp,
                            modifier = Modifier.semantics { contentDescription = "Keep this alert discreet" },
                        )
                    },
                )
                if (!notificationsAllowed && (state.headsUp || notificationDenied)) {
                    val openSettings = {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                        )
                    }
                    SettingsRow(
                        icon = Icons.Outlined.NotificationsOff,
                        title = "Notifications are off for Solene",
                        subtitle = "Reminders can't appear until you allow them in system settings.",
                        tone = Tone.Error,
                        titleColor = MaterialTheme.colorScheme.error,
                        onClick = openSettings,
                        trailing = { TextButton(onClick = openSettings) { Text("Allow") } },
                    )
                }
            }
        }

        SettingsSection(title = "Add a code", tone = Tone.Secondary) {
            SettingsRow(
                icon = Icons.Outlined.QrCodeScanner,
                title = if (settings.paired && settings.role == PartnerRole.PARTNER) "Add an update" else "Add your partner's code",
                subtitle = "Scan it, paste it from a message, or pick a screenshot of it",
                badgeShape = MaterialShapes.Sunny,
                below = {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoleneButtonMedium(onClick = {
                            scanner.launch(
                                ScanOptions()
                                    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                    .setPrompt("Point the camera at the Solene code")
                                    .setBeepEnabled(false)
                                    .setOrientationLocked(false),
                            )
                        }) { Text("Scan") }
                        SoleneButtonSmall(onClick = {
                            val text = clipboard.getText()?.text
                            if (text.isNullOrBlank()) viewModel.message = "Nothing to paste. Copy the code from your messages first."
                            else viewModel.handleCode(text)
                        }) { Text("Paste") }
                        SoleneButtonSmall(onClick = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }) { Text("From a picture") }
                    }
                },
            )
        }

        if (settings.role == PartnerRole.TRACKER && settings.paired) {
            SettingsSection(title = "What ${settings.partnerLabel} sees", tone = Tone.Tertiary) {
                SettingsRow(
                    icon = Icons.Outlined.Tune,
                    title = "Cycle day, plus what you pick here",
                    subtitle = "Your notes are never shared",
                    badgeShape = MaterialShapes.Pentagon,
                )
                ShareField.entries.forEach { field ->
                    SettingsRow(
                        icon = Icons.Outlined.Share,
                        title = field.label,
                        onClick = { viewModel.setShared(field, field !in settings.shared) },
                        trailing = {
                            SettingsSwitch(
                                checked = field in settings.shared,
                                onCheckedChange = { viewModel.setShared(field, it) },
                                modifier = Modifier.semantics { contentDescription = field.label },
                            )
                        },
                    )
                }
                SettingsRow(
                    icon = Icons.AutoMirrored.Outlined.Send,
                    title = "Share update",
                    subtitle = when {
                        state.canShare -> "Shows an encrypted code for ${settings.partnerLabel} to scan, or to send as text"
                        state.isPregnant -> "Turn on Pregnancy week above to share an update during pregnancy"
                        else -> "Log a period first, so there's a cycle day to share"
                    },
                    badgeShape = MaterialShapes.Burst,
                    below = {
                        SoleneButtonMedium(
                            onClick = { viewModel.shareUpdate() },
                            enabled = state.canShare,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Share update") }
                    },
                )
                SettingsRow(
                    icon = Icons.Outlined.Sync,
                    title = "Sync now",
                    subtitle = "Sends it straight to ${settings.partnerLabel}'s phone over Wi-Fi or Bluetooth. " +
                        "Solene needs to be open on their phone.",
                    badgeShape = MaterialShapes.Cookie9Sided,
                    below = {
                        SoleneButtonMedium(
                            onClick = { withBluetooth { viewModel.syncNow() } },
                            enabled = state.canShare && !viewModel.syncing,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (viewModel.syncing) "Sending…" else "Sync now") }
                    },
                )
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

private fun arePartnerNotificationsAllowed(context: Context): Boolean =
    (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED) &&
        NotificationManagerCompat.from(context).areNotificationsEnabled()
