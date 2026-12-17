package com.solene.app.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import com.solene.app.R
import com.solene.app.data.pregnancy.PregnancyWeekGuide
import com.solene.app.data.pregnancy.PregnancyWeeks
import com.solene.app.ui.components.ExpressiveCard

/** Card on Home with the baby and you guide for a week, browsable a week at a time. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PregnancyWeekCard(
    currentWeek: Int,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val guide = remember(context) { runCatching { PregnancyWeeks.load(context) }.getOrNull() } ?: return
    val thisWeek = currentWeek.coerceIn(PregnancyWeekGuide.MIN_WEEK, PregnancyWeekGuide.MAX_WEEK)
    var displayedWeek by rememberSaveable(currentWeek) { mutableIntStateOf(thisWeek) }
    val entry = guide.entryForWeek(displayedWeek)

    ExpressiveCard(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        icon = Icons.Outlined.Eco,
        iconShape = MaterialShapes.Sunny.toShape(),
        overline = when {
            displayedWeek == thisWeek -> stringResource(R.string.home_this_week)
            displayedWeek < thisWeek -> stringResource(R.string.home_looking_back)
            else -> stringResource(R.string.home_coming_up)
        },
        title = stringResource(R.string.home_week_size, entry.week, stringResource(entry.size)),
    ) {
        WeekDetailLine(label = stringResource(R.string.home_baby), text = stringResource(entry.baby))
        WeekDetailLine(label = stringResource(R.string.home_you), text = stringResource(entry.you))
        entry.tip?.let { WeekDetailLine(label = stringResource(R.string.home_tip), text = stringResource(it)) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                onClick = { displayedWeek = (displayedWeek - 1).coerceAtLeast(PregnancyWeekGuide.MIN_WEEK) },
                enabled = displayedWeek > PregnancyWeekGuide.MIN_WEEK,
            ) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = stringResource(R.string.home_previous_week))
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (displayedWeek != thisWeek) {
                    TextButton(
                        onClick = { displayedWeek = thisWeek },
                        colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
                    ) {
                        Text(stringResource(R.string.home_back_to_this_week), textAlign = TextAlign.Center)
                    }
                }
            }
            FilledTonalIconButton(
                onClick = { displayedWeek = (displayedWeek + 1).coerceAtMost(PregnancyWeekGuide.MAX_WEEK) },
                enabled = displayedWeek < PregnancyWeekGuide.MAX_WEEK,
            ) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = stringResource(R.string.home_next_week))
            }
        }
    }
}

@Composable
private fun WeekDetailLine(label: String, text: String) {
    val prefix = stringResource(R.string.home_detail_label, label)
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                append(prefix)
            }
            append(text)
        },
        style = MaterialTheme.typography.bodyMedium,
    )
}
