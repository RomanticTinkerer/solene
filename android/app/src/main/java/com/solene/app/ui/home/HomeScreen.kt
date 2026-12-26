package com.solene.app.ui.home

import android.app.Activity
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.LocalContext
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
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import com.solene.app.notifications.WellbeingNotificationCopy
import com.solene.app.text.monthDay
import com.solene.app.text.resText
import com.solene.app.ui.components.CycleProgressRing
import com.solene.app.ui.components.ExpressiveCard
import com.solene.app.ui.components.HeroBlob
import com.solene.app.ui.components.ReadMoreLink
import com.solene.app.ui.theme.contrast
import com.solene.app.ui.theme.shapeColors
import com.solene.app.ui.components.SoleneButtonXLarge
import com.solene.app.ui.components.SoleneDatePickerDialog
import com.solene.app.ui.components.SoleneWavyLoader
import com.solene.app.ui.components.UnclearBleedCard
import com.solene.app.ui.components.springyPress
import com.solene.app.ui.log.labelRes
import com.solene.app.ui.pregnancy.NextAppointmentCard
import com.solene.app.ui.pregnancy.dueDateError
import com.solene.app.ui.settings.EndPregnancyDialog
import java.time.LocalDate

/**
 * Home: the circle with the day, one line about today, the buttons people need most, then the cards.
 * What's about today comes first, then the next period, then the rest.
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
    var showPeriodStart by rememberSaveable { mutableStateOf(false) }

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
                error = { due -> uiState.today?.let { dueDateError(due, it) } },
            )
        }
    }

    val periodStartDays = uiState.periodStartDays
    if (showPeriodStart && periodStartDays != null) {
        PeriodStartDialog(
            today = periodStartDays.endInclusive,
            allowed = periodStartDays,
            suggestion = uiState.periodStartSuggestion ?: periodStartDays.endInclusive,
            loggedFlow = uiState.periodStartFlow,
            onSave = { date, flow ->
                viewModel.logPeriodStart(date, flow)
                showPeriodStart = false
            },
            onDismiss = { showPeriodStart = false },
        )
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

    val snackbar = remember { SnackbarHostState() }
    LoggedPeriodStartMessage(viewModel, snackbar)

    // Starting or ending a pregnancy swaps the whole screen, so it starts again from the top.
    val scroll = rememberSaveable(uiState.activePregnancyDueDate != null, saver = ScrollState.Saver) { ScrollState(0) }
    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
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
            } else {
                CycleTop(uiState)
            }

            Spacer(modifier = Modifier.height(24.dp))
            uiState.unclearBleed?.let { bleed ->
                UnclearBleedCard(bleed, uiState.unclearBleedBothCount, onSave = { earlier, later ->
                    viewModel.answerUnclearBleed(bleed, earlier, later)
                })
                Spacer(modifier = Modifier.height(24.dp))
            }
            LogTodayButton(logged = uiState.todayLogged, onClick = { uiState.today?.let(onLogDay) })
            if (periodStartDays != null) {
                Spacer(modifier = Modifier.height(12.dp))
                PeriodStartButton(
                    label = stringResource(
                        if (uiState.awaitingPostPregnancyPeriod) R.string.home_period_back else R.string.home_period_started,
                    ),
                    onClick = { showPeriodStart = true },
                )
            }
            Spacer(modifier = Modifier.height(28.dp))

            if (activeDueDate != null) {
                val week = uiState.gestationalAge?.weeks ?: 0
                if (week >= PregnancyWeekGuide.MIN_WEEK) {
                    PregnancyWeekCard(week)
                    Spacer(modifier = Modifier.height(28.dp))
                }
                NextAppointmentCard(onOpen = onOpenAppointments)
                PregnancyTools(onOpenKickCounter, onOpenContractions, onOpenBelly, onOpenAppointments)
                Spacer(modifier = Modifier.height(28.dp))
                PregnancyDueDate(activeDueDate, onUpdateDueDate = { showDueDatePicker = true })
            } else {
                CycleCards(uiState, viewModel, onLogDay, onOpenAppointments)
            }

            if (sharedWith != null) {
                Spacer(modifier = Modifier.height(16.dp))
                AssistChip(
                    onClick = onOpenPartner,
                    label = { Text(stringResource(R.string.home_shared_with, sharedWith)) },
                    leadingIcon = { Icon(Icons.Outlined.PeopleAlt, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
                    shape = RoundedCornerShape(percent = 50),
                )
            }

            // The way into pregnancy mode, or out of it, stays at the very bottom.
            if (activeDueDate == null) {
                Spacer(modifier = Modifier.height(16.dp))
                TextButton(onClick = onStartPregnancy, shapes = ButtonDefaults.shapes()) {
                    Icon(
                        imageVector = Icons.Outlined.PregnantWoman,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.home_im_pregnant))
                }
            } else {
                Spacer(modifier = Modifier.height(56.dp))
                EndPregnancySection(onEnd = { showEndPregnancy = true })
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

/** Says which period start was logged, with Undo. Gone once she leaves Home, but not when she turns the phone. */
@Composable
private fun LoggedPeriodStartMessage(viewModel: HomeViewModel, snackbar: SnackbarHostState) {
    val logged by viewModel.loggedPeriodStart.collectAsStateWithLifecycle()
    val message = logged?.let {
        stringResource(R.string.home_period_logged, it.before.date.monthDay(), stringResource(it.flow.labelRes()).lowercase())
    }
    val undo = stringResource(R.string.calendar_undo)
    val activity = LocalContext.current as? Activity
    LaunchedEffect(logged) {
        val current = logged ?: return@LaunchedEffect
        try {
            val result = snackbar.showSnackbar(message.orEmpty(), actionLabel = undo, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) viewModel.undoPeriodStart(current)
        } finally {
            if (activity?.isChangingConfigurations != true) viewModel.dismissLoggedPeriodStart(current)
        }
    }
}

/** The circle with one line about today, or what to do first when there's no cycle to count. */
@Composable
private fun CycleTop(uiState: HomeUiState) {
    val longGap = uiState.fertilityStatus?.takeIf { it.longGap }
    if (uiState.cycleDayNumber > 0) {
        CycleHero(
            progress = uiState.cycleProgress,
            cycleDayNumber = uiState.cycleDayNumber,
            // "Day 32 of 29" reads like a mistake. The next period card already says how late it is.
            totalDays = uiState.cycleLength.takeIf { it > 0 && uiState.cycleDayNumber <= it },
            todayLine = uiState.todayLine?.let { resText(it) },
        )
    }
    val note = when {
        longGap != null -> resText(longGap.statusText)
        uiState.cycleDayNumber > 0 -> return
        uiState.awaitingPostPregnancyPeriod -> stringResource(R.string.home_cycle_restarts)
        else -> stringResource(R.string.home_log_first_period)
    }
    if (longGap != null) Spacer(modifier = Modifier.height(16.dp))
    Text(
        text = note,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun LogTodayButton(logged: Boolean, onClick: () -> Unit) {
    SoleneButtonXLarge(onClick = onClick) {
        Icon(
            imageVector = if (logged) Icons.Filled.Edit else Icons.Filled.Add,
            contentDescription = null,
            modifier = Modifier.size(26.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = stringResource(if (logged) R.string.home_edit_today else R.string.home_log_today),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PeriodStartButton(label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    FilledTonalButton(
        onClick = onClick,
        interactionSource = interaction,
        shape = CircleShape,
        modifier = Modifier
            .springyPress(interaction)
            .fillMaxWidth()
            .heightIn(min = 56.dp),
    ) {
        Icon(Icons.Filled.WaterDrop, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

/** Home's cards outside pregnancy mode: what's about today, then the next period, then the rest. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CycleCards(uiState: HomeUiState, viewModel: HomeViewModel, onLogDay: (LocalDate) -> Unit, onOpenAppointments: () -> Unit) {
    val fertility = uiState.fertilityStatus
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        uiState.afterPregnancy?.let {
            AfterPregnancyCard(it, onBreastfeedingChange = viewModel::setBreastfeeding, onOpenAppointments = onOpenAppointments)
        }

        if (fertility?.fertilityTracked == true) {
            ExpressiveCard(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                icon = if (fertility.status == FertilityLevel.FERTILE) Icons.Filled.FavoriteBorder else Icons.Filled.WaterDrop,
                iconShape = MaterialShapes.Clover4Leaf.toShape(),
                title = stringResource(R.string.home_fertility),
            ) {
                listOfNotNull(uiState.fertileReason, fertility.statusText).forEach {
                    Text(text = resText(it), style = MaterialTheme.typography.bodyMedium)
                }
                ReadMoreLink("how-solene-works", stringResource(R.string.home_how_dates))
            }
        }

        uiState.eveningCheckIn?.let { checkIn ->
            EveningCheckInCard(
                copy = checkIn,
                onQuickLogCramps = { viewModel.quickLogWellbeing(pain = PainType.CRAMPS) },
                onQuickLogTired = { viewModel.quickLogWellbeing(mood = Mood.TIRED) },
                onQuickLogUnmotivated = { viewModel.quickLogWellbeing(mood = Mood.UNMOTIVATED) },
                onLogToday = { uiState.today?.let(onLogDay) },
                onDismiss = viewModel::dismissEveningCheckIn,
            )
        }
        uiState.pmsWindowText?.let { PmsWindowCard(it) }

        NextPeriodCard(uiState)

        uiState.tryingToConceiveLines?.let { TryingToConceiveCard(it) }
        uiState.perimenopause?.let { PerimenopauseCard(it) }
        if (fertility?.pausedForBirthControl == true) {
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

        // Only when there's a date or a fertility estimate on this screen to warn about.
        if (uiState.daysUntilNextPeriod != null || (fertility?.phase ?: 0) > 0) {
            Text(
                text = stringResource(
                    if (fertility?.fertilityTracked == true) R.string.home_dates_estimate else R.string.home_dates_estimate_periods,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** When the next period is due, or what Solene still needs to say so. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NextPeriodCard(uiState: HomeUiState) {
    val fertility = uiState.fertilityStatus ?: return
    val days = uiState.daysUntilNextPeriod
    val predicted = fertility.predictedNextPeriod
    val noLengthYet = uiState.cycleDayNumber > 0 && uiState.cycleLength == 0 && !fertility.longGap
    if ((days == null || predicted == null) && !noLengthYet) return
    ExpressiveCard(
        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        icon = Icons.Outlined.Event,
        iconShape = MaterialShapes.Cookie7Sided.toShape(),
        overline = stringResource(R.string.home_next_period),
        title = days?.let { nextPeriodText(it) },
    ) {
        Text(
            text = when {
                predicted == null -> stringResource(R.string.home_needs_one_cycle)
                fertility.movedByOvulation -> stringResource(R.string.home_predicted_ovulation, predicted.monthDay())
                fertility.usedOnDeviceModel -> stringResource(R.string.home_predicted_estimate, predicted.monthDay())
                else -> stringResource(R.string.home_predicted_length, predicted.monthDay())
            },
            style = MaterialTheme.typography.bodyMedium,
        )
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

@Composable
private fun nextPeriodText(days: Int): String = when {
    days > 1 -> stringResource(R.string.home_in_days, days)
    days == 1 -> stringResource(R.string.home_tomorrow)
    days == 0 -> stringResource(R.string.home_expected_today)
    else -> pluralStringResource(R.plurals.home_days_late, -days, -days)
}

/** Cycle ring on a slowly turning blob, with [todayLine] under it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CycleHero(progress: Float, cycleDayNumber: Int, totalDays: Int?, todayLine: String?) {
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
        todayLine?.let {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
            )
        }
    }
}
