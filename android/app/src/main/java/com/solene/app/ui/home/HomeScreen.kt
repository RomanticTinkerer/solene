package com.solene.app.ui.home

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import com.solene.app.notifications.WellbeingNotificationCopy
import com.solene.app.ui.components.CycleProgressRing
import com.solene.app.ui.components.SoleneButtonSmall
import com.solene.app.ui.components.SoleneButtonXLarge
import com.solene.app.ui.components.SoleneDatePickerDialog
import com.solene.app.ui.components.SoleneInfoCard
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
@Composable
fun HomeScreen(
    onLogDay: (LocalDate) -> Unit,
    onOpenKickCounter: () -> Unit = {},
    onOpenContractions: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showDueDatePicker by remember { mutableStateOf(false) }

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
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(32.dp))

        val activeDueDate = uiState.activePregnancyDueDate
        if (activeDueDate != null) {
            PregnancyHomeCard(
                gestationalAgeText = uiState.gestationalAgeText.orEmpty(),
                dueDate = activeDueDate,
                onUpdateDueDate = { showDueDatePicker = true },
                onOpenKickCounter = onOpenKickCounter,
                onOpenContractions = onOpenContractions,
            )
            uiState.activePregnancyWeek?.let { PregnancyWeekCard(it) }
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
                CycleProgressRing(
                    progress = uiState.cycleProgress,
                    cycleDayNumber = uiState.cycleDayNumber,
                    totalDays = uiState.cycleLength,
                    modifier = Modifier.size(220.dp),
                )
            } else {
                Text(
                    text = if (uiState.awaitingPostPregnancyPeriod) {
                        "Pregnancy ended. Log your next period to resume cycle tracking."
                    } else {
                        "Complete onboarding to see your personalized cycle"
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
                val fertilityLabel = when (fertility.status) {
                    FertilityLevel.FERTILE -> "Fertile"
                    FertilityLevel.INFERTILE -> "Infertile"
                    FertilityLevel.UNKNOWN -> "Unknown"
                }

                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Icon(
                            imageVector = fertilityIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(32.dp),
                        )
                        Column {
                            Text(
                                text = "Phase ${fertility.phase} • $fertilityLabel",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = fertility.statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                            )
                        }
                    }
                }
            }

            if (uiState.fertilityStatus?.pausedForBirthControl == true) {
                Text(
                    text = "Fertility estimates are off while on hormonal birth control",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // ── Prediction Card (on-device XGBoost) ──
            uiState.daysUntilNextPeriod?.let { days ->
                SoleneInfoCard(
                    title = "Next Period",
                    value = when {
                        days > 1 -> "in $days days"
                        days == 1 -> "Tomorrow"
                        days == 0 -> "Expected today"
                        days == -1 -> "1 day late"
                        else -> "${-days} days late"
                    },
                    subtitle = buildString {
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
                )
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
                    "Period dates are estimates. Fertility status applies NFP (Sensiplan) rules to " +
                        "what you log; it is not medical advice, so double-check it yourself."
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
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (uiState.todayLogged) "Edit today's log" else "Log Today",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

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
        shape = MaterialTheme.shapes.extraLarge,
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
            Text(
                text = "Pregnancy",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = gestationalAgeText,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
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
            SoleneButtonSmall(onClick = onUpdateDueDate) {
                Text("Update due date")
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = onOpenKickCounter,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("Kick counter", textAlign = TextAlign.Center)
                }
                FilledTonalButton(
                    onClick = onOpenContractions,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("Contraction timer", textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EveningCheckInCard(
    copy: WellbeingNotificationCopy,
    onQuickLogCramps: () -> Unit,
    onQuickLogTired: () -> Unit,
    onQuickLogUnmotivated: () -> Unit,
    onLogToday: () -> Unit,
    onDismiss: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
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
                text = "Evening check-in",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = copy.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = copy.text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(onClick = onQuickLogCramps, label = { Text("Cramps") })
                AssistChip(onClick = onQuickLogTired, label = { Text("Tired") })
                AssistChip(onClick = onQuickLogUnmotivated, label = { Text("Low motivation") })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Dismiss")
                }
                TextButton(onClick = onLogToday) {
                    Text("Log day")
                }
            }
        }
    }
}
