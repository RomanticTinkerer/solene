package com.solene.app.ui.settings.dev

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PeopleAlt
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.solene.app.data.insights.displayLabel
import com.solene.app.data.partner.Opened
import com.solene.app.data.partner.PartnerCrypto
import com.solene.app.data.partner.PartnerRole
import com.solene.app.data.partner.PartnerSettings
import com.solene.app.data.partner.PartnerSnapshot
import com.solene.app.data.partner.PartnerStore
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.PregnancySymptom
import com.solene.app.domain.model.Symptom
import com.solene.app.ui.components.SegmentedLabel
import com.solene.app.ui.components.SoleneButtonLarge
import com.solene.app.ui.components.SoleneButtonMedium
import com.solene.app.ui.components.SoleneButtonSmall
import com.solene.app.ui.settings.SettingsRow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.OffsetDateTime
import java.util.Base64
import javax.inject.Inject

/** All day log symptom labels in the order they appear in the day log editor. */
internal val DAY_LOG_SYMPTOM_LABELS: List<String> =
    (PainType.entries + Symptom.entries + Mood.entries + PregnancySymptom.entries)
        .map { it.displayLabel() }

data class FakeSnapshotDraft(
    val phase: Int? = 1,
    val cycleDay: String = "2",
    val daysUntilPeriod: String = "26",
    val onPeriod: Boolean = true,
    val symptoms: Set<String> = setOf(PainType.CRAMPS.displayLabel()),
    val pregnancyWeek: String = "",
    val partnerName: String = "Sam",
    val daysAgo: String = "0",
) {
    val parsedCycleDay: Int? get() = cycleDay.trim().toIntOrNull()?.takeIf { it >= 1 }
    val parsedDaysUntilPeriod: Int? get() = daysUntilPeriod.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
    val hasDaysUntilPeriodError: Boolean get() = daysUntilPeriod.isNotBlank() && parsedDaysUntilPeriod == null
    val parsedPregnancyWeek: Int? get() = pregnancyWeek.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()?.takeIf { it in 1..45 }
    val hasPregnancyWeekError: Boolean get() = pregnancyWeek.isNotBlank() && parsedPregnancyWeek == null
    val parsedDaysAgo: Int? get() = daysAgo.trim().toIntOrNull()?.takeIf { it >= 0 }

    val isValid: Boolean
        get() = parsedCycleDay != null && parsedDaysAgo != null && !hasDaysUntilPeriodError && !hasPregnancyWeekError

    fun toSnapshot(now: OffsetDateTime): PartnerSnapshot? {
        val day = parsedCycleDay ?: return null
        val ago = parsedDaysAgo ?: return null
        if (hasDaysUntilPeriodError || hasPregnancyWeekError) return null
        val asOf = now.withNano(0).minusDays(ago.toLong())
        val today = now.toLocalDate()
        val week = parsedPregnancyWeek
        val fertile = if (phase == 2 && week == null) {
            val asOfDate = asOf.toLocalDate()
            listOf(asOfDate.minusDays(2).toString(), asOfDate.plusDays(3).toString())
        } else {
            null
        }
        return PartnerSnapshot(
            at = asOf.toString(),
            day = day,
            phase = phase?.takeIf { it in 1..3 },
            period = parsedDaysUntilPeriod?.let { today.plusDays(it.toLong()).toString() },
            fertile = fertile,
            symptoms = symptoms.toList().takeIf { it.isNotEmpty() },
            bleeding = onPeriod,
            week = week,
        )
    }
}

internal data class PartnerPreviewPreset(val label: String, val draft: FakeSnapshotDraft)

internal val PARTNER_PREVIEW_PRESETS = listOf(
    PartnerPreviewPreset(
        label = "Period day 2 with cramps",
        draft = FakeSnapshotDraft(
            phase = 1,
            cycleDay = "2",
            daysUntilPeriod = "26",
            onPeriod = true,
            symptoms = setOf(PainType.CRAMPS.displayLabel()),
            pregnancyWeek = "",
            daysAgo = "0",
        ),
    ),
    PartnerPreviewPreset(
        label = "Fertile window",
        draft = FakeSnapshotDraft(
            phase = 2,
            cycleDay = "13",
            daysUntilPeriod = "15",
            onPeriod = false,
            symptoms = emptySet(),
            pregnancyWeek = "",
            daysAgo = "0",
        ),
    ),
    PartnerPreviewPreset(
        label = "Two days before period",
        draft = FakeSnapshotDraft(
            phase = 3,
            cycleDay = "26",
            daysUntilPeriod = "2",
            onPeriod = false,
            symptoms = emptySet(),
            pregnancyWeek = "",
            daysAgo = "0",
        ),
    ),
    PartnerPreviewPreset(
        label = "20 weeks pregnant",
        draft = FakeSnapshotDraft(
            phase = null,
            cycleDay = "140",
            daysUntilPeriod = "",
            onPeriod = false,
            symptoms = emptySet(),
            pregnancyWeek = "20",
            daysAgo = "0",
        ),
    ),
    PartnerPreviewPreset(
        label = "Stale (10 days old)",
        draft = FakeSnapshotDraft(
            phase = 1,
            cycleDay = "5",
            daysUntilPeriod = "13",
            onPeriod = false,
            symptoms = emptySet(),
            pregnancyWeek = "",
            daysAgo = "10",
        ),
    ),
)

data class LoopbackCheck(
    val label: String,
    val passed: Boolean,
    val detail: String,
)

/** Flips one bit in the ciphertext/tag payload of a sealed SLNE2 code. */
internal fun tamperSealedCode(sealed: String): String {
    val bytes = Base64.getUrlDecoder().decode(sealed.removePrefix(PartnerCrypto.SNAPSHOT_PREFIX))
    bytes[bytes.size / 2] = (bytes[bytes.size / 2].toInt() xor 1).toByte()
    return PartnerCrypto.SNAPSHOT_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}

/**
 * Seals a snapshot with a throwaway in-memory peer key and runs it through [PartnerStore.openWithPeerKey]
 * so the real Keystore wrap key and JCA ECDH/AES-GCM providers are exercised without changing stored pairing data.
 */
internal suspend fun runLoopbackSyncTest(store: PartnerStore, now: OffsetDateTime): List<LoopbackCheck> =
    withContext(Dispatchers.Default) {
        val sample = PartnerSnapshot(
            at = now.withNano(0).toString(),
            day = 12,
            phase = 2,
            period = now.toLocalDate().plusDays(14).toString(),
            symptoms = listOf(PainType.CRAMPS.displayLabel()),
            bleeding = false,
        )
        val setup = runCatching {
            val peer = PartnerCrypto.newKeyPair()
            val stranger = PartnerCrypto.newKeyPair()
            val myPublic = PartnerCrypto.publicKey(store.myPublicKey()) ?: error("Invalid local public key")
            val peerSharedKey = PartnerCrypto.sharedKey(peer.private, myPublic)
            val sealed = PartnerCrypto.seal(sample, peerSharedKey)
            Triple(peer, stranger, sealed)
        }
        val (peer, stranger, sealed) = setup.getOrElse { error ->
            val reason = error.message ?: error::class.simpleName.orEmpty()
            return@withContext listOf("Round trip", "Tampered byte refused", "Replay refused", "Wrong key refused")
                .map { LoopbackCheck(it, passed = false, detail = "Setup failed: $reason") }
        }
        val instant = now.toInstant()
        val roundTrip = runCatching { store.openWithPeerKey(sealed, peer.public.encoded, latest = null, now = instant) }
        val tampered = runCatching {
            store.openWithPeerKey(tamperSealedCode(sealed), peer.public.encoded, latest = null, now = instant)
        }
        val replay = runCatching { store.openWithPeerKey(sealed, peer.public.encoded, latest = sample, now = instant) }
        val wrongKey = runCatching { store.openWithPeerKey(sealed, stranger.public.encoded, latest = null, now = instant) }

        listOf(
            checkResult("Round trip", roundTrip) { it == Opened.Ok(sample) },
            checkResult("Tampered byte refused", tampered) { it == Opened.Error.WRONG_KEY },
            checkResult("Replay refused", replay) { it == Opened.Error.NOT_NEWER },
            checkResult("Wrong key refused", wrongKey) { it == Opened.Error.WRONG_KEY },
        )
    }

private fun checkResult(label: String, result: Result<Opened>, expected: (Opened) -> Boolean): LoopbackCheck {
    val opened = result.getOrElse { error ->
        return LoopbackCheck(label, passed = false, detail = error.message ?: error::class.simpleName.orEmpty())
    }
    val ok = expected(opened)
    val detail = if (ok) "Passed" else "Unexpected result: $opened"
    return LoopbackCheck(label, passed = ok, detail = detail)
}

data class PartnerPreviewUiState(
    val settings: PartnerSettings = PartnerSettings(),
    val previewActive: Boolean = false,
    val hasSnapshot: Boolean = false,
    val loopbackResults: List<LoopbackCheck> = emptyList(),
    val runningLoopback: Boolean = false,
)

@HiltViewModel
class PartnerPreviewViewModel @Inject constructor(
    private val store: PartnerStore,
    private val clock: Clock,
) : ViewModel() {
    private val loopbackResults = MutableStateFlow<List<LoopbackCheck>>(emptyList())
    private val runningLoopback = MutableStateFlow(false)

    val uiState: StateFlow<PartnerPreviewUiState> = combine(
        store.settings,
        store.previewActive,
        store.latestSnapshot,
        loopbackResults,
        runningLoopback,
    ) { settings, active, latest, checks, running ->
        PartnerPreviewUiState(
            settings = settings,
            previewActive = active,
            hasSnapshot = latest != null,
            loopbackResults = checks,
            runningLoopback = running,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PartnerPreviewUiState())

    fun applyPreview(draft: FakeSnapshotDraft) {
        val snapshot = draft.toSnapshot(OffsetDateTime.now(clock)) ?: return
        viewModelScope.launch {
            store.setPreviewSnapshot(
                snapshot = snapshot,
                partnerName = draft.partnerName,
                switchToPartnerRole = true,
            )
        }
    }

    fun clearPreview() {
        viewModelScope.launch { store.clearPreview() }
    }

    fun runLoopbackTest() {
        if (runningLoopback.value) return
        runningLoopback.value = true
        viewModelScope.launch {
            loopbackResults.value = runLoopbackSyncTest(store, OffsetDateTime.now(clock))
            runningLoopback.value = false
        }
    }
}

/** Developer options row and editor for previewing Partner Home and running the Keystore loopback crypto test. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PartnerPreviewRow(viewModel: PartnerPreviewViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showSheet by rememberSaveable { mutableStateOf(false) }

    SettingsRow(
        icon = Icons.Outlined.PeopleAlt,
        title = "Partner preview",
        subtitle = if (state.previewActive) {
            "Preview active. Showing fake partner data on Home"
        } else {
            "Preview partner Home and test crypto on this phone"
        },
        badgeShape = MaterialShapes.Cookie6Sided,
        onClick = { showSheet = true },
    )

    if (showSheet) {
        PartnerPreviewSheet(
            state = state,
            onApply = { draft ->
                viewModel.applyPreview(draft)
                Toast.makeText(context, "Fake partner snapshot shown on Home", Toast.LENGTH_SHORT).show()
            },
            onClear = {
                viewModel.clearPreview()
                Toast.makeText(context, "Partner state restored", Toast.LENGTH_SHORT).show()
            },
            onRunLoopback = viewModel::runLoopbackTest,
            onDismiss = { showSheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PartnerPreviewSheet(
    state: PartnerPreviewUiState,
    onApply: (FakeSnapshotDraft) -> Unit,
    onClear: () -> Unit,
    onRunLoopback: () -> Unit,
    onDismiss: () -> Unit,
) {
    val initialName = state.settings.partnerName?.takeIf { it.isNotBlank() } ?: "Sam"
    var draft by remember { mutableStateOf(FakeSnapshotDraft(partnerName = initialName)) }
    var pendingConfirm by remember { mutableStateOf<FakeSnapshotDraft?>(null) }

    LaunchedEffect(state.settings.partnerName) {
        if (draft.partnerName.isBlank() && !state.settings.partnerName.isNullOrBlank()) {
            draft = draft.copy(partnerName = state.settings.partnerName)
        }
    }

    pendingConfirm?.let { toApply ->
        ConfirmPreviewDialog(
            settings = state.settings,
            onConfirm = {
                pendingConfirm = null
                onApply(toApply)
            },
            onDismiss = { pendingConfirm = null },
        )
    }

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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                "Partner preview",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "Test partner Home, tips and real crypto on one phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SectionHeading("Presets")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PARTNER_PREVIEW_PRESETS.forEach { preset ->
                    SuggestionChip(
                        onClick = {
                            val name = draft.partnerName.ifBlank { initialName }
                            draft = preset.draft.copy(partnerName = name)
                        },
                        label = { Text(preset.label) },
                    )
                }
            }

            SectionHeading("Fake snapshot")
            OutlinedTextField(
                value = draft.partnerName,
                onValueChange = { draft = draft.copy(partnerName = it.take(40)) },
                label = { Text("Partner name") },
                placeholder = { Text("Your partner") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Text("Phase", style = MaterialTheme.typography.labelLarge)
            val phaseOptions = listOf(null to "None", 1 to "1", 2 to "2", 3 to "3")
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                phaseOptions.forEachIndexed { index, (value, label) ->
                    SegmentedButton(
                        selected = draft.phase == value,
                        onClick = { draft = draft.copy(phase = value) },
                        shape = SegmentedButtonDefaults.itemShape(index, phaseOptions.size),
                        label = { SegmentedLabel(label) },
                    )
                }
            }

            Text("On period", style = MaterialTheme.typography.labelLarge)
            val periodOptions = listOf(false to "No", true to "Yes")
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                periodOptions.forEachIndexed { index, (value, label) ->
                    SegmentedButton(
                        selected = draft.onPeriod == value,
                        onClick = { draft = draft.copy(onPeriod = value) },
                        shape = SegmentedButtonDefaults.itemShape(index, periodOptions.size),
                        label = { SegmentedLabel(label) },
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = draft.cycleDay,
                    onValueChange = { draft = draft.copy(cycleDay = it) },
                    label = { Text("Cycle day") },
                    isError = draft.parsedCycleDay == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = draft.daysAgo,
                    onValueChange = { draft = draft.copy(daysAgo = it) },
                    label = { Text("As of (days ago)") },
                    isError = draft.parsedDaysAgo == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = draft.daysUntilPeriod,
                    onValueChange = { draft = draft.copy(daysUntilPeriod = it) },
                    label = { Text("Days until period") },
                    placeholder = { Text("None") },
                    isError = draft.hasDaysUntilPeriodError,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = draft.pregnancyWeek,
                    onValueChange = { draft = draft.copy(pregnancyWeek = it) },
                    label = { Text("Pregnancy week") },
                    placeholder = { Text("None") },
                    isError = draft.hasPregnancyWeekError,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                )
            }

            Text("Symptoms (${draft.symptoms.size} selected)", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                DAY_LOG_SYMPTOM_LABELS.forEach { label ->
                    val selected = label in draft.symptoms
                    FilterChip(
                        selected = selected,
                        onClick = {
                            val next = if (selected) draft.symptoms - label else draft.symptoms + label
                            draft = draft.copy(symptoms = next)
                        },
                        label = { Text(label) },
                        leadingIcon = if (selected) {
                            { Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else {
                            null
                        },
                    )
                }
            }

            SoleneButtonLarge(
                onClick = {
                    val needsConfirm = state.settings.paired ||
                        state.settings.role == PartnerRole.TRACKER ||
                        (state.hasSnapshot && !state.previewActive)
                    if (needsConfirm) {
                        pendingConfirm = draft
                    } else {
                        onApply(draft)
                    }
                },
                enabled = draft.isValid,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Show it")
            }

            SoleneButtonSmall(
                onClick = onClear,
                enabled = state.previewActive,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (state.previewActive) "Clear fake partner data" else "No fake partner data active")
            }

            HorizontalDivider(Modifier.padding(vertical = 4.dp))

            SectionHeading("Loopback sync test")
            Text(
                "Seals a snapshot with a throwaway peer key and opens it on this phone's Keystore and JCA provider, without changing your pairing keys.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SoleneButtonMedium(
                onClick = onRunLoopback,
                enabled = !state.runningLoopback,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (state.runningLoopback) "Running..." else "Run loopback sync test")
            }

            if (state.loopbackResults.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.loopbackResults.forEach { check ->
                        LoopbackCheckRow(check)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun LoopbackCheckRow(check: LoopbackCheck) {
    val tint = if (check.passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (check.passed) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = tint,
            )
            Column(Modifier.weight(1f)) {
                Text(check.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                if (!check.passed) {
                    Text(check.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            Text(
                text = if (check.passed) "Pass" else "Fail",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = tint,
            )
        }
    }
}

@Composable
private fun ConfirmPreviewDialog(
    settings: PartnerSettings,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val (title, body) = when {
        settings.paired -> {
            val modeNote = if (settings.role == PartnerRole.TRACKER) {
                " and switches to partner mode (hiding logging, the calendar and stats)"
            } else {
                ""
            }
            "Show fake partner data?" to
                "You're paired with ${settings.partnerLabel}. This temporarily replaces " +
                "${settings.partnerLabel}'s name and latest update on the Home screen$modeNote. " +
                "Your pairing keys stay untouched, and Clear fake partner data puts everything back."
        }
        settings.role == PartnerRole.TRACKER ->
            "Switch to partner mode?" to
                "Partner mode hides logging, the calendar and stats so you can view the partner Home screen and tips. " +
                "Tap Clear fake partner data later to switch back."
        else ->
            "Replace current update?" to
                "This replaces the update currently on the partner Home screen until you tap Clear fake partner data."
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null) },
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Show preview") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
