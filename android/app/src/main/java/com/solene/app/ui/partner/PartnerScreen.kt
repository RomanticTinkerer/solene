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
import androidx.compose.material.icons.outlined.CalendarMonth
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.solene.app.R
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

/** Whose phone this is, shared by Settings and the Partner screen. */
@Composable
fun PartnerModeRow(role: PartnerRole, onChange: (Boolean) -> Unit) {
    @Composable
    fun Choice(value: PartnerRole, icon: ImageVector, title: Int, subtitle: Int) = SettingsRow(
        icon = icon,
        title = stringResource(title),
        subtitle = stringResource(subtitle),
        modifier = Modifier.semantics {
            this.role = Role.RadioButton
            selected = value == role
        },
        onClick = { if (value != role) onChange(value == PartnerRole.PARTNER) },
        trailing = { RadioButton(selected = value == role, onClick = null) },
    )
    Choice(PartnerRole.TRACKER, Icons.Outlined.CalendarMonth, R.string.partner_role_tracker, R.string.partner_role_tracker_sub)
    Choice(PartnerRole.PARTNER, Icons.Outlined.VolunteerActivism, R.string.partner_role_partner, R.string.partner_role_partner_sub)
}

/** Where the Partner page opens: the top, the pairing part, or "Add a code". */
enum class PartnerFocus { NONE, PAIRING, CODE }

/** Pairing, what's shared, and adding codes. Both roles use it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun PartnerScreen(
    focus: PartnerFocus = PartnerFocus.NONE,
    viewModel: PartnerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scrollState = rememberScrollState()
    var pairingSectionTop by remember { mutableIntStateOf(-1) }
    var codeSectionTop by remember { mutableIntStateOf(-1) }
    var didFocus by rememberSaveable { mutableStateOf(false) }
    var showMyCode by rememberSaveable { mutableStateOf(false) }
    var confirmUnpair by rememberSaveable { mutableStateOf(false) }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let(viewModel::handleCode)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        // Not the screen's own scope: that one ends when the app lock comes up after a long pick.
        if (uri != null) viewModel.viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { decodeQrImage(context, uri) }
            if (text == null) viewModel.message = context.getString(R.string.partner_qr_missing) else viewModel.handleCode(text)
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
            title = { Text(stringResource(R.string.partner_bluetooth_title)) },
            text = {
                Text(stringResource(R.string.partner_bluetooth_body, settings.partnerLabel))
            },
            confirmButton = {
                TextButton(onClick = {
                    askBluetooth = emptyList()
                    bluetoothLauncher.launch(missing.toTypedArray())
                }) { Text(stringResource(R.string.partner_allow)) }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.partner_not_now)) } },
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
            confirmButton = { TextButton(onClick = { viewModel.message = null }) { Text(stringResource(R.string.partner_ok)) } },
            text = { Text(text) },
        )
    }
    if (confirmUnpair) {
        AlertDialog(
            onDismissRequest = { confirmUnpair = false },
            title = { Text(stringResource(R.string.partner_unpair_title, settings.partnerLabel)) },
            text = { Text(stringResource(R.string.partner_unpair_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmUnpair = false
                    viewModel.unpair()
                }) { Text(stringResource(R.string.partner_unpair)) }
            },
            dismissButton = { TextButton(onClick = { confirmUnpair = false }) { Text(stringResource(R.string.partner_cancel)) } },
        )
    }
    if (showMyCode) state.myCode?.let { code ->
        CodeDialog(
            code = code,
            title = stringResource(R.string.partner_your_code),
            note = stringResource(R.string.partner_your_code_note),
            onDismiss = { showMyCode = false },
        )
    }
    viewModel.shareCode?.let { code ->
        CodeDialog(
            code = code,
            title = stringResource(R.string.partner_update_for, settings.partnerLabel),
            note = stringResource(R.string.partner_update_note, settings.partnerLabel),
            onDismiss = { viewModel.shareCode = null },
        )
    }

    if (!state.loaded) return

    val focusTop = when (focus) {
        PartnerFocus.NONE -> -1
        PartnerFocus.PAIRING -> pairingSectionTop
        PartnerFocus.CODE -> codeSectionTop
    }
    LaunchedEffect(focusTop) {
        if (!didFocus && focusTop >= 0) {
            didFocus = true
            scrollState.scrollTo(focusTop)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        SettingsSection(title = stringResource(R.string.partner_which_phone), tone = Tone.Cycle) {
            PartnerModeRow(settings.role) { viewModel.setPartnerMode(it) }
        }

        SettingsSection(
            title = stringResource(R.string.partner_pairing),
            tone = Tone.Primary,
            modifier = Modifier.onGloballyPositioned { pairingSectionTop = it.positionInParent().y.roundToInt() },
        ) {
            var name by rememberSaveable { mutableStateOf(settings.myName) }
            SettingsRow(
                icon = Icons.Outlined.Badge,
                title = stringResource(R.string.partner_your_name),
                subtitle = stringResource(R.string.partner_your_name_sub),
                badgeShape = MaterialShapes.Cookie9Sided,
                below = {
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it.take(40)
                            viewModel.setMyName(name)
                        },
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.partner_name_placeholder)) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
            )
            SettingsRow(
                icon = Icons.Outlined.QrCode2,
                title = stringResource(R.string.partner_your_code),
                subtitle = stringResource(R.string.partner_pairing_sub),
                below = {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoleneButtonMedium(onClick = { showMyCode = true }) { Text(stringResource(R.string.partner_show_code)) }
                        SoleneButtonSmall(onClick = { state.myCode?.let { copyText(context, clipboard, it) } }) { Text(stringResource(R.string.partner_copy)) }
                        SoleneButtonSmall(onClick = { state.myCode?.let { shareText(context, it) } }) { Text(stringResource(R.string.partner_send_as_text)) }
                    }
                },
            )
            if (settings.paired) {
                SettingsRow(
                    icon = Icons.Outlined.VerifiedUser,
                    title = stringResource(R.string.partner_paired_with_title, settings.partnerLabel),
                    subtitle = stringResource(R.string.partner_safety_number, state.safetyNumber.orEmpty()),
                    badgeShape = MaterialShapes.Clover4Leaf,
                )
                SettingsRow(
                    icon = Icons.Outlined.LinkOff,
                    title = if (settings.role == PartnerRole.TRACKER) {
                        stringResource(R.string.partner_stop_sharing)
                    } else {
                        stringResource(R.string.partner_unpair)
                    },
                    subtitle = stringResource(R.string.partner_deletes_key, settings.partnerLabel),
                    tone = Tone.Error,
                    titleColor = MaterialTheme.colorScheme.error,
                    onClick = { confirmUnpair = true },
                )
            }
        }

        if (settings.paired) {
            SettingsSection(title = stringResource(R.string.partner_sync), tone = Tone.Secondary) {
                val overnight = stringResource(R.string.partner_overnight)
                SettingsRow(
                    icon = Icons.Outlined.BatteryChargingFull,
                    title = overnight,
                    subtitle = stringResource(R.string.partner_overnight_sub),
                    badgeShape = MaterialShapes.Cookie6Sided,
                    onClick = { viewModel.setOvernight(!settings.overnight) },
                    trailing = {
                        SettingsSwitch(
                            checked = settings.overnight,
                            onCheckedChange = viewModel::setOvernight,
                            modifier = Modifier.semantics { contentDescription = overnight },
                        )
                    },
                )
            }
        }

        if (settings.role == PartnerRole.PARTNER) {
            SettingsSection(title = stringResource(R.string.partner_reminders), tone = Tone.Tertiary) {
                val onHeadsUp: (Boolean) -> Unit = { if (it) turnOnHeadsUp() else viewModel.setHeadsUp(false) }
                val headsUp = stringResource(R.string.partner_heads_up)
                val discreet = stringResource(R.string.partner_discreet)
                SettingsRow(
                    icon = Icons.Outlined.NotificationsActive,
                    title = headsUp,
                    subtitle = stringResource(R.string.partner_heads_up_sub, settings.partnerLabel),
                    badgeShape = MaterialShapes.Cookie6Sided,
                    onClick = { onHeadsUp(!state.headsUp) },
                    trailing = {
                        SettingsSwitch(
                            checked = state.headsUp,
                            onCheckedChange = onHeadsUp,
                            modifier = Modifier.semantics { contentDescription = headsUp },
                        )
                    },
                )
                SettingsRow(
                    icon = Icons.Outlined.NotificationsOff,
                    title = discreet,
                    subtitle = stringResource(R.string.partner_discreet_sub),
                    enabled = state.headsUp,
                    onClick = { viewModel.setHeadsUpDiscreet(!state.headsUpDiscreet) },
                    trailing = {
                        SettingsSwitch(
                            checked = state.headsUpDiscreet,
                            onCheckedChange = viewModel::setHeadsUpDiscreet,
                            enabled = state.headsUp,
                            modifier = Modifier.semantics { contentDescription = discreet },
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
                        title = stringResource(R.string.partner_notifications_off),
                        subtitle = stringResource(R.string.partner_notifications_off_sub),
                        tone = Tone.Error,
                        titleColor = MaterialTheme.colorScheme.error,
                        onClick = openSettings,
                        trailing = { TextButton(onClick = openSettings) { Text(stringResource(R.string.partner_allow)) } },
                    )
                }
            }
        }

        SettingsSection(
            title = stringResource(R.string.partner_add_code),
            tone = Tone.Secondary,
            modifier = Modifier.onGloballyPositioned { codeSectionTop = it.positionInParent().y.roundToInt() },
        ) {
            SettingsRow(
                icon = Icons.Outlined.QrCodeScanner,
                title = if (settings.paired && settings.role == PartnerRole.PARTNER) {
                    stringResource(R.string.partner_add_update)
                } else {
                    stringResource(R.string.partner_add_partner_code)
                },
                subtitle = stringResource(R.string.partner_add_code_sub),
                badgeShape = MaterialShapes.Sunny,
                below = {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoleneButtonMedium(onClick = {
                            scanner.launch(
                                ScanOptions()
                                    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                    .setPrompt(context.getString(R.string.partner_scan_prompt))
                                    .setBeepEnabled(false)
                                    .setOrientationLocked(false),
                            )
                        }) { Text(stringResource(R.string.partner_scan)) }
                        SoleneButtonSmall(onClick = {
                            val text = clipboard.getText()?.text
                            if (text.isNullOrBlank()) viewModel.message = context.getString(R.string.partner_nothing_to_paste)
                            else viewModel.handleCode(text)
                        }) { Text(stringResource(R.string.partner_paste)) }
                        SoleneButtonSmall(onClick = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }) { Text(stringResource(R.string.partner_from_picture)) }
                    }
                },
            )
        }

        if (settings.role == PartnerRole.TRACKER && settings.paired) {
            SettingsSection(title = stringResource(R.string.partner_what_they_see, settings.partnerLabel), tone = Tone.Tertiary) {
                SettingsRow(
                    icon = Icons.Outlined.Tune,
                    title = stringResource(R.string.partner_cycle_day_plus),
                    subtitle = stringResource(R.string.partner_notes_never_shared),
                    badgeShape = MaterialShapes.Pentagon,
                )
                ShareField.entries.forEach { field ->
                    val label = stringResource(field.label)
                    SettingsRow(
                        icon = Icons.Outlined.Share,
                        title = label,
                        subtitle = if (field == ShareField.PHASE) stringResource(R.string.partner_field_phase_sub) else null,
                        onClick = { viewModel.setShared(field, field !in settings.shared) },
                        trailing = {
                            SettingsSwitch(
                                checked = field in settings.shared,
                                onCheckedChange = { viewModel.setShared(field, it) },
                                modifier = Modifier.semantics { contentDescription = label },
                            )
                        },
                    )
                }
                SettingsRow(
                    icon = Icons.AutoMirrored.Outlined.Send,
                    title = stringResource(R.string.partner_share_update),
                    subtitle = if (state.nothingToShow) {
                        val why = when {
                            state.isPregnant -> R.string.partner_share_need_week
                            state.awaitingPeriod -> R.string.partner_share_period_back
                            else -> R.string.partner_share_need_period
                        }
                        stringResource(R.string.partner_share_clears, settings.partnerLabel, stringResource(why))
                    } else {
                        stringResource(R.string.partner_share_update_ready, settings.partnerLabel)
                    },
                    badgeShape = MaterialShapes.Burst,
                    below = {
                        SoleneButtonMedium(
                            onClick = { viewModel.shareUpdate() },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.partner_share_update)) }
                    },
                )
                SettingsRow(
                    icon = Icons.Outlined.Sync,
                    title = stringResource(R.string.partner_sync_now),
                    subtitle = stringResource(
                        if (state.nothingToShow) R.string.partner_sync_now_clears else R.string.partner_sync_now_sub,
                        settings.partnerLabel,
                    ),
                    badgeShape = MaterialShapes.Cookie9Sided,
                    below = {
                        SoleneButtonMedium(
                            onClick = { withBluetooth { viewModel.syncNow() } },
                            enabled = !viewModel.syncing,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (viewModel.syncing) {
                                    stringResource(R.string.partner_sending)
                                } else {
                                    stringResource(R.string.partner_sync_now)
                                },
                            )
                        }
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
