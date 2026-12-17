package com.solene.app.ui.stats

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import com.solene.app.R
import androidx.lifecycle.viewModelScope
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.datastore.UserProfile
import com.solene.app.data.fertility.FertilitySigns
import com.solene.app.data.fertility.NfpChartCycle
import com.solene.app.data.fertility.NfpChartData
import com.solene.app.data.insights.cycleChangeNotices
import com.solene.app.data.insights.SymptomPattern
import com.solene.app.data.insights.findSymptomPatterns
import com.solene.app.data.prediction.CycleHistory
import com.solene.app.data.prediction.PredictionBacktest
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.CycleStats
import com.solene.app.domain.model.TemperatureUnit
import com.solene.app.domain.repository.CycleRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/**
 * UI state for the Stats screen. [stats] is null when no completed cycle
 * falls inside the selected range.
 */
data class StatsUiState(
    val stats: CycleStats? = null,
    val periodLengths: Map<LocalDate, Int> = emptyMap(),
    /** Covers all logged cycles, whatever the time range. */
    val backtest: PredictionBacktest? = null,
    /** Notices about the latest cycles over all history; empty in pregnancy mode. */
    val cycleChanges: List<com.solene.app.text.ResText> = emptyList(),
    /** Over all history, whatever the time range; null hides the card (pregnancy mode). */
    val patterns: List<SymptomPattern>? = null,
    /** Null in pregnancy, or when no cycle has a waking temperature. */
    val nfpCycles: List<NfpChartCycle>? = null,
    val temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    val selectedTimeRange: TimeRange = TimeRange.ALL_TIME,
    val isLoading: Boolean = false,
)

enum class TimeRange(@StringRes val labelRes: Int, val months: Long?) {
    THREE_MONTHS(R.string.stats_range_3_months, 3),
    SIX_MONTHS(R.string.stats_range_6_months, 6),
    ALL_TIME(R.string.stats_range_all, null),
    ;

    fun since(today: LocalDate): LocalDate? = months?.let { today.minusMonths(it) }
}

/**
 * ViewModel for the Stats screen.
 */
@HiltViewModel
class StatsViewModel @Inject constructor(
    private val cycleRepository: CycleRepository,
    private val userPrefs: UserPreferencesRepository,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StatsUiState(isLoading = true))
    val uiState: StateFlow<StatsUiState> = _uiState.asStateFlow()
    private var profile = UserProfile()

    init {
        viewModelScope.launch {
            combine(cycleRepository.updates, userPrefs.userProfile) { _, p -> p }.collect {
                profile = it
                loadStats()
            }
        }
    }

    private fun loadStats(range: TimeRange = _uiState.value.selectedTimeRange) {
        val today = LocalDate.now(clock)
        val stats = cycleRepository.getCycleStats(range.since(today))
        val loggedDays = cycleRepository.getLoggedDays()
        val starts = CycleHistory.periodStarts(loggedDays, profile.lastPeriodDate, today)
        val periodLengths = CycleHistory.periodLengths(loggedDays, starts, today)
        _uiState.value = _uiState.value.copy(
            stats = stats,
            periodLengths = periodLengths,
            backtest = cycleRepository.getPredictionBacktest(),
            cycleChanges = cycleChanges(),
            patterns = symptomPatterns(),
            nfpCycles = nfpCycles(loggedDays, starts, today),
            temperatureUnit = profile.temperatureUnit,
            selectedTimeRange = range,
            isLoading = false,
        )
    }

    private fun nfpCycles(
        loggedDays: List<CycleDay>,
        starts: List<LocalDate>,
        today: LocalDate,
    ): List<NfpChartCycle>? {
        if (cycleRepository.getActivePregnancy() != null) return null
        val secondary = FertilitySigns.fromSetting(profile.nfpMethod).secondary ?: return null
        val charts = NfpChartData.cycles(loggedDays, starts, today, secondary)
        return charts.takeIf { list -> list.any { cycle -> cycle.days.any { it.temperature != null } } }
    }

    private fun symptomPatterns(): List<SymptomPattern>? {
        if (cycleRepository.getActivePregnancy() != null) return null
        return findSymptomPatterns(cycleRepository.getLoggedDays(), cycleRepository.getCycleStats()?.cycles.orEmpty())
    }

    private fun cycleChanges(): List<com.solene.app.text.ResText> {
        if (cycleRepository.getActivePregnancy() != null) return emptyList()
        val all = cycleRepository.getCycleStats()
        return cycleChangeNotices(
            cycleLengths = all?.cycleLengths.orEmpty(),
            lastPeriodLength = all?.lastPeriodLength ?: firstPeriodLength(),
            daysSinceLastStart = cycleRepository.getCurrentCycleDayNumber()?.minus(1),
            goal = profile.trackingGoal,
            bleedingDates = cycleRepository.getLoggedDays().filter { it.bleeding != null }.map { it.date } +
                listOfNotNull(profile.lastPeriodDate),
        )
    }

    /** A finished period before any cycle has completed, so a long first period still gets flagged. */
    private fun firstPeriodLength(): Int? {
        val today = LocalDate.now(clock)
        val days = cycleRepository.getLoggedDays()
        return CycleHistory.periodLengths(days, CycleHistory.periodStarts(days, null, today), today)
            .maxByOrNull { it.key }?.value
    }

    fun selectTimeRange(range: TimeRange) {
        if (_uiState.value.isLoading) {
            _uiState.value = _uiState.value.copy(selectedTimeRange = range)
            return
        }
        loadStats(range)
    }
}
