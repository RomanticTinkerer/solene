package com.solene.app.ui.settings.dev

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.fertility.FertilityRules
import com.solene.app.data.fertility.FertilitySigns
import com.solene.app.data.fertility.SecondarySymptom
import com.solene.app.data.insights.FERTILE_DAYS_BEFORE_OVULATION
import com.solene.app.data.insights.personalPmsLeadDays
import com.solene.app.data.prediction.CycleHistory
import com.solene.app.data.prediction.CyclePrediction
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.domain.repository.CycleRepository
import com.solene.app.ui.settings.SettingsRow
import com.solene.app.ui.settings.springyPress
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlin.math.roundToInt

private const val DEFAULT_PMS_DAYS_BEFORE_PERIOD = 3
private const val LATE_PERIOD_DAYS = 3L
private const val DISABLED_ALPHA = 0.38f

internal enum class CycleStage(val label: String) {
    PERIOD_DAY_1("Period day 1"),
    PERIOD_LATER("Period (later day)"),
    AFTER_PERIOD("After the period"),
    FERTILE_WINDOW("Fertile window"),
    OVULATION_DAY("Ovulation day"),
    BEFORE_PERIOD("Before the period (PMS window)"),
    PERIOD_DUE_TODAY("Period due today"),
    PERIOD_LATE_3_DAYS("Period late (3 days)"),
}

internal data class PhaseJumpTarget(
    val stage: CycleStage,
    val date: LocalDate?,
    val cycleDay: Int?,
    val disabledReason: String? = null,
)

internal data class PhaseJumpUiState(
    val simulatedDate: LocalDate? = null,
    val activeStage: CycleStage? = null,
    val targets: List<PhaseJumpTarget> = emptyList(),
)

/**
 * Computes the simulated date that lands in each [CycleStage] from the current
 * cycle data, prediction, and [FertilityRules]. Stages that cannot be reached
 * with the current data carry a short [PhaseJumpTarget.disabledReason].
 */
internal fun computePhaseJumps(
    cycleStart: LocalDate?,
    loggedDays: List<CycleDay>,
    periodStarts: List<LocalDate>,
    prediction: CyclePrediction?,
    secondary: SecondarySymptom?,
    hormonalBirthControl: Boolean,
    activePregnancy: Boolean,
    awaitingPostPregnancyPeriod: Boolean,
    typicalPeriodLength: Int,
    pmsLeadDays: Int?,
    gaps: Set<LocalDate> = emptySet(),
): List<PhaseJumpTarget> {
    val globalBlock = when {
        activePregnancy -> "Cycle tracking is paused during pregnancy"
        awaitingPostPregnancyPeriod -> "Log your next period after pregnancy first"
        cycleStart == null -> "Log a period or finish setup first"
        else -> null
    }
    if (globalBlock != null) {
        return CycleStage.entries.map { PhaseJumpTarget(it, date = null, cycleDay = null, disabledReason = globalBlock) }
    }
    val start = cycleStart!!
    val nextStart = periodStarts.firstOrNull { it.isAfter(start) }
    val menses = CycleHistory.mensesRun(loggedDays, start)
    val periodEnd = menses.lastOrNull()?.date
        ?: start.plusDays((typicalPeriodLength - 1).coerceAtLeast(0).toLong())

    val currentDays = loggedDays.filter {
        !it.date.isBefore(start) && (nextStart == null || it.date.isBefore(nextStart))
    }
    val hasFertilitySigns = currentDays.any { day ->
        (day.temperature != null && !day.temperatureExcluded) ||
            day.mucus != null ||
            (day.cervix != null && !day.cervix.isEmpty()) ||
            day.ovulationTest != null
    }
    val fertilityBlockedReason = when {
        hormonalBirthControl -> "Off while on hormonal birth control"
        secondary == null -> "Fertility signs are turned off in Settings"
        prediction == null -> "No cycle prediction yet"
        !hasFertilitySigns -> "No fertility signs logged this cycle"
        else -> null
    }

    val nextPeriod = prediction?.predictedNextPeriod
    val ovulationDate = if (fertilityBlockedReason == null) {
        start.plusDays(prediction!!.predictedOvulationDay - 1L)
    } else {
        null
    }
    val fertileStart = ovulationDate?.minusDays(FERTILE_DAYS_BEFORE_OVULATION)

    fun target(stage: CycleStage, date: LocalDate? = null, reason: String? = null) = PhaseJumpTarget(
        stage = stage,
        date = date,
        cycleDay = date?.let { ChronoUnit.DAYS.between(start, it).toInt() + 1 },
        disabledReason = reason,
    )

    val periodLater = run {
        val later = menses.drop(1)
        if (later.isEmpty()) {
            target(CycleStage.PERIOD_LATER, reason = "Only 1 period day logged in this cycle")
        } else {
            val flow = later.filter { it.bleeding != BleedingIntensity.SPOTTING }
            val picked = flow.getOrNull(1) ?: flow.firstOrNull() ?: later.first()
            target(CycleStage.PERIOD_LATER, date = picked.date)
        }
    }

    val afterPeriod = run {
        val firstAfter = periodEnd.plusDays(1)
        val limit = listOfNotNull(fertileStart, nextPeriod).minOrNull()
        if (limit != null && !firstAfter.isBefore(limit)) {
            val reason = if (fertileStart != null && !firstAfter.isBefore(fertileStart)) {
                "Period reaches the fertile window"
            } else {
                "Period reaches the next predicted period"
            }
            target(CycleStage.AFTER_PERIOD, reason = reason)
        } else {
            val searchEnd = limit?.minusDays(1) ?: firstAfter.plusDays(5)
            val phaseOneDay = if (secondary != null && !hormonalBirthControl) {
                daysInRange(firstAfter, searchEnd).firstOrNull { date ->
                    FertilityRules.forDay(date, loggedDays, periodStarts, secondary, gaps)?.phase == 1
                }
            } else {
                null
            }
            target(CycleStage.AFTER_PERIOD, date = phaseOneDay ?: firstAfter)
        }
    }

    val fertileWindow = if (fertilityBlockedReason != null) {
        target(CycleStage.FERTILE_WINDOW, reason = fertilityBlockedReason)
    } else {
        val ovu = ovulationDate!!
        val windowStart = maxOf(ovu.minusDays(FERTILE_DAYS_BEFORE_OVULATION), periodEnd.plusDays(1))
        val windowEnd = ovu.minusDays(1)
        if (windowStart.isAfter(windowEnd)) {
            target(CycleStage.FERTILE_WINDOW, reason = "Period reaches the estimated ovulation day")
        } else {
            val preferred = ovu.minusDays(2).coerceIn(windowStart, windowEnd)
            val confirmed = if (FertilityRules.forDay(preferred, loggedDays, periodStarts, secondary!!, gaps)?.level == FertilityLevel.FERTILE) {
                preferred
            } else {
                daysInRange(windowStart, windowEnd).lastOrNull { date ->
                    FertilityRules.forDay(date, loggedDays, periodStarts, secondary, gaps)?.level == FertilityLevel.FERTILE
                } ?: preferred
            }
            target(CycleStage.FERTILE_WINDOW, date = confirmed)
        }
    }

    val ovulationDay = if (fertilityBlockedReason != null) {
        target(CycleStage.OVULATION_DAY, reason = fertilityBlockedReason)
    } else {
        val ovu = ovulationDate!!
        if (!ovu.isAfter(periodEnd)) {
            target(CycleStage.OVULATION_DAY, reason = "Period reaches the estimated ovulation day")
        } else {
            target(CycleStage.OVULATION_DAY, date = ovu)
        }
    }

    val beforePeriod = if (nextPeriod == null) {
        target(CycleStage.BEFORE_PERIOD, reason = "No next period prediction yet")
    } else {
        val latest = nextPeriod.minusDays(1)
        val earliest = listOfNotNull(periodEnd.plusDays(1), ovulationDate?.plusDays(1)).max()
        val windowStart = if (pmsLeadDays != null && pmsLeadDays > 0) {
            maxOf(nextPeriod.minusDays(pmsLeadDays.toLong()), periodEnd.plusDays(1))
        } else {
            earliest
        }
        if (windowStart.isAfter(latest)) {
            target(CycleStage.BEFORE_PERIOD, reason = "Cycle is too short for a pre-period window")
        } else {
            val lead = if (pmsLeadDays != null && pmsLeadDays > 0) {
                minOf(pmsLeadDays, DEFAULT_PMS_DAYS_BEFORE_PERIOD)
            } else {
                DEFAULT_PMS_DAYS_BEFORE_PERIOD
            }
            val preferred = nextPeriod.minusDays(lead.toLong()).coerceIn(windowStart, latest)
            val lutealDay = if (secondary != null && !hormonalBirthControl) {
                if (FertilityRules.forDay(preferred, loggedDays, periodStarts, secondary, gaps)?.phase == 3) {
                    preferred
                } else {
                    daysInRange(windowStart, latest).lastOrNull { date ->
                        FertilityRules.forDay(date, loggedDays, periodStarts, secondary, gaps)?.phase == 3
                    }
                }
            } else {
                null
            }
            target(CycleStage.BEFORE_PERIOD, date = lutealDay ?: preferred)
        }
    }

    val dueToday = if (nextPeriod == null) {
        target(CycleStage.PERIOD_DUE_TODAY, reason = "No next period prediction yet")
    } else {
        target(CycleStage.PERIOD_DUE_TODAY, date = nextPeriod)
    }

    val lateThreeDays = if (nextPeriod == null) {
        target(CycleStage.PERIOD_LATE_3_DAYS, reason = "No next period prediction yet")
    } else {
        target(CycleStage.PERIOD_LATE_3_DAYS, date = nextPeriod.plusDays(LATE_PERIOD_DAYS))
    }

    return listOf(
        target(CycleStage.PERIOD_DAY_1, date = start),
        periodLater,
        afterPeriod,
        fertileWindow,
        ovulationDay,
        beforePeriod,
        dueToday,
        lateThreeDays,
    )
}

private fun daysInRange(start: LocalDate, endInclusive: LocalDate): Sequence<LocalDate> =
    if (start.isAfter(endInclusive)) {
        emptySequence()
    } else {
        generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(endInclusive) }
    }

@HiltViewModel
internal class PhaseJumpViewModel @Inject constructor(
    private val cycleRepository: CycleRepository,
    private val userPrefs: UserPreferencesRepository,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PhaseJumpUiState())
    val uiState: StateFlow<PhaseJumpUiState> = _uiState.asStateFlow()

    private var lastPickedStage: Pair<CycleStage, LocalDate>? = null

    init {
        viewModelScope.launch {
            combine(cycleRepository.updates, userPrefs.userProfile) { _, profile -> profile }
                .collect { profile ->
                    val today = LocalDate.now(clock)
                    val activePregnancy = cycleRepository.getActivePregnancy() != null
                    val awaitingPostPregnancy = cycleRepository.isAwaitingPostPregnancyPeriod()
                    val cycleStart = cycleRepository.getCurrentCycleDayNumber()?.let { today.minusDays(it - 1L) }
                    val loggedDays = cycleRepository.getLoggedDays()
                    val periodStarts = cycleRepository.getPeriodStarts()
                    val prediction = cycleRepository.getPredictionInternals()?.prediction
                    val secondary = if (profile.hormonalBirthControl) {
                        null
                    } else {
                        FertilitySigns.fromSetting(profile.nfpMethod).secondary
                    }
                    val stats = cycleRepository.getCycleStats()
                    val typicalPeriodLength = stats?.averagePeriodLength?.roundToInt()
                        ?: profile.averagePeriodLength
                    val pmsLead = if (!activePregnancy) {
                        personalPmsLeadDays(loggedDays, stats?.cycles.orEmpty())
                    } else {
                        null
                    }

                    val targets = computePhaseJumps(
                        cycleStart = cycleStart,
                        loggedDays = loggedDays,
                        periodStarts = periodStarts,
                        prediction = prediction,
                        secondary = secondary,
                        hormonalBirthControl = profile.hormonalBirthControl,
                        activePregnancy = activePregnancy,
                        awaitingPostPregnancyPeriod = awaitingPostPregnancy,
                        typicalPeriodLength = typicalPeriodLength,
                        pmsLeadDays = pmsLead,
                        gaps = CycleHistory.gapStarts(periodStarts, profile.pregnancyRecords, today),
                    )

                    val simulated = profile.simulatedDate
                    val picked = lastPickedStage?.takeIf { (_, date) -> simulated == date }?.first
                    if (picked == null) lastPickedStage = null
                    val activeStage = picked ?: simulated?.let { date ->
                        targets.firstOrNull { it.date == date }?.stage
                    }

                    _uiState.value = PhaseJumpUiState(
                        simulatedDate = simulated,
                        activeStage = activeStage,
                        targets = targets,
                    )
                }
        }
    }

    fun jumpTo(target: PhaseJumpTarget) {
        val date = target.date ?: return
        lastPickedStage = target.stage to date
        viewModelScope.launch {
            userPrefs.updateSimulatedDate(date)
        }
    }

    fun resetSimulatedDate() {
        lastPickedStage = null
        viewModelScope.launch {
            userPrefs.updateSimulatedDate(null)
        }
    }
}

/** Developer options row that jumps "Simulated today" to any cycle stage in one tap. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PhaseJumpRow(
    enabled: Boolean = true,
    viewModel: PhaseJumpViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(false) }
    val dateFormatter = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }

    val activeTarget = uiState.activeStage?.let { stage ->
        uiState.targets.find { it.stage == stage && it.date == uiState.simulatedDate }
    }
    val subtitle = when {
        !enabled -> "Not used in partner mode"
        uiState.simulatedDate != null -> {
            val formatted = uiState.simulatedDate!!.format(dateFormatter)
            if (activeTarget != null) {
                val daySuffix = activeTarget.cycleDay?.let { ", day $it" }.orEmpty()
                "${activeTarget.stage.label} ($formatted$daySuffix)"
            } else {
                "Simulated today: $formatted"
            }
        }
        else -> "Preview a cycle stage using Simulated today"
    }

    SettingsRow(
        icon = Icons.Outlined.FastForward,
        title = "Jump to phase",
        subtitle = subtitle,
        badgeShape = MaterialShapes.Sunny,
        enabled = enabled,
        onClick = { expanded = !expanded },
        trailing = if (enabled) {
            {
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Hide phases" else "Show phases",
                )
            }
        } else {
            null
        },
        below = if (expanded && enabled) {
            {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    uiState.simulatedDate?.let { simulated ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            val label = activeTarget?.stage?.label
                            Text(
                                text = if (label != null) {
                                    "Landed on $label (${simulated.format(dateFormatter)})"
                                } else {
                                    "Simulated today: ${simulated.format(dateFormatter)}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = viewModel::resetSimulatedDate) {
                                Text("Reset")
                            }
                        }
                    }

                    uiState.targets.forEach { target ->
                        PhaseStageCard(
                            target = target,
                            isActive = target.date != null &&
                                target.date == uiState.simulatedDate &&
                                (uiState.activeStage == null || uiState.activeStage == target.stage),
                            dateFormatter = dateFormatter,
                            onClick = { viewModel.jumpTo(target) },
                        )
                    }

                    if (uiState.targets.any { it.date == null }) {
                        Text(
                            text = "Load demo cycles gives you data to play with.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun PhaseStageCard(
    target: PhaseJumpTarget,
    isActive: Boolean,
    dateFormatter: DateTimeFormatter,
    onClick: () -> Unit,
) {
    val reachable = target.date != null
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(16.dp)
    val container = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val content = if (isActive) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val supportingColor = if (isActive) {
        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = shape,
        color = container,
        contentColor = content,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (reachable) Modifier.springyPress(interaction, pressedScale = 0.98f) else Modifier)
            .clip(shape)
            .then(
                if (reachable) {
                    Modifier.clickable(interaction, ripple(), onClick = onClick)
                } else {
                    Modifier
                        .graphicsLayer { alpha = DISABLED_ALPHA }
                        .semantics(mergeDescendants = true) { disabled() }
                },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = target.stage.label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                val supporting = if (target.date != null) {
                    val dayText = target.cycleDay?.let { " · Cycle day $it" }.orEmpty()
                    "${target.date.format(dateFormatter)}$dayText"
                } else {
                    target.disabledReason.orEmpty()
                }
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = supportingColor,
                )
            }
            if (isActive) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "Active",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
