# Solene

Solene is a period and fertility tracker for Android, and everything stays on your phone. It started as a fork of [drip](https://gitlab.com/bloodyhealth/drip). Then it got rebuilt as a native Kotlin app with Material 3 Expressive, plus cycle prediction that runs right on the device.

> **Still a work in progress.** You can grab a signed APK from [Releases](https://github.com/RomanticTinkerer/solene/releases) or build it yourself (see below).
>
> Solene isn't a medical device, and it isn't birth control. Predictions are estimates. The fertility status just applies the symptothermal rules to what you log, so always double-check it yourself.

## Privacy

- **It can't go online.** The app doesn't ask for internet permission, so it has no way to send your data anywhere. It also skips accounts, analytics and ads.
- **Backups stay off.** Cloud backup and phone-to-phone transfer are both turned off. So your cycle data only leaves the phone if you export it yourself.
- **Health Connect is optional and read-only.** If you allow it, Solene reads vitals like resting heart rate, body temperature, steps and sleep. It never writes anything back.
- **You can take your data with you.** Settings can export everything as CSV or JSON.

## Features

- **Day log:** bleeding, basal temperature, cervical mucus, cervix, mood, pain, desire and a note. Took your temperature while sick or after a bad night? You can exclude it from the fertility rules, and it still stays in your log.
- **Fertility status:** a Kotlin port of drip's symptothermal (Sensiplan) rules. It finds the temperature shift, the mucus or cervix shift, and the infertile days at the start and end of your cycle. In Settings you pick temperature + mucus, temperature + cervix, or turn it off and just track periods.
- **Period and ovulation prediction:** an on-device XGBoost model while your history is short, then your recent median. Ovulation uses measured shifts, your past measured days, or cycle length minus 14 (more below).
- **Calendar and stats:** logged and predicted bleeding, cycle lengths, variation and period lengths. Stats come from the cycles you logged, plus any past cycle lengths you entered at setup (those are marked). Sample data never gets mixed in.
- **Reminders:** a daily logging reminder and a "period expected soon" reminder. Both start switched off.
- **Vitals:** the You tab shows your latest Health Connect readings.

## How prediction works

Solene ships with one on-device XGBoost model for cycle length, stored as JSON inside the app. It was trained on a public natural family planning dataset (`FedCycleData071012.csv`, 148 participants, 1,490 cycles), using only what was known before each cycle started. Testing used 5-fold cross-validation grouped by person, so nobody appears in both training and testing.

On held-out cycles, the model and the recent median come out about even overall (MAE 2.20 vs 2.21 days, RMSE 3.18 vs 3.24 days). The model's real win is early on, when you have only one or two logged cycles:

| Completed cycles | Next period from | Model (MAE / RMSE) | Recent median (MAE / RMSE) |
|---|---|---|---|
| none | the average cycle length entered at setup | - | - |
| 1 | the model | 2.58 / 3.43 days | 2.79 / 3.97 days |
| 2 | the model | 2.10 / 3.01 days | 2.28 / 3.25 days |
| 3 or more | your recent median | 2.17 / 3.16 days | 2.14 / 3.14 days |

Once you have at least five scored cycles, Solene runs a backtest on your own history and picks the model or your recent median if one is closer by at least 0.5 days.

For ovulation day, Solene uses a measured temperature shift from the current cycle first. If none is measured yet, it uses the recent median of your past measured ovulation days, any typical ovulation day or luteal length you entered early on, or predicted cycle length minus 14.

## Building

You need JDK 17 and the Android SDK (platform 36). The Gradle wrapper downloads Gradle 8.11.1 for you.

```sh
cd android
./gradlew :app:assembleDebug          # APK in app/build/outputs/apk/debug/
./gradlew :app:installDebug           # or install on a connected device
./gradlew :app:testDebugUnitTest      # unit tests
```

The app runs on Android 8.0 (API 26) or newer.

`./gradlew :app:assembleRelease` signs the APK only if `~/.android/solene-release.properties` exists (with `storeFile`, `keyAlias` and `password`). Otherwise you get an unsigned APK. Official releases are signed with a certificate whose SHA-256 fingerprint is:

```
5B:05:B9:52:C3:F0:2A:79:53:60:E9:56:32:03:E2:9F:99:A3:98:A2:A8:60:4E:59:5E:01:CA:FD:9E:BB:37:2E
```

You can check a downloaded APK with `apksigner verify --print-certs solene-*.apk`.

## Tests

- **Android unit tests** (`./gradlew :app:testDebugUnitTest`) cover prediction, cycle history, reminders, temperature input and the fertility rules. The fertility rules have to match drip's original JavaScript on 226 reference cases in `test/fixtures/sympto-reference.json`.
- **JavaScript tests** (`npm install`, then `npx mocha --recursive --require @babel/register test`) are drip's tests, plus a check that the exported models give the same predictions as the reference fixture.

To regenerate the fertility reference cases, run `node scripts/make-sympto-fixture.js` (it needs `npm install` first).

## Retraining the model

The training dataset and scripts are kept outside this repository. The Android app ships the exported model and its metadata in `android/app/src/main/assets/models/`.

## Repository layout

- `android/`: the Solene app (Kotlin, Jetpack Compose, Hilt, DataStore).
- `test/`: drip's JavaScript tests and the fixtures shared with the Android tests.
- `scripts/make-sympto-fixture.js`: generates the fertility reference cases.
- Everything else at the top level (`components/`, `lib/`, `db/`, `ios/`, …) is drip's original React Native app. It stays around for reference and for its tests, but it isn't built anymore. `CONTRIBUTING.md`, `RELEASE.md` and `CHANGELOG.md` are still drip's too.

## Credits and licence

Solene is licensed under the [GNU General Public License v3.0 or later](LICENSE).

- [drip](https://gitlab.com/bloodyhealth/drip) by Bloody Health GbR, GPL-3.0-or-later. Solene started from its code, and the fertility status texts are drip's.
- The fertility rules in `android/app/src/main/java/com/solene/app/data/fertility/Sympto.kt` are a port of [sympto](https://gitlab.com/bloodyhealth/sympto) by Julia Friesel, Marie Kochsiek and Tina Baumann, licensed AGPL-3.0-or-later. The port keeps that licence. It differs in one spot: when two dates fall in different months, sympto counts some cycle days in months, but the port counts real days.

## How it's made

I write long, detailed prompts describing what to build, Claude writes most of the code from them, and I review, test and ship it.
