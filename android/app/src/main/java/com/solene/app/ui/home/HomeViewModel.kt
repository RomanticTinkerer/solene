package com.solene.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.fertility.FertilitySigns
import com.solene.app.data.healthconnect.HealthConnectRepository
import com.solene.app.data.healthconnect.TodayActivity
import com.solene.app.data.insights.PerimenopauseSummary
import com.solene.app.data.insights.fertileToday
import com.solene.app.data.insights.perimenopauseSummary
import com.solene.app.data.insights.personalPmsLeadDays
import com.solene.app.data.insights.pmsWindowMessage
import com.solene.app.data.insights.predictedOvulation
import com.solene.app.data.insights.reason
import com.solene.app.data.insights.tryingToConceiveLines
import com.solene.app.data.prediction.CycleHistory
import com.solene.app.data.pregnancy.AfterPregnancyInfo
import com.solene.app.data.pregnancy.BodyParams
import com.solene.app.data.pregnancy.Postpartum
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.FertilityStatus
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.TrackingGoal
import com.solene.app.domain.repository.CycleRepository
import com.solene.app.notifications.ReminderNotifications
import com.solene.app.notifications.ReminderTime
import com.solene.app.notifications.WellbeingNotificationCopy
import com.solene.app.notifications.evaluateEveningCheckInCard
import com.solene.app.notifications.effectiveGoal
import com.solene.app.notifications.shouldSkipWellbeingCheck
import com.solene.app.notifications.wellbeingPhase
import com.solene.app.text.ResText
import com.solene.app.ui.calendar.withoutAddedBleeding
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * UI state for the Home screen.
 */
data class HomeUiState(
    val today: LocalDate? = null,
    val todayFormatted: String = "",
    val cycleDayNumber: Int = 0,
    val cycleLength: Int = 0,
    val cycleProgress: Float = 0f,
    val fertilityStatus: FertilityStatus? = null,
    /** The one line under the circle. */
    val todayLine: ResText? = null,
    /** Why today is a fertile day. Null when it isn't, or when the rules just can't rule it out. */
    val fertileReason: ResText? = null,
    val daysUntilNextPeriod: Int? = null,
    val todayLogged: Boolean = false,
    val eveningCheckIn: WellbeingNotificationCopy? = null,
    val activePregnancyDueDate: LocalDate? = null,
    /** Start of the active pregnancy, so the end dialog can reject an end date before it. */
    val activePregnancyStart: LocalDate? = null,
    /** Null while today is before week 0 (a due date more than 40 weeks away). */
    val gestationalAge: PregnancyDates.GestationalAge? = null,
    val pregnancyTrimester: Int? = null,
    /** Share of the 40 weeks gone, 0 to 1. */
    val pregnancyProgress: Float = 0f,
    /** Days until the due date; negative once it has passed. */
    val daysUntilDue: Int? = null,
    val bodyParams: BodyParams = BodyParams(),
    val awaitingPostPregnancyPeriod: Boolean = false,
    /**
     * Days "My period started" can pick from, or "My period is back" after a pregnancy.
     * Null when neither makes sense, so there's no button.
     */
    val periodStartDays: ClosedRange<LocalDate>? = null,
    /** The day that dialog starts on. */
    val periodStartSuggestion: LocalDate? = null,
    /** Flow already logged on [periodStartDays], without spotting. */
    val periodStartFlow: Map<LocalDate, BleedingIntensity> = emptyMap(),
    val pmsWindowText: ResText? = null,
    val tryingToConceiveLines: List<ResText>? = null,
    val perimenopause: PerimenopauseSummary? = null,
    val afterPregnancy: AfterPregnancyInfo? = null,
    /** Two bleeds close together, so Solene asks which one was her period. */
    val unclearBleed: CycleHistory.UnclearBleed? = null,
    /** The later of those counts too, because she said her period started there. */
    val unclearBleedBothCount: Boolean = false,
    val isLoading: Boolean = false,
)

/** The period start that was just logged, for the message with Undo. [before] is that day as it was. */
data class LoggedPeriodStart(val before: CycleDay, val flow: BleedingIntensity, val afterPregnancy: Boolean)

/**
 * ViewModel for the Home screen — sources data from [CycleRepository].
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val cycleRepository: CycleRepository,
    private val userPrefs: UserPreferencesRepository,
    private val healthConnect: HealthConnectRepository,
    private val reminderNotifications: ReminderNotifications,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState(isLoading = true))
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()
    private val _loggedPeriodStart = MutableStateFlow<LoggedPeriodStart?>(null)
    val loggedPeriodStart: StateFlow<LoggedPeriodStart?> = _loggedPeriodStart.asStateFlow()
    private val refreshTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    init {
        viewModelScope.launch {
            merge(cycleRepository.updates, refreshTrigger).collectLatest {
                cycleRepository.updates.first()
                loadHomeData()
            }
        }
    }

    fun refresh() {
        refreshTrigger.tryEmit(Unit)
    }

    private suspend fun loadHomeData() {
        val today = LocalDate.now(clock)
        val nowTime = LocalTime.now(clock)
        val loggedDays = cycleRepository.getLoggedDays()
        val dayNumber = cycleRepository.getCurrentCycleDayNumber() ?: 0
        val cycleLength = cycleRepository.getCurrentCycleLength()
        val progress = cycleRepository.getCycleProgress()
        val fertility = cycleRepository.getFertilityStatus()
        val activePregnancy = cycleRepository.getActivePregnancy()
        val activePregnancyDueDate = PregnancyDates.parseDate(activePregnancy?.dueDate)
        val gestationalAge = activePregnancyDueDate?.let { PregnancyDates.gestationalAge(it, today) }
        val todayDay = cycleRepository.getTodayCycleDay()
        val profile = userPrefs.userProfile.first()
        val checkTime = ReminderTime.parse(profile.wellbeingCheckTime, ReminderTime.WELLBEING_DEFAULT)
        val shouldReadActivity = profile.wellbeingCheckEnabled &&
            profile.hasWellbeingGoal &&
            activePregnancyDueDate == null &&
            profile.wellbeingDismissedDate != today &&
            !nowTime.isBefore(checkTime) &&
            !shouldSkipWellbeingCheck(todayDay)
        val activity = if (shouldReadActivity) healthConnect.readTodayActivity(background = false) else TodayActivity()
        val phase = wellbeingPhase(todayDay, fertility.phase)
        val eveningCheckIn = evaluateEveningCheckInCard(
            enabled = profile.wellbeingCheckEnabled,
            stepGoal = effectiveGoal(profile.stepGoal, phase, profile.wellbeingMultipliers),
            today = today,
            nowTime = nowTime,
            checkTime = checkTime,
            todayDay = todayDay,
            stepsToday = activity.steps,
            dismissedDate = profile.wellbeingDismissedDate,
            isPregnant = activePregnancyDueDate != null,
            calorieGoal = effectiveGoal(profile.activeCalorieGoal, phase, profile.wellbeingMultipliers),
            caloriesToday = activity.activeKcal,
        )

        val pmsLead = if (activePregnancyDueDate == null) {
            personalPmsLeadDays(
                loggedDays = loggedDays,
                completedCycles = cycleRepository.getCycleStats()?.cycles.orEmpty(),
            )
        } else {
            null
        }
        val pmsWindowText = pmsWindowMessage(
            today = today,
            predictedNextPeriod = fertility.predictedNextPeriod,
            leadDays = pmsLead,
            isPregnant = activePregnancyDueDate != null,
        )

        val awaitingPeriod = cycleRepository.isAwaitingPostPregnancyPeriod()
        val pregnancyEnded = profile.pregnancyRecords.mapNotNull { PregnancyDates.parseDate(it.endedDate) }.maxOrNull()
            ?.takeIf { awaitingPeriod && it.isBefore(today) }
        val usualPeriodLength = cycleRepository.getCycleStats()?.averagePeriodLength?.roundToInt()
            ?: profile.averagePeriodLength.takeIf { it > 0 }
            ?: CycleHistory.DEFAULT_PERIOD_LENGTH
        val periodDay = runningPeriodDay(
            loggedDays,
            cycleStart = today.minusDays(dayNumber - 1L).takeIf { dayNumber > 0 },
            today,
            usualPeriodLength,
        )
        val periodStartDays = when {
            activePregnancy != null -> null
            awaitingPeriod -> pregnancyEnded?.let { it.plusDays(1)..today }
            else -> periodStartDays(cycleRepository.getPeriodStarts().lastOrNull(), periodDay, today)
        }
        val fertileSign = fertileToday(cycleRepository, today).takeIf { fertility.fertilityTracked }
        val unclearBleed = cycleRepository.getUnclearBleed()

        _uiState.value = HomeUiState(
            today = today,
            todayFormatted = today.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
            cycleDayNumber = dayNumber,
            cycleLength = cycleLength,
            cycleProgress = progress,
            fertilityStatus = fertility,
            todayLine = todayLine(periodDay, fertility, fertileSign),
            fertileReason = fertileSign?.reason(predictedOvulation(cycleRepository, today)),
            daysUntilNextPeriod = fertility.daysUntilNextPeriod,
            todayLogged = todayDay?.hasData() == true,
            eveningCheckIn = eveningCheckIn,
            activePregnancyDueDate = activePregnancyDueDate,
            activePregnancyStart = PregnancyDates.parseDate(activePregnancy?.lastPeriodDate),
            gestationalAge = gestationalAge,
            pregnancyTrimester = gestationalAge?.let { PregnancyDates.trimester(it.weeks) },
            pregnancyProgress = gestationalAge?.let {
                ((it.weeks * 7 + it.days) / PregnancyDates.GESTATION_DAYS.toFloat()).coerceIn(0f, 1f)
            } ?: 0f,
            daysUntilDue = activePregnancyDueDate?.let { ChronoUnit.DAYS.between(today, it).toInt() },
            bodyParams = BodyParams(profile.heightCm, profile.weightKg, profile.bodyFrame),
            awaitingPostPregnancyPeriod = awaitingPeriod,
            periodStartDays = periodStartDays,
            periodStartSuggestion = pregnancyEnded?.let { CycleHistory.latestBleedStart(loggedDays, ended = it, today = today) } ?: today,
            periodStartFlow = periodStartDays?.let { days ->
                loggedDays.filter { it.date in days && it.bleeding != null && it.bleeding != BleedingIntensity.SPOTTING }
                    .associate { it.date to it.bleeding!! }
            }.orEmpty(),
            pmsWindowText = pmsWindowText,
            tryingToConceiveLines = if (
                profile.trackingGoal == TrackingGoal.TRYING_TO_CONCEIVE && activePregnancyDueDate == null && !awaitingPeriod
            ) {
                tryingToConceiveLines(
                    cycleRepository,
                    today,
                    profile.hormonalBirthControl,
                    signsOff = FertilitySigns.fromSetting(profile.nfpMethod) == FertilitySigns.OFF,
                )
            } else {
                null
            },
            perimenopause = perimenopauseSummary(
                goal = profile.trackingGoal,
                days = loggedDays,
                periodStarts = cycleRepository.getPeriodStarts(),
                today = today,
                pregnancies = profile.pregnancyRecords,
                onHormonalBirthControl = profile.hormonalBirthControl,
            )
                .takeIf { activePregnancyDueDate == null },
            afterPregnancy = Postpartum.info(profile.pregnancyRecords, today, profile.breastfeeding, periodBack = !awaitingPeriod),
            unclearBleed = unclearBleed,
            unclearBleedBothCount = unclearBleed?.later in cycleRepository.getPeriodStarts(),
            isLoading = false,
        )
    }

    fun quickLogWellbeing(mood: Mood? = null, pain: PainType? = null) {
        viewModelScope.launch {
            cycleRepository.mergeTodaySymptom(mood = mood, addPain = pain)
            reminderNotifications.cancelWellbeingReminder()
        }
    }

    fun dismissEveningCheckIn() {
        viewModelScope.launch {
            userPrefs.dismissWellbeingForDate(LocalDate.now(clock))
            reminderNotifications.cancelWellbeingReminder()
        }
    }

    fun logPeriodStart(date: LocalDate, flow: BleedingIntensity) {
        val before = cycleRepository.getLoggedDays().find { it.date == date } ?: CycleDay(date = date)
        val afterPregnancy = _uiState.value.awaitingPostPregnancyPeriod
        if (afterPregnancy) {
            cycleRepository.markPeriodBack(date, flow)
        } else {
            cycleRepository.changeCycleDay(date) { it.copy(bleeding = flow, bleedingExcluded = false, periodStarted = true) }
        }
        _loggedPeriodStart.value = LoggedPeriodStart(before, flow, afterPregnancy)
    }

    /** Takes off only what [logPeriodStart] added, so anything logged on that day since then stays. */
    fun undoPeriodStart(logged: LoggedPeriodStart) {
        cycleRepository.changeCycleDay(logged.before.date) { it.withoutAddedBleeding(logged.flow, logged.before) }
        if (logged.afterPregnancy) viewModelScope.launch { userPrefs.updatePeriodBackDate(null) }
    }

    fun dismissLoggedPeriodStart(logged: LoggedPeriodStart) {
        _loggedPeriodStart.compareAndSet(logged, null)
    }

    fun answerUnclearBleed(bleed: CycleHistory.UnclearBleed, earlierWasPeriod: Boolean, laterWasPeriod: Boolean) {
        viewModelScope.launch { cycleRepository.answerUnclearBleed(bleed, earlierWasPeriod, laterWasPeriod) }
    }

    fun setBreastfeeding(enabled: Boolean) {
        viewModelScope.launch { userPrefs.updateBreastfeeding(enabled) }
    }

    fun updateDueDate(dueDate: LocalDate) {
        cycleRepository.updatePregnancyDueDate(dueDate)
    }

    fun endPregnancy(endedDate: LocalDate, hideAfterEnd: Boolean, outcome: String?) {
        viewModelScope.launch { userPrefs.endPregnancy(endedDate, hideAfterEnd, outcome) }
    }

    fun removePregnancy() {
        viewModelScope.launch { userPrefs.removeActivePregnancy() }
    }
}
