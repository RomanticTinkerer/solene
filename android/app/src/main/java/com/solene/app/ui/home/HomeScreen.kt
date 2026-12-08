package com.solene.app.ui.home

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.PeopleAlt
import androidx.compose.material.icons.outlined.PregnantWoman
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.domain.model.FertilityStatus
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import com.solene.app.notifications.WellbeingNotificationCopy
import com.solene.app.ui.components.CycleProgressRing
import com.solene.app.ui.components.ExpressiveCard
import com.solene.app.ui.components.HeroBlob
import com.solene.app.ui.components.ReadMoreLink
import com.solene.app.ui.components.ShapeIconBadge
import com.solene.app.ui.theme.contrast
import com.solene.app.ui.theme.shapeColors
import com.solene.app.ui.components.SoleneButtonXLarge
import com.solene.app.ui.components.SoleneDatePickerDialog
import com.solene.app.ui.components.SoleneWavyLoader
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Home screen — the main dashboard of Solene.
 *
 * Features:
 * - CircularWavyProgressIndicator showing cycle progress (M3 Expressive)
 * - Fertility status card
 * - Period prediction card
 * - XLarge "Log Today" hero button (five-size scale)
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    onLogDay: (LocalDate) -> Unit,
    onOpenKickCounter: () -> Unit = {},
    onOpenContractions: () -> Unit = {},
    onOpenBelly: () -> Unit = {},
    /** The partner's name while paired, for the "Shared with" row. */
    sharedWith: String? = null,
    onOpenPartner: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showDueDatePicker by rememberSaveable { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    if (showDueDatePicker) {
        uiState.activePregnancyDueDate?.let { currentDue ->
            SoleneDatePickerDialog(
                initialDate = currentDue,
                confirmLabel = "Save",
                onDateSelected = { picked ->
                    viewModel.updateDueDate(picked)
                    showDueDatePicker = false
                },
                onDismiss = { showDueDatePicker = false },
            )
        }
    }

    if (uiState.isLoading) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            SoleneWavyLoader()
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // ── Date Header ──
        Text(
            text = uiState.todayFormatted,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )

        if (sharedWith != null) {
            Spacer(modifier = Modifier.height(8.dp))
            AssistChip(
                onClick = onOpenPartner,
                label = { Text("Shared with $sharedWith") },
                leadingIcon = { Icon(Icons.Outlined.PeopleAlt, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
                shape = RoundedCornerShape(percent = 50),
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        val activeDueDate = uiState.activePregnancyDueDate
        if (activeDueDate != null) {
            PregnancyHomeCard(
                gestationalAgeText = uiState.gestationalAgeText.orEmpty(),
                dueDate = activeDueDate,
                onUpdateDueDate = { showDueDatePicker = true },
                onOpenKickCounter = onOpenKickCounter,
                onOpenContractions = onOpenContractions,
            )
            uiState.activePregnancyWeek?.let { PregnancyWeekCard(it, uiState.bodyParams, onOpenBelly) }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Due dates are estimates, not medical advice.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        } else {
            // ── Hero: Wavy Circular Progress Ring ──
            if (uiState.cycleLength > 0 && uiState.cycleDayNumber > 0) {
                CycleHero(
                    progress = uiState.cycleProgress,
                    cycleDayNumber = uiState.cycleDayNumber,
                    totalDays = uiState.cycleLength,
                    phaseText = uiState.fertilityStatus?.takeIf { it.fertilityTracked }?.let { fertilityTitle(it, "·") },
                    nextPeriodText = uiState.daysUntilNextPeriod?.let(::nextPeriodText),
                )
            } else {
                Text(
                    text = if (uiState.awaitingPostPregnancyPeriod) {
                        "Pregnancy ended. Log your next period to start tracking your cycle again."
                    } else {
                        "Finish setup to see your cycle here"
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            uiState.afterPregnancy?.let { AfterPregnancyCard(it, onBreastfeedingChange = viewModel::setBreastfeeding) }

            // ── Fertility Status Card ──
            uiState.fertilityStatus?.takeIf { it.fertilityTracked }?.let { fertility ->
                val fertilityIcon = when (fertility.status) {
                    FertilityLevel.FERTILE -> Icons.Filled.FavoriteBorder
                    else -> Icons.Filled.WaterDrop
                }
                ExpressiveCard(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    icon = fertilityIcon,
                    iconShape = MaterialShapes.Clover4Leaf.toShape(),
                    overline = "Fertility",
                    title = fertilityTitle(fertility, "•"),
                ) {
                    Text(
                        text = fertility.statusText,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            if (uiState.fertilityStatus?.pausedForBirthControl == true) {
                Spacer(modifier = Modifier.height(12.dp))
                ExpressiveCard(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    icon = Icons.Outlined.Medication,
                    iconShape = MaterialShapes.Pill.toShape(),
                    badgeColor = MaterialTheme.colorScheme.secondary,
                    onBadgeColor = MaterialTheme.colorScheme.onSecondary,
                    overline = "Birth control",
                ) {
                    Text(
                        text = "Fertility estimates are off while you're on hormonal birth control",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // ── Prediction Card (on-device XGBoost) ──
            uiState.daysUntilNextPeriod?.let { days ->
                ExpressiveCard(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    icon = Icons.Outlined.Event,
                    iconShape = MaterialShapes.Cookie7Sided.toShape(),
                    overline = "Next period",
                    title = nextPeriodText(days),
                ) {
                    Text(
                        text = buildString {
                            uiState.fertilityStatus?.predictedNextPeriod?.let {
                                append("Predicted: ${it.monthValue}/${it.dayOfMonth}")
                            }
                            append(
                                if (uiState.fertilityStatus?.usedOnDeviceModel == true) {
                                    " · on-device model"
                                } else {
                                    " · from your cycle history"
                                }
                            )
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            uiState.pmsWindowText?.let { PmsWindowCard(it) }
            uiState.perimenopause?.let { PerimenopauseCard(it) }

            uiState.tryingToConceiveLines?.let { TryingToConceiveCard(it) }

            uiState.eveningCheckIn?.let { checkIn ->
                Spacer(modifier = Modifier.height(12.dp))
                EveningCheckInCard(
                    copy = checkIn,
                    onQuickLogCramps = { viewModel.quickLogWellbeing(pain = PainType.CRAMPS) },
                    onQuickLogTired = { viewModel.quickLogWellbeing(mood = Mood.TIRED) },
                    onQuickLogUnmotivated = { viewModel.quickLogWellbeing(mood = Mood.UNMOTIVATED) },
                    onLogToday = { uiState.today?.let(onLogDay) },
                    onDismiss = viewModel::dismissEveningCheckIn,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = if (uiState.fertilityStatus?.pausedForBirthControl == true) {
                    "Period dates are estimates and not medical advice."
                } else {
                    "Period dates are estimates. Fertility status uses NFP (Sensiplan) rules on " +
                        "what you log. It isn't medical advice, so double-check it yourself."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        // ── Hero CTA: Log Today (XLarge button) ──
        SoleneButtonXLarge(
            onClick = { uiState.today?.let(onLogDay) },
        ) {
            Icon(
                imageVector = if (uiState.todayLogged) Icons.Filled.Edit else Icons.Filled.Add,
                contentDescription = null,
                modifier = Modifier.size(26.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = if (uiState.todayLogged) "Edit today's log" else "Log today",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun PregnancyHomeCard(
    gestationalAgeText: String,
    dueDate: LocalDate,
    onUpdateDueDate: () -> Unit,
    onOpenKickCounter: () -> Unit,
    onOpenContractions: () -> Unit,
) {
    val dueDateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(36.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ShapeIconBadge(
                icon = Icons.Outlined.PregnantWoman,
                shape = MaterialShapes.Cookie12Sided.toShape(),
                container = MaterialTheme.colorScheme.primary,
                content = MaterialTheme.colorScheme.onPrimary,
                size = 72.dp,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Pregnancy",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = gestationalAgeText,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Estimated due date: ${dueDate.format(dueDateFormatter)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedButton(
                onClick = onUpdateDueDate,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                Text("Update due date")
            }
            Spacer(modifier = Modifier.height(12.dp))
            // Flows onto a second line when a whole word won't fit, so big fonts never cut a label.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = onOpenKickCounter,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxRowHeight()
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("Kick counter", textAlign = TextAlign.Center)
                }
                FilledTonalButton(
                    onClick = onOpenContractions,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxRowHeight()
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("Contraction timer", textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EveningCheckInCard(
    copy: WellbeingNotificationCopy,
    onQuickLogCramps: () -> Unit,
    onQuickLogTired: () -> Unit,
    onQuickLogUnmotivated: () -> Unit,
    onLogToday: () -> Unit,
    onDismiss: () -> Unit,
) {
    ExpressiveCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = Icons.Outlined.Bedtime,
        iconShape = MaterialShapes.Cookie6Sided.toShape(),
        badgeColor = MaterialTheme.colorScheme.secondary,
        onBadgeColor = MaterialTheme.colorScheme.onSecondary,
        overline = "Evening check-in",
        title = copy.title,
    ) {
        Text(
            text = copy.text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AssistChip(onClick = onQuickLogCramps, label = { Text("Cramps") })
            AssistChip(onClick = onQuickLogTired, label = { Text("Tired") })
            AssistChip(onClick = onQuickLogUnmotivated, label = { Text("Low motivation") })
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            ReadMoreLink("exercise")
            Spacer(modifier = Modifier.weight(1f))
            TextButton(onClick = onDismiss) {
                Text("Dismiss")
            }
            TextButton(onClick = onLogToday) {
                Text("Log day")
            }
        }
    }
}

/** Phase 0 means the rules had nothing to go on, so there is no phase to name. */
private fun fertilityTitle(status: FertilityStatus, dot: String): String {
    if (status.phase == 0) return "Fertility unknown"
    val label = when (status.status) {
        FertilityLevel.FERTILE -> "Fertile"
        FertilityLevel.INFERTILE -> "Infertile"
        FertilityLevel.UNKNOWN -> "Unknown"
    }
    return "Phase ${status.phase} $dot $label"
}

private fun nextPeriodText(days: Int): String = when {
    days > 1 -> "in $days days"
    days == 1 -> "Tomorrow"
    days == 0 -> "Expected today"
    days == -1 -> "1 day late"
    else -> "${-days} days late"
}

/** Cycle ring on a slowly turning blob, with the phase and a next period chip under it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CycleHero(
    progress: Float,
    cycleDayNumber: Int,
    totalDays: Int,
    phaseText: String?,
    nextPeriodText: String?,
) {
    val colors = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.size(300.dp), contentAlignment = Alignment.Center) {
            val (blob, onBlob) = shapeColors(colors.primaryContainer, colors.onPrimaryContainer)
            HeroBlob(modifier = Modifier.fillMaxSize(), color = blob)
            CycleProgressRing(
                progress = progress,
                cycleDayNumber = cycleDayNumber,
                totalDays = totalDays,
                modifier = Modifier.size(216.dp),
                color = if (contrast(colors.primary, blob) >= 3.0) colors.primary else onBlob,
                trackColor = onBlob.copy(alpha = 0.24f), // soft band in the blob's own hue, readable on any shape colour
                textColor = onBlob,
                labelColor = onBlob,
            )
        }
        phaseText?.let {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
            )
        }
        nextPeriodText?.let {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(shape = RoundedCornerShape(24.dp), color = colors.tertiary, contentColor = colors.onTertiary) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.WaterDrop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Next period: $it",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
