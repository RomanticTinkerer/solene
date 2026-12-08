package com.solene.app.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.solene.app.data.pregnancy.BodyParams
import com.solene.app.data.pregnancy.PregnancyWeekGuide
import com.solene.app.data.pregnancy.PregnancyWeeks
import com.solene.app.ui.components.ExpressiveCard
import com.solene.app.ui.pregnancy.BellyDotMatrix

/** Card on Home showing week-by-week fetal size, body changes, and browsing controls. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun PregnancyWeekCard(
    currentWeek: Int,
    bodyParams: BodyParams,
    onOpenBelly: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val guide = remember(context) { runCatching { PregnancyWeeks.load(context) }.getOrNull() } ?: return
    var displayedWeek by rememberSaveable(currentWeek) {
        mutableIntStateOf(currentWeek.coerceIn(PregnancyWeekGuide.MIN_WEEK, PregnancyWeekGuide.MAX_WEEK))
    }
    val entry = guide.entryForWeek(displayedWeek)
    val earlyNote = if (displayedWeek == PregnancyWeekGuide.MIN_WEEK) {
        guide.earlyNoteForWeek(currentWeek)
    } else {
        null
    }

    ExpressiveCard(
        modifier = modifier.padding(top = 12.dp),
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        icon = Icons.Outlined.Eco,
        iconShape = MaterialShapes.Sunny.toShape(),
        overline = "This week",
        title = "Week ${entry.week}: ${entry.size}",
    ) {
        earlyNote?.let { note ->
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BellyDotMatrix(
                week = displayedWeek,
                params = bodyParams,
                modifier = Modifier
                    .size(88.dp)
                    .clip(MaterialTheme.shapes.large)
                    .clickable(onClickLabel = "Open bump view", role = Role.Button, onClick = onOpenBelly),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WeekDetailLine(label = "Baby", text = entry.baby)
                WeekDetailLine(label = "You", text = entry.you)
            }
        }
        entry.tip?.let { WeekDetailLine(label = "Tip", text = it) }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(
                onClick = {
                    displayedWeek = (displayedWeek - 1).coerceAtLeast(PregnancyWeekGuide.MIN_WEEK)
                },
                enabled = displayedWeek > PregnancyWeekGuide.MIN_WEEK,
                colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
            ) {
                Text("Previous week")
            }
            TextButton(
                onClick = {
                    displayedWeek = (displayedWeek + 1).coerceAtMost(PregnancyWeekGuide.MAX_WEEK)
                },
                enabled = displayedWeek < PregnancyWeekGuide.MAX_WEEK,
                colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
            ) {
                Text("Next week")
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
    )
}
