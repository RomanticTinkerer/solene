package com.solene.app.ui.partner

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.solene.app.data.partner.PartnerSnapshot
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.ui.components.ExpressiveCard
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

private const val LOOKAHEAD_DAYS = 14
private const val PERIOD_EXTRA_DAYS = 4L

/** One day on the partner lookahead strip. Flags are only set from fields the tracker shared. */
data class LookaheadDay(
    val date: LocalDate,
    val today: Boolean = false,
    val expectedPeriod: Boolean = false,
    val fertile: Boolean = false,
    val nextWeek: Boolean = false,
)

/** Fourteen days, or null when the tracker shared nothing that lands in this stretch. */
data class PartnerLookahead(
    val days: List<LookaheadDay>,
    val summary: String,
    val pregnancyWeek: Int? = null,
    val trimester: Int? = null,
    val weeksLeft: Int? = null,
)

/**
 * Next 14 days from [today], using only fields present on [snapshot].
 * A shared pregnancy week always counts. A period or fertile window counts only when it overlaps these days.
 */
fun partnerLookahead(snapshot: PartnerSnapshot, today: LocalDate): PartnerLookahead? {
    val dates = List(LOOKAHEAD_DAYS) { today.plusDays(it.toLong()) }
    val week = snapshot.week
    return if (week != null) pregnancyLookahead(snapshot, today, dates, week) else cycleLookahead(snapshot, dates, today)
}

private fun pregnancyLookahead(
    snapshot: PartnerSnapshot,
    today: LocalDate,
    dates: List<LocalDate>,
    week: Int,
): PartnerLookahead {
    val asOf = snapshot.atTime().toLocalDate()
    val daysAgo = ChronoUnit.DAYS.between(asOf, today).coerceAtLeast(0)
    val currentWeek = week + (daysAgo / 7).toInt()
    val trimester = PregnancyDates.trimester(currentWeek)
    val weeksLeft = (40 - currentWeek).coerceAtLeast(0)
    val days = dates.map { date ->
        val sinceShared = ChronoUnit.DAYS.between(asOf, date)
        LookaheadDay(
            date = date,
            today = date == today,
            // Week already moved on currentWeek when today itself is a 7-day boundary.
            // Only later days are "next week", and a future share date (negative gap) is not one.
            nextWeek = date.isAfter(today) && sinceShared > 0 && sinceShared % 7 == 0L,
        )
    }
    return PartnerLookahead(
        days = days,
        summary = pregnancySummary(today, days, currentWeek, trimester),
        pregnancyWeek = currentWeek,
        trimester = trimester,
        weeksLeft = weeksLeft,
    )
}

private fun cycleLookahead(
    snapshot: PartnerSnapshot,
    dates: List<LocalDate>,
    today: LocalDate,
): PartnerLookahead? {
    val periodStart = snapshot.period?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val periodEnd = periodStart?.plusDays(PERIOD_EXTRA_DAYS)
    val fertile = fertileRange(snapshot)
    fun inPeriod(date: LocalDate) =
        periodStart != null && periodEnd != null && !date.isBefore(periodStart) && !date.isAfter(periodEnd)
    fun inFertile(date: LocalDate) =
        fertile != null && !date.isBefore(fertile.first) && !date.isAfter(fertile.second)
    val days = dates.map { date ->
        LookaheadDay(
            date = date,
            today = date == today,
            expectedPeriod = inPeriod(date),
            fertile = inFertile(date),
        )
    }
    if (days.none { it.expectedPeriod || it.fertile }) return null
    return PartnerLookahead(days = days, summary = cycleSummary(today, days))
}

/** Inclusive fertile range, or null when it was not shared, reversed, or cannot be read. */
internal fun fertileRange(snapshot: PartnerSnapshot): Pair<LocalDate, LocalDate>? {
    val raw = snapshot.fertile?.takeIf { it.size == 2 } ?: return null
    val start = runCatching { LocalDate.parse(raw[0]) }.getOrNull() ?: return null
    val end = runCatching { LocalDate.parse(raw[1]) }.getOrNull() ?: return null
    if (end.isBefore(start)) return null
    return start to end
}

private fun dayFormat() = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

private fun span(days: List<LookaheadDay>, fmt: DateTimeFormatter): String {
    val first = days.first().date.format(fmt)
    val last = days.last().date.format(fmt)
    return if (first == last) first else "$first to $last"
}

private fun cycleSummary(today: LocalDate, days: List<LookaheadDay>): String {
    val fmt = dayFormat()
    val period = days.filter { it.expectedPeriod }
    val fertile = days.filter { it.fertile }
    return buildString {
        append("Coming up. Today is ${today.format(fmt)}.")
        if (period.isNotEmpty()) append(" Expected period, estimate, ${span(period, fmt)}.")
        if (fertile.isNotEmpty()) append(" Fertile window ${span(fertile, fmt)}.")
    }
}

private fun pregnancySummary(
    today: LocalDate,
    days: List<LookaheadDay>,
    week: Int,
    trimester: Int,
): String {
    val fmt = dayFormat()
    val rolls = days.filter { it.nextWeek }
    val next = if (rolls.isEmpty()) {
        ""
    } else {
        " Next pregnancy week on ${rolls.joinToString(" and ") { it.date.format(fmt) }}."
    }
    return "Week $week, ${trimesterPhrase(trimester)}, ${weeksLeftNote(week)}. Today is ${today.format(fmt)}.$next"
}

private fun trimesterPhrase(trimester: Int) = when (trimester) {
    1 -> "first trimester"
    2 -> "second trimester"
    3 -> "third trimester"
    else -> "trimester $trimester"
}

private fun weeksLeftNote(week: Int) = when {
    week > 40 -> "past the due week"
    week == 40 -> "due this week"
    else -> {
        val left = (40 - week).coerceAtLeast(0)
        "about $left ${if (left == 1) "week" else "weeks"} left"
    }
}

/** Compact two-week strip of upcoming shared dates. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PartnerLookaheadCard(lookahead: PartnerLookahead, modifier: Modifier = Modifier) {
    val week = lookahead.pregnancyWeek
    ExpressiveCard(
        modifier = modifier.clearAndSetSemantics { contentDescription = lookahead.summary },
        icon = Icons.Outlined.CalendarMonth,
        iconShape = MaterialShapes.Cookie6Sided.toShape(),
        title = if (week != null) "Week $week" else "Coming up",
    ) {
        val trimester = lookahead.trimester
        val left = lookahead.weeksLeft
        if (week != null && trimester != null && left != null) {
            Text(
                text = "${trimesterPhrase(trimester).replaceFirstChar { it.uppercaseChar() }}, ${weeksLeftNote(week)}.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LookaheadGrid(lookahead.days)
        LookaheadLegend(lookahead)
    }
}

@Composable
private fun LookaheadGrid(days: List<LookaheadDay>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            days.take(7).forEach { day ->
                Text(
                    text = day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        DayRow(days.take(7))
        DayRow(days.drop(7))
    }
}

@Composable
private fun DayRow(days: List<LookaheadDay>) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        days.forEach { day ->
            val (bg, fg) = when {
                day.expectedPeriod -> colors.errorContainer to colors.onErrorContainer
                day.fertile -> colors.secondaryContainer to colors.onSecondaryContainer
                day.nextWeek -> colors.tertiaryContainer to colors.onTertiaryContainer
                else -> colors.surfaceContainerHighest to colors.onSurface
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .aspectRatio(1f)
                    .background(bg, CircleShape)
                    .then(if (day.today) Modifier.border(2.dp, colors.primary, CircleShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = day.date.dayOfMonth.toString(),
                    color = fg,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (day.today) FontWeight.Bold else FontWeight.Medium,
                )
                if (day.expectedPeriod && day.fertile) {
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 3.dp)
                            .size(4.dp)
                            .background(colors.secondary, CircleShape),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LookaheadLegend(lookahead: PartnerLookahead) {
    val colors = MaterialTheme.colorScheme
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LegendChip("Today", colors.primary, ring = true)
        if (lookahead.days.any { it.expectedPeriod }) LegendChip("Expected period", colors.errorContainer)
        if (lookahead.days.any { it.fertile }) LegendChip("Fertile window", colors.secondaryContainer)
        if (lookahead.days.any { it.nextWeek }) LegendChip("Next pregnancy week", colors.tertiaryContainer)
    }
}

@Composable
private fun LegendChip(label: String, color: Color, ring: Boolean = false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .size(10.dp)
                .then(
                    if (ring) Modifier.border(2.dp, color, CircleShape)
                    else Modifier.background(color, CircleShape),
                ),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
