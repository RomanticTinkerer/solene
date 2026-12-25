package com.solene.app.ui.settings.dev

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HistoryToggleOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.solene.app.data.applock.AppLockSession
import com.solene.app.data.datastore.PreferenceKeys
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.datastore.soleneDataStore
import com.solene.app.data.healthconnect.HealthConnectAvailability
import com.solene.app.data.healthconnect.HealthConnectRepository
import com.solene.app.data.healthconnect.MenstruationImportPreview
import com.solene.app.data.healthconnect.formatMenstruationImportSummary
import com.solene.app.data.healthconnect.planMenstruationImport
import com.solene.app.data.partner.PartnerRole
import com.solene.app.domain.repository.CycleRepository
import com.solene.app.notifications.ReminderScheduler
import com.solene.app.ui.components.SoleneButtonMedium
import com.solene.app.ui.components.SoleneButtonSmall
import com.solene.app.ui.settings.SettingsRow
import com.solene.app.widget.CycleWidgetProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject

internal val BLUETOOTH_ASKED_KEY = booleanPreferencesKey("partner_bluetooth_asked")
internal val APP_LOCK_PIN_HASH_KEY = stringPreferencesKey("app_lock_pin_hash")
internal val APP_LOCK_FAILURES_KEY = intPreferencesKey("app_lock_failures")
internal val APP_LOCK_BLOCKED_UNTIL_KEY = longPreferencesKey("app_lock_blocked_until")
internal val PARTNER_ROLE_KEY = stringPreferencesKey("partner_role")
internal val LAST_HC_IMPORT_EPOCH_MS_KEY = longPreferencesKey("hc_last_import_epoch_ms")

private val flagJson = Json { ignoreUnknownKeys = true }
private val flagDateFormatter: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

internal enum class ResettableFlag(val title: String) {
    BLUETOOTH_ASKED("Partner Bluetooth prompt"),
    WELLBEING_DISMISSED("Evening check-in card"),
    PERIOD_REMINDER_SENT("Period reminder sent"),
    FERTILE_REMINDER_SENT("Fertile days reminder sent"),
    PILL_TAKEN_TODAY("Today's pill marked taken"),
    ENDED_PREGNANCY_HIDDEN("Ended pregnancy cards"),
    APP_LOCK_ATTEMPTS("App lock wrong-PIN counter"),
}

internal data class AppStateFlagStatus(
    val flag: ResettableFlag,
    val valueText: String,
    val isSet: Boolean,
)

/** Reads the current status of every one-time or dismissed flag in [prefs]. */
internal fun readAppStateFlags(
    prefs: Preferences,
    today: LocalDate,
    nowEpochMs: Long,
    dateFormatter: DateTimeFormatter = flagDateFormatter,
): List<AppStateFlagStatus> {
    val bluetoothAsked = prefs[BLUETOOTH_ASKED_KEY] == true

    val wellbeingRaw = prefs[PreferenceKeys.WELLBEING_DISMISSED_DATE]
    val wellbeingDate = wellbeingRaw?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val wellbeingValue = when {
        wellbeingDate != null -> "Dismissed for ${wellbeingDate.format(dateFormatter)}"
        wellbeingRaw != null -> "Dismissed ($wellbeingRaw)"
        else -> "Not dismissed"
    }

    val periodSentRaw = prefs[PreferenceKeys.PERIOD_REMINDER_SENT_FOR]
    val periodSentDate = periodSentRaw?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val periodSentValue = when {
        periodSentDate != null -> "Sent for cycle from ${periodSentDate.format(dateFormatter)}"
        periodSentRaw != null -> "Sent ($periodSentRaw)"
        else -> "Not sent this cycle"
    }

    val fertileSentRaw = prefs[PreferenceKeys.FERTILE_REMINDER_SENT_FOR]
    val fertileSentDate = fertileSentRaw?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val fertileSentValue = when {
        fertileSentDate != null -> "Sent for cycle from ${fertileSentDate.format(dateFormatter)}"
        fertileSentRaw != null -> "Sent ($fertileSentRaw)"
        else -> "Not sent this cycle"
    }

    val pillTakenToday = today.toString() in prefs[PreferenceKeys.PILL_TAKEN_DATES].orEmpty()
    val pillValue = if (pillTakenToday) {
        "Marked taken (${today.format(dateFormatter)})"
    } else {
        "Not marked today"
    }

    val records = prefs[PreferenceKeys.PREGNANCY_RECORDS]?.let { raw ->
        runCatching { flagJson.decodeFromString<List<PregnancyRecord>>(raw) }.getOrDefault(emptyList())
    }.orEmpty()
    val hiddenPregnancies = records.count { it.endedDate != null && it.hideAfterEnd }
    val pregnancyValue = if (hiddenPregnancies > 0) {
        "Hidden ($hiddenPregnancies ended ${if (hiddenPregnancies == 1) "pregnancy" else "pregnancies"})"
    } else {
        "Visible"
    }

    val failures = prefs[APP_LOCK_FAILURES_KEY] ?: 0
    val blockedUntil = prefs[APP_LOCK_BLOCKED_UNTIL_KEY] ?: 0L
    val waitSec = ((blockedUntil - nowEpochMs + 999) / 1000).coerceAtLeast(0)
    val attemptsSet = failures > 0 || waitSec > 0
    val attemptsValue = when {
        waitSec > 0 -> "Locked out (${waitSec}s left)"
        failures > 0 -> "$failures wrong ${if (failures == 1) "try" else "tries"}"
        else -> "No wrong tries"
    }

    return listOf(
        AppStateFlagStatus(
            flag = ResettableFlag.BLUETOOTH_ASKED,
            valueText = if (bluetoothAsked) "Asked (won't ask again)" else "Not asked yet",
            isSet = bluetoothAsked,
        ),
        AppStateFlagStatus(
            flag = ResettableFlag.WELLBEING_DISMISSED,
            valueText = wellbeingValue,
            isSet = wellbeingRaw != null,
        ),
        AppStateFlagStatus(
            flag = ResettableFlag.PERIOD_REMINDER_SENT,
            valueText = periodSentValue,
            isSet = periodSentRaw != null,
        ),
        AppStateFlagStatus(
            flag = ResettableFlag.FERTILE_REMINDER_SENT,
            valueText = fertileSentValue,
            isSet = fertileSentRaw != null,
        ),
        AppStateFlagStatus(
            flag = ResettableFlag.PILL_TAKEN_TODAY,
            valueText = pillValue,
            isSet = pillTakenToday,
        ),
        AppStateFlagStatus(
            flag = ResettableFlag.ENDED_PREGNANCY_HIDDEN,
            valueText = pregnancyValue,
            isSet = hiddenPregnancies > 0,
        ),
        AppStateFlagStatus(
            flag = ResettableFlag.APP_LOCK_ATTEMPTS,
            valueText = attemptsValue,
            isSet = attemptsSet,
        ),
    )
}

/** Clears one [flag] in [MutablePreferences]. */
internal fun MutablePreferences.clearAppStateFlag(flag: ResettableFlag, today: LocalDate) {
    when (flag) {
        ResettableFlag.BLUETOOTH_ASKED -> remove(BLUETOOTH_ASKED_KEY)
        ResettableFlag.WELLBEING_DISMISSED -> remove(PreferenceKeys.WELLBEING_DISMISSED_DATE)
        ResettableFlag.PERIOD_REMINDER_SENT -> {
            remove(PreferenceKeys.PERIOD_REMINDER_SENT_FOR)
            remove(PreferenceKeys.PERIOD_REMINDER_SENT_DATE)
        }
        ResettableFlag.FERTILE_REMINDER_SENT -> remove(PreferenceKeys.FERTILE_REMINDER_SENT_FOR)
        ResettableFlag.PILL_TAKEN_TODAY -> {
            val remaining = this[PreferenceKeys.PILL_TAKEN_DATES].orEmpty() - today.toString()
            if (remaining.isEmpty()) {
                remove(PreferenceKeys.PILL_TAKEN_DATES)
            } else {
                this[PreferenceKeys.PILL_TAKEN_DATES] = remaining
            }
        }
        ResettableFlag.ENDED_PREGNANCY_HIDDEN -> {
            val current = this[PreferenceKeys.PREGNANCY_RECORDS]?.let { raw ->
                runCatching { flagJson.decodeFromString<List<PregnancyRecord>>(raw) }.getOrNull()
            } ?: return
            this[PreferenceKeys.PREGNANCY_RECORDS] = flagJson.encodeToString(
                current.map { if (it.hideAfterEnd) it.copy(hideAfterEnd = false) else it },
            )
        }
        ResettableFlag.APP_LOCK_ATTEMPTS -> {
            remove(APP_LOCK_FAILURES_KEY)
            remove(APP_LOCK_BLOCKED_UNTIL_KEY)
        }
    }
}

/** Clears every [ResettableFlag] in [MutablePreferences]. */
internal fun MutablePreferences.clearAllAppStateFlags(today: LocalDate) {
    ResettableFlag.entries.forEach { clearAppStateFlag(it, today) }
}

internal data class ResetAppStateUiState(
    val flags: List<AppStateFlagStatus> = emptyList(),
    val appLockEnabled: Boolean = false,
    val partnerMode: Boolean = false,
    val healthConnectConnected: Boolean = false,
    val lastHealthImportEpochMs: Long? = null,
    val importingHealthConnect: Boolean = false,
    val importPreview: MenstruationImportPreview? = null,
    val toastMessage: String? = null,
) {
    val activeFlagCount: Int get() = flags.count { it.isSet }
}

@HiltViewModel
internal class ResetAppStateViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val cycleRepository: CycleRepository,
    private val healthConnect: HealthConnectRepository,
    private val reminderScheduler: ReminderScheduler,
    private val clock: Clock,
) : ViewModel() {

    private val dataStore: DataStore<Preferences> = context.applicationContext.soleneDataStore
    private val hcConnected = MutableStateFlow(false)
    private val importing = MutableStateFlow(false)
    private val preview = MutableStateFlow<MenstruationImportPreview?>(null)
    private val toast = MutableStateFlow<String?>(null)

    private val _uiState = MutableStateFlow(ResetAppStateUiState())
    val uiState: StateFlow<ResetAppStateUiState> = _uiState.asStateFlow()

    init {
        refreshHealthConnectStatus()
        viewModelScope.launch {
            combine(
                dataStore.data,
                hcConnected,
                importing,
                preview,
                toast,
            ) { prefs, connected, isImporting, importPreview, message ->
                val today = LocalDate.now(clock)
                ResetAppStateUiState(
                    flags = readAppStateFlags(prefs, today, System.currentTimeMillis()),
                    appLockEnabled = prefs[APP_LOCK_PIN_HASH_KEY] != null,
                    partnerMode = PartnerRole.fromSetting(prefs[PARTNER_ROLE_KEY]) == PartnerRole.PARTNER,
                    healthConnectConnected = connected,
                    lastHealthImportEpochMs = prefs[LAST_HC_IMPORT_EPOCH_MS_KEY],
                    importingHealthConnect = isImporting,
                    importPreview = importPreview,
                    toastMessage = message,
                )
            }.collect { _uiState.value = it }
        }
    }

    fun refreshHealthConnectStatus() {
        viewModelScope.launch {
            val available = healthConnect.checkAvailability() == HealthConnectAvailability.AVAILABLE
            hcConnected.value = available &&
                (healthConnect.hasAnyPermission() || healthConnect.hasMenstruationPermission())
        }
    }

    fun getHealthPermissionContract() = healthConnect.getPermissionContract()

    fun resetFlag(flag: ResettableFlag) {
        viewModelScope.launch {
            val today = LocalDate.now(clock)
            dataStore.edit { it.clearAppStateFlag(flag, today) }
            if (flag == ResettableFlag.APP_LOCK_ATTEMPTS) {
                AppLockSession.attempts.reset()
            }
            if (flag == ResettableFlag.PERIOD_REMINDER_SENT || flag == ResettableFlag.PILL_TAKEN_TODAY) {
                reminderScheduler.reschedule()
            }
            toast.value = "${flag.title} reset"
        }
    }

    fun resetAllFlags() {
        viewModelScope.launch {
            val today = LocalDate.now(clock)
            dataStore.edit { it.clearAllAppStateFlags(today) }
            AppLockSession.attempts.reset()
            reminderScheduler.reschedule()
            toast.value = "All one-time flags reset"
        }
    }

    fun startHealthConnectImport(onRequestPermission: (Set<String>) -> Unit) {
        if (importing.value) return
        viewModelScope.launch {
            if (healthConnect.hasMenstruationPermission()) {
                loadImportPreview()
            } else {
                onRequestPermission(setOf(HealthConnectRepository.MENSTRUATION_PERMISSION))
            }
        }
    }

    fun onMenstruationPermissionResult(granted: Set<String>) {
        viewModelScope.launch {
            refreshHealthConnectStatus()
            if (HealthConnectRepository.MENSTRUATION_PERMISSION in granted || healthConnect.hasMenstruationPermission()) {
                loadImportPreview()
            } else {
                toast.value = "Allow menstruation access to import periods"
            }
        }
    }

    private suspend fun loadImportPreview() {
        importing.value = true
        try {
            val (flows, periods) = healthConnect.readMenstruationRecords()
            cycleRepository.updates.first()
            val planned = planMenstruationImport(flows, periods, cycleRepository.getLoggedDays())
            if (planned.totalFoundCount == 0) {
                toast.value = "No period data found in Health Connect"
            } else {
                preview.value = planned
            }
        } catch (_: Exception) {
            toast.value = "Could not read period data"
        } finally {
            importing.value = false
        }
    }

    fun confirmHealthConnectImport() {
        val current = preview.value ?: return
        preview.value = null
        importing.value = true
        viewModelScope.launch {
            val saved = cycleRepository.saveMissingCycleDays(current.daysToImport)
            val nowMs = System.currentTimeMillis()
            dataStore.edit { it[LAST_HC_IMPORT_EPOCH_MS_KEY] = nowMs }
            importing.value = false
            toast.value = if (saved > 0) {
                "Imported $saved bleeding ${if (saved == 1) "day" else "days"}"
            } else {
                "No new days imported"
            }
        }
    }

    fun dismissImportPreview() {
        preview.value = null
    }

    fun clearToast() {
        toast.value = null
    }
}

/**
 * Developer options row that opens a sheet for resetting one-time flags, locking the app
 * immediately, refreshing the home widget, and re-running the Health Connect period import.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ResetAppStateRow() {
    val viewModel: ResetAppStateViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showSheet by rememberSaveable { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        viewModel.refreshHealthConnectStatus()
        onPauseOrDispose { }
    }

    LaunchedEffect(state.toastMessage) {
        val message = state.toastMessage ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.clearToast()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = viewModel.getHealthPermissionContract(),
    ) { granted ->
        viewModel.onMenstruationPermissionResult(granted)
    }

    state.importPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = viewModel::dismissImportPreview,
            title = { Text("Import periods") },
            text = {
                Text(
                    formatMenstruationImportSummary(preview),
                    Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                if (preview.daysToImport.isNotEmpty()) {
                    TextButton(onClick = viewModel::confirmHealthConnectImport) {
                        Text("Import")
                    }
                } else {
                    TextButton(onClick = viewModel::dismissImportPreview) {
                        Text("OK")
                    }
                }
            },
            dismissButton = if (preview.daysToImport.isNotEmpty()) {
                {
                    TextButton(onClick = viewModel::dismissImportPreview) {
                        Text("Cancel")
                    }
                }
            } else {
                null
            },
        )
    }

    val subtitle = if (state.activeFlagCount > 0) {
        "${state.activeFlagCount} one-time ${if (state.activeFlagCount == 1) "flag" else "flags"} set, lock, widget and Health Connect"
    } else {
        "One-time flags, lock screen, widget and Health Connect"
    }

    SettingsRow(
        icon = Icons.Outlined.HistoryToggleOff,
        title = "Reset app state",
        subtitle = subtitle,
        badgeShape = MaterialShapes.Clover4Leaf,
        onClick = { showSheet = true },
    )

    if (showSheet) {
        ResetAppStateSheet(
            state = state,
            onResetFlag = viewModel::resetFlag,
            onResetAllFlags = viewModel::resetAllFlags,
            onLockNow = {
                showSheet = false
                AppLockSession.unlocked = false
            },
            onRefreshWidget = {
                CycleWidgetProvider.requestUpdate(context)
                Toast.makeText(context, "Home widget refreshed", Toast.LENGTH_SHORT).show()
            },
            onRerunHealthImport = {
                viewModel.startHealthConnectImport { permissionLauncher.launch(it) }
            },
            onDismiss = { showSheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ResetAppStateSheet(
    state: ResetAppStateUiState,
    onResetFlag: (ResettableFlag) -> Unit,
    onResetAllFlags: () -> Unit,
    onLockNow: () -> Unit,
    onRefreshWidget: () -> Unit,
    onRerunHealthImport: () -> Unit,
    onDismiss: () -> Unit,
) {
    val dateTimeFormatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Reset app state",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Reset one-time prompts and dismissed cards, or trigger app actions right away.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                text = "One-time flags",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.flags.forEach { item ->
                    FlagStatusRow(item = item, onReset = { onResetFlag(item.flag) })
                }
            }

            SoleneButtonMedium(
                onClick = onResetAllFlags,
                enabled = state.activeFlagCount > 0,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (state.activeFlagCount > 0) "Reset all flags" else "All flags already clear")
            }

            HorizontalDivider(Modifier.padding(vertical = 4.dp))

            Text(
                text = "Quick actions",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )

            if (state.appLockEnabled) {
                SoleneButtonMedium(
                    onClick = onLockNow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Lock app now")
                }
            } else {
                Text(
                    text = "App lock is off. Turn it on in Privacy settings to test the lock screen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SoleneButtonMedium(
                onClick = onRefreshWidget,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Refresh home widget")
            }

            if (state.healthConnectConnected && !state.partnerMode) {
                state.lastHealthImportEpochMs?.let { epochMs ->
                    val formatted = Instant.ofEpochMilli(epochMs)
                        .atZone(ZoneId.systemDefault())
                        .format(dateTimeFormatter)
                    Text(
                        text = "Last import: $formatted",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SoleneButtonMedium(
                    onClick = onRerunHealthImport,
                    enabled = !state.importingHealthConnect,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (state.importingHealthConnect) "Reading Health Connect..." else "Re-run Health Connect import")
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun FlagStatusRow(
    item: AppStateFlagStatus,
    onReset: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.flag.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = item.valueText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.isSet) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Spacer(Modifier.width(8.dp))
            SoleneButtonSmall(
                onClick = onReset,
                enabled = item.isSet,
            ) {
                Text("Reset")
            }
        }
    }
}
