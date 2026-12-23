package com.solene.app.ui.stats

import androidx.compose.foundation.background
import androidx.compose.ui.res.stringResource
import com.solene.app.R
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
            text = stringResource(R.string.stats_time_range),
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
                text = stringResource(
                    if (range == TimeRange.ALL_TIME) R.string.stats_no_cycles else R.string.stats_no_cycles_range,
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (range == TimeRange.ALL_TIME) {
                    stringResource(R.string.stats_no_cycles_help)
                } else {
                    stringResource(R.string.stats_no_cycles_range_help, (range.months ?: 0L).toInt())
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
                    text = stringResource(R.string.stats_cycle_details),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            StatRow(
                label = stringResource(R.string.stats_shortest),
                value = stringResource(R.string.stats_days_value, stats.minimumCycleLength),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            StatRow(
                label = stringResource(R.string.stats_longest),
                value = stringResource(R.string.stats_days_value, stats.maximumCycleLength),
            )
            if (stats.numberOfCycles >= 2) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                StatRow(
                    label = stringResource(R.string.stats_std_dev),
                    value = stringResource(R.string.stats_std_dev_value, stats.standardDeviation),
                )
            }
            stats.averagePeriodLength?.let {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                StatRow(
                    label = stringResource(R.string.stats_average_period),
                    value = stringResource(R.string.stats_average_days_value, "$it"),
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            StatRow(label = stringResource(R.string.stats_cycles_counted), value = "${stats.numberOfCycles}")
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
                    text = stringResource(R.string.stats_prediction),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = stringResource(R.string.stats_within_two, backtest.withinTwoDays, backtest.checks.size),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.stats_off_by, backtest.meanAbsoluteError),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (backtest.policy) {
                PredictionPolicy.PREFER_MODEL -> stringResource(R.string.stats_using_model)
                PredictionPolicy.PREFER_MEAN -> stringResource(R.string.stats_using_average)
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
    val formatter = DateTimeFormatter.ofPattern(stringResource(R.string.stats_date_pattern))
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
                        text = stringResource(R.string.stats_cycles),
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
                            label = stringResource(R.string.stats_period),
                        )
                        LegendPill(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            label = stringResource(R.string.stats_cycle),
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
                    if (cycle.enteredAtSetup) append(stringResource(R.string.stats_entered_setup))
                    append(stringResource(R.string.stats_length_days, cycle.length))
                    if (periodDays != null) append(stringResource(R.string.stats_period_days, periodDays))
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
                                stringResource(R.string.stats_setup_date, cycle.start.format(formatter))
                            } else {
                                cycle.start.format(formatter)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        Text(
                            text = if (periodDays != null) {
                                stringResource(R.string.stats_bar_with_period, cycle.length, periodDays)
                            } else {
                                stringResource(R.string.stats_bar_length, cycle.length)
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
