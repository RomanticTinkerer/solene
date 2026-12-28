package com.solene.app.ui.settings

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import com.solene.app.R
import androidx.lifecycle.viewModelScope
import com.solene.app.data.applock.AppLockSession
import com.solene.app.data.applock.AppLockStore
import com.solene.app.data.backup.AutoBackup
import com.solene.app.data.backup.AutoBackupSettings
import com.solene.app.data.backup.AutoBackupStore
import com.solene.app.data.backup.BackupCrypto
import com.solene.app.data.datastore.PERIOD_REMINDER_DEFAULT_DAYS
import com.solene.app.data.datastore.PreferenceKeys
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.ui.partner.PartnerInbox
import com.solene.app.data.fertility.FertilitySigns
import com.solene.app.data.healthconnect.HealthConnectAvailability
import com.solene.app.data.healthconnect.HealthConnectRepository
import com.solene.app.data.importers.AppImport
import com.solene.app.data.importers.addMissingPregnancyData
import com.solene.app.data.importers.appImportResult
import com.solene.app.data.importers.parseOtherAppExport
import com.solene.app.data.partner.PartnerStore
import com.solene.app.data.partner.PartnerSyncLog
import com.solene.app.data.prediction.PredictionInternals
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.domain.model.BirthControlMethod
import com.solene.app.domain.model.BodyUnit
import com.solene.app.domain.model.SHOT_WEEK_RANGE
import com.solene.app.domain.model.TemperatureUnit
import com.solene.app.domain.model.TrackingGoal
import com.solene.app.domain.model.WeekStart
import com.solene.app.domain.repository.CycleRepository
import com.solene.app.notifications.ReminderNotifications
import com.solene.app.notifications.ReminderScheduler
import com.solene.app.notifications.ReminderTime
import com.solene.app.notifications.WellbeingPhase
import com.solene.app.notifications.nextMethodReminder
import com.solene.app.notifications.nextPillReminder
import com.solene.app.notifications.pillPackDay
import com.solene.app.notifications.pillStatusText
import com.solene.app.ui.log.DayLogSection
import com.solene.app.widget.CycleWidgetProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.update
import com.solene.app.notifications.RING_BREAK_DAYS
import com.solene.app.notifications.RING_ACTIVE_DAYS
import com.solene.app.notifications.PATCH_BREAK_DAYS
import com.solene.app.notifications.PATCH_ACTIVE_DAYS
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.Period
import java.time.ZonedDateTime
import kotlin.math.roundToInt
import javax.inject.Inject

enum class TimePickerTarget {
    REMINDER,
    PERIOD,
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
    /** The stored settings have come in at least once. */
    val loaded: Boolean = false,
    val remindersPausedUntil: LocalDate? = null,
    val dailyReminderEnabled: Boolean = false,
    val periodReminderEnabled: Boolean = false,
    val periodReminderTime: LocalTime = ReminderTime.DEFAULT,
    val periodReminderDays: Int = PERIOD_REMINDER_DEFAULT_DAYS,
    val fertileReminderEnabled: Boolean = false,
    /** Solene shows fertile days: not hidden by birth control, and she wants them. */
    val showsFertileDays: Boolean = false,
    val plainAppIcon: Boolean = true,
    val wellbeingCheckEnabled: Boolean = false,
    val wellbeingCheckTime: LocalTime = ReminderTime.WELLBEING_DEFAULT,
    val discreetNotifications: Boolean = true,
    val stepGoalInput: String = "",
    val calorieGoalInput: String = "",
    val phaseMultipliers: Map<WellbeingPhase, Float> = emptyMap(),
    val lastBackupDate: LocalDate? = null,
    val autoBackup: AutoBackupSettings = AutoBackupSettings(),
    val reminderTime: LocalTime = ReminderTime.DEFAULT,
    val timePickerTarget: TimePickerTarget? = null,
    val fertilitySigns: FertilitySigns = FertilitySigns.MUCUS,
    val temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    val bodyUnit: BodyUnit = BodyUnit.METRIC,
    val weekStart: WeekStart = WeekStart.PHONE,
    val blockScreenshots: Boolean = false,
    val appLockOn: Boolean = false,
    val healthConnectWritePeriods: Boolean = false,
    val hiddenDayLogSections: Set<String> = emptySet(),
    val birthControlMethod: BirthControlMethod? = BirthControlMethod.NONE,
    val hormonalBirthControl: Boolean = false,
    val trackingGoal: TrackingGoal = TrackingGoal.CYCLE,
    val usualLengths: UsualLengths = UsualLengths(),
    val typicalOvulationDay: Int? = null,
    val typicalLutealLength: Int? = null,
    val appVersion: String = "",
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
    // Import from another app
    val pendingAppImport: AppImport? = null,
    val appImportMessage: ShownText? = null,
    val nextBirthControlReminder: ZonedDateTime? = null,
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
    /** The method whose saved start is a whole round or more ago, while "Is this still right?" shows. */
    val rhythmCheck: BirthControlMethod? = null,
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

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val userPrefs: UserPreferencesRepository,
    private val cycleRepository: CycleRepository,
    private val reminderNotifications: ReminderNotifications,
    private val clock: Clock,
    private val healthConnect: HealthConnectRepository,
    private val partnerStore: PartnerStore,
    private val reminderScheduler: ReminderScheduler,
    private val backupMaker: BackupMaker,
    private val autoBackup: AutoBackup,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SettingsUiState(today = LocalDate.now(clock), appVersion = appContext.appVersion()),
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    /** Only worked out while the developer page shows it. */
    val predictionInternals: StateFlow<PredictionInternals?> = cycleRepository.updates
        .map { cycleRepository.getPredictionInternals() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Lives here so turning the phone doesn't empty the fields. */
    internal val passphrase = PassphraseDraft()

    /** The reminder to turn on once Android allows notifications. Here, so a turn of the phone keeps it. */
    internal var afterNotificationPermission: (() -> Unit)? = null

    private var versionTapCount = 0
    private var feedbackSequence = 0
    private var hasLoadedProfile = false
    private val resumeTick = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            cycleRepository.updates.collect {
                val lengths = usualLengths(userPrefs.userProfile.first(), cycleRepository.getCycleStats())
                val fertileDays = cycleRepository.getFertilityStatus().fertilityTracked
                _uiState.update { it.copy(usualLengths = lengths, showsFertileDays = fertileDays) }
            }
        }
        viewModelScope.launch {
            autoBackup.store.settings.collect { settings -> _uiState.update { it.copy(autoBackup = settings) } }
        }
        viewModelScope.launch {
            AppLockStore(appContext).settings.collect { lock -> _uiState.update { it.copy(appLockOn = lock.enabled) } }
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
                // Only on while Solene may write too: a restore or a permission taken away in Health Connect leaves the flag on.
                val writesPeriods = profile.healthConnectWritePeriods && healthConnect.hasMenstruationWritePermission()
                val today = LocalDate.now(clock)
                val active = profile.activePregnancy
                val due = PregnancyDates.parseDate(active?.dueDate)
                val ageText = due?.let { PregnancyDates.gestationalAge(it, today)?.format() }
                _uiState.value = _uiState.value.copy(
                    loaded = true,
                    // Reminders go by the real date.
                    remindersPausedUntil = profile.remindersPausedUntil(LocalDate.now()),
                    dailyReminderEnabled = profile.reminderEnabled,
                    periodReminderEnabled = profile.periodReminderEnabled,
                    periodReminderTime = ReminderTime.parse(profile.periodReminderTime),
                    periodReminderDays = profile.periodReminderDays,
                    fertileReminderEnabled = profile.fertileReminderEnabled,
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
                    fertilitySigns = FertilitySigns.fromSetting(profile.nfpMethod),
                    temperatureUnit = profile.temperatureUnit,
                    bodyUnit = profile.bodyUnit,
                    weekStart = profile.weekStart,
                    lastBackupDate = profile.lastBackupDate,
                    blockScreenshots = profile.blockScreenshots,
                    healthConnectWritePeriods = writesPeriods,
                    hiddenDayLogSections = profile.hiddenDayLogSections,
                    birthControlMethod = profile.birthControlMethod,
                    hormonalBirthControl = profile.hormonalBirthControl,
                    trackingGoal = profile.trackingGoal,
                    typicalOvulationDay = profile.typicalOvulationDay,
                    typicalLutealLength = profile.typicalLutealLength,
                    developerOptionsEnabled = profile.developerOptionsEnabled,
                    simulatedDate = profile.simulatedDate,
                    today = today,
                    activePregnancy = active,
                    activePregnancyAgeText = ageText,
                    activePregnancyDueDate = due,
                    lastPeriodDateForStart = profile.lastPeriodDate,
                    priorCycleLengths = profile.priorCycleLengths,
                    nextBirthControlReminder = ZonedDateTime.now().let { now ->
                        when (profile.birthControlMethod) {
                            null, BirthControlMethod.PILL -> nextPillReminder(profile, now)
                            else -> nextMethodReminder(profile, now)
                        }
                    },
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

    /** Null turns them back on. */
    fun pauseReminders(length: Period?) {
        viewModelScope.launch { userPrefs.updateReminderPause(length?.let { LocalDate.now().plus(it) }) }
    }

    fun setDailyReminder(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(dailyReminderEnabled = enabled)
        viewModelScope.launch {
            userPrefs.updateReminder(enabled, ReminderTime.format(_uiState.value.reminderTime))
        }
    }

    fun setPeriodReminder(enabled: Boolean) = savePeriodReminder(_uiState.value.copy(periodReminderEnabled = enabled))

    fun setPeriodReminderDays(days: Int) = savePeriodReminder(_uiState.value.copy(periodReminderDays = days))

    private fun savePeriodReminder(state: SettingsUiState) {
        _uiState.value = state
        viewModelScope.launch {
            userPrefs.updatePeriodReminder(
                state.periodReminderEnabled,
                ReminderTime.format(state.periodReminderTime),
                state.periodReminderDays,
            )
        }
    }

    fun setFertileReminder(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(fertileReminderEnabled = enabled)
        viewModelScope.launch { userPrefs.updateFertileReminder(enabled) }
    }

    /** Turning it on starts the pack today unless a start date is already saved. */
    fun setPillReminder(enabled: Boolean) {
        val state = _uiState.value
        if (!enabled) reminderNotifications.cancelPillReminder()
        savePill(state.copy(pillReminderEnabled = enabled, pillPackStart = state.pillPackStart ?: LocalDate.now(clock)))
        if (enabled) checkRhythm(BirthControlMethod.PILL)
    }

    /** Works out again what depends on the date. */
    fun refreshToday() {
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

    fun setBlockScreenshots(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(blockScreenshots = enabled)
        viewModelScope.launch { userPrefs.updateBlockScreenshots(enabled) }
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

    fun turnOnAutoBackup(folder: Uri, weekly: Boolean, passphrase: String) =
        changeAutoBackup { turnOn(folder, weekly, passphrase) }

    fun changeAutoBackupFolder(folder: Uri) = changeAutoBackup { changeFolder(folder) }

    fun setAutoBackupPassphrase(passphrase: String) = changeAutoBackup { setPassphrase(passphrase) }

    fun setAutoBackupWeekly(weekly: Boolean) = changeAutoBackup { setWeekly(weekly) }

    fun retryAutoBackup() = changeAutoBackup { }

    fun turnOffAutoBackup() = changeAutoBackup {
        turnOff()
        reminderNotifications.cancelBackupFailed()
    }

    /** Makes the change, then a backup right away if one is due, so she sees at once whether it works. */
    private fun changeAutoBackup(change: suspend AutoBackupStore.() -> Unit) {
        launchToTheEnd {
            if (runCatching { autoBackup.store.change() }.isSuccess) {
                autoBackup.run()
            } else {
                toast(R.string.settings_auto_backup_not_changed)
            }
        }
    }

    /** Hands the backup to [write], which runs on the IO dispatcher. Nothing is written if it can't be locked. */
    fun backUpNow(passphrase: String, write: (String) -> Unit) {
        launchToTheEnd {
            val json = backupMaker.make().json
            val data = runCatching { lockBackup(json, passphrase) }.getOrNull()
            if (data == null) {
                toast(R.string.settings_toast_encrypt_failed)
                return@launchToTheEnd
            }
            val saved = runCatching { withContext(Dispatchers.IO) { write(data) } }.isSuccess
            if (saved) runCatching { userPrefs.markBackedUp() }
            toast(if (saved) R.string.settings_toast_backup_saved else R.string.settings_toast_backup_failed)
        }
    }

    fun exportCsv(write: (String) -> Unit) {
        launchToTheEnd {
            cycleRepository.updates.first()
            val csv = buildCsvExport(
                cycleRepository.getLoggedDays(),
                userPrefs.realPregnancyRecords(),
                userPrefs.contractionSessions.first(),
                userPrefs.kickSessions.first(),
            )
            val saved = runCatching { withContext(Dispatchers.IO) { write(csv) } }.isSuccess
            toast(if (saved) R.string.settings_toast_csv_saved else R.string.settings_toast_csv_failed)
        }
    }

    private fun toast(@StringRes message: Int) = toast(appContext.getString(message))

    /** Not part of the page's state, because by now she may be on another page. */
    private fun toast(message: String) {
        Toast.makeText(appContext, message, Toast.LENGTH_LONG).show()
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
            TimePickerTarget.PERIOD -> savePeriodReminder(
                _uiState.value.copy(periodReminderTime = time, timePickerTarget = null),
            )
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
        checkRhythm(method)
    }

    /** The saved start of [method]'s reminder and the days in one round, while that reminder is on. */
    private fun SettingsUiState.rhythm(method: BirthControlMethod): Pair<LocalDate, Int>? = when (method) {
        BirthControlMethod.PILL -> pillPackStart?.takeIf { pillReminderEnabled }?.let { it to pillActiveDays + pillBreakDays }
        BirthControlMethod.PATCH -> patchStart?.takeIf { patchReminderEnabled }?.let { it to PATCH_ACTIVE_DAYS + PATCH_BREAK_DAYS }
        BirthControlMethod.RING -> ringStart?.takeIf { ringReminderEnabled }?.let { it to RING_ACTIVE_DAYS + RING_BREAK_DAYS }
        BirthControlMethod.SHOT -> shotAnchor?.takeIf { shotReminderEnabled }?.let { it to shotIntervalWeeks * 7 }
        else -> null
    }

    /** Asks "Is this still right?" when the reminder comes back with a start a whole round or more ago. */
    private fun checkRhythm(method: BirthControlMethod) {
        val state = _uiState.value
        val (start, length) = state.rhythm(method) ?: return
        if (state.activePregnancy == null && length > 0 && ChronoUnit.DAYS.between(start, LocalDate.now(clock)) >= length) {
            _uiState.update { it.copy(rhythmCheck = method) }
        }
    }

    /** "Yes": the rhythm stays as it is, and the start moves up to this round, so it isn't asked again in it. */
    fun keepRhythm() {
        val state = _uiState.value
        val method = state.rhythmCheck ?: return
        dismissRhythmCheck()
        val (start, length) = state.rhythm(method) ?: return
        val days = ChronoUnit.DAYS.between(start, LocalDate.now(clock))
        if (length <= 0 || days < length) return
        val moved = start.plusDays(days / length * length)
        when (method) {
            BirthControlMethod.PILL -> setPillPackStart(moved)
            BirthControlMethod.PATCH -> setPatchStart(moved)
            BirthControlMethod.RING -> setRingStart(moved)
            BirthControlMethod.SHOT -> setShotAnchor(moved)
            else -> Unit
        }
    }

    fun dismissRhythmCheck() = _uiState.update { it.copy(rhythmCheck = null) }

    fun setPatchReminder(enabled: Boolean) {
        val state = _uiState.value
        if (!enabled) reminderNotifications.cancelMethodReminder()
        savePatch(state.copy(patchReminderEnabled = enabled, patchStart = state.patchStart ?: LocalDate.now(clock)))
        if (enabled) checkRhythm(BirthControlMethod.PATCH)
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
        if (enabled) checkRhythm(BirthControlMethod.RING)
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
        if (enabled) checkRhythm(BirthControlMethod.SHOT)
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

    fun setUsualLengths(cycle: Int, period: Int) {
        viewModelScope.launch { userPrefs.updateCyclePreferences(cycle, period) }
    }

    fun setTypicalTiming(ovulationDay: Int?, lutealLength: Int?) {
        viewModelScope.launch { userPrefs.updateTypicalTiming(ovulationDay, lutealLength) }
    }

    fun setFertilitySigns(signs: FertilitySigns) {
        _uiState.value = _uiState.value.copy(fertilitySigns = signs)
        viewModelScope.launch { userPrefs.updateNfpMethod(signs.label) }
    }

    fun setTemperatureUnit(unit: TemperatureUnit) {
        _uiState.value = _uiState.value.copy(temperatureUnit = unit)
        viewModelScope.launch { userPrefs.updateTemperatureUnit(unit) }
    }

    fun setBodyUnit(unit: BodyUnit) {
        _uiState.value = _uiState.value.copy(bodyUnit = unit)
        viewModelScope.launch { userPrefs.updateBodyUnit(unit) }
    }

    fun setWeekStart(weekStart: WeekStart) {
        _uiState.value = _uiState.value.copy(weekStart = weekStart)
        viewModelScope.launch { userPrefs.updateWeekStart(weekStart) }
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

    /** [onDone] runs after the last write, since leaving the page would cancel the rest. */
    fun disableDeveloperOptions(onDone: () -> Unit) {
        versionTapCount = 0
        _uiState.value = _uiState.value.copy(developerOptionsEnabled = false)
        viewModelScope.launch {
            userPrefs.updateDeveloperOptions(false)
            partnerStore.clearPreview()
            onDone()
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
        launchToTheEnd {
            when (action) {
                DevDataAction.DEMO -> {
                    val today = LocalDate.now(clock)
                    userPrefs.updateOnboardingCycleData(
                        lastPeriodDate = DemoCycles.currentStart(today),
                        priorCycleLengths = emptyList(),
                        loggedDays = DemoCycles.days(today),
                    )
                    toast(R.string.settings_toast_demo_loaded)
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
        launchToTheEnd {
            // Ending it later would write over the restored pregnancies.
            if (!userPrefs.endPregnancyPreview()) {
                toast(R.string.settings_toast_end_preview)
                return@launchToTheEnd
            }
            // Days before settings: the setup guess they replace is worked out from the profile on this phone.
            val saved = cycleRepository.restoreCycleDays(backup.days)
            backup.settings?.let { restoreBackupSettings(it, userPrefs, partnerStore) }
            userPrefs.restorePregnancyData(
                backup.pregnancies,
                backup.contractionSessions,
                backup.kickSessions,
                backup.appointments,
                backup.appointmentQuestions,
            )
            backup.displayName?.let { userPrefs.updateDisplayName(it) }
            // A backup brings everything, so setup is done when it was restored from there.
            userPrefs.markOnboardingCompleted()
            if (backup.settings != null) {
                reminderScheduler.reschedule()
                CycleWidgetProvider.requestUpdate(appContext)
                if (restoredRemindersOn()) RestoredReminders.ask = true
            }
            val counted = restoreSummary(saved, backup.pregnancies.size).text(appContext.resources)
            val summary = when {
                backup.settings == null -> counted
                saved == 0 && backup.pregnancies.isEmpty() -> appContext.getString(R.string.settings_restored_settings)
                else -> appContext.getString(R.string.settings_restored_and_settings, counted)
            }
            toast(appContext.getString(R.string.settings_toast_restored, summary))
        }
    }

    /** The same count as [remindersOn], read straight from what the restore just saved. */
    private suspend fun restoredRemindersOn(): Boolean {
        val p = userPrefs.userProfile.first()
        return SettingsUiState(
            today = LocalDate.now(clock),
            activePregnancy = p.activePregnancy,
            dailyReminderEnabled = p.reminderEnabled,
            periodReminderEnabled = p.periodReminderEnabled,
            fertileReminderEnabled = p.fertileReminderEnabled,
            showsFertileDays = cycleRepository.getFertilityStatus().fertilityTracked,
            wellbeingCheckEnabled = p.wellbeingCheckEnabled,
            temperatureReminderEnabled = p.temperatureReminderEnabled,
            birthControlMethod = p.birthControlMethod,
            pillReminderEnabled = p.pillReminderEnabled,
            patchReminderEnabled = p.patchReminderEnabled,
            ringReminderEnabled = p.ringReminderEnabled,
            shotReminderEnabled = p.shotReminderEnabled,
            implantReminderEnabled = p.implantReminderEnabled,
            iudReminderEnabled = p.iudReminderEnabled,
        ).remindersOn > 0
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
        launchToTheEnd {
            if (!userPrefs.addMissingPregnancyData(import)) {
                toast(R.string.settings_toast_end_preview)
                return@launchToTheEnd
            }
            val saved = cycleRepository.saveMissingCycleDays(import.days)
            val result = appImportResult(saved, import)
            if (viewModelScope.isActive) {
                _uiState.value = _uiState.value.copy(appImportMessage = ShownText(literal = result))
            } else {
                toast(result)
            }
        }
    }

    fun dismissAppImport() {
        _uiState.value = _uiState.value.copy(pendingAppImport = null, appImportMessage = null)
    }
}

/** For work that saves a file or replaces data. Once it has started it finishes, also when she leaves the page. */
internal fun ViewModel.launchToTheEnd(work: suspend () -> Unit) {
    viewModelScope.launch { withContext(NonCancellable) { work() } }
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

/** Which birth control reminder shows for a method, and whether it's on. */
internal val SettingsUiState.birthControlReminderOn: Boolean
    get() = when (birthControlMethod) {
        null, BirthControlMethod.PILL -> pillReminderEnabled
        BirthControlMethod.NONE -> false
        BirthControlMethod.PATCH -> patchReminderEnabled
        BirthControlMethod.RING -> ringReminderEnabled
        BirthControlMethod.SHOT -> shotReminderEnabled
        BirthControlMethod.IMPLANT -> implantReminderEnabled
        BirthControlMethod.HORMONAL_IUD, BirthControlMethod.COPPER_IUD -> iudReminderEnabled
    }

/** How many of the reminders a pause holds back are on. During a pregnancy only the daily one comes. */
internal val SettingsUiState.pausableRemindersOn: Int
    get() = if (activePregnancy != null) {
        if (dailyReminderEnabled) 1 else 0
    } else {
        listOf(
            dailyReminderEnabled,
            periodReminderEnabled,
            fertileReminderEnabled && showsFertileDays,
            wellbeingCheckEnabled,
            temperatureReminderEnabled,
        ).count { it }
    }

internal val SettingsUiState.remindersOn: Int
    get() = pausableRemindersOn + if (activePregnancy == null && birthControlReminderOn) 1 else 0

internal fun SettingsUiState.timeFor(target: TimePickerTarget): LocalTime = when (target) {
    TimePickerTarget.REMINDER -> reminderTime
    TimePickerTarget.PERIOD -> periodReminderTime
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
    TimePickerTarget.REMINDER -> R.string.settings_daily_reminder
    TimePickerTarget.PERIOD -> R.string.settings_period_reminder
    TimePickerTarget.WELLBEING -> R.string.settings_wellbeing
    TimePickerTarget.PILL -> R.string.settings_pill_reminder
    TimePickerTarget.PATCH -> R.string.settings_patch_reminder
    TimePickerTarget.RING -> R.string.settings_ring_reminder
    TimePickerTarget.SHOT -> R.string.settings_shot_reminder
    TimePickerTarget.IMPLANT -> R.string.settings_replace_reminder
    TimePickerTarget.IUD -> R.string.settings_replace_reminder
    TimePickerTarget.TEMPERATURE -> R.string.settings_temperature_reminder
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
