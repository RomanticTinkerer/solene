package com.solene.app.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.FileStorage
import androidx.datastore.core.Serializer
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStoreFile
import com.solene.app.data.crypto.DataLock
import com.solene.app.data.crypto.dataLock
import com.solene.app.data.crypto.writeAtomically
import com.solene.app.data.crypto.writeSealed
import com.materialkolor.PaletteStyle
import com.solene.app.data.cycle.CycleDayMigrationStop
import com.solene.app.data.cycle.CycleDayRow
import com.solene.app.data.cycle.CycleDayStore
import com.solene.app.data.cycle.InMemoryCycleDayStore
import com.solene.app.data.prediction.PredictionPolicy
import com.solene.app.data.pregnancy.Appointments
import com.solene.app.data.pregnancy.BodyFrame
import com.solene.app.data.pregnancy.ContractionStats
import com.solene.app.data.pregnancy.Postpartum
import com.solene.app.data.pregnancy.KickSessions
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.domain.model.BodyUnit
import com.solene.app.domain.model.BirthControlMethod
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.SHOT_DEFAULT_WEEKS
import com.solene.app.domain.model.SHOT_WEEK_RANGE
import com.solene.app.domain.model.birthControlDoneToken
import com.solene.app.domain.model.hidesFertilityEstimates
import com.solene.app.domain.model.resolvedBirthControlMethod
import com.solene.app.domain.model.storedBirthControlMethod
import com.solene.app.domain.model.CervixFirmness
import com.solene.app.domain.model.CervixOpening
import com.solene.app.domain.model.CervixPosition
import com.solene.app.domain.model.CervixState
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.DesireLevel
import com.solene.app.domain.model.Medication
import com.solene.app.domain.model.Exercise
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.PainType
import com.solene.app.notifications.WellbeingPhase
import com.solene.app.domain.model.PeriodProduct
import com.solene.app.domain.model.PregnancySymptom
import com.solene.app.domain.model.SexActivity
import com.solene.app.domain.model.TestResult
import com.solene.app.domain.model.Symptom
import com.solene.app.domain.model.TemperatureUnit
import com.solene.app.domain.model.TrackingGoal
import com.solene.app.domain.model.WeekStart
import com.solene.app.ui.theme.ThemePreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import okio.Buffer
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.logging.Level
import java.util.logging.Logger

/**
 * DataStore-backed user preferences for Solene.
 *
 * Persists onboarding state, personal profile data, logged cycle days,
 * and app settings. All reads are Flow-based; writes are suspend functions.
 */

@Volatile private var soleneStore: DataStore<Preferences>? = null
private val soleneStoreLock = Any()

/** One per process, on the same file as before. Sealed by [SealedPreferences]. */
val Context.soleneDataStore: DataStore<Preferences>
    get() = soleneStore ?: synchronized(soleneStoreLock) {
        soleneStore ?: applicationContext.let { app ->
            val file = app.preferencesDataStoreFile("solene_prefs")
            PreferenceDataStoreFactory.create(
                // FileStorage writes next to the file, syncs, then renames, so a power cut leaves no half file.
                storage = FileStorage(SealedPreferences(app.dataLock, file)) { file },
                migrations = listOf(BlockScreenshotsMigration),
                scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
            )
        }.also { soleneStore = it }
    }

/**
 * For receivers and jobs: true once the settings and the key can be read, false when they can't. Never waits for
 * "Try again", so background work can stop early and leave alarms, planned times and files as they are.
 * Asks twice with a pause, because right after a reboot the Keystore can need a moment.
 */
suspend fun Context.dataReadable(): Boolean {
    val lock = dataLock
    repeat(2) { attempt ->
        if (attempt > 0) {
            delay(2_000)
            lock.retry()
        }
        val readable = coroutineScope {
            val read = async {
                try {
                    soleneDataStore.data.first()
                    // Fails only when no key exists yet and none could be saved. Nothing sealed is lost then.
                    runCatching { lock.keys() }
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false
                }
            }
            val stuck = async { lock.stuck.first { it }; false }
            select { read.onAwait { it }; stuck.onAwait { it } }.also { coroutineContext.cancelChildren() }
        }
        if (readable) return true
    }
    return false
}

/**
 * The settings file, sealed with [DataLock]. A plain file from an older version reads as it is, and
 * [UserPreferencesRepository.sealPlainFiles] rewrites it sealed on the first start.
 */
internal class SealedPreferences(private val lock: DataLock, private val file: File) : Serializer<Preferences> {
    override val defaultValue: Preferences = emptyPreferences()

    override suspend fun readFrom(input: InputStream): Preferences {
        var bytes = withContext(Dispatchers.IO) { input.readBytes() }
        while (true) {
            try {
                return PreferencesSerializer.readFrom(Buffer().write(lock.open(bytes)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Never empty settings, and never a write over what can't be read: every reader and writer
                // waits here until "Try again". A lost key waits inside open() the same way.
                logger.log(Level.WARNING, "Settings file can't be opened", e)
                lock.waitForRetry()
                bytes = withContext(Dispatchers.IO) { runCatching { file.readBytes() }.getOrDefault(bytes) }
            }
        }
    }

    override suspend fun writeTo(t: Preferences, output: OutputStream) {
        val plain = Buffer().also { PreferencesSerializer.writeTo(t, it) }.readByteArray()
        output.write(lock.seal(plain))
    }
}

/** How many days before the predicted period the reminder can come. */
val PERIOD_REMINDER_DAY_CHOICES = listOf(1, 2, 3, 5, 7)
const val PERIOD_REMINDER_DEFAULT_DAYS = 3

data class UserProfile(
    val onboardingCompleted: Boolean = false,
    /** Optional name shown on the You tab instead of "Your profile". */
    val displayName: String? = null,
    val lastPeriodDate: LocalDate? = null,
    val averageCycleLength: Int = 0,
    val averagePeriodLength: Int = 0,
    val birthDate: LocalDate? = null,
    val heightCm: Int? = null,
    val weightKg: Float? = null,
    val nfpMethod: String = "Symptothermal",
    /** The day all reminders but birth control come back. Use [remindersPausedUntil], this can be long past. */
    val reminderPauseEnd: LocalDate? = null,
    val reminderEnabled: Boolean = false,
    val reminderTime: String = "08:00 AM",
    val periodReminderEnabled: Boolean = false,
    val periodReminderTime: String = "08:00 AM",
    val periodReminderDays: Int = PERIOD_REMINDER_DEFAULT_DAYS,
    /** Start of the cycle the period reminder was last shown for; it fires once per cycle. */
    val periodReminderSentFor: LocalDate? = null,
    /** The period date that reminder announced, so a date that moved a lot since gets one more. */
    val periodReminderSentDate: LocalDate? = null,
    val fertileReminderEnabled: Boolean = false,
    /** Start of the cycle the fertile days reminder was last shown for. */
    val fertileReminderSentFor: LocalDate? = null,
    // Pill reminder
    val pillReminderEnabled: Boolean = false,
    val pillReminderTime: String = "09:00 PM",
    val pillActiveDays: Int = 21,
    val pillBreakDays: Int = 7,
    val pillPackStart: LocalDate? = null,
    /** ISO dates the pill was marked taken. Kept apart from the day log. */
    val pillTakenDates: Set<String> = emptySet(),
    val patchReminderEnabled: Boolean = false,
    val patchReminderTime: String = "09:00 AM",
    val patchStart: LocalDate? = null,
    val ringReminderEnabled: Boolean = false,
    val ringReminderTime: String = "09:00 AM",
    val ringStart: LocalDate? = null,
    val shotReminderEnabled: Boolean = false,
    val shotReminderTime: String = "09:00 AM",
    /** A due date. Later shots are [shotIntervalWeeks] apart. */
    val shotAnchor: LocalDate? = null,
    val shotIntervalWeeks: Int = SHOT_DEFAULT_WEEKS,
    val implantReminderEnabled: Boolean = false,
    val implantReminderTime: String = "09:00 AM",
    val implantReplaceDate: LocalDate? = null,
    val iudReminderEnabled: Boolean = false,
    val iudReminderTime: String = "09:00 AM",
    val iudReplaceDate: LocalDate? = null,
    /** "METHOD:yyyy-MM-dd" days a birth-control reminder was marked done. */
    val birthControlDone: Set<String> = emptySet(),
    val temperatureReminderEnabled: Boolean = false,
    val temperatureReminderTime: String = "07:00 AM",
    val wellbeingCheckEnabled: Boolean = false,
    val wellbeingCheckTime: String = "07:00 PM",
    val discreetNotifications: Boolean = true,
    /** Opt-in: copy logged bleeding days to Health Connect. */
    val healthConnectWritePeriods: Boolean = false,
    val stepGoal: Int? = null,
    val activeCalorieGoal: Int? = null,
    /** Per-phase goal multipliers. A missing phase means 1.0. */
    val wellbeingMultipliers: Map<WellbeingPhase, Float> = emptyMap(),
    val wellbeingDismissedDate: LocalDate? = null,
    /** The real day the newest backup file was saved, by hand or by itself. */
    val lastBackupDate: LocalDate? = null,
    /** Daily bleeding scores for the most recent period (1=spotting … 4=heavy, 0=none). */
    val lastPeriodDailyScores: List<Int> = emptyList(),
    /** User-entered prior completed cycle lengths — never stock/demo data. */
    val priorCycleLengths: List<Int> = emptyList(),
    val typicalOvulationDay: Int? = null,
    val typicalLutealLength: Int? = null,
    val developerOptionsEnabled: Boolean = false,
    /** Developer options "today" override; null means the real date. */
    val simulatedDate: LocalDate? = null,
    /** Blocks screenshots and hides Solene in the recent apps. */
    val blockScreenshots: Boolean = false,
    val pregnancyRecords: List<PregnancyRecord> = emptyList(),
    val predictionPolicy: PredictionPolicy = PredictionPolicy.AUTO,
    val plainAppIcon: Boolean = true,
    /** Day log sections the user turned off in Settings, by DayLogSection name. */
    val hiddenDayLogSections: Set<String> = emptySet(),
    /**
     * Chosen method. Null only when the old hormonal switch is still on and no method
     * has been saved, so fertility estimates stay hidden and nothing is guessed.
     */
    val birthControlMethod: BirthControlMethod? = BirthControlMethod.NONE,
    /** True when fertility estimates are hidden for the method, or for that old switch. */
    val hormonalBirthControl: Boolean = false,
    val trackingGoal: TrackingGoal = TrackingGoal.CYCLE,
    /** Changes the after-birth period text on Home. */
    val breastfeeding: Boolean = false,
    /** Shape of the pregnancy dot figure. */
    val bodyFrame: BodyFrame = BodyFrame.AVERAGE,
    /** Display only. Readings stay in Celsius. */
    val temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    /** Display only. Height stays in cm and weight stays in kg. */
    val bodyUnit: BodyUnit = BodyUnit.METRIC,
    val weekStart: WeekStart = WeekStart.PHONE,
    val appearance: Appearance = Appearance(),
) {
    val activePregnancy: PregnancyRecord?
        get() = pregnancyRecords.lastOrNull { it.endedDate == null }

    fun remindersPausedUntil(today: LocalDate): LocalDate? = reminderPauseEnd?.takeIf { it.isAfter(today) }

    val hasWellbeingGoal: Boolean
        get() = (stepGoal ?: 0) > 0 || (activeCalorieGoal ?: 0) > 0
}

@Serializable
data class PregnancyRecord(
    val id: String,
    val lastPeriodDate: String, // ISO LocalDate
    val dueDate: String,        // ISO LocalDate; editable
    val endedDate: String? = null,
    val hideAfterEnd: Boolean = false,
    /** "birth", "loss", or null when not given (also every record from before this field). */
    val outcome: String? = null,
    /** First day of the first period after this pregnancy, when she told Solene it was back. ISO LocalDate. */
    val periodBackDate: String? = null,
    /** True when [lastPeriodDate] was counted back from a due date instead of picked. Older records don't know. */
    val lastPeriodCounted: Boolean = false,
) {
    val isActive: Boolean get() = endedDate == null
}

@Serializable
data class ContractionEntry(
    val startEpochMs: Long,
    val endEpochMs: Long? = null, // null while active
)

@Serializable
data class ContractionSession(
    val id: String,
    val startedAtEpochMs: Long,
    val entries: List<ContractionEntry> = emptyList(),
)

@Serializable
data class ContractionAlertRule(
    val maxIntervalMinutes: Int,
    val minDurationSeconds: Int,
    val sustainedMinutes: Int,
)

@Serializable
data class KickSession(
    val id: String,
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long? = null,
    val count: Int = 0,
)

/** A visit. [timeMinutes] is minutes from midnight, or null when the day has no time. */
@Serializable
data class Appointment(
    val id: String,
    val date: String, // ISO LocalDate
    val timeMinutes: Int? = null,
    val title: String,
    val note: String? = null,
)

/** A question to ask at a visit. [asked] stays ticked once it has been asked. */
@Serializable
data class AppointmentQuestion(
    val id: String,
    val text: String,
    val asked: Boolean = false,
)

/** What the pregnancy screens changed during a pregnancy preview. Never written back over the real lists. */
@Serializable
private data class PregnancyPreviewCopy(
    val appointments: List<Appointment> = emptyList(),
    val questions: List<AppointmentQuestion> = emptyList(),
    val contractions: List<ContractionSession> = emptyList(),
    val alertRule: ContractionAlertRule? = null,
    val kicks: List<KickSession> = emptyList(),
)

object PreferenceKeys {
    val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
    val LAST_PERIOD_DATE = stringPreferencesKey("last_period_date")
    val AVG_CYCLE_LENGTH = intPreferencesKey("avg_cycle_length")
    val AVG_PERIOD_LENGTH = intPreferencesKey("avg_period_length")
    val BIRTH_DATE = stringPreferencesKey("birth_date")
    val DISPLAY_NAME = stringPreferencesKey("display_name")
    val HEIGHT_CM = intPreferencesKey("height_cm")
    val WEIGHT_KG = floatPreferencesKey("weight_kg")
    val NFP_METHOD = stringPreferencesKey("nfp_method")
    val REMINDER_PAUSE_END = stringPreferencesKey("reminder_pause_end")
    val REMINDER_ENABLED = booleanPreferencesKey("reminder_enabled")
    val REMINDER_TIME = stringPreferencesKey("reminder_time")
    val PERIOD_REMINDER_ENABLED = booleanPreferencesKey("period_reminder_enabled")
    val PERIOD_REMINDER_TIME = stringPreferencesKey("period_reminder_time")
    val PERIOD_REMINDER_DAYS = intPreferencesKey("period_reminder_days")
    val PERIOD_REMINDER_SENT_FOR = stringPreferencesKey("period_reminder_sent_for")
    val PERIOD_REMINDER_SENT_DATE = stringPreferencesKey("period_reminder_sent_date")
    val FERTILE_REMINDER_ENABLED = booleanPreferencesKey("fertile_reminder_enabled")
    val FERTILE_REMINDER_SENT_FOR = stringPreferencesKey("fertile_reminder_sent_for")
    val PILL_REMINDER_ENABLED = booleanPreferencesKey("pill_reminder_enabled")
    val PILL_REMINDER_TIME = stringPreferencesKey("pill_reminder_time")
    val PILL_ACTIVE_DAYS = intPreferencesKey("pill_active_days")
    val PILL_BREAK_DAYS = intPreferencesKey("pill_break_days")
    val PILL_PACK_START = stringPreferencesKey("pill_pack_start")
    val PILL_TAKEN_DATES = stringSetPreferencesKey("pill_taken_dates")
    val WELLBEING_CHECK_ENABLED = booleanPreferencesKey("wellbeing_check_enabled")
    val WELLBEING_CHECK_TIME = stringPreferencesKey("wellbeing_check_time")
    val DISCREET_NOTIFICATIONS = booleanPreferencesKey("discreet_notifications")
    val HEALTH_CONNECT_WRITE_PERIODS = booleanPreferencesKey("hc_write_periods")
    val STEP_GOAL = intPreferencesKey("step_goal")
    val ACTIVE_CALORIE_GOAL = intPreferencesKey("active_calorie_goal")
    fun multiplier(phase: WellbeingPhase) = floatPreferencesKey("wellbeing_multiplier_${phase.name.lowercase()}")
    val WELLBEING_DISMISSED_DATE = stringPreferencesKey("wellbeing_dismissed_date")
    val LAST_BACKUP_DATE = stringPreferencesKey("last_backup_date")
    val LAST_PERIOD_DAILY_SCORES = stringPreferencesKey("last_period_daily_scores")
    val PRIOR_CYCLE_LENGTHS = stringPreferencesKey("prior_cycle_lengths")
    val TYPICAL_OVULATION_DAY = intPreferencesKey("typical_ovulation_day")
    val TYPICAL_LUTEAL_LENGTH = intPreferencesKey("typical_luteal_length")
    val LOGGED_CYCLE_DAYS = stringPreferencesKey("logged_cycle_days")
    /** True once day logs live in the day store, including a saved empty list. */
    val CYCLE_DAYS_IN_STORE = booleanPreferencesKey("cycle_days_in_store")
    val DAY_LOG_CORRUPT_BACKUP = stringPreferencesKey("day_log_corrupt_backup")
    /** Set once the settings file has been written sealed. DataStore skips writes that change nothing. */
    val SETTINGS_SEALED = booleanPreferencesKey("settings_sealed")
    val DEVELOPER_OPTIONS_ENABLED = booleanPreferencesKey("developer_options_enabled")
    val SIMULATED_DATE = stringPreferencesKey("simulated_date")
    val BLOCK_SCREENSHOTS = booleanPreferencesKey("block_screenshots")
    val PREGNANCY_RECORDS = stringPreferencesKey("pregnancy_records")
    val PREGNANCY_RECORDS_CORRUPT_BACKUP = stringPreferencesKey("pregnancy_records_corrupt_backup")
    val PREDICTION_POLICY = stringPreferencesKey("prediction_policy")
    val CONTRACTION_SESSIONS = stringPreferencesKey("contraction_sessions")
    val CONTRACTION_SESSIONS_CORRUPT_BACKUP = stringPreferencesKey("contraction_sessions_corrupt_backup")
    val CONTRACTION_ALERT_RULE = stringPreferencesKey("contraction_alert_rule")
    val KICK_SESSIONS = stringPreferencesKey("kick_sessions")
    val KICK_SESSIONS_CORRUPT_BACKUP = stringPreferencesKey("kick_sessions_corrupt_backup")
    val APPOINTMENTS = stringPreferencesKey("appointments")
    val APPOINTMENTS_CORRUPT_BACKUP = stringPreferencesKey("appointments_corrupt_backup")
    val APPOINTMENT_QUESTIONS = stringPreferencesKey("appointment_questions")
    val APPOINTMENT_QUESTIONS_CORRUPT_BACKUP = stringPreferencesKey("appointment_questions_corrupt_backup")
    val PLAIN_APP_ICON = booleanPreferencesKey("plain_app_icon")
    val HIDDEN_DAY_LOG_SECTIONS = stringSetPreferencesKey("hidden_day_log_sections")
    val HORMONAL_BIRTH_CONTROL = booleanPreferencesKey("hormonal_birth_control")
    val BIRTH_CONTROL_METHOD = stringPreferencesKey("birth_control_method")
    val PATCH_REMINDER_ENABLED = booleanPreferencesKey("patch_reminder_enabled")
    val PATCH_REMINDER_TIME = stringPreferencesKey("patch_reminder_time")
    val PATCH_START = stringPreferencesKey("patch_start")
    val RING_REMINDER_ENABLED = booleanPreferencesKey("ring_reminder_enabled")
    val RING_REMINDER_TIME = stringPreferencesKey("ring_reminder_time")
    val RING_START = stringPreferencesKey("ring_start")
    val SHOT_REMINDER_ENABLED = booleanPreferencesKey("shot_reminder_enabled")
    val SHOT_REMINDER_TIME = stringPreferencesKey("shot_reminder_time")
    val SHOT_ANCHOR = stringPreferencesKey("shot_anchor")
    val SHOT_INTERVAL_WEEKS = intPreferencesKey("shot_interval_weeks")
    val IMPLANT_REMINDER_ENABLED = booleanPreferencesKey("implant_reminder_enabled")
    val IMPLANT_REMINDER_TIME = stringPreferencesKey("implant_reminder_time")
    val IMPLANT_REPLACE_DATE = stringPreferencesKey("implant_replace_date")
    val IUD_REMINDER_ENABLED = booleanPreferencesKey("iud_reminder_enabled")
    val IUD_REMINDER_TIME = stringPreferencesKey("iud_reminder_time")
    val IUD_REPLACE_DATE = stringPreferencesKey("iud_replace_date")
    val BIRTH_CONTROL_DONE = stringSetPreferencesKey("birth_control_done")
    val TEMPERATURE_REMINDER_ENABLED = booleanPreferencesKey("temperature_reminder_enabled")
    val TEMPERATURE_REMINDER_TIME = stringPreferencesKey("temperature_reminder_time")
    val TRACKING_GOAL = stringPreferencesKey("tracking_goal")
    val BREASTFEEDING = booleanPreferencesKey("breastfeeding")
    val BODY_FRAME = stringPreferencesKey("body_frame")
    val TEMPERATURE_UNIT = stringPreferencesKey("temperature_unit")
    val BODY_UNIT = stringPreferencesKey("body_unit")
    val WEEK_START = stringPreferencesKey("week_start")
    // Appearance
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val PALETTE_STYLE = stringPreferencesKey("palette_style")
    val THEME_CONTRAST = stringPreferencesKey("theme_contrast")
    val PURE_BLACK = booleanPreferencesKey("pure_black")
    val THEME_SEED = intPreferencesKey("theme_seed")
    val THEME_PRESET = stringPreferencesKey("theme_preset")
    val CUSTOM_PALETTE = stringPreferencesKey("custom_palette")
    val CUSTOM_PALETTE_CORRUPT_BACKUP = stringPreferencesKey("custom_palette_corrupt_backup")
    val SHAPE_COLOR = stringPreferencesKey("shape_color")
    val SHAPE_CUSTOM = intPreferencesKey("shape_custom")
}

private val dateFormatter = DateTimeFormatter.ISO_LOCAL_DATE

private fun Preferences.localDate(key: Preferences.Key<String>): LocalDate? =
    this[key]?.let { runCatching { LocalDate.parse(it, dateFormatter) }.getOrNull() }

const val DISPLAY_NAME_MAX = 40

/** Cuts [text] to [DISPLAY_NAME_MAX] chars without splitting an emoji's surrogate pair. */
fun capDisplayName(text: String): String {
    if (text.length <= DISPLAY_NAME_MAX) return text
    val end = if (text[DISPLAY_NAME_MAX - 1].isHighSurrogate()) DISPLAY_NAME_MAX - 1 else DISPLAY_NAME_MAX
    return text.substring(0, end)
}

/** Trims, folds runs of whitespace into one space and caps the length. Blank means no name. */
fun cleanDisplayName(raw: String?): String? =
    raw?.let { capDisplayName(it.trim().replace(Regex("\\s+"), " ")).trim() }?.takeIf { it.isNotEmpty() }
private val json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}
private val logger = Logger.getLogger("UserPreferences")

@Serializable
private data class StoredCycleDay(
    val date: String,
    val cycleDayNumber: Int? = null,
    val bleeding: String? = null,
    val bleedingExcluded: Boolean = false,
    val periodStarted: Boolean = false,
    val periodProducts: List<String> = emptyList(),
    val temperature: Double? = null,
    val temperatureExcluded: Boolean = false,
    val mucus: String? = null,
    val cervixOpening: String? = null,
    val cervixFirmness: String? = null,
    val cervixPosition: String? = null,
    /** Legacy single mood, read only. New saves write [moods]. */
    val mood: String? = null,
    val moods: List<String> = emptyList(),
    val pain: List<String> = emptyList(),
    val symptoms: List<String> = emptyList(),
    val medication: List<String> = emptyList(),
    val exercise: List<String> = emptyList(),
    val desire: String? = null,
    val note: String? = null,
    val tags: List<String> = emptyList(),
    val sex: String? = null,
    val ovulationTest: String? = null,
    val pregnancyTest: String? = null,
    val pregnancySymptoms: List<String> = emptyList(),
)

private inline fun <reified T : Enum<T>> String?.toEnumOrNull(): T? =
    this?.let { name -> enumValues<T>().firstOrNull { it.name == name } }

private fun StoredCycleDay.toCycleDay(): CycleDay? {
    val parsedDate = runCatching { LocalDate.parse(date, dateFormatter) }.getOrNull() ?: return null
    val opening = cervixOpening.toEnumOrNull<CervixOpening>()
    val firmness = cervixFirmness.toEnumOrNull<CervixFirmness>()
    val position = cervixPosition.toEnumOrNull<CervixPosition>()
    return CycleDay(
        date = parsedDate,
        cycleDayNumber = cycleDayNumber,
        bleeding = bleeding.toEnumOrNull<BleedingIntensity>(),
        bleedingExcluded = bleedingExcluded,
        periodStarted = periodStarted,
        periodProducts = periodProducts.mapNotNull { it.toEnumOrNull<PeriodProduct>() },
        temperature = temperature,
        temperatureExcluded = temperatureExcluded,
        mucus = mucus.toEnumOrNull<MucusQuality>(),
        cervix = CervixState(opening, firmness, position).takeUnless { it.isEmpty() },
        moods = (moods + listOfNotNull(mood)).distinct().mapNotNull { it.toEnumOrNull<Mood>() },
        pain = pain.mapNotNull { it.toEnumOrNull<PainType>() },
        symptoms = symptoms.mapNotNull { it.toEnumOrNull<Symptom>() },
        medication = medication.mapNotNull { it.toEnumOrNull<Medication>() },
        exercise = exercise.mapNotNull { it.toEnumOrNull<Exercise>() },
        desire = desire.toEnumOrNull<DesireLevel>(),
        note = note,
        tags = tags,
        sex = sex.toEnumOrNull<SexActivity>(),
        ovulationTest = ovulationTest.toEnumOrNull<TestResult>(),
        pregnancyTest = pregnancyTest.toEnumOrNull<TestResult>(),
        pregnancySymptoms = pregnancySymptoms.mapNotNull { it.toEnumOrNull<PregnancySymptom>() },
    )
}

private fun CycleDay.toStored() = StoredCycleDay(
    date = date.format(dateFormatter),
    cycleDayNumber = cycleDayNumber,
    bleeding = bleeding?.name,
    bleedingExcluded = bleedingExcluded,
    // The mark goes when the bleeding goes, so it can't come back with bleeding logged later.
    periodStarted = periodStarted && bleeding != null,
    periodProducts = periodProducts.map { it.name },
    temperature = temperature,
    temperatureExcluded = temperatureExcluded,
    mucus = mucus?.name,
    cervixOpening = cervix?.opening?.name,
    cervixFirmness = cervix?.firmness?.name,
    cervixPosition = cervix?.position?.name,
    moods = moods.map { it.name },
    pain = pain.map { it.name },
    symptoms = symptoms.map { it.name },
    medication = medication.map { it.name },
    exercise = exercise.map { it.name },
    desire = desire?.name,
    note = note,
    tags = tags,
    sex = sex?.name,
    ovulationTest = ovulationTest?.name,
    pregnancyTest = pregnancyTest?.name,
    pregnancySymptoms = pregnancySymptoms.map { it.name },
)

fun pregnancyPreviewSnapshotFile(context: Context) = File(context.filesDir, "pregnancy-preview-snapshot.json")

/** Working copy of appointments, contractions and kicks while the pregnancy preview is on. Deleted when it ends. */
fun appointmentPreviewFile(context: Context) = File(context.filesDir, "appointment-preview.json")

enum class PregnancyPreviewResult { SHOWN, NOT_COPIED, NOT_SAVED }

/**
 * Repository for reading and writing user preferences via DataStore.
 */
class UserPreferencesRepository(
    private val dataStore: DataStore<Preferences>,
    /** The profile photo, deleted by [wipeAllData]. Null in tests. */
    private val profilePhoto: File? = null,
    private val onWipe: (suspend () -> Unit)? = null,
    /** Where the developer pregnancy preview keeps the real records. Null in tests. */
    private val pregnancyPreviewSnapshot: File? = null,
    /** Working copy of what the pregnancy screens change while that preview is on. Null in tests. */
    private val appointmentPreviewFile: File? = null,
    /** Room in the app. Tests get a fresh in-memory store from this default. */
    private val dayStore: CycleDayStore = InMemoryCycleDayStore(),
    /** Copies the old day-log blob into [dayStore] on first read. Tests leave this off. */
    private val migrateLegacy: Boolean = false,
    /** Seals the photo and preview files. Null in tests, where they stay plain. */
    private val dataLock: DataLock? = null,
) {
    private val previewGate = Mutex()
    private val dayLock = Mutex()
    private val _pregnancyPreviewOn = MutableStateFlow(pregnancyPreviewSnapshot?.exists() == true)

    /** True while the developer pregnancy preview has swapped out the real pregnancy records. */
    val pregnancyPreviewOn: StateFlow<Boolean> = _pregnancyPreviewOn.asStateFlow()

    /** Null when the preview is off or nothing was changed in it yet. Read by [loadAppointmentSandbox]. */
    private val appointmentSandbox = MutableStateFlow<PregnancyPreviewCopy?>(null)
    private val sandboxGate = Mutex()
    @Volatile private var sandboxLoaded = false

    val userProfile: Flow<UserProfile> = dataStore.data.map { prefs ->
        val storedMethod = storedBirthControlMethod(prefs[PreferenceKeys.BIRTH_CONTROL_METHOD])
        val oldHormonalSwitch = prefs[PreferenceKeys.HORMONAL_BIRTH_CONTROL] ?: false
        UserProfile(
            onboardingCompleted = prefs[PreferenceKeys.ONBOARDING_COMPLETED] ?: false,
            displayName = prefs[PreferenceKeys.DISPLAY_NAME],
            lastPeriodDate = prefs[PreferenceKeys.LAST_PERIOD_DATE]?.let {
                LocalDate.parse(it, dateFormatter)
            },
            averageCycleLength = prefs[PreferenceKeys.AVG_CYCLE_LENGTH] ?: 0,
            averagePeriodLength = prefs[PreferenceKeys.AVG_PERIOD_LENGTH] ?: 0,
            birthDate = prefs[PreferenceKeys.BIRTH_DATE]?.let {
                LocalDate.parse(it, dateFormatter)
            },
            heightCm = prefs[PreferenceKeys.HEIGHT_CM],
            weightKg = prefs[PreferenceKeys.WEIGHT_KG],
            nfpMethod = prefs[PreferenceKeys.NFP_METHOD] ?: "Symptothermal",
            reminderPauseEnd = prefs.localDate(PreferenceKeys.REMINDER_PAUSE_END),
            reminderEnabled = prefs[PreferenceKeys.REMINDER_ENABLED] ?: false,
            reminderTime = prefs[PreferenceKeys.REMINDER_TIME] ?: "08:00 AM",
            periodReminderEnabled = prefs[PreferenceKeys.PERIOD_REMINDER_ENABLED] ?: false,
            // Both reminders used to share one time.
            periodReminderTime = prefs[PreferenceKeys.PERIOD_REMINDER_TIME] ?: prefs[PreferenceKeys.REMINDER_TIME] ?: "08:00 AM",
            periodReminderDays = prefs[PreferenceKeys.PERIOD_REMINDER_DAYS]?.takeIf { it in PERIOD_REMINDER_DAY_CHOICES }
                ?: PERIOD_REMINDER_DEFAULT_DAYS,
            periodReminderSentFor = prefs[PreferenceKeys.PERIOD_REMINDER_SENT_FOR]?.let {
                runCatching { LocalDate.parse(it, dateFormatter) }.getOrNull()
            },
            periodReminderSentDate = prefs.localDate(PreferenceKeys.PERIOD_REMINDER_SENT_DATE),
            fertileReminderEnabled = prefs[PreferenceKeys.FERTILE_REMINDER_ENABLED] ?: false,
            fertileReminderSentFor = prefs.localDate(PreferenceKeys.FERTILE_REMINDER_SENT_FOR),
            pillReminderEnabled = prefs[PreferenceKeys.PILL_REMINDER_ENABLED] ?: false,
            pillReminderTime = prefs[PreferenceKeys.PILL_REMINDER_TIME] ?: "09:00 PM",
            pillActiveDays = prefs[PreferenceKeys.PILL_ACTIVE_DAYS] ?: 21,
            pillBreakDays = prefs[PreferenceKeys.PILL_BREAK_DAYS] ?: 7,
            pillPackStart = prefs[PreferenceKeys.PILL_PACK_START]?.let {
                runCatching { LocalDate.parse(it, dateFormatter) }.getOrNull()
            },
            pillTakenDates = prefs[PreferenceKeys.PILL_TAKEN_DATES].orEmpty(),
            patchReminderEnabled = prefs[PreferenceKeys.PATCH_REMINDER_ENABLED] ?: false,
            patchReminderTime = prefs[PreferenceKeys.PATCH_REMINDER_TIME] ?: "09:00 AM",
            patchStart = prefs.localDate(PreferenceKeys.PATCH_START),
            ringReminderEnabled = prefs[PreferenceKeys.RING_REMINDER_ENABLED] ?: false,
            ringReminderTime = prefs[PreferenceKeys.RING_REMINDER_TIME] ?: "09:00 AM",
            ringStart = prefs.localDate(PreferenceKeys.RING_START),
            shotReminderEnabled = prefs[PreferenceKeys.SHOT_REMINDER_ENABLED] ?: false,
            shotReminderTime = prefs[PreferenceKeys.SHOT_REMINDER_TIME] ?: "09:00 AM",
            shotAnchor = prefs.localDate(PreferenceKeys.SHOT_ANCHOR),
            shotIntervalWeeks = (prefs[PreferenceKeys.SHOT_INTERVAL_WEEKS] ?: SHOT_DEFAULT_WEEKS)
                .coerceIn(SHOT_WEEK_RANGE),
            implantReminderEnabled = prefs[PreferenceKeys.IMPLANT_REMINDER_ENABLED] ?: false,
            implantReminderTime = prefs[PreferenceKeys.IMPLANT_REMINDER_TIME] ?: "09:00 AM",
            implantReplaceDate = prefs.localDate(PreferenceKeys.IMPLANT_REPLACE_DATE),
            iudReminderEnabled = prefs[PreferenceKeys.IUD_REMINDER_ENABLED] ?: false,
            iudReminderTime = prefs[PreferenceKeys.IUD_REMINDER_TIME] ?: "09:00 AM",
            iudReplaceDate = prefs.localDate(PreferenceKeys.IUD_REPLACE_DATE),
            birthControlDone = prefs[PreferenceKeys.BIRTH_CONTROL_DONE].orEmpty(),
            temperatureReminderEnabled = prefs[PreferenceKeys.TEMPERATURE_REMINDER_ENABLED] ?: false,
            temperatureReminderTime = prefs[PreferenceKeys.TEMPERATURE_REMINDER_TIME] ?: "07:00 AM",
            wellbeingCheckEnabled = prefs[PreferenceKeys.WELLBEING_CHECK_ENABLED] ?: false,
            wellbeingCheckTime = prefs[PreferenceKeys.WELLBEING_CHECK_TIME] ?: "07:00 PM",
            discreetNotifications = prefs[PreferenceKeys.DISCREET_NOTIFICATIONS] ?: true,
            healthConnectWritePeriods = prefs[PreferenceKeys.HEALTH_CONNECT_WRITE_PERIODS] ?: false,
            stepGoal = prefs[PreferenceKeys.STEP_GOAL],
            activeCalorieGoal = prefs[PreferenceKeys.ACTIVE_CALORIE_GOAL],
            wellbeingMultipliers = WellbeingPhase.entries.mapNotNull { phase ->
                prefs[PreferenceKeys.multiplier(phase)]?.let { phase to it }
            }.toMap(),
            wellbeingDismissedDate = prefs[PreferenceKeys.WELLBEING_DISMISSED_DATE]?.let {
                runCatching { LocalDate.parse(it, dateFormatter) }.getOrNull()
            },
            lastBackupDate = prefs.localDate(PreferenceKeys.LAST_BACKUP_DATE),
            lastPeriodDailyScores = prefs[PreferenceKeys.LAST_PERIOD_DAILY_SCORES]
                ?.split(",")
                ?.mapNotNull { it.trim().toIntOrNull() }
                .orEmpty(),
            priorCycleLengths = prefs[PreferenceKeys.PRIOR_CYCLE_LENGTHS]
                ?.split(",")
                ?.mapNotNull { it.trim().toIntOrNull() }
                .orEmpty(),
            typicalOvulationDay = prefs[PreferenceKeys.TYPICAL_OVULATION_DAY],
            typicalLutealLength = prefs[PreferenceKeys.TYPICAL_LUTEAL_LENGTH],
            developerOptionsEnabled = prefs[PreferenceKeys.DEVELOPER_OPTIONS_ENABLED] ?: false,
            simulatedDate = prefs[PreferenceKeys.SIMULATED_DATE]?.let {
                runCatching { LocalDate.parse(it, dateFormatter) }.getOrNull()
            },
            blockScreenshots = prefs[PreferenceKeys.BLOCK_SCREENSHOTS] ?: false,
            pregnancyRecords = prefs.decodeJsonOrNull<List<PregnancyRecord>>(PreferenceKeys.PREGNANCY_RECORDS).orEmpty(),
            predictionPolicy = prefs[PreferenceKeys.PREDICTION_POLICY].toEnumOrNull<PredictionPolicy>()
                ?: PredictionPolicy.AUTO,
            plainAppIcon = prefs[PreferenceKeys.PLAIN_APP_ICON] ?: true,
            hiddenDayLogSections = prefs[PreferenceKeys.HIDDEN_DAY_LOG_SECTIONS].orEmpty(),
            birthControlMethod = resolvedBirthControlMethod(
                storedMethod,
                oldHormonalSwitch,
                pillReminder = prefs[PreferenceKeys.PILL_REMINDER_ENABLED] == true,
            ),
            hormonalBirthControl = hidesFertilityEstimates(storedMethod, oldHormonalSwitch),
            trackingGoal = prefs[PreferenceKeys.TRACKING_GOAL]?.let { runCatching { TrackingGoal.valueOf(it) }.getOrNull() } ?: TrackingGoal.CYCLE,
            breastfeeding = prefs[PreferenceKeys.BREASTFEEDING] ?: false,
            bodyFrame = prefs[PreferenceKeys.BODY_FRAME].toEnumOrNull<BodyFrame>() ?: BodyFrame.AVERAGE,
            temperatureUnit = prefs[PreferenceKeys.TEMPERATURE_UNIT].toEnumOrNull<TemperatureUnit>()
                ?: TemperatureUnit.CELSIUS,
            bodyUnit = prefs[PreferenceKeys.BODY_UNIT].toEnumOrNull<BodyUnit>() ?: BodyUnit.METRIC,
            weekStart = prefs[PreferenceKeys.WEEK_START].toEnumOrNull<WeekStart>() ?: WeekStart.PHONE,
            appearance = prefs.appearance(),
        )
    }

    val isOnboardingCompleted: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[PreferenceKeys.ONBOARDING_COMPLETED] ?: false
    }

    /** Null until days have been saved once; an empty list means the user cleared them. */
    val loggedCycleDays: Flow<List<CycleDay>?> = flow {
        migrateLoggedCycleDays()
        if (dataStore.data.first()[PreferenceKeys.CYCLE_DAYS_IN_STORE] == true) dayStore.ensureOpen()
        emitAll(combine(dataStore.data, dayStore.rows) { prefs, rows -> resolveLoggedDays(prefs, rows) })
    }

    val contractionSessions: Flow<List<ContractionSession>> = dataStore.data.map { prefs ->
        prefs.decodeJsonOrNull<List<ContractionSession>>(PreferenceKeys.CONTRACTION_SESSIONS).orEmpty()
    }

    val contractionAlertRule: Flow<ContractionAlertRule?> = dataStore.data.map { prefs ->
        prefs.decodeJsonOrNull<ContractionAlertRule>(PreferenceKeys.CONTRACTION_ALERT_RULE)
    }

    val kickSessions: Flow<List<KickSession>> = dataStore.data.map { prefs ->
        prefs.decodeJsonOrNull<List<KickSession>>(PreferenceKeys.KICK_SESSIONS).orEmpty()
    }

    /** Real appointments. The pregnancy preview writes a file instead, so backups and the doctor report stay real. */
    val appointments: Flow<List<Appointment>> = dataStore.data.map { prefs ->
        prefs.decodeJsonOrNull<List<Appointment>>(PreferenceKeys.APPOINTMENTS).orEmpty()
    }

    val appointmentQuestions: Flow<List<AppointmentQuestion>> = dataStore.data.map { prefs ->
        prefs.decodeJsonOrNull<List<AppointmentQuestion>>(PreferenceKeys.APPOINTMENT_QUESTIONS).orEmpty()
    }

    // Pregnancy screens read these: the preview file while that is on, otherwise what's stored.
    val shownAppointments = shown(appointments) { it.appointments }
    val shownAppointmentQuestions = shown(appointmentQuestions) { it.questions }
    val shownContractionSessions = shown(contractionSessions) { it.contractions }
    val shownContractionAlertRule = shown(contractionAlertRule) { it.alertRule }
    val shownKickSessions = shown(kickSessions) { it.kicks }

    private fun <T> shown(stored: Flow<T>, previewed: (PregnancyPreviewCopy) -> T): Flow<T> =
        combine(stored, pregnancyPreviewOn, flow { loadAppointmentSandbox(); emitAll(appointmentSandbox) }) { real, previewOn, sandbox ->
            if (previewOn && sandbox != null) previewed(sandbox) else real
        }

    /** Null leaves what's stored alone, so running setup again only changes what it asked. */
    suspend fun completeOnboarding(
        lastPeriodDate: LocalDate?,
        avgCycleLength: Int?,
        avgPeriodLength: Int?,
        birthDate: LocalDate? = null,
        heightCm: Int? = null,
        weightKg: Float? = null,
        lastPeriodDailyScores: List<Int>? = null,
        priorCycleLengths: List<Int>? = null,
        typicalOvulationDay: Int? = null,
        typicalLutealLength: Int? = null,
    ) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.ONBOARDING_COMPLETED] = true
            lastPeriodDate?.let { prefs[PreferenceKeys.LAST_PERIOD_DATE] = it.format(dateFormatter) }
            avgCycleLength?.let { prefs[PreferenceKeys.AVG_CYCLE_LENGTH] = it }
            avgPeriodLength?.let { prefs[PreferenceKeys.AVG_PERIOD_LENGTH] = it }
            birthDate?.let { prefs[PreferenceKeys.BIRTH_DATE] = it.format(dateFormatter) }
            heightCm?.let { prefs[PreferenceKeys.HEIGHT_CM] = it }
            weightKg?.let { prefs[PreferenceKeys.WEIGHT_KG] = it }
            lastPeriodDailyScores?.let { prefs[PreferenceKeys.LAST_PERIOD_DAILY_SCORES] = it.joinToString(",") }
            priorCycleLengths?.let { prefs[PreferenceKeys.PRIOR_CYCLE_LENGTHS] = it.joinToString(",") }
            typicalOvulationDay?.let { prefs[PreferenceKeys.TYPICAL_OVULATION_DAY] = it }
            typicalLutealLength?.let { prefs[PreferenceKeys.TYPICAL_LUTEAL_LENGTH] = it }
        }
    }

    /** Settings: when she usually ovulates, or how long the time after it lasts. Null means she doesn't know. */
    suspend fun updateTypicalTiming(ovulationDay: Int?, lutealLength: Int?) {
        dataStore.edit { prefs ->
            prefs.setOrRemove(PreferenceKeys.TYPICAL_OVULATION_DAY, ovulationDay)
            prefs.setOrRemove(PreferenceKeys.TYPICAL_LUTEAL_LENGTH, lutealLength)
        }
    }

    suspend fun saveLoggedCycleDays(days: List<CycleDay>) = dayLock.withLock {
        migrateLocked(null)
        if (legacyBlobIsSource()) {
            writeLegacyDays(days)
            return@withLock
        }
        dayStore.replaceAll(days.map { it.toRow() })
        markDaysInStore()
    }

    /** Inserts or replaces one day. Used after the blob has moved, so the other days stay put. */
    suspend fun upsertLoggedCycleDay(day: CycleDay) = dayLock.withLock {
        migrateLocked(null)
        if (legacyBlobIsSource()) {
            val current = legacyDays().filterNot { it.date == day.date }
            writeLegacyDays((current + day).sortedBy { it.date })
            return@withLock
        }
        if (dataStore.data.first()[PreferenceKeys.CYCLE_DAYS_IN_STORE] == true) {
            dayStore.upsert(day.toRow())
        } else {
            // First write owns the table, so rows left behind by a half wipe can't come back.
            dayStore.replaceAll(listOf(day.toRow()))
            markDaysInStore()
        }
    }

    suspend fun deleteLoggedCycleDay(date: LocalDate) = dayLock.withLock {
        migrateLocked(null)
        if (legacyBlobIsSource()) {
            writeLegacyDays(legacyDays().filterNot { it.date == date })
            return@withLock
        }
        if (dataStore.data.first()[PreferenceKeys.CYCLE_DAYS_IN_STORE] != true) return@withLock
        dayStore.delete(date.format(dateFormatter))
    }

    /**
     * Copies the old blob into [dayStore] once. Safe to call again after a crash:
     * the blob stays until the row count matches and the flag is set.
     */
    internal suspend fun migrateLoggedCycleDays(stopAfter: CycleDayMigrationStop? = null) {
        dayLock.withLock { migrateLocked(stopAfter) }
    }

    /** Writes the whole form, so a null height or weight removes the saved one. */
    suspend fun updatePersonalInfo(
        heightCm: Int?,
        weightKg: Float?,
        birthDate: LocalDate?,
    ) {
        dataStore.edit { prefs ->
            prefs.setOrRemove(PreferenceKeys.HEIGHT_CM, heightCm)
            prefs.setOrRemove(PreferenceKeys.WEIGHT_KG, weightKg)
            birthDate?.let { prefs[PreferenceKeys.BIRTH_DATE] = it.format(dateFormatter) }
        }
    }

    suspend fun updateDisplayName(name: String?) {
        dataStore.edit { it.setOrRemove(PreferenceKeys.DISPLAY_NAME, cleanDisplayName(name)) }
    }

    suspend fun updateCyclePreferences(
        avgCycleLength: Int,
        avgPeriodLength: Int,
    ) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.AVG_CYCLE_LENGTH] = avgCycleLength
            prefs[PreferenceKeys.AVG_PERIOD_LENGTH] = avgPeriodLength
        }
    }

    suspend fun updateNfpMethod(method: String) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.NFP_METHOD] = method
        }
    }

    /** Null turns them back on. */
    suspend fun updateReminderPause(until: LocalDate?) {
        dataStore.edit { it.setOrRemove(PreferenceKeys.REMINDER_PAUSE_END, until?.format(dateFormatter)) }
    }

    suspend fun updateReminder(enabled: Boolean, time: String) {
        dataStore.edit { prefs ->
            // The period reminder used this time too, and keeps it when the daily one moves.
            if (prefs[PreferenceKeys.PERIOD_REMINDER_TIME] == null) {
                prefs[PreferenceKeys.PERIOD_REMINDER_TIME] = prefs[PreferenceKeys.REMINDER_TIME] ?: "08:00 AM"
            }
            prefs[PreferenceKeys.REMINDER_ENABLED] = enabled
            prefs[PreferenceKeys.REMINDER_TIME] = time
        }
    }

    suspend fun updatePeriodReminder(enabled: Boolean, time: String, daysBefore: Int) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.PERIOD_REMINDER_ENABLED] = enabled
            prefs[PreferenceKeys.PERIOD_REMINDER_TIME] = time
            prefs[PreferenceKeys.PERIOD_REMINDER_DAYS] = daysBefore
        }
    }

    suspend fun markPeriodReminderSent(cycleStart: LocalDate, nextPeriod: LocalDate? = null) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.PERIOD_REMINDER_SENT_FOR] = cycleStart.format(dateFormatter)
            prefs.setOrRemove(PreferenceKeys.PERIOD_REMINDER_SENT_DATE, nextPeriod?.format(dateFormatter))
        }
    }

    suspend fun updateFertileReminder(enabled: Boolean) {
        dataStore.edit { it[PreferenceKeys.FERTILE_REMINDER_ENABLED] = enabled }
    }

    suspend fun markFertileReminderSent(cycleStart: LocalDate) {
        dataStore.edit { it[PreferenceKeys.FERTILE_REMINDER_SENT_FOR] = cycleStart.format(dateFormatter) }
    }

    suspend fun updatePillReminder(
        enabled: Boolean,
        time: String,
        activeDays: Int,
        breakDays: Int,
        packStart: LocalDate?,
    ) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.PILL_REMINDER_ENABLED] = enabled
            prefs[PreferenceKeys.PILL_REMINDER_TIME] = time
            prefs[PreferenceKeys.PILL_ACTIVE_DAYS] = activeDays
            prefs[PreferenceKeys.PILL_BREAK_DAYS] = breakDays
            if (packStart == null) {
                prefs.remove(PreferenceKeys.PILL_PACK_START)
            } else {
                prefs[PreferenceKeys.PILL_PACK_START] = packStart.format(dateFormatter)
            }
        }
    }

    suspend fun markPillTaken(date: LocalDate) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.PILL_TAKEN_DATES] =
                prefs[PreferenceKeys.PILL_TAKEN_DATES].orEmpty() + date.format(dateFormatter)
        }
    }

    suspend fun updateWellbeingCheck(enabled: Boolean, time: String) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.WELLBEING_CHECK_ENABLED] = enabled
            prefs[PreferenceKeys.WELLBEING_CHECK_TIME] = time
        }
    }

    suspend fun updateDiscreetNotifications(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.DISCREET_NOTIFICATIONS] = enabled
        }
    }

    suspend fun updateHealthConnectWritePeriods(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.HEALTH_CONNECT_WRITE_PERIODS] = enabled
        }
    }

    suspend fun updateStepGoal(stepGoal: Int?) = updateGoal(PreferenceKeys.STEP_GOAL, stepGoal)

    suspend fun updateActiveCalorieGoal(goal: Int?) = updateGoal(PreferenceKeys.ACTIVE_CALORIE_GOAL, goal)

    suspend fun updateWellbeingMultiplier(phase: WellbeingPhase, multiplier: Float) {
        dataStore.edit { prefs -> prefs[PreferenceKeys.multiplier(phase)] = multiplier }
    }

    private suspend fun updateGoal(key: Preferences.Key<Int>, goal: Int?) {
        dataStore.edit { prefs ->
            if (goal != null && goal > 0) prefs[key] = goal else prefs.remove(key)
        }
    }

    suspend fun dismissWellbeingForDate(date: LocalDate) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.WELLBEING_DISMISSED_DATE] = date.format(dateFormatter)
        }
    }

    suspend fun markBackedUp() {
        dataStore.edit { it[PreferenceKeys.LAST_BACKUP_DATE] = LocalDate.now().format(dateFormatter) }
    }

    suspend fun updateDeveloperOptions(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.DEVELOPER_OPTIONS_ENABLED] = enabled
            // Turning them off must not leave the app stuck on a fake date.
            if (!enabled) prefs.remove(PreferenceKeys.SIMULATED_DATE)
        }
        // Or on a fake pregnancy, with no way left to end it.
        if (!enabled) endPregnancyPreview()
    }

    /**
     * Developer options: replaces the cycle history entered at onboarding in one write.
     * When [loggedDays] is given it also replaces every logged day, and the onboarding
     * period scores go because they belong to the old last period.
     */
    suspend fun updateOnboardingCycleData(
        lastPeriodDate: LocalDate,
        priorCycleLengths: List<Int>,
        loggedDays: List<CycleDay>? = null,
    ) {
        if (loggedDays != null) {
            // Days first. A crash before the profile write keeps the old profile and the new days.
            saveLoggedCycleDays(loggedDays)
        }
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.LAST_PERIOD_DATE] = lastPeriodDate.format(dateFormatter)
            prefs[PreferenceKeys.PRIOR_CYCLE_LENGTHS] = priorCycleLengths.joinToString(",")
            if (loggedDays != null) prefs.remove(PreferenceKeys.LAST_PERIOD_DAILY_SCORES)
        }
    }

    /** Partner mode finishes onboarding without any cycle data. */
    suspend fun markOnboardingCompleted() {
        dataStore.edit { it[PreferenceKeys.ONBOARDING_COMPLETED] = true }
    }

    /** Developer options: sends the user back through onboarding. Nothing is deleted until it finishes. */
    suspend fun resetOnboarding() {
        // Onboarding again should start from the real pregnancy, not a preview.
        endPregnancyPreview()
        dataStore.edit { it[PreferenceKeys.ONBOARDING_COMPLETED] = false }
    }

    /**
     * Developer options: swaps in preview pregnancy records from [transform]. The real records are
     * copied to a file once, before the first change, so [endPregnancyPreview] can put them back
     * even after a process death.
     */
    suspend fun showPregnancyPreview(
        transform: (List<PregnancyRecord>) -> List<PregnancyRecord>,
    ): PregnancyPreviewResult = previewGate.withLock {
        val file = pregnancyPreviewSnapshot ?: return@withLock PregnancyPreviewResult.NOT_COPIED
        // A new preview starts from the real appointments. A leftover file would hide them.
        if (!file.exists()) discardAppointmentSandbox()
        val current = userProfile.first().pregnancyRecords
        val copied = runCatching {
            if (!withContext(Dispatchers.IO) { file.exists() }) writeSealedText(file, json.encodeToString(current))
        }.isSuccess && file.isFile
        _pregnancyPreviewOn.value = file.exists()
        if (!copied) return@withLock PregnancyPreviewResult.NOT_COPIED
        val wrote = runCatching {
            val raw = json.encodeToString(transform(current))
            dataStore.edit { it[PreferenceKeys.PREGNANCY_RECORDS] = raw }
        }.isSuccess
        if (wrote) PregnancyPreviewResult.SHOWN else PregnancyPreviewResult.NOT_SAVED
    }

    /**
     * Puts the real pregnancy records back and ends the preview. Returns false when the saved copy
     * can't be read or written back; it stays on disk then, so nothing is lost.
     */
    suspend fun endPregnancyPreview(): Boolean = previewGate.withLock {
        val file = pregnancyPreviewSnapshot
        if (file == null) {
            discardAppointmentSandbox()
            return@withLock true
        }
        val ended = runCatching {
            val raw = readSealedText(file)
            if (raw != null) {
                json.decodeFromString<List<PregnancyRecord>>(raw)
                dataStore.edit { it[PreferenceKeys.PREGNANCY_RECORDS] = raw }
                withContext(Dispatchers.IO) { file.delete() }
            }
        }.isSuccess
        _pregnancyPreviewOn.value = file.exists()
        // Drop preview appointments only once the real pregnancy is back. A failed end keeps both.
        if (!_pregnancyPreviewOn.value) discardAppointmentSandbox()
        ended
    }

    /** The pregnancy records a backup should keep: the saved real ones while a preview is on. */
    suspend fun realPregnancyRecords(): List<PregnancyRecord> = previewGate.withLock {
        val saved = pregnancyPreviewSnapshot?.let { file ->
            runCatching {
                readSealedText(file)?.let { json.decodeFromString<List<PregnancyRecord>>(it) }
            }.getOrNull()
        }
        saved ?: userProfile.first().pregnancyRecords
    }

    /**
     * The first start after the update rewrites the plain settings file sealed right away, not only at the next change.
     * Safe to call at every start. A failed write (full disk) leaves the plain file, which still reads, for next time.
     */
    suspend fun sealPlainFiles() {
        runCatching { dataStore.edit { it[PreferenceKeys.SETTINGS_SEALED] = true } }
            .onFailure { logger.log(Level.WARNING, "Couldn't seal the settings file yet", it) }
        val lock = dataLock ?: return
        // The preview gate keeps the preview's own writes out of the way.
        previewGate.withLock {
            listOfNotNull(profilePhoto, pregnancyPreviewSnapshot, appointmentPreviewFile).forEach { file ->
                runCatching {
                    // A .tmp left at start is from a write that never finished, and it would stay plain.
                    val bytes = withContext(Dispatchers.IO) {
                        File(file.path + ".tmp").delete()
                        file.takeIf { it.isFile }?.readBytes()
                    }
                    if (bytes != null && !DataLock.isSealed(bytes)) lock.writeSealed(file, bytes)
                }.onFailure { logger.log(Level.WARNING, "Couldn't seal ${file.name} yet", it) }
            }
        }
    }

    /** Deletes everything in this store, app lock and partner keys included, and the profile photo. */
    suspend fun wipeAllData() {
        // Day database first. A crash can't leave the file on disk after the prefs flag is already gone.
        dayStore.wipe()
        // Files go first, so screens that react to the cleared store find them gone.
        profilePhoto?.let {
            withContext(Dispatchers.IO) {
                it.delete()
                File(it.path + ".tmp").delete()
            }
        }
        pregnancyPreviewSnapshot?.let {
            withContext(Dispatchers.IO) { it.delete() }
            _pregnancyPreviewOn.value = false
        }
        discardAppointmentSandbox()
        dataStore.edit { it.clear() }
        onWipe?.invoke()
    }

    suspend fun updateBlockScreenshots(enabled: Boolean) {
        dataStore.edit { it[PreferenceKeys.BLOCK_SCREENSHOTS] = enabled }
    }

    suspend fun updateSimulatedDate(date: LocalDate?) {
        dataStore.edit { prefs ->
            if (date == null) {
                prefs.remove(PreferenceKeys.SIMULATED_DATE)
            } else {
                prefs[PreferenceKeys.SIMULATED_DATE] = date.format(dateFormatter)
            }
        }
    }

    suspend fun updatePlainAppIcon(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.PLAIN_APP_ICON] = enabled
        }
    }

    /** Only changes what the Day log shows. Logged data is never touched. */
    suspend fun updateDayLogSectionHidden(section: String, hidden: Boolean) {
        dataStore.edit { prefs ->
            val current = prefs[PreferenceKeys.HIDDEN_DAY_LOG_SECTIONS].orEmpty()
            prefs[PreferenceKeys.HIDDEN_DAY_LOG_SECTIONS] = if (hidden) current + section else current - section
        }
    }

    suspend fun updateHormonalBirthControl(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.HORMONAL_BIRTH_CONTROL] = enabled
        }
    }

    /** Saves the method and the fertility flag together, so the old switch can't disagree with it. */
    suspend fun updateBirthControlMethod(method: BirthControlMethod) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.BIRTH_CONTROL_METHOD] = method.name
            prefs[PreferenceKeys.HORMONAL_BIRTH_CONTROL] = method.hidesFertility()
        }
    }

    suspend fun updatePatchReminder(enabled: Boolean, time: String, start: LocalDate?) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.PATCH_REMINDER_ENABLED] = enabled
            prefs[PreferenceKeys.PATCH_REMINDER_TIME] = time
            prefs.setOrRemove(PreferenceKeys.PATCH_START, start?.format(dateFormatter))
        }
    }

    suspend fun updateRingReminder(enabled: Boolean, time: String, start: LocalDate?) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.RING_REMINDER_ENABLED] = enabled
            prefs[PreferenceKeys.RING_REMINDER_TIME] = time
            prefs.setOrRemove(PreferenceKeys.RING_START, start?.format(dateFormatter))
        }
    }

    suspend fun updateShotReminder(enabled: Boolean, time: String, anchor: LocalDate?, weeks: Int) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.SHOT_REMINDER_ENABLED] = enabled
            prefs[PreferenceKeys.SHOT_REMINDER_TIME] = time
            prefs.setOrRemove(PreferenceKeys.SHOT_ANCHOR, anchor?.format(dateFormatter))
            prefs[PreferenceKeys.SHOT_INTERVAL_WEEKS] = weeks.coerceIn(SHOT_WEEK_RANGE)
        }
    }

    suspend fun updateImplantReminder(enabled: Boolean, time: String, replaceDate: LocalDate?) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.IMPLANT_REMINDER_ENABLED] = enabled
            prefs[PreferenceKeys.IMPLANT_REMINDER_TIME] = time
            prefs.setOrRemove(PreferenceKeys.IMPLANT_REPLACE_DATE, replaceDate?.format(dateFormatter))
        }
    }

    suspend fun updateIudReminder(enabled: Boolean, time: String, replaceDate: LocalDate?) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.IUD_REMINDER_ENABLED] = enabled
            prefs[PreferenceKeys.IUD_REMINDER_TIME] = time
            prefs.setOrRemove(PreferenceKeys.IUD_REPLACE_DATE, replaceDate?.format(dateFormatter))
        }
    }

    suspend fun updateTemperatureReminder(enabled: Boolean, time: String) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.TEMPERATURE_REMINDER_ENABLED] = enabled
            prefs[PreferenceKeys.TEMPERATURE_REMINDER_TIME] = time
        }
    }

    suspend fun markBirthControlDone(method: BirthControlMethod, date: LocalDate) {
        val token = birthControlDoneToken(method, date)
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.BIRTH_CONTROL_DONE] =
                prefs[PreferenceKeys.BIRTH_CONTROL_DONE].orEmpty() + token
        }
    }

    suspend fun updateBreastfeeding(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.BREASTFEEDING] = enabled
        }
    }

    suspend fun updateBodyFrame(frame: BodyFrame) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.BODY_FRAME] = frame.name
        }
    }

    suspend fun updateTemperatureUnit(unit: TemperatureUnit) {
        dataStore.edit { prefs -> prefs[PreferenceKeys.TEMPERATURE_UNIT] = unit.name }
    }

    suspend fun updateBodyUnit(unit: BodyUnit) {
        dataStore.edit { prefs -> prefs[PreferenceKeys.BODY_UNIT] = unit.name }
    }

    suspend fun updateWeekStart(weekStart: WeekStart) {
        dataStore.edit { prefs -> prefs[PreferenceKeys.WEEK_START] = weekStart.name }
    }

    suspend fun updatePredictionPolicy(policy: PredictionPolicy) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.PREDICTION_POLICY] = policy.name
        }
    }

    suspend fun startPregnancy(lastPeriodDate: LocalDate, dueDate: LocalDate, lastPeriodCounted: Boolean = false) {
        val record = PregnancyRecord(
            id = UUID.randomUUID().toString(),
            lastPeriodDate = lastPeriodDate.format(dateFormatter),
            dueDate = dueDate.format(dateFormatter),
            lastPeriodCounted = lastPeriodCounted,
        )
        editPregnancyRecords { records ->
            if (records.any { it.endedDate == null }) records else records + record
        }
    }

    /** A last period that was counted back from the old due date moves along. One she picked stays. */
    suspend fun updatePregnancyDueDate(dueDate: LocalDate) {
        val formatted = dueDate.format(dateFormatter)
        val counted = PregnancyDates.lastPeriodFromDueDate(dueDate).format(dateFormatter)
        editPregnancyRecords { records ->
            records.map {
                when {
                    it.endedDate != null -> it
                    it.lastPeriodCounted -> it.copy(dueDate = formatted, lastPeriodDate = counted)
                    else -> it.copy(dueDate = formatted)
                }
            }
        }
    }

    /**
     * Ends the running pregnancy. A birth also turns "Get pregnant" back into plain tracking, she got there.
     * A pill, patch, ring or shot start from before the end goes too, so its reminder waits for a new date
     * instead of coming back the next morning with the rhythm from before the pregnancy.
     */
    suspend fun endPregnancy(endedDate: LocalDate, hideAfterEnd: Boolean, outcome: String? = null) {
        if (userProfile.first().activePregnancy == null) return
        dataStore.edit { prefs ->
            if (outcome == Postpartum.BIRTH && prefs[PreferenceKeys.TRACKING_GOAL] == TrackingGoal.TRYING_TO_CONCEIVE.name) {
                prefs[PreferenceKeys.TRACKING_GOAL] = TrackingGoal.CYCLE.name
            }
            listOf(PreferenceKeys.PILL_PACK_START, PreferenceKeys.PATCH_START, PreferenceKeys.RING_START, PreferenceKeys.SHOT_ANCHOR)
                .filter { prefs.localDate(it)?.isBefore(endedDate) == true }
                .forEach { prefs.remove(it) }
        }
        val formatted = endedDate.format(dateFormatter)
        editPregnancyRecords { records ->
            records.map {
                if (it.endedDate == null) it.copy(endedDate = formatted, hideAfterEnd = hideAfterEnd, outcome = outcome) else it
            }
        }
    }

    /** Pregnancy mode was a mistake. Only the record goes, so the cycle runs on as if it had never been there. */
    suspend fun removeActivePregnancy() {
        editPregnancyRecords { records -> records.filter { it.endedDate != null } }
    }

    /** Saves the first day of the period that came back on the pregnancy that ended last. Null takes it off again. */
    suspend fun updatePeriodBackDate(date: LocalDate?) {
        val formatted = date?.format(dateFormatter)
        editPregnancyRecords { records ->
            val last = records.filter { it.endedDate != null }.maxByOrNull { it.endedDate.orEmpty() }
            records.map { if (it.id == last?.id) it.copy(periodBackDate = formatted) else it }
        }
    }

    private suspend fun editPregnancyRecords(transform: (List<PregnancyRecord>) -> List<PregnancyRecord>) {
        dataStore.editGuardedJsonList(
            PreferenceKeys.PREGNANCY_RECORDS,
            PreferenceKeys.PREGNANCY_RECORDS_CORRUPT_BACKUP,
            transform,
        )
    }

    suspend fun startContraction(nowEpochMs: Long) {
        editContractionSessions { sessions ->
            ContractionStats.startContraction(sessions, UUID.randomUUID().toString(), nowEpochMs)
        }
    }

    suspend fun stopActiveContraction(nowEpochMs: Long) {
        editContractionSessions { sessions ->
            ContractionStats.stopActiveContraction(sessions, nowEpochMs)
        }
    }

    suspend fun deleteContractions(part: ContractionSession) {
        editContractionSessions { ContractionStats.delete(it, part) }
    }

    suspend fun restoreContractions(part: ContractionSession) {
        editContractionSessions { ContractionStats.restore(it, part) }
    }

    suspend fun startNewContractionSession(nowEpochMs: Long) {
        editContractionSessions { sessions ->
            ContractionStats.startNewSession(sessions, UUID.randomUUID().toString(), nowEpochMs)
        }
    }

    suspend fun updateContractionAlertRule(rule: ContractionAlertRule?) {
        editUnlessPreview(preview = { it.copy(alertRule = rule) }) {
            dataStore.edit { prefs ->
                if (rule == null) {
                    prefs.remove(PreferenceKeys.CONTRACTION_ALERT_RULE)
                } else {
                    prefs[PreferenceKeys.CONTRACTION_ALERT_RULE] = json.encodeToString(rule)
                }
            }
        }
    }

    private suspend fun editContractionSessions(
        transform: (List<ContractionSession>) -> List<ContractionSession>,
    ) {
        editUnlessPreview(preview = { it.copy(contractions = transform(it.contractions)) }) {
            dataStore.editGuardedJsonList(
                PreferenceKeys.CONTRACTION_SESSIONS,
                PreferenceKeys.CONTRACTION_SESSIONS_CORRUPT_BACKUP,
                transform,
            )
        }
    }

    suspend fun startKickSession(nowEpochMs: Long) {
        editKickSessions { sessions ->
            KickSessions.startSession(sessions, UUID.randomUUID().toString(), nowEpochMs)
        }
    }

    suspend fun incrementKickCount() {
        editKickSessions { sessions ->
            KickSessions.incrementActiveSession(sessions)
        }
    }

    suspend fun finishKickSession(nowEpochMs: Long) {
        editKickSessions { sessions ->
            KickSessions.finishActiveSession(sessions, nowEpochMs)
        }
    }

    private suspend fun editKickSessions(transform: (List<KickSession>) -> List<KickSession>) {
        editUnlessPreview(preview = { it.copy(kicks = transform(it.kicks)) }) {
            dataStore.editGuardedJsonList(
                PreferenceKeys.KICK_SESSIONS,
                PreferenceKeys.KICK_SESSIONS_CORRUPT_BACKUP,
                transform,
            )
        }
    }

    suspend fun saveAppointment(appointment: Appointment) {
        val clean = Appointments.normalize(appointment) ?: return
        editAppointmentLists(appointments = { list -> list.filterNot { it.id == clean.id } + clean })
    }

    suspend fun deleteAppointment(id: String) {
        editAppointmentLists(appointments = { list -> list.filterNot { it.id == id } })
    }

    suspend fun saveQuestion(question: AppointmentQuestion) {
        val clean = Appointments.normalize(question) ?: return
        editAppointmentLists(questions = { list -> list.filterNot { it.id == clean.id } + clean })
    }

    suspend fun deleteQuestion(id: String) {
        editAppointmentLists(questions = { list -> list.filterNot { it.id == id } })
    }

    suspend fun setQuestionAsked(id: String, asked: Boolean) {
        editAppointmentLists(questions = { list ->
            list.map { if (it.id == id) it.copy(asked = asked) else it }
        })
    }

    private suspend fun editAppointmentLists(
        appointments: ((List<Appointment>) -> List<Appointment>)? = null,
        questions: ((List<AppointmentQuestion>) -> List<AppointmentQuestion>)? = null,
    ) {
        editUnlessPreview(
            preview = { current ->
                current.copy(
                    appointments = appointments?.invoke(current.appointments) ?: current.appointments,
                    questions = questions?.invoke(current.questions) ?: current.questions,
                )
            },
        ) {
            if (appointments != null) {
                dataStore.editGuardedJsonList(
                    PreferenceKeys.APPOINTMENTS,
                    PreferenceKeys.APPOINTMENTS_CORRUPT_BACKUP,
                ) { appointments(it) }
            }
            if (questions != null) {
                dataStore.editGuardedJsonList(
                    PreferenceKeys.APPOINTMENT_QUESTIONS,
                    PreferenceKeys.APPOINTMENT_QUESTIONS_CORRUPT_BACKUP,
                ) { questions(it) }
            }
        }
    }

    /**
     * Runs [edit] on what's stored. While the preview is on, [preview] changes the copy in
     * [appointmentPreviewFile] instead and what's stored stays put. The first change copies
     * the real lists into that file, so the screens still show them.
     */
    private suspend fun editUnlessPreview(
        preview: (PregnancyPreviewCopy) -> PregnancyPreviewCopy,
        edit: suspend () -> Unit,
    ) {
        previewGate.withLock {
            if (_pregnancyPreviewOn.value) {
                loadAppointmentSandbox()
                val current = appointmentSandbox.value ?: PregnancyPreviewCopy(
                    appointments = appointments.first(),
                    questions = appointmentQuestions.first(),
                    contractions = contractionSessions.first(),
                    alertRule = contractionAlertRule.first(),
                    kicks = kickSessions.first(),
                )
                persistAppointmentSandbox(preview(current))
            } else {
                edit()
            }
        }
    }

    /**
     * Not in the constructor: the file is sealed, and opening it can have to wait for the key.
     * Everything that reads or changes the copy comes through here first, so nothing sees it half loaded.
     */
    private suspend fun loadAppointmentSandbox() {
        if (sandboxLoaded) return
        sandboxGate.withLock {
            if (sandboxLoaded) return
            appointmentSandbox.value = readAppointmentSandbox()
            sandboxLoaded = true
        }
    }

    private suspend fun readAppointmentSandbox(): PregnancyPreviewCopy? {
        val file = appointmentPreviewFile ?: return null
        val raw = try {
            readSealedText(file) ?: return null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Same as a damaged plain file before.
            return PregnancyPreviewCopy()
        }
        return runCatching { json.decodeFromString<PregnancyPreviewCopy>(raw) }
            .getOrDefault(PregnancyPreviewCopy())
    }

    private suspend fun persistAppointmentSandbox(copy: PregnancyPreviewCopy) {
        val file = appointmentPreviewFile
        if (file != null) writeSealedText(file, json.encodeToString(copy))
        appointmentSandbox.value = copy
    }

    /** Null when [file] isn't there. Waits while the key can't be read, throws when a sealed file is damaged. */
    private suspend fun readSealedText(file: File): String? {
        val bytes = withContext(Dispatchers.IO) { file.takeIf { it.isFile }?.readBytes() } ?: return null
        return (dataLock?.open(bytes) ?: bytes).decodeToString()
    }

    private suspend fun writeSealedText(file: File, text: String) {
        val plain = text.encodeToByteArray()
        val bytes = dataLock?.seal(plain) ?: plain
        withContext(Dispatchers.IO) { writeAtomically(file, bytes) }
    }

    private suspend fun discardAppointmentSandbox() {
        loadAppointmentSandbox()
        val file = appointmentPreviewFile
        if (file != null) {
            file.delete()
            file.parentFile?.let { parent -> File(parent, "${file.name}.tmp").delete() }
        }
        appointmentSandbox.value = null
    }

    /**
     * Merges backup records into the stored ones in one write. Backup wins on the same id and other records stay,
     * but an older backup never undoes anything that ended since it was made.
     */
    suspend fun restorePregnancyData(
        pregnancies: List<PregnancyRecord>,
        contractionSessions: List<ContractionSession>,
        kickSessions: List<KickSession>,
        appointments: List<Appointment> = emptyList(),
        appointmentQuestions: List<AppointmentQuestion> = emptyList(),
    ) {
        val errors = mutableListOf<Throwable>()
        dataStore.edit { prefs ->
            errors.clear()
            prefs.editJsonList<PregnancyRecord>(
                PreferenceKeys.PREGNANCY_RECORDS,
                PreferenceKeys.PREGNANCY_RECORDS_CORRUPT_BACKUP,
            ) { current ->
                mergeRestoredPregnancies(current, pregnancies).sortedBy { it.lastPeriodDate }
            }?.let(errors::add)
            prefs.editJsonList<ContractionSession>(
                PreferenceKeys.CONTRACTION_SESSIONS,
                PreferenceKeys.CONTRACTION_SESSIONS_CORRUPT_BACKUP,
            ) { current ->
                mergeRestoredContractions(current, contractionSessions).sortedBy { it.startedAtEpochMs }
            }?.let(errors::add)
            prefs.editJsonList<KickSession>(
                PreferenceKeys.KICK_SESSIONS,
                PreferenceKeys.KICK_SESSIONS_CORRUPT_BACKUP,
            ) { current ->
                mergeRestoredKicks(current, kickSessions).sortedBy { it.startedAtEpochMs }
            }?.let(errors::add)
            prefs.editJsonList<Appointment>(
                PreferenceKeys.APPOINTMENTS,
                PreferenceKeys.APPOINTMENTS_CORRUPT_BACKUP,
            ) { current ->
                mergeById(current, appointments) { it.id }.sortedWith(compareBy({ it.date }, { it.id }))
            }?.let(errors::add)
            prefs.editJsonList<AppointmentQuestion>(
                PreferenceKeys.APPOINTMENT_QUESTIONS,
                PreferenceKeys.APPOINTMENT_QUESTIONS_CORRUPT_BACKUP,
            ) { current ->
                mergeById(current, appointmentQuestions) { it.id }
            }?.let(errors::add)
        }
        errors.firstOrNull()?.let { throw IllegalStateException("Refusing to overwrite corrupt pregnancy data", it) }
    }

    suspend fun updateTrackingGoal(goal: TrackingGoal) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.TRACKING_GOAL] = goal.name
        }
    }

    /** Reads and writes in one edit, so quick taps on different controls don't undo each other. */
    suspend fun updateAppearance(transform: (Appearance) -> Appearance) {
        var failure: Throwable? = null
        dataStore.edit { prefs ->
            val check = prefs.decodeForWriteOrBackup<CustomPalette>(
                PreferenceKeys.CUSTOM_PALETTE,
                PreferenceKeys.CUSTOM_PALETTE_CORRUPT_BACKUP,
            )
            failure = check.exceptionOrNull()
            if (failure != null) return@edit
            val appearance = transform(prefs.appearance())
            prefs[PreferenceKeys.THEME_MODE] = appearance.mode.name
            prefs[PreferenceKeys.PALETTE_STYLE] = appearance.style.name
            prefs[PreferenceKeys.THEME_CONTRAST] = appearance.contrast.name
            prefs[PreferenceKeys.PURE_BLACK] = appearance.pureBlack
            prefs.setOrRemove(PreferenceKeys.THEME_SEED, appearance.seed)
            prefs.setOrRemove(PreferenceKeys.THEME_PRESET, appearance.preset?.name)
            prefs.setOrRemove(PreferenceKeys.CUSTOM_PALETTE, appearance.custom?.let { json.encodeToString(it) })
            prefs[PreferenceKeys.SHAPE_COLOR] = appearance.shapeColor.name
            prefs.setOrRemove(PreferenceKeys.SHAPE_CUSTOM, appearance.shapeCustom)
        }
        failure?.let { throw IllegalStateException("Refusing to overwrite corrupt ${PreferenceKeys.CUSTOM_PALETTE.name}", it) }
    }

    internal suspend fun editPreferences(transform: (MutablePreferences) -> Unit) {
        dataStore.edit(transform)
    }

    private suspend fun migrateLocked(stopAfter: CycleDayMigrationStop?) {
        if (!migrateLegacy) return
        val raw = dataStore.data.first()[PreferenceKeys.LOGGED_CYCLE_DAYS] ?: return
        val rows = rowsFromLegacyBlob(raw)
        if (rows == null) {
            dataStore.edit { prefs ->
                val junk = prefs[PreferenceKeys.LOGGED_CYCLE_DAYS] ?: return@edit
                if (prefs[PreferenceKeys.DAY_LOG_CORRUPT_BACKUP] == null) {
                    prefs[PreferenceKeys.DAY_LOG_CORRUPT_BACKUP] = junk
                }
            }
            logger.log(Level.WARNING, "Day log blob could not be copied, leaving it in place")
            return
        }
        if (dataStore.data.first()[PreferenceKeys.CYCLE_DAYS_IN_STORE] == true) {
            // Days already moved, so this blob is from an older version that ran in between, or from a crash
            // right after the move. Only fill in the dates the store doesn't have.
            dayStore.ensureOpen()
            val known = dayStore.rows.first().mapTo(HashSet()) { it.date }
            rows.filterNot { it.date in known }.forEach { dayStore.upsert(it) }
            dataStore.edit { it.remove(PreferenceKeys.LOGGED_CYCLE_DAYS) }
            return
        }
        dayStore.replaceAll(rows)
        if (stopAfter == CycleDayMigrationStop.AFTER_INSERT) return
        val count = dayStore.count()
        if (count != rows.size) {
            logger.log(Level.WARNING, "Day log copy has $count rows, expected ${rows.size}, leaving the blob")
            return
        }
        if (stopAfter == CycleDayMigrationStop.AFTER_VERIFY) return
        // Flag first, then delete the blob. A crash between the two keeps both copies.
        dataStore.edit { it[PreferenceKeys.CYCLE_DAYS_IN_STORE] = true }
        if (stopAfter == CycleDayMigrationStop.AFTER_MARK) return
        dataStore.edit { it.remove(PreferenceKeys.LOGGED_CYCLE_DAYS) }
    }

    private suspend fun legacyBlobIsSource(): Boolean {
        val prefs = dataStore.data.first()
        return prefs[PreferenceKeys.LOGGED_CYCLE_DAYS] != null &&
            prefs[PreferenceKeys.CYCLE_DAYS_IN_STORE] != true
    }

    private suspend fun legacyDays(): List<CycleDay> =
        dataStore.data.first()
            .decodeJsonOrNull<List<StoredCycleDay>>(PreferenceKeys.LOGGED_CYCLE_DAYS)
            .orEmpty()
            .mapNotNull { it.toCycleDay() }

    private suspend fun writeLegacyDays(days: List<CycleDay>) {
        val stored = days.map { it.toStored() }
        dataStore.editGuardedJsonList<StoredCycleDay>(
            PreferenceKeys.LOGGED_CYCLE_DAYS,
            PreferenceKeys.DAY_LOG_CORRUPT_BACKUP,
        ) { stored }
    }

    private suspend fun markDaysInStore() {
        if (dataStore.data.first()[PreferenceKeys.CYCLE_DAYS_IN_STORE] == true) return
        dataStore.edit { it[PreferenceKeys.CYCLE_DAYS_IN_STORE] = true }
    }

    private fun resolveLoggedDays(prefs: Preferences, rows: List<CycleDayRow>): List<CycleDay>? {
        if (prefs[PreferenceKeys.CYCLE_DAYS_IN_STORE] == true) {
            return rows.mapNotNull { row ->
                runCatching { json.decodeFromString<StoredCycleDay>(row.json).toCycleDay() }.getOrNull()
            }
        }
        if (PreferenceKeys.LOGGED_CYCLE_DAYS !in prefs) return null
        return prefs.decodeJsonOrNull<List<StoredCycleDay>>(PreferenceKeys.LOGGED_CYCLE_DAYS)
            .orEmpty()
            .mapNotNull { it.toCycleDay() }
    }

    private fun CycleDay.toRow() = CycleDayRow(
        date = date.format(dateFormatter),
        json = json.encodeToString(toStored()),
    )

    /** Keeps each object's original text, so a field this version doesn't know stays in the row. */
    private fun rowsFromLegacyBlob(raw: String): List<CycleDayRow>? {
        val decoded = runCatching { json.decodeFromString<List<StoredCycleDay>>(raw) }.getOrNull() ?: return null
        rawDayRows(raw)?.let { return it }
        val byDate = LinkedHashMap<String, CycleDayRow>()
        decoded.forEach { stored ->
            byDate[stored.date] = CycleDayRow(stored.date, json.encodeToString(stored))
        }
        return byDate.values.toList()
    }

    private fun rawDayRows(raw: String): List<CycleDayRow>? {
        val array = runCatching { json.parseToJsonElement(raw) }.getOrNull() as? JsonArray ?: return null
        val byDate = LinkedHashMap<String, CycleDayRow>()
        for (element in array) {
            val obj = element as? JsonObject ?: return null
            val date = runCatching { obj["date"]?.jsonPrimitive?.contentOrNull }.getOrNull() ?: return null
            byDate[date] = CycleDayRow(date, element.toString())
        }
        return byDate.values.toList()
    }
}

// Appearance

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** The five Material colour packs offered. Older stored styles read back as Vibrant. */
val ColorPacks = setOf(
    PaletteStyle.TonalSpot, PaletteStyle.Expressive, PaletteStyle.Vibrant, PaletteStyle.Monochrome, PaletteStyle.FruitSalad,
)

/** Contrast levels from the Material colour spec. */
enum class ThemeContrast(val level: Double) { STANDARD(0.0), MEDIUM(0.5), HIGH(1.0) }

data class Appearance(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val style: PaletteStyle = PaletteStyle.Vibrant,
    val contrast: ThemeContrast = ThemeContrast.STANDARD,
    val pureBlack: Boolean = false,
    /** ARGB seed colour. Null means the wallpaper colour on Android 12+, Solene purple below. */
    val seed: Int? = null,
    /** A named theme like Catppuccin Mocha. It replaces the seed engine while set. */
    val preset: ThemePreset? = null,
    /** The user's own palette, shown when [preset] is Custom. Kept while other presets are tried. */
    val custom: CustomPalette? = null,
    /** Fill for badges, blobs and the Home cookie. */
    val shapeColor: ShapeColor = ShapeColor.MIXED,
    /** ARGB used when [shapeColor] is CUSTOM. */
    val shapeCustom: Int? = null,
)

/** Mixed keeps each shape's own colour role. */
enum class ShapeColor { MIXED, PRIMARY, SECONDARY, TERTIARY, CUSTOM }

/** ARGB colours the user picked. Text, surfaces and on-colours are derived from them. */
@Serializable
data class CustomPalette(val background: Int, val primary: Int, val secondary: Int, val tertiary: Int)

/** Unknown stored names fall back to the defaults. */
private fun Preferences.appearance() = Appearance(
    mode = this[PreferenceKeys.THEME_MODE].toEnumOrNull<ThemeMode>() ?: ThemeMode.SYSTEM,
    style = this[PreferenceKeys.PALETTE_STYLE].toEnumOrNull<PaletteStyle>()?.takeIf { it in ColorPacks } ?: PaletteStyle.Vibrant,
    contrast = this[PreferenceKeys.THEME_CONTRAST].toEnumOrNull<ThemeContrast>() ?: ThemeContrast.STANDARD,
    pureBlack = this[PreferenceKeys.PURE_BLACK] ?: false,
    seed = this[PreferenceKeys.THEME_SEED],
    preset = this[PreferenceKeys.THEME_PRESET].toEnumOrNull<ThemePreset>(),
    custom = decodeJsonOrNull<CustomPalette>(PreferenceKeys.CUSTOM_PALETTE),
    shapeColor = this[PreferenceKeys.SHAPE_COLOR].toEnumOrNull<ShapeColor>() ?: ShapeColor.MIXED,
    shapeCustom = this[PreferenceKeys.SHAPE_CUSTOM],
)

private fun <T> MutablePreferences.setOrRemove(key: Preferences.Key<T>, value: T?) {
    if (value == null) remove(key) else this[key] = value
}

private inline fun <reified T : Any> Preferences.decodeJsonOrNull(key: Preferences.Key<String>): T? {
    val raw = this[key] ?: return null
    return runCatching { json.decodeFromString<T>(raw) }
        .onFailure { logger.log(Level.WARNING, "Failed to decode ${key.name}", it) }
        .getOrNull()
}

private inline fun <reified T : Any> MutablePreferences.decodeForWriteOrBackup(
    key: Preferences.Key<String>,
    backupKey: Preferences.Key<String>,
): Result<T?> {
    val raw = this[key] ?: return Result.success(null)
    val decoded = runCatching { json.decodeFromString<T>(raw) }
    val err = decoded.exceptionOrNull() ?: return Result.success(decoded.getOrThrow())
    logger.log(Level.WARNING, "Refusing to overwrite corrupt ${key.name}", err)
    if (this[backupKey] == null) this[backupKey] = raw
    return Result.failure(err)
}

private inline fun <reified T> MutablePreferences.editJsonList(
    key: Preferences.Key<String>,
    backupKey: Preferences.Key<String>,
    transform: (List<T>) -> List<T>,
): Throwable? {
    val decoded = decodeForWriteOrBackup<List<T>>(key, backupKey)
    val err = decoded.exceptionOrNull()
    if (err != null) return err
    this[key] = json.encodeToString(transform(decoded.getOrNull().orEmpty()))
    return null
}

private suspend inline fun <reified T> DataStore<Preferences>.editGuardedJsonList(
    key: Preferences.Key<String>,
    backupKey: Preferences.Key<String>,
    crossinline transform: (List<T>) -> List<T>,
) {
    var failure: Throwable? = null
    edit { prefs ->
        failure = prefs.editJsonList(key, backupKey) { transform(it) }
    }
    failure?.let { throw IllegalStateException("Refusing to overwrite corrupt ${key.name}", it) }
}

internal fun <T> mergeById(current: List<T>, backup: List<T>, id: (T) -> String): List<T> {
    val backupIds = backup.mapTo(HashSet(), id)
    return current.filterNot { id(it) in backupIds } + backup
}

/**
 * Never reopens an ended pregnancy, and never adds a second open one. An older backup doesn't
 * know the day her period came back, so that one stays.
 */
internal fun mergeRestoredPregnancies(current: List<PregnancyRecord>, backup: List<PregnancyRecord>): List<PregnancyRecord> {
    val incoming = backup.filterNot { restored ->
        restored.isActive && current.any { if (it.id == restored.id) !it.isActive else it.isActive }
    }.map { restored ->
        restored.copy(
            periodBackDate = restored.periodBackDate ?: current.find { it.id == restored.id }?.periodBackDate,
        )
    }
    return mergeById(current, incoming) { it.id }
}

/** Keeps contractions timed since the backup, and a stopped one stays stopped. */
internal fun mergeRestoredContractions(
    current: List<ContractionSession>,
    backup: List<ContractionSession>,
): List<ContractionSession> {
    val stored = current.associateBy { it.id }
    val incoming = backup.map { session ->
        val mine = stored[session.id] ?: return@map session
        val entries = (mine.entries + session.entries)
            .sortedBy { it.endEpochMs != null } // finished ones last, so they win below
            .associateBy { it.startEpochMs }
            .values
            .sortedBy { it.startEpochMs }
        session.copy(entries = entries)
    }
    return mergeById(current, incoming) { it.id }
}

/** A finished kick session stays finished. */
internal fun mergeRestoredKicks(current: List<KickSession>, backup: List<KickSession>): List<KickSession> {
    val finished = current.filter { it.endedAtEpochMs != null }.mapTo(HashSet()) { it.id }
    return mergeById(current, backup.filterNot { it.endedAtEpochMs == null && it.id in finished }) { it.id }
}
