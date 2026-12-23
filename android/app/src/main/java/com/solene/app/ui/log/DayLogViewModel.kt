package com.solene.app.ui.log

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import com.solene.app.R
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.healthconnect.HealthConnectRepository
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
import com.solene.app.domain.model.distinctSortedTags
import com.solene.app.domain.model.normalizeTag
import com.solene.app.domain.model.takeMaxTagLength
import com.solene.app.domain.model.SexActivity
import com.solene.app.domain.model.TemperatureUnit
import com.solene.app.domain.model.TestResult
import com.solene.app.domain.model.Symptom
import com.solene.app.domain.model.formatTemperatureNumber
import com.solene.app.domain.model.parseTemperatureInput
import com.solene.app.domain.repository.CycleRepository
import com.solene.app.navigation.SoleneRoutes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

data class DayLogUiState(
    val date: LocalDate,
    val cycleDayNumber: Int? = null,
    val bleeding: BleedingIntensity? = null,
    val bleedingExcluded: Boolean = false,
    val periodProducts: Set<PeriodProduct> = emptySet(),
    /** The bleeding exclude switch shows with developer options on, or when a day is already excluded. */
    val showBleedingExclude: Boolean = false,
    val temperature: String = "",
    val temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    val temperatureError: com.solene.app.text.ResText? = null,
    val isTemperaturePrefilled: Boolean = false,
    val temperatureExcluded: Boolean = false,
    val mucus: MucusQuality? = null,
    val cervixOpening: CervixOpening? = null,
    val cervixFirmness: CervixFirmness? = null,
    val cervixPosition: CervixPosition? = null,
    val moods: Set<Mood> = emptySet(),
    val pain: Set<PainType> = emptySet(),
    val symptoms: Set<Symptom> = emptySet(),
    val medication: Set<Medication> = emptySet(),
    val exercise: Set<Exercise> = emptySet(),
    val desire: DesireLevel? = null,
    val sex: SexActivity? = null,
    val ovulationTest: TestResult? = null,
    val pregnancyTest: TestResult? = null,
    val pregnancySymptoms: Set<PregnancySymptom> = emptySet(),
    /** Shown in pregnancy mode, or when this day already has pregnancy markers. */
    val showPregnancySymptoms: Boolean = false,
    /** Last sleep from Health Connect, only read for today in pregnancy mode. */
    val sleepMinutes: Long? = null,
    val note: String = "",
    val tags: Set<String> = emptySet(),
    /** The tag being typed, kept here so Save does not drop it. */
    val tagDraft: String = "",
    /** Tags to offer as chips: every tag used on any day, plus ones added here. */
    val tagChoices: List<String> = emptyList(),
    val hasSavedEntry: Boolean = false,
    /** Hideable sections to show, worked out once when the day opens. */
    val shownSections: Set<DayLogSection> = DayLogSection.entries.toSet(),
    val isLoading: Boolean = true,
    val isDone: Boolean = false,
)

/**
 * Edits everything logged for one day. Future dates are not loggable, so a
 * date after today opens today instead.
 */
@HiltViewModel
class DayLogViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val cycleRepository: CycleRepository,
    private val healthConnectRepository: HealthConnectRepository,
    private val userPrefs: UserPreferencesRepository,
    clock: Clock,
) : ViewModel() {

    private val today = LocalDate.now(clock)

    private val date: LocalDate = run {
        val requested = savedStateHandle.get<String>(SoleneRoutes.LOG_DATE_ARG)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (requested == null || requested.isAfter(today)) today else requested
    }

    private val _uiState = MutableStateFlow(DayLogUiState(date = date))
    val uiState: StateFlow<DayLogUiState> = _uiState.asStateFlow()

    /** What was stored when the screen opened, to tell whether leaving would drop edits. */
    private var loaded: DayLogUiState? = null

    /** The same as it was stored. Saving only writes what changed since. */
    private var openedDay = CycleDay(date = date)
    private var formReady = false

    init {
        viewModelScope.launch {
            userPrefs.userProfile.collect { profile ->
                if (!formReady || _uiState.value.isDone) return@collect
                if (_uiState.value.temperatureUnit == profile.temperatureUnit) return@collect
                applyTemperatureUnit(profile.temperatureUnit)
            }
        }
        viewModelScope.launch {
            cycleRepository.updates.first()
            val day = cycleRepository.getCycleDay(date)
            openedDay = day ?: openedDay
            val profile = userPrefs.userProfile.first()
            val pregnancySymptoms = day?.pregnancySymptoms.orEmpty().toSet()
            val showPregnancy = profile.activePregnancy != null || pregnancySymptoms.isNotEmpty()
            val sleepMinutes = if (showPregnancy && date == today) {
                runCatching { healthConnectRepository.readVitals().sleepDurationMinutes }.getOrNull()
            } else {
                null
            }
            val saved = DayLogUiState(
                date = date,
                cycleDayNumber = day?.cycleDayNumber,
                bleeding = day?.bleeding,
                bleedingExcluded = day?.bleedingExcluded == true,
                periodProducts = day?.periodProducts.orEmpty().toSet(),
                showBleedingExclude = day?.bleedingExcluded == true ||
                    profile.developerOptionsEnabled,
                temperature = day?.temperature?.let { formatTemperatureNumber(it, profile.temperatureUnit) }.orEmpty(),
                temperatureUnit = profile.temperatureUnit,
                temperatureExcluded = day?.temperatureExcluded == true,
                mucus = day?.mucus,
                cervixOpening = day?.cervix?.opening,
                cervixFirmness = day?.cervix?.firmness,
                cervixPosition = day?.cervix?.position,
                moods = day?.moods.orEmpty().toSet(),
                pain = day?.pain.orEmpty().toSet(),
                symptoms = day?.symptoms.orEmpty().toSet(),
                medication = day?.medication.orEmpty().toSet(),
                exercise = day?.exercise.orEmpty().toSet(),
                desire = day?.desire,
                sex = day?.sex,
                ovulationTest = day?.ovulationTest,
                pregnancyTest = day?.pregnancyTest,
                pregnancySymptoms = pregnancySymptoms,
                showPregnancySymptoms = showPregnancy,
                sleepMinutes = sleepMinutes,
                note = day?.note.orEmpty(),
                tags = day?.tags.orEmpty().toSet(),
                tagChoices = cycleRepository.getUsedTags(),
                hasSavedEntry = day?.hasData() == true,
                isLoading = false,
            )
            val state = saved.copy(
                shownSections = DayLogSection.entries.filter { it.isShown(profile.hiddenDayLogSections, saved) }.toSet(),
            )
            loaded = state
            val (restored, usedDraft) = state.restoreDraftIfFresh(
                rawDraft = savedStateHandle.get<String>(DRAFT_KEY),
                hiddenSections = profile.hiddenDayLogSections,
                pregnancyActive = profile.activePregnancy != null,
            )
            if (usedDraft) {
                _uiState.value = restored
            } else {
                savedStateHandle.remove<String>(DRAFT_KEY)
                val prefill = if (day?.temperature == null) {
                    runCatching { healthConnectRepository.readBasalTemperatureForDate(date) }.getOrNull()
                } else {
                    null
                }
                _uiState.value = if (prefill != null) {
                    state.copy(
                        temperature = formatTemperatureNumber(prefill.celsius, profile.temperatureUnit),
                        isTemperaturePrefilled = true,
                    )
                } else {
                    state
                }
            }
            formReady = true
            val latestUnit = userPrefs.userProfile.first().temperatureUnit
            if (latestUnit != _uiState.value.temperatureUnit) applyTemperatureUnit(latestUnit)
        }
    }

    private fun applyTemperatureUnit(unit: TemperatureUnit) {
        val current = _uiState.value
        if (current.temperatureUnit == unit || current.isDone) return
        loaded = loaded?.withTemperatureUnit(unit)
        val updated = current.withTemperatureUnit(unit)
        _uiState.value = updated
        syncDraft(updated)
    }

    fun hasUnsavedChanges(): Boolean = _uiState.value.hasUnsavedChangesFrom(loaded)

    private fun update(transform: DayLogUiState.() -> DayLogUiState) {
        val next = _uiState.value.transform()
        _uiState.value = next
        syncDraft(next)
    }

    private fun syncDraft(state: DayLogUiState) {
        val baseState = loaded ?: return
        if (state.isLoading || state.isDone || !state.hasUnsavedChangesFrom(baseState)) {
            savedStateHandle.remove<String>(DRAFT_KEY)
            return
        }
        savedStateHandle[DRAFT_KEY] = encodeDayLogDraft(
            DayLogDraft(
                date = date.toString(),
                base = baseState.toDraftFields(),
                current = state.toDraftFields(),
                temperatureUnit = state.temperatureUnit,
            ),
        )
    }

    fun toggleBleeding(value: BleedingIntensity) = update { withToggledBleeding(value) }

    fun togglePeriodProduct(value: PeriodProduct) =
        update { copy(periodProducts = if (value in periodProducts) periodProducts - value else periodProducts + value) }

    fun toggleMucus(value: MucusQuality) = update { copy(mucus = value.unlessSame(mucus)) }

    fun toggleCervixOpening(value: CervixOpening) =
        update { copy(cervixOpening = value.unlessSame(cervixOpening)) }

    fun toggleCervixFirmness(value: CervixFirmness) =
        update { copy(cervixFirmness = value.unlessSame(cervixFirmness)) }

    fun toggleCervixPosition(value: CervixPosition) =
        update { copy(cervixPosition = value.unlessSame(cervixPosition)) }

    fun toggleMood(value: Mood) = update { copy(moods = if (value in moods) moods - value else moods + value) }

    fun togglePain(value: PainType) = update { copy(pain = if (value in pain) pain - value else pain + value) }

    fun toggleSymptom(value: Symptom) = update { copy(symptoms = if (value in symptoms) symptoms - value else symptoms + value) }

    fun togglePregnancySymptom(value: PregnancySymptom) =
        update { copy(pregnancySymptoms = if (value in pregnancySymptoms) pregnancySymptoms - value else pregnancySymptoms + value) }

    fun toggleMedication(value: Medication) = update { copy(medication = if (value in medication) medication - value else medication + value) }
    fun toggleExercise(value: Exercise) = update { copy(exercise = if (value in exercise) exercise - value else exercise + value) }

    fun toggleDesire(value: DesireLevel) = update { copy(desire = value.unlessSame(desire)) }

    fun toggleSex(value: SexActivity) = update { copy(sex = value.unlessSame(sex)) }

    fun toggleOvulationTest(value: TestResult) =
        update { copy(ovulationTest = value.unlessSame(ovulationTest)) }

    fun togglePregnancyTest(value: TestResult) =
        update { copy(pregnancyTest = value.unlessSame(pregnancyTest)) }

    fun setTemperature(text: String) =
        update { copy(temperature = text, temperatureError = null, isTemperaturePrefilled = false) }

    fun clearTemperaturePrefill() =
        update { copy(temperature = "", temperatureError = null, isTemperaturePrefilled = false) }

    fun setTemperatureExcluded(excluded: Boolean) = update { copy(temperatureExcluded = excluded) }

    fun setBleedingExcluded(excluded: Boolean) = update { copy(bleedingExcluded = excluded) }

    fun setNote(text: String) = update { copy(note = text) }

    fun toggleTag(tag: String) = update { copy(tags = if (tag in tags) tags - tag else tags + tag) }

    fun setTagDraft(text: String) = update { copy(tagDraft = text.takeMaxTagLength()) }

    /** Adds the typed tag to this day, reusing an existing spelling that matches ignoring case. */
    fun addTag() = update {
        val tag = normalizeTag(tagDraft, tagChoices) ?: return@update this
        copy(tags = tags + tag, tagChoices = distinctSortedTags(tagChoices + tag), tagDraft = "")
    }

    fun save() {
        val current = _uiState.value
        if (current.isDone || current.isLoading) return
        val day = current.toCycleDay().getOrElse { error ->
            update { copy(temperatureError = (error as? com.solene.app.text.UserMessage)?.text) }
            return
        }
        val opened = openedDay
        // The same text is the same reading, even when showing it in °F rounded it.
        val edited = if (current.temperature == loaded?.temperature) day.copy(temperature = opened.temperature) else day
        cycleRepository.changeCycleDay(date) { stored ->
            stored.withEdits(opened, edited, prefilled = current.isTemperaturePrefilled)
        }
        savedStateHandle.remove<String>(DRAFT_KEY)
        update { copy(isDone = true) }
    }

    fun clear() {
        if (_uiState.value.isDone || _uiState.value.isLoading) return
        cycleRepository.saveCycleDay(CycleDay(date = date))
        savedStateHandle.remove<String>(DRAFT_KEY)
        update { copy(isDone = true) }
    }

    fun discard() {
        savedStateHandle.remove<String>(DRAFT_KEY)
        update { copy(isDone = true) }
    }

    companion object {
        internal const val DRAFT_KEY = "day_log_draft"

        /** Celsius rounded to 0.01, null for blank input, failure when out of range. */
        fun parseTemperature(text: String): Result<Double?> =
            parseTemperatureInput(text, TemperatureUnit.CELSIUS)
    }
}

/** Day log sections the user can hide in Settings. The name is the stored id. */
enum class DayLogSection(@StringRes val titleRes: Int) {
    MOOD(R.string.log_section_mood),
    PAIN(R.string.log_section_pain),
    SYMPTOMS(R.string.log_section_symptoms),
    MEDICATION(R.string.log_section_medication),
    DESIRE(R.string.log_section_desire),
    SEX(R.string.log_section_sex),
    TESTS(R.string.log_section_tests),
    EXERCISE(R.string.log_section_exercise),
    TAGS(R.string.log_section_tags),
    NOTE(R.string.log_section_note),
}

/** A hidden section still shows when this day has data in it, so the data stays visible and clearable. */
internal fun DayLogSection.isShown(hidden: Set<String>, day: DayLogUiState): Boolean {
    if (name !in hidden) return true
    return when (this) {
        DayLogSection.MOOD -> day.moods.isNotEmpty()
        DayLogSection.PAIN -> day.pain.isNotEmpty()
        DayLogSection.SYMPTOMS -> day.symptoms.isNotEmpty()
        DayLogSection.MEDICATION -> day.medication.isNotEmpty()
        DayLogSection.DESIRE -> day.desire != null
        DayLogSection.SEX -> day.sex != null
        DayLogSection.TESTS -> day.ovulationTest != null || day.pregnancyTest != null
        DayLogSection.EXERCISE -> day.exercise.isNotEmpty()
        DayLogSection.TAGS -> day.tags.isNotEmpty()
        DayLogSection.NOTE -> day.note.isNotBlank()
    }
}

private fun <T> T.unlessSame(current: T?): T? = takeUnless { it == current }

internal fun DayLogUiState.withToggledBleeding(value: BleedingIntensity): DayLogUiState {
    val next = value.unlessSame(bleeding)
    return copy(
        bleeding = next,
        periodProducts = if (next == null) emptySet() else periodProducts,
        bleedingExcluded = next != null && bleedingExcluded,
    )
}

internal fun DayLogUiState.hasUnsavedChangesFrom(loaded: DayLogUiState?): Boolean {
    if (isDone) return false
    if (normalizeTag(tagDraft, tagChoices) != null) return true
    val comparable = (if (isTemperaturePrefilled) {
        copy(temperature = loaded?.temperature.orEmpty(), isTemperaturePrefilled = false)
    } else {
        this
    }).copy(tagDraft = "")
    return loaded?.let { it != comparable.copy(temperatureError = null, tagChoices = it.tagChoices) } == true
}

/** Selected tags plus a typed draft that was never added, sorted and deduped. */
internal fun tagsForSave(tags: Set<String>, draft: String, known: Collection<String>): List<String> =
    distinctSortedTags(tags + listOfNotNull(normalizeTag(draft, known)))

internal fun DayLogUiState.toCycleDay(): Result<CycleDay> =
    parseTemperatureInput(temperature, temperatureUnit).map { parsedTemp ->
        CycleDay(
            date = date,
            bleeding = bleeding,
            bleedingExcluded = bleeding != null && bleedingExcluded,
            periodProducts = PeriodProduct.entries.filter { it in periodProducts },
            temperature = parsedTemp,
            temperatureExcluded = parsedTemp != null && temperatureExcluded,
            mucus = mucus,
            cervix = CervixState(cervixOpening, cervixFirmness, cervixPosition)
                .takeUnless { it.isEmpty() },
            moods = Mood.entries.filter { it in moods },
            pain = PainType.entries.filter { it in pain },
            symptoms = Symptom.entries.filter { it in symptoms },
            medication = Medication.entries.filter { it in medication },
            exercise = Exercise.entries.filter { it in exercise },
            desire = desire,
            note = note.trim().ifEmpty { null },
            tags = tagsForSave(tags, tagDraft, tagChoices),
            sex = sex,
            ovulationTest = ovulationTest,
            pregnancyTest = pregnancyTest,
            pregnancySymptoms = PregnancySymptom.entries.filter { it in pregnancySymptoms },
        )
    }

@Serializable
internal data class DayLogDraftFields(
    val bleeding: BleedingIntensity? = null,
    val bleedingExcluded: Boolean = false,
    val periodProducts: Set<PeriodProduct> = emptySet(),
    val temperature: String = "",
    val isTemperaturePrefilled: Boolean = false,
    val temperatureExcluded: Boolean = false,
    val mucus: MucusQuality? = null,
    val cervixOpening: CervixOpening? = null,
    val cervixFirmness: CervixFirmness? = null,
    val cervixPosition: CervixPosition? = null,
    val moods: Set<Mood> = emptySet(),
    val pain: Set<PainType> = emptySet(),
    val symptoms: Set<Symptom> = emptySet(),
    val medication: Set<Medication> = emptySet(),
    val exercise: Set<Exercise> = emptySet(),
    val desire: DesireLevel? = null,
    val sex: SexActivity? = null,
    val ovulationTest: TestResult? = null,
    val pregnancyTest: TestResult? = null,
    val pregnancySymptoms: Set<PregnancySymptom> = emptySet(),
    val note: String = "",
    val tags: Set<String> = emptySet(),
    val tagDraft: String = "",
)

@Serializable
internal data class DayLogDraft(
    val date: String,
    val base: DayLogDraftFields,
    val current: DayLogDraftFields,
    val temperatureUnit: TemperatureUnit? = null,
)

private val draftJson = Json { ignoreUnknownKeys = true }

internal fun encodeDayLogDraft(draft: DayLogDraft): String = draftJson.encodeToString(draft)

internal fun DayLogUiState.toDraftFields(): DayLogDraftFields = DayLogDraftFields(
    bleeding = bleeding,
    bleedingExcluded = bleedingExcluded,
    periodProducts = periodProducts,
    temperature = temperature,
    isTemperaturePrefilled = isTemperaturePrefilled,
    temperatureExcluded = temperatureExcluded,
    mucus = mucus,
    cervixOpening = cervixOpening,
    cervixFirmness = cervixFirmness,
    cervixPosition = cervixPosition,
    moods = moods,
    pain = pain,
    symptoms = symptoms,
    medication = medication,
    exercise = exercise,
    desire = desire,
    sex = sex,
    ovulationTest = ovulationTest,
    pregnancyTest = pregnancyTest,
    pregnancySymptoms = pregnancySymptoms,
    note = note,
    tags = tags,
    tagDraft = tagDraft,
)

internal fun DayLogUiState.withDraft(draft: DayLogDraftFields): DayLogUiState = copy(
    bleeding = draft.bleeding,
    bleedingExcluded = draft.bleedingExcluded,
    periodProducts = draft.periodProducts,
    temperature = draft.temperature,
    temperatureError = null,
    isTemperaturePrefilled = draft.isTemperaturePrefilled,
    temperatureExcluded = draft.temperatureExcluded,
    mucus = draft.mucus,
    cervixOpening = draft.cervixOpening,
    cervixFirmness = draft.cervixFirmness,
    cervixPosition = draft.cervixPosition,
    moods = draft.moods,
    pain = draft.pain,
    symptoms = draft.symptoms,
    medication = draft.medication,
    exercise = draft.exercise,
    desire = draft.desire,
    sex = draft.sex,
    ovulationTest = draft.ovulationTest,
    pregnancyTest = draft.pregnancyTest,
    pregnancySymptoms = draft.pregnancySymptoms,
    note = draft.note,
    tags = draft.tags,
    tagDraft = draft.tagDraft,
    tagChoices = distinctSortedTags(tagChoices + draft.tags),
)

internal fun DayLogUiState.withTemperatureUnit(unit: TemperatureUnit): DayLogUiState {
    if (unit == temperatureUnit) return this
    return copy(
        temperature = temperature.convertTemperatureText(temperatureUnit, unit),
        temperatureUnit = unit,
        temperatureError = null,
    )
}

/** Keeps a typed reading when the setting changes, so 97.7 °F doesn't get saved as 97.7 °C. */
internal fun String.convertTemperatureText(from: TemperatureUnit, to: TemperatureUnit): String {
    if (from == to || isBlank()) return this
    val parsed = parseTemperatureInput(this, from)
    if (parsed.isFailure) return this
    val celsius = parsed.getOrNull() ?: return this
    return formatTemperatureNumber(celsius, to)
}

private fun DayLogDraftFields.convertTemperature(from: TemperatureUnit, to: TemperatureUnit): DayLogDraftFields =
    if (from == to) this else copy(temperature = temperature.convertTemperatureText(from, to))

internal fun DayLogUiState.restoreDraftIfFresh(
    rawDraft: String?,
    hiddenSections: Set<String>,
    pregnancyActive: Boolean,
): Pair<DayLogUiState, Boolean> {
    if (rawDraft.isNullOrBlank()) return this to false
    val draft = runCatching { draftJson.decodeFromString<DayLogDraft>(rawDraft) }.getOrNull()
        ?: return this to false
    if (draft.date != date.toString()) return this to false
    val fromUnit = draft.temperatureUnit ?: temperatureUnit
    val base = draft.base.convertTemperature(fromUnit, temperatureUnit)
    if (base != toDraftFields()) return this to false
    val restored = withDraft(draft.current.convertTemperature(fromUnit, temperatureUnit))
    return restored.copy(
        showPregnancySymptoms = pregnancyActive || restored.pregnancySymptoms.isNotEmpty(),
        shownSections = DayLogSection.entries.filter { it.isShown(hiddenSections, restored) }.toSet(),
    ) to true
}
