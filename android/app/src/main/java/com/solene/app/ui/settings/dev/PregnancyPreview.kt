package com.solene.app.ui.settings.dev

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Preview
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.solene.app.data.datastore.PregnancyPreviewResult
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.pregnancy.GESTATION_DAY_MAX
import com.solene.app.data.pregnancy.PregnancyWeekGuide
import com.solene.app.data.pregnancy.Postpartum
import com.solene.app.data.pregnancy.recordsForEnding
import com.solene.app.data.pregnancy.recordsForWeek
import com.solene.app.ui.components.SoleneButtonSmall
import com.solene.app.ui.settings.PregnancyOutcomePicker
import com.solene.app.ui.settings.SettingsRow
import com.solene.app.ui.settings.pregnancyOutcomeChoices
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import kotlin.math.roundToInt

private sealed interface PreviewRequest {
    data class Week(val week: Int, val day: Int) : PreviewRequest
    data class Birth(val daysSince: Int) : PreviewRequest
    data object Loss : PreviewRequest
    data object Restore : PreviewRequest
}

private data class ConfirmCopy(val title: String, val body: String, val confirm: String)

private fun confirmCopy(request: PreviewRequest): ConfirmCopy = when (request) {
    is PreviewRequest.Week -> ConfirmCopy(
        title = "Show week ${request.week}, day ${request.day}?",
        body = "Home will show that week. End preview puts your pregnancy back.",
        confirm = "Show preview",
    )
    is PreviewRequest.Birth -> ConfirmCopy(
        title = "Show the after-birth card?",
        body = "Home will show it, ${request.daysSince} days on. End preview puts your pregnancy back.",
        confirm = "Show preview",
    )
    PreviewRequest.Loss -> ConfirmCopy(
        title = "Show the pregnancy loss card?",
        body = "Home will show that card. End preview puts your pregnancy back.",
        confirm = "Show preview",
    )
    PreviewRequest.Restore -> ConfirmCopy(
        title = "End preview?",
        body = "This puts your pregnancy back to how it was before the preview.",
        confirm = "Put it back",
    )
}

internal data class PregnancyPreviewUiState(
    val previewOn: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
internal class PregnancyPreviewViewModel @Inject constructor(
    private val userPrefs: UserPreferencesRepository,
    private val clock: Clock,
) : ViewModel() {

    private val error = MutableStateFlow<String?>(null)

    val uiState: StateFlow<PregnancyPreviewUiState> = combine(userPrefs.pregnancyPreviewOn, error) { on, message ->
        PregnancyPreviewUiState(previewOn = on, error = message)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        PregnancyPreviewUiState(previewOn = userPrefs.pregnancyPreviewOn.value),
    )

    fun showWeek(week: Int, day: Int) = change { records, today ->
        recordsForWeek(records, today, week, day, newId = UUID.randomUUID().toString())
    }

    fun showBirth(daysSince: Int) = change { records, today ->
        recordsForEnding(records, today, Postpartum.BIRTH, daysSince, newId = UUID.randomUUID().toString())
    }

    fun showLoss() = change { records, today ->
        recordsForEnding(records, today, Postpartum.LOSS, daysSince = 0, newId = UUID.randomUUID().toString())
    }

    fun endPreview() {
        viewModelScope.launch {
            error.value = if (userPrefs.endPregnancyPreview()) {
                null
            } else {
                "Couldn't read the saved pregnancy. It is still in the preview file."
            }
        }
    }

    private fun change(transform: (List<PregnancyRecord>, LocalDate) -> List<PregnancyRecord>) {
        viewModelScope.launch {
            val today = LocalDate.now(clock)
            error.value = when (userPrefs.showPregnancyPreview { transform(it, today) }) {
                PregnancyPreviewResult.SHOWN -> null
                PregnancyPreviewResult.NOT_COPIED -> "Couldn't keep a copy of your pregnancy, so nothing was changed."
                PregnancyPreviewResult.NOT_SAVED -> "The preview didn't save. End preview puts your pregnancy back."
            }
        }
    }
}

/** Developer options row that jumps the real pregnancy to a week, or to the after-birth and loss cards. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun PregnancyPreviewRow(
    enabled: Boolean = true,
    viewModel: PregnancyPreviewViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var week by rememberSaveable { mutableIntStateOf(12) }
    var day by rememberSaveable { mutableIntStateOf(0) }
    var daysSince by rememberSaveable { mutableIntStateOf(0) }
    var outcomeLabel by rememberSaveable { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<PreviewRequest?>(null) }
    val outcome = pregnancyOutcomeChoices.firstOrNull { it.first == outcomeLabel }?.second
    val birthDays = 0..Postpartum.BIRTH_DAYS.toInt()

    val subtitle = when {
        !enabled -> "Not used in partner mode"
        uiState.error != null -> uiState.error
        uiState.previewOn -> "Preview on. End it to put your pregnancy back."
        else -> "Jump to a week, or see the cards after a pregnancy ends."
    }

    pending?.let { request ->
        val copy = confirmCopy(request)
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(copy.title) },
            text = { Text(copy.body) },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    when (request) {
                        is PreviewRequest.Week -> viewModel.showWeek(request.week, request.day)
                        is PreviewRequest.Birth -> viewModel.showBirth(request.daysSince)
                        PreviewRequest.Loss -> viewModel.showLoss()
                        PreviewRequest.Restore -> viewModel.endPreview()
                    }
                }) { Text(copy.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text("Cancel") }
            },
        )
    }

    SettingsRow(
        icon = Icons.Outlined.Preview,
        title = "Pregnancy preview",
        subtitle = subtitle,
        badgeShape = MaterialShapes.SoftBurst,
        enabled = enabled,
        onClick = { expanded = !expanded },
        trailing = if (enabled) {
            {
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Hide pregnancy preview" else "Show pregnancy preview",
                )
            }
        } else {
            null
        },
        below = if (expanded && enabled) {
            {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CountSlider(
                        label = "Week $week",
                        value = week,
                        range = PregnancyWeekGuide.MIN_WEEK..PregnancyWeekGuide.MAX_WEEK,
                        onChange = { week = it },
                    )
                    CountSlider(
                        label = "Day $day",
                        value = day,
                        range = 0..GESTATION_DAY_MAX,
                        onChange = { day = it },
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoleneButtonSmall(onClick = { pending = PreviewRequest.Week(week, day) }) {
                            Text("Show this week")
                        }
                    }
                    PregnancyOutcomePicker(selected = outcomeLabel, onSelect = { outcomeLabel = it })
                    if (outcome == Postpartum.BIRTH) {
                        CountSlider(
                            label = "Days since the birth: $daysSince",
                            value = daysSince,
                            range = birthDays,
                            onChange = { daysSince = it },
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoleneButtonSmall(
                            onClick = {
                                pending = if (outcome == Postpartum.BIRTH) {
                                    PreviewRequest.Birth(daysSince)
                                } else {
                                    PreviewRequest.Loss
                                }
                            },
                            enabled = outcome == Postpartum.BIRTH || outcome == Postpartum.LOSS,
                        ) {
                            Text("Show ending")
                        }
                        if (uiState.previewOn) {
                            SoleneButtonSmall(onClick = { pending = PreviewRequest.Restore }) {
                                Text("End preview")
                            }
                        }
                    }
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun CountSlider(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
    )
    Slider(
        value = value.toFloat(),
        onValueChange = { onChange(it.roundToInt().coerceIn(range)) },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        steps = (range.last - range.first - 1).coerceAtLeast(0),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = label },
    )
}
