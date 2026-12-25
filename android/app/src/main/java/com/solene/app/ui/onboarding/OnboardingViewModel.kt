package com.solene.app.ui.onboarding

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.solene.app.R
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.partner.PartnerRole
import com.solene.app.data.partner.PartnerStore
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.repository.CycleRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Clock
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

enum class BleedingScore(val score: Int, @StringRes val labelRes: Int) {
    SPOTTING(1, R.string.onboarding_bleeding_spotting),
    LIGHT(2, R.string.onboarding_bleeding_light),
    MEDIUM(3, R.string.onboarding_bleeding_medium),
    HEAVY(4, R.string.onboarding_bleeding_heavy),
}

enum class OnboardingStep {
    WELCOME,
    GOAL,
    PERIOD_DATE,
    PERIOD_LENGTH,
    CYCLE_LENGTH,
    REMINDERS,
    PERMISSIONS,
    PRIVACY,
    SHARE_WITH_PARTNER,
    PAIR_WITH_PARTNER,
}

/**
 * The pages for who's using Solene and what she answered so far. A period or a cycle length that's
 * already in her logs (an import, or setup run again) isn't asked.
 */
fun stepsFor(
    role: PartnerRole?,
    pregnant: Boolean = false,
    noPeriodDate: Boolean = false,
    hasPeriod: Boolean = false,
    knowsCycle: Boolean = false,
): List<OnboardingStep> = when (role) {
    PartnerRole.PARTNER -> listOf(
        OnboardingStep.WELCOME,
        OnboardingStep.PERMISSIONS,
        OnboardingStep.PRIVACY,
        OnboardingStep.PAIR_WITH_PARTNER,
    )
    else -> buildList {
        add(OnboardingStep.WELCOME)
        add(OnboardingStep.GOAL)
        if (!pregnant) {
            if (!hasPeriod) {
                add(OnboardingStep.PERIOD_DATE)
                if (!noPeriodDate) add(OnboardingStep.PERIOD_LENGTH)
            }
            if (!knowsCycle) add(OnboardingStep.CYCLE_LENGTH)
        }
        add(OnboardingStep.REMINDERS)
        add(OnboardingStep.PRIVACY)
        add(OnboardingStep.SHARE_WITH_PARTNER)
    }
}

/** Everything she answered. Kept in saved state, so turning the phone or Android closing Solene loses nothing. */
@Serializable
data class SetupAnswers(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    val role: PartnerRole? = null,
    val pregnant: Boolean = false,
    val lastPeriod: String? = null,
    val noPeriodDate: Boolean = false,
    val periodLength: Int = DEFAULT_PERIOD_LENGTH,
    val stillGoing: Boolean = false,
    // One per day, Medium until she changes it.
    val scores: List<Int> = List(MAX_PERIOD_LENGTH) { BleedingScore.MEDIUM.score },
    val cycleLength: Int? = null,
    val cycleNotSure: Boolean = false,
    val priorCycleLengthsText: String = "",
    val shareWithPartnerNow: Boolean = false,
)

data class OnboardingUiState(
    val answers: SetupAnswers = SetupAnswers(),
    val today: LocalDate,
    val hasPeriod: Boolean = false,
    val knowsCycle: Boolean = false,
    // Partner path: true when any reminder is already on (setup run again), for the notification prompt.
    val anyReminderEnabled: Boolean = false,
    val isCompleted: Boolean = false,
    val openPartnerAfterCompletion: Boolean = false,
    val startPregnancyAfterCompletion: Boolean = false,
    @StringRes val validationMessage: Int? = null,
) {
    val role: PartnerRole? get() = answers.role

    val lastPeriodDate: LocalDate? get() = answers.lastPeriod?.let(LocalDate::parse)

    val steps: List<OnboardingStep>
        get() = stepsFor(answers.role, answers.pregnant, answers.noPeriodDate, hasPeriod, knowsCycle)

    val currentStep: OnboardingStep
        get() = answers.step.takeIf { it in steps } ?: OnboardingStep.WELCOME

    val currentPage: Int get() = steps.indexOf(currentStep)

    val totalPages: Int get() = steps.size

    val shouldOpenPartnerOnDone: Boolean
        get() = if (answers.role == PartnerRole.PARTNER) true else answers.shareWithPartnerNow

    /** "It's still going" is only offered when the period started in the last 10 days. */
    val canBeStillGoing: Boolean
        get() = lastPeriodDate?.let { ChronoUnit.DAYS.between(it, today) < MAX_PERIOD_LENGTH } == true

    /** Days from the start up to today: setup never logs a day that hasn't happened. */
    val daysSoFar: Int
        get() = lastPeriodDate?.let { (ChronoUnit.DAYS.between(it, today) + 1).toInt().coerceIn(0, MAX_PERIOD_LENGTH) } ?: 0

    val periodMayBeRunning: Boolean
        get() = (answers.stillGoing && canBeStillGoing) ||
            lastPeriodDate?.plusDays(periodDays - 1L)?.let { !it.isBefore(today.minusDays(1)) } == true

    /** The period days listed and saved. */
    val periodDays: Int
        get() = if (answers.stillGoing && canBeStillGoing) daysSoFar else answers.periodLength.coerceIn(1, daysSoFar.coerceAtLeast(1))

    private val priorCycleLengthTokens: List<String>
        get() = answers.priorCycleLengthsText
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

const val MAX_PERIOD_LENGTH = 10
private const val DEFAULT_PERIOD_LENGTH = 5
val CYCLE_LENGTH_RANGE = 18..99
private const val KEY_ANSWERS = "answers"

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val userPrefs: UserPreferencesRepository,
    private val partnerStore: PartnerStore,
    private val cycleRepository: CycleRepository,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        OnboardingUiState(
            answers = savedState.get<String>(KEY_ANSWERS)
                ?.let { runCatching { Json.decodeFromString<SetupAnswers>(it) }.getOrNull() }
                ?: SetupAnswers(),
            today = LocalDate.now(clock),
        ),
    )
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    // Set once the last page saves, so the restore watcher below doesn't finish first without the partner page.
    private var finishing = false

    init {
        viewModelScope.launch {
            val profile = userPrefs.userProfile.first()
            val remindersOn = profile.reminderEnabled ||
                profile.periodReminderEnabled ||
                profile.pillReminderEnabled ||
                profile.patchReminderEnabled ||
                profile.ringReminderEnabled ||
                profile.shotReminderEnabled ||
                profile.implantReminderEnabled ||
                profile.iudReminderEnabled ||
                profile.temperatureReminderEnabled ||
                profile.fertileReminderEnabled ||
                profile.wellbeingCheckEnabled
            _uiState.update { it.copy(anyReminderEnabled = remindersOn) }
        }
        viewModelScope.launch {
            cycleRepository.updates.collect {
                val hasPeriod = cycleRepository.getLoggedDays().any { it.bleeding != null && !it.bleedingExcluded }
                val knowsCycle = cycleRepository.getCycleStats()?.cycles?.isNotEmpty() == true
                _uiState.update { it.copy(hasPeriod = hasPeriod, knowsCycle = knowsCycle, today = LocalDate.now(clock)) }
            }
        }
        // A restored backup brings everything, and the restore marks setup done.
        viewModelScope.launch {
            userPrefs.isOnboardingCompleted.filter { it }.first()
            if (!finishing) _uiState.update { it.copy(isCompleted = true) }
        }
    }

    private fun answer(change: (SetupAnswers) -> SetupAnswers) {
        _uiState.update { it.copy(answers = change(it.answers), validationMessage = null) }
        savedState[KEY_ANSWERS] = Json.encodeToString(SetupAnswers.serializer(), _uiState.value.answers)
    }

    fun nextPage() {
        val state = _uiState.value
        val message = validationForStep(state.currentStep, state)
        if (message != null) {
            _uiState.update { it.copy(validationMessage = message) }
            return
        }
        state.steps.getOrNull(state.currentPage + 1)?.let { next -> answer { it.copy(step = next) } }
    }

    fun previousPage() {
        val state = _uiState.value
        state.steps.getOrNull(state.currentPage - 1)?.let { previous -> answer { it.copy(step = previous) } }
    }

    fun setRole(role: PartnerRole) = answer { it.copy(role = role) }

    fun setPregnant(pregnant: Boolean) = answer { it.copy(pregnant = pregnant) }

    fun setLastPeriodDate(date: LocalDate) = answer { it.copy(lastPeriod = date.toString(), noPeriodDate = false) }

    fun setNoPeriodDate(none: Boolean) = answer { it.copy(noPeriodDate = none, lastPeriod = if (none) null else it.lastPeriod) }

    fun setPeriodLength(days: Int) = answer { it.copy(periodLength = days.coerceIn(1, MAX_PERIOD_LENGTH), stillGoing = false) }

    fun setStillGoing(on: Boolean) = answer { it.copy(stillGoing = on) }

    fun setPeriodDayScore(dayIndex: Int, score: Int) = answer { answers ->
        if (dayIndex !in answers.scores.indices) return@answer answers
        answers.copy(scores = answers.scores.toMutableList().also { it[dayIndex] = score.coerceIn(1, 4) })
    }

    fun setCycleLength(length: Int?) = answer { it.copy(cycleLength = length, cycleNotSure = false) }

    fun setCycleNotSure(notSure: Boolean) = answer { it.copy(cycleNotSure = notSure, cycleLength = if (notSure) null else it.cycleLength) }

    fun setPriorCycleLengthsText(value: String) = answer { it.copy(priorCycleLengthsText = value) }

    fun setShareWithPartnerNow(shareNow: Boolean) = answer { it.copy(shareWithPartnerNow = shareNow) }

    fun completeOnboarding() {
        val state = _uiState.value
        val message = validationForCompletion(state)
        if (message != null) {
            _uiState.update { it.copy(validationMessage = message) }
            return
        }
        persist(state)
    }

    /** Skip on the last page: done, without opening the partner page. */
    fun skipCurrentStep() {
        val state = _uiState.value
        if (state.currentPage < state.totalPages - 1) {
            nextPage()
            return
        }
        val message = validationForCompletion(state)
        if (message != null) {
            _uiState.update { it.copy(validationMessage = message) }
            return
        }
        persist(state, openPartner = false)
    }

    private fun persist(state: OnboardingUiState, openPartner: Boolean = state.shouldOpenPartnerOnDone) {
        finishing = true
        val answers = state.answers
        viewModelScope.launch {
            // Role first: finishing onboarding swaps to Home, which reads it.
            partnerStore.setRole(answers.role ?: PartnerRole.TRACKER)
            val steps = state.steps
            if (answers.role == PartnerRole.PARTNER || answers.pregnant) {
                userPrefs.markOnboardingCompleted()
            } else {
                val start = state.lastPeriodDate.takeIf { OnboardingStep.PERIOD_DATE in steps }
                val askedLength = OnboardingStep.PERIOD_LENGTH in steps && start != null
                val scores = answers.scores.take(state.periodDays)
                if (askedLength) {
                    // Days first: flipping the flag swaps to Home, which clears this ViewModel and its scope.
                    // Only days with nothing logged yet, so running setup again never replaces a logged day.
                    val days = scores.mapIndexed { index, score ->
                        CycleDay(date = start!!.plusDays(index.toLong()), bleeding = score.toBleeding())
                    }
                    cycleRepository.saveMissingCycleDays(days, replaceSetupGuess = false)
                }
                val askedCycle = OnboardingStep.CYCLE_LENGTH in steps
                userPrefs.completeOnboarding(
                    lastPeriodDate = start,
                    // "I'm not sure" stores no number, so nothing gets predicted from a made-up length.
                    avgCycleLength = if (askedCycle) answers.cycleLength ?: 0 else null,
                    // Still going, or the last day is today or yesterday: how long it lasts isn't known yet,
                    // so no usual length. Solene goes by 5 days until a period has finished.
                    avgPeriodLength = if (askedLength) (if (state.periodMayBeRunning) 0 else scores.size) else null,
                    lastPeriodDailyScores = scores.takeIf { askedLength },
                    priorCycleLengths = state.priorCycleLengths.takeIf { askedCycle && start != null },
                )
            }
            _uiState.update {
                it.copy(
                    isCompleted = true,
                    openPartnerAfterCompletion = openPartner,
                    startPregnancyAfterCompletion = answers.pregnant && answers.role != PartnerRole.PARTNER,
                    validationMessage = null,
                )
            }
        }
    }
}

private fun Int.toBleeding(): BleedingIntensity = when (this) {
    1 -> BleedingIntensity.SPOTTING
    2 -> BleedingIntensity.LIGHT
    4 -> BleedingIntensity.HEAVY
    else -> BleedingIntensity.MEDIUM
}

internal fun validationForStep(step: OnboardingStep, state: OnboardingUiState): Int? = when (step) {
    OnboardingStep.WELCOME -> if (state.role == null) R.string.onboarding_err_role else null
    OnboardingStep.PERIOD_DATE -> when {
        state.answers.noPeriodDate -> null
        state.lastPeriodDate == null -> R.string.onboarding_err_period_date
        state.lastPeriodDate!!.isAfter(state.today) -> R.string.onboarding_err_period_future
        else -> null
    }
    OnboardingStep.CYCLE_LENGTH -> when {
        state.answers.cycleNotSure -> if (state.hasInvalidPriorCycleLengths) R.string.onboarding_err_prior else null
        state.answers.cycleLength == null -> R.string.onboarding_err_cycle
        state.answers.cycleLength !in CYCLE_LENGTH_RANGE -> R.string.onboarding_err_cycle_range
        state.hasInvalidPriorCycleLengths -> R.string.onboarding_err_prior
        else -> null
    }
    else -> null
}

internal fun validationForCompletion(state: OnboardingUiState): Int? =
    state.steps.firstNotNullOfOrNull { step -> validationForStep(step, state) }
