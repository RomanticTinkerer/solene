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
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.data.partner.PartnerSnapshot
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.ui.components.ExpressiveCard
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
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
    val pregnancyDays = snapshot.pregnancyDays(today)
    return if (pregnancyDays != null) pregnancyLookahead(snapshot, today, dates, pregnancyDays / 7) else cycleLookahead(snapshot, dates, today)
}

private fun pregnancyLookahead(
    snapshot: PartnerSnapshot,
    today: LocalDate,
    dates: List<LocalDate>,
    currentWeek: Int,
): PartnerLookahead {
    val asOf = snapshot.atTime().toLocalDate()
    val trimester = PregnancyDates.trimester(currentWeek)
    val weeksLeft = (40 - currentWeek).coerceAtLeast(0)
    val days = dates.map { date ->
        LookaheadDay(
            date = date,
            today = date == today,
            // currentWeek has already moved on when a week starts today, so only later days are "next week".
            // Days up to a share date ahead of this phone all count as that date, so none of them is one either.
            nextWeek = date.isAfter(maxOf(today, asOf)) && snapshot.pregnancyDays(date)!! % 7 == 0,
        )
    }
    return PartnerLookahead(
        days = days,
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
    // Once the expected day has passed, Solene doesn't know whether it came, so it marks nothing.
    val periodStart = snapshot.period?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.takeUnless { it.isBefore(today) }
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
    return PartnerLookahead(days = days)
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

internal fun cycleSummaryPhrases(today: LocalDate, days: List<LookaheadDay>): List<Phrase> {
    val fmt = dayFormat()
    val period = days.filter { it.expectedPeriod }
    val fertile = days.filter { it.fertile }
    return buildList {
        add(Phrase(res = R.string.partner_lookahead_today, args = listOf(today.format(fmt))))
        if (period.isNotEmpty()) add(spanPhrase(period, fmt, R.string.partner_lookahead_period_one, R.string.partner_lookahead_period_span))
        if (fertile.isNotEmpty()) add(spanPhrase(fertile, fmt, R.string.partner_lookahead_fertile_one, R.string.partner_lookahead_fertile_span))
    }
}

private fun spanPhrase(
    days: List<LookaheadDay>,
    fmt: DateTimeFormatter,
    one: Int,
    span: Int,
): Phrase {
    val first = days.first().date.format(fmt)
    val last = days.last().date.format(fmt)
    return if (first == last) Phrase(res = one, args = listOf(first)) else Phrase(res = span, args = listOf(first, last))
}

@StringRes
internal fun trimesterRes(trimester: Int): Int = when (trimester) {
    1 -> R.string.partner_trimester_first
    2 -> R.string.partner_trimester_second
    3 -> R.string.partner_trimester_third
    else -> R.string.partner_trimester_n
}

internal fun weeksLeftPhrase(week: Int): Phrase = when {
    week > 40 -> Phrase(res = R.string.partner_past_due_week)
    week == 40 -> Phrase(res = R.string.partner_due_this_week)
    else -> {
        val left = (40 - week).coerceAtLeast(0)
        Phrase(plural = R.plurals.partner_weeks_left, quantity = left, args = listOf(left))
    }
}

@Composable
private fun trimesterText(trimester: Int): String {
    val res = trimesterRes(trimester)
    return if (trimester in 1..3) stringResource(res) else stringResource(res, trimester)
}

@Composable
private fun lookaheadSummary(lookahead: PartnerLookahead): String {
    val week = lookahead.pregnancyWeek
    val today = lookahead.days.first().date
    if (week == null) {
        var text = ""
        for (phrase in cycleSummaryPhrases(today, lookahead.days)) text += phrase.resolve()
        return text
    }
    val fmt = dayFormat()
    val nextDates = lookahead.days.filter { it.nextWeek }.map { it.date.format(fmt) }
    val next = if (nextDates.isEmpty()) {
        ""
    } else {
        var joined = nextDates.first()
        for (date in nextDates.drop(1)) joined = stringResource(R.string.partner_date_and, joined, date)
        stringResource(R.string.partner_lookahead_next_week, joined)
    }
    return stringResource(
        R.string.partner_lookahead_pregnancy,
        week,
        trimesterText(lookahead.trimester ?: 0),
        weeksLeftPhrase(week).resolve(),
        today.format(fmt),
        next,
    )
}

/** Compact two-week strip of upcoming shared dates. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PartnerLookaheadCard(lookahead: PartnerLookahead, modifier: Modifier = Modifier) {
    val week = lookahead.pregnancyWeek
    val summary = lookaheadSummary(lookahead)
    ExpressiveCard(
        modifier = modifier.clearAndSetSemantics { contentDescription = summary },
        icon = Icons.Outlined.CalendarMonth,
        iconShape = MaterialShapes.Cookie6Sided.toShape(),
        title = if (week != null) stringResource(R.string.partner_week_number, week) else stringResource(R.string.partner_coming_up),
    ) {
        val trimester = lookahead.trimester
        val left = lookahead.weeksLeft
        if (week != null && trimester != null && left != null) {
            val trimesterName = trimesterText(trimester).replaceFirstChar { it.uppercaseChar() }
            Text(
                text = stringResource(R.string.partner_trimester_line, trimesterName, weeksLeftPhrase(week).resolve()),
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
        LegendChip(stringResource(R.string.partner_legend_today), colors.primary, ring = true)
        if (lookahead.days.any { it.expectedPeriod }) LegendChip(stringResource(R.string.partner_legend_period), colors.errorContainer)
        if (lookahead.days.any { it.fertile }) LegendChip(stringResource(R.string.partner_legend_fertile), colors.secondaryContainer)
        if (lookahead.days.any { it.nextWeek }) LegendChip(stringResource(R.string.partner_legend_next_week), colors.tertiaryContainer)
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
