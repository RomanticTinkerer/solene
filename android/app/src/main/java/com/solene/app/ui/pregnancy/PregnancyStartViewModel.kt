package com.solene.app.ui.pregnancy

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.solene.app.R
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.partner.PartnerStore
import com.solene.app.data.partner.ShareField
import com.solene.app.data.pregnancy.BodyParams
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.domain.repository.CycleRepository
import com.solene.app.text.ResText
import com.solene.app.text.text
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

enum class PregnancyStartStep { WELCOME, DATES, CHANGES, TOOLS, PARTNER, DONE }

data class PregnancyStartUiState(
    val today: LocalDate,
    val page: Int,
    val steps: List<PregnancyStartStep>,
    val lastPeriod: LocalDate,
    val useDueDate: Boolean,
    val shareWeek: Boolean,
    val partnerLabel: String,
    val bodyParams: BodyParams,
    val started: Boolean,
) {
    val step: PregnancyStartStep get() = steps[page.coerceIn(steps.indices)]
    val dueDate: LocalDate get() = PregnancyDates.dueDateFromLastPeriod(lastPeriod)
    val age: PregnancyDates.GestationalAge? get() = PregnancyDates.gestationalAge(dueDate, today)
    val dateError: ResText? get() = pregnancyStartDateError(lastPeriod, today, useDueDate)
}

/** Why these dates can't belong to a pregnancy that's going on [today], or null when they can. */
internal fun pregnancyStartDateError(lastPeriod: LocalDate, today: LocalDate, useDueDate: Boolean): ResText? = when {
    lastPeriod.isAfter(today) ->
        text(if (useDueDate) R.string.pregnancy_due_too_far else R.string.pregnancy_period_in_future)
    lastPeriod.isBefore(today.minusWeeks(PregnancyDates.MAX_GESTATION_WEEKS.toLong())) ->
        if (useDueDate) {
            text(R.string.pregnancy_due_too_old)
        } else {
            text(R.string.pregnancy_period_too_old, PregnancyDates.MAX_GESTATION_WEEKS)
        }
    else -> null
}

/** Same check for a due date that's changed later on, on Home or in Settings. */
internal fun dueDateError(dueDate: LocalDate, today: LocalDate): ResText? =
    pregnancyStartDateError(PregnancyDates.lastPeriodFromDueDate(dueDate), today, useDueDate = true)

/** Nothing is saved until [start], so leaving the flow early changes nothing. */
@HiltViewModel
class PregnancyStartViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val cycleRepository: CycleRepository,
    private val userPrefs: UserPreferencesRepository,
    private val partnerStore: PartnerStore,
    private val clock: Clock,
) : ViewModel() {

    init {
        if (KEY_LAST_PERIOD !in savedState) {
            viewModelScope.launch {
                cycleRepository.updates.first()
                val today = LocalDate.now(clock)
                // The setup date goes stale once periods are logged, so the day log comes first.
                val logged = cycleRepository.getCurrentCycleDayNumber()?.let { today.minusDays(it - 1L) }
                val start = logged ?: userPrefs.userProfile.first().lastPeriodDate ?: today
                savedState[KEY_SHARE] = ShareField.PREGNANCY in partnerStore.settings.first().shared
                savedState[KEY_LAST_PERIOD] = start.toString()
            }
        }
    }

    val uiState: StateFlow<PregnancyStartUiState?> = combine(
        savedState.getStateFlow<String?>(KEY_LAST_PERIOD, null),
        savedState.getStateFlow(KEY_PAGE, 0),
        savedState.getStateFlow(KEY_DUE_MODE, false),
        savedState.getStateFlow(KEY_SHARE, false),
        savedState.getStateFlow(KEY_STARTED, false),
    ) { lastPeriod, page, useDueDate, share, started ->
        Snapshot(lastPeriod, page, useDueDate, share, started)
    }.combine(userPrefs.userProfile) { s, profile -> s to profile }
        .combine(partnerStore.settings) { (s, profile), partner ->
            val lastPeriod = s.lastPeriod?.let(PregnancyDates::parseDate) ?: return@combine null
            PregnancyStartUiState(
                today = LocalDate.now(clock),
                page = s.page,
                steps = PregnancyStartStep.entries.filter { it != PregnancyStartStep.PARTNER || partner.paired },
                lastPeriod = lastPeriod,
                useDueDate = s.useDueDate,
                shareWeek = s.share,
                partnerLabel = partner.partnerLabel,
                bodyParams = BodyParams(profile.heightCm, profile.weightKg, profile.bodyFrame),
                started = s.started,
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun next() {
        val state = uiState.value ?: return
        if (state.step == PregnancyStartStep.DATES && state.dateError != null) return
        savedState[KEY_PAGE] = (state.page + 1).coerceAtMost(state.steps.lastIndex)
    }

    fun back() {
        savedState[KEY_PAGE] = ((savedState.get<Int>(KEY_PAGE) ?: 0) - 1).coerceAtLeast(0)
    }

    fun setLastPeriod(date: LocalDate) {
        savedState[KEY_LAST_PERIOD] = date.toString()
        savedState[KEY_COUNTED] = false
    }

    fun setDueDate(date: LocalDate) {
        savedState[KEY_LAST_PERIOD] = PregnancyDates.lastPeriodFromDueDate(date).toString()
        savedState[KEY_COUNTED] = true
    }

    fun setUseDueDate(on: Boolean) {
        savedState[KEY_DUE_MODE] = on
    }

    fun setShareWeek(on: Boolean) {
        savedState[KEY_SHARE] = on
    }

    private var starting = false

    fun start() {
        val state = uiState.value ?: return
        if (state.dateError != null || starting) return
        starting = true
        viewModelScope.launch {
            if (PregnancyStartStep.PARTNER in state.steps) partnerStore.setShared(ShareField.PREGNANCY, state.shareWeek)
            userPrefs.startPregnancy(state.lastPeriod, state.dueDate, lastPeriodCounted = savedState[KEY_COUNTED] ?: false)
            // Only now, because leaving the screen clears this scope and would cancel the writes.
            savedState[KEY_STARTED] = true
        }
    }

    private data class Snapshot(
        val lastPeriod: String?,
        val page: Int,
        val useDueDate: Boolean,
        val share: Boolean,
        val started: Boolean,
    )

    private companion object {
        const val KEY_LAST_PERIOD = "last_period"
        const val KEY_COUNTED = "last_period_counted"
        const val KEY_PAGE = "page"
        const val KEY_DUE_MODE = "due_mode"
        const val KEY_SHARE = "share_week"
        const val KEY_STARTED = "started"
    }
}
