**FEATURES:**

**IMPLEMENTATION**: One By One.

Utilise the phone's processing power to render a belly according to weeks passed. Show 

	**FEATURES**:
- 3D Visuals, Organ Development and Milestones
- Granular Tracking
- Kick Counters
- Contraction Timer
- Syncs to a Partner's Phone [[Partner Sharing]]
- Expert written medical articles.

**DETAILED TRACKING**

Use highly specific markers provided by user. Like poor sleep, pain, nausea, etc. Serve up articles from medical professionals.

---

*Pregnancy mode, contraction timer, kick counter, granular pregnancy symptoms, weekly articles, partner sync, and a procedural 3D torso visual.*

Related notes: [[solene - Fork of drip - open source period tracker app]], [[Developer Options]], [[Health Content Library]], [[Wearable Integration]], [[Partner Sharing]].

---

# Pregnancy Tracking (Detailed)

## 1. Where it stands today

No pregnancy UI or tracking logic exists in `android/` yet, though several existing pieces already touch it:

- **Profile and DataStore:** `data/datastore/UserPreferences.kt` (`UserProfile`, `PreferenceKeys`, `UserPreferencesRepository`) already stores `heightCm`, `weightKg`, and `developerOptionsEnabled` in `soleneDataStore` (`androidx.datastore:datastore-preferences`). There is no SQLite, Jetpack Security, or SQLCipher in the app.
- **Developer options:** Milestone 1 is shipped (`SettingsScreen.kt` 7-tap unlock on Version; `SettingsViewModel.kt`). The planned pregnancy-mode toggle from [[Developer Options]] can live there while pregnancy features are built, then move to normal Settings.
- **Cycle calculations and pause points:**
  - `data/prediction/CycleHistory.kt` (`periodStarts`, `completedCycles`) turns every pair of consecutive period starts into a `CompletedCycle`. Without skipping pregnancy gaps, a pregnancy would become a ~280-day cycle and skew averages and predictions.
  - `data/repository/UserCycleRepository.kt` (`buildSnapshot`, `getFertilityStatus`, `getPredictedBleedingDays`, `getCycleStats`) drives `HomeViewModel`, `CalendarViewModel`, and `StatsViewModel`.
  - `notifications/ReminderScheduler.kt` schedules `ACTION_DAILY` and `ACTION_PERIOD` alarms.
- **Day log and export:** `domain/model/CycleDay.kt` already has `PainType.NAUSEA`, `PainType.HEADACHE`, `PainType.BACKACHE`, `PainType.BREAST_TENDERNESS`, `PainType.BLOATING`, and `Mood.TIRED`. `SettingsViewModel.kt` (`buildCsvExport`, `buildJsonExport`) exports `CycleDay` entries.
- **Wearables:** `data/healthconnect/HealthConnectRepository.kt` (`HealthVitals.sleepDurationMinutes`) already reads `SleepSessionRecord`.

## 2. Data model

Store new data in `UserPreferences.kt` (`soleneDataStore`) using `@Serializable` JSON strings (matching `StoredCycleDay` and `kotlinx-serialization-json`), and include records in `SettingsViewModel` JSON/CSV export:

```kotlin
@Serializable
data class PregnancyRecord(
    val id: String,
    val lastPeriodDate: String, // ISO LocalDate
    val dueDate: String,        // ISO LocalDate; editable
    val endedDate: String? = null,
    val hideAfterEnd: Boolean = false,
)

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
```

- **Reuse existing fields:** Use `UserProfile.heightCm` and `UserProfile.weightKg` for the 3D torso visual instead of duplicating them in a separate encrypted store. If stronger at-rest encryption is added later, encrypt `soleneDataStore` as a whole so all reproductive data is protected together.
- **Granular symptoms on `CycleDay`:** Reuse `PainType.NAUSEA`, `PainType.HEADACHE`, `PainType.BACKACHE`, `PainType.BREAST_TENDERNESS`, `PainType.BLOATING`, and `Mood.TIRED`. Add `val pregnancySymptoms: Set<PregnancySymptom> = emptySet()` (`HEARTBURN`, `SWELLING`, `POOR_SLEEP`, `FETAL_MOVEMENT`) to `CycleDay` and `StoredCycleDay`.
- **3D torso preferences:** Add `TorsoVisualSettings(bodyFrame: BodyFrame = BodyFrame.AVERAGE, softness: Float = 0.5f)` in DataStore when the 3D milestone lands.

## 3. Screens and flows

### Pregnancy mode (start, active, end)

1. **Start:** Settings (or Settings -> Developer options while in development) -> **"I'm pregnant"** -> choose either **First day of last period** (pre-filled from `UserProfile.lastPeriodDate` if set) or **Estimated due date** -> tap **Start**.
   - Default calculation: `dueDate = lastPeriod + 280 days` (40 weeks, Naegele's estimate; exact clinical wording and calculation notes **to verify** against NHS / WHO / ACOG). Gestational age displays as `"Week X, day Y"`.
2. **While active:**
   - `UserCycleRepository` pauses period predictions; `ReminderScheduler` cancels `ACTION_PERIOD` (`ACTION_DAILY` stays if enabled).
   - `HomeScreen` replaces `CycleProgressRing`, the fertility card, and the `Next Period` card with a **Pregnancy** card showing gestational week/day, estimated due date with an **"Update due date"** button (for ultrasound adjustments), quick links to **Kick counter**, **Contraction timer**, and (later) **3D visual**, plus the matching weekly card from [[Health Content Library]]. **Log Today** stays on Home.
   - `CalendarScreen` hides `predictedBleedingDays` and shows gestational week labels (for example `W14` at each week start) alongside logged days.
   - `StatsScreen` stays frozen at pre-pregnancy cycles.
3. **End:** Settings -> **"Pregnancy ended"** -> choose end date -> optional toggle **"Hide pregnancy cards and history"** -> confirm.
   - Wording is strictly neutral for every outcome (birth, miscarriage, termination, stillbirth). Never show celebratory copy or `"Congratulations"`.
   - `CycleHistory.completedCycles` skips any interval overlapping a `PregnancyRecord` so a 280-day gap never enters cycle averages or predictions. The next logged non-excluded period bleeding starts a new cycle.

### Contraction timer

- Opened from the Home Pregnancy card (`SoleneRoutes.CONTRACTIONS`).
- Keeps screen on while active; large single button: **Start contraction** (persists `startEpochMs` immediately) -> live elapsed timer -> **Stop contraction** (persists `endEpochMs`).
- Shows each contraction's duration, start-to-start interval, and last-hour averages.
- Optional user-entered alert rule: `"Alert me when contractions are <= X min apart, lasting >= Y sec, for Z min"` (user enters what their midwife or doctor advised; app ships no built-in clinical rule, example copy **to verify** against NHS / ACOG).

### Kick counter

- Opened from the Home Pregnancy card (`SoleneRoutes.KICK_COUNTER`).
- Tap **Start session** -> tap **+1 movement** for each kick/roll (persisted immediately) -> tap **Finish**.
- Lists past sessions (date, duration, count) so the user can see their own usual pattern.
- **No pass/fail threshold:** Guidance on fixed counts differs by country (NHS vs ACOG guidance **to verify**).
- Every screen displays a clear notice: *"If you notice your baby moving less than usual, contact your midwife or maternity unit straight away. Don't wait until tomorrow."* (Exact wording **to verify** against NHS / RCOG guidance.)

### Granular tracking and weekly articles

- When pregnancy mode is active (or on days that already logged them), `DayLogScreen` shows a **Pregnancy symptoms** `LogSection` with chips for `Heartburn`, `Swelling`, `Poor sleep` (showing `HealthVitals.sleepDurationMinutes` when Health Connect is connected), and `Fetal movement`, alongside existing `Nausea`, `Headache`, and `Tired` chips.
- Each marker and each pregnancy week links to its article in [[Health Content Library]]. Unreviewed articles display `"Not yet medically reviewed"` with their sources.

### 3D torso visual (last feature)

- Opened from the Home Pregnancy card (`SoleneRoutes.PREGNANCY_TORSO`), clearly labeled as an illustrative visual, not a medical measurement or prediction.
- Renders a single neutral torso mesh (upper torso, ribs, abdomen, pelvis start; no arms, legs, head, or clothing in v1; ~5k to 20k vertices; local axes `x` left/right, `y` vertical, `z` forward).
- Scrub slider previews weeks 6 to 40 (week range **to verify**), defaulting to current gestational week, with height/weight from `UserProfile` and frame presets (`Narrow`, `Average`, `Broad`).

#### Procedural deformation model (preserved for the 3D milestone)

- **Renderer:** Google Filament (`Apache-2.0`, FOSS, no Google Play Services) loading a glTF/GLB mesh in Compose.
- **Normalized week growth (sigmoid so early weeks stay subtle):**
  - `weekT = clamp((week - 6) / 34, 0, 1)`
  - `growth = 1 / (1 + exp(-8 * (weekT - 0.55)))`
- **Ellipsoid abdomen mask:**
  - `abdomenMask = exp(-pow(x / abdomenWidth, 2) - pow((y - abdomenCenterY) / abdomenHeight, 2) - pow((z - abdomenCenterZ) / abdomenDepth, 2))`
- **Vertex displacement (forward push, late lower sag, smaller side expansion, very low asymmetry noise):**
  - `vertex.z += growth * maxForwardDisplacement * abdomenMask + noise(pos * 2.0) * growth * variationStrength * abdomenMask` (`variationStrength = 0.005..0.02`)
  - `vertex.y -= growth * growth * sagFactor * abdomenMask`
  - `vertex.x += sign(vertex.x) * (growth * sideExpansionFactor * abdomenMask) * abs(vertex.x)`
- **Soft body parameter scaling (clamped so shapes stay believable):**
  - `heightScale = heightCm / 165`, `bmi = weightKg / pow(heightCm / 100, 2)`
  - Map `heightScale`, `bmiVisualScale`, `frameWidthScale`, `torsoLengthScale`, and `softnessScale` onto `maxForwardDisplacement`, `abdomenWidth`, `abdomenHeight`, and `sagFactor`.
- **Execution strategy:** Implement deformation on CPU first (recomputed only when week or parameters change; target < 16 ms, acceptable < 33 ms). Port to a Filament vertex shader/material only after the shape passes visual checks and only if slider dragging needs GPU speed. Pause rendering when the screen is off-screen.
- **Files:** `ui/pregnancy/PregnancyTorsoScreen.kt`, `ui/pregnancy/TorsoRenderer.kt`, `ui/pregnancy/AbdomenDeformer.kt`.

## 4. Milestones

Build order matches [[solene - Fork of drip - open source period tracker app]]: pregnancy mode first, 3D torso last.

### Milestone 1: Pregnancy mode, cycle pause, and due date editing (Done)

Implemented: `PregnancyRecord` in `UserPreferences.kt`, `PregnancyDates.kt`, Developer options toggle + start/update/end flows in `SettingsScreen.kt` / `SettingsViewModel.kt`, cycle pause and resumption in `UserCycleRepository.kt` and `CycleHistory.kt`, period reminder pause/cancellation in `ReminderScheduler.kt`, Pregnancy card with due date editing on `HomeScreen.kt`, and gestational week labels on `CalendarScreen.kt`, plus `CycleHistoryPregnancyTest` and `PregnancyDatesTest`.

Acceptance checks:
1. Starting pregnancy mode pauses period predictions, hides predicted bleeding on `CalendarScreen`, and cancels `ACTION_PERIOD`.
2. Editing the due date updates gestational week/day immediately on `HomeScreen` and `CalendarScreen`.
3. Ending pregnancy mode with a date uses neutral copy, offers to hide pregnancy content, and prevents a 280-day cycle from appearing in `StatsScreen` or `CyclePredictionEngine`.

Tests (`android/app/src/test/java/com/solene/app/`):
1. `CycleHistoryPregnancyTest`: verifies `completedCycles` skips any interval overlapping a `PregnancyRecord` and resumes cleanly on the next period start.
2. `PregnancyDatesTest`: verifies `lastPeriod <-> dueDate` (280-day default), week/day formatting, and due date override.

### Milestone 2: Contraction timer and kick counter (Done)

Implemented: `ContractionEntry` / `ContractionSession` / `ContractionAlertRule` / `KickSession` persistence in `UserPreferences.kt`, pure timing and session helpers in `ContractionStats.kt` and `KickSessions.kt`, `ContractionTimerScreen.kt` + `ContractionTimerViewModel.kt` (keep screen on while active, duration, start-to-start intervals, 1-hour summary, custom `X / Y / Z` alert rule, TalkBack live announcements), `KickCounterScreen.kt` + `KickCounterViewModel.kt` (persistent reduced-movement notice on every state, no pass/fail score, session history), Home Pregnancy card links (`SoleneRoutes.CONTRACTIONS`, `SoleneRoutes.KICK_COUNTER`), CSV/JSON export in `SettingsViewModel.kt`, plus `ContractionStatsTest` and `KickSessionTest`.

Acceptance checks:
1. Every tap (start/stop contraction, +1 kick) persists immediately and survives process death.
2. Contraction view displays duration, start-to-start intervals, and 1-hour averages; user alert triggers only when user's custom rule matches.
3. Kick counter has no pass/fail score and displays reduced-movement advice on every state.

Tests:
1. `ContractionStatsTest`: verifies duration, start-to-start intervals, 1-hour averages, and custom `X / Y / Z` alert matching.
2. `KickSessionTest`: verifies session creation, kick increment, completion, and history sorting.

### Milestone 3: Granular pregnancy tracking and weekly articles

Add `PregnancySymptom` to `CycleDay.kt` and `StoredCycleDay`, show pregnancy chips in `DayLogScreen.kt` (reusing `PainType` / `Mood` and `HealthVitals.sleepDurationMinutes`), include them in `SettingsViewModel` export, and link weekly/marker cards to [[Health Content Library]].

Acceptance checks:
1. Pregnancy-only chips appear in `DayLogScreen` when pregnancy mode is active (or on days that already have them).
2. Existing `PainType` and `Mood` values are reused without duplicate chips.
3. Weekly cards and symptom `(i)` icons open matching articles from [[Health Content Library]].

Tests:
1. `PregnancyDayLogTest`: verifies `StoredCycleDay` round-trip and CSV/JSON export with and without `pregnancySymptoms`.

### Milestone 4: Partner sharing fields

Add optional `pregnancyWeek`, `dueDate`, `lastKickSummary`, and `activeContractionSummary` to the [[Partner Sharing]] snapshot, each behind a tracker toggle.

Acceptance checks:
1. Pregnancy fields are omitted (`null`) unless pregnancy mode is on and the tracker enables each toggle.
2. Partner mode displays shared pregnancy summaries read-only.

Tests:
1. `PartnerPregnancySnapshotTest`: verifies disabled toggles strip pregnancy fields from serialized snapshots.

### Milestone 5: 3D torso viewer and procedural belly (last)

Split into 3 small PRs so Filament size and CPU math are verified early:
- **5a (Static GLB viewer):** Add Filament, load neutral torso GLB in `PregnancyTorsoScreen.kt`, measure APK size increase.
- **5b (CPU deformation + controls):** Implement `AbdomenDeformer` (sigmoid growth, ellipsoid mask, height/weight/`BodyFrame` clamping) and week 6–40 slider.
- **5c (GPU shader + polish, optional):** Move math to shader uniforms only if CPU update exceeds ~16–33 ms; tune studio lighting and `"visual illustration"` framing.

Acceptance checks:
1. Filament APK size increase is measured and noted in PR 5a.
2. Weeks 6, 20, 32, and 40 deform smoothly with no mesh tearing or obvious normal artifacts, and CPU update finishes under 33 ms.
3. Extreme height/weight inputs clamp safely; users can ignore or disable the 3D card.

Tests:
1. `AbdomenDeformerTest`: verifies `weekT` bounds, monotonic sigmoid `growth`, zero displacement outside the abdomen mask, and clamped body-parameter scaling.

## 5. Edge cases and risks

- **Pregnancy loss wording:** Test the ending flow for miscarriage/loss first. Keep every string neutral, never show `"Congratulations"` anywhere, and let users hide pregnancy content afterwards.
- **Due date shifts:** Early ultrasounds often adjust due dates by 1 to 2 weeks, so keep **"Update due date"** easy to reach on the Home Pregnancy card.
- **Postpartum / miscarriage bleeding:** Bleeding right after a pregnancy ends should not start a normal cycle prematurely; requiring an explicit `endedDate` (plus future bleeding-exclusion in [[Developer Options]]) prevents corrupting `CycleHistory`.
- **Liability:** Contraction timer and kick counter are personal recording logs, not clinical monitors. Every screen directs users to their midwife or doctor and never says `"everything is fine"`.
- **APK size from Filament:** Native `.so` libraries add megabytes to the APK. Measuring this in Milestone 5a prevents surprises for F-Droid and low-storage devices.

## 6. Open questions for the owner

1. When a pregnancy ends and the user chooses to hide pregnancy content, should past `KickSession` and `ContractionSession` logs stay in storage/export (just hidden) or offer a one-tap delete?
2. Is Filament's APK size cost (several MB per ABI, measured in Milestone 5a) acceptable for F-Droid, or should 3D ship with ABI splits or as an optional build flavour?
3. Should the 3D torso slider stop at week 40 or allow up to week 42?
