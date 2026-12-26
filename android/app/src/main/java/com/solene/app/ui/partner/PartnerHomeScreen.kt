package com.solene.app.ui.partner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PeopleAlt
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.R
import com.solene.app.data.partner.PartnerSnapshot
import com.solene.app.data.partner.PartnerTip
import com.solene.app.data.partner.partnerTips
import com.solene.app.ui.components.ExpressiveCard
import com.solene.app.ui.components.SoleneButtonLarge
import com.solene.app.ui.components.SoleneWavyLoader
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** Home in partner mode: what the tracker last shared, read only. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PartnerHomeScreen(onOpenPartner: (PartnerFocus) -> Unit, viewModel: PartnerViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    if (!state.loaded) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { SoleneWavyLoader() }
        return
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val latest = state.latest
        val today = state.today
        val name = state.settings.partnerName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.partner_your_partner)
        if (latest == null) {
            EmptyPartnerCard(paired = state.settings.paired, name = state.settings.partnerLabel, onOpenPartner = onOpenPartner)
        } else if (latest.nothingToShow) {
            ExpressiveCard(
                icon = Icons.Outlined.PeopleAlt,
                iconShape = MaterialShapes.Flower.toShape(),
                overline = name,
                title = stringResource(R.string.partner_nothing_now),
            )
        } else {
            SharedCycleCard(name, latest, today)
            partnerLookahead(latest, today)?.let { PartnerLookaheadCard(it) }
            PartnerTipsCard(tipsFor(latest, today))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyPartnerCard(paired: Boolean, name: String, onOpenPartner: (PartnerFocus) -> Unit) {
    ExpressiveCard(
        icon = Icons.Outlined.PeopleAlt,
        iconShape = MaterialShapes.Flower.toShape(),
        title = stringResource(R.string.partner_nothing_shared),
    ) {
        Text(
            if (paired) {
                stringResource(R.string.partner_ask_share, name)
            } else {
                stringResource(R.string.partner_pair_first_body)
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        SoleneButtonLarge(onClick = { onOpenPartner(if (paired) PartnerFocus.CODE else PartnerFocus.PAIRING) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (paired) stringResource(R.string.partner_add_update) else stringResource(R.string.partner_set_up_pairing))
        }
    }
}

/**
 * The tracker's `at` gives the "as of" date, this phone's clock gives "days ago".
 * Cycle day moves on with the date; the phase stays as it was on that date.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SharedCycleCard(name: String, snapshot: PartnerSnapshot, today: LocalDate) {
    val asOf = snapshot.atTime().toLocalDate()
    val daysAgo = partnerDaysSinceShare(asOf, today)
    val fmt = DateTimeFormatter.ofPattern("d MMM")
    val asOfText = asOf.format(fmt)
    ExpressiveCard(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        icon = Icons.Outlined.FavoriteBorder,
        iconShape = MaterialShapes.Cookie9Sided.toShape(),
        overline = name,
        title = snapshot.pregnancyDays(today)?.let {
            stringResource(R.string.partner_week_of_pregnancy, it / 7)
        } ?: stringResource(R.string.partner_cycle_day, snapshot.day + daysAgo),
    ) {
        snapshot.bleeding?.takeIf { it }?.let { Line(partnerBleedingLine(asOf, today).resolve()) }
        snapshot.phase?.let { Line(stringResource(R.string.partner_phase_on, asOfText, phaseLabel(it))) }
        snapshot.period?.let { raw ->
            val period = runCatching { LocalDate.parse(raw) }.getOrNull() ?: return@let
            val days = ChronoUnit.DAYS.between(today, period)
            Line(
                when {
                    days > 1 -> stringResource(R.string.partner_next_period_in_days, days, period.format(fmt))
                    days == 1L -> stringResource(R.string.partner_next_period_tomorrow)
                    days == 0L -> stringResource(R.string.partner_next_period_today)
                    else -> stringResource(R.string.partner_period_was_expected, period.format(fmt))
                },
            )
        }
        // Once its last day is over the line says nothing useful any more.
        fertileRange(snapshot)?.takeUnless { it.second.isBefore(today) }?.let { (start, end) ->
            Line(stringResource(R.string.partner_fertile_window_range, start.format(fmt), end.format(fmt)))
        }
        snapshot.symptoms?.takeIf { it.isNotEmpty() }?.let {
            Line(stringResource(R.string.partner_logged_on, asOfText, it.joinToString(", ")))
        }
        Text(
            text = partnerAsOfCaption(asOf, today).resolve(),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** Tips from the snapshot moved on to [today]. Bleeding and symptoms only count on the day they were shared. */
private fun tipsFor(snapshot: PartnerSnapshot, today: LocalDate): List<PartnerTip> {
    val asOf = snapshot.atTime().toLocalDate()
    val daysAgo = partnerDaysSinceShare(asOf, today)
    // A share dated ahead of this phone is clock skew, not "today".
    val sameDay = asOf == today
    return partnerTips(
        onPeriod = sameDay && snapshot.bleeding == true,
        cycleDay = (snapshot.day + daysAgo).toInt(),
        phase = snapshot.phase?.takeIf { sameDay },
        daysUntilPeriod = snapshot.period?.let { runCatching { ChronoUnit.DAYS.between(today, LocalDate.parse(it)).toInt() }.getOrNull() },
        symptoms = snapshot.symptoms?.takeIf { sameDay }.orEmpty().toSet(),
        pregnancyWeek = snapshot.pregnancyDays(today)?.let { it / 7 },
        today = today,
    )
}

@Composable
private fun Line(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun phaseLabel(phase: Int) = when (phase) {
    1 -> stringResource(R.string.partner_phase_early)
    2 -> stringResource(R.string.partner_phase_fertile)
    else -> stringResource(R.string.partner_phase_after)
}

/** How far the share has moved on, or 0 when this phone's clock is behind the tracker. */
internal fun partnerDaysSinceShare(asOf: LocalDate, today: LocalDate): Long =
    ChronoUnit.DAYS.between(asOf, today).coerceAtLeast(0)

internal fun partnerAsOfCaption(asOf: LocalDate, today: LocalDate): Phrase {
    val days = ChronoUnit.DAYS.between(asOf, today)
    val date = asOf.format(DateTimeFormatter.ofPattern("d MMM"))
    return when {
        days > 0 -> Phrase(
            plural = R.plurals.partner_as_of_days_ago,
            quantity = days.toInt(),
            args = listOf(date, days.toInt()),
        )
        days == 0L -> Phrase(res = R.string.partner_as_of_today, args = listOf(date))
        else -> Phrase(
            plural = R.plurals.partner_as_of_days_ahead,
            quantity = (-days).toInt(),
            args = listOf(date, (-days).toInt()),
        )
    }
}

internal fun partnerBleedingLine(asOf: LocalDate, today: LocalDate): Phrase {
    val date = asOf.format(DateTimeFormatter.ofPattern("d MMM"))
    return when {
        asOf == today -> Phrase(res = R.string.partner_on_period_today)
        asOf.isAfter(today) -> Phrase(res = R.string.partner_on_period_on_date, args = listOf(date))
        else -> Phrase(res = R.string.partner_was_on_period, args = listOf(date))
    }
}
