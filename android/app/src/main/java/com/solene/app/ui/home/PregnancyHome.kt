package com.solene.app.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.PregnantWoman
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.data.pregnancy.BodyParams
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.text.resText
import com.solene.app.ui.components.HeroBlob
import com.solene.app.ui.components.WavyProgressRing
import com.solene.app.ui.pregnancy.BellyDotMatrix
import com.solene.app.ui.settings.SettingsRow
import com.solene.app.ui.settings.SettingsSection
import com.solene.app.ui.settings.Tone
import com.solene.app.ui.theme.contrast
import com.solene.app.ui.theme.shapeColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * The bump on a slowly turning blob, ringed by a wave that fills over the 40 weeks,
 * with the week and day, the trimester and the days left under it. Tapping the bump
 * opens the bump view.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PregnancyHero(
    age: PregnancyDates.GestationalAge?,
    trimester: Int?,
    progress: Float,
    daysUntilDue: Int?,
    bodyParams: BodyParams,
    onOpenBelly: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val week = age?.weeks ?: 0
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // Shrinks on a narrow phone instead of pushing past the screen edge.
        Box(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .fillMaxWidth()
                .aspectRatio(1f),
            contentAlignment = Alignment.Center,
        ) {
            val (blob, onBlob) = shapeColors(colors.primaryContainer, colors.onPrimaryContainer)
            val ink = if (contrast(colors.primary, blob) >= 3.0) colors.primary else onBlob
            HeroBlob(modifier = Modifier.fillMaxSize(), color = blob)
            WavyProgressRing(
                progress = progress,
                modifier = Modifier.fillMaxSize(0.86f),
                color = ink,
                trackColor = onBlob.copy(alpha = 0.24f),
                stateDescription = stringResource(R.string.home_week_of_40, week),
            ) {
                BellyDotMatrix(
                    week = week,
                    params = bodyParams,
                    color = ink,
                    modifier = Modifier
                        .fillMaxSize(0.8f)
                        .clip(CircleShape)
                        .clickable(onClickLabel = stringResource(R.string.home_open_bump), role = Role.Button, onClick = onOpenBelly),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = age?.format()?.let { resText(it) } ?: stringResource(R.string.home_before_week_0),
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.ExtraBold,
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(12.dp))
        // Chips wrap under each other at big font sizes instead of squeezing.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            trimester?.let { HeroChip(trimesterText(it), colors.secondaryContainer, colors.onSecondaryContainer) }
            daysUntilDue?.let { HeroChip(daysToGoText(it), colors.tertiary, colors.onTertiary, Icons.Outlined.Event) }
        }
    }
}

@Composable
private fun HeroChip(text: String, container: Color, content: Color, icon: ImageVector? = null) {
    Surface(shape = RoundedCornerShape(percent = 50), color = container, contentColor = content) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon?.let {
                Icon(it, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun trimesterText(trimester: Int) = when (trimester) {
    1 -> stringResource(R.string.home_trimester_first)
    2 -> stringResource(R.string.home_trimester_second)
    else -> stringResource(R.string.home_trimester_third)
}

@Composable
private fun daysToGoText(days: Int) = when {
    days > 0 -> pluralStringResource(R.plurals.home_days_to_go, days, days)
    days == 0 -> stringResource(R.string.home_due_today)
    else -> pluralStringResource(R.plurals.home_days_past_due, -days, -days)
}

/** Kick counter, contraction timer, appointments and the bump view as one connected group. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PregnancyTools(
    onOpenKickCounter: () -> Unit,
    onOpenContractions: () -> Unit,
    onOpenBelly: () -> Unit,
    onOpenAppointments: () -> Unit,
) {
    SettingsSection(title = stringResource(R.string.home_tools), tone = Tone.Cycle, modifier = Modifier.fillMaxWidth()) {
        SettingsRow(
            icon = Icons.Outlined.CalendarMonth,
            title = stringResource(R.string.home_appointments),
            subtitle = stringResource(R.string.home_appointments_subtitle),
            badgeShape = MaterialShapes.Cookie4Sided,
            onClick = onOpenAppointments,
            trailing = { RowChevron() },
        )
        SettingsRow(
            icon = Icons.Outlined.ChildCare,
            title = stringResource(R.string.home_kick_counter),
            subtitle = stringResource(R.string.home_kick_counter_subtitle),
            badgeShape = MaterialShapes.Cookie9Sided,
            onClick = onOpenKickCounter,
            trailing = { RowChevron() },
        )
        SettingsRow(
            icon = Icons.Outlined.Timer,
            title = stringResource(R.string.home_contraction_timer),
            subtitle = stringResource(R.string.home_contraction_timer_subtitle),
            badgeShape = MaterialShapes.Pill,
            onClick = onOpenContractions,
            trailing = { RowChevron() },
        )
        SettingsRow(
            icon = Icons.Outlined.PregnantWoman,
            title = stringResource(R.string.home_your_bump),
            subtitle = stringResource(R.string.home_your_bump_subtitle),
            badgeShape = MaterialShapes.Flower,
            onClick = onOpenBelly,
            trailing = { RowChevron() },
        )
    }
}

/** The estimated due date with a way to change it, and the estimate note under it. */
@Composable
internal fun PregnancyDueDate(dueDate: LocalDate, onUpdateDueDate: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingsSection(title = stringResource(R.string.home_due_date), tone = Tone.Tertiary, modifier = Modifier.fillMaxWidth()) {
            SettingsRow(
                icon = Icons.Outlined.Event,
                title = dueDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                subtitle = stringResource(R.string.home_estimated_due_date),
            )
            SettingsRow(
                icon = Icons.Outlined.EditCalendar,
                title = stringResource(R.string.home_update_due_date),
                subtitle = stringResource(R.string.home_update_due_date_subtitle),
                onClick = onUpdateDueDate,
                trailing = { RowChevron() },
            )
        }
        Text(
            text = stringResource(R.string.home_due_date_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
    }
}

/** Quiet way out of pregnancy mode, kept at the very bottom of Home. */
@Composable
internal fun EndPregnancySection(onEnd: () -> Unit) {
    SettingsSection(title = stringResource(R.string.home_pregnancy_mode), tone = Tone.Neutral, modifier = Modifier.fillMaxWidth()) {
        SettingsRow(
            icon = Icons.AutoMirrored.Outlined.Logout,
            title = stringResource(R.string.home_end_pregnancy),
            subtitle = stringResource(R.string.home_end_pregnancy_subtitle),
            onClick = onEnd,
            trailing = { RowChevron() },
        )
    }
}

@Composable
private fun RowChevron() {
    Icon(
        Icons.AutoMirrored.Outlined.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
