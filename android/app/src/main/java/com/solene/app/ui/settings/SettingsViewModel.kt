package com.solene.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.solene.app.data.datastore.ContractionSession
import com.solene.app.data.datastore.KickSession
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.datastore.cleanDisplayName
import com.solene.app.data.fertility.FertilitySigns
import com.solene.app.data.healthconnect.HealthConnectAvailability
import com.solene.app.data.healthconnect.HealthConnectRepository
import com.solene.app.data.importers.AppImport
import com.solene.app.data.importers.appImportResult
import com.solene.app.data.importers.parseOtherAppExport
import com.solene.app.data.prediction.PredictionInternals
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CervixFirmness
import com.solene.app.domain.model.CervixOpening
import com.solene.app.domain.model.CervixPosition
import com.solene.app.domain.model.CervixState
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.DesireLevel
import com.solene.app.domain.model.Exercise
import com.solene.app.domain.model.Medication
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.PeriodProduct
import com.solene.app.domain.model.PregnancySymptom
import com.solene.app.domain.model.SexActivity
import com.solene.app.domain.model.Symptom
import com.solene.app.domain.model.TestResult
import com.solene.app.domain.model.TrackingGoal
import com.solene.app.domain.repository.CycleRepository
import com.solene.app.notifications.ReminderNotifications
import com.solene.app.notifications.ReminderSchedule
import com.solene.app.notifications.ReminderTime
import com.solene.app.notifications.WellbeingPhase
import com.solene.app.notifications.pillPackDay
import com.solene.app.notifications.pillStatusText
import com.solene.app.ui.log.DayLogSection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNamingStrategy
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlin.math.roundToInt
import javax.inject.Inject

enum class TimePickerTarget {
    REMINDER,
    WELLBEING,
    PILL,
}

data class SettingsUiState(
    val dailyReminderEnabled: Boolean = false,
    val periodReminderEnabled: Boolean = false,
    val plainAppIcon: Boolean = true,
    val wellbeingCheckEnabled: Boolean = false,
    val wellbeingCheckTime: LocalTime = ReminderTime.WELLBEING_DEFAULT,
    val discreetNotifications: Boolean = true,
    val stepGoalInput: String = "",
    val calorieGoalInput: String = "",
    val phaseMultipliers: Map<WellbeingPhase, Float> = emptyMap(),
    val exportFormat: ExportFormat = ExportFormat.CSV,
    val isExportDropdownExpanded: Boolean = false,
    val reminderTime: LocalTime = ReminderTime.DEFAULT,
    val timePickerTarget: TimePickerTarget? = null,
    val nfpMethod: String = FertilitySigns.MUCUS.label,
    val isNfpDropdownExpanded: Boolean = false,
    val hideAppContent: Boolean = true,
    val allowScreenshots: Boolean = false,
    val healthConnectWritePeriods: Boolean = false,
    val hiddenDayLogSections: Set<String> = emptySet(),
    val hormonalBirthControl: Boolean = false,
    val trackingGoal: TrackingGoal = TrackingGoal.CYCLE,
    val appVersion: String = "1.0.0",
    // Dialogs
    val showLicenseDialog: Boolean = false,
    val showPrivacyDialog: Boolean = false,
    // Developer options
    val developerOptionsEnabled: Boolean = false,
    val simulatedDate: LocalDate? = null,
    val today: LocalDate,
    val devTapFeedback: DevTapFeedback? = null,
    // Pregnancy mode
    val activePregnancy: PregnancyRecord? = null,
    val activePregnancyAgeText: String? = null,
    val activePregnancyDueDate: LocalDate? = null,
    val lastPeriodDateForStart: LocalDate? = null,
    val priorCycleLengths: List<Int> = emptyList(),
    val showStartPregnancyDialog: Boolean = false,
    val showDueDatePicker: Boolean = false,
    val showEndPregnancyDialog: Boolean = false,
    // Backup restore
    val pendingRestore: BackupParseResult.Success? = null,
    val restoreError: String? = null,
    val toastMessage: String? = null,
    // Import from another app
    val pendingAppImport: AppImport? = null,
    val appImportMessage: String? = null,
    // Pill reminder
    val pillReminderEnabled: Boolean = false,
    val pillReminderTime: LocalTime = ReminderTime.PILL_DEFAULT,
    val pillActiveDays: Int = 21,
    val pillBreakDays: Int = 7,
    val pillPackStart: LocalDate? = null,
    val pillStatus: String? = null,
)

data class DevTapFeedback(
    val id: Int,
    val message: String,
)

internal data class DeveloperTapOutcome(
    val nextCount: Int,
    val unlocked: Boolean,
    val message: String?,
)

internal const val DEVELOPER_TAP_TARGET = 7
internal const val DEVELOPER_TAP_COUNTDOWN_START = 4

internal fun evaluateDeveloperTap(currentCount: Int, alreadyUnlocked: Boolean): DeveloperTapOutcome {
    if (alreadyUnlocked) {
        return DeveloperTapOutcome(nextCount = 0, unlocked = true, message = "Developer options are already on")
    }
    val next = currentCount + 1
    return when {
        next >= DEVELOPER_TAP_TARGET -> DeveloperTapOutcome(
            nextCount = 0,
            unlocked = true,
            message = "Developer options unlocked",
        )
        next >= DEVELOPER_TAP_COUNTDOWN_START -> {
            val remaining = DEVELOPER_TAP_TARGET - next
            val noun = if (remaining == 1) "tap" else "taps"
            DeveloperTapOutcome(
                nextCount = next,
                unlocked = false,
                message = "$remaining $noun away from developer options",
            )
        }
        else -> DeveloperTapOutcome(nextCount = next, unlocked = false, message = null)
    }
}

enum class ExportFormat(val label: String) {
    CSV("CSV"),
    JSON("JSON"),
}

val nfpMethods = FertilitySigns.entries.map { it.label }

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val userPrefs: UserPreferencesRepository,
    private val cycleRepository: CycleRepository,
    private val reminderNotifications: ReminderNotifications,
    private val clock: Clock,
    private val healthConnect: HealthConnectRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState(today = LocalDate.now(clock)))
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _predictionInternals = MutableStateFlow<PredictionInternals?>(null)
    val predictionInternals: StateFlow<PredictionInternals?> = _predictionInternals.asStateFlow()

    private var versionTapCount = 0
    private var feedbackSequence = 0
    private var hasLoadedProfile = false
    private val resumeTick = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            cycleRepository.updates.collect { _predictionInternals.value = cycleRepository.getPredictionInternals() }
        }
        viewModelScope.launch {
            combine(userPrefs.userProfile, resumeTick) { profile, _ -> profile }.collect { profile ->
                // Keep what the user is typing unless the stored goal changed underneath it.
                fun goalInput(current: String, stored: Int?) =
                    if (!hasLoadedProfile || stored != current.toIntOrNull()?.takeIf { it > 0 }) {
                        stored?.toString().orEmpty()
                    } else {
                        current
                    }
                val stepGoalInput = goalInput(_uiState.value.stepGoalInput, profile.stepGoal)
                val calorieGoalInput = goalInput(_uiState.value.calorieGoalInput, profile.activeCalorieGoal)
                hasLoadedProfile = true
                val today = LocalDate.now(clock)
                val active = profile.activePregnancy
                val due = PregnancyDates.parseDate(active?.dueDate)
                val ageText = due?.let { PregnancyDates.gestationalAge(it, today)?.format() }
                _uiState.value = _uiState.value.copy(
                    dailyReminderEnabled = profile.reminderEnabled,
                    periodReminderEnabled = profile.periodReminderEnabled,
                    plainAppIcon = profile.plainAppIcon,
                    wellbeingCheckEnabled = profile.wellbeingCheckEnabled,
                    wellbeingCheckTime = ReminderTime.parse(
                        profile.wellbeingCheckTime,
                        ReminderTime.WELLBEING_DEFAULT,
                    ),
                    discreetNotifications = profile.discreetNotifications,
                    stepGoalInput = stepGoalInput,
                    calorieGoalInput = calorieGoalInput,
                    phaseMultipliers = profile.wellbeingMultipliers,
                    reminderTime = ReminderTime.parse(profile.reminderTime),
                    nfpMethod = FertilitySigns.fromSetting(profile.nfpMethod).label,
                    exportFormat = ExportFormat.entries.find { it.label == profile.exportFormat }
                        ?: ExportFormat.CSV,
                    hideAppContent = profile.hideAppContent,
                    allowScreenshots = profile.allowScreenshots,
                    healthConnectWritePeriods = profile.healthConnectWritePeriods,
                    hiddenDayLogSections = profile.hiddenDayLogSections,
                    hormonalBirthControl = profile.hormonalBirthControl,
                    trackingGoal = profile.trackingGoal,
                    developerOptionsEnabled = profile.developerOptionsEnabled,
                    simulatedDate = profile.simulatedDate,
                    today = today,
                    activePregnancy = active,
                    activePregnancyAgeText = ageText,
                    activePregnancyDueDate = due,
                    lastPeriodDateForStart = profile.lastPeriodDate,
                    priorCycleLengths = profile.priorCycleLengths,
                    pillReminderEnabled = profile.pillReminderEnabled,
                    pillReminderTime = ReminderTime.parse(profile.pillReminderTime, ReminderTime.PILL_DEFAULT),
                    pillActiveDays = profile.pillActiveDays,
                    pillBreakDays = profile.pillBreakDays,
                    pillPackStart = profile.pillPackStart,
                    pillStatus = profile.pillPackStart?.let { start ->
                        pillStatusText(
                            pillPackDay(start, profile.pillActiveDays, profile.pillBreakDays, today),
                            taken = today.toString() in profile.pillTakenDates,
                        )
                    },
                )
            }
        }
    }

    fun setDailyReminder(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(dailyReminderEnabled = enabled)
        viewModelScope.launch {
            userPrefs.updateReminder(enabled, ReminderTime.format(_uiState.value.reminderTime))
        }
    }

    fun setPeriodReminder(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(periodReminderEnabled = enabled)
        viewModelScope.launch {
            userPrefs.updatePeriodReminder(enabled)
        }
    }

    /** Turning it on starts the pack today unless a start date is already saved. */
    fun setPillReminder(enabled: Boolean) {
        val state = _uiState.value
        if (!enabled) reminderNotifications.cancelPillReminder()
        savePill(state.copy(pillReminderEnabled = enabled, pillPackStart = state.pillPackStart ?: LocalDate.now(clock)))
    }

    fun refreshPillStatus() {
        resumeTick.update { it + 1 }
    }

    fun setPillPack(activeDays: Int, breakDays: Int) {
        if (activeDays !in 1..99 || breakDays !in 0..99) return
        savePill(_uiState.value.copy(pillActiveDays = activeDays, pillBreakDays = breakDays))
    }

    fun setPillPackStart(date: LocalDate) {
        savePill(_uiState.value.copy(pillPackStart = date))
    }

    private fun savePill(state: SettingsUiState) {
        _uiState.value = state
        viewModelScope.launch {
            userPrefs.updatePillReminder(
                enabled = state.pillReminderEnabled,
                time = ReminderTime.format(state.pillReminderTime),
                activeDays = state.pillActiveDays,
                breakDays = state.pillBreakDays,
                packStart = state.pillPackStart,
            )
        }
    }

    /** Turning it on asks for the write permission first and stays off until it is granted. */
    fun setHealthConnectWritePeriods(enabled: Boolean, onMissingPermission: (Set<String>) -> Unit = {}) {
        viewModelScope.launch {
            if (enabled && !healthConnect.hasMenstruationWritePermission()) {
                if (healthConnect.checkAvailability() == HealthConnectAvailability.AVAILABLE) {
                    onMissingPermission(setOf(HealthConnectRepository.MENSTRUATION_WRITE_PERMISSION))
                }
                return@launch
            }
            _uiState.value = _uiState.value.copy(healthConnectWritePeriods = enabled)
            userPrefs.updateHealthConnectWritePeriods(enabled)
        }
    }

    fun setDiscreetNotifications(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(discreetNotifications = enabled)
        viewModelScope.launch {
            userPrefs.updateDiscreetNotifications(enabled)
        }
    }

    fun setHideAppContent(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(hideAppContent = enabled)
        viewModelScope.launch {
            userPrefs.updateHideAppContent(enabled)
        }
    }

    fun setAllowScreenshots(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(allowScreenshots = enabled)
        viewModelScope.launch {
            userPrefs.updateAllowScreenshots(enabled)
        }
    }

    fun setDayLogSectionShown(section: DayLogSection, shown: Boolean) {
        val hidden = _uiState.value.hiddenDayLogSections
        _uiState.value = _uiState.value.copy(
            hiddenDayLogSections = if (shown) hidden - section.name else hidden + section.name,
        )
        viewModelScope.launch {
            userPrefs.updateDayLogSectionHidden(section.name, hidden = !shown)
        }
    }

    /** SoleneApplication swaps the launcher icon when this setting changes. */
    fun setPlainAppIcon(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(plainAppIcon = enabled)
        viewModelScope.launch {
            userPrefs.updatePlainAppIcon(enabled)
        }
    }

    fun toggleExportDropdown() {
        _uiState.value = _uiState.value.copy(
            isExportDropdownExpanded = !_uiState.value.isExportDropdownExpanded,
        )
    }

    fun selectExportFormat(format: ExportFormat) {
        _uiState.value = _uiState.value.copy(
            exportFormat = format,
            isExportDropdownExpanded = false,
        )
        viewModelScope.launch {
            userPrefs.updateExportFormat(format.label)
        }
    }

    /** Builds the export in the chosen format and hands it to [write], which runs on the IO dispatcher. */
    fun exportTo(write: (String) -> Unit) {
        viewModelScope.launch {
            cycleRepository.updates.first()
            val days = cycleRepository.getLoggedDays()
            val profile = userPrefs.userProfile.first()
            val pregnancies = profile.pregnancyRecords
            val contractions = userPrefs.contractionSessions.first()
            val kicks = userPrefs.kickSessions.first()
            val data = when (_uiState.value.exportFormat) {
                ExportFormat.CSV -> buildCsvExport(days, pregnancies, contractions, kicks)
                ExportFormat.JSON -> buildJsonExport(
                    days = days,
                    pregnancies = pregnancies,
                    exportDate = LocalDate.now(clock),
                    appVersion = _uiState.value.appVersion,
                    contractionSessions = contractions,
                    kickSessions = kicks,
                    displayName = profile.displayName,
                )
            }
            val saved = runCatching { withContext(Dispatchers.IO) { write(data) } }.isSuccess
            _uiState.value = _uiState.value.copy(toastMessage = if (saved) "Export saved" else "Could not save the export")
        }
    }

    fun openTimePicker(target: TimePickerTarget) {
        _uiState.value = _uiState.value.copy(timePickerTarget = target)
    }

    fun dismissTimePicker() {
        _uiState.value = _uiState.value.copy(timePickerTarget = null)
    }

    fun setTimePickerValue(hour: Int, minute: Int) {
        val target = _uiState.value.timePickerTarget ?: return
        val time = LocalTime.of(hour, minute)
        when (target) {
            TimePickerTarget.REMINDER -> {
                _uiState.value = _uiState.value.copy(reminderTime = time, timePickerTarget = null)
                viewModelScope.launch {
                    userPrefs.updateReminder(_uiState.value.dailyReminderEnabled, ReminderTime.format(time))
                }
            }
            TimePickerTarget.WELLBEING -> {
                _uiState.value = _uiState.value.copy(wellbeingCheckTime = time, timePickerTarget = null)
                viewModelScope.launch {
                    userPrefs.updateWellbeingCheck(_uiState.value.wellbeingCheckEnabled, ReminderTime.format(time))
                }
            }
            TimePickerTarget.PILL -> savePill(_uiState.value.copy(pillReminderTime = time, timePickerTarget = null))
        }
    }

    fun getHealthPermissionContract() = healthConnect.getPermissionContract()

    fun setWellbeingCheckEnabled(
        enabled: Boolean,
        onMissingHealthPermissions: (Set<String>) -> Unit = {},
    ) {
        _uiState.value = _uiState.value.copy(wellbeingCheckEnabled = enabled)
        viewModelScope.launch {
            userPrefs.updateWellbeingCheck(enabled, ReminderTime.format(_uiState.value.wellbeingCheckTime))
            if (enabled) {
                val missing = healthConnect.missingWellbeingPermissions()
                if (missing.isNotEmpty()) onMissingHealthPermissions(missing)
            }
        }
    }

    fun setStepGoalInput(input: String) {
        val digits = input.filter { it.isDigit() }.take(6)
        _uiState.value = _uiState.value.copy(stepGoalInput = digits)
        val goal = digits.toIntOrNull()?.takeIf { it > 0 }
        viewModelScope.launch {
            userPrefs.updateStepGoal(goal)
        }
    }

    fun setPhaseMultiplier(phase: WellbeingPhase, value: Float) {
        val rounded = (value * 10).roundToInt() / 10f
        _uiState.value = _uiState.value.copy(phaseMultipliers = _uiState.value.phaseMultipliers + (phase to rounded))
        viewModelScope.launch { userPrefs.updateWellbeingMultiplier(phase, rounded) }
    }

    fun setCalorieGoalInput(input: String) {
        val digits = input.filter { it.isDigit() }.take(5)
        _uiState.value = _uiState.value.copy(calorieGoalInput = digits)
        viewModelScope.launch {
            userPrefs.updateActiveCalorieGoal(digits.toIntOrNull()?.takeIf { it > 0 })
        }
    }

    fun setHormonalBirthControl(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(hormonalBirthControl = enabled)
        viewModelScope.launch {
            userPrefs.updateHormonalBirthControl(enabled)
        }
    }

    fun setTrackingGoal(goal: TrackingGoal) {
        _uiState.value = _uiState.value.copy(trackingGoal = goal)
        viewModelScope.launch { userPrefs.updateTrackingGoal(goal) }
    }

    fun toggleNfpDropdown() {
        _uiState.value = _uiState.value.copy(
            isNfpDropdownExpanded = !_uiState.value.isNfpDropdownExpanded,
        )
    }

    fun selectNfpMethod(method: String) {
        _uiState.value = _uiState.value.copy(nfpMethod = method, isNfpDropdownExpanded = false)
        viewModelScope.launch {
            userPrefs.updateNfpMethod(method)
        }
    }

    fun toggleLicenseDialog() {
        _uiState.value = _uiState.value.copy(showLicenseDialog = !_uiState.value.showLicenseDialog)
    }

    fun togglePrivacyDialog() {
        _uiState.value = _uiState.value.copy(showPrivacyDialog = !_uiState.value.showPrivacyDialog)
    }

    fun onVersionTap() {
        val wasUnlocked = _uiState.value.developerOptionsEnabled
        val outcome = evaluateDeveloperTap(versionTapCount, wasUnlocked)
        versionTapCount = outcome.nextCount
        val feedback = outcome.message?.let { DevTapFeedback(++feedbackSequence, it) }
        _uiState.value = _uiState.value.copy(
            developerOptionsEnabled = outcome.unlocked,
            devTapFeedback = feedback ?: _uiState.value.devTapFeedback,
        )
        if (outcome.unlocked && !wasUnlocked) {
            viewModelScope.launch {
                userPrefs.updateDeveloperOptions(true)
            }
        }
    }

    fun clearDevTapFeedback() {
        _uiState.value = _uiState.value.copy(devTapFeedback = null)
    }

    fun disableDeveloperOptions() {
        versionTapCount = 0
        _uiState.value = _uiState.value.copy(developerOptionsEnabled = false)
        viewModelScope.launch {
            userPrefs.updateDeveloperOptions(false)
        }
    }

    fun setSimulatedDate(date: LocalDate?) {
        viewModelScope.launch {
            userPrefs.updateSimulatedDate(date)
        }
    }

    fun saveOnboardingCycleHistory(lastPeriod: LocalDate, priorLengths: List<Int>) {
        viewModelScope.launch {
            userPrefs.updateOnboardingCycleData(lastPeriod, priorLengths)
        }
    }

    fun loggedDayCount(): Int = cycleRepository.getLoggedDays().size

    /** Runs a confirmed [DevDataAction]. The confirm dialog has already said what it deletes. */
    internal fun runDevDataAction(action: DevDataAction) {
        viewModelScope.launch {
            when (action) {
                DevDataAction.DEMO -> {
                    val today = LocalDate.now(clock)
                    userPrefs.updateOnboardingCycleData(
                        lastPeriodDate = DemoCycles.currentStart(today),
                        priorCycleLengths = emptyList(),
                        loggedDays = DemoCycles.days(today),
                    )
                    _uiState.value = _uiState.value.copy(toastMessage = "Demo cycles loaded")
                }
                DevDataAction.RESET_ONBOARDING -> userPrefs.resetOnboarding()
                DevDataAction.WIPE -> userPrefs.wipeAllData()
            }
        }
    }

    fun sendTestDailyReminder() {
        reminderNotifications.createChannels()
        reminderNotifications.showDailyReminder(discreet = _uiState.value.discreetNotifications)
    }

    fun sendTestPeriodReminder() {
        viewModelScope.launch {
            cycleRepository.updates.first()
            val nextPeriod = cycleRepository.getFertilityStatus().predictedNextPeriod
                ?: LocalDate.now(clock).plusDays(ReminderSchedule.PERIOD_REMINDER_DAYS_BEFORE)
            reminderNotifications.createChannels()
            reminderNotifications.showPeriodReminder(
                nextPeriod = nextPeriod,
                today = LocalDate.now(clock),
                discreet = _uiState.value.discreetNotifications,
            )
        }
    }

    fun openStartPregnancyDialog() {
        _uiState.value = _uiState.value.copy(showStartPregnancyDialog = true)
    }

    fun dismissStartPregnancyDialog() {
        _uiState.value = _uiState.value.copy(showStartPregnancyDialog = false)
    }

    fun startPregnancy(lastPeriodDate: LocalDate, dueDate: LocalDate) {
        _uiState.value = _uiState.value.copy(showStartPregnancyDialog = false)
        viewModelScope.launch {
            userPrefs.startPregnancy(lastPeriodDate, dueDate)
        }
    }

    fun openDueDatePicker() {
        _uiState.value = _uiState.value.copy(showDueDatePicker = true)
    }

    fun dismissDueDatePicker() {
        _uiState.value = _uiState.value.copy(showDueDatePicker = false)
    }

    fun updatePregnancyDueDate(dueDate: LocalDate) {
        _uiState.value = _uiState.value.copy(showDueDatePicker = false)
        viewModelScope.launch {
            userPrefs.updatePregnancyDueDate(dueDate)
        }
    }

    fun openEndPregnancyDialog() {
        _uiState.value = _uiState.value.copy(showEndPregnancyDialog = true)
    }

    fun dismissEndPregnancyDialog() {
        _uiState.value = _uiState.value.copy(showEndPregnancyDialog = false)
    }

    fun endPregnancy(endedDate: LocalDate, hideAfterEnd: Boolean, outcome: String?) {
        _uiState.value = _uiState.value.copy(showEndPregnancyDialog = false)
        viewModelScope.launch {
            userPrefs.endPregnancy(endedDate, hideAfterEnd, outcome)
        }
    }

    fun onBackupFileSelected(readText: suspend () -> String) {
        viewModelScope.launch {
            val raw = runCatching { withContext(Dispatchers.IO) { readText() } }.getOrNull()
            if (raw == null) {
                _uiState.value = _uiState.value.copy(restoreError = "Could not read the selected file")
                return@launch
            }
            prepareBackupRestore(raw)
        }
    }

    internal fun prepareBackupRestore(raw: String) {
        when (val result = parseJsonBackup(raw)) {
            is BackupParseResult.Success -> _uiState.value = _uiState.value.copy(
                pendingRestore = result,
                restoreError = null,
            )
            is BackupParseResult.Error -> _uiState.value = _uiState.value.copy(
                pendingRestore = null,
                restoreError = result.message,
            )
        }
    }

    fun confirmBackupRestore() {
        val backup = _uiState.value.pendingRestore ?: return
        _uiState.value = _uiState.value.copy(pendingRestore = null)
        viewModelScope.launch {
            userPrefs.restorePregnancyData(backup.pregnancies, backup.contractionSessions, backup.kickSessions)
            backup.displayName?.let { userPrefs.updateDisplayName(it) }
            val saved = cycleRepository.restoreCycleDays(backup.days)
            _uiState.value = _uiState.value.copy(toastMessage = "Restored ${restoreSummary(saved, backup.pregnancies.size)}")
        }
    }

    fun dismissBackupRestore() {
        _uiState.value = _uiState.value.copy(pendingRestore = null)
    }

    fun dismissRestoreError() {
        _uiState.value = _uiState.value.copy(restoreError = null)
    }

    /** Hands a Solene backup to the restore flow, otherwise reads it as a drip or Clue export. */
    fun onImportFileSelected(readText: suspend () -> String) {
        viewModelScope.launch {
            val raw = runCatching { withContext(Dispatchers.IO) { readText() } }.getOrNull()
            if (raw == null) {
                _uiState.value = _uiState.value.copy(appImportMessage = "Could not read the selected file")
                return@launch
            }
            val backup = withContext(Dispatchers.Default) { parseJsonBackup(raw) }
            if (backup is BackupParseResult.Success) {
                _uiState.value = _uiState.value.copy(pendingRestore = backup, restoreError = null)
                return@launch
            }
            val import = withContext(Dispatchers.Default) { parseOtherAppExport(raw) }
            _uiState.value = when {
                import == null -> _uiState.value.copy(appImportMessage = "This file isn't a drip or Clue export.")
                import.days.isEmpty() ->
                    _uiState.value.copy(appImportMessage = "There are no days to import in this ${import.source} export.")
                else -> _uiState.value.copy(pendingAppImport = import)
            }
        }
    }

    fun confirmAppImport() {
        val import = _uiState.value.pendingAppImport ?: return
        _uiState.value = _uiState.value.copy(pendingAppImport = null)
        viewModelScope.launch {
            val saved = cycleRepository.saveMissingCycleDays(import.days)
            _uiState.value = _uiState.value.copy(appImportMessage = appImportResult(saved, import))
        }
    }

    fun dismissAppImport() {
        _uiState.value = _uiState.value.copy(pendingAppImport = null, appImportMessage = null)
    }

    fun clearToastMessage() {
        _uiState.value = _uiState.value.copy(toastMessage = null)
    }
}

/** "120 days and 1 pregnancy", or just "120 days" when there are no pregnancies. */
internal fun restoreSummary(days: Int, pregnancies: Int): String {
    val dayText = "$days ${if (days == 1) "day" else "days"}"
    if (pregnancies == 0) return dayText
    return "$dayText and $pregnancies ${if (pregnancies == 1) "pregnancy" else "pregnancies"}"
}

private val prettyExportJson = Json { prettyPrint = true }

internal fun buildCsvExport(
    days: List<CycleDay>,
    pregnancies: List<PregnancyRecord>,
    contractionSessions: List<ContractionSession> = emptyList(),
    kickSessions: List<KickSession> = emptyList(),
): String {
    return buildString {
        appendLine("date,cycle_day,bleeding,bleeding_excluded,temperature,temperature_excluded,mucus,cervix,mood,pain,desire,note,tags,sex,ovulation_test,pregnancy_test,symptoms,medication,period_products,exercise,pregnancy_symptoms")
        days.forEach { day ->
            // opening/firmness/position, with an empty slot for anything not recorded
            val cervix = day.cervix?.let {
                listOf(it.opening, it.firmness, it.position)
                    .joinToString("/") { part -> part?.name?.lowercase(Locale.ROOT).orEmpty() }
            }
            val columns = listOf(
                day.date.toString(),
                day.cycleDayNumber?.toString(),
                day.bleeding?.name?.lowercase(Locale.ROOT),
                "true".takeIf { day.bleedingExcluded },
                day.temperature?.toString(),
                "true".takeIf { day.temperatureExcluded },
                day.mucus?.name?.lowercase(Locale.ROOT),
                cervix,
                day.moods.joinToString(";") { it.name.lowercase(Locale.ROOT) }.ifEmpty { null },
                day.pain.joinToString(";") { it.name.lowercase(Locale.ROOT) }.ifEmpty { null },
                day.desire?.name?.lowercase(Locale.ROOT),
                day.note,
                day.tags.joinToString(";").ifEmpty { null },
                day.sex?.name?.lowercase(Locale.ROOT),
                day.ovulationTest?.name?.lowercase(Locale.ROOT),
                day.pregnancyTest?.name?.lowercase(Locale.ROOT),
                day.symptoms.joinToString(";") { it.name.lowercase(Locale.ROOT) }.ifEmpty { null },
                day.medication.joinToString(";") { it.name.lowercase(Locale.ROOT) }.ifEmpty { null },
                day.periodProducts.joinToString(";") { it.name.lowercase(Locale.ROOT) }.ifEmpty { null },
                day.exercise.joinToString(";") { it.name.lowercase(Locale.ROOT) }.ifEmpty { null },
                day.pregnancySymptoms.joinToString(";") { it.name.lowercase(Locale.ROOT) }.ifEmpty { null },
            )
            appendLine(columns.joinToString(",") { csvField(it) })
        }
        if (pregnancies.isNotEmpty()) {
            appendLine()
            appendLine("pregnancy_id,last_period_date,due_date,ended_date,hide_after_end")
            pregnancies.forEach { record ->
                val cols = listOf(
                    record.id,
                    record.lastPeriodDate,
                    record.dueDate,
                    record.endedDate,
                    record.hideAfterEnd.toString(),
                )
                appendLine(cols.joinToString(",") { csvField(it) })
            }
        }
        if (contractionSessions.isNotEmpty()) {
            appendLine()
            appendLine("contraction_session_id,session_started_epoch_ms,start_epoch_ms,end_epoch_ms")
            contractionSessions.forEach { session ->
                session.entries.forEach { entry ->
                    val cols = listOf(
                        session.id,
                        session.startedAtEpochMs.toString(),
                        entry.startEpochMs.toString(),
                        entry.endEpochMs?.toString(),
                    )
                    appendLine(cols.joinToString(",") { csvField(it) })
                }
            }
        }
        if (kickSessions.isNotEmpty()) {
            appendLine()
            appendLine("kick_session_id,started_at_epoch_ms,ended_at_epoch_ms,count")
            kickSessions.forEach { session ->
                val cols = listOf(
                    session.id,
                    session.startedAtEpochMs.toString(),
                    session.endedAtEpochMs?.toString(),
                    session.count.toString(),
                )
                appendLine(cols.joinToString(",") { csvField(it) })
            }
        }
    }
}

private fun csvField(value: String?): String {
    if (value == null) return ""
    val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
    return if (needsQuotes) "\"${value.replace("\"", "\"\"")}\"" else value
}

internal fun buildJsonExport(
    days: List<CycleDay>,
    pregnancies: List<PregnancyRecord>,
    exportDate: LocalDate,
    appVersion: String,
    contractionSessions: List<ContractionSession> = emptyList(),
    kickSessions: List<KickSession> = emptyList(),
    displayName: String? = null,
): String {
    val export = buildJsonObject {
        put("export_date", exportDate.toString())
        put("app", "Solene")
        put("version", appVersion)
        // The profile photo stays out of backups on purpose.
        displayName?.let { put("display_name", it) }
        putJsonArray("cycle_days") {
            days.forEach { day ->
                addJsonObject {
                    put("date", day.date.toString())
                    day.cycleDayNumber?.let { put("cycle_day", it) }
                    day.bleeding?.let { put("bleeding", it.name.lowercase(Locale.ROOT)) }
                    if (day.bleedingExcluded) put("bleeding_excluded", true)
                    day.temperature?.let { put("temperature", it) }
                    if (day.temperatureExcluded) put("temperature_excluded", true)
                    day.mucus?.let { put("mucus", it.name.lowercase(Locale.ROOT)) }
                    day.cervix?.let {
                        putJsonObject("cervix") {
                            it.opening?.let { value -> put("opening", value.name.lowercase(Locale.ROOT)) }
                            it.firmness?.let { value -> put("firmness", value.name.lowercase(Locale.ROOT)) }
                            it.position?.let { value -> put("position", value.name.lowercase(Locale.ROOT)) }
                        }
                    }
                    if (day.moods.isNotEmpty()) {
                        putJsonArray("mood") { day.moods.forEach { add(it.name.lowercase(Locale.ROOT)) } }
                    }
                    if (day.pain.isNotEmpty()) {
                        putJsonArray("pain") { day.pain.forEach { add(it.name.lowercase(Locale.ROOT)) } }
                    }
                    if (day.symptoms.isNotEmpty()) {
                        putJsonArray("symptoms") { day.symptoms.forEach { add(it.name.lowercase(Locale.ROOT)) } }
                    }
                    if (day.medication.isNotEmpty()) {
                        putJsonArray("medication") { day.medication.forEach { add(it.name.lowercase(Locale.ROOT)) } }
                    }
                    if (day.exercise.isNotEmpty()) {
                        putJsonArray("exercise") { day.exercise.forEach { add(it.name.lowercase(Locale.ROOT)) } }
                    }
                    day.desire?.let { put("desire", it.name.lowercase(Locale.ROOT)) }
                    day.note?.let { put("note", it) }
                    if (day.tags.isNotEmpty()) putJsonArray("tags") { day.tags.forEach { add(it) } }
                    day.sex?.let { put("sex", it.name.lowercase(Locale.ROOT)) }
                    day.ovulationTest?.let { put("ovulation_test", it.name.lowercase(Locale.ROOT)) }
                    day.pregnancyTest?.let { put("pregnancy_test", it.name.lowercase(Locale.ROOT)) }
                    if (day.periodProducts.isNotEmpty()) {
                        putJsonArray("period_products") { day.periodProducts.forEach { add(it.name.lowercase(Locale.ROOT)) } }
                    }
                    if (day.pregnancySymptoms.isNotEmpty()) {
                        putJsonArray("pregnancy_symptoms") { day.pregnancySymptoms.forEach { add(it.name.lowercase(Locale.ROOT)) } }
                    }
                }
            }
        }
        if (pregnancies.isNotEmpty()) {
            putJsonArray("pregnancies") {
                pregnancies.forEach { record ->
                    addJsonObject {
                        put("id", record.id)
                        put("last_period_date", record.lastPeriodDate)
                        put("due_date", record.dueDate)
                        record.endedDate?.let { put("ended_date", it) }
                        put("hide_after_end", record.hideAfterEnd)
                        record.outcome?.let { put("outcome", it) }
                    }
                }
            }
        }
        if (contractionSessions.isNotEmpty()) {
            putJsonArray("contraction_sessions") {
                contractionSessions.forEach { session ->
                    addJsonObject {
                        put("id", session.id)
                        put("started_at_epoch_ms", session.startedAtEpochMs)
                        putJsonArray("entries") {
                            session.entries.forEach { entry ->
                                addJsonObject {
                                    put("start_epoch_ms", entry.startEpochMs)
                                    entry.endEpochMs?.let { put("end_epoch_ms", it) }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (kickSessions.isNotEmpty()) {
            putJsonArray("kick_sessions") {
                kickSessions.forEach { session ->
                    addJsonObject {
                        put("id", session.id)
                        put("started_at_epoch_ms", session.startedAtEpochMs)
                        session.endedAtEpochMs?.let { put("ended_at_epoch_ms", it) }
                        put("count", session.count)
                    }
                }
            }
        }
    }
    return prettyExportJson.encodeToString(JsonObject.serializer(), export)
}

sealed interface BackupParseResult {
    data class Success(
        val days: List<CycleDay>,
        val pregnancies: List<PregnancyRecord> = emptyList(),
        val contractionSessions: List<ContractionSession> = emptyList(),
        val kickSessions: List<KickSession> = emptyList(),
        val displayName: String? = null,
    ) : BackupParseResult
    data class Error(val message: String) : BackupParseResult
}

// Snake case maps the export keys (last_period_date, started_at_epoch_ms) onto the stored record classes.
@OptIn(ExperimentalSerializationApi::class)
private val backupImportJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    namingStrategy = JsonNamingStrategy.SnakeCase
}

@Serializable
private data class JsonBackupRoot(
    val app: String? = null,
    @SerialName("cycle_days") val cycleDays: List<JsonBackupDay>? = null,
    val pregnancies: List<PregnancyRecord> = emptyList(),
    @SerialName("contraction_sessions") val contractionSessions: List<ContractionSession> = emptyList(),
    @SerialName("kick_sessions") val kickSessions: List<KickSession> = emptyList(),
    @SerialName("display_name") val displayName: String? = null,
)

@Serializable
private data class JsonBackupDay(
    val date: String,
    @SerialName("cycle_day") val cycleDay: Int? = null,
    val bleeding: String? = null,
    @SerialName("bleeding_excluded") val bleedingExcluded: Boolean = false,
    val temperature: Double? = null,
    @SerialName("temperature_excluded") val temperatureExcluded: Boolean = false,
    val mucus: String? = null,
    val cervix: JsonBackupCervix? = null,
    val mood: JsonElement? = null,
    val pain: List<String> = emptyList(),
    val symptoms: List<String> = emptyList(),
    val medication: List<String> = emptyList(),
    val exercise: List<String> = emptyList(),
    val desire: String? = null,
    val note: String? = null,
    val tags: List<String> = emptyList(),
    val sex: String? = null,
    @SerialName("ovulation_test") val ovulationTest: String? = null,
    @SerialName("pregnancy_test") val pregnancyTest: String? = null,
    @SerialName("period_products") val periodProducts: List<String> = emptyList(),
    @SerialName("pregnancy_symptoms") val pregnancySymptoms: List<String> = emptyList(),
)

@Serializable
private data class JsonBackupCervix(
    val opening: String? = null,
    val firmness: String? = null,
    val position: String? = null,
)

internal fun parseJsonBackup(raw: String): BackupParseResult {
    val root = runCatching { backupImportJson.decodeFromString<JsonBackupRoot>(raw) }.getOrNull()
        ?: return BackupParseResult.Error("Not a valid JSON backup file")
    if (!root.app.equals("Solene", ignoreCase = true) || root.cycleDays == null) {
        return BackupParseResult.Error("This file is not a Solene backup")
    }
    val parsedDays = root.cycleDays.map { dto ->
        val date = runCatching { LocalDate.parse(dto.date) }.getOrNull()
            ?: return BackupParseResult.Error("Invalid date in backup: ${dto.date}")
        val cervix = dto.cervix?.let { c ->
            CervixState(
                opening = c.opening.toEnumIgnoreCase<CervixOpening>(),
                firmness = c.firmness.toEnumIgnoreCase<CervixFirmness>(),
                position = c.position.toEnumIgnoreCase<CervixPosition>(),
            ).takeUnless { it.isEmpty() }
        }
        CycleDay(
            date = date,
            cycleDayNumber = dto.cycleDay,
            bleeding = dto.bleeding.toEnumIgnoreCase<BleedingIntensity>(),
            bleedingExcluded = dto.bleedingExcluded,
            periodProducts = dto.periodProducts.mapNotNull { it.toEnumIgnoreCase<PeriodProduct>() },
            temperature = dto.temperature,
            temperatureExcluded = dto.temperatureExcluded,
            mucus = dto.mucus.toEnumIgnoreCase<MucusQuality>(),
            cervix = cervix,
            moods = dto.mood.toMoodStrings().mapNotNull { it.toEnumIgnoreCase<Mood>() }.distinct(),
            pain = dto.pain.mapNotNull { it.toEnumIgnoreCase<PainType>() },
            symptoms = dto.symptoms.mapNotNull { it.toEnumIgnoreCase<Symptom>() },
            medication = dto.medication.mapNotNull { it.toEnumIgnoreCase<Medication>() },
            exercise = dto.exercise.mapNotNull { it.toEnumIgnoreCase<Exercise>() },
            desire = dto.desire.toEnumIgnoreCase<DesireLevel>(),
            note = dto.note,
            tags = dto.tags,
            sex = dto.sex.toEnumIgnoreCase<SexActivity>(),
            ovulationTest = dto.ovulationTest.toEnumIgnoreCase<TestResult>(),
            pregnancyTest = dto.pregnancyTest.toEnumIgnoreCase<TestResult>(),
            pregnancySymptoms = dto.pregnancySymptoms.mapNotNull { it.toEnumIgnoreCase<PregnancySymptom>() },
        )
    }
    val validDays = parsedDays.filter { it.hasData() }.associateBy { it.date }.values.toList()
    root.pregnancies.forEach { record ->
        listOfNotNull(record.lastPeriodDate, record.dueDate, record.endedDate).forEach { date ->
            if (runCatching { LocalDate.parse(date) }.isFailure) {
                return BackupParseResult.Error("Invalid date in backup: $date")
            }
        }
    }
    if (validDays.isEmpty() && root.pregnancies.isEmpty()) {
        return BackupParseResult.Error("No logged days found in this backup")
    }
    return BackupParseResult.Success(
        validDays, root.pregnancies, root.contractionSessions, root.kickSessions, cleanDisplayName(root.displayName),
    )
}

private fun JsonElement?.toMoodStrings(): List<String> = when (this) {
    is JsonArray -> mapNotNull { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content }
    is JsonPrimitive -> if (isString) listOf(content) else emptyList()
    else -> emptyList()
}

private inline fun <reified T : Enum<T>> String?.toEnumIgnoreCase(): T? =
    this?.let { value -> enumValues<T>().firstOrNull { it.name.equals(value, ignoreCase = true) } }
