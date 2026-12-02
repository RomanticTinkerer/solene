package com.solene.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.solene.app.data.pregnancy.PregnancyWeekGuide
import com.solene.app.data.pregnancy.PregnancyWeeks

/** Card on Home showing week-by-week fetal size, body changes, and browsing controls. */
@Composable
fun PregnancyWeekCard(
    currentWeek: Int,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val guide = remember(context) { runCatching { PregnancyWeeks.load(context) }.getOrNull() } ?: return
    var displayedWeek by remember(currentWeek) {
        mutableIntStateOf(currentWeek.coerceIn(PregnancyWeekGuide.MIN_WEEK, PregnancyWeekGuide.MAX_WEEK))
    }
    val entry = guide.entryForWeek(displayedWeek)
    val earlyNote = if (displayedWeek == PregnancyWeekGuide.MIN_WEEK) {
        guide.earlyNoteForWeek(currentWeek)
    } else {
        null
    }

    Card(
        modifier = modifier
            .padding(top = 12.dp)
            .fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "This week",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            earlyNote?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "Week ${entry.week}: ${entry.size}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            WeekDetailLine(label = "Baby", text = entry.baby)
            WeekDetailLine(label = "You", text = entry.you)
            entry.tip?.let { WeekDetailLine(label = "Tip", text = it) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(
                    onClick = {
                        displayedWeek = (displayedWeek - 1).coerceAtLeast(PregnancyWeekGuide.MIN_WEEK)
                    },
                    enabled = displayedWeek > PregnancyWeekGuide.MIN_WEEK,
                ) {
                    Text("Previous week")
                }
                TextButton(
                    onClick = {
                        displayedWeek = (displayedWeek + 1).coerceAtMost(PregnancyWeekGuide.MAX_WEEK)
                    },
                    enabled = displayedWeek < PregnancyWeekGuide.MAX_WEEK,
                ) {
                    Text("Next week")
                }
            }
        }
    }
}

@Composable
private fun WeekDetailLine(label: String, text: String) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                append("$label: ")
            }
            append(text)
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
