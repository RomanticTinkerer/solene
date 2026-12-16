package com.solene.app.ui.you

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.solene.app.data.healthconnect.WeightTrend
import com.solene.app.data.healthconnect.WeightUnit
import com.solene.app.data.healthconnect.formatWeightDelta
import com.solene.app.domain.model.BodyUnit
import com.solene.app.domain.model.formatWeight
import com.solene.app.domain.model.kgToLbs
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WeightCard(
    trend: WeightTrend,
    showPregnancy: Boolean = true,
    bodyUnit: BodyUnit = BodyUnit.METRIC,
) {
    val locale = Locale.getDefault()
    val unit = when (bodyUnit) {
        BodyUnit.METRIC -> WeightUnit.KG
        BodyUnit.IMPERIAL -> WeightUnit.LB
    }
    val dateFormat = DateTimeFormatter.ofPattern("MMM d", locale)
    val weeklyValues = trend.weeklyAveragesKg.map { kg ->
        kg?.let { if (bodyUnit == BodyUnit.IMPERIAL) kgToLbs(it.toFloat()).toDouble() else it }
    }
    val nonNullWeeks = weeklyValues.filterNotNull()

    SectionCard(
        title = "Weight",
        icon = Icons.Outlined.MonitorWeight,
        badgeShape = MaterialShapes.Cookie6Sided.toShape(),
        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        badgeContainerColor = MaterialTheme.colorScheme.tertiary,
        badgeContentColor = MaterialTheme.colorScheme.onTertiary,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Latest: ${formatWeight(trend.latestKg.toFloat(), bodyUnit)} on ${trend.latestDate.format(dateFormat)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            trend.change30DaysKg?.let { delta ->
                Text(
                    text = "Last 30 days: ${formatWeightDelta(delta, unit, locale)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                )
            }
            trend.change90DaysKg?.let { delta ->
                Text(
                    text = "Last 90 days: ${formatWeightDelta(delta, unit, locale)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                )
            }
            if (showPregnancy) {
                trend.changeSincePregnancyStartKg?.let { delta ->
                    Text(
                        text = "Since your pregnancy started: ${formatWeightDelta(delta, unit, locale)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                    )
                }
            }
        }
        if (nonNullWeeks.size >= 2) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    LineTrendChart(
                        values = weeklyValues,
                        baseline = null,
                        minPadding = 0.5,
                        formatAxis = { String.format(locale, "%.1f", it) },
                        xStartLabel = "12 weeks ago",
                        xEndLabel = "Latest",
                        description = "Weekly average weight in ${unit.label} over the last 12 weeks. " +
                            "Lowest ${String.format(locale, "%.1f", nonNullWeeks.min())}, " +
                            "highest ${String.format(locale, "%.1f", nonNullWeeks.max())} ${unit.label}.",
                        chartHeight = 110.dp,
                        strokeColor = MaterialTheme.colorScheme.tertiary,
                        fillColor = MaterialTheme.colorScheme.tertiaryContainer,
                    )
                }
            }
        }
    }
}
