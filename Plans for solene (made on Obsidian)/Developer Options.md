Developer Options.

Developer Options enabled by clicking the "Settings" tab 7 times to enable in the settings tab. Options include: Pregnancy Mode, Complete Cycle modification, calendric change, and changes usually not possible in the main app

---

# Developed plan (October 2026)

## Where it stands

Milestones 1 to 3 are shipped: the unlock, a simulated "today" through one injected `Clock` (`data/time/SoleneClock.kt`), and the read-only Prediction internals dialog. The pregnancy mode toggle also lives here for now. Milestone 1 in detail:

- **Preferences (`android/app/src/main/java/com/solene/app/data/datastore/UserPreferences.kt`):** `UserProfile.developerOptionsEnabled` (default `false`), `PreferenceKeys.DEVELOPER_OPTIONS_ENABLED`, and `UserPreferencesRepository.updateDeveloperOptions(enabled)`.
- **Unlock and actions (`android/app/src/main/java/com/solene/app/ui/settings/SettingsViewModel.kt`):** `evaluateDeveloperTap` counts 7 taps (`DEVELOPER_TAP_TARGET = 7`), shows a countdown toast from tap 4 (`DEVELOPER_TAP_COUNTDOWN_START = 4`), `onVersionTap` unlocks and persists the flag, `disableDeveloperOptions` turns it off, and `sendTestDailyReminder` / `sendTestPeriodReminder` trigger `ReminderNotifications`.
- **Settings UI (`android/app/src/main/java/com/solene/app/ui/settings/SettingsScreen.kt`):** Tapping `About -> Version` runs `onVersionTap()`. The old About popup dialog was removed (`About Solene` is a static row). When unlocked, a `Developer options` card appears at the bottom with an off switch and the two test-notification buttons.
- **Notifications (`android/app/src/main/java/com/solene/app/notifications/ReminderNotifications.kt`):** `createChannels()`, `showDailyReminder()`, and `showPeriodReminder(nextPeriod, today)` work as-is.
- **Unit test (`android/app/src/test/java/com/solene/app/ui/settings/DeveloperOptionsUnlockTest.kt`):** Covers the 7-tap countdown and already-unlocked message.
- **Predictions (`android/app/src/main/java/com/solene/app/data/prediction/CyclePredictionEngine.kt`, `XgbOnDeviceModel.kt`):** `CyclePrediction` already returns `lengthSource` and `ovulationSource` (`PredictionSource`, including `MEASURED`), `buildFeatures(...)` builds the feature map, and `XgbOnDeviceModel.rmse` exposes held-out RMSE from `meta.metrics`.

Not built yet: cycle editing and demo data / reset actions (Milestone 4).

## Data model

Add only the minimum keys needed on `UserProfile` and `PreferenceKeys` in `UserPreferences.kt`:

- **Milestone 2 (simulated date):**
  - `PreferenceKeys.SIMULATED_DATE = stringPreferencesKey("simulated_date")` (ISO `LocalDate`, absent/null when off).
  - `UserProfile.simulatedDate: LocalDate? = null`.
  - `UserPreferencesRepository.updateSimulatedDate(date: LocalDate?)` (removes the key when `null`).
- **Milestone 3 (prediction internals):** No DataStore change. One read-only snapshot class in `CyclePredictionEngine.kt`:
  - `PredictionInternals(policy, completedCycles, prediction, modelLength, recentMedian, features, heldOut, backtest)` plus a `lengthReason` line, built by `CyclePredictionEngine.internals(...)` from the same inputs as `predict` and exposed via `CycleRepository.getPredictionInternals(): PredictionInternals?`.
  - `heldOut` is `ModelMetrics` (MAE and RMSE) read from `assets/models/cycle_length_meta.json`.
- **Milestone 4 (cycle editing):**
  - Reuse `UserProfile.lastPeriodDate` and `UserProfile.priorCycleLengths` with one new update method `updateOnboardingCycleData(lastPeriodDate: LocalDate, priorCycleLengths: List<Int>)` in `UserPreferencesRepository`.
  - Extend `CycleDay` (`domain/model/CycleDay.kt`) and `StoredCycleDay` (`UserPreferences.kt`) with two optional booleans defaulting to `false`:
    - `bleedingExcluded: Boolean = false` (matches drip's `exclude` on bleeding values, ignored by `CycleHistory.periodStarts` and `mensesRun`).
    - `manualCycleStart: Boolean = false` (matches drip's `set-new-cycle-start`, forces `CycleHistory.periodStarts` to treat that day as a cycle start even without bleeding).
- **Milestone 5 (pregnancy mode):** One boolean `PreferenceKeys.PREGNANCY_MODE_ENABLED` when [[Pregnancy Tracking (Detailed)]] starts.

## Screens and flows

### Unlock and section (shipped)

1. Open Settings -> About -> tap **Version** 7 times.
2. Taps 4, 5, and 6 show a short toast ("3 taps away from developer options", etc.). Tap 7 unlocks and shows the `Developer options` card at the bottom of Settings.
3. Turning off the `Developer options` switch hides the card. (When Milestone 2 lands, turning it off must also clear `simulatedDate` so the app does not stay stuck on a fake date.)

### Simulated today (Milestone 2)

1. In Settings -> Developer options, tap **Simulated today** (shows "Off (real date)" or the active date, e.g. "14 Nov 2026").
2. A Material 3 `DatePickerDialog` opens. Pick any date and tap **OK** to save `simulatedDate`, or tap **Reset to real date** to clear it.
3. When `simulatedDate` is set, a slim `Surface` banner renders at the top of `SoleneApp` in `MainActivity.kt` (under the top bar on every screen except onboarding): `"Simulated date: 14 Nov 2026"` with a **Reset** text button.
4. Home, Calendar, Stats, Day Log, onboarding validation, and JSON export all use that date as "today". Scheduled daily and period alarms are cancelled while the override is active.

### Prediction internals (Milestone 3, shipped)

1. In Developer options, tap **Prediction internals**.
2. A scrollable dialog (`ui/settings/PredictionInternalsDialog.kt`, no new route) shows:
   - Active `PredictionPolicy` and why (e.g. "Auto: recent median from 3 completed cycles, you have 4").
   - `lengthSource` and `ovulationSource` (MEASURED, USER_AVERAGE, USER_ENTERED or LUTEAL_ESTIMATE; there is no ovulation model).
   - The cycle-length model output when it ran or would run (marked used or not used), and the recent median.
   - Every `buildFeatures` input for the current cycle. A `null` shows as "missing": the model takes each tree's learned missing branch, there are no training medians.
   - Held-out MAE and RMSE from `cycle_length_meta.json`, and the backtest summary (policy, checks, within 2 days, mean miss).

### Complete cycle modification and reset (Milestone 4)

1. In Developer options, tap **Edit onboarding cycle history** to change `lastPeriodDate` and `priorCycleLengths` in a dialog.
2. In `DayLogScreen`, when `developerOptionsEnabled` is true, show two extra switches inside the Bleeding card: **Force cycle start** (`manualCycleStart`) and **Exclude bleeding from cycle detection** (`bleedingExcluded`).
3. Under **Data & reset** in Developer options:
   - **Load demo cycles:** enabled only when `loggedCycleDays` is empty and `priorCycleLengths` is empty (otherwise prompts to export first using the existing `SettingsViewModel.triggerExport()`).
   - **Reset onboarding:** confirmation dialog naming what resets (`onboardingCompleted = false`), with an **Export first** button.
   - **Wipe all data:** confirmation dialog naming that all logged days and profile data will be deleted, with an **Export first** button.

## Milestone 2 implementation plan: Injected `Clock` and simulated today

This milestone can be started right away. There is no `Clock` in Hilt today. Every live screen and data class calls `.now()` directly.

### Exact `.now()` call sites to replace (28 calls across 16 files)

Verified by grep in `android/app/src/main/java/com/solene/app/`:

1. `MainActivity.kt` (1): `LocalDate.now()` line 159 (`ACTION_LOG_TODAY` navigation).
2. `data/healthconnect/HealthConnectRepository.kt` (2): `Instant.now()` line 89, `LocalDate.now()` line 91 (`readVitals`).
3. `data/prediction/CyclePredictionEngine.kt` (1): `LocalDate.now()` default parameter line 73 (`predict`).
4. `data/repository/UserCycleRepository.kt` (6): `LocalDate.now()` lines 74 (`buildSnapshot`), 110 (`typicalPeriodLength`), 117 (`getCurrentCycleDayNumber`), 135 (`getTodayCycleDay`), 149 (`getFertilityStatus`), 172 (`getCycleStats`).
5. `notifications/ReminderNotifications.kt` (1): `LocalDate.now()` default parameter line 61 (`showPeriodReminder`).
6. `notifications/ReminderScheduler.kt` (2): `ZonedDateTime.now()` default parameter line 44 (`reschedule`), `LocalDate.now()` line 89 (`currentCycleStart`).
7. `ui/calendar/CalendarViewModel.kt` (3): `YearMonth.now()` line 19 and `LocalDate.now()` line 24 (`CalendarUiState` defaults), `LocalDate.now()` line 49 (`loadCalendarData`).
8. `ui/home/HomeScreen.kt` (1): `LocalDate.now()` line 181 (`Log Today` button).
9. `ui/home/HomeViewModel.kt` (1): `LocalDate.now()` line 49 (`loadHomeData`).
10. `ui/log/DayLogScreen.kt` (1): `LocalDate.now()` line 206 (`DateHeader` "Today" title check).
11. `ui/log/DayLogViewModel.kt` (2): `LocalDate.now()` line 29 (`DayLogUiState` default) and line 59 (`date` init).
12. `ui/onboarding/OnboardingScreen.kt` (1): `LocalDate.now()` line 255 (`PeriodDatePage` DatePicker initial date).
13. `ui/onboarding/OnboardingViewModel.kt` (2): `LocalDate.now()` lines 253 and 275 (`validationForPage`).
14. `ui/settings/SettingsViewModel.kt` (2): `LocalDate.now()` line 240 (`sendTestPeriodReminder`) and line 281 (`buildJsonExport`).
15. `ui/stats/StatsViewModel.kt` (1): `LocalDate.now()` line 53 (`loadStats`).
16. `ui/you/YouViewModel.kt` (1): `LocalDate.now()` line 141 (`savePersonalInfo`).

### Simplest `Clock` design

1. Create `SoleneClock(private val delegate: Clock = Clock.systemDefaultZone()) : Clock()` in `data/time/SoleneClock.kt` (or directly in `di/TimeModule.kt`).
   - Holds an `AtomicReference<LocalDate?>(null)` for the simulated date.
   - `withZone(zone: ZoneId)` preserves the override; `getZone()` returns `delegate.zone`.
   - `instant()`: if override is `null`, returns `delegate.instant()`. If override is `d`, returns `LocalTime.now(delegate).atDate(d).atZone(zone).toInstant()`. That keeps `LocalDate.now(clock)`, `YearMonth.now(clock)`, `ZonedDateTime.now(clock)`, and `Instant.now(clock)` consistent.
   - Expose `fun setSimulatedDate(date: LocalDate?)` (or observe `userPrefs.userProfile` inside `SoleneApplication` / `UserCycleRepository` so the atomic ref updates before `buildSnapshot` runs).
2. Bind `Clock` as a `@Singleton` in a small Hilt module `TimeModule` (`@Provides @Singleton fun provideSoleneClock(): SoleneClock` and `@Provides fun provideClock(impl: SoleneClock): Clock = impl`).
3. Inject `Clock` into: `UserCycleRepository`, `ReminderScheduler`, `ReminderNotifications`, `HealthConnectRepository` (note: see edge case below on real-world wearable timestamps), `HomeViewModel`, `CalendarViewModel`, `StatsViewModel`, `DayLogViewModel`, `OnboardingViewModel`, `SettingsViewModel`, `YouViewModel`, and `MainActivity`.
4. Remove direct `LocalDate.now()` calls from Composables by putting `today: LocalDate` in `HomeUiState`, `isToday: Boolean` in `DayLogUiState`, and `initialDatePickerDate: LocalDate` in `OnboardingUiState`.
5. Keep `today: LocalDate` explicit on pure functions (`CyclePredictionEngine.predict`, `ReminderNotifications.showPeriodReminder`) and inject `Clock` in their callers, or default to `Clock.systemDefaultZone()` only where tests don't use Hilt.
6. In `UserCycleRepository`: because `init` already `combine`s `userPrefs.userProfile` and `userPrefs.loggedCycleDays`, updating `simulatedDate` in DataStore automatically syncs `SoleneClock`, rebuilds `Snapshot`, and emits on `cycleRepository.updates`, which refreshes `HomeViewModel`, `CalendarViewModel`, `StatsViewModel`, and `ReminderScheduler` without extra event buses.
7. In `ReminderScheduler`: if `profile.simulatedDate != null`, `reschedule()` passes `null` to both `setAlarm` calls (cancelling real alarms) and `onAlarm()` returns early.
8. In `SettingsViewModel.disableDeveloperOptions()`: clear `simulatedDate` (`userPrefs.updateSimulatedDate(null)`) alongside `updateDeveloperOptions(false)`.

## Milestones

1. **Done:** Unlock gesture (7 taps on Version), Developer options section shell, off switch, test notification buttons.
2. **Done:** Injected `Clock` and simulated today (onboarding and Health Connect still read the real date):
   - Acceptance checks:
     - All 28 `.now()` call sites across the 16 files go through injected `Clock` (or `today` from ViewModel state).
     - Setting a simulated date in Developer options updates Home, Calendar, Stats, Day Log, and the global `"Simulated date: ..."` banner immediately.
     - Daily and period reminder alarms cancel while simulated date is active and re-arm when reset or when Developer options are turned off.
3. **Done:** Prediction internals (read-only):
   - Acceptance checks:
     - Tapping `Prediction internals` shows the active policy and why, both `PredictionSource`s, the model output, the recent median, held-out MAE and RMSE, the backtest summary, and all `buildFeatures` inputs for the current cycle.
     - Null features show as "missing" (each tree's learned missing branch).
4. **Complete cycle modification + demo/reset:**
   - Acceptance checks:
     - Developer options can edit `lastPeriodDate` and `priorCycleLengths`, reset onboarding, and wipe all data (each destructive action offers export first).
     - `DayLogScreen` (when dev options are on) lets the user force a cycle start or exclude bleeding from cycle detection, and `CycleHistory` respects both.
     - Demo data loader is blocked unless logged days and prior cycles are empty.
5. **Pregnancy mode toggle** (deferred until [[Pregnancy Tracking (Detailed)]] starts).

## Tests

Plain JUnit tests under `android/app/src/test/java/com/solene/app/`:

- **Milestone 2:**
  - `SoleneClockTest`: verifies `LocalDate.now(clock)`, `YearMonth.now(clock)`, and `ZonedDateTime.now(clock)` return the simulated date when set and return to the delegate clock when cleared.
  - `ReminderScheduleTest` / `ReminderScheduler` logic test: verifies `simulatedDate != null` yields no scheduled alarms (`null`) and prevents `onAlarm` from posting.
- **Milestone 3:**
  - `CyclePredictionEngineTest.internalsReportTheSourcesUsedForTwoAndFourCycles`: 2 cycles report MODEL and LUTEAL_ESTIMATE, 4 cycles report USER_AVERAGE, the recent median, a missing feature and the held-out MAE.
- **Milestone 4:**
  - `CycleHistoryTest`: add tests for `bleedingExcluded = true` (does not start a period) and `manualCycleStart = true` (starts a cycle even with no bleeding).

## Edge cases and risks

- **Health Connect vs. simulated today:** `HealthConnectRepository.readVitals()` queries real wearable data from the phone's Health Connect store. Reading with a simulated future or past date will return empty vitals. Keep `HealthConnectRepository` accepting `Clock` for unit tests, or decide whether `readVitals()` always uses the real system clock at runtime.
- **Turning off Developer options while override is on:** Must clear `simulatedDate` in `disableDeveloperOptions()`, otherwise the user sees a simulated date with no UI to turn it off.
- **Process restart with simulated date active:** Because `simulatedDate` is stored in DataStore (`UserProfile`), `SoleneClock` must be seeded from `userProfile` at app startup (inside `UserCycleRepository` or `SoleneApplication`) before ViewModels read `LocalDate.now(clock)`.
- **Exporting while simulated date is on:** `SettingsViewModel.buildJsonExport` puts `export_date` using the injected clock. Keeping that consistent is fine for testing, or add a `"simulated_date"` field to JSON metadata when overridden.
- **Data loss on wipe/reset:** Every destructive option must keep the confirmation dialog + "Export first" action wired to `SettingsViewModel.triggerExport()`.

## Open questions for the owner

1. Should `HealthConnectRepository.readVitals()` always use the real system clock (so wearable vitals still show on the You tab during date simulation), or follow the simulated clock?
2. For `Developer options -> Simulated today`, should there also be "+1 day" / "+7 days" quick-step buttons next to the date picker for stepping through a cycle?
3. When Milestone 4 adds demo data, how many sample cycles and signs (temperatures, mucus) should the demo dataset include?
