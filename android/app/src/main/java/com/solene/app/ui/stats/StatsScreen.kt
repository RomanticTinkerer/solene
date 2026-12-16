package com.solene.app.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.data.prediction.PredictionBacktest
import com.solene.app.data.prediction.PredictionPolicy
import com.solene.app.domain.model.CompletedCycle
import com.solene.app.domain.model.CycleStats
import com.solene.app.ui.components.SoleneWavyLoader
import com.solene.app.ui.components.StatRow
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Stats screen for cycle length and pattern summaries.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StatsScreen(
    viewModel: StatsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    if (uiState.isLoading) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            SoleneWavyLoader()
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Text(
            text = "Time range",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(8.dp))

        TimeRangeSelector(
            selected = uiState.selectedTimeRange,
            onSelect = { viewModel.selectTimeRange(it) },
        )

        Spacer(modifier = Modifier.height(24.dp))

        CycleChangesCard(uiState.cycleChanges)
        uiState.nfpCycles?.let {
            NfpCycleChartCard(
                cycles = it,
                temperatureUnit = uiState.temperatureUnit,
                modifier = Modifier.padding(bottom = 20.dp),
            )
        }
        val stats = uiState.stats
        if (stats == null) {
            EmptyStats(range = uiState.selectedTimeRange)
        } else {
            StatBubblesRow(stats)
            Spacer(modifier = Modifier.height(20.dp))
            DetailsCard(stats)
            Spacer(modifier = Modifier.height(20.dp))
            uiState.backtest?.takeIf { it.checks.size >= PredictionBacktest.MIN_CHECKS_TO_SHOW }?.let {
                AccuracyCard(it)
                Spacer(modifier = Modifier.height(20.dp))
            }
            CyclesCard(
                cycles = stats.cycles,
                periodLengths = uiState.periodLengths,
            )
            uiState.patterns?.let {
                SymptomPatternsCard(
                    patterns = it,
                    modifier = Modifier.padding(top = 20.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyStats(range: TimeRange) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            StatsShapeIcon(
                icon = Icons.Outlined.Analytics,
                shape = MaterialShapes.Ghostish.toShape(),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                size = 64.dp,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = if (range == TimeRange.ALL_TIME) "No completed cycles yet" else "No cycles in this range",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (range == TimeRange.ALL_TIME) {
                    "A cycle is complete once the next period starts. Log bleeding when it does and your stats appear here."
                } else {
                    "No cycle started in the last ${range.months} months. Try a longer range."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DetailsCard(stats: CycleStats) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatsShapeIcon(
                    icon = Icons.Outlined.Analytics,
                    shape = MaterialShapes.Gem.toShape(),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text = "Cycle details",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            StatRow(label = "Shortest cycle", value = "${stats.minimumCycleLength} days")
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            StatRow(label = "Longest cycle", value = "${stats.maximumCycleLength} days")
            if (stats.numberOfCycles >= 2) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                StatRow(label = "Standard deviation", value = "±${stats.standardDeviation} days")
            }
            stats.averagePeriodLength?.let {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                StatRow(label = "Average period", value = "$it days")
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            StatRow(label = "Cycles counted", value = "${stats.numberOfCycles}")
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AccuracyCard(backtest: PredictionBacktest) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatsShapeIcon(
                    icon = Icons.Outlined.AutoGraph,
                    shape = MaterialShapes.VerySunny.toShape(),
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Text(
                    text = "Prediction accuracy",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = "Estimates were within 2 days for ${backtest.withinTwoDays} of your last ${backtest.checks.size} cycles",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Off by %.1f days on average".format(backtest.meanAbsoluteError),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (backtest.policy) {
                PredictionPolicy.PREFER_MODEL -> "Now using the on-device model. It was closer than your own average."
                PredictionPolicy.PREFER_MEAN -> "Now using your own average. It was closer than the on-device model."
                PredictionPolicy.AUTO -> null
            }?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CyclesCard(
    cycles: List<CompletedCycle>,
    periodLengths: Map<LocalDate, Int>,
) {
    val longest = cycles.maxOfOrNull { it.length }?.takeIf { it > 0 } ?: return
    val formatter = DateTimeFormatter.ofPattern("MMM d, yyyy")
    val hasAnyPeriodPortion = cycles.any { !it.enteredAtSetup && (periodLengths[it.start] ?: 0) > 0 }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    StatsShapeIcon(
                        icon = Icons.Outlined.Timeline,
                        shape = MaterialShapes.Pill.toShape(),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = "Cycles",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (hasAnyPeriodPortion) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LegendPill(
                            color = MaterialTheme.colorScheme.primary,
                            label = "Period",
                        )
                        LegendPill(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            label = "Cycle",
                        )
                    }
                }
            }

            cycles.asReversed().forEach { cycle ->
                val periodDays = if (cycle.enteredAtSetup) null else periodLengths[cycle.start]
                val totalFraction = (cycle.length.toFloat() / longest).coerceIn(0.08f, 1f)
                val periodFraction = if (periodDays != null && cycle.length > 0) {
                    (periodDays.toFloat() / cycle.length).coerceIn(0.08f, 1f)
                } else {
                    0f
                }
                val barTrackColor = if (cycle.enteredAtSetup) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                }
                val barPeriodColor = MaterialTheme.colorScheme.primary
                val description = buildString {
                    append(cycle.start.format(formatter))
                    if (cycle.enteredAtSetup) append(", entered at setup")
                    append(", ${cycle.length} days")
                    if (periodDays != null) append(", $periodDays day period")
                }

                Column(
                    modifier = Modifier.semantics(mergeDescendants = true) {
                        contentDescription = description
                    },
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (cycle.enteredAtSetup) {
                                "~${cycle.start.format(formatter)} · entered at setup"
                            } else {
                                cycle.start.format(formatter)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        Text(
                            text = if (periodDays != null) {
                                "${cycle.length}d (${periodDays}d period)"
                            } else {
                                "${cycle.length} days"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(totalFraction)
                            .height(14.dp)
                            .clip(RoundedCornerShape(percent = 50))
                            .background(barTrackColor),
                    ) {
                        if (periodFraction > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(periodFraction)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(percent = 50))
                                    .background(barPeriodColor),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendPill(
    color: androidx.compose.ui.graphics.Color,
    label: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
