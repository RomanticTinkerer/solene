package com.solene.app.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.solene.app.domain.repository.CycleRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

/**
 * UI state for the Calendar screen.
 */
data class CalendarUiState(
    val currentMonth: YearMonth,
    val bleedingDays: Set<LocalDate> = emptySet(),
    /** Days with anything logged, bleeding or not. */
    val loggedDays: Set<LocalDate> = emptySet(),
    val predictedBleedingDays: Set<LocalDate> = emptySet(),
    val fertileDays: Set<LocalDate> = emptySet(),
    val estimatedOvulationDay: LocalDate? = null,
    val pregnancyWeekLabels: Map<LocalDate, String> = emptyMap(),
    /** Fertility-rule phase (1 to 3) per day, from the same rules as the Home card. */
    val phaseDays: Map<LocalDate, Int> = emptyMap(),
    val today: LocalDate,
)

/**
 * ViewModel for the Calendar screen.
 */
@HiltViewModel
class CalendarViewModel @Inject constructor(
    private val cycleRepository: CycleRepository,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        LocalDate.now(clock).let { CalendarUiState(currentMonth = YearMonth.from(it), today = it) },
    )
    val uiState: StateFlow<CalendarUiState> = _uiState.asStateFlow()
    private val refreshTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    init {
        viewModelScope.launch {
            merge(cycleRepository.updates, refreshTrigger).collect {
                cycleRepository.updates.first()
                loadCalendarData()
            }
        }
    }

    fun refresh() {
        refreshTrigger.tryEmit(Unit)
    }

    private fun loadCalendarData() {
        val today = LocalDate.now(clock)
        val old = _uiState.value
        val month = if (today == old.today) old.currentMonth else YearMonth.from(today)
        val fertilityStatus = cycleRepository.getFertilityStatus()
        val cycleStart = cycleRepository.getCurrentCycleDayNumber()?.let { today.minusDays(it - 1L) }
        val ovulationDay = if (fertilityStatus.fertilityTracked && cycleStart != null) {
            cycleRepository.getPredictionInternals()?.prediction?.predictedOvulationDay
                ?.let { day -> cycleStart.plusDays(day - 1L) }
        } else {
            null
        }
        val fertileDays = if (ovulationDay != null) {
            (1L..5L).map { ovulationDay.minusDays(it) }.toSet()
        } else {
            emptySet()
        }
        _uiState.value = old.copy(
            // Jump to the new month when "today" moves, e.g. a simulated date is set.
            currentMonth = month,
            bleedingDays = cycleRepository.getBleedingDays().toSet(),
            loggedDays = cycleRepository.getLoggedDays().map { it.date }.toSet(),
            predictedBleedingDays = cycleRepository.getPredictedBleedingDays().toSet(),
            fertileDays = fertileDays,
            estimatedOvulationDay = ovulationDay,
            pregnancyWeekLabels = weekLabelsFor(month),
            phaseDays = cycleRepository.getFertilityPhasesForMonth(month.year, month.monthValue),
            today = today,
        )
    }

    fun navigateMonth(delta: Int) {
        val nextMonth = _uiState.value.currentMonth.plusMonths(delta.toLong())
        _uiState.value = _uiState.value.copy(
            currentMonth = nextMonth,
            pregnancyWeekLabels = weekLabelsFor(nextMonth),
            phaseDays = cycleRepository.getFertilityPhasesForMonth(nextMonth.year, nextMonth.monthValue),
        )
    }

    private fun weekLabelsFor(month: YearMonth): Map<LocalDate, String> =
        cycleRepository.getPregnancyWeekStartsForMonth(month.year, month.monthValue)
            .mapValues { (_, week) -> "W$week" }
}
