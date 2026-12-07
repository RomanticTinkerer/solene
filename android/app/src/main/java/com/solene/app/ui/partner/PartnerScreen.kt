package com.solene.app.ui.partner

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
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Share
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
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
fun PartnerScreen(viewModel: PartnerViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var showMyCode by remember { mutableStateOf(false) }
    var confirmUnpair by remember { mutableStateOf(false) }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let(viewModel::handleCode)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) { decodeQrImage(context, uri) }
            if (text == null) viewModel.message = "Couldn't find a QR code in that picture." else viewModel.handleCode(text)
        }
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        SettingsSection(title = "Mode", tone = Tone.Cycle) {
            PartnerModeRow(settings.role) { viewModel.setPartnerMode(it) }
        }

        SettingsSection(title = "Pairing", tone = Tone.Primary) {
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

        SettingsSection(title = "Add a code", tone = Tone.Secondary) {
            SettingsRow(
                icon = Icons.Outlined.QrCodeScanner,
                title = if (settings.paired) "Add an update" else "Add your partner's code",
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
                    subtitle = if (state.canShare) {
                        "Shows an encrypted code for ${settings.partnerLabel} to scan, or to send as text"
                    } else {
                        "Log a period first, so there's a cycle day to share"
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
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}
