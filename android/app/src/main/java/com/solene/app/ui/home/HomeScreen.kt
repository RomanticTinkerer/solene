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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.R
import com.solene.app.data.pregnancy.PregnancyWeekGuide
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.domain.model.FertilityStatus
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import com.solene.app.notifications.WellbeingNotificationCopy
import com.solene.app.text.resText
import com.solene.app.ui.components.CycleProgressRing
import com.solene.app.ui.components.ExpressiveCard
import com.solene.app.ui.components.HeroBlob
import com.solene.app.ui.components.ReadMoreLink
import com.solene.app.ui.theme.contrast
import com.solene.app.ui.theme.shapeColors
import com.solene.app.ui.components.SoleneButtonMedium
import com.solene.app.ui.components.SoleneButtonXLarge
import com.solene.app.ui.components.SoleneDatePickerDialog
import com.solene.app.ui.components.SoleneWavyLoader
import com.solene.app.ui.pregnancy.NextAppointmentCard
import com.solene.app.ui.settings.EndPregnancyDialog
import java.time.LocalDate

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
    onOpenAppointments: () -> Unit = {},
    onStartPregnancy: () -> Unit = {},
    /** The partner's name while paired, for the "Shared with" row. */
    sharedWith: String? = null,
    onOpenPartner: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showDueDatePicker by rememberSaveable { mutableStateOf(false) }
    var showEndPregnancy by rememberSaveable { mutableStateOf(false) }
    var showPeriodBack by rememberSaveable { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    if (showDueDatePicker) {
        uiState.activePregnancyDueDate?.let { currentDue ->
            SoleneDatePickerDialog(
                initialDate = currentDue,
                confirmLabel = stringResource(R.string.home_save),
                onDateSelected = { picked ->
                    viewModel.updateDueDate(picked)
                    showDueDatePicker = false
                },
                onDismiss = { showDueDatePicker = false },
            )
        }
    }

    if (showPeriodBack) {
        uiState.periodBackSuggestion?.let { suggestion ->
            SoleneDatePickerDialog(
                initialDate = suggestion,
                title = stringResource(R.string.home_period_back_first_day),
                confirmLabel = stringResource(R.string.home_save),
                allowed = uiState.periodBackDays,
                onDateSelected = { picked ->
                    viewModel.markPeriodBack(picked)
                    showPeriodBack = false
                },
                onDismiss = { showPeriodBack = false },
            )
        }
    }

    if (showEndPregnancy && uiState.activePregnancyDueDate != null) {
        uiState.today?.let { today ->
            EndPregnancyDialog(
                today = today,
                startDate = uiState.activePregnancyStart,
                onConfirm = { endedDate, hideAfterEnd, outcome ->
                    viewModel.endPregnancy(endedDate, hideAfterEnd, outcome)
                    showEndPregnancy = false
                },
                onNotPregnant = {
                    viewModel.removePregnancy()
                    showEndPregnancy = false
                },
                onDismiss = { showEndPregnancy = false },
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
                label = { Text(stringResource(R.string.home_shared_with, sharedWith)) },
                leadingIcon = { Icon(Icons.Outlined.PeopleAlt, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
                shape = RoundedCornerShape(percent = 50),
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        val activeDueDate = uiState.activePregnancyDueDate
        if (activeDueDate != null) {
            PregnancyHero(
                age = uiState.gestationalAge,
                trimester = uiState.pregnancyTrimester,
                progress = uiState.pregnancyProgress,
                daysUntilDue = uiState.daysUntilDue,
                bodyParams = uiState.bodyParams,
                onOpenBelly = onOpenBelly,
            )
            Spacer(modifier = Modifier.height(28.dp))
            val week = uiState.gestationalAge?.weeks ?: 0
            if (week >= PregnancyWeekGuide.MIN_WEEK) {
                PregnancyWeekCard(week)
                Spacer(modifier = Modifier.height(28.dp))
            }
            NextAppointmentCard(onOpen = onOpenAppointments)
            PregnancyTools(onOpenKickCounter, onOpenContractions, onOpenBelly, onOpenAppointments)
        } else {
            // ── Hero: Wavy Circular Progress Ring ──
            val longGap = uiState.fertilityStatus?.takeIf { it.longGap }
            if ((uiState.cycleLength > 0 || longGap != null) && uiState.cycleDayNumber > 0) {
                CycleHero(
                    progress = uiState.cycleProgress,
                    cycleDayNumber = uiState.cycleDayNumber,
                    totalDays = uiState.cycleLength.takeIf { it > 0 },
                    phaseText = uiState.fertilityStatus?.takeIf { it.fertilityTracked }?.let { fertilityTitle(it, uiState.fertileToday, "·") },
                    nextPeriodText = uiState.daysUntilNextPeriod?.let { nextPeriodText(it) },
                )
                longGap?.let {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = resText(it.statusText),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                Text(
                    text = if (uiState.awaitingPostPregnancyPeriod) {
                        stringResource(R.string.home_cycle_restarts)
                    } else {
                        stringResource(R.string.home_finish_setup)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (uiState.periodBackDays != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    SoleneButtonMedium(onClick = { showPeriodBack = true }) {
                        Text(stringResource(R.string.home_period_back))
                    }
                }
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
                    overline = stringResource(R.string.home_fertility),
                    title = fertilityTitle(fertility, uiState.fertileToday, "•"),
                ) {
                    Text(
                        text = resText(fertility.statusText),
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
                    overline = stringResource(R.string.home_birth_control),
                ) {
                    Text(
                        text = stringResource(R.string.home_birth_control_paused),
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
                    overline = stringResource(R.string.home_next_period),
                    title = nextPeriodText(days),
                ) {
                    val predicted = uiState.fertilityStatus?.predictedNextPeriod?.let {
                        stringResource(R.string.home_predicted_date, it.monthValue, it.dayOfMonth)
                    }.orEmpty()
                    val source = stringResource(
                        if (uiState.fertilityStatus?.usedOnDeviceModel == true) {
                            R.string.home_on_device_model
                        } else {
                            R.string.home_from_cycle_history
                        },
                    )
                    Text(
                        text = predicted + source,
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

            // Only when there's a date or a phase on this screen to warn about.
            if (uiState.daysUntilNextPeriod != null || (uiState.fertilityStatus?.phase ?: 0) > 0) {
                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = if (uiState.fertilityStatus?.pausedForBirthControl == true) {
                        stringResource(R.string.home_dates_estimate_birth_control)
                    } else {
                        stringResource(R.string.home_dates_estimate_nfp)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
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
                text = if (uiState.todayLogged) {
                    stringResource(R.string.home_edit_today)
                } else {
                    stringResource(R.string.home_log_today)
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }

        if (uiState.activePregnancyDueDate == null) {
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = onStartPregnancy, shapes = ButtonDefaults.shapes()) {
                Icon(
                    imageVector = Icons.Outlined.PregnantWoman,
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.home_im_pregnant))
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Due date, then the way out of pregnancy mode, sit under Log today.
        if (activeDueDate != null) {
            Spacer(modifier = Modifier.height(8.dp))
            PregnancyDueDate(activeDueDate, onUpdateDueDate = { showDueDatePicker = true })
            Spacer(modifier = Modifier.height(56.dp))
            EndPregnancySection(onEnd = { showEndPregnancy = true })
            Spacer(modifier = Modifier.height(24.dp))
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
        overline = stringResource(R.string.home_evening_check_in),
        title = resText(copy.title),
    ) {
        Text(
            text = resText(copy.text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AssistChip(onClick = onQuickLogCramps, label = { Text(stringResource(R.string.home_cramps)) })
            AssistChip(onClick = onQuickLogTired, label = { Text(stringResource(R.string.home_tired)) })
            AssistChip(onClick = onQuickLogUnmotivated, label = { Text(stringResource(R.string.home_low_motivation)) })
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            ReadMoreLink("exercise")
            Spacer(modifier = Modifier.weight(1f))
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.home_dismiss))
            }
            TextButton(onClick = onLogToday) {
                Text(stringResource(R.string.home_log_day))
            }
        }
    }
}

/** Phase 0 means the rules had nothing to go on, so there is no phase to name. */
@Composable
private fun fertilityTitle(status: FertilityStatus, fertileToday: Boolean, dot: String): String {
    if (status.phase == 0) return stringResource(if (fertileToday) R.string.home_fertile else R.string.home_fertility_unknown)
    val label = when (status.status) {
        FertilityLevel.FERTILE -> stringResource(if (fertileToday) R.string.home_fertile else R.string.home_possibly_fertile)
        FertilityLevel.INFERTILE -> stringResource(R.string.home_infertile)
        FertilityLevel.UNKNOWN -> stringResource(R.string.home_unknown)
    }
    return stringResource(R.string.home_phase_title, status.phase, dot, label)
}

@Composable
private fun nextPeriodText(days: Int): String = when {
    days > 1 -> stringResource(R.string.home_in_days, days)
    days == 1 -> stringResource(R.string.home_tomorrow)
    days == 0 -> stringResource(R.string.home_expected_today)
    else -> pluralStringResource(R.plurals.home_days_late, -days, -days)
}

/** Cycle ring on a slowly turning blob, with the phase and a next period chip under it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CycleHero(
    progress: Float,
    cycleDayNumber: Int,
    totalDays: Int?,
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
                        text = stringResource(R.string.home_next_period_chip, it),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
