package com.solene.app.ui.calendar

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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.ui.components.FitText
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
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

/**
 * Calendar screen showing a monthly cycle grid with shape-coded markers.
 */
@Composable
fun CalendarScreen(
    onDayClick: (LocalDate) -> Unit,
    viewModel: CalendarViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showSearch by remember { mutableStateOf(false) }
    val swipeMonth = remember(viewModel) { viewModel::navigateMonth }

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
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
                    WeekdayHeaderRow()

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
                            today = uiState.today,
                            bleedingDays = uiState.bleedingDays,
                            loggedDays = uiState.loggedDays,
                            predictedDays = uiState.predictedBleedingDays,
                            fertileDays = uiState.fertileDays,
                            estimatedOvulationDay = uiState.estimatedOvulationDay,
                            pregnancyWeekLabels = uiState.pregnancyWeekLabels,
                            phaseDays = uiState.phaseDays,
                            onDayClick = onDayClick,
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = "Tap a day to log or edit it",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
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
                    CalendarLegend(
                        hasPregnancyWeeks = uiState.pregnancyWeekLabels.isNotEmpty(),
                        hasPhases = uiState.phaseDays.isNotEmpty(),
                    )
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
                contentDescription = "Previous month",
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
                    contentDescription = "Search logs",
                    onClick = onSearch,
                )
                PillNavButton(
                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "Next month",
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
                Text("Today", fontWeight = FontWeight.SemiBold)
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
private fun WeekdayHeaderRow() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        val daysOfWeek = listOf(
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY,
            DayOfWeek.SUNDAY,
        )
        daysOfWeek.forEach { day ->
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
    today: LocalDate,
    bleedingDays: Set<LocalDate>,
    loggedDays: Set<LocalDate>,
    predictedDays: Set<LocalDate>,
    fertileDays: Set<LocalDate>,
    estimatedOvulationDay: LocalDate?,
    pregnancyWeekLabels: Map<LocalDate, String>,
    phaseDays: Map<LocalDate, Int>,
    onDayClick: (LocalDate) -> Unit,
) {
    val firstDayOfMonth = yearMonth.atDay(1)
    // Monday = 1, so offset = dayOfWeek - 1
    val startOffset = firstDayOfMonth.dayOfWeek.value - 1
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
                            isBleeding = isBleeding,
                            hasOtherData = date in loggedDays && !isBleeding,
                            isPredicted = date in predictedDays,
                            isFertile = date in fertileDays,
                            isOvulation = date == estimatedOvulationDay,
                            weekLabel = pregnancyWeekLabels[date],
                            phase = phaseDays[date],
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
