*Extract data from Google Fit, Da Fit or any other fitness trackware of proprietary wearables in order to give recommendations based on body temps, heart rate, spO2 and blood pressure*

---

# Developed plan (October 2026)

## Reality check on data sources

- **Google Fit:** Google deprecated the Fit APIs in favour of Health Connect. Do not build on them.
- **Da Fit and other vendor apps:** No public API. Their data reaches Solene only if the vendor app writes to Health Connect. Health Connect's own settings show which apps write which data, so check each app there.
- **Watches whose app doesn't write to Health Connect:** Gadgetbridge (FOSS, replaces vendor apps for many cheap watches, including some Moyoung / Da Fit devices) is the open route. Verify whether a given Gadgetbridge version writes to Health Connect before promising it to users.

Health Connect (`androidx.health.connect:connect-client:1.1.0-alpha10`) is therefore the only integration point.

## Where it stands

- **Manifest (`android/app/src/main/AndroidManifest.xml`):**
  - Declares 8 read permissions: `READ_HEART_RATE`, `READ_OXYGEN_SATURATION`, `READ_BODY_TEMPERATURE`, `READ_RESTING_HEART_RATE`, `READ_RESPIRATORY_RATE`, `READ_BLOOD_PRESSURE`, `READ_STEPS`, and `READ_SLEEP`.
  - Already declares `androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE` on `MainActivity` and the `ViewPermissionUsageActivity` activity-alias required by Health Connect.
- **Repository (`android/app/src/main/java/com/solene/app/data/healthconnect/HealthConnectRepository.kt`):**
  - `PERMISSIONS` matches those same 8 record types (`HeartRateRecord`, `OxygenSaturationRecord`, `BodyTemperatureRecord`, `RestingHeartRateRecord`, `RespiratoryRateRecord`, `BloodPressureRecord`, `StepsRecord`, `SleepSessionRecord`).
  - `readVitals()` returns `HealthVitals` with latest values from the last 24 hours (HR with `heartRateTimestamp`, resting HR, SpO2, body temperature, respiratory rate, systolic/diastolic BP, latest sleep session duration in minutes) plus `StepsRecord.COUNT_TOTAL` aggregated from start of day to `now`. (Note: the KDoc on `readVitals` mentions 7 days for steps/sleep, while the code queries start of day for steps and 24 hours for sleep.)
  - `checkAvailability()` returns `HealthConnectAvailability` (`AVAILABLE`, `NOT_INSTALLED`, `NOT_SUPPORTED`).
- **UI (`android/app/src/main/java/com/solene/app/ui/you/YouScreen.kt`, `YouViewModel.kt`):**
  - Shows the `HealthVitalsCard` (`HealthVitalsGrid` with 8 tiles, `Last synced` timestamp from `heartRateTimestamp`, and a Refresh button).
  - Nothing is stored, charted over time, prefilled into the day log, or used by predictions.
- **Not in code yet:** `BasalBodyTemperatureRecord`, `SkinTemperatureRecord`, `MenstruationFlowRecord`, `MenstruationPeriodRecord`, write permissions, daily series queries, day-log temperature prefill, and cycle overlay charts.

## Data model

Keep Health Connect as the store for wearable history. Solene reads on demand and does not copy wearable time series into DataStore.

Add small in-memory models in `data/healthconnect/HealthConnectRepository.kt` (or a new file in `data/healthconnect/`):

- `DailyWearableSummary(date: LocalDate, restingHeartRateBpm: Long?, basalTemperatureCelsius: Double?, skinTemperatureDeltaCelsius: Double?, sleepMinutes: Long?, steps: Long?, activeCaloriesKcal: Double?)` for the N-day series.
- `WearableCyclePoint(cycleDay: Int, date: LocalDate, restingHeartRateBpm: Long?, basalTemperatureCelsius: Double?)` for the cycle overlay chart.
- `TemperaturePrefill(celsius: Double, recordedAt: Instant, sourceApp: String?)` passed into `DayLogUiState` as an optional suggestion banner (only stored in `CycleDay.temperature` once the user saves).
- One new DataStore key in `UserPreferences.kt` (for Milestone 5 only):
  - `PreferenceKeys.HEALTH_CONNECT_WRITE_PERIODS = booleanPreferencesKey("hc_write_periods")` and `UserProfile.healthConnectWritePeriods: Boolean = false`.

Reuse `CycleDay` (`domain/model/CycleDay.kt`) and `UserCycleRepository.saveCycleDay` for period import and temperature acceptance.

## Screens and flows

### 1. Temperature prefill in Day Log (`DayLogScreen`, `DayLogViewModel`)

1. User opens a day with `temperature == null` (today or a past date).
2. `DayLogViewModel` checks Health Connect for a `BasalBodyTemperatureRecord` assigned to that wake-up date (only if `READ_BASAL_BODY_TEMPERATURE` is already granted; never pop up a permission prompt unasked inside the editor).
3. If found, prefill `temperature` text and show a small label under the field: `"Prefilled from Health Connect"` with a one-tap **Clear** action.
4. Saving the day persists `CycleDay.temperature` through the normal `saveCycleDay` flow.
5. Never prefill from `SkinTemperatureRecord` or generic `BodyTemperatureRecord`. Skin temperature is not basal body temperature, and mixing measurement methods breaks the temperature-shift rule in `FertilityRules.kt` ([[Personalized Cycle Tracking and Prediction]]).

### 2. Cycle overlay chart (`YouScreen` or `StatsScreen`)

1. Below `HealthVitalsCard` on the You tab (or on Stats, see Open questions), show a **Cycle trends** card once `hasAnyPermission()` is true and at least 3 days of data exist in the current cycle.
2. User toggles between **Resting HR** and **Temperature** (two `FilterChip`s).
3. A simple Compose `Canvas` line chart plots values against cycle day (`1..N`) for the current cycle, with a faint dashed line showing the user's own baseline (their first-half / pre-shift mean, never a population threshold).
4. Show one plain factual summary line when enough points exist, for example: `"Your resting heart rate averaged 3 bpm higher in the second half of this cycle."`
5. Days without readings leave gaps on the chart instead of interpolating. Show `"Last reading: ..."` using the latest record's timestamp.

### 3. One-time period import and opt-in write-back (`SettingsScreen` or `YouScreen`)

1. **Import:** Under `Settings -> Data Management` (or a `Sync & Import` row on `YouScreen`), tap **Import periods from Health Connect**.
2. Request `READ_MENSTRUATION` if not granted. Read `MenstruationFlowRecord` (and `MenstruationPeriodRecord` as fallback when flow level is missing).
3. Show a preview dialog: `"Found X bleeding days across Y periods. Existing logged days will not be overwritten."` Tap **Import** to write each missing day via `CycleRepository.saveCycleDay`.
4. **Write-back (off by default):** Add a switch **Write logged periods to Health Connect** in Settings -> Data Management. Turning it on requests `WRITE_MENSTRUATION`. When enabled, saving or clearing bleeding in `UserCycleRepository.saveCycleDay` writes or deletes the matching `MenstruationFlowRecord`.

### Out of scope: blood pressure and SpO2 recommendations

Keep showing blood pressure and SpO2 in `HealthVitalsGrid` as raw values. Do not generate cycle recommendations or flag "abnormal" readings:

- There is no safe automated cycle guidance for blood pressure or SpO2.
- Flagging abnormal values turns the app into a medical device.

## Permissions

Request each new permission only when the user turns on or uses the feature that needs it, not on first launch:

| Permission | Needed for |
|---|---|
| `READ_BASAL_BODY_TEMPERATURE` | Temperature prefill in Day Log (Milestone 2) |
| `READ_SKIN_TEMPERATURE` | Optional skin-temp relative delta chart (Milestone 3, if supported by SDK/device) |
| `READ_MENSTRUATION` | One-time period import (Milestone 4) |
| `WRITE_MENSTRUATION` | Opt-in bleeding write-back (Milestone 5) |
| `READ_ACTIVE_CALORIES_BURNED` | [[Daily well-being plan]] |
| `READ_HEALTH_DATA_IN_BACKGROUND` | [[Daily well-being plan]] (alarm check when app is closed) |

Keep `YouScreen.kt`'s `NOT_INSTALLED` message accurate for FOSS users too (Health Connect is built into Android 14+ and available via APK on Android 13 and below; avoid assuming Play Store is required).

## Milestones

1. **Daily history series in `HealthConnectRepository` (done):**
   - Add `readDailyHistory(days: Int): List<DailyWearableSummary>` using `aggregate` for steps and deduplicated per-day grouping for resting HR, basal/skin temp, and sleep, assigning overnight records to the wake-up date using each record's own `ZoneOffset`.
   - Acceptance checks:
     - Returns one entry per calendar day for the last `days` days with `null` for missing metrics (no zero-filling or interpolation).
     - Overnight sleep or temperature records belong to the wake-up `LocalDate` in the record's zone offset.
     - Overlapping step sources use Health Connect aggregation (`StepsRecord.COUNT_TOTAL`).
2. **Basal temperature prefill in `DayLogViewModel` / `DayLogScreen` (done):**
   - Declare `READ_BASAL_BODY_TEMPERATURE` in `AndroidManifest.xml` and add an optional permission prompt in `YouScreen` (or a small link in `DayLogScreen` to grant it).
   - Acceptance checks:
     - Opening an empty day with a `BasalBodyTemperatureRecord` prefills the temperature text and shows `"Prefilled from Health Connect"`.
     - Opening a day that already has a logged temperature never overwrites it.
     - `BodyTemperatureRecord` and `SkinTemperatureRecord` never prefill the BBT field.
3. **Resting HR and temperature cycle overlay chart (done):**
   - Lives on the You tab as a **Cycle trends** card below Health Vitals. Pure maths in `data/healthconnect/WearableCycleTrend.kt` (`buildCycleTrend`), tested by `WearableBaselineTest`. Declares `READ_SKIN_TEMPERATURE`. Temperature uses basal readings when the cycle has 3 or more, otherwise skin temperature change, never both mixed.
   - Acceptance checks:
     - Plots daily resting HR and basal/skin temp delta by cycle day (`1..N`) against the user's own baseline.
     - Missing days show gaps instead of interpolated lines, and the card displays the last record timestamp.
     - No population thresholds or medical claims appear in copy.
4. **One-time period import (done):**
   - Declares `READ_MENSTRUATION` in `AndroidManifest.xml`, adds pure mapping and merge/skip logic in `data/healthconnect/MenstruationImporter.kt` (tested by `MenstruationImportTest`), `readMenstruationRecords` in `HealthConnectRepository`, `saveMissingCycleDays` in `CycleRepository` / `UserCycleRepository`, and an **Import periods from Health Connect** row with confirmation summary dialog in `YouScreen` / `YouViewModel`.
   - Acceptance checks:
     - Imports `MenstruationFlowRecord` (mapping flow levels to `BleedingIntensity`, with `MenstruationPeriodRecord` fallback) without overwriting already-logged `CycleDay` entries.
     - Shows a confirmation summary (days, periods, date range, skipped count) before saving.
5. **Opt-in period write-back:**
   - Declare `WRITE_MENSTRUATION` in `AndroidManifest.xml` and add `healthConnectWritePeriods` in `UserPreferences.kt`.
   - Acceptance checks:
     - Off by default; only writes after the user enables the switch and grants `WRITE_MENSTRUATION`.
     - Saving or clearing a bleeding day updates or deletes the Health Connect record for that date.

## Tests

Plain JUnit tests under `android/app/src/test/java/com/solene/app/data/healthconnect/`:

- **Milestone 1:** `WearableHistoryMapperTest`: tests pure day-bucketing functions for wake-up date assignment across midnight, explicit `ZoneOffset` handling (e.g. travel across time zones), and keeping missing days as `null`.
- **Milestone 2:** `TemperaturePrefillTest`: tests that an already-logged `CycleDay.temperature` wins over Health Connect prefill, and that invalid/out-of-range values (`< 35.0` or `> 42.0` °C) are ignored.
- **Milestone 3:** `WearableBaselineTest`: tests computing personal first-half vs. second-half mean difference with missing days (`null`s skipped).
- **Milestone 4:** `MenstruationImportTest`: tests mapping Health Connect flow levels to `BleedingIntensity` and skipping dates that already have logged data.
- **Milestone 5:** One test verifying write-back is skipped when `healthConnectWritePeriods == false` and maps `BleedingIntensity` consistently when enabled.

## Edge cases and risks

- **Gaps:** The watch was not worn or synced late. Show `"No data"` and gaps rather than interpolating, and show the latest record time.
- **Duplicate sources:** Prefer Health Connect `aggregate` calls (as `readStepsToday` already does). For raw records (resting HR, basal temp), pick one deterministic source per day (for example, the latest record or most frequent `dataOrigin`) instead of averaging incompatible sensors.
- **Time zones:** Use each record's `startZoneOffset` / `endZoneOffset` (or `zoneOffset`) when assigning a calendar day, falling back to `ZoneId.systemDefault()` only when the offset is null.
- **SDK alpha stability:** `connect-client:1.1.0-alpha10` is already in `build.gradle.kts`. Check whether `SkinTemperatureRecord` exists in `1.1.0-alpha10` before coding Milestone 3 (if absent, stick to `BasalBodyTemperatureRecord` and `RestingHeartRateRecord` or bump `connect-client` only if needed and FOSS-compatible).
- **Privacy on write-back:** Cycle data is sensitive. Write-back stays off by default and must never run silently during onboarding or import.

## Open questions for the owner

1. Should the cycle overlay chart live on the **You** tab (next to `HealthVitalsCard`) or on the **Stats** tab (next to cycle length stats)?
2. Should **Import periods from Health Connect** live in Settings -> Data Management (next to Export) or in the You tab's Health Vitals card?
3. When both `BasalBodyTemperatureRecord` and `BodyTemperatureRecord` are absent (most smartwatches only write wrist skin temp, if anything), is resting HR alone enough for the Milestone 3 chart?

## Ideas, not planned

- Show a one-line note on `YouScreen` explaining which wearable data types Gadgetbridge or common watch apps actually forward to Health Connect, helping users debug empty tiles offline.
