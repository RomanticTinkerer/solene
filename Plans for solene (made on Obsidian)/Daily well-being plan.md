*Daily well-being suggestions based on data pulled from [[Wearable Integration]]*

Including suggestions on:

Locomotion (if steps haven't been hit on basis of Cycle position)
Exercise (if calories haven't been burnt till on the daily goal)
etc.


Options to (on the reminder notification/screen)
to include symptoms on why you weren't able to perform or hit limit, so you log on symptoms of menstruation or you could log lack of morale.

---

# Developed plan (October 2026)

## Where it stands

- **Health Connect (`android/app/src/main/java/com/solene/app/data/healthconnect/HealthConnectRepository.kt`, `AndroidManifest.xml`):**
  - `READ_STEPS` and `READ_SLEEP` are already declared and read in `readVitals()` (`StepsRecord.COUNT_TOTAL` aggregate from start of day, latest `SleepSessionRecord` duration).
  - `ActiveCaloriesBurnedRecord`, `READ_ACTIVE_CALORIES_BURNED`, and `READ_HEALTH_DATA_IN_BACKGROUND` are not declared or read yet.
- **Reminders (`android/app/src/main/java/com/solene/app/notifications/`):**
  - `ReminderScheduler.kt` schedules `ACTION_DAILY` (`REQUEST_DAILY = 1`) and `ACTION_PERIOD` (`REQUEST_PERIOD = 2`) with `AlarmManager.setAndAllowWhileIdle`, and reschedules on `cycleRepository.updates` and `ReminderReceiver` broadcasts (`BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED`, `MY_PACKAGE_REPLACED`).
  - `ReminderNotifications.kt` creates `CHANNEL_DAILY` and `CHANNEL_PERIOD`, gates posts with `POST_NOTIFICATIONS`, and sets `VISIBILITY_PRIVATE` with a generic `publicVersion` on lock screens.
  - `ReminderSchedule.kt` computes the next alarm instant (`nextDaily`, `periodReminder`) and parses/formats stored times (`ReminderTime`).
- **Day logging (`domain/model/CycleDay.kt`, `data/repository/UserCycleRepository.kt`):**
  - `Mood` has `HAPPY, SAD, ANXIOUS, ENERGETIC, TIRED, CALM, IRRITABLE` (no "low motivation" value yet).
  - `PainType` has `CRAMPS, HEADACHE, BACKACHE, BREAST_TENDERNESS, BLOATING, NAUSEA` (`CRAMPS` already exists).
  - `UserCycleRepository.saveCycleDay(day)` replaces the full `CycleDay` under `writeLock`. Quick-logging a single symptom from a notification needs a merge helper so existing fields (bleeding, temperature, mucus, note) are never wiped.
- **Cycle phase (`domain/model/FertilityStatus.kt`, `UserCycleRepository.kt`):**
  - `getFertilityStatus()` returns `FertilityStatus.phase`: `0` (unknown), `1` (pre-ovulatory), `2` (fertile or shift not yet detected), `3` (post-ovulatory / luteal). `getTodayCycleDay()?.bleeding != null` tells whether today is a bleeding day.

## Data model

Reuse `CycleDay` and `UserProfile` (`android/app/src/main/java/com/solene/app/data/datastore/UserPreferences.kt`).

1. **Extend `Mood` (`domain/model/CycleDay.kt`):**
   - Add `UNMOTIVATED` (label `"Low motivation"` in `DayLogScreen.kt`, or `"Unmotivated"`). CSV/JSON export in `SettingsViewModel.kt` and DataStore `StoredCycleDay` serialization already work automatically via enum `.name`.
2. **Add DataStore keys in `UserPreferences.kt`:**
   - `WELLBEING_CHECK_ENABLED` (`Boolean`, default `false`).
   - `WELLBEING_CHECK_TIME` (`String`, default `"07:00 PM"`, parsed with `ReminderTime`).
   - `STEP_GOAL` (`Int?`, default `null`, user-chosen).
   - `ACTIVE_CALORIE_GOAL` (`Int?`, default `null`, user-chosen).
   - Four optional phase multipliers (`Float`, all default `1.0f`):
     - `MULTIPLIER_MENSTRUAL`, `MULTIPLIER_FOLLICULAR`, `MULTIPLIER_FERTILE`, `MULTIPLIER_LUTEAL`.
   - Store on `UserProfile` (or one small nested `WellbeingPreferences` data class inside `UserProfile` to keep `UserProfile` readable).
3. **Add one merge helper on `CycleRepository` / `UserCycleRepository`:**
   - `suspend fun mergeTodaySymptom(mood: Mood? = null, addPain: PainType? = null)` (or `mergeDaySymptom(date, ...)`). Inside `writeLock`, reads the existing `CycleDay` for that date (or `CycleDay(date)`), sets `mood` if provided, adds `addPain` to `pain` if provided, and saves without touching other fields.
4. **Pure evaluation helper (`notifications/WellbeingCheck.kt`, Android-free):**
   - `enum class WellbeingPhase { MENSTRUAL, FOLLICULAR, FERTILE, LUTEAL, UNKNOWN }` mapped from today's bleeding + `FertilityStatus.phase`.
   - `effectiveTarget(baseGoal: Int?, phase: WellbeingPhase, multipliers): Int?` returns `(baseGoal * multiplier).roundToInt()`.
   - `shouldSkipForToday(today: CycleDay?)`: returns `true` if `today?.mood in setOf(Mood.TIRED, Mood.UNMOTIVATED)` or `PainType.CRAMPS in today?.pain.orEmpty()` (or any `PainType` logged today).

## Screens and flows

### Settings: Evening well-being check (`SettingsScreen`, `SettingsViewModel`)

1. In `SettingsScreen` -> `Notifications`, add a third switch: **Evening well-being check** (off by default) and a **Check time** row (default 7:00 PM, opens the same `TimePicker` dialog pattern).
2. Turning it on asks for `POST_NOTIFICATIONS` (already wired in `SettingsScreen.kt`) and prompts for Health Connect permissions (`READ_STEPS`, and later `READ_ACTIVE_CALORIES_BURNED` + `READ_HEALTH_DATA_IN_BACKGROUND` if available).
3. A compact **Daily goals** sub-card (either right under that switch when enabled, or on `YouScreen` under Health Vitals) lets the user enter:
   - Step goal (optional integer, e.g. 7,000; blank means step check off).
   - Active calorie goal (optional integer, e.g. 300 kcal; blank means calorie check off).
   - Expandable **Adjust goals by cycle phase** row with four simple sliders or chips (`0.5x` to `1.2x`, default `1.0x`) for Menstrual, Follicular, Fertile window, and Luteal.

### Alarm check and notification (`ReminderScheduler`, `ReminderNotifications`, `ReminderReceiver`)

1. `ReminderScheduler` adds `ACTION_WELLBEING` (`REQUEST_WELLBEING = 3`) using `ReminderSchedule.nextDaily(now, wellbeingTime)`.
2. When the alarm fires at 19:00:
   - Skip silently if check is disabled, neither goal is set, or `shouldSkipForToday(todayDay)` is true.
   - Check if `HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND` is available and `READ_HEALTH_DATA_IN_BACKGROUND` is granted:
     - **If yes:** read today's steps (and active calories in Milestone 3) plus sleep duration for context. If all active targets are met, skip silently. Otherwise post a factual nudge, e.g. `"4,200 of 7,000 steps today. A 15-minute walk would close most of the gap."` (include `"as of {time}"` if available; sleep is shown as neutral context only, never nagged about).
     - **If background read is unavailable or denied:** post a neutral `"How was today?"` notification with the same quick-log buttons, and compute the goal comparison when the app opens on Home.
3. Lock-screen `publicVersion` stays generic (`"Solene"`, `"You have a check-in"`), matching `ReminderNotifications.kt`.
4. Notification has at most three Android action buttons + body tap:
   - **Cramps** -> broadcast to `ReminderReceiver` (`ACTION_QUICK_LOG_CRAMPS`) -> calls `mergeTodaySymptom(addPain = PainType.CRAMPS)` and cancels the notification.
   - **Tired** -> broadcast (`ACTION_QUICK_LOG_TIRED`) -> calls `mergeTodaySymptom(mood = Mood.TIRED)` and cancels.
   - **Low motivation** -> broadcast (`ACTION_QUICK_LOG_UNMOTIVATED`) -> calls `mergeTodaySymptom(mood = Mood.UNMOTIVATED)` and cancels.
   - **Body tap** -> opens `DayLogScreen` for today (`ACTION_LOG_TODAY`).

### Home card (`HomeScreen`, `HomeViewModel`)

1. When the well-being check is enabled and the current time is past the check time (or when background reads were unavailable), show a compact **Evening check-in** card on `HomeScreen` if goals aren't met and today has no pain/tiredness/low-motivation logged.
2. Shows current steps / active calories vs. adjusted goal, optional last night's sleep context, and the same three quick-log chips (**Cramps**, **Tired**, **Low motivation**) plus **Log day**.
3. If the user wants more information about a symptom, link cleanly to [[Health Content Library]] once that ships.

## Milestones

1. **Goals in Settings + evening step check (Done):**
   - Add `WELLBEING_CHECK_ENABLED`, `WELLBEING_CHECK_TIME`, `STEP_GOAL`, and `ACTION_WELLBEING` on `ReminderScheduler` / `ReminderNotifications`.
   - Read `READ_HEALTH_DATA_IN_BACKGROUND` capability check (`HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND`), with `"How was today?"` fallback when unavailable.
   - Acceptance checks:
     - Check is off by default; when enabled with a step goal, fires once per day at the chosen time.
     - Posts nothing if the step goal is met or if today already has pain or tiredness logged.
     - Falls back to a neutral prompt when background Health Connect reads are unavailable.
2. **Quick-log actions on notification and Home card (Done):**
   - Add `Mood.UNMOTIVATED`, `mergeTodaySymptom`, the three notification action broadcasts in `ReminderReceiver`, and the Home evening card.
   - Acceptance checks:
     - Tapping **Cramps**, **Tired**, or **Low motivation** on the notification merges into today's `CycleDay` without overwriting bleeding, temperature, mucus, or notes, and dismisses the notification.
     - CSV and JSON exports include `unmotivated` cleanly.
     - The Home card shows the same three chips after check time and disappears once logged or dismissed for today.
3. **Active calories:**
   - Declare `READ_ACTIVE_CALORIES_BURNED` in `AndroidManifest.xml`, add `ACTIVE_CALORIE_GOAL`, and aggregate `ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL` in `HealthConnectRepository`.
   - Acceptance checks:
     - When only steps or only calories is set, the check evaluates only the configured goal; when both are set, it skips only when both are met.
     - No calorie-shaming copy or streaks appear anywhere.
4. **Cycle phase multipliers:**
   - Add the four phase multipliers (default `1.0f`), map `FertilityStatus.phase` + bleeding to `WellbeingPhase`, and add the optional multiplier controls in Settings.
   - Acceptance checks:
     - With default `1.0f` multipliers, targets match the raw goal exactly.
     - Setting e.g. `0.7f` for Menstrual reduces the effective goal only on bleeding days, and falls back to `1.0f` when phase is `UNKNOWN`.

Skipped for now: weekly summaries and streaks (add only if users ask).

## Tests

Plain JUnit tests under `android/app/src/test/java/com/solene/app/`:

- **Milestone 1:** `WellbeingCheckTest`: verifies goal-met skip, pain/tiredness skip, and neutral fallback message when background data is unavailable.
- **Milestone 2:** `CycleSymptomMergeTest`: verifies `mergeTodaySymptom` adds `PainType.CRAMPS` or `Mood.UNMOTIVATED` while preserving existing bleeding, temperature, and notes on that `CycleDay`.
- **Milestone 3:** `WellbeingCheckTest`: verifies step-only, calorie-only, and combined step + calorie evaluation.
- **Milestone 4:** `WellbeingPhaseTest`: verifies mapping bleeding + `FertilityStatus.phase` (`0..3`) to `WellbeingPhase` and applying `0.7f` vs `1.0f` multipliers.

## Edge cases and risks

- **Notification fatigue:** At most one notification per day, off by default, and silent whenever goals are met or a symptom already explains a low-activity day.
- **Background read restriction:** Android 15 / Health Connect requires `READ_HEALTH_DATA_IN_BACKGROUND` for alarm-triggered reads, and not all Health Connect versions/devices support `FEATURE_READ_HEALTH_DATA_IN_BACKGROUND`. The neutral `"How was today?"` fallback + Home card ensures the check still works without it.
- **Late watch sync:** At 19:00 a watch may not have synced since morning. Show `"as of {time}"` when a timestamp is known and keep suggestions gentle.
- **Quick-log overwriting concurrent data:** `mergeTodaySymptom` must run inside `UserCycleRepository.writeLock` after `snapshot.filterNotNull().first()` so tapping a notification button while the app is closed never races with DataStore loading and wipes existing data.
- **Health framing:** Copy stays descriptive and optional, never prescribing exercise targets or treating symptoms. Link to [[Health Content Library]] only for informational reading.

## Open questions for the owner

1. Should the daily step/calorie goals and phase multipliers live in **Settings -> Notifications** (under the evening check toggle) or on the **You** tab (under `HealthVitalsCard`)?
2. On the Home card, if the user taps **Dismiss** for tonight without logging a symptom, should that hide the card until tomorrow?
3. When both `PainType.CRAMPS` and another `PainType` (e.g. `HEADACHE`) are logged, should *any* logged pain suppress the evening nudge, or only `CRAMPS` and `TIRED`/`UNMOTIVATED`?
