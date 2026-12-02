package com.solene.app.ui.you

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.solene.app.data.healthconnect.WeightTrend
import com.solene.app.data.healthconnect.formatWeightDelta
import com.solene.app.data.healthconnect.formatWeightValue
import com.solene.app.data.healthconnect.weightUnitForLocale
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun WeightCard(trend: WeightTrend) {
    val locale = Locale.getDefault()
    val unit = weightUnitForLocale(locale)
    val dateFormat = DateTimeFormatter.ofPattern("MMM d", locale)
    val weeklyValues = trend.weeklyAveragesKg.map { kg -> kg?.let { it * unit.kgFactor } }
    val nonNullWeeks = weeklyValues.filterNotNull()

    SectionCard(title = "Weight", icon = Icons.Outlined.MonitorWeight) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Latest: ${formatWeightValue(trend.latestKg, unit, locale)} on ${trend.latestDate.format(dateFormat)}",
                style = MaterialTheme.typography.bodyMedium,
            )
            trend.change30DaysKg?.let { delta ->
                Text(
                    text = "Last 30 days: ${formatWeightDelta(delta, unit, locale)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            trend.change90DaysKg?.let { delta ->
                Text(
                    text = "Last 90 days: ${formatWeightDelta(delta, unit, locale)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            trend.changeSincePregnancyStartKg?.let { delta ->
                Text(
                    text = "Since your pregnancy started: ${formatWeightDelta(delta, unit, locale)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (nonNullWeeks.size >= 2) {
            Spacer(modifier = Modifier.height(12.dp))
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
                chartHeight = 100.dp,
            )
        }
    }
}
