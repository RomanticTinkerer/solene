package com.solene.app.ui.settings

import android.content.Context
import androidx.annotation.StringRes
import com.materialkolor.PaletteStyle
import com.solene.app.R
import com.solene.app.data.backup.AUTO_BACKUP_ON
import com.solene.app.data.backup.AUTO_BACKUP_WEEKLY
import com.solene.app.data.backup.AutoBackupSettings
import com.solene.app.data.backup.BackupCrypto
import com.solene.app.data.datastore.Appointment
import com.solene.app.data.datastore.AppointmentQuestion
import com.solene.app.data.datastore.ColorPacks
import com.solene.app.data.datastore.ContractionAlertRule
import com.solene.app.data.datastore.ContractionSession
import com.solene.app.data.datastore.CustomPalette
import com.solene.app.data.datastore.KickSession
import com.solene.app.data.datastore.PARTNER_HEADS_UP_DISCREET
import com.solene.app.data.datastore.PARTNER_PERIOD_HEADS_UP
import com.solene.app.data.datastore.PreferenceKeys
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.datastore.ShapeColor
import com.solene.app.data.datastore.ThemeContrast
import com.solene.app.data.datastore.ThemeMode
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.datastore.UserProfile
import com.solene.app.data.datastore.cleanDisplayName
import com.solene.app.data.partner.PartnerRole
import com.solene.app.data.partner.PartnerStore
import com.solene.app.data.prediction.PredictionPolicy
import com.solene.app.data.pregnancy.Appointments
import com.solene.app.data.pregnancy.BodyFrame
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.BodyUnit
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
import com.solene.app.domain.model.SHOT_WEEK_RANGE
import com.solene.app.domain.model.SexActivity
import com.solene.app.domain.model.Symptom
import com.solene.app.domain.model.TemperatureUnit
import com.solene.app.domain.model.TestResult
import com.solene.app.domain.model.TrackingGoal
import com.solene.app.domain.model.WeekStart
import com.solene.app.domain.model.storedBirthControlMethod
import com.solene.app.notifications.WellbeingPhase
import com.solene.app.ui.theme.ThemePreset
import java.time.LocalDate
import java.util.Locale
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
        appendLine("date,cycle_day,bleeding,bleeding_excluded,temperature,temperature_excluded,mucus,cervix,mood,pain,desire,note,tags,sex,ovulation_test,pregnancy_test,symptoms,medication,period_products,exercise,pregnancy_symptoms,period_started")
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
                "true".takeIf { day.periodStarted },
            )
            appendLine(columns.joinToString(",") { csvField(it) })
        }
        if (pregnancies.isNotEmpty()) {
            appendLine()
            appendLine("pregnancy_id,last_period_date,due_date,ended_date,hide_after_end,outcome,last_period_counted,period_back_date")
            pregnancies.forEach { record ->
                val cols = listOf(
                    record.id,
                    record.lastPeriodDate,
                    record.dueDate,
                    record.endedDate,
                    record.hideAfterEnd.toString(),
                    record.outcome,
                    record.lastPeriodCounted.toString(),
                    record.periodBackDate,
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

/** The version Android has for the installed app, so it can't drift from the build file. */
internal fun Context.appVersion(): String = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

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
                    if (day.periodStarted) put("period_started", true)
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
 * - one-time seen/dismissed flags such as period_reminder_sent_for, fertile_reminder_sent_for, wellbeing_dismissed_date, and partner_bluetooth_asked
 * - a running reminder pause, and when the last backup was made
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
    val pillReminderEnabled: Boolean? = null,
    val pillReminderTime: String? = null,
    val pillActiveDays: Int? = null,
    val pillBreakDays: Int? = null,
    val pillPackStart: String? = null,
    val pillTakenDates: List<String>? = null,
    val reminderEnabled: Boolean? = null,
    val reminderTime: String? = null,
    val periodReminderEnabled: Boolean? = null,
    val periodReminderTime: String? = null,
    val periodReminderDays: Int? = null,
    val fertileReminderEnabled: Boolean? = null,
    val wellbeingCheckEnabled: Boolean? = null,
    val wellbeingCheckTime: String? = null,
    val stepGoal: Int? = null,
    val activeCalorieGoal: Int? = null,
    val wellbeingMultipliers: Map<String, Float>? = null,
    val healthConnectWritePeriods: Boolean? = null,
    val appearance: BackupAppearance? = null,
    val discreetNotifications: Boolean? = null,
    val blockScreenshots: Boolean? = null,
    /** Only read, from backups made before there was one switch. */
    val hideAppContent: Boolean? = null,
    val allowScreenshots: Boolean? = null,
    val plainAppIcon: Boolean? = null,
    val partnerPeriodHeadsUp: Boolean? = null,
    val partnerHeadsUpDiscreet: Boolean? = null,
    val partnerOvernightSync: Boolean? = null,
    val autoBackup: Boolean? = null,
    val autoBackupWeekly: Boolean? = null,
    val bodyFrame: String? = null,
    val role: String? = null,
    val temperatureUnit: String? = null,
    val bodyUnit: String? = null,
    val weekStart: String? = null,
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

internal fun buildBackupSettings(
    profile: UserProfile,
    contractionAlertRule: ContractionAlertRule? = null,
    partnerPeriodHeadsUp: Boolean = false,
    partnerHeadsUpDiscreet: Boolean = false,
    role: PartnerRole = PartnerRole.TRACKER,
    partnerOvernightSync: Boolean = true,
    autoBackup: AutoBackupSettings = AutoBackupSettings(),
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
    pillReminderEnabled = profile.pillReminderEnabled,
    pillReminderTime = profile.pillReminderTime,
    pillActiveDays = profile.pillActiveDays,
    pillBreakDays = profile.pillBreakDays,
    pillPackStart = profile.pillPackStart?.toString(),
    pillTakenDates = profile.pillTakenDates.sorted(),
    reminderEnabled = profile.reminderEnabled,
    reminderTime = profile.reminderTime,
    periodReminderEnabled = profile.periodReminderEnabled,
    periodReminderTime = profile.periodReminderTime,
    periodReminderDays = profile.periodReminderDays,
    fertileReminderEnabled = profile.fertileReminderEnabled,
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
    blockScreenshots = profile.blockScreenshots,
    plainAppIcon = profile.plainAppIcon,
    partnerPeriodHeadsUp = partnerPeriodHeadsUp,
    partnerHeadsUpDiscreet = partnerHeadsUpDiscreet,
    partnerOvernightSync = partnerOvernightSync,
    autoBackup = autoBackup.on,
    autoBackupWeekly = autoBackup.weekly,
    bodyFrame = profile.bodyFrame.name,
    role = role.name,
    temperatureUnit = profile.temperatureUnit.name,
    bodyUnit = profile.bodyUnit.name,
    weekStart = profile.weekStart.name,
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
        // Older backups have one time for both.
        (settings.periodReminderTime ?: settings.reminderTime)?.let { prefs[PreferenceKeys.PERIOD_REMINDER_TIME] = it }
        settings.periodReminderDays?.let { prefs[PreferenceKeys.PERIOD_REMINDER_DAYS] = it }
        settings.fertileReminderEnabled?.let { prefs[PreferenceKeys.FERTILE_REMINDER_ENABLED] = it }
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
        (settings.blockScreenshots ?: settings.allowScreenshots?.not() ?: settings.hideAppContent)?.let {
            prefs[PreferenceKeys.BLOCK_SCREENSHOTS] = it
        }
        settings.plainAppIcon?.let { prefs[PreferenceKeys.PLAIN_APP_ICON] = it }
        settings.partnerPeriodHeadsUp?.let { prefs[PARTNER_PERIOD_HEADS_UP] = it }
        settings.partnerHeadsUpDiscreet?.let { prefs[PARTNER_HEADS_UP_DISCREET] = it }
        // An older backup, from before she turned it on, must not turn it off without a word.
        if (settings.autoBackup == true) prefs[AUTO_BACKUP_ON] = true
        settings.autoBackupWeekly?.let { prefs[AUTO_BACKUP_WEEKLY] = it }
        settings.bodyFrame?.toEnumIgnoreCase<BodyFrame>()?.let { prefs[PreferenceKeys.BODY_FRAME] = it.name }
        settings.temperatureUnit?.toEnumIgnoreCase<TemperatureUnit>()?.let {
            prefs[PreferenceKeys.TEMPERATURE_UNIT] = it.name
        }
        settings.bodyUnit?.toEnumIgnoreCase<BodyUnit>()?.let { prefs[PreferenceKeys.BODY_UNIT] = it.name }
        settings.weekStart?.toEnumIgnoreCase<WeekStart>()?.let { prefs[PreferenceKeys.WEEK_START] = it.name }
    }
    settings.role?.toEnumIgnoreCase<PartnerRole>()?.let { partnerStore.setRole(it) }
    settings.partnerOvernightSync?.let { partnerStore.setOvernight(it) }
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
    @SerialName("period_started") val periodStarted: Boolean = false,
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
            periodStarted = dto.periodStarted,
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
