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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
@Composable
fun PartnerHomeScreen(onOpenPartner: () -> Unit, viewModel: PartnerViewModel = hiltViewModel()) {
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
        if (latest == null) {
            EmptyPartnerCard(paired = state.settings.paired, name = state.settings.partnerLabel, onOpenPartner = onOpenPartner)
        } else {
            SharedCycleCard(state.settings.partnerName?.takeIf { it.isNotBlank() } ?: "Your partner", latest, today)
            partnerLookahead(latest, today)?.let { PartnerLookaheadCard(it) }
            PartnerTipsCard(tipsFor(latest, today))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyPartnerCard(paired: Boolean, name: String, onOpenPartner: () -> Unit) {
    ExpressiveCard(
        icon = Icons.Outlined.PeopleAlt,
        iconShape = MaterialShapes.Flower.toShape(),
        title = "Nothing shared yet",
    ) {
        Text(
            if (paired) {
                "Ask $name to tap Share update in their Solene, then scan or paste the code they send."
            } else {
                "Pair with your partner first. Each of you adds the other's pairing code, once."
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        SoleneButtonLarge(onClick = onOpenPartner, modifier = Modifier.fillMaxWidth()) {
            Text(if (paired) "Add an update" else "Set up pairing")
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
    val daysAgo = ChronoUnit.DAYS.between(asOf, today).coerceAtLeast(0)
    val fmt = DateTimeFormatter.ofPattern("d MMM")
    val asOfText = asOf.format(fmt)
    ExpressiveCard(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        icon = Icons.Outlined.FavoriteBorder,
        iconShape = MaterialShapes.Cookie9Sided.toShape(),
        overline = name,
        title = snapshot.week?.let { "Week ${it + daysAgo / 7} of pregnancy" } ?: "Cycle day ${snapshot.day + daysAgo}",
    ) {
        snapshot.bleeding?.takeIf { it }?.let {
            Line(if (daysAgo == 0L) "On their period today" else "Was on their period on $asOfText")
        }
        snapshot.phase?.let { Line("Phase on $asOfText: ${phaseLabel(it)}") }
        snapshot.period?.let { raw ->
            val period = runCatching { LocalDate.parse(raw) }.getOrNull() ?: return@let
            val days = ChronoUnit.DAYS.between(today, period)
            Line(
                when {
                    days > 1 -> "Next period in about $days days (${period.format(fmt)})"
                    days == 1L -> "Next period expected tomorrow"
                    days == 0L -> "Next period expected today"
                    else -> "Period was expected ${period.format(fmt)}"
                },
            )
        }
        snapshot.fertile?.takeIf { it.size == 2 }?.let { (start, end) ->
            runCatching { "Fertile window ${LocalDate.parse(start).format(fmt)} to ${LocalDate.parse(end).format(fmt)}" }
                .getOrNull()?.let { Line(it) }
        }
        snapshot.symptoms?.takeIf { it.isNotEmpty() }?.let { Line("Logged on $asOfText: ${it.joinToString(", ")}") }
        Text(
            text = "As of $asOfText, " + when (daysAgo) {
                0L -> "today"
                1L -> "1 day ago"
                else -> "$daysAgo days ago"
            },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** Tips from the snapshot moved on to [today]. Bleeding and symptoms only count on the day they were shared. */
private fun tipsFor(snapshot: PartnerSnapshot, today: LocalDate): List<PartnerTip> {
    val daysAgo = ChronoUnit.DAYS.between(snapshot.atTime().toLocalDate(), today).coerceAtLeast(0)
    val sameDay = daysAgo == 0L
    return partnerTips(
        onPeriod = sameDay && snapshot.bleeding == true,
        cycleDay = (snapshot.day + daysAgo).toInt(),
        phase = snapshot.phase?.takeIf { sameDay },
        daysUntilPeriod = snapshot.period?.let { runCatching { ChronoUnit.DAYS.between(today, LocalDate.parse(it)).toInt() }.getOrNull() },
        symptoms = snapshot.symptoms?.takeIf { sameDay }.orEmpty().toSet(),
        pregnancyWeek = snapshot.week?.let { (it + daysAgo / 7).toInt() },
        today = today,
    )
}

@Composable
private fun Line(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge)
}

private fun phaseLabel(phase: Int) = when (phase) {
    1 -> "early cycle, before the fertile days"
    2 -> "fertile days"
    else -> "after ovulation"
}
