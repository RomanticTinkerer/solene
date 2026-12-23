package com.solene.app.ui.settings

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import com.solene.app.R
import androidx.lifecycle.viewModelScope
import com.materialkolor.PaletteStyle
import com.solene.app.data.applock.AppLockSession
import com.solene.app.data.applock.AppLockStore
import com.solene.app.data.backup.BackupCrypto
import com.solene.app.privacyFlagsAfterAllowToggle
import com.solene.app.privacyFlagsAfterHideToggle
import com.solene.app.data.datastore.ColorPacks
import com.solene.app.data.datastore.Appointment
import com.solene.app.data.datastore.AppointmentQuestion
import com.solene.app.data.datastore.ContractionAlertRule
import com.solene.app.data.datastore.ContractionSession
import com.solene.app.data.datastore.CustomPalette
import com.solene.app.data.datastore.KickSession
import com.solene.app.data.datastore.PARTNER_HEADS_UP_DISCREET
import com.solene.app.data.pregnancy.BodyFrame
import com.solene.app.data.datastore.PARTNER_PERIOD_HEADS_UP
import com.solene.app.data.datastore.PreferenceKeys
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.datastore.ShapeColor
import com.solene.app.data.datastore.ThemeContrast
import com.solene.app.data.datastore.ThemeMode
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.datastore.UserProfile
import com.solene.app.data.datastore.cleanDisplayName
import com.solene.app.data.datastore.partnerHeadsUpDiscreet
import com.solene.app.data.datastore.partnerPeriodHeadsUp
import com.solene.app.ui.partner.PartnerInbox
import com.solene.app.data.fertility.FertilitySigns
import com.solene.app.data.healthconnect.HealthConnectAvailability
import com.solene.app.data.healthconnect.HealthConnectRepository
import com.solene.app.data.importers.AppImport
import com.solene.app.data.importers.addMissingPregnancyData
import com.solene.app.data.importers.appImportResult
import com.solene.app.data.importers.parseOtherAppExport
import com.solene.app.data.partner.PartnerRole
import com.solene.app.data.partner.PartnerStore
import com.solene.app.data.partner.PartnerSyncLog
import com.solene.app.data.prediction.PredictionInternals
import com.solene.app.data.prediction.PredictionPolicy
import com.solene.app.data.pregnancy.Appointments
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.domain.model.BirthControlMethod
import com.solene.app.domain.model.BodyUnit
import com.solene.app.domain.model.SHOT_WEEK_RANGE
import com.solene.app.domain.model.storedBirthControlMethod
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
import com.solene.app.domain.model.TemperatureUnit
import com.solene.app.domain.model.TestResult
import com.solene.app.domain.model.TrackingGoal
import com.solene.app.domain.repository.CycleRepository
import com.solene.app.notifications.ReminderNotifications
import com.solene.app.notifications.ReminderScheduler
import com.solene.app.notifications.ReminderTime
import com.solene.app.notifications.WellbeingPhase
import com.solene.app.notifications.pillPackDay
import com.solene.app.notifications.pillStatusText
import com.solene.app.ui.log.DayLogSection
import com.solene.app.ui.theme.ThemePreset
import com.solene.app.widget.CycleWidgetProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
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
import kotlinx.serialization.encodeToString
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
    PATCH,
    RING,
    SHOT,
    IMPLANT,
    IUD,
    TEMPERATURE,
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
    val temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    val bodyUnit: BodyUnit = BodyUnit.METRIC,
    val hideAppContent: Boolean = false,
    val allowScreenshots: Boolean = true,
    val healthConnectWritePeriods: Boolean = false,
    val hiddenDayLogSections: Set<String> = emptySet(),
    val birthControlMethod: BirthControlMethod? = BirthControlMethod.NONE,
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
    val activePregnancyAgeText: com.solene.app.text.ResText? = null,
    val activePregnancyDueDate: LocalDate? = null,
    val lastPeriodDateForStart: LocalDate? = null,
    val priorCycleLengths: List<Int> = emptyList(),
    val showDueDatePicker: Boolean = false,
    val showEndPregnancyDialog: Boolean = false,
    // Backup restore
    val pendingRestore: BackupParseResult.Success? = null,
    val restoreError: ShownText? = null,
    val pendingEncryptedBackup: String? = null,
    val encryptedBackupError: ShownText? = null,
    val unlockingBackup: Boolean = false,
    val toastMessage: String? = null,
    // Import from another app
    val pendingAppImport: AppImport? = null,
    val appImportMessage: ShownText? = null,
    // Pill reminder
    val pillReminderEnabled: Boolean = false,
    val pillReminderTime: LocalTime = ReminderTime.PILL_DEFAULT,
    val pillActiveDays: Int = 21,
    val pillBreakDays: Int = 7,
    val pillPackStart: LocalDate? = null,
    val pillStatus: com.solene.app.text.ResText? = null,
    val patchReminderEnabled: Boolean = false,
    val patchReminderTime: LocalTime = ReminderTime.METHOD_DEFAULT,
    val patchStart: LocalDate? = null,
    val ringReminderEnabled: Boolean = false,
    val ringReminderTime: LocalTime = ReminderTime.METHOD_DEFAULT,
    val ringStart: LocalDate? = null,
    val shotReminderEnabled: Boolean = false,
    val shotReminderTime: LocalTime = ReminderTime.METHOD_DEFAULT,
    val shotAnchor: LocalDate? = null,
    val shotIntervalWeeks: Int = 13,
    val implantReminderEnabled: Boolean = false,
    val implantReminderTime: LocalTime = ReminderTime.METHOD_DEFAULT,
    val implantReplaceDate: LocalDate? = null,
    val iudReminderEnabled: Boolean = false,
    val iudReminderTime: LocalTime = ReminderTime.METHOD_DEFAULT,
    val iudReplaceDate: LocalDate? = null,
    val temperatureReminderEnabled: Boolean = false,
    val temperatureReminderTime: LocalTime = ReminderTime.TEMPERATURE_DEFAULT,
)

data class DevTapFeedback(
    val id: Int,
    @StringRes val messageRes: Int = 0,
    @PluralsRes val messagePlural: Int = 0,
    val messageCount: Int = 0,
)

internal data class DeveloperTapOutcome(
    val nextCount: Int,
    val unlocked: Boolean,
    @StringRes val messageRes: Int = 0,
    @PluralsRes val messagePlural: Int = 0,
    val messageCount: Int = 0,
)

/** A line the screen shows. [literal] is text another layer already built. */
data class ShownText(
    val literal: String? = null,
    @StringRes val res: Int = 0,
    val arg: String? = null,
)

@Composable
internal fun ShownText.resolve(): String = when {
    literal != null -> literal
    arg != null -> stringResource(res, arg)
    else -> stringResource(res)
}

internal const val DEVELOPER_TAP_TARGET = 7
internal const val DEVELOPER_TAP_COUNTDOWN_START = 4

internal fun evaluateDeveloperTap(currentCount: Int, alreadyUnlocked: Boolean): DeveloperTapOutcome {
    if (alreadyUnlocked) {
        return DeveloperTapOutcome(nextCount = 0, unlocked = true, messageRes = R.string.settings_dev_already_on)
    }
    val next = currentCount + 1
    return when {
        next >= DEVELOPER_TAP_TARGET -> DeveloperTapOutcome(
            nextCount = 0,
            unlocked = true,
            messageRes = R.string.settings_dev_unlocked,
        )
        next >= DEVELOPER_TAP_COUNTDOWN_START -> DeveloperTapOutcome(
            nextCount = next,
            unlocked = false,
            messagePlural = R.plurals.settings_dev_taps_away,
            messageCount = DEVELOPER_TAP_TARGET - next,
        )
        else -> DeveloperTapOutcome(nextCount = next, unlocked = false)
    }
}

enum class ExportFormat(val label: String) {
    CSV("CSV"),
    JSON("JSON"),
}

/**
 * Null when a passphrase was set but [format] is not JSON.
 * The caller must not write [plain] in that case.
 */
internal fun protectExport(format: ExportFormat, passphrase: String?, plain: String): String? {
    if (passphrase.isNullOrEmpty()) return plain
    if (format != ExportFormat.JSON) return null
    return BackupCrypto.encryptBackup(plain, passphrase)
}

val nfpMethods = FertilitySigns.entries.map { it.label }

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val userPrefs: UserPreferencesRepository,
    private val cycleRepository: CycleRepository,
    private val reminderNotifications: ReminderNotifications,
    private val clock: Clock,
    private val healthConnect: HealthConnectRepository,
    private val partnerStore: PartnerStore,
    private val reminderScheduler: ReminderScheduler,
    @ApplicationContext private val appContext: Context,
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
                    temperatureUnit = profile.temperatureUnit,
                    bodyUnit = profile.bodyUnit,
                    exportFormat = ExportFormat.entries.find { it.label == profile.exportFormat }
                        ?: ExportFormat.CSV,
                    hideAppContent = profile.hideAppContent,
                    allowScreenshots = profile.allowScreenshots,
                    healthConnectWritePeriods = profile.healthConnectWritePeriods,
                    hiddenDayLogSections = profile.hiddenDayLogSections,
                    birthControlMethod = profile.birthControlMethod,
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
                    patchReminderEnabled = profile.patchReminderEnabled,
                    patchReminderTime = ReminderTime.parse(profile.patchReminderTime, ReminderTime.METHOD_DEFAULT),
                    patchStart = profile.patchStart,
                    ringReminderEnabled = profile.ringReminderEnabled,
                    ringReminderTime = ReminderTime.parse(profile.ringReminderTime, ReminderTime.METHOD_DEFAULT),
                    ringStart = profile.ringStart,
                    shotReminderEnabled = profile.shotReminderEnabled,
                    shotReminderTime = ReminderTime.parse(profile.shotReminderTime, ReminderTime.METHOD_DEFAULT),
                    shotAnchor = profile.shotAnchor,
                    shotIntervalWeeks = profile.shotIntervalWeeks,
                    implantReminderEnabled = profile.implantReminderEnabled,
                    implantReminderTime = ReminderTime.parse(profile.implantReminderTime, ReminderTime.METHOD_DEFAULT),
                    implantReplaceDate = profile.implantReplaceDate,
                    iudReminderEnabled = profile.iudReminderEnabled,
                    iudReminderTime = ReminderTime.parse(profile.iudReminderTime, ReminderTime.METHOD_DEFAULT),
                    iudReplaceDate = profile.iudReplaceDate,
                    temperatureReminderEnabled = profile.temperatureReminderEnabled,
                    temperatureReminderTime = ReminderTime.parse(
                        profile.temperatureReminderTime,
                        ReminderTime.TEMPERATURE_DEFAULT,
                    ),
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
        viewModelScope.launch {
            val appLockOn = AppLockStore(appContext).settings.first().enabled
            val (hide, allow) = privacyFlagsAfterHideToggle(enabled, appLockOn)
            _uiState.value = _uiState.value.copy(hideAppContent = hide, allowScreenshots = allow)
            userPrefs.editPreferences { prefs ->
                prefs[PreferenceKeys.HIDE_APP_CONTENT] = hide
                prefs[PreferenceKeys.ALLOW_SCREENSHOTS] = allow
            }
        }
    }

    fun setAllowScreenshots(enabled: Boolean) {
        viewModelScope.launch {
            val appLockOn = AppLockStore(appContext).settings.first().enabled
            val (hide, allow) = privacyFlagsAfterAllowToggle(enabled, appLockOn)
            _uiState.value = _uiState.value.copy(hideAppContent = hide, allowScreenshots = allow)
            userPrefs.editPreferences { prefs ->
                prefs[PreferenceKeys.HIDE_APP_CONTENT] = hide
                prefs[PreferenceKeys.ALLOW_SCREENSHOTS] = allow
            }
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

    /**
     * Builds the export and hands it to [write], which runs on the IO dispatcher.
     * A [passphrase] locks the JSON. Nothing is written if that lock fails.
     */
    fun exportTo(format: ExportFormat, passphrase: String?, write: (String) -> Unit) {
        viewModelScope.launch {
            cycleRepository.updates.first()
            val days = cycleRepository.getLoggedDays()
            val profile = userPrefs.userProfile.first()
            val pregnancies = userPrefs.realPregnancyRecords()
            val contractions = userPrefs.contractionSessions.first()
            val kicks = userPrefs.kickSessions.first()
            val appointments = userPrefs.appointments.first()
            val questions = userPrefs.appointmentQuestions.first()
            val alertRule = userPrefs.contractionAlertRule.first()
            val partnerHeadsUp = appContext.partnerPeriodHeadsUp.first()
            val partnerHeadsUpDiscreet = appContext.partnerHeadsUpDiscreet.first()
            val partnerSettings = partnerStore.settings.first()
            val role = partnerSettings.role
            val plain = when (format) {
                ExportFormat.CSV -> buildCsvExport(days, pregnancies, contractions, kicks)
                ExportFormat.JSON -> buildJsonExport(
                    days = days,
                    pregnancies = pregnancies,
                    exportDate = LocalDate.now(clock),
                    appVersion = _uiState.value.appVersion,
                    contractionSessions = contractions,
                    kickSessions = kicks,
                    appointments = appointments,
                    appointmentQuestions = questions,
                    displayName = profile.displayName,
                    settings = buildBackupSettings(
                        profile = profile,
                        contractionAlertRule = alertRule,
                        partnerPeriodHeadsUp = partnerHeadsUp,
                        partnerHeadsUpDiscreet = partnerHeadsUpDiscreet,
                        role = role,
                        partnerOvernightSync = partnerSettings.overnight,
                    ),
                )
            }
            val data = if (passphrase.isNullOrEmpty()) {
                plain
            } else {
                runCatching { withContext(Dispatchers.Default) { protectExport(format, passphrase, plain) } }
                    .getOrNull()
                    ?: run {
                        _uiState.value = _uiState.value.copy(toastMessage = appContext.getString(R.string.settings_toast_encrypt_failed))
                        return@launch
                    }
            }
            val saved = runCatching { withContext(Dispatchers.IO) { write(data) } }.isSuccess
            _uiState.value = _uiState.value.copy(
                toastMessage = appContext.getString(
                    if (saved) R.string.settings_toast_export_saved else R.string.settings_toast_export_failed,
                ),
            )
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
            TimePickerTarget.PATCH -> savePatch(_uiState.value.copy(patchReminderTime = time, timePickerTarget = null))
            TimePickerTarget.RING -> saveRing(_uiState.value.copy(ringReminderTime = time, timePickerTarget = null))
            TimePickerTarget.SHOT -> saveShot(_uiState.value.copy(shotReminderTime = time, timePickerTarget = null))
            TimePickerTarget.IMPLANT -> saveImplant(_uiState.value.copy(implantReminderTime = time, timePickerTarget = null))
            TimePickerTarget.IUD -> saveIud(_uiState.value.copy(iudReminderTime = time, timePickerTarget = null))
            TimePickerTarget.TEMPERATURE -> saveTemperature(
                _uiState.value.copy(temperatureReminderTime = time, timePickerTarget = null),
            )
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

    fun setBirthControlMethod(method: BirthControlMethod) {
        _uiState.value = _uiState.value.copy(
            birthControlMethod = method,
            hormonalBirthControl = method.hidesFertility(),
        )
        if (method != BirthControlMethod.PILL) reminderNotifications.cancelPillReminder()
        reminderNotifications.cancelMethodReminder()
        viewModelScope.launch { userPrefs.updateBirthControlMethod(method) }
    }

    fun setPatchReminder(enabled: Boolean) {
        val state = _uiState.value
        if (!enabled) reminderNotifications.cancelMethodReminder()
        savePatch(state.copy(patchReminderEnabled = enabled, patchStart = state.patchStart ?: LocalDate.now(clock)))
    }

    fun setPatchStart(date: LocalDate) = savePatch(_uiState.value.copy(patchStart = date))

    private fun savePatch(state: SettingsUiState) {
        _uiState.value = state
        viewModelScope.launch {
            userPrefs.updatePatchReminder(state.patchReminderEnabled, ReminderTime.format(state.patchReminderTime), state.patchStart)
        }
    }

    fun setRingReminder(enabled: Boolean) {
        val state = _uiState.value
        if (!enabled) reminderNotifications.cancelMethodReminder()
        saveRing(state.copy(ringReminderEnabled = enabled, ringStart = state.ringStart ?: LocalDate.now(clock)))
    }

    fun setRingStart(date: LocalDate) = saveRing(_uiState.value.copy(ringStart = date))

    private fun saveRing(state: SettingsUiState) {
        _uiState.value = state
        viewModelScope.launch {
            userPrefs.updateRingReminder(state.ringReminderEnabled, ReminderTime.format(state.ringReminderTime), state.ringStart)
        }
    }

    fun setShotReminder(enabled: Boolean) {
        val state = _uiState.value
        if (!enabled) reminderNotifications.cancelMethodReminder()
        saveShot(state.copy(shotReminderEnabled = enabled, shotAnchor = state.shotAnchor ?: LocalDate.now(clock)))
    }

    fun setShotAnchor(date: LocalDate) = saveShot(_uiState.value.copy(shotAnchor = date))

    fun setShotWeeks(weeks: Int) {
        if (weeks !in SHOT_WEEK_RANGE) return
        saveShot(_uiState.value.copy(shotIntervalWeeks = weeks))
    }

    private fun saveShot(state: SettingsUiState) {
        _uiState.value = state
        viewModelScope.launch {
            userPrefs.updateShotReminder(
                state.shotReminderEnabled,
                ReminderTime.format(state.shotReminderTime),
                state.shotAnchor,
                state.shotIntervalWeeks,
            )
        }
    }

    fun setImplantReminder(enabled: Boolean) {
        if (!enabled) reminderNotifications.cancelMethodReminder()
        saveImplant(_uiState.value.copy(implantReminderEnabled = enabled))
    }

    fun setImplantReplaceDate(date: LocalDate) = saveImplant(_uiState.value.copy(implantReplaceDate = date))

    private fun saveImplant(state: SettingsUiState) {
        _uiState.value = state
        viewModelScope.launch {
            userPrefs.updateImplantReminder(
                state.implantReminderEnabled,
                ReminderTime.format(state.implantReminderTime),
                state.implantReplaceDate,
            )
        }
    }

    fun setIudReminder(enabled: Boolean) {
        if (!enabled) reminderNotifications.cancelMethodReminder()
        saveIud(_uiState.value.copy(iudReminderEnabled = enabled))
    }

    fun setIudReplaceDate(date: LocalDate) = saveIud(_uiState.value.copy(iudReplaceDate = date))

    private fun saveIud(state: SettingsUiState) {
        _uiState.value = state
        viewModelScope.launch {
            userPrefs.updateIudReminder(
                state.iudReminderEnabled,
                ReminderTime.format(state.iudReminderTime),
                state.iudReplaceDate,
            )
        }
    }

    fun setTemperatureReminder(enabled: Boolean) {
        if (!enabled) reminderNotifications.cancelTemperatureReminder()
        saveTemperature(_uiState.value.copy(temperatureReminderEnabled = enabled))
    }

    private fun saveTemperature(state: SettingsUiState) {
        _uiState.value = state
        viewModelScope.launch {
            userPrefs.updateTemperatureReminder(state.temperatureReminderEnabled, ReminderTime.format(state.temperatureReminderTime))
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

    fun setTemperatureUnit(unit: TemperatureUnit) {
        _uiState.value = _uiState.value.copy(temperatureUnit = unit)
        viewModelScope.launch { userPrefs.updateTemperatureUnit(unit) }
    }

    fun setBodyUnit(unit: BodyUnit) {
        _uiState.value = _uiState.value.copy(bodyUnit = unit)
        viewModelScope.launch { userPrefs.updateBodyUnit(unit) }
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
        val feedback = if (outcome.messageRes != 0 || outcome.messagePlural != 0) {
            DevTapFeedback(++feedbackSequence, outcome.messageRes, outcome.messagePlural, outcome.messageCount)
        } else {
            null
        }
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
            partnerStore.clearPreview()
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
                    _uiState.value = _uiState.value.copy(toastMessage = appContext.getString(R.string.settings_toast_demo_loaded))
                }
                DevDataAction.RESET_ONBOARDING -> userPrefs.resetOnboarding()
                DevDataAction.WIPE -> {
                    userPrefs.wipeAllData()
                    PartnerInbox.pending = null
                    PartnerSyncLog.clear()
                    reminderNotifications.cancelAll()
                    reminderScheduler.cancelTestDailyReminder()
                    reminderScheduler.reschedule()
                    CycleWidgetProvider.requestUpdate(appContext)
                    AppLockSession.unlocked = false
                    AppLockSession.attempts.reset()
                }
            }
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

    fun removePregnancy() {
        _uiState.value = _uiState.value.copy(showEndPregnancyDialog = false)
        viewModelScope.launch { userPrefs.removeActivePregnancy() }
    }

    fun onBackupFileSelected(readText: suspend () -> String) {
        viewModelScope.launch {
            val raw = runCatching { withContext(Dispatchers.IO) { readText() } }.getOrNull()
            val file = if (raw == null) {
                IncomingFile.RestoreFailed(R.string.settings_backup_unreadable)
            } else {
                withContext(Dispatchers.Default) { readBackupFile(raw) }
            }
            _uiState.value = _uiState.value.withIncoming(file)
        }
    }

    internal fun prepareBackupRestore(raw: String) {
        _uiState.value = _uiState.value.withIncoming(readBackupFile(raw))
    }

    fun submitBackupPassphrase(passphrase: String) {
        val wrapped = _uiState.value.pendingEncryptedBackup ?: return
        if (passphrase.isEmpty()) {
            _uiState.value = _uiState.value.copy(encryptedBackupError = ShownText(res = R.string.settings_enter_passphrase))
            return
        }
        if (_uiState.value.unlockingBackup) return
        _uiState.value = _uiState.value.copy(unlockingBackup = true, encryptedBackupError = null)
        viewModelScope.launch {
            val decrypted = withContext(Dispatchers.Default) { BackupCrypto.decryptBackup(wrapped, passphrase) }
            if (_uiState.value.pendingEncryptedBackup != wrapped) return@launch
            decrypted.fold(
                onSuccess = { prepareBackupRestore(it) },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        unlockingBackup = false,
                        encryptedBackupError = error.message?.let { ShownText(literal = it) }
                            ?: ShownText(res = R.string.settings_unlock_failed),
                    )
                },
            )
        }
    }

    fun dismissEncryptedBackup() {
        _uiState.value = _uiState.value.copy(
            pendingEncryptedBackup = null,
            encryptedBackupError = null,
            unlockingBackup = false,
        )
    }

    fun confirmBackupRestore() {
        val backup = _uiState.value.pendingRestore ?: return
        _uiState.value = _uiState.value.copy(pendingRestore = null)
        viewModelScope.launch {
            // Ending it later would write over the restored pregnancies.
            if (!userPrefs.endPregnancyPreview()) {
                _uiState.value = _uiState.value.copy(toastMessage = appContext.getString(R.string.settings_toast_end_preview))
                return@launch
            }
            backup.settings?.let { restoreBackupSettings(it, userPrefs, partnerStore) }
            userPrefs.restorePregnancyData(
                backup.pregnancies,
                backup.contractionSessions,
                backup.kickSessions,
                backup.appointments,
                backup.appointmentQuestions,
            )
            backup.displayName?.let { userPrefs.updateDisplayName(it) }
            val saved = cycleRepository.restoreCycleDays(backup.days)
            if (backup.settings != null) {
                reminderScheduler.reschedule()
                CycleWidgetProvider.requestUpdate(appContext)
            }
            val counted = restoreSummary(saved, backup.pregnancies.size).text(appContext.resources)
            val summary = when {
                backup.settings == null -> counted
                saved == 0 && backup.pregnancies.isEmpty() -> appContext.getString(R.string.settings_restored_settings)
                else -> appContext.getString(R.string.settings_restored_and_settings, counted)
            }
            _uiState.value = _uiState.value.copy(toastMessage = appContext.getString(R.string.settings_toast_restored, summary))
        }
    }

    fun dismissBackupRestore() {
        _uiState.value = _uiState.value.copy(pendingRestore = null)
    }

    fun dismissRestoreError() {
        _uiState.value = _uiState.value.copy(restoreError = null)
    }

    /** Hands a Solene backup to the restore flow, otherwise reads it as a drip, Clue or Flo export. */
    fun onImportFileSelected(readText: suspend () -> String) {
        viewModelScope.launch {
            val raw = runCatching { withContext(Dispatchers.IO) { readText() } }.getOrNull()
            val file = if (raw == null) {
                IncomingFile.Notice(R.string.settings_backup_unreadable)
            } else {
                withContext(Dispatchers.Default) { readImportFile(raw) }
            }
            _uiState.value = _uiState.value.withIncoming(file)
        }
    }

    fun confirmAppImport() {
        val import = _uiState.value.pendingAppImport ?: return
        _uiState.value = _uiState.value.copy(pendingAppImport = null)
        viewModelScope.launch {
            if (!userPrefs.addMissingPregnancyData(import)) {
                _uiState.value = _uiState.value.copy(toastMessage = appContext.getString(R.string.settings_toast_end_preview))
                return@launch
            }
            val saved = cycleRepository.saveMissingCycleDays(import.days)
            _uiState.value = _uiState.value.copy(appImportMessage = ShownText(literal = appImportResult(saved, import)))
        }
    }

    fun dismissAppImport() {
        _uiState.value = _uiState.value.copy(pendingAppImport = null, appImportMessage = null)
    }

    fun clearToastMessage() {
        _uiState.value = _uiState.value.copy(toastMessage = null)
    }
}

/** Days, plus pregnancies only when the backup has any. */
internal sealed interface RestoreSummary {
    data class Days(val days: Int) : RestoreSummary
    data class DaysAndPregnancies(val days: Int, val pregnancies: Int) : RestoreSummary
}

internal fun restoreSummary(days: Int, pregnancies: Int): RestoreSummary =
    if (pregnancies == 0) RestoreSummary.Days(days) else RestoreSummary.DaysAndPregnancies(days, pregnancies)

internal fun RestoreSummary.text(resources: android.content.res.Resources): String {
    fun days(count: Int) = resources.getQuantityString(R.plurals.settings_day_count, count, count)
    fun pregnancies(count: Int) = resources.getQuantityString(R.plurals.settings_pregnancy_count, count, count)
    return when (this) {
        is RestoreSummary.Days -> days(days)
        is RestoreSummary.DaysAndPregnancies -> resources.getString(
            R.string.settings_count_and,
            days(days),
            pregnancies(pregnancies),
        )
    }
}

@Composable
internal fun restoreConfirmText(backup: BackupParseResult.Success): String {
    val summary = restoreSummary(backup.days.size, backup.pregnancies.size).text(LocalContext.current.resources)
    return when {
        backup.settings == null -> stringResource(R.string.settings_restore_days_only, summary)
        backup.days.isEmpty() && backup.pregnancies.isEmpty() -> stringResource(R.string.settings_restore_settings_only)
        else -> stringResource(R.string.settings_restore_both, summary)
    }
}

private val prettyExportJson = Json { prettyPrint = true }
private val plainPrefsJson = Json { ignoreUnknownKeys = true }

@OptIn(ExperimentalSerializationApi::class)
private val backupExportJson = Json {
    prettyPrint = true
    explicitNulls = false
    namingStrategy = JsonNamingStrategy.SnakeCase
}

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
            appendLine("pregnancy_id,last_period_date,due_date,ended_date,hide_after_end,outcome")
            pregnancies.forEach { record ->
                val cols = listOf(
                    record.id,
                    record.lastPeriodDate,
                    record.dueDate,
                    record.endedDate,
                    record.hideAfterEnd.toString(),
                    record.outcome,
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
    appointments: List<Appointment> = emptyList(),
    appointmentQuestions: List<AppointmentQuestion> = emptyList(),
    displayName: String? = null,
    settings: BackupSettings? = null,
): String {
    val export = buildJsonObject {
        put("export_date", exportDate.toString())
        put("app", "Solene")
        put("version", appVersion)
        // The profile photo stays out of backups on purpose.
        displayName?.let { put("display_name", it) }
        settings?.let { put("settings", backupExportJson.encodeToJsonElement(BackupSettings.serializer(), it)) }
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
                        record.periodBackDate?.let { put("period_back_date", it) }
                        put("last_period_counted", record.lastPeriodCounted)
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
        if (appointments.isNotEmpty()) {
            putJsonArray("appointments") {
                appointments.forEach { appointment ->
                    addJsonObject {
                        put("id", appointment.id)
                        put("date", appointment.date)
                        appointment.timeMinutes?.let { put("time_minutes", it) }
                        put("title", appointment.title)
                        appointment.note?.let { put("note", it) }
                    }
                }
            }
        }
        if (appointmentQuestions.isNotEmpty()) {
            putJsonArray("appointment_questions") {
                appointmentQuestions.forEach { question ->
                    addJsonObject {
                        put("id", question.id)
                        put("text", question.text)
                        put("asked", question.asked)
                    }
                }
            }
        }
    }
    return prettyExportJson.encodeToString(JsonObject.serializer(), export)
}

@Serializable
data class BackupAppearance(
    val mode: String? = null,
    val style: String? = null,
    val contrast: String? = null,
    val pureBlack: Boolean? = null,
    val seed: Int? = null,
    val preset: String? = null,
    val custom: CustomPalette? = null,
    val shapeColor: String? = null,
    val shapeCustom: Int? = null,
)

@Serializable
data class BackupContractionAlertRule(
    val maxIntervalMinutes: Int,
    val minDurationSeconds: Int,
    val sustainedMinutes: Int,
)

/**
 * User settings and onboarding setup history saved in JSON backups.
 *
 * Excluded on purpose:
 * - app lock PIN hash, biometric flag, and attempt counters (a backup file shouldn't unlock the app)
 * - partner keys, pairing, share toggles, heads-up target, and snapshots (tied to this phone's keystore)
 * - simulated date, developer options, and partner preview state (device-local debug state)
 * - pregnancy preview undo copy, and the appointment preview file (device-local undo files)
 * - one-time seen/dismissed flags such as period_reminder_sent_for, wellbeing_dismissed_date, and partner_bluetooth_asked
 * - Health Connect import timestamps (hc_last_import_epoch_ms)
 * - profile photo (stays out of backups on purpose)
 */
@Serializable
data class BackupSettings(
    val version: Int = 1,
    val onboardingCompleted: Boolean? = null,
    val lastPeriodDate: String? = null,
    val priorCycleLengths: List<Int>? = null,
    val lastPeriodDailyScores: List<Int>? = null,
    val avgCycleLength: Int? = null,
    val avgPeriodLength: Int? = null,
    val typicalOvulationDay: Int? = null,
    val typicalLutealLength: Int? = null,
    val birthDate: String? = null,
    val heightCm: Int? = null,
    val weightKg: Float? = null,
    val nfpMethod: String? = null,
    val hormonalBirthControl: Boolean? = null,
    val trackingGoal: String? = null,
    val breastfeeding: Boolean? = null,
    val predictionPolicy: String? = null,
    val hiddenDayLogSections: List<String>? = null,
    val contractionAlertRule: BackupContractionAlertRule? = null,
    val exportFormat: String? = null,
    val pillReminderEnabled: Boolean? = null,
    val pillReminderTime: String? = null,
    val pillActiveDays: Int? = null,
    val pillBreakDays: Int? = null,
    val pillPackStart: String? = null,
    val pillTakenDates: List<String>? = null,
    val reminderEnabled: Boolean? = null,
    val reminderTime: String? = null,
    val periodReminderEnabled: Boolean? = null,
    val wellbeingCheckEnabled: Boolean? = null,
    val wellbeingCheckTime: String? = null,
    val stepGoal: Int? = null,
    val activeCalorieGoal: Int? = null,
    val wellbeingMultipliers: Map<String, Float>? = null,
    val healthConnectWritePeriods: Boolean? = null,
    val appearance: BackupAppearance? = null,
    val discreetNotifications: Boolean? = null,
    val hideAppContent: Boolean? = null,
    val allowScreenshots: Boolean? = null,
    val plainAppIcon: Boolean? = null,
    val partnerPeriodHeadsUp: Boolean? = null,
    val partnerHeadsUpDiscreet: Boolean? = null,
    val partnerOvernightSync: Boolean? = null,
    val bodyFrame: String? = null,
    val role: String? = null,
    val temperatureUnit: String? = null,
    val bodyUnit: String? = null,
    val birthControlMethod: String? = null,
    val patchReminderEnabled: Boolean? = null,
    val patchReminderTime: String? = null,
    val patchStart: String? = null,
    val ringReminderEnabled: Boolean? = null,
    val ringReminderTime: String? = null,
    val ringStart: String? = null,
    val shotReminderEnabled: Boolean? = null,
    val shotReminderTime: String? = null,
    val shotAnchor: String? = null,
    val shotIntervalWeeks: Int? = null,
    val implantReminderEnabled: Boolean? = null,
    val implantReminderTime: String? = null,
    val implantReplaceDate: String? = null,
    val iudReminderEnabled: Boolean? = null,
    val iudReminderTime: String? = null,
    val iudReplaceDate: String? = null,
    val birthControlDone: List<String>? = null,
    val temperatureReminderEnabled: Boolean? = null,
    val temperatureReminderTime: String? = null,
)

internal fun SettingsUiState.timeFor(target: TimePickerTarget): LocalTime = when (target) {
    TimePickerTarget.REMINDER -> reminderTime
    TimePickerTarget.WELLBEING -> wellbeingCheckTime
    TimePickerTarget.PILL -> pillReminderTime
    TimePickerTarget.PATCH -> patchReminderTime
    TimePickerTarget.RING -> ringReminderTime
    TimePickerTarget.SHOT -> shotReminderTime
    TimePickerTarget.IMPLANT -> implantReminderTime
    TimePickerTarget.IUD -> iudReminderTime
    TimePickerTarget.TEMPERATURE -> temperatureReminderTime
}

@StringRes
internal fun timePickerTitle(target: TimePickerTarget): Int = when (target) {
    TimePickerTarget.REMINDER -> R.string.settings_time_reminder
    TimePickerTarget.WELLBEING -> R.string.settings_time_check
    TimePickerTarget.PILL -> R.string.settings_time_pill
    TimePickerTarget.PATCH -> R.string.settings_time_patch
    TimePickerTarget.RING -> R.string.settings_time_ring
    TimePickerTarget.SHOT -> R.string.settings_time_shot
    TimePickerTarget.IMPLANT -> R.string.settings_time_implant
    TimePickerTarget.IUD -> R.string.settings_time_iud
    TimePickerTarget.TEMPERATURE -> R.string.settings_time_temperature
}

internal fun buildBackupSettings(
    profile: UserProfile,
    contractionAlertRule: ContractionAlertRule? = null,
    partnerPeriodHeadsUp: Boolean = false,
    partnerHeadsUpDiscreet: Boolean = false,
    role: PartnerRole = PartnerRole.TRACKER,
    partnerOvernightSync: Boolean = true,
): BackupSettings = BackupSettings(
    version = 1,
    onboardingCompleted = profile.onboardingCompleted,
    lastPeriodDate = profile.lastPeriodDate?.toString(),
    priorCycleLengths = profile.priorCycleLengths,
    lastPeriodDailyScores = profile.lastPeriodDailyScores,
    avgCycleLength = profile.averageCycleLength,
    avgPeriodLength = profile.averagePeriodLength,
    typicalOvulationDay = profile.typicalOvulationDay,
    typicalLutealLength = profile.typicalLutealLength,
    birthDate = profile.birthDate?.toString(),
    heightCm = profile.heightCm,
    weightKg = profile.weightKg,
    nfpMethod = profile.nfpMethod,
    hormonalBirthControl = profile.hormonalBirthControl,
    birthControlMethod = profile.birthControlMethod?.name,
    trackingGoal = profile.trackingGoal.name,
    breastfeeding = profile.breastfeeding,
    predictionPolicy = profile.predictionPolicy.name,
    hiddenDayLogSections = profile.hiddenDayLogSections.sorted(),
    contractionAlertRule = contractionAlertRule?.let {
        BackupContractionAlertRule(
            maxIntervalMinutes = it.maxIntervalMinutes,
            minDurationSeconds = it.minDurationSeconds,
            sustainedMinutes = it.sustainedMinutes,
        )
    },
    exportFormat = profile.exportFormat,
    pillReminderEnabled = profile.pillReminderEnabled,
    pillReminderTime = profile.pillReminderTime,
    pillActiveDays = profile.pillActiveDays,
    pillBreakDays = profile.pillBreakDays,
    pillPackStart = profile.pillPackStart?.toString(),
    pillTakenDates = profile.pillTakenDates.sorted(),
    reminderEnabled = profile.reminderEnabled,
    reminderTime = profile.reminderTime,
    periodReminderEnabled = profile.periodReminderEnabled,
    wellbeingCheckEnabled = profile.wellbeingCheckEnabled,
    wellbeingCheckTime = profile.wellbeingCheckTime,
    stepGoal = profile.stepGoal,
    activeCalorieGoal = profile.activeCalorieGoal,
    wellbeingMultipliers = profile.wellbeingMultipliers.entries
        .sortedBy { it.key.name }
        .associate { (phase, value) -> phase.name.lowercase(Locale.ROOT) to value },
    healthConnectWritePeriods = profile.healthConnectWritePeriods,
    appearance = BackupAppearance(
        mode = profile.appearance.mode.name,
        style = profile.appearance.style.name,
        contrast = profile.appearance.contrast.name,
        pureBlack = profile.appearance.pureBlack,
        seed = profile.appearance.seed,
        preset = profile.appearance.preset?.name,
        custom = profile.appearance.custom,
        shapeColor = profile.appearance.shapeColor.name,
        shapeCustom = profile.appearance.shapeCustom,
    ),
    discreetNotifications = profile.discreetNotifications,
    hideAppContent = profile.hideAppContent,
    allowScreenshots = profile.allowScreenshots,
    plainAppIcon = profile.plainAppIcon,
    partnerPeriodHeadsUp = partnerPeriodHeadsUp,
    partnerHeadsUpDiscreet = partnerHeadsUpDiscreet,
    partnerOvernightSync = partnerOvernightSync,
    bodyFrame = profile.bodyFrame.name,
    role = role.name,
    temperatureUnit = profile.temperatureUnit.name,
    bodyUnit = profile.bodyUnit.name,
    patchReminderEnabled = profile.patchReminderEnabled,
    patchReminderTime = profile.patchReminderTime,
    patchStart = profile.patchStart?.toString(),
    ringReminderEnabled = profile.ringReminderEnabled,
    ringReminderTime = profile.ringReminderTime,
    ringStart = profile.ringStart?.toString(),
    shotReminderEnabled = profile.shotReminderEnabled,
    shotReminderTime = profile.shotReminderTime,
    shotAnchor = profile.shotAnchor?.toString(),
    shotIntervalWeeks = profile.shotIntervalWeeks,
    implantReminderEnabled = profile.implantReminderEnabled,
    implantReminderTime = profile.implantReminderTime,
    implantReplaceDate = profile.implantReplaceDate?.toString(),
    iudReminderEnabled = profile.iudReminderEnabled,
    iudReminderTime = profile.iudReminderTime,
    iudReplaceDate = profile.iudReplaceDate?.toString(),
    birthControlDone = profile.birthControlDone.sorted(),
    temperatureReminderEnabled = profile.temperatureReminderEnabled,
    temperatureReminderTime = profile.temperatureReminderTime,
)

/** Writes only the settings present in [settings], leaving anything missing untouched on the phone. */
internal suspend fun restoreBackupSettings(
    settings: BackupSettings,
    userPrefs: UserPreferencesRepository,
    partnerStore: PartnerStore,
) {
    userPrefs.editPreferences { prefs ->
        settings.onboardingCompleted?.let { prefs[PreferenceKeys.ONBOARDING_COMPLETED] = it }
        settings.lastPeriodDate?.let { prefs[PreferenceKeys.LAST_PERIOD_DATE] = it }
        settings.priorCycleLengths?.let { prefs[PreferenceKeys.PRIOR_CYCLE_LENGTHS] = it.joinToString(",") }
        settings.lastPeriodDailyScores?.let { prefs[PreferenceKeys.LAST_PERIOD_DAILY_SCORES] = it.joinToString(",") }
        settings.avgCycleLength?.takeIf { it >= 0 }?.let { prefs[PreferenceKeys.AVG_CYCLE_LENGTH] = it }
        settings.avgPeriodLength?.takeIf { it >= 0 }?.let { prefs[PreferenceKeys.AVG_PERIOD_LENGTH] = it }
        settings.typicalOvulationDay?.let { prefs[PreferenceKeys.TYPICAL_OVULATION_DAY] = it }
        settings.typicalLutealLength?.let { prefs[PreferenceKeys.TYPICAL_LUTEAL_LENGTH] = it }
        settings.birthDate?.let { prefs[PreferenceKeys.BIRTH_DATE] = it }
        settings.heightCm?.let { prefs[PreferenceKeys.HEIGHT_CM] = it }
        settings.weightKg?.let { prefs[PreferenceKeys.WEIGHT_KG] = it }
        settings.nfpMethod?.let { prefs[PreferenceKeys.NFP_METHOD] = it }
        val restoredMethod = storedBirthControlMethod(settings.birthControlMethod)
        if (restoredMethod != null) {
            prefs[PreferenceKeys.BIRTH_CONTROL_METHOD] = restoredMethod.name
            prefs[PreferenceKeys.HORMONAL_BIRTH_CONTROL] = restoredMethod.hidesFertility()
        } else if (settings.birthControlMethod == null) {
            settings.hormonalBirthControl?.let {
                prefs[PreferenceKeys.HORMONAL_BIRTH_CONTROL] = it
                // A backup from before there was a method to pick. The phone's method would win over its switch.
                prefs.remove(PreferenceKeys.BIRTH_CONTROL_METHOD)
            }
        }
        settings.trackingGoal?.toEnumIgnoreCase<TrackingGoal>()?.let { prefs[PreferenceKeys.TRACKING_GOAL] = it.name }
        settings.breastfeeding?.let { prefs[PreferenceKeys.BREASTFEEDING] = it }
        settings.predictionPolicy?.toEnumIgnoreCase<PredictionPolicy>()?.let {
            prefs[PreferenceKeys.PREDICTION_POLICY] = it.name
        }
        settings.hiddenDayLogSections?.let { prefs[PreferenceKeys.HIDDEN_DAY_LOG_SECTIONS] = it.toSet() }
        settings.contractionAlertRule?.let { rule ->
            prefs[PreferenceKeys.CONTRACTION_ALERT_RULE] = plainPrefsJson.encodeToString(
                ContractionAlertRule(
                    maxIntervalMinutes = rule.maxIntervalMinutes,
                    minDurationSeconds = rule.minDurationSeconds,
                    sustainedMinutes = rule.sustainedMinutes,
                ),
            )
        }
        settings.exportFormat?.let { prefs[PreferenceKeys.EXPORT_FORMAT] = it }
        settings.pillReminderEnabled?.let { prefs[PreferenceKeys.PILL_REMINDER_ENABLED] = it }
        settings.pillReminderTime?.let { prefs[PreferenceKeys.PILL_REMINDER_TIME] = it }
        settings.pillActiveDays?.takeIf { it in 1..99 }?.let { prefs[PreferenceKeys.PILL_ACTIVE_DAYS] = it }
        settings.pillBreakDays?.takeIf { it in 0..99 }?.let { prefs[PreferenceKeys.PILL_BREAK_DAYS] = it }
        settings.pillPackStart?.let { prefs[PreferenceKeys.PILL_PACK_START] = it }
        // The pill log is history, not a setting, so doses logged since the backup stay.
        settings.pillTakenDates?.let {
            prefs[PreferenceKeys.PILL_TAKEN_DATES] = prefs[PreferenceKeys.PILL_TAKEN_DATES].orEmpty() + it
        }
        settings.patchReminderEnabled?.let { prefs[PreferenceKeys.PATCH_REMINDER_ENABLED] = it }
        settings.patchReminderTime?.let { prefs[PreferenceKeys.PATCH_REMINDER_TIME] = it }
        settings.patchStart?.let { prefs[PreferenceKeys.PATCH_START] = it }
        settings.ringReminderEnabled?.let { prefs[PreferenceKeys.RING_REMINDER_ENABLED] = it }
        settings.ringReminderTime?.let { prefs[PreferenceKeys.RING_REMINDER_TIME] = it }
        settings.ringStart?.let { prefs[PreferenceKeys.RING_START] = it }
        settings.shotReminderEnabled?.let { prefs[PreferenceKeys.SHOT_REMINDER_ENABLED] = it }
        settings.shotReminderTime?.let { prefs[PreferenceKeys.SHOT_REMINDER_TIME] = it }
        settings.shotAnchor?.let { prefs[PreferenceKeys.SHOT_ANCHOR] = it }
        settings.shotIntervalWeeks?.takeIf { it in SHOT_WEEK_RANGE }?.let {
            prefs[PreferenceKeys.SHOT_INTERVAL_WEEKS] = it
        }
        settings.implantReminderEnabled?.let { prefs[PreferenceKeys.IMPLANT_REMINDER_ENABLED] = it }
        settings.implantReminderTime?.let { prefs[PreferenceKeys.IMPLANT_REMINDER_TIME] = it }
        settings.implantReplaceDate?.let { prefs[PreferenceKeys.IMPLANT_REPLACE_DATE] = it }
        settings.iudReminderEnabled?.let { prefs[PreferenceKeys.IUD_REMINDER_ENABLED] = it }
        settings.iudReminderTime?.let { prefs[PreferenceKeys.IUD_REMINDER_TIME] = it }
        settings.iudReplaceDate?.let { prefs[PreferenceKeys.IUD_REPLACE_DATE] = it }
        settings.birthControlDone?.let {
            prefs[PreferenceKeys.BIRTH_CONTROL_DONE] = prefs[PreferenceKeys.BIRTH_CONTROL_DONE].orEmpty() + it
        }
        settings.temperatureReminderEnabled?.let { prefs[PreferenceKeys.TEMPERATURE_REMINDER_ENABLED] = it }
        settings.temperatureReminderTime?.let { prefs[PreferenceKeys.TEMPERATURE_REMINDER_TIME] = it }
        settings.reminderEnabled?.let { prefs[PreferenceKeys.REMINDER_ENABLED] = it }
        settings.reminderTime?.let { prefs[PreferenceKeys.REMINDER_TIME] = it }
        settings.periodReminderEnabled?.let { prefs[PreferenceKeys.PERIOD_REMINDER_ENABLED] = it }
        settings.wellbeingCheckEnabled?.let { prefs[PreferenceKeys.WELLBEING_CHECK_ENABLED] = it }
        settings.wellbeingCheckTime?.let { prefs[PreferenceKeys.WELLBEING_CHECK_TIME] = it }
        settings.stepGoal?.let {
            if (it > 0) prefs[PreferenceKeys.STEP_GOAL] = it else prefs.remove(PreferenceKeys.STEP_GOAL)
        }
        settings.activeCalorieGoal?.let {
            if (it > 0) prefs[PreferenceKeys.ACTIVE_CALORIE_GOAL] = it else prefs.remove(PreferenceKeys.ACTIVE_CALORIE_GOAL)
        }
        settings.wellbeingMultipliers?.let { multipliers ->
            val parsed = multipliers.entries.mapNotNull { (key, value) ->
                val phase = WellbeingPhase.entries.firstOrNull { it.name.equals(key, ignoreCase = true) }
                    ?: return@mapNotNull null
                if (!value.isFinite() || value <= 0f) return@mapNotNull null
                phase to value
            }.toMap()
            WellbeingPhase.entries.forEach { phase ->
                val value = parsed[phase]
                if (value != null) prefs[PreferenceKeys.multiplier(phase)] = value
                else prefs.remove(PreferenceKeys.multiplier(phase))
            }
        }
        settings.healthConnectWritePeriods?.let { prefs[PreferenceKeys.HEALTH_CONNECT_WRITE_PERIODS] = it }
        settings.appearance?.let { appearance ->
            appearance.mode?.toEnumIgnoreCase<ThemeMode>()?.let { prefs[PreferenceKeys.THEME_MODE] = it.name }
            appearance.style?.toEnumIgnoreCase<PaletteStyle>()?.takeIf { it in ColorPacks }?.let {
                prefs[PreferenceKeys.PALETTE_STYLE] = it.name
            }
            appearance.contrast?.toEnumIgnoreCase<ThemeContrast>()?.let {
                prefs[PreferenceKeys.THEME_CONTRAST] = it.name
            }
            appearance.pureBlack?.let { prefs[PreferenceKeys.PURE_BLACK] = it }
            // The export leaves out a seed or theme that wasn't set, so missing means none.
            // A theme this version doesn't know leaves the current one alone.
            if (appearance.seed == null) prefs.remove(PreferenceKeys.THEME_SEED)
            else prefs[PreferenceKeys.THEME_SEED] = appearance.seed
            if (appearance.preset == null) prefs.remove(PreferenceKeys.THEME_PRESET)
            else appearance.preset.toEnumIgnoreCase<ThemePreset>()?.let { prefs[PreferenceKeys.THEME_PRESET] = it.name }
            appearance.custom?.let { prefs[PreferenceKeys.CUSTOM_PALETTE] = plainPrefsJson.encodeToString(it) }
            appearance.shapeColor?.toEnumIgnoreCase<ShapeColor>()?.let {
                prefs[PreferenceKeys.SHAPE_COLOR] = it.name
            }
            appearance.shapeCustom?.let { prefs[PreferenceKeys.SHAPE_CUSTOM] = it }
        }
        settings.discreetNotifications?.let { prefs[PreferenceKeys.DISCREET_NOTIFICATIONS] = it }
        settings.hideAppContent?.let { prefs[PreferenceKeys.HIDE_APP_CONTENT] = it }
        settings.allowScreenshots?.let { prefs[PreferenceKeys.ALLOW_SCREENSHOTS] = it }
        settings.plainAppIcon?.let { prefs[PreferenceKeys.PLAIN_APP_ICON] = it }
        settings.partnerPeriodHeadsUp?.let { prefs[PARTNER_PERIOD_HEADS_UP] = it }
        settings.partnerHeadsUpDiscreet?.let { prefs[PARTNER_HEADS_UP_DISCREET] = it }
        settings.bodyFrame?.toEnumIgnoreCase<BodyFrame>()?.let { prefs[PreferenceKeys.BODY_FRAME] = it.name }
        settings.temperatureUnit?.toEnumIgnoreCase<TemperatureUnit>()?.let {
            prefs[PreferenceKeys.TEMPERATURE_UNIT] = it.name
        }
        settings.bodyUnit?.toEnumIgnoreCase<BodyUnit>()?.let { prefs[PreferenceKeys.BODY_UNIT] = it.name }
    }
    settings.role?.toEnumIgnoreCase<PartnerRole>()?.let { partnerStore.setRole(it) }
    settings.partnerOvernightSync?.let { partnerStore.setOvernight(it) }
}

internal sealed interface IncomingFile {
    data class Encrypted(val raw: String) : IncomingFile
    data class Solene(val backup: BackupParseResult.Success) : IncomingFile
    data class RestoreFailed(@StringRes val messageRes: Int, val detail: String? = null) : IncomingFile
    data class FromApp(val import: AppImport) : IncomingFile
    data class Notice(@StringRes val messageRes: Int, val detail: String? = null) : IncomingFile
}

internal fun readBackupFile(raw: String): IncomingFile {
    if (BackupCrypto.isEncryptedBackup(raw)) return IncomingFile.Encrypted(raw)
    return when (val result = parseJsonBackup(raw)) {
        is BackupParseResult.Success -> IncomingFile.Solene(result)
        is BackupParseResult.Error -> IncomingFile.RestoreFailed(result.messageRes, result.detail)
    }
}

/** Import picker: a Solene backup (locked or not), otherwise drip, Clue or Flo. */
internal fun readImportFile(raw: String): IncomingFile {
    if (BackupCrypto.isEncryptedBackup(raw)) return IncomingFile.Encrypted(raw)
    val backup = parseJsonBackup(raw)
    if (backup is BackupParseResult.Success) return IncomingFile.Solene(backup)
    val import = parseOtherAppExport(raw)
    return when {
        import == null -> IncomingFile.Notice(R.string.settings_import_unknown)
        import.days.isEmpty() && !import.hasPregnancyData ->
            IncomingFile.Notice(R.string.settings_import_empty, import.source)
        else -> IncomingFile.FromApp(import)
    }
}

/** Drops every in-progress restore or import dialog, then shows [file]. */
internal fun SettingsUiState.withIncoming(file: IncomingFile): SettingsUiState {
    val cleared = copy(
        pendingRestore = null,
        restoreError = null,
        pendingEncryptedBackup = null,
        encryptedBackupError = null,
        unlockingBackup = false,
        pendingAppImport = null,
        appImportMessage = null,
    )
    return when (file) {
        is IncomingFile.Encrypted -> cleared.copy(pendingEncryptedBackup = file.raw)
        is IncomingFile.Solene -> cleared.copy(pendingRestore = file.backup)
        is IncomingFile.RestoreFailed -> cleared.copy(restoreError = ShownText(res = file.messageRes, arg = file.detail))
        is IncomingFile.FromApp -> cleared.copy(pendingAppImport = file.import)
        is IncomingFile.Notice -> cleared.copy(appImportMessage = ShownText(res = file.messageRes, arg = file.detail))
    }
}

sealed interface BackupParseResult {
    data class Success(
        val days: List<CycleDay>,
        val pregnancies: List<PregnancyRecord> = emptyList(),
        val contractionSessions: List<ContractionSession> = emptyList(),
        val kickSessions: List<KickSession> = emptyList(),
        val displayName: String? = null,
        val settings: BackupSettings? = null,
        val appointments: List<Appointment> = emptyList(),
        val appointmentQuestions: List<AppointmentQuestion> = emptyList(),
    ) : BackupParseResult
    data class Error(@StringRes val messageRes: Int, val detail: String? = null) : BackupParseResult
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
    val appointments: List<Appointment> = emptyList(),
    @SerialName("appointment_questions") val appointmentQuestions: List<AppointmentQuestion> = emptyList(),
    @SerialName("display_name") val displayName: String? = null,
    val settings: BackupSettings? = null,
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
    val text = raw.removePrefix("\uFEFF").trim()
    // A locked file can also carry plaintext days. Never restore those.
    if ("soleneEncryptedBackup" in text && BackupCrypto.isEncryptedBackup(text)) {
        return BackupParseResult.Error(R.string.settings_backup_locked)
    }
    val root = runCatching { backupImportJson.decodeFromString<JsonBackupRoot>(text) }.getOrNull()
        ?: return BackupParseResult.Error(R.string.settings_backup_not_json)
    if (!root.app.equals("Solene", ignoreCase = true) || root.cycleDays == null) {
        return BackupParseResult.Error(R.string.settings_backup_not_solene)
    }
    val parsedDays = root.cycleDays.map { dto ->
        val date = runCatching { LocalDate.parse(dto.date) }.getOrNull()
            ?: return BackupParseResult.Error(R.string.settings_backup_bad_date, dto.date)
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
        listOfNotNull(record.lastPeriodDate, record.dueDate, record.endedDate, record.periodBackDate).forEach { date ->
            if (runCatching { LocalDate.parse(date) }.isFailure) {
                return BackupParseResult.Error(R.string.settings_backup_bad_date, date)
            }
        }
    }
    root.appointments.forEach { appointment ->
        if (runCatching { LocalDate.parse(appointment.date) }.isFailure) {
            return BackupParseResult.Error(R.string.settings_backup_bad_date, appointment.date)
        }
    }
    root.settings?.let { settings ->
        listOfNotNull(settings.lastPeriodDate, settings.birthDate, settings.pillPackStart)
            .plus(settings.pillTakenDates.orEmpty())
            .forEach { date ->
                if (runCatching { LocalDate.parse(date) }.isFailure) {
                    return BackupParseResult.Error(R.string.settings_backup_bad_date, date)
                }
            }
    }
    if (validDays.isEmpty() && root.pregnancies.isEmpty() && root.settings == null) {
        return BackupParseResult.Error(R.string.settings_backup_no_days)
    }
    return BackupParseResult.Success(
        validDays,
        root.pregnancies,
        root.contractionSessions,
        root.kickSessions,
        cleanDisplayName(root.displayName),
        root.settings,
        root.appointments.mapNotNull { Appointments.normalize(it) },
        root.appointmentQuestions.mapNotNull { Appointments.normalize(it) },
    )
}

private fun JsonElement?.toMoodStrings(): List<String> = when (this) {
    is JsonArray -> mapNotNull { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content }
    is JsonPrimitive -> if (isString) listOf(content) else emptyList()
    else -> emptyList()
}

private inline fun <reified T : Enum<T>> String?.toEnumIgnoreCase(): T? =
    this?.let { value -> enumValues<T>().firstOrNull { it.name.equals(value, ignoreCase = true) } }
