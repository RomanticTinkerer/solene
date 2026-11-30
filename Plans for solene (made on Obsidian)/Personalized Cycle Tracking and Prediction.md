Done using Gradient Boosting Trees (training XGBoost on the NFP dataset for period predictions)

Granular tracking, XGBoost needs more derivatives of the NFP dataset to train on for more granular tracking (present on folder titled "Training Data (headstart), both model and data.)

---

# Developed plan (October 2026, updated November 2026)

## Where it stands

Shipped in the native app (`android/`):

- Two XGBoost models, trained on `FedCycleData071012.csv` (159 people, 1,665 cycles): next cycle length and ovulation day.
- `export_ondevice_models.py` exports the trees to JSON (`android/app/src/main/assets/models/`); `XgbOnDeviceModel.kt` walks them on the phone. No network, no native library.
- Retrained in October 2026 with past-only features and 5-fold cross-validation split by person (details in the findings below). RMSE in days:

| Model | Users with 1–2 cycles | Users with 3+ cycles | Fallback with 1–2 cycles | Fallback with 3+ cycles |
|---|---|---|---|---|
| Cycle length | 3.36 | 3.15 | 3.62 (own mean) | **3.05** (own mean) |
| Ovulation day | 3.34 | 2.99 | 3.41 (14-day luteal rule) | **2.91** (14-day luteal rule) |

- **How the app chooses the cycle length** (`CyclePredictionEngine.predict`, `usesModel`):
  - with 1–2 completed cycles, the model;
  - from 3 cycles on, the user's own mean;
  - with none, the stated average.
- **How the app chooses the ovulation day** (`CyclePredictionEngine.estimateOvulation`), first match wins:
  1. a confirmed temperature shift in the current cycle, `PredictionSource.MEASURED`;
  2. the mean of ovulation days measured in past cycles, `PredictionSource.USER_AVERAGE`;
  3. an ovulation day the user entered, `PredictionSource.USER_ENTERED`;
  4. a luteal length the user entered, counted back from the predicted period, `USER_ENTERED`;
  5. the ovulation model, `MODEL`;
  6. 14 days before the predicted period, `LUTEAL_ESTIMATE`.
- Every ovulation day is clamped between cycle day 8 and `cycleLength - 1` (and to 40 for the model). Constants live in `CyclePredictionEngine.companion`.
- Measured ovulation comes from `FertilityRules.measuredOvulationDays(loggedDays, periodStarts, secondary)`. It returns a `Map<LocalDate, Int>` keyed by cycle start: for every cycle with a confirmed shift, the cycle day of ovulation, which Sensiplan puts on the day before the first high measurement.
- Predictions and Stats are built from logged bleeding, not just the onboarding answers.

The models are modest. They help new users a little; after that, the user's own history does the work.

One thing to keep in mind: `predictedNextPeriod` is still `cycleStart + predictedCycleLength`. A measured shift moves the ovulation marker but not the next-period estimate. See "Open questions".

## What runs where

| What | File |
|---|---|
| Trees on the phone | `data/prediction/XgbOnDeviceModel.kt`, `assets/models/*.json` |
| Source choice | `data/prediction/CyclePredictionEngine.kt` |
| Periods and completed cycles | `data/prediction/CycleHistory.kt` |
| Sensiplan rules and measured ovulation | `data/fertility/Sympto.kt`, `data/fertility/FertilityRules.kt` |
| Wiring and the snapshot | `data/repository/UserCycleRepository.kt` |
| Stats | `ui/stats/StatsScreen.kt`, `ui/stats/StatsViewModel.kt` |
| Calendar | `ui/calendar/CalendarScreen.kt`, `ui/calendar/CalendarViewModel.kt` |
| Profile and settings keys | `data/datastore/UserPreferences.kt` |

## Data model

Everything that exists today already covers the three next steps. Two small additions, nothing more.

**Existing, reused as is** (`data/datastore/UserPreferences.kt`): `UserProfile` with `lastPeriodDate`, `averageCycleLength`, `averagePeriodLength`, `priorCycleLengths`, `typicalOvulationDay`, `typicalLutealLength`, `nfpMethod`. Logged days are one JSON blob under the `logged_cycle_days` key.

**Add 1: a prediction policy**, one new string key, default `AUTO`:

```kotlin
enum class PredictionPolicy { AUTO, PREFER_MODEL, PREFER_MEAN }
```

`AUTO` is exactly today's rule. The other two force one source. `usesModel(history)` becomes `usesModel(history, policy)`.

**Add 2: an exclude flag on a bleeding day**, one boolean on `CycleDay` and on `StoredCycleDay`:

```kotlin
data class CycleDay(
    // …
    val bleedingExcluded: Boolean = false, // kept and shown, left out of cycle detection
)
```

kotlinx.serialization fills the default for old JSON, so existing installs load unchanged. This mirrors `temperatureExcluded`, which already works this way (`domain/model/CycleDay.kt`).

**Nothing new is stored for the backtest.** It is a pure function over data the app already has. The result of each run is thrown away and recomputed.

## Screens and flows

- **Home:** unchanged. The fertility card already shows the phase, the status text and "on-device model" when the model was used (`ui/home/HomeScreen.kt`).
- **Stats:** one new card under "Cycle Details", titled "Prediction accuracy". It reads "Your predictions were within 2 days for 5 of your last 7 cycles", with a smaller line for the average miss in days. Hidden until there are at least 3 checked cycles.
- **Calendar:** each day gets a thin underline in one of three tints for the rule phase. Legend gains "Rule phase 1", "Rule phase 2", "Rule phase 3". No new screen.
- **Day Log:** one new switch, shown only with developer options on, under the bleeding row: "Exclude this bleeding from cycle detection". The existing "Exclude from fertility rules" switch (`ui/log/DayLogScreen.kt`) is the pattern to copy.

## Finding: the "derivatives" add nothing

`FedCycleData071012_deriv1.csv` and `_deriv2.csv` are exact copies of the base file. Every column is identical; only `ClientID` gets a `_d1` / `_d2` suffix.

- They give the model no new information. More copies will not make tracking more granular.
- `train_xgboost.py` concatenates all three files and splits rows at random. Copies of the same cycle land on both sides of the split, so the scores it prints are inflated.
- `export_ondevice_models.py`, which produces the shipped models, de-duplicates and splits by person, but it has a different leak (next section). The numbers above are optimistic.

## Finding: person-level columns leak, and the app's model gate is backwards

In the base CSV, `MeanCycleLength`, `MeanMensesLength`, `Age`, `Height`, `Weight`, `BMI` and the other person-level columns are filled only on each person's **first** cycle row (141 of 1,665 rows). There, `MeanCycleLength` equals the mean of **all** that person's cycles, including the future cycle being predicted.

The app fills the same features differently: a mean of past cycles only, with age and so on always present. Training and the app therefore disagree.

**Fix:** build every history feature from the past only, exactly as the app does:

- an expanding mean of cycle lengths and of menses lengths up to the current cycle;
- person-level columns forward-filled from the first row;
- optionally, the variation so far, the previous cycle's length, and the number of cycles so far.

**Evaluation:** use 5-fold cross-validation split by person, and always compare against the plain baseline "the person's mean so far". A single 80/20 split with about 30 test people is too noisy to decide anything.

Experiment, October 2026 (5-fold by person, same hyperparameters as the shipped model). RMSE in days for the next cycle length:

| | All rows | Users with 1–2 cycles | Users with 3+ cycles |
|---|---|---|---|
| Shipped features (leaky) | 3.45 | 3.24* | 3.50 |
| Past-only features | 3.23 | 3.34 | 3.20 |
| Past-only + variation, previous length, count | 3.16 | 3.32 | 3.12 |
| Baseline: person's mean so far | 3.16 | 3.62 | **3.05** |
| Baseline: last cycle | 4.01 | 3.90 | 4.03 |

\* Flattered by the leak: first-cycle rows carry the future mean.

For the ovulation day, the person's mean of their measured ovulation days (2.46 with 3+ cycles) beats every model. The app can only measure ovulation once the symptothermal rules are ported.

What this means:

1. The model helps only while someone has 1–2 cycles of history, by about 0.3 days over their own mean. From 3 cycles on, the person's mean is as good or better.
2. The app used to do the reverse, consulting the model only from 3 cycles on. **Done:** the gate is flipped, so the model is used with 1–2 cycles and the personal mean from 3 on. The per-user backtest (below) can later override either.
3. The ovulation model is barely better than the 14-day luteal rule (3.34 vs 3.41 days), and the user's mean of measured ovulation days beats both. The symptothermal port is the real improvement there.

**Done in `export_ondevice_models.py`:**

- Features are built from past cycles only: running means, and person-level columns forward-filled.
- The menses features describe the period that opens the cycle being predicted, as the app supplies them.
- Ovulation day, luteal length and peak-day columns are dropped until the app measures them.
- Cycle pairs across a gap in cycle numbering are skipped.
- Each run prints 5-fold grouped scores next to the app's fallbacks and stores them in the meta JSON (`metrics.by_history`, `metrics.baselines`).
- It writes to both `android/app/src/main/assets/models` and the React Native `assets/models`.

Caveats: no hyperparameter tuning was done, and differences under about 0.1 days are within noise for 148 people.

Decisions:

1. Stop generating copies. `export_ondevice_models.py` is the training script; `train_xgboost.py` (copies, random split) should be deleted.
2. Get granularity from new signals, not more rows:
   - the user's own logged cycles (already used);
   - temperature and mucus observations (symptothermal rules, below);
   - wearable resting heart rate and night temperature ([[Wearable Integration]]).
3. If augmentation is ever wanted, it must change values (e.g. jitter lengths by the person's own variation) and still split by the original person. Measure before and after. The ceiling is 159 people, not the row count.

## Done: drip's symptothermal rules (October 2026)

drip's `sympto` package (Sensiplan: temperature shift with both exceptions, mucus peak, cervix as the alternative sign, the 5-day and minus-8-day rules) is ported to Kotlin.

- `data/fertility/Sympto.kt` is the port. It keeps sympto's AGPL header and is credited in the licence dialog.
- `data/fertility/FertilityRules.kt` is drip's adapter: it splits logged days into cycles, maps them to sympto's units, and turns the result into the Home card's phase and text (drip's own wording).
- `getFertilityStatus()` no longer uses calendar arithmetic. Only the rules can say "infertile"; the next-period prediction is shown separately.
- The **NFP Method** setting became **Fertility signs**: temperature + cervical mucus (default), temperature + cervix, or off (periods only, hides the card). Older stored values map to the default, or to off for "None".
- Mucus now has Sensiplan's five categories. "Nothing" (Ø) and "Moist" (f) were missing; without them a moist day could only be logged as dry, which wrongly extends the infertile days.
- A temperature can be excluded from the rules (fever, alcohol, broken sleep, late reading). It is still stored and exported.

Correctness check: `scripts/make-sympto-fixture.js` runs the original JavaScript on sympto's own example cycles (with and without a previous cycle) and on 160 generated histories. It writes `test/fixtures/sympto-reference.json` (226 cases, covering all three temperature rules, cervix, and the minus-8 rule both shortening and lengthening the pre-ovulatory phase). `SymptoReferenceTest` requires the Kotlin port to match every case.

One deliberate difference from drip: sympto counts cycle days for the minus-8 rule with js-joda's `LocalDate.compareTo`, which returns the month difference when the dates are in different months. drip then computes a negative length and drops the infertile pre-ovulatory phase whenever a previous cycle's first high temperature fell in a later month than its start. This changes 60 of the 226 reference cases. The port counts real days, and the fixture generator patches `compareTo` the same way. drip's result is the more cautious one, but it is not what Sensiplan describes.

Still open:

- **Done:** a confirmed temperature shift replaces the ovulation estimate for the current cycle (`PredictionSource.MEASURED`), and measured ovulation days from completed cycles supply the personal mean (`PredictionSource.USER_AVERAGE`) ahead of `typicalOvulationDay` and the model.
- **Done (November 2026):** the calendar shows each day's rule phase. See M4 below.
- **Done (November 2026):** bleeding can be excluded from cycle detection, like drip. See M5 below.

# Next: show the user how accurate their predictions are

- Backtest on the user's own data: predict each logged cycle from the cycles before it. Show on Stats: "Your predictions were within ±2 days for 5 of your last 7 cycles."
- It is a pure function over the existing `CycleHistory` output, so it needs no new storage.
- Use the backtest to pick the model or the personal mean per user. This replaces the fixed "fewer than 3 cycles" rule.

## How the backtest works

One new file, `data/prediction/PredictionBacktest.kt`. It takes the same inputs the repository already builds in `UserCycleRepository.buildSnapshot`.

```kotlin
data class PredictionCheck(
    val start: LocalDate,
    val predictedNextPeriod: LocalDate,
    val actualNextStart: LocalDate,
    val predictedOvulationDay: Int?,
    val actualOvulationDay: Int?,
    val lengthSource: PredictionSource,
)

data class PredictionBacktest(
    val checks: List<PredictionCheck>,   // newest last
    val withinTwoDays: Int,
    val meanAbsoluteError: Double,
)

object PredictionBacktest {
    fun run(
        cycles: List<CompletedCycle>,
        profile: UserProfile,
        loggedDays: List<CycleDay>,
        engine: CyclePredictionEngine,
    ): PredictionBacktest
}
```

The loop, in words:

1. Walk `cycles` from the second one on. The first cycle has nothing before it to predict from.
2. Skip a target with `enteredAtSetup = true`. Its length was typed in at setup, so scoring it measures the typing, not the model. It still counts as history for later cycles.
3. For target cycle `c`, cut `loggedDays` at `c.start` (`!it.date.isAfter(c.start)`). This is the app as it stood on day 1 of that cycle. Nothing from later in the cycle leaks in, including the cycle's own temperature shift.
4. Call `engine.predict(profile, cutDays, c.start, c.start, history, earlierStarts)` where `history = cycles.take(i).map { it.length }` and `earlierStarts = cycles.take(i).map { it.start }`.
5. Score the length as `|predictedCycleLength - cycles[i].length|`, with the actual next start as `cycles[i].start + length`.
6. For ovulation, look up the truth in hindsight once: `FertilityRules.measuredOvulationDays(fullDays, fullStarts, secondary)[c.start]`. Only cycles with a confirmed shift count here.
7. Keep the last 7 checks for the card. Aggregate over all of them.

Two honest caveats to print nowhere and remember here:

- On day 1 the engine sees one day of bleeding, not the seven the dataset uses. That is the real situation for a prediction made at the start of a cycle, so the score is a fair one.
- `today` is passed as `c.start`, so age and the menses features are computed as of that day. Once the injected `Clock` lands ([[Developer Options]]), the repository and the backtest will agree on "today" by construction.

## Milestones for the accuracy card

Each is one PR. Order matters: 1 unlocks 2, 2 unlocks 3.

**M1: the backtest function and its Stats card (done).**
- Shipped as `PredictionBacktest.run` (`data/prediction/PredictionBacktest.kt`), computed once per snapshot in `UserCycleRepository` and read through `CycleRepository.getPredictionBacktest()`. Only the last 7 eligible cycles are replayed. The card reads "Estimates were within 2 days for 5 of your last 7 cycles" with "Off by 1.4 days on average" below. It shows from 2 checks (`MIN_CHECKS_TO_SHOW`), which is what check (a) needs, not the 3 in "Screens and flows". Ovulation fields were left out of `PredictionCheck` until open question 4 is answered.
- `data/prediction/PredictionBacktest.kt`, `CycleRepository.getPredictionBacktest()`, the card in `ui/stats/StatsScreen.kt`.
- Checks: (a) with 3 completed logged cycles the card shows a count out of 2; (b) with 1 cycle the card is hidden; (c) a cycle entered at setup is never counted as a target; (d) the number matches a hand-worked example.
- Test: `PredictionBacktestTest` builds four cycles of 28, 29, 28 and 30 days and asserts that checks are 3, that each predicted start is within the engine's clamp, and that the entered-at-setup exclusion holds.

**M2: the prediction policy (done).**
- `PredictionPolicy` sits next to `PredictionSource`. It is stored under `prediction_policy` and read into `UserProfile.predictionPolicy`, so the engine takes it from the profile it already gets. `PREFER_MODEL` uses the model whenever there is at least one completed cycle; `PREFER_MEAN` means the recent median (the engine no longer uses a plain mean).
- `PredictionPolicy` enum, one DataStore key, `usesModel(history, policy)`, repository passes the stored value.
- Checks: (a) `AUTO` reproduces today's behaviour, so every existing test in `CyclePredictionEngineTest` still passes unchanged; (b) `PREFER_MEAN` reports `USER_AVERAGE` with a two-cycle history; (c) an unknown stored string falls back to `AUTO`.
- Test: one new case in `CyclePredictionEngineTest` per policy, plus a test that the repository's default key yields `AUTO`.

**M3: pick the policy from the backtest (done).**
- `PredictionBacktest.pickPolicy` runs the last 7 checks with `PREFER_MODEL` and with `PREFER_MEAN`. `UserCycleRepository.buildSnapshot` stores the winner when it differs from the stored policy. With no clear winner nothing is written, so an earlier choice stays. The card adds "Now using your own average. It was closer than the on-device model." (or the model version) when a policy was picked.
- Run `PredictionBacktest.run` twice, once with each policy, and store the winner only when it is at least 0.5 days better over 5 or more checks. Otherwise leave `AUTO`.
- Checks: (a) fewer than 5 checks never changes the stored policy; (b) a clear winner flips it; (c) a 0.2-day difference leaves it alone; (d) the Stats card names the source that won.
- Test: `PredictionBacktestTest` with two synthetic histories, one where the model clearly wins and one where it clearly loses by a small margin.

# Next: the calendar shows each day's phase

Today only the Home card shows a phase: `getFertilityStatus()` calls `FertilityRules.forDay` for today. The calendar holds bleeding days, logged days and predicted days only (`CalendarUiState`), so a day's phase has no way to reach the grid.

The phase must come from the same rules, never from calendar arithmetic. `DayFertility.phase` is 1, 2 or 3, produced by `FertilityRules.describe`.

## Milestone

**M4: calendar phases.** Done, November 2026.
- `FertilityRules.phasesForMonth(year, month, loggedDays, periodStarts, secondary): Map<LocalDate, Int>`, `CalendarViewModel` fills `phaseDays`, `CalendarDayCell` draws the underline, legend gains three items.
- Checks: (a) with fertility signs off, no underlines; (b) with a full cycle of temperatures, days after the shift show phase 3; (c) the legend never says "infertile"; (d) days before the first known period have no underline.
- Test: one case in `FertilityRulesTest` over a 30-day cycle with a shift on day 16: the day before the high reading is the fertile-end day (phase 2) and days after are phase 3.

What shipped:

- `FertilityRules.phasesForMonth` builds each cycle once per month and reuses `describe`, so it gives the same phase as `forDay` (the test checks every day of the cycle against `forDay`). The "Calendar cost" risk below is handled.
- `CycleRepository.getFertilityPhasesForMonth` returns nothing with fertility signs off, leaves out days after today, and leaves out every day of a cycle that contains a pregnancy start (the cycle that became a pregnancy, the pregnancy itself, and the wait for the next period).
- Each cell has a thin underline (secondary, primary, tertiary for phases 1 to 3) and a state description "Rule phase N" for screen readers. The legend's three items show only when the month has phases.
- In the test, the fertile-end day is the third high reading (cycle day 18), since that is where Sensiplan's rules put it; days 19 to 30 are phase 3.

# Next: exclude bleeding from cycle detection

drip lets a bleeding value be marked `exclude`, so a one-off bleed does not start a cycle. In Solene the detector is `CycleHistory.loggedPeriodStarts`, which only asks whether `it.bleeding != null`. A single excluded day currently starts a cycle, which throws off the length history and the personal mean for several months.

## Milestone

**M5: exclude bleeding from cycle detection.** Done, November 2026.
- `CycleDay.bleedingExcluded`, `StoredCycleDay.bleedingExcluded`, `toCycleDay` / `toStored`, skip in `CycleHistory.loggedPeriodStarts`, treat as no bleeding in `CycleHistory.mensesRun`, switch in `DayLogScreen` behind developer options.
- Checks: (a) one excluded bleeding day in the middle of a cycle starts no period; (b) an excluded day inside a period does not lengthen it; (c) the day still shows on the calendar and in the log; (d) old stored JSON loads.
- Test: two cases in `CycleHistoryTest`, one for period starts and one for `periodLengths`.

What shipped:

- The Day Log switch sits under the bleeding chips and shows only when a bleeding value is picked. It shows with developer options on, and also on any day that is already excluded, so the flag can be undone after developer options are turned off. Clearing the bleeding value clears the flag.
- The calendar still marks the day as bleeding, and the Day Log still shows it.
- CSV export gains a `bleeding_excluded` column right after `bleeding`; JSON export writes `"bleeding_excluded": true` only when set, the same way as `temperature_excluded`. The app has no import, so nothing reads it back yet.
- `UserCycleRepositoryTest` also checks that stored JSON without the field loads as not excluded, and that the flag survives a save.

## Edge cases and risks

- **A wrong shift poisons the mean.** One feverish reading accepted as a shift moves `USER_AVERAGE` for every later cycle. `temperatureExcluded` is the user-facing fix. A one-line guard in `estimateOvulation` would cap the average at the last 6 measured days; not planned until someone hits it.
- **Two or three checks are noisy.** The card says "your last N cycles", so the user sees the sample size. Do not switch policy on fewer than 5.
- **Remembered lengths.** `enteredAtSetup` cycles feed history but are never scored. Keep that rule; do not "fix" it later.
- **Calendar cost.** `FertilityRules.forDay` rebuilds every cycle up to the requested day, so a month is about 31 rebuilds. Fine at a few hundred logged days. If it stutters, add the month-level builder both the calendar and the tests would use.
- **A measured ovulation never moves the next-period estimate.** If the shift is late, the period estimate stays where the cycle length put it. This is deliberate today, but users may read it as a contradiction.

# Ideas, not planned

- Show the miss per source on Stats ("the model was 3.1 days off, your average 2.8"), so the policy switch is explainable.
- Chart the error over time, one dot per cycle, next to the existing per-cycle bars.
- Average only the last 6 measured ovulation days (see risks).

# Out of scope

- Training or fine-tuning trees on the phone. One person's dozen cycles cannot train XGBoost; backtest-based selection gets most of the benefit.
- Cloud training, data donation, telemetry.

# Open questions for the owner

1. Should a measured temperature shift also move the next-period estimate (ovulation plus typical luteal length), or only the ovulation marker?
2. Three checks before the accuracy card appears, or five?
3. When the backtest clearly favours one source, switch automatically or ask ("Your own average was 0.8 days closer. Use it?")?
4. Show ovulation accuracy on Stats too, or keep the card to cycle length?
