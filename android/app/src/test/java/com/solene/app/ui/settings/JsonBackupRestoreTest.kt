package com.solene.app.ui.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.materialkolor.PaletteStyle
import com.solene.app.R
import com.solene.app.data.applock.AppLockStore
import com.solene.app.data.backup.AUTO_BACKUP_ON
import com.solene.app.data.backup.AUTO_BACKUP_WEEKLY
import com.solene.app.data.datastore.Appearance
import com.solene.app.data.datastore.ContractionAlertRule
import com.solene.app.data.datastore.ContractionEntry
import com.solene.app.data.datastore.ContractionSession
import com.solene.app.data.datastore.CustomPalette
import com.solene.app.data.datastore.KickSession
import com.solene.app.data.datastore.PARTNER_PERIOD_HEADS_UP
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.datastore.ShapeColor
import com.solene.app.data.datastore.ThemeContrast
import com.solene.app.data.datastore.ThemeMode
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.datastore.mergeById
import com.solene.app.data.datastore.mergeRestoredPregnancies
import com.solene.app.data.datastore.mergeRestoredKicks
import com.solene.app.data.datastore.mergeRestoredContractions
import com.solene.app.data.partner.PartnerRole
import com.solene.app.data.partner.PartnerStore
import com.solene.app.data.prediction.PredictionPolicy
import com.solene.app.domain.model.BirthControlMethod
import com.solene.app.domain.model.BodyUnit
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
import com.solene.app.domain.model.WeekStart
import com.solene.app.notifications.WellbeingPhase
import com.solene.app.ui.theme.ThemePreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class JsonBackupRestoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun <T> withStore(
        name: String,
        block: suspend (UserPreferencesRepository, PartnerStore, DataStore<Preferences>) -> T,
    ): T = runBlocking {
        val dir = tempFolder.newFolder()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "$name.preferences_pb") },
            )
            block(UserPreferencesRepository(store), PartnerStore(store), store)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun roundTripsCycleDaysThroughExportAndParse() {
        val days = listOf(
            CycleDay(
                date = LocalDate.of(2026, 9, 1),
                cycleDayNumber = 1,
                bleeding = BleedingIntensity.HEAVY,
                bleedingExcluded = true,
                periodProducts = listOf(PeriodProduct.CUP, PeriodProduct.LINER),
                temperature = 36.45,
                temperatureExcluded = true,
                mucus = MucusQuality.STICKY,
                cervix = CervixState(
                    opening = CervixOpening.MEDIUM,
                    firmness = CervixFirmness.FIRM,
                    position = CervixPosition.LOW,
                ),
                moods = listOf(Mood.TIRED, Mood.IRRITABLE),
                pain = listOf(PainType.CRAMPS, PainType.BACKACHE),
                symptoms = listOf(Symptom.ACNE, Symptom.CRAVINGS),
                medication = listOf(Medication.PAIN_RELIEF),
                exercise = listOf(Exercise.YOGA, Exercise.WALKING),
                desire = DesireLevel.LOW,
                note = "Day one note",
                tags = listOf("travel", "rest"),
                sex = SexActivity.PROTECTED,
                ovulationTest = TestResult.NEGATIVE,
                pregnancyTest = TestResult.UNCLEAR,
            ),
            CycleDay(
                date = LocalDate.of(2026, 9, 14),
                cycleDayNumber = 14,
                temperature = 36.82,
                mucus = MucusQuality.EGG_WHITE,
                cervix = CervixState(opening = CervixOpening.OPEN, position = CervixPosition.HIGH),
                moods = listOf(Mood.ENERGETIC),
                desire = DesireLevel.HIGH,
                sex = SexActivity.UNPROTECTED,
                ovulationTest = TestResult.POSITIVE,
            ),
        )

        val exported = buildJsonExport(
            days = days,
            pregnancies = emptyList(),
            exportDate = LocalDate.of(2026, 9, 20),
            appVersion = "1.0.0",
        )
        val parsed = parseJsonBackup(exported)

        assertEquals(BackupParseResult.Success(days), parsed)
    }

    @Test
    fun roundTripsAllFieldsAndEveryEnumConstantThroughExportAndParse() {
        val days = allEnumCycleDays()
        val exported = buildJsonExport(
            days = days,
            pregnancies = emptyList(),
            exportDate = LocalDate.of(2026, 9, 20),
            appVersion = "1.0.0",
        )
        assertEquals(BackupParseResult.Success(days), parseJsonBackup(exported))
    }

    @Test
    fun restoresLegacyBackupWithStringMoodAndNoNewKeys() {
        val legacyJson = """
            {
              "app": "Solene",
              "export_date": "2024-08-05",
              "version": "0.9.0",
              "cycle_days": [
                {
                  "date": "2024-08-01",
                  "cycle_day": 1,
                  "bleeding": "heavy",
                  "temperature": 36.3,
                  "mucus": "dry",
                  "cervix": { "opening": "closed", "firmness": "firm", "position": "low" },
                  "mood": "irritable",
                  "pain": ["cramps", "nausea"],
                  "desire": "medium",
                  "note": "old backup"
                }
              ]
            }
        """.trimIndent()

        val expected = CycleDay(
            date = LocalDate.of(2024, 8, 1),
            cycleDayNumber = 1,
            bleeding = BleedingIntensity.HEAVY,
            temperature = 36.3,
            mucus = MucusQuality.DRY,
            cervix = CervixState(CervixOpening.CLOSED, CervixFirmness.FIRM, CervixPosition.LOW),
            moods = listOf(Mood.IRRITABLE),
            pain = listOf(PainType.CRAMPS, PainType.NAUSEA),
            desire = DesireLevel.MEDIUM,
            note = "old backup",
        )
        assertEquals(BackupParseResult.Success(listOf(expected)), parseJsonBackup(legacyJson))
    }

    @Test
    fun ignoresUnknownKeysLoadsLegacyMoodStringAndDropsUnknownEnums() {
        val legacyJson = """
            {
              "app": "Solene",
              "extra_root_key": 42,
              "cycle_days": [
                {
                  "date": "2025-05-03",
                  "bleeding": "not_a_real_intensity",
                  "period_products": ["cup", "unknown_product"],
                  "mucus": "unknown_mucus",
                  "mood": "happy",
                  "pain": ["cramps", "unknown_pain"],
                  "symptoms": ["acne", "unknown_symptom"],
                  "medication": ["antibiotics", "unknown_med"],
                  "exercise": ["yoga", "unknown_exercise"],
                  "desire": "unknown_desire",
                  "sex": "unknown_sex",
                  "ovulation_test": "unknown_test",
                  "pregnancy_test": "positive",
                  "cervix": { "opening": "unknown_opening", "firmness": "soft", "position": "unknown_pos", "extra": true },
                  "note": "legacy entry",
                  "future_field": "ignored"
                },
                {
                  "date": "2025-05-04",
                  "bleeding": "unknown_only"
                }
              ]
            }
        """.trimIndent()

        val parsed = parseJsonBackup(legacyJson)

        val expected = CycleDay(
            date = LocalDate.of(2025, 5, 3),
            bleeding = null,
            periodProducts = listOf(PeriodProduct.CUP),
            moods = listOf(Mood.HAPPY),
            pain = listOf(PainType.CRAMPS),
            symptoms = listOf(Symptom.ACNE),
            medication = listOf(Medication.ANTIBIOTICS),
            exercise = listOf(Exercise.YOGA),
            pregnancyTest = TestResult.POSITIVE,
            cervix = CervixState(firmness = CervixFirmness.SOFT),
            note = "legacy entry",
        )
        assertEquals(BackupParseResult.Success(listOf(expected)), parsed)
    }

    @Test
    fun returnsSpecificErrorForEachInvalidBackupShape() {
        val badJson = BackupParseResult.Error(R.string.settings_backup_not_json)
        val notSolene = BackupParseResult.Error(R.string.settings_backup_not_solene)
        val noDays = BackupParseResult.Error(R.string.settings_backup_no_days)
        val expectedErrors = listOf(
            "" to badJson,
            "{not valid json" to badJson,
            "[1, 2, 3]" to badJson,
            """{"foo": "bar"}""" to notSolene,
            """{"app": "OtherApp", "cycle_days": [{"date": "2026-01-01", "note": "hi"}]}""" to notSolene,
            """{"app": "Solene"}""" to notSolene,
            """{"app": "Solene", "cycle_days": []}""" to noDays,
            """{"app": "Solene", "cycle_days": [{"date": "2026-01-01", "bleeding": "unknown"}]}""" to noDays,
            """{"app": "Solene", "cycle_days": [{"date": "not-a-date", "note": "hi"}]}""" to
                BackupParseResult.Error(R.string.settings_backup_bad_date, "not-a-date"),
        )

        expectedErrors.forEach { (input, error) ->
            assertEquals("Input: $input", error, parseJsonBackup(input))
        }
    }

    @Test
    fun allowsPregnancyOnlyBackupWithZeroCycleDays() {
        val pregnancy = PregnancyRecord("p1", "2026-01-01", "2026-10-08")
        val raw = """
            {
              "app": "Solene",
              "cycle_days": [],
              "pregnancies": [{"id": "p1", "last_period_date": "2026-01-01", "due_date": "2026-10-08", "extra": 1}]
            }
        """.trimIndent()
        assertEquals(BackupParseResult.Success(emptyList(), listOf(pregnancy)), parseJsonBackup(raw))
    }

    @Test
    fun roundTripsPregnancyContractionsAndKicks() {
        val day = CycleDay(date = LocalDate.of(2025, 1, 2), bleeding = BleedingIntensity.LIGHT)
        val pregnancies = listOf(
            PregnancyRecord("p1", "2025-01-10", "2025-10-17", endedDate = "2025-10-12", hideAfterEnd = true, outcome = "birth", periodBackDate = "2025-12-01"),
            PregnancyRecord("p2", "2026-06-01", "2027-03-08", lastPeriodCounted = true),
        )
        val contractions = listOf(
            ContractionSession("c1", 1_000L, listOf(ContractionEntry(1_000L, 61_000L), ContractionEntry(300_000L))),
        )
        val kicks = listOf(KickSession("k1", 5_000L, 905_000L, 10), KickSession("k2", 9_000L))

        val exported = buildJsonExport(
            days = listOf(day),
            pregnancies = pregnancies,
            exportDate = LocalDate.of(2026, 12, 1),
            appVersion = "1.0.0",
            contractionSessions = contractions,
            kickSessions = kicks,
        )

        assertEquals(BackupParseResult.Success(listOf(day), pregnancies, contractions, kicks), parseJsonBackup(exported))
    }

    @Test
    fun rejectsPregnancyWithBadDate() {
        val raw = """{"app": "Solene", "cycle_days": [], "pregnancies": [{"id": "p", "last_period_date": "nope", "due_date": "2026-01-01"}]}"""
        assertTrue(parseJsonBackup(raw) is BackupParseResult.Error)
    }

    @Test
    fun mergeKeepsOtherRecordsAndBackupWinsOnSameId() {
        val stored = listOf(KickSession("a", 1L, count = 1), KickSession("b", 2L, count = 2))
        val backup = listOf(KickSession("b", 2L, count = 9), KickSession("c", 3L))
        assertEquals(listOf(stored[0]) + backup, mergeById(stored, backup) { it.id })
    }

    @Test
    fun oldBackupDoesNotReopenWhatEndedSince() {
        val ended = PregnancyRecord("p", "2026-01-01", "2026-10-08", endedDate = "2026-03-01")
        val open = PregnancyRecord("p", "2026-01-01", "2026-10-08")
        assertEquals(listOf(ended), mergeRestoredPregnancies(listOf(ended), listOf(open)))

        // An older backup doesn't know that her period came back.
        val back = ended.copy(periodBackDate = "2026-04-10")
        assertEquals(listOf(back), mergeRestoredPregnancies(listOf(back), listOf(ended)))

        val current = PregnancyRecord("now", "2026-05-01", "2027-02-05")
        assertEquals(listOf(current), mergeRestoredPregnancies(listOf(current), listOf(open.copy(id = "other"))))

        val kick = KickSession("k", 1L, endedAtEpochMs = 2L, count = 5)
        assertEquals(listOf(kick), mergeRestoredKicks(listOf(kick), listOf(KickSession("k", 1L, count = 2))))

        val stored = ContractionSession("c", 1L, listOf(ContractionEntry(1L, 5L), ContractionEntry(10L, 15L)))
        val backup = ContractionSession("c", 1L, listOf(ContractionEntry(1L)))
        assertEquals(listOf(stored), mergeRestoredContractions(listOf(stored), listOf(backup)))
    }

    @Test
    fun restoreSummaryMentionsPregnanciesOnlyWhenPresent() {
        assertEquals(RestoreSummary.Days(120), restoreSummary(120, 0))
        assertEquals(RestoreSummary.DaysAndPregnancies(1, 1), restoreSummary(1, 1))
        assertEquals(RestoreSummary.DaysAndPregnancies(0, 2), restoreSummary(0, 2))
    }

    @Test
    fun roundTripsSettingsAndSetupHistoryIntoEmptyStore() {
        val exported = withStore("source") { prefs, partner, store ->
            prefs.completeOnboarding(
                lastPeriodDate = LocalDate.of(2026, 8, 12),
                avgCycleLength = 30,
                avgPeriodLength = 6,
                birthDate = LocalDate.of(1995, 4, 3),
                heightCm = 165,
                weightKg = 60.5f,
                lastPeriodDailyScores = listOf(4, 3, 2, 1),
                priorCycleLengths = listOf(28, 31, 29),
                typicalOvulationDay = 15,
                typicalLutealLength = 14,
            )
            prefs.updateNfpMethod("Temperature + cervix")
            prefs.updateHormonalBirthControl(true)
            prefs.updateTrackingGoal(TrackingGoal.TRYING_TO_CONCEIVE)
            prefs.updateBreastfeeding(true)
            prefs.updatePredictionPolicy(PredictionPolicy.PREFER_MODEL)
            prefs.updateDayLogSectionHidden("MOOD", true)
            prefs.updateDayLogSectionHidden("PAIN", true)
            prefs.updateContractionAlertRule(ContractionAlertRule(5, 60, 45))
            prefs.updatePillReminder(
                enabled = true,
                time = "09:30 PM",
                activeDays = 24,
                breakDays = 4,
                packStart = LocalDate.of(2026, 8, 1),
            )
            prefs.markPillTaken(LocalDate.of(2026, 8, 1))
            prefs.markPillTaken(LocalDate.of(2026, 8, 2))
            prefs.updateReminder(enabled = true, time = "07:15 AM")
            prefs.updatePeriodReminder(true, time = "06:45 AM", daysBefore = 5)
            prefs.updateWellbeingCheck(enabled = true, time = "08:45 PM")
            prefs.updateStepGoal(9000)
            prefs.updateActiveCalorieGoal(450)
            prefs.updateWellbeingMultiplier(WellbeingPhase.MENSTRUAL, 0.7f)
            prefs.updateWellbeingMultiplier(WellbeingPhase.FOLLICULAR, 1.2f)
            prefs.updateHealthConnectWritePeriods(true)
            prefs.updateAppearance {
                Appearance(
                    mode = ThemeMode.DARK,
                    style = PaletteStyle.FruitSalad,
                    contrast = ThemeContrast.HIGH,
                    pureBlack = true,
                    seed = 0xFFE8467C.toInt(),
                    preset = ThemePreset.Custom,
                    custom = CustomPalette(
                        background = 0xFF1E1E2E.toInt(),
                        primary = 0xFFCBA6F7.toInt(),
                        secondary = 0xFFF5C2E7.toInt(),
                        tertiary = 0xFF94E2D5.toInt(),
                    ),
                    shapeColor = ShapeColor.CUSTOM,
                    shapeCustom = 0xFF50FA7B.toInt(),
                )
            }
            prefs.updateDiscreetNotifications(false)
            prefs.updateBlockScreenshots(true)
            prefs.updatePlainAppIcon(false)
            store.edit {
                it[PARTNER_PERIOD_HEADS_UP] = true
                it[longPreferencesKey("hc_last_import_epoch_ms")] = 1_700_000_000_000L
            }
            partner.setRole(PartnerRole.PARTNER)
            // Device-local state that must stay out of backups.
            AppLockStore(store).setPin("1234")
            prefs.updateDeveloperOptions(true)
            prefs.updateSimulatedDate(LocalDate.of(2026, 9, 1))
            prefs.markPeriodReminderSent(LocalDate.of(2026, 8, 12))
            prefs.dismissWellbeingForDate(LocalDate.of(2026, 8, 20))

            buildJsonExport(
                days = listOf(CycleDay(date = LocalDate.of(2026, 8, 12), bleeding = BleedingIntensity.HEAVY)),
                pregnancies = emptyList(),
                exportDate = LocalDate.of(2026, 9, 2),
                appVersion = "1.0.0",
                settings = buildBackupSettings(
                    profile = prefs.userProfile.first(),
                    contractionAlertRule = prefs.contractionAlertRule.first(),
                    partnerPeriodHeadsUp = store.data.first()[PARTNER_PERIOD_HEADS_UP] ?: false,
                    role = partner.settings.first().role,
                ),
            )
        }

        assertFalse(exported.contains("app_lock_pin_hash"))
        assertFalse(exported.contains("simulated_date"))
        assertFalse(exported.contains("developer_options"))
        assertFalse(exported.contains("hc_last_import_epoch_ms"))

        val parsed = parseJsonBackup(exported) as BackupParseResult.Success
        assertEquals(1, parsed.settings?.version)

        withStore("target") { targetPrefs, targetPartner, targetStore ->
            restoreBackupSettings(parsed.settings!!, targetPrefs, targetPartner)

            val restored = targetPrefs.userProfile.first()
            assertTrue(restored.onboardingCompleted)
            assertEquals(LocalDate.of(2026, 8, 12), restored.lastPeriodDate)
            assertEquals(listOf(28, 31, 29), restored.priorCycleLengths)
            assertEquals(listOf(4, 3, 2, 1), restored.lastPeriodDailyScores)
            assertEquals(30, restored.averageCycleLength)
            assertEquals(6, restored.averagePeriodLength)
            assertEquals(15, restored.typicalOvulationDay)
            assertEquals(14, restored.typicalLutealLength)
            assertEquals(LocalDate.of(1995, 4, 3), restored.birthDate)
            assertEquals(165, restored.heightCm)
            assertEquals(60.5f, restored.weightKg)
            assertEquals("Temperature + cervix", restored.nfpMethod)
            assertTrue(restored.hormonalBirthControl)
            assertEquals(TrackingGoal.TRYING_TO_CONCEIVE, restored.trackingGoal)
            assertTrue(restored.breastfeeding)
            assertEquals(PredictionPolicy.PREFER_MODEL, restored.predictionPolicy)
            assertEquals(setOf("MOOD", "PAIN"), restored.hiddenDayLogSections)
            assertEquals(ContractionAlertRule(5, 60, 45), targetPrefs.contractionAlertRule.first())
            assertTrue(restored.pillReminderEnabled)
            assertEquals("09:30 PM", restored.pillReminderTime)
            assertEquals(24, restored.pillActiveDays)
            assertEquals(4, restored.pillBreakDays)
            assertEquals(LocalDate.of(2026, 8, 1), restored.pillPackStart)
            assertEquals(setOf("2026-08-01", "2026-08-02"), restored.pillTakenDates)
            assertTrue(restored.reminderEnabled)
            assertEquals("07:15 AM", restored.reminderTime)
            assertTrue(restored.periodReminderEnabled)
            assertEquals("06:45 AM", restored.periodReminderTime)
            assertEquals(5, restored.periodReminderDays)
            assertTrue(restored.wellbeingCheckEnabled)
            assertEquals("08:45 PM", restored.wellbeingCheckTime)
            assertEquals(9000, restored.stepGoal)
            assertEquals(450, restored.activeCalorieGoal)
            assertEquals(
                mapOf(WellbeingPhase.MENSTRUAL to 0.7f, WellbeingPhase.FOLLICULAR to 1.2f),
                restored.wellbeingMultipliers,
            )
            assertTrue(restored.healthConnectWritePeriods)
            assertEquals(ThemeMode.DARK, restored.appearance.mode)
            assertEquals(PaletteStyle.FruitSalad, restored.appearance.style)
            assertEquals(ThemeContrast.HIGH, restored.appearance.contrast)
            assertTrue(restored.appearance.pureBlack)
            assertEquals(0xFFE8467C.toInt(), restored.appearance.seed)
            assertEquals(ThemePreset.Custom, restored.appearance.preset)
            assertEquals(
                CustomPalette(
                    background = 0xFF1E1E2E.toInt(),
                    primary = 0xFFCBA6F7.toInt(),
                    secondary = 0xFFF5C2E7.toInt(),
                    tertiary = 0xFF94E2D5.toInt(),
                ),
                restored.appearance.custom,
            )
            assertEquals(ShapeColor.CUSTOM, restored.appearance.shapeColor)
            assertEquals(0xFF50FA7B.toInt(), restored.appearance.shapeCustom)
            assertFalse(restored.discreetNotifications)
            assertTrue(restored.blockScreenshots)
            assertFalse(restored.plainAppIcon)
            assertEquals(true, targetStore.data.first()[PARTNER_PERIOD_HEADS_UP])
            assertEquals(PartnerRole.PARTNER, targetPartner.settings.first().role)

            // Excluded keys stayed unset in the target store.
            assertFalse(AppLockStore(targetStore).settings.first().enabled)
            assertFalse(restored.developerOptionsEnabled)
            assertNull(restored.simulatedDate)
            assertNull(restored.periodReminderSentFor)
            assertNull(restored.wellbeingDismissedDate)
        }
    }

    @Test
    fun oldBackupWithoutSettingsLeavesCurrentSettingsUntouched() {
        val oldBackup = """
            {
              "app": "Solene",
              "export_date": "2025-01-10",
              "version": "0.9.0",
              "cycle_days": [
                { "date": "2025-01-01", "bleeding": "medium" }
              ]
            }
        """.trimIndent()

        val parsed = parseJsonBackup(oldBackup) as BackupParseResult.Success
        assertNull(parsed.settings)

        withStore("keep_settings") { prefs, partner, store ->
            prefs.updateNfpMethod("Off, periods only")
            prefs.updateStepGoal(8000)
            partner.setRole(PartnerRole.PARTNER)
            store.edit { it[PARTNER_PERIOD_HEADS_UP] = true }

            val beforeProfile = prefs.userProfile.first()
            parsed.settings?.let { restoreBackupSettings(it, prefs, partner) }

            assertEquals(beforeProfile, prefs.userProfile.first())
            assertEquals(PartnerRole.PARTNER, partner.settings.first().role)
            assertEquals(true, store.data.first()[PARTNER_PERIOD_HEADS_UP])
        }
    }

    @Test
    fun backupWithUnknownAndMissingSettingKeysRestoresKnownAndPreservesRest() {
        val newerBackup = """
            {
              "app": "Solene",
              "cycle_days": [],
              "settings": {
                "version": 99,
                "future_toggle": true,
                "nfp_method": "Off, periods only",
                "tracking_goal": "FUTURE_GOAL",
                "wellbeing_multipliers": {
                  "follicular": 1.3,
                  "future_phase": 0.9
                },
                "appearance": {
                  "mode": "DARK",
                  "preset": "FuturePreset",
                  "future_color": 123
                }
              }
            }
        """.trimIndent()

        val parsed = parseJsonBackup(newerBackup) as BackupParseResult.Success

        withStore("partial_restore") { prefs, partner, store ->
            prefs.updateHormonalBirthControl(true)
            prefs.updateStepGoal(7500)
            prefs.updateTrackingGoal(TrackingGoal.PERIMENOPAUSE)
            prefs.updateAppearance { it.copy(preset = ThemePreset.Dracula, pureBlack = true) }
            partner.setRole(PartnerRole.PARTNER)
            store.edit { it[PARTNER_PERIOD_HEADS_UP] = true }

            restoreBackupSettings(parsed.settings!!, prefs, partner)

            val restored = prefs.userProfile.first()
            assertEquals("Off, periods only", restored.nfpMethod)
            assertEquals(mapOf(WellbeingPhase.FOLLICULAR to 1.3f), restored.wellbeingMultipliers)
            assertEquals(ThemeMode.DARK, restored.appearance.mode)
            // Missing or unknown keys leave existing values untouched.
            assertTrue(restored.hormonalBirthControl)
            assertEquals(7500, restored.stepGoal)
            assertEquals(TrackingGoal.PERIMENOPAUSE, restored.trackingGoal)
            assertEquals(ThemePreset.Dracula, restored.appearance.preset)
            assertTrue(restored.appearance.pureBlack)
            assertEquals(PartnerRole.PARTNER, partner.settings.first().role)
            assertEquals(true, store.data.first()[PARTNER_PERIOD_HEADS_UP])
        }
    }

    @Test
    fun backupWithOnlyTheOldHormonalSwitchReplacesThePickedMethod() = withStore("old-switch") { prefs, partner, _ ->
        prefs.updateBirthControlMethod(BirthControlMethod.COPPER_IUD)
        restoreBackupSettings(BackupSettings(hormonalBirthControl = true), prefs, partner)
        assertNull(prefs.userProfile.first().birthControlMethod)
        assertTrue(prefs.userProfile.first().hormonalBirthControl)

        prefs.updateBirthControlMethod(BirthControlMethod.PATCH)
        restoreBackupSettings(BackupSettings(hormonalBirthControl = false, pillReminderEnabled = true), prefs, partner)
        assertNull(prefs.userProfile.first().birthControlMethod)
        assertFalse(prefs.userProfile.first().hormonalBirthControl)

        // Nothing about birth control in the backup leaves the phone's choice alone.
        prefs.updateBirthControlMethod(BirthControlMethod.PATCH)
        restoreBackupSettings(BackupSettings(nfpMethod = "Off, periods only"), prefs, partner)
        assertEquals(BirthControlMethod.PATCH, prefs.userProfile.first().birthControlMethod)
    }

    @Test
    fun aBackupCanTurnAutomaticBackupOnButNeverOff() = withStore("auto-backup") { prefs, partner, store ->
        restoreBackupSettings(BackupSettings(autoBackup = false, autoBackupWeekly = true), prefs, partner)
        assertNull(store.data.first()[AUTO_BACKUP_ON])
        restoreBackupSettings(BackupSettings(autoBackup = true), prefs, partner)
        assertEquals(true, store.data.first()[AUTO_BACKUP_ON])
        assertEquals(true, store.data.first()[AUTO_BACKUP_WEEKLY])
        restoreBackupSettings(BackupSettings(autoBackup = false), prefs, partner)
        assertEquals(true, store.data.first()[AUTO_BACKUP_ON])
    }

    @Test
    fun temperatureAndBodyUnitsRoundTripAndOlderBackupsKeepTheCurrentChoice() = withStore("units") { prefs, _, _ ->
        prefs.updateTemperatureUnit(TemperatureUnit.FAHRENHEIT)
        prefs.updateBodyUnit(BodyUnit.IMPERIAL)
        prefs.updateWeekStart(WeekStart.SATURDAY)
        val exported = buildJsonExport(
            days = emptyList(),
            pregnancies = emptyList(),
            exportDate = LocalDate.of(2026, 1, 1),
            appVersion = "1.0.0",
            settings = buildBackupSettings(prefs.userProfile.first()),
        )
        val parsed = parseJsonBackup(exported) as BackupParseResult.Success
        assertEquals("FAHRENHEIT", parsed.settings?.temperatureUnit)
        assertEquals("IMPERIAL", parsed.settings?.bodyUnit)

        val old = """
            {"export_date":"2026-01-01","app":"Solene","version":"1.0.0","settings":{"version":1,"nfp_method":"Symptothermal"},"cycle_days":[]}
        """.trimIndent()
        val parsedOld = parseJsonBackup(old) as BackupParseResult.Success
        assertNull(parsedOld.settings?.temperatureUnit)
        assertNull(parsedOld.settings?.bodyUnit)

        withStore("units-target") { target, targetPartner, _ ->
            restoreBackupSettings(parsedOld.settings!!, target, targetPartner)
            assertEquals(TemperatureUnit.CELSIUS, target.userProfile.first().temperatureUnit)
            assertEquals(BodyUnit.METRIC, target.userProfile.first().bodyUnit)

            restoreBackupSettings(parsed.settings!!, target, targetPartner)
            assertEquals(TemperatureUnit.FAHRENHEIT, target.userProfile.first().temperatureUnit)
            assertEquals(BodyUnit.IMPERIAL, target.userProfile.first().bodyUnit)
            assertEquals(WeekStart.SATURDAY, target.userProfile.first().weekStart)
        }
    }

    @Test
    fun missingAndUnknownUnitsKeepTheCurrentChoice() = withStore("units-keep") { prefs, partner, _ ->
        prefs.updateTemperatureUnit(TemperatureUnit.FAHRENHEIT)
        prefs.updateBodyUnit(BodyUnit.IMPERIAL)
        val old = """
            {"export_date":"2026-01-01","app":"Solene","version":"1.0.0","settings":{"version":1},"cycle_days":[]}
        """.trimIndent()
        val parsedOld = parseJsonBackup(old) as BackupParseResult.Success
        restoreBackupSettings(parsedOld.settings!!, prefs, partner)
        assertEquals(TemperatureUnit.FAHRENHEIT, prefs.userProfile.first().temperatureUnit)
        assertEquals(BodyUnit.IMPERIAL, prefs.userProfile.first().bodyUnit)

        restoreBackupSettings(
            BackupSettings(temperatureUnit = "kelvin", bodyUnit = "stone"),
            prefs,
            partner,
        )
        assertEquals(TemperatureUnit.FAHRENHEIT, prefs.userProfile.first().temperatureUnit)
        assertEquals(BodyUnit.IMPERIAL, prefs.userProfile.first().bodyUnit)

        restoreBackupSettings(
            BackupSettings(temperatureUnit = "celsius", bodyUnit = "metric"),
            prefs,
            partner,
        )
        assertEquals(TemperatureUnit.CELSIUS, prefs.userProfile.first().temperatureUnit)
        assertEquals(BodyUnit.METRIC, prefs.userProfile.first().bodyUnit)
    }
}

internal fun allEnumCycleDays(): List<CycleDay> {
    val dayCount = 6
    fun <T> slice(entries: List<T>, day: Int): List<T> =
        if (entries.size <= dayCount) listOf(entries[day % entries.size])
        else entries.filterIndexed { index, _ -> index % dayCount == day }

    return (0 until dayCount).map { i ->
        CycleDay(
            date = LocalDate.of(2026, 4, 1).plusDays(i.toLong()),
            cycleDayNumber = i + 1,
            bleeding = BleedingIntensity.entries[i % BleedingIntensity.entries.size],
            bleedingExcluded = true,
            periodStarted = true,
            periodProducts = slice(PeriodProduct.entries, i),
            temperature = 36.15 + i * 0.1,
            temperatureExcluded = true,
            mucus = MucusQuality.entries[i % MucusQuality.entries.size],
            cervix = CervixState(
                opening = CervixOpening.entries[i % CervixOpening.entries.size],
                firmness = CervixFirmness.entries[i % CervixFirmness.entries.size],
                position = CervixPosition.entries[i % CervixPosition.entries.size],
            ),
            moods = slice(Mood.entries, i),
            pain = slice(PainType.entries, i),
            symptoms = slice(Symptom.entries, i),
            medication = slice(Medication.entries, i),
            exercise = slice(Exercise.entries, i),
            desire = DesireLevel.entries[i % DesireLevel.entries.size],
            note = "Note day $i, \"quoted\"",
            tags = listOf("tag-$i", "shared"),
            sex = SexActivity.entries[i % SexActivity.entries.size],
            ovulationTest = TestResult.entries[i % TestResult.entries.size],
            pregnancyTest = TestResult.entries[(i + 1) % TestResult.entries.size],
            pregnancySymptoms = slice(PregnancySymptom.entries, i),
        )
    }
}
