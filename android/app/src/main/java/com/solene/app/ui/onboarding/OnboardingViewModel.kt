package com.solene.app.ui.onboarding

import android.content.Context
import androidx.annotation.StringRes
import com.solene.app.R
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.solene.app.blockScreenshots
import com.solene.app.data.applock.AppLockStore
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.partner.PartnerRole
import com.solene.app.data.partner.PartnerStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlin.math.roundToInt

enum class BleedingScore(val score: Int, @StringRes val labelRes: Int) {
    NONE(0, R.string.onboarding_bleeding_none),
    SPOTTING(1, R.string.onboarding_bleeding_spotting),
    LIGHT(2, R.string.onboarding_bleeding_light),
    MEDIUM(3, R.string.onboarding_bleeding_medium),
    HEAVY(4, R.string.onboarding_bleeding_heavy),
}

enum class OnboardingStep {
    WELCOME,
    PERIOD_DATE,
    PERIOD_INTENSITY,
    CYCLE_INFO,
    OVULATION_TIMING,
    PERMISSIONS,
    PRIVACY,
    SHARE_WITH_PARTNER,
    PAIR_WITH_PARTNER,
}

fun stepsForRole(role: PartnerRole?): List<OnboardingStep> = when (role) {
    PartnerRole.PARTNER -> listOf(
        OnboardingStep.WELCOME,
        OnboardingStep.PERMISSIONS,
        OnboardingStep.PRIVACY,
        OnboardingStep.PAIR_WITH_PARTNER,
    )
    else -> listOf(
        OnboardingStep.WELCOME,
        OnboardingStep.PERIOD_DATE,
        OnboardingStep.PERIOD_INTENSITY,
        OnboardingStep.CYCLE_INFO,
        OnboardingStep.OVULATION_TIMING,
        OnboardingStep.PERMISSIONS,
        OnboardingStep.PRIVACY,
        OnboardingStep.SHARE_WITH_PARTNER,
    )
}

data class OnboardingUiState(
    val currentPage: Int = 0,
    // Page 0: who the phone is for. Null until picked.
    val role: PartnerRole? = null,
    val today: LocalDate,
    // Last period start, null until the user picks a date (no stock offset).
    val lastPeriodDate: LocalDate? = null,
    val showDatePicker: Boolean = false,
    // Granular daily bleeding for that period.
    val periodDayScores: List<Int> = List(7) { 0 },
    // Cycle length, null until chosen; no silent 28-day default.
    val averageCycleLength: Int? = null,
    val priorCycleLengthsText: String = "",
    // Optional ovulation and luteal timing.
    val typicalOvulationDay: Int? = null,
    val typicalLutealLength: Int? = null,
    // Privacy step: screen blocking starts off so screenshots work, and the user can turn it on.
    val blockScreenshots: Boolean = false,
    // Only a switch the user touched gets saved, so running setup again keeps what Settings says.
    val blockScreenshotsChanged: Boolean = false,
    // Tracker optional step: false leaves sharing off ("Maybe later" default).
    val shareWithPartnerNow: Boolean = false,
    // True when any reminder is already turned on (e.g. re-running onboarding from settings).
    val anyReminderEnabled: Boolean = false,
    val isCompleted: Boolean = false,
    val openPartnerAfterCompletion: Boolean = false,
    @StringRes val validationMessage: Int? = null,
) {
    val steps: List<OnboardingStep>
        get() = stepsForRole(role)

    val totalPages: Int
        get() = steps.size

    val currentStep: OnboardingStep
        get() = steps.getOrElse(currentPage) { OnboardingStep.WELCOME }

    val shouldOpenPartnerOnDone: Boolean
        get() = if (role == PartnerRole.PARTNER) true else shareWithPartnerNow

    val averagePeriodLength: Int
        get() = periodDayScores.indexOfLast { it > 0 }.let { last ->
            if (last >= 0) last + 1 else 0
        }

    private val priorCycleLengthTokens: List<String>
        get() = priorCycleLengthsText
            .split(",", " ", ";", "\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    val priorCycleLengths: List<Int>
        get() = priorCycleLengthTokens
            .mapNotNull { it.toIntOrNull() }
            .filter { it in CYCLE_LENGTH_RANGE }

    val hasInvalidPriorCycleLengths: Boolean
        get() = priorCycleLengthTokens.any { it.toIntOrNull() !in CYCLE_LENGTH_RANGE }
}

private val CYCLE_LENGTH_RANGE = 18..60
private val OVULATION_DAY_RANGE = 8..40
private val LUTEAL_LENGTH_RANGE = 8..20

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val userPrefs: UserPreferencesRepository,
    private val partnerStore: PartnerStore,
    private val clock: Clock,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState(today = LocalDate.now(clock)))
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val profile = userPrefs.userProfile.first()
            val appLockOn = AppLockStore(appContext).settings.first().enabled
            val remindersOn = profile.reminderEnabled ||
                profile.periodReminderEnabled ||
                profile.pillReminderEnabled ||
                profile.patchReminderEnabled ||
                profile.ringReminderEnabled ||
                profile.shotReminderEnabled ||
                profile.implantReminderEnabled ||
                profile.iudReminderEnabled ||
                profile.temperatureReminderEnabled ||
                profile.wellbeingCheckEnabled
            _uiState.update {
                it.copy(
                    anyReminderEnabled = remindersOn,
                    blockScreenshots = blockScreenshots(profile.hideAppContent, appLockOn, profile.allowScreenshots),
                )
            }
        }
    }

    fun nextPage() {
        val state = _uiState.value
        val message = validationForStep(state.currentStep, state, LocalDate.now(clock))
        if (message != null) {
            _uiState.update { it.copy(validationMessage = message) }
            return
        }
        if (state.currentPage < state.totalPages - 1) {
            _uiState.update {
                it.copy(
                    currentPage = it.currentPage + 1,
                    validationMessage = null,
                )
            }
        }
    }

    fun previousPage() {
        _uiState.update {
            if (it.currentPage > 0) it.copy(currentPage = it.currentPage - 1, validationMessage = null) else it
        }
    }

    fun setRole(role: PartnerRole) {
        _uiState.update { it.copy(role = role, validationMessage = null) }
    }

    fun setLastPeriodDate(date: LocalDate) {
        _uiState.update {
            it.copy(
                lastPeriodDate = date,
                showDatePicker = false,
                validationMessage = null,
            )
        }
    }

    fun toggleDatePicker() {
        _uiState.update { it.copy(showDatePicker = !it.showDatePicker) }
    }

    fun setPeriodDayScore(dayIndex: Int, score: Int) {
        _uiState.update { state ->
            val updated = state.periodDayScores.toMutableList()
            if (dayIndex in updated.indices) {
                updated[dayIndex] = score.coerceIn(0, 4)
                state.copy(periodDayScores = updated, validationMessage = null)
            } else {
                state
            }
        }
    }

    fun setCycleLength(length: Int?) {
        _uiState.update { it.copy(averageCycleLength = length, validationMessage = null) }
    }

    fun setPriorCycleLengthsText(value: String) {
        _uiState.update { it.copy(priorCycleLengthsText = value) }
    }

    fun setTypicalOvulationDay(day: Int?) {
        _uiState.update { it.copy(typicalOvulationDay = day, validationMessage = null) }
    }

    fun setTypicalLutealLength(days: Int?) {
        _uiState.update { it.copy(typicalLutealLength = days, validationMessage = null) }
    }

    fun setBlockScreenshots(block: Boolean) {
        _uiState.update { it.copy(blockScreenshots = block, blockScreenshotsChanged = true, validationMessage = null) }
    }

    fun setShareWithPartnerNow(shareNow: Boolean) {
        _uiState.update { it.copy(shareWithPartnerNow = shareNow, validationMessage = null) }
    }

    fun completeOnboarding() {
        val state = _uiState.value
        val message = validationForCompletion(state, LocalDate.now(clock))
        if (message != null) {
            _uiState.update { it.copy(validationMessage = message) }
            return
        }
        persist(state, openPartnerAfter = state.shouldOpenPartnerOnDone)
    }

    fun skipCurrentStep() {
        val state = _uiState.value
        when (state.currentStep) {
            OnboardingStep.OVULATION_TIMING -> {
                _uiState.update {
                    it.copy(
                        typicalOvulationDay = null,
                        typicalLutealLength = null,
                        currentPage = (it.currentPage + 1).coerceAtMost(it.totalPages - 1),
                        validationMessage = null,
                    )
                }
            }
            OnboardingStep.PRIVACY -> {
                _uiState.update {
                    it.copy(
                        blockScreenshots = false,
                        blockScreenshotsChanged = false,
                        currentPage = (it.currentPage + 1).coerceAtMost(it.totalPages - 1),
                        validationMessage = null,
                    )
                }
            }
            else -> {
                val updated = state.copy(shareWithPartnerNow = false)
                _uiState.update { it.copy(shareWithPartnerNow = false) }
                val message = validationForCompletion(updated, LocalDate.now(clock))
                if (message != null) {
                    _uiState.update { it.copy(validationMessage = message) }
                    return
                }
                persist(updated, openPartnerAfter = false)
            }
        }
    }

    private fun persist(state: OnboardingUiState, openPartnerAfter: Boolean) {
        viewModelScope.launch {
            // Role first: finishing onboarding swaps to Home, which reads it.
            partnerStore.setRole(state.role ?: PartnerRole.TRACKER)
            if (state.blockScreenshotsChanged) {
                userPrefs.updateHideAppContent(state.blockScreenshots)
                userPrefs.updateAllowScreenshots(!state.blockScreenshots)
            }
            if (state.role == PartnerRole.PARTNER) {
                userPrefs.markOnboardingCompleted()
                _uiState.update {
                    it.copy(
                        isCompleted = true,
                        openPartnerAfterCompletion = openPartnerAfter,
                        validationMessage = null,
                    )
                }
                return@launch
            }
            val periodLength = state.averagePeriodLength
            val cycleLength = state.averageCycleLength
                ?: state.priorCycleLengths.averageOrNull()?.roundToInt()
                ?: return@launch
            val start = state.lastPeriodDate ?: return@launch

            // Persist the granular period days as real logged data (not stock).
            // This must happen before completeOnboarding: flipping the flag swaps
            // the nav graph to Home, which clears this ViewModel and its scope.
            val logged = state.periodDayScores
                .take(periodLength)
                .mapIndexedNotNull { index, score ->
                    if (score <= 0) return@mapIndexedNotNull null
                    com.solene.app.domain.model.CycleDay(
                        date = start.plusDays(index.toLong()),
                        cycleDayNumber = index + 1,
                        bleeding = when (score) {
                            1 -> com.solene.app.domain.model.BleedingIntensity.SPOTTING
                            2 -> com.solene.app.domain.model.BleedingIntensity.LIGHT
                            3 -> com.solene.app.domain.model.BleedingIntensity.MEDIUM
                            4 -> com.solene.app.domain.model.BleedingIntensity.HEAVY
                            else -> null
                        },
                    )
                }
            userPrefs.saveLoggedCycleDays(logged)
            userPrefs.completeOnboarding(
                lastPeriodDate = start,
                avgCycleLength = cycleLength,
                avgPeriodLength = periodLength,
                lastPeriodDailyScores = state.periodDayScores.take(periodLength),
                priorCycleLengths = state.priorCycleLengths,
                typicalOvulationDay = state.typicalOvulationDay,
                typicalLutealLength = state.typicalLutealLength,
            )
            _uiState.update {
                it.copy(
                    isCompleted = true,
                    openPartnerAfterCompletion = openPartnerAfter,
                    validationMessage = null,
                )
            }
        }
    }
}

internal fun validationForStep(
    step: OnboardingStep,
    state: OnboardingUiState,
    today: LocalDate,
): Int? = when (step) {
    OnboardingStep.WELCOME -> if (state.role == null) R.string.onboarding_err_role else null
    OnboardingStep.PERIOD_DATE -> when {
        state.lastPeriodDate == null -> R.string.onboarding_err_period_date
        state.lastPeriodDate.isAfter(today) -> R.string.onboarding_err_period_future
        else -> null
    }
    OnboardingStep.PERIOD_INTENSITY -> if (state.periodDayScores.none { it > 0 }) {
        R.string.onboarding_err_flow
    } else null
    OnboardingStep.CYCLE_INFO -> when {
        state.averageCycleLength == null && state.priorCycleLengths.isEmpty() ->
            R.string.onboarding_err_cycle
        state.averageCycleLength != null && state.averageCycleLength !in CYCLE_LENGTH_RANGE ->
            R.string.onboarding_err_cycle_range
        state.hasInvalidPriorCycleLengths ->
            R.string.onboarding_err_prior
        else -> null
    }
    OnboardingStep.OVULATION_TIMING -> when {
        state.typicalOvulationDay != null && state.typicalOvulationDay !in OVULATION_DAY_RANGE ->
            R.string.onboarding_err_ovulation
        state.typicalLutealLength != null && state.typicalLutealLength !in LUTEAL_LENGTH_RANGE ->
            R.string.onboarding_err_luteal
        else -> null
    }
    OnboardingStep.PERMISSIONS,
    OnboardingStep.PRIVACY,
    OnboardingStep.SHARE_WITH_PARTNER,
    OnboardingStep.PAIR_WITH_PARTNER,
    -> null
}

internal fun validationForCompletion(state: OnboardingUiState, today: LocalDate): Int? =
    state.steps.firstNotNullOfOrNull { step -> validationForStep(step, state, today) }

private fun List<Int>.averageOrNull(): Double? =
    if (isEmpty()) null else average()
