package com.solene.app.ui.you

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.solene.app.R
import com.solene.app.ui.settings.UsualLengths
import com.solene.app.ui.settings.usualLengths
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.datastore.cleanDisplayName
import com.solene.app.data.datastore.profilePhotoFile
import com.solene.app.data.crypto.dataLock
import com.solene.app.data.crypto.readOpened
import com.solene.app.data.datastore.saveProfilePhoto
import com.solene.app.data.healthconnect.CycleTrend
import com.solene.app.data.healthconnect.HealthConnectAvailability
import com.solene.app.data.healthconnect.HealthConnectRepository
import com.solene.app.data.healthconnect.HealthVitals
import com.solene.app.data.healthconnect.MenstruationImportPreview
import com.solene.app.data.healthconnect.TrendMetric
import com.solene.app.data.healthconnect.WeightTrend
import com.solene.app.data.healthconnect.buildCycleTrend
import com.solene.app.data.healthconnect.buildWeightTrend
import com.solene.app.data.healthconnect.planMenstruationImport
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.domain.model.BodyUnit
import com.solene.app.domain.model.TemperatureUnit
import com.solene.app.domain.model.cmToFeetInches
import com.solene.app.domain.model.formatWeightNumber
import com.solene.app.domain.model.parseImperialHeight
import com.solene.app.domain.model.parseMetricHeight
import com.solene.app.domain.model.parseWeightInput
import com.solene.app.domain.repository.CycleRepository
import com.solene.app.text.ResText
import com.solene.app.text.UserMessage
import com.solene.app.text.text
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlin.math.roundToInt

data class YouUiState(
    val displayName: String? = null,
    val profilePhoto: ImageBitmap? = null,
    /** The pills under the name, see [headerFacts]. */
    val headerFacts: List<ResText> = emptyList(),
    val heightCm: String = "",
    val heightFeet: String = "",
    val heightInches: String = "",
    val weightKg: String = "",
    val bodyUnit: BodyUnit = BodyUnit.METRIC,
    val temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    val birthDate: LocalDate? = null,
    val usualLengths: UsualLengths = UsualLengths(),
    val isLoading: Boolean = true,
    val showDatePicker: Boolean = false,
    val snackbarMessage: String? = null,
    val snackbarRes: ResText? = null,
    // Health Connect
    val healthConnectAvailability: HealthConnectAvailability = HealthConnectAvailability.NOT_SUPPORTED,
    val healthPermissionsGranted: Boolean = false,
    val basalTempPermissionGranted: Boolean = false,
    val healthVitals: HealthVitals = HealthVitals(),
    /** When [healthVitals] was last read, whatever was in it. */
    val healthReadAt: Instant? = null,
    val isLoadingHealth: Boolean = false,
    val healthError: String? = null,
    val restingHeartRateTrend: CycleTrend? = null,
    val temperatureTrend: CycleTrend? = null,
    val weightTrend: WeightTrend? = null,
    val isImportingPeriods: Boolean = false,
    val menstruationImportPreview: MenstruationImportPreview? = null,
    /** Appointments or questions are saved and she isn't pregnant, so Home has no way to them. */
    val showAppointments: Boolean = false,
)

@HiltViewModel
class YouViewModel @Inject constructor(
    private val userPrefs: UserPreferencesRepository,
    private val healthConnect: HealthConnectRepository,
    private val cycleRepository: CycleRepository,
    private val clock: Clock,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val photoFile = profilePhotoFile(context)

    private val _uiState = MutableStateFlow(YouUiState())
    val uiState: StateFlow<YouUiState> = _uiState.asStateFlow()
    private var pendingMenstruationImport = false
    // She said no to older data, or this Health Connect can't share it, so only the last 30 days came in.
    private var importOnlyRecent = false
    private var personalInfoDirty = false
    private var heightEdited = false
    private var weightEdited = false
    private var storedHeightCm: Int? = null
    private var storedWeightKg: Float? = null
    /** Kilograms from the text the user typed, so a unit change doesn't round-trip through one decimal. */
    private var pendingWeightKg: Float? = null

    init {
        viewModelScope.launch {
            // Keep editable form fields intact while dirty so DataStore writes don't wipe unsaved input.
            userPrefs.userProfile.collect { profile ->
                _uiState.update { incoming ->
                    storedHeightCm = profile.heightCm
                    storedWeightKg = profile.weightKg
                    var state = incoming
                    if (incoming.bodyUnit != profile.bodyUnit && personalInfoDirty) {
                        val result = toBodyDraft(incoming).withBodyUnit(profile.bodyUnit)
                        rememberBodyDraft(result.draft)
                        state = incoming.copy(
                            bodyUnit = result.draft.unit,
                            heightCm = result.draft.heightCmText,
                            heightFeet = result.draft.feetText,
                            heightInches = result.draft.inchesText,
                            weightKg = result.draft.weightText,
                            snackbarRes = result.error ?: incoming.snackbarRes,
                        )
                    } else if (incoming.bodyUnit != profile.bodyUnit) {
                        personalInfoDirty = false
                        heightEdited = false
                        weightEdited = false
                        pendingWeightKg = null
                    }
                    val keepPersonal = personalInfoDirty
                    val heightParts = profile.heightCm?.let { cmToFeetInches(it) }
                    state.copy(
                        displayName = profile.displayName,
                        // A wipe deletes the file while this tab is still alive in the back stack.
                        profilePhoto = state.profilePhoto?.takeIf { photoFile.exists() },
                        bodyUnit = profile.bodyUnit,
                        temperatureUnit = profile.temperatureUnit,
                        heightCm = if (keepPersonal) state.heightCm else profile.heightCm?.toString().orEmpty(),
                        heightFeet = if (keepPersonal) state.heightFeet else heightParts?.first?.toString().orEmpty(),
                        heightInches = if (keepPersonal) {
                            state.heightInches
                        } else {
                            heightParts?.second?.toString().orEmpty()
                        },
                        weightKg = if (keepPersonal) {
                            state.weightKg
                        } else {
                            profile.weightKg?.let { formatWeightNumber(it, profile.bodyUnit) }.orEmpty()
                        },
                        birthDate = if (keepPersonal) state.birthDate else profile.birthDate,
                        isLoading = false,
                    )
                }
            }
        }
        viewModelScope.launch {
            cycleRepository.updates.drop(1).collectLatest {
                if (_uiState.value.healthPermissionsGranted) {
                    val (restingHr, temperature) = runCatching { loadCycleTrends() }.getOrDefault(null to null)
                    val weightTrend = runCatching { loadWeightTrend() }.getOrNull()
                    _uiState.update {
                        it.copy(
                            restingHeartRateTrend = restingHr,
                            temperatureTrend = temperature,
                            weightTrend = weightTrend,
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            cycleRepository.updates.collect {
                val lengths = usualLengths(userPrefs.userProfile.first(), cycleRepository.getCycleStats())
                val facts = headerFacts(
                    pregnancy = cycleRepository.getActivePregnancy(),
                    today = LocalDate.now(clock),
                    awaitingPeriod = cycleRepository.isAwaitingPostPregnancyPeriod(),
                    lengths = lengths,
                )
                _uiState.update { it.copy(usualLengths = lengths, headerFacts = facts) }
            }
        }
        viewModelScope.launch {
            combine(userPrefs.userProfile, userPrefs.shownAppointments, userPrefs.shownAppointmentQuestions) { profile, visits, questions ->
                profile.activePregnancy == null && (visits.isNotEmpty() || questions.isNotEmpty())
            }.collect { show -> _uiState.update { it.copy(showAppointments = show) } }
        }
        viewModelScope.launch {
            val photo = withContext(Dispatchers.IO) {
                runCatching {
                    context.dataLock.readOpened(photoFile)?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
                }.getOrNull()
            }
            _uiState.value = _uiState.value.copy(profilePhoto = photo)
        }
        checkHealthConnect()
    }

    fun saveDisplayName(name: String) {
        val clean = cleanDisplayName(name)
        _uiState.value = _uiState.value.copy(displayName = clean)
        viewModelScope.launch { userPrefs.updateDisplayName(clean) }
    }

    fun setProfilePhoto(uri: Uri) {
        viewModelScope.launch {
            val photo = withContext(Dispatchers.IO) {
                runCatching { saveProfilePhoto(context.contentResolver, uri, photoFile, context.dataLock) }.getOrNull()
            }
            _uiState.value = if (photo != null) {
                _uiState.value.copy(profilePhoto = photo.asImageBitmap())
            } else {
                _uiState.value.copy(snackbarMessage = context.getString(R.string.you_photo_failed))
            }
        }
    }

    fun removeProfilePhoto() {
        _uiState.value = _uiState.value.copy(profilePhoto = null)
        viewModelScope.launch(Dispatchers.IO) { photoFile.delete() }
    }

    private fun checkHealthConnect() {
        val availability = healthConnect.checkAvailability()
        _uiState.value = _uiState.value.copy(healthConnectAvailability = availability)

        if (availability == HealthConnectAvailability.AVAILABLE) {
            viewModelScope.launch {
                val hasPerms = healthConnect.hasAnyPermission()
                val hasBasalTemp = healthConnect.hasBasalTemperaturePermission()
                _uiState.value = _uiState.value.copy(
                    healthPermissionsGranted = hasPerms,
                    basalTempPermissionGranted = hasBasalTemp,
                )
                if (hasPerms) {
                    loadHealthData()
                }
            }
        }
    }

    fun onPermissionsResult(granted: Set<String>) {
        val hasPerms = HealthConnectRepository.PERMISSIONS.any { it in granted }
        val importingPeriods = pendingMenstruationImport
        pendingMenstruationImport = false
        viewModelScope.launch {
            val hasBasalTemp = HealthConnectRepository.BASAL_TEMPERATURE_PERMISSION in granted ||
                healthConnect.hasBasalTemperaturePermission()
            _uiState.value = _uiState.value.copy(
                healthPermissionsGranted = hasPerms || _uiState.value.healthPermissionsGranted,
                basalTempPermissionGranted = hasBasalTemp,
            )
            if (hasPerms) {
                loadHealthData()
            }
            if (importingPeriods) {
                val hasMenstruation = HealthConnectRepository.MENSTRUATION_PERMISSION in granted ||
                    healthConnect.hasMenstruationPermission()
                if (hasMenstruation) {
                    importOnlyRecent = HealthConnectRepository.HISTORY_PERMISSION !in granted && !healthConnect.hasHistoryPermission()
                    loadMenstruationImportPreview()
                } else {
                    _uiState.value = _uiState.value.copy(
                        snackbarMessage = context.getString(R.string.you_allow_menstruation),
                    )
                }
            }
        }
    }

    fun startMenstruationImport(onRequestPermission: (Set<String>) -> Unit) {
        if (_uiState.value.isImportingPeriods) return
        viewModelScope.launch {
            val hasHistory = healthConnect.hasHistoryPermission()
            val askForHistory = !hasHistory && healthConnect.isHistoryReadAvailable()
            if (healthConnect.hasMenstruationPermission() && !askForHistory) {
                importOnlyRecent = !hasHistory
                loadMenstruationImportPreview()
            } else {
                pendingMenstruationImport = true
                onRequestPermission(
                    setOfNotNull(
                        HealthConnectRepository.MENSTRUATION_PERMISSION,
                        HealthConnectRepository.HISTORY_PERMISSION.takeIf { askForHistory },
                    ),
                )
            }
        }
    }

    private suspend fun loadMenstruationImportPreview() {
        _uiState.value = _uiState.value.copy(isImportingPeriods = true)
        try {
            val (flows, periods) = healthConnect.readMenstruationRecords()
            cycleRepository.updates.first()
            val preview = planMenstruationImport(flows, periods, cycleRepository.getLoggedDays())
            if (preview.totalFoundCount == 0) {
                _uiState.value = _uiState.value.copy(
                    isImportingPeriods = false,
                    snackbarMessage = context.getString(
                        if (importOnlyRecent) R.string.you_no_period_data_recent else R.string.you_no_period_data,
                    ),
                )
            } else {
                _uiState.value = _uiState.value.copy(
                    isImportingPeriods = false,
                    menstruationImportPreview = preview,
                )
            }
        } catch (_: Exception) {
            _uiState.value = _uiState.value.copy(
                isImportingPeriods = false,
                snackbarMessage = context.getString(R.string.you_period_read_failed),
            )
        }
    }

    fun confirmMenstruationImport() {
        val preview = _uiState.value.menstruationImportPreview ?: return
        _uiState.value = _uiState.value.copy(menstruationImportPreview = null, isImportingPeriods = true)
        viewModelScope.launch {
            val saved = cycleRepository.saveMissingCycleDays(preview.daysToImport)
            val message = if (saved > 0) {
                context.resources.getQuantityString(R.plurals.you_imported_days, saved, saved)
            } else {
                context.getString(R.string.you_no_new_days)
            }.let { if (importOnlyRecent) context.getString(R.string.you_import_only_recent, it) else it }
            _uiState.value = _uiState.value.copy(
                isImportingPeriods = false,
                snackbarMessage = message,
            )
        }
    }

    fun dismissMenstruationImport() {
        _uiState.value = _uiState.value.copy(menstruationImportPreview = null)
    }

    fun refreshHealthData() {
        if (_uiState.value.healthPermissionsGranted) {
            loadHealthData()
        }
    }

    private fun loadHealthData() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoadingHealth = true, healthError = null)
            try {
                val vitals = healthConnect.readVitals()
                val (restingHr, temperature) = runCatching { loadCycleTrends() }.getOrDefault(null to null)
                val weightTrend = runCatching { loadWeightTrend() }.getOrNull()
                _uiState.value = _uiState.value.copy(
                    healthVitals = vitals,
                    healthReadAt = Instant.now(),
                    restingHeartRateTrend = restingHr,
                    temperatureTrend = temperature,
                    weightTrend = weightTrend,
                    isLoadingHealth = false,
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoadingHealth = false,
                    healthError = context.getString(R.string.you_health_read_failed),
                )
            }
        }
    }

    /**
     * Cycle days follow the app clock (which may be simulated), while Health Connect history
     * ends on the real date, so the read covers cycle start up to the real today.
     */
    private suspend fun loadCycleTrends(): Pair<CycleTrend?, CycleTrend?> {
        cycleRepository.updates.first()
        val cycleDay = cycleRepository.getCurrentCycleDayNumber() ?: return null to null
        val cycleToday = LocalDate.now(clock)
        val cycleStart = cycleToday.minusDays(cycleDay - 1L)
        val days = ChronoUnit.DAYS.between(cycleStart, LocalDate.now()).toInt() + 1
        if (days <= 0) return null to null
        // ponytail: reads at most 90 days, so very long cycles start with empty days.
        val history = healthConnect.readDailyHistory(days.coerceAtMost(90))
        val length = cycleRepository.getCurrentCycleLength()
        fun trend(metric: TrendMetric) = buildCycleTrend(history, cycleStart, cycleToday, length, metric)
        // Basal and skin readings are never mixed: basal wins when the cycle has enough of it.
        return trend(TrendMetric.RESTING_HEART_RATE) to
            (trend(TrendMetric.BASAL_TEMPERATURE) ?: trend(TrendMetric.SKIN_TEMPERATURE))
    }

    private suspend fun loadWeightTrend(): WeightTrend? {
        val readings = healthConnect.readWeightRecords()
        if (readings.isEmpty()) return null
        cycleRepository.updates.first()
        val pregnancyStart = cycleRepository.getActivePregnancy()?.let { PregnancyDates.parseDate(it.lastPeriodDate) }
        return buildWeightTrend(readings, pregnancyStart = pregnancyStart)
    }

    fun getPermissionContract() = healthConnect.getPermissionContract()

    fun getRequiredPermissions() = HealthConnectRepository.PERMISSIONS

    fun getBasalTemperaturePermission() = setOf(HealthConnectRepository.BASAL_TEMPERATURE_PERMISSION)

    fun updateHeight(value: String) {
        heightEdited = true
        personalInfoDirty = true
        _uiState.value = _uiState.value.copy(heightCm = value)
    }

    fun updateHeightFeet(value: String) {
        heightEdited = true
        personalInfoDirty = true
        _uiState.value = _uiState.value.copy(heightFeet = value)
    }

    fun updateHeightInches(value: String) {
        heightEdited = true
        personalInfoDirty = true
        _uiState.value = _uiState.value.copy(heightInches = value)
    }

    fun updateWeight(value: String) {
        weightEdited = true
        pendingWeightKg = null
        personalInfoDirty = true
        _uiState.value = _uiState.value.copy(weightKg = value)
    }

    fun updateBirthDate(date: LocalDate) {
        if (date.isAfter(LocalDate.now(clock))) {
            _uiState.value = _uiState.value.copy(
                showDatePicker = false,
                snackbarMessage = context.getString(R.string.you_birth_future),
            )
            return
        }
        _uiState.value = _uiState.value.copy(birthDate = date, showDatePicker = false)
        savePersonalInfo()
    }

    fun toggleDatePicker() {
        _uiState.value = _uiState.value.copy(showDatePicker = !_uiState.value.showDatePicker)
    }

    fun savePersonalInfo() {
        viewModelScope.launch {
            val state = _uiState.value
            if (state.birthDate?.isAfter(LocalDate.now(clock)) == true) {
                _uiState.value = _uiState.value.copy(snackbarMessage = context.getString(R.string.you_birth_future))
                return@launch
            }
            val (heightCm, weightKg) = toBodyDraft(state).toStoredMeasures().getOrElse { error ->
                _uiState.value = _uiState.value.copy(
                    snackbarRes = (error as? UserMessage)?.text,
                )
                return@launch
            }
            personalInfoDirty = false
            heightEdited = false
            weightEdited = false
            pendingWeightKg = null
            userPrefs.updatePersonalInfo(
                heightCm = heightCm,
                weightKg = weightKg,
                birthDate = state.birthDate,
            )
            _uiState.value = _uiState.value.copy(snackbarMessage = context.getString(R.string.you_saved))
        }
    }

    fun saveUsualLengths(cycle: Int, period: Int) {
        viewModelScope.launch {
            userPrefs.updateCyclePreferences(cycle, period)
            _uiState.value = _uiState.value.copy(snackbarMessage = context.getString(R.string.you_saved))
        }
    }

    fun clearSnackbar() {
        _uiState.value = _uiState.value.copy(snackbarMessage = null, snackbarRes = null)
    }

    private fun toBodyDraft(state: YouUiState) = BodyMeasureDraft(
        unit = state.bodyUnit,
        heightCmText = state.heightCm,
        feetText = state.heightFeet,
        inchesText = state.heightInches,
        weightText = state.weightKg,
        heightEdited = heightEdited,
        weightEdited = weightEdited,
        storedHeightCm = storedHeightCm,
        storedWeightKg = storedWeightKg,
        pendingWeightKg = pendingWeightKg,
    )

    private fun rememberBodyDraft(draft: BodyMeasureDraft) {
        heightEdited = draft.heightEdited
        weightEdited = draft.weightEdited
        pendingWeightKg = draft.pendingWeightKg
        personalInfoDirty = draft.heightEdited || draft.weightEdited
    }
}

/**
 * What You says under the name: the week while pregnant, nothing after a pregnancy until a cycle runs again, and
 * otherwise the averages from the log. What the user typed in at setup only counts while there's nothing logged.
 */
internal fun headerFacts(
    pregnancy: PregnancyRecord?,
    today: LocalDate,
    awaitingPeriod: Boolean,
    lengths: UsualLengths,
): List<ResText> {
    if (pregnancy != null) return listOfNotNull(PregnancyDates.gestationalAge(pregnancy, today)?.format())
    if (awaitingPeriod) return emptyList()
    val cycle = lengths.loggedCycle?.roundToInt() ?: lengths.cycle
    val period = lengths.loggedPeriod?.roundToInt() ?: lengths.period
    return listOfNotNull(
        cycle?.let { text(R.string.you_cycle_pill, it) },
        period?.let { text(R.string.you_period_pill, it) },
    )
}

/** Height and weight fields, plus the last saved values, so a unit change can convert without drifting. */
internal data class BodyMeasureDraft(
    val unit: BodyUnit,
    val heightCmText: String = "",
    val feetText: String = "",
    val inchesText: String = "",
    val weightText: String = "",
    val heightEdited: Boolean = false,
    val weightEdited: Boolean = false,
    val storedHeightCm: Int? = null,
    val storedWeightKg: Float? = null,
    val pendingWeightKg: Float? = null,
)

internal data class BodyMeasureUpdate(
    val draft: BodyMeasureDraft,
    val error: ResText? = null,
)

internal fun BodyMeasureDraft.withBodyUnit(newUnit: BodyUnit): BodyMeasureUpdate {
    if (newUnit == unit) return BodyMeasureUpdate(this)
    var heightDirty = heightEdited
    var weightDirty = weightEdited
    var weightKg = pendingWeightKg
    var error: ResText? = null
    val heightCm = if (!heightDirty) {
        storedHeightCm
    } else {
        val parsed = when (unit) {
            BodyUnit.METRIC -> parseMetricHeight(heightCmText)
            BodyUnit.IMPERIAL -> parseImperialHeight(feetText, inchesText)
        }
        parsed.fold(
            onSuccess = { it },
            onFailure = {
                error = (it as? UserMessage)?.text
                heightDirty = false
                storedHeightCm
            },
        )
    }
    if (weightDirty && weightKg == null) {
        parseWeightInput(weightText, unit).fold(
            onSuccess = { weightKg = it },
            onFailure = {
                if (error == null) error = (it as? UserMessage)?.text
                weightDirty = false
                weightKg = null
            },
        )
    }
    val shownWeight = if (weightDirty) {
        weightKg?.let { formatWeightNumber(it, newUnit) }.orEmpty()
    } else {
        storedWeightKg?.let { formatWeightNumber(it, newUnit) }.orEmpty()
    }
    val (cmText, feet, inches) = heightFields(heightCm, newUnit)
    return BodyMeasureUpdate(
        draft = copy(
            unit = newUnit,
            heightCmText = cmText,
            feetText = feet,
            inchesText = inches,
            weightText = shownWeight,
            heightEdited = heightDirty,
            weightEdited = weightDirty,
            pendingWeightKg = if (weightDirty) weightKg else null,
        ),
        error = error,
    )
}

internal fun BodyMeasureDraft.toStoredMeasures(): Result<Pair<Int?, Float?>> {
    val height = if (!heightEdited) {
        Result.success(storedHeightCm)
    } else {
        when (unit) {
            BodyUnit.METRIC -> parseMetricHeight(heightCmText)
            BodyUnit.IMPERIAL -> parseImperialHeight(feetText, inchesText)
        }
    }
    val weight = when {
        !weightEdited -> Result.success(storedWeightKg)
        pendingWeightKg != null -> Result.success(pendingWeightKg)
        else -> parseWeightInput(weightText, unit)
    }
    return height.fold(
        onSuccess = { cm -> weight.map { kg -> cm to kg } },
        onFailure = { Result.failure(it) },
    )
}

private fun heightFields(cm: Int?, unit: BodyUnit): Triple<String, String, String> {
    if (cm == null) return Triple("", "", "")
    return when (unit) {
        BodyUnit.METRIC -> Triple(cm.toString(), "", "")
        BodyUnit.IMPERIAL -> {
            val (feet, inches) = cmToFeetInches(cm)
            Triple("", feet.toString(), inches.toString())
        }
    }
}
