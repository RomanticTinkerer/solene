package com.solene.app.ui.calendar

import android.app.Activity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.solene.app.R
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.columnsTo
import com.solene.app.ui.log.labelRes
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.ui.components.FitText
import com.solene.app.ui.components.UnclearBleedCard
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

private val MonthSlideSpring = spring<IntOffset>(
    dampingRatio = 0.6f,
    stiffness = Spring.StiffnessMediumLow,
)

private val MonthFadeSpring = spring<Float>(
    dampingRatio = 0.8f,
    stiffness = Spring.StiffnessMediumLow,
)

private val CalendarCardShape = RoundedCornerShape(28.dp)

private val PeriodFlows = listOf(
    BleedingIntensity.LIGHT,
    BleedingIntensity.MEDIUM,
    BleedingIntensity.HEAVY,
)

@Composable
fun CalendarScreen(
    onDayClick: (LocalDate) -> Unit,
    viewModel: CalendarViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showSearch by rememberSaveable { mutableStateOf(false) }
    val swipeMonth = remember(viewModel) { viewModel::navigateMonth }
    val snackbarHostState = remember { SnackbarHostState() }
    val density = LocalDensity.current
    var panelHeightPx by remember { mutableIntStateOf(0) }
    val pick = uiState.periodPick
    val anchor = pick?.anchor
    val end = pick?.end
    val plan = if (pick != null && anchor != null && end != null) {
        planPeriodRange(anchor, end, pick.flow, uiState.today, uiState.loggedCycleDays)
    } else {
        null
    }
    val showPanel = pick?.confirming == true && plan != null && plan.dates.isNotEmpty()
    val selectedDays: Set<LocalDate> = when {
        showPanel -> plan.dates.toSet()
        anchor != null -> setOf(anchor)
        else -> emptySet()
    }
    val bottomPad = if (showPanel) with(density) { panelHeightPx.toDp() } else 0.dp

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    val notice = uiState.notice
    val noticeText = notice?.let { stringResource(it.message) }
    val undoLabel = stringResource(R.string.calendar_undo)
    val activity = LocalContext.current as? Activity
    LaunchedEffect(notice?.id, noticeText) {
        val current = notice ?: return@LaunchedEffect
        try {
            val result = snackbarHostState.showSnackbar(
                message = noticeText.orEmpty(),
                actionLabel = if (current.undoToken != null) undoLabel else null,
                duration = if (current.undoToken != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (current.undoToken != null && result == SnackbarResult.ActionPerformed) {
                viewModel.undoPeriod(current.undoToken)
            }
        } finally {
            // Also when she leaves the calendar, so it isn't there again later. Turning the phone isn't leaving.
            if (activity?.isChangingConfigurations != true) viewModel.dismissNotice(current.id)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp + bottomPad),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            uiState.unclearBleed?.let { bleed ->
                UnclearBleedCard(bleed, uiState.unclearBleedBothCount, onSave = { earlier, later ->
                    viewModel.answerUnclearBleed(bleed, earlier, later)
                })
            }
            MonthNavigationHeader(
                currentMonth = uiState.currentMonth,
                today = uiState.today,
                onPrevious = { viewModel.navigateMonth(-1) },
                onNext = { viewModel.navigateMonth(1) },
                onToday = viewModel::jumpToToday,
                onSearch = { showSearch = true },
            )

            Surface(
                shape = CalendarCardShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .swipeMonths(swipeMonth),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val firstDay = uiState.weekStart.firstDay()
                    WeekdayHeaderRow(firstDay)

                    AnimatedContent(
                        targetState = uiState.currentMonth,
                        transitionSpec = {
                            val direction = if (targetState > initialState) 1 else -1
                            (slideInHorizontally(MonthSlideSpring) { direction * it / 2 } +
                                fadeIn(MonthFadeSpring)) togetherWith
                                (slideOutHorizontally(MonthSlideSpring) { -direction * it / 2 } +
                                    fadeOut(MonthFadeSpring))
                        },
                        label = "calendar_month_grid",
                    ) { month ->
                        CalendarGrid(
                            yearMonth = month,
                            firstDay = firstDay,
                            today = uiState.today,
                            bleedingDays = uiState.bleedingDays,
                            periodDays = uiState.periodDays,
                            loggedDays = uiState.loggedDays,
                            predictedDays = uiState.predictedBleedingDays,
                            fertileDays = uiState.fertileDays,
                            estimatedOvulationDay = uiState.estimatedOvulationDay,
                            pregnancyWeekLabels = uiState.pregnancyWeekLabels,
                            phaseDays = uiState.phaseDays,
                            selectedDays = selectedDays,
                            onDayClick = { date ->
                                if (uiState.periodPick != null) viewModel.pickPeriodDay(date)
                                else onDayClick(date)
                            },
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = periodHint(uiState.periodPick),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    uiState.periodMessage?.let { message ->
                        Text(
                            text = stringResource(message),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    if (uiState.canLogPeriod && !showPanel) {
                        LogPeriodButton(
                            picking = uiState.periodPick != null,
                            onClick = {
                                if (uiState.periodPick == null) viewModel.startLoggingPeriod()
                                else viewModel.cancelLoggingPeriod()
                            },
                        )
                    }
                }
            }

            Surface(
                shape = CalendarCardShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    CalendarLegend(uiState)
                }
            }
        }
        if (showSearch) {
            CalendarSearchSheet(
                days = uiState.loggedCycleDays,
                temperatureUnit = uiState.temperatureUnit,
                onDismiss = { showSearch = false },
                onDayClick = { date ->
                    showSearch = false
                    val delta = monthsTo(viewModel.uiState.value.currentMonth, date)
                    if (delta != 0) viewModel.navigateMonth(delta)
                    onDayClick(date)
                },
            )
        }
        if (showPanel) {
            PeriodConfirmPanel(
                plan = plan,
                flow = pick.flow,
                onFlow = viewModel::setPeriodFlow,
                onSave = viewModel::savePeriod,
                onCancel = viewModel::cancelLoggingPeriod,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { panelHeightPx = it.height }
                    .padding(12.dp),
            )
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomPad),
        )
    }
}

@Composable
private fun MonthNavigationHeader(
    currentMonth: YearMonth,
    today: LocalDate,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit,
    onSearch: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillNavButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.calendar_previous_month),
                onClick = onPrevious,
            )

            AnimatedContent(
                targetState = currentMonth,
                transitionSpec = {
                    val direction = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(MonthSlideSpring) { direction * it / 3 } +
                        fadeIn(MonthFadeSpring)) togetherWith
                        (slideOutHorizontally(MonthSlideSpring) { -direction * it / 3 } +
                            fadeOut(MonthFadeSpring))
                },
                modifier = Modifier.weight(1f),
                label = "calendar_month_title",
            ) { month ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FitText(
                        text = month.month.getDisplayName(TextStyle.FULL, Locale.getDefault()),
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = month.year.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillNavButton(
                    icon = Icons.Outlined.Search,
                    contentDescription = stringResource(R.string.calendar_search_logs),
                    onClick = onSearch,
                )
                PillNavButton(
                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = stringResource(R.string.calendar_next_month),
                    onClick = onNext,
                )
            }
        }
        if (currentMonth != YearMonth.from(today)) {
            FilledTonalButton(
                onClick = onToday,
                shape = RoundedCornerShape(percent = 50),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.calendar_today), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Whole months from [from] to the month containing [date]. [YearMonth.plusMonths] of this lands on that month. */
internal fun monthsTo(from: YearMonth, date: LocalDate): Int =
    ChronoUnit.MONTHS.between(from, YearMonth.from(date)).toInt()

/**
 * How a drag on the month grid should resolve.
 * A vertical or equal diagonal drag scrolls the page. A mostly horizontal drag can change the month.
 */
internal enum class MonthSwipe { Undecided, Vertical, Horizontal, Previous, Next }

internal fun monthSwipe(totalX: Float, totalY: Float, slop: Float, threshold: Float): MonthSwipe {
    if (abs(totalX) < slop && abs(totalY) < slop) return MonthSwipe.Undecided
    if (abs(totalX) <= abs(totalY)) return MonthSwipe.Vertical
    if (abs(totalX) < threshold) return MonthSwipe.Horizontal
    return if (totalX < 0f) MonthSwipe.Next else MonthSwipe.Previous
}

/** One mostly-horizontal drag past the threshold moves a single month. Left is next, right is previous. */
private fun Modifier.swipeMonths(onSwipe: (Int) -> Unit): Modifier = pointerInput(onSwipe) {
    val threshold = 56.dp.toPx()
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var totalX = 0f
        var totalY = 0f
        var horizontal = false
        var fired = false
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            if (!horizontal && change.isConsumed) break
            val delta = change.positionChange()
            totalX += delta.x
            totalY += delta.y
            val swipe = monthSwipe(totalX, totalY, slop, threshold)
            if (!horizontal) {
                when (swipe) {
                    MonthSwipe.Undecided -> continue
                    MonthSwipe.Vertical -> break
                    MonthSwipe.Horizontal, MonthSwipe.Previous, MonthSwipe.Next -> horizontal = true
                }
            }
            change.consume()
            if (!fired && (swipe == MonthSwipe.Next || swipe == MonthSwipe.Previous)) {
                fired = true
                onSwipe(if (swipe == MonthSwipe.Next) 1 else -1)
            }
        }
    }
}

@Composable
private fun PillNavButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "month_nav_press",
    )

    FilledTonalIconButton(
        onClick = onClick,
        shape = CircleShape,
        interactionSource = interactionSource,
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Icon(icon, contentDescription = contentDescription)
    }
}

@Composable
private fun WeekdayHeaderRow(firstDay: DayOfWeek) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        repeat(7) { column ->
            val day = firstDay.plus(column.toLong())
            FitText(
                text = day.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun CalendarGrid(
    yearMonth: YearMonth,
    firstDay: DayOfWeek,
    today: LocalDate,
    bleedingDays: Set<LocalDate>,
    periodDays: Set<LocalDate>,
    loggedDays: Set<LocalDate>,
    predictedDays: Set<LocalDate>,
    fertileDays: Set<LocalDate>,
    estimatedOvulationDay: LocalDate?,
    pregnancyWeekLabels: Map<LocalDate, String>,
    phaseDays: Map<LocalDate, Int>,
    selectedDays: Set<LocalDate>,
    onDayClick: (LocalDate) -> Unit,
) {
    val firstDayOfMonth = yearMonth.atDay(1)
    val startOffset = firstDay.columnsTo(firstDayOfMonth.dayOfWeek)
    val daysInMonth = yearMonth.lengthOfMonth()

    val totalCells = startOffset + daysInMonth
    val rows = (totalCells + 6) / 7

    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (row in 0 until rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                for (col in 0 until 7) {
                    val cellIndex = row * 7 + col
                    val dayNumber = cellIndex - startOffset + 1

                    if (dayNumber in 1..daysInMonth) {
                        val date = yearMonth.atDay(dayNumber)
                        val isToday = date == today
                        val isBleeding = date in bleedingDays

                        CalendarDayCell(
                            day = dayNumber,
                            isToday = isToday,
                            isPeriod = date in periodDays,
                            isBleeding = isBleeding,
                            hasOtherData = date in loggedDays && !isBleeding,
                            isPredicted = date in predictedDays,
                            isFertile = date in fertileDays,
                            isOvulation = date == estimatedOvulationDay,
                            weekLabel = pregnancyWeekLabels[date],
                            phase = phaseDays[date],
                            inRange = date in selectedDays,
                            onClick = { onDayClick(date) }.takeUnless { date.isAfter(today) },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun LogPeriodButton(picking: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "log_period_press",
    )
    FilledTonalButton(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(percent = 50),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Text(
            stringResource(if (picking) R.string.calendar_cancel else R.string.calendar_log_period),
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PeriodConfirmPanel(
    plan: PeriodRangePlan,
    flow: BleedingIntensity,
    onFlow: (BleedingIntensity) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = plan.dates.size
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CalendarCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = formatPeriodDates(plan.dates.first(), plan.dates.last()),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = pluralStringResource(R.plurals.calendar_period_day_count, count, count),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            periodNotice(plan)?.let { notice ->
                Text(
                    text = notice,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = stringResource(R.string.calendar_flow_kept),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.calendar_flow_for_days),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (option in PeriodFlows) {
                    PeriodFlowButton(
                        label = stringResource(option.labelRes()),
                        selected = option == flow,
                        onClick = { onFlow(option) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FilledTonalButton(
                    onClick = onCancel,
                    shape = RoundedCornerShape(percent = 50),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.calendar_cancel), fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onSave,
                    shape = RoundedCornerShape(percent = 50),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.calendar_save), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PeriodFlowButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "period_flow_press",
    )
    val shape = RoundedCornerShape(percent = 50)
    ToggleButton(
        checked = selected,
        onCheckedChange = { onClick() },
        shapes = ToggleButtonDefaults.shapes(shape, shape, shape),
        interactionSource = interaction,
        modifier = modifier
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false,
        )
    }
}

@Composable
private fun periodHint(pick: PeriodPick?): String = when {
    pick == null -> stringResource(R.string.calendar_hint_idle)
    pick.anchor == null -> stringResource(R.string.calendar_hint_first)
    !pick.confirming -> stringResource(R.string.calendar_hint_last)
    else -> stringResource(R.string.calendar_hint_confirm)
}

@Composable
private fun periodNotice(plan: PeriodRangePlan): String? = when {
    plan.capped && plan.droppedFuture ->
        stringResource(R.string.calendar_notice_capped_future, MAX_PERIOD_DAYS)
    plan.capped -> stringResource(R.string.calendar_notice_capped, MAX_PERIOD_DAYS)
    plan.droppedFuture -> stringResource(R.string.calendar_notice_future)
    else -> null
}

@Composable
private fun formatPeriodDates(start: LocalDate, end: LocalDate): String {
    val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    val from = start.format(format)
    if (start == end) return from
    return stringResource(R.string.calendar_dates_range, from, end.format(format))
}
