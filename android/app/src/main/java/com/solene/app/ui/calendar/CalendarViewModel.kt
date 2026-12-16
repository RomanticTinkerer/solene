package com.solene.app.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.insights.predictedOvulation
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.TemperatureUnit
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
    /** Full logged days, oldest first, for search. */
    val loggedCycleDays: List<CycleDay> = emptyList(),
    val predictedBleedingDays: Set<LocalDate> = emptySet(),
    val fertileDays: Set<LocalDate> = emptySet(),
    val estimatedOvulationDay: LocalDate? = null,
    val pregnancyWeekLabels: Map<LocalDate, String> = emptyMap(),
    /** Fertility-rule phase (1 to 3) per day, from the same rules as the Home card. */
    val phaseDays: Map<LocalDate, Int> = emptyMap(),
    val today: LocalDate,
    val temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
)

/**
 * ViewModel for the Calendar screen.
 */
@HiltViewModel
class CalendarViewModel @Inject constructor(
    private val cycleRepository: CycleRepository,
    private val userPrefs: UserPreferencesRepository,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        LocalDate.now(clock).let { CalendarUiState(currentMonth = YearMonth.from(it), today = it) },
    )
    val uiState: StateFlow<CalendarUiState> = _uiState.asStateFlow()
    private val refreshTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var temperatureUnit = TemperatureUnit.CELSIUS

    init {
        viewModelScope.launch {
            userPrefs.userProfile.collect { profile ->
                temperatureUnit = profile.temperatureUnit
                _uiState.value = _uiState.value.copy(temperatureUnit = profile.temperatureUnit)
            }
        }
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
        val month = keptMonth(old.currentMonth, old.today, today)
        val ovulationDay = predictedOvulation(cycleRepository, today)
        val fertileDays = if (ovulationDay != null) {
            (1L..5L).map { ovulationDay.minusDays(it) }.toSet()
        } else {
            emptySet()
        }
        val logged = cycleRepository.getLoggedDays()
        _uiState.value = old.copy(
            // Jump to the new month when "today" moves, e.g. a simulated date is set.
            currentMonth = month,
            bleedingDays = cycleRepository.getBleedingDays().toSet(),
            loggedDays = logged.map { it.date }.toSet(),
            loggedCycleDays = logged,
            predictedBleedingDays = cycleRepository.getPredictedBleedingDays().toSet(),
            fertileDays = fertileDays,
            estimatedOvulationDay = ovulationDay,
            pregnancyWeekLabels = weekLabelsFor(month),
            phaseDays = cycleRepository.getFertilityPhasesForMonth(month.year, month.monthValue),
            today = today,
            temperatureUnit = temperatureUnit,
        )
    }

    fun navigateMonth(delta: Int) {
        showMonth(_uiState.value.currentMonth.plusMonths(delta.toLong()))
    }

    /** Back to the month that contains today, and refresh that month's markers. */
    fun jumpToToday() {
        val today = LocalDate.now(clock)
        showMonth(YearMonth.from(today), today)
    }

    private fun showMonth(month: YearMonth, today: LocalDate = _uiState.value.today) {
        _uiState.value = _uiState.value.copy(
            currentMonth = month,
            today = today,
            pregnancyWeekLabels = weekLabelsFor(month),
            phaseDays = cycleRepository.getFertilityPhasesForMonth(month.year, month.monthValue),
        )
    }

    private fun weekLabelsFor(month: YearMonth): Map<LocalDate, String> =
        cycleRepository.getPregnancyWeekStartsForMonth(month.year, month.monthValue)
            .mapValues { (_, week) -> "W$week" }
}

/**
 * The month to keep when data reloads. A same-day refresh keeps a month the user
 * opened. A new today (midnight, or a simulated date) jumps to that month.
 */
internal fun keptMonth(shown: YearMonth, shownToday: LocalDate, today: LocalDate): YearMonth =
    if (today == shownToday) shown else YearMonth.from(today)
