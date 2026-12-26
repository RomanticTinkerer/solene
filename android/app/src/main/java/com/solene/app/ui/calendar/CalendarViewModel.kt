package com.solene.app.ui.calendar

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.solene.app.R
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.insights.predictedOvulation
import com.solene.app.data.partner.PartnerRole
import com.solene.app.data.partner.PartnerStore
import com.solene.app.data.prediction.CycleHistory
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.TemperatureUnit
import com.solene.app.domain.model.WeekStart
import com.solene.app.domain.repository.CycleRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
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
    /** Every day with bleeding, period or not. */
    val bleedingDays: Set<LocalDate> = emptySet(),
    /** The bleeding days that belong to a period that counts. */
    val periodDays: Set<LocalDate> = emptySet(),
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
    val weekStart: WeekStart = WeekStart.PHONE,
    /** False in pregnancy mode and for the partner role. */
    val canLogPeriod: Boolean = false,
    /** Non-null while a period range is being picked or confirmed. */
    val periodPick: PeriodPick? = null,
    /** Shown under the calendar hint when the last tap could not start a save. */
    @StringRes val periodMessage: Int? = null,
    /** Snackbar text. [CalendarNotice.undoToken] is set when Undo can take the bleeding off again. */
    val notice: CalendarNotice? = null,
    /** Two bleeds close together, so Solene asks which one was her period. Same card as on Home. */
    val unclearBleed: CycleHistory.UnclearBleed? = null,
    val unclearBleedBothCount: Boolean = false,
)

/** First tap, then last tap, then the confirm step. */
data class PeriodPick(
    val anchor: LocalDate? = null,
    val end: LocalDate? = null,
    val confirming: Boolean = false,
    val flow: BleedingIntensity = BleedingIntensity.MEDIUM,
)

data class CalendarNotice(
    val id: Int,
    @StringRes val message: Int,
    val undoToken: Int? = null,
)

/** What the last period log added: [flow] on each of these days, which looked like [before] until then. */
private class PeriodUndo(val token: Int, val flow: BleedingIntensity, val before: List<CycleDay>)

/**
 * ViewModel for the Calendar screen.
 */
@HiltViewModel
class CalendarViewModel @Inject constructor(
    private val cycleRepository: CycleRepository,
    private val userPrefs: UserPreferencesRepository,
    private val partnerStore: PartnerStore,
    private val clock: Clock,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        LocalDate.now(clock).let { CalendarUiState(currentMonth = YearMonth.from(it), today = it) },
    )
    val uiState: StateFlow<CalendarUiState> = _uiState.asStateFlow()
    private val refreshTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var temperatureUnit = TemperatureUnit.CELSIUS
    private var partnerMode = false
    private var loaded = false
    private var noticeId = 0
    private var undoToken = 0
    private var undo: PeriodUndo? = null

    init {
        viewModelScope.launch {
            partnerStore.settings.collect { settings ->
                partnerMode = settings.role == PartnerRole.PARTNER
                if (loaded) publishAccess()
            }
        }
        viewModelScope.launch {
            userPrefs.userProfile.collect { profile ->
                temperatureUnit = profile.temperatureUnit
                _uiState.value = _uiState.value.copy(temperatureUnit = profile.temperatureUnit, weekStart = profile.weekStart)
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

    fun startLoggingPeriod() {
        if (!_uiState.value.canLogPeriod) return
        _uiState.value = _uiState.value.copy(periodPick = PeriodPick(), periodMessage = null)
    }

    fun cancelLoggingPeriod() {
        _uiState.value = _uiState.value.copy(periodPick = null, periodMessage = null)
    }

    fun setPeriodFlow(flow: BleedingIntensity) {
        val pick = _uiState.value.periodPick ?: return
        _uiState.value = _uiState.value.copy(periodPick = pick.copy(flow = flow))
    }

    fun pickPeriodDay(date: LocalDate) {
        val state = _uiState.value
        val pick = state.periodPick ?: return
        if (!state.canLogPeriod || date.isAfter(state.today)) return
        val anchor = pick.anchor
        if (anchor == null) {
            _uiState.value = state.copy(periodPick = pick.copy(anchor = date), periodMessage = null)
            return
        }
        val plan = planPeriodRange(anchor, date, pick.flow, state.today, state.loggedCycleDays)
        if (plan.dates.isEmpty()) {
            _uiState.value = state.copy(periodMessage = R.string.calendar_err_future)
            return
        }
        if (plan.toSave.isEmpty()) {
            _uiState.value = state.copy(
                periodPick = pick.copy(end = null, confirming = false),
                periodMessage = R.string.calendar_err_existing_flow,
            )
            return
        }
        _uiState.value = state.copy(
            periodPick = pick.copy(end = date, confirming = true),
            periodMessage = null,
        )
    }

    /** Writes each changed day through [CycleRepository.saveCycleDay], same as the day log. */
    fun savePeriod() {
        val state = _uiState.value
        val pick = state.periodPick ?: return
        val anchor = pick.anchor ?: return
        val end = pick.end ?: return
        val plan = planPeriodRange(
            anchor,
            end,
            pick.flow,
            LocalDate.now(clock),
            cycleRepository.getLoggedDays(),
        )
        _uiState.value = state.copy(periodPick = null, periodMessage = null)
        if (plan.toSave.isEmpty()) {
            showNotice(
                if (plan.dates.isEmpty()) R.string.calendar_err_future else R.string.calendar_err_existing_flow,
            )
            return
        }
        plan.toSave.forEach { cycleRepository.saveCycleDay(it) }
        undoToken += 1
        undo = PeriodUndo(undoToken, pick.flow, plan.undo)
        showNotice(R.string.calendar_period_logged, undoToken)
    }

    fun undoPeriod(token: Int) {
        val pending = undo ?: return
        if (pending.token != token) return
        undo = null
        val state = _uiState.value
        _uiState.value = state.copy(notice = state.notice?.takeUnless { it.undoToken == token })
        pending.before.forEach { before ->
            cycleRepository.changeCycleDay(before.date) { it.withoutAddedBleeding(pending.flow, before) }
        }
    }

    fun dismissNotice(id: Int) {
        val notice = _uiState.value.notice ?: return
        if (notice.id != id) return
        if (notice.undoToken != null && undo?.token == notice.undoToken) undo = null
        _uiState.value = _uiState.value.copy(notice = null)
    }

    private fun showNotice(@StringRes message: Int, undoToken: Int? = null) {
        noticeId += 1
        _uiState.value = _uiState.value.copy(notice = CalendarNotice(noticeId, message, undoToken))
    }

    private fun publishAccess() {
        val can = canLogPeriod()
        val old = _uiState.value
        if (old.canLogPeriod == can && (can || old.periodPick == null)) return
        _uiState.value = old.copy(
            canLogPeriod = can,
            periodPick = if (can) old.periodPick else null,
            periodMessage = if (can) old.periodMessage else null,
        )
    }

    private fun canLogPeriod(): Boolean =
        cycleRepository.getActivePregnancy() == null && !partnerMode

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
        val unclearBleed = cycleRepository.getUnclearBleed()
        loaded = true
        val can = canLogPeriod()
        _uiState.value = old.copy(
            // Jump to the new month when "today" moves, e.g. a simulated date is set.
            currentMonth = month,
            bleedingDays = cycleRepository.getBleedingDays().toSet(),
            periodDays = cycleRepository.getPeriodDays(),
            loggedDays = logged.map { it.date }.toSet(),
            loggedCycleDays = logged,
            predictedBleedingDays = cycleRepository.getPredictedBleedingDays().toSet(),
            fertileDays = fertileDays,
            estimatedOvulationDay = ovulationDay,
            pregnancyWeekLabels = weekLabelsFor(month),
            phaseDays = cycleRepository.getFertilityPhasesForMonth(month.year, month.monthValue),
            today = today,
            temperatureUnit = temperatureUnit,
            canLogPeriod = can,
            periodPick = if (can) old.periodPick else null,
            periodMessage = if (can) old.periodMessage else null,
            unclearBleed = unclearBleed.takeUnless { partnerMode },
            unclearBleedBothCount = unclearBleed?.later in cycleRepository.getPeriodStarts(),
        )
    }

    fun answerUnclearBleed(bleed: CycleHistory.UnclearBleed, earlierWasPeriod: Boolean, laterWasPeriod: Boolean) {
        viewModelScope.launch { cycleRepository.answerUnclearBleed(bleed, earlierWasPeriod, laterWasPeriod) }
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
            .mapValues { (_, week) -> context.getString(R.string.calendar_week_short, week) }
}

/**
 * The month to keep when data reloads. A same-day refresh keeps a month the user
 * opened. A new today (midnight, or a simulated date) jumps to that month.
 */
internal fun keptMonth(shown: YearMonth, shownToday: LocalDate, today: LocalDate): YearMonth =
    if (today == shownToday) shown else YearMonth.from(today)
